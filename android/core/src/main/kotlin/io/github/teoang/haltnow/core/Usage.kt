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
  /** Apps whose current open is already counted in [opensByApp], so staying in them isn't blocked: two in split screen. */
  val activeOpens: Set<String> = emptySet(),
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
  /** The time chosen for the apps that ask how long, by rule ([Openings]). */
  val sessions: Map<String, UseSession> = emptyMap(),
  /** Today's waits before opening an app: the app was in front, but not in use. */
  val waits: List<Wait> = emptyList(),
  /** Today's blocks of whole apps: opening an app just to find it blocked isn't an open. */
  val blocks: List<Block> = emptyList(),
  /** When the apps with `Count background playback` played something today ([Playback]). */
  val plays: List<Play> = emptyList(),
) {
  /** [pkg] is blocked [at] this moment. Again and again, it's still the same block. */
  fun blocked(pkg: String, at: Long): UsageLedger {
    val last = blocks.lastOrNull { it.pkg == pkg }?.takeIf { at - it.end in 0..Block.NEAR_MS }
    return copy(blocks = if (last == null) blocks + Block(pkg, at, at) else blocks.map { if (it === last) it.copy(end = at) else it })
  }

  fun usage(profileId: String, day: String): ProfileUsage =
    byProfile[profileId]?.takeIf { it.day == day } ?: ProfileUsage(day)
}

/** HaltNow kept blocking [pkg] from [start] to [end]. */
@Serializable
data class Block(val pkg: String, val start: Long, val end: Long) {
  companion object {
    /** How long an app can be in front before its block, and after it. */
    const val NEAR_MS = 5_000L
  }
}

/** [pkg] was playing audio or video from [start] to [end]. */
@Serializable
data class Play(val pkg: String, val start: Long, val end: Long)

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
  fun clearActiveOpens(ledger: UsageLedger): UsageLedger {
    if (ledger.byProfile.values.all { it.activeOpens.isEmpty() }) return ledger
    return ledger.copy(byProfile = ledger.byProfile.mapValues { (_, u) -> if (u.activeOpens.isEmpty()) u else u.copy(activeOpens = emptySet()) })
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

/** [pkg] has windows on screen since [time], or no more if not [shown], as HaltNow sees them. */
data class WindowChange(val time: Long, val pkg: String, val shown: Boolean)

/**
 * A stretch of time [pkg] was in front. [isOpen]: the user came to it from another app.
 * [goesOn]: the app's latest one, and coming back to the app now wouldn't be a new open.
 */
data class Session(val pkg: String, val start: Long, val end: Long, val isOpen: Boolean, val goesOn: Boolean = false)

/** Daily limits from Android's usage events instead of HaltNow's own timing (#59). */
object UsageFromEvents {

  private const val SAMPLE_MS = 60_000L

  /** An activity of the same app following within this time: the user is still in that open. */
  private const val SAME_OPEN_MS = 2_000L

  /** How long an app can be in front before the waiting screen covers it, and after it goes away. */
  private const val BEFORE_WAIT_MS = 5_000L
  private const val AFTER_WAIT_MS = 2_000L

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
    for (pkg in last) {
      val left = leftAt[pkg]
      if (left != null && now - left > SAME_OPEN_MS) continue
      val i = out.indexOfLast { it.pkg == pkg }
      if (i >= 0) out[i] = out[i].copy(goesOn = true)
    }
    return out.filter { it.end >= from }.map { if (it.start < from) it.copy(start = from, isOpen = false) else it }
  }

  /**
   * When each app was on screen, for Statistics: like Digital Wellbeing, from coming to the front
   * until Android stops showing it. Unlike in [sessions], an app still visible behind the share
   * sheet or a permission request, or playing in a small window, goes on counting.
   *
   * Unclosed activities at [DeviceEvent.SHUTDOWN] are dropped rather than credited up to the
   * shutdown timestamp, matching Android's UsageStats and Digital Wellbeing (normal shutdowns
   * emit pause/stop or screen-off before shutdown; sudden shutdowns/crashes leave stale resumes).
   */
  fun visible(events: List<AppEvent>, from: Long, now: Long): List<Session> {
    val out = ArrayList<Session>()
    val resumed = HashSet<ActivityKey>()
    val paused = HashSet<ActivityKey>()
    val lateStops = HashMap<ActivityKey, ArrayDeque<Long>>() // Replaced instances whose stop hasn't come yet.
    val since = HashMap<String, Long>()
    var screenOn = true
    var locked = false

    fun update(t: Long) {
      val shown = if (screenOn && !locked) (resumed + paused).mapTo(HashSet()) { it.pkg } else emptySet()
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
          e.resumed -> {
            if (paused.remove(key)) lateStops.getOrPut(key) { ArrayDeque() }.addLast(t)
            resumed += key
          }
          e.stopped -> {
            if (key in resumed) {
              // With an instance of the same class in front, consume one pending late stop if any;
              // otherwise the front instance itself stopped (e.g. crashed).
              val waiting = lateStops[key]
              while (waiting != null && waiting.isNotEmpty() && t - waiting.first() > LATE_STOP_MS) waiting.removeFirst()
              if (waiting?.removeFirstOrNull() == null) resumed -= key
              if (waiting != null && waiting.isEmpty()) lateStops.remove(key)
            } else {
              paused.remove(key)
            }
          }
          resumed.remove(key) -> paused += key
        }
        // Whatever is still shown is resumed again with the screen.
        DeviceEvent.SCREEN_ON, DeviceEvent.SCREEN_OFF -> {
          screenOn = e.device == DeviceEvent.SCREEN_ON
          paused.clear()
          lateStops.clear()
        }
        DeviceEvent.LOCKED -> locked = true
        DeviceEvent.UNLOCKED -> locked = false
        DeviceEvent.SHUTDOWN -> { resumed.clear(); paused.clear(); lateStops.clear(); since.clear() }
        DeviceEvent.STARTUP -> { resumed.clear(); paused.clear(); lateStops.clear(); since.clear(); screenOn = true; locked = false }
      }
      update(t)
    }
    resumed.clear()
    paused.clear()
    update(now)
    return out
  }

  /**
   * When each app was on screen without being in front, mostly playing in a small window (picture
   * in picture): Android reports it as paused, and as stopped once it's gone. Daily limits count
   * this time too, like Android's own app timers.
   *
   * [windows] are the changes HaltNow saw, oldest first: an app without windows doesn't count,
   * even if Android never reports its stop.
   */
  fun behind(events: List<AppEvent>, windows: List<WindowChange>, from: Long, now: Long): List<Session> {
    val out = ArrayList<Session>()
    val resumed = HashSet<ActivityKey>()
    val paused = HashSet<ActivityKey>()
    val gone = HashSet<String>()
    val since = HashMap<String, Long>()
    var screenOn = true
    var locked = false

    fun update(t: Long) {
      val shown = if (screenOn && !locked) paused.mapTo(HashSet()) { it.pkg } - gone - resumed.mapTo(HashSet()) { it.pkg } else emptySet()
      for (pkg in since.keys - shown) {
        val start = maxOf(since.remove(pkg)!!, from)
        if (t > start) out += Session(pkg, start, t, isOpen = false)
      }
      for (pkg in shown) since.putIfAbsent(pkg, t)
    }

    var next = 0
    fun windowsUntil(t: Long) {
      while (next < windows.size && windows[next].time <= t) {
        val w = windows[next++]
        if (w.shown) gone -= w.pkg else gone += w.pkg
        update(w.time)
      }
    }

    for (e in events.sortedWith(compareBy({ it.time }, { rank(it) }))) {
      windowsUntil(e.time)
      val key = ActivityKey(e.pkg, e.className)
      when (e.device) {
        null -> when {
          e.resumed -> { resumed += key; paused -= key; gone -= e.pkg }
          e.stopped -> if (!paused.remove(key)) resumed -= key
          resumed.remove(key) -> paused += key
        }
        // Whatever is still shown is resumed or paused again with the screen.
        DeviceEvent.SCREEN_ON, DeviceEvent.SCREEN_OFF -> { screenOn = e.device == DeviceEvent.SCREEN_ON; paused.clear() }
        DeviceEvent.LOCKED -> locked = true
        DeviceEvent.UNLOCKED -> locked = false
        DeviceEvent.SHUTDOWN -> { resumed.clear(); paused.clear() }
        DeviceEvent.STARTUP -> { resumed.clear(); paused.clear(); screenOn = true; locked = false }
      }
      update(e.time)
    }
    windowsUntil(now)
    resumed.clear()
    paused.clear()
    update(now)
    return out
  }

  /**
   * [sessions] without the time HaltNow's waiting screen covered their app. An open given up there
   * isn't one; an app opened after it was opened when the screen went away.
   */
  fun withoutWaits(sessions: List<Session>, waits: List<Wait>, now: Long): List<Session> {
    if (waits.isEmpty()) return sessions
    val byApp = waits.groupBy { it.pkg }
    val opening = HashSet<String>() // Apps whose open was all under the waiting screen so far.
    return sessions.flatMap { s ->
      val covers = byApp[s.pkg] ?: return@flatMap listOf(s)
      val isOpen = s.isOpen || s.pkg in opening
      if (s.start == s.end) {
        val covered = covers.any { w ->
          val from = w.start - BEFORE_WAIT_MS
          val to = (w.end ?: now) + if (w.opened) 0 else AFTER_WAIT_MS
          s.start in from..to
        }
        if (covered) {
          if (isOpen) opening += s.pkg
          return@flatMap emptyList()
        }
        opening -= s.pkg
        return@flatMap listOf(s.copy(isOpen = isOpen))
      }
      var left = listOf(Span(s.start, s.end))
      for (w in covers) {
        val from = w.start - BEFORE_WAIT_MS
        val to = (w.end ?: now) + if (w.opened) 0 else AFTER_WAIT_MS
        left = left.flatMap { listOf(it.copy(end = minOf(it.end, from)), it.copy(start = maxOf(it.start, to))) }.filter { it.end > it.start }
      }
      if (left.isEmpty()) {
        if (isOpen) opening += s.pkg
        return@flatMap emptyList()
      }
      opening -= s.pkg
      left.mapIndexed { i, it -> s.copy(start = it.start, end = it.end, isOpen = isOpen && i == 0, goesOn = s.goesOn && i == left.lastIndex) }
    }
  }

  /**
   * [sessions] where an app opened and blocked at once wasn't opened. Only opens change: the time in
   * front still counts, or a time limit just reached would have some left again. An app that stays
   * in front after its [blocks] is opened then.
   */
  fun withoutBlockedOpens(sessions: List<Session>, blocks: List<Block>): List<Session> {
    if (blocks.isEmpty()) return sessions
    val byApp = blocks.groupBy { it.pkg }
    val opening = HashSet<String>() // Apps whose open was all blocked so far.
    return sessions.map { s ->
      val isOpen = s.isOpen || s.pkg in opening
      if (!isOpen) return@map s
      val isBlocked = byApp[s.pkg].orEmpty().any { s.start >= it.start - Block.NEAR_MS && s.end <= it.end + Block.NEAR_MS }
      if (isBlocked) opening += s.pkg else opening -= s.pkg
      if (isBlocked) s.copy(isOpen = false, goesOn = false) else s.copy(isOpen = true)
    }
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
   * spans, and of the time [behind] another app, which adds no opens. [excluded] (launcher,
   * HaltNow, system screens) never counts.
   *
   * [shown] are the apps HaltNow sees on screen, and [frontSince] is when the one in use came to
   * the front. The events can be behind or ahead: an app not shown and opened before then has been
   * left, one opened after is on its way in.
   *
   * [plays] count only for the limits of the rules with [AppRule.countPlayback], once with the time on screen.
   */
  fun usage(
    state: AppState,
    log: ActiveLog,
    sessions: List<Session>,
    excluded: Set<String>,
    c: Conditions,
    shown: Set<String> = emptySet(),
    frontSince: Long = 0,
    behind: List<Session> = emptyList(),
    plays: List<Play> = emptyList(),
  ): Map<String, ProfileUsage> {
    val day = Schedule.dayKey(c.time, state.settings.dayStartMinute).toString()
    val counted = sessions.filter { it.pkg !in excluded }
    // When the opens still going on began.
    val going = counted.filter { it.goesOn }
      .mapNotNull { s -> counted.lastOrNull { it.pkg == s.pkg && it.isOpen }?.let { s.pkg to it.start } }.toMap()
    val onScreen = counted + behind.filter { it.pkg !in excluded }
    val byApp = onScreen.groupBy { it.pkg }.mapValues { covered(it.value) }
    val screenTimeExcluded = state.settings.excludedFromScreenTime
    val all = covered(if (screenTimeExcluded.isEmpty()) onScreen else onScreen.filter { it.pkg !in screenTimeExcluded })
    return state.profiles.filter { it.hasLimits() }.associate { p ->
      val spans = log.byProfile[p.id].orEmpty()
      fun inside(start: Long, end: Long) = spans.sumOf { maxOf(0L, minOf(end, it.end) - maxOf(start, it.start)) }
      fun inside(used: List<Span>) = used.sumOf { inside(it.start, it.end) }
      val played = plays.filter { it.pkg !in excluded }.map { Session(it.pkg, it.start, it.end, isOpen = false) }
      val playedAlone = played.filter { s -> p.appRules[s.pkg]?.let(LimitOption.COUNT_PLAYBACK::isOn) == true }.groupBy { it.pkg }
      val ms = (byApp.keys + playedAlone.keys).associateWith { pkg ->
        val alone = playedAlone[pkg]
        inside(if (alone == null) byApp.getValue(pkg) else covered(onScreen.filter { it.pkg == pkg } + alone))
      }.filterValues { it > 0 }
      val opens = HashMap<String, Int>()
      for (s in counted) {
        if (s.isOpen && spans.any { s.start in it.start..it.end }) opens[s.pkg] = (opens[s.pkg] ?: 0) + 1
      }
      val byCategory = if (p.categoryRules.values.none { it.rule.minutes != null || it.rule.breakMinutes != null }) emptyMap() else
        (onScreen + played.filter { s -> p.countsToward(s.pkg)?.let { LimitOption.COUNT_PLAYBACK.isOn(p.categoryRules.getValue(it).rule) } == true })
          .groupBy { p.countsToward(it.pkg) }.entries
          .mapNotNull { (category, used) -> category?.let { it to inside(covered(used)) } }.toMap()
      val activeOpens = going.filter { (pkg, start) -> (pkg in shown || start > frontSince) && spans.any { start in it.start..it.end } }.keys.toSet()
      p.id to ProfileUsage(day, ms, opens, byCategory, inside(all), activeOpens)
    }
  }
}
