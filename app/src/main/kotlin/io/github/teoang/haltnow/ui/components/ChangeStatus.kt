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
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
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
import io.github.teoang.haltnow.core.PendingChange
import io.github.teoang.haltnow.ui.MainViewModel
import io.github.teoang.haltnow.ui.theme.LocalStatusColors

/**
 * The status card under an element with a waiting change (SPEC §6): orange "Locked for …"
 * with Cancel while it waits. It goes away when the change applies (#16).
 */
@Composable
fun FieldStatus(vm: MainViewModel, field: String, modifier: Modifier = Modifier, showValue: Boolean = true) {
  val state by vm.state.collectAsStateWithLifecycle()
  val now by vm.now.collectAsStateWithLifecycle()
  val pending = state.pendingOn(field)
  // Kept while the card animates out after the change applies.
  var last by remember(field) { mutableStateOf<PendingChange?>(null) }
  if (pending != null) last = pending

  AnimatedVisibility(
    visible = pending != null,
    enter = fadeIn() + expandVertically(),
    exit = fadeOut() + shrinkVertically(),
    modifier = modifier,
  ) {
    val shown = pending ?: last ?: return@AnimatedVisibility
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
      StatusCard(
        text = stringResource(
          R.string.locked_for,
          Format.countdown(context, Format.remaining(shown.appliesAt, shown.createdAt, now)),
        ),
        action = stringResource(R.string.cancel),
        onAction = { if (pending != null) vm.cancel(pending.id) },
      )
    }
  }
}

@Composable
fun StatusCard(text: String, action: String?, onAction: () -> Unit, modifier: Modifier = Modifier) {
  val colors = LocalStatusColors.current
  val bg: Color = colors.waiting
  val fg: Color = colors.onWaiting
  Surface(color = bg, contentColor = fg, shape = RoundedCornerShape(16.dp), modifier = modifier.fillMaxWidth()) {
    Row(
      Modifier.padding(start = 16.dp, end = 8.dp, top = 6.dp, bottom = 6.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      Icon(Icons.Rounded.Lock, null, Modifier.size(20.dp))
      Text(text, style = MaterialTheme.typography.labelLarge, modifier = Modifier.weight(1f))
      if (action != null) TextButton(onClick = onAction) { Text(action, color = fg) }
    }
  }
}
