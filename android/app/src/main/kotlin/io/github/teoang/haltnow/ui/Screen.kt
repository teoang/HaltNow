package io.github.teoang.haltnow.ui

import androidx.navigation3.runtime.NavKey
import io.github.teoang.haltnow.core.AppState
import io.github.teoang.haltnow.core.ApproveUpdate
import io.github.teoang.haltnow.core.BlockReason
import io.github.teoang.haltnow.core.Change
import io.github.teoang.haltnow.core.CreateProfile
import io.github.teoang.haltnow.core.DeleteProfile
import io.github.teoang.haltnow.core.EditPlace
import io.github.teoang.haltnow.core.MoveProfile
import io.github.teoang.haltnow.core.ProfileOption
import io.github.teoang.haltnow.core.RenameProfile
import io.github.teoang.haltnow.core.RestoreBackup
import io.github.teoang.haltnow.core.SetAlwaysOn
import io.github.teoang.haltnow.core.SetAnalytics
import io.github.teoang.haltnow.core.SetAppRule
import io.github.teoang.haltnow.core.SetCategoryApp
import io.github.teoang.haltnow.core.SetCategoryRule
import io.github.teoang.haltnow.core.SetCategoryUse
import io.github.teoang.haltnow.core.SetClearFromRecents
import io.github.teoang.haltnow.core.SetLimit
import io.github.teoang.haltnow.core.SetStay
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
import io.github.teoang.haltnow.core.SetOption
import io.github.teoang.haltnow.core.SetScreenTimeExcluded
import io.github.teoang.haltnow.core.SetTimePill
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
import io.github.teoang.haltnow.core.SetTheme
import io.github.teoang.haltnow.core.SetUnblock
import io.github.teoang.haltnow.core.SetUpdatesWait
import io.github.teoang.haltnow.core.SetVacation
import io.github.teoang.haltnow.core.SetWindow
import io.github.teoang.haltnow.core.SetWindows
import kotlinx.serialization.Serializable

/** A profile section to highlight when arriving from a block banner or waiting change. */
@Serializable
enum class ProfileHighlight { APPS, SITES, APP_SECTIONS, WHEN, PLACE, OPTIONS }

/** A Settings row to scroll to and highlight when arriving from Home or Waiting changes. */
@Serializable
enum class SettingsHighlight { DELAY, PREVENT_BYPASSES, VACATION, EMERGENCY, GENERAL, PRIVACY, UPDATES, BACKUP }

/** Which section of a profile explains [kind], or null when none applies. */
fun highlightSectionFor(kind: BlockReason.Kind?): ProfileHighlight? = when (kind) {
  BlockReason.Kind.LISTED_APP,
  BlockReason.Kind.NOT_IN_ALLOWED_APPS,
  BlockReason.Kind.LIMIT_APP_TIME,
  BlockReason.Kind.LIMIT_APP_OPENS,
  BlockReason.Kind.BREAK,
  BlockReason.Kind.LIMIT_TOTAL_TIME -> ProfileHighlight.APPS
  BlockReason.Kind.LISTED_SITE,
  BlockReason.Kind.NOT_IN_ALLOWED_SITES,
  BlockReason.Kind.UNSUPPORTED_BROWSER -> ProfileHighlight.SITES
  BlockReason.Kind.SHORTS,
  BlockReason.Kind.YOUTUBE_SUBSCRIPTIONS,
  BlockReason.Kind.REELS,
  BlockReason.Kind.WHATSAPP_UPDATES,
  BlockReason.Kind.WHATSAPP_COMMUNITIES -> ProfileHighlight.APP_SECTIONS
  BlockReason.Kind.QUICK_BLOCK, null -> null
}

/** Which App section option explains [kind], or null when [kind] isn't an App section block. */
fun highlightOptionFor(kind: BlockReason.Kind?): ProfileOption? = when (kind) {
  BlockReason.Kind.SHORTS -> ProfileOption.BLOCK_SHORTS
  BlockReason.Kind.YOUTUBE_SUBSCRIPTIONS -> ProfileOption.BLOCK_YOUTUBE_SUBSCRIPTIONS
  BlockReason.Kind.REELS -> ProfileOption.BLOCK_REELS
  BlockReason.Kind.WHATSAPP_UPDATES -> ProfileOption.BLOCK_WHATSAPP_UPDATES
  BlockReason.Kind.WHATSAPP_COMMUNITIES -> ProfileOption.BLOCK_WHATSAPP_COMMUNITIES
  else -> null
}

/** Where tapping a waiting [change] navigates, with highlight on the relevant section or row. */
fun screenForChange(change: Change, state: AppState): Screen? {
  val pid = change.profileId
  if (pid != null) {
    if (change is CreateProfile || state.profile(pid) == null) return null
    return when (change) {
      is SetOtherApps -> Screen.Profile(pid, ProfileHighlight.APPS, BlockReason.Kind.NOT_IN_ALLOWED_APPS)
      is SetScreenTime -> Screen.Profile(pid, ProfileHighlight.APPS, BlockReason.Kind.LIMIT_TOTAL_TIME)
      is SetAppRule, is SetCategoryRule, is SetCategoryApp, is SetCategoryUse, is SetLimit, is SetStay -> Screen.Profile(pid, ProfileHighlight.APPS)
      is SetSite, is SetSiteMode -> Screen.Profile(pid, ProfileHighlight.SITES)
      is SetAlwaysOn, is SetDay, is SetWindow, is SetWindows -> Screen.Profile(pid, ProfileHighlight.WHEN)
      is SetPlace, is SetPlaceMode, is SetPlaces -> Screen.Profile(pid, ProfileHighlight.PLACE)
      is SetDnd -> Screen.Profile(pid, ProfileHighlight.OPTIONS)
      is SetOption -> when (change.option) {
        ProfileOption.BLOCK_NEW_APPS -> Screen.Profile(pid, ProfileHighlight.APPS)
        ProfileOption.BLOCK_SHORTS -> Screen.Profile(pid, ProfileHighlight.APP_SECTIONS, BlockReason.Kind.SHORTS)
        ProfileOption.BLOCK_YOUTUBE_SUBSCRIPTIONS -> Screen.Profile(pid, ProfileHighlight.APP_SECTIONS, BlockReason.Kind.YOUTUBE_SUBSCRIPTIONS)
        ProfileOption.BLOCK_REELS -> Screen.Profile(pid, ProfileHighlight.APP_SECTIONS, BlockReason.Kind.REELS)
        ProfileOption.BLOCK_WHATSAPP_UPDATES -> Screen.Profile(pid, ProfileHighlight.APP_SECTIONS, BlockReason.Kind.WHATSAPP_UPDATES)
        ProfileOption.BLOCK_WHATSAPP_COMMUNITIES -> Screen.Profile(pid, ProfileHighlight.APP_SECTIONS, BlockReason.Kind.WHATSAPP_COMMUNITIES)
        ProfileOption.HIDE_NOTIFICATIONS,
        ProfileOption.PAUSE_PLAYBACK,
        ProfileOption.DO_NOT_DISTURB -> Screen.Profile(pid, ProfileHighlight.OPTIONS)
      }
      is DeleteProfile, is RenameProfile, is SetEmoji, is SetEnabled, is SetPause, is MoveProfile -> Screen.Profile(pid)
      else -> Screen.Profile(pid)
    }
  }
  return when (change) {
    is SetDelay -> Screen.Settings(SettingsHighlight.DELAY)
    is SetPreventBypasses -> Screen.Settings(SettingsHighlight.PREVENT_BYPASSES)
    is SetVacation -> Screen.Settings(SettingsHighlight.VACATION)
    is SetEmergencyModeEnabled, is SetEmergencyDuration, is SetEmergencyCooldown -> Screen.Settings(SettingsHighlight.EMERGENCY)
    is SetTheme, is SetMascot, is SetDayStart, is SetTimePill, is SetScreenTimeExcluded, is SetClearFromRecents -> Screen.Settings(SettingsHighlight.GENERAL)
    is SetSkipDumbphoneCountdown, is SetDumbphoneAllowedApps, is SetDumbphoneApp, is SetDumbphoneDurations, is SetDumbphoneOption -> Screen.Dumbphone()
    is SetDumbphoneDnd -> Screen.Dumbphone(openDnd = true)
    is SetLessPreciseLocation, is SetAnalytics -> Screen.Settings(SettingsHighlight.PRIVACY)
    is SetUpdatesWait, is ApproveUpdate -> Screen.Settings(SettingsHighlight.UPDATES)
    is RestoreBackup -> Screen.Settings(SettingsHighlight.BACKUP)
    is SetQuickBlockEnd, is SetUnblock -> Screen.Home
    is EditPlace -> state.profiles.firstOrNull { p -> p.places.any { it.identity() == change.placeIdentity } }
      ?.let { Screen.Profile(it.id, ProfileHighlight.PLACE) }
    else -> null
  }
}

@Serializable
sealed interface Screen : NavKey {
  @Serializable data object Home : Screen
  @Serializable data object Stats : Screen
  @Serializable data object Waiting : Screen
  @Serializable data class Settings(val highlight: SettingsHighlight? = null) : Screen
  @Serializable data object About : Screen
  /** A subpage of Settings, opened from its main list. */
  @Serializable data class SettingsSub(val page: SettingsPage) : Screen
  @Serializable data object NewProfile : Screen
  @Serializable data class Dumbphone(val openDnd: Boolean = false) : Screen
  @Serializable data class Profile(
    val id: String,
    val highlight: ProfileHighlight? = null,
    val highlightReason: BlockReason.Kind? = null,
  ) : Screen
}

/** The subpages of Settings, in the order they are listed. */
@Serializable
enum class SettingsPage { EMERGENCY, GENERAL, PRIVACY, UPDATES, BACKUP }
