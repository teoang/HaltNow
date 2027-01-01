package io.github.teoang.haltnow.core

const val DEFAULT_CHECK_IN_MINUTES = 10
const val MIN_CHECK_IN_MINUTES = 5
const val MAX_CHECK_IN_MINUTES = 60

/**
 * `Check in`: asks whether the user still wants to be in an app after using it for a while without a
 * stop. Here are the uses going on and when each is asked about. Times are milliseconds since the
 * phone was turned on.
 */
data class CheckIns(
  private val uses: Map<String, Use> = emptyMap(),
  /** Nothing is asked before then: just asked, or not a good moment. */
  private val notBefore: Long = 0,
) {
  /**
   * One app used without a stop: for [usedMs] up to [since], and since then if it is [onScreen].
   * [keptAt]: how long it had been used when the user last chose to keep going.
   */
  data class Use(val usedMs: Long, val since: Long, val onScreen: Boolean, val keptAt: Long? = null) {
    fun used(at: Long) = usedMs + if (onScreen) at - since else 0L

    /** How long it has to be used before asking, the first time after [minutes]. */
    fun nextAt(minutes: Int) = keptAt?.let { it + maxOf(minutes, KEEP_GOING_MINUTES) * MINUTE_MS } ?: (minutes * MINUTE_MS)
  }

  /** The apps in use are now [inUse]. Coming back soon from somewhere else is still the same use. */
  fun seen(inUse: Set<String>, at: Long): CheckIns {
    if (inUse.isEmpty() && uses.isEmpty()) return this
    val going = uses.filterValues { it.onScreen || at - it.since <= AWAY_MS }
    val next = going.mapValues { (pkg, u) ->
      if (u.onScreen == (pkg in inUse)) u else Use(u.used(at), at, onScreen = pkg in inUse, u.keptAt)
    }
    return copy(uses = next + (inUse - next.keys).associateWith { Use(0, at, onScreen = true) })
  }

  /** In how long to ask about the first app on screen, or null if none is to be. [minutes]: after how many, null for never. */
  fun nextIn(at: Long, minutes: (String) -> Int?): Long? =
    uses.filterValues { it.onScreen }
      .mapNotNull { (pkg, u) -> minutes(pkg)?.let { u.nextAt(it) - u.used(at) } }
      .minOrNull()?.let { maxOf(it, notBefore - at, 0) }

  /** The app to ask about now: with two, the one used for longer. */
  fun due(at: Long, minutes: (String) -> Int?): String? {
    if (at < notBefore) return null
    return uses.filter { (pkg, u) -> u.onScreen && minutes(pkg)?.let { u.used(at) >= u.nextAt(it) } == true }.maxByOrNull { it.value.used(at) }?.key
  }

  fun usedMs(pkg: String, at: Long): Long = uses[pkg]?.used(at) ?: 0

  /** Asked now: also with two apps on screen, a while goes by before the next time. */
  fun asked(at: Long) = copy(notBefore = at + BETWEEN_MS)

  /** Not a good moment: again in a bit. */
  fun later(at: Long) = copy(notBefore = at + LATER_MS)

  /** The user keeps going in [pkg]: the same use, however long the answer took. */
  fun kept(pkg: String, at: Long): CheckIns {
    val used = usedMs(pkg, at)
    return copy(uses = uses + (pkg to Use(used, at, onScreen = uses[pkg]?.onScreen == true, keptAt = used)))
  }

  /** The user is done with [pkg]: opened again, it starts from zero. */
  fun done(pkg: String) = copy(uses = uses - pkg)

  companion object {
    /** After `Keep going` it asks again in this long, or in the time of the profile if that's longer. */
    const val KEEP_GOING_MINUTES = 20
    const val BETWEEN_MS = MINUTE_MS

    /** Away for longer, the user has already stopped: the next use starts from zero. */
    const val AWAY_MS = 30_000L

    /** When it isn't a good moment, it tries again in this long. */
    const val LATER_MS = 10_000L

    /** With less than this left, the block is about to come anyway. */
    const val ALMOST_OVER_MS = 2 * MINUTE_MS

    /**
     * After how many minutes in [pkg] to ask, or null for never. Only for apps with a daily limit or a
     * pause, and not for those with a time per use: that was already decided when opening them.
     */
    fun minutes(state: AppState, pkg: String, c: Conditions): Int? {
      if (state.profiles.none { it.checkInMinutes != null } || state.inEmergency(c.now)) return null
      val rules = Openings.active(state, pkg, c).associateWith { Openings.rules(it, pkg).values }
      if (rules.values.flatten().any { it.breakMinutes != null }) return null
      val minutes = rules.mapNotNull { (p, r) -> p.checkInMinutes.takeIf { r.any { it.minutes != null || it.opens != null || it.pauseSeconds != null } } }
        .minOrNull() ?: return null
      return minutes.takeIf { (BlockingNow.nextLimitIn(state, c, setOf(pkg)) ?: Long.MAX_VALUE) >= ALMOST_OVER_MS }
    }
  }
}
