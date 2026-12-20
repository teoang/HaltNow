package io.github.teoang.haltnow.ui.settings

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.text.format.DateFormat
import android.view.HapticFeedbackConstants
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AcUnit
import androidx.compose.material.icons.rounded.BeachAccess
import androidx.compose.material.icons.rounded.CleaningServices
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.HourglassTop
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Insights
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Science
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.SettingsBackupRestore
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material.icons.rounded.WbTwilight
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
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
import io.github.teoang.haltnow.core.RestoreBackup
import io.github.teoang.haltnow.core.SetAnalytics
import io.github.teoang.haltnow.core.SetDayStart
import io.github.teoang.haltnow.core.SetDelay
import io.github.teoang.haltnow.core.SetEmergencyCooldown
import io.github.teoang.haltnow.core.SetEmergencyDuration
import io.github.teoang.haltnow.core.SetEmergencyModeEnabled
import io.github.teoang.haltnow.core.SetLessPreciseLocation
import io.github.teoang.haltnow.core.SetPreventBypasses
import io.github.teoang.haltnow.core.SetSkipDumbphoneCountdown
import io.github.teoang.haltnow.core.SetTheme
import io.github.teoang.haltnow.core.SetUpdatesWait
import io.github.teoang.haltnow.core.SetVacation
import io.github.teoang.haltnow.core.ThemeMode
import io.github.teoang.haltnow.core.Vacation
import io.github.teoang.haltnow.guard.AdminReceiver
import io.github.teoang.haltnow.guard.AppReset
import io.github.teoang.haltnow.guard.PermissionCheck
import io.github.teoang.haltnow.ui.MainViewModel
import io.github.teoang.haltnow.ui.Screen
import io.github.teoang.haltnow.ui.SettingsPage
import io.github.teoang.haltnow.ui.components.BackTopBar
import io.github.teoang.haltnow.ui.components.ChangeText
import io.github.teoang.haltnow.ui.components.CountBadge
import io.github.teoang.haltnow.ui.components.DelayPicker
import io.github.teoang.haltnow.ui.components.DumbphoneIcon
import io.github.teoang.haltnow.ui.components.FieldStatus
import io.github.teoang.haltnow.ui.components.Format
import io.github.teoang.haltnow.ui.components.Group
import io.github.teoang.haltnow.ui.components.NumberedSteps
import io.github.teoang.haltnow.ui.components.RestoreBackupDialog
import io.github.teoang.haltnow.ui.components.SectionHeader
import io.github.teoang.haltnow.ui.components.SettingRow
import io.github.teoang.haltnow.ui.components.SwitchSettingRow
import io.github.teoang.haltnow.ui.home.rememberNotificationPermissionLauncher
import io.github.teoang.haltnow.ui.startActivitySafely
import io.github.teoang.haltnow.ui.theme.LocalStatusColors
import io.github.teoang.haltnow.update.UPDATE_FIELD
import io.github.teoang.haltnow.update.UpdateState
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZoneOffset
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import io.github.teoang.haltnow.ui.components.segmentTick
import io.github.teoang.haltnow.ui.components.TimePickerTicks
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material3.IconButton
import io.github.teoang.haltnow.ui.components.StepSlider

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
  vm: MainViewModel,
  navigate: (Screen) -> Unit,
  /** Unused: Settings is a screen of the navigation bar, with no Back arrow. */
  onBack: (() -> Unit)? = null,
  highlightDelay: Boolean = false,
  onHaptic: ((Int) -> Unit)? = null,
) {
  val state by vm.state.collectAsStateWithLifecycle()
  val now by vm.now.collectAsStateWithLifecycle()
  val adminOn by vm.adminOn.collectAsStateWithLifecycle()
  val context = LocalContext.current
  val view = LocalView.current
  val haptic: (Int) -> Unit = onHaptic ?: { view.performHapticFeedback(it) }
  val scope = rememberCoroutineScope()
  val s = state.settings
  val scroll = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()

  var delayDialog by remember { mutableStateOf(false) }
  var vacationDialog by remember { mutableStateOf(false) }
  var resetSheet by remember { mutableStateOf(false) }
  var uninstallSheet by remember { mutableStateOf(false) }

  val adminLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
    if (AdminReceiver.isActive(context)) vm.submit(SetPreventBypasses(true))
  }
  val scrollState = rememberScrollState()
  val delayBringIntoView = remember { BringIntoViewRequester() }
  val delayHighlight = remember { Animatable(0f) }
  // Android Settings-style highlight pulse when arriving from Home's "Set Time Delay" card.
  LaunchedEffect(highlightDelay) {
    if (!highlightDelay) return@LaunchedEffect
    delay(250)
    delayBringIntoView.bringIntoView()
    repeat(2) {
      delayHighlight.animateTo(1f, tween(300))
      delay(300)
      delayHighlight.animateTo(0f, tween(450))
    }
  }

  val preventBringIntoView = remember { BringIntoViewRequester() }
  val preventHighlight = remember { Animatable(0f) }
  var preventHighlightTrigger by remember { mutableIntStateOf(0) }
  // Android Settings-style scroll and highlight pulse when guided from Uninstall / Reset app.
  LaunchedEffect(preventHighlightTrigger) {
    if (preventHighlightTrigger == 0) return@LaunchedEffect
    delay(250)
    scrollState.animateScrollTo(0)
    preventBringIntoView.bringIntoView()
    repeat(2) {
      preventHighlight.animateTo(1f, tween(300))
      delay(300)
      preventHighlight.animateTo(0f, tween(450))
    }
  }

  // Prevent bypasses off (after its delay): Device Admin goes away too.
  LaunchedEffect(s.preventBypasses, adminOn) {
    if (adminOn && !s.preventBypasses) AdminReceiver.remove(context)
  }

  Scaffold(
    modifier = Modifier.nestedScroll(scroll.nestedScrollConnection),
    topBar = { BackTopBar(stringResource(R.string.settings_title), null, scroll) },
  ) { padding ->
    Column(
      Modifier.padding(padding).verticalScroll(scrollState).navigationBarsPadding().padding(bottom = 24.dp),
    ) {
      @Composable
      fun PageRow(page: SettingsPage) {
        val waiting = state.pending.count { it.change.field in page.fields }
        SettingRow(
          title = stringResource(page.title),
          subtitle = pageSummary(vm, page),
          icon = page.icon,
          onClick = { navigate(Screen.SettingsSub(page)) },
          trailing = if (waiting > 0) ({ CountBadge(waiting, LocalStatusColors.current.onWaiting) }) else null,
        )
      }
      SectionHeader(stringResource(R.string.section_protection))
      Group {
        SettingRow(
          title = stringResource(R.string.setting_delay),
          subtitle = if (s.delaySeconds > 0L) {
            stringResource(R.string.delay_summary, Format.delay(context, s.delaySeconds))
          } else {
            stringResource(R.string.delay_desc_zero)
          },
          icon = Icons.Rounded.HourglassTop,
          onClick = { delayDialog = true },
          // Like every waiting change: grayed until it applies or is canceled.
          enabled = state.pendingOn("settings/delay") == null,
          modifier = Modifier
            .bringIntoViewRequester(delayBringIntoView)
            .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = delayHighlight.value)),
        )
        Column(Modifier.padding(horizontal = 16.dp)) { FieldStatus(vm, "settings/delay") }
        SwitchSettingRow(
          title = stringResource(R.string.setting_prevent_bypasses),
          subtitle = stringResource(R.string.prevent_bypasses_desc),
          icon = Icons.Rounded.Security,
          checked = s.preventBypasses,
          enabled = state.pendingOn("settings/prevent_bypasses") == null,
          onCheckedChange = { on ->
            when {
              !on -> vm.submit(SetPreventBypasses(false))
              adminOn -> vm.submit(SetPreventBypasses(true))
              else -> adminLauncher.launch(AdminReceiver.requestIntent(context))
            }
          },
          modifier = Modifier
            .bringIntoViewRequester(preventBringIntoView)
            .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = preventHighlight.value)),
        )
        Column(Modifier.padding(horizontal = 16.dp)) { FieldStatus(vm, "settings/prevent_bypasses") }
        val v = s.vacation?.takeIf { it.endsAt > now }
        // On opens the period dialog; off ends or cancels the period right away (it tightens).
        SwitchSettingRow(
          title = stringResource(R.string.setting_vacation),
          subtitle = v?.let {
            stringResource(R.string.vacation_range, Format.dateTime(context, it.startsAt), Format.dateTime(context, it.endsAt))
          } ?: stringResource(R.string.vacation_desc),
          icon = Icons.Rounded.BeachAccess,
          checked = state.vacationSet(now),
          enabled = state.pendingOn("settings/vacation") == null,
          onCheckedChange = { on -> if (on) vacationDialog = true else vm.submit(SetVacation(null)) },
        )
        Column(Modifier.padding(horizontal = 16.dp)) { FieldStatus(vm, "settings/vacation") }
        // Emergency mode is a protection too: it sits with them, the other pages below.
        SettingsPage.entries.filter { it == SettingsPage.EMERGENCY }.forEach { PageRow(it) }
      }

      Spacer(Modifier.height(16.dp))
      Group {
        SettingsPage.entries.filter { it != SettingsPage.EMERGENCY }.forEach { PageRow(it) }
      }

      Spacer(Modifier.height(16.dp))
      Group {
        SettingRow(
          title = stringResource(R.string.about_title),
          subtitle = stringResource(R.string.version_value, BuildConfig.VERSION_NAME),
          icon = Icons.Rounded.Info,
          onClick = { navigate(Screen.About) },
        )
        SettingRow(
          title = stringResource(R.string.setting_reset),
          subtitle = stringResource(R.string.reset_desc),
          icon = Icons.Rounded.CleaningServices,
          onClick = {
            if (s.preventBypasses) haptic(HapticFeedbackConstants.REJECT)
            resetSheet = true
          },
        )
        SettingRow(
          title = stringResource(R.string.setting_uninstall),
          subtitle = stringResource(R.string.uninstall_desc),
          icon = Icons.Rounded.Delete,
          onClick = {
            if (s.preventBypasses) {
              haptic(HapticFeedbackConstants.REJECT)
              uninstallSheet = true
            } else {
              AdminReceiver.remove(context)
              openUninstall(context)
            }
          },
        )
      }
    }
  }

  if (delayDialog) {
    var value by remember { mutableLongStateOf(s.delaySeconds) }
    AlertDialog(
      onDismissRequest = { delayDialog = false },
      title = { Text(stringResource(R.string.setting_delay)) },
      text = { DelayPicker(value, { value = it }) },
      confirmButton = {
        TextButton(onClick = {
          delayDialog = false
          if (value != s.delaySeconds) vm.submit(SetDelay(value))
        }) { Text(stringResource(R.string.save)) }
      },
      dismissButton = { TextButton(onClick = { delayDialog = false }) { Text(stringResource(R.string.cancel)) } },
    )
  }
  if (vacationDialog) {
    VacationDialog(
      initial = s.vacation?.takeIf { it.endsAt > now },
      now = now,
      onDismiss = { vacationDialog = false },
      onSave = { v -> vacationDialog = false; vm.submit(SetVacation(v)) },
    )
  }
  if (resetSheet) {
    ModalBottomSheet(onDismissRequest = { resetSheet = false }) {
      val sheetView = LocalView.current
      val sheetHaptic: (Int) -> Unit = onHaptic ?: { sheetView.performHapticFeedback(it) }
      Column(Modifier.padding(horizontal = 24.dp).padding(bottom = 32.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(stringResource(R.string.reset_sheet_title), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold)
        if (s.preventBypasses) {
          NumberedSteps(
            listOf(
              stringResource(R.string.prevent_bypasses_step1),
              stringResource(R.string.reset_step2),
            ),
          )
          Button(onClick = {
            resetSheet = false
            preventHighlightTrigger++
          }, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.go_to_prevent_bypasses)) }
        } else {
          Text(stringResource(R.string.reset_sheet_body_now), style = MaterialTheme.typography.bodyLarge)
          Button(onClick = {
            sheetHaptic(HapticFeedbackConstants.CONFIRM)
            resetSheet = false
            AppReset.perform(context)
          }, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.setting_reset)) }
        }
        OutlinedButton(onClick = { resetSheet = false }, modifier = Modifier.fillMaxWidth()) {
          Text(stringResource(R.string.cancel))
        }
      }
    }
  }
  if (uninstallSheet) {
    ModalBottomSheet(onDismissRequest = { uninstallSheet = false }) {
      Column(Modifier.padding(horizontal = 24.dp).padding(bottom = 32.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(stringResource(R.string.uninstall_sheet_title), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold)
        NumberedSteps(
          listOf(
            stringResource(R.string.prevent_bypasses_step1),
            stringResource(R.string.uninstall_step2),
          ),
        )
        Button(onClick = {
          uninstallSheet = false
          preventHighlightTrigger++
        }, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.go_to_prevent_bypasses)) }
        OutlinedButton(onClick = { uninstallSheet = false }, modifier = Modifier.fillMaxWidth()) {
          Text(stringResource(R.string.cancel))
        }
      }
    }
  }
}

private fun openUninstall(context: Context) {
  context.startActivitySafely(
    Intent(Intent.ACTION_DELETE, Uri.fromParts("package", context.packageName, null)),
    Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null)),
  )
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
        icon = Icons.Rounded.SystemUpdate,
      )
    } else {
      val u = update
      SettingRow(
        title = stringResource(if (u is UpdateState.Available) R.string.update_title else R.string.update_check),
        subtitle = updateStatus(u, waiting),
        icon = Icons.Rounded.SystemUpdate,
        onClick = if (u is UpdateState.Available || u is UpdateState.Downloading || u is UpdateState.Installing || u is UpdateState.Checking) null
        else ({ scope.launch { vm.updater.check(force = true) } }),
        trailing = if (u is UpdateState.Available && !waiting) ({
          FilledTonalButton(onClick = { vm.installUpdate(u.release) }) { Text(stringResource(R.string.update_now)) }
        }) else null,
      )
      Column(Modifier.padding(horizontal = 16.dp)) { FieldStatus(vm, UPDATE_FIELD, showValue = false) }
      if (u is UpdateState.Downloading) {
        // Reads the snapshot [u], not the live state: the bar can be drawn once more after the
        // state moved on to Installing, and casting the live value then crashed the app.
        LinearProgressIndicator(
          progress = { u.progress },
          modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
        )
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
        icon = Icons.Rounded.Notifications,
        checked = notify && notifGranted,
        onCheckedChange = { on ->
          vm.updater.setNotify(on)
          if (on && !notifGranted) requestNotifications()
        },
      )
      SwitchSettingRow(
        title = stringResource(R.string.update_beta),
        subtitle = stringResource(R.string.update_beta_desc),
        icon = Icons.Rounded.Science,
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
      icon = Icons.Rounded.Schedule,
      checked = appState.settings.updatesWaitForDelay,
      enabled = appState.pendingOn("settings/updates_wait") == null,
      onCheckedChange = { vm.submit(SetUpdatesWait(it)) },
    )
    Column(Modifier.padding(horizontal = 16.dp)) { FieldStatus(vm, "settings/updates_wait") }
  }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun VacationDialog(initial: Vacation?, now: Long, onDismiss: () -> Unit, onSave: (Vacation) -> Unit) {
  val context = LocalContext.current
  var start by remember { mutableLongStateOf(initial?.startsAt ?: now) }
  var end by remember { mutableLongStateOf(initial?.endsAt ?: (now + 7 * 24 * 3600_000L)) }
  var picking by remember { mutableStateOf<Boolean?>(null) }
  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text(stringResource(R.string.setting_vacation)) },
    text = {
      Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(stringResource(R.string.vacation_dialog_body), style = MaterialTheme.typography.bodyMedium)
        OutlinedButton(onClick = { picking = true }, modifier = Modifier.fillMaxWidth()) {
          Text(stringResource(R.string.vacation_start, Format.dateTime(context, start)))
        }
        OutlinedButton(onClick = { picking = false }, modifier = Modifier.fillMaxWidth()) {
          Text(stringResource(R.string.vacation_finish, Format.dateTime(context, end)))
        }
      }
    },
    confirmButton = {
      TextButton(enabled = end > start && end > now, onClick = { onSave(Vacation(start, end)) }) { Text(stringResource(R.string.save)) }
    },
    dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
  )
  picking?.let { isStart ->
    DateTimePicker(
      initial = if (isStart) start else end,
      // The start can't be in the past, and the end stays after the start (#18).
      notBefore = if (isStart) now else maxOf(start, now) + 60_000L,
      onDismiss = { picking = null },
      onPicked = { t -> if (isStart) start = t else end = t; picking = null },
    )
  }
}

/** Which dates and times a picker offers: nothing before [notBefore], to the minute (#18). */
internal object NotBefore {
  fun date(utcDateMillis: Long, notBefore: Long, zone: ZoneId): Boolean {
    val day = Instant.ofEpochMilli(utcDateMillis).atZone(ZoneOffset.UTC).toLocalDate()
    return !day.isBefore(Instant.ofEpochMilli(notBefore).atZone(zone).toLocalDate())
  }

  fun time(date: LocalDate, hour: Int, minute: Int, notBefore: Long, zone: ZoneId): Boolean =
    date.atTime(hour, minute).atZone(zone).toInstant().toEpochMilli() >= notBefore - notBefore % 60_000L
}

/** Date first, then time. Nothing before [notBefore] can be picked. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DateTimePicker(initial: Long, notBefore: Long, onDismiss: () -> Unit, onPicked: (Long) -> Unit) {
  val context = LocalContext.current
  val zone = ZoneId.systemDefault()
  val local = Instant.ofEpochMilli(maxOf(initial, notBefore)).atZone(zone)
  var date by remember { mutableStateOf<LocalDate?>(null) }
  if (date == null) {
    val ds = rememberDatePickerState(
      initialSelectedDateMillis = local.toLocalDate().atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli(),
      selectableDates = object : SelectableDates {
        override fun isSelectableDate(utcTimeMillis: Long) = NotBefore.date(utcTimeMillis, notBefore, zone)
        override fun isSelectableYear(year: Int) = year >= local.year
      },
    )
    DatePickerDialog(
      onDismissRequest = onDismiss,
      confirmButton = {
        TextButton(onClick = {
          date = ds.selectedDateMillis?.let { Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate() } ?: local.toLocalDate()
        }) { Text(stringResource(R.string.next)) }
      },
      dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    ) { DatePicker(ds) }
  } else {
    val tp = rememberTimePickerState(local.hour, local.minute, DateFormat.is24HourFormat(context))
    TimePickerTicks(tp)
    AlertDialog(
      onDismissRequest = onDismiss,
      text = { TimePicker(tp) },
      confirmButton = {
        TextButton(enabled = NotBefore.time(date!!, tp.hour, tp.minute, notBefore, zone), onClick = {
          onPicked(date!!.atTime(LocalTime.of(tp.hour, tp.minute)).atZone(zone).toInstant().toEpochMilli())
        }) { Text(stringResource(R.string.done)) }
      },
      dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
  }
}

/** What a Settings subpage is called, shows and holds. */
private val SettingsPage.title: Int
  get() = when (this) {
    SettingsPage.EMERGENCY -> R.string.setting_emergency_mode
    SettingsPage.GENERAL -> R.string.settings_general
    SettingsPage.PRIVACY -> R.string.section_privacy
    SettingsPage.UPDATES -> R.string.section_updates
    SettingsPage.BACKUP -> R.string.settings_backup_restore
  }

private val SettingsPage.icon: ImageVector
  get() = when (this) {
    SettingsPage.EMERGENCY -> Icons.Rounded.Warning
    SettingsPage.GENERAL -> Icons.Rounded.Tune
    SettingsPage.PRIVACY -> Icons.Rounded.Lock
    SettingsPage.UPDATES -> Icons.Rounded.SystemUpdate
    SettingsPage.BACKUP -> Icons.Rounded.SettingsBackupRestore
  }

/** Fields of the subpage, to count its waiting changes on the Settings list. */
internal val SettingsPage.fields: Set<String>
  get() = when (this) {
    SettingsPage.EMERGENCY -> setOf("settings/emergency_enabled", "settings/emergency_duration", "settings/emergency_cooldown")
    SettingsPage.GENERAL -> setOf("settings/theme", "settings/day_start", "settings/skip_dumbphone_countdown")
    SettingsPage.PRIVACY -> setOf("settings/less_precise_location", "settings/analytics")
    SettingsPage.UPDATES -> setOf("settings/updates_wait", UPDATE_FIELD)
    SettingsPage.BACKUP -> setOf("backup/restore")
  }

@Composable
private fun pageSummary(vm: MainViewModel, page: SettingsPage): String {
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
fun SettingsPageScreen(vm: MainViewModel, page: SettingsPage, onBack: () -> Unit) {
  val scroll = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
  Scaffold(
    modifier = Modifier.nestedScroll(scroll.nestedScrollConnection),
    topBar = { BackTopBar(stringResource(page.title), onBack, scroll) },
  ) { padding ->
    Column(
      Modifier.padding(padding).verticalScroll(rememberScrollState()).navigationBarsPadding().padding(bottom = 24.dp),
    ) {
      when (page) {
        SettingsPage.EMERGENCY -> EmergencyPage(vm)
        SettingsPage.GENERAL -> GeneralPage(vm)
        SettingsPage.PRIVACY -> PrivacyPage(vm)
        SettingsPage.UPDATES -> UpdatesSection(vm)
        SettingsPage.BACKUP -> BackupPage(vm)
      }
    }
  }
}

@Composable
private fun EmergencyPage(vm: MainViewModel) {
  val state by vm.state.collectAsStateWithLifecycle()
  val s = state.settings
  var durationDialog by remember { mutableStateOf(false) }
  var cooldownDialog by remember { mutableStateOf(false) }
  Group(Modifier.padding(top = 8.dp)) {
    SwitchSettingRow(
      title = stringResource(R.string.setting_emergency_mode),
      subtitle = stringResource(R.string.emergency_mode_desc),
      icon = Icons.Rounded.Warning,
      checked = s.emergencyModeEnabled,
      enabled = state.pendingOn("settings/emergency_enabled") == null,
      onCheckedChange = { vm.submit(SetEmergencyModeEnabled(it)) },
    )
    Column(Modifier.padding(horizontal = 16.dp)) { FieldStatus(vm, "settings/emergency_enabled") }
  }
  val showOptions = s.emergencyModeEnabled ||
    state.pendingOn("settings/emergency_enabled") != null ||
    state.pendingOn("settings/emergency_duration") != null ||
    state.pendingOn("settings/emergency_cooldown") != null ||
    s.emergencyDurationSeconds != EMERGENCY_DEFAULT_SECONDS ||
    s.emergencyCooldownHours != EMERGENCY_DEFAULT_COOLDOWN_HOURS
  AnimatedVisibility(visible = showOptions) {
    Column {
      SectionHeader(stringResource(R.string.section_emergency_use))
      Group {
        SettingRow(
          title = stringResource(R.string.setting_emergency_duration),
          subtitle = stringResource(R.string.emergency_duration_desc, s.emergencyDurationSeconds),
          icon = Icons.Rounded.Timer,
          onClick = { durationDialog = true },
          enabled = state.pendingOn("settings/emergency_duration") == null,
        )
        Column(Modifier.padding(horizontal = 16.dp)) { FieldStatus(vm, "settings/emergency_duration") }
        SettingRow(
          title = stringResource(R.string.setting_emergency_cooldown),
          subtitle = stringResource(R.string.emergency_cooldown_desc, s.emergencyCooldownHours),
          icon = Icons.Rounded.AcUnit,
          onClick = { cooldownDialog = true },
          enabled = state.pendingOn("settings/emergency_cooldown") == null,
        )
        Column(Modifier.padding(horizontal = 16.dp)) { FieldStatus(vm, "settings/emergency_cooldown") }
      }
    }
  }
  if (durationDialog) {
    var seconds by remember { mutableIntStateOf(s.emergencyDurationSeconds) }
    AlertDialog(
      onDismissRequest = { durationDialog = false },
      title = { Text(stringResource(R.string.setting_emergency_duration)) },
      text = {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
          Text(stringResource(R.string.emergency_duration_value, seconds), style = MaterialTheme.typography.titleMedium)
          StepSlider(seconds, EMERGENCY_MIN_SECONDS..EMERGENCY_MAX_SECONDS) { seconds = it }
        }
      },
      confirmButton = {
        TextButton(onClick = {
          durationDialog = false
          if (seconds != s.emergencyDurationSeconds) vm.submit(SetEmergencyDuration(seconds))
        }) { Text(stringResource(R.string.save)) }
      },
      dismissButton = { TextButton(onClick = { durationDialog = false }) { Text(stringResource(R.string.cancel)) } },
    )
  }
  if (cooldownDialog) {
    var hours by remember { mutableIntStateOf(s.emergencyCooldownHours) }
    AlertDialog(
      onDismissRequest = { cooldownDialog = false },
      title = { Text(stringResource(R.string.setting_emergency_cooldown)) },
      text = {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
          Text(stringResource(R.string.emergency_cooldown_value, hours), style = MaterialTheme.typography.titleMedium)
          StepSlider(hours, EMERGENCY_MIN_COOLDOWN_HOURS..EMERGENCY_MAX_COOLDOWN_HOURS, showSteps = true) { hours = it }
        }
      },
      confirmButton = {
        TextButton(onClick = {
          cooldownDialog = false
          if (hours != s.emergencyCooldownHours) vm.submit(SetEmergencyCooldown(hours))
        }) { Text(stringResource(R.string.save)) }
      },
      dismissButton = { TextButton(onClick = { cooldownDialog = false }) { Text(stringResource(R.string.cancel)) } },
    )
  }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun GeneralPage(vm: MainViewModel) {
  val state by vm.state.collectAsStateWithLifecycle()
  val s = state.settings
  val context = LocalContext.current
  var dayStartDialog by remember { mutableStateOf(false) }
  SectionHeader(stringResource(R.string.section_appearance))
  Group {
    Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
      Icon(Icons.Rounded.Palette, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
      val tick = segmentTick()
      SingleChoiceSegmentedButtonRow(Modifier.padding(start = 16.dp).fillMaxWidth()) {
        ThemeMode.entries.forEachIndexed { i, t ->
          SegmentedButton(
            selected = s.theme == t,
            onClick = { if (s.theme != t) tick(); vm.submit(SetTheme(t)) },
            shape = SegmentedButtonDefaults.itemShape(i, ThemeMode.entries.size),
          ) { Text(ChangeText.themeText(context, t)) }
        }
      }
    }
  }
  SectionHeader(stringResource(R.string.section_daily_limits))
  Group {
    SettingRow(
      title = stringResource(R.string.setting_day_start),
      subtitle = stringResource(R.string.day_start_desc, Format.minuteOfDay(context, s.dayStartMinute)),
      icon = Icons.Rounded.WbTwilight,
      onClick = { dayStartDialog = true },
      enabled = state.pendingOn("settings/day_start") == null,
    )
    Column(Modifier.padding(horizontal = 16.dp)) { FieldStatus(vm, "settings/day_start") }
  }
  SectionHeader(stringResource(R.string.section_dumbphone))
  Group {
    SwitchSettingRow(
      title = stringResource(R.string.setting_skip_dumbphone_countdown),
      subtitle = stringResource(R.string.skip_dumbphone_countdown_desc),
      icon = DumbphoneIcon,
      checked = s.skipDumbphoneCountdown,
      onCheckedChange = { vm.submit(SetSkipDumbphoneCountdown(it)) },
    )
  }
  if (dayStartDialog) {
    val tp = rememberTimePickerState(s.dayStartMinute / 60, s.dayStartMinute % 60, DateFormat.is24HourFormat(context))
    TimePickerTicks(tp)
    AlertDialog(
      onDismissRequest = { dayStartDialog = false },
      title = { Text(stringResource(R.string.setting_day_start)) },
      text = { TimePicker(tp) },
      confirmButton = {
        TextButton(onClick = {
          dayStartDialog = false
          val m = tp.hour * 60 + tp.minute
          if (m != s.dayStartMinute) vm.submit(SetDayStart(m))
        }) { Text(stringResource(R.string.save)) }
      },
      dismissButton = { TextButton(onClick = { dayStartDialog = false }) { Text(stringResource(R.string.cancel)) } },
    )
  }
}

@Composable
private fun PrivacyPage(vm: MainViewModel) {
  val state by vm.state.collectAsStateWithLifecycle()
  val s = state.settings
  Group(Modifier.padding(top = 8.dp)) {
    SwitchSettingRow(
      title = stringResource(R.string.setting_less_precise),
      subtitle = stringResource(R.string.less_precise_desc),
      icon = Icons.Rounded.LocationOn,
      checked = s.lessPreciseLocation,
      enabled = state.pendingOn("settings/less_precise_location") == null,
      onCheckedChange = { vm.submit(SetLessPreciseLocation(it)) },
    )
    Column(Modifier.padding(horizontal = 16.dp)) { FieldStatus(vm, "settings/less_precise_location") }
    SwitchSettingRow(
      title = stringResource(R.string.setting_analytics),
      subtitle = stringResource(R.string.analytics_desc),
      icon = Icons.Rounded.Insights,
      checked = s.analytics,
      onCheckedChange = { vm.submit(SetAnalytics(it)) },
    )
  }
}

@Composable
private fun BackupPage(vm: MainViewModel) {
  val context = LocalContext.current
  val scope = rememberCoroutineScope()
  var restoring by remember { mutableStateOf<RestoreBackup?>(null) }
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
        restore.isNoOp(vm.state.value) -> Toast.makeText(context, R.string.backup_same, Toast.LENGTH_SHORT).show()
        else -> restoring = restore
      }
    }
  }
  Group(Modifier.padding(top = 8.dp)) {
    SettingRow(
      title = stringResource(R.string.backup_export),
      subtitle = stringResource(R.string.backup_export_desc),
      icon = Icons.Rounded.Download,
      onClick = { exportLauncher.launch("haltnow-backup.json") },
    )
    SettingRow(
      title = stringResource(R.string.backup_restore),
      subtitle = stringResource(R.string.backup_restore_desc),
      icon = Icons.Rounded.Restore,
      onClick = { restoreLauncher.launch(arrayOf("application/json", "text/plain", "application/octet-stream")) },
    )
    Column(Modifier.padding(horizontal = 16.dp)) { FieldStatus(vm, "backup/restore", showValue = false) }
  }
  restoring?.let { RestoreBackupDialog(vm, it, onDone = { restoring = null }) }
}
