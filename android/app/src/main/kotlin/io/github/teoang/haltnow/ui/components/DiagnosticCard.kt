package io.github.teoang.haltnow.ui.components

import android.view.HapticFeedbackConstants
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.teoang.haltnow.R
import io.github.teoang.haltnow.diagnostics.Shown
import io.github.teoang.haltnow.ui.theme.LocalHaltColors

/** On Home while Diagnostic mode is on or paused: why names are numbers, an eye to show them all, Pause or Play, and Stop. */
@Composable
fun DiagnosticCard(isPaused: Boolean, onPlay: () -> Unit, onPause: () -> Unit, onStop: () -> Unit, onClick: () -> Unit) {
  val areShown = Shown.areAllShown
  val haptic = LocalHaptics.current
  fun confirmed(action: () -> Unit) = {
    haptic(HapticFeedbackConstants.CONFIRM)
    action()
  }
  Notice(
    icon = AppIcons.BugReport,
    title = stringResource(if (isPaused) R.string.diagnostic_mode_paused else R.string.diagnostic_mode_on),
    text = stringResource(
      if (isPaused) R.string.diagnostic_mode_paused_text else if (areShown) R.string.diagnostic_names_shown else R.string.diagnostic_names_hidden,
    ),
    tone = LocalHaltColors.current.icons.danger,
    onClick = onClick,
    trailing = if (isPaused) null else ({
      IconButton(onClick = { Shown.showAll(!areShown) }) {
        Icon(
          painterResource(eye(areShown)),
          stringResource(if (areShown) R.string.diagnostic_hide_names else R.string.diagnostic_show_names),
        )
      }
    }),
  ) {
    // Under the text, past the icon.
    Row(Modifier.padding(start = 56.dp, top = 8.dp, bottom = 2.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
      Button(onClick = confirmed(if (isPaused) onPlay else onPause)) {
        Text(stringResource(if (isPaused) R.string.recording_play else R.string.recording_pause))
      }
      OutlinedButton(onClick = confirmed(onStop)) { Text(stringResource(R.string.recording_stop)) }
    }
  }
}
