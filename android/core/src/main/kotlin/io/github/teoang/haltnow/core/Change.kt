package io.github.teoang.haltnow.core

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** Canonical [Change.field] keys shared between changes and the UI. */
object FieldKeys {
  fun profile(id: String) = "p/$id"
  fun deleteProfile(id: String) = "p/$id/delete"
  fun name(id: String) = "p/$id/name"
  fun order(id: String) = "p/$id/order"
  fun enabled(id: String) = "p/$id/enabled"
  fun pause(id: String) = "p/$id/pause"
  fun otherApps(id: String) = "p/$id/other_apps"
  fun appRule(id: String, pkg: String) = "p/$id/app/$pkg"
  fun categoryRule(id: String, category: String) = "p/$id/cat/$category"
  fun screenTime(id: String) = "p/$id/screen_time"
  fun siteMode(id: String) = "p/$id/site_mode"
  fun site(id: String, domain: String) = "p/$id/site/$domain"
  fun alwaysOn(id: String) = "p/$id/always"
  fun day(id: String, day: Int) = "p/$id/day/$day"
  fun windows(id: String) = "p/$id/windows"
  fun emoji(id: String) = "p/$id/emoji"
  fun place(id: String) = "p/$id/place"
  fun renamePlace(identity: String) = "place/$identity/name"
  fun editPlace(identity: String) = "place/$identity/shape"
  fun option(id: String, option: ProfileOption) = "p/$id/option/${option.name}"
  fun dnd(id: String, key: DndKey) = "p/$id/dnd/${key.name}"

  fun unblock(target: String) = "unblock/$target"

  const val QUICK_BLOCK_END = "quick/end"
  const val DUMBPHONE_APPS = "quick/apps"
  const val DUMBPHONE_DURATIONS = "quick/durations"
  fun dumbphoneOption(option: ProfileOption) = "quick/option/${option.name}"
  fun dumbphoneDnd(key: DndKey) = "quick/dnd/${key.name}"
  const val BACKUP_RESTORE = "backup/restore"
  const val DELAY = "settings/delay"
  const val ONBOARDING = "settings/onboarding"
  const val PREVENT_BYPASSES = "settings/prevent_bypasses"
  const val THEME = "settings/theme"
  const val MASCOT = "settings/mascot"
  const val DAY_START = "settings/day_start"
  const val LESS_PRECISE_LOCATION = "settings/less_precise_location"
  const val VACATION = "settings/vacation"
  const val ANALYTICS = "settings/analytics"
  const val UPDATES_WAIT = "settings/updates_wait"
  const val UPDATE = "settings/update"
  const val UPDATE_HANDLED = "settings/update_handled"
  const val SKIP_DUMBPHONE_COUNTDOWN = "settings/skip_dumbphone_countdown"
  const val EMERGENCY_ENABLED = "settings/emergency_enabled"
  const val EMERGENCY_DURATION = "settings/emergency_duration"
  const val EMERGENCY_COOLDOWN = "settings/emergency_cooldown"
  const val EMERGENCY_ACTIVATE = "emergency/activate"
}

/**
 * A single, granular edit. Each change targets one [field]; a newer change on the same field
 * replaces the change still waiting on it.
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
  override val field get() = FieldKeys.profile(profile.id)
  override val profileId get() = profile.id
  override fun loosens(state: AppState, now: Long) = false

  /** New profiles always start off and require a non-blank name. */
  override fun apply(state: AppState): AppState {
    val clean = profile.name.trim()
    if (clean.isEmpty() || state.profile(profile.id) != null) return state
    return state.copy(profiles = state.profiles + profile.copy(name = clean, enabled = false, pause = null))
  }
}

@Serializable
@SerialName("delete_profile")
data class DeleteProfile(override val profileId: String) : Change {
  override val field get() = FieldKeys.deleteProfile(profileId)
  override fun loosens(state: AppState, now: Long) = state.profile(profileId)?.enabled == true
  override fun apply(state: AppState) = state.copy(
    profiles = state.profiles.filterNot { it.id == profileId },
    pending = state.pending.filterNot { it.change.profileId == profileId && it.change !is DeleteProfile },
  )
}

@Serializable
@SerialName("rename")
data class RenameProfile(override val profileId: String, val name: String) : Change {
  override val field get() = FieldKeys.name(profileId)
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
  override val field get() = FieldKeys.order(profileId)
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
  override val field get() = FieldKeys.enabled(profileId)
  override fun loosens(state: AppState, now: Long) =
    !enabled && state.profile(profileId)?.enabled == true
  // Turned off, its Pause goes: turned back on, it blocks right away.
  override fun apply(state: AppState) =
    state.updateProfile(profileId) { it.copy(enabled = enabled, pause = if (enabled) it.pause else null) }
}

/**
 * Pauses one profile between two times, or cancels its pause ([pause] = null): the same rules
 * as Vacation Mode ([Pause.loosens]).
 */
@Serializable
@SerialName("pause")
data class SetPause(override val profileId: String, val pause: Pause?) : Change {
  override val field get() = FieldKeys.pause(profileId)
  override fun loosens(state: AppState, now: Long) = Pause.loosens(state.profile(profileId)?.pause, pause, now)
  override fun apply(state: AppState) = state.updateProfile(profileId) { it.copy(pause = pause) }
}

/** What happens to the apps without a rule of their own. Allowing them loosens. */
@Serializable
@SerialName("other_apps")
data class SetOtherApps(override val profileId: String, val access: AppAccess) : Change {
  override val field get() = FieldKeys.otherApps(profileId)
  override fun loosens(state: AppState, now: Long) =
    access == AppAccess.ALLOWED && state.profile(profileId)?.otherApps == AppAccess.BLOCKED
  override fun apply(state: AppState) = state.updateProfile(profileId) { it.copy(otherApps = access) }
}

/**
 * Sets one app's rule, or removes it ([rule] = null) so the app follows the rule for other
 * apps. Loosens when the app ends up less restricted: Blocked, then Limited, then Allowed; a
 * Limited app loosens when either of its limits grows or goes.
 */
@Serializable
@SerialName("app_rule")
data class SetAppRule(override val profileId: String, val packageName: String, val rule: AppRule?) : Change {
  override val field get() = FieldKeys.appRule(profileId, packageName)
  override fun loosens(state: AppState, now: Long): Boolean {
    val p = state.profile(profileId) ?: return false
    val old = p.ruleFor(packageName)
    val new = rule ?: p.copy(appRules = p.appRules - packageName).ruleFor(packageName)
    return AppRules.looser(old, new)
  }
  override fun apply(state: AppState) = state.updateProfile(profileId) {
    it.copy(appRules = if (rule == null) it.appRules - packageName else it.appRules + (packageName to rule))
  }
}

/**
 * Sets a category's rule, or removes it ([rule] = null) so its apps follow the rule for other
 * apps. Loosens when the category's apps end up less restricted, or when an app leaves a
 * category that restricts it more than other apps are.
 */
@Serializable
@SerialName("category_rule")
data class SetCategoryRule(override val profileId: String, val category: String, val rule: CategoryRule?) : Change {
  override val field get() = FieldKeys.categoryRule(profileId, category)
  override fun loosens(state: AppState, now: Long): Boolean {
    val p = state.profile(profileId) ?: return false
    val other = p.otherRule
    val old = p.categoryRules[category]
    val oldRule = old?.rule ?: other
    val newRule = rule?.rule ?: other
    if (AppRules.looser(oldRule, newRule)) return true
    if (rule == null || old == null) return false
    // Apps leaving the category get the rule for other apps; apps coming back get the category's.
    if ((rule.except - old.except).isNotEmpty() && AppRules.looser(newRule, other)) return true
    return (old.except - rule.except).isNotEmpty() && AppRules.looser(other, newRule)
  }
  override fun apply(state: AppState) = state.updateProfile(profileId) {
    it.copy(categoryRules = if (rule == null) it.categoryRules - category else it.categoryRules + (category to rule))
  }
}

/** The time a day in all apps together, null for none. Raising or removing it loosens. */
@Serializable
@SerialName("screen_time")
data class SetScreenTime(override val profileId: String, val minutes: Int?) : Change {
  override val field get() = FieldKeys.screenTime(profileId)
  override fun loosens(state: AppState, now: Long): Boolean {
    val old = state.profile(profileId)?.screenTimeMinutes ?: return false
    return minutes == null || minutes > old
  }
  override fun apply(state: AppState) = state.updateProfile(profileId) { it.copy(screenTimeMinutes = minutes) }
}

object AppRules {
  private fun rank(r: AppRule) = when (r.access) {
    AppRule.Access.BLOCKED -> 2
    AppRule.Access.LIMITED -> if (r.minutes == null && r.opens == null) 0 else 1
    AppRule.Access.ALLOWED -> 0
  }

  private fun capLooser(old: Int?, new: Int?) = old != null && (new == null || new > old)

  /** Whether an app following [new] instead of [old] is less restricted. */
  fun looser(old: AppRule, new: AppRule): Boolean {
    val (o, n) = rank(old) to rank(new)
    if (o == 1 && n == 1) return capLooser(old.minutes, new.minutes) || capLooser(old.opens, new.opens)
    return n < o
  }
}

@Serializable
@SerialName("site_mode")
data class SetSiteMode(override val profileId: String, val mode: BlockMode) : Change {
  override val field get() = FieldKeys.siteMode(profileId)
  override fun loosens(state: AppState, now: Long) =
    state.profile(profileId)?.let { it.siteMode != mode } ?: false
  override fun apply(state: AppState) = state.updateProfile(profileId) { it.copy(siteMode = mode) }
}

@Serializable
@SerialName("site")
data class SetSite(override val profileId: String, val domain: String, val listed: Boolean) : Change {
  override val field get() = FieldKeys.site(profileId, domain)
  override fun loosens(state: AppState, now: Long): Boolean {
    val p = state.profile(profileId) ?: return false
    return listEntryLoosens(p.siteMode, domain in p.sites, listed)
  }
  override fun apply(state: AppState) = state.updateProfile(profileId) {
    it.copy(sites = if (listed) it.sites + domain else it.sites - domain)
  }
}

@Serializable
@SerialName("always_on")
data class SetAlwaysOn(override val profileId: String, val alwaysOn: Boolean) : Change {
  override val field get() = FieldKeys.alwaysOn(profileId)
  override fun loosens(state: AppState, now: Long) =
    !alwaysOn && state.profile(profileId)?.alwaysOn == true
  override fun apply(state: AppState) = state.updateProfile(profileId) { it.copy(alwaysOn = alwaysOn) }
}

@Serializable
@SerialName("day")
data class SetDay(override val profileId: String, val day: Int, val included: Boolean) : Change {
  override val field get() = FieldKeys.day(profileId, day)
  override fun loosens(state: AppState, now: Long): Boolean {
    val p = state.profile(profileId) ?: return false
    return !p.alwaysOn && !included && day in p.days
  }
  override fun apply(state: AppState) = state.updateProfile(profileId) {
    it.copy(days = if (included) it.days + day else it.days - day)
  }
}

/**
 * Sets the times of day a profile blocks. Loosens when any minute of the week it blocked on
 * its days isn't blocked any more, whatever the windows' lengths: moving 09:00-18:00 to
 * 18:30-18:00 leaves the mornings of the first day uncovered, so it waits.
 */
@Serializable
@SerialName("windows")
data class SetWindows(override val profileId: String, val windows: List<TimeWindow>) : Change {
  override val field get() = FieldKeys.windows(profileId)
  override fun loosens(state: AppState, now: Long): Boolean {
    val p = state.profile(profileId) ?: return false
    return !p.alwaysOn && Schedule.coversLess(p, p.copy(windows = windows))
  }
  override fun apply(state: AppState): AppState {
    if (windows.isEmpty()) return state
    return state.updateProfile(profileId) { it.copy(windows = windows) }
  }
}

/** The profile's emoji. Never weakens protection: immediate. */
@Serializable
@SerialName("emoji")
data class SetEmoji(override val profileId: String, val emoji: String?) : Change {
  override val field get() = FieldKeys.emoji(profileId)
  override fun loosens(state: AppState, now: Long) = false
  override fun apply(state: AppState) = state.updateProfile(profileId) { it.copy(emoji = emoji) }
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
  override val field get() = FieldKeys.place(profileId)
  override fun loosens(state: AppState, now: Long): Boolean {
    val p = state.profile(profileId) ?: return false
    if (places.isEmpty()) return false
    if (p.places.isEmpty()) return true // restricting to places blocks less
    if (p.placeMode != mode) return true
    return placesLoosen(p.places, places, mode)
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
  override val field get() = FieldKeys.renamePlace(placeIdentity)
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

/** Whether going from [old] to [new] places, both in [mode], blocks in less space. */
private fun placesLoosen(old: List<Place>, new: List<Place>, mode: PlaceMode): Boolean {
  fun covered(place: Place, by: List<Place>) = by.any { it.sameCenter(place) && it.radiusMeters >= place.radiusMeters }
  return when (mode) {
    PlaceMode.BLOCK_HERE -> old.any { !covered(it, new) }
    PlaceMode.BLOCK_EVERYWHERE_BUT_HERE -> new.any { !covered(it, old) }
  }
}

/**
 * Moves or resizes a shared place in every profile (and pending place edit) that uses it. It is
 * one change: if it loosens a single profile that is on, all of it waits.
 */
@Serializable
@SerialName("edit_place")
data class EditPlace(
  val placeIdentity: String,
  val latitude: Double,
  val longitude: Double,
  val radiusMeters: Int,
) : Change {
  override val field get() = FieldKeys.editPlace(placeIdentity)

  // The id is written down: a legacy place is identified by the coordinates being changed.
  private fun List<Place>.edited() = map {
    if (it.identity() != placeIdentity) it
    else it.copy(latitude = latitude, longitude = longitude, radiusMeters = radiusMeters, id = placeIdentity)
  }

  override fun loosens(state: AppState, now: Long): Boolean =
    state.profiles.any { it.enabled && placesLoosen(it.places, it.places.edited(), it.placeMode) } ||
      // A waiting place edit must not become looser than what has been waiting.
      state.pending.any { p ->
        val ch = p.change
        ch is SetPlaces && state.profile(ch.profileId)?.enabled == true && placesLoosen(ch.places, ch.places.edited(), ch.mode)
      }

  override fun apply(state: AppState) = state.copy(
    profiles = state.profiles.map { it.copy(places = it.places.edited()) },
    pending = state.pending.map { p ->
      val ch = p.change
      if (ch is SetPlaces) p.copy(change = ch.copy(places = ch.places.edited())) else p
    },
  )
}

/** The options a profile can turn on, each in a [group] shown under its own heading. */
@Serializable
enum class ProfileOption(val group: Group) {
  BLOCK_NEW_APPS(Group.APPS),
  PAUSE_PLAYBACK(Group.WHILE_BLOCKING),
  HIDE_NOTIFICATIONS(Group.WHILE_BLOCKING),
  DO_NOT_DISTURB(Group.WHILE_BLOCKING),
  BLOCK_SHORTS(Group.APP_SECTIONS),
  BLOCK_YOUTUBE_SUBSCRIPTIONS(Group.APP_SECTIONS),
  BLOCK_REELS(Group.APP_SECTIONS),
  BLOCK_WHATSAPP_UPDATES(Group.APP_SECTIONS),
  BLOCK_WHATSAPP_COMMUNITIES(Group.APP_SECTIONS),
  ;

  /** Where the option is set in a profile: its Apps page, Options, or App sections. */
  enum class Group { APPS, WHILE_BLOCKING, APP_SECTIONS }
}

@Serializable
@SerialName("option")
data class SetOption(override val profileId: String, val option: ProfileOption, val on: Boolean) : Change {
  override val field get() = FieldKeys.option(profileId, option)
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
  override val field get() = FieldKeys.dnd(profileId, key)
  override fun loosens(state: AppState, now: Long): Boolean {
    val o = state.profile(profileId)?.options ?: return false
    return key.strictness(value) < key.strictness(o.dnd(key))
  }
  // Ignored once Do Not Disturb is off: its settings went with it.
  override fun apply(state: AppState) = state.updateProfile(profileId) { p ->
    if (p.options.doNotDisturb) p.copy(options = p.options.withDnd(key, value)) else p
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
  override val field get() = FieldKeys.QUICK_BLOCK_END
  override fun loosens(state: AppState, now: Long): Boolean {
    val current = state.activeQuickBlock(now) ?: return false
    return endsAt < current.endsAt
  }
  override fun apply(state: AppState) = state.copy(
    quickBlock = QuickBlock(endsAt, allowed ?: state.quickBlock?.allowed ?: emptySet()),
  )
}

/**
 * Sets which apps stay available during Dumbphone mode (in addition to always-allowed system apps).
 * While Dumbphone mode is active, adding an app not already allowed loosens and waits for the Time
 * Delay; removing apps tightens and applies immediately (including to the active session).
 */
@Serializable
@SerialName("quick_apps")
data class SetDumbphoneAllowedApps(val allowed: Set<String>?) : Change {
  override val field get() = FieldKeys.DUMBPHONE_APPS
  override fun loosens(state: AppState, now: Long): Boolean {
    val active = state.activeQuickBlock(now) ?: return false
    return allowed == null || allowed.any { it !in active.allowed }
  }
  override fun apply(state: AppState): AppState {
    val updated = state.updateSettings { it.copy(dumbphone = it.dumbphone.copy(allowedApps = allowed)) }
    return if (allowed != null && updated.quickBlock != null) {
      updated.copy(quickBlock = updated.quickBlock.copy(allowed = allowed))
    } else {
      updated
    }
  }
}

/** Sets the 4 quick-start durations (in minutes) shown on the Dumbphone mode card. */
@Serializable
@SerialName("quick_durations")
data class SetDumbphoneDurations(val durations: List<Int>) : Change {
  override val field get() = FieldKeys.DUMBPHONE_DURATIONS
  override fun loosens(state: AppState, now: Long) = false
  override fun apply(state: AppState): AppState {
    if (durations.size != DUMBPHONE_DEFAULT_DURATIONS.size) return state
    val clean = durations.map { it.coerceIn(DUMBPHONE_MIN_MINUTES, DUMBPHONE_MAX_MINUTES) }
    return state.updateSettings { it.copy(dumbphone = it.dumbphone.copy(durations = clean)) }
  }
}

/** Sets one of Dumbphone mode's runtime options (hide notifications, DND, pause playback). */
@Serializable
@SerialName("quick_option")
data class SetDumbphoneOption(val option: ProfileOption, val on: Boolean) : Change {
  override val field get() = FieldKeys.dumbphoneOption(option)
  override fun loosens(state: AppState, now: Long): Boolean {
    if (state.activeQuickBlock(now) == null) return false
    return !on && state.settings.dumbphone.get(option)
  }
  override fun apply(state: AppState) = state.updateSettings {
    it.copy(dumbphone = it.dumbphone.with(option, on))
  }
}

/** One setting of Dumbphone mode's Do Not Disturb mode. Loosens while active when it lets more through. */
@Serializable
@SerialName("quick_dnd")
data class SetDumbphoneDnd(val key: DndKey, val value: Int) : Change {
  override val field get() = FieldKeys.dumbphoneDnd(key)
  override fun loosens(state: AppState, now: Long): Boolean {
    if (state.activeQuickBlock(now) == null) return false
    return key.strictness(value) < key.strictness(state.settings.dumbphone.dnd(key))
  }
  override fun apply(state: AppState) = state.updateSettings { s ->
    if (s.dumbphone.doNotDisturb) s.copy(dumbphone = s.dumbphone.withDnd(key, value)) else s
  }
}

// ---- Settings -------------------------------------------------------------------------------

@Serializable
@SerialName("delay")
data class SetDelay(val seconds: Long) : Change {
  override val field get() = FieldKeys.DELAY
  private val capped get() = seconds.coerceIn(0, TimeDelay.MAX_SECONDS)
  override fun loosens(state: AppState, now: Long) =
    state.settings.onboardingDone && capped < state.settings.delaySeconds
  override fun apply(state: AppState) = state.updateSettings { it.copy(delaySeconds = capped) }
}

@Serializable
@SerialName("onboarding_done")
data object FinishOnboarding : Change {
  override val field get() = FieldKeys.ONBOARDING
  override fun loosens(state: AppState, now: Long) = false
  override fun apply(state: AppState) = state.updateSettings { it.copy(onboardingDone = true) }
}

@Serializable
@SerialName("prevent_bypasses")
data class SetPreventBypasses(val on: Boolean) : Change {
  override val field get() = FieldKeys.PREVENT_BYPASSES
  override fun loosens(state: AppState, now: Long) = !on && state.settings.preventBypasses
  override fun apply(state: AppState) = state.updateSettings {
    it.copy(preventBypasses = on)
  }
}

@Serializable
@SerialName("theme")
data class SetTheme(val theme: ThemeMode) : Change {
  override val field get() = FieldKeys.THEME
  override fun loosens(state: AppState, now: Long) = false
  override fun apply(state: AppState) = state.updateSettings { it.copy(theme = theme) }
}

@Serializable
@SerialName("mascot")
data class SetMascot(val mascot: Mascot) : Change {
  override val field get() = FieldKeys.MASCOT
  override fun loosens(state: AppState, now: Long) = false
  override fun apply(state: AppState) = state.updateSettings { it.copy(mascot = mascot) }
}

/** Moving the start of the day either way can reset today's counters, so any change waits. */
@Serializable
@SerialName("day_start")
data class SetDayStart(val minute: Int) : Change {
  override val field get() = FieldKeys.DAY_START
  override fun loosens(state: AppState, now: Long) = minute != state.settings.dayStartMinute
  override fun apply(state: AppState) = state.updateSettings { it.copy(dayStartMinute = minute) }
}

@Serializable
@SerialName("less_precise_location")
data class SetLessPreciseLocation(val on: Boolean) : Change {
  override val field get() = FieldKeys.LESS_PRECISE_LOCATION
  override fun loosens(state: AppState, now: Long) = on && !state.settings.lessPreciseLocation
  override fun apply(state: AppState) = state.updateSettings { it.copy(lessPreciseLocation = on) }
}

/**
 * Schedules, changes or cancels ([vacation] = null) Vacation Mode. A new vacation, a later
 * end or an earlier start loosen. Ending early or shortening is immediate.
 */
@Serializable
@SerialName("vacation")
data class SetVacation(val vacation: Pause?) : Change {
  override val field get() = FieldKeys.VACATION
  override fun loosens(state: AppState, now: Long) = Pause.loosens(state.settings.vacation, vacation, now)
  override fun apply(state: AppState) = state.updateSettings { it.copy(vacation = vacation) }
}

/**
 * Unblocks one [UnblockTarget] between two times, or blocks it again ([pause] = null): the same
 * rules as pausing a profile ([Pause.loosens]).
 */
@Serializable
@SerialName("unblock")
data class SetUnblock(val target: String, val pause: Pause?) : Change {
  override val field get() = FieldKeys.unblock(target)
  override fun loosens(state: AppState, now: Long) = Pause.loosens(state.unblocked[target], pause, now)
  override fun apply(state: AppState) =
    state.copy(unblocked = if (pause == null) state.unblocked - target else state.unblocked + (target to pause))
}

/** "Help improve HaltNow" doesn't touch protection: always immediate. */
@Serializable
@SerialName("analytics")
data class SetAnalytics(val on: Boolean) : Change {
  override val field get() = FieldKeys.ANALYTICS
  override fun loosens(state: AppState, now: Long) = false
  override fun apply(state: AppState) = state.updateSettings { it.copy(analytics = on) }
}

/** "Updates wait for the Time Delay" (#5). Turning it on tightens; turning it off waits. */
@Serializable
@SerialName("updates_wait")
data class SetUpdatesWait(val on: Boolean) : Change {
  override val field get() = FieldKeys.UPDATES_WAIT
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
  override val field get() = FieldKeys.UPDATE
  override fun loosens(state: AppState, now: Long) = state.settings.updatesWaitForDelay
  override fun apply(state: AppState) = state.updateSettings { it.copy(updateApproved = true) }
}

/** The approved update was handed to the installer, or there was nothing newer to install. */
@Serializable
@SerialName("update_handled")
data object UpdateHandled : Change {
  override val field get() = FieldKeys.UPDATE_HANDLED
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
  override val field get() = FieldKeys.SKIP_DUMBPHONE_COUNTDOWN
  override fun loosens(state: AppState, now: Long) = false
  override fun apply(state: AppState) = state.updateSettings { it.copy(skipDumbphoneCountdown = skip) }
}

/** Advanced: enables or disables Emergency Mode (#77). Enabling waits for the Time Delay. */
@Serializable
@SerialName("emergency_enabled")
data class SetEmergencyModeEnabled(val enabled: Boolean) : Change {
  override val field get() = FieldKeys.EMERGENCY_ENABLED
  override fun loosens(state: AppState, now: Long) = enabled && !state.settings.emergencyModeEnabled
  override fun apply(state: AppState) = state.updateSettings { it.copy(emergencyModeEnabled = enabled) }
}

/** Advanced: Emergency Mode duration in seconds (1..60, default 30, #77). Longer loosens. */
@Serializable
@SerialName("emergency_duration")
data class SetEmergencyDuration(val seconds: Int) : Change {
  override val field get() = FieldKeys.EMERGENCY_DURATION
  private val capped get() = seconds.coerceIn(EMERGENCY_MIN_SECONDS, EMERGENCY_MAX_SECONDS)
  override fun loosens(state: AppState, now: Long) = capped > state.settings.emergencyDurationSeconds
  override fun apply(state: AppState) = state.updateSettings { it.copy(emergencyDurationSeconds = capped) }
}

/** Advanced: Emergency Mode cooldown in whole hours (1..24, default 12, #77). Shorter loosens. */
@Serializable
@SerialName("emergency_cooldown")
data class SetEmergencyCooldown(val hours: Int) : Change {
  override val field get() = FieldKeys.EMERGENCY_COOLDOWN
  private val capped get() = hours.coerceIn(EMERGENCY_MIN_COOLDOWN_HOURS, EMERGENCY_MAX_COOLDOWN_HOURS)
  override fun loosens(state: AppState, now: Long) = capped < state.settings.emergencyCooldownHours
  override fun apply(state: AppState) = state.updateSettings { it.copy(emergencyCooldownHours = capped) }
}

/** Activates Emergency Mode at [startedAt], starting both the suspension and its cooldown (#77). */
@Serializable
@SerialName("emergency_activate")
data class ActivateEmergencyMode(val startedAt: Long) : Change {
  override val field get() = FieldKeys.EMERGENCY_ACTIVATE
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
