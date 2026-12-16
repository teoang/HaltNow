package io.github.teoang.haltnow.core

import java.time.Instant
import java.time.ZoneId

/**
 * The moments when what HaltNow blocks can change by itself, with no user action (#41):
 * waiting changes applying, Dumbphone mode ending, Vacation Mode starting or ending, profile
 * schedules starting or ending, and the daily reset of limits.
 */
object TimeEdges {

  /** The first edge strictly after [now], or null if nothing changes with time. */
  fun next(state: AppState, now: Long, zone: ZoneId): Long? {
    val edges = ArrayList<Long>()
    state.pending.forEach { edges += it.appliesAt }
    state.quickBlock?.let { edges += it.endsAt }
    state.emergency?.let { edges += it.endsAt }
    state.settings.vacation?.let { edges += it.startsAt; edges += it.endsAt }
    val t = Instant.ofEpochMilli(now).atZone(zone)
    for (p in state.profiles) {
      if (!p.enabled) continue
      Schedule.windowEnd(p, t)?.let { edges += it.toInstant().toEpochMilli() }
      Schedule.nextStart(p, t)?.let { edges += it.toInstant().toEpochMilli() }
    }
    if (state.profiles.any { it.enabled && it.limits.isNotEmpty() }) {
      val dayStart = Schedule.dayKey(t, state.settings.dayStartMinute).plusDays(1)
        .atStartOfDay(zone).plusMinutes(state.settings.dayStartMinute.toLong())
      edges += dayStart.toInstant().toEpochMilli()
    }
    return edges.filter { it > now }.minOrNull()
  }
}
