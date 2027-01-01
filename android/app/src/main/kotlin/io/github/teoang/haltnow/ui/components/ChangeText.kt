package io.github.teoang.haltnow.ui.components

import android.content.Context
import androidx.annotation.StringRes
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
import io.github.teoang.haltnow.core.LimitAmount
import io.github.teoang.haltnow.core.LimitOption
import io.github.teoang.haltnow.core.MINUTE_MS
import io.github.teoang.haltnow.core.Openings
import io.github.teoang.haltnow.core.Mascot
import io.github.teoang.haltnow.core.MoveProfile
import io.github.teoang.haltnow.core.Pause
import io.github.teoang.haltnow.core.Place
import io.github.teoang.haltnow.core.PlaceMode
import io.github.teoang.haltnow.core.ProfileOption
import io.github.teoang.haltnow.core.RenamePlace
import io.github.teoang.haltnow.core.RenameProfile
import io.github.teoang.haltnow.core.RestoreBackup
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
import io.github.teoang.haltnow.core.RuleChange
import io.github.teoang.haltnow.core.SetLimit
import io.github.teoang.haltnow.core.SetLimitOption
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
import io.github.teoang.haltnow.core.SetSection
import io.github.teoang.haltnow.core.SetSectionException
import io.github.teoang.haltnow.core.SetSite
import io.github.teoang.haltnow.core.SetSiteMode
import io.github.teoang.haltnow.core.SetStay
import io.github.teoang.haltnow.core.SetSkipDumbphoneCountdown
import io.github.teoang.haltnow.core.SetTheme
import io.github.teoang.haltnow.core.SetScreenTimeExcluded
import io.github.teoang.haltnow.core.SetTimePill
import io.github.teoang.haltnow.core.SetUsedPill
import io.github.teoang.haltnow.core.SetUnblock
import io.github.teoang.haltnow.core.SetUpdatesWait
import io.github.teoang.haltnow.core.SetVacation
import io.github.teoang.haltnow.core.SetWindow
import io.github.teoang.haltnow.core.SetWindows
import io.github.teoang.haltnow.core.ThemeMode
import io.github.teoang.haltnow.core.TimePill
import io.github.teoang.haltnow.core.UnblockTarget
import io.github.teoang.haltnow.core.UpdateHandled
import io.github.teoang.haltnow.core.UsersOwn
import io.github.teoang.haltnow.core.profileId
import io.github.teoang.haltnow.diagnostics.Shown
import io.github.teoang.haltnow.ui.profile.title
import io.github.teoang.haltnow.ui.sections.SectionTexts

/**
 * A waiting change as the user reads it:
 * - [item]: what it touches (title in Waiting changes).
 * - [detail]: optional subtitle (e.g. `"→ 10 s"`, `"→ Allowed"`, `"Until 5:01 PM"`), null when
 *   the countdown pill already says everything (e.g. `"Stops in 28 s"`, `"Turns off in 28 s"`).
 * - [countdownRes]: format string taking the remaining time (`%1$s`).
 */
data class ChangeLine(
  val item: String,
  val detail: String? = null,
  @StringRes val countdownRes: Int = R.string.change_applies_in,
)

object ChangeText {

  // Only to tell whether a place moved.
  @OptIn(UsersOwn::class)
  fun describe(
    context: Context,
    change: Change,
    state: AppState,
    appLabel: (String) -> String,
    appliesAt: Long? = null,
    includeScope: Boolean = true,
  ): ChangeLine {
    fun s(id: Int, vararg args: Any) = context.getString(id, *args)
    val profile = change.profileId?.let { state.profile(it)?.let(Shown::name) } ?: ""
    fun inProfile(item: String) =
      if (!includeScope || profile.isEmpty()) item else s(R.string.change_in_profile, profile, item)
    fun inDumbphone(item: String) =
      if (!includeScope) item else s(R.string.change_in_profile, s(R.string.quick_block_title), item)
    fun ruleName(c: RuleChange) =
      c.packageName?.let(appLabel) ?: c.category?.let { AppCategory.of(it) }?.let { s(it.title()) } ?: c.category.orEmpty()
    fun value(item: String, newValue: String) = ChangeLine(item, s(R.string.change_arrow, newValue))
    fun toggle(item: String, on: Boolean) =
      ChangeLine(item, countdownRes = if (on) R.string.change_turns_on_in else R.string.change_turns_off_in)
    fun window(item: String, pause: Pause?, @StringRes immediateRes: Int): ChangeLine {
      if (pause == null) return toggle(item, false)
      val immediate = appliesAt != null && pause.startsAt <= appliesAt
      return if (immediate) {
        ChangeLine(item, s(R.string.change_until, Format.dateTime(context, pause.endsAt)), immediateRes)
      } else {
        ChangeLine(
          item,
          s(R.string.time_range, Format.dateTime(context, pause.startsAt), Format.dateTime(context, pause.endsAt)),
        )
      }
    }
    return when (change) {
      is CreateProfile -> value(Shown.name(change.profile), s(R.string.value_created))
      is DeleteProfile -> ChangeLine(
        if (includeScope) profile else s(R.string.delete_profile),
        countdownRes = R.string.change_deletes_in,
      )
      is RenameProfile -> value(inProfile(s(R.string.field_name)), Shown.newName(change))
      is SetEnabled -> toggle(profile, change.enabled)
      is SetPause -> window(inProfile(s(R.string.profile_pause)), change.pause, R.string.change_pauses_in)
      is MoveProfile -> value(profile, s(R.string.value_position, change.index + 1))
      is SetOtherApps -> value(inProfile(s(R.string.apps_other)), accessText(context, change.access))
      is SetAppRule -> value(
        inProfile(appLabel(change.packageName)),
        // A rule removed: what the app gets then (its category's, or the one for other apps).
        ruleText(
          context,
          change.rule ?: state.profile(change.profileId)?.let { it.copy(appRules = it.appRules - change.packageName).ruleFor(change.packageName) }
            ?: AppRule.ALLOWED,
        ),
      )
      is SetCategoryRule -> value(
        inProfile(AppCategory.of(change.category)?.let { s(it.title()) } ?: change.category),
        change.rule?.let { c ->
          val rule = ruleText(context, c.rule)
          if (c.except.isEmpty() || change.keepsApps) rule
          else s(R.string.category_all_but, rule, Format.list(context, c.except.map(appLabel).sorted()))
        } ?: ruleText(context, state.profile(change.profileId)?.otherRule ?: AppRule.ALLOWED),
      )
      is SetCategoryApp -> value(
        inProfile(appLabel(change.packageName)),
        // What the app gets then: the rule for other apps, or its category's.
        ruleText(
          context,
          state.profile(change.profileId)?.let { p -> if (change.out) p.otherRule else p.categoryRules[change.category]?.rule } ?: AppRule.ALLOWED,
        ),
      )
      is SetCategoryUse -> value(
        inProfile(appLabel(change.packageName)),
        s(
          if (change.counted) R.string.category_use_in else R.string.category_use_out,
          AppCategory.of(change.category)?.let { s(it.title()) } ?: change.category,
        ),
      )
      is SetLimit -> value(
        inProfile(ruleName(change)),
        change.value?.let {
          val p = state.profile(change.profileId)
          val saved = change.packageName?.let { pkg -> p?.appRules?.get(pkg) } ?: change.category?.let { cat -> p?.categoryRules?.get(cat)?.rule }
          ruleText(context, change.amount.set(AppRule.limited(null, null).copy(fixedStayMinutes = saved?.fixedStayMinutes), it))
        }
          ?: s(
            when (change.amount) {
              LimitAmount.MINUTES -> R.string.limit_no_minutes
              LimitAmount.OPENS -> R.string.limit_no_opens
              LimitAmount.PAUSE -> R.string.limit_no_pause
              LimitAmount.BREAK -> R.string.limit_no_break
            },
          ),
      )
      is SetStay -> value(
        inProfile(ruleName(change)),
        change.fixed?.let { s(R.string.limit_stay_fixed_value, Format.duration(context, it * 60_000L)) }
          ?: s(R.string.limit_stay_value, change.minutes.joinToString(" · ") { Format.duration(context, it * 60_000L) }),
      )
      is SetLimitOption -> toggle(
        inProfile(
          s(
            R.string.limit_option_of,
            ruleName(change),
            s(limitOptionTitle(change.option)),
          ),
        ),
        change.on,
      )
      is SetScreenTime -> value(
        inProfile(s(R.string.screen_time_title)),
        change.minutes?.let { s(R.string.limit_minutes_value, Format.duration(context, it * 60_000L)) } ?: s(R.string.screen_time_none),
      )
      is SetSiteMode -> value(inProfile(s(R.string.field_sites)), modeText(context, change.mode, apps = false))
      is SetSite -> value(inProfile(Shown.site(change.domain)), listedText(context, state, change.profileId, change.listed))
      is SetAlwaysOn -> value(inProfile(s(R.string.field_when)), s(if (change.alwaysOn) R.string.when_always else R.string.when_scheduled))
      is SetDay -> value(
        inProfile(context.resources.getStringArray(R.array.days_long)[change.day - 1]),
        s(if (change.included) R.string.value_included else R.string.value_excluded),
      )
      is SetWindow -> value(
        inProfile(Format.windows(context, listOfNotNull(change.from ?: change.to))),
        when {
          change.from == null -> s(R.string.value_added)
          else -> change.to?.let { Format.windows(context, listOf(it)) } ?: s(R.string.value_removed)
        },
      )
      is SetWindows -> value(inProfile(s(R.string.field_times)), Format.windows(context, change.windows))
      is SetEmoji -> value(profile, state.profile(change.profileId)?.let { Shown.emoji(it, change.emoji) } ?: "")
      is SetReason -> value(inProfile(s(R.string.your_reason)), Shown.newReason(change) ?: s(R.string.none))
      is SetCheckIn -> value(
        inProfile(s(R.string.check_in)),
        change.minutes?.let { s(R.string.check_in_after, Format.duration(context, it * MINUTE_MS)) } ?: s(R.string.value_off),
      )
      is SetOpenInstead -> value(
        inProfile(s(R.string.open_instead)),
        Format.list(context, change.apps.map(appLabel)).ifEmpty { s(R.string.none) },
      )
      is SetPlace -> value(inProfile(Shown.place(change.place)), s(if (change.on) R.string.value_added else R.string.value_removed))
      is SetPlaceMode -> value(
        inProfile(s(R.string.place_when_there)),
        s(if (change.mode == PlaceMode.BLOCK_HERE) R.string.place_mode_block else R.string.place_mode_allow),
      )
      is SetPlaces -> value(inProfile(s(R.string.field_place)), placesText(context, change.places, change.mode))
      is RenamePlace -> value(s(R.string.place_title), Shown.newName(change))
      is EditPlace -> {
        val copies = state.profiles.flatMap { it.places }.filter { it.identity() == change.placeIdentity }
        val moved = copies.any { it.latitude != change.latitude || it.longitude != change.longitude }
        value(
          copies.firstOrNull()?.let(Shown::place) ?: s(R.string.place_title),
          s(if (moved) R.string.place_moved else R.string.place_radius, change.radiusMeters),
        )
      }
      is SetOption -> toggle(inProfile(optionTitle(context, change.option)), change.on)
      is SetSection -> toggle(inProfile(SectionTexts.optionTitle(context, change.section)), change.on)
      is SetCustomSection -> {
        val section = change.section ?: state.profile(change.profileId)?.customSections?.find { it.id == change.sectionId }
        val name = section?.let { s(R.string.custom_section_in, Shown.section(it).ifEmpty { s(R.string.custom_section) }, appLabel(it.packageName)) }
        value(inProfile(name ?: s(R.string.custom_section)), s(if (change.section == null) R.string.value_removed else R.string.value_added))
      }
      is SetSectionException -> toggle(inProfile(SectionTexts.optionTitle(context, change.section, change.exception)), change.on)
      is SetDnd -> toggle(inProfile(s(R.string.change_in_dnd, dndTitle(context, change.key))), change.value == 1)
      is SetQuickBlockEnd ->
        if (appliesAt == null || change.endsAt <= appliesAt) {
          ChangeLine(s(R.string.quick_block_title), countdownRes = R.string.change_stops_in)
        } else {
          value(s(R.string.quick_block_title), s(R.string.value_ends_at, Format.dateTime(context, change.endsAt)))
        }
      is SetDumbphoneApp -> value(
        inDumbphone(appLabel(change.packageName)),
        s(if (change.allowed) R.string.rule_allowed else R.string.rule_blocked),
      )
      is SetDumbphoneAllowedApps -> {
        val allowed = change.allowed
        value(
          inDumbphone(s(R.string.dumbphone_apps_section)),
          when {
            allowed == null -> s(R.string.dumbphone_apps_defaults)
            allowed.isEmpty() -> s(R.string.dumbphone_apps_none)
            else -> Format.list(context, allowed.map(appLabel).sortedBy { it.lowercase() })
          },
        )
      }
      is SetDumbphoneDurations -> value(
        inDumbphone(s(R.string.dumbphone_durations_section)),
        change.durations.joinToString(", ") { Format.duration(context, it * 60_000L) },
      )
      is SetDumbphoneOption -> toggle(inDumbphone(optionTitle(context, change.option)), change.on)
      is SetDumbphoneDnd -> toggle(inDumbphone(s(R.string.change_in_dnd, dndTitle(context, change.key))), change.value == 1)
      is SetDelay -> value(s(R.string.setting_delay), Format.delay(context, change.seconds))
      is FinishOnboarding -> toggle(s(R.string.app_name), true)
      is SetPreventBypasses -> toggle(s(R.string.setting_prevent_bypasses), change.on)
      is SetMascot -> value(s(R.string.setting_mascot), mascotText(context, change.mascot))
      is SetTheme -> value(s(R.string.setting_theme), themeText(context, change.theme))
      is RestoreBackup -> ChangeLine(s(R.string.change_restore), countdownRes = R.string.change_restores_in)
      is SetDayStart -> value(s(R.string.setting_day_start), Format.minuteOfDay(context, change.minute))
      is SetTimePill -> toggle(
        if (includeScope) s(R.string.change_in_time_pill, timePillTitle(context, change.kind)) else timePillTitle(context, change.kind),
        change.on,
      )
      is SetUsedPill -> toggle(s(R.string.setting_used_pill), change.on)
      is SetScreenTimeExcluded -> if (includeScope) {
        ChangeLine(
          s(
            if (change.excluded) R.string.change_exclude_screen_time else R.string.change_include_screen_time,
            appLabel(change.packageName),
          ),
        )
      } else {
        value(
          appLabel(change.packageName),
          s(if (change.excluded) R.string.value_added else R.string.value_removed),
        )
      }
      is SetLessPreciseLocation -> toggle(s(R.string.setting_less_precise), change.on)
      is SetAnalytics -> toggle(s(R.string.setting_analytics), change.on)
      is SetVacation -> window(s(R.string.setting_vacation), change.vacation, R.string.change_pauses_in)
      is SetUnblock -> window(unblockName(context, change.target, appLabel), change.pause, R.string.unblocks_in)
      is SetUpdatesWait -> toggle(s(R.string.setting_updates_wait), change.on)
      is SetSkipDumbphoneCountdown -> toggle(s(R.string.setting_skip_dumbphone_countdown), change.skip)
      is SetEmergencyModeEnabled -> toggle(s(R.string.setting_emergency_mode), change.enabled)
      is SetEmergencyDuration -> value(s(R.string.setting_emergency_duration), s(R.string.emergency_duration_value, change.seconds))
      is SetEmergencyCooldown -> value(s(R.string.setting_emergency_cooldown), s(R.string.emergency_cooldown_value, change.hours))
      is SetClearFromRecents -> toggle(s(R.string.setting_clear_from_recents), change.on)
      is ActivateEmergencyMode -> toggle(s(R.string.setting_emergency_mode), true)
      is ApproveUpdate -> ChangeLine(s(R.string.update_title), countdownRes = R.string.change_installs_in)
      is UpdateHandled -> toggle(s(R.string.update_title), false)
    }
  }

  /** The name of an [UnblockTarget]: "YouTube", "reddit.com", "YouTube Shorts". */
  fun unblockName(context: Context, target: String, appLabel: (String) -> String): String =
    UnblockTarget.appOf(target)?.let(appLabel) ?: Shown.unblockedSite(target)
      ?: UnblockTarget.sectionOf(target)?.let { SectionTexts.label(context, it) } ?: target

  fun accessText(context: Context, a: AppAccess): String =
    context.getString(if (a == AppAccess.BLOCKED) R.string.rule_blocked else R.string.rule_allowed)

  /** "Blocked", "Allowed", or a limited app's limits: "30 m a day · 5 opens a day". */
  fun ruleText(context: Context, r: AppRule): String = when (r.access) {
    AppRule.Access.BLOCKED -> context.getString(R.string.rule_blocked)
    AppRule.Access.ALLOWED -> context.getString(R.string.rule_allowed)
    AppRule.Access.LIMITED -> listOfNotNull(
      r.minutes?.let { context.getString(R.string.limit_minutes_value, Format.duration(context, it * 60_000L)) },
      r.opens?.let { context.resources.getQuantityString(R.plurals.limit_opens_value, it, it) },
      openingText(context, r),
    ).joinToString(" · ").ifEmpty { context.getString(R.string.rule_limited) }
  }

  @StringRes
  fun limitOptionTitle(option: LimitOption): Int = when (option) {
    LimitOption.LONGER_PAUSE -> R.string.limit_pause_longer
    LimitOption.GRAYSCALE -> R.string.dnd_grayscale
    LimitOption.COUNT_PLAYBACK -> R.string.limit_playback
  }

  /** What a limited app has besides its daily limits, or null if nothing. */
  private fun openingText(context: Context, r: AppRule): String? = listOfNotNull(
    r.pauseSeconds?.let { context.getString(if (r.longerPause) R.string.limit_pause_value_longer else R.string.limit_pause_value, it) },
    r.breakMinutes?.let {
      val block = Format.duration(context, it * 60_000L)
      val stay = r.fixedStayMinutes?.let { m -> Format.duration(context, m * 60_000L) }
      when {
        it >= Openings.UNTIL_TOMORROW && stay != null -> context.getString(R.string.limit_fixed_value_tomorrow, stay)
        it >= Openings.UNTIL_TOMORROW -> context.getString(R.string.limit_ask_value_tomorrow)
        stay != null -> context.getString(R.string.limit_fixed_value, stay, block)
        else -> context.getString(R.string.limit_ask_value, block)
      }
    },
    context.getString(R.string.dnd_grayscale).takeIf { r.grayscale },
    context.getString(R.string.limit_playback_value).takeIf { LimitOption.COUNT_PLAYBACK.isOn(r) },
  ).joinToString(" · ").ifEmpty { null }

  private fun listedText(context: Context, state: AppState, profileId: String, listed: Boolean): String {
    // While the list waits to be turned around, it's the list that waits.
    val waiting = state.pendingFor(profileId).firstNotNullOfOrNull { it.change as? SetSiteMode }
    val mode = waiting?.mode ?: state.profile(profileId)?.siteMode
    val blocked = if (mode == BlockMode.ALL_EXCEPT) !listed else listed
    return context.getString(if (blocked) R.string.rule_blocked else R.string.rule_allowed)
  }

  fun modeText(context: Context, mode: BlockMode, apps: Boolean): String = context.getString(
    when (mode) {
      BlockMode.ONLY_THESE -> if (apps) R.string.mode_apps_only else R.string.mode_sites_only
      BlockMode.ALL_EXCEPT -> if (apps) R.string.mode_apps_except else R.string.mode_sites_except
    },
  )

  /** "Only at Home and Work", "Everywhere but Home" or "Anywhere". */
  fun placesText(context: Context, places: List<Place>, mode: PlaceMode): String =
    if (places.isEmpty()) context.getString(R.string.place_anywhere)
    else context.getString(
      if (mode == PlaceMode.BLOCK_HERE) R.string.place_block_here_short else R.string.place_block_elsewhere_short,
      Format.list(context, places.map(Shown::place)),
    )

  fun mascotText(context: Context, mascot: Mascot): String = context.getString(
    when (mascot) {
      Mascot.HAL -> R.string.mascot_hal
      Mascot.PIP -> R.string.mascot_pip
      Mascot.VOLT -> R.string.mascot_volt
      Mascot.NOVA -> R.string.mascot_nova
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
    },
  )

  fun dndTitle(context: Context, k: DndKey) = context.getString(
    when (k) {
      DndKey.ALLOW_ALL_NOTIFICATIONS -> R.string.dnd_allow_all_notifications
      DndKey.GRAYSCALE -> R.string.dnd_grayscale
      DndKey.KEEP_SCREEN_DARK -> R.string.dnd_dark_screen
      DndKey.DIM_WALLPAPER -> R.string.dnd_dim_wallpaper
      DndKey.DARK_THEME -> R.string.dnd_dark_theme
      DndKey.GRAYSCALE_EXCEPT_CALLS -> R.string.dnd_grayscale_except_calls
    },
  )

  fun timePillTitle(context: Context, kind: TimePill): String = context.getString(
    when (kind) {
      TimePill.CHOSEN_STAYS -> R.string.time_pill_chosen_stays
      TimePill.DAILY_LIMITS -> R.string.time_pill_daily_limits
      TimePill.SCREEN_TIME -> R.string.time_pill_screen_time
    },
  )

  fun persistentPillText(context: Context, persistent: Set<TimePill>): String {
    if (persistent.isEmpty()) return context.getString(R.string.time_pill_last_minute)
    val names = TimePill.entries.filter { it in persistent }.map {
      context.getString(
        when (it) {
          TimePill.CHOSEN_STAYS -> R.string.time_pill_chosen_stays_short
          TimePill.DAILY_LIMITS -> R.string.time_pill_daily_limits_short
          TimePill.SCREEN_TIME -> R.string.time_pill_screen_time_short
        },
      )
    }
    return context.getString(R.string.time_pill_always_for, Format.list(context, names))
  }
}
