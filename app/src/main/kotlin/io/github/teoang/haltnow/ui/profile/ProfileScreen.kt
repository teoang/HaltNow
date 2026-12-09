package io.github.teoang.haltnow.ui.profile

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.DriveFileRenameOutline
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.teoang.haltnow.R
import io.github.teoang.haltnow.core.BlockEngine
import io.github.teoang.haltnow.core.BlockMode
import io.github.teoang.haltnow.core.Change
import io.github.teoang.haltnow.core.DeleteProfile
import io.github.teoang.haltnow.core.Profile
import io.github.teoang.haltnow.core.ProfileDiff
import io.github.teoang.haltnow.core.ProfileOption
import io.github.teoang.haltnow.core.SetEnabled
import io.github.teoang.haltnow.core.get
import io.github.teoang.haltnow.ui.MainViewModel
import io.github.teoang.haltnow.ui.components.BackTopBar
import io.github.teoang.haltnow.ui.components.ChangeText
import io.github.teoang.haltnow.ui.components.CountBadge
import io.github.teoang.haltnow.ui.components.FieldStatus
import io.github.teoang.haltnow.ui.components.Format
import io.github.teoang.haltnow.ui.components.Group
import io.github.teoang.haltnow.ui.components.SaveSummaryDialog
import io.github.teoang.haltnow.ui.components.SettingRow
import io.github.teoang.haltnow.ui.components.StatusChip
import io.github.teoang.haltnow.ui.components.saveOrAsk
import io.github.teoang.haltnow.ui.theme.LocalStatusColors

private enum class Section(val title: Int, val prefix: String) {
  APPS(R.string.field_apps, "app"),
  SITES(R.string.field_sites, "site"),
  LIMITS(R.string.wizard_limits, "limit"),
  WHEN(R.string.field_when, "when"),
  OPTIONS(R.string.wizard_options, "option"),
}

/** Fields of a section, to count its waiting changes. */
private fun Section.owns(field: String, id: String): Boolean {
  val rest = field.removePrefix("p/$id/")
  return when (this) {
    Section.APPS -> rest.startsWith("app") || rest.startsWith("new_app/")
    Section.SITES -> rest.startsWith("site")
    Section.LIMITS -> rest.startsWith("limit/")
    Section.WHEN -> rest == "always" || rest.startsWith("day/") || rest == "start" || rest == "end" || rest == "place"
    Section.OPTIONS -> rest.startsWith("option/")
  }
}

/**
 * Editing a profile. Edits go into a draft; Save turns the draft into granular changes, each
 * going through the Time Delay on its own. The on/off switch applies (or waits) right away.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProfileScreen(vm: MainViewModel, id: String, onBack: () -> Unit) {
  val state by vm.state.collectAsStateWithLifecycle()
  val now by vm.now.collectAsStateWithLifecycle()
  val apps by vm.apps.collectAsStateWithLifecycle()
  val saved = state.profile(id)
  if (saved == null) {
    LaunchedEffect(Unit) { onBack() }
    return
  }
  val context = LocalContext.current
  var base by remember { mutableStateOf(saved) }
  var draft by remember { mutableStateOf(saved) }
  // Waiting changes that apply while the page is open update the draft, unless it was edited.
  LaunchedEffect(saved) {
    if (draft == base) draft = saved
    base = saved
  }
  val changes: List<Change> = remember(saved, draft) { ProfileDiff.changes(saved, draft.copy(enabled = saved.enabled)) }
  var section by rememberSaveable { mutableStateOf<Section?>(null) }
  var summary by remember { mutableStateOf<List<Change>?>(null) }
  var confirmDelete by remember { mutableStateOf(false) }
  var confirmDiscard by remember { mutableStateOf(false) }
  var renaming by remember { mutableStateOf(false) }
  var menu by remember { mutableStateOf(false) }

  val leave = { if (changes.isNotEmpty()) confirmDiscard = true else onBack() }
  BackHandler { if (section != null) section = null else leave() }

  val save = { vm.saveOrAsk(changes) { summary = it } }
  val status: StatusSlot = { field -> FieldStatus(vm, field) }
  val scroll = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()

  Scaffold(
    modifier = Modifier.nestedScroll(scroll.nestedScrollConnection),
    topBar = {
      BackTopBar(
        title = section?.let { stringResource(it.title) } ?: draft.name,
        onBack = { if (section != null) section = null else leave() },
        scroll = scroll,
      ) {
        if (section == null) {
          IconButton(onClick = { menu = true }) { Icon(Icons.Rounded.MoreVert, stringResource(R.string.more)) }
          DropdownMenu(menu, onDismissRequest = { menu = false }) {
            DropdownMenuItem(
              text = { Text(stringResource(R.string.rename)) },
              leadingIcon = { Icon(Icons.Rounded.DriveFileRenameOutline, null) },
              onClick = { menu = false; renaming = true },
            )
            DropdownMenuItem(
              text = { Text(stringResource(R.string.delete_profile)) },
              leadingIcon = { Icon(Icons.Rounded.Delete, null) },
              enabled = state.pendingOn("p/$id/delete") == null,
              onClick = { menu = false; confirmDelete = true },
            )
          }
        }
      }
    },
    bottomBar = {
      if (changes.isNotEmpty()) {
        Surface(tonalElevation = 3.dp) {
          Row(
            Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            Text(
              pluralStringResource(R.plurals.unsaved_changes, changes.size, changes.size),
              style = MaterialTheme.typography.bodyMedium,
              modifier = Modifier.weight(1f),
            )
            OutlinedButton(onClick = { draft = saved }) { Text(stringResource(R.string.discard)) }
            Button(onClick = save) { Text(stringResource(R.string.save)) }
          }
        }
      }
    },
  ) { padding ->
    val listPadding = PaddingValues(top = padding.calculateTopPadding(), bottom = padding.calculateBottomPadding() + 16.dp)
    when (section) {
      Section.APPS -> AppsEditor(draft, apps, { draft = it }, listPadding, status)
      Section.SITES -> SitesEditor(draft, { draft = it }, listPadding, status)
      Section.LIMITS -> LimitsEditor(draft, apps, vm::label, { draft = it }, listPadding, status)
      Section.WHEN -> Column(Modifier.padding(padding).verticalScroll(rememberScrollState())) {
        WhenEditor(draft, { draft = it }, status)
      }
      Section.OPTIONS -> Column(Modifier.padding(padding).verticalScroll(rememberScrollState())) {
        OptionsEditor(draft, { draft = it }, status)
      }
      null -> Column(
        Modifier.padding(padding).verticalScroll(rememberScrollState()).padding(bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
      ) {
        val conditions = remember(state, now / 1000) { vm.conditions() }
        val sc = LocalStatusColors.current
        val blocking = BlockEngine.status(saved, state, conditions) == BlockEngine.Status.BLOCKING && !state.onVacation(now)
        Surface(
          color = if (blocking) sc.blocking else MaterialTheme.colorScheme.surfaceContainerHigh,
          contentColor = if (blocking) sc.onBlocking else MaterialTheme.colorScheme.onSurface,
          shape = MaterialTheme.shapes.extraLarge,
          modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
        ) {
          Column(Modifier.padding(20.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
              Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.profile_switch), style = MaterialTheme.typography.titleMedium)
                StatusChip(BlockEngine.status(saved, state, conditions), state.onVacation(now))
              }
              Switch(checked = saved.enabled, onCheckedChange = { vm.submit(SetEnabled(id, it)) })
            }
            FieldStatus(vm, "p/$id/enabled", Modifier.padding(top = 8.dp))
            FieldStatus(vm, "p/$id/delete", Modifier.padding(top = 8.dp))
            FieldStatus(vm, "p/$id/name", Modifier.padding(top = 8.dp))
          }
        }
        Group {
          Section.entries.forEach { s ->
            val waiting = state.pendingFor(id).count { s.owns(it.change.field, id) }
            SettingRow(
              title = stringResource(s.title),
              subtitle = sectionSummary(context, s, draft, vm::label),
              icon = when (s) {
                Section.APPS -> Icons.Rounded.Apps
                Section.SITES -> Icons.Rounded.Language
                Section.LIMITS -> Icons.Rounded.Timer
                Section.WHEN -> Icons.Rounded.Schedule
                Section.OPTIONS -> Icons.Rounded.Tune
              },
              onClick = { section = s },
              trailing = if (waiting > 0) ({ CountBadge(waiting, LocalStatusColors.current.onWaiting) }) else null,
            )
          }
        }
      }
    }
  }

  summary?.let {
    SaveSummaryDialog(vm, it, onConfirm = { summary = null; section = null }, onDismiss = { summary = null })
  }
  if (confirmDelete) {
    AlertDialog(
      onDismissRequest = { confirmDelete = false },
      icon = { Icon(Icons.Rounded.Delete, null) },
      title = { Text(stringResource(R.string.delete_profile_title, saved.name)) },
      text = {
        Text(
          if (saved.enabled && state.settings.strictMode) {
            stringResource(R.string.delete_profile_waits, Format.delay(context, state.settings.delaySeconds))
          } else {
            stringResource(R.string.delete_profile_body)
          },
        )
      },
      confirmButton = {
        TextButton(onClick = {
          confirmDelete = false
          val queued = vm.submit(DeleteProfile(id))
          if (queued.isEmpty()) onBack()
        }) { Text(stringResource(R.string.delete)) }
      },
      dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text(stringResource(R.string.cancel)) } },
    )
  }
  if (confirmDiscard) {
    AlertDialog(
      onDismissRequest = { confirmDiscard = false },
      title = { Text(stringResource(R.string.discard_title)) },
      confirmButton = { TextButton(onClick = { confirmDiscard = false; onBack() }) { Text(stringResource(R.string.discard)) } },
      dismissButton = { TextButton(onClick = { confirmDiscard = false }) { Text(stringResource(R.string.keep_editing)) } },
    )
  }
  if (renaming) {
    var name by remember { mutableStateOf(draft.name) }
    AlertDialog(
      onDismissRequest = { renaming = false },
      title = { Text(stringResource(R.string.rename)) },
      text = { NameEditor(draft.copy(name = name), { name = it.name }) },
      confirmButton = {
        TextButton(enabled = name.isNotBlank(), onClick = { draft = draft.copy(name = name.trim()); renaming = false }) {
          Text(stringResource(R.string.done))
        }
      },
      dismissButton = { TextButton(onClick = { renaming = false }) { Text(stringResource(R.string.cancel)) } },
    )
  }
}

private fun sectionSummary(context: android.content.Context, s: Section, p: Profile, label: (String) -> String): String = when (s) {
  Section.APPS -> when {
    p.appMode == BlockMode.ALL_EXCEPT -> context.getString(R.string.summary_all_apps_except, p.apps.size)
    p.apps.isEmpty() -> context.getString(R.string.none)
    else -> p.apps.map(label).sorted().take(4).joinToString(", ") + if (p.apps.size > 4) " +${p.apps.size - 4}" else ""
  }
  Section.SITES -> when {
    p.siteMode == BlockMode.ALL_EXCEPT -> context.getString(R.string.summary_all_sites_except, p.sites.size)
    p.sites.isEmpty() -> context.getString(R.string.none)
    else -> p.sites.sorted().take(3).joinToString(", ") + if (p.sites.size > 3) " +${p.sites.size - 3}" else ""
  }
  Section.LIMITS -> if (p.limits.isEmpty()) context.getString(R.string.none)
  else context.resources.getQuantityString(R.plurals.summary_limits, p.limits.size, p.limits.size)
  Section.WHEN -> if (p.alwaysOn) context.getString(R.string.when_always_long)
  else context.getString(
    R.string.summary_schedule,
    Format.days(context, p.days),
    Format.minuteOfDay(context, p.startMinute),
    Format.minuteOfDay(context, p.endMinute),
  )
  Section.OPTIONS -> ProfileOption.entries.filter { p.options.get(it) }.joinToString(", ") { ChangeText.optionTitle(context, it) }
    .ifEmpty { context.getString(R.string.none) }
}
