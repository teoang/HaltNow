package io.github.teoang.haltnow.core

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** `Count background playback`. */
class PlaybackTest {
  private val music = "com.spotify.music"
  private val pods = "au.com.shiftyjelly.pocketcasts"
  private val start = at("2026-12-09T10:00")
  private val rule = AppRule.limited(30, null).copy(countPlayback = true)

  @After fun resetCategories() {
    Categories.byPackage = emptyMap()
  }

  private fun state(r: AppRule) = strict(work().copy(appRules = mapOf(music to r)))

  private fun played(pkg: String, from: Int, to: Int) = Play(pkg, start + from * MINUTE_MS, start + to * MINUTE_MS)

  /** The ledger at [now], with [plays] and [events], counted since 10:00. */
  private fun AppState.count(now: String, plays: List<Play>, sessions: Map<String, UseSession> = emptyMap(), vararg events: AppEvent): Conditions {
    val saved = UsageLedger(active = ActiveLog(recordedUntil = start), plays = plays, sessions = sessions)
    val c = cond(now)
    val counted = UsageTracker().countedAt(this, c).count(saved, this, c, events.toList(), emptySet(), 0, emptySet())
    return c.copy(usage = counted.copy(sessions = Openings.update(this, c.copy(usage = counted))))
  }

  private fun Conditions.minutes() = usage.byProfile.getValue("work").let { (it.msByApp[music] ?: 0) / MINUTE_MS to it.totalMs / MINUTE_MS }

  @Test fun `what plays counts once with the time on screen, and not as screen time`() {
    val onScreen = arrayOf(AppEvent(start, music, "Main", true), AppEvent(start + 5 * MINUTE_MS, music, "Main", false), AppEvent(start + 5 * MINUTE_MS, music, "Main", false, stopped = true))
    val plays = listOf(played(music, 2, 20))
    assertEquals(20L to 5L, state(rule).count("2026-12-09T10:20", plays, events = onScreen).minutes())
    assertEquals("switched off", 5L to 5L, state(rule.copy(countPlayback = false)).count("2026-12-09T10:20", plays, events = onScreen).minutes())
  }

  @Test fun `it's paused when the time of the day is used up`() {
    val s = state(rule)
    val c = s.count("2026-12-09T10:20", listOf(played(music, 0, 20)))
    assertFalse(Playback.mustPause(s, music, c))
    assertEquals(10 * MINUTE_MS, Playback.leftMs(s, music, c))
    val over = s.count("2026-12-09T10:30", listOf(played(music, 0, 30)))
    assertTrue(Playback.mustPause(s, music, over))
    assertNull(Playback.leftMs(s, music, over))
  }

  @Test fun `an app that asks can't play until it's opened, one with a fixed time plays that long`() {
    val use = AppRule.limited(null, null).copy(breakMinutes = 60, countPlayback = true)
    val none = cond("2026-12-09T10:00")
    assertTrue(Playback.mustPause(state(use), music, none))
    val fixed = state(use.copy(fixedStayMinutes = 15))
    assertFalse(Playback.mustPause(fixed, music, none))
    val running = Openings.start(fixed, music, null, none).sessions
    val c = fixed.count("2026-12-09T10:10", listOf(played(music, 0, 10)), running)
    assertEquals(5 * MINUTE_MS, Playback.leftMs(fixed, music, c))
    val over = fixed.count("2026-12-09T10:15", listOf(played(music, 0, 15)), running)
    assertTrue(Playback.mustPause(fixed, music, over))
  }

  @Test fun `the apps of a category share it`() {
    Categories.byPackage = mapOf(music to "audio", pods to "audio")
    val s = strict(work().copy(categoryRules = mapOf("audio" to CategoryRule(rule))))
    val c = s.count("2026-12-09T10:30", listOf(played(music, 0, 15), played(pods, 15, 30)))
    assertTrue(Playback.mustPause(s, music, c))
  }

  @Test fun `an app stays in the list while it plays, and starts again after a pause`() {
    var l = Playback.record(emptyList(), emptySet(), setOf(music), 100)
    l = Playback.record(l, setOf(music), setOf(music, pods), 200)
    l = Playback.record(l, setOf(music, pods), setOf(pods), 300)
    l = Playback.record(l, setOf(pods), setOf(pods, music), 400)
    assertEquals(listOf(Play(music, 100, 300), Play(pods, 200, 400), Play(music, 400, 400)), l)
  }
}
