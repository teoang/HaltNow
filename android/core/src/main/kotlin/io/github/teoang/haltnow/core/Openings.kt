package io.github.teoang.haltnow.core

import kotlinx.serialization.Serializable

/**
 * The [minutes] chosen when an app was opened, counted from [startMs] of use on [day]. Used up, the
 * app is blocked until [blockedUntil].
 */
@Serializable
data class UseSession(val minutes: Int, val day: String, val startMs: Long, val blockedUntil: Long? = null)

/** HaltNow's waiting screen covered [pkg] from [start] to [end], null while it still does. [opened]: the app was then used. */
@Serializable
data class Wait(val pkg: String, val start: Long, val end: Long? = null, val opened: Boolean = false)

/**
 * What to go through before using an app: [pauseSeconds] to wait, then how long to use it, among
 * [choices] in minutes (none: nothing to ask). [breakMinutes] is the block that follows, and
 * [leftMs] what is left of the time chosen before.
 */
data class Opening(val pauseSeconds: Int, val choices: List<Int>, val breakMinutes: Int?, val leftMs: Long?)

/**
 * `Pause before opening` and `Time per use`, two options of a limited app or category. The apps of
 * a category share the time chosen, like its limits.
 */
object Openings {
  /** As [AppRule.breakMinutes]: until the daily limits start again. */
  const val UNTIL_TOMORROW = MINUTES_PER_DAY

  /** The limited rules [pkg] follows in [p], its own and its category's, by the key of their session. */
  internal fun rules(p: Profile, pkg: String): Map<String, AppRule> = buildMap {
    if (p.ruleFor(pkg).access != AppRule.Access.LIMITED) return@buildMap
    p.appRules[pkg]?.let { put(appKey(p, pkg), it) }
    p.countsToward(pkg)?.let { put(categoryKey(p, it), p.categoryRules.getValue(it).rule) }
  }

  internal fun appKey(p: Profile, pkg: String) = "${p.id}/app/$pkg"
  private fun categoryKey(p: Profile, category: String) = "${p.id}/cat/$category"

  /** Every limited rule of [p] with a time per use, asked or fixed, with the use it counts today. */
  private fun asking(p: Profile, usage: ProfileUsage): Map<String, Pair<AppRule, Long>> = buildMap {
    fun asks(r: AppRule) = r.access == AppRule.Access.LIMITED && r.breakMinutes != null
    for ((pkg, r) in p.appRules) if (asks(r)) put(appKey(p, pkg), r to (usage.msByApp[pkg] ?: 0L))
    for ((cat, c) in p.categoryRules) if (asks(c.rule)) put(categoryKey(p, cat), c.rule to (usage.msByCategory[cat] ?: 0L))
  }

  internal fun day(state: AppState, c: Conditions) = Schedule.dayKey(c.time, state.settings.dayStartMinute).toString()

  private fun left(s: UseSession, usage: ProfileUsage, usedMs: Long): Long =
    s.minutes * MINUTE_MS - (usedMs - if (s.day == usage.day) s.startMs else 0L)

  /** The profiles whose rules hold for [pkg] now. */
  internal fun active(state: AppState, pkg: String, c: Conditions) =
    if (state.isUnblocked(UnblockTarget.app(pkg), c.now)) emptyList() else state.profiles.filter { BlockEngine.isActive(it, state, c) }

  internal fun isActiveSession(s: UseSession, today: String, now: Long): Boolean =
    if (s.blockedUntil != null) s.blockedUntil > now else s.day == today

  /** What [pkg] asks now, or null if it just opens. Whether it is blocked comes first: see [BlockEngine]. */
  fun of(state: AppState, pkg: String, c: Conditions): Opening? {
    val rules = active(state, pkg, c).flatMap { rules(it, pkg).entries }
    val dayStart = UsageFromEvents.dayStart(state, c.now, c.zone)
    val waited = c.usage.waits.filter { it.opened && (it.end ?: c.now) >= dayStart }.map { it.pkg }
    val pause = active(state, pkg, c).flatMap { p -> pauses(p, pkg, waited) }.maxOrNull() ?: return null
    val breaks = rules.filter { it.value.breakMinutes != null }
    val today = day(state, c)
    // Asked by an app and its category: the times of the one that gives less.
    val stay = breaks.filter { it.value.fixedStayMinutes == null }.filter { c.usage.sessions[it.key]?.let { s -> isActiveSession(s, today, c.now) } != true }
      .map { it.value.stayMinutes }.minByOrNull { it.max() }
    if (pause == 0 && stay == null) return null
    val most = BlockingNow.nextLimitIn(state, c, setOf(pkg))?.let { ((it + MINUTE_MS - 1) / MINUTE_MS).toInt() } ?: Int.MAX_VALUE
    val choices = if (stay == null) emptyList() else stay.filter { it < most } + listOfNotNull(most.takeIf { it <= stay.max() })
    return Opening(pause, choices, breaks.maxOfOrNull { it.value.breakMinutes!! }, leftMs(state, pkg, c))
  }

  /**
   * The seconds each rule makes [pkg] wait. With `Longer each open` every wait gone through today adds
   * [LONGER_PAUSE_SECONDS]: [waited] has its app. Giving up doesn't, and neither does coming back without a wait.
   */
  private fun pauses(p: Profile, pkg: String, waited: List<String>): List<Int> = buildList {
    if (p.ruleFor(pkg).access != AppRule.Access.LIMITED) return@buildList
    fun add(r: AppRule, isShared: (String) -> Boolean) {
      val wait = r.pauseSeconds ?: 0
      add(if (r.longerPause) minOf(wait + waited.count(isShared) * LONGER_PAUSE_SECONDS, MAX_PAUSE_SECONDS) else wait)
    }
    p.appRules[pkg]?.let { r -> add(r) { it == pkg } }
    p.countsToward(pkg)?.let { cat -> add(p.categoryRules.getValue(cat).rule) { p.countsToward(it) == cat } }
  }

  /** Whether [pkg], now in use, has a fixed time that isn't running yet: nothing asks for it, so it starts by itself. */
  fun startsByItself(state: AppState, pkg: String, c: Conditions): Boolean {
    val today = day(state, c)
    return active(state, pkg, c).flatMap { rules(it, pkg).entries }.any { (key, r) ->
      r.breakMinutes != null && r.fixedStayMinutes != null && c.usage.sessions[key]?.let { isActiveSession(it, today, c.now) } != true
    }
  }

  /**
   * The next free time after [value] in [stay], going [by] 1 or -1, or null at the end: the times
   * stay different, so it goes past another one.
   */
  fun nextStay(stay: List<Int>, value: Int, by: Int): Int? =
    generateSequence(value + by) { it + by }.takeWhile { it in 1..MAX_STAY_MINUTES }.firstOrNull { it !in stay }

  /** What is left of the time chosen for [pkg], or null if none is running. */
  fun leftMs(state: AppState, pkg: String, c: Conditions): Long? = active(state, pkg, c).mapNotNull { p ->
    val usage = c.usage.usage(p.id, day(state, c))
    val asking = asking(p, usage)
    rules(p, pkg).keys.mapNotNull { key ->
      val used = asking[key]?.second ?: return@mapNotNull null
      c.usage.sessions[key]?.takeIf { it.blockedUntil == null && it.day == usage.day }?.let { left(it, usage, used) }
    }.minOrNull()
  }.minOrNull()

  /**
   * [minutes] chosen for [pkg], from the use counted up to now, and the fixed times: with null, only
   * those. A time still running goes on.
   */
  fun start(state: AppState, pkg: String, minutes: Int?, c: Conditions): UsageLedger {
    val today = day(state, c)
    val new = active(state, pkg, c).flatMap { p ->
      val usage = c.usage.usage(p.id, today)
      val asking = asking(p, usage)
      rules(p, pkg).keys.mapNotNull { key ->
        val (rule, used) = asking[key] ?: return@mapNotNull null
        (rule.fixedStayMinutes ?: minutes)?.let { key to UseSession(it, usage.day, used) }
      }
    }.toMap()
    val kept = c.usage.sessions.filterValues { isActiveSession(it, today, c.now) }
    return c.usage.copy(sessions = new + kept)
  }

  /**
   * The sessions at [c]: the ones used up start their block, and the ones whose block is over are
   * gone, with those of rules that don't ask any more or of profiles that are turned off.
   * Temporary inactivity (Emergency mode, Pause, Vacation mode, place, or schedule gap) keeps
   * active breaks and today's stay sessions intact so they cannot be bypassed.
   */
  fun update(state: AppState, c: Conditions): Map<String, UseSession> {
    if (c.usage.sessions.isEmpty()) return emptyMap()
    val out = HashMap<String, UseSession>()
    for (p in state.profiles) {
      if (!p.enabled) continue
      val usage = c.usage.usage(p.id, day(state, c))
      for ((key, asked) in asking(p, usage)) {
        val s = c.usage.sessions[key] ?: continue
        val (rule, used) = asked
        when {
          s.blockedUntil != null -> if (s.blockedUntil > c.now) out[key] = s
          s.day != usage.day -> Unit
          left(s, usage, used) > 0 -> out[key] = s
          else -> out[key] = s.copy(blockedUntil = blockEnd(state, rule.breakMinutes!!, c))
        }
      }
    }
    return out
  }

  private fun blockEnd(state: AppState, minutes: Int, c: Conditions): Long =
    if (minutes >= UNTIL_TOMORROW) Schedule.nextDayStart(c.now, state.settings.dayStartMinute, c.zone) else c.now + minutes * MINUTE_MS
}
