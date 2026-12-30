package io.github.teoang.haltnow.guard

import android.accessibilityservice.AccessibilityService
import android.content.Context
import android.graphics.Canvas
import android.graphics.Rect
import android.graphics.Region
import android.hardware.display.DisplayManager
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.os.Process
import android.os.SystemClock
import android.view.AttachedSurfaceControl
import android.view.Display
import android.view.SurfaceControl
import android.view.SurfaceControlViewHost
import android.view.View
import android.window.InputTransferToken
import io.github.teoang.haltnow.core.ThemeMode
import io.github.teoang.haltnow.diagnostics.DiagnosticLog
import io.github.teoang.haltnow.ui.theme.limitPillColors
import io.github.teoang.haltnow.ui.theme.usedPillColors
import kotlin.math.ceil

/** A window whose app can have a pill. */
data class PillPlace(val pkg: String, val window: Int, val bounds: Rect, val pip: Boolean) {
  companion object {
    /**
     * The windows of [windows], topmost first, that can have a pill: one per app on screen, small ones
     * (picture in picture) too. Not a dialog: over another app, that one has the pill. Over its own app
     * Android lists only the dialog, and the pill stays where it was [before].
     */
    fun of(windows: List<AppWindow>, before: List<PillPlace>): List<PillPlace> {
      val all = windows.map { PillPlace(it.pkg, it.id, it.bounds, it.pip) }
      val main = all.filterIndexed { i, w ->
        w.pip || all.withIndex().none { (j, o) -> j != i && !o.pip && o.bounds.contains(w.bounds) && (j < i || o.bounds != w.bounds) }
      }
      return main.map { w ->
        before.find { b -> b.pkg == w.pkg && !b.pip && !w.pip && b.bounds != w.bounds && b.bounds.contains(w.bounds) && all.none { it.window == b.window } } ?: w
      }.distinct()
    }
  }
}

/** Where the pill of [pkg] goes in a [window] as wide as [width]: centered on [centerX], under [top]. All in the window's own coordinates. */
data class PillSpot(val pkg: String, val window: Int, val width: Int, val centerX: Int, val top: Int, val small: Boolean)

/**
 * What the pill of one app can say: when a limit runs out ([limitEndsAt]), or when today's use would
 * have started without breaks ([usedSince]). The time left goes first.
 */
data class AppTimes(val spot: PillSpot, val limitEndsAt: Long? = null, val usedSince: Long? = null)

/**
 * The time left and the time used of the apps on screen, each on its own app. It decides what they
 * say and when that changes; [draw] gets the windows on screen, and the pills to show on them.
 */
internal class AppPills(private val context: Context, private val now: () -> Long, private val draw: (Set<Int>, List<Shown>) -> Unit) {

  data class Shown(val spot: PillSpot, val text: String, val fill: Int, val color: Int)

  private val handler = Handler(Looper.getMainLooper())
  private val tick = Runnable { update() }
  private var windows: Set<Int> = emptySet()
  private var pills: List<Pair<PillSpot, Pill>> = emptyList()

  var shown: List<Shown> = emptyList()
    private set

  /** The pills last written in the log: a new minute isn't another pill. */
  private var logged: Set<Any> = emptySet()

  fun sync(theme: ThemeMode, apps: List<AppTimes>) {
    val t = now()
    windows = apps.mapTo(HashSet()) { it.spot.window }
    pills = apps.mapNotNull { app ->
      val pill = when {
        app.limitEndsAt != null && app.limitEndsAt > t -> limitPillColors(context, theme).let { Pill(app.limitEndsAt, countsUp = false, it.first, it.second) }
        app.usedSince != null -> usedPillColors(context).let { Pill(app.usedSince, countsUp = true, it.first, it.second) }
        else -> return@mapNotNull null
      }
      app.spot to pill
    }
    update()
  }

  private fun update() {
    handler.removeCallbacks(tick)
    val t = now()
    pills = pills.filterNot { it.second.isOver(t) }
    shown = pills.map { (spot, pill) -> Shown(spot, pill.text(context, t), pill.fill, pill.color) }
    draw(windows, shown)
    log()
    pills.minOfOrNull { it.second.changesIn(t) }?.let { handler.postDelayed(tick, it) }
  }

  private fun log() {
    val next = pills.mapTo(HashSet<Any>()) { (spot, pill) -> listOf(spot.pkg, spot.window, spot.small, pill.countsUp) }
    if (next == logged) return
    logged = next
    DiagnosticLog.log("pill") {
      shown.joinToString { (s, text) ->
        "${s.pkg} \"$text\" on window ${s.window}, ${s.width} wide, at ${s.centerX}, ${s.top}" + if (s.small) " (picture in picture)" else ""
      }.ifEmpty { "none" }
    }
  }
}

/**
 * Draws each pill on the window of its app, not on the screen, like
 * [io.github.teoang.haltnow.guard.sections.SectionCoverOverlay]: Android moves, shrinks and hides them
 * together with the app, in the same frame, and keeps them under what is above it. They only draw:
 * every touch goes to the app.
 *
 * Everything runs on its own thread, so nobody waits for the window manager.
 */
internal class PillSurfaces(private val service: AccessibilityService) {
  private val display = service.getSystemService(DisplayManager::class.java).getDisplay(Display.DEFAULT_DISPLAY)
  private val thread = HandlerThread("AppPills", Process.THREAD_PRIORITY_DISPLAY).apply { start() }
  private val handler = Handler(thread.looper)
  private val layers = HashMap<Int, Layer>()
  private var known: Set<Int> = emptySet()
  private var returningUntil = 0L
  private var closed = false

  /**
   * Shows [pills], on some of the [windows] on screen. The pill of a window that left stays on it a
   * little longer: the app is still going away.
   */
  fun show(windows: Set<Int>, pills: List<AppPills.Shown>) = onThread {
    val wanted = pills.associateBy { it.spot.window }
    for (id in layers.keys - wanted.keys) if (id in windows) layers.remove(id)?.remove() else layers.getValue(id).removeSoon(id)
    for ((id, pill) in wanted) layers.getOrPut(id) { Layer(pill.spot.width) }.show(pill)
    // An app that comes back has a new surface, sometimes only after a while, and Android leaves the
    // pill on the old one without saying it.
    if (windows.any { it !in known }) returningUntil = SystemClock.uptimeMillis() + RETURNING_MS
    known = windows
    attach.run()
  }

  private val attach = object : Runnable {
    override fun run() {
      handler.removeCallbacks(this)
      if (layers.isEmpty()) return
      for ((id, layer) in layers) service.attachAccessibilityOverlayToWindow(id, layer.surface)
      if (SystemClock.uptimeMillis() < returningUntil) handler.postDelayed(this, RETRY_MS)
    }
  }

  /** Removes every pill and ends the thread. */
  fun destroy() {
    onThread {
      closed = true
      handler.removeCallbacksAndMessages(null)
      layers.values.forEach { it.remove() }
      layers.clear()
    }
    thread.quitSafely()
  }

  private fun onThread(block: () -> Unit) {
    handler.post { if (!closed) runCatching(block).onFailure { DiagnosticLog.error("time pill", it) } }
  }

  /** The pill of one window: a strip as wide as it. */
  private inner class Layer(private var width: Int) {
    private val view = PillView(service)
    private val host = SurfaceControlViewHost(service, display, null as InputTransferToken?)
    private val content: SurfaceControlViewHost.SurfacePackage
    private var leaving: Runnable? = null
    val surface: SurfaceControl get() = content.surfaceControl

    init {
      host.setView(view, params())
      content = checkNotNull(host.surfacePackage)
      // Over the covers of App sections, under the app's own menus and dialogs.
      SurfaceControl.Transaction().use { it.setLayer(surface, 2).setVisibility(surface, false).apply() }
    }

    fun show(pill: AppPills.Shown) {
      leaving?.let(handler::removeCallbacks)
      leaving = null
      if (pill.spot.width != width) {
        width = pill.spot.width
        host.relayout(params())
      }
      if (pill == view.pill) return
      view.pill = pill
      view.onNextFrame { root ->
        root.setTouchableRegion(Region())
        root.applyTransactionOnDraw(SurfaceControl.Transaction().setPosition(surface, 0f, pill.spot.top.toFloat()).setVisibility(surface, true))
      }
    }

    fun removeSoon(id: Int) {
      if (leaving != null) return
      leaving = Runnable { if (layers[id] === this) layers.remove(id)?.remove() }.also { handler.postDelayed(it, LEAVING_MS) }
    }

    fun remove() {
      leaving?.let(handler::removeCallbacks)
      SurfaceControl.Transaction().use { it.reparent(surface, null).apply() }
      host.release()
      content.release()
    }

    private fun params() = SurfaceControlViewHost.LayoutParams(width.coerceAtLeast(1), view.stripHeight, false).apply { setTitle("HaltNowPill") }
  }

  private class PillView(context: Context) : View(context) {
    private val painter = PillPainter(context)
    val stripHeight = ceil(painter.margin + painter.height).toInt()
    var pill: AppPills.Shown? = null
    private var onReady: ((AttachedSurfaceControl) -> Unit)? = null

    init { importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO }

    /** Draws again, and runs [block] before: now, or when the view is attached, just before its first frame. */
    fun onNextFrame(block: (AttachedSurfaceControl) -> Unit) {
      val root = rootSurfaceControl
      if (root == null) onReady = block else block(root)
      invalidate()
    }

    override fun onAttachedToWindow() {
      super.onAttachedToWindow()
      rootSurfaceControl?.let { onReady?.invoke(it) }
      onReady = null
    }

    override fun onDraw(canvas: Canvas) {
      val p = pill ?: return
      val x = p.spot.centerX.toFloat()
      if (p.spot.small) canvas.scale(SMALL_SCALE, SMALL_SCALE, x, 0f)
      painter.draw(canvas, p.text, p.fill, p.color, x, top = 0f)
    }
  }

  private companion object {
    const val RETRY_MS = 32L
    /** Longer than Android takes to show an app again. */
    const val RETURNING_MS = 600L
    /** Longer than an app takes to go away, also slowly. */
    const val LEAVING_MS = 3_000L
    /** In picture in picture a pill of the usual size would hide most of the video. */
    const val SMALL_SCALE = 0.6f
  }
}
