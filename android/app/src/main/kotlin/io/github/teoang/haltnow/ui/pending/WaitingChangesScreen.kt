package io.github.teoang.haltnow.ui.pending

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.teoang.haltnow.R
import io.github.teoang.haltnow.core.AppCategory
import io.github.teoang.haltnow.core.AppState
import io.github.teoang.haltnow.core.ApproveUpdate
import io.github.teoang.haltnow.core.Change
import io.github.teoang.haltnow.core.DeleteProfile
import io.github.teoang.haltnow.core.EditPlace
import io.github.teoang.haltnow.core.PendingChange
import io.github.teoang.haltnow.core.ProfileOption
import io.github.teoang.haltnow.core.RestoreBackup
import io.github.teoang.haltnow.core.SetAlwaysOn
import io.github.teoang.haltnow.core.SetAppRule
import io.github.teoang.haltnow.core.SetCategoryApp
import io.github.teoang.haltnow.core.SetCategoryRule
import io.github.teoang.haltnow.core.SetCategoryUse
import io.github.teoang.haltnow.core.SetClearFromRecents
import io.github.teoang.haltnow.core.SetLimit
import io.github.teoang.haltnow.core.SetLimitOption
import io.github.teoang.haltnow.core.SetSection
import io.github.teoang.haltnow.core.SetSectionException
import io.github.teoang.haltnow.core.SetStay
import io.github.teoang.haltnow.core.SetCustomSection
import io.github.teoang.haltnow.core.SetDay
import io.github.teoang.haltnow.core.SetDayStart
import io.github.teoang.haltnow.core.SetDelay
import io.github.teoang.haltnow.core.SetDnd
import io.github.teoang.haltnow.core.SetDumbphoneAllowedApps
import io.github.teoang.haltnow.core.SetDumbphoneApp
import io.github.teoang.haltnow.core.SetDumbphoneDnd
import io.github.teoang.haltnow.core.SetDumbphoneDurations
import io.github.teoang.haltnow.core.SetDumbphoneOption
import io.github.teoang.haltnow.core.SetEmergencyCooldown
import io.github.teoang.haltnow.core.SetEmergencyDuration
import io.github.teoang.haltnow.core.SetEmergencyModeEnabled
import io.github.teoang.haltnow.core.SetEnabled
import io.github.teoang.haltnow.core.SetLessPreciseLocation
import io.github.teoang.haltnow.core.SetOption
import io.github.teoang.haltnow.core.SetOtherApps
import io.github.teoang.haltnow.core.SetPause
import io.github.teoang.haltnow.core.SetPlace
import io.github.teoang.haltnow.core.SetPlaceMode
import io.github.teoang.haltnow.core.SetPlaces
import io.github.teoang.haltnow.core.SetPreventBypasses
import io.github.teoang.haltnow.core.SetQuickBlockEnd
import io.github.teoang.haltnow.core.SetScreenTime
import io.github.teoang.haltnow.core.SetSite
import io.github.teoang.haltnow.core.SetSiteMode
import io.github.teoang.haltnow.core.SetSkipDumbphoneCountdown
import io.github.teoang.haltnow.core.SetScreenTimeExcluded
import io.github.teoang.haltnow.core.SetTimePill
import io.github.teoang.haltnow.core.SetUsedPill
import io.github.teoang.haltnow.core.SetUnblock
import io.github.teoang.haltnow.core.SetUpdatesWait
import io.github.teoang.haltnow.core.SetVacation
import io.github.teoang.haltnow.core.SetWindow
import io.github.teoang.haltnow.core.SetWindows
import io.github.teoang.haltnow.core.UnblockTarget
import io.github.teoang.haltnow.diagnostics.Shown
import io.github.teoang.haltnow.ui.MainViewModel
import io.github.teoang.haltnow.ui.Screen
import io.github.teoang.haltnow.ui.components.AppIcon
import io.github.teoang.haltnow.ui.components.BackTopBar
import io.github.teoang.haltnow.ui.components.ChangeText
import io.github.teoang.haltnow.ui.components.Chevron
import io.github.teoang.haltnow.ui.components.Format
import io.github.teoang.haltnow.ui.components.Group
import io.github.teoang.haltnow.ui.components.GroupStatus
import io.github.teoang.haltnow.ui.components.LeadIcon
import io.github.teoang.haltnow.ui.components.MascotImage
import io.github.teoang.haltnow.ui.components.Mood
import io.github.teoang.haltnow.ui.components.NameText
import io.github.teoang.haltnow.ui.components.ScreenScaffold
import io.github.teoang.haltnow.ui.components.SectionHeader
import io.github.teoang.haltnow.ui.components.StatusCard
import io.github.teoang.haltnow.ui.components.backBarScroll
import io.github.teoang.haltnow.ui.profile.CategoryIcon
import io.github.teoang.haltnow.ui.profile.ProfileIconImage
import io.github.teoang.haltnow.ui.screenForChange
import io.github.teoang.haltnow.ui.theme.IconTone
import io.github.teoang.haltnow.ui.theme.LocalHaltColors
import io.github.teoang.haltnow.ui.components.AppIcons

private sealed interface WaitingGroup {
  data class Profile(val id: String) : WaitingGroup
  data object Dumbphone : WaitingGroup
  data object Unblock : WaitingGroup
  data object Settings : WaitingGroup
}

private fun groupOf(change: Change): WaitingGroup = when {
  change.profileId != null -> WaitingGroup.Profile(change.profileId!!)
  change is SetQuickBlockEnd ||
    change is SetDumbphoneAllowedApps ||
    change is SetDumbphoneApp ||
    change is SetDumbphoneDurations ||
    change is SetDumbphoneOption ||
    change is SetDumbphoneDnd ||
    change is SetSkipDumbphoneCountdown -> WaitingGroup.Dumbphone
  change is SetUnblock -> WaitingGroup.Unblock
  else -> WaitingGroup.Settings
}

/**
 * Every change waiting for the Time Delay, grouped by profile / Dumbphone mode / Unblock /
 * Settings (ordered by soonest to apply), using the same [Group] + [LeadIcon] style as the rest of
 * the app.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WaitingChangesScreen(
  vm: MainViewModel,
  onBack: () -> Unit,
  onNavigate: (Screen) -> Unit = {},
) {
  val state by vm.state.collectAsStateWithLifecycle()
  val now by vm.now.collectAsStateWithLifecycle()
  val context = LocalContext.current
  val scroll = backBarScroll()
  val pending = state.pending.sortedBy { it.appliesAt }
  // A waiting restore drops everything still in the queue when it applies.
  val restoreAt = pending.firstOrNull { it.change is RestoreBackup }?.appliesAt
  val grouped = pending.groupBy { groupOf(it.change) }

  ScreenScaffold(
    modifier = Modifier.nestedScroll(scroll.nestedScrollConnection),
    topBar = {
      BackTopBar(
        title = stringResource(R.string.waiting_title),
        onBack = onBack,
        scroll = scroll,
        actions = {
          if (pending.size >= 2) {
            val halt = LocalHaltColors.current
            Button(
              onClick = vm::cancelAll,
              colors = ButtonDefaults.buttonColors(containerColor = halt.card, contentColor = MaterialTheme.colorScheme.onSurface),
              contentPadding = PaddingValues(horizontal = 18.dp),
              modifier = Modifier.heightIn(min = 48.dp),
            ) { Text(stringResource(R.string.cancel_all)) }
          }
        },
      )
    },
  ) { padding ->
    if (pending.isEmpty()) {
      Column(
        Modifier.fillMaxSize().padding(padding).padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
      ) {
        MascotImage(state.settings.mascot, Mood.HAPPY, size = 200.dp)
        Text(
          stringResource(R.string.waiting_empty_title),
          style = MaterialTheme.typography.headlineSmall,
          textAlign = TextAlign.Center,
          modifier = Modifier.padding(top = 18.dp),
        )
        Text(
          stringResource(R.string.waiting_empty_body),
          style = MaterialTheme.typography.bodyLarge,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          textAlign = TextAlign.Center,
          modifier = Modifier.padding(top = 4.dp),
        )
      }
      return@ScreenScaffold
    }

    Column(
      Modifier
        .padding(top = padding.calculateTopPadding())
        .verticalScroll(rememberScrollState())
        .padding(bottom = padding.calculateBottomPadding() + 24.dp),
    ) {
      grouped.forEach { (group, items) ->
        val header = when (group) {
          is WaitingGroup.Profile -> state.profile(group.id)?.let(Shown::name).orEmpty()
          WaitingGroup.Dumbphone -> stringResource(R.string.quick_block_title)
          WaitingGroup.Unblock -> stringResource(R.string.unblock)
          WaitingGroup.Settings -> stringResource(R.string.nav_settings)
        }
        if (header.isNotEmpty()) SectionHeader(header)
        Group {
          items.forEach { p ->
            val line = ChangeText.describe(context, p.change, state, vm::label, appliesAt = p.appliesAt, includeScope = false)
            val target = screenForChange(p.change, state)
            Row(
              Modifier
                .fillMaxWidth()
                .then(if (target != null) Modifier.clickable { onNavigate(target) } else Modifier)
                .heightIn(min = 64.dp)
                .padding(horizontal = 14.dp, vertical = 11.dp),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
              ChangeIcon(p, state)
              Column(Modifier.weight(1f)) {
                NameText(line.item, style = MaterialTheme.typography.titleMedium)
                if (line.detail != null) {
                  NameText(
                    line.detail,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                  )
                }
              }
              if (target != null) Chevron()
            }
            GroupStatus {
              Column(Modifier.fillMaxWidth().padding(bottom = 6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                if (restoreAt != null && p.change !is RestoreBackup && p.appliesAt >= restoreAt) {
                  Text(
                    stringResource(R.string.replaced_by_restore),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.padding(horizontal = 4.dp),
                  )
                }
                StatusCard(
                  text = stringResource(line.countdownRes, Format.waiting(context, p, now)),
                  action = stringResource(R.string.cancel),
                  onAction = { vm.cancel(p.id) },
                )
              }
            }
          }
        }
      }
      if (state.settings.delaySeconds > 0L) {
        Text(
          stringResource(R.string.delay_desc, Format.delay(context, state.settings.delaySeconds)),
          style = MaterialTheme.typography.bodyMedium,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          modifier = Modifier.padding(horizontal = 32.dp, vertical = 16.dp),
        )
      }
    }
  }
}

/** Leading 42 dp icon matching where each feature lives in Settings, Home, or Profile. */
@Composable
private fun ChangeIcon(p: PendingChange, state: AppState) {
  val halt = LocalHaltColors.current
  val tones = halt.icons
  val dumbphoneTone = IconTone(halt.dumbphone.card, halt.dumbphone.onCard)
  when (val c = p.change) {
    is SetUnblock -> {
      val app = UnblockTarget.appOf(c.target)
      if (app != null) AppIcon(app, 42.dp) else LeadIcon(AppIcons.LockOpen, tone = tones.other)
    }
    is SetQuickBlockEnd,
    is SetDumbphoneAllowedApps,
    is SetDumbphoneDurations,
    is SetSkipDumbphoneCountdown -> LeadIcon(AppIcons.Dumbphone, tone = dumbphoneTone)
    is SetDumbphoneOption -> LeadIcon(optionIcon(c.option), tone = dumbphoneTone)
    is SetDumbphoneDnd -> LeadIcon(AppIcons.DoNotDisturbOn, tone = dumbphoneTone)
    is SetAppRule -> AppIcon(c.packageName, 42.dp)
    is SetCategoryApp -> AppIcon(c.packageName, 42.dp)
    is SetCategoryUse -> AppIcon(c.packageName, 42.dp)
    is SetDumbphoneApp -> AppIcon(c.packageName, 42.dp)
    is SetCategoryRule -> CategoryLead(c.category)
    is SetLimit -> c.packageName?.let { AppIcon(it, 42.dp) } ?: CategoryLead(c.category)
    is SetLimitOption -> c.packageName?.let { AppIcon(it, 42.dp) } ?: CategoryLead(c.category)
    is SetStay -> c.packageName?.let { AppIcon(it, 42.dp) } ?: CategoryLead(c.category)
    is SetOtherApps -> LeadIcon(AppIcons.Apps, tone = tones.soft)
    is SetScreenTime -> LeadIcon(AppIcons.HourglassTop, tone = tones.other)
    is SetSite, is SetSiteMode -> LeadIcon(AppIcons.Language, tone = tones.other)
    is SetAlwaysOn, is SetDay, is SetWindow, is SetWindows -> LeadIcon(AppIcons.Schedule, tone = tones.soft)
    is SetPlace, is SetPlaceMode, is SetPlaces, is EditPlace -> LeadIcon(AppIcons.Place, tone = tones.other)
    is SetPause -> LeadIcon(AppIcons.Pause, tone = tones.soft)
    is DeleteProfile -> LeadIcon(AppIcons.Delete, tone = tones.danger)
    is SetEnabled -> {
      val emoji = state.profile(c.profileId)?.let(Shown::emoji)
      if (emoji != null) ProfileIconImage(emoji, 30.dp, Modifier.padding(6.dp), filled = true, tint = MaterialTheme.colorScheme.primary)
      else LeadIcon(AppIcons.PowerSettingsNew, tone = tones.soft)
    }
    is SetOption -> LeadIcon(optionIcon(c.option), tone = tones.soft)
    is SetSection, is SetSectionException, is SetCustomSection -> LeadIcon(AppIcons.VisibilityOff, tone = tones.strong)
    is SetDnd -> LeadIcon(AppIcons.DoNotDisturbOn, tone = tones.soft)
    is SetDelay -> LeadIcon(AppIcons.HourglassTop, tone = tones.waiting)
    is SetPreventBypasses -> LeadIcon(AppIcons.Security, tone = tones.soft)
    is SetVacation -> LeadIcon(AppIcons.BeachAccess, tone = tones.other)
    is SetEmergencyModeEnabled,
    is SetEmergencyDuration,
    is SetEmergencyCooldown -> LeadIcon(AppIcons.Warning, tone = tones.danger)
    is SetDayStart -> LeadIcon(AppIcons.WbTwilight, tone = tones.soft)
    is SetTimePill -> LeadIcon(AppIcons.Timer, tone = tones.soft)
    is SetUsedPill -> LeadIcon(AppIcons.BarChart, tone = tones.soft)
    is SetScreenTimeExcluded -> LeadIcon(AppIcons.DoNotDisturbOn, tone = tones.soft)
    is SetClearFromRecents -> LeadIcon(AppIcons.CleaningServices, tone = tones.soft)
    is SetLessPreciseLocation -> LeadIcon(AppIcons.Lock, tone = tones.strong)
    is SetUpdatesWait, is ApproveUpdate -> LeadIcon(AppIcons.SystemUpdate, tone = tones.other)
    is RestoreBackup -> LeadIcon(AppIcons.SettingsBackupRestore, tone = tones.quiet)
    else -> LeadIcon(AppIcons.Tune, tone = tones.soft)
  }
}

@Composable
private fun CategoryLead(id: String?) =
  id?.let { AppCategory.of(it) }?.let { CategoryIcon(it) } ?: LeadIcon(AppIcons.Apps, tone = LocalHaltColors.current.icons.soft)

private fun optionIcon(o: ProfileOption) = when (o) {
  ProfileOption.BLOCK_NEW_APPS -> AppIcons.Download
  ProfileOption.HIDE_NOTIFICATIONS -> AppIcons.NotificationsOff
  ProfileOption.DO_NOT_DISTURB -> AppIcons.DoNotDisturbOn
  ProfileOption.PAUSE_PLAYBACK -> AppIcons.Pause
}
