package io.github.teoang.haltnow.guard

import android.view.HapticFeedbackConstants
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.teoang.haltnow.R
import io.github.teoang.haltnow.core.MINUTE_MS
import io.github.teoang.haltnow.core.Mascot
import io.github.teoang.haltnow.core.ThemeMode
import io.github.teoang.haltnow.ui.components.LocalHaptics
import io.github.teoang.haltnow.ui.components.Mood
import io.github.teoang.haltnow.ui.theme.HaltNowTheme
import io.github.teoang.haltnow.ui.theme.LocalHaltColors
import kotlinx.coroutines.delay

/** It comes up by itself: a tap meant for the app behind doesn't answer. */
private const val IGNORE_TAPS_MS = 600L

/** `Check in`: after [usedMs] in [app], asks whether to go on. It covers the whole screen like a banner. */
@Composable
fun CheckInScreen(
  app: String,
  usedMs: Long,
  onDone: () -> Unit,
  onKeepGoing: () -> Unit,
  theme: ThemeMode = ThemeMode.SYSTEM,
  mascot: Mascot = Mascot.HAL,
  onColor: (Int) -> Unit = {},
) {
  HaltNowTheme(theme) {
    val halt = LocalHaltColors.current
    val color = halt.banner.toArgb()
    SideEffect { onColor(color) }
    Surface(
      color = halt.banner,
      contentColor = halt.onBanner,
      modifier = Modifier.fillMaxSize().clickable(remember { MutableInteractionSource() }, indication = null) {},
    ) {
      var ready by remember { mutableStateOf(false) }
      var done by remember { mutableStateOf(false) }
      LaunchedEffect(Unit) {
        delay(IGNORE_TAPS_MS)
        ready = true
      }
      val haptic = LocalHaptics.current
      val hold = rememberHold { if (!done) onKeepGoing() }
      fun finish() {
        done = true
        onDone()
      }
      // No answer is a yes to stopping. Holding the other button stops the seconds.
      val remaining = autoConfirm(Unit, if (done) 0 else BANNER_AUTO_CONFIRM_SECONDS, ::finish, held = hold.isHeld)
      val minutes = (usedMs / MINUTE_MS).toInt()
      BannerLayout(
        mascot = mascot,
        mood = if (done) Mood.HAPPY else Mood.CALM,
        title = stringResource(if (done) R.string.opening_refused else R.string.check_in_question),
        text = if (done) stringResource(R.string.opening_refused_text, app) else pluralStringResource(R.plurals.check_in_used, minutes, minutes, app),
        // At the finger.
        look = if (hold.isHeld) Offset(0f, 0.7f) else null,
      ) {
        AutoConfirmButton(stringResource(R.string.check_in_done), remaining, onClose = {
          if (ready && !done) {
            haptic(HapticFeedbackConstants.CONFIRM)
            finish()
          }
        })
        // Going on takes longer than stopping. As wide as the longer of its words, or it would change size.
        HoldButton(
          hold,
          color = halt.banner,
          contentColor = halt.onBanner,
          modifier = Modifier.widthIn(min = 200.dp).heightIn(min = 48.dp),
          enabled = !done,
          empty = Color.Transparent,
        ) {
          Box(Modifier.padding(horizontal = 20.dp), contentAlignment = Alignment.Center) {
            Text(
              stringResource(if (hold.showsHint()) R.string.check_in_hold else R.string.check_in_keep_going),
              style = MaterialTheme.typography.labelLarge,
            )
          }
        }
      }
    }
  }
}
