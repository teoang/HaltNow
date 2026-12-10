package io.github.teoang.haltnow.ui.components

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.NewReleases
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.foundation.layout.Row
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.teoang.haltnow.BuildConfig
import io.github.teoang.haltnow.R
import io.github.teoang.haltnow.ui.MainViewModel

/** Release notes of the installed version. */
@Composable
fun WhatsNewDialog(vm: MainViewModel, onDismiss: () -> Unit) {
  val unavailable = stringResource(R.string.about_notes_unavailable)
  val text by produceState<String?>(null) { value = vm.updater.installedNotes() ?: unavailable }
  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text(stringResource(R.string.about_whats_new)) },
    text = {
      val t = text
      if (t == null) CircularProgressIndicator()
      else Column(Modifier.heightIn(max = 480.dp).verticalScroll(rememberScrollState())) {
        Text(t.replace(Regex("(?m)^#+ "), "").replace("**", ""), style = MaterialTheme.typography.bodyMedium)
      }
    },
    confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.close)) } },
  )
}

/** Home banner shown after an update, until it's opened or the app restarts (#32). */
@Composable
fun WhatsNewBanner(onClick: () -> Unit) {
  Card(
    modifier = Modifier.fillMaxWidth(),
    onClick = onClick,
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.tertiaryContainer),
    shape = MaterialTheme.shapes.extraLarge,
  ) {
    Row(Modifier.fillMaxWidth().padding(20.dp), verticalAlignment = Alignment.CenterVertically) {
      Icon(Icons.Rounded.NewReleases, null)
      Column(Modifier.padding(start = 12.dp).weight(1f)) {
        Text(stringResource(R.string.whats_new_banner_title, BuildConfig.VERSION_NAME), style = MaterialTheme.typography.titleMedium)
        Text(stringResource(R.string.whats_new_banner_body), style = MaterialTheme.typography.bodyMedium)
      }
    }
  }
}
