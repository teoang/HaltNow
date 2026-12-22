package io.github.teoang.haltnow.ui.components

import android.content.Context
import io.github.teoang.haltnow.R
import io.github.teoang.haltnow.core.ActivateEmergencyMode
import io.github.teoang.haltnow.core.AppAccess
import io.github.teoang.haltnow.core.AppCategory
import io.github.teoang.haltnow.core.AppRule
import io.github.teoang.haltnow.core.AppState
import io.github.teoang.haltnow.core.ApproveUpdate
import io.github.teoang.haltnow.core.BlockMode
import io.github.teoang.haltnow.core.Change
import io.github.teoang.haltnow.core.CreateProfile
import io.github.teoang.haltnow.core.DeleteProfile
import io.github.teoang.haltnow.core.DndKey
import io.github.teoang.haltnow.core.EditPlace
import io.github.teoang.haltnow.core.FinishOnboarding
import io.github.teoang.haltnow.core.Mascot
import io.github.teoang.haltnow.core.MoveProfile
import io.github.teoang.haltnow.core.Place
import io.github.teoang.haltnow.core.PlaceMode
import io.github.teoang.haltnow.core.ProfileOption
import io.github.teoang.haltnow.core.RenamePlace
import io.github.teoang.haltnow.core.RenameProfile
import io.github.teoang.haltnow.core.RestoreBackup
import io.github.teoang.haltnow.core.SetAlwaysOn
import io.github.teoang.haltnow.core.SetAnalytics
import io.github.teoang.haltnow.core.SetAppRule
import io.github.teoang.haltnow.core.SetCategoryRule
import io.github.teoang.haltnow.core.SetDay
import io.github.teoang.haltnow.core.SetDayStart
import io.github.teoang.haltnow.core.SetDelay
import io.github.teoang.haltnow.core.SetDnd
import io.github.teoang.haltnow.core.SetEmergencyCooldown
import io.github.teoang.haltnow.core.SetEmergencyDuration
import io.github.teoang.haltnow.core.SetEmergencyModeEnabled
import io.github.teoang.haltnow.core.SetEmoji
import io.github.teoang.haltnow.core.SetEnabled
import io.github.teoang.haltnow.core.SetLessPreciseLocation
import io.github.teoang.haltnow.core.SetMascot
import io.github.teoang.haltnow.core.SetOption
import io.github.teoang.haltnow.core.SetOtherApps
import io.github.teoang.haltnow.core.SetPause
import io.github.teoang.haltnow.core.SetPlaces
import io.github.teoang.haltnow.core.SetPreventBypasses
import io.github.teoang.haltnow.core.SetQuickBlockEnd
import io.github.teoang.haltnow.core.SetScreenTime
import io.github.teoang.haltnow.core.SetSite
import io.github.teoang.haltnow.core.SetSiteMode
import io.github.teoang.haltnow.core.SetSkipDumbphoneCountdown
import io.github.teoang.haltnow.core.SetTheme
import io.github.teoang.haltnow.core.SetUpdatesWait
import io.github.teoang.haltnow.core.SetVacation
import io.github.teoang.haltnow.core.SetWindows
import io.github.teoang.haltnow.core.ThemeMode
import io.github.teoang.haltnow.core.UpdateHandled
import io.github.teoang.haltnow.ui.profile.title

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
      is SetPause -> ChangeLine(
        inProfile(s(R.string.profile_pause)),
        change.pause?.let { s(R.string.vacation_range, Format.dateTime(context, it.startsAt), Format.dateTime(context, it.endsAt)) }
          ?: s(R.string.value_off),
      )
      is MoveProfile -> ChangeLine(profile, s(R.string.value_position, change.index + 1))
      is SetOtherApps -> ChangeLine(inProfile(s(R.string.apps_other)), accessText(context, change.access))
      is SetAppRule -> ChangeLine(
        inProfile(appLabel(change.packageName)),
        // A rule removed: what the app gets then (its category's, or the one for other apps).
        ruleText(
          context,
          change.rule ?: state.profile(change.profileId)?.let { it.copy(appRules = it.appRules - change.packageName).ruleFor(change.packageName) }
            ?: AppRule.ALLOWED,
        ),
      )
      is SetCategoryRule -> ChangeLine(
        inProfile(AppCategory.of(change.category)?.let { s(it.title()) } ?: change.category),
        change.rule?.let { c ->
          val rule = ruleText(context, c.rule)
          if (c.except.isEmpty()) rule
          else s(R.string.category_all_but, rule, c.except.map(appLabel).sorted().joinToString(s(R.string.apps_list_separator)))
        } ?: ruleText(context, state.profile(change.profileId)?.otherRule ?: AppRule.ALLOWED),
      )
      is SetScreenTime -> ChangeLine(
        inProfile(s(R.string.screen_time_title)),
        change.minutes?.let { s(R.string.limit_minutes_value, Format.duration(context, it * 60_000L)) } ?: s(R.string.screen_time_none),
      )
      is SetSiteMode -> ChangeLine(inProfile(s(R.string.field_sites)), modeText(context, change.mode, apps = false))
      is SetSite -> ChangeLine(inProfile(change.domain), listedText(context, state, change.profileId, change.listed))
      is SetAlwaysOn -> ChangeLine(inProfile(s(R.string.field_when)), s(if (change.alwaysOn) R.string.when_always else R.string.when_scheduled))
      is SetDay -> ChangeLine(
        inProfile(context.resources.getStringArray(R.array.days_long)[change.day - 1]),
        s(if (change.included) R.string.value_included else R.string.value_excluded),
      )
      is SetWindows -> ChangeLine(inProfile(s(R.string.field_times)), Format.windows(context, change.windows))
      is SetEmoji -> ChangeLine(profile, change.emoji ?: "")
      is SetPlaces -> ChangeLine(inProfile(s(R.string.field_place)), placesText(context, change.places, change.mode))
      is RenamePlace -> ChangeLine(s(R.string.place_title), change.label)
      is EditPlace -> {
        val copies = state.profiles.flatMap { it.places }.filter { it.identity() == change.placeIdentity }
        val moved = copies.any { it.latitude != change.latitude || it.longitude != change.longitude }
        ChangeLine(
          copies.firstOrNull()?.label ?: s(R.string.place_title),
          s(if (moved) R.string.place_moved else R.string.place_radius, change.radiusMeters),
        )
      }
      is SetOption -> ChangeLine(inProfile(optionTitle(context, change.option)), onOff(change.on))
      is SetDnd -> ChangeLine(
        inProfile(s(R.string.change_in_dnd, dndTitle(context, change.key))),
        onOff(change.value == 1),
      )
      is SetQuickBlockEnd -> ChangeLine(s(R.string.quick_block_title), s(R.string.value_ends_at, Format.dateTime(context, change.endsAt)))
      is SetDelay -> ChangeLine(s(R.string.setting_delay), Format.delay(context, change.seconds))
      is FinishOnboarding -> ChangeLine(s(R.string.app_name), s(R.string.value_on))
      is SetPreventBypasses -> ChangeLine(s(R.string.setting_prevent_bypasses), onOff(change.on))
      is SetMascot -> ChangeLine(s(R.string.setting_mascot), mascotText(context, change.mascot))
      is SetTheme -> ChangeLine(s(R.string.setting_theme), themeText(context, change.theme))
      is RestoreBackup -> ChangeLine(s(R.string.change_restore), s(R.string.change_restore_value))
      is SetDayStart -> ChangeLine(s(R.string.setting_day_start), Format.minuteOfDay(context, change.minute))
      is SetLessPreciseLocation -> ChangeLine(s(R.string.setting_less_precise), onOff(change.on))
      is SetAnalytics -> ChangeLine(s(R.string.setting_analytics), onOff(change.on))
      is SetVacation -> ChangeLine(
        s(R.string.setting_vacation),
        change.vacation?.let { s(R.string.vacation_range, Format.dateTime(context, it.startsAt), Format.dateTime(context, it.endsAt)) }
          ?: s(R.string.value_off),
      )
      is SetUpdatesWait -> ChangeLine(s(R.string.setting_updates_wait), onOff(change.on))
      is SetSkipDumbphoneCountdown -> ChangeLine(s(R.string.setting_skip_dumbphone_countdown), onOff(change.skip))
      is SetEmergencyModeEnabled -> ChangeLine(s(R.string.setting_emergency_mode), onOff(change.enabled))
      is SetEmergencyDuration -> ChangeLine(s(R.string.setting_emergency_duration), s(R.string.emergency_duration_value, change.seconds))
      is SetEmergencyCooldown -> ChangeLine(s(R.string.setting_emergency_cooldown), s(R.string.emergency_cooldown_value, change.hours))
      is ActivateEmergencyMode -> ChangeLine(s(R.string.setting_emergency_mode), s(R.string.value_on))
      is ApproveUpdate -> ChangeLine(s(R.string.update_title), s(R.string.value_update_installs))
      is UpdateHandled -> ChangeLine(s(R.string.update_title), s(R.string.value_off))
    }
  }

  fun accessText(context: Context, a: AppAccess): String =
    context.getString(if (a == AppAccess.BLOCKED) R.string.rule_blocked else R.string.rule_allowed)

  /** "Blocked", "Allowed", or a limited app's limits: "30 min a day · 5 opens a day". */
  fun ruleText(context: Context, r: AppRule): String = when (r.access) {
    AppRule.Access.BLOCKED -> context.getString(R.string.rule_blocked)
    AppRule.Access.ALLOWED -> context.getString(R.string.rule_allowed)
    AppRule.Access.LIMITED -> listOfNotNull(
      r.minutes?.let { context.getString(R.string.limit_minutes_value, Format.duration(context, it * 60_000L)) },
      r.opens?.let { context.resources.getQuantityString(R.plurals.limit_opens_value, it, it) },
    ).joinToString(" · ").ifEmpty { context.getString(R.string.rule_limited) }
  }

  private fun listedText(context: Context, state: AppState, profileId: String, listed: Boolean): String {
    val p = state.profile(profileId)
    val mode = p?.siteMode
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

  fun mascotText(context: Context, mascot: Mascot): String = context.getString(
    when (mascot) {
      Mascot.BLOB -> R.string.mascot_blob
      Mascot.FUZZY -> R.string.mascot_fuzzy
      Mascot.HAL -> R.string.mascot_hal
      Mascot.MOCHI -> R.string.mascot_mochi
    },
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
      ProfileOption.BLOCK_YOUTUBE_SUBSCRIPTIONS -> R.string.option_block_youtube_subscriptions
      ProfileOption.BLOCK_REELS -> R.string.option_block_reels
      ProfileOption.BLOCK_WHATSAPP_UPDATES -> R.string.option_block_whatsapp_updates
      ProfileOption.BLOCK_WHATSAPP_COMMUNITIES -> R.string.option_block_whatsapp_communities
    },
  )

  fun dndTitle(context: Context, k: DndKey) = context.getString(
    when (k) {
      DndKey.ALLOW_ALL_NOTIFICATIONS -> R.string.dnd_allow_all_notifications
      DndKey.GRAYSCALE -> R.string.dnd_grayscale
      DndKey.KEEP_SCREEN_DARK -> R.string.dnd_dark_screen
      DndKey.DIM_WALLPAPER -> R.string.dnd_dim_wallpaper
      DndKey.DARK_THEME -> R.string.dnd_dark_theme
    },
  )
}
