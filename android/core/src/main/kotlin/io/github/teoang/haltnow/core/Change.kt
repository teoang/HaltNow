package io.github.teoang.haltnow.core

import io.github.teoang.haltnow.core.sections.CustomSection
import io.github.teoang.haltnow.core.sections.AppSection
import io.github.teoang.haltnow.core.sections.SectionException
import io.github.teoang.haltnow.core.sections.with
import io.github.teoang.haltnow.core.sections.withException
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
  /** An app in or out of a category's rule. */
  fun categoryApp(id: String, category: String, pkg: String) = "${categoryRule(id, category)}/$pkg"
  /** The use an app taken out of a category still takes from its limits. */
  fun categoryUse(id: String, category: String, pkg: String) = "${categoryApp(id, category, pkg)}#use"
  /** One of the two daily limits of an app or category, whose rule's field is [rule]. */
  fun limit(rule: String, amount: LimitAmount) = "$rule#${amount.name.lowercase()}"
  fun limitOption(rule: String, option: LimitOption) = "$rule#${option.name.lowercase()}"
  /** The times to choose from of an app or category that asks how long. */
  fun stay(rule: String) = "$rule#stay"
  fun screenTime(id: String) = "p/$id/screen_time"
  fun siteMode(id: String) = "p/$id/site_mode"
  fun site(id: String, domain: String) = "p/$id/site/$domain"
  fun alwaysOn(id: String) = "p/$id/always"
  fun day(id: String, day: Int) = "p/$id/day/$day"
  /** Starts the field of every time of the profile. */
  fun windows(id: String) = "p/$id/windows"
  fun window(id: String, w: TimeWindow) = "${windows(id)}/${w.startMinute}-${w.endMinute}"
  fun emoji(id: String) = "p/$id/emoji"
  /** Starts the field of every place of the profile, and of their mode. */
  fun place(id: String) = "p/$id/place"
  fun place(id: String, identity: String) = "${place(id)}/$identity"
  fun placeMode(id: String) = "${place(id)}_mode"
  fun renamePlace(identity: String) = "place/$identity/name"
  fun editPlace(identity: String) = "place/$identity/shape"
  fun option(id: String, option: ProfileOption) = "p/$id/option/${option.name}"
  fun dnd(id: String, key: DndKey) = "p/$id/dnd/${key.name}"
  /** Starts the field of every section of the profile. */
  fun sections(id: String) = "p/$id/section"
  fun section(id: String, section: String) = "${sections(id)}/$section"
  fun customSection(id: String, section: String) = "${sections(id)}/custom/$section"
  fun sectionException(id: String, section: String, exception: String) = "${section(id, section)}/$exception"

  fun unblock(target: String) = "unblock/$target"

  const val QUICK_BLOCK_END = "quick/end"
  const val DUMBPHONE_APPS = "quick/apps"
  fun dumbphoneApp(pkg: String) = "$DUMBPHONE_APPS/$pkg"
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
  const val SCREEN_TIME_EXCLUDED = "settings/screen_time_excluded"
  fun screenTimeExcluded(pkg: String) = "$SCREEN_TIME_EXCLUDED/$pkg"
  fun timePill(kind: TimePill) = "settings/time_pill/${kind.name}"
  const val USED_PILL = "settings/used_pill"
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
  const val CLEAR_FROM_RECENTS = "settings/clear_from_recents"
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

  /**
   * When this change edits what [waiting] would lead to, the one that replaces it, from what is
   * in force now. Null when they have nothing to do with each other.
   */
  fun replacing(waiting: Change): Change? = null

  /** The changes this one is made of, when parts of it must wait on their own. */
  fun split(state: AppState): List<Change> = listOf(this)

  /** Whether [waiting] is dropped when this change is submitted. */
  fun cancels(waiting: Change): Boolean = waiting.field == field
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
data class RenameProfile(override val profileId: String, @property:UsersOwn val name: String) : Change {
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
  override fun apply(state: AppState) = state.updateProfile(profileId) {
    if (access == AppAccess.ALLOWED && it.otherApps == AppAccess.BLOCKED) it.allowingOthers() else it.copy(otherApps = access)
  }
}

/**
 * Allows other apps, without the Allowed rules that change nothing then. They go together with
 * the block on other apps: removed before it, they would block those apps while it waits.
 */
internal fun Profile.allowingOthers(): Profile {
  val p = copy(otherApps = AppAccess.ALLOWED, categoryRules = categoryRules.filterValues { it.rule.access != AppRule.Access.ALLOWED })
  return p.copy(
    appRules = p.appRules.filter { (pkg, r) ->
      r.access != AppRule.Access.ALLOWED || p.copy(appRules = p.appRules - pkg).ruleFor(pkg).access != AppRule.Access.ALLOWED
    },
  )
}

/**
 * Sets one app's rule, or removes it ([rule] = null) so the app follows the rule for other
 * apps. Loosens when the app ends up less restricted: Blocked, then Limited, then Allowed; a
 * Limited app loosens when either of its limits grows or goes.
 *
 * Blocked in a limited category, what it used stays in the category's limits until the delay is
 * over ([SetCategoryUse]).
 *
 * In an app that stays Limited, the two limits change one by one ([split]), as a [SetLimit] each.
 */
@Serializable
@SerialName("app_rule")
data class SetAppRule(override val profileId: String, val packageName: String, val rule: AppRule?) : Change {
  override val field get() = FieldKeys.appRule(profileId, packageName)
  override fun loosens(state: AppState, now: Long): Boolean {
    val p = state.profile(profileId) ?: return false
    return AppRules.loosens(packageName, p, p.edited())
  }
  override fun apply(state: AppState) = state.updateProfile(profileId) { it.edited() }

  private fun Profile.edited() =
    copy(appRules = if (rule == null) appRules - packageName else appRules + (packageName to rule))

  override fun cancels(waiting: Change) = waiting.field == field || waiting.isPartOf(field)

  override fun split(state: AppState): List<Change> {
    val p = state.profile(profileId)
    val saved = p?.appRules?.get(packageName)
    if (p != null && rule?.access == AppRule.Access.BLOCKED) return listOf(this) + p.countsToward(packageName)?.let { leavingLimits(p, it, packageName) }.orEmpty()
    if (rule?.access != AppRule.Access.LIMITED || saved?.access != AppRule.Access.LIMITED) return listOf(this)
    // The limits are set again while the rule waits to go: it stays.
    val stays = if (state.pendingOn(field) != null) listOf(copy(rule = saved)) else emptyList()
    return stays + state.limitChanges(saved, rule, field, { SetStay(profileId, it.stayMinutes, packageName = packageName, fixed = it.fixedStayMinutes) }, { option, on -> SetLimitOption(profileId, option, on, packageName = packageName) }) { amount, value ->
      SetLimit(profileId, amount, value, packageName = packageName)
    }
  }
}

/**
 * One of the amounts of a [AppRule.Access.LIMITED] rule: its two daily limits, the wait before
 * opening and the block after the time chosen ([Openings]).
 */
@Serializable
enum class LimitAmount {
  MINUTES,
  OPENS,
  PAUSE,
  BREAK,
  ;

  fun of(rule: AppRule): Int? = when (this) {
    MINUTES -> rule.minutes
    OPENS -> rule.opens
    PAUSE -> rule.pauseSeconds
    BREAK -> rule.breakMinutes
  }

  fun set(rule: AppRule, value: Int?): AppRule = when (this) {
    MINUTES -> rule.copy(minutes = value)
    OPENS -> rule.copy(opens = value)
    PAUSE -> rule.copy(pauseSeconds = value)
    BREAK -> rule.copy(breakMinutes = value)
  }

  /**
   * Whether going from [old] to [new] restricts less: a longer limit, a shorter wait or block,
   * switching between a fixed break and until tomorrow (neither always outlasts the other across
   * the day), or removing any of them.
   */
  fun looser(old: Int?, new: Int?): Boolean {
    if (old == null) return false
    if (new == null) return true
    return when (this) {
      MINUTES, OPENS -> new > old
      PAUSE -> new < old
      BREAK -> (old >= Openings.UNTIL_TOMORROW) != (new >= Openings.UNTIL_TOMORROW) || new < old
    }
  }
}

/** A switch of a [AppRule.Access.LIMITED] rule. Turning one on restricts more. */
@Serializable
enum class LimitOption {
  LONGER_PAUSE,
  GRAYSCALE,
  COUNT_PLAYBACK,
  ;

  /** Whether it does something in [rule]: a longer wait needs a wait, and playback a time to count for. */
  fun applies(rule: AppRule): Boolean = when (this) {
    LONGER_PAUSE -> rule.pauseSeconds != null
    GRAYSCALE -> true
    COUNT_PLAYBACK -> rule.minutes != null || rule.breakMinutes != null
  }

  fun of(rule: AppRule): Boolean = when (this) {
    LONGER_PAUSE -> rule.longerPause
    GRAYSCALE -> rule.grayscale
    COUNT_PLAYBACK -> rule.countPlayback
  }

  fun set(rule: AppRule, on: Boolean): AppRule = when (this) {
    LONGER_PAUSE -> rule.copy(longerPause = on)
    GRAYSCALE -> rule.copy(grayscale = on)
    COUNT_PLAYBACK -> rule.copy(countPlayback = on)
  }

  fun isOn(rule: AppRule) = applies(rule) && of(rule)
}

/**
 * The limits that change from what the editor shows (what waits for the rule at [ruleField]
 * included, unless the rule itself waits) to [new]. What is removed comes last: a rule always has
 * a limit or an option on.
 * The times to choose from come first: they are free until the app asks.
 */
private fun AppState.limitChanges(
  saved: AppRule,
  new: AppRule,
  ruleField: String,
  setStay: (AppRule) -> SetStay,
  setOption: (LimitOption, Boolean) -> SetLimitOption,
  set: (LimitAmount, Int?) -> SetLimit,
): List<Change> {
  val ruleWaits = pendingOn(ruleField) != null
  val stayWaiting = (pendingOn(FieldKeys.stay(ruleField))?.change as? SetStay)?.takeIf { !ruleWaits }
  val stayShown = if (stayWaiting != null) stayWaiting.minutes to stayWaiting.fixed else saved.stayMinutes to saved.fixedStayMinutes
  val stay = if (new.breakMinutes != null && new.stayMinutes to new.fixedStayMinutes != stayShown) listOf(setStay(new)) else emptyList()
  val (on, off) = LimitOption.entries.filter { option ->
    val waiting = pendingOn(FieldKeys.limitOption(ruleField, option))?.change as? SetLimitOption
    option.applies(new) && option.of(new) != if (waiting != null && !ruleWaits) waiting.on else option.of(saved)
  }.map { setOption(it, it.of(new)) }.partition { it.on }
  return stay + on + LimitAmount.entries.filter { amount ->
    val waiting = pendingOn(FieldKeys.limit(ruleField, amount))?.change as? SetLimit
    amount.of(new) != if (waiting != null && !ruleWaits) waiting.value else amount.of(saved)
  }.map { set(it, it.of(new)) }.sortedBy { it.value == null } + off
}

/** Whether this sets a part of the rule at [ruleField], which setting the whole rule replaces. */
private fun Change.isPartOf(ruleField: String) =
  this is SetLimit && this.ruleField == ruleField || this is SetStay && this.ruleField == ruleField ||
    this is SetLimitOption && this.ruleField == ruleField

/**
 * Sets the time per use of a limited app or category: the times to choose from, or the [fixed] one.
 * Loosens when the longest one grows, as the others only leave a choice that was already there or a
 * shorter one, and when it doesn't ask any more.
 */
@Serializable
@SerialName("stay")
data class SetStay(
  override val profileId: String,
  val minutes: List<Int>,
  /** The app or the category it is for: one of the two. */
  val packageName: String? = null,
  val category: String? = null,
  /** The time of every use, null to ask each time. */
  val fixed: Int? = null,
) : Change {
  /** The field of the rule these times are part of. */
  val ruleField get() =
    if (category != null) FieldKeys.categoryRule(profileId, category) else FieldKeys.appRule(profileId, packageName.orEmpty())
  override val field get() = FieldKeys.stay(ruleField)

  private fun AppRule.edited() = if (access == AppRule.Access.LIMITED) copy(stayMinutes = this@SetStay.minutes, fixedStayMinutes = fixed) else this

  override fun loosens(state: AppState, now: Long): Boolean {
    val p = state.profile(profileId) ?: return false
    val old = (if (category != null) p.categoryRules[category]?.rule else p.appRules[packageName]) ?: return false
    return AppRules.looser(old, old.edited())
  }

  override fun apply(state: AppState) = state.updateProfile(profileId) { p ->
    p.copy(
      appRules = p.appRules.mapValues { (pkg, r) -> if (category == null && pkg == packageName) r.edited() else r },
      categoryRules = p.categoryRules.mapValues { (cat, c) -> if (cat == category) c.copy(rule = c.rule.edited()) else c },
    )
  }
}

/**
 * Sets one [amount] of a limited app or category, null for none. Loosens when a limit grows, a wait
 * or a block gets shorter, or any of them goes. Each waits on its own.
 */
@Serializable
@SerialName("limit")
data class SetLimit(
  override val profileId: String,
  val amount: LimitAmount,
  val value: Int?,
  /** The app or the category it is for: one of the two. */
  val packageName: String? = null,
  val category: String? = null,
) : Change {
  /** The field of the rule this limit is part of. */
  val ruleField get() =
    if (category != null) FieldKeys.categoryRule(profileId, category) else FieldKeys.appRule(profileId, packageName.orEmpty())
  override val field get() = FieldKeys.limit(ruleField, amount)

  private fun AppRule.edited(): AppRule {
    val new = amount.set(this, value)
    // Nothing to do once the app isn't limited any more; and a limited one always has an amount.
    return if (access != AppRule.Access.LIMITED || new.isEmpty) this else new
  }

  override fun loosens(state: AppState, now: Long): Boolean {
    val p = state.profile(profileId) ?: return false
    val old = (if (category != null) p.categoryRules[category]?.rule else p.appRules[packageName]) ?: return false
    return AppRules.looser(old, old.edited())
  }

  override fun apply(state: AppState) = state.updateProfile(profileId) { p ->
    p.copy(
      appRules = p.appRules.mapValues { (pkg, r) -> if (category == null && pkg == packageName) r.edited() else r },
      categoryRules = p.categoryRules.mapValues { (cat, c) -> if (cat == category) c.copy(rule = c.rule.edited()) else c },
    )
  }
}

/** Turns one [option] of a limited app or category on or off. Off loosens, and waits on its own. */
@Serializable
@SerialName("limit_option")
data class SetLimitOption(
  override val profileId: String,
  val option: LimitOption,
  val on: Boolean,
  /** The app or the category it is for: one of the two. */
  val packageName: String? = null,
  val category: String? = null,
) : Change {
  /** The field of the rule this option is part of. */
  val ruleField get() =
    if (category != null) FieldKeys.categoryRule(profileId, category) else FieldKeys.appRule(profileId, packageName.orEmpty())
  override val field get() = FieldKeys.limitOption(ruleField, option)

  private fun AppRule.edited(): AppRule {
    val new = option.set(this, on)
    return if (access != AppRule.Access.LIMITED || new.isEmpty) this else new
  }

  override fun loosens(state: AppState, now: Long): Boolean {
    val p = state.profile(profileId) ?: return false
    val old = (if (category != null) p.categoryRules[category]?.rule else p.appRules[packageName]) ?: return false
    return AppRules.looser(old, old.edited())
  }

  override fun apply(state: AppState) = state.updateProfile(profileId) { p ->
    p.copy(
      appRules = p.appRules.mapValues { (pkg, r) -> if (category == null && pkg == packageName) r.edited() else r },
      categoryRules = p.categoryRules.mapValues { (cat, c) -> if (cat == category) c.copy(rule = c.rule.edited()) else c },
    )
  }
}

/**
 * Sets a category's rule, or removes it ([rule] = null) so its apps follow the rule for other
 * apps. Loosens when the category's apps end up less restricted, or when an app leaves a
 * category that restricts it more than other apps are.
 *
 * In a category that already has a rule, its apps change one by one ([split]): each waits on its
 * own as a [SetCategoryApp], and this one [keepsApps] as they are when it applies. So do the
 * limits of one that stays Limited, as a [SetLimit] each.
 */
@Serializable
@SerialName("category_rule")
data class SetCategoryRule(
  override val profileId: String,
  val category: String,
  val rule: CategoryRule?,
  val keepsApps: Boolean = false,
) : Change {
  override val field get() = FieldKeys.categoryRule(profileId, category)
  override fun loosens(state: AppState, now: Long): Boolean {
    val p = state.profile(profileId) ?: return false
    val other = p.otherRule
    val old = p.categoryRules[category]
    val oldRule = old?.rule ?: other
    val newRule = rule?.rule ?: other
    if (AppRules.looser(oldRule, newRule)) return true
    // An app limited on its own too has only that limit left without the category's.
    if (p.appRules.keys.any { AppRules.loosens(it, p, p.edited()) }) return true
    if (rule == null || old == null) return false
    // Apps leaving the category get the rule for other apps; apps coming back get the category's.
    if ((rule.except - old.except).isNotEmpty() && AppRules.looser(newRule, other)) return true
    return (old.except - rule.except).isNotEmpty() && AppRules.looser(other, newRule)
  }
  override fun apply(state: AppState): AppState {
    val next = state.updateProfile(profileId) { it.edited() }
    if (rule?.rule?.access == AppRule.Access.LIMITED) return next
    // No limits any more: nothing left to take from.
    fun gone(c: Change) = c is SetCategoryUse && c.profileId == profileId && c.category == category
    return next.copy(pending = next.pending.filterNot { gone(it.change) })
  }

  private fun Profile.edited(): Profile {
    if (rule == null) return copy(categoryRules = categoryRules - category)
    val saved = categoryRules[category]?.takeIf { keepsApps }
    val counted = if (rule.rule.access == AppRule.Access.LIMITED) saved?.stillCounted.orEmpty() else emptySet()
    return copy(categoryRules = categoryRules + (category to CategoryRule(rule.rule, saved?.except ?: rule.except, counted)))
  }

  override fun cancels(waiting: Change) = waiting.field == field || waiting.isPartOf(field)

  override fun split(state: AppState): List<Change> {
    val saved = state.profile(profileId)?.categoryRules?.get(category)
    if (rule == null || saved == null || keepsApps) return listOf(this)
    // From what the editor shows: what waits already keeps its countdown.
    val waiting = state.pendingOn(field)?.change as? SetCategoryRule
    val shown = if (waiting != null) waiting.rule?.rule else saved.rule
    val out = state.pendingFor(profileId).map { it.change }.filterIsInstance<SetCategoryApp>()
      .filter { it.category == category }
      .fold(saved.except) { s, c -> if (c.out) s + c.packageName else s - c.packageName }
    fun ruleOnly(r: AppRule) = copy(rule = CategoryRule(r, saved.except), keepsApps = true)
    return buildList {
      if (rule.rule.access == AppRule.Access.LIMITED && saved.rule.access == AppRule.Access.LIMITED) {
        // The limits are set again while the rule waits to change: it stays.
        if (waiting != null) add(ruleOnly(saved.rule))
        addAll(state.limitChanges(saved.rule, rule.rule, field, { SetStay(profileId, it.stayMinutes, category = category, fixed = it.fixedStayMinutes) }, { option, on -> SetLimitOption(profileId, option, on, category = category) }) { amount, value ->
          SetLimit(profileId, amount, value, category = category)
        })
      } else if (shown != rule.rule) {
        add(ruleOnly(rule.rule))
      }
      (rule.except - out).sorted().forEach { addAll(SetCategoryApp(profileId, category, it, out = true).split(state)) }
      (out - rule.except).sorted().forEach { add(SetCategoryApp(profileId, category, it, out = false)) }
    }
  }
}

/**
 * Takes one app out of a category's rule ([out]), so it follows the one for other apps, or puts
 * it back. Loosens when the app ends up less restricted.
 */
@Serializable
@SerialName("category_app")
data class SetCategoryApp(
  override val profileId: String,
  val category: String,
  val packageName: String,
  val out: Boolean,
) : Change {
  override val field get() = FieldKeys.categoryApp(profileId, category, packageName)
  override fun loosens(state: AppState, now: Long): Boolean {
    val p = state.profile(profileId) ?: return false
    val c = p.categoryRules[category] ?: return false
    if (out == packageName in c.except) return false
    return when (p.appRules[packageName]?.access) {
      null -> if (out) AppRules.looser(c.rule, p.otherRule) else AppRules.looser(p.otherRule, c.rule)
      // Its own limits stay, the category's go.
      AppRule.Access.LIMITED -> out && c.rule.access == AppRule.Access.LIMITED
      AppRule.Access.BLOCKED, AppRule.Access.ALLOWED -> false
    }
  }

  // Its use goes with it, also the one that was waiting to go.
  override fun apply(state: AppState) = state.updateProfile(profileId) { it.edited() }
    .let { s -> s.copy(pending = s.pending.filterNot { it.change.field == useField }) }

  override fun cancels(waiting: Change) = waiting.field == field || waiting.field == useField

  override fun split(state: AppState): List<Change> {
    val p = state.profile(profileId) ?: return listOf(this)
    val limited = p.categoryRules[category]?.takeIf { it.rule.access == AppRule.Access.LIMITED && packageName !in it.except }
    val blocked = when (p.appRules[packageName]?.access) {
      null -> p.otherApps == AppAccess.BLOCKED
      AppRule.Access.BLOCKED -> packageName in limited?.stillCounted.orEmpty()
      else -> false
    }
    return if (out && limited != null && blocked) listOf(this) + leavingLimits(p, category, packageName) else listOf(this)
  }

  private val useField get() = FieldKeys.categoryUse(profileId, category, packageName)

  private fun Profile.edited(): Profile {
    val c = categoryRules[category] ?: return this
    val except = if (out) c.except + packageName else c.except - packageName
    return copy(categoryRules = categoryRules + (category to c.copy(except = except, stillCounted = c.stillCounted - packageName)))
  }
}

/**
 * What comes with blocking [pkg], which uses up the limits of [category] in [p]: blocked at once,
 * but the other apps get its share back only after the delay.
 */
private fun leavingLimits(p: Profile, category: String, pkg: String): List<SetCategoryUse> =
  listOf(true, false).map { SetCategoryUse(p.id, category, pkg, counted = it) }

/**
 * Whether an app that doesn't follow a category's limits any more, as it is blocked, still uses
 * them up ([CategoryRule.stillCounted]). Leaving gives its share back to the other apps: it loosens.
 */
@Serializable
@SerialName("category_use")
data class SetCategoryUse(
  override val profileId: String,
  val category: String,
  val packageName: String,
  val counted: Boolean,
) : Change {
  override val field get() = FieldKeys.categoryUse(profileId, category, packageName)
  override fun loosens(state: AppState, now: Long) =
    !counted && state.profile(profileId)?.categoryRules?.get(category)?.stillCounted?.contains(packageName) == true
  override fun apply(state: AppState) = state.updateProfile(profileId) {
    val c = it.categoryRules[category] ?: return@updateProfile it
    val all = if (counted) c.stillCounted + packageName else c.stillCounted - packageName
    it.copy(categoryRules = it.categoryRules + (category to c.copy(stillCounted = all)))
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
    AppRule.Access.LIMITED -> if (r.isEmpty) 0 else 1
    AppRule.Access.ALLOWED -> 0
  }

  /**
   * Whether [pkg] is less restricted in [new] than in [old]. Its own limits and the ones it shares
   * with its category are apart: neither makes up for the other growing or going.
   */
  fun loosens(pkg: String, old: Profile, new: Profile): Boolean {
    val (o, n) = rank(old.ruleFor(pkg)) to rank(new.ruleFor(pkg))
    if (o != 1 || n != 1) return n < o
    fun Profile.shared() = countsToward(pkg)?.let { categoryRules.getValue(it).rule }
    val (ownBefore, ownAfter) = old.appRules[pkg] to new.appRules[pkg]
    val (sharedBefore, sharedAfter) = old.shared() to new.shared()
    return amountsLooser(ownBefore, ownAfter) || amountsLooser(sharedBefore, sharedAfter)
  }

  private fun amountsLooser(old: AppRule?, new: AppRule?): Boolean =
    LimitAmount.entries.any { a -> a.looser(old?.let(a::of), new?.let(a::of)) } ||
      LimitOption.entries.any { o -> old != null && o.isOn(old) && (new == null || o.applies(new) && !o.of(new)) } ||
      old?.breakMinutes != null && new?.breakMinutes != null &&
      (new.longestStay > old.longestStay || old.fixedStayMinutes == null && new.fixedStayMinutes != null)

  /** Whether an app following [new] instead of [old] is less restricted. */
  fun looser(old: AppRule, new: AppRule): Boolean {
    val (o, n) = rank(old) to rank(new)
    if (o == 1 && n == 1) return amountsLooser(old, new)
    return n < o
  }
}

/**
 * Whether the websites in the list are the ones blocked or the ones let through, with the list
 * itself ([sites], null keeps it). The other way round, each website changes on its own ([split]):
 * the ones that were free are blocked at once, the ones that were blocked wait. Every website is
 * blocked meanwhile.
 */
@Serializable
@SerialName("site_mode")
data class SetSiteMode(override val profileId: String, val mode: BlockMode, @property:UsersOwn val sites: Set<String>? = null) : Change {
  override val field get() = FieldKeys.siteMode(profileId)
  override fun loosens(state: AppState, now: Long): Boolean {
    val p = state.profile(profileId) ?: return false
    val new = sites ?: p.sites
    return when {
      p.siteMode != mode -> mode == BlockMode.ONLY_THESE || new.isNotEmpty()
      mode == BlockMode.ONLY_THESE -> !new.containsAll(p.sites)
      else -> !p.sites.containsAll(new)
    }
  }
  override fun apply(state: AppState) = state.updateProfile(profileId) { it.copy(siteMode = mode, sites = sites ?: it.sites) }

  // It holds the whole list, the websites that were waiting included.
  override fun cancels(waiting: Change) = waiting.field == field || waiting is SetSite && waiting.profileId == profileId

  override fun split(state: AppState): List<Change> {
    val p = state.profile(profileId)
    if (p == null || sites == null) return listOf(this)
    // Back to the mode in force, while the other one was waiting.
    if (p.siteMode == mode) return listOf(copy(sites = p.sites)) + ProfileDiff.sites(profileId, p.sites, sites)
    val all = copy(mode = BlockMode.ALL_EXCEPT, sites = emptySet())
    return listOf(all) + if (mode == BlockMode.ALL_EXCEPT) ProfileDiff.sites(profileId, emptySet(), sites) else listOf(this)
  }
}

private fun AppState.waitingSiteMode(profileId: String): SetSiteMode? =
  pending.firstNotNullOfOrNull { p -> (p.change as? SetSiteMode)?.takeIf { it.profileId == profileId && it.sites != null } }

private inline fun AppState.updatePending(f: (Change) -> Change): AppState =
  copy(pending = pending.map { it.copy(change = f(it.change)) })

/** Adds a website to the list or removes it: the list that waits, while its mode does ([SetSiteMode]). */
@Serializable
@SerialName("site")
data class SetSite(override val profileId: String, @property:UsersOwn val domain: String, val listed: Boolean) : Change {
  override val field get() = FieldKeys.site(profileId, domain)
  override fun loosens(state: AppState, now: Long): Boolean {
    val p = state.profile(profileId) ?: return false
    val waiting = state.waitingSiteMode(profileId) ?: return listEntryLoosens(p.siteMode, domain in p.sites, listed)
    return listEntryLoosens(waiting.mode, domain in waiting.sites.orEmpty(), listed)
  }
  override fun apply(state: AppState): AppState {
    fun Set<String>.edited() = if (listed) this + domain else this - domain
    val waiting = state.waitingSiteMode(profileId) ?: return state.updateProfile(profileId) { it.copy(sites = it.sites.edited()) }
    return state.updatePending { if (it == waiting) waiting.copy(sites = waiting.sites.orEmpty().edited()) else it }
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
 * Adds a time of day a profile blocks ([from] = null), removes one ([to] = null) or changes one
 * into another. Loosens when any minute of the week it blocked on its days isn't blocked any
 * more, whatever the lengths: moving 09:00-18:00 to 18:30-18:00 leaves the mornings of the first
 * day uncovered, so it waits. Each time waits on its own.
 */
@Serializable
@SerialName("window")
data class SetWindow(override val profileId: String, val from: TimeWindow?, val to: TimeWindow?) : Change {
  override val field get() = FieldKeys.window(profileId, from ?: to ?: TimeWindow(0, 0))
  override fun loosens(state: AppState, now: Long): Boolean {
    val p = state.profile(profileId) ?: return false
    return !p.alwaysOn && Schedule.coversLess(p, p.copy(windows = p.windows.edited()))
  }
  override fun apply(state: AppState) = state.updateProfile(profileId) { it.copy(windows = it.windows.edited()) }

  private fun List<TimeWindow>.edited(): List<TimeWindow> {
    if (from == to) return this
    val i = if (from == null) -1 else indexOf(from)
    val rest = if (i < 0) this else filterIndexed { j, _ -> j != i }
    val new = if (to == null || to in rest) rest else rest.toMutableList().apply { add(if (i < 0) size else i, to) }
    // A profile always has a time.
    return new.ifEmpty { this }
  }

  override fun replacing(waiting: Change): Change? {
    if (waiting !is SetWindow || waiting.profileId != profileId) return null
    return when {
      waiting.to != null && from == waiting.to -> copy(from = waiting.from)
      // The time being changed or removed is added back (or another window is edited into it): it stays, and the other edit takes its target.
      to != null && to == waiting.from -> copy(to = waiting.to)
      else -> null
    }
  }
}

/**
 * All the times at once: how versions up to 0.2.16 saved a waiting change. Only read from disk,
 * where [withSplitLists] turns it into one [SetWindow] for each time.
 */
@Serializable
@SerialName("windows")
data class SetWindows(override val profileId: String, val windows: List<TimeWindow>) : Change {
  override val field get() = FieldKeys.windows(profileId)
  override fun loosens(state: AppState, now: Long) = true
  override fun apply(state: AppState) =
    if (windows.isEmpty()) state else state.updateProfile(profileId) { it.copy(windows = windows) }
}

/** The profile's emoji. Never weakens protection: immediate. */
@Serializable
@SerialName("emoji")
data class SetEmoji(override val profileId: String, @property:UsersOwn val emoji: String?) : Change {
  override val field get() = FieldKeys.emoji(profileId)
  override fun loosens(state: AppState, now: Long) = false
  override fun apply(state: AppState) = state.updateProfile(profileId) { it.copy(emoji = emoji) }
}

/**
 * Adds ([on]) or removes one of a profile's places (#24). No places blocks everywhere
 * (tightens). Otherwise it loosens when the area where the profile blocks gets smaller: with
 * [PlaceMode.BLOCK_HERE] a place removed, with [PlaceMode.BLOCK_EVERYWHERE_BUT_HERE] one added.
 * Each place waits on its own. Its center and radius change with [EditPlace]. While their mode
 * waits ([SetPlaceMode]), it changes the places that wait with it.
 */
@Serializable
@SerialName("place")
data class SetPlace(override val profileId: String, val place: Place, val on: Boolean) : Change {
  override val field get() = FieldKeys.place(profileId, place.identity())
  override fun loosens(state: AppState, now: Long): Boolean {
    val p = state.profile(profileId) ?: return false
    val waiting = state.waitingPlaceMode(profileId)
    val old = waiting?.places ?: p.places
    val new = old.edited()
    if (new.isEmpty()) return false
    if (old.isEmpty()) return true // restricting to places blocks less
    return placesLoosen(old, new, waiting?.mode ?: p.placeMode)
  }
  override fun apply(state: AppState): AppState {
    val waiting = state.waitingPlaceMode(profileId) ?: return state.updateProfile(profileId) { it.copy(places = it.places.edited()) }
    val edited = waiting.places.orEmpty().edited()
    val saved = state.profile(profileId)
    if (edited.isEmpty() && saved != null && saved.placeMode == waiting.mode && saved.places.isEmpty()) {
      return state.copy(pending = state.pending.filterNot { it.change == waiting })
    }
    return state.updatePending { if (it == waiting) waiting.copy(places = edited) else it }
  }

  private fun List<Place>.edited() = when {
    !on -> filterNot { it.identity() == place.identity() }
    any { it.identity() == place.identity() } -> this
    else -> this + place
  }
}

/**
 * Whether a profile blocks in its places or everywhere else (#24), with the places themselves
 * ([places], null keeps them). Without places it changes nothing. The other way round, it blocks at
 * once where it didn't, and stops where it did after the delay ([split]): everywhere meanwhile.
 */
@Serializable
@SerialName("place_mode")
data class SetPlaceMode(override val profileId: String, val mode: PlaceMode, val places: List<Place>? = null) : Change {
  override val field get() = FieldKeys.placeMode(profileId)
  override fun loosens(state: AppState, now: Long): Boolean {
    val p = state.profile(profileId) ?: return false
    val new = places ?: p.places
    return when {
      new.isEmpty() -> false
      p.places.isEmpty() || p.placeMode != mode -> true
      else -> placesLoosen(p.places, new, mode)
    }
  }
  override fun apply(state: AppState) = state.updateProfile(profileId) { it.copy(placeMode = mode, places = places ?: it.places) }

  // It holds all the places, the ones that were waiting included.
  override fun cancels(waiting: Change) =
    waiting.field == field || places != null && waiting is SetPlace && waiting.profileId == profileId

  override fun split(state: AppState): List<Change> {
    val p = state.profile(profileId)
    if (p == null || places.isNullOrEmpty()) return listOf(this)
    // Back to the mode in force, while the other one was waiting.
    if (p.placeMode == mode && p.places.isNotEmpty()) {
      return listOf(copy(places = p.places)) + ProfileDiff.places(profileId, p.places, places, mode, mode)
    }
    return listOf(copy(places = emptyList()), this)
  }
}

private fun AppState.waitingPlaceMode(profileId: String): SetPlaceMode? =
  pending.firstNotNullOfOrNull { p -> (p.change as? SetPlaceMode)?.takeIf { it.profileId == profileId && it.places != null } }

/**
 * All the places and their mode at once: how versions up to 0.2.16 saved a waiting change. Only
 * read from disk, where [withSplitLists] turns it into [SetPlace] and [SetPlaceMode].
 */
@Serializable
@SerialName("places")
data class SetPlaces(
  override val profileId: String,
  val places: List<Place>,
  val mode: PlaceMode = PlaceMode.BLOCK_HERE,
) : Change {
  override val field get() = FieldKeys.place(profileId)
  override fun loosens(state: AppState, now: Long) = true
  override fun apply(state: AppState) = state.updateProfile(profileId) { it.copy(places = places, placeMode = mode) }
}

/**
 * Splits the waiting changes of older versions that held a whole list (times, places, the apps of
 * a category or of Dumbphone mode) or both limits of a rule, each part with the same countdown.
 */
internal fun AppState.withSplitLists(): AppState {
  if (pending.isEmpty()) return this
  // Nothing waiting: each part is worked out from what is in force.
  val inForce = copy(pending = emptyList())
  return copy(
    pending = pending.flatMap { p ->
      val old = p.change.profileId?.let(::profile)
      val parts = when (val c = p.change) {
        is SetWindows -> old?.let { ProfileDiff.windows(it.id, it.windows, c.windows) }.orEmpty()
        is SetPlaces -> old?.let { ProfileDiff.places(it.id, it.places, c.places, it.placeMode, c.mode) }.orEmpty()
        is SetAppRule, is SetCategoryRule -> c.split(inForce).takeIf { it != listOf(c) } ?: return@flatMap listOf(p)
        is SetDumbphoneAllowedApps -> {
          val before = settings.dumbphone.allowedApps ?: quickBlock?.allowed
          if (c.allowed == null || before == null) return@flatMap listOf(p)
          (c.allowed - before).map { SetDumbphoneApp(it, true, before) } +
            (settings.dumbphone.allowedApps.orEmpty() - c.allowed).map { SetDumbphoneApp(it, false, before) }
        }
        else -> return@flatMap listOf(p)
      }
      parts.mapIndexed { i, part -> p.copy(id = "${p.id}-$i", change = part) }
    },
  )
}

/**
 * Renames a shared place across every profile (and pending place edit) that references it (#79).
 * Renaming never weakens protection, so it is always immediate. Duplicate names across distinct
 * places are rejected.
 */
@Serializable
@SerialName("rename_place")
data class RenamePlace(val placeIdentity: String, @property:UsersOwn val label: String) : Change {
  override val field get() = FieldKeys.renamePlace(placeIdentity)
  override fun loosens(state: AppState, now: Long) = false
  override fun apply(state: AppState): AppState {
    val trimmed = label.trim()
    if (trimmed.isEmpty() || state.isPlaceNameTaken(trimmed, excludeIdentity = placeIdentity)) return state
    fun Place.renamed() = if (identity() == placeIdentity) copy(label = trimmed) else this
    return state.copy(
      profiles = state.profiles.map { p ->
        if (p.places.any { it.identity() == placeIdentity }) p.copy(places = p.places.map { it.renamed() }) else p
      },
      pending = state.pending.map { pc ->
        val ch = pc.change
        when (ch) {
          is SetPlace -> pc.copy(change = ch.copy(place = ch.place.renamed()))
          is SetPlaceMode -> pc.copy(change = ch.copy(places = ch.places?.map { it.renamed() }))
          else -> pc
        }
      },
    )
  }
}

private fun Place.coveredBy(places: List<Place>) = places.any { it.sameCenter(this) && it.radiusMeters >= radiusMeters }

/** Whether going from [old] to [new] places, both in [mode], blocks in less space. */
private fun placesLoosen(old: List<Place>, new: List<Place>, mode: PlaceMode): Boolean = when (mode) {
  PlaceMode.BLOCK_HERE -> old.any { !it.coveredBy(new) }
  PlaceMode.BLOCK_EVERYWHERE_BUT_HERE -> new.any { !it.coveredBy(old) }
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

  // The places and the mode still waiting count too: they must not become looser than what has been waiting.
  override fun loosens(state: AppState, now: Long): Boolean = state.profiles.any { p ->
    val waiting = state.pendingFor(p.id).map { it.change }
    val mode = state.waitingPlaceMode(p.id)
    val places = p.places + mode?.places.orEmpty() + waiting.filterIsInstance<SetPlace>().filter { it.on }.map { it.place }
    val modes = if (mode != null) listOf(mode.mode) else waiting.filterIsInstance<SetPlaceMode>().map { it.mode } + p.placeMode
    p.enabled && modes.any { placesLoosen(places, places.edited(), it) }
  }

  override fun apply(state: AppState) = state.copy(
    profiles = state.profiles.map { it.copy(places = it.places.edited()) },
    pending = state.pending.map { p ->
      val ch = p.change
      when (ch) {
        is SetPlace -> p.copy(change = ch.copy(place = listOf(ch.place).edited().single()))
        is SetPlaceMode -> p.copy(change = ch.copy(places = ch.places?.edited()))
        else -> p
      }
    },
  )
}

/** The options a profile can turn on: `Do Not Disturb` on its own page, the others on Apps. */
@Serializable
enum class ProfileOption {
  BLOCK_NEW_APPS,
  PAUSE_PLAYBACK,
  HIDE_NOTIFICATIONS,
  DO_NOT_DISTURB,
}

@Serializable
@SerialName("option")
data class SetOption(override val profileId: String, val option: ProfileOption, val on: Boolean) : Change {
  override val field get() = FieldKeys.option(profileId, option)
  override fun loosens(state: AppState, now: Long): Boolean =
    !on && state.profile(profileId)?.options?.get(option) == true
  override fun apply(state: AppState) = state.updateProfile(profileId) { it.copy(options = it.options.with(option, on)) }
}

/** Blocks a section of an app ([AppSection.id]) or stops blocking it. Its exceptions go with it. */
@Serializable
@SerialName("section")
data class SetSection(override val profileId: String, val section: String, val on: Boolean) : Change {
  override val field get() = FieldKeys.section(profileId, section)
  override fun loosens(state: AppState, now: Long): Boolean =
    !on && state.profile(profileId)?.sections?.containsKey(section) == true
  override fun apply(state: AppState) = state.updateProfile(profileId) { it.copy(sections = it.sections.with(section, on)) }
}

/**
 * Adds a [CustomSection], changes it, or removes it (null). One that is being tried goes at once:
 * nobody relies on it yet.
 */
@Serializable
@SerialName("custom_section")
data class SetCustomSection(override val profileId: String, val sectionId: String, val section: CustomSection?) : Change {
  override val field get() = FieldKeys.customSection(profileId, sectionId)
  override fun loosens(state: AppState, now: Long): Boolean {
    val was = state.profile(profileId)?.customSections?.find { it.id == sectionId } ?: return false
    if (was.isTest) return false
    return section == null || section.isTest || !section.hidesSameAs(was)
  }
  override fun apply(state: AppState) = state.updateProfile(profileId) { p ->
    val list = p.customSections
    p.copy(
      customSections = when {
        section == null -> list.filterNot { it.id == sectionId }
        list.any { it.id == sectionId } -> list.map { if (it.id == sectionId) section else it }
        else -> list + section
      },
    )
  }
}

/** Leaves a part of a blocked section available ([SectionException.id]), or blocks that too. */
@Serializable
@SerialName("section_exception")
data class SetSectionException(
  override val profileId: String,
  val section: String,
  val exception: String,
  val on: Boolean,
) : Change {
  override val field get() = FieldKeys.sectionException(profileId, section, exception)
  override fun loosens(state: AppState, now: Long): Boolean {
    val rule = state.profile(profileId)?.sections?.get(section) ?: return false
    return on && exception !in rule.exceptions
  }
  override fun apply(state: AppState) =
    state.updateProfile(profileId) { it.copy(sections = it.sections.withException(section, exception, on)) }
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
 * Allows one app during Dumbphone mode or blocks it again, also in the session that runs. Loosens
 * only while one runs. [defaults] are the apps allowed until some were chosen.
 */
@Serializable
@SerialName("quick_app")
data class SetDumbphoneApp(val packageName: String, val allowed: Boolean, val defaults: Set<String>) : Change {
  override val field get() = FieldKeys.dumbphoneApp(packageName)
  override fun loosens(state: AppState, now: Long): Boolean {
    val active = state.activeQuickBlock(now) ?: return false
    return allowed && packageName !in active.allowed
  }
  override fun apply(state: AppState): AppState {
    fun Set<String>.edited() = if (allowed) this + packageName else this - packageName
    return state.updateSettings { s ->
      s.copy(dumbphone = s.dumbphone.copy(allowedApps = (s.dumbphone.allowedApps ?: defaults).edited()))
    }.let { it.copy(quickBlock = it.quickBlock?.copy(allowed = it.quickBlock.allowed.edited())) }
  }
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

/** Keeping the time left pill on screen is stricter (immediate); turning it off waits for Time Delay. */
@Serializable
@SerialName("time_pill")
data class SetTimePill(val kind: TimePill, val on: Boolean) : Change {
  override val field get() = FieldKeys.timePill(kind)
  override fun loosens(state: AppState, now: Long) = !on && kind in state.settings.persistentPill
  override fun apply(state: AppState) =
    state.updateSettings { s -> s.copy(persistentPill = if (on) s.persistentPill + kind else s.persistentPill - kind) }
}

/** Like [SetTimePill]: turning the time used pill on is immediate, turning it off waits. */
@Serializable
@SerialName("used_pill")
data class SetUsedPill(val on: Boolean) : Change {
  override val field get() = FieldKeys.USED_PILL
  override fun loosens(state: AppState, now: Long) = !on && state.settings.usedPill
  override fun apply(state: AppState) = state.updateSettings { it.copy(usedPill = on) }
}

/** Moving the start of the day either way can reset today's counters, so any change waits. */
@Serializable
@SerialName("day_start")
data class SetDayStart(val minute: Int) : Change {
  override val field get() = FieldKeys.DAY_START
  override fun loosens(state: AppState, now: Long) = minute != state.settings.dayStartMinute
  override fun apply(state: AppState) = state.updateSettings { it.copy(dayStartMinute = minute) }
}

/**
 * Excludes [packageName] from Statistics and daily Screen time limits (and from being blocked when
 * Screen time runs out). Excluding always waits for the Time Delay so stats and limits cannot be
 * hidden on impulse; counting an app again is always immediate.
 */
@Serializable
@SerialName("screen_time_excluded")
data class SetScreenTimeExcluded(val packageName: String, val excluded: Boolean) : Change {
  override val field get() = FieldKeys.screenTimeExcluded(packageName)
  override fun loosens(state: AppState, now: Long): Boolean =
    excluded && packageName !in state.settings.excludedFromScreenTime
  override fun apply(state: AppState) = state.updateSettings { s ->
    s.copy(
      excludedFromScreenTime = if (excluded) s.excludedFromScreenTime + packageName else s.excludedFromScreenTime - packageName,
    )
  }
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

/** Removes blocked apps from Recents when opened. Turning it on tightens; turning it off waits. */
@Serializable
@SerialName("clear_from_recents")
data class SetClearFromRecents(val on: Boolean) : Change {
  override val field get() = FieldKeys.CLEAR_FROM_RECENTS
  override fun loosens(state: AppState, now: Long) = !on && state.settings.clearFromRecents
  override fun apply(state: AppState) = state.updateSettings { it.copy(clearFromRecents = on) }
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
