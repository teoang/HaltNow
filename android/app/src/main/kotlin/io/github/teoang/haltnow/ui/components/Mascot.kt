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
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.graphicsLayer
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

  val blob by path("M26 172Q14 48 100 34Q186 48 174 172Q172 190 156 184Q142 174 130 184Q116 196 101 184Q86 174 72 185Q58 195 46 184Q30 190 26 172Z")
  val blobShine by path("M46 92Q52 64 74 56")
  val fuzzyHair by path("M88 44Q84 22 70 18M100 42Q102 18 98 10M112 44Q120 26 134 24")
  val fuzzyArms by path("M32 122Q14 118 14 100M168 122Q186 118 186 100")
  val fuzzyBody by lazy { scallop(24, 0.055f, 100f, 110f, 76f, 12) }
  val halArms by path("M30 130Q12 134 12 152M170 130Q188 134 188 152")
  val halShine by path("M46 78Q48 48 74 42")
  val halLid by path("M53 80A47 47 0 0 1 147 80Z")
  val mochi by path("M12 142C12 96 50 78 100 78S188 96 188 142C188 172 158 184 100 184S12 172 12 142Z")
  val mochiShine by path("M30 134Q34 112 54 104")
}

/** A circle with [bumps] soft bumps: the shape of the corners, the scenes and Fuzzy's fur. */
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
  fun cheeks(y: Float, x1: Float, x2: Float) {
    drawOval(dark, Offset(x1 - 9f, y - 5.5f), Size(18f, 11f), alpha = 0.42f)
    drawOval(dark, Offset(x2 - 9f, y - 5.5f), Size(18f, 11f), alpha = 0.42f)
  }
  when (mascot) {
    Mascot.BLOB -> {
      drawPath(Shapes.blob, body)
      drawPath(Shapes.blobShine, Color.White, alpha = 0.45f, style = round(8f))
      eye(100f, 98f, 34f, mood, dark, look, awake)
      cheeks(134f, 54f, 146f)
      mouth(100f, 146f, mood, awake = awake)
    }
    Mascot.FUZZY -> {
      feet(180f, 74f, 126f)
      drawPath(Shapes.fuzzyHair, body, style = round(9f))
      drawPath(Shapes.fuzzyBody, body)
      drawPath(Shapes.fuzzyBody, body, style = round(4f))
      drawPath(Shapes.fuzzyArms, body, style = round(13f))
      eye(74f, 98f, 25f, mood, dark, look, awake)
      eye(125f, 100f, 20f, mood, dark, look, awake)
      cheeks(130f, 54f, 146f)
      mouth(100f, 136f, mood, teeth = true, awake = awake)
    }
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
    Mascot.MOCHI -> {
      feet(182f, 62f, 138f)
      drawCircle(body, 31f, Offset(62f, 76f))
      drawCircle(body, 31f, Offset(138f, 76f))
      drawPath(Shapes.mochi, body)
      drawPath(Shapes.mochiShine, Color.White, alpha = 0.5f, style = round(7f))
      eye(62f, 76f, 22f, mood, dark, look, awake)
      eye(138f, 76f, 22f, mood, dark, look, awake)
      cheeks(136f, 48f, 152f)
      mouth(100f, 132f, mood, 20f, awake = awake)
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

private fun DrawScope.eye(x: Float, y: Float, r: Float, mood: Mood, lid: Color, look: Offset, awake: Float) {
  if (mood == Mood.CALM && awake < 1f) {
    openingEye(x, y, r, awake, Ink, 6f) { eye(x, y, r, mood, lid, look, 1f) }
    return
  }
  if (mood == Mood.SLEEP || mood == Mood.HAPPY) {
    val d = if (mood == Mood.HAPPY) -1f else 1f
    curve(x - r * 0.8f, y, x, y + d * r * 1.1f, x + r * 0.8f, y, Ink, 6f)
    return
  }
  val pupil = Offset(x + look.x * r * 0.28f, y + look.y * r * 0.28f)
  drawCircle(Color.White, r, Offset(x, y))
  drawCircle(Ink, r * 0.58f, pupil)
  drawCircle(Color.White, r * 0.17f, pupil + Offset(r * 0.2f, -r * 0.22f))
  if (mood != Mood.GUARD) return
  // A half-closed lid: the slice of a slightly larger circle above the pupil.
  val big = r + 1.5f
  val half = 0.954f * big
  val edge = y - 0.3f * big
  drawArc(lid, 197.46f, 145.08f, useCenter = false, Offset(x - big, y - big), Size(big * 2, big * 2))
  drawLine(Ink, Offset(x - half, edge), Offset(x + half, edge), 4.5f, StrokeCap.Round)
}

private fun DrawScope.mouth(x: Float, y: Float, mood: Mood, w: Float = 14f, teeth: Boolean = false, awake: Float = 1f) {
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
      if (teeth) drawRoundRect(Color.White, Offset(x - 7f, y - 3f), Size(8f, 9f), CornerRadius(3f))
    }
    Mood.GUARD -> {
      curve(x - w, y + 4f, x, y - 3f, x + w, y + 4f, Ink, 4.5f)
      if (teeth) {
        tooth(x - w + 4f, y + 1f, 8.5f, 10f)
        tooth(x + w - 12.5f, y + 1f, 8.5f, 10f)
      }
    }
    Mood.CALM -> {
      curve(x - w, y, x, y + 13f, x + w, y, Ink, 4.5f)
      if (teeth) tooth(x + 3f, y + 4f, 8f, 9f)
    }
  }
}

private fun DrawScope.tooth(x: Float, y: Float, w: Float, h: Float) =
  drawPath(Path().apply { moveTo(x, y); lineTo(x + w / 2, y + h); lineTo(x + w, y); close() }, Color.White)
