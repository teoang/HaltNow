package io.github.teoang.haltnow.ui.onboarding

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.teoang.haltnow.core.Mascot
import io.github.teoang.haltnow.ui.components.MascotImage
import io.github.teoang.haltnow.ui.components.Mood
import io.github.teoang.haltnow.ui.components.scallop
import io.github.teoang.haltnow.ui.theme.HaltColors
import io.github.teoang.haltnow.ui.theme.LocalHaltColors
import io.github.teoang.haltnow.ui.theme.MascotTone
import io.github.teoang.haltnow.ui.theme.SceneColors
import kotlin.math.min

/**
 * The picture above a page of the first run. Only a picture: nothing in it looks like something
 * to tap. Drawn on a canvas 412 wide and [height] tall, standing on the page's sheet.
 */
internal class Scene(
  val height: Int,
  val colors: (HaltColors) -> SceneColors,
  val content: @Composable (halt: HaltColors, colors: SceneColors) -> Unit,
)

@Composable
internal fun SceneBox(scene: Scene, modifier: Modifier = Modifier) {
  val halt = LocalHaltColors.current
  val colors = scene.colors(halt)
  BoxWithConstraints(modifier.fillMaxSize().clipToBounds()) {
    val fit = min(maxWidth.value / 412f, maxHeight.value / scene.height).coerceIn(0.2f, 1.25f)
    Box(
      Modifier.fillMaxSize().wrapContentSize(Alignment.BottomCenter, unbounded = true)
        .requiredSize(412.dp, scene.height.dp)
        .graphicsLayer { scaleX = fit; scaleY = fit; transformOrigin = TransformOrigin(0.5f, 1f) }
        .drawWithCache {
          val h = scene.height * density
          val r = min(scene.height * 0.42f, 230f) * density
          val shape = scallop(13, 12f * density / r, size.width / 2, h * 0.62f, r)
          onDrawBehind { drawPath(shape, colors.shape) }
        },
    ) { scene.content(halt, colors) }
  }
}

@Composable
private fun Placed(mascot: Mascot, mood: Mood, x: Int, y: Int, size: Int, lookX: Double = 0.0, lookY: Double = 0.0, tone: MascotTone = LocalHaltColors.current.mascots.getValue(mascot)) =
  MascotImage(mascot, mood, Modifier.offset(x.dp, y.dp), size.dp, Offset(lookX.toFloat(), lookY.toFloat()), tone)

/** A drawing on a [w]×[h] canvas, [width] dp wide, turned by [turn] degrees. */
@Composable
private fun Picture(x: Int, y: Int, width: Int, w: Float, h: Float, turn: Float = 0f, vararg shapes: Shape) {
  Spacer(
    Modifier.offset(x.dp, y.dp).size(width.dp, (width * h / w).dp).graphicsLayer { rotationZ = turn }.drawWithCache {
      val parsed = shapes.map { it to PathParser().parsePathString(it.path).toPath() }
      onDrawBehind {
        scale(size.width / w, size.width / w, Offset.Zero) { parsed.forEach { (s, p) -> draw(s, p) } }
      }
    },
  )
}

/** One path: filled, and outlined when [line] has a width. */
private class Shape(val path: String, val fill: Color?, val stroke: Color? = null, val line: Float = 0f)

private fun DrawScope.draw(s: Shape, p: Path) {
  s.fill?.let { drawPath(p, it, style = Fill) }
  s.stroke?.let { drawPath(p, it, style = Stroke(s.line, cap = StrokeCap.Round, join = StrokeJoin.Round)) }
}

@Composable
private fun Hourglass(x: Int, y: Int, width: Int, turn: Float, line: Color, glass: Color) = Picture(
  x, y, width, 100f, 130f, turn,
  Shape("M12 8H88M12 122H88", null, line, 12f),
  Shape("M22 14C22 48 44 50 44 65S22 82 22 116H78C78 82 56 80 56 65S78 48 78 14Z", glass, line, 7f),
  Shape("M34 34C38 48 50 54 50 64V88C38 94 32 104 31 110H69C68 104 62 94 50 88V64C50 54 62 48 66 34Z", line),
)

private val Primary: (HaltColors) -> SceneColors = { it.scenePrimary }
private val Tertiary: (HaltColors) -> SceneColors = { it.sceneTertiary }
private val Warm: (HaltColors) -> SceneColors = { it.sceneWarm }
private val Neutral: (HaltColors) -> SceneColors = { it.sceneNeutral }

/** A giant hourglass between Pip and Volt: time you keep. */
internal val FeaturesScene = Scene(566, Tertiary) { halt, c ->
  Hourglass(131, 128, 150, -8f, c.content, halt.card)
  Placed(Mascot.VOLT, Mood.HAPPY, 196, 320, 236)
  Placed(Mascot.PIP, Mood.HAPPY, -22, 298, 262)
}

internal val LanguageScene = Scene(446, Warm) { halt, _ ->
  Picture(
    128, 102, 252, 240f, 130f, 0f,
    Shape("M34 4H206A30 30 0 0 1 236 34V72A30 30 0 0 1 206 102H92L58 128 62 102H34A30 30 0 0 1 4 72V34A30 30 0 0 1 34 4Z", halt.blocking),
  )
  Box(Modifier.offset(128.dp, 102.dp).size(252.dp, 110.dp), contentAlignment = Alignment.Center) {
    Text("Hello!", style = MaterialTheme.typography.displayMedium, fontSize = 46.sp, color = halt.onBlocking)
  }
  Placed(Mascot.NOVA, Mood.HAPPY, 26, 222, 250)
}

internal val PermissionsScene = Scene(580, Warm) { _, _ ->
  Placed(Mascot.HAL, Mood.CALM, 206, 146, 208, -0.3, 0.5)
  Placed(Mascot.VOLT, Mood.CALM, 4, 160, 212, 0.4, 0.5)
  Placed(Mascot.PIP, Mood.CALM, 2, 342, 236, 0.3)
  Placed(Mascot.NOVA, Mood.CALM, 194, 346, 222, -0.4)
}

/** Pip leans over a phone and looks at what is open. */
internal val AccessibilityScene = Scene(296, Primary) { halt, c ->
  val screen = lerp(c.background, Color.Black, 0.3f)
  Picture(
    196, 136, 176, 190f, 330f, 9f,
    Shape("M39 5H151A34 34 0 0 1 185 39V291A34 34 0 0 1 151 325H39A34 34 0 0 1 5 291V39A34 34 0 0 1 39 5Z", screen, c.content, 10f),
    Shape("M90 26A5 5 0 0 1 100 26A5 5 0 0 1 90 26Z", c.content),
    Shape("M48 48H142A20 20 0 0 1 162 68V112A20 20 0 0 1 142 132H48A20 20 0 0 1 28 112V68A20 20 0 0 1 48 48Z", c.shape),
    Shape("M35 153H113M35 177H155", null, c.shape, 14f),
    Shape("M48 200H142A20 20 0 0 1 162 220V264A20 20 0 0 1 142 284H48A20 20 0 0 1 28 264V220A20 20 0 0 1 48 200Z", c.shape),
  )
  Placed(Mascot.PIP, Mood.CALM, 16, 96, 226, 1.0, 0.7, halt.mascotsOnDark.getValue(Mascot.PIP))
}

internal val AccessibilityOnScene = Scene(330, Primary) { halt, _ ->
  Placed(Mascot.PIP, Mood.HAPPY, 92, 76, 236, tone = halt.mascotsOnDark.getValue(Mascot.PIP))
}

internal val RestrictedScene = Scene(316, Neutral) { _, c ->
  Picture(
    34, 104, 176, 160f, 200f, -7f,
    Shape("M40 92V60A40 40 0 0 1 120 60V92", null, c.content, 20f),
    Shape("M42 84H118A34 34 0 0 1 152 118V162A34 34 0 0 1 118 196H42A34 34 0 0 1 8 162V118A34 34 0 0 1 42 84Z", c.content),
    Shape("M66 130A14 14 0 0 1 94 130A14 14 0 0 1 66 130Z", c.shape),
    Shape("M80 134V160", null, c.shape, 13f),
  )
  Placed(Mascot.HAL, Mood.GUARD, 176, 126, 212, -1.0, 0.2)
}

private fun bell(mood: Mood) = Scene(560, Tertiary) { _, c ->
  Picture(
    96, 108, 268, 200f, 210f, 12f,
    Shape("M100 14V26M36 150C52 130 44 84 58 58A46 46 0 0 1 142 58C156 84 148 130 164 150Q170 164 154 164H46Q30 164 36 150Z", c.content, c.content, 16f),
    Shape("M76 184A26 26 0 0 0 124 184Z", c.content),
  )
  Placed(Mascot.VOLT, mood, 24, 300, 270, 0.5, -0.8)
}

internal val NotificationsScene = bell(Mood.CALM)
internal val NotificationsOnScene = bell(Mood.HAPPY)

internal val BatteryScene = Scene(530, Warm) { halt, c ->
  val charge = MaterialTheme.colorScheme.primary
  Placed(Mascot.NOVA, Mood.HAPPY, 86, 142, 232)
  Picture(
    50, 340, 316, 300f, 170f, 0f,
    Shape("M52 6H222A46 46 0 0 1 268 52V118A46 46 0 0 1 222 164H52A46 46 0 0 1 6 118V52A46 46 0 0 1 52 6Z", halt.card, c.content, 12f),
    Shape("M286 64V106", null, c.content, 16f),
    Shape("M54 24H220A30 30 0 0 1 250 54V116A30 30 0 0 1 220 146H54A30 30 0 0 1 24 116V54A30 30 0 0 1 54 24Z", charge),
  )
}

/** Volt climbs the bars of a chart. */
private fun usage(mood: Mood) = Scene(556, Primary) { halt, _ ->
  val pip = halt.mascotsOnDark.getValue(Mascot.PIP)
  val hal = halt.mascotsOnDark.getValue(Mascot.HAL)
  val nova = halt.mascotsOnDark.getValue(Mascot.NOVA)
  val bars = listOf(150 to pip.body, 248 to nova.body, 110 to pip.dark, 130 to hal.body, 360 to nova.accent, 200 to pip.body)
  bars.forEachIndexed { i, (h, color) ->
    Spacer(Modifier.offset((20 + i * 63).dp, (610 - h).dp).size(54.dp, h.dp).background(color, RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp)))
  }
  Placed(Mascot.VOLT, mood, 96, 300, 186, 0.6, -0.7, halt.mascotsOnDark.getValue(Mascot.VOLT))
}

internal val UsageScene = usage(Mood.CALM)
internal val UsageOnScene = usage(Mood.HAPPY)

internal val DelayScene = Scene(236, Warm) { halt, c ->
  Hourglass(222, 92, 129, 8f, c.content, if (halt.dark) Color(0xFF7A4A1C) else halt.waiting)
  Placed(Mascot.HAL, Mood.GUARD, 26, 92, 176, 0.6, 0.3)
}

internal val RecapScene = Scene(260, Tertiary) { _, _ -> Placed(Mascot.HAL, Mood.GUARD, 112, 92, 190) }

internal val RecapDoneScene = Scene(260, Tertiary) { _, _ ->
  Placed(Mascot.VOLT, Mood.HAPPY, 4, 98, 138)
  Placed(Mascot.HAL, Mood.HAPPY, 272, 94, 136)
  Placed(Mascot.NOVA, Mood.HAPPY, 112, 72, 188)
}

internal val BypassesScene = Scene(500, Primary) { halt, c ->
  Picture(
    61, 112, 290, 232f, 256f, 0f,
    lerp(c.content, halt.mascotsOnDark.getValue(Mascot.NOVA).body, 0.35f).let {
      Shape("M116 8L216 44V126C216 190 172 232 116 250C60 232 16 190 16 126V44Z", it, it, 16f)
    },
  )
  Placed(Mascot.HAL, Mood.GUARD, 96, 158, 220)
}

internal val OffScene = Scene(440, Neutral) { _, _ -> Placed(Mascot.HAL, Mood.SLEEP, 82, 156, 248) }

internal val WelcomeScene = Scene(656, Primary) { halt, c ->
  Text(
    "HaltNow",
    style = MaterialTheme.typography.displayLarge.copy(fontSize = 84.sp, lineHeight = 86.sp, letterSpacing = (-3).sp),
    color = c.content,
    softWrap = false,
    modifier = Modifier.offset(24.dp, 66.dp),
  )
  val on = halt.mascotsOnDark
  Placed(Mascot.HAL, Mood.CALM, 196, 206, 214, -0.4, 0.6, on.getValue(Mascot.HAL))
  Placed(Mascot.VOLT, Mood.CALM, -22, 236, 236, 0.6, 0.4, on.getValue(Mascot.VOLT))
  Placed(Mascot.PIP, Mood.CALM, -6, 408, 262, 0.3, -0.2, on.getValue(Mascot.PIP))
  Placed(Mascot.NOVA, Mood.CALM, 196, 432, 236, -0.6, 0.1, on.getValue(Mascot.NOVA))
}
