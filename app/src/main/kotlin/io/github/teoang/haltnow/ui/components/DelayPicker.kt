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

/**
 * The one control used to pick `D` everywhere (SPEC §6): the big value on top, buttons that add
 * time, and Reset back to zero.
 */
@Composable
fun DelayPicker(seconds: Long, onChange: (Long) -> Unit, modifier: Modifier = Modifier) {
  val context = LocalContext.current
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
    ) {
      FilledTonalButton(onClick = { onChange(seconds + 86_400) }) { Text(stringResource(R.string.delay_add_day)) }
      FilledTonalButton(onClick = { onChange(seconds + 3_600) }) { Text(stringResource(R.string.delay_add_hour)) }
      FilledTonalButton(onClick = { onChange(seconds + 600) }) { Text(stringResource(R.string.delay_add_10min)) }
      FilledTonalButton(onClick = { onChange(seconds + 60) }) { Text(stringResource(R.string.delay_add_min)) }
      OutlinedButton(onClick = { onChange(0) }) { Text(stringResource(R.string.delay_reset)) }
    }
  }
}
