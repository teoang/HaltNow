package io.github.teoang.haltnow.core

/**
 * Everything that decides what is blocked at one moment. While it stays equal the same things are
 * blocked, so whoever acts on a block (closing apps, Do Not Disturb, notifications, playback)
 * needs to look again only when it changes.
 */
data class BlockingNow(
  val state: AppState,
  /** Ids of the profiles that are on, in their schedule and place, and not paused. */
  val active: Set<String>,
  /** Per active profile, the ids of the daily limits used up and of the breaks going on. */
  val spent: Map<String, Set<String>>,
  val quickBlock: Boolean,
  val emergency: Boolean,
  /** Targets unblocked right now: starting or ending an unblock changes what is blocked. */
  val unblocked: Set<String>,
  val categories: Map<String, String>,
) {
  companion object {
    fun of(state: AppState, c: Conditions): BlockingNow {
      val active = state.profiles.filter { BlockEngine.isActive(it, state, c) }
      val day = Schedule.dayKey(c.time, state.settings.dayStartMinute).toString()
      return BlockingNow(
        state = state,
        active = active.mapTo(HashSet()) { it.id },
        spent = active.filter { it.hasLimits() }.associate { p ->
          val usage = c.usage.usage(p.id, day)
          p.id to buildSet {
            for (l in p.dailyLimits()) {
              if (l.kind == LimitKind.OPENS_PER_CATEGORY) {
                val count = usage.opensByApp.entries.sumOf { (k, n) -> if (p.countsToward(k) == l.category) n else 0 }
                if (count >= l.amount) {
                  add(l.id)
                  if (count == l.amount) {
                    for (pkg in usage.activeOpens) if (p.countsToward(pkg) == l.category) add("${l.id}/$pkg")
                  }
                }
              } else if (BlockEngine.isSpent(l, p, usage)) {
                add(l.id)
              }
            }
            for ((key, s) in c.usage.sessions) {
              if (key.startsWith("${p.id}/") && (s.blockedUntil ?: 0) > c.now) add(key)
            }
          }
        },
        quickBlock = state.activeQuickBlock(c.now) != null,
        emergency = state.inEmergency(c.now),
        unblocked = state.unblocked.filterValues { it.covers(c.now) }.keys,
        categories = Categories.byPackage,
      )
    }

    /**
     * Remaining time of each active limit kind running down for [inUse], ignoring temporarily
     * unblocked apps.
     */
    fun nextLimitsByKind(state: AppState, c: Conditions, inUse: Set<String>): Map<TimePill, Long> {
      val tracked = inUse.filterNotTo(HashSet()) { state.isUnblocked(UnblockTarget.app(it), c.now) }
      if (tracked.isEmpty()) return emptyMap()
      val day = Schedule.dayKey(c.time, state.settings.dayStartMinute).toString()
      val out = LinkedHashMap<TimePill, Long>()
      fun record(kind: TimePill, left: Long) {
        if (left <= 0) return
        val cur = out[kind]
        if (cur == null || left < cur) out[kind] = left
      }
      for (pkg in tracked) Openings.leftMs(state, pkg, c)?.let { record(TimePill.CHOSEN_STAYS, it) }
      for (p in state.profiles) {
        if (!p.hasLimits() || !BlockEngine.isActive(p, state, c)) continue
        val usage = c.usage.usage(p.id, day)
        for (l in p.dailyLimits()) {
          when (l.kind) {
            LimitKind.MINUTES_PER_APP -> if (l.packageName in tracked) {
              record(TimePill.DAILY_LIMITS, l.amount * MINUTE_MS - (usage.msByApp[l.packageName] ?: 0L))
            }
            LimitKind.MINUTES_PER_CATEGORY -> if (tracked.any { p.countsToward(it) == l.category }) {
              record(TimePill.DAILY_LIMITS, l.amount * MINUTE_MS - (usage.msByCategory[l.category] ?: 0L))
            }
            LimitKind.MINUTES_ALL_APPS -> if (tracked.any { it !in state.settings.excludedFromScreenTime }) {
              record(TimePill.SCREEN_TIME, l.amount * MINUTE_MS - usage.totalMs)
            }
            LimitKind.OPENS_PER_APP, LimitKind.OPENS_PER_CATEGORY -> Unit
          }
        }
      }
      return out
    }

    /**
     * How long until the first time limit, or time chosen when opening, runs out if the apps [inUse]
     * stay on screen, or null if none is running down.
     */
    fun nextLimitIn(state: AppState, c: Conditions, inUse: Set<String>): Long? =
      nextLimitsByKind(state, c, inUse).values.minOrNull()

    /**
     * Remaining time to display in the countdown pill for [inUse], or null when no pill should be
     * shown yet (more than a minute left and none of the active limit kinds is persistent).
     */
    fun pillLeftIn(state: AppState, c: Conditions, inUse: Set<String>): Long? {
      val byKind = nextLimitsByKind(state, c, inUse)
      val soonest = byKind.values.minOrNull() ?: return null
      return soonest.takeIf { it <= MINUTE_MS || byKind.keys.any { k -> k in state.settings.persistentPill } }
    }
  }
}
