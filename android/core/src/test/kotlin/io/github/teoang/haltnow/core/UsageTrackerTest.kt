package io.github.teoang.haltnow.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class UsageTrackerTest {
  private val insta = "com.instagram.android"
  private val limited = strict(work().copy(appRules = mapOf(insta to AppRule.limited(30, null))))
  private val free = strict(work())

  private fun count(tracker: UsageTracker, state: AppState, now: String, saved: UsageLedger = UsageLedger(), places: Map<String, PlaceStatus> = emptyMap(), vararg events: AppEvent) =
    tracker.count(saved, state, cond(now, places = places), events.toList(), setOf(insta), 0, emptySet())

  private fun minutes(l: UsageLedger) = (l.byProfile["work"]?.msByApp?.get(insta) ?: 0) / MINUTE_MS

  private val used = AppEvent(at("2026-12-09T10:00"), insta, "Main", true)

  @Test fun `the time up to now is of the rules and places of the last count`() {
    val placed = strict(work().copy(appRules = mapOf(insta to AppRule.limited(30, null)), places = listOf(Place("Home", 45.0, 9.0, 200))))
    val inside = mapOf("work" to PlaceStatus.INSIDE)
    val outside = mapOf("work" to PlaceStatus.OUTSIDE)
    val saved = UsageLedger(active = ActiveLog(recordedUntil = at("2026-12-09T10:00")))
    val wasInside = UsageTracker().countedAt(placed, cond("2026-12-09T10:00", places = inside))
    val wasOutside = UsageTracker().countedAt(placed, cond("2026-12-09T10:00", places = outside))
    assertEquals(10, minutes(count(wasInside, placed, "2026-12-09T10:10", saved, outside, used)))
    assertEquals(0, minutes(count(wasOutside, placed, "2026-12-09T10:10", saved, inside, used)))
    assertEquals("the first count has only the places of now", 10, minutes(count(UsageTracker(), placed, "2026-12-09T10:10", saved, inside, used)))
  }

  @Test fun `a new limit doesn't count the time before it`() {
    val saved = UsageLedger(active = ActiveLog(recordedUntil = at("2026-12-09T10:00")))
    val before = UsageTracker().countedAt(free, cond("2026-12-09T10:00"))
    assertEquals(0, minutes(count(before, limited, "2026-12-09T10:10", saved, events = arrayOf(used))))
  }

  @Test fun `a limit just removed is still counted up to now`() {
    val c = cond("2026-12-09T10:00")
    assertTrue(UsageTracker().countedAt(limited, c).hasLimits(free))
    assertTrue(UsageTracker().countedAt(free, c).hasLimits(limited))
    assertFalse(UsageTracker().countedAt(free, c).hasLimits(free))
    assertFalse(UsageTracker().hasLimits(free))
    assertFalse("switched off", UsageTracker().hasLimits(limited.copy(profiles = limited.profiles.map { it.copy(enabled = false) })))
  }

  @Test fun `a small window counts until HaltNow sees it gone`() {
    val paused = AppEvent(at("2026-12-09T10:05"), insta, "Main", false)
    val shown = UsageTracker().onWindows(setOf(insta), at("2026-12-09T10:00"))
    val gone = shown.onWindows(setOf(insta), at("2026-12-09T10:06")).onWindows(emptySet(), at("2026-12-09T10:08"))
    assertEquals(20, minutes(count(shown, limited, "2026-12-09T10:20", events = arrayOf(used, paused))))
    assertEquals(8, minutes(count(gone, limited, "2026-12-09T10:20", events = arrayOf(used, paused))))
    // The clock went back before the window was gone: that change isn't known yet.
    val back = gone.since(at("2026-12-09T00:00"), at("2026-12-09T10:07"))
    assertEquals(20, minutes(count(back, limited, "2026-12-09T10:20", events = arrayOf(used, paused))))
  }

  @Test fun `waits of earlier days are dropped, one still going on is kept`() {
    val old = Wait(insta, at("2026-12-08T10:00"), at("2026-12-08T10:01"))
    val open = Wait(insta, at("2026-12-08T23:59"))
    val counted = count(UsageTracker(), limited, "2026-12-09T10:00", UsageLedger(waits = listOf(old, open)))
    assertEquals(listOf(open), counted.waits)
  }

  private fun next(usedMs: Long, state: AppState = limited): NextLimit {
    val usage = UsageLedger(byProfile = mapOf("work" to ProfileUsage("2026-12-09", msByApp = mapOf(insta to usedMs))))
    return NextLimit.of(state, cond("2026-12-09T10:00", usage), setOf(insta))
  }

  @Test fun `counts again when the last minute starts, then when the limit runs out`() {
    assertEquals(NextLimit(null, 9 * MINUTE_MS), next(20 * MINUTE_MS))
    assertEquals(NextLimit(MINUTE_MS, MINUTE_MS), next(29 * MINUTE_MS))
    assertEquals("not before a second", NextLimit(null, 1_000), next(29 * MINUTE_MS - 1))
    assertEquals(NextLimit(200, 1_000), next(30 * MINUTE_MS - 200))
    assertEquals(NextLimit.NONE, next(30 * MINUTE_MS))
  }

  @Test fun `a countdown always shown counts again only when the limit runs out`() {
    val always = limited.copy(settings = limited.settings.copy(persistentPill = setOf(TimePill.DAILY_LIMITS)))
    assertEquals(NextLimit(10 * MINUTE_MS, 10 * MINUTE_MS), next(20 * MINUTE_MS, always))
  }

  @Test fun `the first break to end is looked at just after it`() {
    fun breaks(vararg until: Long?) = UsageLedger(sessions = until.withIndex().associate { (i, u) -> "work/$i" to UseSession(5, "2026-12-09", 0, u) })
    assertEquals(null, NextLimit.breakEndIn(breaks(null), 1_000))
    assertEquals(501L, NextLimit.breakEndIn(breaks(null, 9_000, 1_500), 1_000))
    assertEquals(1L, NextLimit.breakEndIn(breaks(500), 1_000))
  }
}
