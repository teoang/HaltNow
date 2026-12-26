package io.github.teoang.haltnow.ui.components

import android.content.Context
import android.text.format.DateFormat
import io.github.teoang.haltnow.R
import io.github.teoang.haltnow.core.PendingChange
import io.github.teoang.haltnow.core.TimeWindow
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.time.temporal.WeekFields
import java.util.Locale

object Format {

  /** How many things a text names before "and more". */
  private const val MAX_LISTED = 3

  /**
   * Things named in a text, the same way everywhere (profiles, apps, websites, places, times): "A",
   * "A and B", "A, B and C", "A, B, C and more". Never join names by hand: a long list fills the screen.
   */
  fun list(context: Context, items: List<String>): String = when {
    items.size <= 1 -> items.firstOrNull().orEmpty()
    items.size <= MAX_LISTED -> context.getString(R.string.list_and, items.dropLast(1).joinToString(", "), items.last())
    else -> context.getString(R.string.list_more, items.take(MAX_LISTED).joinToString(", "))
  }

  /** Compact duration: "2 d 3 h", "1 h 5 m", "42 m 10 s", "9 s", "0 s". */
  fun duration(context: Context, ms: Long): String {
    val total = (ms.coerceAtLeast(0) + 999) / 1000
    val d = total / 86_400
    val h = total % 86_400 / 3600
    val m = total % 3600 / 60
    val s = total % 60
    val parts = buildList {
      if (d > 0) add(context.getString(R.string.unit_days, d))
      if (h > 0) add(context.getString(R.string.unit_hours, h))
      if (m > 0 && d == 0L) add(context.getString(R.string.unit_minutes, m))
      if (s > 0 && d == 0L && h == 0L) add(context.getString(R.string.unit_seconds, s))
    }
    return if (parts.isEmpty()) context.getString(R.string.unit_seconds, 0L) else parts.joinToString(" ")
  }

  /**
   * Screen time: "2 h 14 min", "3 h", "45 min", "< 1 min", "0 min" (floored to whole minutes,
   * matching Digital Wellbeing).
   */
  fun hoursMinutes(context: Context, ms: Long): String {
    val clamped = ms.coerceAtLeast(0)
    if (clamped in 1 until 60_000) return context.getString(R.string.unit_less_than_minute)
    val minutes = clamped / 60_000
    val h = minutes / 60
    val m = minutes % 60
    val parts = buildList {
      if (h > 0) add(context.getString(R.string.unit_hours, h))
      if (m > 0 || h == 0L) add(context.getString(R.string.unit_minutes, m))
    }
    return parts.joinToString(" ")
  }

  /**
   * Live countdown omitting zero units (#60): "2 d 3 h 5 s", "5 h", "1 h 5 min", "9 s", "0 s".
   */
  fun countdown(context: Context, ms: Long): String = delay(context, (ms.coerceAtLeast(0) + 999) / 1000)

  /**
   * The countdown of a waiting change, the same wherever it is shown. A line never breaks between
   * a number and its unit.
   */
  fun waiting(context: Context, change: PendingChange, now: Long): String =
    countdown(context, remaining(change.appliesAt, change.createdAt, now)).replace(Regex("(?<=\\d) "), "\u00A0")

  /**
   * Remaining milliseconds for a pending change, clamped to [createdAt] so a UI clock lagging
   * behind the submit timestamp never shows the configured delay + 1 second.
   */
  fun remaining(appliesAt: Long, createdAt: Long, now: Long): Long =
    (appliesAt - maxOf(now, createdAt)).coerceAtLeast(0)

  /** Delay value as shown big in the picker: "1 min", "1 h 30 min", "0 s". */
  /** The Time Delay to the second, every unit shown: "1 d 2 h 5 s". */
  fun delay(context: Context, seconds: Long): String {
    val total = seconds.coerceAtLeast(0)
    val parts = buildList {
      if (total >= 86_400) add(context.getString(R.string.unit_days, total / 86_400))
      if (total % 86_400 >= 3600) add(context.getString(R.string.unit_hours, total % 86_400 / 3600))
      if (total % 3600 >= 60) add(context.getString(R.string.unit_minutes, total % 3600 / 60))
      if (total % 60 > 0) add(context.getString(R.string.unit_seconds, total % 60))
    }
    return if (parts.isEmpty()) context.getString(R.string.unit_seconds, 0L) else parts.joinToString(" ")
  }

  fun time(context: Context, epochMs: Long): String {
    val pattern = if (DateFormat.is24HourFormat(context)) "HH:mm" else "h:mm a"
    return DateTimeFormatter.ofPattern(pattern).format(Instant.ofEpochMilli(epochMs).atZone(ZoneId.systemDefault()))
  }

  /** "08:00–09:00 and 09:30–10:00". */
  fun windows(context: Context, windows: List<TimeWindow>): String =
    list(context, windows.map { context.getString(R.string.time_range, minuteOfDay(context, it.startMinute), minuteOfDay(context, it.endMinute)) })

  fun minuteOfDay(context: Context, minute: Int): String {
    val h = minute / 60 % 24
    val m = minute % 60
    return if (DateFormat.is24HourFormat(context)) "%02d:%02d".format(h, m)
    else "%d:%02d %s".format(if (h % 12 == 0) 12 else h % 12, m, if (h < 12) "AM" else "PM")
  }

  /** An hour of the day alone, as short as it gets: "18" or "6 PM". */
  fun hour(context: Context, hour: Int): String =
    if (DateFormat.is24HourFormat(context)) hour.toString()
    else "%d %s".format(if (hour % 12 == 0) 12 else hour % 12, if (hour < 12) "AM" else "PM")

  /** The days (1 = Monday) from the first day of the week set on the phone. */
  fun weekDays(): List<Int> = WeekFields.of(Locale.getDefault()).firstDayOfWeek.let { first -> (0L..6L).map { first.plus(it).value } }

  /** "15:30" today, otherwise "Thu 10 Dec, 15:30". */
  fun dateTime(context: Context, epochMs: Long): String {
    val zone = ZoneId.systemDefault()
    val t = Instant.ofEpochMilli(epochMs).atZone(zone)
    val today = Instant.now().atZone(zone).toLocalDate()
    return if (t.toLocalDate() == today) time(context, epochMs)
    else DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).format(t) + ", " + time(context, epochMs)
  }

  fun days(context: Context, days: Set<Int>): String {
    val all = context.resources.getStringArray(R.array.days_short)
    return when (days) {
      (1..7).toSet() -> context.getString(R.string.days_every_day)
      (1..5).toSet() -> context.getString(R.string.days_weekdays)
      setOf(6, 7) -> context.getString(R.string.days_weekend)
      else -> weekDays().filter { it in days }.joinToString(", ") { all[it - 1] }
    }
  }
}
