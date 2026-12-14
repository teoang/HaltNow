package io.github.teoang.haltnow.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** SPEC §3: Time Delay. */
class TimeDelayTest {

  private val now = at("2026-12-09T10:00")

  @Test fun `setup mode applies everything immediately`() {
    val s = strict(work()).copy(settings = Settings(strictMode = false))
    val r = TimeDelay.submit(s, SetEnabled("work", false), now, newId())
    assertNull(r.queued)
    assertFalse(r.state.profile("work")!!.enabled)
  }

  @Test fun `Strict Mode - on is immediate, off waits, then rules change right away`() {
    val setup = strict(work()).copy(settings = strict().settings.copy(strictMode = false))
    val on = TimeDelay.submit(setup, SetStrictMode(true), now, newId())
    assertNull(on.queued)
    assertTrue(on.state.settings.strictMode)

    val off = TimeDelay.submit(on.state, SetStrictMode(false), now, newId())
    assertEquals(now + 3600_000, off.queued!!.appliesAt)
    assertTrue(off.state.settings.strictMode)

    val applied = off.queued!!.change.apply(off.state)
    assertNull(TimeDelay.submit(applied, SetEnabled("work", false), now, newId()).queued)
  }

  @Test fun `Prevent bypasses - off waits with and without Strict Mode, on is immediate`() {
    for (strictMode in listOf(true, false)) {
      val s = strict().copy(settings = strict().settings.copy(strictMode = strictMode, preventBypasses = true))
      assertNotNull(TimeDelay.submit(s, SetPreventBypasses(false), now, newId()).queued)
      val off = s.copy(settings = s.settings.copy(preventBypasses = false))
      assertNull(TimeDelay.submit(off, SetPreventBypasses(true), now, newId()).queued)
    }
  }

  @Test fun `a waiting Strict Mode off survives encode and decode`() {
    val r = TimeDelay.submit(strict(), SetStrictMode(false), now, newId())
    assertEquals(r.state, StateCodec.decode(StateCodec.encode(r.state)))
  }

  @Test fun `tightening is immediate`() {
    val r = TimeDelay.submit(strict(work()), SetApp("work", "com.reddit.frontpage", true), now, newId())
    assertNull(r.queued)
    assertTrue("com.reddit.frontpage" in r.state.profile("work")!!.apps)
  }

  @Test fun `loosening waits for D`() {
    val r = TimeDelay.submit(strict(work()), SetApp("work", "com.instagram.android", false), now, newId())
    assertNotNull(r.queued)
    assertEquals(now + 3600_000, r.queued!!.appliesAt)
    assertTrue("com.instagram.android" in r.state.profile("work")!!.apps)
  }

  @Test fun `queued change applies on its own after D`() {
    val r = TimeDelay.submit(strict(work()), SetEnabled("work", false), now, newId())
    val before = TimeDelay.applyDue(r.state, now + 3599_999)
    assertTrue(before.profile("work")!!.enabled)
    val after = TimeDelay.applyDue(r.state, now + 3600_000)
    assertFalse(after.profile("work")!!.enabled)
    assertTrue(after.pending.isEmpty())
  }

  @Test fun `turning a profile off waits even outside its hours`() {
    // Saturday: Work is outside its schedule but on.
    val r = TimeDelay.submit(strict(work()), SetEnabled("work", false), at("2026-12-12T10:00"), newId())
    assertNotNull(r.queued)
  }

  @Test fun `a profile that is off can be edited freely`() {
    val r = TimeDelay.submit(strict(work(enabled = false)), SetApp("work", "com.instagram.android", false), now, newId())
    assertNull(r.queued)
  }

  @Test fun `increasing D is immediate, decreasing waits for the current D`() {
    val up = TimeDelay.submit(strict(), SetDelay(7200), now, newId())
    assertNull(up.queued)
    assertEquals(7200, up.state.settings.delaySeconds)

    val down = TimeDelay.submit(strict(), SetDelay(1800), now, newId())
    assertEquals(now + 3600_000, down.queued!!.appliesAt)
  }

  @Test fun `D can't go above 7 days`() {
    val r = TimeDelay.submit(strict(), SetDelay(30 * 86_400L), now, newId())
    assertNull(r.queued)
    assertEquals(7 * 86_400L, r.state.settings.delaySeconds)
  }

  @Test fun `D of zero makes loosening immediate`() {
    val r = TimeDelay.submit(strict(work(), delaySeconds = 0), SetEnabled("work", false), now, newId())
    assertNull(r.queued)
  }

  @Test fun `a queued change keeps the D it was queued with`() {
    var s = TimeDelay.submit(strict(work()), SetEnabled("work", false), now, newId()).state
    s = TimeDelay.submit(s, SetDelay(10 * 3600), now + 1000, newId()).state
    assertEquals(now + 3600_000, s.pending.single { it.change is SetEnabled }.appliesAt)
  }

  @Test fun `a new change on the same field cancels the waiting one`() {
    var s = TimeDelay.submit(strict(work()), SetStart("work", 10 * 60), now, newId()).state
    assertEquals(1, s.pending.size)
    // Back to 09:00: same value as applied, nothing waits any more.
    s = TimeDelay.submit(s, SetStart("work", 9 * 60), now + 5000, newId()).state
    assertTrue(s.pending.isEmpty())
    assertEquals(9 * 60, s.profile("work")!!.startMinute)
  }

  @Test fun `start and end are separate fields`() {
    var s = TimeDelay.submit(strict(work()), SetStart("work", 10 * 60), now, newId()).state
    s = TimeDelay.submit(s, SetEnd("work", 17 * 60), now, newId()).state
    assertEquals(2, s.pending.size)
  }

  @Test fun `each app in a list is its own field`() {
    var s = TimeDelay.submit(strict(work()), SetApp("work", "com.instagram.android", false), now, newId()).state
    s = TimeDelay.submit(s, SetApp("work", "com.google.android.youtube", false), now, newId()).state
    assertEquals(2, s.pending.size)
  }

  @Test fun `cancelling removes the waiting change at once`() {
    val r = TimeDelay.submit(strict(work()), SetEnabled("work", false), now, newId())
    val s = TimeDelay.cancel(r.state, r.queued!!.id)
    assertTrue(s.pending.isEmpty())
    assertTrue(TimeDelay.applyDue(s, now + 10 * 3600_000).profile("work")!!.enabled)
  }

  @Test fun `allow-list mode - allowing an app loosens, removing it tightens`() {
    val add = TimeDelay.submit(strict(night()), SetApp("night", "com.whatsapp", true), now, newId())
    assertNotNull(add.queued)
    val remove = TimeDelay.submit(strict(night()), SetApp("night", "com.google.android.apps.maps", false), now, newId())
    assertNull(remove.queued)
  }

  @Test fun `narrowing a site to a link waits, broadening it is immediate`() {
    val s = strict(work().copy(sites = setOf("reddit.com")))
    // Narrowing: the link is added at once, removing the whole site waits.
    val add = TimeDelay.submit(s, SetSite("work", "reddit.com/r/popular", true), now, newId())
    assertNull(add.queued)
    val remove = TimeDelay.submit(add.state, SetSite("work", "reddit.com", false), now, newId())
    assertNotNull(remove.queued)
    assertEquals(setOf("reddit.com", "reddit.com/r/popular"), remove.state.profile("work")!!.sites)
    // Broadening back to the whole site is immediate.
    val narrow = strict(work().copy(sites = setOf("reddit.com/r/popular")))
    assertNull(TimeDelay.submit(narrow, SetSite("work", "reddit.com", true), now, newId()).queued)
  }

  @Test fun `switching list mode always waits`() {
    assertNotNull(TimeDelay.submit(strict(work()), SetAppMode("work", BlockMode.ALL_EXCEPT), now, newId()).queued)
  }

  @Test fun `shortening hours waits, extending them is immediate (crossing midnight)`() {
    // Night 23:00-07:00
    assertNull(TimeDelay.submit(strict(night()), SetStart("night", 22 * 60), now, newId()).queued)
    assertNotNull(TimeDelay.submit(strict(night()), SetStart("night", 0), now, newId()).queued)
    assertNull(TimeDelay.submit(strict(night()), SetEnd("night", 8 * 60), now, newId()).queued)
    assertNotNull(TimeDelay.submit(strict(night()), SetEnd("night", 6 * 60), now, newId()).queued)
  }

  @Test fun `removing a day waits, adding one is immediate`() {
    assertNotNull(TimeDelay.submit(strict(work()), SetDay("work", 1, false), now, newId()).queued)
    assertNull(TimeDelay.submit(strict(work()), SetDay("work", 6, true), now, newId()).queued)
  }

  @Test fun `limits - adding or lowering is immediate, raising or removing waits`() {
    val p = work().copy(limits = listOf(Limit("l1", LimitKind.OPENS_PER_APP, "com.reddit.frontpage", 5)))
    val s = strict(p)
    assertNull(TimeDelay.submit(s, SetLimit("work", "l2", Limit("l2", LimitKind.MINUTES_ALL_APPS, null, 60)), now, newId()).queued)
    assertNull(TimeDelay.submit(s, SetLimit("work", "l1", Limit("l1", LimitKind.OPENS_PER_APP, "com.reddit.frontpage", 3)), now, newId()).queued)
    assertNotNull(TimeDelay.submit(s, SetLimit("work", "l1", Limit("l1", LimitKind.OPENS_PER_APP, "com.reddit.frontpage", 8)), now, newId()).queued)
    assertNotNull(TimeDelay.submit(s, SetLimit("work", "l1", null), now, newId()).queued)
  }

  @Test fun `place - adding one waits, removing is immediate, radius depends on mode`() {
    val here = Place("Office", 45.0, 9.0, 150)
    assertNotNull(TimeDelay.submit(strict(work()), SetPlaces("work", listOf(here)), now, newId()).queued)
    val s = strict(work().copy(places = listOf(here)))
    assertNull(TimeDelay.submit(s, SetPlaces("work", emptyList()), now, newId()).queued)
    assertNull(TimeDelay.submit(s, SetPlaces("work", listOf(here.copy(radiusMeters = 300))), now, newId()).queued)
    assertNotNull(TimeDelay.submit(s, SetPlaces("work", listOf(here.copy(radiusMeters = 50))), now, newId()).queued)
    assertNotNull(TimeDelay.submit(s, SetPlaces("work", listOf(here.copy(latitude = 45.1))), now, newId()).queued)
    assertNull(TimeDelay.submit(s, SetPlaces("work", listOf(here.copy(label = "Work"))), now, newId()).queued)
  }

  @Test fun `places - with block here, adding a place is immediate and removing one waits`() {
    val office = Place("Office", 45.0, 9.0, 150)
    val gym = Place("Gym", 45.2, 9.2, 100)
    val s = strict(work().copy(places = listOf(office)))
    assertNull(TimeDelay.submit(s, SetPlaces("work", listOf(office, gym)), now, newId()).queued)
    val both = strict(work().copy(places = listOf(office, gym)))
    assertNotNull(TimeDelay.submit(both, SetPlaces("work", listOf(office)), now, newId()).queued)
    assertNull(TimeDelay.submit(both, SetPlaces("work", listOf(gym, office)), now, newId()).queued)
    assertNotNull(TimeDelay.submit(both, SetPlaces("work", listOf(office, gym), PlaceMode.BLOCK_EVERYWHERE_BUT_HERE), now, newId()).queued)
  }

  @Test fun `places - with everywhere but here, adding a place waits and removing one is immediate`() {
    val home = Place("Home", 45.0, 9.0, 150)
    val parents = Place("Parents", 45.2, 9.2, 100)
    val but = PlaceMode.BLOCK_EVERYWHERE_BUT_HERE
    val s = strict(work().copy(places = listOf(home), placeMode = but))
    assertNotNull(TimeDelay.submit(s, SetPlaces("work", listOf(home, parents), but), now, newId()).queued)
    assertNotNull(TimeDelay.submit(s, SetPlaces("work", listOf(home.copy(radiusMeters = 300)), but), now, newId()).queued)
    val both = strict(work().copy(places = listOf(home, parents), placeMode = but))
    assertNull(TimeDelay.submit(both, SetPlaces("work", listOf(parents), but), now, newId()).queued)
    assertNull(TimeDelay.submit(both, SetPlaces("work", emptyList(), but), now, newId()).queued)
  }

  @Test fun `options - turning one off waits`() {
    val s = strict(work().copy(options = ProfileOptions(doNotDisturb = true)))
    assertNotNull(TimeDelay.submit(s, SetOption("work", ProfileOption.DO_NOT_DISTURB, false), now, newId()).queued)
    assertNull(TimeDelay.submit(s, SetOption("work", ProfileOption.PAUSE_PLAYBACK, true), now, newId()).queued)
  }

  @Test fun `deleting an enabled profile waits, and its waiting changes go with it`() {
    var s = TimeDelay.submit(strict(work()), SetStart("work", 10 * 60), now, newId()).state
    s = TimeDelay.submit(s, DeleteProfile("work"), now, newId()).state
    assertEquals(2, s.pending.size)
    s = TimeDelay.applyDue(s, now + 3600_000)
    assertNull(s.profile("work"))
    assertTrue(s.pending.isEmpty())
  }

  @Test fun `new profiles always start off`() {
    val s = TimeDelay.submit(strict(), CreateProfile(work(enabled = true)), now, newId()).state
    assertFalse(s.profile("work")!!.enabled)
  }

  @Test fun `quick block - start and extend are immediate, stopping early waits`() {
    var s = TimeDelay.submit(strict(), SetQuickBlockEnd(now + 30 * 60_000, setOf("dialer")), now, newId()).state
    assertNotNull(s.activeQuickBlock(now))
    val ext = TimeDelay.submit(s, SetQuickBlockEnd(now + 60 * 60_000), now, newId())
    assertNull(ext.queued)
    assertEquals(setOf("dialer"), ext.state.quickBlock!!.allowed)
    val stop = TimeDelay.submit(s, SetQuickBlockEnd(now), now, newId())
    assertNotNull(stop.queued)
    s = TimeDelay.applyDue(stop.state, now + 3600_000)
    assertNull(s.activeQuickBlock(now + 3600_000))
  }

  @Test fun `settings - loosening ones wait`() {
    val s = strict().copy(settings = strict().settings.copy(preventBypasses = true))
    assertNotNull(TimeDelay.submit(s, SetPreventBypasses(false), now, newId()).queued)
    assertNotNull(TimeDelay.submit(s, SetDayStart(3 * 60), now, newId()).queued)
    assertNull(TimeDelay.submit(s, SetDayStart(5 * 60), now, newId()).queued)
    assertNotNull(TimeDelay.submit(s, SetLessPreciseLocation(true), now, newId()).queued)
    assertNull(TimeDelay.submit(s, SetTheme(ThemeMode.DARK), now, newId()).queued)
  }

  @Test fun `prevent bypasses off waits in both Strict Mode and Setup Mode`() {
    for (strict in listOf(true, false)) {
      val s0 = AppState(settings = Settings(strictMode = strict, delaySeconds = 3600, preventBypasses = true))
      val res = TimeDelay.submit(s0, SetPreventBypasses(false), now, newId())
      assertNotNull("strict=$strict must queue turning off Prevent bypasses", res.queued)
      assertTrue(res.state.settings.preventBypasses)
      val due = TimeDelay.applyDue(res.state, now + 3600_000)
      assertFalse(due.settings.preventBypasses)
      // Turning protection back on is always immediate.
      val backOn = TimeDelay.submit(due, SetPreventBypasses(true), now + 3600_000, newId())
      assertNull(backOn.queued)
      assertTrue(backOn.state.settings.preventBypasses)
    }
  }

  @Test fun `vacation switch - off is immediate while scheduled or running`() {
    val scheduled = Vacation(at("2026-12-20T00:00"), at("2026-12-27T00:00"))
    val running = Vacation(at("2026-12-08T00:00"), at("2026-12-12T00:00"))
    for (v in listOf(scheduled, running)) {
      val s = strict().copy(settings = strict().settings.copy(vacation = v))
      val r = TimeDelay.submit(s, SetVacation(null), now, newId())
      assertNull(r.queued)
      assertFalse(r.state.vacationSet(now))
    }
  }

  @Test fun `vacation switch is on only while a period is scheduled or running`() {
    fun with(v: Vacation?) = strict().copy(settings = strict().settings.copy(vacation = v))
    assertTrue(with(Vacation(at("2026-12-20T00:00"), at("2026-12-27T00:00"))).vacationSet(now))
    assertTrue(with(Vacation(at("2026-12-08T00:00"), at("2026-12-12T00:00"))).vacationSet(now))
    assertFalse(with(Vacation(at("2026-12-01T00:00"), at("2026-12-05T00:00"))).vacationSet(now))
    assertFalse(with(null).vacationSet(now))
  }

  @Test fun `vacation - new or longer waits, shorter or cancelled is immediate`() {
    val v = Vacation(at("2026-12-20T00:00"), at("2026-12-27T00:00"))
    assertNotNull(TimeDelay.submit(strict(), SetVacation(v), now, newId()).queued)
    val s = strict().copy(settings = strict().settings.copy(vacation = v))
    assertNull(TimeDelay.submit(s, SetVacation(v.copy(endsAt = at("2026-12-25T00:00"))), now, newId()).queued)
    assertNotNull(TimeDelay.submit(s, SetVacation(v.copy(endsAt = at("2026-12-30T00:00"))), now, newId()).queued)
    assertNotNull(TimeDelay.submit(s, SetVacation(v.copy(startsAt = at("2026-12-18T00:00"))), now, newId()).queued)
    assertNull(TimeDelay.submit(s, SetVacation(null), now, newId()).queued)
  }

  @Test fun `advanced mode can't be turned off while an advanced setting is changed`() {
    val s = strict().copy(settings = strict().settings.copy(advancedMode = true, dayStartMinute = 5 * 60))
    assertTrue(TimeDelay.submit(s, SetAdvancedMode(false), now, newId()).state.settings.advancedMode)
    val d = s.copy(settings = s.settings.copy(dayStartMinute = 4 * 60))
    assertFalse(TimeDelay.submit(d, SetAdvancedMode(false), now, newId()).state.settings.advancedMode)
  }

  @Test fun `preview splits immediate and waiting changes`() {
    val changes = listOf(SetApp("work", "com.reddit.frontpage", true), SetStart("work", 10 * 60))
    val (immediate, queued) = TimeDelay.preview(strict(work()), changes, now)
    assertEquals(listOf(changes[0]), immediate)
    assertEquals(changes[1], queued.single().change)
  }

  @Test fun `state survives a JSON round trip`() {
    val s = TimeDelay.submit(strict(work(), night()), SetEnabled("work", false), now, newId()).state
    assertEquals(s, StateCodec.decode(StateCodec.encode(s)))
  }
}
