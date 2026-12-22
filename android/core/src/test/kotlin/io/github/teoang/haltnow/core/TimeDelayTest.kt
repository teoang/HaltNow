package io.github.teoang.haltnow.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Time Delay. */
class TimeDelayTest {

  private val now = at("2026-12-09T10:00")

  @Test fun `zero delay applies everything immediately`() {
    val s = strict(work(), delaySeconds = 0)
    val r = TimeDelay.submit(s, SetEnabled("work", false), now, newId())
    assertNull(r.queued)
    assertFalse(r.state.profile("work")!!.enabled)
  }

  @Test fun `Prevent bypasses - off waits when delay is positive, applies immediately when delay is zero, on is immediate`() {
    val withDelay = strict().copy(settings = strict().settings.copy(preventBypasses = true))
    assertNotNull(TimeDelay.submit(withDelay, SetPreventBypasses(false), now, newId()).queued)
    val off = withDelay.copy(settings = withDelay.settings.copy(preventBypasses = false))
    assertNull(TimeDelay.submit(off, SetPreventBypasses(true), now, newId()).queued)

    val noDelay = strict(delaySeconds = 0).copy(settings = strict(delaySeconds = 0).settings.copy(preventBypasses = true))
    assertNull(TimeDelay.submit(noDelay, SetPreventBypasses(false), now, newId()).queued)
  }

  @Test fun `a waiting delay decrease survives encode and decode`() {
    val r = TimeDelay.submit(strict(), SetDelay(0), now, newId())
    assertEquals(r.state, StateCodec.decode(StateCodec.encode(r.state)))
  }

  @Test fun `tightening is immediate`() {
    val r = TimeDelay.submit(strict(work()), SetAppRule("work", "com.reddit.frontpage", AppRule.BLOCKED), now, newId())
    assertNull(r.queued)
    assertTrue("com.reddit.frontpage" in r.state.profile("work")!!.appRules)
  }

  @Test fun `loosening waits for D`() {
    val r = TimeDelay.submit(strict(work()), SetAppRule("work", "com.instagram.android", null), now, newId())
    assertNotNull(r.queued)
    assertEquals(now + 3600_000, r.queued!!.appliesAt)
    assertTrue("com.instagram.android" in r.state.profile("work")!!.appRules)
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
    val r = TimeDelay.submit(strict(work(enabled = false)), SetAppRule("work", "com.instagram.android", null), now, newId())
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

  @Test fun `choosing zero delay during onboarding applies immediately`() {
    val (state, queued) = TimeDelay.submitAll(
      AppState(),
      listOf(SetDelay(0), SetPreventBypasses(false), FinishOnboarding),
      now,
      newId(),
    )
    assertTrue(queued.isEmpty())
    assertEquals(0L, state.settings.delaySeconds)
    assertTrue(state.settings.onboardingDone)
  }

  @Test fun `a queued change keeps the D it was queued with`() {
    var s = TimeDelay.submit(strict(work()), SetEnabled("work", false), now, newId()).state
    s = TimeDelay.submit(s, SetDelay(10 * 3600), now + 1000, newId()).state
    assertEquals(now + 3600_000, s.pending.single { it.change is SetEnabled }.appliesAt)
  }

  @Test fun `a new change on the same field cancels the waiting one`() {
    var s = TimeDelay.submit(strict(work()), SetWindows("work", listOf(TimeWindow(10 * 60, 18 * 60))), now, newId()).state
    assertEquals(1, s.pending.size)
    // Back to 09:00: same value as applied, nothing waits any more.
    s = TimeDelay.submit(s, SetWindows("work", listOf(TimeWindow(9 * 60, 18 * 60))), now + 5000, newId()).state
    assertTrue(s.pending.isEmpty())
    assertEquals(listOf(TimeWindow(9 * 60, 18 * 60)), s.profile("work")!!.windows)
  }

  @Test fun `times wait only when some blocked minute is no longer covered`() {
    fun waits(st: AppState, vararg w: TimeWindow) = TimeDelay.submit(st, SetWindows(st.profiles[0].id, w.toList()), now, newId()).queued != null
    val work = strict(work())
    // Bug: 09:00-18:00 to 18:30-18:00 is longer, but leaves Monday morning uncovered.
    assertTrue(waits(work, TimeWindow(18 * 60 + 30, 18 * 60)))
    // Splitting the day loses 12:00-13:00: waits.
    assertTrue(waits(work, TimeWindow(9 * 60, 12 * 60), TimeWindow(13 * 60, 18 * 60)))
    // Adding a second time, or covering the same hours in two pieces, is immediate.
    assertFalse(waits(work, TimeWindow(9 * 60, 18 * 60), TimeWindow(20 * 60, 21 * 60)))
    assertFalse(waits(work, TimeWindow(8 * 60, 13 * 60), TimeWindow(12 * 60, 18 * 60)))
  }

  @Test fun `overlapping and touching times block until the last one ends`() {
    val p = work().copy(windows = listOf(TimeWindow(8 * 60, 9 * 60), TimeWindow(9 * 60, 10 * 60), TimeWindow(11 * 60, 12 * 60)))
    val t = java.time.Instant.ofEpochMilli(at("2026-12-09T08:30")).atZone(ROME)
    assertEquals(at("2026-12-09T10:00"), Schedule.windowEnd(p, t)!!.toInstant().toEpochMilli())
    assertFalse(Schedule.inWindow(p, java.time.Instant.ofEpochMilli(at("2026-12-09T10:30")).atZone(ROME)))
    assertEquals(at("2026-12-09T11:00"), Schedule.nextStart(p, java.time.Instant.ofEpochMilli(at("2026-12-09T10:30")).atZone(ROME))!!.toInstant().toEpochMilli())
  }

  @Test fun `each app in a list is its own field`() {
    var s = TimeDelay.submit(strict(work()), SetAppRule("work", "com.instagram.android", null), now, newId()).state
    s = TimeDelay.submit(s, SetAppRule("work", "com.google.android.youtube", null), now, newId()).state
    assertEquals(2, s.pending.size)
  }

  @Test fun `cancelling removes the waiting change at once`() {
    val r = TimeDelay.submit(strict(work()), SetEnabled("work", false), now, newId())
    val s = TimeDelay.cancel(r.state, r.queued!!.id)
    assertTrue(s.pending.isEmpty())
    assertTrue(TimeDelay.applyDue(s, now + 10 * 3600_000).profile("work")!!.enabled)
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

  @Test fun `shortening hours waits, extending them is immediate (crossing midnight)`() {
    // Night 23:00-07:00
    fun set(start: Int, end: Int) = SetWindows("night", listOf(TimeWindow(start, end)))
    assertNull(TimeDelay.submit(strict(night()), set(22 * 60, 7 * 60), now, newId()).queued)
    assertNotNull(TimeDelay.submit(strict(night()), set(0, 7 * 60), now, newId()).queued)
    assertNull(TimeDelay.submit(strict(night()), set(23 * 60, 8 * 60), now, newId()).queued)
    assertNotNull(TimeDelay.submit(strict(night()), set(23 * 60, 6 * 60), now, newId()).queued)
  }

  @Test fun `removing a day waits, adding one is immediate`() {
    assertNotNull(TimeDelay.submit(strict(work()), SetDay("work", 1, false), now, newId()).queued)
    assertNull(TimeDelay.submit(strict(work()), SetDay("work", 6, true), now, newId()).queued)
  }

  @Test fun `limits - adding or lowering is immediate, raising or removing waits`() {
    val reddit = "com.reddit.frontpage"
    val p = work().copy(appRules = mapOf(reddit to AppRule.limited(null, 5)), screenTimeMinutes = 60)
    val s = strict(p)
    fun waits(c: Change) = TimeDelay.submit(s, c, now, newId()).queued != null
    assertFalse(waits(SetAppRule("work", reddit, AppRule.limited(null, 3))))
    assertFalse(waits(SetAppRule("work", reddit, AppRule.limited(30, 5))))
    assertFalse(waits(SetAppRule("work", reddit, AppRule.BLOCKED)))
    assertTrue(waits(SetAppRule("work", reddit, AppRule.limited(null, 8))))
    assertTrue(waits(SetAppRule("work", reddit, AppRule.limited(30, null))))
    assertTrue(waits(SetAppRule("work", reddit, AppRule.ALLOWED)))
    assertTrue(waits(SetAppRule("work", reddit, null)))
    assertFalse(waits(SetScreenTime("work", 45)))
    assertTrue(waits(SetScreenTime("work", 90)))
    assertTrue(waits(SetScreenTime("work", null)))
  }

  @Test fun `other apps - blocking them is immediate, allowing them waits, and rules are judged against them`() {
    val maps = "com.google.android.apps.maps"
    val s = strict(night())
    fun waits(st: AppState, c: Change) = TimeDelay.submit(st, c, now, newId()).queued != null
    assertTrue(waits(s, SetOtherApps("night", AppAccess.ALLOWED)))
    assertFalse(waits(strict(work()), SetOtherApps("work", AppAccess.BLOCKED)))
    // Removing an Allowed rule while other apps are blocked blocks the app: immediate.
    assertFalse(waits(s, SetAppRule("night", maps, null)))
    // Removing a Blocked rule while other apps are allowed unblocks it: waits.
    assertTrue(waits(strict(work()), SetAppRule("work", "com.instagram.android", null)))
    // Adding an Allowed app where other apps are blocked unblocks it: waits.
    assertTrue(waits(s, SetAppRule("night", "com.whatsapp", AppRule.ALLOWED)))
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
    var s = TimeDelay.submit(strict(work()), SetWindows("work", listOf(TimeWindow(10 * 60, 18 * 60))), now, newId()).state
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
    assertNotNull(TimeDelay.submit(s, SetDayStart(5 * 60), now, newId()).queued)
    assertNull(TimeDelay.submit(s, SetDayStart(s.settings.dayStartMinute), now, newId()).queued)
    assertNotNull(TimeDelay.submit(s, SetLessPreciseLocation(true), now, newId()).queued)
    assertNull(TimeDelay.submit(s, SetTheme(ThemeMode.DARK), now, newId()).queued)
    assertNull(TimeDelay.submit(s, SetMascot(Mascot.MOCHI), now, newId()).queued)
  }

  @Test fun `prevent bypasses off waits when Time Delay is positive`() {
    val s0 = AppState(settings = Settings(delaySeconds = 3600, preventBypasses = true))
    val res = TimeDelay.submit(s0, SetPreventBypasses(false), now, newId())
    assertNotNull("Positive delay must queue turning off Prevent bypasses", res.queued)
    assertTrue(res.state.settings.preventBypasses)
    val due = TimeDelay.applyDue(res.state, now + 3600_000)
    assertFalse(due.settings.preventBypasses)
    // Turning protection back on is always immediate.
    val backOn = TimeDelay.submit(due, SetPreventBypasses(true), now + 3600_000, newId())
    assertNull(backOn.queued)
    assertTrue(backOn.state.settings.preventBypasses)
  }

  @Test fun `vacation switch - off is immediate while scheduled or running`() {
    val scheduled = Pause(at("2026-12-20T00:00"), at("2026-12-27T00:00"))
    val running = Pause(at("2026-12-08T00:00"), at("2026-12-12T00:00"))
    for (v in listOf(scheduled, running)) {
      val s = strict().copy(settings = strict().settings.copy(vacation = v))
      val r = TimeDelay.submit(s, SetVacation(null), now, newId())
      assertNull(r.queued)
      assertFalse(r.state.vacationSet(now))
    }
  }

  @Test fun `vacation switch is on only while a period is scheduled or running`() {
    fun with(v: Pause?) = strict().copy(settings = strict().settings.copy(vacation = v))
    assertTrue(with(Pause(at("2026-12-20T00:00"), at("2026-12-27T00:00"))).vacationSet(now))
    assertTrue(with(Pause(at("2026-12-08T00:00"), at("2026-12-12T00:00"))).vacationSet(now))
    assertFalse(with(Pause(at("2026-12-01T00:00"), at("2026-12-05T00:00"))).vacationSet(now))
    assertFalse(with(null).vacationSet(now))
  }

  @Test fun `vacation - new or longer waits, shorter or cancelled is immediate`() {
    val v = Pause(at("2026-12-20T00:00"), at("2026-12-27T00:00"))
    assertNotNull(TimeDelay.submit(strict(), SetVacation(v), now, newId()).queued)
    val s = strict().copy(settings = strict().settings.copy(vacation = v))
    assertNull(TimeDelay.submit(s, SetVacation(v.copy(endsAt = at("2026-12-25T00:00"))), now, newId()).queued)
    assertNotNull(TimeDelay.submit(s, SetVacation(v.copy(endsAt = at("2026-12-30T00:00"))), now, newId()).queued)
    assertNotNull(TimeDelay.submit(s, SetVacation(v.copy(startsAt = at("2026-12-18T00:00"))), now, newId()).queued)
    assertNull(TimeDelay.submit(s, SetVacation(null), now, newId()).queued)
  }

  @Test fun `preview splits immediate and waiting changes`() {
    val changes = listOf(SetAppRule("work", "com.reddit.frontpage", AppRule.BLOCKED), SetWindows("work", listOf(TimeWindow(10 * 60, 18 * 60))))
    val (immediate, queued) = TimeDelay.preview(strict(work()), changes, now)
    assertEquals(listOf(changes[0]), immediate)
    assertEquals(changes[1], queued.single().change)
  }

  @Test fun `the parts of a day follow the start of the day, the evening before and the end of the week`() {
    // Sunday to Monday night only, 22:00-06:30.
    val p = work().copy(alwaysOn = false, days = setOf(7), windows = listOf(TimeWindow(22 * 60, 6 * 60 + 30)))
    assertEquals(listOf(TimeWindow(22 * 60, 24 * 60)), Schedule.dayParts(p, 7, 0))
    assertEquals(listOf(TimeWindow(0, 6 * 60 + 30)), Schedule.dayParts(p, 1, 0))
    // The day starts at 4:00: Sunday's has the night until 4:00, Monday's the rest.
    assertEquals(listOf(TimeWindow(18 * 60, 24 * 60)), Schedule.dayParts(p, 7, 4 * 60))
    assertEquals(listOf(TimeWindow(0, 2 * 60 + 30)), Schedule.dayParts(p, 1, 4 * 60))
  }

  @Test fun `state survives a JSON round trip`() {
    val s = TimeDelay.submit(strict(work(), night()), SetEnabled("work", false), now, newId()).state
    assertEquals(s, StateCodec.decode(StateCodec.encode(s)))
  }

  @Test fun `cancelAll clears every waiting change`() {
    val (queued, _) = TimeDelay.submitAll(
      strict(work(), night()),
      listOf(SetEnabled("work", false), SetDelay(60)),
      now,
      newId(),
    )
    assertEquals(2, queued.pending.size)
    val cleared = TimeDelay.cancelAll(queued)
    assertTrue(cleared.pending.isEmpty())
    assertEquals(cleared, TimeDelay.cancelAll(cleared))
  }
}
