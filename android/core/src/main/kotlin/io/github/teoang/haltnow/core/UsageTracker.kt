package io.github.teoang.haltnow.core

/**
 * What counting today's use remembers from one count to the next: the rules and places in force since
 * then, as the time up to now is theirs, and the windows seen on screen.
 */
data class UsageTracker(
  private val state: AppState? = null,
  private val places: Map<String, PlaceStatus> = emptyMap(),
  /** Apps with a window on screen, and today's changes: time in a small window counts until it's gone. */
  private val windowed: Set<String> = emptySet(),
  private val changes: List<WindowChange> = emptyList(),
) {

  /** The apps with a window on screen are now [packages]. */
  fun onWindows(packages: Set<String>, now: Long): UsageTracker {
    if (packages == windowed) return this
    return copy(
      windowed = packages,
      changes = changes + (windowed - packages).map { WindowChange(now, it, shown = false) } +
        (packages - windowed).map { WindowChange(now, it, shown = true) },
    )
  }

  /** From now on [state] and the places in [c] are in force. */
  fun countedAt(state: AppState, c: Conditions) = copy(state = state, places = c.places)

  /** Whether there is something to count, with the rules of the last count or with [now]. */
  fun hasLimits(now: AppState) = listOfNotNull(state, now).any { s -> s.profiles.any { it.enabled && it.hasLimits() } }

  /** Without the window changes that aren't of today, or are ahead of a clock that went back. */
  fun since(dayStart: Long, now: Long) = copy(changes = changes.filter { it.time in dayStart..now })

  /**
   * Today's use up to [c], from Android's [events]: the profiles' usage, when they were active and the
   * waits and blocks of [saved]. [shown], [frontSince] and [excluded] as in [UsageFromEvents.usage].
   */
  fun count(
    saved: UsageLedger,
    now: AppState,
    c: Conditions,
    events: List<AppEvent>,
    shown: Set<String>,
    frontSince: Long,
    excluded: Set<String>,
  ): UsageLedger {
    // Until this moment the rules and places of the last count held, not the ones of now.
    val log = UsageFromEvents.record(saved.active, state ?: now, if (state == null) c else c.copy(places = places))
    val dayStart = UsageFromEvents.dayStart(now, c.now, c.zone)
    val waits = saved.waits.filter { (it.end ?: c.now) >= dayStart }
    val blocks = saved.blocks.filter { it.end >= dayStart }
    val used = UsageFromEvents.withoutWaits(UsageFromEvents.sessions(events, dayStart, c.now), waits, c.now)
    val sessions = UsageFromEvents.withoutBlockedOpens(used, blocks)
    val behind = UsageFromEvents.withoutWaits(UsageFromEvents.behind(events, changes, dayStart, c.now), waits, c.now)
    val plays = saved.plays.filter { it.end >= dayStart }.map { if (it.start < dayStart) it.copy(start = dayStart) else it }
    val byProfile = UsageFromEvents.usage(now, log, sessions, excluded, c, shown, frontSince, behind, plays)
    return saved.copy(byProfile = byProfile, active = log, waits = waits, blocks = blocks, plays = plays)
  }
}

/** When to look again at the limits running down for the apps in use, and what the countdown shows. */
data class NextLimit(
  /** The time left to show, or null while it isn't shown. */
  val pillLeft: Long?,
  /** In how long to count again: when the limit runs out, or first when its last minute starts. */
  val checkIn: Long?,
) {
  companion object {
    val NONE = NextLimit(null, null)

    /** Android's events can come a moment late: a limit almost reached is counted again. */
    private const val MIN_CHECK_MS = 1_000L

    fun of(state: AppState, c: Conditions, inUse: Set<String>): NextLimit {
      val pillLeft = BlockingNow.pillLeftIn(state, c, inUse)
      val next = BlockingNow.nextLimitIn(state, c, inUse) ?: return NONE
      return NextLimit(pillLeft, (if (pillLeft != null) next else next - MINUTE_MS).coerceAtLeast(MIN_CHECK_MS))
    }

    /** In how long the first of the breaks going on is over, and its app can be opened again. */
    fun breakEndIn(usage: UsageLedger, now: Long): Long? =
      usage.sessions.values.mapNotNull { it.blockedUntil }.minOrNull()?.let { (it - now).coerceAtLeast(0) + 1 }
  }
}
