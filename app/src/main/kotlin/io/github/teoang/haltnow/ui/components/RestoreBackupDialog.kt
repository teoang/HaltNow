package io.github.teoang.haltnow.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.HourglassTop
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.teoang.haltnow.R
import io.github.teoang.haltnow.core.Backup
import io.github.teoang.haltnow.core.RestoreBackup
import io.github.teoang.haltnow.ui.MainViewModel

/**
 * Confirms a backup restore: one change that replaces profiles and settings all at once, after
 * the Time Delay in Strict Mode. Lists what the backup changes against the current rules.
 */
@Composable
fun RestoreBackupDialog(vm: MainViewModel, restore: RestoreBackup, onDone: () -> Unit) {
  val context = LocalContext.current
  val state = vm.state.value
  val waits = remember(restore) { vm.preview(listOf(restore)).second.isNotEmpty() }
  val diff = remember(restore) { Backup.restoreChanges(state, restore.backup) }
  AlertDialog(
    onDismissRequest = onDone,
    icon = { Icon(Icons.Rounded.HourglassTop, null) },
    title = { Text(stringResource(R.string.restore_title)) },
    text = {
      Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
          if (waits) stringResource(R.string.restore_waits, Format.delay(context, state.settings.delaySeconds))
          else stringResource(R.string.restore_now),
          style = MaterialTheme.typography.bodyMedium,
        )
        Text(
          stringResource(R.string.restore_contents),
          style = MaterialTheme.typography.titleSmall,
          color = MaterialTheme.colorScheme.primary,
          modifier = Modifier.padding(top = 12.dp),
        )
        diff.forEach {
          val l = ChangeText.describe(context, it, state, vm::label)
          Text("• ${l.item}: ${l.newValue}", style = MaterialTheme.typography.bodyMedium)
        }
      }
    },
    confirmButton = { TextButton(onClick = { vm.submit(restore); onDone() }) { Text(stringResource(R.string.restore_confirm)) } },
    dismissButton = { TextButton(onClick = onDone) { Text(stringResource(R.string.cancel)) } },
  )
}
