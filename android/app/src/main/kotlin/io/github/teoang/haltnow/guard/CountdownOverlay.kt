package io.github.teoang.haltnow.guard

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.PixelFormat
import android.view.Gravity
import android.view.View
import android.view.WindowInsets
import android.view.WindowManager
import androidx.compose.ui.graphics.toArgb
import io.github.teoang.haltnow.core.AppState
import io.github.teoang.haltnow.diagnostics.DiagnosticLog
import io.github.teoang.haltnow.ui.theme.Red

/**
 * Emergency mode over the whole screen, whatever is on it: a blinking red line around it and a red pill
 * with the seconds left. The times of single apps are on their apps, see [AppPills].
 *
 * It only draws: every touch goes to the app underneath. The window exists only while the countdown
 * is shown, and takes itself away when the time is over, whatever else happens.
 */
class CountdownOverlay(private val context: Context, private val now: () -> Long) {

  private val wm = context.getSystemService(WindowManager::class.java)
  private var pill: Pill? = null

  internal var view: OverlayView? = null
    private set

  private val tick = Runnable { update() }

  /** Shows, updates or removes the overlay for [state]. */
  fun sync(state: AppState) {
    val t = now()
    val emergency = state.emergency?.takeIf { state.inEmergency(t) } ?: return hide()
    val next = Pill(emergency.endsAt, countsUp = false, Red.toArgb(), Color.WHITE)
    pill = next
    if (view == null) {
      val v = OverlayView(context).apply { text = next.text(context, t) }
      try {
        wm.addView(v, params())
        view = v
      } catch (e: Exception) {
        // The service is going away.
        DiagnosticLog.error("Emergency mode countdown", e)
        return
      }
    }
    update()
  }

  fun hide() {
    val v = view ?: return
    view = null
    v.removeCallbacks(tick)
    try {
      wm.removeViewImmediate(v)
    } catch (_: Exception) {}
  }

  private fun update() {
    val v = view ?: return
    v.removeCallbacks(tick)
    val t = now()
    val p = pill?.takeUnless { it.isOver(t) } ?: return hide()
    v.text = p.text(context, t)
    v.postDelayed(tick, p.changesIn(t))
  }

  private fun params() = WindowManager.LayoutParams(
    WindowManager.LayoutParams.MATCH_PARENT,
    WindowManager.LayoutParams.MATCH_PARENT,
    WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
      WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
      WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
      WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
      WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED,
    PixelFormat.TRANSLUCENT,
  ).apply {
    gravity = Gravity.TOP or Gravity.START
    layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
    fitInsetsTypes = 0
    windowAnimations = 0
    title = "HaltNow countdown"
  }

  /** A plain view: nothing here is worth starting Compose for. */
  internal class OverlayView(context: Context) : View(context) {

    var text = ""
      set(value) {
        if (field == value) return
        field = value
        invalidate()
      }

    private val line = ScreenLine(resources.displayMetrics.density)
    private val painter = PillPainter(context)
    private var top = 0

    /** Only the line blinks, slowly: the seconds in the pill stay easy to read. */
    private val blink = ValueAnimator.ofInt(255, BLINK_MIN_ALPHA).apply {
      duration = BLINK_MS
      repeatCount = ValueAnimator.INFINITE
      repeatMode = ValueAnimator.REVERSE
      addUpdateListener {
        line.paint.alpha = it.animatedValue as Int
        invalidate()
      }
    }

    init { importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO }

    override fun onAttachedToWindow() {
      super.onAttachedToWindow()
      // With animations off on the phone, the line stays still and solid.
      if (ValueAnimator.areAnimatorsEnabled()) blink.start()
    }

    override fun onDetachedFromWindow() {
      blink.cancel()
      super.onDetachedFromWindow()
    }

    override fun onApplyWindowInsets(insets: WindowInsets): WindowInsets {
      layOut(insets)
      return super.onApplyWindowInsets(insets)
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
      layOut(rootWindowInsets)
    }

    private fun layOut(insets: WindowInsets?) {
      top = insets?.getInsetsIgnoringVisibility(WindowInsets.Type.statusBars() or WindowInsets.Type.displayCutout())?.top ?: 0
      line.layOut(width, height, insets)
      invalidate()
    }

    override fun onDraw(canvas: Canvas) {
      line.draw(canvas)
      painter.draw(canvas, text, Red.toArgb(), Color.WHITE, width / 2f, top.toFloat())
    }

    private companion object {
      const val BLINK_MS = 900L
      const val BLINK_MIN_ALPHA = 30
    }
  }
}
