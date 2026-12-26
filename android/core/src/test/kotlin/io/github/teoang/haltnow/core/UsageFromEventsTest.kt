package io.github.teoang.haltnow.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** #59: daily limits count from Android's usage events, only while the profile is active. */
class UsageFromEventsTest {

  private val insta = "com.instagram.android"
  private val launcher = "com.google.android.apps.nexuslauncher"

  /** Work (weekdays 9–18) with a 30 minute Instagram limit and a 3 opens one. */
  private val state = strict(
    work().copy(
      appRules = mapOf(insta to AppRule.limited(30, 3)),
    ),
  )

  private fun on(iso: String, pkg: String, cls: String = "Main") = AppEvent(at(iso), pkg, cls, true)
  private fun off(iso: String, pkg: String, cls: String = "Main") = AppEvent(at(iso), pkg, cls, false)

  /** With the stop that Android sends after each pause, where a test leaves them out. */
  private fun withStops(events: List<AppEvent>): List<AppEvent> =
    events.flatMap { e ->
      val isPause = e.device == null && !e.resumed && !e.stopped
      val hasStop = events.any { it.stopped && it.pkg == e.pkg && it.className == e.className && it.time in e.time..e.time + 15_000 }
      if (isPause && !hasStop) listOf(e, e.copy(stopped = true)) else listOf(e)
    }

  /** [windows] given: [events] are exactly what Android reported. */
  private fun usage(
    events: List<AppEvent>,
    nowIso: String,
    log: ActiveLog = ActiveLog(),
    shown: Set<String> = emptySet(),
    frontSince: Long = 0,
    windows: List<WindowChange>? = null,
  ): ProfileUsage {
    val c = cond(nowIso)
    val recorded = UsageFromEvents.record(log, state, c)
    val sessions = UsageFromEvents.sessions(events, UsageFromEvents.dayStart(state, c.now, c.zone), c.now)
    val behind = UsageFromEvents.behind(if (windows == null) withStops(events) else events, windows.orEmpty(), UsageFromEvents.dayStart(state, c.now, c.zone), c.now)
    return UsageFromEvents.usage(state, recorded, sessions, setOf(launcher), c, shown, frontSince, behind).getValue("work")
  }

  @Test fun `the open going on is told from one just left, whichever of Android and HaltNow is behind`() {
    val opening = listOf(on("2026-12-09T10:00", launcher), off("2026-12-09T10:01", launcher), on("2026-12-09T10:01", insta))
    fun active(front: String, since: String) =
      usage(opening, "2026-12-09T10:02", shown = setOf(front), frontSince = at(since)).activeOpens
    assertEquals(setOf(insta), active(insta, "2026-12-09T10:01"))
    // Android already reports the app, HaltNow still sees the launcher: its last open must not be blocked.
    assertEquals(setOf(insta), active(launcher, "2026-12-09T10:00"))
    // The user left, and Android hasn't reported it yet: the open is over.
    assertEquals(emptySet<String>(), active(launcher, "2026-12-09T10:02"))
  }

  @Test fun `only use while the profile is active counts`() {
    // Wednesday: 20 min at 8:00 (before the schedule), 15 min at 10:00.
    val events = listOf(
      on("2026-12-09T08:00", insta), off("2026-12-09T08:20", insta),
      on("2026-12-09T08:20", launcher), off("2026-12-09T10:00", launcher),
      on("2026-12-09T10:00", insta), off("2026-12-09T10:15", insta),
    )
    val u = usage(events, "2026-12-09T12:00")
    assertEquals(15 * MINUTE_MS, u.msByApp[insta])
    assertEquals(15 * MINUTE_MS, u.totalMs)
    assertEquals(1, u.opensByApp[insta])
  }

  @Test fun `a session across the schedule start counts from the start`() {
    val events = listOf(on("2026-12-09T08:50", insta), off("2026-12-09T09:10", insta))
    assertEquals(10 * MINUTE_MS, usage(events, "2026-12-09T12:00").msByApp[insta])
  }

  @Test fun `the app in front right now counts up to now`() {
    val events = listOf(on("2026-12-09T10:00", insta))
    assertEquals(5 * MINUTE_MS, usage(events, "2026-12-09T10:05").msByApp[insta])
  }

  @Test fun `activities of the same app make one open, the lock screen doesn't add one`() {
    val events = listOf(
      on("2026-12-09T10:00", insta, "Feed"), off("2026-12-09T10:01", insta, "Feed"),
      on("2026-12-09T10:01", insta, "Story"), off("2026-12-09T10:02", insta, "Story"),
      // Screen locked from 10:02 to 10:30, then back in Instagram.
      on("2026-12-09T10:30", insta, "Story"), off("2026-12-09T10:31", insta, "Story"),
    )
    val u = usage(events, "2026-12-09T12:00")
    assertEquals(1, u.opensByApp[insta])
    assertEquals(3 * MINUTE_MS, u.msByApp[insta])
  }

  @Test fun `coming back from the launcher is a new open, the launcher itself doesn't count`() {
    val events = listOf(
      on("2026-12-09T10:00", insta), off("2026-12-09T10:01", insta),
      on("2026-12-09T10:01", launcher), off("2026-12-09T10:02", launcher),
      on("2026-12-09T10:02", insta), off("2026-12-09T10:03", insta),
    )
    val u = usage(events, "2026-12-09T12:00")
    assertEquals(2, u.opensByApp[insta])
    assertEquals(2 * MINUTE_MS, u.totalMs)
  }

  @Test fun `an open before the schedule doesn't count`() {
    val events = listOf(on("2026-12-09T08:00", insta), off("2026-12-09T08:05", insta))
    assertNull(usage(events, "2026-12-09T12:00").opensByApp[insta])
  }

  @Test fun `an app seen only leaving the front isn't counted from the day start`() {
    // Regression: events read from 9:13:31 saw Andoff leave at 9:13:36 but not come at 9:13:30,
    // and Statistics showed 5 h 13 min (4:00 to 9:13) for a few seconds of use.
    val andoff = "app.plucky.dpc"
    val events = listOf(off("2026-12-09T09:13:36", andoff), on("2026-12-09T09:13:58", launcher))
    val sessions = UsageFromEvents.sessions(events, at("2026-12-09T04:00"), at("2026-12-09T09:15"))
    assertEquals(listOf(Session(launcher, at("2026-12-09T09:13:58"), at("2026-12-09T09:15"), true, goesOn = true)), sessions)
  }

  @Test fun `an app already in front at the day start counts from there, without an open`() {
    val events = listOf(on("2026-12-09T03:50", insta), off("2026-12-09T04:10", insta))
    val sessions = UsageFromEvents.sessions(events, at("2026-12-09T04:00"), at("2026-12-09T05:00"))
    assertEquals(listOf(Session(insta, at("2026-12-09T04:00"), at("2026-12-09T04:10"), false, goesOn = true)), sessions)
  }

  private fun device(iso: String, event: DeviceEvent) = AppEvent.device(at(iso), event)

  @Test fun `the phone shutting down ends the app in front`() {
    val events = listOf(
      // No pause from Instagram: the phone shut down at 10:05 and was off until 10:30.
      on("2026-12-09T10:00", insta), device("2026-12-09T10:05", DeviceEvent.SHUTDOWN),
      device("2026-12-09T10:30", DeviceEvent.STARTUP),
      on("2026-12-09T10:30", insta), off("2026-12-09T10:31", insta),
    )
    val u = usage(events, "2026-12-09T12:00")
    assertEquals(6 * MINUTE_MS, u.msByApp[insta])
    assertEquals(1, u.opensByApp[insta])
  }

  @Test fun `an app left in front with the screen off counts again only once the screen is on`() {
    val events = listOf(
      // Instagram never paused: the screen was off from 10:05 to 10:30.
      on("2026-12-09T10:00", insta), device("2026-12-09T10:05", DeviceEvent.SCREEN_OFF),
      device("2026-12-09T10:30", DeviceEvent.SCREEN_ON), off("2026-12-09T10:31", insta),
    )
    val u = usage(events, "2026-12-09T12:00")
    assertEquals(6 * MINUTE_MS, u.msByApp[insta])
    assertEquals(1, u.opensByApp[insta])
  }

  @Test fun `an app coming to the front with the screen off isn't counted until the screen is on`() {
    // An app locker or an alarm opening at night, over the lock screen, until the morning unlock.
    val locker = "app.plucky.dpc"
    val events = listOf(
      device("2026-12-09T01:00", DeviceEvent.SCREEN_OFF), device("2026-12-09T01:00", DeviceEvent.LOCKED),
      on("2026-12-09T02:00", locker),
      device("2026-12-09T09:00", DeviceEvent.SCREEN_ON), device("2026-12-09T09:00:30", DeviceEvent.UNLOCKED),
      off("2026-12-09T09:01", locker),
    )
    val sessions = UsageFromEvents.sessions(events, at("2026-12-09T04:00"), at("2026-12-09T10:00"))
    assertEquals(listOf(Session(locker, at("2026-12-09T09:00:30"), at("2026-12-09T09:01"), true, goesOn = true)), sessions)
  }

  @Test fun `time on the lock screen doesn't count, unlocking back into the same app isn't an open`() {
    val events = listOf(
      on("2026-12-09T10:00", insta),
      device("2026-12-09T10:05", DeviceEvent.LOCKED),
      device("2026-12-09T10:20", DeviceEvent.UNLOCKED), off("2026-12-09T10:25", insta),
    )
    val u = usage(events, "2026-12-09T12:00")
    assertEquals(10 * MINUTE_MS, u.msByApp[insta])
    assertEquals(1, u.opensByApp[insta])
  }

  @Test fun `after a reboot the screen events of the boot, in any order, leave the phone on and unlocked`() {
    // Seen on a Pixel 9: everything written at the same millisecond after the first unlock.
    val boot = listOf(
      device("2026-12-09T10:00", DeviceEvent.UNLOCKED), device("2026-12-09T10:00", DeviceEvent.LOCKED),
      device("2026-12-09T10:00", DeviceEvent.SCREEN_ON), device("2026-12-09T10:00", DeviceEvent.SCREEN_OFF),
      device("2026-12-09T10:00", DeviceEvent.STARTUP),
    )
    val events = listOf(device("2026-12-09T09:59", DeviceEvent.SHUTDOWN)) + boot +
      listOf(on("2026-12-09T10:01", insta), off("2026-12-09T10:04", insta))
    assertEquals(3 * MINUTE_MS, usage(events, "2026-12-09T12:00").msByApp[insta])
  }

  @Test fun `a gap in the record is filled from the rules, so a stopped HaltNow loses nothing`() {
    // Last recorded at 9:30, HaltNow stopped until 11:00.
    val log = ActiveLog(mapOf("work" to listOf(Span(at("2026-12-09T09:00"), at("2026-12-09T09:30")))), at("2026-12-09T09:30"))
    val events = listOf(on("2026-12-09T10:00", insta), off("2026-12-09T10:20", insta))
    assertEquals(20 * MINUTE_MS, usage(events, "2026-12-09T11:00", log).msByApp[insta])
  }

  @Test fun `a clock that went ahead and back doesn't stop the count`() {
    val ahead = UsageFromEvents.record(ActiveLog(), state, cond("2026-12-10T10:00"))
    val events = listOf(on("2026-12-09T10:00", insta), off("2026-12-09T10:20", insta))
    assertEquals(20 * MINUTE_MS, usage(events, "2026-12-09T11:00", ahead).msByApp[insta])
  }

  @Test fun `use turns into a block when the limit is reached`() {
    val events = listOf(on("2026-12-09T10:00", insta))
    val c = cond("2026-12-09T10:30")
    val log = UsageFromEvents.record(ActiveLog(), state, c)
    val sessions = UsageFromEvents.sessions(events, UsageFromEvents.dayStart(state, c.now, c.zone), c.now)
    val ledger = UsageLedger(UsageFromEvents.usage(state, log, sessions, emptySet(), c), log)
    val r = BlockEngine.decideApp(state, insta, c.copy(usage = ledger), emptySet())
    assertEquals(BlockReason.Kind.LIMIT_APP_TIME, r?.kind)
  }

  @Test fun `one open a day allows the first open and blocks the second`() {
    val oneOpen = strict(
      work().copy(appRules = mapOf(insta to AppRule.limited(null, 1))),
    )
    fun decideAt(events: List<AppEvent>, nowIso: String): BlockReason? {
      val c = cond(nowIso)
      val log = UsageFromEvents.record(ActiveLog(), oneOpen, c)
      val sessions = UsageFromEvents.sessions(events, UsageFromEvents.dayStart(oneOpen, c.now, c.zone), c.now)
      val ledger = UsageLedger(UsageFromEvents.usage(oneOpen, log, sessions, setOf(launcher), c), log)
      return BlockEngine.decideApp(oneOpen, insta, c.copy(usage = ledger), setOf(launcher))
    }

    // First open in foreground: stays allowed.
    val first = listOf(on("2026-12-09T10:00", insta))
    assertNull(decideAt(first, "2026-12-09T10:01"))

    // Screen locked and unlocked back into the same app: still the first open, stays allowed.
    val afterUnlock = first + listOf(off("2026-12-09T10:02", insta), on("2026-12-09T10:10", insta))
    assertNull(decideAt(afterUnlock, "2026-12-09T10:11"))

    // User leaves to the launcher: first open is over, next attempt is blocked immediately.
    val left = afterUnlock + listOf(off("2026-12-09T10:12", insta), on("2026-12-09T10:12", launcher))
    assertEquals(BlockReason.Kind.LIMIT_APP_OPENS, decideAt(left, "2026-12-09T10:13")?.kind)

    // Second open event recorded by Android: also blocked (opens = 2 > 1).
    val second = left + listOf(off("2026-12-09T10:14", launcher), on("2026-12-09T10:14", insta))
    assertEquals(BlockReason.Kind.LIMIT_APP_OPENS, decideAt(second, "2026-12-09T10:14")?.kind)
  }

  @Test fun `a cancelled gesture swipe keeps counting the app underneath without adding an open`() {
    // Regression: starting a swipe to Home/Recents and cancelling emits RESUMED + PAUSED for the
    // launcher while the app stays resumed. Previously that cleared the app and dropped the rest
    // of the session.
    val events = listOf(
      on("2026-12-09T10:00", insta),
      on("2026-12-09T10:01", launcher),
      off("2026-12-09T10:01", launcher),
      off("2026-12-09T10:05", insta),
    )
    val u = usage(events, "2026-12-09T12:00")
    assertEquals(5 * MINUTE_MS, u.msByApp[insta])
    assertEquals(1, u.opensByApp[insta])
  }

  @Test fun `a cancelled gesture swipe keeps the active open allowed under a 1-open limit`() {
    val oneOpen = strict(work().copy(appRules = mapOf(insta to AppRule.limited(null, 1))))
    val events = listOf(
      on("2026-12-09T10:00", insta),
      on("2026-12-09T10:01", launcher),
      off("2026-12-09T10:01", launcher),
    )
    val c = cond("2026-12-09T10:03")
    val log = UsageFromEvents.record(ActiveLog(), oneOpen, c)
    val sessions = UsageFromEvents.sessions(events, UsageFromEvents.dayStart(oneOpen, c.now, c.zone), c.now)
    val ledger = UsageLedger(UsageFromEvents.usage(oneOpen, log, sessions, setOf(launcher), c), log)
    assertNull(BlockEngine.decideApp(oneOpen, insta, c.copy(usage = ledger), setOf(launcher)))
  }

  @Test fun `a delayed stop from a previous instance of the same class does not cut off the new one`() {
    // Seen in Settings (SubSettings -> SubSettings): instance 1 pauses, instance 2 resumes, then
    // instance 1 emits ACTIVITY_STOPPED with the same class name.
    val events = listOf(
      on("2026-12-09T10:00", insta, "Sub"),
      off("2026-12-09T10:01", insta, "Sub"),
      on("2026-12-09T10:01", insta, "Sub"),
      AppEvent(at("2026-12-09T10:01"), insta, "Sub", false, stopped = true),
      off("2026-12-09T10:05", insta, "Sub"),
    )
    val u = usage(events, "2026-12-09T12:00")
    assertEquals(5 * MINUTE_MS, u.msByApp[insta])
    assertEquals(1, u.opensByApp[insta])
  }

  @Test fun `stopping a background activity without a pause removes it from the stack cleanly`() {
    // Android sometimes emits ACTIVITY_STOPPED without ACTIVITY_PAUSED when another app takes over.
    val events = listOf(
      on("2026-12-09T10:00", insta, "Main"),
      on("2026-12-09T10:01", launcher, "Home"),
      AppEvent(at("2026-12-09T10:01"), insta, "Main", false, stopped = true),
      off("2026-12-09T10:02", launcher, "Home"),
    )
    val u = usage(events, "2026-12-09T10:10")
    assertEquals(1 * MINUTE_MS, u.msByApp[insta])
  }

  private fun stopped(iso: String, pkg: String, cls: String = "Main") = AppEvent(at(iso), pkg, cls, false, stopped = true)

  // ---- Statistics: time on screen, like Digital Wellbeing ----

  private fun visible(events: List<AppEvent>, nowIso: String) =
    UsageFromEvents.visible(events, at("2026-12-09T04:00"), at(nowIso)).groupBy { it.pkg }
      .mapValues { (_, s) -> s.sumOf { it.end - it.start } }

  @Test fun `an app behind the share sheet goes on counting in Statistics, until Android stops it`() {
    // Seen on the emulator (API 37): Digital Wellbeing counts it, and showed more time than HaltNow.
    val sheet = "com.android.intentresolver"
    val events = listOf(
      on("2026-12-09T10:00", insta),
      off("2026-12-09T10:05", insta), on("2026-12-09T10:05", sheet),
      off("2026-12-09T10:15", sheet), on("2026-12-09T10:15", insta), stopped("2026-12-09T10:15:01", sheet),
      off("2026-12-09T10:20", insta), on("2026-12-09T10:20", launcher), stopped("2026-12-09T10:20", insta),
    )
    assertEquals(20 * MINUTE_MS, visible(events, "2026-12-09T12:00")[insta])
    assertEquals(20 * MINUTE_MS, usage(events, "2026-12-09T12:00", windows = emptyList()).msByApp[insta])
  }

  @Test fun `time on screen ends with the screen, a crash or a clean shutdown, and survives a late stop`() {
    val events = listOf(
      // 1 min: the screen turns off, and the stop never comes.
      on("2026-12-09T10:00", insta), device("2026-12-09T10:01", DeviceEvent.SCREEN_OFF), off("2026-12-09T10:01:01", insta),
      // 2 min: a second activity of the same class, with the stop of the first coming late.
      device("2026-12-09T10:05", DeviceEvent.SCREEN_ON), on("2026-12-09T10:10", insta),
      off("2026-12-09T10:11", insta), on("2026-12-09T10:11", insta), stopped("2026-12-09T10:11:05", insta),
      // A crash: only the stop.
      stopped("2026-12-09T10:12", insta), on("2026-12-09T10:12", launcher),
      // 3 min, then a clean shutdown (screen off before shutdown).
      on("2026-12-09T10:20", insta), device("2026-12-09T10:23", DeviceEvent.SCREEN_OFF),
      device("2026-12-09T10:23:01", DeviceEvent.SHUTDOWN), device("2026-12-09T10:30", DeviceEvent.STARTUP),
    )
    assertEquals(6 * MINUTE_MS, visible(events, "2026-12-09T12:00")[insta])
  }

  @Test fun `unclosed activity at sudden shutdown is dropped like Android UsageStats`() {
    // Seen on Android 17 emulator: Chrome resumed, no pause/stop/screen-off, then DEVICE_SHUTDOWN 20 min later.
    val events = listOf(
      on("2026-12-09T10:00", insta), off("2026-12-09T10:02", insta), stopped("2026-12-09T10:02:01", insta),
      on("2026-12-09T14:08", insta),
      device("2026-12-09T14:28", DeviceEvent.SHUTDOWN),
      device("2026-12-09T15:00", DeviceEvent.STARTUP),
    )
    assertEquals(2 * MINUTE_MS + 1_000L, visible(events, "2026-12-09T16:00")[insta])
  }

  @Test fun `multiple rapid recreations of the same activity class consume late stops one by one`() {
    // Seen on Android 17 emulator: three rapid instances of the same class; two late stops arrive
    // while the third instance is in front and must not drop the active third instance.
    val events = listOf(
      on("2026-12-09T10:00:00", insta), off("2026-12-09T10:00:00", insta),
      on("2026-12-09T10:00:00", insta), off("2026-12-09T10:00:01", insta),
      on("2026-12-09T10:00:01", insta),
      stopped("2026-12-09T10:00:02", insta),
      stopped("2026-12-09T10:00:02", insta),
      off("2026-12-09T10:00:10", insta),
      stopped("2026-12-09T10:00:11", insta),
    )
    assertEquals(11_000L, visible(events, "2026-12-09T12:00")[insta])
  }

  @Test fun `resuming after a brief dialog then closing does not leak a paused activity`() {
    val events = listOf(
      on("2026-12-09T10:00:00", insta),
      off("2026-12-09T10:05:00", insta),
      on("2026-12-09T10:05:03", insta),
      off("2026-12-09T10:05:06", insta),
      stopped("2026-12-09T10:05:07", insta),
    )
    assertEquals(5 * MINUTE_MS + 7_000L, visible(events, "2026-12-09T12:00")[insta])
  }

  // ---- Split screen: both apps stay resumed, and Android says nothing when the focus moves (API 37) ----

  private val clock = "com.google.android.deskclock"

  @Test fun `in split screen both apps count, the total counts the time once`() {
    val events = listOf(on("2026-12-09T10:00", insta), on("2026-12-09T10:01", clock))
    val u = usage(events, "2026-12-09T12:00")
    assertEquals(120 * MINUTE_MS, u.msByApp[insta])
    assertEquals(119 * MINUTE_MS, u.msByApp[clock])
    assertEquals(120 * MINUTE_MS, u.totalMs)
    assertEquals(1, u.opensByApp[insta])
  }

  @Test fun `closing one side of a split screen stops counting that app only`() {
    val events = listOf(
      on("2026-12-09T10:00", insta), on("2026-12-09T10:00", clock),
      off("2026-12-09T10:10", insta), stopped("2026-12-09T10:10", insta),
      off("2026-12-09T10:30", clock), on("2026-12-09T10:30", launcher),
    )
    val u = usage(events, "2026-12-09T12:00")
    assertEquals(10 * MINUTE_MS, u.msByApp[insta])
    assertEquals(30 * MINUTE_MS, u.msByApp[clock])
    assertEquals(30 * MINUTE_MS, u.totalMs)
  }

  @Test fun `locking and unlocking a split screen adds no opens and no time`() {
    // The order seen on the emulator: the pauses come after the screen is off.
    val events = listOf(
      on("2026-12-09T10:00:00", clock), on("2026-12-09T10:00:01", insta),
      device("2026-12-09T10:10:00", DeviceEvent.SCREEN_OFF),
      off("2026-12-09T10:10:02", insta), off("2026-12-09T10:10:02", clock),
      stopped("2026-12-09T10:10:02", insta), stopped("2026-12-09T10:10:02", clock),
      device("2026-12-09T10:20:00", DeviceEvent.SCREEN_ON),
      on("2026-12-09T10:20:00", clock), on("2026-12-09T10:20:00", insta),
      off("2026-12-09T10:25:00", clock), off("2026-12-09T10:25:00", insta), on("2026-12-09T10:25:00", launcher),
    )
    val u = usage(events, "2026-12-09T12:00")
    assertEquals(1, u.opensByApp[clock])
    assertEquals(1, u.opensByApp[insta])
    assertEquals(15 * MINUTE_MS, u.msByApp[clock])
    assertEquals(15 * MINUTE_MS, u.totalMs)
  }

  @Test fun `the last open allowed goes on while the other side of a split screen is used`() {
    fun blocked(events: List<AppEvent>, nowIso: String, shown: Set<String>, frontSince: String): Boolean {
      val u = usage(events, nowIso, shown = shown, frontSince = at(frontSince))
      return BlockEngine.decideApp(state, insta, cond(nowIso, UsageLedger(mapOf("work" to u))), emptySet()) != null
    }
    val events = (0..2).flatMap {
      listOf(on("2026-12-09T10:0$it:00", insta), off("2026-12-09T10:0$it:30", insta), on("2026-12-09T10:0$it:30", launcher), off("2026-12-09T10:0$it:59", launcher))
    }.dropLast(3) + on("2026-12-09T10:02:10", clock)
    // The clock has been in use since 10:03: Instagram's third open, of 3, is still on screen.
    assertEquals(false, blocked(events, "2026-12-09T10:04:00", setOf(insta, clock), "2026-12-09T10:03:00"))
    // Its side is closed: opening it again would be the fourth.
    val closed = events + off("2026-12-09T10:05:00", insta) + stopped("2026-12-09T10:05:00", insta)
    assertEquals(true, blocked(closed, "2026-12-09T10:06:00", setOf(clock), "2026-12-09T10:03:00"))
    assertEquals(true, blocked(closed, "2026-12-09T10:06:00", setOf(insta, clock), "2026-12-09T10:06:00"))
    // Home: the split screen is left, also before Android reports it.
    assertEquals(true, blocked(events, "2026-12-09T10:06:00", setOf(launcher), "2026-12-09T10:06:00"))
  }

  @Test fun `a video in a small window goes on using the limit, without a new open`() {
    // 5 min in front, then in a small window over the launcher and the clock.
    val events = listOf(
      on("2026-12-09T10:00", insta), off("2026-12-09T10:05", insta), on("2026-12-09T10:05", launcher),
      off("2026-12-09T10:10", launcher), on("2026-12-09T10:10", clock),
    )
    val going = usage(events, "2026-12-09T10:20", windows = emptyList())
    assertEquals(20 * MINUTE_MS, going.msByApp[insta])
    assertEquals(20 * MINUTE_MS, going.totalMs)
    assertEquals(1, going.opensByApp[insta])
    // Closed at 10:20.
    assertEquals(20 * MINUTE_MS, usage(events + stopped("2026-12-09T10:20", insta), "2026-12-09T12:00", windows = emptyList()).msByApp[insta])
  }

  @Test fun `an app left without a window stops counting, even if Android never reports its stop`() {
    val events = listOf(
      on("2026-12-09T10:00", insta), off("2026-12-09T10:05", insta), on("2026-12-09T10:05", clock),
      off("2026-12-09T11:00", clock), on("2026-12-09T11:00", insta), off("2026-12-09T11:01", insta), on("2026-12-09T11:01", clock),
    )
    // The window is seen going just before Android's pause, or some minutes after it.
    for ((goneAt, minutes) in listOf("2026-12-09T10:04:59" to 6, "2026-12-09T10:08" to 9)) {
      val windows = listOf(
        WindowChange(at(goneAt), insta, false), WindowChange(at("2026-12-09T11:00"), insta, true),
        WindowChange(at("2026-12-09T11:01"), insta, false),
      )
      assertEquals(minutes * MINUTE_MS, usage(events, "2026-12-09T12:00", windows = windows).msByApp[insta])
    }
  }

  @Test fun `an app that crashes stops counting, even without a pause`() {
    // Android only reports the stop, just before the launcher comes back.
    val events = listOf(
      on("2026-12-09T10:00", insta), stopped("2026-12-09T10:05", insta), on("2026-12-09T10:05", launcher),
    )
    val u = usage(events, "2026-12-09T12:00")
    assertEquals(5 * MINUTE_MS, u.msByApp[insta])
    assertEquals(5 * MINUTE_MS, u.totalMs)
  }

  @Test fun `a crash soon after the screen was off isn't taken for the late stop of that pause`() {
    // Seen on the emulator (API 37): the app went on counting for 4 minutes after crashing.
    val events = listOf(
      on("2026-12-09T10:00:00", insta), device("2026-12-09T10:00:10", DeviceEvent.SCREEN_OFF),
      off("2026-12-09T10:00:12", insta), stopped("2026-12-09T10:00:12", insta),
      device("2026-12-09T10:00:14", DeviceEvent.SCREEN_ON), on("2026-12-09T10:00:14", insta),
      stopped("2026-12-09T10:00:20", insta), on("2026-12-09T10:00:20", launcher),
    )
    assertEquals(16_000L, usage(events, "2026-12-09T12:00").msByApp[insta])
  }

  @Test fun `moving inside an app in split screen isn't a new open, closing and reopening it is`() {
    val events = listOf(
      on("2026-12-09T10:00:00", clock), on("2026-12-09T10:00:00", insta, "Feed"),
      off("2026-12-09T10:05:00", insta, "Feed"), on("2026-12-09T10:05:01", insta, "Story"),
      off("2026-12-09T10:10:00", insta, "Story"), on("2026-12-09T10:20:00", insta, "Feed"),
    )
    assertEquals(2, usage(events, "2026-12-09T12:00").opensByApp[insta])
  }

  @Test fun `an app whose end Android never reported stops counting when the screen turns off`() {
    val events = listOf(
      on("2026-12-09T10:00", insta), on("2026-12-09T10:05", launcher),
      device("2026-12-09T10:10", DeviceEvent.SCREEN_OFF), device("2026-12-09T10:20", DeviceEvent.SCREEN_ON),
    )
    assertEquals(10 * MINUTE_MS, usage(events, "2026-12-09T12:00").msByApp[insta])
  }

  @Test fun `dayStart and dayKey follow local wall clock across DST transitions`() {
    val dayStartMinute = 4 * 60 // 04:00 local time
    // Europe/Rome spring-forward: 2026-03-29 jumps 02:00 -> 03:00 (+01:00 -> +02:00).
    val springBefore = java.time.ZonedDateTime.parse("2026-03-29T03:59+02:00[Europe/Rome]")
    val springAt = java.time.ZonedDateTime.parse("2026-03-29T04:00+02:00[Europe/Rome]")
    assertEquals(java.time.LocalDate.of(2026, 3, 28), Schedule.dayKey(springBefore, dayStartMinute))
    assertEquals(java.time.LocalDate.of(2026, 3, 29), Schedule.dayKey(springAt, dayStartMinute))
    assertEquals(
      springAt.toInstant().toEpochMilli(),
      Schedule.dayStart(springAt.toInstant().toEpochMilli(), dayStartMinute, ROME),
    )

    // Europe/Rome fall-back: 2026-10-25 repeats 02:00-03:00 (+02:00 -> +01:00).
    val fallBefore = java.time.ZonedDateTime.parse("2026-10-25T03:59+01:00[Europe/Rome]")
    val fallAt = java.time.ZonedDateTime.parse("2026-10-25T04:00+01:00[Europe/Rome]")
    assertEquals(java.time.LocalDate.of(2026, 10, 24), Schedule.dayKey(fallBefore, dayStartMinute))
    assertEquals(java.time.LocalDate.of(2026, 10, 25), Schedule.dayKey(fallAt, dayStartMinute))
    assertEquals(
      fallAt.toInstant().toEpochMilli(),
      Schedule.dayStart(fallAt.toInstant().toEpochMilli(), dayStartMinute, ROME),
    )
  }
}
