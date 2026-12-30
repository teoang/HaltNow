package io.github.teoang.haltnow.ui.settings

import android.view.HapticFeedbackConstants
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSerializable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.teoang.haltnow.BuildConfig
import io.github.teoang.haltnow.HaltNowApp
import io.github.teoang.haltnow.R
import io.github.teoang.haltnow.core.EMERGENCY_DEFAULT_COOLDOWN_HOURS
import io.github.teoang.haltnow.core.EMERGENCY_DEFAULT_SECONDS
import io.github.teoang.haltnow.core.EMERGENCY_MAX_COOLDOWN_HOURS
import io.github.teoang.haltnow.core.EMERGENCY_MAX_SECONDS
import io.github.teoang.haltnow.core.EMERGENCY_MIN_COOLDOWN_HOURS
import io.github.teoang.haltnow.core.EMERGENCY_MIN_SECONDS
import io.github.teoang.haltnow.core.FieldKeys
import io.github.teoang.haltnow.core.MAX_PLACES
import io.github.teoang.haltnow.core.Mascot
import io.github.teoang.haltnow.core.RestoreBackup
import io.github.teoang.haltnow.core.SetAnalytics
import io.github.teoang.haltnow.core.SetClearFromRecents
import io.github.teoang.haltnow.core.SetDayStart
import io.github.teoang.haltnow.core.SetDelay
import io.github.teoang.haltnow.core.SetEmergencyCooldown
import io.github.teoang.haltnow.core.SetEmergencyDuration
import io.github.teoang.haltnow.core.SetEmergencyModeEnabled
import io.github.teoang.haltnow.core.SetLessPreciseLocation
import io.github.teoang.haltnow.core.SetMascot
import io.github.teoang.haltnow.core.SetPreventBypasses
import io.github.teoang.haltnow.core.SetTheme
import io.github.teoang.haltnow.core.SetScreenTimeExcluded
import io.github.teoang.haltnow.core.SetTimePill
import io.github.teoang.haltnow.core.SetUsedPill
import io.github.teoang.haltnow.core.SetUpdatesWait
import io.github.teoang.haltnow.core.SetVacation
import io.github.teoang.haltnow.core.ThemeMode
import io.github.teoang.haltnow.core.TimePill
import io.github.teoang.haltnow.guard.AdminReceiver
import io.github.teoang.haltnow.guard.PermissionCheck
import io.github.teoang.haltnow.ui.MainViewModel
import io.github.teoang.haltnow.ui.Screen
import io.github.teoang.haltnow.ui.SettingsHighlight
import io.github.teoang.haltnow.ui.SettingsPage
import io.github.teoang.haltnow.ui.components.BackTopBar
import io.github.teoang.haltnow.ui.components.ChangeText
import io.github.teoang.haltnow.ui.components.CountBadge
import io.github.teoang.haltnow.ui.components.DangerHeader
import io.github.teoang.haltnow.ui.components.DelayPicker
import io.github.teoang.haltnow.ui.components.FieldShape
import io.github.teoang.haltnow.ui.components.FieldStatus
import io.github.teoang.haltnow.ui.components.Format
import io.github.teoang.haltnow.ui.components.Group
import io.github.teoang.haltnow.ui.components.GroupStatus
import io.github.teoang.haltnow.ui.components.HaltSheet
import io.github.teoang.haltnow.ui.components.LeadIcon
import io.github.teoang.haltnow.ui.components.MascotImage
import io.github.teoang.haltnow.ui.components.Mood
import io.github.teoang.haltnow.ui.components.PauseSheet
import io.github.teoang.haltnow.ui.components.ProgressLine
import io.github.teoang.haltnow.ui.components.RestoreBackupSheet
import io.github.teoang.haltnow.ui.components.ScreenScaffold
import io.github.teoang.haltnow.ui.components.SectionHeader
import io.github.teoang.haltnow.ui.components.Segments
import io.github.teoang.haltnow.ui.components.SettingRow
import io.github.teoang.haltnow.ui.components.StepSlider
import io.github.teoang.haltnow.ui.components.SwitchSettingRow
import io.github.teoang.haltnow.ui.components.TimeDialog
import io.github.teoang.haltnow.ui.components.backBarScroll
import io.github.teoang.haltnow.ui.components.isSideways
import io.github.teoang.haltnow.ui.components.segmentTick
import io.github.teoang.haltnow.ui.components.vacationLengths
import io.github.teoang.haltnow.ui.home.rememberNotificationPermissionLauncher
import io.github.teoang.haltnow.ui.theme.IconTone
import io.github.teoang.haltnow.ui.theme.LocalHaltColors
import io.github.teoang.haltnow.update.UPDATE_FIELD
import io.github.teoang.haltnow.update.UpdateState
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import io.github.teoang.haltnow.ui.components.AppIcons
import androidx.compose.ui.res.painterResource

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
  vm: MainViewModel,
  navigate: (Screen) -> Unit,
  /** Null when Settings is a tab of the navigation bar; set when pushed on top of another screen. */
  onBack: (() -> Unit)? = null,
  highlight: SettingsHighlight? = null,
  /** Grows each time [highlight] is asked for again while it is already on screen. */
  pulse: Int = 0,
  /** [SettingsListPane] is on the left: only the protections are here. */
  pane: Boolean = false,
  leave: LeaveActions = rememberLeaveActions(vm) {},
) {
  val state by vm.state.collectAsStateWithLifecycle()
  val now by vm.now.collectAsStateWithLifecycle()
  val adminOn by vm.adminOn.collectAsStateWithLifecycle()
  val context = LocalContext.current
  val scope = rememberCoroutineScope()
  val s = state.settings
  val tones = LocalHaltColors.current.icons
  val scroll = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()

  var delaySheet by rememberSaveable { mutableStateOf(false) }
  var vacationSheet by rememberSaveable { mutableStateOf(false) }

  val adminLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
    if (AdminReceiver.isActive(context)) vm.submit(SetPreventBypasses(true))
  }
  val scrollState = rememberScrollState()
  val highlightBringIntoView = remember { BringIntoViewRequester() }
  val highlightAnim = remember { Animatable(0f) }
  // Android Settings-style scroll and highlight pulse when arriving from Home, Waiting changes,
  // or Reset / Uninstall sheets.
  LaunchedEffect(highlight, pulse) {
    val target = highlight ?: return@LaunchedEffect
    highlightAnim.snapTo(0f)
    delay(250)
    if (target == SettingsHighlight.PREVENT_BYPASSES) scrollState.animateScrollTo(0)
    highlightBringIntoView.bringIntoView()
    repeat(2) {
      highlightAnim.animateTo(1f, tween(300))
      delay(300)
      highlightAnim.animateTo(0f, tween(450))
    }
  }

  @Composable
  fun highlightModifier(target: SettingsHighlight): Modifier =
    if (highlight == target) {
      Modifier
        .bringIntoViewRequester(highlightBringIntoView)
        .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = highlightAnim.value))
    } else {
      Modifier
    }

  ScreenScaffold(
    modifier = Modifier.nestedScroll(scroll.nestedScrollConnection),
    topBar = { BackTopBar(stringResource(if (pane) R.string.settings_protection else R.string.settings_title), onBack, scroll) },
  ) { padding ->
    Column(
      Modifier.padding(top = padding.calculateTopPadding()).verticalScroll(scrollState).padding(bottom = padding.calculateBottomPadding() + 24.dp),
    ) {
      @Composable
      fun PageRow(page: SettingsPage) {
        val waiting = state.pending.count { it.change.field in page.fields }
        SettingRow(
          title = stringResource(page.title),
          subtitle = pageSummary(vm, page),
          icon = page.icon,
          iconTone = page.tone,
          onClick = { navigate(Screen.SettingsSub(page)) },
          trailing = if (waiting > 0) ({ CountBadge(waiting) }) else null,
          modifier = highlightModifier(page.highlight()),
        )
      }
      Group {
        SettingRow(
          title = stringResource(R.string.setting_delay),
          subtitle = if (s.delaySeconds > 0L) stringResource(R.string.delay_summary, Format.delay(context, s.delaySeconds))
          else stringResource(R.string.delay_desc_zero),
          icon = AppIcons.HourglassTop,
          iconTone = tones.waiting,
          onClick = { delaySheet = true },
          modifier = highlightModifier(SettingsHighlight.DELAY),
        )
        GroupStatus { FieldStatus(vm, FieldKeys.DELAY) }
        SwitchSettingRow(
          title = stringResource(R.string.setting_prevent_bypasses),
          subtitle = stringResource(R.string.prevent_bypasses_desc),
          icon = AppIcons.Security,
          checked = s.preventBypasses,
          enabled = state.pendingOn(FieldKeys.PREVENT_BYPASSES) == null,
          onCheckedChange = { on ->
            when {
              !on -> vm.submit(SetPreventBypasses(false))
              adminOn -> vm.submit(SetPreventBypasses(true))
              else -> adminLauncher.launch(AdminReceiver.requestIntent(context))
            }
          },
          modifier = highlightModifier(SettingsHighlight.PREVENT_BYPASSES),
        )
        GroupStatus { FieldStatus(vm, FieldKeys.PREVENT_BYPASSES) }
        val v = s.vacation?.takeIf { it.endsAt > now }
        // On opens the period dialog; off ends or cancels the period right away (it tightens).
        SwitchSettingRow(
          title = stringResource(R.string.setting_vacation),
          subtitle = v?.let {
            stringResource(R.string.vacation_range, Format.dateTime(context, it.startsAt), Format.dateTime(context, it.endsAt))
          } ?: stringResource(R.string.vacation_desc),
          icon = AppIcons.BeachAccess,
          iconTone = tones.other,
          checked = state.vacationSet(now),
          enabled = state.pendingOn(FieldKeys.VACATION) == null,
          onCheckedChange = { on -> if (on) vacationSheet = true else vm.submit(SetVacation(null)) },
          modifier = highlightModifier(SettingsHighlight.VACATION),
        )
        GroupStatus { FieldStatus(vm, FieldKeys.VACATION) }
        // Emergency mode is a protection too: it sits with them, the other pages below.
        PageRow(SettingsPage.EMERGENCY)
      }

      // Beside the page, in their own list, when there is room.
      if (!pane) {
        Spacer(Modifier.height(12.dp))
        Group {
          SettingsPage.entries.filter { it != SettingsPage.EMERGENCY }.forEach { PageRow(it) }
          SettingRow(
            title = stringResource(R.string.about_title),
            subtitle = stringResource(R.string.version_value, BuildConfig.VERSION_NAME),
            icon = AppIcons.Info,
            iconTone = tones.quiet,
            onClick = { navigate(Screen.About) },
          )
        }

        DangerHeader()
        Group(card = LocalHaltColors.current.dangerCard) {
          val red = LocalHaltColors.current.run { IconTone(outside, onOutside) }
          SettingRow(
            title = stringResource(R.string.setting_reset),
            subtitle = stringResource(R.string.reset_desc),
            icon = AppIcons.CleaningServices,
            iconTone = red,
            onClick = leave.reset,
          )
          SettingRow(
            title = stringResource(R.string.setting_uninstall),
            subtitle = stringResource(R.string.uninstall_desc),
            icon = AppIcons.Delete,
            iconTone = red,
            onClick = leave.uninstall,
          )
        }
      }
    }
  }

  if (delaySheet) {
    // From the value that waits, if any: another one replaces it, the one of now cancels it.
    val initial = remember { (state.pendingOn(FieldKeys.DELAY)?.change as? SetDelay)?.seconds ?: s.delaySeconds }
    var value by rememberSaveable { mutableLongStateOf(initial) }
    HaltSheet(
      title = stringResource(R.string.setting_delay),
      // With the delay being chosen, so it says what Save will do.
      subtitle = if (value > 0L) stringResource(R.string.delay_desc, Format.delay(context, value)) else stringResource(R.string.delay_desc_zero),
      onDismiss = { delaySheet = false },
      confirm = stringResource(R.string.save),
      onConfirm = { if (value != initial) vm.submit(SetDelay(value)) },
    ) { DelayPicker(value, { value = it }, low = isSideways()) }
  }
  if (vacationSheet) {
    PauseSheet(
      title = stringResource(R.string.setting_vacation),
      body = stringResource(R.string.vacation_dialog_body),
      lead = { LeadIcon(AppIcons.BeachAccess, tone = LocalHaltColors.current.icons.other) },
      lengths = vacationLengths(),
      defaultLength = 2,
      now = now,
      onDismiss = { vacationSheet = false },
      onSave = { v -> vm.submit(SetVacation(v)) },
    )
  }
}

@Composable
private fun UpdatesSection(vm: MainViewModel) {
  val context = LocalContext.current
  val scope = rememberCoroutineScope()
  val update by vm.updater.state.collectAsStateWithLifecycle()
  val beta by vm.updater.beta.collectAsStateWithLifecycle()
  val notify by vm.updater.notify.collectAsStateWithLifecycle()
  val appState by vm.state.collectAsStateWithLifecycle()
  val waiting = appState.pendingOn(UPDATE_FIELD) != null
  var notifGranted by remember { mutableStateOf(PermissionCheck.updateNotifications(context)) }
  LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
    notifGranted = PermissionCheck.updateNotifications(context)
  }
  val requestNotifications = rememberNotificationPermissionLauncher(
    preferredChannelId = HaltNowApp.CHANNEL_UPDATES,
  ) {
    notifGranted = PermissionCheck.updateNotifications(context)
  }

  Group(Modifier.padding(top = 8.dp)) {
    if (!vm.updater.enabled) {
      SettingRow(
        title = stringResource(R.string.update_title),
        subtitle = stringResource(R.string.update_dev_build),
        icon = AppIcons.SystemUpdate,
      )
    } else {
      val u = update
      SettingRow(
        title = stringResource(if (u is UpdateState.Available) R.string.update_title else R.string.update_check),
        subtitle = updateStatus(u, waiting),
        icon = AppIcons.SystemUpdate,
        onClick = if (u is UpdateState.Available || u is UpdateState.Downloading || u is UpdateState.Installing || u is UpdateState.Checking) null
        else ({ scope.launch { vm.updater.check(force = true) } }),
        chevron = false,
        trailing = if (u is UpdateState.Available && !waiting) ({
          Button(onClick = { vm.installUpdate(u.release) }) { Text(stringResource(R.string.update_now)) }
        }) else null,
      )
      GroupStatus { FieldStatus(vm, UPDATE_FIELD, showValue = false) }
      if (u is UpdateState.Downloading) {
        // Reads the snapshot [u], not the live state: the bar can be drawn once more after the
        // state moved on to Installing, and casting the live value then crashed the app.
        GroupStatus { ProgressLine(Modifier.padding(vertical = 6.dp)) { u.progress } }
      }
    }
  }
  SectionHeader(stringResource(R.string.section_update_options))
  Group {
    if (vm.updater.enabled) {
      // Only HaltNow's own choice: turning it off never touches the notification permission.
      SwitchSettingRow(
        title = stringResource(R.string.update_notifications),
        subtitle = stringResource(
          if (notify && !notifGranted) R.string.update_notifications_desc else R.string.update_notifications_info,
        ),
        icon = AppIcons.Notifications,
        checked = notify && notifGranted,
        onCheckedChange = { on ->
          vm.updater.setNotify(on)
          if (on && !notifGranted) requestNotifications()
        },
      )
      SwitchSettingRow(
        title = stringResource(R.string.update_beta),
        subtitle = stringResource(R.string.update_beta_desc),
        icon = AppIcons.Science,
        checked = beta,
        onCheckedChange = { on ->
          vm.updater.setBeta(on)
          scope.launch { vm.updater.check(force = true) }
        },
      )
    }
    SwitchSettingRow(
      title = stringResource(R.string.setting_updates_wait),
      subtitle = stringResource(R.string.updates_wait_desc),
      icon = AppIcons.Schedule,
      checked = appState.settings.updatesWaitForDelay,
      enabled = appState.pendingOn(FieldKeys.UPDATES_WAIT) == null,
      onCheckedChange = { vm.submit(SetUpdatesWait(it)) },
    )
    GroupStatus { FieldStatus(vm, FieldKeys.UPDATES_WAIT) }
  }
}

/** What a Settings subpage is called, shows and holds. */
internal val SettingsPage.title: Int
  get() = when (this) {
    SettingsPage.EMERGENCY -> R.string.setting_emergency_mode
    SettingsPage.GENERAL -> R.string.settings_general
    SettingsPage.PRIVACY -> R.string.section_privacy
    SettingsPage.UPDATES -> R.string.section_updates
    SettingsPage.BACKUP -> R.string.settings_backup_restore
    SettingsPage.TROUBLESHOOTING -> R.string.troubleshooting_title
  }

internal val SettingsPage.icon: Int
  get() = when (this) {
    SettingsPage.EMERGENCY -> AppIcons.Warning
    SettingsPage.GENERAL -> AppIcons.Tune
    SettingsPage.PRIVACY -> AppIcons.Lock
    SettingsPage.UPDATES -> AppIcons.SystemUpdate
    SettingsPage.BACKUP -> AppIcons.SettingsBackupRestore
    SettingsPage.TROUBLESHOOTING -> AppIcons.BugReport
  }

internal val SettingsPage.tone: IconTone
  @Composable get() = LocalHaltColors.current.icons.let {
    when (this) {
      SettingsPage.EMERGENCY -> it.danger
      SettingsPage.GENERAL -> it.soft
      SettingsPage.PRIVACY -> it.strong
      SettingsPage.UPDATES -> it.other
      SettingsPage.BACKUP -> it.quiet
      SettingsPage.TROUBLESHOOTING -> it.waiting
    }
  }

private fun SettingsPage.highlight(): SettingsHighlight = when (this) {
  SettingsPage.EMERGENCY -> SettingsHighlight.EMERGENCY
  SettingsPage.GENERAL -> SettingsHighlight.GENERAL
  SettingsPage.PRIVACY -> SettingsHighlight.PRIVACY
  SettingsPage.UPDATES -> SettingsHighlight.UPDATES
  SettingsPage.BACKUP -> SettingsHighlight.BACKUP
  SettingsPage.TROUBLESHOOTING -> SettingsHighlight.TROUBLESHOOTING
}

/** Fields of the subpage, to count its waiting changes on the Settings list. */
internal val SettingsPage.fields: Set<String>
  get() = when (this) {
    SettingsPage.EMERGENCY -> setOf(FieldKeys.EMERGENCY_ENABLED, FieldKeys.EMERGENCY_DURATION, FieldKeys.EMERGENCY_COOLDOWN)
    SettingsPage.GENERAL -> setOf(FieldKeys.THEME, FieldKeys.MASCOT, FieldKeys.DAY_START, FieldKeys.USED_PILL, FieldKeys.CLEAR_FROM_RECENTS) + TimePill.entries.map(FieldKeys::timePill)
    SettingsPage.PRIVACY -> setOf(FieldKeys.LESS_PRECISE_LOCATION, FieldKeys.ANALYTICS)
    SettingsPage.UPDATES -> setOf(FieldKeys.UPDATES_WAIT, UPDATE_FIELD)
    SettingsPage.BACKUP -> setOf(FieldKeys.BACKUP_RESTORE)
    SettingsPage.TROUBLESHOOTING -> emptySet()
  }

@Composable
internal fun pageSummary(vm: MainViewModel, page: SettingsPage): String {
  val state by vm.state.collectAsStateWithLifecycle()
  val s = state.settings
  return when (page) {
    SettingsPage.EMERGENCY ->
      if (s.emergencyModeEnabled) stringResource(R.string.emergency_summary, s.emergencyDurationSeconds, s.emergencyCooldownHours)
      else stringResource(R.string.emergency_mode_desc)
    SettingsPage.GENERAL -> stringResource(R.string.general_summary)
    SettingsPage.PRIVACY -> stringResource(R.string.privacy_summary)
    SettingsPage.UPDATES -> {
      val update by vm.updater.state.collectAsStateWithLifecycle()
      val beta by vm.updater.beta.collectAsStateWithLifecycle()
      val status = if (vm.updater.enabled) updateStatus(update, state.pendingOn(UPDATE_FIELD) != null) else stringResource(R.string.update_dev_build)
      if (beta && vm.updater.enabled) stringResource(R.string.update_beta_suffix, status) else status
    }
    SettingsPage.BACKUP -> stringResource(R.string.backup_summary)
    SettingsPage.TROUBLESHOOTING -> stringResource(R.string.troubleshooting_summary)
  }
}

@Composable
private fun updateStatus(u: UpdateState, waiting: Boolean): String = when (u) {
  UpdateState.Idle -> stringResource(R.string.version_value, BuildConfig.VERSION_NAME)
  UpdateState.Checking -> stringResource(R.string.update_checking)
  UpdateState.UpToDate -> stringResource(R.string.update_up_to_date, BuildConfig.VERSION_NAME)
  is UpdateState.Available ->
    if (waiting) stringResource(R.string.update_waiting)
    else stringResource(R.string.update_ready, u.release.tag.removePrefix("v"))
  is UpdateState.Downloading -> stringResource(R.string.update_downloading)
  is UpdateState.Installing -> stringResource(R.string.update_installing)
  is UpdateState.Failed -> stringResource(R.string.update_failed, u.message)
}

/** A subpage of Settings, with its own Back arrow and no navigation bar. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsPageScreen(vm: MainViewModel, page: SettingsPage, onBack: (() -> Unit)?, navigate: (Screen) -> Unit = {}) {
  val scroll = backBarScroll()
  ScreenScaffold(
    modifier = Modifier.nestedScroll(scroll.nestedScrollConnection),
    topBar = { BackTopBar(stringResource(page.title), onBack, scroll) },
  ) { padding ->
    Column(
      Modifier.padding(top = padding.calculateTopPadding()).verticalScroll(rememberScrollState()).padding(bottom = padding.calculateBottomPadding() + 24.dp),
    ) {
      when (page) {
        SettingsPage.EMERGENCY -> EmergencyPage(vm)
        SettingsPage.GENERAL -> GeneralPage(vm)
        SettingsPage.PRIVACY -> PrivacyPage(vm)
        SettingsPage.UPDATES -> UpdatesSection(vm)
        SettingsPage.BACKUP -> BackupPage(vm)
        SettingsPage.TROUBLESHOOTING -> TroubleshootingPage(onLightLog = { navigate(Screen.LightLog) }, onDiagnostics = { navigate(Screen.Diagnostics) })
      }
    }
  }
}

@Composable
private fun EmergencyPage(vm: MainViewModel) {
  val state by vm.state.collectAsStateWithLifecycle()
  val s = state.settings
  var durationSheet by rememberSaveable { mutableStateOf(false) }
  var cooldownSheet by rememberSaveable { mutableStateOf(false) }
  Group(Modifier.padding(top = 8.dp)) {
    SwitchSettingRow(
      title = stringResource(R.string.setting_emergency_mode),
      subtitle = stringResource(R.string.emergency_mode_desc),
      icon = AppIcons.Warning,
      iconTone = SettingsPage.EMERGENCY.tone,
      checked = s.emergencyModeEnabled,
      enabled = state.pendingOn(FieldKeys.EMERGENCY_ENABLED) == null,
      onCheckedChange = { vm.submit(SetEmergencyModeEnabled(it)) },
    )
    GroupStatus { FieldStatus(vm, FieldKeys.EMERGENCY_ENABLED) }
  }
  val showOptions = s.emergencyModeEnabled ||
    state.pendingOn(FieldKeys.EMERGENCY_ENABLED) != null ||
    state.pendingOn(FieldKeys.EMERGENCY_DURATION) != null ||
    state.pendingOn(FieldKeys.EMERGENCY_COOLDOWN) != null ||
    s.emergencyDurationSeconds != EMERGENCY_DEFAULT_SECONDS ||
    s.emergencyCooldownHours != EMERGENCY_DEFAULT_COOLDOWN_HOURS
  AnimatedVisibility(visible = showOptions) {
    Column {
      SectionHeader(stringResource(R.string.section_emergency_use))
      Group {
        SettingRow(
          title = stringResource(R.string.setting_emergency_duration),
          subtitle = stringResource(R.string.emergency_duration_desc, s.emergencyDurationSeconds),
          icon = AppIcons.Timer,
          onClick = { durationSheet = true },
        )
        GroupStatus { FieldStatus(vm, FieldKeys.EMERGENCY_DURATION) }
        SettingRow(
          title = stringResource(R.string.setting_emergency_cooldown),
          subtitle = stringResource(R.string.emergency_cooldown_desc, s.emergencyCooldownHours),
          icon = AppIcons.AcUnit,
          onClick = { cooldownSheet = true },
        )
        GroupStatus { FieldStatus(vm, FieldKeys.EMERGENCY_COOLDOWN) }
      }
    }
  }
  if (durationSheet) {
    val initial = rememberSaveable { (state.pendingOn(FieldKeys.EMERGENCY_DURATION)?.change as? SetEmergencyDuration)?.seconds ?: s.emergencyDurationSeconds }
    var seconds by rememberSaveable { mutableIntStateOf(initial) }
    HaltSheet(
      title = stringResource(R.string.setting_emergency_duration),
      onDismiss = { durationSheet = false },
      confirm = stringResource(R.string.save),
      onConfirm = { if (seconds != initial) vm.submit(SetEmergencyDuration(seconds)) },
    ) {
      BigValue(stringResource(R.string.emergency_duration_value, seconds))
      StepSlider(seconds, EMERGENCY_MIN_SECONDS..EMERGENCY_MAX_SECONDS) { seconds = it }
    }
  }
  if (cooldownSheet) {
    val initial = rememberSaveable { (state.pendingOn(FieldKeys.EMERGENCY_COOLDOWN)?.change as? SetEmergencyCooldown)?.hours ?: s.emergencyCooldownHours }
    var hours by rememberSaveable { mutableIntStateOf(initial) }
    HaltSheet(
      title = stringResource(R.string.setting_emergency_cooldown),
      onDismiss = { cooldownSheet = false },
      confirm = stringResource(R.string.save),
      onConfirm = { if (hours != initial) vm.submit(SetEmergencyCooldown(hours)) },
    ) {
      BigValue(stringResource(R.string.emergency_cooldown_value, hours))
      StepSlider(hours, EMERGENCY_MIN_COOLDOWN_HOURS..EMERGENCY_MAX_COOLDOWN_HOURS, showSteps = true) { hours = it }
    }
  }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun GeneralPage(vm: MainViewModel) {
  val state by vm.state.collectAsStateWithLifecycle()
  val s = state.settings
  val context = LocalContext.current
  var dayStartDialog by rememberSaveable { mutableStateOf(false) }
  var pillSheet by rememberSaveable { mutableStateOf(false) }
  var excludedSheet by rememberSaveable { mutableStateOf(false) }
  SectionHeader(stringResource(R.string.section_appearance))
  Group {
    val tick = segmentTick()
    Column {
      SettingRow(stringResource(R.string.setting_theme), icon = AppIcons.Palette)
      Segments(
        labels = ThemeMode.entries.map { ChangeText.themeText(context, it) },
        selected = s.theme.ordinal,
        onSelect = { i -> ThemeMode.entries[i].let { if (s.theme != it) tick(); vm.submit(SetTheme(it)) } },
        modifier = Modifier.padding(start = 14.dp, end = 14.dp, bottom = 14.dp),
      )
    }
    Column {
      SettingRow(stringResource(R.string.setting_mascot), subtitle = stringResource(R.string.mascot_desc), icon = AppIcons.Pets)
      MascotPicker(s.mascot, Modifier.padding(start = 14.dp, end = 14.dp, bottom = 14.dp)) {
        if (s.mascot != it) tick()
        vm.submit(SetMascot(it))
      }
    }
  }
  SectionHeader(stringResource(R.string.section_daily_limits))
  Group {
    SettingRow(
      title = stringResource(R.string.setting_day_start),
      subtitle = stringResource(R.string.day_start_desc, Format.minuteOfDay(context, s.dayStartMinute)),
      icon = AppIcons.WbTwilight,
      onClick = { dayStartDialog = true },
    )
    GroupStatus { FieldStatus(vm, FieldKeys.DAY_START) }
    SettingRow(
      title = stringResource(R.string.setting_time_pill),
      subtitle = ChangeText.persistentPillText(context, s.persistentPill),
      icon = AppIcons.Timer,
      onClick = { pillSheet = true },
    )
    TimePill.entries.forEach { kind ->
      GroupStatus { FieldStatus(vm, FieldKeys.timePill(kind)) }
    }
    SwitchSettingRow(
      icon = AppIcons.BarChart,
      title = stringResource(R.string.setting_used_pill),
      subtitle = stringResource(R.string.used_pill_desc),
      checked = s.usedPill,
      enabled = state.pendingOn(FieldKeys.USED_PILL) == null,
      onCheckedChange = { vm.submit(SetUsedPill(it)) },
    )
    GroupStatus { FieldStatus(vm, FieldKeys.USED_PILL) }
    SettingRow(
      title = stringResource(R.string.setting_screen_time_excluded),
      subtitle = excludedScreenTimeSubtitle(context, s.excludedFromScreenTime, vm::label),
      icon = AppIcons.DoNotDisturbOn,
      onClick = { excludedSheet = true },
    )
    GroupStatus {
      state.pending
        .filter { it.change is SetScreenTimeExcluded }
        .forEach { pending -> androidx.compose.runtime.key(pending.change.field) { FieldStatus(vm, pending.change.field) } }
    }
  }
  SectionHeader(stringResource(R.string.section_blocking))
  Group {
    SwitchSettingRow(
      icon = AppIcons.CleaningServices,
      title = stringResource(R.string.setting_clear_from_recents),
      subtitle = stringResource(R.string.clear_from_recents_desc),
      checked = s.clearFromRecents,
      enabled = state.pendingOn(FieldKeys.CLEAR_FROM_RECENTS) == null,
      onCheckedChange = { vm.submit(SetClearFromRecents(it)) },
    )
    GroupStatus { FieldStatus(vm, FieldKeys.CLEAR_FROM_RECENTS) }
  }
  if (dayStartDialog) {
    val initial = remember { (state.pendingOn(FieldKeys.DAY_START)?.change as? SetDayStart)?.minute ?: s.dayStartMinute }
    TimeDialog(
      initial = initial,
      title = stringResource(R.string.setting_day_start),
      confirm = stringResource(R.string.save),
      onDismiss = { dayStartDialog = false },
      onPicked = { m ->
        dayStartDialog = false
        if (m != initial) vm.submit(SetDayStart(m))
      },
    )
  }
  if (pillSheet) {
    TimePillSheet(
      vm = vm,
      inForce = s.persistentPill,
      isPending = { field -> state.pendingOn(field) != null },
      onDismiss = { pillSheet = false },
    )
  }
  if (excludedSheet) {
    ScreenTimeExcludedSheet(vm = vm, onDismiss = { excludedSheet = false })
  }
}

/**
 * Choosing where the time left pill stays on screen before the last minute. Matches the limit
 * sheets: each option sits in its own card, Save keeps the edits, and options waiting for the Time
 * Delay stay in their in-force state, disabled, with their waiting status card inside.
 */
@Composable
private fun TimePillSheet(
  vm: MainViewModel,
  inForce: Set<TimePill>,
  isPending: (String) -> Boolean,
  onDismiss: () -> Unit,
) {
  val halt = LocalHaltColors.current
  val context = LocalContext.current
  var draft by rememberSerializable { mutableStateOf(inForce) }
  var prevInForce by remember { mutableStateOf(inForce) }
  if (inForce != prevInForce) {
    draft = TimePill.entries.filterTo(LinkedHashSet()) { kind ->
      if ((kind in inForce) != (kind in prevInForce)) kind in inForce else kind in draft
    }
    prevInForce = inForce
  }
  val allLocked = TimePill.entries.all { isPending(FieldKeys.timePill(it)) }
  HaltSheet(
    title = stringResource(R.string.setting_time_pill),
    subtitle = stringResource(R.string.time_pill_sheet_desc),
    onDismiss = onDismiss,
    confirm = if (allLocked) null else stringResource(R.string.save),
    onConfirm = {
      val changes = TimePill.entries.mapNotNull { kind ->
        if (isPending(FieldKeys.timePill(kind))) return@mapNotNull null
        val want = kind in draft
        if (want == (kind in inForce)) null else SetTimePill(kind, want)
      }
      if (changes.isNotEmpty()) vm.submit(changes)
    },
    other = stringResource(if (allLocked) R.string.close else R.string.cancel),
  ) {
    Box(
      Modifier
        .fillMaxWidth()
        .padding(vertical = 4.dp)
        .clip(MaterialTheme.shapes.large)
        .background(halt.field)
        .padding(vertical = 14.dp),
      contentAlignment = Alignment.Center,
    ) {
      PillSample(stringResource(R.string.time_pill_left, Format.hoursMinutes(context, 14 * 60_000L)))
    }
    val rows = listOf(
      Triple(TimePill.CHOSEN_STAYS, R.string.time_pill_chosen_stays, R.string.time_pill_chosen_stays_desc),
      Triple(TimePill.DAILY_LIMITS, R.string.time_pill_daily_limits, R.string.time_pill_daily_limits_desc),
      Triple(TimePill.SCREEN_TIME, R.string.time_pill_screen_time, R.string.time_pill_screen_time_desc),
    )
    rows.forEach { row ->
      val kind = row.first
      val field = FieldKeys.timePill(kind)
      val locked = isPending(field)
      Column(
        Modifier
          .fillMaxWidth()
          .padding(vertical = 4.dp)
          .clip(MaterialTheme.shapes.large)
          .background(halt.field)
          .animateContentSize(),
      ) {
        SwitchSettingRow(
          title = stringResource(row.second),
          subtitle = stringResource(row.third),
          checked = if (locked) kind in inForce else kind in draft,
          enabled = !locked,
          onCheckedChange = { on -> draft = if (on) draft + kind else draft - kind },
        )
        GroupStatus { FieldStatus(vm, field, showValue = false) }
      }
    }
  }
}

@Composable
private fun PillSample(text: String) {
  val halt = LocalHaltColors.current
  Box(
    Modifier
      .clip(CircleShape)
      .background(halt.blocking)
      .padding(horizontal = 16.dp, vertical = 6.dp),
    contentAlignment = Alignment.Center,
  ) {
    Text(text, color = halt.onBlocking, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
  }
}

/** The four mascots, two per row. Only looks: nothing to wait for. */
@Composable
private fun MascotPicker(selected: Mascot, modifier: Modifier = Modifier, onSelect: (Mascot) -> Unit) {
  val context = LocalContext.current
  val colors = MaterialTheme.colorScheme
  val field = LocalHaltColors.current.field
  Column(modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
    Mascot.entries.chunked(2).forEach { pair ->
      Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        pair.forEach { m ->
          val on = m == selected
          val shape = FieldShape
          Column(
            Modifier.weight(1f).clip(shape).background(if (on) colors.primaryContainer else field)
              .then(if (on) Modifier.border(3.dp, colors.primary, shape) else Modifier)
              .selectable(on, role = Role.RadioButton) { onSelect(m) }
              .padding(vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            MascotImage(m, Mood.CALM, size = 92.dp, enter = false)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
              if (on) Icon(painterResource(AppIcons.Check), null, Modifier.size(18.dp), tint = colors.primary)
              Text(
                ChangeText.mascotText(context, m),
                style = MaterialTheme.typography.titleSmall,
                color = if (on) colors.onPrimaryContainer else colors.onSurface,
              )
            }
          }
        }
      }
    }
  }
}

/** The value a dialog's slider changes. */
@Composable
private fun BigValue(text: String) = Text(
  text,
  style = MaterialTheme.typography.displayMedium,
  color = MaterialTheme.colorScheme.primary,
  textAlign = TextAlign.Center,
  modifier = Modifier.fillMaxWidth(),
)

@Composable
private fun PrivacyPage(vm: MainViewModel) {
  val state by vm.state.collectAsStateWithLifecycle()
  val s = state.settings
  Group(Modifier.padding(top = 8.dp)) {
    SwitchSettingRow(
      title = stringResource(R.string.setting_less_precise),
      subtitle = stringResource(R.string.less_precise_desc),
      icon = AppIcons.LocationOn,
      checked = s.lessPreciseLocation,
      enabled = state.pendingOn(FieldKeys.LESS_PRECISE_LOCATION) == null,
      onCheckedChange = { vm.submit(SetLessPreciseLocation(it)) },
    )
    GroupStatus { FieldStatus(vm, FieldKeys.LESS_PRECISE_LOCATION) }
    SwitchSettingRow(
      title = stringResource(R.string.setting_analytics),
      subtitle = stringResource(R.string.analytics_desc),
      icon = AppIcons.Insights,
      checked = s.analytics,
      onCheckedChange = { vm.submit(SetAnalytics(it)) },
    )
  }
}

@Composable
private fun BackupPage(vm: MainViewModel) {
  val context = LocalContext.current
  val resources = LocalResources.current
  val scope = rememberCoroutineScope()
  var restoring by rememberSerializable { mutableStateOf<RestoreBackup?>(null) }
  val exportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
    if (uri != null) scope.launch {
      val ok = vm.exportBackup(uri)
      vm.haptic(if (ok) HapticFeedbackConstants.CONFIRM else HapticFeedbackConstants.REJECT)
      Toast.makeText(context, if (ok) R.string.backup_saved else R.string.backup_failed, Toast.LENGTH_SHORT).show()
    }
  }
  val restoreLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
    if (uri != null) scope.launch {
      val restore = vm.readBackup(uri)
      when {
        restore == null -> {
          vm.haptic(HapticFeedbackConstants.REJECT)
          Toast.makeText(context, R.string.backup_invalid, Toast.LENGTH_SHORT).show()
        }
        restore.backup.hasTooManyPlaces -> {
          vm.haptic(HapticFeedbackConstants.REJECT)
          Toast.makeText(context, resources.getString(R.string.backup_too_many_places, MAX_PLACES), Toast.LENGTH_SHORT).show()
        }
        restore.isNoOp(vm.state.value) -> Toast.makeText(context, R.string.backup_same, Toast.LENGTH_SHORT).show()
        else -> restoring = restore
      }
    }
  }
  Group(Modifier.padding(top = 8.dp)) {
    SettingRow(
      title = stringResource(R.string.backup_export),
      subtitle = stringResource(R.string.backup_export_desc),
      icon = AppIcons.Download,
      onClick = { exportLauncher.launch("haltnow-backup.json") },
    )
    SettingRow(
      title = stringResource(R.string.backup_restore),
      subtitle = stringResource(R.string.backup_restore_desc),
      icon = AppIcons.Restore,
      onClick = { restoreLauncher.launch(arrayOf("application/json", "text/plain", "application/octet-stream")) },
    )
    GroupStatus { FieldStatus(vm, FieldKeys.BACKUP_RESTORE, showValue = false) }
  }
  restoring?.let { RestoreBackupSheet(vm, it, onDone = { restoring = null }) }
}
