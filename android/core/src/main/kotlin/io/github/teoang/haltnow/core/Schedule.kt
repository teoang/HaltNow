package io.github.teoang.haltnow.core

import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime
import java.util.BitSet

/** Schedule math. Times follow the phone's local zone, DST included. */
object Schedule {

  fun inWindow(p: Profile, t: ZonedDateTime): Boolean {
    if (p.alwaysOn) return true
    return p.windows.any { activeEnd(p, it, t) != null }
  }

  /**
   * End of the current blocking time, or null when not in a window or it has no end. Windows
   * that overlap or touch count as one: the block lasts until the last of them ends. A schedule
   * that never stops (every day 00:00-00:00) has no end either.
   */
  fun windowEnd(p: Profile, t: ZonedDateTime): ZonedDateTime? {
    if (p.alwaysOn) return null
    var end = p.windows.mapNotNull { activeEnd(p, it, t) }.maxOrNull() ?: return null
    val limit = t.plusDays(7)
    while (end.isBefore(limit)) {
      end = p.windows.mapNotNull { activeEnd(p, it, end) }.filter { it.isAfter(end) }.maxOrNull() ?: return end
    }
    return null
  }

  /** Next window start after [t], or null if there is none (always on, or no days). */
  fun nextStart(p: Profile, t: ZonedDateTime): ZonedDateTime? {
    if (p.alwaysOn || p.days.isEmpty()) return null
    var best: ZonedDateTime? = null
    for (offset in 0..7L) {
      val date = t.toLocalDate().plusDays(offset)
      if (date.dayOfWeek.value !in p.days) continue
      for (w in p.windows) {
        val start = at(date, w.startMinute, t)
        if (start.isAfter(t) && (best == null || start.isBefore(best))) best = start
      }
      if (best != null) return best
    }
    return best
  }

  /** When [w] is active at [t], the time it ends; null when it isn't. */
  private fun activeEnd(p: Profile, w: TimeWindow, t: ZonedDateTime): ZonedDateTime? {
    val minute = t.hour * 60 + t.minute
    val day = t.dayOfWeek.value
    val prevDay = if (day == 1) 7 else day - 1
    val date = t.toLocalDate()
    return if (w.startMinute < w.endMinute) {
      if (day in p.days && minute >= w.startMinute && minute < w.endMinute) at(date, w.endMinute, t) else null
    } else {
      // Crosses midnight (or a full day when start == end): the evening part belongs to
      // today, the morning part to the window that started yesterday.
      when {
        day in p.days && minute >= w.startMinute -> at(date.plusDays(1), w.endMinute, t)
        prevDay in p.days && minute < w.endMinute -> at(date, w.endMinute, t)
        else -> null
      }
    }
  }

  /** Local wall-clock start of [day] at [dayStartMinute] in [zone], epoch millis (DST-safe). */
  fun dayStart(day: LocalDate, dayStartMinute: Int, zone: ZoneId): Long =
    ZonedDateTime.of(day, LocalTime.of(dayStartMinute / 60 % 24, dayStartMinute % 60), zone).toInstant().toEpochMilli()

  /** The "day" a time belongs to for daily limits, by local wall clock (DST-safe). */
  fun dayKey(t: ZonedDateTime, dayStartMinute: Int): LocalDate {
    val date = t.toLocalDate()
    val start = dayStart(date, dayStartMinute, t.zone)
    return if (t.toInstant().toEpochMilli() < start) date.minusDays(1) else date
  }

  /** Start of the current day containing [now] in [zone], epoch millis. */
  fun dayStart(now: Long, dayStartMinute: Int, zone: ZoneId): Long =
    dayStart(dayKey(ZonedDateTime.ofInstant(Instant.ofEpochMilli(now), zone), dayStartMinute), dayStartMinute, zone)

  /** Start of the next day after [now] in [zone], epoch millis. Always after [now]. */
  fun nextDayStart(now: Long, dayStartMinute: Int, zone: ZoneId): Long =
    dayStart(dayKey(ZonedDateTime.ofInstant(Instant.ofEpochMilli(now), zone), dayStartMinute).plusDays(1), dayStartMinute, zone)

  private const val WEEK_MINUTES = 7 * MINUTES_PER_DAY

  /** The minutes of a week (Monday 00:00 = 0) a profile blocks, when on and in its place. */
  fun weekCoverage(p: Profile): BitSet {
    val covered = BitSet(WEEK_MINUTES)
    if (p.alwaysOn) {
      covered.set(0, WEEK_MINUTES)
      return covered
    }
    for (d in p.days) for (w in p.windows) {
      val start = (d - 1) * MINUTES_PER_DAY + w.startMinute
      for (i in 0 until windowLength(w.startMinute, w.endMinute)) covered.set((start + i) % WEEK_MINUTES)
    }
    return covered
  }

  /**
   * The parts a profile blocks of the 24 hours that start on [day] (1 = Monday) at
   * [dayStartMinute], in minutes from there, end excluded: windows that touch are one part, and
   * one that started before counts too.
   */
  fun dayParts(p: Profile, day: Int, dayStartMinute: Int): List<TimeWindow> {
    val week = weekCoverage(p)
    val first = (day - 1) * MINUTES_PER_DAY + dayStartMinute
    return buildList {
      var start = -1
      for (i in 0..MINUTES_PER_DAY) {
        val blocked = i < MINUTES_PER_DAY && week[(first + i) % WEEK_MINUTES]
        if (blocked && start < 0) start = i
        if (!blocked && start >= 0) {
          add(TimeWindow(start, i))
          start = -1
        }
      }
    }
  }

  /** Whether some minute [old] blocks isn't blocked by [new] any more. */
  fun coversLess(old: Profile, new: Profile): Boolean {
    val lost = weekCoverage(old)
    lost.andNot(weekCoverage(new))
    return !lost.isEmpty
  }

  private fun at(date: LocalDate, minuteOfDay: Int, zoneOf: ZonedDateTime): ZonedDateTime {
    val candidate = ZonedDateTime.of(date, LocalTime.of(minuteOfDay / 60 % 24, minuteOfDay % 60), zoneOf.zone)
    return if (!candidate.isAfter(zoneOf)) candidate.withLaterOffsetAtOverlap() else candidate
  }
}
