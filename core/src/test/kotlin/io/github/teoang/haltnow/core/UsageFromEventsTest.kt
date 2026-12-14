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
      apps = emptySet(),
      limits = listOf(
        Limit("m", LimitKind.MINUTES_PER_APP, insta, 30),
        Limit("o", LimitKind.OPENS_PER_APP, insta, 3),
      ),
    ),
  )

  private fun on(iso: String, pkg: String, cls: String = "Main") = AppEvent(at(iso), pkg, cls, true)
  private fun off(iso: String, pkg: String, cls: String = "Main") = AppEvent(at(iso), pkg, cls, false)

  private fun usage(events: List<AppEvent>, nowIso: String, log: ActiveLog = ActiveLog()): ProfileUsage {
    val c = cond(nowIso)
    val recorded = UsageFromEvents.record(log, state, c)
    val sessions = UsageFromEvents.sessions(events, UsageFromEvents.dayStart(state, c.now, c.zone), c.now)
    return UsageFromEvents.usage(state, recorded, sessions, setOf(launcher), c).getValue("work")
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

  @Test fun `a gap in the record is filled from the rules, so a stopped HaltNow loses nothing`() {
    // Last recorded at 9:30, HaltNow stopped until 11:00.
    val log = ActiveLog(mapOf("work" to listOf(Span(at("2026-12-09T09:00"), at("2026-12-09T09:30")))), at("2026-12-09T09:30"))
    val events = listOf(on("2026-12-09T10:00", insta), off("2026-12-09T10:20", insta))
    assertEquals(20 * MINUTE_MS, usage(events, "2026-12-09T11:00", log).msByApp[insta])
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
      work().copy(apps = emptySet(), limits = listOf(Limit("o", LimitKind.OPENS_PER_APP, insta, 1))),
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
}
