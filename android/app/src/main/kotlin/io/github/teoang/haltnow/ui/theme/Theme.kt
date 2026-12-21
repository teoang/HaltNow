package io.github.teoang.haltnow.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import io.github.teoang.haltnow.core.ThemeMode

/**
 * Colors Material doesn't have a role for: waiting (orange) cards, blocking cards, and the
 * profile status chips (#80): green while blocking, red while outside the schedule.
 */
@Immutable
data class StatusColors(
  val waiting: Color,
  val onWaiting: Color,
  val blocking: Color,
  val onBlocking: Color,
  val active: Color,
  val onActive: Color,
  val outside: Color,
  val onOutside: Color,
)

private val LightStatus = StatusColors(
  waiting = Color(0xFFFFDCC2), onWaiting = Color(0xFF6E3900),
  blocking = Color(0xFFE9DDFF), onBlocking = Color(0xFF4F378A),
  active = Color(0xFFB8F0C3), onActive = Color(0xFF00391A),
  outside = Color(0xFFFFDAD6), onOutside = Color(0xFF93000A),
)
private val DarkStatus = StatusColors(
  waiting = Color(0xFF6E3900), onWaiting = Color(0xFFFFDCC2),
  blocking = Color(0xFF4F378A), onBlocking = Color(0xFFE9DDFF),
  active = Color(0xFF1B5E30), onActive = Color(0xFFB8F0C3),
  outside = Color(0xFF93000A), onOutside = Color(0xFFFFDAD6),
)

val LocalStatusColors = staticCompositionLocalOf { LightStatus }

/** Brand colors from the icon. */
object Brand {
  val Purple = Color(0xFF4F378A)
  val Lilac = Color(0xFFE9DDFF)
  val Pink = Color(0xFFFFD8E4)
}

@Composable
fun isDarkTheme(mode: ThemeMode): Boolean = when (mode) {
  ThemeMode.SYSTEM -> isSystemInDarkTheme()
  ThemeMode.LIGHT -> false
  ThemeMode.DARK -> true
}

@Composable
fun HaltNowTheme(mode: ThemeMode = ThemeMode.SYSTEM, content: @Composable () -> Unit) {
  val dark = isDarkTheme(mode)
  val context = LocalContext.current
  val scheme = if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
  CompositionLocalProvider(LocalStatusColors provides if (dark) DarkStatus else LightStatus) {
    MaterialTheme(colorScheme = scheme, content = content)
  }
}
