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
 * When each profile with limits was active today (schedule, place, Vacation Mode, Pause, switch), so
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

  /** Marks that the user has left the foreground app, ending any active open. */
  fun clearActiveOpen(ledger: UsageLedger): UsageLedger {
    if (ledger.byProfile.values.none { it.activeOpen != null }) return ledger
    return ledger.copy(byProfile = ledger.byProfile.mapValues { (_, u) -> if (u.activeOpen != null) u.copy(activeOpen = null) else u })
  }
}

/** What the phone itself did: the screen, the lock screen, shutting down and starting up. */
enum class DeviceEvent { SCREEN_ON, SCREEN_OFF, LOCKED, UNLOCKED, SHUTDOWN, STARTUP }

/**
 * An activity of [pkg] coming to the front ([resumed]) or leaving it, or, with [device], the
 * phone changing state.
 */
data class AppEvent(
  val time: Long,
  val pkg: String,
  val className: String,
  val resumed: Boolean,
  val device: DeviceEvent? = null,
  /** True for ACTIVITY_STOPPED: only clears a non-top activity so a previous instance's delayed stop cannot end a newly resumed instance of the same class. */
  val stopped: Boolean = false,
) {
  companion object {
    fun device(time: Long, event: DeviceEvent) = AppEvent(time, "", "", false, event)
  }
}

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

  /** Start of the next day (the daily reset of limits), epoch millis. Always after [now]. */
  fun nextDayStart(state: AppState, now: Long, zone: ZoneId): Long {
    val time = ZonedDateTime.ofInstant(Instant.ofEpochMilli(now), zone)
    return Schedule.dayKey(time, state.settings.dayStartMinute).plusDays(1).atStartOfDay(zone)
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
    val withLimits = state.profiles.filter { it.hasLimits() }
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
   *
   * Only time with the screen on and the phone unlocked counts, like Digital Wellbeing: an app
   * in front with the screen off or over the lock screen (an alarm, an app locker) isn't being
   * used. Before the first screen event the screen counts as on and unlocked.
   *
   * [events] may start before [from]: a session already going at [from] counts from there,
   * without being an open.
   */
  private data class ActivityKey(val pkg: String, val className: String)

  fun sessions(events: List<AppEvent>, from: Long, now: Long): List<Session> {
    val out = ArrayList<Session>()
    // Stack of currently resumed activities (top = last). Multiple activities can be resumed at
    // once — e.g. the launcher during a cancelled gesture swipe or split-screen — so pausing the
    // top one resumes counting what is still open underneath.
    val stack = ArrayList<ActivityKey>()
    var last: String? = null // The last app that came to the front.
    var open = false // Top app came from another app, and that open isn't in [out] yet.
    var screenOn = true
    var locked = false
    var since = 0L // Start of the stretch being counted.
    fun cur(): String? = stack.lastOrNull()?.pkg
    fun counting() = cur() != null && screenOn && !locked
    fun stop(t: Long) {
      if (!counting()) return
      if (t > since || open) out += Session(cur()!!, since, t, open)
      open = false
    }
    fun start(t: Long) { if (counting()) since = t }
    // After a reboot Android writes the screen events of the boot all at the same time, in any
    // order. Turning off goes first, so a tie ends with the phone on and unlocked: an app then
    // counts only once it comes to the front.
    val sorted = events.sortedWith(compareBy({ it.time }, { rank(it) }))
    for (e in sorted) {
      val t = e.time
      val device = e.device
      if (device != null) {
        stop(t)
        when (device) {
          DeviceEvent.SCREEN_ON -> screenOn = true
          DeviceEvent.SCREEN_OFF -> screenOn = false
          DeviceEvent.LOCKED -> locked = true
          DeviceEvent.UNLOCKED -> locked = false
          // Nothing stays in front across a reboot.
          DeviceEvent.SHUTDOWN -> stack.clear()
          DeviceEvent.STARTUP -> { stack.clear(); screenOn = true; locked = false }
        }
        start(t)
      } else if (e.resumed) {
        val key = ActivityKey(e.pkg, e.className)
        val prev = cur()
        if (prev == e.pkg) {
          stack.remove(key)
          stack += key
          continue
        }
        stop(t)
        stack.remove(key)
        stack += key
        open = last != e.pkg
        last = e.pkg
        start(t)
      } else if (e.stopped) {
        // Android occasionally emits ACTIVITY_STOPPED without ACTIVITY_PAUSED when another
        // activity takes over. Only remove non-top entries so a previous instance's delayed
        // ACTIVITY_STOPPED cannot cut off a newly resumed instance of the same class.
        val idx = stack.indexOf(ActivityKey(e.pkg, e.className))
        if (idx in 0 until stack.lastIndex) stack.removeAt(idx)
      } else {
        // An app leaving the front without being seen coming to it isn't counted: since when it
        // was there is unknown, and counting from [from] turned seconds into hours.
        val key = ActivityKey(e.pkg, e.className)
        val idx = stack.indexOf(key)
        if (idx < 0) continue
        val wasTop = idx == stack.lastIndex
        val nextPkg = if (wasTop) stack.getOrNull(idx - 1)?.pkg else cur()
        if (wasTop && nextPkg != e.pkg) {
          stop(t)
          stack.removeAt(idx)
          open = false
          if (nextPkg != null) {
            // Returning to an already-resumed activity underneath isn't a new open.
            last = nextPkg
            start(t)
          }
        } else {
          stack.removeAt(idx)
        }
      }
    }
    stop(now)
    return out.filter { it.end >= from }.map { if (it.start < from) it.copy(start = from, isOpen = false) else it }
  }

  /**
   * Order of events at the same time: shutting down and starting up, the screen turning off or
   * locking, apps, then the screen turning on or unlocking.
   */
  private fun rank(e: AppEvent): Int = when (e.device) {
    DeviceEvent.SHUTDOWN -> 0
    DeviceEvent.STARTUP -> 1
    DeviceEvent.SCREEN_OFF, DeviceEvent.LOCKED -> 2
    null -> 3
    DeviceEvent.SCREEN_ON, DeviceEvent.UNLOCKED -> 4
  }

  /**
   * Today's usage per profile with limits: the part of each session inside the profile's active
   * spans. [excluded] (launcher, HaltNow, system screens) never counts.
   */
  fun usage(state: AppState, log: ActiveLog, sessions: List<Session>, excluded: Set<String>, c: Conditions): Map<String, ProfileUsage> {
    val day = Schedule.dayKey(c.time, state.settings.dayStartMinute).toString()
    val lastPkg = sessions.lastOrNull()?.pkg?.takeIf { it !in excluded }
    val counted = sessions.filter { it.pkg !in excluded }
    val lastRunStart = if (lastPkg != null) counted.lastOrNull { it.pkg == lastPkg && it.isOpen }?.start else null
    return state.profiles.filter { it.hasLimits() }.associate { p ->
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
