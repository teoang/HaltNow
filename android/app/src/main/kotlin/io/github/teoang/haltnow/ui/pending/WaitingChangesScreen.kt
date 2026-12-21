package io.github.teoang.haltnow.ui.pending

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.teoang.haltnow.R
import io.github.teoang.haltnow.core.RestoreBackup
import io.github.teoang.haltnow.ui.MainViewModel
import io.github.teoang.haltnow.ui.Screen
import io.github.teoang.haltnow.ui.components.BackTopBar
import io.github.teoang.haltnow.ui.components.ChangeText
import io.github.teoang.haltnow.ui.components.Format
import io.github.teoang.haltnow.ui.components.Hal
import io.github.teoang.haltnow.ui.components.HalMood
import io.github.teoang.haltnow.ui.components.StatusCard
import io.github.teoang.haltnow.ui.screenForChange

/** Every change waiting for the Time Delay: what, how long is left, Cancel. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WaitingChangesScreen(
  vm: MainViewModel,
  onBack: () -> Unit,
  onNavigate: (Screen) -> Unit = {},
) {
  val state by vm.state.collectAsStateWithLifecycle()
  val now by vm.now.collectAsStateWithLifecycle()
  val context = LocalContext.current
  val scroll = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
  val pending = state.pending.sortedBy { it.appliesAt }
  // A waiting restore drops everything still in the queue when it applies.
  val restoreAt = pending.firstOrNull { it.change is RestoreBackup }?.appliesAt

  Scaffold(
    modifier = Modifier.nestedScroll(scroll.nestedScrollConnection),
    topBar = {
      BackTopBar(
        title = stringResource(R.string.waiting_title),
        onBack = onBack,
        scroll = scroll,
        actions = {
          if (pending.size >= 2) {
            TextButton(onClick = vm::cancelAll) { Text(stringResource(R.string.cancel_all)) }
          }
        },
      )
    },
  ) { padding ->
    if (pending.isEmpty()) {
      Column(
        Modifier.fillMaxSize().padding(padding).padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
      ) {
        Hal(HalMood.PROUD, size = 160.dp)
        Text(stringResource(R.string.waiting_empty_title), style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(top = 16.dp))
        Text(
          stringResource(R.string.waiting_empty_body),
          style = MaterialTheme.typography.bodyMedium,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          textAlign = TextAlign.Center,
          modifier = Modifier.padding(top = 4.dp),
        )
      }
      return@Scaffold
    }
    LazyColumn(
      contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = padding.calculateTopPadding(), bottom = padding.calculateBottomPadding() + 16.dp),
      verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      if (state.settings.delaySeconds > 0L) {
        item {
          Text(
            stringResource(R.string.delay_desc, Format.delay(context, state.settings.delaySeconds)),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 4.dp, vertical = 4.dp),
          )
        }
      }
      items(pending, key = { it.id }) { p ->
        val line = ChangeText.describe(context, p.change, state, vm::label)
        val target = screenForChange(p.change, state)
        val cardContent: @Composable () -> Unit = {
          Column(Modifier.fillMaxWidth().padding(16.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
              Column(Modifier.weight(1f)) {
                Text(line.item, style = MaterialTheme.typography.titleMedium)
                Text(
                  stringResource(R.string.changing_to, line.newValue),
                  style = MaterialTheme.typography.bodyMedium,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                  modifier = Modifier.padding(top = 2.dp),
                )
              }
              if (target != null) {
                Icon(
                  Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                  contentDescription = null,
                  tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
              }
            }
            if (restoreAt != null && p.change !is RestoreBackup && p.appliesAt >= restoreAt) {
              Text(
                stringResource(R.string.replaced_by_restore),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.padding(top = 10.dp),
              )
            }
            StatusCard(
              text = stringResource(
                R.string.locked_for,
                Format.countdown(context, Format.remaining(p.appliesAt, p.createdAt, now)),
              ),
              action = stringResource(R.string.cancel),
              onAction = { vm.cancel(p.id) },
              modifier = Modifier.padding(top = 10.dp),
            )
          }
        }
        val colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)
        if (target != null) {
          Card(onClick = { onNavigate(target) }, colors = colors, shape = MaterialTheme.shapes.extraLarge) { cardContent() }
        } else {
          Card(colors = colors, shape = MaterialTheme.shapes.extraLarge) { cardContent() }
        }
      }
    }
  }
}
