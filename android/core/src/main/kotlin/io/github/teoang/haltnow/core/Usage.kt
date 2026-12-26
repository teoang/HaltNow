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
  /** Time in the apps that share each limited category's limits, and in all apps: split screen counts once. */
  val msByCategory: Map<String, Long> = emptyMap(),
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
  /** True for ACTIVITY_STOPPED: normally follows a pause; alone, the app was closed or crashed. */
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

  /** An activity of the same app following within this time: the user is still in that open. */
  private const val SAME_OPEN_MS = 2_000L

  /** The stop of a paused activity comes within this time. */
  private const val LATE_STOP_MS = 15_000L

  /** Start of the current day (shifted by the day start in Settings), epoch millis. */
  fun dayStart(state: AppState, now: Long, zone: ZoneId): Long =
    Schedule.dayStart(now, state.settings.dayStartMinute, zone)

  /** Start of the next day (the daily reset of limits), epoch millis. Always after [now]. */
  fun nextDayStart(state: AppState, now: Long, zone: ZoneId): Long =
    Schedule.nextDayStart(now, state.settings.dayStartMinute, zone)

  /**
   * Extends [log] up to [c].now with the spans each profile with limits was active. A gap since
   * the last record (HaltNow was stopped, the phone was off) is filled by checking the rules
   * minute by minute, so it isn't lost. Spans from before today are dropped. After a clock that
   * was ahead goes back, the day is recorded again: nothing would count until it caught up.
   */
  fun record(saved: ActiveLog, state: AppState, c: Conditions): ActiveLog {
    val log = if (saved.recordedUntil - c.now > SAMPLE_MS) ActiveLog() else saved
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

  private data class ActivityKey(val pkg: String, val className: String)

  /**
   * Foreground sessions from [events] (sorted or not), between [from] and [now], in the order they
   * ended. Activities of the same app one after another make one open; coming back to the same app
   * (after the lock screen) isn't a new open, coming back from another app (the launcher too) is.
   *
   * In split screen Android keeps both apps resumed and reports nothing when the focus moves, so
   * every resumed app counts, and sessions of different apps can overlap.
   *
   * Only time with the screen on and the phone unlocked counts, like Digital Wellbeing: an app
   * in front with the screen off or over the lock screen (an alarm, an app locker) isn't being
   * used. Before the first screen event the screen counts as on and unlocked.
   *
   * [events] may start before [from]: a session already going at [from] counts from there,
   * without being an open.
   */
  fun sessions(events: List<AppEvent>, from: Long, now: Long): List<Session> {
    val out = ArrayList<Session>()
    val resumed = ArrayList<ActivityKey>() // Last = the last that came to the front.
    val pauses = HashMap<ActivityKey, ArrayDeque<Long>>() // Recent ones whose stop hasn't come yet.
    var screenOn = true
    var locked = false
    val since = HashMap<String, Long>() // The apps being counted, and from when.
    val opened = HashSet<String>() // Apps in front whose open isn't in [out] yet.
    val last = LinkedHashSet<String>() // The apps last in front together, the latest at the end.
    val leftAt = HashMap<String, Long>() // Those of them that left while another one stayed.
    fun counting() = screenOn && !locked

    /** Ends the sessions of the apps no longer in front at [t], and starts those of the new ones. */
    fun update(t: Long) {
      val front = resumed.mapTo(LinkedHashSet()) { it.pkg }
      val counted = if (counting()) front else emptySet()
      for (pkg in last) {
        if (pkg in counted) continue
        val start = since.remove(pkg) ?: continue
        val open = opened.remove(pkg)
        if (t > start || open) out += Session(pkg, start, t, open)
      }
      for (pkg in counted) since.putIfAbsent(pkg, t)
      opened.retainAll(front)
    }

    fun resume(key: ActivityKey, t: Long) {
      val pkg = key.pkg
      val left = leftAt.remove(pkg)
      val sameOpen = pkg in last && (left == null || t - left <= SAME_OPEN_MS)
      resumed.remove(key)
      if (!sameOpen) {
        last.retainAll(resumed.mapTo(HashSet()) { it.pkg })
        leftAt.keys.retainAll(last)
        opened += pkg
      }
      last.remove(pkg)
      last += pkg
      resumed += key
    }

    fun leave(key: ActivityKey, t: Long) {
      // An app leaving the front without being seen coming to it isn't counted: since when it
      // was there is unknown, and counting from [from] turned seconds into hours.
      if (!resumed.remove(key)) return
      if (counting() && resumed.isNotEmpty() && resumed.none { it.pkg == key.pkg }) leftAt[key.pkg] = t
    }

    // After a reboot Android writes the screen events of the boot all at the same time, in any
    // order. Turning off goes first, so a tie ends with the phone on and unlocked: an app then
    // counts only once it comes to the front.
    val sorted = events.sortedWith(compareBy({ it.time }, { rank(it) }))
    for (e in sorted) {
      val t = e.time
      val key = ActivityKey(e.pkg, e.className)
      when (e.device) {
        null -> when {
          e.resumed -> resume(key, t)
          e.stopped -> {
            // Each pause has its stop, which can come once a new instance of the same class is in
            // front: that one stays. A stop without a pause ends the app.
            val waiting = pauses[key]
            while (waiting != null && waiting.isNotEmpty() && t - waiting.first() > LATE_STOP_MS) waiting.removeFirst()
            if (waiting?.removeFirstOrNull() == null) leave(key, t)
          }
          else -> { pauses.getOrPut(key) { ArrayDeque() }.addLast(t); leave(key, t) }
        }
        DeviceEvent.SCREEN_ON -> screenOn = true
        DeviceEvent.SCREEN_OFF -> {
          screenOn = false
          // Apps in split screen are resumed again with the screen: until then only the top one
          // is kept, so an app whose end Android never reported doesn't count forever.
          resumed.lastOrNull()?.let { top -> resumed.removeAll { it.pkg != top.pkg } }
          leftAt.values.removeAll { t - it <= SAME_OPEN_MS }
        }
        DeviceEvent.LOCKED -> {
          locked = true
          leftAt.values.removeAll { t - it <= SAME_OPEN_MS }
        }
        DeviceEvent.UNLOCKED -> locked = false
        // Nothing stays in front across a reboot.
        DeviceEvent.SHUTDOWN -> resumed.clear()
        DeviceEvent.STARTUP -> { resumed.clear(); screenOn = true; locked = false }
      }
      update(t)
    }
    resumed.clear()
    update(now)
    return out.filter { it.end >= from }.map { if (it.start < from) it.copy(start = from, isOpen = false) else it }
  }

  /**
   * When each app was on screen, for Statistics: like Digital Wellbeing, from coming to the front
   * until Android stops showing it. Unlike in [sessions], an app still visible behind the share
   * sheet or a permission request, or playing in a small window, goes on counting.
   */
  fun visible(events: List<AppEvent>, from: Long, now: Long): List<Session> {
    val out = ArrayList<Session>()
    val resumed = HashSet<ActivityKey>()
    val paused = HashMap<ActivityKey, ArrayDeque<Long>>() // Pauses whose stop hasn't come yet.
    val since = HashMap<String, Long>()
    var screenOn = true
    var locked = false

    fun update(t: Long) {
      val shown = if (screenOn && !locked) (resumed + paused.keys).mapTo(HashSet()) { it.pkg } else emptySet()
      for (pkg in since.keys - shown) {
        val start = maxOf(since.remove(pkg)!!, from)
        if (t > start) out += Session(pkg, start, t, isOpen = false)
      }
      for (pkg in shown) since.putIfAbsent(pkg, t)
    }

    for (e in events.sortedWith(compareBy({ it.time }, { rank(it) }))) {
      val t = e.time
      val key = ActivityKey(e.pkg, e.className)
      when (e.device) {
        null -> when {
          e.resumed -> resumed += key
          e.stopped -> {
            // With one of the same class in front, it's the late stop of the previous one, if any.
            val previous = paused.remove(key)?.apply { removeAll { t - it > LATE_STOP_MS } }
            if (previous.isNullOrEmpty()) resumed -= key
          }
          resumed.remove(key) -> paused.getOrPut(key) { ArrayDeque() }.addLast(t)
        }
        // Whatever is still shown is resumed again with the screen.
        DeviceEvent.SCREEN_ON, DeviceEvent.SCREEN_OFF -> { screenOn = e.device == DeviceEvent.SCREEN_ON; paused.clear() }
        DeviceEvent.LOCKED -> locked = true
        DeviceEvent.UNLOCKED -> locked = false
        DeviceEvent.SHUTDOWN -> { resumed.clear(); paused.clear() }
        DeviceEvent.STARTUP -> { resumed.clear(); paused.clear(); screenOn = true; locked = false }
      }
      update(t)
    }
    resumed.clear()
    paused.clear()
    update(now)
    return out
  }

  /** When at least one of [sessions] was going on, without overlaps, oldest first. */
  fun covered(sessions: List<Session>): List<Span> = buildList {
    for (s in sessions.sortedBy { it.start }) if (s.end > s.start) addSpan(s.start, s.end)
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
   *
   * [front] is the app HaltNow sees in front, since [frontSince]. The events can be behind it or
   * ahead of it: an app opened before then has been left, one opened after is on its way in.
   */
  fun usage(
    state: AppState,
    log: ActiveLog,
    sessions: List<Session>,
    excluded: Set<String>,
    c: Conditions,
    front: String? = null,
    frontSince: Long = 0,
  ): Map<String, ProfileUsage> {
    val day = Schedule.dayKey(c.time, state.settings.dayStartMinute).toString()
    val lastPkg = sessions.lastOrNull()?.pkg?.takeIf { it !in excluded }
    val counted = sessions.filter { it.pkg !in excluded }
    val lastRunStart = if (lastPkg != null) counted.lastOrNull { it.pkg == lastPkg && it.isOpen }?.start else null
    val all = covered(counted)
    return state.profiles.filter { it.hasLimits() }.associate { p ->
      val spans = log.byProfile[p.id].orEmpty()
      fun inside(start: Long, end: Long) = spans.sumOf { maxOf(0L, minOf(end, it.end) - maxOf(start, it.start)) }
      fun inside(used: List<Span>) = used.sumOf { inside(it.start, it.end) }
      val ms = HashMap<String, Long>()
      val opens = HashMap<String, Int>()
      for (s in counted) {
        val inside = inside(s.start, s.end)
        if (inside > 0) ms[s.pkg] = (ms[s.pkg] ?: 0L) + inside
        if (s.isOpen && spans.any { s.start in it.start..it.end }) opens[s.pkg] = (opens[s.pkg] ?: 0) + 1
      }
      val byCategory = if (p.categoryRules.values.none { it.rule.minutes != null }) emptyMap() else
        counted.groupBy { p.countsToward(it.pkg) }.entries
          .mapNotNull { (category, used) -> category?.let { it to inside(covered(used)) } }.toMap()
      val activeOpen = lastPkg?.takeIf { lastRunStart != null && (it == front || lastRunStart > frontSince) && spans.any { sp -> lastRunStart in sp.start..sp.end } }
      p.id to ProfileUsage(day, ms, opens, byCategory, inside(all), activeOpen)
    }
  }
}
