package io.github.teoang.haltnow.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.teoang.haltnow.R
import io.github.teoang.haltnow.core.Change
import io.github.teoang.haltnow.core.PendingChange
import io.github.teoang.haltnow.core.Relock
import io.github.teoang.haltnow.ui.MainViewModel
import io.github.teoang.haltnow.ui.theme.LocalStatusColors

private data class Watched(val pending: PendingChange, val relock: Change?, val applied: Boolean = false)

/**
 * The status card under an element with a waiting change (SPEC §6): orange "Locked for …"
 * with Cancel while it waits, then green "Unlocked" with Relock if the user is watching when
 * it applies. Shows nothing when the field has no waiting change.
 */
@Composable
fun FieldStatus(vm: MainViewModel, field: String, modifier: Modifier = Modifier, showValue: Boolean = true) {
  val state by vm.state.collectAsStateWithLifecycle()
  val now by vm.now.collectAsStateWithLifecycle()
  val pending = state.pendingOn(field)
  var watched by remember(field) { mutableStateOf<Watched?>(null) }

  LaunchedEffect(pending?.id) {
    val w = watched
    watched = when {
      pending != null -> Watched(pending, Relock.of(pending.change, state))
      w != null && !w.applied && vm.now.value >= w.pending.appliesAt -> w.copy(applied = true)
      else -> null
    }
  }

  val w = watched
  AnimatedVisibility(
    visible = pending != null || w?.applied == true,
    enter = fadeIn() + expandVertically(),
    exit = fadeOut() + shrinkVertically(),
    modifier = modifier,
  ) {
    val shown = pending ?: w?.pending ?: return@AnimatedVisibility
    val context = LocalContext.current
    Column(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
      if (showValue) {
        val line = ChangeText.describe(context, shown.change, state, vm::label)
        Text(
          stringResource(R.string.changing_to, line.newValue),
          style = MaterialTheme.typography.bodyMedium,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          modifier = Modifier.padding(start = 4.dp, bottom = 4.dp),
        )
      }
      if (pending != null) {
        StatusCard(
          locked = true,
          text = stringResource(R.string.locked_for, Format.duration(context, pending.appliesAt - now)),
          action = stringResource(R.string.cancel),
          onAction = { vm.cancel(pending.id) },
        )
      } else if (w != null) {
        StatusCard(
          locked = false,
          text = stringResource(R.string.unlocked),
          action = if (w.relock != null) stringResource(R.string.relock) else null,
          onAction = { w.relock?.let { vm.submit(it) }; watched = null },
        )
      }
    }
  }
}

@Composable
fun StatusCard(locked: Boolean, text: String, action: String?, onAction: () -> Unit, modifier: Modifier = Modifier) {
  val colors = LocalStatusColors.current
  val bg: Color = if (locked) colors.waiting else colors.unlocked
  val fg: Color = if (locked) colors.onWaiting else colors.onUnlocked
  Surface(color = bg, contentColor = fg, shape = RoundedCornerShape(16.dp), modifier = modifier.fillMaxWidth()) {
    Row(
      Modifier.padding(start = 16.dp, end = 8.dp, top = 6.dp, bottom = 6.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      Icon(if (locked) Icons.Rounded.Lock else Icons.Rounded.LockOpen, null, Modifier.size(20.dp))
      Text(text, style = MaterialTheme.typography.labelLarge, modifier = Modifier.weight(1f))
      if (action != null) TextButton(onClick = onAction) { Text(action, color = fg) }
    }
  }
}
