package io.github.teoang.haltnow.ui.theme

import android.content.Context
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.colorspace.ColorSpaces
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.teoang.haltnow.R
import io.github.teoang.haltnow.core.Mascot
import io.github.teoang.haltnow.core.ThemeMode
import kotlin.math.hypot

/** A mascot's colors: its body, the darker parts, and the light accent (Hal's lens). */
@Immutable
data class MascotTone(val body: Color, val dark: Color, val accent: Color)

/** The icon of a row in Settings: its circle and the icon on it. */
@Immutable
data class IconTone(val background: Color, val content: Color)

/** The colors of Settings: from the phone's palette, except the two that mean waiting and danger. */
@Immutable
data class IconTones(
  val soft: IconTone,
  val strong: IconTone,
  val other: IconTone,
  val quiet: IconTone,
  val waiting: IconTone,
  val danger: IconTone,
)

/** The Dumbphone mode card: ready to start, and while it runs. */
@Immutable
data class DumbphoneColors(
  val card: Color,
  val onCard: Color,
  val detail: Color,
  val button: Color,
  val onButton: Color,
  val running: Color,
  val onRunning: Color,
  val ring: Color,
  val ringTrack: Color,
  val runningButton: Color,
  val onRunningButton: Color,
)

/** A full-color scene of the first run: background, the big shape behind, and what is on them. */
@Immutable
data class SceneColors(val background: Color, val shape: Color, val content: Color)

/**
 * Colors Material has no role for. Waiting (orange) and red are the same with any wallpaper;
 * everything else comes from the phone's dynamic palette.
 */
@Immutable
data class HaltColors(
  val dark: Boolean,
  /** Only for "a change is waiting" (Time Delay). */
  val waiting: Color,
  val onWaiting: Color,
  /** The red label and the red cards. */
  val outside: Color,
  val onOutside: Color,
  /** What can't be undone, in Settings: its cards, and the title above them. */
  val dangerCard: Color,
  val dangerText: Color,
  /** A card that blocks right now, and what sits on it. */
  val blocking: Color,
  val onBlocking: Color,
  val blockingTrack: Color,
  val blockingThumb: Color,
  val blockingButton: Color,
  val onBlockingButton: Color,
  val blockingLine: Color,
  /** The phone's second color (its third accent): Dumbphone mode isn't one of the profiles. */
  val dumbphone: DumbphoneColors,
  /**
   * The floating button, in the second color too. It can end up over any card, so its tone is one
   * no card has: it stands out even when the phone's palette is all of one color, or grey.
   */
  val fab: Color,
  val onFab: Color,
  val card: Color,
  /** Inputs, and rows inside a card, a dialog or a sheet. */
  val field: Color,
  val neutral: Color,
  /** The side bar, the lists beside a page and the bars at the bottom. */
  val navBar: Color,
  /** The floating bar: it passes over every card, so it is darker than all of them. */
  val floatingBar: Color,
  val onFloatingBar: Color,
  /** Only in dark theme, where a shadow can't be seen. */
  val floatingBarLine: Color,
  val floatingBarSelected: Color,
  val onFloatingBarSelected: Color,
  /** The color at the top of every page, which fades into the screen. */
  val fade: Color,
  /** A top bar once the page scrolls under it: one color, close to the [fade] it covers. */
  val topBar: Color,
  val banner: Color,
  val bannerShape: Color,
  val onBanner: Color,
  val bannerMascot: MascotTone,
  val mascots: Map<Mascot, MascotTone>,
  /** The same mascots on a dark background, whatever the theme. */
  val mascotsOnDark: Map<Mascot, MascotTone>,
  val scenePrimary: SceneColors,
  val sceneTertiary: SceneColors,
  val sceneWarm: SceneColors,
  val sceneNeutral: SceneColors,
  val icons: IconTones,
)

/** Outside [HaltNowTheme] (a component on its own, in a test) every tone is a plain grey. */
val LocalHaltColors = staticCompositionLocalOf {
  haltColors(Tones { Color.Gray }, lightColorScheme(), dark = false)
}

/** The phone's dynamic tones, 0 (white) to 900 (almost black), as Android names them. */
private class Tones(c: (Int) -> Color) {
  val a10 = c(android.R.color.system_accent1_10)
  val a50 = c(android.R.color.system_accent1_50)
  val a100 = c(android.R.color.system_accent1_100)
  val a200 = c(android.R.color.system_accent1_200)
  val a300 = c(android.R.color.system_accent1_300)
  val a400 = c(android.R.color.system_accent1_400)
  val a500 = c(android.R.color.system_accent1_500)
  val a600 = c(android.R.color.system_accent1_600)
  val a700 = c(android.R.color.system_accent1_700)
  val a800 = c(android.R.color.system_accent1_800)
  val a900 = c(android.R.color.system_accent1_900)
  val b50 = c(android.R.color.system_accent2_50)
  val b100 = c(android.R.color.system_accent2_100)
  val b200 = c(android.R.color.system_accent2_200)
  val b300 = c(android.R.color.system_accent2_300)
  val b400 = c(android.R.color.system_accent2_400)
  val b600 = c(android.R.color.system_accent2_600)
  val b700 = c(android.R.color.system_accent2_700)
  val b800 = c(android.R.color.system_accent2_800)
  val b900 = c(android.R.color.system_accent2_900)
  val c50 = c(android.R.color.system_accent3_50)
  val c100 = c(android.R.color.system_accent3_100)
  val c200 = c(android.R.color.system_accent3_200)
  val c500 = c(android.R.color.system_accent3_500)
  val c600 = c(android.R.color.system_accent3_600)
  val c700 = c(android.R.color.system_accent3_700)
  val c800 = c(android.R.color.system_accent3_800)
  val c900 = c(android.R.color.system_accent3_900)
}

private val Amber = Color(0xFFFFDCC2)
private val Brown = Color(0xFF6E3900)

/** The warnings: full colors, so that no wallpaper, not even an orange or a red one, hides them. */
private val Orange = Color(0xFFFFBF78)
private val OnOrange = Color(0xFF3A1C00)
internal val Red = Color(0xFFBA1A1A)

/** Too close to tell apart when one is a card on the other. */
private fun near(a: Color, b: Color): Boolean {
  val x = a.convert(ColorSpaces.Oklab)
  val y = b.convert(ColorSpaces.Oklab)
  return hypot(hypot(x.red - y.red, x.green - y.green), x.blue - y.blue) < 0.045f
}

private fun mascotsOnLight(t: Tones) = mapOf(
  Mascot.HAL to MascotTone(lerp(t.b300, t.b400, 0.5f), t.b600, t.a50),
  Mascot.PIP to MascotTone(t.a400, t.a600, t.a50),
  Mascot.VOLT to MascotTone(t.a500, t.a700, t.a50),
  Mascot.NOVA to MascotTone(lerp(t.a200, t.a300, 0.5f), t.a500, t.a10),
)

private fun mascotsOnDark(t: Tones) = mapOf(
  Mascot.HAL to MascotTone(lerp(t.b200, t.b300, 0.4f), t.b600, t.a50),
  Mascot.PIP to MascotTone(t.a300, lerp(t.a500, t.a600, 0.4f), t.a50),
  Mascot.VOLT to MascotTone(t.a400, t.a600, t.a50),
  Mascot.NOVA to MascotTone(lerp(t.a100, t.a200, 0.4f), t.a400, t.a10),
)

/** The colors of the Dumbphone notification, which follows the phone's theme and not the app's. */
class LiveColors(val accent: Color, val onAccent: Color, val mascots: Map<Mascot, MascotTone>)

fun liveColors(context: Context): LiveColors {
  val t = Tones { Color(context.getColor(it)) }
  return if (context.resources.configuration.isNightModeActive) LiveColors(t.c200, t.c900, mascotsOnDark(t))
  else LiveColors(t.c600, Color.White, mascotsOnLight(t))
}

/** Whether [mode] is dark on [context], for views outside Compose. */
fun isDarkTheme(context: Context, mode: ThemeMode): Boolean = when (mode) {
  ThemeMode.DARK -> true
  ThemeMode.LIGHT -> false
  ThemeMode.SYSTEM -> context.resources.configuration.isNightModeActive
}

/** Fill and text colors of the last-minute countdown pill, matching an active blocking card. */
fun limitPillColors(context: Context, theme: ThemeMode): Pair<Int, Int> {
  val dark = isDarkTheme(context, theme)
  val t = Tones { Color(context.getColor(it)) }
  return (if (dark) t.a700 else t.a600).toArgb() to (if (dark) t.a100 else t.a10).toArgb()
}

/**
 * Fill and text colors of the time used pill: a grey, as it warns of nothing. The same in both
 * themes, since the app under it has its own.
 */
fun usedPillColors(context: Context): Pair<Int, Int> =
  context.getColor(android.R.color.system_neutral1_700) to context.getColor(android.R.color.system_neutral1_50)

private fun haltColors(t: Tones, scheme: ColorScheme, dark: Boolean): HaltColors {
  val onLight = mascotsOnLight(t)
  val onDark = mascotsOnDark(t)
  val screen = scheme.surface
  return if (dark) {
    val fade = lerp(screen, t.a700, 0.75f)
    val header = lerp(t.a800, t.b800, 0.3f)
    HaltColors(
      dark = true,
      waiting = Orange, onWaiting = OnOrange,
      outside = Red, onOutside = Color.White,
      dangerCard = lerp(scheme.surfaceContainer, Red, 0.28f), dangerText = Color(0xFFFFB4AB),
      blocking = t.a700, onBlocking = t.a100,
      blockingTrack = t.a200, blockingThumb = t.a800,
      blockingButton = t.a100, onBlockingButton = t.a800, blockingLine = t.a500,
      dumbphone = DumbphoneColors(
        card = t.c800, onCard = t.c100, detail = t.c200, button = t.c200, onButton = t.c900,
        running = t.c700, onRunning = t.c100, ring = t.c100, ringTrack = t.c500,
        runningButton = t.c100, onRunningButton = t.c800,
      ),
      fab = t.c200, onFab = t.c900,
      card = scheme.surfaceContainer,
      field = scheme.surfaceContainerHighest,
      neutral = lerp(scheme.surfaceContainerHighest, t.b700, 0.4f),
      navBar = lerp(scheme.surfaceContainerLow, t.b800, 0.25f),
      floatingBar = t.a800, onFloatingBar = t.a100, floatingBarLine = t.a600,
      floatingBarSelected = t.a200, onFloatingBarSelected = t.a900,
      fade = fade, topBar = lerp(fade, screen, 0.3f),
      banner = lerp(t.a700, t.a800, 0.35f), bannerShape = t.a700, onBanner = t.a100,
      bannerMascot = MascotTone(lerp(t.a200, t.a100, 0.2f), t.a500, t.a10),
      mascots = onDark, mascotsOnDark = onDark,
      scenePrimary = SceneColors(header, lerp(t.a700, t.b700, 0.4f), t.a100),
      sceneTertiary = SceneColors(t.c800, t.c700, t.c100),
      sceneWarm = SceneColors(Color(0xFF452500), Color(0xFF5F3508), Color(0xFFFFE3D0)),
      sceneNeutral = SceneColors(lerp(screen, t.b700, 0.45f), lerp(screen, t.b700, 0.8f), t.b100),
      icons = IconTones(
        soft = IconTone(t.a700, t.a100),
        strong = IconTone(t.a200, t.a800),
        other = IconTone(t.c700, t.c100),
        quiet = IconTone(t.b700, t.b100),
        waiting = IconTone(Brown, Amber),
        danger = IconTone(Color(0xFF93000A), Color(0xFFFFDAD6)),
      ),
    )
  } else {
    val fade = lerp(screen, t.a600, 0.5f)
    HaltColors(
      dark = false,
      waiting = Orange, onWaiting = OnOrange,
      outside = Red, onOutside = Color.White,
      dangerCard = Color(0xFFFFDAD6), dangerText = Red,
      blocking = t.a600, onBlocking = t.a10,
      blockingTrack = t.a100, blockingThumb = t.a700,
      blockingButton = t.a50, onBlockingButton = t.a800, blockingLine = t.a500,
      dumbphone = DumbphoneColors(
        // As light as the screen: where the palette gives both the same tint, the tone of the other cards.
        card = if (near(t.c100, screen)) t.c50 else t.c100,
        onCard = t.c900, detail = t.c800, button = t.c700, onButton = Color.White,
        running = t.c600, onRunning = Color.White, ring = t.c50, ringTrack = t.c500,
        runningButton = t.c50, onRunningButton = t.c800,
      ),
      fab = t.c200, onFab = t.c900,
      card = scheme.surfaceContainer,
      field = lerp(screen, scheme.surfaceContainer, 0.3f),
      neutral = scheme.surfaceContainerHighest,
      navBar = lerp(screen, scheme.surfaceContainerHighest, 0.75f),
      floatingBar = t.a900, onFloatingBar = t.a100, floatingBarLine = Color.Transparent,
      floatingBarSelected = t.a200, onFloatingBarSelected = t.a900,
      fade = fade, topBar = lerp(fade, screen, 0.3f),
      banner = t.a200, bannerShape = lerp(t.a200, t.a300, 0.5f), onBanner = t.a900,
      bannerMascot = MascotTone(t.a600, t.a800, t.a50),
      mascots = onLight, mascotsOnDark = onDark,
      scenePrimary = SceneColors(t.a600, lerp(t.a600, t.a500, 0.35f), t.a50),
      sceneTertiary = SceneColors(t.c100, lerp(t.c100, t.c200, 0.7f), t.c900),
      sceneWarm = SceneColors(Amber, Color(0xFFFFC89C), Brown),
      sceneNeutral = SceneColors(lerp(t.b100, t.b200, 0.5f), lerp(t.b200, t.b300, 0.2f), t.b900),
      icons = IconTones(
        soft = IconTone(t.a200, t.a900),
        strong = IconTone(t.a600, Color.White),
        other = IconTone(t.c200, t.c900),
        quiet = IconTone(t.b200, t.b900),
        waiting = IconTone(Color(0xFFFFD9AE), OnOrange),
        danger = IconTone(Color(0xFFFFB4AB), Color(0xFF690005)),
      ),
    )
  }
}

/** No white in light theme: a tinted screen with lighter, tinted cards on it. */
private fun lightScheme(context: Context, t: Tones): ColorScheme {
  val base = dynamicLightColorScheme(context)
  val screen = lerp(t.a100, t.b100, 0.6f)
  val neutral = lerp(t.a200, t.b200, 0.6f)
  return base.copy(
    primary = t.a600, onPrimary = Color.White,
    primaryContainer = t.a200, onPrimaryContainer = t.a900,
    secondaryContainer = lerp(screen, neutral, 0.55f), onSecondaryContainer = t.b900,
    background = screen, surface = screen, surfaceBright = t.b50, surfaceDim = neutral,
    surfaceVariant = neutral,
    surfaceContainerLowest = t.b50, surfaceContainerLow = t.b50, surfaceContainer = t.b50,
    surfaceContainerHigh = t.b50, surfaceContainerHighest = neutral,
  )
}

private fun flex(weight: FontWeight, value: Int) =
  Font(R.font.google_sans_flex, weight, variationSettings = FontVariation.Settings(FontVariation.weight(value)))

private val GoogleSans = FontFamily(
  flex(FontWeight.Normal, 450),
  flex(FontWeight.Medium, 550),
  flex(FontWeight.SemiBold, 600),
  flex(FontWeight.Bold, 650),
)

private fun style(size: Number, line: Number, weight: FontWeight = FontWeight.Normal, spacing: Double = 0.0) =
  TextStyle(fontFamily = GoogleSans, fontWeight = weight, fontSize = size.toFloat().sp, lineHeight = line.toFloat().sp, letterSpacing = spacing.sp)

private val HaltTypography = Typography(
  displayLarge = style(54, 55, FontWeight.Bold, -1.6),
  displayMedium = style(48, 54, FontWeight.SemiBold, -1.0),
  displaySmall = style(36, 40, FontWeight.SemiBold, -0.5),
  headlineLarge = style(34, 40, FontWeight.SemiBold, -0.4),
  headlineMedium = style(32, 36, FontWeight.SemiBold, -0.5),
  headlineSmall = style(26, 32, FontWeight.SemiBold, -0.2),
  titleLarge = style(21, 26, FontWeight.SemiBold),
  titleMedium = style(17, 22, FontWeight.SemiBold),
  titleSmall = style(15, 20, FontWeight.SemiBold),
  bodyLarge = style(16, 23),
  bodyMedium = style(15, 20),
  bodySmall = style(14.5, 19.5),
  labelLarge = style(15, 20, FontWeight.SemiBold),
  labelMedium = style(13, 17, FontWeight.SemiBold),
  labelSmall = style(12, 16, FontWeight.Medium),
)

/** Two sizes: 28 for what floats on the page, 20 for what is small or inside it. 8 is where cards touch. */
private val HaltShapes = Shapes(
  extraSmall = RoundedCornerShape(20.dp),
  small = RoundedCornerShape(20.dp),
  medium = RoundedCornerShape(20.dp),
  large = RoundedCornerShape(20.dp),
  extraLarge = RoundedCornerShape(28.dp),
)

@Composable
fun isDarkTheme(mode: ThemeMode): Boolean = when (mode) {
  ThemeMode.SYSTEM -> isSystemInDarkTheme()
  ThemeMode.LIGHT -> false
  ThemeMode.DARK -> true
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun HaltNowTheme(mode: ThemeMode = ThemeMode.SYSTEM, content: @Composable () -> Unit) {
  val dark = isDarkTheme(mode)
  val context = LocalContext.current
  val resources = LocalResources.current
  // Kept across recompositions: a new wallpaper palette arrives as a configuration change.
  val configuration = LocalConfiguration.current
  val (scheme, halt) = remember(context, resources, configuration, dark) {
    val tones = Tones { Color(resources.getColor(it, context.theme)) }
    val scheme = if (dark) dynamicDarkColorScheme(context) else lightScheme(context, tones)
    scheme to haltColors(tones, scheme, dark)
  }
  CompositionLocalProvider(LocalHaltColors provides halt) {
    MaterialTheme(
      colorScheme = scheme,
      motionScheme = MotionScheme.expressive(),
      typography = HaltTypography,
      shapes = HaltShapes,
      content = content,
    )
  }
}
