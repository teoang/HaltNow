package io.github.teoang.haltnow.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.teoang.haltnow.R
import io.github.teoang.haltnow.core.TimeDelay

/**
 * The one control used to pick `D` everywhere: the big value on top, buttons that add
 * time, and Reset back to zero.
 */
@Composable
fun DelayPicker(seconds: Long, onChange: (Long) -> Unit, modifier: Modifier = Modifier, low: Boolean = false) {
  val context = LocalContext.current
  val tick = segmentTick()
  Column(modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
    Text(
      Format.delay(context, seconds),
      style = if (low) MaterialTheme.typography.headlineLarge else MaterialTheme.typography.displayMedium,
      color = MaterialTheme.colorScheme.primary,
      modifier = if (low) Modifier.padding(bottom = 6.dp) else Modifier.padding(top = 6.dp, bottom = 14.dp),
    )
    // The same 3 × 2 grid in the Settings dialog and in the first run.
    val full = seconds >= TimeDelay.MAX_SECONDS
    val add = { s: Long -> tick(); onChange((seconds + s).coerceAtMost(TimeDelay.MAX_SECONDS)) }
    val button = Modifier.heightIn(min = if (low) 48.dp else 52.dp)
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
      Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        AddButton(stringResource(R.string.delay_add_day), !full, button.weight(1f)) { add(86_400) }
        AddButton(stringResource(R.string.delay_add_hour), !full, button.weight(1f)) { add(3_600) }
        AddButton(stringResource(R.string.delay_add_10min), !full, button.weight(1f)) { add(600) }
      }
      Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        AddButton(stringResource(R.string.delay_add_min), !full, button.weight(1f)) { add(60) }
        AddButton(stringResource(R.string.delay_add_sec), !full, button.weight(1f)) { add(1) }
        OutlinedButton(
          onClick = { tick(); onChange(0) },
          enabled = seconds > 0,
          contentPadding = PaddingValues(horizontal = 4.dp),
          modifier = button.weight(1f),
        ) { Text(stringResource(R.string.delay_reset), style = MaterialTheme.typography.titleMedium) }
      }
    }
  }
}

@Composable
private fun AddButton(text: String, enabled: Boolean, modifier: Modifier, onClick: () -> Unit) {
  FilledTonalButton(onClick = onClick, enabled = enabled, contentPadding = PaddingValues(horizontal = 4.dp), modifier = modifier) {
    Text(text, style = MaterialTheme.typography.titleMedium)
  }
}
