package io.github.teoang.haltnow.ui.components

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.HourglassTop
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import io.github.teoang.haltnow.R
import io.github.teoang.haltnow.core.RestoreBackup
import io.github.teoang.haltnow.ui.MainViewModel

/**
 * Confirms a backup restore: one change that replaces profiles and settings all at once, after
 * the Time Delay when one is set.
 */
@Composable
fun RestoreBackupDialog(vm: MainViewModel, restore: RestoreBackup, onDone: () -> Unit) {
  val context = LocalContext.current
  val state = vm.state.value
  val waits = remember(restore) { vm.preview(listOf(restore)).second.isNotEmpty() }
  AlertDialog(
    onDismissRequest = onDone,
    icon = { Icon(Icons.Rounded.HourglassTop, null) },
    title = { Text(stringResource(R.string.restore_title)) },
    text = {
      Text(
        if (waits) stringResource(R.string.restore_waits, Format.delay(context, state.settings.delaySeconds))
        else stringResource(R.string.restore_now),
        style = MaterialTheme.typography.bodyMedium,
      )
    },
    confirmButton = { TextButton(onClick = { vm.submit(restore); onDone() }) { Text(stringResource(R.string.restore_confirm)) } },
    dismissButton = { TextButton(onClick = onDone) { Text(stringResource(R.string.cancel)) } },
  )
}
