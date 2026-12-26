package io.github.teoang.haltnow.core

import java.time.Instant
import java.time.ZoneId

/**
 * The moments when what HaltNow blocks can change by itself, with no user action (#41):
 * waiting changes applying, Dumbphone mode ending, Vacation Mode, a profile's Pause or an unblock starting or ending, profile
 * schedules starting or ending, and the daily reset of limits.
 */
object TimeEdges {

  /** The first edge strictly after [now], or null if nothing changes with time. */
  fun next(state: AppState, now: Long, zone: ZoneId): Long? {
    val edges = ArrayList<Long>()
    state.pending.forEach { edges += it.appliesAt }
    state.quickBlock?.let { edges += it.endsAt }
    state.emergency?.let { edges += it.startedAt; edges += it.endsAt }
    state.settings.vacation?.let { edges += it.startsAt; edges += it.endsAt }
    state.unblocked.values.forEach { edges += it.startsAt; edges += it.endsAt }
    val t = Instant.ofEpochMilli(now).atZone(zone)
    for (p in state.profiles) {
      if (!p.enabled) continue
      p.pause?.let { edges += it.startsAt; edges += it.endsAt }
      Schedule.windowEnd(p, t)?.let { edges += it.toInstant().toEpochMilli() }
      Schedule.nextStart(p, t)?.let { edges += it.toInstant().toEpochMilli() }
    }
    if (state.profiles.any { it.enabled && it.hasLimits() }) edges += UsageFromEvents.nextDayStart(state, now, zone)
    return edges.filter { it > now }.minOrNull()
  }
}
