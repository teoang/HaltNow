package io.github.teoang.haltnow.ui.home

import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.DoNotDisturbOn
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.NotificationsOff
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.teoang.haltnow.R
import io.github.teoang.haltnow.core.AppCategory
import io.github.teoang.haltnow.core.Categories
import io.github.teoang.haltnow.core.DUMBPHONE_MAX_MINUTES
import io.github.teoang.haltnow.core.DUMBPHONE_MIN_MINUTES
import io.github.teoang.haltnow.core.FieldKeys
import io.github.teoang.haltnow.core.Permission
import io.github.teoang.haltnow.core.ProfileOption
import io.github.teoang.haltnow.core.SetDumbphoneApp
import io.github.teoang.haltnow.core.SetDumbphoneDnd
import io.github.teoang.haltnow.core.SetDumbphoneDurations
import io.github.teoang.haltnow.core.SetDumbphoneOption
import io.github.teoang.haltnow.core.SetSkipDumbphoneCountdown
import io.github.teoang.haltnow.data.AppEntry
import io.github.teoang.haltnow.guard.NotificationGuard
import io.github.teoang.haltnow.ui.MainViewModel
import io.github.teoang.haltnow.ui.components.AddRow
import io.github.teoang.haltnow.ui.components.AppIcon
import io.github.teoang.haltnow.ui.components.BackTopBar
import io.github.teoang.haltnow.ui.components.Chevron
import io.github.teoang.haltnow.ui.components.FieldStatus
import io.github.teoang.haltnow.ui.components.Format
import io.github.teoang.haltnow.ui.components.Group
import io.github.teoang.haltnow.ui.components.GroupStatus
import io.github.teoang.haltnow.ui.components.HaltSheet
import io.github.teoang.haltnow.ui.components.ScreenScaffold
import io.github.teoang.haltnow.ui.components.SectionHeader
import io.github.teoang.haltnow.ui.components.SplitSwitchSettingRow
import io.github.teoang.haltnow.ui.components.StepButton
import io.github.teoang.haltnow.ui.components.SwitchSettingRow
import io.github.teoang.haltnow.ui.components.backBarScroll
import io.github.teoang.haltnow.ui.components.segmentTick
import io.github.teoang.haltnow.ui.components.stepTick
import io.github.teoang.haltnow.ui.profile.AppPicker
import io.github.teoang.haltnow.ui.profile.AppSelection
import io.github.teoang.haltnow.ui.profile.DndDisplayEditor
import io.github.teoang.haltnow.ui.profile.PickMode
import io.github.teoang.haltnow.ui.profile.StatusSlot
import io.github.teoang.haltnow.ui.profile.dndEffects

private data class AllowPick(val focus: String? = null)

private val DURATION_PRESETS = listOf(10, 15, 30, 45, 60, 120, 180, 360)
private const val DURATION_STEP_MINUTES = 5

/** Customization page for Dumbphone mode: allowed apps, durations, runtime options and DND. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DumbphoneScreen(
  vm: MainViewModel,
  onBack: () -> Unit,
  openDnd: Boolean = false,
  hasNotificationAccess: (Context) -> Boolean = NotificationGuard::isGranted,
) {
  val state by vm.state.collectAsStateWithLifecycle()
  val apps by vm.apps.collectAsStateWithLifecycle()
  val alwaysAllowed by vm.alwaysAllowed.collectAsStateWithLifecycle()
  val stats by vm.stats.collectAsStateWithLifecycle()
  val context = LocalContext.current
  val d = state.settings.dumbphone

  var dndDisplay by rememberSaveable { mutableStateOf(openDnd) }
  LaunchedEffect(openDnd) { if (openDnd) dndDisplay = true }
  val goBack: () -> Unit = { if (dndDisplay) dndDisplay = false else onBack() }
  BackHandler(enabled = dndDisplay) { dndDisplay = false }

  var picking by remember { mutableStateOf<AllowPick?>(null) }
  var editingSlot by remember { mutableStateOf<Int?>(null) }

  val isPending: (String) -> Boolean = { field -> state.pendingOn(field) != null }
  val status: StatusSlot = { field -> FieldStatus(vm, field) }

  val scroll = backBarScroll()
  ScreenScaffold(
    modifier = Modifier.nestedScroll(scroll.nestedScrollConnection),
    topBar = {
      BackTopBar(
        title = stringResource(if (dndDisplay) R.string.option_dnd else R.string.quick_block_title),
        onBack = goBack,
        scroll = scroll,
      )
    },
  ) { padding ->
    val contentMod = Modifier
      .padding(top = padding.calculateTopPadding())
      .verticalScroll(rememberScrollState())
      .padding(bottom = padding.calculateBottomPadding() + 24.dp)

    if (dndDisplay) {
      Column(contentMod) {
        DndDisplayEditor(
          doNotDisturb = d.doNotDisturb,
          dnd = d::dnd,
          onToggleDnd = { vm.submit(SetDumbphoneOption(ProfileOption.DO_NOT_DISTURB, it)) },
          onSetDnd = { k, v -> vm.submit(SetDumbphoneDnd(k, v)) },
          dndField = FieldKeys.dumbphoneOption(ProfileOption.DO_NOT_DISTURB),
          keyField = FieldKeys::dumbphoneDnd,
          dndDescription = stringResource(R.string.dumbphone_dnd_desc),
          status = status,
          isPending = isPending,
        )
      }
      return@ScreenScaffold
    }

    val always = remember(apps, alwaysAllowed) { apps.filter { it.packageName in alwaysAllowed } }
    val pickable = remember(apps, alwaysAllowed) { apps.filter { it.packageName !in alwaysAllowed } }
    val defaultAllowed = remember(alwaysAllowed) { vm.installed.quickBlockAllowlist() - alwaysAllowed }
    val currentAllowed = remember(d.allowedApps, defaultAllowed, alwaysAllowed) {
      (d.allowedApps ?: defaultAllowed) - alwaysAllowed
    }
    val allowedEntries = remember(pickable, currentAllowed) {
      pickable.filter { it.packageName in currentAllowed }
    }
    val members = remember(pickable) {
      AppCategory.entries
        .associateWith { c -> pickable.filter { Categories.of(it.packageName) == c.id } }
        .filterValues { it.isNotEmpty() }
    }
    val usageToday = stats.days[vm.statsToday().toString()]?.msByApp.orEmpty()

    val needsAccess = d.needsNotificationAccess
    var resumeTick by remember { mutableIntStateOf(0) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { resumeTick++ }
    val granted by produceState(hasNotificationAccess(context), needsAccess, resumeTick) {
      value = hasNotificationAccess(context)
      while (needsAccess && !value) {
        kotlinx.coroutines.delay(1000)
        value = hasNotificationAccess(context)
      }
    }

    Column(contentMod) {
      SectionHeader(stringResource(R.string.dumbphone_apps_section))
      Group {
        always.forEach { app -> AlwaysAvailableDumbphoneRow(app) }
        allowedEntries.forEach { app ->
          AllowedAppRow(
            app = app,
            onClick = { picking = AllowPick(app.packageName) },
          )
        }
        AddRow(stringResource(R.string.edit), icon = Icons.Rounded.Edit) {
          if (apps.isNotEmpty()) picking = AllowPick()
        }
        GroupStatus {
          state.pending.map { it.change.field }.filter { it.startsWith(FieldKeys.DUMBPHONE_APPS) }.forEach { key(it) { status(it) } }
        }
      }

      SectionHeader(stringResource(R.string.dumbphone_durations_section))
      Group {
        Column(
          Modifier.fillMaxWidth().padding(14.dp),
          verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
          Text(
            stringResource(R.string.dumbphone_durations_hint),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
          DurationButtonsRow(
            durations = d.durations,
            onSelect = { editingSlot = it },
          )
        }
      }

      SectionHeader(stringResource(R.string.dumbphone_while_on_section))
      if (needsAccess && !granted) {
        MissingPermissionsCard(
          missing = listOf(Permission.NOTIFICATION_ACCESS),
          modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
          onFixed = { resumeTick++ },
        )
      }
      Group {
        val hideField = FieldKeys.dumbphoneOption(ProfileOption.HIDE_NOTIFICATIONS)
        SwitchSettingRow(
          icon = Icons.Rounded.NotificationsOff,
          title = stringResource(R.string.option_hide_notifications),
          subtitle = stringResource(R.string.dumbphone_hide_notifications_desc),
          checked = d.hideNotifications,
          enabled = !isPending(hideField),
          onCheckedChange = { vm.submit(SetDumbphoneOption(ProfileOption.HIDE_NOTIFICATIONS, it)) },
        )
        GroupStatus { status(hideField) }

        val pauseField = FieldKeys.dumbphoneOption(ProfileOption.PAUSE_PLAYBACK)
        SwitchSettingRow(
          icon = Icons.Rounded.Pause,
          title = stringResource(R.string.option_pause_playback),
          subtitle = stringResource(R.string.option_pause_playback_desc),
          checked = d.pausePlayback,
          enabled = !isPending(pauseField),
          onCheckedChange = { vm.submit(SetDumbphoneOption(ProfileOption.PAUSE_PLAYBACK, it)) },
        )
        GroupStatus { status(pauseField) }

        val dndField = FieldKeys.dumbphoneOption(ProfileOption.DO_NOT_DISTURB)
        SplitSwitchSettingRow(
          icon = Icons.Rounded.DoNotDisturbOn,
          title = stringResource(R.string.option_dnd),
          subtitle = if (d.doNotDisturb) dndEffects(context, d::dnd) else stringResource(R.string.dumbphone_dnd_desc),
          checked = d.doNotDisturb,
          enabled = !isPending(dndField),
          onCheckedChange = { vm.submit(SetDumbphoneOption(ProfileOption.DO_NOT_DISTURB, it)) },
          onClick = { dndDisplay = true },
        )
        GroupStatus { status(dndField) }
      }

      SectionHeader(stringResource(R.string.dumbphone_start_section))
      Group {
        SwitchSettingRow(
          icon = Icons.Rounded.Timer,
          title = stringResource(R.string.dumbphone_skip_countdown),
          subtitle = stringResource(R.string.dumbphone_skip_countdown_desc),
          checked = state.settings.skipDumbphoneCountdown,
          onCheckedChange = { vm.submit(SetSkipDumbphoneCountdown(it)) },
        )
      }
    }

    picking?.let { pick ->
      // With the apps that wait: each keeps its own countdown unless it is changed again.
      val chosen = remember(pick) {
        state.pending.map { it.change }.filterIsInstance<SetDumbphoneApp>()
          .fold(currentAllowed) { s, c -> if (c.allowed) s + c.packageName else s - c.packageName }
      }
      AppPicker(
        mode = PickMode.ALLOW,
        apps = pickable,
        initial = AppSelection(apps = chosen.associateWith { true }),
        categoryOf = Categories::of,
        members = members,
        locked = emptyMap(),
        lockedCategories = emptyMap(),
        usageToday = usageToday,
        focus = pick.focus,
        onDone = { sel ->
          picking = null
          val next = pickable
            .filter { sel.isSelected(it.packageName, Categories::of) }
            .mapTo(LinkedHashSet()) { it.packageName }
          vm.submit(
            (next - chosen).map { SetDumbphoneApp(it, true, currentAllowed) } +
              (chosen - next).map { SetDumbphoneApp(it, false, currentAllowed) },
          )
        },
        onDismiss = { picking = null },
      )
    }

    editingSlot?.let { index ->
      val initial = d.durations.getOrNull(index) ?: return@let
      val others = d.durations.filterIndexed { i, _ -> i != index }.toSet()
      DurationPickerSheet(
        initial = initial,
        others = others,
        onSave = { minutes ->
          val next = d.durations.toMutableList().apply { this[index] = minutes }.sorted()
          vm.submit(SetDumbphoneDurations(next))
        },
        onDismiss = { editingSlot = null },
      )
    }
  }
}

@Composable
private fun AlwaysAvailableDumbphoneRow(app: AppEntry) {
  Row(
    Modifier.fillMaxWidth().heightIn(min = 64.dp).padding(horizontal = 14.dp, vertical = 11.dp),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(14.dp),
  ) {
    AppIcon(app.packageName, 42.dp)
    Column(Modifier.weight(1f)) {
      Text(app.label, style = MaterialTheme.typography.titleMedium)
      Text(
        stringResource(R.string.apps_always_available),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
    }
    Icon(Icons.Rounded.Lock, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
  }
}

@Composable
private fun AllowedAppRow(app: AppEntry, onClick: () -> Unit) {
  Row(
    Modifier.fillMaxWidth()
      .clickable(onClick = onClick)
      .heightIn(min = 64.dp)
      .padding(horizontal = 14.dp, vertical = 11.dp),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(14.dp),
  ) {
    AppIcon(app.packageName, 42.dp)
    Text(app.label, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
    Chevron()
  }
}

@Composable
private fun DurationButtonsRow(durations: List<Int>, onSelect: (Int) -> Unit) {
  val context = LocalContext.current
  Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
    durations.forEachIndexed { i, m ->
      val start = if (i == 0) 24.dp else 8.dp
      val end = if (i == durations.lastIndex) 24.dp else 8.dp
      FilledTonalButton(
        onClick = { onSelect(i) },
        colors = ButtonDefaults.filledTonalButtonColors(
          containerColor = MaterialTheme.colorScheme.secondaryContainer,
          contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
        ),
        contentPadding = PaddingValues(horizontal = 4.dp, vertical = 8.dp),
        shape = RoundedCornerShape(topStart = start, bottomStart = start, topEnd = end, bottomEnd = end),
        modifier = Modifier.weight(1f).heightIn(min = 48.dp),
      ) {
        Text(Format.duration(context, m * 60_000L), maxLines = 1, softWrap = false)
      }
    }
  }
}

@Composable
private fun DurationPickerSheet(
  initial: Int,
  others: Set<Int>,
  onSave: (Int) -> Unit,
  onDismiss: () -> Unit,
) {
  val context = LocalContext.current
  var minutes by remember(initial) { mutableIntStateOf(initial) }
  val tick = stepTick()
  val segTick = segmentTick()
  val duplicate = minutes in others
  HaltSheet(
    title = stringResource(R.string.dumbphone_duration_sheet_title),
    subtitle = if (duplicate) stringResource(R.string.dumbphone_duration_duplicate) else null,
    onDismiss = onDismiss,
    confirm = stringResource(R.string.save),
    confirmEnabled = !duplicate && minutes != initial,
    onConfirm = { onSave(minutes) },
  ) {
    Row(
      Modifier.fillMaxWidth().padding(vertical = 8.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.Center,
    ) {
      StepButton(Icons.Rounded.Remove, stringResource(R.string.decrease), enabled = minutes > DUMBPHONE_MIN_MINUTES) {
        tick()
        minutes = (minutes - DURATION_STEP_MINUTES).coerceAtLeast(DUMBPHONE_MIN_MINUTES)
      }
      Text(
        Format.duration(context, minutes * 60_000L),
        style = MaterialTheme.typography.headlineLarge,
        color = MaterialTheme.colorScheme.primary,
        textAlign = TextAlign.Center,
        modifier = Modifier.weight(1f),
      )
      StepButton(Icons.Rounded.Add, stringResource(R.string.increase), enabled = minutes < DUMBPHONE_MAX_MINUTES) {
        tick()
        minutes = (minutes + DURATION_STEP_MINUTES).coerceAtMost(DUMBPHONE_MAX_MINUTES)
      }
    }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(top = 8.dp)) {
      DURATION_PRESETS.chunked(4).forEach { row ->
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
          row.forEach { preset ->
            val selected = minutes == preset
            val taken = preset in others
            FilledTonalButton(
              onClick = {
                if (minutes != preset) {
                  segTick()
                  minutes = preset
                }
              },
              enabled = !taken,
              colors = ButtonDefaults.filledTonalButtonColors(
                containerColor = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.secondaryContainer,
                contentColor = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSecondaryContainer,
              ),
              contentPadding = PaddingValues(horizontal = 4.dp, vertical = 8.dp),
              modifier = Modifier.weight(1f).heightIn(min = 44.dp),
            ) {
              Text(Format.duration(context, preset * 60_000L), maxLines = 1, softWrap = false)
            }
          }
        }
      }
    }
  }
}
