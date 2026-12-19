package io.github.teoang.haltnow.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** Hal, the mascot: a soft padlock with the icon's wavy shape. */
enum class HalMood { NEUTRAL, WAITING, PROUD }

private val Purple = Color(0xFF4F378A)
private val Lilac = Color(0xFFE9DDFF)
private val Ink = Color(0xFF2B2141)
private val Cheek = Color(0xCCFFB1C8)

/** Body outline on a 200×200 canvas: 12 soft bumps around (100, 128). */
private fun bodyPath(): Path = Path().apply {
  val steps = 240
  for (i in 0..steps) {
    val t = 2 * PI * i / steps
    val r = 1 + 0.055 * cos(12 * t)
    val x = (100 + 60 * r * cos(t)).toFloat()
    val y = (128 + 52 * r * sin(t)).toFloat()
    if (i == 0) moveTo(x, y) else lineTo(x, y)
  }
  close()
}

@Composable
fun Hal(mood: HalMood, modifier: Modifier = Modifier, size: Dp = 160.dp, description: String? = null) {
  val body = remember { bodyPath() }
  Canvas(
    modifier
      .size(size)
      .semantics { if (description != null) contentDescription = description },
  ) {
    scale(this.size.width / 200f, this.size.height / 200f, pivot = Offset.Zero) {
      drawHal(body, mood)
    }
  }
}

private fun DrawScope.drawHal(body: Path, mood: HalMood) {
  // Shackle
  val shackle = Path().apply {
    moveTo(70f, 92f); lineTo(70f, 66f)
    arcTo(Rect(70f, 36f, 130f, 96f), 180f, 180f, false)
    lineTo(130f, 92f)
  }
  drawPath(shackle, Purple, style = Stroke(14f, cap = StrokeCap.Round))
  drawPath(body, Lilac)
  // Arms
  val arms = Path().apply {
    moveTo(48f, 160f); quadraticTo(34f, 164f, 36f, 150f)
    moveTo(152f, 160f); quadraticTo(166f, 164f, 164f, 150f)
  }
  drawPath(arms, Purple, style = Stroke(7f, cap = StrokeCap.Round))
  // Cheeks
  drawOval(Cheek, Offset(63f, 134f), Size(14f, 8f))
  drawOval(Cheek, Offset(123f, 134f), Size(14f, 8f))
  val line = Stroke(3.5f, cap = StrokeCap.Round)
  when (mood) {
    HalMood.NEUTRAL -> {
      drawOval(Ink, Offset(76f, 114f), Size(12f, 16f))
      drawOval(Ink, Offset(112f, 114f), Size(12f, 16f))
      drawCircle(Color.White, 2f, Offset(84f, 119f))
      drawCircle(Color.White, 2f, Offset(120f, 119f))
      drawPath(Path().apply { moveTo(92f, 146f); quadraticTo(100f, 153f, 108f, 146f) }, Ink, style = Stroke(3f, cap = StrokeCap.Round))
    }
    HalMood.WAITING -> {
      drawPath(Path().apply {
        moveTo(75f, 122f); quadraticTo(82f, 128f, 89f, 122f)
        moveTo(111f, 122f); quadraticTo(118f, 128f, 125f, 122f)
      }, Ink, style = line)
      drawLine(Ink, Offset(94f, 148f), Offset(106f, 148f), 3f, StrokeCap.Round)
    }
    HalMood.PROUD -> {
      drawPath(Path().apply {
        moveTo(75f, 124f); quadraticTo(82f, 115f, 89f, 124f)
        moveTo(111f, 124f); quadraticTo(118f, 115f, 125f, 124f)
      }, Ink, style = line)
      drawPath(Path().apply { moveTo(90f, 146f); quadraticTo(100f, 158f, 110f, 146f); close() }, Ink)
    }
  }
}
