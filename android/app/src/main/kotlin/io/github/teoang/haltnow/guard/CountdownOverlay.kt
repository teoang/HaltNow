package io.github.teoang.haltnow.guard

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.util.TypedValue
import android.view.Gravity
import android.view.RoundedCorner
import android.view.View
import android.view.WindowInsets
import android.view.WindowManager
import androidx.compose.ui.graphics.toArgb
import io.github.teoang.haltnow.R
import io.github.teoang.haltnow.core.AppState
import io.github.teoang.haltnow.core.MINUTE_MS
import io.github.teoang.haltnow.ui.components.Format
import io.github.teoang.haltnow.ui.theme.Red
import io.github.teoang.haltnow.ui.theme.limitPillColors

/**
 * A countdown pill over any app, shared by two modes:
 * - [Mode.EMERGENCY]: a blinking red line around the screen and a red pill with the seconds left.
 * - [Mode.LIMIT]: only the pill, in the app's accent tone, during the last minute of a time limit
 *   or of the stay chosen when opening an app.
 *
 * It only draws: every touch goes to the app underneath. The window exists only while a countdown
 * is shown, and takes itself away when the time is over, whatever else happens.
 */
class CountdownOverlay(private val context: Context, private val now: () -> Long) {

  enum class Mode { EMERGENCY, LIMIT }

  private data class Config(val mode: Mode, val endsAt: Long, val fill: Int, val text: Int)

  private val wm = context.getSystemService(WindowManager::class.java)
  private var endsAt = 0L

  internal var view: OverlayView? = null
    private set

  private val tick = Runnable { update() }

  /** Shows, updates or removes the overlay for [state] and an optional [limitEndsAt] timestamp. */
  fun sync(state: AppState, limitEndsAt: Long? = null) {
    val t = now()
    val emergency = state.emergency?.takeIf { state.inEmergency(t) }
    val config = when {
      emergency != null -> Config(Mode.EMERGENCY, emergency.endsAt, Red.toArgb(), Color.WHITE)
      limitEndsAt != null && limitEndsAt > t -> {
        val colors = limitPillColors(context, state.settings.theme)
        Config(Mode.LIMIT, limitEndsAt, colors.first, colors.second)
      }
      else -> return hide()
    }
    endsAt = config.endsAt
    val existing = view
    if (existing == null) {
      val v = OverlayView(context).apply { configure(config.mode, config.fill, config.text) }
      try {
        wm.addView(v, params())
        view = v
      } catch (_: Exception) {
        // The service is going away.
        return
      }
    } else {
      existing.configure(config.mode, config.fill, config.text)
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
    val left = endsAt - now()
    if (left <= 0) return hide()
    if (left > MINUTE_MS) {
      val minutes = (left + MINUTE_MS - 1) / MINUTE_MS
      v.text = timeLeft(Format.hoursMinutes(context, minutes * MINUTE_MS))
      v.postDelayed(tick, (left - 1) % MINUTE_MS + 1)
    } else {
      // Rounded up: it starts from the full duration, and 1 is the last one shown.
      v.text = timeLeft(context.getString(R.string.emergency_duration_value, ((left + 999) / 1000).toInt()))
      v.postDelayed(tick, (left - 1) % 1000 + 1)
    }
  }

  /** "14 m left", the same in both modes. */
  private fun timeLeft(time: String): String = context.getString(R.string.time_pill_left, time)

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

    var mode = Mode.EMERGENCY
      private set

    var text = ""
      set(value) {
        if (field == value) return
        field = value
        invalidate()
      }

    private val dp = resources.displayMetrics.density
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply {
      style = Paint.Style.STROKE
      strokeWidth = LINE_DP * dp
      color = Red.toArgb()
    }
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Red.toArgb() }
    private val label = Paint(Paint.ANTI_ALIAS_FLAG).apply {
      color = Color.WHITE
      textAlign = Paint.Align.CENTER
      textSize = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, 16f, resources.displayMetrics)
      typeface = resources.getFont(R.font.google_sans_flex)
      fontVariationSettings = "'wght' 600"
      // Digits of the same width: the pill doesn't wobble every second.
      fontFeatureSettings = "tnum"
    }
    private val outline = Path()
    private var top = 0

    /** Only the line blinks, slowly: the seconds in the pill stay easy to read. */
    private val blink = ValueAnimator.ofInt(255, BLINK_MIN_ALPHA).apply {
      duration = BLINK_MS
      repeatCount = ValueAnimator.INFINITE
      repeatMode = ValueAnimator.REVERSE
      addUpdateListener {
        line.alpha = it.animatedValue as Int
        invalidate()
      }
    }

    init { importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO }

    fun configure(mode: Mode, pillFill: Int, pillText: Int) {
      val changed = this.mode != mode || fill.color != pillFill || label.color != pillText
      this.mode = mode
      fill.color = pillFill
      label.color = pillText
      if (mode == Mode.EMERGENCY && isAttachedToWindow && ValueAnimator.areAnimatorsEnabled()) {
        if (!blink.isStarted) blink.start()
      } else {
        blink.cancel()
        line.alpha = 255
      }
      if (changed) invalidate()
    }

    override fun onAttachedToWindow() {
      super.onAttachedToWindow()
      // With animations off on the phone, the line stays still and solid.
      if (mode == Mode.EMERGENCY && ValueAnimator.areAnimatorsEnabled()) blink.start()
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
      val half = line.strokeWidth / 2
      // The line follows the corners of the screen itself.
      fun radius(position: Int) = ((insets?.getRoundedCorner(position)?.radius ?: 0) - half).coerceAtLeast(0f)
      val tl = radius(RoundedCorner.POSITION_TOP_LEFT)
      val tr = radius(RoundedCorner.POSITION_TOP_RIGHT)
      val br = radius(RoundedCorner.POSITION_BOTTOM_RIGHT)
      val bl = radius(RoundedCorner.POSITION_BOTTOM_LEFT)
      outline.reset()
      outline.addRoundRect(
        half, half, width - half, height - half,
        floatArrayOf(tl, tl, tr, tr, br, br, bl, bl),
        Path.Direction.CW,
      )
      invalidate()
    }

    override fun onDraw(canvas: Canvas) {
      if (mode == Mode.EMERGENCY) canvas.drawPath(outline, line)
      val m = label.fontMetrics
      val h = m.descent - m.ascent + 2 * 6 * dp
      val w = label.measureText(text) + 2 * 16 * dp
      val x = width / 2f
      val y = top + 6 * dp
      canvas.drawRoundRect(x - w / 2, y, x + w / 2, y + h, h / 2, h / 2, fill)
      canvas.drawText(text, x, y + 6 * dp - m.ascent, label)
    }

    private companion object {
      const val LINE_DP = 5f
      const val BLINK_MS = 900L
      const val BLINK_MIN_ALPHA = 30
    }
  }
}
