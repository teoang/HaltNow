package io.github.teoang.haltnow.ui.components

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.teoang.haltnow.R
import io.github.teoang.haltnow.core.RestoreBackup
import io.github.teoang.haltnow.ui.MainViewModel

/**
 * Confirms a backup restore in the same bottom sheet style used by Reset and Uninstall:
 * one change that replaces profiles and settings all at once, after the time delay when one is set.
 */
@Composable
fun RestoreBackupSheet(vm: MainViewModel, restore: RestoreBackup, onDone: () -> Unit) {
  val context = LocalContext.current
  val state by vm.state.collectAsStateWithLifecycle()
  val waits = remember(restore) { vm.preview(listOf(restore)).second.isNotEmpty() }
  HaltSheet(
    title = stringResource(R.string.restore_title),
    onDismiss = onDone,
    confirm = stringResource(R.string.restore_confirm),
    onConfirm = { vm.submit(restore) },
    contentPadding = 22.dp,
  ) {
    Text(
      withNames(
        if (waits) stringResource(R.string.restore_waits, Format.delay(context, state.settings.delaySeconds))
        else stringResource(R.string.restore_now),
      ),
      style = MaterialTheme.typography.bodyLarge,
    )
  }
}
