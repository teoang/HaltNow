package io.github.teoang.haltnow.core

import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Statistics: screen time, unlocks and blocked attempts by day. */
class StatsTest {

  private val h = 3_600_000L
  private val m = 60_000L
  private val start = 1_000_000_000_000L
  private val end = start + 24 * h
  private val insta = "com.instagram.android"
  private val launcher = "launcher"

  @Test
  fun screenTimeSplitsAcrossHoursAndSkipsExcludedApps() {
    val sessions = listOf(
      Session(insta, start + h - 10 * m, start + h + 20 * m, true),
      Session(launcher, start + 2 * h, start + 3 * h, true),
    )
    val d = Stats.usage(DayStats(), sessions, emptyList(), setOf(launcher), start, end)
    assertEquals(30 * m, d.screenMs)
    assertEquals(10 * m, d.screenByHour[0])
    assertEquals(20 * m, d.screenByHour[1])
    assertEquals(mapOf(insta to 30 * m), d.msByApp)
  }

  @Test
  fun splitScreenCountsForBothAppsButOnceAsScreenTime() {
    val sessions = listOf(Session(insta, start, start + 90 * m, true), Session("clock", start + 30 * m, start + 100 * m, true))
    val d = Stats.usage(DayStats(), sessions, emptyList(), emptySet(), start, end)
    assertEquals(mapOf(insta to 90 * m, "clock" to 70 * m), d.msByApp)
    assertEquals(100 * m, d.screenMs)
    assertEquals(listOf(60 * m, 40 * m), d.screenByHour.take(2))
  }

  @Test
  fun sessionsAreClippedToTheDay() {
    val sessions = listOf(Session(insta, start - 5 * m, start + 5 * m, false), Session(insta, end - m, end + m, true))
    val d = Stats.usage(DayStats(), sessions, emptyList(), emptySet(), start, end)
    assertEquals(6 * m, d.screenMs)
    assertEquals(m, d.screenByHour[23])
  }

  @Test
  fun unlocksCountOnlyInsideTheDay() {
    val d = Stats.usage(DayStats(), emptyList(), listOf(start - 1, start, start + 3 * h + 1, end), emptySet(), start, end)
    assertEquals(2, d.unlocks)
    assertEquals(1, d.unlocksByHour[0])
    assertEquals(1, d.unlocksByHour[3])
  }

  @Test
  fun readingUsageKeepsBlockedAttempts() {
    val old = DayStats(blocked = mapOf(BlockGroup.SITE to 2))
    assertEquals(2, Stats.usage(old, emptyList(), emptyList(), emptySet(), start, end).blockedTotal)
  }

  @Test
  fun theSameTargetBlockedAgainSoonIsOneAttempt() {
    assertTrue(Stats.isNewAttempt(null, 0, "Instagram", 1_000))
    assertFalse(Stats.isNewAttempt("Instagram", 1_000, "Instagram", 1_000 + Stats.SAME_ATTEMPT_MS))
    assertTrue(Stats.isNewAttempt("Instagram", 1_000, "Instagram", 1_001 + Stats.SAME_ATTEMPT_MS))
    assertTrue(Stats.isNewAttempt("Instagram", 1_000, "TikTok", 1_100))
  }

  @Test
  fun blockedAttemptsAreGrouped() {
    assertEquals(BlockGroup.SITE, BlockGroup.of(BlockReason.Kind.UNSUPPORTED_BROWSER))
    assertEquals(BlockGroup.SHORT_VIDEO, BlockGroup.of(BlockReason.Kind.REELS))
    assertEquals(BlockGroup.APP, BlockGroup.of(BlockReason.Kind.QUICK_BLOCK))
    var log = Stats.addBlocked(StatsLog(), "2026-12-17", BlockGroup.APP, 5)
    log = Stats.addBlocked(log, "2026-12-17", BlockGroup.APP, 5)
    val d = log.days.getValue("2026-12-17")
    assertEquals(2, d.blocked[BlockGroup.APP])
    assertEquals(2, d.blockedByHour[5])
  }

  private val today = LocalDate.of(2026, 12, 17)

  private fun day(back: Long, screenMs: Long, unlocks: Int = 0) = today.minusDays(back).toString() to DayStats(screenMs = screenMs, unlocks = unlocks)

  @Test
  fun weekAveragesPastDaysAndComparesWithTheWeekBefore() {
    val log = StatsLog(
      mapOf(
        day(0, 10 * m, 1),
        day(1, 2 * h, 40),
        day(2, 4 * h, 60),
        day(8, 5 * h, 90),
      ),
    )
    val s = Stats.summary(log, Stats.Period.WEEK, today)
    assertEquals(3 * h, s.screenMs)
    assertEquals(50, s.unlocks)
    assertEquals(5 * h, s.previousScreenMs)
    assertEquals(7, s.screenBars.size)
    assertEquals(10 * m, s.screenBars.last())
    assertNull(s.screenBars.first())
    assertEquals(today, s.days.last())
  }

  @Test
  fun theFirstDayAveragesTodayAlone() {
    val s = Stats.summary(StatsLog(mapOf(day(0, h, 3))), Stats.Period.MONTH, today)
    assertEquals(h, s.screenMs)
    assertNull(s.previousScreenMs)
  }

  @Test
  fun todayComparesWithYesterday() {
    val s = Stats.summary(StatsLog(mapOf(day(0, h, 3), day(1, 2 * h, 9))), Stats.Period.TODAY, today)
    assertEquals(h, s.screenMs)
    assertEquals(9, s.previousUnlocks)
    assertEquals(24, s.screenBars.size)
  }

  @Test
  fun oldDaysAreDropped() {
    val log = StatsLog(mapOf(day(0, h), day(Stats.KEEP_DAYS + 1, h)), setOf(today.minusDays(Stats.KEEP_DAYS + 1).toString()))
    val pruned = Stats.prune(log, today)
    assertEquals(setOf(today.toString()), pruned.days.keys)
    assertTrue(pruned.final.isEmpty())
  }
}
