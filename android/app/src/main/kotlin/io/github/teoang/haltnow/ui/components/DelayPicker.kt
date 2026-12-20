package io.github.teoang.haltnow.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import io.github.teoang.haltnow.R
import io.github.teoang.haltnow.core.TimeDelay

/**
 * The one control used to pick `D` everywhere: the big value on top, buttons that add
 * time, and Reset back to zero.
 */
@Composable
fun DelayPicker(seconds: Long, onChange: (Long) -> Unit, modifier: Modifier = Modifier) {
  val context = LocalContext.current
  val tick = segmentTick()
  Column(modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
    Text(
      Format.delay(context, seconds),
      style = MaterialTheme.typography.displayMedium,
      fontWeight = FontWeight.SemiBold,
      color = MaterialTheme.colorScheme.primary,
      modifier = Modifier.padding(vertical = 16.dp),
    )
    FlowRow(
      horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
      verticalArrangement = Arrangement.spacedBy(8.dp),
      maxItemsInEachRow = 3, // Same 3 × 2 grid in the Settings dialog and the wider onboarding
    ) {
      val full = seconds >= TimeDelay.MAX_SECONDS
      val add = { s: Long -> tick(); onChange((seconds + s).coerceAtMost(TimeDelay.MAX_SECONDS)) }
      FilledTonalButton(onClick = { add(86_400) }, enabled = !full) { Text(stringResource(R.string.delay_add_day)) }
      FilledTonalButton(onClick = { add(3_600) }, enabled = !full) { Text(stringResource(R.string.delay_add_hour)) }
      FilledTonalButton(onClick = { add(600) }, enabled = !full) { Text(stringResource(R.string.delay_add_10min)) }
      FilledTonalButton(onClick = { add(60) }, enabled = !full) { Text(stringResource(R.string.delay_add_min)) }
      FilledTonalButton(onClick = { add(1) }, enabled = !full) { Text(stringResource(R.string.delay_add_sec)) }
      OutlinedButton(onClick = { tick(); onChange(0) }, enabled = seconds > 0) { Text(stringResource(R.string.delay_reset)) }
    }
  }
}
