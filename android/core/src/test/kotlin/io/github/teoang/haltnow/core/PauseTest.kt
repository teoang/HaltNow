package io.github.teoang.haltnow.core

import io.github.teoang.haltnow.core.sections.SectionCatalog
import io.github.teoang.haltnow.core.sections.blocking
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

  // ---- Unblocking one thing ----

  private val youtube = "com.google.android.youtube"
  private val c = cond("2026-12-09T10:00")
  private fun AppState.unblock(target: String) = copy(unblocked = mapOf(target to lunch))

  @Test fun `an unblocked app opens whichever profiles block it, and is blocked again after`() {
    val s = strict(work(), work().copy(id = "other", name = "Other")).unblock(UnblockTarget.app(insta))
    assertNull(BlockEngine.decideApp(s, insta, c, allowed))
    assertNotNull(BlockEngine.decideApp(s, youtube, c, allowed))
    assertNotNull(BlockEngine.decideApp(s, insta, cond("2026-12-09T12:00"), allowed))
    assertEquals(UnblockTarget.app(youtube), BlockEngine.decideApp(s, youtube, c, allowed)!!.target)
  }

  @Test fun `an unblock never opens Dumbphone mode, nor offers to`() {
    val s = strict(work()).unblock(UnblockTarget.app(insta)).copy(quickBlock = QuickBlock(at("2026-12-09T11:00")))
    val r = BlockEngine.decideApp(s, insta, c, allowed)!!
    assertEquals(BlockReason.Kind.QUICK_BLOCK, r.kind)
    assertNull(r.target)
  }

  @Test fun `a section stays blocked when its app is unblocked, and the other way round`() {
    val s = strict(work().copy(sections = blocking(SectionCatalog.YOUTUBE_SHORTS)))
    val app = s.unblock(UnblockTarget.app(youtube))
    assertNull(BlockEngine.decideApp(app, youtube, c, allowed))
    val shorts = BlockEngine.decideSection(app, c, SectionCatalog.YOUTUBE_SHORTS)!!
    val section = s.unblock(shorts.target!!)
    assertNull(BlockEngine.decideSection(section, c, SectionCatalog.YOUTUBE_SHORTS))
    assertNotNull(BlockEngine.decideApp(section, youtube, c, allowed))
  }

  @Test fun `unblocking a link opens only that part, unblocking the site all of it`() {
    val s = strict(work().copy(sites = setOf("reddit.com")), work().copy(id = "other", sites = setOf("reddit.com/r/popular")))
    val link = s.unblock(UnblockTarget.site("reddit.com/r/popular"))
    assertNull(BlockEngine.decideSite(link, "www.reddit.com/r/popular/top", c))
    assertNotNull(BlockEngine.decideSite(link, "reddit.com/r/android", c))
    val target = BlockEngine.decideSite(s, "old.reddit.com/r/android", c)!!.target!!
    assertEquals(UnblockTarget.site("reddit.com"), target)
    assertNull(BlockEngine.decideSite(s.unblock(target), "reddit.com/r/popular", c))
    // Not on the list of allowed sites: only the one that was opened.
    val allow = strict(work().copy(siteMode = BlockMode.ALL_EXCEPT))
    val one = allow.unblock(BlockEngine.decideSite(allow, "www.reddit.com/r/x", c)!!.target!!)
    assertNull(BlockEngine.decideSite(one, "reddit.com", c))
    assertNotNull(BlockEngine.decideSite(one, "youtube.com", c))
  }

  @Test fun `unblocking waits for the Time Delay, blocking again is immediate`() {
    val target = UnblockTarget.app(insta)
    val asked = TimeDelay.submit(strict(work()), SetUnblock(target, lunch), now, newId())
    assertNotNull(asked.queued)
    assertNotNull(BlockEngine.decideApp(asked.state, insta, c, allowed))
    assertEquals(asked.queued!!.appliesAt, asked.state.unblockStart(target, now))
    // Giving it up while it waits.
    assertTrue(TimeDelay.submit(asked.state, SetUnblock(target, null), now, newId()).state.pending.isEmpty())
    val applied = TimeDelay.applyDue(asked.state, asked.queued!!.appliesAt)
    assertNull(BlockEngine.decideApp(applied, insta, cond("2026-12-09T11:00"), allowed))
    assertEquals(lunch.endsAt, TimeEdges.next(applied, at("2026-12-09T11:30"), ROME))
    val again = TimeDelay.submit(applied, SetUnblock(target, null), now, newId())
    assertNull(again.queued)
    assertNotNull(BlockEngine.decideApp(again.state, insta, c, allowed))
  }

  @Test fun `unblocks are saved, missing in older data, and dropped by a restored backup`() {
    val s = strict(work()).unblock(UnblockTarget.site("reddit.com"))
      .let { TimeDelay.submit(it, SetUnblock(UnblockTarget.app(insta), lunch), now, newId()).state }
    assertEquals(s, StateCodec.decode(StateCodec.encode(s)))
    assertTrue(StateCodec.decode("{}").unblocked.isEmpty())
    assertTrue(RestoreBackup(Backup.of(s)).apply(s).unblocked.isEmpty())
    assertTrue(Backup.sanitizeRestored(s).unblocked.isEmpty())
  }

  @Test fun `an unblock is independent from profile pause, vacation and daily limits`() {
    val limited = work().copy(
      appRules = mapOf(insta to AppRule.limited(minutes = 10, opens = null)),
      pause = Pause(at("2026-12-09T09:00"), at("2026-12-09T11:00")),
    )
    val usage = UsageLedger(byProfile = mapOf("work" to ProfileUsage("2026-12-09", mapOf(insta to 15 * MINUTE_MS))))
    val s = strict(limited, work().copy(id = "other", name = "Other"))
      .unblock(UnblockTarget.app(insta))
    // Even with the profile pause removed and the daily limit spent, the unblock keeps the app open.
    val resumed = SetPause("work", null).apply(s)
    assertNull(BlockEngine.decideApp(resumed, insta, cond("2026-12-09T11:30", usage), allowed))
    // Cancelling the unblock restores the block immediately across profiles, while the pause stays independent.
    val blocked = SetUnblock(UnblockTarget.app(insta), null).apply(s)
    assertEquals("other", BlockEngine.decideApp(blocked, insta, cond("2026-12-09T10:00", usage), allowed)!!.profileId)
    assertNotNull(blocked.profile("work")!!.pause)
  }

  @Test fun `unblockWaiting reports the effective window after the Time Delay or scheduled start`() {
    val target = UnblockTarget.app(insta)
    val asked = TimeDelay.submit(strict(work()), SetUnblock(target, lunch), now, newId())
    val waiting = asked.state.unblockWaiting(target, now)
    assertEquals(Pause(asked.queued!!.appliesAt, lunch.endsAt), waiting)
    // A future start without Time Delay reports that scheduled window.
    val future = Pause(at("2026-12-09T11:00"), at("2026-12-09T12:00"))
    val scheduled = strict(work()).copy(unblocked = mapOf(target to future))
    assertEquals(future, scheduled.unblockWaiting(target, now))
    assertNull(scheduled.unblockWaiting(target, at("2026-12-09T11:00")))
  }
}
