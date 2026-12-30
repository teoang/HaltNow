package io.github.teoang.haltnow.core

/**
 * `Count background playback`: what an app plays counts for its time limits with the screen off and
 * in other apps too, and is paused when one of them ends.
 */
object Playback {

  /** The rules in force that count what [pkg] plays, by the key of their session. */
  private fun counting(state: AppState, pkg: String, c: Conditions): List<Triple<Profile, String, AppRule>> =
    Openings.active(state, pkg, c).flatMap { p ->
      Openings.rules(p, pkg).filterValues(LimitOption.COUNT_PLAYBACK::isOn).map { (key, r) -> Triple(p, key, r) }
    }

  /** Whether what [pkg] plays has to be recorded: a profile not in force now can be at the next moment. */
  fun isCounted(state: AppState, pkg: String): Boolean = state.profiles.any { p ->
    p.enabled && Openings.rules(p, pkg).values.any(LimitOption.COUNT_PLAYBACK::isOn)
  }

  /** [playing] go on up to [now]. The ones that weren't [before] start now. */
  fun record(plays: List<Play>, before: Set<String>, playing: Set<String>, now: Long): List<Play> {
    val last = before.mapNotNull { pkg -> plays.indexOfLast { it.pkg == pkg }.takeIf { it >= 0 } }.toSet()
    return plays.mapIndexed { i, p -> if (i in last && now > p.end) p.copy(end = now) else p } +
      (playing - before).map { Play(it, now, now) }
  }

  /**
   * Whether [pkg] can't play now: a time limit that counts it is used up, or it has to ask how long
   * first, which it does when it's opened.
   */
  fun mustPause(state: AppState, pkg: String, c: Conditions): Boolean {
    val today = Openings.day(state, c)
    return counting(state, pkg, c).any { (p, key, r) ->
      val session = c.usage.sessions[key]?.takeIf { Openings.isActiveSession(it, today, c.now) }
      session?.blockedUntil != null || r.breakMinutes != null && r.fixedStayMinutes == null && session == null ||
        r.minutes != null && used(p, pkg, key, c.usage.usage(p.id, today)) >= r.minutes * MINUTE_MS
    }
  }

  /** How long [pkg] can still play, or null if nothing it plays counts for is running down. */
  fun leftMs(state: AppState, pkg: String, c: Conditions): Long? {
    val today = Openings.day(state, c)
    return counting(state, pkg, c).flatMap { (p, key, r) ->
      val used = used(p, pkg, key, c.usage.usage(p.id, today))
      val session = c.usage.sessions[key]?.takeIf { it.blockedUntil == null && it.day == today }
      listOfNotNull(r.minutes?.let { it * MINUTE_MS - used }, session?.let { it.minutes * MINUTE_MS - (used - it.startMs) })
    }.filter { it > 0 }.minOrNull()
  }

  private fun used(p: Profile, pkg: String, key: String, usage: ProfileUsage): Long =
    (if (key == Openings.appKey(p, pkg)) usage.msByApp[pkg] else p.countsToward(pkg)?.let(usage.msByCategory::get)) ?: 0L
}
