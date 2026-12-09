package io.github.teoang.haltnow.core

import java.time.LocalDate
import java.time.LocalTime
import java.time.ZonedDateTime

/** Schedule math. Times follow the phone's local zone, DST included (SPEC §2). */
object Schedule {

  fun inWindow(p: Profile, t: ZonedDateTime): Boolean {
    if (p.alwaysOn) return true
    val minute = t.hour * 60 + t.minute
    val day = t.dayOfWeek.value
    val prevDay = if (day == 1) 7 else day - 1
    return if (p.startMinute < p.endMinute) {
      day in p.days && minute >= p.startMinute && minute < p.endMinute
    } else {
      // Crosses midnight (or a full day when start == end): the evening part belongs to
      // today, the morning part to the window that started yesterday.
      (day in p.days && minute >= p.startMinute) || (prevDay in p.days && minute < p.endMinute)
    }
  }

  /** End of the current window, or null when not in a window or it has no end. */
  fun windowEnd(p: Profile, t: ZonedDateTime): ZonedDateTime? {
    if (p.alwaysOn || !inWindow(p, t)) return null
    val minute = t.hour * 60 + t.minute
    val endsTomorrow = p.startMinute >= p.endMinute && minute >= p.startMinute
    val date = if (endsTomorrow) t.toLocalDate().plusDays(1) else t.toLocalDate()
    return at(date, p.endMinute, t)
  }

  /** Next window start after [t], or null if there is none (always on, or no days). */
  fun nextStart(p: Profile, t: ZonedDateTime): ZonedDateTime? {
    if (p.alwaysOn || p.days.isEmpty()) return null
    for (offset in 0..7L) {
      val date = t.toLocalDate().plusDays(offset)
      if (date.dayOfWeek.value !in p.days) continue
      val start = at(date, p.startMinute, t)
      if (start.isAfter(t)) return start
    }
    return null
  }

  /** The "day" a time belongs to for daily limits, given the start of the day. */
  fun dayKey(t: ZonedDateTime, dayStartMinute: Int): LocalDate =
    t.minusMinutes(dayStartMinute.toLong()).toLocalDate()

  private fun at(date: LocalDate, minuteOfDay: Int, zoneOf: ZonedDateTime): ZonedDateTime =
    ZonedDateTime.of(date, LocalTime.of(minuteOfDay / 60 % 24, minuteOfDay % 60), zoneOf.zone)
}
