package io.github.teoang.haltnow.ui.pending

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.HourglassTop
import androidx.compose.material.icons.rounded.SettingsBackupRestore
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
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
import io.github.teoang.haltnow.core.SetDelay
import io.github.teoang.haltnow.ui.MainViewModel
import io.github.teoang.haltnow.ui.Screen
import io.github.teoang.haltnow.ui.components.BackTopBar
import io.github.teoang.haltnow.ui.components.ChangeText
import io.github.teoang.haltnow.ui.components.EmojiImage
import io.github.teoang.haltnow.ui.components.Format
import io.github.teoang.haltnow.ui.components.MascotImage
import io.github.teoang.haltnow.ui.components.Mood
import io.github.teoang.haltnow.ui.components.ScreenScaffold
import io.github.teoang.haltnow.ui.components.StatusCard
import io.github.teoang.haltnow.ui.screenForChange
import io.github.teoang.haltnow.ui.theme.LocalHaltColors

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
        Text(stringResource(R.string.waiting_empty_title), style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 18.dp))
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
    LazyColumn(
      contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = padding.calculateTopPadding(), bottom = padding.calculateBottomPadding() + 16.dp),
      verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
      if (state.settings.delaySeconds > 0L) {
        item {
          Text(
            stringResource(R.string.delay_desc, Format.delay(context, state.settings.delaySeconds)),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 6.dp, end = 6.dp, bottom = 6.dp),
          )
        }
      }
      items(pending, key = { it.id }) { p ->
        val line = ChangeText.describe(context, p.change, state, vm::label)
        val target = screenForChange(p.change, state)
        val cardContent: @Composable () -> Unit = {
          Column(Modifier.fillMaxWidth().padding(14.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
              Box(Modifier.size(44.dp), contentAlignment = Alignment.Center) {
                val emoji = p.change.profileId?.let { state.profile(it)?.emoji }?.takeIf { it.isNotEmpty() }
                if (emoji != null) EmojiImage(emoji, 40.dp)
                else Icon(
                  when (p.change) {
                    is RestoreBackup -> Icons.Rounded.SettingsBackupRestore
                    is SetDelay -> Icons.Rounded.HourglassTop
                    else -> Icons.Rounded.Tune
                  },
                  null,
                  Modifier.size(28.dp),
                  tint = MaterialTheme.colorScheme.primary,
                )
              }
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
        val colors = CardDefaults.cardColors(containerColor = LocalHaltColors.current.card, contentColor = MaterialTheme.colorScheme.onSurface)
        if (target != null) {
          Card(onClick = { onNavigate(target) }, colors = colors, shape = MaterialTheme.shapes.extraLarge) { cardContent() }
        } else {
          Card(colors = colors, shape = MaterialTheme.shapes.extraLarge) { cardContent() }
        }
      }
    }
  }
}
