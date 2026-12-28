package io.github.teoang.haltnow.ui.profile

import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.teoang.haltnow.R
import io.github.teoang.haltnow.core.BlockEngine
import io.github.teoang.haltnow.diagnostics.Shown
import io.github.teoang.haltnow.ui.MainViewModel
import io.github.teoang.haltnow.ui.components.ListPane
import io.github.teoang.haltnow.ui.components.PaneItem

/** Every profile, on the left of the open one: see [ListPane]. */
@Composable
fun ProfileListPane(vm: MainViewModel, selectedId: String, onSelect: (String) -> Unit, onBack: () -> Unit) {
  val state by vm.state.collectAsStateWithLifecycle()
  val now by vm.now.collectAsStateWithLifecycle()
  val conditions = remember(state, now / 1000) { vm.conditions() }
  val items = state.profiles.map { p ->
    PaneItem(
      key = p.id,
      title = Shown.name(p),
      subtitle = stringResource(
        when {
          !p.enabled -> R.string.value_off
          state.isPaused(p, now) -> R.string.status_paused
          BlockEngine.status(p, state, conditions) == BlockEngine.Status.BLOCKING -> R.string.status_blocking
          else -> R.string.status_not_blocking
        },
      ),
      selected = p.id == selectedId,
      icon = Shown.emoji(p)?.let { emoji ->
        { ProfileIconImage(emoji, 28.dp, filled = p.id == selectedId, tint = MaterialTheme.colorScheme.primary) }
      },
      onClick = { onSelect(p.id) },
    )
  }
  ListPane(stringResource(R.string.profiles_title), items, onBack)
}
