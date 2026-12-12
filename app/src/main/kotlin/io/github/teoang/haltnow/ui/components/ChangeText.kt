package io.github.teoang.haltnow.ui.components

import android.content.Context
import io.github.teoang.haltnow.R
import io.github.teoang.haltnow.core.SetStrictMode
import io.github.teoang.haltnow.core.MoveProfile
import io.github.teoang.haltnow.core.ApproveUpdate
import io.github.teoang.haltnow.core.SetUpdatesWait
import io.github.teoang.haltnow.core.UpdateHandled
import io.github.teoang.haltnow.core.AppState
import io.github.teoang.haltnow.core.BlockMode
import io.github.teoang.haltnow.core.Change
import io.github.teoang.haltnow.core.CreateProfile
import io.github.teoang.haltnow.core.DeleteProfile
import io.github.teoang.haltnow.core.FinishOnboarding
import io.github.teoang.haltnow.core.Limit
import io.github.teoang.haltnow.core.LimitKind
import io.github.teoang.haltnow.core.PlaceMode
import io.github.teoang.haltnow.core.ProfileOption
import io.github.teoang.haltnow.core.RenameProfile
import io.github.teoang.haltnow.core.RestoreBackup
import io.github.teoang.haltnow.core.SetAdvancedMode
import io.github.teoang.haltnow.core.SetAlwaysOn
import io.github.teoang.haltnow.core.SetApp
import io.github.teoang.haltnow.core.SetAppMode
import io.github.teoang.haltnow.core.SetDay
import io.github.teoang.haltnow.core.SetDayStart
import io.github.teoang.haltnow.core.SetDelay
import io.github.teoang.haltnow.core.SetEnabled
import io.github.teoang.haltnow.core.SetEnd
import io.github.teoang.haltnow.core.SetAnalytics
import io.github.teoang.haltnow.core.SetLessPreciseLocation
import io.github.teoang.haltnow.core.SetLimit
import io.github.teoang.haltnow.core.SetNewApp
import io.github.teoang.haltnow.core.SetOption
import io.github.teoang.haltnow.core.SetDnd
import io.github.teoang.haltnow.core.DndKey
import io.github.teoang.haltnow.core.Senders
import io.github.teoang.haltnow.core.Conversations
import io.github.teoang.haltnow.core.Place
import io.github.teoang.haltnow.core.SetPlaces
import io.github.teoang.haltnow.core.SetPreventBypasses
import io.github.teoang.haltnow.core.SetQuickBlockEnd
import io.github.teoang.haltnow.core.SetSite
import io.github.teoang.haltnow.core.SetSiteMode
import io.github.teoang.haltnow.core.SetStart
import io.github.teoang.haltnow.core.SetTheme
import io.github.teoang.haltnow.core.SetUninstallUnlocked
import io.github.teoang.haltnow.core.SetVacation
import io.github.teoang.haltnow.core.ThemeMode

/** A change as the user reads it: what it touches, and the value it changes to. */
data class ChangeLine(val item: String, val newValue: String)

object ChangeText {

  fun describe(context: Context, change: Change, state: AppState, appLabel: (String) -> String): ChangeLine {
    fun s(id: Int, vararg args: Any) = context.getString(id, *args)
    val profile = change.profileId?.let { state.profile(it)?.name } ?: ""
    fun inProfile(item: String) = if (profile.isEmpty()) item else s(R.string.change_in_profile, profile, item)
    fun onOff(on: Boolean) = s(if (on) R.string.value_on else R.string.value_off)
    return when (change) {
      is CreateProfile -> ChangeLine(change.profile.name, s(R.string.value_created))
      is DeleteProfile -> ChangeLine(profile, s(R.string.value_deleted))
      is RenameProfile -> ChangeLine(inProfile(s(R.string.field_name)), change.name)
      is SetEnabled -> ChangeLine(profile, onOff(change.enabled))
      is MoveProfile -> ChangeLine(profile, s(R.string.value_position, change.index + 1))
      is SetAppMode -> ChangeLine(inProfile(s(R.string.field_apps)), modeText(context, change.mode, apps = true))
      is SetApp -> ChangeLine(inProfile(appLabel(change.packageName)), listedText(context, state, change.profileId, change.listed, apps = true))
      is SetSiteMode -> ChangeLine(inProfile(s(R.string.field_sites)), modeText(context, change.mode, apps = false))
      is SetSite -> ChangeLine(inProfile(change.domain), listedText(context, state, change.profileId, change.listed, apps = false))
      is SetLimit -> ChangeLine(
        inProfile(change.limit?.let { limitTitle(context, it, appLabel) } ?: s(R.string.field_limit)),
        change.limit?.let { limitValue(context, it) } ?: s(R.string.value_removed),
      )
      is SetAlwaysOn -> ChangeLine(inProfile(s(R.string.field_when)), s(if (change.alwaysOn) R.string.when_always else R.string.when_scheduled))
      is SetDay -> ChangeLine(
        inProfile(context.resources.getStringArray(R.array.days_long)[change.day - 1]),
        s(if (change.included) R.string.value_included else R.string.value_excluded),
      )
      is SetStart -> ChangeLine(inProfile(s(R.string.field_start)), Format.minuteOfDay(context, change.minute))
      is SetEnd -> ChangeLine(inProfile(s(R.string.field_end)), Format.minuteOfDay(context, change.minute))
      is SetPlaces -> ChangeLine(inProfile(s(R.string.field_place)), placesText(context, change.places, change.mode))
      is SetOption -> ChangeLine(inProfile(optionTitle(context, change.option)), onOff(change.on))
      is SetDnd -> ChangeLine(
        inProfile(s(R.string.change_in_dnd, dndTitle(context, change.key))),
        dndValue(context, change.key, change.value),
      )
      is SetNewApp -> ChangeLine(inProfile(appLabel(change.packageName)), s(if (change.blocked) R.string.value_blocked else R.string.value_not_blocked))
      is SetQuickBlockEnd -> ChangeLine(s(R.string.quick_block_title), s(R.string.value_ends_at, Format.dateTime(context, change.endsAt)))
      is SetDelay -> ChangeLine(s(R.string.setting_delay), Format.delay(context, change.seconds))
      is SetStrictMode -> ChangeLine(s(R.string.setting_strict), onOff(change.on))
      is FinishOnboarding -> ChangeLine(s(R.string.app_name), s(R.string.value_on))
      is SetPreventBypasses -> ChangeLine(s(R.string.setting_prevent_bypasses), onOff(change.on))
      is SetTheme -> ChangeLine(s(R.string.setting_theme), themeText(context, change.theme))
      is RestoreBackup -> ChangeLine(s(R.string.change_restore), s(R.string.change_restore_value))
      is SetAdvancedMode -> ChangeLine(s(R.string.setting_advanced), onOff(change.on))
      is SetDayStart -> ChangeLine(s(R.string.setting_day_start), Format.minuteOfDay(context, change.minute))
      is SetLessPreciseLocation -> ChangeLine(s(R.string.setting_less_precise), onOff(change.on))
      is SetAnalytics -> ChangeLine(s(R.string.setting_analytics), onOff(change.on))
      is SetVacation -> ChangeLine(
        s(R.string.setting_vacation),
        change.vacation?.let { s(R.string.vacation_range, Format.dateTime(context, it.startsAt), Format.dateTime(context, it.endsAt)) }
          ?: s(R.string.value_off),
      )
      is SetUpdatesWait -> ChangeLine(s(R.string.setting_updates_wait), onOff(change.on))
      is ApproveUpdate -> ChangeLine(s(R.string.update_title), s(R.string.value_update_installs))
      is UpdateHandled -> ChangeLine(s(R.string.update_title), s(R.string.value_off))
      is SetUninstallUnlocked -> ChangeLine(
        s(R.string.setting_uninstall),
        s(if (change.unlocked) R.string.value_uninstall_allowed else R.string.value_uninstall_protected),
      )
    }
  }

  private fun listedText(context: Context, state: AppState, profileId: String, listed: Boolean, apps: Boolean): String {
    val p = state.profile(profileId)
    val mode = if (apps) p?.appMode else p?.siteMode
    val blocked = if (mode == BlockMode.ALL_EXCEPT) !listed else listed
    return context.getString(if (blocked) R.string.value_blocked else R.string.value_not_blocked)
  }

  fun modeText(context: Context, mode: BlockMode, apps: Boolean): String = context.getString(
    when (mode) {
      BlockMode.ONLY_THESE -> if (apps) R.string.mode_apps_only else R.string.mode_sites_only
      BlockMode.ALL_EXCEPT -> if (apps) R.string.mode_apps_except else R.string.mode_sites_except
    },
  )

  /** "Only at Home, Work", "Everywhere but Home" or "Anywhere". */
  fun placesText(context: Context, places: List<Place>, mode: PlaceMode): String =
    if (places.isEmpty()) context.getString(R.string.place_anywhere)
    else context.getString(
      if (mode == PlaceMode.BLOCK_HERE) R.string.place_block_here_short else R.string.place_block_elsewhere_short,
      places.joinToString(", ") { it.label },
    )

  fun themeText(context: Context, t: ThemeMode) = context.getString(
    when (t) {
      ThemeMode.SYSTEM -> R.string.theme_system
      ThemeMode.LIGHT -> R.string.theme_light
      ThemeMode.DARK -> R.string.theme_dark
    },
  )

  fun optionTitle(context: Context, o: ProfileOption) = context.getString(
    when (o) {
      ProfileOption.BLOCK_NEW_APPS -> R.string.option_block_new_apps
      ProfileOption.HIDE_NOTIFICATIONS -> R.string.option_hide_notifications
      ProfileOption.DO_NOT_DISTURB -> R.string.option_dnd
      ProfileOption.PAUSE_PLAYBACK -> R.string.option_pause_playback
      ProfileOption.BLOCK_SHORTS -> R.string.option_block_shorts
      ProfileOption.BLOCK_REELS -> R.string.option_block_reels
    },
  )

  fun dndTitle(context: Context, k: DndKey) = context.getString(
    when (k) {
      DndKey.GRAYSCALE -> R.string.dnd_grayscale
      DndKey.KEEP_SCREEN_DARK -> R.string.dnd_dark_screen
      DndKey.DIM_WALLPAPER -> R.string.dnd_dim_wallpaper
      DndKey.DARK_THEME -> R.string.dnd_dark_theme
      DndKey.HIDE_PEEK -> R.string.dnd_hide_peek
      DndKey.HIDE_STATUS_BAR -> R.string.dnd_hide_status_bar
      DndKey.HIDE_BADGES -> R.string.dnd_hide_badges
      DndKey.HIDE_NOTIFICATION_LIST -> R.string.dnd_hide_list
      DndKey.HIDE_AMBIENT -> R.string.dnd_hide_ambient
      DndKey.HIDE_FULL_SCREEN -> R.string.dnd_hide_full_screen
      DndKey.CONVERSATIONS -> R.string.dnd_section_conversations
      DndKey.CALLS -> R.string.dnd_section_calls
      DndKey.REPEAT_CALLERS -> R.string.dnd_repeat_callers
      DndKey.MESSAGES -> R.string.dnd_section_messages
      DndKey.PRIORITY_APPS -> R.string.dnd_priority_apps
      DndKey.ALARMS -> R.string.dnd_alarms
      DndKey.MEDIA -> R.string.dnd_media
      DndKey.TOUCH_SOUNDS -> R.string.dnd_touch
      DndKey.REMINDERS -> R.string.dnd_reminders
      DndKey.EVENTS -> R.string.dnd_events
    },
  )

  fun dndValue(context: Context, k: DndKey, value: Int): String = when (k) {
    DndKey.CALLS, DndKey.MESSAGES -> sendersText(context, value)
    DndKey.CONVERSATIONS -> conversationsText(context, value)
    else -> context.getString(if (value == 1) R.string.value_on else R.string.value_off)
  }

  fun sendersText(context: Context, v: Int) = context.getString(
    when (v) {
      Senders.ANYONE -> R.string.dnd_senders_anyone
      Senders.CONTACTS -> R.string.dnd_senders_contacts
      Senders.STARRED -> R.string.dnd_senders_starred
      else -> R.string.dnd_senders_nobody
    },
  )

  fun conversationsText(context: Context, v: Int) = context.getString(
    when (v) {
      Conversations.ALL -> R.string.dnd_conversations_all
      Conversations.PRIORITY -> R.string.dnd_conversations_priority
      else -> R.string.dnd_conversations_none
    },
  )

  fun limitTitle(context: Context, l: Limit, appLabel: (String) -> String): String = when (l.kind) {
    LimitKind.MINUTES_ALL_APPS -> context.getString(R.string.limit_all_apps)
    else -> l.packageName?.let(appLabel) ?: ""
  }

  fun limitValue(context: Context, l: Limit): String = when (l.kind) {
    LimitKind.MINUTES_PER_APP, LimitKind.MINUTES_ALL_APPS ->
      context.getString(R.string.limit_minutes_value, Format.duration(context, l.amount * 60_000L))
    LimitKind.OPENS_PER_APP -> context.resources.getQuantityString(R.plurals.limit_opens_value, l.amount, l.amount)
  }
}
