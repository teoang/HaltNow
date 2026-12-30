package io.github.teoang.haltnow.guard.sections

import android.accessibilityservice.AccessibilityService
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.Region
import android.hardware.display.DisplayManager
import android.os.Handler
import android.os.HandlerThread
import android.os.Process
import android.os.SystemClock
import android.text.TextPaint
import android.text.TextUtils
import android.util.TypedValue
import android.view.AttachedSurfaceControl
import android.view.Display
import android.view.SurfaceControl
import android.view.SurfaceControlViewHost
import android.view.View
import android.window.InputTransferToken
import io.github.teoang.haltnow.R
import io.github.teoang.haltnow.diagnostics.DiagnosticLog

/** An opaque area that takes the touches. [profile] is who hides it, written on it if there is room. */
data class CoverRect(val bounds: Rect, val profile: String? = null)

/** What to cover in a window [width] x [height], in its own coordinates. No [areas]: nothing now, maybe soon. */
data class WindowCovers(val width: Int, val height: Int, val areas: List<CoverRect>)

/**
 * Where covers of [areas] take the touches: everywhere but in a few single pixels, from corner to
 * corner. Android takes a cover for a window above the app, and says that a view isn't visible when
 * it's outside the rectangle around what is left of the app. Without them a list that is covered up
 * to the edge would look closed: its cover would go away, so the list would be visible again, and so on.
 */
internal fun touchableRegion(areas: List<CoverRect>): Region = Region().apply {
  areas.forEach { union(it.bounds) }
  for ((r) in areas) for (i in 0..GAPS) {
    val x = r.left + (r.width() - 1) * i / GAPS
    val y = r.top + (r.height() - 1) * i / GAPS
    op(x, y, x + 1, y + 1, Region.Op.DIFFERENCE)
  }
}

/** More than the two corners, because the status bar can be over the first one. */
private const val GAPS = 24

/**
 * Draws covers over parts of an app, and leaves the rest usable.
 *
 * They are attached to the app's window, not put on the screen. So Android moves, shrinks and hides
 * them together with the app, in the same frame, and keeps them under what is above it: the
 * notification shade, the keyboard, other apps. HaltNow only hears of those when they are over.
 *
 * Everything runs on its own thread, so nobody waits for the window manager.
 */
internal class SectionCoverOverlay(private val service: AccessibilityService) {
  private val display = service.getSystemService(DisplayManager::class.java).getDisplay(Display.DEFAULT_DISPLAY)
  private val thread = HandlerThread("SectionCover", Process.THREAD_PRIORITY_DISPLAY).apply { start() }
  private val handler = Handler(thread.looper)
  private val layers = HashMap<Int, Layer>()
  private var closed = false

  /**
   * Replaces all covers with [covers], by window. From any thread, like everything here. [onDrawn]
   * gets each window whose covers changed and when they were drawn, on any thread.
   */
  fun apply(covers: Map<Int, WindowCovers>, night: Boolean, onDrawn: (Int, Long) -> Unit = { _, _ -> }) = onThread {
    for (id in layers.keys - covers.keys) layers.remove(id)?.remove()
    for ((id, c) in covers) {
      // Made also with nothing to cover yet: the first cover then only has to be drawn.
      layers.getOrPut(id) { Layer(c.width, c.height) }.show(c, night) { onDrawn(id, it) }
    }
  }

  /**
   * Puts the covers on their windows, also those that are there already: an app that comes back has a
   * new surface, and Android leaves the covers on the old one without saying it. The app does it on
   * its main thread: not to be asked at every look.
   */
  fun attach() = onThread(::attachNow)

  /**
   * An app came on screen: its covers of before are put back on as soon as it has a surface. Reading
   * the app again takes longer, as it is busy opening.
   */
  fun attachReturning() = onThread {
    returningUntil = SystemClock.uptimeMillis() + RETURNING_MS
    handler.removeCallbacks(returning)
    returning.run()
  }

  private var returningUntil = 0L
  private val returning = object : Runnable {
    override fun run() {
      attachNow()
      if (SystemClock.uptimeMillis() < returningUntil) handler.postDelayed(this, RETRY_MS)
    }
  }

  private fun attachNow() {
    for ((id, layer) in layers) if (layer.isVisible) service.attachAccessibilityOverlayToWindow(id, layer.surface)
  }

  /** Removes every cover and ends the thread. */
  fun destroy() {
    onThread {
      closed = true
      layers.values.forEach { it.remove() }
      layers.clear()
      handler.removeCallbacks(returning)
    }
    thread.quitSafely()
  }

  private fun onThread(block: () -> Unit) {
    handler.post { if (!closed) runCatching(block).onFailure { DiagnosticLog.error("cover", it) } }
  }

  /** The covers of one window: a view as large as it, that only takes touches where it covers. */
  private inner class Layer(private var width: Int, private var height: Int) {
    private val view = CoverView(service)
    private val host = SurfaceControlViewHost(service, display, null as InputTransferToken?)
    private val content: SurfaceControlViewHost.SurfacePackage
    val surface: SurfaceControl get() = content.surfaceControl
    var isVisible = false
      private set

    init {
      host.setView(view, params())
      content = checkNotNull(host.surfacePackage)
      // Over the app's content, under its own menus and dialogs.
      SurfaceControl.Transaction().use { it.setLayer(surface, 1).setVisibility(surface, false).apply() }
    }

    fun show(covers: WindowCovers, night: Boolean, onDrawn: (Long) -> Unit) {
      if (covers.width != width || covers.height != height) {
        width = covers.width
        height = covers.height
        host.relayout(params())
      }
      if (!view.show(covers.areas, night)) return
      val visible = covers.areas.isNotEmpty()
      isVisible = visible
      // Going away doesn't wait for a frame to be drawn. Appearing does, or the old covers would show.
      if (!visible) SurfaceControl.Transaction().use { it.setVisibility(surface, false).apply() }
      view.onNextFrame { root ->
        if (visible) root.setTouchableRegion(touchableRegion(covers.areas))
        root.applyTransactionOnDraw(SurfaceControl.Transaction().setVisibility(surface, visible))
        if (visible) view.viewTreeObserver.registerFrameCommitCallback { onDrawn(SystemClock.uptimeMillis()) }
      }
    }

    fun remove() {
      SurfaceControl.Transaction().use { it.reparent(surface, null).apply() }
      host.release()
      content.release()
    }

    /** Not focusable, or Back would go to the cover after a touch on it. */
    private fun params() = SurfaceControlViewHost.LayoutParams(width, height, false).apply { setTitle("HaltNowCover") }
  }

  private class CoverView(context: Context) : View(context) {
    private val fill = Paint()
    /** In Diagnostic mode: what was recognized, also where a cover looks like the app around it. */
    private val border = Paint().apply {
      style = Paint.Style.STROKE
      strokeWidth = px(TypedValue.COMPLEX_UNIT_DIP, 3f)
      color = DIAGNOSTIC_BORDER
    }
    private val title = text(TITLE_SP)
    private val subtitle = text(SUBTITLE_SP)
    private val hiddenBy = context.getString(R.string.section_hidden)
    private var covers: List<CoverRect> = emptyList()
    private var night: Boolean? = null
    private var onReady: ((AttachedSurfaceControl) -> Unit)? = null

    init {
      importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    /** Returns whether there is something new to draw. */
    fun show(next: List<CoverRect>, night: Boolean): Boolean {
      if (next == covers && night == this.night) return false
      covers = next
      this.night = night
      fill.color = if (night) DARK_COVER else LIGHT_COVER
      title.color = if (night) DARK_TEXT else LIGHT_TEXT
      subtitle.color = title.color
      return true
    }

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
      for (c in covers) {
        canvas.drawRect(c.bounds, fill)
        if (DiagnosticLog.isRecording) canvas.drawRect(c.bounds, border)
        c.profile?.let { drawLabel(canvas, c.bounds, it) }
      }
    }

    private fun drawLabel(canvas: Canvas, r: Rect, profile: String) {
      val room = r.width() - 2 * px(TypedValue.COMPLEX_UNIT_DIP, MARGIN_DP)
      if (r.height() < px(TypedValue.COMPLEX_UNIT_DIP, MIN_LABEL_HEIGHT_DP) || title.measureText(hiddenBy) > room) return
      val x = r.exactCenterX()
      val y = r.exactCenterY()
      canvas.drawText(hiddenBy, x, y - title.descent(), title)
      canvas.drawText(TextUtils.ellipsize(profile, subtitle, room, TextUtils.TruncateAt.END).toString(), x, y - subtitle.ascent() * 1.2f, subtitle)
    }

    private fun text(sizeSp: Float) = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
      textSize = px(TypedValue.COMPLEX_UNIT_SP, sizeSp)
      textAlign = Paint.Align.CENTER
    }

    private fun px(unit: Int, value: Float) = TypedValue.applyDimension(unit, value, resources.displayMetrics)
  }

  private companion object {
    const val RETRY_MS = 32L
    /** Longer than Android takes to show an app again. */
    const val RETURNING_MS = 600L
    const val DARK_COVER = 0xFF0F0F0F.toInt()
    const val LIGHT_COVER = Color.WHITE
    const val DIAGNOSTIC_BORDER = 0xFFE53935.toInt()
    const val DARK_TEXT = 0xFF9E9E9E.toInt()
    const val LIGHT_TEXT = 0xFF6B6B6B.toInt()
    const val TITLE_SP = 14f
    const val SUBTITLE_SP = 12f
    const val MARGIN_DP = 24f
    /** Smaller areas, like the Stories bar, stay plain. */
    const val MIN_LABEL_HEIGHT_DP = 160f
  }
}
