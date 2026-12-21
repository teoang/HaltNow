package io.github.teoang.haltnow.ui.components

import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** #18: the Vacation Mode and Pause pickers offer nothing in the past. */
class NotBeforeTest {

  private val zone = ZoneId.of("Europe/Rome")
  private val today = LocalDate.of(2026, 12, 10)

  /** 2026-12-10 14:30:45 in Rome. */
  private val now = today.atTime(14, 30, 45).atZone(zone).toInstant().toEpochMilli()

  private fun utcDay(d: LocalDate) = d.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()

  @Test fun `past days can't be picked, today and later can`() {
    assertFalse(NotBefore.date(utcDay(today.minusDays(1)), now, zone))
    assertTrue(NotBefore.date(utcDay(today), now, zone))
    assertTrue(NotBefore.date(utcDay(today.plusDays(1)), now, zone))
  }

  @Test fun `today only offers times from now on`() {
    assertFalse(NotBefore.time(today, 14, 29, now, zone))
    assertTrue(NotBefore.time(today, 14, 30, now, zone))
    assertTrue(NotBefore.time(today, 18, 0, now, zone))
    assertTrue(NotBefore.time(today.plusDays(1), 0, 0, now, zone))
  }

  @Test fun `the end can't be at or before the start`() {
    val start = today.atTime(16, 0).atZone(zone).toInstant().toEpochMilli()
    val notBefore = maxOf(start, now) + 60_000L
    assertFalse(NotBefore.time(today, 16, 0, notBefore, zone))
    assertTrue(NotBefore.time(today, 16, 1, notBefore, zone))
  }

  @Test fun `current year stays selectable even when editing a date in next year`() {
    assertFalse(NotBefore.year(2025, now, zone))
    assertTrue(NotBefore.year(2026, now, zone))
    assertTrue(NotBefore.year(2027, now, zone))
  }
}
