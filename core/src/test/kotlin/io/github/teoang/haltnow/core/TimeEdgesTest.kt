package io.github.teoang.haltnow.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TimeEdgesTest {

  private fun next(state: AppState, iso: String) = TimeEdges.next(state, at(iso), ROME)

  @Test
  fun `nothing changes with time without profiles or timers`() {
    assertNull(next(AppState(), "2026-03-02T10:00"))
    assertNull(next(AppState(profiles = listOf(work(enabled = false))), "2026-03-02T10:00"))
  }

  @Test
  fun `schedule end inside the window, next start outside it`() {
    val s = AppState(profiles = listOf(work()))
    // Monday 10:00, inside 9-18.
    assertEquals(at("2026-03-02T18:00"), next(s, "2026-03-02T10:00"))
    // Monday 19:00: Tuesday 9:00.
    assertEquals(at("2026-03-03T09:00"), next(s, "2026-03-02T19:00"))
    // Friday 19:00: next Monday.
    assertEquals(at("2026-03-09T09:00"), next(s, "2026-03-06T19:00"))
    // Exactly at the start: the edge already passed, the next one is the end.
    assertEquals(at("2026-03-02T18:00"), next(s, "2026-03-02T09:00"))
  }

  @Test
  fun `always-on profiles have no schedule edges`() {
    assertNull(next(AppState(profiles = listOf(work().copy(alwaysOn = true))), "2026-03-02T10:00"))
  }

  @Test
  fun `the earliest of pending changes, Dumbphone mode and Vacation Mode`() {
    val base = AppState(profiles = listOf(work()))
    val pending = PendingChange("p", SetStrictMode(false), at("2026-03-02T10:00"), at("2026-03-02T10:01"))
    assertEquals(at("2026-03-02T10:01"), next(base.copy(pending = listOf(pending)), "2026-03-02T10:00:30"))
    val quick = base.copy(quickBlock = QuickBlock(at("2026-03-02T10:15")))
    assertEquals(at("2026-03-02T10:15"), next(quick, "2026-03-02T10:00"))
    val vacation = base.copy(settings = Settings(vacation = Vacation(at("2026-03-02T12:00"), at("2026-03-05T12:00"))))
    assertEquals(at("2026-03-02T12:00"), next(vacation, "2026-03-02T10:00"))
    // Past timers are ignored.
    assertEquals(at("2026-03-02T18:00"), next(quick, "2026-03-02T11:00"))
  }

  @Test
  fun `daily limits add the reset of the day`() {
    val limited = work().copy(alwaysOn = true, limits = listOf(Limit("l", LimitKind.MINUTES_ALL_APPS, amount = 30)))
    val s = AppState(profiles = listOf(limited))
    // Default day start is 04:00.
    assertEquals(at("2026-03-03T04:00"), next(s, "2026-03-02T23:00"))
    assertEquals(at("2026-03-02T04:00"), next(s, "2026-03-02T01:00"))
  }

  @Test
  fun `edges follow daylight saving time`() {
    // Europe/Rome moves to summer time on 2026-03-29: 9:00 is still 9:00 local.
    val s = AppState(profiles = listOf(work().copy(days = (1..7).toSet())))
    assertEquals(at("2026-03-29T09:00"), next(s, "2026-03-28T19:00"))
  }
}
