package io.github.teoang.haltnow.core

import java.time.Instant
import java.time.ZoneId
import java.time.ZonedDateTime
import kotlinx.serialization.Serializable

/** Today's usage counted for one profile. Only use while the profile is blocking counts. */
@Serializable
data class ProfileUsage(
  /** ISO date of the "day" (shifted by the start of the day). */
  val day: String,
  val msByApp: Map<String, Long> = emptyMap(),
  val opensByApp: Map<String, Int> = emptyMap(),
  val totalMs: Long = 0,
  /** App whose current open is already counted in [opensByApp], so staying in it isn't blocked. */
  val activeOpen: String? = null,
)

/** A time span [start, end], epoch millis. */
@Serializable
data class Span(val start: Long, val end: Long)

/**
 * When each profile with limits was active today (schedule, place, Vacation Mode, switch), so
 * only use inside those spans counts (#59). [recordedUntil] is the last moment recorded.
 */
@Serializable
data class ActiveLog(val byProfile: Map<String, List<Span>> = emptyMap(), val recordedUntil: Long = 0)

@Serializable
data class UsageLedger(
  val byProfile: Map<String, ProfileUsage> = emptyMap(),
  val active: ActiveLog = ActiveLog(),
) {
  fun usage(profileId: String, day: String): ProfileUsage =
    byProfile[profileId]?.takeIf { it.day == day } ?: ProfileUsage(day)
}

/** Where the phone is relative to a profile's place. */
enum class PlaceStatus { INSIDE, OUTSIDE, UNKNOWN }

/** Everything outside [AppState] that decisions depend on. */
data class Conditions(
  val now: Long,
  val zone: ZoneId,
  val usage: UsageLedger = UsageLedger(),
  /** Per profile id. Missing = unknown. Unknown (location off, no permission) blocks. */
  val places: Map<String, PlaceStatus> = emptyMap(),
) {
  val time: ZonedDateTime get() = ZonedDateTime.ofInstant(Instant.ofEpochMilli(now), zone)
}

object UsageCounter {

  /**
   * Adds [durationMs] of foreground use of [packageName], ending at [conditions].now, to every
   * profile that is active. Long spans should be recorded in small slices (the caller ticks).
   */
  fun addTime(
    state: AppState,
    ledger: UsageLedger,
    packageName: String,
    durationMs: Long,
    conditions: Conditions,
  ): UsageLedger = update(state, ledger, conditions) { u ->
    u.copy(
      msByApp = u.msByApp + (packageName to (u.msByApp[packageName] ?: 0L) + durationMs),
      totalMs = u.totalMs + durationMs,
    )
  }

  fun addOpen(state: AppState, ledger: UsageLedger, packageName: String, conditions: Conditions): UsageLedger =
    update(state, ledger, conditions) { u ->
      u.copy(
        opensByApp = u.opensByApp + (packageName to (u.opensByApp[packageName] ?: 0) + 1),
        activeOpen = packageName,
      )
    }

  /** Marks that the user has left the foreground app, ending any active open. */
  fun clearActiveOpen(ledger: UsageLedger): UsageLedger {
    if (ledger.byProfile.values.none { it.activeOpen != null }) return ledger
    return ledger.copy(byProfile = ledger.byProfile.mapValues { (_, u) -> if (u.activeOpen != null) u.copy(activeOpen = null) else u })
  }

  private inline fun update(
    state: AppState,
    ledger: UsageLedger,
    conditions: Conditions,
    f: (ProfileUsage) -> ProfileUsage,
  ): UsageLedger {
    val day = Schedule.dayKey(conditions.time, state.settings.dayStartMinute).toString()
    var map = ledger.byProfile
    for (p in state.profiles) {
      if (p.limits.isEmpty() || !BlockEngine.isActive(p, state, conditions)) continue
      map = map + (p.id to f(ledger.usage(p.id, day)))
    }
    return ledger.copy(byProfile = map)
  }
}

/** An activity of [pkg] coming to the front ([resumed]) or leaving it. */
data class AppEvent(val time: Long, val pkg: String, val className: String, val resumed: Boolean)

/** A stretch of time [pkg] was in front. [isOpen]: the user came to it from another app. */
data class Session(val pkg: String, val start: Long, val end: Long, val isOpen: Boolean)

/** Daily limits from Android's usage events instead of HaltNow's own timing (#59). */
object UsageFromEvents {

  private const val SAMPLE_MS = 60_000L

  /** Start of the current day (shifted by the day start in Settings), epoch millis. */
  fun dayStart(state: AppState, now: Long, zone: ZoneId): Long {
    val time = ZonedDateTime.ofInstant(Instant.ofEpochMilli(now), zone)
    return Schedule.dayKey(time, state.settings.dayStartMinute).atStartOfDay(zone)
      .plusMinutes(state.settings.dayStartMinute.toLong()).toInstant().toEpochMilli()
  }

  /**
   * Extends [log] up to [c].now with the spans each profile with limits was active. A gap since
   * the last record (HaltNow was stopped, the phone was off) is filled by checking the rules
   * minute by minute, so it isn't lost. Spans from before today are dropped.
   */
  fun record(log: ActiveLog, state: AppState, c: Conditions): ActiveLog {
    val dayStart = dayStart(state, c.now, c.zone)
    val from = maxOf(log.recordedUntil, dayStart)
    val withLimits = state.profiles.filter { it.limits.isNotEmpty() }
    val map = withLimits.associate { p ->
      p.id to log.byProfile[p.id].orEmpty().filter { it.end >= dayStart }.toMutableList()
    }
    var t = from
    while (t < c.now) {
      val next = minOf(t + SAMPLE_MS, c.now)
      // The rules at the start of each slice.
      val at = c.copy(now = t)
      for (p in withLimits) if (BlockEngine.isActive(p, state, at)) map.getValue(p.id).addSpan(t, next)
      t = next
    }
    return ActiveLog(map, maxOf(c.now, log.recordedUntil))
  }

  private fun MutableList<Span>.addSpan(start: Long, end: Long) {
    val last = lastOrNull()
    if (last != null && last.end >= start) this[lastIndex] = last.copy(end = maxOf(last.end, end))
    else add(Span(start, end))
  }

  /**
   * Foreground sessions from [events] (sorted or not), between [from] and [now]. Activities of
   * the same app one after another make one open; coming back to the same app (after the lock
   * screen) isn't a new open, coming back from another app (the launcher too) is.
   */
  fun sessions(events: List<AppEvent>, from: Long, now: Long): List<Session> {
    val out = ArrayList<Session>()
    var cur: String? = null
    var curStart = 0L
    var curOpen = false
    val resumed = HashSet<String>()
    var last: String? = null
    fun close(t: Long) {
      val pkg = cur ?: return
      if (t > curStart) out += Session(pkg, curStart, t, curOpen)
      else if (curOpen) out += Session(pkg, curStart, curStart, true)
      cur = null
      resumed.clear()
    }
    for (e in events.sortedBy { it.time }) {
      if (e.resumed) {
        if (cur == e.pkg) { resumed += e.className; continue }
        close(e.time)
        cur = e.pkg
        curStart = e.time
        curOpen = last != e.pkg
        resumed += e.className
        last = e.pkg
      } else {
        if (cur == e.pkg) {
          resumed -= e.className
          if (resumed.isEmpty()) close(e.time)
        } else if (cur == null && last == null) {
          // In front since before [from]: count from there, not as an open.
          out += Session(e.pkg, from, e.time, false)
          last = e.pkg
        }
      }
    }
    close(now)
    return out.filter { it.end >= from }.map { if (it.start < from) it.copy(start = from) else it }
  }

  /**
   * Today's usage per profile with limits: the part of each session inside the profile's active
   * spans. [excluded] (launcher, HaltNow, system screens) never counts.
   */
  fun usage(state: AppState, log: ActiveLog, sessions: List<Session>, excluded: Set<String>, c: Conditions): Map<String, ProfileUsage> {
    val day = Schedule.dayKey(c.time, state.settings.dayStartMinute).toString()
    val lastPkg = sessions.lastOrNull()?.pkg?.takeIf { it !in excluded }
    val lastRunStart = if (lastPkg != null) {
      var i = sessions.lastIndex
      while (i > 0 && sessions[i - 1].pkg == lastPkg) i--
      sessions[i].takeIf { it.isOpen }?.start
    } else null
    val counted = sessions.filter { it.pkg !in excluded }
    return state.profiles.filter { it.limits.isNotEmpty() }.associate { p ->
      val spans = log.byProfile[p.id].orEmpty()
      val ms = HashMap<String, Long>()
      val opens = HashMap<String, Int>()
      var total = 0L
      for (s in counted) {
        val inside = spans.sumOf { maxOf(0L, minOf(s.end, it.end) - maxOf(s.start, it.start)) }
        if (inside > 0) {
          ms[s.pkg] = (ms[s.pkg] ?: 0L) + inside
          total += inside
        }
        if (s.isOpen && spans.any { s.start in it.start..it.end }) opens[s.pkg] = (opens[s.pkg] ?: 0) + 1
      }
      val activeOpen = lastPkg?.takeIf { lastRunStart != null && spans.any { sp -> lastRunStart in sp.start..sp.end } }
      p.id to ProfileUsage(day, ms, opens, total, activeOpen)
    }
  }
}
