package io.github.teoang.haltnow.core

import io.github.teoang.haltnow.core.sections.with
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** What happens to the apps without a rule of their own. Allowing them loosens. */
@Serializable
@SerialName("other_apps")
data class SetOtherApps(override val profileId: String, val access: AppAccess) : ProfileChange {
  override val shownWhileWaiting get() = true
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
data class SetAppRule(override val profileId: String, val packageName: String, val rule: AppRule?) : ProfileChange {
  override val shownWhileWaiting get() = true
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

/** Edits one part of the rule of a limited app or category. Each part waits on its own. */
sealed interface RuleChange : ProfileChange {
  override val shownWhileWaiting get() = true

  /** The app or the category the rule is for: one of the two. */
  val packageName: String?
  val category: String?

  fun edit(rule: AppRule): AppRule

  /** The field of the whole rule. */
  val ruleField: String get() =
    category?.let { FieldKeys.categoryRule(profileId, it) } ?: FieldKeys.appRule(profileId, packageName.orEmpty())

  /** Nothing to do once the app isn't limited any more; and a limited one always has an amount. */
  private fun edited(rule: AppRule) =
    if (rule.access != AppRule.Access.LIMITED) rule else edit(rule).takeUnless { it.isEmpty } ?: rule

  override fun loosens(state: AppState, now: Long): Boolean {
    val p = state.profile(profileId) ?: return false
    val old = (if (category != null) p.categoryRules[category]?.rule else p.appRules[packageName]) ?: return false
    return AppRules.looser(old, edited(old))
  }

  override fun apply(state: AppState) = state.updateProfile(profileId) { p ->
    p.copy(
      appRules = p.appRules.mapValues { (pkg, r) -> if (category == null && pkg == packageName) edited(r) else r },
      categoryRules = p.categoryRules.mapValues { (cat, c) -> if (cat == category) c.copy(rule = edited(c.rule)) else c },
    )
  }
}

/** Whether this sets a part of the rule at [ruleField], which setting the whole rule replaces. */
private fun Change.isPartOf(ruleField: String) = this is RuleChange && this.ruleField == ruleField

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
  override val packageName: String? = null,
  override val category: String? = null,
  /** The time of every use, null to ask each time. */
  val fixed: Int? = null,
) : RuleChange {
  override val field get() = FieldKeys.stay(ruleField)
  override fun edit(rule: AppRule) = rule.copy(stayMinutes = minutes, fixedStayMinutes = fixed)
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
  override val packageName: String? = null,
  override val category: String? = null,
) : RuleChange {
  override val field get() = FieldKeys.limit(ruleField, amount)
  override fun edit(rule: AppRule) = amount.set(rule, value)
}

/** Turns one [option] of a limited app or category on or off. Off loosens, and waits on its own. */
@Serializable
@SerialName("limit_option")
data class SetLimitOption(
  override val profileId: String,
  val option: LimitOption,
  val on: Boolean,
  override val packageName: String? = null,
  override val category: String? = null,
) : RuleChange {
  override val field get() = FieldKeys.limitOption(ruleField, option)
  override fun edit(rule: AppRule) = option.set(rule, on)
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
) : ProfileChange {
  override val shownWhileWaiting get() = true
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
) : ProfileChange {
  override val shownWhileWaiting get() = true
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
) : ProfileChange {
  override val shownWhileWaiting get() = true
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
data class SetScreenTime(override val profileId: String, val minutes: Int?) : ProfileChange {
  override val shownWhileWaiting get() = true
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
