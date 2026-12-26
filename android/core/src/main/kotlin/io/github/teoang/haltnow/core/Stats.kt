package io.github.teoang.haltnow.core

import java.time.LocalDate
import kotlinx.serialization.Serializable

/** How blocked attempts are grouped in Statistics. */
enum class BlockGroup {
  APP,
  SITE,
  SHORT_VIDEO;

  companion object {
    fun of(kind: BlockReason.Kind): BlockGroup = when (kind) {
      BlockReason.Kind.LISTED_SITE, BlockReason.Kind.NOT_IN_ALLOWED_SITES, BlockReason.Kind.UNSUPPORTED_BROWSER -> SITE
      // The App sections of a profile (the name is kept for saved statistics).
      BlockReason.Kind.SHORTS, BlockReason.Kind.YOUTUBE_SUBSCRIPTIONS, BlockReason.Kind.REELS,
      BlockReason.Kind.WHATSAPP_UPDATES, BlockReason.Kind.WHATSAPP_COMMUNITIES -> SHORT_VIDEO
      else -> APP
    }
  }
}

/**
 * One day of Statistics. Hour slots count from the start of the day (Settings), so slot 0 is
 * 4:00-5:00 with the default start.
 */
@Serializable
data class DayStats(
  val screenMs: Long = 0,
  val unlocks: Int = 0,
  val msByApp: Map<String, Long> = emptyMap(),
  val screenByHour: List<Long> = List(24) { 0L },
  val unlocksByHour: List<Int> = List(24) { 0 },
  val blocked: Map<BlockGroup, Int> = emptyMap(),
  val blockedByHour: List<Int> = List(24) { 0 },
) {
  val blockedTotal: Int get() = blocked.values.sum()
}

/** Statistics by day (ISO date of the shifted day). Kept on the phone only, never sent. */
@Serializable
data class StatsLog(
  val days: Map<String, DayStats> = emptyMap(),
  /** Past days whose screen time and unlocks were read in full from Android. */
  val final: Set<String> = emptySet(),
)

object Stats {

  /** Enough for this month and the 30 days before it. */
  const val KEEP_DAYS = 70L

  /** The same thing blocked again within this time is the same attempt (the guard blocks it many times a second). */
  const val SAME_ATTEMPT_MS = 30_000L

  private const val HOUR = 3_600_000L

  fun hourOf(t: Long, dayStart: Long): Int = ((t - dayStart) / HOUR).toInt().coerceIn(0, 23)

  /**
   * Screen time and unlocks of the day [dayStart, dayEnd) from Android's usage events.
   * [excluded] (launcher, System UI) doesn't count as screen time. Blocked attempts are kept from
   * [old].
   */
  fun usage(old: DayStats, sessions: List<Session>, unlocks: List<Long>, excluded: Set<String>, dayStart: Long, dayEnd: Long): DayStats {
    val byHour = LongArray(24)
    val byApp = HashMap<String, Long>()
    for (s in sessions) {
      if (s.pkg in excluded) continue
      val start = maxOf(s.start, dayStart)
      val end = minOf(s.end, dayEnd)
      if (end <= start) continue
      byApp[s.pkg] = (byApp[s.pkg] ?: 0L) + end - start
    }
    // Two apps in split screen are one stretch of screen time.
    for (s in UsageFromEvents.covered(sessions.filter { it.pkg !in excluded })) {
      val end = minOf(s.end, dayEnd)
      var t = maxOf(s.start, dayStart)
      while (t < end) {
        val h = hourOf(t, dayStart)
        val slotEnd = if (h == 23) end else minOf(end, dayStart + (h + 1) * HOUR)
        byHour[h] += slotEnd - t
        t = slotEnd
      }
    }
    val inDay = unlocks.filter { it >= dayStart && it < dayEnd }
    val unlocksByHour = IntArray(24)
    inDay.forEach { unlocksByHour[hourOf(it, dayStart)]++ }
    return old.copy(
      screenMs = byHour.sum(),
      unlocks = inDay.size,
      msByApp = byApp,
      screenByHour = byHour.toList(),
      unlocksByHour = unlocksByHour.toList(),
    )
  }

  /** False while the guard keeps blocking the same [target] it blocked less than [SAME_ATTEMPT_MS] ago. */
  fun isNewAttempt(lastTarget: String?, lastAt: Long, target: String, now: Long): Boolean =
    target != lastTarget || now - lastAt > SAME_ATTEMPT_MS

  fun addBlocked(log: StatsLog, day: String, group: BlockGroup, hour: Int): StatsLog {
    val d = log.days[day] ?: DayStats()
    val next = d.copy(
      blocked = d.blocked + (group to (d.blocked[group] ?: 0) + 1),
      blockedByHour = d.blockedByHour.mapIndexed { i, n -> if (i == hour) n + 1 else n },
    )
    return log.copy(days = log.days + (day to next))
  }

  /** Drops days older than [KEEP_DAYS] before [today]. */
  fun prune(log: StatsLog, today: LocalDate): StatsLog {
    val oldest = today.minusDays(KEEP_DAYS).toString()
    if (log.days.keys.all { it >= oldest } && log.final.all { it >= oldest }) return log
    return StatsLog(log.days.filterKeys { it >= oldest }, log.final.filterTo(HashSet()) { it >= oldest })
  }

  enum class Period(val days: Int) { TODAY(1), WEEK(7), MONTH(30) }

  /**
   * What Statistics shows for [period]. Today: today's totals, by hour, against yesterday.
   * Week and month: the average day of the last 7 or 30 days (today included in the bars, left
   * out of the average unless it is the only day), against the 7 or 30 days before.
   */
  data class Summary(
    val screenMs: Long?,
    val unlocks: Int?,
    val blocked: Map<BlockGroup, Int>,
    val previousScreenMs: Long?,
    val previousUnlocks: Int?,
    val previousBlocked: Int?,
    /** One bar per hour (today) or per day, oldest first; null where there is no data. */
    val screenBars: List<Long?>,
    val unlockBars: List<Int?>,
    val blockedBars: List<Int?>,
    /** The day of each bar, for week and month. */
    val days: List<LocalDate>,
    /** Most used apps over the whole period, most used first. */
    val topApps: List<Pair<String, Long>>,
  ) {
    val blockedTotal: Int? get() = if (screenMs == null && blocked.isEmpty()) null else blocked.values.sum()
  }

  /** Returns this day with [excluded] packages removed from screen time and per-app totals. */
  fun DayStats.without(excluded: Set<String>): DayStats {
    if (excluded.isEmpty() || msByApp.keys.none { it in excluded }) return this
    val kept = msByApp.filterKeys { it !in excluded }
    val removedMs = msByApp.entries.sumOf { (pkg, ms) -> if (pkg in excluded) ms else 0L }
    return copy(screenMs = (screenMs - removedMs).coerceAtLeast(0L), msByApp = kept)
  }

  fun summary(
    log: StatsLog,
    period: Period,
    today: LocalDate,
    topApps: Int = Int.MAX_VALUE,
    excluded: Set<String> = emptySet(),
    todayOverride: DayStats? = null,
  ): Summary {
    val todayKey = today.toString()
    fun dayFor(date: LocalDate): DayStats? {
      val key = date.toString()
      if (key == todayKey && todayOverride != null) return todayOverride
      return log.days[key]?.without(excluded)
    }
    if (period == Period.TODAY) {
      val d = dayFor(today)
      val y = dayFor(today.minusDays(1))
      return Summary(
        screenMs = d?.screenMs,
        unlocks = d?.unlocks,
        blocked = d?.blocked.orEmpty(),
        previousScreenMs = y?.screenMs,
        previousUnlocks = y?.unlocks,
        previousBlocked = y?.blockedTotal,
        screenBars = d?.screenByHour ?: List(24) { null },
        unlockBars = d?.unlocksByHour ?: List(24) { null },
        blockedBars = d?.blockedByHour ?: List(24) { null },
        days = emptyList(),
        topApps = top(listOfNotNull(d), topApps),
      )
    }
    val n = period.days.toLong()
    val range = (n - 1 downTo 0).map { today.minusDays(it) }
    val inRange = range.map(::dayFor)
    val currentDays = range.zip(inRange).filter { it.second != null && it.first != today }.map { it.second!! }
      .ifEmpty { listOfNotNull(dayFor(today)) }
    val current = average(currentDays)
    val previous = average((1..n).mapNotNull { dayFor(today.minusDays(n - 1 + it)) })
    return Summary(
      screenMs = current?.screenMs,
      unlocks = current?.unlocks,
      blocked = current?.blocked.orEmpty(),
      previousScreenMs = previous?.screenMs,
      previousUnlocks = previous?.unlocks,
      previousBlocked = previous?.blockedTotal,
      screenBars = inRange.map { it?.screenMs },
      unlockBars = inRange.map { it?.unlocks },
      blockedBars = inRange.map { it?.blockedTotal },
      days = range,
      topApps = top(currentDays, topApps),
    )
  }

  private fun average(days: List<DayStats>): DayStats? {
    if (days.isEmpty()) return null
    val k = days.size
    val groups = days.flatMap { it.blocked.keys }.toSet()
    return DayStats(
      screenMs = days.sumOf { it.screenMs } / k,
      unlocks = (days.sumOf { it.unlocks } + k / 2) / k,
      blocked = groups.associateWith { g -> (days.sumOf { it.blocked[g] ?: 0 } + k / 2) / k },
    )
  }

  /** Average ms per day across [days] (exact ms for a single day), omitting apps under 1 minute. */
  private fun top(days: List<DayStats>, count: Int): List<Pair<String, Long>> {
    if (days.isEmpty()) return emptyList()
    val sum = HashMap<String, Long>()
    for (d in days) for ((pkg, ms) in d.msByApp) sum[pkg] = (sum[pkg] ?: 0L) + ms
    val k = days.size
    return sum.entries
      .map { it.key to it.value / k }
      .filter { it.second >= MINUTE_MS }
      .sortedByDescending { it.second }
      .take(count)
  }
}
