package io.github.teoang.haltnow.guard

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.view.RoundedCorner
import android.view.View
import android.view.WindowInsets
import androidx.compose.ui.graphics.toArgb
import io.github.teoang.haltnow.ui.theme.Red

/** A red line around the whole screen, for a mode nobody should forget: Emergency mode, Diagnostic mode. */
internal class ScreenLine(dp: Float, lineColor: Int = Red.toArgb()) {
  val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
    style = Paint.Style.STROKE
    strokeWidth = LINE_DP * dp
    color = lineColor
  }
  private val outline = Path()

  /** The line follows the corners of the screen itself. */
  fun layOut(width: Int, height: Int, insets: WindowInsets?) {
    val half = paint.strokeWidth / 2
    val radii = CORNERS.flatMap { position ->
      val radius = ((insets?.getRoundedCorner(position)?.radius ?: 0) - half).coerceAtLeast(0f)
      listOf(radius, radius)
    }
    outline.reset()
    outline.addRoundRect(half, half, width - half, height - half, radii.toFloatArray(), Path.Direction.CW)
  }

  fun draw(canvas: Canvas) = canvas.drawPath(outline, paint)

  private companion object {
    const val LINE_DP = 5f
    val CORNERS = listOf(
      RoundedCorner.POSITION_TOP_LEFT, RoundedCorner.POSITION_TOP_RIGHT,
      RoundedCorner.POSITION_BOTTOM_RIGHT, RoundedCorner.POSITION_BOTTOM_LEFT,
    )
  }
}

/** Only the line, always still. */
internal class ScreenLineView(context: Context, color: Int = Red.toArgb()) : View(context) {
  private val line = ScreenLine(resources.displayMetrics.density, color)

  init { importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO }

  override fun onApplyWindowInsets(insets: WindowInsets): WindowInsets {
    line.layOut(width, height, insets)
    invalidate()
    return super.onApplyWindowInsets(insets)
  }

  override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) = line.layOut(w, h, rootWindowInsets)

  override fun onDraw(canvas: Canvas) = line.draw(canvas)
}
