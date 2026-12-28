package io.github.teoang.haltnow.ui.components

import android.graphics.Bitmap
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import io.github.teoang.haltnow.core.Mascot
import io.github.teoang.haltnow.ui.theme.LocalHaltColors
import io.github.teoang.haltnow.ui.theme.MascotTone
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin

/** [CALM] while something blocks, [SLEEP] when nothing does, [GUARD] on block screens, [HAPPY] when done. */
enum class Mood { CALM, SLEEP, GUARD, HAPPY }

/**
 * A mascot waking up: [awake] goes from 0, asleep, to 1, [Mood.CALM]; [air] is how full its lungs
 * are, 0 to 1. Both are read only while drawing.
 */
class Breath(val awake: () -> Float, val air: () -> Float)

/**
 * One of the four mascots, drawn on a 200×200 canvas. It moves only when it appears ([enter]: it
 * rises from below) and when its mood changes (a small nod), then it stays still: nothing is
 * drawn again. With Android's animations off it doesn't move at all.
 *
 * [look] is where its eyes point, from -1 to 1 on both axes.
 */
@Composable
fun MascotImage(
  mascot: Mascot,
  mood: Mood,
  modifier: Modifier = Modifier,
  size: Dp = 128.dp,
  look: Offset = Offset.Zero,
  tone: MascotTone = LocalHaltColors.current.mascots.getValue(mascot),
  enter: Boolean = true,
  breath: Breath? = null,
) {
  val rise = remember { Animatable(if (enter) 1f else 0f) }
  val nod = remember { Animatable(0f) }
  var face by remember { mutableStateOf(mood) }
  LaunchedEffect(Unit) { rise.animateTo(0f, spring(dampingRatio = 0.62f, stiffness = Spring.StiffnessMediumLow)) }
  LaunchedEffect(mood) {
    if (face == mood) return@LaunchedEffect
    nod.animateTo(1f, tween(110))
    face = mood
    nod.animateTo(0f, spring(dampingRatio = 0.5f, stiffness = Spring.StiffnessMedium))
  }
  val shown = face
  Spacer(
    modifier
      .size(size)
      // Read in the layer: a frame of the entrance never recomposes or measures anything.
      .graphicsLayer {
        translationY = rise.value * this.size.height * 0.45f
        val air = breath?.air?.invoke() ?: 0f
        scaleY = 1f - nod.value * 0.08f + air * 0.045f
        scaleX = 1f + nod.value * 0.04f - air * 0.014f
        transformOrigin = TransformOrigin(0.5f, 1f)
      }
      .drawBehind {
        scale(this.size.width / 200f, this.size.height / 200f, pivot = Offset.Zero) {
          drawMascot(mascot, shown, tone, look, breath?.awake?.invoke() ?: 1f)
        }
      },
  )
}

/** The mascot as a picture [px] wide, for a notification. */
fun mascotBitmap(mascot: Mascot, mood: Mood, tone: MascotTone, px: Int, look: Offset = Offset.Zero): Bitmap =
  bitmap(px) { drawMascot(mascot, mood, tone, look) }

/** A check in a circle [px] wide, for a notification. */
fun checkBitmap(circle: Color, check: Color, px: Int): Bitmap = bitmap(px) {
  drawCircle(circle, 100f, Offset(100f, 100f))
  drawPath(Path().apply { moveTo(58f, 104f); lineTo(88f, 134f); lineTo(144f, 72f) }, check, style = round(20f))
}

private fun bitmap(px: Int, draw: DrawScope.() -> Unit): Bitmap {
  val image = ImageBitmap(px, px)
  CanvasDrawScope().draw(Density(1f), LayoutDirection.Ltr, Canvas(image), Size(px.toFloat(), px.toFloat())) {
    scale(px / 200f, px / 200f, pivot = Offset.Zero) { draw() }
  }
  return image.asAndroidBitmap()
}

private val Ink = Color(0xFF141A12)

/** Parsed once, on first use, and shared by every mascot; the notification may draw it off the main thread. */
private object Shapes {
  private fun path(d: String): Lazy<Path> = lazy { PathParser().parsePathString(d).toPath() }
  private fun roundRect(l: Float, t: Float, r: Float, b: Float, cr: Float): Lazy<Path> = lazy {
    Path().apply { addRoundRect(RoundRect(l, t, r, b, cr, cr)) }
  }

  val halArms by path("M30 130Q12 134 12 152M170 130Q188 134 188 152")
  val halShine by path("M46 78Q48 48 74 42")
  val halLid by path("M53 80A47 47 0 0 1 147 80Z")

  val pipArms by path("M28 130Q12 134 14 150M172 130Q188 134 186 150")
  val pipShine by path("M46 38Q56 33 78 33")
  val pipScreenShine by path("M57 65Q60 58 70 57")
  val pipScreenClip by roundRect(50f, 52f, 150f, 122f, 19f)

  val voltArms by path("M28 130Q12 134 12 152M172 130Q188 134 188 152")
  val voltShine by path("M48 64Q54 38 82 34")
  val voltVisorShine by path("M58 84Q66 80 80 80")
  val voltBezelClip by roundRect(40f, 70f, 160f, 122f, 26f)
  val voltVisorClip by roundRect(47f, 77f, 153f, 115f, 19f)

  val novaShine by path("M50 62Q62 46 86 44")
  val novaVisorShine by path("M60 90Q65 80 78 78")
  val novaVisorClip by roundRect(48f, 72f, 152f, 138f, 33f)
}

/** A circle with [bumps] soft bumps: the shape of the corners and the scenes. */
fun scallop(bumps: Int, depth: Float, cx: Float, cy: Float, radius: Float, stepsPerBump: Int = 14): Path = Path().apply {
  val steps = bumps * stepsPerBump
  for (i in 0 until steps) {
    val t = 2 * PI * i / steps
    val r = radius * (1 - depth + depth * cos(bumps * t))
    val x = (cx + r * cos(t - PI / 2)).toFloat()
    val y = (cy + r * sin(t - PI / 2)).toFloat()
    if (i == 0) moveTo(x, y) else lineTo(x, y)
  }
  close()
}

private fun round(width: Float) = Stroke(width, cap = StrokeCap.Round, join = StrokeJoin.Round)

/** [awake] under 1 is a calm mascot still waking up. */
private fun DrawScope.drawMascot(mascot: Mascot, mood: Mood, tone: MascotTone, look: Offset, awake: Float = 1f) {
  val (body, dark, accent) = tone
  fun feet(y: Float, x1: Float, x2: Float) {
    drawOval(dark, Offset(x1 - 17f, y - 10f), Size(34f, 20f))
    drawOval(dark, Offset(x2 - 17f, y - 10f), Size(34f, 20f))
  }
  when (mascot) {
    Mascot.HAL -> {
      feet(184f, 72f, 128f)
      drawPath(Shapes.halArms, dark, style = round(12f))
      drawRoundRect(body, Offset(28f, 22f), Size(144f, 162f), CornerRadius(56f))
      drawPath(Shapes.halShine, Color.White, alpha = 0.4f, style = round(8f))
      drawCircle(dark, 46f, Offset(100f, 92f))
      drawCircle(Ink, 38f, Offset(100f, 92f))
      if (mood == Mood.SLEEP || mood == Mood.HAPPY) {
        val d = if (mood == Mood.HAPPY) -1f else 1f
        curve(78f, 92f - d * 5f, 100f, 92f + d * 22f, 122f, 92f - d * 5f, accent, 7f)
      } else if (awake < 1f) {
        openingEye(100f, 92f, 23f, awake, if (awake > 0.04f) dark else accent, 6.5f) {
          drawCircle(body, 24f, Offset(100f, 92f))
          drawCircle(accent, 15f, Offset(100f, 92f))
          drawCircle(Color.White, 6.5f, Offset(100f, 92f))
        }
      } else {
        val lens = Offset(100f + look.x * 5f, 92f + look.y * 5f)
        drawCircle(body, 23f, lens)
        drawCircle(accent, 15f, lens)
        drawCircle(Color.White, 6.5f, lens)
        if (mood == Mood.GUARD) {
          drawPath(Shapes.halLid, dark)
          drawLine(Ink, Offset(53f, 80f), Offset(147f, 80f), 5f, StrokeCap.Round)
        } else {
          curve(74f + look.x * 2f, 80f, 79f, 68f, 90f, 64f, Color.White.copy(alpha = 0.75f), 5f)
        }
      }
      mouth(100f, 156f, mood, 12f, awake = awake)
    }

    Mascot.PIP -> {
      feet(184f, 70f, 130f)
      drawPath(Shapes.pipArms, dark, style = round(12f))
      drawRoundRect(body, Offset(28f, 26f), Size(144f, 156f), CornerRadius(38f))
      drawPath(Shapes.pipShine, Color.White, alpha = 0.42f, style = round(6.5f))
      drawRoundRect(dark, Offset(44f, 46f), Size(112f, 82f), CornerRadius(24f))
      drawRoundRect(Ink, Offset(50f, 52f), Size(100f, 70f), CornerRadius(19f))
      val dx = look.x * 5.5f
      val dy = look.y * 4f
      clipPath(Shapes.pipScreenClip) {
        drawPath(Shapes.pipScreenShine, Color.White, alpha = 0.22f, style = round(3.5f))
        when {
          mood == Mood.SLEEP -> {
            val dim = accent.copy(alpha = 0.72f)
            curve(66f, 82f, 77f, 92f, 88f, 82f, dim, 5.5f)
            curve(112f, 82f, 123f, 92f, 134f, 82f, dim, 5.5f)
            drawCircle(accent.copy(alpha = 0.65f), 4f, Offset(100f, 106f))
          }
          mood == Mood.HAPPY -> {
            curve(66f, 86f, 77f, 70f, 88f, 86f, accent, 6.5f)
            curve(112f, 86f, 123f, 70f, 134f, 86f, accent, 6.5f)
            curve(86f, 100f, 100f, 114f, 114f, 100f, accent, 5f)
          }
          mood == Mood.CALM && awake < 1f -> {
            if (awake < 0.28f) {
              val t = awake / 0.28f
              val half = 11f - 3f * t
              val drop = 10f * (1f - t)
              val col = accent.copy(alpha = 0.72f + 0.28f * t)
              curve(77f - half, 82f, 77f, 82f + drop, 77f + half, 82f, col, 5.5f)
              curve(123f - half, 82f, 123f, 82f + drop, 123f + half, 82f, col, 5.5f)
            } else {
              val t = ((awake - 0.28f) / 0.72f).coerceIn(0f, 1f)
              val w = 16f - 2f * t
              val h = 5.5f + 18.5f * t
              val r = minOf(w, h) / 2f
              drawRoundRect(accent, Offset(77f - w / 2f, 82f - h / 2f), Size(w, h), CornerRadius(r))
              drawRoundRect(accent, Offset(123f - w / 2f, 82f - h / 2f), Size(w, h), CornerRadius(r))
              val glint = ((t - 0.45f) / 0.55f).coerceIn(0f, 1f)
              if (glint > 0f) {
                drawCircle(Color.White.copy(alpha = glint), 3.2f * glint, Offset(79f, 76f))
                drawCircle(Color.White.copy(alpha = glint), 3.2f * glint, Offset(125f, 76f))
              }
            }
            val asleep = 1f - (awake / 0.35f).coerceIn(0f, 1f)
            val smile = ((awake - 0.3f) / 0.35f).coerceIn(0f, 1f)
            if (asleep > 0f) drawCircle(accent.copy(alpha = 0.65f * asleep), 4f * asleep, Offset(100f, 106f))
            if (smile > 0f) curve(100f - 11f * smile, 103f, 100f, 103f + 9f * smile, 100f + 11f * smile, 103f, accent, 4.5f)
          }
          mood == Mood.GUARD -> {
            val brow = Path().apply {
              moveTo(64f + dx, 73f + dy); lineTo(100f + dx, 84f + dy); lineTo(136f + dx, 73f + dy)
              lineTo(136f + dx, 98f + dy); lineTo(64f + dx, 98f + dy); close()
            }
            clipPath(brow) {
              drawRoundRect(accent, Offset(66f + dx, 73f + dy), Size(22f, 21f), CornerRadius(4f))
              drawRoundRect(accent, Offset(112f + dx, 73f + dy), Size(22f, 21f), CornerRadius(4f))
            }
            drawLine(accent, Offset(88f + dx * 0.5f, 108f + dy * 0.5f), Offset(112f + dx * 0.5f, 108f + dy * 0.5f), 4.5f, StrokeCap.Round)
          }
          else -> {
            drawRoundRect(accent, Offset(70f + dx, 70f + dy), Size(14f, 24f), CornerRadius(7f))
            drawRoundRect(accent, Offset(116f + dx, 70f + dy), Size(14f, 24f), CornerRadius(7f))
            drawCircle(Color.White, 3.2f, Offset(79f + dx, 76f + dy))
            drawCircle(Color.White, 3.2f, Offset(125f + dx, 76f + dy))
            curve(89f + dx * 0.5f, 103f + dy * 0.5f, 100f + dx * 0.5f, 112f + dy * 0.5f, 111f + dx * 0.5f, 103f + dy * 0.5f, accent, 4.5f)
          }
        }
      }
      drawLine(dark, Offset(56f, 152f), Offset(78f, 152f), 7f, StrokeCap.Round)
      drawLine(dark, Offset(67f, 141f), Offset(67f, 163f), 7f, StrokeCap.Round)
      drawCircle(dark, 6.5f, Offset(124f, 156f))
      val led = if (mood == Mood.SLEEP) lerp(dark, accent, 0.35f) else lerp(lerp(dark, accent, 0.35f), accent, awake)
      drawCircle(led, 6.5f, Offset(143f, 148f))
    }

    Mascot.VOLT -> {
      feet(184f, 72f, 128f)
      drawPath(Shapes.voltArms, dark, style = round(12f))
      drawRoundRect(body, Offset(30f, 22f), Size(140f, 160f), CornerRadius(64f))
      drawPath(Shapes.voltShine, Color.White, alpha = 0.4f, style = round(8f))
      drawRoundRect(dark, Offset(40f, 70f), Size(120f, 52f), CornerRadius(26f))
      drawRoundRect(Ink, Offset(47f, 77f), Size(106f, 38f), CornerRadius(19f))
      clipPath(Shapes.voltVisorClip) {
        when {
          mood == Mood.SLEEP -> drawLine(accent.copy(alpha = 0.6f), Offset(76f, 96f), Offset(124f, 96f), 5.5f, StrokeCap.Round)
          mood == Mood.HAPPY -> curve(72f, 102f, 100f, 78f, 128f, 102f, accent, 8f)
          mood == Mood.CALM && awake < 1f -> {
            val rest = 1f - (awake / 0.45f).coerceIn(0f, 1f)
            if (rest > 0f) {
              val half = 24f * rest
              drawLine(accent.copy(alpha = 0.6f * rest), Offset(100f - half, 96f), Offset(100f + half, 96f), 5.5f, StrokeCap.Round)
            }
            val t = ((awake - 0.15f) / 0.85f).coerceIn(0f, 1f)
            if (t > 0f) {
              drawLine(accent.copy(alpha = 0.28f * t), Offset(62f, 96f), Offset(74f, 96f), 4f, StrokeCap.Round)
              drawLine(accent.copy(alpha = 0.28f * t), Offset(126f, 96f), Offset(138f, 96f), 4f, StrokeCap.Round)
              drawCircle(body, 15f * t, Offset(100f, 96f))
              drawCircle(accent, 10f * t, Offset(100f, 96f))
              drawCircle(Color.White, 4.5f * t, Offset(100f, 96f))
            }
          }
          mood == Mood.GUARD -> {
            drawRoundRect(body.copy(alpha = 0.6f), Offset(56f, 91f), Size(88f, 14f), CornerRadius(7f))
            drawRoundRect(accent, Offset(62f, 94f), Size(76f, 8f), CornerRadius(4f))
            drawRoundRect(Color.White, Offset(82f + look.x * 10f, 96f), Size(36f, 4f), CornerRadius(2f))
          }
          else -> {
            val orb = Offset(100f + look.x * 14f, 96f + look.y * 3f)
            drawLine(accent.copy(alpha = 0.28f), Offset(62f, 96f), Offset(74f, 96f), 4f, StrokeCap.Round)
            drawLine(accent.copy(alpha = 0.28f), Offset(126f, 96f), Offset(138f, 96f), 4f, StrokeCap.Round)
            drawCircle(body, 15f, orb)
            drawCircle(accent, 10f, orb)
            drawCircle(Color.White, 4.5f, orb)
            drawPath(Shapes.voltVisorShine, Color.White, alpha = 0.28f, style = round(3.5f))
          }
        }
      }
      if (mood == Mood.GUARD) {
        clipPath(Shapes.voltBezelClip) { drawRect(dark, Offset(40f, 70f), Size(120f, 21f)) }
        drawLine(Ink, Offset(44f, 91f), Offset(156f, 91f), 5f, StrokeCap.Round)
      }
      mouth(100f, 152f, mood, 12f, awake = awake)
    }

    Mascot.NOVA -> {
      feet(184f, 74f, 126f)
      drawLine(dark, Offset(100f, 38f), Offset(100f, 18f), 7f, StrokeCap.Round)
      drawCircle(dark, 10f, Offset(100f, 15f))
      val tip = if (mood == Mood.SLEEP) body.copy(alpha = 0.55f) else lerp(body.copy(alpha = 0.55f), accent, awake)
      drawCircle(tip, 5.5f, Offset(100f, 15f))
      if (mood != Mood.SLEEP && awake > 0.5f) drawCircle(Color.White, 2f * ((awake - 0.5f) * 2f), Offset(101.5f, 13.5f))
      rotate(-14f, pivot = Offset(20f, 128f)) { drawOval(dark, Offset(10f, 108f), Size(20f, 42f)) }
      rotate(14f, pivot = Offset(180f, 128f)) { drawOval(dark, Offset(170f, 108f), Size(20f, 42f)) }
      drawRoundRect(body, Offset(30f, 36f), Size(140f, 146f), CornerRadius(68f))
      drawPath(Shapes.novaShine, Color.White, alpha = 0.42f, style = round(6.5f))
      drawRoundRect(dark, Offset(42f, 66f), Size(116f, 78f), CornerRadius(39f))
      drawRoundRect(Ink, Offset(48f, 72f), Size(104f, 66f), CornerRadius(33f))
      val dx = look.x * 6f
      val dy = look.y * 4.5f
      clipPath(Shapes.novaVisorClip) {
        drawPath(Shapes.novaVisorShine, Color.White, alpha = 0.26f, style = round(4f))
        when {
          mood == Mood.SLEEP -> {
            val dim = accent.copy(alpha = 0.65f)
            curve(66f, 104f, 78f, 114f, 90f, 104f, dim, 6f)
            curve(110f, 104f, 122f, 114f, 134f, 104f, dim, 6f)
          }
          mood == Mood.HAPPY -> {
            curve(64f, 108f, 78f, 88f, 92f, 108f, accent, 8f)
            curve(108f, 108f, 122f, 88f, 136f, 108f, accent, 8f)
          }
          mood == Mood.CALM && awake < 1f -> {
            if (awake < 0.25f) {
              val t = awake / 0.25f
              val half = 12f - 1f * t
              val drop = 10f * (1f - t)
              val col = accent.copy(alpha = 0.65f + 0.35f * t)
              curve(78f - half, 104f, 78f, 104f + drop, 78f + half, 104f, col, 6f)
              curve(122f - half, 104f, 122f, 104f + drop, 122f + half, 104f, col, 6f)
            } else {
              val t = ((awake - 0.25f) / 0.75f).coerceIn(0f, 1f)
              val h = 6f + 22f * t
              drawOval(accent, Offset(67f, 104f - h / 2f), Size(22f, h))
              drawOval(accent, Offset(111f, 104f - h / 2f), Size(22f, h))
              val glint = ((t - 0.45f) / 0.55f).coerceIn(0f, 1f)
              if (glint > 0f) {
                drawCircle(Color.White.copy(alpha = glint), 4f * glint, Offset(81f, 97f))
                drawCircle(Color.White.copy(alpha = glint), 4f * glint, Offset(125f, 97f))
              }
            }
          }
          mood == Mood.GUARD -> {
            val visorCut = Path().apply {
              moveTo(62f + dx, 94f + dy); lineTo(100f + dx, 104f + dy); lineTo(138f + dx, 94f + dy)
              lineTo(138f + dx, 126f + dy); lineTo(62f + dx, 126f + dy); close()
            }
            clipPath(visorCut) {
              drawOval(accent, Offset(67f + dx, 90f + dy), Size(22f, 28f))
              drawOval(accent, Offset(111f + dx, 90f + dy), Size(22f, 28f))
            }
          }
          else -> {
            drawOval(accent, Offset(67f + dx, 90f + dy), Size(22f, 28f))
            drawOval(accent, Offset(111f + dx, 90f + dy), Size(22f, 28f))
            drawCircle(Color.White, 4f, Offset(81f + dx, 97f + dy))
            drawCircle(Color.White, 4f, Offset(125f + dx, 97f + dy))
          }
        }
      }
      drawLine(dark.copy(alpha = 0.5f), Offset(88f, 160f), Offset(112f, 160f), 5f, StrokeCap.Round)
    }
  }
}

private fun DrawScope.curve(x0: Float, y0: Float, cx: Float, cy: Float, x1: Float, y1: Float, color: Color, width: Float) =
  drawPath(Path().apply { moveTo(x0, y0); quadraticTo(cx, cy, x1, y1) }, color, style = round(width))

/** An eye from the sleeping curve ([awake] 0) to the whole circle (1), with [inside] behind the lids. */
private fun DrawScope.openingEye(x: Float, y: Float, r: Float, awake: Float, lash: Color, width: Float, inside: DrawScope.() -> Unit) {
  fun mix(from: Float, to: Float, t: Float = awake) = from + (to - from) * t
  val w = mix(0.8f, 1f) * r
  // The upper lid is quicker, or the eye would look square halfway.
  val up = mix(0.55f, -1f, awake.pow(0.55f)) * r
  val low = mix(0.55f, 1f) * r
  val a = mix(0.3f, 0.5523f)
  val b = mix(0.55f, 0.5523f)
  fun Path.half(v: Float, side: Float) {
    cubicTo(x - side * w, y + a * v, x - side * b * w, y + v, x, y + v)
    cubicTo(x + side * b * w, y + v, x + side * w, y + a * v, x + side * w, y)
  }
  if (awake > 0.01f) clipPath(Path().apply { moveTo(x - w, y); half(up, 1f); half(low, -1f); close() }) { inside() }
  val alpha = 1f - ((awake - 0.72f) / 0.28f).coerceIn(0f, 1f)
  drawPath(Path().apply { moveTo(x - w, y); half(up, 1f) }, lash, alpha = alpha, style = round(width))
}

private fun DrawScope.mouth(x: Float, y: Float, mood: Mood, w: Float = 14f, awake: Float = 1f) {
  if (mood == Mood.CALM && awake < 1f) {
    val asleep = 1f - (awake / 0.35f).coerceIn(0f, 1f)
    val smile = ((awake - 0.3f) / 0.3f).coerceIn(0f, 1f)
    if (asleep > 0f) drawOval(Ink, Offset(x - 5f * asleep, y + 3f - 6f * asleep), Size(10f * asleep, 12f * asleep))
    if (smile > 0f) curve(x - w * smile, y, x, y + 13f * smile, x + w * smile, y, Ink, 4.5f)
    return
  }
  when (mood) {
    Mood.SLEEP -> drawOval(Ink, Offset(x - 5f, y - 3f), Size(10f, 12f))
    Mood.HAPPY -> {
      val open = Path().apply {
        moveTo(x - w, y - 3f); lineTo(x + w, y - 3f)
        quadraticTo(x + w - 1f, y + 17f, x, y + 17f)
        quadraticTo(x - w + 1f, y + 17f, x - w, y - 3f)
        close()
      }
      drawPath(open, Ink)
      drawPath(open, Ink, style = round(3f))
    }
    Mood.GUARD -> curve(x - w, y + 4f, x, y - 3f, x + w, y + 4f, Ink, 4.5f)
    Mood.CALM -> curve(x - w, y, x, y + 13f, x + w, y, Ink, 4.5f)
  }
}
