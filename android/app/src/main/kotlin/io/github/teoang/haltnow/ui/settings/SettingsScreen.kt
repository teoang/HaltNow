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
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AcUnit
import androidx.compose.material.icons.rounded.BeachAccess
import androidx.compose.material.icons.rounded.Check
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
import androidx.compose.material.icons.rounded.Pets
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Science
import androidx.compose.material.icons.rounded.SettingsBackupRestore
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material.icons.rounded.WbTwilight
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.TopAppBarDefaults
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
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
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
import io.github.teoang.haltnow.core.FieldKeys
import io.github.teoang.haltnow.core.Mascot
import io.github.teoang.haltnow.core.RestoreBackup
import io.github.teoang.haltnow.core.SetAnalytics
import io.github.teoang.haltnow.core.SetDayStart
import io.github.teoang.haltnow.core.SetDelay
import io.github.teoang.haltnow.core.SetEmergencyCooldown
import io.github.teoang.haltnow.core.SetEmergencyDuration
import io.github.teoang.haltnow.core.SetEmergencyModeEnabled
import io.github.teoang.haltnow.core.SetLessPreciseLocation
import io.github.teoang.haltnow.core.SetMascot
import io.github.teoang.haltnow.core.SetPreventBypasses
import io.github.teoang.haltnow.core.SetSkipDumbphoneCountdown
import io.github.teoang.haltnow.core.SetTheme
import io.github.teoang.haltnow.core.SetUpdatesWait
import io.github.teoang.haltnow.core.SetVacation
import io.github.teoang.haltnow.core.ThemeMode
import io.github.teoang.haltnow.guard.AdminReceiver
import io.github.teoang.haltnow.guard.AppReset
import io.github.teoang.haltnow.guard.PermissionCheck
import io.github.teoang.haltnow.ui.MainViewModel
import io.github.teoang.haltnow.ui.Screen
import io.github.teoang.haltnow.ui.SettingsHighlight
import io.github.teoang.haltnow.ui.SettingsPage
import io.github.teoang.haltnow.ui.components.BackTopBar
import io.github.teoang.haltnow.ui.components.CardShape
import io.github.teoang.haltnow.ui.components.CardSwitch
import io.github.teoang.haltnow.ui.components.ChangeText
import io.github.teoang.haltnow.ui.components.CountBadge
import io.github.teoang.haltnow.ui.components.DISABLED
import io.github.teoang.haltnow.ui.components.DelayPicker
import io.github.teoang.haltnow.ui.components.DumbphoneIcon
import io.github.teoang.haltnow.ui.components.FieldShape
import io.github.teoang.haltnow.ui.components.FieldStatus
import io.github.teoang.haltnow.ui.components.Format
import io.github.teoang.haltnow.ui.components.Group
import io.github.teoang.haltnow.ui.components.GroupStatus
import io.github.teoang.haltnow.ui.components.HaltSheet
import io.github.teoang.haltnow.ui.components.LeadIcon
import io.github.teoang.haltnow.ui.components.LocalHaptics
import io.github.teoang.haltnow.ui.components.MascotImage
import io.github.teoang.haltnow.ui.components.Mood
import io.github.teoang.haltnow.ui.components.NumberedSteps
import io.github.teoang.haltnow.ui.components.PauseSheet
import io.github.teoang.haltnow.ui.components.ProgressLine
import io.github.teoang.haltnow.ui.components.RestoreBackupSheet
import io.github.teoang.haltnow.ui.components.ScreenScaffold
import io.github.teoang.haltnow.ui.components.SectionHeader
import io.github.teoang.haltnow.ui.components.Segments
import io.github.teoang.haltnow.ui.components.SettingRow
import io.github.teoang.haltnow.ui.components.StepSlider
import io.github.teoang.haltnow.ui.components.SwitchSettingRow
import io.github.teoang.haltnow.ui.components.TimePickerTicks
import io.github.teoang.haltnow.ui.components.rememberToggleWithHaptic
import io.github.teoang.haltnow.ui.components.scallop
import io.github.teoang.haltnow.ui.components.segmentTick
import io.github.teoang.haltnow.ui.components.vacationLengths
import io.github.teoang.haltnow.ui.home.rememberNotificationPermissionLauncher
import io.github.teoang.haltnow.ui.startActivitySafely
import io.github.teoang.haltnow.ui.theme.IconTone
import io.github.teoang.haltnow.ui.theme.LocalHaltColors
import io.github.teoang.haltnow.update.UPDATE_FIELD
import io.github.teoang.haltnow.update.UpdateState
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Two tiles side by side, as tall as the taller one; one above the other when the text is large. */
@Composable
private fun TilePair(first: @Composable (Modifier) -> Unit, second: @Composable (Modifier) -> Unit) {
  val outside = Modifier.fillMaxWidth().padding(horizontal = 16.dp)
  if (LocalDensity.current.fontScale > 1.3f) {
    Column(outside, verticalArrangement = Arrangement.spacedBy(6.dp)) {
      first(Modifier.fillMaxWidth())
      second(Modifier.fillMaxWidth())
    }
  } else {
    Row(outside.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
      first(Modifier.weight(1f).fillMaxHeight())
      second(Modifier.weight(1f).fillMaxHeight())
    }
  }
}

/**
 * A setting as a tile: icon on top, [big] value, title and text at the bottom. [action] makes the
 * whole tile a button or a switch; [pulse] is the highlight that points to it.
 */
@Composable
private fun SettingTile(
  title: String,
  text: String,
  icon: ImageVector,
  iconTone: IconTone,
  action: Modifier,
  modifier: Modifier = Modifier,
  pulse: Modifier = Modifier,
  container: Color = LocalHaltColors.current.card,
  content: Color = MaterialTheme.colorScheme.onSurface,
  detail: Color = MaterialTheme.colorScheme.onSurfaceVariant,
  minHeight: Dp = 124.dp,
  enabled: Boolean = true,
  big: String? = null,
  trailing: (@Composable () -> Unit)? = null,
) {
  Column(
    modifier.clip(CardShape).background(container).then(pulse).then(action)
      .heightIn(min = minHeight).padding(horizontal = 15.dp, vertical = 14.dp),
    verticalArrangement = Arrangement.SpaceBetween,
  ) {
    Row(Modifier.fillMaxWidth().padding(bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
      LeadIcon(icon, enabled = enabled, tone = iconTone)
      Spacer(Modifier.weight(1f))
      trailing?.invoke()
    }
    Column(Modifier.alpha(if (enabled) 1f else DISABLED)) {
      if (big != null) {
        // "12 h" is large, "1 day 12 h 30 min" still fits on its line.
        val type = MaterialTheme.typography
        Text(big, style = if (big.length <= 5) type.displayMedium else if (big.length <= 9) type.headlineMedium else type.titleLarge, color = content)
      }
      Text(title, style = MaterialTheme.typography.titleMedium, color = content)
      Text(text, style = MaterialTheme.typography.bodySmall, color = detail, modifier = Modifier.padding(top = 2.dp))
    }
  }
}

/**
 * Prevent bypasses mode, next to the time delay: the whole tile is its switch. On, it is a full
 * color and the mascot stands guard; off, a plain card and the mascot sleeps.
 */
@Composable
private fun ProtectionTile(
  checked: Boolean,
  enabled: Boolean,
  mascot: Mascot,
  onCheckedChange: (Boolean) -> Unit,
  /** The pulse that points to it, from 0 to 1: read only while drawing. */
  highlight: () -> Float,
  modifier: Modifier = Modifier,
) {
  val halt = LocalHaltColors.current
  val pulse = MaterialTheme.colorScheme.primaryContainer
  val background = if (checked) halt.blocking else halt.card
  val shape = if (checked) halt.blockingLine else halt.neutral
  val title = stringResource(R.string.setting_prevent_bypasses)
  val desc = stringResource(R.string.prevent_bypasses_desc)
  Box(
    modifier
      .clip(CardShape)
      .drawWithCache {
        val path = scallop(12, 0.06f, size.width - 50.dp.toPx(), size.height - 50.dp.toPx(), 92.dp.toPx())
        onDrawWithContent {
          drawRect(background)
          drawPath(path, shape, alpha = 0.55f)
          drawContent()
          drawRect(pulse, alpha = highlight() * 0.5f)
        }
      }
      .toggleable(value = checked, enabled = enabled, role = Role.Switch, onValueChange = rememberToggleWithHaptic(onCheckedChange)),
  ) {
    // Cut at the bottom by the tile, as if it stood behind its edge.
    MascotImage(
      mascot,
      if (checked) Mood.GUARD else Mood.SLEEP,
      Modifier.align(Alignment.BottomEnd).offset(y = 11.dp),
      size = 106.dp,
      look = Offset(-0.7f, 0f),
      tone = (if (checked) halt.mascotsOnDark else halt.mascots).getValue(mascot),
      enter = false,
    )
    Column(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.SpaceBetween) {
      Text(
        title,
        style = MaterialTheme.typography.titleLarge,
        color = if (checked) halt.onBlocking else MaterialTheme.colorScheme.onSurface,
        // The text the tile has no room for is still read out.
        modifier = Modifier.semantics { contentDescription = "$title. $desc" },
      )
      // As tall as the mascot, so the title never runs over its face.
      Box(Modifier.height(82.dp), contentAlignment = Alignment.BottomStart) {
        CardSwitch(checked, enabled, blocking = checked, onCheckedChange = null)
      }
    }
  }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
  vm: MainViewModel,
  navigate: (Screen) -> Unit,
  /** Null when Settings is a tab of the navigation bar; set when pushed on top of another screen. */
  onBack: (() -> Unit)? = null,
  highlight: SettingsHighlight? = null,
) {
  val state by vm.state.collectAsStateWithLifecycle()
  val now by vm.now.collectAsStateWithLifecycle()
  val adminOn by vm.adminOn.collectAsStateWithLifecycle()
  val context = LocalContext.current
  val haptic = LocalHaptics.current
  val scope = rememberCoroutineScope()
  val s = state.settings
  val tones = LocalHaltColors.current.icons
  val scroll = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()

  var delaySheet by remember { mutableStateOf(false) }
  var vacationSheet by remember { mutableStateOf(false) }
  var resetSheet by remember { mutableStateOf(false) }
  var uninstallSheet by remember { mutableStateOf(false) }

  val adminLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
    if (AdminReceiver.isActive(context)) vm.submit(SetPreventBypasses(true))
  }
  val scrollState = rememberScrollState()
  val highlightBringIntoView = remember { BringIntoViewRequester() }
  val highlightAnim = remember { Animatable(0f) }
  var activeHighlight by remember(highlight) { mutableStateOf(highlight) }
  var highlightTick by remember(highlight) { mutableIntStateOf(if (highlight != null) 1 else 0) }
  // Android Settings-style scroll and highlight pulse when arriving from Home, Waiting changes,
  // or Reset / Uninstall sheets.
  LaunchedEffect(activeHighlight, highlightTick) {
    val target = activeHighlight ?: return@LaunchedEffect
    if (highlightTick == 0) return@LaunchedEffect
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
    if (activeHighlight == target) {
      Modifier
        .bringIntoViewRequester(highlightBringIntoView)
        .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = highlightAnim.value))
    } else {
      Modifier
    }

  ScreenScaffold(
    modifier = Modifier.nestedScroll(scroll.nestedScrollConnection),
    topBar = { BackTopBar(stringResource(R.string.settings_title), onBack, scroll) },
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
          iconTone = when (page) {
            SettingsPage.PRIVACY -> tones.strong
            SettingsPage.UPDATES -> tones.other
            SettingsPage.BACKUP -> tones.quiet
            else -> tones.soft
          },
          onClick = { navigate(Screen.SettingsSub(page)) },
          trailing = if (waiting > 0) ({ CountBadge(waiting) }) else null,
          modifier = highlightModifier(page.highlight()),
        )
      }
      TilePair(
        first = { tile ->
          // Like every waiting change: grayed until it applies or is canceled.
          val enabled = state.pendingOn(FieldKeys.DELAY) == null
          val on = s.delaySeconds > 0L
          SettingTile(
            title = stringResource(R.string.setting_delay),
            text = stringResource(if (on) R.string.delay_tile_desc else R.string.delay_desc_zero),
            icon = Icons.Rounded.HourglassTop,
            iconTone = tones.waiting.let { IconTone(it.content, it.background) },
            big = if (on) Format.delay(context, s.delaySeconds) else null,
            container = tones.waiting.background,
            content = tones.waiting.content,
            detail = tones.waiting.content,
            enabled = enabled,
            minHeight = 196.dp,
            action = Modifier.clickable(enabled = enabled, role = Role.Button) { delaySheet = true },
            pulse = highlightModifier(SettingsHighlight.DELAY),
            modifier = tile,
          )
        },
        second = { tile ->
          ProtectionTile(
            checked = s.preventBypasses,
            enabled = state.pendingOn(FieldKeys.PREVENT_BYPASSES) == null,
            mascot = s.mascot,
            onCheckedChange = { on ->
              when {
                !on -> vm.submit(SetPreventBypasses(false))
                adminOn -> vm.submit(SetPreventBypasses(true))
                else -> adminLauncher.launch(AdminReceiver.requestIntent(context))
              }
            },
            highlight = { if (activeHighlight == SettingsHighlight.PREVENT_BYPASSES) highlightAnim.value else 0f },
            modifier = tile.heightIn(min = 196.dp)
              .then(if (activeHighlight == SettingsHighlight.PREVENT_BYPASSES) Modifier.bringIntoViewRequester(highlightBringIntoView) else Modifier),
          )
        },
      )
      Column(Modifier.padding(horizontal = 16.dp)) {
        FieldStatus(vm, FieldKeys.DELAY)
        FieldStatus(vm, FieldKeys.PREVENT_BYPASSES)
      }
      Spacer(Modifier.height(6.dp))
      TilePair(
        first = { tile ->
          val v = s.vacation?.takeIf { it.endsAt > now }
          val enabled = state.pendingOn(FieldKeys.VACATION) == null
          val on = state.vacationSet(now)
          // On opens the period dialog; off ends or cancels the period right away (it tightens).
          val toggle = rememberToggleWithHaptic { if (it) vacationSheet = true else vm.submit(SetVacation(null)) }
          SettingTile(
            title = stringResource(R.string.setting_vacation),
            text = v?.let {
              stringResource(R.string.vacation_range, Format.dateTime(context, it.startsAt), Format.dateTime(context, it.endsAt))
            } ?: stringResource(R.string.vacation_desc),
            icon = Icons.Rounded.BeachAccess,
            iconTone = tones.other,
            enabled = enabled,
            action = Modifier.toggleable(value = on, enabled = enabled, role = Role.Switch, onValueChange = toggle),
            pulse = highlightModifier(SettingsHighlight.VACATION),
            trailing = { CardSwitch(on, enabled, blocking = false, onCheckedChange = null) },
            modifier = tile,
          )
        },
        second = { tile ->
          // Emergency mode is a protection too: it sits with them, the other pages below.
          val page = SettingsPage.EMERGENCY
          val waiting = state.pending.count { it.change.field in page.fields }
          SettingTile(
            title = stringResource(page.title),
            text = pageSummary(vm, page),
            icon = page.icon,
            iconTone = tones.danger,
            action = Modifier.clickable(role = Role.Button) { navigate(Screen.SettingsSub(page)) },
            pulse = highlightModifier(page.highlight()),
            trailing = if (waiting > 0) ({ CountBadge(waiting) }) else null,
            modifier = tile,
          )
        },
      )
      Column(Modifier.padding(horizontal = 16.dp)) { FieldStatus(vm, FieldKeys.VACATION) }

      Spacer(Modifier.height(12.dp))
      Group {
        SettingsPage.entries.filter { it != SettingsPage.EMERGENCY }.forEach { PageRow(it) }
      }

      Spacer(Modifier.height(12.dp))
      Group {
        SettingRow(
          title = stringResource(R.string.about_title),
          subtitle = stringResource(R.string.version_value, BuildConfig.VERSION_NAME),
          icon = Icons.Rounded.Info,
          iconTone = tones.quiet,
          onClick = { navigate(Screen.About) },
        )
        SettingRow(
          title = stringResource(R.string.setting_reset),
          subtitle = stringResource(R.string.reset_desc),
          icon = Icons.Rounded.CleaningServices,
          iconTone = tones.waiting,
          onClick = {
            if (s.preventBypasses) haptic(HapticFeedbackConstants.REJECT)
            resetSheet = true
          },
        )
        SettingRow(
          title = stringResource(R.string.setting_uninstall),
          subtitle = stringResource(R.string.uninstall_desc),
          icon = Icons.Rounded.Delete,
          iconTone = tones.danger,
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

  if (delaySheet) {
    var value by remember { mutableLongStateOf(s.delaySeconds) }
    HaltSheet(
      title = stringResource(R.string.setting_delay),
      subtitle = stringResource(R.string.delay_tile_desc),
      onDismiss = { delaySheet = false },
      confirm = stringResource(R.string.save),
      onConfirm = { if (value != s.delaySeconds) vm.submit(SetDelay(value)) },
    ) { DelayPicker(value, { value = it }) }
  }
  if (vacationSheet) {
    PauseSheet(
      title = stringResource(R.string.setting_vacation),
      body = stringResource(R.string.vacation_dialog_body),
      lead = { LeadIcon(Icons.Rounded.BeachAccess, tone = LocalHaltColors.current.icons.other) },
      lengths = vacationLengths(),
      defaultLength = 2,
      now = now,
      onDismiss = { vacationSheet = false },
      onSave = { v -> vm.submit(SetVacation(v)) },
    )
  }
  if (resetSheet) {
    if (s.preventBypasses) {
      PreventBypassesFirst(
        title = stringResource(R.string.reset_sheet_title),
        then = stringResource(R.string.reset_step2),
        onDismiss = { resetSheet = false },
        onGo = {
          activeHighlight = SettingsHighlight.PREVENT_BYPASSES
          highlightTick++
        },
      )
    } else {
      HaltSheet(
        title = stringResource(R.string.reset_sheet_title),
        subtitle = stringResource(R.string.reset_sheet_body_now),
        onDismiss = { resetSheet = false },
        confirm = stringResource(R.string.reset),
        onConfirm = {
          haptic(HapticFeedbackConstants.CONFIRM)
          AppReset.perform(context)
        },
        danger = true,
      )
    }
  }
  if (uninstallSheet) {
    PreventBypassesFirst(
      title = stringResource(R.string.uninstall_sheet_title),
      then = stringResource(R.string.uninstall_step2),
      onDismiss = { uninstallSheet = false },
      onGo = {
        activeHighlight = SettingsHighlight.PREVENT_BYPASSES
        highlightTick++
      },
    )
  }
}

/** Reset and Uninstall wait for Prevent bypasses mode to be off: where to turn it off, and what to do [then]. */
@Composable
private fun PreventBypassesFirst(title: String, then: String, onDismiss: () -> Unit, onGo: () -> Unit) {
  HaltSheet(title = title, onDismiss = onDismiss, confirm = stringResource(R.string.go_to_prevent_bypasses), onConfirm = onGo) {
    NumberedSteps(listOf(stringResource(R.string.prevent_bypasses_step1), then))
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
      enabled = appState.pendingOn(FieldKeys.UPDATES_WAIT) == null,
      onCheckedChange = { vm.submit(SetUpdatesWait(it)) },
    )
    GroupStatus { FieldStatus(vm, FieldKeys.UPDATES_WAIT) }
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

private fun SettingsPage.highlight(): SettingsHighlight = when (this) {
  SettingsPage.EMERGENCY -> SettingsHighlight.EMERGENCY
  SettingsPage.GENERAL -> SettingsHighlight.GENERAL
  SettingsPage.PRIVACY -> SettingsHighlight.PRIVACY
  SettingsPage.UPDATES -> SettingsHighlight.UPDATES
  SettingsPage.BACKUP -> SettingsHighlight.BACKUP
}

/** Fields of the subpage, to count its waiting changes on the Settings list. */
internal val SettingsPage.fields: Set<String>
  get() = when (this) {
    SettingsPage.EMERGENCY -> setOf(FieldKeys.EMERGENCY_ENABLED, FieldKeys.EMERGENCY_DURATION, FieldKeys.EMERGENCY_COOLDOWN)
    SettingsPage.GENERAL -> setOf(FieldKeys.THEME, FieldKeys.MASCOT, FieldKeys.DAY_START, FieldKeys.SKIP_DUMBPHONE_COUNTDOWN)
    SettingsPage.PRIVACY -> setOf(FieldKeys.LESS_PRECISE_LOCATION, FieldKeys.ANALYTICS)
    SettingsPage.UPDATES -> setOf(FieldKeys.UPDATES_WAIT, UPDATE_FIELD)
    SettingsPage.BACKUP -> setOf(FieldKeys.BACKUP_RESTORE)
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
  ScreenScaffold(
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
  var durationSheet by remember { mutableStateOf(false) }
  var cooldownSheet by remember { mutableStateOf(false) }
  Group(Modifier.padding(top = 8.dp)) {
    SwitchSettingRow(
      title = stringResource(R.string.setting_emergency_mode),
      subtitle = stringResource(R.string.emergency_mode_desc),
      icon = Icons.Rounded.Warning,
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
          icon = Icons.Rounded.Timer,
          onClick = { durationSheet = true },
          enabled = state.pendingOn(FieldKeys.EMERGENCY_DURATION) == null,
        )
        GroupStatus { FieldStatus(vm, FieldKeys.EMERGENCY_DURATION) }
        SettingRow(
          title = stringResource(R.string.setting_emergency_cooldown),
          subtitle = stringResource(R.string.emergency_cooldown_desc, s.emergencyCooldownHours),
          icon = Icons.Rounded.AcUnit,
          onClick = { cooldownSheet = true },
          enabled = state.pendingOn(FieldKeys.EMERGENCY_COOLDOWN) == null,
        )
        GroupStatus { FieldStatus(vm, FieldKeys.EMERGENCY_COOLDOWN) }
      }
    }
  }
  if (durationSheet) {
    var seconds by remember { mutableIntStateOf(s.emergencyDurationSeconds) }
    HaltSheet(
      title = stringResource(R.string.setting_emergency_duration),
      onDismiss = { durationSheet = false },
      confirm = stringResource(R.string.save),
      onConfirm = { if (seconds != s.emergencyDurationSeconds) vm.submit(SetEmergencyDuration(seconds)) },
    ) {
      BigValue(stringResource(R.string.emergency_duration_value, seconds))
      StepSlider(seconds, EMERGENCY_MIN_SECONDS..EMERGENCY_MAX_SECONDS) { seconds = it }
    }
  }
  if (cooldownSheet) {
    var hours by remember { mutableIntStateOf(s.emergencyCooldownHours) }
    HaltSheet(
      title = stringResource(R.string.setting_emergency_cooldown),
      onDismiss = { cooldownSheet = false },
      confirm = stringResource(R.string.save),
      onConfirm = { if (hours != s.emergencyCooldownHours) vm.submit(SetEmergencyCooldown(hours)) },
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
  var dayStartDialog by remember { mutableStateOf(false) }
  SectionHeader(stringResource(R.string.section_appearance))
  Group {
    val tick = segmentTick()
    Column {
      SettingRow(stringResource(R.string.setting_theme), icon = Icons.Rounded.Palette)
      Segments(
        labels = ThemeMode.entries.map { ChangeText.themeText(context, it) },
        selected = s.theme.ordinal,
        onSelect = { i -> ThemeMode.entries[i].let { if (s.theme != it) tick(); vm.submit(SetTheme(it)) } },
        modifier = Modifier.padding(start = 14.dp, end = 14.dp, bottom = 14.dp),
      )
    }
    Column {
      SettingRow(stringResource(R.string.setting_mascot), subtitle = stringResource(R.string.mascot_desc), icon = Icons.Rounded.Pets)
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
      icon = Icons.Rounded.WbTwilight,
      onClick = { dayStartDialog = true },
      enabled = state.pendingOn(FieldKeys.DAY_START) == null,
    )
    GroupStatus { FieldStatus(vm, FieldKeys.DAY_START) }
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
              if (on) Icon(Icons.Rounded.Check, null, Modifier.size(18.dp), tint = colors.primary)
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
      icon = Icons.Rounded.LocationOn,
      checked = s.lessPreciseLocation,
      enabled = state.pendingOn(FieldKeys.LESS_PRECISE_LOCATION) == null,
      onCheckedChange = { vm.submit(SetLessPreciseLocation(it)) },
    )
    GroupStatus { FieldStatus(vm, FieldKeys.LESS_PRECISE_LOCATION) }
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
    GroupStatus { FieldStatus(vm, FieldKeys.BACKUP_RESTORE, showValue = false) }
  }
  restoring?.let { RestoreBackupSheet(vm, it, onDone = { restoring = null }) }
}
