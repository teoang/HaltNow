package io.github.teoang.haltnow.diagnostics

import android.accessibilityservice.AccessibilityService
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.TextUtils
import android.text.style.ForegroundColorSpan
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.View
import android.view.WindowInsets
import android.view.WindowManager
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.compose.ui.graphics.toArgb
import io.github.teoang.haltnow.R
import io.github.teoang.haltnow.guard.ScreenLineView
import io.github.teoang.haltnow.ui.theme.Red
import java.time.LocalTime
import java.time.format.DateTimeFormatter

/**
 * "DIAGNOSTIC MODE 14:02:10.4", above everything while Diagnostic mode is on: nobody forgets it, and
 * in a video of the screen it tells which lines of the log go with each frame. Below it, with
 * [details], what HaltNow sees and does right now ([PanelRow]). A red line goes
 * around the screen, like in Emergency mode but still. While paused all of it turns gray and stays, to
 * go on from there. Touches go through all of it but the buttons at the end of the banner, which have
 * a window of their own.
 */
internal class DiagnosticPanel(
  private val service: AccessibilityService,
  private val isPaused: Boolean,
  private val details: Boolean,
  private val onTurned: () -> Unit,
  private val onPause: () -> Unit,
  private val onPlay: () -> Unit,
  private val onStop: () -> Unit,
) {

  private val wm = service.getSystemService(WindowManager::class.java)
  private val dp = service.resources.displayMetrics.density
  private var root: View? = null
  private var line: View? = null
  private var buttons: View? = null
  private lateinit var banner: TextView
  private var list: TextView? = null
  private var shown = emptyList<String>()

  private val tick = object : Runnable {
    override fun run() {
      val v = root ?: return
      banner.text = service.getString(R.string.diagnostic_mode_clock, CLOCK.format(LocalTime.now()))
      list?.let { view ->
        val now = PanelRow.entries.map { DiagnosticLog.panel[it] ?: "–" }
        if (now != shown) view.text = lines(now)
        shown = now
      }
      v.postDelayed(this, TICK_MS)
    }
  }

  fun show() {
    if (root != null) return
    val bounds = wm.currentWindowMetrics
    val insets = bounds.windowInsets.getInsetsIgnoringVisibility(WindowInsets.Type.statusBars() or WindowInsets.Type.displayCutout())
    // Its size never changes, or each new text would be a change of the windows on screen for HaltNow.
    val width = minOf(bounds.bounds.width() - px(16), px(420))
    banner = text(12f).apply {
      gravity = Gravity.CENTER
      background = round(if (isPaused) PAUSED else BANNER)
      setPadding(px(12), px(3), px(if (isPaused) 2 * BUTTON else BUTTON), px(3))
      maxLines = 1
    }
    val column = object : LinearLayout(service) {
      private var wide = resources.configuration.screenWidthDp

      override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        if (newConfig.screenWidthDp != wide) onTurned()
        wide = newConfig.screenWidthDp
      }
    }.apply {
      orientation = LinearLayout.VERTICAL
      gravity = Gravity.CENTER_HORIZONTAL
      importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
      addView(banner, LinearLayout.LayoutParams(px(WIDTH), px(HEIGHT)))
    }
    if (isPaused) {
      banner.text = service.getString(R.string.diagnostic_mode_paused_banner)
      val view = text(11f).apply {
        gravity = Gravity.CENTER
        background = round(DETAILS)
        setPadding(px(12), px(4), px(12), px(4))
        setText(R.string.diagnostic_mode_paused_text)
      }
      column.addView(view, LinearLayout.LayoutParams(px(WIDTH), LinearLayout.LayoutParams.WRAP_CONTENT).apply { topMargin = px(3) })
    } else if (details) {
      val view = text(11f).apply {
        background = round(DETAILS)
        setPadding(px(12), px(6), px(12), px(6))
        setLines(LINES)
      }
      list = view
      column.addView(view, LinearLayout.LayoutParams(width, LinearLayout.LayoutParams.WRAP_CONTENT).apply { topMargin = px(3) })
    }
    val params = WindowManager.LayoutParams(
      if (details && !isPaused) width else WindowManager.LayoutParams.WRAP_CONTENT,
      WindowManager.LayoutParams.WRAP_CONTENT,
      WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
      WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
        WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
        WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
        WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
      PixelFormat.TRANSLUCENT,
    ).apply {
      gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
      y = insets.top + px(2)
      fitInsetsTypes = 0
      layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
      windowAnimations = 0
      title = "HaltNow diagnostic mode"
    }
    val around = if (isPaused) ScreenLineView(service, PAUSED) else ScreenLineView(service)
    val whole = WindowManager.LayoutParams().apply {
      copyFrom(params)
      this.width = WindowManager.LayoutParams.MATCH_PARENT
      height = WindowManager.LayoutParams.MATCH_PARENT
      y = 0
      title = "HaltNow diagnostic line"
    }
    val row = LinearLayout(service).apply {
      if (isPaused) {
        // Play is where Pause was: a double tap must not stop it.
        addView(button(R.drawable.ic_ui_stop, R.string.diagnostic_mode_stop, onStop))
        addView(button(R.drawable.ic_ui_play_arrow, R.string.diagnostic_mode_play, onPlay))
      } else {
        addView(button(R.drawable.ic_ui_pause, R.string.diagnostic_mode_pause, onPause))
      }
    }
    val end = WindowManager.LayoutParams().apply {
      copyFrom(params)
      flags = flags and WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE.inv()
      this.width = row.childCount * px(BUTTON)
      height = px(HEIGHT)
      x = (px(WIDTH) - this.width) / 2
      title = "HaltNow diagnostic buttons"
    }
    root = column
    // Nothing moves while paused.
    if (!isPaused) tick.run()
    try {
      wm.addView(around, whole)
      line = around
      wm.addView(column, params)
      wm.addView(row, end)
      buttons = row
    } catch (_: Exception) {
      // The service is going away.
      hide()
    }
  }

  fun hide() {
    root?.removeCallbacks(tick)
    root?.let(::remove)
    line?.let(::remove)
    // The next banner takes touches only once it's drawn: without these, the second tap of a double
    // tap would go to the app below. Here it does nothing, as what they do is already done.
    buttons?.let { old ->
      old.alpha = 0f
      if (!old.postDelayed({ remove(old) }, BUTTONS_STAY_MS)) remove(old)
    }
    root = null
    line = null
    buttons = null
  }

  private fun remove(v: View) {
    try {
      wm.removeViewImmediate(v)
    } catch (_: Exception) {}
  }

  private fun button(icon: Int, label: Int, onClick: () -> Unit) = ImageButton(service).apply {
    setImageResource(icon)
    setColorFilter(Color.WHITE)
    background = null
    scaleType = ImageView.ScaleType.FIT_CENTER
    setPadding(px(10), px(3), px(10), px(3))
    contentDescription = service.getString(label)
    setOnClickListener {
      it.performHapticFeedback(HapticFeedbackConstants.CONFIRM)
      onClick()
    }
    layoutParams = LinearLayout.LayoutParams(px(BUTTON), px(HEIGHT))
  }

  private fun text(sp: Float) = TextView(service).apply {
    textSize = sp
    setTextColor(Color.WHITE)
    typeface = resources.getFont(R.font.google_sans_flex)
    // Digits of the same width: the clock doesn't dance.
    fontFeatureSettings = "tnum"
    ellipsize = TextUtils.TruncateAt.END
  }

  private fun lines(rows: List<String>): CharSequence = SpannableStringBuilder().apply {
    fun add(text: String, color: Int?) {
      append(text)
      if (color != null) setSpan(ForegroundColorSpan(color), length - text.length, length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
    }
    PanelRow.entries.forEachIndexed { i, row ->
      if (i > 0) append("\n")
      add("${row.title}  ", TITLE)
      add(rows[i].substringBefore(ALERT), null)
      if (ALERT in rows[i]) add(ALERT + rows[i].substringAfter(ALERT), WRONG)
    }
  }

  private fun round(color: Int) = GradientDrawable().apply { setColor(color); cornerRadius = 14 * dp }

  private fun px(value: Int) = (value * dp).toInt()

  companion object {
    /** In a row, what follows is wrong. */
    const val ALERT = "⚠"
    private const val TICK_MS = 100L
    private const val BUTTONS_STAY_MS = 300L
    /** Of the banner, in dp, with its buttons at the end. */
    private const val WIDTH = 280
    private const val HEIGHT = 30
    private const val BUTTON = 48
    /** One for each row, and one more for a long reason. */
    private const val LINES = 5
    private val CLOCK: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm:ss.S")
    /** The red of the line and of Emergency mode, a little see-through. */
    private val BANNER = Red.copy(alpha = 0.9f).toArgb()
    private val PAUSED = Color.argb(235, 95, 95, 95)
    private val DETAILS = Color.argb(190, 20, 20, 20)
    private val TITLE = Color.rgb(160, 160, 160)
    private val WRONG = Color.rgb(255, 180, 90)
  }
}
