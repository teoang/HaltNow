package io.github.teoang.haltnow.core

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * A single, granular edit. Each change targets one [field]; a newer change on the same field
 * replaces the change still waiting on it (SPEC §3.6).
 */
@Serializable
sealed interface Change {
  /** Granular field key, e.g. `p/<id>/app/<package>`. */
  val field: String

  /** The profile this change belongs to, if any. */
  val profileId: String? get() = null

  /** Whether applying this change to [state] would weaken protection. */
  fun loosens(state: AppState, now: Long): Boolean

  fun apply(state: AppState): AppState

  /**
   * Waits for the Time Delay even in setup mode (Strict Mode off). Strict Mode only governs the
   * rules: switching off what keeps HaltNow from being switched off must always wait.
   */
  val delayedInSetupMode: Boolean get() = false
}

private inline fun AppState.updateProfile(id: String, f: (Profile) -> Profile): AppState =
  copy(profiles = profiles.map { if (it.id == id) f(it) else it })

private inline fun AppState.updateSettings(f: (Settings) -> Settings): AppState =
  copy(settings = f(settings))

/** Length of a schedule window in minutes, 1..1440 (start == end means a full day). */
fun windowLength(startMinute: Int, endMinute: Int): Int {
  val len = Math.floorMod(endMinute - startMinute, MINUTES_PER_DAY)
  return if (len == 0) MINUTES_PER_DAY else len
}

/** Whether going from [old] to [new] blocks fewer apps (or sites) for a list in [mode]. */
private fun listEntryLoosens(mode: BlockMode, wasListed: Boolean, listed: Boolean): Boolean {
  if (wasListed == listed) return false
  return when (mode) {
    BlockMode.ONLY_THESE -> !listed // unblocking an entry
    BlockMode.ALL_EXCEPT -> listed // allowing an entry
  }
}

// ---- Profiles -------------------------------------------------------------------------------

@Serializable
@SerialName("create_profile")
data class CreateProfile(val profile: Profile) : Change {
  override val field get() = "p/${profile.id}"
  override val profileId get() = profile.id
  override fun loosens(state: AppState, now: Long) = false

  /** New profiles always start off (SPEC §6) and require a non-blank name. */
  override fun apply(state: AppState): AppState {
    val clean = profile.name.trim()
    if (clean.isEmpty() || state.profile(profile.id) != null) return state
    return state.copy(profiles = state.profiles + profile.copy(name = clean, enabled = false))
  }
}

@Serializable
@SerialName("delete_profile")
data class DeleteProfile(override val profileId: String) : Change {
  override val field get() = "p/$profileId/delete"
  override fun loosens(state: AppState, now: Long) = state.profile(profileId)?.enabled == true
  override fun apply(state: AppState) = state.copy(
    profiles = state.profiles.filterNot { it.id == profileId },
    pending = state.pending.filterNot { it.change.profileId == profileId && it.change !is DeleteProfile },
  )
}

@Serializable
@SerialName("rename")
data class RenameProfile(override val profileId: String, val name: String) : Change {
  override val field get() = "p/$profileId/name"
  override fun loosens(state: AppState, now: Long) = false
  override fun apply(state: AppState): AppState {
    val clean = name.trim()
    if (clean.isEmpty()) return state
    return state.updateProfile(profileId) { it.copy(name = clean) }
  }
}

/** Moves a profile to [index] in the list (#61). Order never weakens protection: immediate. */
@Serializable
@SerialName("move_profile")
data class MoveProfile(override val profileId: String, val index: Int) : Change {
  override val field get() = "p/$profileId/order"
  override fun loosens(state: AppState, now: Long) = false
  override fun apply(state: AppState): AppState {
    val p = state.profile(profileId) ?: return state
    val rest = state.profiles.filterNot { it.id == profileId }
    val at = index.coerceIn(0, rest.size)
    return state.copy(profiles = rest.subList(0, at) + p + rest.subList(at, rest.size))
  }
}

@Serializable
@SerialName("enabled")
data class SetEnabled(override val profileId: String, val enabled: Boolean) : Change {
  override val field get() = "p/$profileId/enabled"
  override fun loosens(state: AppState, now: Long) =
    !enabled && state.profile(profileId)?.enabled == true
  override fun apply(state: AppState) = state.updateProfile(profileId) { it.copy(enabled = enabled) }
}

@Serializable
@SerialName("app_mode")
data class SetAppMode(override val profileId: String, val mode: BlockMode) : Change {
  override val field get() = "p/$profileId/app_mode"

  /** Switching mode flips the meaning of the whole list, so it always counts as loosening. */
  override fun loosens(state: AppState, now: Long) =
    state.profile(profileId)?.let { it.appMode != mode } ?: false
  override fun apply(state: AppState) = state.updateProfile(profileId) { it.copy(appMode = mode) }
}

@Serializable
@SerialName("app")
data class SetApp(override val profileId: String, val packageName: String, val listed: Boolean) : Change {
  override val field get() = "p/$profileId/app/$packageName"
  override fun loosens(state: AppState, now: Long): Boolean {
    val p = state.profile(profileId) ?: return false
    return listEntryLoosens(p.appMode, packageName in p.apps, listed)
  }
  override fun apply(state: AppState) = state.updateProfile(profileId) {
    it.copy(apps = if (listed) it.apps + packageName else it.apps - packageName)
  }
}

@Serializable
@SerialName("site_mode")
data class SetSiteMode(override val profileId: String, val mode: BlockMode) : Change {
  override val field get() = "p/$profileId/site_mode"
  override fun loosens(state: AppState, now: Long) =
    state.profile(profileId)?.let { it.siteMode != mode } ?: false
  override fun apply(state: AppState) = state.updateProfile(profileId) { it.copy(siteMode = mode) }
}

@Serializable
@SerialName("site")
data class SetSite(override val profileId: String, val domain: String, val listed: Boolean) : Change {
  override val field get() = "p/$profileId/site/$domain"
  override fun loosens(state: AppState, now: Long): Boolean {
    val p = state.profile(profileId) ?: return false
    return listEntryLoosens(p.siteMode, domain in p.sites, listed)
  }
  override fun apply(state: AppState) = state.updateProfile(profileId) {
    it.copy(sites = if (listed) it.sites + domain else it.sites - domain)
  }
}

/** Adds, changes ([limit] with an existing id) or removes ([limit] = null) a daily limit. */
@Serializable
@SerialName("limit")
data class SetLimit(override val profileId: String, val limitId: String, val limit: Limit?) : Change {
  override val field get() = "p/$profileId/limit/$limitId"
  override fun loosens(state: AppState, now: Long): Boolean {
    val p = state.profile(profileId) ?: return false
    val old = p.limits.firstOrNull { it.id == limitId } ?: return false // adding is tightening
    val new = limit ?: return true // removing loosens
    return new.kind != old.kind || new.packageName != old.packageName || new.amount > old.amount
  }
  override fun apply(state: AppState) = state.updateProfile(profileId) { p ->
    val others = p.limits.filterNot { it.id == limitId }
    p.copy(limits = if (limit == null) others else others + limit.copy(id = limitId))
  }
}

@Serializable
@SerialName("always_on")
data class SetAlwaysOn(override val profileId: String, val alwaysOn: Boolean) : Change {
  override val field get() = "p/$profileId/always"
  override fun loosens(state: AppState, now: Long) =
    !alwaysOn && state.profile(profileId)?.alwaysOn == true
  override fun apply(state: AppState) = state.updateProfile(profileId) { it.copy(alwaysOn = alwaysOn) }
}

@Serializable
@SerialName("day")
data class SetDay(override val profileId: String, val day: Int, val included: Boolean) : Change {
  override val field get() = "p/$profileId/day/$day"
  override fun loosens(state: AppState, now: Long): Boolean {
    val p = state.profile(profileId) ?: return false
    return !p.alwaysOn && !included && day in p.days
  }
  override fun apply(state: AppState) = state.updateProfile(profileId) {
    it.copy(days = if (included) it.days + day else it.days - day)
  }
}

@Serializable
@SerialName("start")
data class SetStart(override val profileId: String, val minute: Int) : Change {
  override val field get() = "p/$profileId/start"
  override fun loosens(state: AppState, now: Long): Boolean {
    val p = state.profile(profileId) ?: return false
    return !p.alwaysOn && windowLength(minute, p.endMinute) < windowLength(p.startMinute, p.endMinute)
  }
  override fun apply(state: AppState) = state.updateProfile(profileId) { it.copy(startMinute = minute) }
}

@Serializable
@SerialName("end")
data class SetEnd(override val profileId: String, val minute: Int) : Change {
  override val field get() = "p/$profileId/end"
  override fun loosens(state: AppState, now: Long): Boolean {
    val p = state.profile(profileId) ?: return false
    return !p.alwaysOn && windowLength(p.startMinute, minute) < windowLength(p.startMinute, p.endMinute)
  }
  override fun apply(state: AppState) = state.updateProfile(profileId) { it.copy(endMinute = minute) }
}

/**
 * Sets a profile's places and how they restrict it (#24). No places blocks everywhere
 * (tightens). Otherwise it loosens when the area where the profile blocks gets smaller:
 * with [PlaceMode.BLOCK_HERE] a place removed or shrunk, with
 * [PlaceMode.BLOCK_EVERYWHERE_BUT_HERE] a place added or grown. Changing the mode loosens.
 * Only centers and radii count, not names.
 */
@Serializable
@SerialName("places")
data class SetPlaces(
  override val profileId: String,
  val places: List<Place>,
  val mode: PlaceMode = PlaceMode.BLOCK_HERE,
) : Change {
  override val field get() = "p/$profileId/place"
  override fun loosens(state: AppState, now: Long): Boolean {
    val p = state.profile(profileId) ?: return false
    if (places.isEmpty()) return false
    if (p.places.isEmpty()) return true // restricting to places blocks less
    if (p.placeMode != mode) return true
    fun covered(place: Place, by: List<Place>) = by.any { it.sameCenter(place) && it.radiusMeters >= place.radiusMeters }
    return when (mode) {
      PlaceMode.BLOCK_HERE -> p.places.any { !covered(it, places) }
      PlaceMode.BLOCK_EVERYWHERE_BUT_HERE -> places.any { !covered(it, p.places) }
    }
  }
  override fun apply(state: AppState) = state.updateProfile(profileId) { it.copy(places = places, placeMode = mode) }
}

/**
 * Renames a shared place across every profile (and pending place edit) that references it (#79).
 * Renaming never weakens protection, so it is always immediate. Duplicate names across distinct
 * places are rejected.
 */
@Serializable
@SerialName("rename_place")
data class RenamePlace(val placeIdentity: String, val label: String) : Change {
  override val field get() = "place/$placeIdentity/name"
  override fun loosens(state: AppState, now: Long) = false
  override fun apply(state: AppState): AppState {
    val trimmed = label.trim()
    if (trimmed.isEmpty() || state.isPlaceNameTaken(trimmed, excludeIdentity = placeIdentity)) return state
    fun List<Place>.renamed() = map { if (it.identity() == placeIdentity) it.copy(label = trimmed) else it }
    return state.copy(
      profiles = state.profiles.map { p ->
        if (p.places.any { it.identity() == placeIdentity }) p.copy(places = p.places.renamed()) else p
      },
      pending = state.pending.map { pc ->
        val ch = pc.change
        if (ch is SetPlaces && ch.places.any { it.identity() == placeIdentity }) {
          pc.copy(change = ch.copy(places = ch.places.renamed()))
        } else pc
      },
    )
  }
}

/** The options a profile can turn on, each in a [group] shown under its own heading. */
@Serializable
enum class ProfileOption(val group: Group) {
  BLOCK_NEW_APPS(Group.GENERAL),
  PAUSE_PLAYBACK(Group.GENERAL),
  HIDE_NOTIFICATIONS(Group.GENERAL),
  DO_NOT_DISTURB(Group.GENERAL),
  BLOCK_SHORTS(Group.YOUTUBE),
  BLOCK_REELS(Group.INSTAGRAM),
  ;

  enum class Group { GENERAL, YOUTUBE, INSTAGRAM }
}

@Serializable
@SerialName("option")
data class SetOption(override val profileId: String, val option: ProfileOption, val on: Boolean) : Change {
  override val field get() = "p/$profileId/option/${option.name}"
  override fun loosens(state: AppState, now: Long): Boolean {
    val o = state.profile(profileId)?.options ?: return false
    return !on && o.get(option)
  }
  override fun apply(state: AppState) = state.updateProfile(profileId) { p ->
    p.copy(options = p.options.with(option, on))
  }
}

/** One setting of a profile's Do Not Disturb mode (#64). Loosens when it lets more through. */
@Serializable
@SerialName("dnd")
data class SetDnd(override val profileId: String, val key: DndKey, val value: Int) : Change {
  override val field get() = "p/$profileId/dnd/${key.name}"
  override fun loosens(state: AppState, now: Long): Boolean {
    val o = state.profile(profileId)?.options ?: return false
    return key.strictness(value) < key.strictness(o.dnd(key))
  }
  // Ignored once Do Not Disturb is off: its settings went with it.
  override fun apply(state: AppState) = state.updateProfile(profileId) { p ->
    if (p.options.doNotDisturb) p.copy(options = p.options.withDnd(key, value)) else p
  }
}

/** A newly installed app caught by "Block new apps" ([blocked] = true), or unblocked. */
@Serializable
@SerialName("new_app")
data class SetNewApp(override val profileId: String, val packageName: String, val blocked: Boolean) : Change {
  override val field get() = "p/$profileId/new_app/$packageName"
  override fun loosens(state: AppState, now: Long) =
    !blocked && state.profile(profileId)?.newApps?.contains(packageName) == true
  override fun apply(state: AppState) = state.updateProfile(profileId) {
    it.copy(newApps = if (blocked) it.newApps + packageName else it.newApps - packageName)
  }
}

// ---- Quick block ----------------------------------------------------------------------------

/**
 * Starts, extends or shortens Dumbphone mode. Stopping early is a change to an end
 * time in the past. [allowed] = null keeps the current allowlist.
 */
@Serializable
@SerialName("quick_end")
data class SetQuickBlockEnd(val endsAt: Long, val allowed: Set<String>? = null) : Change {
  override val field get() = "quick/end"
  override fun loosens(state: AppState, now: Long): Boolean {
    val current = state.activeQuickBlock(now) ?: return false
    return endsAt < current.endsAt
  }
  override fun apply(state: AppState) = state.copy(
    quickBlock = QuickBlock(endsAt, allowed ?: state.quickBlock?.allowed ?: emptySet()),
  )
}

// ---- Settings -------------------------------------------------------------------------------

@Serializable
@SerialName("delay")
data class SetDelay(val seconds: Long) : Change {
  override val field get() = "settings/delay"
  private val capped get() = seconds.coerceIn(0, TimeDelay.MAX_SECONDS)
  override fun loosens(state: AppState, now: Long) = capped < state.settings.delaySeconds
  override fun apply(state: AppState) = state.updateSettings { it.copy(delaySeconds = capped) }
}

/** Strict Mode: while on, weakening a rule waits for the Time Delay. Turning it off waits too. */
@Serializable
@SerialName("strict")
data class SetStrictMode(val on: Boolean) : Change {
  override val field get() = "settings/strict"
  override fun loosens(state: AppState, now: Long) = !on && state.settings.strictMode
  override fun apply(state: AppState) = state.updateSettings { it.copy(strictMode = on) }
}

@Serializable
@SerialName("onboarding_done")
data object FinishOnboarding : Change {
  override val field get() = "settings/onboarding"
  override fun loosens(state: AppState, now: Long) = false
  override fun apply(state: AppState) = state.updateSettings { it.copy(onboardingDone = true) }
}

@Serializable
@SerialName("prevent_bypasses")
data class SetPreventBypasses(val on: Boolean) : Change {
  override val field get() = "settings/prevent_bypasses"
  override fun loosens(state: AppState, now: Long) = !on && state.settings.preventBypasses
  override val delayedInSetupMode get() = true
  override fun apply(state: AppState) = state.updateSettings {
    it.copy(preventBypasses = on, uninstallUnlocked = if (on) false else it.uninstallUnlocked)
  }
}

@Serializable
@SerialName("theme")
data class SetTheme(val theme: ThemeMode) : Change {
  override val field get() = "settings/theme"
  override fun loosens(state: AppState, now: Long) = false
  override fun apply(state: AppState) = state.updateSettings { it.copy(theme = theme) }
}

/**
 * Shows or hides the advanced settings. It can't be turned off while an advanced setting
 * differs from its default (checked by [AdvancedRules.canTurnOff]), so it never hides rules.
 */
@Serializable
@SerialName("advanced")
data class SetAdvancedMode(val on: Boolean) : Change {
  override val field get() = "settings/advanced"
  override fun loosens(state: AppState, now: Long) = false
  override fun apply(state: AppState) =
    if (!on && !AdvancedRules.canTurnOff(state.settings)) state
    else state.updateSettings { it.copy(advancedMode = on) }
}

/** Moving the start of the day earlier gives more time today, so it loosens. */
@Serializable
@SerialName("day_start")
data class SetDayStart(val minute: Int) : Change {
  override val field get() = "settings/day_start"
  override fun loosens(state: AppState, now: Long) = minute < state.settings.dayStartMinute
  override fun apply(state: AppState) = state.updateSettings { it.copy(dayStartMinute = minute) }
}

@Serializable
@SerialName("less_precise_location")
data class SetLessPreciseLocation(val on: Boolean) : Change {
  override val field get() = "settings/less_precise_location"
  override fun loosens(state: AppState, now: Long) = on && !state.settings.lessPreciseLocation
  override fun apply(state: AppState) = state.updateSettings { it.copy(lessPreciseLocation = on) }
}

/**
 * Schedules, changes or cancels ([vacation] = null) Vacation Mode. A new vacation, a later
 * end or an earlier start loosen. Ending early or shortening is immediate.
 */
@Serializable
@SerialName("vacation")
data class SetVacation(val vacation: Vacation?) : Change {
  override val field get() = "settings/vacation"
  override fun loosens(state: AppState, now: Long): Boolean {
    val new = vacation ?: return false
    val old = state.settings.vacation?.takeIf { it.endsAt > now } ?: return true
    return new.endsAt > old.endsAt || new.startsAt < old.startsAt
  }
  override fun apply(state: AppState) = state.updateSettings { it.copy(vacation = vacation) }
}

/** "Uninstall HaltNow": after the delay, Prevent bypasses mode and Device Admin turn off. */
@Serializable
@SerialName("unlock_uninstall")
data class SetUninstallUnlocked(val unlocked: Boolean) : Change {
  override val field get() = "settings/uninstall"
  override fun loosens(state: AppState, now: Long) = unlocked && !state.settings.uninstallUnlocked
  override fun apply(state: AppState) = state.updateSettings {
    if (unlocked) it.copy(uninstallUnlocked = true, preventBypasses = false)
    else it.copy(uninstallUnlocked = false)
  }
}

/** "Help improve HaltNow" doesn't touch protection: always immediate (SPEC §6). */
@Serializable
@SerialName("analytics")
data class SetAnalytics(val on: Boolean) : Change {
  override val field get() = "settings/analytics"
  override fun loosens(state: AppState, now: Long) = false
  override fun apply(state: AppState) = state.updateSettings { it.copy(analytics = on) }
}

/** "Updates wait for the Time Delay" (#5). Turning it on tightens; turning it off waits. */
@Serializable
@SerialName("updates_wait")
data class SetUpdatesWait(val on: Boolean) : Change {
  override val field get() = "settings/updates_wait"
  override fun loosens(state: AppState, now: Long) = !on && state.settings.updatesWaitForDelay
  override fun apply(state: AppState) = state.updateSettings { it.copy(updatesWaitForDelay = on) }
}

/**
 * The user tapped Update while updates wait for the Time Delay (#5). Once it applies, the app
 * installs the latest version available at that moment, without asking again.
 */
@Serializable
@SerialName("approve_update")
data object ApproveUpdate : Change {
  override val field get() = "settings/update"
  override fun loosens(state: AppState, now: Long) = state.settings.updatesWaitForDelay
  override fun apply(state: AppState) = state.updateSettings { it.copy(updateApproved = true) }
}

/** The approved update was handed to the installer, or there was nothing newer to install. */
@Serializable
@SerialName("update_handled")
data object UpdateHandled : Change {
  override val field get() = "settings/update_handled"
  override fun loosens(state: AppState, now: Long) = false
  override fun apply(state: AppState) = state.updateSettings { it.copy(updateApproved = false) }
}

/**
 * Advanced: disables the 5-second pre-start countdown for Dumbphone mode (#75).
 * Never subject to the Time Delay in either direction.
 */
@Serializable
@SerialName("skip_dumbphone_countdown")
data class SetSkipDumbphoneCountdown(val skip: Boolean) : Change {
  override val field get() = "settings/skip_dumbphone_countdown"
  override fun loosens(state: AppState, now: Long) = false
  override fun apply(state: AppState) = state.updateSettings { it.copy(skipDumbphoneCountdown = skip) }
}

/** Advanced: enables or disables Emergency Mode (#77). Enabling waits for the Time Delay. */
@Serializable
@SerialName("emergency_enabled")
data class SetEmergencyModeEnabled(val enabled: Boolean) : Change {
  override val field get() = "settings/emergency_enabled"
  override fun loosens(state: AppState, now: Long) = enabled && !state.settings.emergencyModeEnabled
  override fun apply(state: AppState) = state.updateSettings { it.copy(emergencyModeEnabled = enabled) }
}

/** Advanced: Emergency Mode duration in seconds (1..60, default 30, #77). Longer loosens. */
@Serializable
@SerialName("emergency_duration")
data class SetEmergencyDuration(val seconds: Int) : Change {
  override val field get() = "settings/emergency_duration"
  private val capped get() = seconds.coerceIn(EMERGENCY_MIN_SECONDS, EMERGENCY_MAX_SECONDS)
  override fun loosens(state: AppState, now: Long) = capped > state.settings.emergencyDurationSeconds
  override fun apply(state: AppState) = state.updateSettings { it.copy(emergencyDurationSeconds = capped) }
}

/** Advanced: Emergency Mode cooldown in whole hours (1..24, default 12, #77). Shorter loosens. */
@Serializable
@SerialName("emergency_cooldown")
data class SetEmergencyCooldown(val hours: Int) : Change {
  override val field get() = "settings/emergency_cooldown"
  private val capped get() = hours.coerceIn(EMERGENCY_MIN_COOLDOWN_HOURS, EMERGENCY_MAX_COOLDOWN_HOURS)
  override fun loosens(state: AppState, now: Long) = capped < state.settings.emergencyCooldownHours
  override fun apply(state: AppState) = state.updateSettings { it.copy(emergencyCooldownHours = capped) }
}

/** Activates Emergency Mode at [startedAt], starting both the suspension and its cooldown (#77). */
@Serializable
@SerialName("emergency_activate")
data class ActivateEmergencyMode(val startedAt: Long) : Change {
  override val field get() = "emergency/activate"
  override fun loosens(state: AppState, now: Long) = false
  override fun apply(state: AppState): AppState {
    if (!state.canActivateEmergency(startedAt)) return state
    val s = state.settings
    return state.copy(
      emergency = EmergencySession(
        startedAt = startedAt,
        endsAt = startedAt + s.emergencyDurationSeconds * SECOND_MS,
        cooldownEndsAt = startedAt + s.emergencyCooldownHours * HOUR_MS,
      ),
    )
  }
}

/**
 * Resets HaltNow to its initial state (#70). Always waits for the configured Time Delay
 * before clearing app data via Android's official API.
 */
@Serializable
@SerialName("reset_app")
data object ResetApp : Change {
  override val field get() = "settings/reset"
  override fun loosens(state: AppState, now: Long) = true
  override val delayedInSetupMode get() = true
  override fun apply(state: AppState) = state.updateSettings {
    it.copy(resetApproved = true, preventBypasses = false)
  }
}

object AdvancedRules {
  private val defaults = Settings()

  fun canTurnOff(s: Settings): Boolean =
    s.dayStartMinute == defaults.dayStartMinute &&
      s.lessPreciseLocation == defaults.lessPreciseLocation &&
      s.updatesWaitForDelay == defaults.updatesWaitForDelay &&
      s.skipDumbphoneCountdown == defaults.skipDumbphoneCountdown &&
      s.emergencyModeEnabled == defaults.emergencyModeEnabled &&
      s.emergencyDurationSeconds == defaults.emergencyDurationSeconds &&
      s.emergencyCooldownHours == defaults.emergencyCooldownHours
}
