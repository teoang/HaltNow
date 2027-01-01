package io.github.teoang.haltnow.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** `Check in`: when it asks, in which apps, and what waits. */
class CheckInTest {
  private val app = "com.instagram.android"
  private val noon = cond("2026-12-09T12:00")
  private val always: (String) -> Int? = { 10 }
  private fun min(n: Int) = n * MINUTE_MS

  private fun profile(rule: AppRule, minutes: Int? = 10, id: String = "p") =
    Profile(id = id, name = id, enabled = true, alwaysOn = true, appRules = mapOf(app to rule), checkInMinutes = minutes)

  private fun minutes(vararg p: Profile, edit: (AppState) -> AppState = { it }) = CheckIns.minutes(edit(strict(*p)), app, noon)

  @Test fun `a short time away is the same use, a longer one starts again`() {
    val left = CheckIns().seen(setOf(app), 0).seen(emptySet(), min(6))
    val back = min(6) + CheckIns.AWAY_MS
    val soon = left.seen(setOf(app), back)
    assertNull(soon.due(back + min(4) - 1, always))
    assertEquals("the time away doesn't count", app, soon.due(back + min(4), always))
    assertEquals(min(10), left.seen(setOf(app), back + 1).nextIn(back + 1, always))
  }

  @Test fun `after keep going it asks later, however long the answer took`() {
    val asked = CheckIns().seen(setOf(app), 0).asked(min(10)).seen(emptySet(), min(10))
    val kept = asked.kept(app, min(15)).seen(setOf(app), min(15))
    assertEquals(min(CheckIns.KEEP_GOING_MINUTES), kept.nextIn(min(15), always))
    assertEquals(min(45), kept.nextIn(min(15)) { 45 })
  }

  @Test fun `two apps aren't asked about one right after the other`() {
    val both = CheckIns().seen(setOf(app, "other"), 0).asked(min(10)).kept(app, min(10)).seen(setOf(app, "other"), min(10))
    assertNull(both.due(min(10), always))
    assertEquals(CheckIns.BETWEEN_MS, both.nextIn(min(10), always))
    assertEquals("other", both.due(min(11), always))
  }

  @Test fun `it asks in apps with a limit or a pause, after the shortest time`() {
    assertEquals(10, minutes(profile(AppRule.limited(60, null))))
    assertEquals(5, minutes(profile(AppRule.limited(60, null)), profile(AppRule.limited(90, null), 5, "q")))
    assertNull(minutes(profile(AppRule.ALLOWED)))
    assertNull(minutes(profile(AppRule.limited(60, null), minutes = null)))
    assertNull(minutes(profile(AppRule.limited(60, null)).copy(enabled = false)))
  }

  @Test fun `it doesn't ask with a time per use, in any profile, or when the limit is almost over`() {
    val timed = profile(AppRule.limited(60, null).copy(breakMinutes = 5), minutes = null, id = "q")
    assertNull(minutes(profile(AppRule.limited(60, null)), timed))
    assertNull(minutes(profile(AppRule.limited(1, null))))
  }

  @Test fun `turning it off or asking later waits, the rest doesn't`() {
    fun waits(from: Int?, to: Int?): Boolean {
      val before = profile(AppRule.limited(60, null), from)
      val state = strict(before)
      val (after, queued) = TimeDelay.submitAll(state, ProfileDiff.changes(before, before.copy(checkInMinutes = to), state = state), noon.now, newId())
      assertEquals(if (queued.isEmpty()) to else from, after.profile("p")!!.checkInMinutes)
      return queued.isNotEmpty()
    }
    assertEquals(listOf(true, true, false, false), listOf(waits(10, null), waits(10, 15), waits(10, 5), waits(null, 60)))
  }
}
