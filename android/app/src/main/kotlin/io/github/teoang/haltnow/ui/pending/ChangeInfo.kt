package io.github.teoang.haltnow.ui.pending

import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import io.github.teoang.haltnow.core.ActivateEmergencyMode
import io.github.teoang.haltnow.core.AppCategory
import io.github.teoang.haltnow.core.AppState
import io.github.teoang.haltnow.core.ApproveUpdate
import io.github.teoang.haltnow.core.BlockReason
import io.github.teoang.haltnow.core.Change
import io.github.teoang.haltnow.core.CreateProfile
import io.github.teoang.haltnow.core.DeleteProfile
import io.github.teoang.haltnow.core.EditPlace
import io.github.teoang.haltnow.core.FinishOnboarding
import io.github.teoang.haltnow.core.MoveProfile
import io.github.teoang.haltnow.core.ProfileOption
import io.github.teoang.haltnow.core.RenamePlace
import io.github.teoang.haltnow.core.RenameProfile
import io.github.teoang.haltnow.core.RestoreBackup
import io.github.teoang.haltnow.core.RuleChange
import io.github.teoang.haltnow.core.SetAlwaysOn
import io.github.teoang.haltnow.core.SetAnalytics
import io.github.teoang.haltnow.core.SetAppRule
import io.github.teoang.haltnow.core.SetCategoryApp
import io.github.teoang.haltnow.core.SetCategoryRule
import io.github.teoang.haltnow.core.SetCategoryUse
import io.github.teoang.haltnow.core.SetClearFromRecents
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
import io.github.teoang.haltnow.core.SetEmoji
import io.github.teoang.haltnow.core.SetEnabled
import io.github.teoang.haltnow.core.SetLessPreciseLocation
import io.github.teoang.haltnow.core.SetMascot
import io.github.teoang.haltnow.core.SetOpenInstead
import io.github.teoang.haltnow.core.SetOption
import io.github.teoang.haltnow.core.SetOtherApps
import io.github.teoang.haltnow.core.SetPause
import io.github.teoang.haltnow.core.SetPlace
import io.github.teoang.haltnow.core.SetPlaceMode
import io.github.teoang.haltnow.core.SetPlaces
import io.github.teoang.haltnow.core.SetPreventBypasses
import io.github.teoang.haltnow.core.SetQuickBlockEnd
import io.github.teoang.haltnow.core.SetCheckIn
import io.github.teoang.haltnow.core.SetReason
import io.github.teoang.haltnow.core.SetScreenTime
import io.github.teoang.haltnow.core.SetScreenTimeExcluded
import io.github.teoang.haltnow.core.SetSection
import io.github.teoang.haltnow.core.SetSectionException
import io.github.teoang.haltnow.core.SetSite
import io.github.teoang.haltnow.core.SetSiteMode
import io.github.teoang.haltnow.core.SetSkipDumbphoneCountdown
import io.github.teoang.haltnow.core.SetTheme
import io.github.teoang.haltnow.core.SetTimePill
import io.github.teoang.haltnow.core.SetUnblock
import io.github.teoang.haltnow.core.SetUpdatesWait
import io.github.teoang.haltnow.core.SetUsedPill
import io.github.teoang.haltnow.core.SetVacation
import io.github.teoang.haltnow.core.SetWindow
import io.github.teoang.haltnow.core.SetWindows
import io.github.teoang.haltnow.core.UnblockTarget
import io.github.teoang.haltnow.core.UpdateHandled
import io.github.teoang.haltnow.core.profileId
import io.github.teoang.haltnow.diagnostics.Shown
import io.github.teoang.haltnow.ui.ProfileHighlight
import io.github.teoang.haltnow.ui.Screen
import io.github.teoang.haltnow.ui.SettingsHighlight
import io.github.teoang.haltnow.ui.components.AppIcon
import io.github.teoang.haltnow.ui.components.AppIcons
import io.github.teoang.haltnow.ui.components.LeadIcon
import io.github.teoang.haltnow.ui.profile.CategoryIcon
import io.github.teoang.haltnow.ui.profile.ProfileIconImage
import io.github.teoang.haltnow.ui.theme.IconTone
import io.github.teoang.haltnow.ui.theme.IconTones
import io.github.teoang.haltnow.ui.theme.LocalHaltColors

/** What `Waiting changes` lists together. */
sealed interface WaitingGroup {
  data class Profile(val id: String) : WaitingGroup
  data object Dumbphone : WaitingGroup
  data object Unblock : WaitingGroup
  data object Settings : WaitingGroup
}

/** How a [Change] looks while it waits: its icon, its group, and the [screen] a tap opens. */
class ChangeInfo(val group: WaitingGroup, val screen: Screen?, val icon: @Composable () -> Unit)

/** Has no `else`, so that a new kind of change doesn't compile until it is placed here. */
fun changeInfo(change: Change, state: AppState): ChangeInfo {
  fun profile(
    highlight: ProfileHighlight? = null,
    reason: BlockReason.Kind? = null,
    section: String? = null,
    id: String = change.profileId.orEmpty(),
    icon: @Composable () -> Unit,
  ) = ChangeInfo(WaitingGroup.Profile(id), state.profile(id)?.let { Screen.Profile(id, highlight, reason, section) }, icon)
  fun dumbphone(screen: Screen = Screen.Dumbphone(), icon: @Composable () -> Unit) = ChangeInfo(WaitingGroup.Dumbphone, screen, icon)
  fun settings(highlight: SettingsHighlight, icon: @Composable () -> Unit) =
    ChangeInfo(WaitingGroup.Settings, Screen.Settings(highlight), icon)

  return when (change) {
    is CreateProfile, is RenameProfile, is SetEmoji, is MoveProfile, is SetOpenInstead, is SetReason, is SetCheckIn -> profile { LeadIcon(AppIcons.Tune) }
    is DeleteProfile -> profile { LeadIcon(AppIcons.Delete, tone = tones.danger) }
    is SetEnabled -> profile {
      val emoji = state.profile(change.profileId)?.let(Shown::emoji)
      if (emoji != null) ProfileIconImage(emoji, 30.dp, Modifier.padding(6.dp), filled = true, tint = MaterialTheme.colorScheme.primary)
      else LeadIcon(AppIcons.PowerSettingsNew)
    }
    is SetPause -> profile { LeadIcon(AppIcons.Pause) }
    is SetOtherApps -> profile(ProfileHighlight.APPS, BlockReason.Kind.NOT_IN_ALLOWED_APPS) { LeadIcon(AppIcons.Apps) }
    is SetScreenTime -> profile(ProfileHighlight.APPS, BlockReason.Kind.LIMIT_TOTAL_TIME) {
      LeadIcon(AppIcons.HourglassTop, tone = tones.other)
    }
    is SetAppRule -> profile(ProfileHighlight.APPS) { AppIcon(change.packageName, 42.dp) }
    is SetCategoryApp -> profile(ProfileHighlight.APPS) { AppIcon(change.packageName, 42.dp) }
    is SetCategoryUse -> profile(ProfileHighlight.APPS) { AppIcon(change.packageName, 42.dp) }
    is SetCategoryRule -> profile(ProfileHighlight.APPS) { CategoryLead(change.category) }
    is RuleChange -> profile(ProfileHighlight.APPS) {
      change.packageName?.let { AppIcon(it, 42.dp) } ?: CategoryLead(change.category)
    }
    is SetSite, is SetSiteMode -> profile(ProfileHighlight.SITES) { LeadIcon(AppIcons.Language, tone = tones.other) }
    is SetAlwaysOn, is SetDay, is SetWindow, is SetWindows ->
      profile(ProfileHighlight.WHEN) { LeadIcon(AppIcons.Schedule) }
    is SetPlace, is SetPlaceMode, is SetPlaces -> profile(ProfileHighlight.PLACE) { PlaceLead() }
    is EditPlace -> state.profiles.firstOrNull { p -> p.places.any { it.identity() == change.placeIdentity } }
      ?.let { profile(ProfileHighlight.PLACE, id = it.id) { PlaceLead() } }
      ?: ChangeInfo(WaitingGroup.Settings, null) { PlaceLead() }
    is SetOption -> profile(if (change.option == ProfileOption.DO_NOT_DISTURB) ProfileHighlight.DND else ProfileHighlight.APPS) {
      LeadIcon(optionIcon(change.option))
    }
    is SetDnd -> profile(ProfileHighlight.DND) { LeadIcon(AppIcons.DoNotDisturbOn) }
    is SetSection -> profile(ProfileHighlight.APP_SECTIONS, section = change.section) { SectionLead() }
    is SetSectionException -> profile(ProfileHighlight.APP_SECTIONS, section = change.section) { SectionLead() }
    is SetCustomSection -> profile(ProfileHighlight.APP_SECTIONS) { SectionLead() }

    is SetQuickBlockEnd -> dumbphone(Screen.Home) { DumbphoneLead() }
    is SetDumbphoneAllowedApps, is SetDumbphoneDurations, is SetSkipDumbphoneCountdown -> dumbphone { DumbphoneLead() }
    is SetDumbphoneApp -> dumbphone { AppIcon(change.packageName, 42.dp) }
    is SetDumbphoneOption -> dumbphone { DumbphoneLead(optionIcon(change.option)) }
    is SetDumbphoneDnd -> dumbphone(Screen.Dumbphone(openDnd = true)) { DumbphoneLead(AppIcons.DoNotDisturbOn) }

    is SetUnblock -> ChangeInfo(WaitingGroup.Unblock, Screen.Home) {
      UnblockTarget.appOf(change.target)?.let { AppIcon(it, 42.dp) } ?: LeadIcon(AppIcons.LockOpen, tone = tones.other)
    }

    is SetDelay -> settings(SettingsHighlight.DELAY) { LeadIcon(AppIcons.HourglassTop, tone = tones.waiting) }
    is SetPreventBypasses -> settings(SettingsHighlight.PREVENT_BYPASSES) { LeadIcon(AppIcons.Security) }
    is SetVacation -> settings(SettingsHighlight.VACATION) { LeadIcon(AppIcons.BeachAccess, tone = tones.other) }
    is SetEmergencyModeEnabled, is SetEmergencyDuration, is SetEmergencyCooldown ->
      settings(SettingsHighlight.EMERGENCY) { LeadIcon(AppIcons.Warning, tone = tones.danger) }
    is SetTheme, is SetMascot -> settings(SettingsHighlight.GENERAL) { LeadIcon(AppIcons.Tune) }
    is SetDayStart -> settings(SettingsHighlight.GENERAL) { LeadIcon(AppIcons.WbTwilight) }
    is SetTimePill -> settings(SettingsHighlight.GENERAL) { LeadIcon(AppIcons.Timer) }
    is SetUsedPill -> settings(SettingsHighlight.GENERAL) { LeadIcon(AppIcons.BarChart) }
    is SetScreenTimeExcluded -> settings(SettingsHighlight.GENERAL) { LeadIcon(AppIcons.DoNotDisturbOn) }
    is SetClearFromRecents -> settings(SettingsHighlight.GENERAL) { LeadIcon(AppIcons.CleaningServices) }
    is SetLessPreciseLocation -> settings(SettingsHighlight.PRIVACY) { LeadIcon(AppIcons.Lock, tone = tones.strong) }
    is SetAnalytics -> settings(SettingsHighlight.PRIVACY) { LeadIcon(AppIcons.Tune) }
    is SetUpdatesWait, is ApproveUpdate -> settings(SettingsHighlight.UPDATES) { LeadIcon(AppIcons.SystemUpdate, tone = tones.other) }
    is RestoreBackup -> settings(SettingsHighlight.BACKUP) { LeadIcon(AppIcons.SettingsBackupRestore, tone = tones.quiet) }

    // These never wait.
    is RenamePlace, is FinishOnboarding, is UpdateHandled, is ActivateEmergencyMode ->
      ChangeInfo(WaitingGroup.Settings, null) { LeadIcon(AppIcons.Tune) }
  }
}

private val tones: IconTones
  @Composable get() = LocalHaltColors.current.icons

@Composable
private fun CategoryLead(id: String?) = id?.let { AppCategory.of(it) }?.let { CategoryIcon(it) } ?: LeadIcon(AppIcons.Apps)

@Composable
private fun PlaceLead() = LeadIcon(AppIcons.Place, tone = tones.other)

@Composable
private fun SectionLead() = LeadIcon(AppIcons.VisibilityOff, tone = tones.strong)

@Composable
private fun DumbphoneLead(icon: Int = AppIcons.Dumbphone) {
  val colors = LocalHaltColors.current.dumbphone
  LeadIcon(icon, tone = IconTone(colors.card, colors.onCard))
}

private fun optionIcon(o: ProfileOption) = when (o) {
  ProfileOption.BLOCK_NEW_APPS -> AppIcons.Download
  ProfileOption.HIDE_NOTIFICATIONS -> AppIcons.NotificationsOff
  ProfileOption.DO_NOT_DISTURB -> AppIcons.DoNotDisturbOn
  ProfileOption.PAUSE_PLAYBACK -> AppIcons.Pause
}
