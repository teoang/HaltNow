package io.github.teoang.haltnow.guard.sections

import android.accessibilityservice.AccessibilityService
import android.content.Context
import android.content.res.Configuration
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.Rect
import android.os.Handler
import android.os.HandlerThread
import android.os.Process
import android.text.TextPaint
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import io.github.teoang.haltnow.R

/** An opaque area that takes the touches. [profile] is who hides it, written on it if there is room. */
data class CoverRect(val key: String, val bounds: Rect, val profile: String? = null)

/**
 * Draws covers over parts of an app, and leaves the rest usable.
 *
 * One full-screen window that lets touches through draws all of them, so they appear, move and go
 * in the same frame; transparent windows of the same size take the touches. Everything runs on its
 * own thread, so nobody waits for the window manager.
 */
internal class SectionCoverOverlay(private val service: AccessibilityService) {

  private val wm = service.getSystemService(WindowManager::class.java)
  private val thread = HandlerThread("SectionCover", Process.THREAD_PRIORITY_DISPLAY).apply { start() }
  private val handler = Handler(thread.looper)

  private class TouchCatcher(val view: View, var bounds: Rect)

  private var painter: PainterView? = null
  private val catchers = HashMap<String, TouchCatcher>()
  private var lastCovers: List<CoverRect> = emptyList()
  private var closed = false
  private val removeIdlePainter = Runnable { removePainter() }

  /** Replaces the covers with [covers]. From any thread, like everything here. */
  fun apply(covers: List<CoverRect>) {
    val next = covers.take(MAX_COVERS)
    onThread {
      if (next == lastCovers) return@onThread
      lastCovers = next
      if (next.isNotEmpty() && painter == null) addPainter()
      painter?.show(next, isNight())
      scheduleIdleCleanup()

      val gone = catchers.keys - next.mapTo(HashSet()) { it.key }
      for (key in gone) catchers.remove(key)?.let { removeView(it.view) }
      next.forEach(::syncCatcher)
    }
  }

  fun clear() = apply(emptyList())

  /** Adds the window that draws, empty: the first cover then only has to be drawn. */
  fun prepare() = onThread {
    if (painter == null) addPainter()
    scheduleIdleCleanup()
  }

  /** Removes every window and ends the thread. */
  fun destroy() {
    onThread {
      closed = true
      for (c in catchers.values) removeView(c.view)
      catchers.clear()
      removePainter()
    }
    thread.quitSafely()
  }

  private fun onThread(block: () -> Unit) {
    handler.post { if (!closed) runCatching(block) }
  }

  private fun isNight() = (service.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
    Configuration.UI_MODE_NIGHT_YES

  private fun addPainter() {
    val view = PainterView(service)
    val match = WindowManager.LayoutParams.MATCH_PARENT
    wm.addView(view, params(match, match, WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE))
    painter = view
  }

  private fun removePainter() {
    handler.removeCallbacks(removeIdlePainter)
    painter?.let(::removeView)
    painter = null
  }

  private fun scheduleIdleCleanup() {
    handler.removeCallbacks(removeIdlePainter)
    if (lastCovers.isEmpty()) handler.postDelayed(removeIdlePainter, IDLE_PAINTER_MS)
  }

  private fun syncCatcher(cover: CoverRect) {
    val existing = catchers[cover.key]
    if (existing?.bounds == cover.bounds) return
    val params = params(cover.bounds.width(), cover.bounds.height(), 0).apply {
      x = cover.bounds.left
      y = cover.bounds.top
    }
    if (existing != null) {
      existing.bounds = cover.bounds
      wm.updateViewLayout(existing.view, params)
      return
    }
    val view = View(service).apply { importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO }
    wm.addView(view, params)
    catchers[cover.key] = TouchCatcher(view, cover.bounds)
  }

  private fun removeView(view: View) {
    runCatching { wm.removeViewImmediate(view) }
  }

  private fun params(width: Int, height: Int, extraFlags: Int) = WindowManager.LayoutParams(
    width,
    height,
    WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
      WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
      WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
      WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED or
      extraFlags,
    PixelFormat.TRANSLUCENT,
  ).apply {
    gravity = Gravity.TOP or Gravity.START
    layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
    fitInsetsTypes = 0
    windowAnimations = 0
    // It has to be on the section at once, not slide there.
    setCanPlayMoveAnimation(false)
    title = "HaltNowCover"
  }

  private class PainterView(context: Context) : View(context) {
    private val fill = Paint()
    private val title = text(TITLE_SP)
    private val subtitle = text(SUBTITLE_SP)
    private val hiddenBy = context.getString(R.string.section_hidden)
    private var covers: List<CoverRect> = emptyList()
    private val origin = IntArray(2)

    init {
      importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    fun show(next: List<CoverRect>, night: Boolean) {
      covers = next
      fill.color = if (night) DARK_COVER else LIGHT_COVER
      title.color = if (night) DARK_TEXT else LIGHT_TEXT
      subtitle.color = title.color
      invalidate()
    }

    override fun onDraw(canvas: Canvas) {
      // Covers are placed on the screen, and Android may not start this window at its corner.
      getLocationOnScreen(origin)
      canvas.translate(-origin[0].toFloat(), -origin[1].toFloat())
      for (c in covers) {
        canvas.drawRect(c.bounds, fill)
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
    const val MAX_COVERS = 16
    const val IDLE_PAINTER_MS = 3_000L
    const val DARK_COVER = 0xFF0F0F0F.toInt()
    const val LIGHT_COVER = Color.WHITE
    const val DARK_TEXT = 0xFF9E9E9E.toInt()
    const val LIGHT_TEXT = 0xFF6B6B6B.toInt()
    const val TITLE_SP = 14f
    const val SUBTITLE_SP = 12f
    const val MARGIN_DP = 24f
    /** Smaller areas, like the Stories bar, stay plain. */
    const val MIN_LABEL_HEIGHT_DP = 160f
  }
}
