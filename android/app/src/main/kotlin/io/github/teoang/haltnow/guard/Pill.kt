package io.github.teoang.haltnow.guard

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.util.TypedValue
import io.github.teoang.haltnow.R
import io.github.teoang.haltnow.core.MINUTE_MS
import io.github.teoang.haltnow.ui.components.Format

/**
 * A time that goes on by itself: left until [at], or used since then if it [countsUp].
 */
internal data class Pill(val at: Long, val countsUp: Boolean, val fill: Int, val color: Int) {

  fun isOver(now: Long) = !countsUp && at <= now

  /** "14 m left" and "9 s left", or "14 m today". */
  fun text(context: Context, now: Long): String {
    val left = at - now
    return when {
      countsUp -> context.getString(R.string.time_pill_used, Format.hoursMinutes(context, used(now)))
      left > MINUTE_MS -> context.getString(R.string.time_pill_left, Format.hoursMinutes(context, (left + MINUTE_MS - 1) / MINUTE_MS * MINUTE_MS))
      // Rounded up: it starts from the full duration, and 1 is the last one shown.
      else -> context.getString(R.string.time_pill_left, context.getString(R.string.emergency_duration_value, ((left + 999) / 1000).toInt()))
    }
  }

  /** In how long its text is another one, or it is over. */
  fun changesIn(now: Long): Long {
    val left = at - now
    return when {
      countsUp -> MINUTE_MS - used(now) % MINUTE_MS
      left > MINUTE_MS -> (left - 1) % MINUTE_MS + 1
      else -> (left - 1) % 1000 + 1
    }
  }

  private fun used(now: Long) = (now - at).coerceAtLeast(1)
}

/** Draws pills, all alike. */
internal class PillPainter(context: Context) {
  private val dp = context.resources.displayMetrics.density
  private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
  private val words = Paint(Paint.ANTI_ALIAS_FLAG).apply {
    textAlign = Paint.Align.CENTER
    textSize = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, 16f, context.resources.displayMetrics)
    typeface = context.resources.getFont(R.font.google_sans_flex)
    fontVariationSettings = "'wght' 600"
    // Digits of the same width: the pill doesn't wobble every second.
    fontFeatureSettings = "tnum"
  }

  /** The space above a pill, below what it must not touch. */
  val margin = 6 * dp
  val height = words.fontMetrics.let { it.descent - it.ascent } + 2 * 6 * dp

  /** Centered on [x], [margin] below [top]. */
  fun draw(canvas: Canvas, text: String, pillFill: Int, pillText: Int, x: Float, top: Float) {
    fill.color = pillFill
    words.color = pillText
    val w = words.measureText(text) + 2 * 16 * dp
    val y = top + margin
    canvas.drawRoundRect(x - w / 2, y, x + w / 2, y + height, height / 2, height / 2, fill)
    canvas.drawText(text, x, y + 6 * dp - words.fontMetrics.ascent, words)
  }
}
