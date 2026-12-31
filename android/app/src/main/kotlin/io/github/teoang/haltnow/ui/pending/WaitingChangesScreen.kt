package io.github.teoang.haltnow.ui.pending

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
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
import io.github.teoang.haltnow.diagnostics.Shown
import io.github.teoang.haltnow.ui.MainViewModel
import io.github.teoang.haltnow.ui.Screen
import io.github.teoang.haltnow.ui.components.BackTopBar
import io.github.teoang.haltnow.ui.components.ChangeText
import io.github.teoang.haltnow.ui.components.Chevron
import io.github.teoang.haltnow.ui.components.Format
import io.github.teoang.haltnow.ui.components.Group
import io.github.teoang.haltnow.ui.components.GroupStatus
import io.github.teoang.haltnow.ui.components.LeadIcon
import io.github.teoang.haltnow.ui.components.MascotImage
import io.github.teoang.haltnow.ui.components.Mood
import io.github.teoang.haltnow.ui.components.NameText
import io.github.teoang.haltnow.ui.components.ScreenScaffold
import io.github.teoang.haltnow.ui.components.SectionHeader
import io.github.teoang.haltnow.ui.components.StatusCard
import io.github.teoang.haltnow.ui.components.backBarScroll
import io.github.teoang.haltnow.ui.theme.LocalHaltColors

/**
 * Every change waiting for the Time Delay, grouped by profile / Dumbphone mode / Unblock /
 * Settings (ordered by soonest to apply), using the same [Group] + [LeadIcon] style as the rest of
 * the app.
 */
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
  val scroll = backBarScroll()
  val pending = state.pending.sortedBy { it.appliesAt }
  // A waiting restore drops everything still in the queue when it applies.
  val restoreAt = pending.firstOrNull { it.change is RestoreBackup }?.appliesAt
  val grouped = pending.map { it to changeInfo(it.change, state) }.groupBy { (_, info) -> info.group }

  ScreenScaffold(
    modifier = Modifier.nestedScroll(scroll.nestedScrollConnection),
    topBar = {
      BackTopBar(
        title = stringResource(R.string.waiting_title),
        onBack = onBack,
        scroll = scroll,
        actions = {
          if (pending.size >= 2) {
            val halt = LocalHaltColors.current
            Button(
              onClick = vm::cancelAll,
              colors = ButtonDefaults.buttonColors(containerColor = halt.card, contentColor = MaterialTheme.colorScheme.onSurface),
              contentPadding = PaddingValues(horizontal = 18.dp),
              modifier = Modifier.heightIn(min = 48.dp),
            ) { Text(stringResource(R.string.cancel_all)) }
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
        MascotImage(state.settings.mascot, Mood.HAPPY, size = 200.dp)
        Text(
          stringResource(R.string.waiting_empty_title),
          style = MaterialTheme.typography.headlineSmall,
          textAlign = TextAlign.Center,
          modifier = Modifier.padding(top = 18.dp),
        )
        Text(
          stringResource(R.string.waiting_empty_body),
          style = MaterialTheme.typography.bodyLarge,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          textAlign = TextAlign.Center,
          modifier = Modifier.padding(top = 4.dp),
        )
      }
      return@ScreenScaffold
    }

    Column(
      Modifier
        .padding(top = padding.calculateTopPadding())
        .verticalScroll(rememberScrollState())
        .padding(bottom = padding.calculateBottomPadding() + 24.dp),
    ) {
      grouped.forEach { (group, items) ->
        val header = when (group) {
          is WaitingGroup.Profile -> state.profile(group.id)?.let(Shown::name).orEmpty()
          WaitingGroup.Dumbphone -> stringResource(R.string.quick_block_title)
          WaitingGroup.Unblock -> stringResource(R.string.unblock)
          WaitingGroup.Settings -> stringResource(R.string.nav_settings)
        }
        if (header.isNotEmpty()) SectionHeader(header)
        Group {
          items.forEach { (p, info) ->
            val line = ChangeText.describe(context, p.change, state, vm::label, appliesAt = p.appliesAt, includeScope = false)
            val target = info.screen
            Row(
              Modifier
                .fillMaxWidth()
                .then(if (target != null) Modifier.clickable { onNavigate(target) } else Modifier)
                .heightIn(min = 64.dp)
                .padding(horizontal = 14.dp, vertical = 11.dp),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
              info.icon()
              Column(Modifier.weight(1f)) {
                NameText(line.item, style = MaterialTheme.typography.titleMedium)
                if (line.detail != null) {
                  NameText(
                    line.detail,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                  )
                }
              }
              if (target != null) Chevron()
            }
            GroupStatus {
              Column(Modifier.fillMaxWidth().padding(bottom = 6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                if (restoreAt != null && p.change !is RestoreBackup && p.appliesAt >= restoreAt) {
                  Text(
                    stringResource(R.string.replaced_by_restore),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.padding(horizontal = 4.dp),
                  )
                }
                StatusCard(
                  text = stringResource(line.countdownRes, Format.waiting(context, p, now)),
                  action = stringResource(R.string.cancel),
                  onAction = { vm.cancel(p.id) },
                )
              }
            }
          }
        }
      }
      if (state.settings.delaySeconds > 0L) {
        Text(
          stringResource(R.string.delay_desc, Format.delay(context, state.settings.delaySeconds)),
          style = MaterialTheme.typography.bodyMedium,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          modifier = Modifier.padding(horizontal = 32.dp, vertical = 16.dp),
        )
      }
    }
  }
}
