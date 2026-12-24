package io.github.teoang.haltnow.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Pausing one profile: the same rules as Vacation Mode, for that profile alone. */
class PauseTest {

  private val now = at("2026-12-09T10:00")
  private val insta = "com.instagram.android"
  private val allowed = setOf("io.github.teoang.haltnow")
  private val lunch = Pause(at("2026-12-09T09:00"), at("2026-12-09T12:00"))

  private fun paused(p: Pause?) = strict(work().copy(pause = p))

  @Test fun `a paused profile blocks nothing while the pause runs, and blocks again after`() {
    val s = paused(lunch)
    assertNull(BlockEngine.decideApp(s, insta, cond("2026-12-09T10:00"), allowed))
    assertNotNull(BlockEngine.decideApp(s, insta, cond("2026-12-09T12:00"), allowed))
    // A pause that hasn't started yet doesn't stop the profile.
    val later = paused(lunch.copy(startsAt = at("2026-12-09T11:00")))
    assertNotNull(BlockEngine.decideApp(later, insta, cond("2026-12-09T10:00"), allowed))
    assertTrue(s.isPaused(s.profile("work")!!, now))
  }

  @Test fun `the end of a profile's pause counts only when it outlasts a vacation`() {
    val p = Profile(id = "p", name = "P", pause = Pause(startsAt = 0, endsAt = 200))
    fun end(vacation: Pause?) = AppState(settings = Settings(vacation = vacation), profiles = listOf(p)).ownPauseEnd(p, now = 100)
    assertEquals(200L, end(null))
    assertEquals(200L, end(Pause(0, 150)))
    assertEquals(null, end(Pause(0, 300)))
    // Not started yet.
    assertEquals(200L, end(Pause(150, 300)))
  }

  @Test fun `the pause of one profile leaves the others blocking`() {
    val other = work().copy(id = "other", name = "Other")
    val s = strict(work().copy(pause = lunch), other)
    val r = BlockEngine.decideApp(s, insta, cond("2026-12-09T10:00"), allowed)!!
    assertEquals("other", r.profileId)
  }

  @Test fun `pausing or making the pause longer waits, shortening or resuming is immediate`() {
    assertNotNull(TimeDelay.submit(paused(null), SetPause("work", lunch), now, newId()).queued)
    val s = paused(lunch)
    assertNotNull(TimeDelay.submit(s, SetPause("work", lunch.copy(endsAt = at("2026-12-09T13:00"))), now, newId()).queued)
    assertNotNull(TimeDelay.submit(s, SetPause("work", lunch.copy(startsAt = at("2026-12-09T08:00"))), now, newId()).queued)
    val shorter = TimeDelay.submit(s, SetPause("work", lunch.copy(endsAt = at("2026-12-09T11:00"))), now, newId())
    assertNull(shorter.queued)
    assertEquals(at("2026-12-09T11:00"), shorter.state.profile("work")!!.pause!!.endsAt)
    val resumed = TimeDelay.submit(s, SetPause("work", null), now, newId())
    assertNull(resumed.queued)
    assertNull(resumed.state.profile("work")!!.pause)
  }

  @Test fun `a pause that is over counts as none`() {
    val over = Pause(at("2026-12-08T09:00"), at("2026-12-08T12:00"))
    assertFalse(over.isSet(now))
    assertNotNull(TimeDelay.submit(paused(over), SetPause("work", lunch), now, newId()).queued)
  }

  @Test fun `turning a profile off drops its pause`() {
    val off = SetEnabled("work", false).apply(paused(lunch))
    assertNull(off.profile("work")!!.pause)
    val on = SetEnabled("work", true).apply(paused(lunch))
    assertEquals(lunch, on.profile("work")!!.pause)
  }

  @Test fun `a new profile starts with no pause`() {
    val s = CreateProfile(work().copy(id = "new", pause = lunch)).apply(strict())
    assertNull(s.profile("new")!!.pause)
  }

  @Test fun `the pause starting and ending are time edges`() {
    val later = Pause(at("2026-12-09T11:00"), at("2026-12-09T11:30"))
    assertEquals(at("2026-12-09T11:00"), TimeEdges.next(paused(later), now, ROME))
    assertEquals(at("2026-12-09T11:30"), TimeEdges.next(paused(later), at("2026-12-09T11:00"), ROME))
  }

  @Test fun `a paused profile watches no place`() {
    val place = Place("Office", 45.0, 9.0, 200, id = "office")
    val s = strict(work().copy(alwaysOn = true, places = listOf(place), pause = lunch))
    assertTrue(PlaceStates.wanted(s, now, ROME).isEmpty())
    assertFalse(PlaceStates.wanted(s, at("2026-12-09T12:00"), ROME).isEmpty())
  }

  @Test fun `restoring a backup disables profiles and clears their pauses`() {
    val backup = Backup.of(paused(lunch))
    val restored = RestoreBackup(backup).apply(paused(lunch))
    assertFalse(restored.profile("work")!!.enabled)
    assertEquals(null, restored.profile("work")!!.pause)
  }

  @Test fun `the next day starts at the day start of Settings`() {
    val s = strict()
    assertEquals(at("2026-12-10T04:00"), UsageFromEvents.nextDayStart(s, now, ROME))
    assertEquals(at("2026-12-09T04:00"), UsageFromEvents.nextDayStart(s, at("2026-12-09T02:00"), ROME))
  }
}
