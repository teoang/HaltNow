package io.github.teoang.haltnow.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.teoang.haltnow.R
import io.github.teoang.haltnow.core.RestoreBackup
import io.github.teoang.haltnow.ui.MainViewModel

/**
 * Confirms a backup restore in the same bottom sheet style used by Reset and Uninstall:
 * one change that replaces profiles and settings all at once, after the time delay when one is set.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RestoreBackupDialog(vm: MainViewModel, restore: RestoreBackup, onDone: () -> Unit) {
  val context = LocalContext.current
  val state by vm.state.collectAsStateWithLifecycle()
  val waits = remember(restore) { vm.preview(listOf(restore)).second.isNotEmpty() }
  ModalBottomSheet(onDismissRequest = onDone) {
    Column(
      Modifier.padding(horizontal = 24.dp).padding(bottom = 32.dp),
      verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      Text(
        stringResource(R.string.restore_title),
        style = MaterialTheme.typography.headlineSmall,
        fontWeight = FontWeight.SemiBold,
      )
      Text(
        if (waits) stringResource(R.string.restore_waits, Format.delay(context, state.settings.delaySeconds))
        else stringResource(R.string.restore_now),
        style = MaterialTheme.typography.bodyLarge,
      )
      Button(
        onClick = { vm.submit(restore); onDone() },
        modifier = Modifier.fillMaxWidth(),
      ) { Text(stringResource(R.string.restore_confirm)) }
      OutlinedButton(
        onClick = onDone,
        modifier = Modifier.fillMaxWidth(),
      ) { Text(stringResource(R.string.cancel)) }
    }
  }
}
