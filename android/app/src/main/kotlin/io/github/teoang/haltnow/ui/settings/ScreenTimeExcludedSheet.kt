package io.github.teoang.haltnow.ui.settings

import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.teoang.haltnow.R
import io.github.teoang.haltnow.core.AppCategory
import io.github.teoang.haltnow.core.Categories
import io.github.teoang.haltnow.core.SetScreenTimeExcluded
import io.github.teoang.haltnow.data.AppEntry
import io.github.teoang.haltnow.ui.MainViewModel
import io.github.teoang.haltnow.ui.components.AddRow
import io.github.teoang.haltnow.ui.components.AppIcon
import io.github.teoang.haltnow.ui.components.AppIcons
import io.github.teoang.haltnow.ui.components.FieldStatus
import io.github.teoang.haltnow.ui.components.Format
import io.github.teoang.haltnow.ui.components.Group
import io.github.teoang.haltnow.ui.components.GroupStatus
import io.github.teoang.haltnow.ui.components.HaltSheet
import io.github.teoang.haltnow.ui.profile.AppPicker
import io.github.teoang.haltnow.ui.profile.AppSelection
import io.github.teoang.haltnow.ui.profile.PickMode

/** Summary line for the Excluded from screen time row ("None", or "YAZIO and Maps"). */
fun excludedScreenTimeSubtitle(context: Context, excluded: Set<String>, label: (String) -> String): String =
  if (excluded.isEmpty()) context.getString(R.string.none)
  else Format.list(context, excluded.map(label).sortedBy { it.lowercase() })

/**
 * Sheet managing apps excluded from Statistics and daily Screen time limits.
 * Removing an app is immediate (× button); adding apps uses [AppPicker] and respects Time Delay
 * whenever an enabled profile has a daily Screen time limit.
 */
@Composable
fun ScreenTimeExcludedSheet(
  vm: MainViewModel,
  onDismiss: () -> Unit,
) {
  val state by vm.state.collectAsStateWithLifecycle()
  val apps by vm.apps.collectAsStateWithLifecycle()
  val stats by vm.stats.collectAsStateWithLifecycle()
  var picking by rememberSaveable { mutableStateOf(false) }

  val excluded = state.settings.excludedFromScreenTime
  val sortedExcluded = remember(excluded, apps) {
    excluded.sortedBy { vm.label(it).lowercase() }
  }
  val pendingFields = remember(state.pending) {
    state.pending.filter { it.change is SetScreenTimeExcluded }.map { it.change.field }
  }

  HaltSheet(
    title = stringResource(R.string.setting_screen_time_excluded),
    subtitle = stringResource(R.string.screen_time_excluded_sheet_desc),
    onDismiss = onDismiss,
    other = stringResource(R.string.close),
    contentPadding = 0.dp,
  ) {
    Group {
      if (sortedExcluded.isEmpty() && pendingFields.isEmpty()) {
        Text(
          stringResource(R.string.screen_time_excluded_empty),
          style = MaterialTheme.typography.bodyMedium,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp),
        )
      }
      sortedExcluded.forEach { pkg ->
        key(pkg) {
          ExcludedAppRow(
            pkg = pkg,
            label = vm.label(pkg),
            onRemove = { vm.submit(SetScreenTimeExcluded(pkg, false)) },
          )
        }
      }
      AddRow(stringResource(R.string.add_apps), icon = AppIcons.Add) {
        if (apps.isNotEmpty()) picking = true
      }
      GroupStatus {
        pendingFields.forEach { field -> key(field) { FieldStatus(vm, field) } }
      }
    }
  }

  val context = LocalContext.current
  val pickable = remember(apps) {
    val self = AppEntry(context.packageName, vm.label(context.packageName))
    (apps + self).distinctBy { it.packageName }.sortedBy { it.label.lowercase() }
  }

  if (picking) {
    val members = remember(pickable) {
      AppCategory.entries.mapNotNull { c ->
        pickable.filter { Categories.of(it.packageName) == c.id }.takeIf { it.isNotEmpty() }?.let { c to it }
      }.toMap()
    }
    val usageToday = stats.days[vm.statsToday().toString()]?.msByApp.orEmpty()
    // Include apps already waiting to be excluded so their pending countdown isn't disturbed unless unchecked.
    val chosen = remember(picking) {
      state.pending.map { it.change }.filterIsInstance<SetScreenTimeExcluded>()
        .fold(excluded) { set, c -> if (c.excluded) set + c.packageName else set - c.packageName }
    }
    AppPicker(
      mode = PickMode.EXCLUDE,
      apps = pickable,
      initial = AppSelection(apps = chosen.associateWith { true }),
      categoryOf = Categories::of,
      members = members,
      locked = emptyMap(),
      lockedCategories = emptyMap(),
      usageToday = usageToday,
      onDone = { sel ->
        picking = false
        val next = pickable
          .filter { sel.isSelected(it.packageName, Categories::of) }
          .mapTo(LinkedHashSet()) { it.packageName }
        val changes = (next - chosen).map { SetScreenTimeExcluded(it, true) } +
          (chosen - next).map { SetScreenTimeExcluded(it, false) }
        if (changes.isNotEmpty()) vm.submit(changes)
      },
      onDismiss = { picking = false },
    )
  }
}

@Composable
private fun ExcludedAppRow(pkg: String, label: String, onRemove: () -> Unit) {
  Row(
    Modifier.fillMaxWidth().heightIn(min = 60.dp).padding(start = 14.dp, end = 6.dp, top = 8.dp, bottom = 8.dp),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(14.dp),
  ) {
    AppIcon(pkg, 40.dp)
    Text(
      label,
      style = MaterialTheme.typography.titleMedium,
      maxLines = 1,
      overflow = TextOverflow.Ellipsis,
      modifier = Modifier.weight(1f),
    )
    IconButton(onClick = onRemove) {
      Icon(
        painterResource(AppIcons.Close),
        contentDescription = stringResource(R.string.remove),
        tint = MaterialTheme.colorScheme.onSurfaceVariant,
      )
    }
  }
}
