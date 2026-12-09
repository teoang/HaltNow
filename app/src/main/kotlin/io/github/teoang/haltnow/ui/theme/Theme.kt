package io.github.teoang.haltnow.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import io.github.teoang.haltnow.core.ThemeMode

/** Colors Material doesn't have a role for: waiting (orange) and unlocked (green) cards. */
@Immutable
data class StatusColors(
  val waiting: Color,
  val onWaiting: Color,
  val unlocked: Color,
  val onUnlocked: Color,
  val blocking: Color,
  val onBlocking: Color,
)

private val LightStatus = StatusColors(
  waiting = Color(0xFFFFDCC2), onWaiting = Color(0xFF6E3900),
  unlocked = Color(0xFFC4EFC4), onUnlocked = Color(0xFF0D5223),
  blocking = Color(0xFFE9DDFF), onBlocking = Color(0xFF4F378A),
)
private val DarkStatus = StatusColors(
  waiting = Color(0xFF6E3900), onWaiting = Color(0xFFFFDCC2),
  unlocked = Color(0xFF0D5223), onUnlocked = Color(0xFFC4EFC4),
  blocking = Color(0xFF4F378A), onBlocking = Color(0xFFE9DDFF),
)

val LocalStatusColors = staticCompositionLocalOf { LightStatus }

/** Brand colors from the icon (SPEC §6). */
object Brand {
  val Purple = Color(0xFF4F378A)
  val Lilac = Color(0xFFE9DDFF)
  val Pink = Color(0xFFFFD8E4)
}

@Composable
fun HaltNowTheme(mode: ThemeMode = ThemeMode.SYSTEM, content: @Composable () -> Unit) {
  val dark = when (mode) {
    ThemeMode.SYSTEM -> isSystemInDarkTheme()
    ThemeMode.LIGHT -> false
    ThemeMode.DARK -> true
  }
  val context = LocalContext.current
  val scheme = if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
  androidx.compose.runtime.CompositionLocalProvider(LocalStatusColors provides if (dark) DarkStatus else LightStatus) {
    MaterialTheme(colorScheme = scheme, content = content)
  }
}
