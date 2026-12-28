package io.github.teoang.haltnow.ui.settings

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.view.HapticFeedbackConstants
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.teoang.haltnow.BuildConfig
import io.github.teoang.haltnow.R
import io.github.teoang.haltnow.core.FieldKeys
import io.github.teoang.haltnow.guard.AdminReceiver
import io.github.teoang.haltnow.guard.AppReset
import io.github.teoang.haltnow.ui.MainViewModel
import io.github.teoang.haltnow.ui.Screen
import io.github.teoang.haltnow.ui.SettingsHighlight
import io.github.teoang.haltnow.ui.SettingsPage
import io.github.teoang.haltnow.ui.components.DangerHeader
import io.github.teoang.haltnow.ui.components.Format
import io.github.teoang.haltnow.ui.components.HaltSheet
import io.github.teoang.haltnow.ui.components.LeadIcon
import io.github.teoang.haltnow.ui.components.ListPane
import io.github.teoang.haltnow.ui.components.LocalHaptics
import io.github.teoang.haltnow.ui.components.NumberedSteps
import io.github.teoang.haltnow.ui.components.PaneItem
import io.github.teoang.haltnow.ui.startActivitySafely
import io.github.teoang.haltnow.ui.theme.IconTone
import io.github.teoang.haltnow.ui.theme.LocalHaltColors
import kotlinx.coroutines.delay
import io.github.teoang.haltnow.ui.components.AppIcons

/** The pages of Settings, on the left of the open one: see [ListPane]. */
@Composable
fun SettingsListPane(
  vm: MainViewModel,
  /** What is open: Settings itself is the page of the protections. */
  open: Screen,
  onOpen: (Screen) -> Unit,
  leave: LeaveActions,
  onBack: () -> Unit,
) {
  val state by vm.state.collectAsStateWithLifecycle()
  val context = LocalContext.current
  val halt = LocalHaltColors.current
  val tones = halt.icons
  val red = IconTone(halt.outside, halt.onOutside)
  val page = settingsPageOf(open)
  val waiting = { fields: Set<String> -> state.pending.count { it.change.field in fields } }
  val items = listOf(
    PaneItem(
      key = "protection",
      title = stringResource(R.string.settings_protection),
      subtitle = stringResource(R.string.settings_protection_summary, Format.delay(context, state.settings.delaySeconds)),
      // Emergency mode opens from its row there.
      selected = open != Screen.About && (page == null || page == SettingsPage.EMERGENCY),
      waiting = waiting(PROTECTION_FIELDS + SettingsPage.EMERGENCY.fields),
      icon = { LeadIcon(AppIcons.HourglassTop, tone = tones.waiting) },
      onClick = { onOpen(Screen.Settings()) },
    ),
  ) + SettingsPage.entries.filter { it != SettingsPage.EMERGENCY }.map {
    PaneItem(
      key = it.name,
      title = stringResource(it.title),
      subtitle = pageSummary(vm, it),
      selected = it == page,
      waiting = waiting(it.fields),
      icon = { LeadIcon(it.icon, tone = it.tone) },
      onClick = { onOpen(Screen.SettingsSub(it)) },
    )
  } + listOf(
    PaneItem(
      key = "about",
      title = stringResource(R.string.about_title),
      subtitle = stringResource(R.string.version_value, BuildConfig.VERSION_NAME),
      selected = open == Screen.About,
      icon = { LeadIcon(AppIcons.Info, tone = tones.quiet) },
      onClick = { onOpen(Screen.About) },
    ),
    PaneItem(
      key = "reset",
      title = stringResource(R.string.setting_reset),
      subtitle = stringResource(R.string.reset_desc),
      icon = { LeadIcon(AppIcons.CleaningServices, tone = red) },
      card = halt.dangerCard,
      above = { DangerHeader() },
      tick = false,
      onClick = leave.reset,
    ),
    PaneItem(
      key = "uninstall",
      title = stringResource(R.string.setting_uninstall),
      subtitle = stringResource(R.string.uninstall_desc),
      icon = { LeadIcon(AppIcons.Delete, tone = red) },
      card = halt.dangerCard,
      tick = false,
      onClick = leave.uninstall,
    ),
  )
  ListPane(stringResource(R.string.settings_title), items, onBack)
}

private val PROTECTION_FIELDS = setOf(FieldKeys.DELAY, FieldKeys.PREVENT_BYPASSES, FieldKeys.VACATION)

/**
 * The page [screen] shows next to [SettingsListPane], or null for the protections: a highlight that
 * points to the row of a page opens that page, since the rows are in the list.
 */
fun settingsPageOf(screen: Screen): SettingsPage? = when (screen) {
  is Screen.SettingsSub -> screen.page
  Screen.Diagnostics, Screen.LightLog -> SettingsPage.TROUBLESHOOTING
  is Screen.Settings -> when (screen.highlight) {
    SettingsHighlight.GENERAL -> SettingsPage.GENERAL
    SettingsHighlight.PRIVACY -> SettingsPage.PRIVACY
    SettingsHighlight.UPDATES -> SettingsPage.UPDATES
    SettingsHighlight.BACKUP -> SettingsPage.BACKUP
    SettingsHighlight.TROUBLESHOOTING -> SettingsPage.TROUBLESHOOTING
    else -> null
  }
  else -> null
}

/** Reset and Uninstall, from the list of Settings or from the one beside the page. */
class LeaveActions(val reset: () -> Unit, val uninstall: () -> Unit)

/** Holds their sheets too. [onPreventBypasses] shows where to turn Strict mode off. */
@Composable
fun rememberLeaveActions(vm: MainViewModel, onPreventBypasses: () -> Unit): LeaveActions {
  val state by vm.state.collectAsStateWithLifecycle()
  val context = LocalContext.current
  val haptic = LocalHaptics.current
  val guarded = state.settings.preventBypasses
  var resetSheet by rememberSaveable { mutableStateOf(false) }
  var uninstallSheet by rememberSaveable { mutableStateOf(false) }
  if (resetSheet) {
    if (guarded) {
      PreventBypassesFirst(
        title = stringResource(R.string.reset_sheet_title),
        then = stringResource(R.string.reset_step2),
        onDismiss = { resetSheet = false },
        onGo = onPreventBypasses,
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
      onGo = onPreventBypasses,
    )
  }
  return LeaveActions(
    reset = {
      if (guarded) haptic(HapticFeedbackConstants.REJECT)
      resetSheet = true
    },
    uninstall = {
      if (guarded) {
        haptic(HapticFeedbackConstants.REJECT)
        uninstallSheet = true
      } else {
        AdminReceiver.remove(context)
        openUninstall(context)
      }
    },
  )
}

/** Reset and Uninstall wait for Strict mode to be off: where to turn it off, and what to do [then]. */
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
