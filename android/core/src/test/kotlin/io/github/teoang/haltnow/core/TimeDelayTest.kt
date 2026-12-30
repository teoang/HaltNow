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

  @Test fun `Strict mode - off waits when delay is positive, applies immediately when delay is zero, on is immediate`() {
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

  @Test fun `the statistics to restore are those of the last backup that applies`() {
    fun restore(day: String) = RestoreBackup(Backup.of(strict()).copy(stats = StatsLog(final = setOf(day))))
    fun waiting(day: String, at: Long) = PendingChange(day, restore(day), createdAt = 0, appliesAt = at)
    fun day(log: StatsLog?) = log?.final?.single()
    val s = strict().copy(pending = listOf(waiting("second", now), waiting("first", now - 1), waiting("later", now + 1)))
    assertEquals("second", day(TimeDelay.statsToRestore(s, now)))
    assertNull(TimeDelay.statsToRestore(s, now - 2))
    // One submitted now counts more, unless it has to wait too.
    val asked = restore("asked")
    assertEquals("asked", day(TimeDelay.statsToRestore(s, now, listOf(asked))))
    assertEquals("second", day(TimeDelay.statsToRestore(s, now, listOf(asked), listOf(PendingChange("x", asked, now, now + 60_000)))))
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

  /** What the editor does: the difference from what it shows, waiting changes included. */
  private fun AppState.edit(at: Long = now, id: String = "work", f: (Profile) -> Profile): AppState {
    val shown = TimeDelay.projectedProfile(this, id)!!
    return TimeDelay.submitAll(this, ProfileDiff.changes(shown, f(shown), savedPlaces(), this), at, newId()).first
  }
  private fun AppState.waits(id: String = "work", f: (Profile) -> Profile) = edit(id = id, f = f).pending.isNotEmpty()
  private val AppState.times get() = profile("work")!!.windows
  private val AppState.placeNames get() = profile("work")!!.places.map { it.label }

  private val hour = 3_600_000L
  private val morning = TimeWindow(9 * 60, 12 * 60)
  private val afternoon = TimeWindow(14 * 60, 18 * 60)
  private val evening = TimeWindow(20 * 60, 21 * 60)

  @Test fun `a time put back as it was cancels its waiting change`() {
    val day = TimeWindow(9 * 60, 18 * 60)
    val s = strict(work()).edit { it.copy(windows = listOf(TimeWindow(10 * 60, 18 * 60))) }
    assertEquals(1, s.pending.size)
    val back = s.edit(now + 5000) { it.copy(windows = listOf(day)) }
    assertTrue(back.pending.isEmpty())
    assertEquals(listOf(day), back.times)
  }

  @Test fun `each time waits on its own, and one added meanwhile blocks at once`() {
    val night = TimeWindow(23 * 60, 23 * 60 + 30)
    val first = strict(work().copy(windows = listOf(morning, afternoon, evening))).edit { it.copy(windows = listOf(morning, evening)) }
    val added = first.edit(now + 10_000) { it.copy(windows = it.windows + night) }
    assertEquals(listOf(morning, afternoon, evening, night), added.times)
    val second = added.edit(now + 60_000) { it.copy(windows = it.windows - evening) }
    assertEquals(listOf(now + hour, now + 60_000 + hour), second.pending.map { it.appliesAt })
    assertEquals(listOf(morning, evening, night), TimeDelay.applyDue(second, now + hour).times)
    // Cancelling one leaves the other.
    val cancelled = TimeDelay.cancel(second, second.pending.first().id)
    assertEquals(listOf(morning, afternoon, night), TimeDelay.applyDue(cancelled, now + 2 * hour).times)
  }

  @Test fun `editing a time again replaces its own waiting change`() {
    val later = TimeWindow(22 * 60, 23 * 60)
    val latest = TimeWindow(21 * 60, 23 * 60)
    val s = strict(work().copy(windows = listOf(morning, evening))).edit { it.copy(windows = listOf(morning, later)) }
    assertEquals(listOf(morning, evening), s.times)
    val again = s.edit(now + 60_000) { it.copy(windows = listOf(morning, latest)) }
    assertEquals(SetWindow("work", evening, latest), again.pending.single().change)
    assertEquals(now + 60_000 + hour, again.pending.single().appliesAt)
    // Removed instead: still one change, that removes the time in force.
    assertEquals(SetWindow("work", evening, null), again.edit(now + 70_000) { it.copy(windows = listOf(morning)) }.pending.single().change)
    // The old one added back: nothing to wait for, both block.
    val both = again.edit(now + 80_000) { it.copy(windows = it.windows + evening) }
    assertTrue(both.pending.isEmpty())
    assertEquals(setOf(morning, evening, latest), both.times.toSet())
  }

  @Test fun `each place waits on its own, and one added meanwhile blocks at once`() {
    val office = Place("Office", 45.0, 9.0, 150)
    val gym = Place("Gym", 45.2, 9.2, 100)
    val home = Place("Home", 45.4, 9.4, 100)
    var s = strict(work().copy(places = listOf(office, gym))).edit { it.copy(places = listOf(office)) }
    s = s.edit(now + 10_000) { it.copy(places = it.places + home) }
    assertEquals(listOf("Office", "Gym", "Home"), s.placeNames)
    assertEquals(now + hour, s.pending.single().appliesAt)
    assertEquals(listOf("Office", "Home"), TimeDelay.applyDue(s, now + hour).placeNames)
  }

  @Test fun `a new place mode blocks everywhere until the delay is over`() {
    val office = Place("Office", 45.0, 9.0, 150)
    val gym = Place("Gym", 45.2, 9.2, 100)
    for ((from, to) in listOf(PlaceMode.entries, PlaceMode.entries.reversed())) {
      val s = strict(work().copy(places = listOf(office), placeMode = from)).edit { it.copy(placeMode = to) }
      assertEquals(emptyList<String>(), s.placeNames)
      val done = TimeDelay.applyDue(s, now + hour).profile("work")!!
      assertEquals(listOf(office) to to, done.places to done.placeMode)
      // The place still belongs to the profile: renamed and moved with the others.
      assertEquals(listOf(office), s.savedPlaces())
      val renamed = TimeDelay.applyDue(RenamePlace(office.identity(), "Desk").apply(s), now + hour)
      assertEquals(listOf("Desk"), renamed.placeNames)
      // One added meanwhile where it must block is blocked all along; where it must not, it waits.
      val added = s.edit(now + 60_000) { it.copy(places = it.places + gym) }
      assertEquals(emptyList<String>(), added.placeNames)
      val names = TimeDelay.applyDue(added, now + hour).placeNames
      assertEquals(if (to == PlaceMode.BLOCK_HERE) listOf("Office", "Gym") else listOf("Office"), names)
      assertEquals(listOf("Office", "Gym"), TimeDelay.applyDue(added, now + 2 * hour).placeNames)
      // Changed back: what it showed is what it gets, after a new delay.
      val back = s.edit(now + 60_000) { it.copy(placeMode = from) }
      assertEquals(emptyList<String>(), TimeDelay.applyDue(back, now + hour).placeNames)
      assertEquals(strict(work().copy(places = listOf(office), placeMode = from)).profiles, TimeDelay.applyDue(back, now + 2 * hour).profiles)
    }
  }

  @Test fun `turning the website list around blocks every website until the delay is over`() {
    fun AppState.blocks(site: String) = BlockEngine.decideSite(this, site, Conditions(now, ROME)) != null
    fun AppState.blocked() = listOf("youtube.com", "reddit.com", "x.com").filter { blocks(it) }
    val all = listOf("youtube.com", "reddit.com", "x.com")
    fun start(mode: BlockMode) = strict(work().copy(alwaysOn = true, siteMode = mode, sites = setOf("youtube.com")))
    val except = start(BlockMode.ONLY_THESE).edit { it.copy(siteMode = BlockMode.ALL_EXCEPT) }
    assertEquals(all, except.blocked())
    assertEquals(SetSite("work", "youtube.com", true), except.pending.single().change)
    assertEquals(all - "youtube.com", TimeDelay.applyDue(except, now + hour).blocked())
    // Allowed meanwhile: it was blocked, so it waits its own delay.
    val allowed = except.edit(now + 60_000) { it.copy(sites = it.sites + "x.com") }
    assertEquals(listOf("reddit.com", "x.com"), TimeDelay.applyDue(allowed, now + hour).blocked())
    assertEquals(listOf("reddit.com"), TimeDelay.applyDue(allowed, now + 2 * hour).blocked())

    val only = start(BlockMode.ALL_EXCEPT).edit { it.copy(siteMode = BlockMode.ONLY_THESE) }
    assertEquals(all, only.blocked())
    assertEquals(listOf("youtube.com"), TimeDelay.applyDue(only, now + hour).blocked())
    // Blocked meanwhile: it stays blocked, without a gap.
    val more = only.edit(now + 60_000) { it.copy(sites = it.sites + "x.com") }
    assertEquals(1, more.pending.size)
    assertEquals(all, more.blocked())
    assertEquals(listOf("youtube.com", "x.com"), TimeDelay.applyDue(more, now + hour).blocked())
    // Taken off the list meanwhile: blocked until its own delay is over.
    val less = more.edit(now + 120_000) { it.copy(sites = it.sites - "youtube.com") }
    assertEquals(listOf("youtube.com", "x.com"), TimeDelay.applyDue(less, now + hour).blocked())
    assertEquals(listOf("x.com"), TimeDelay.applyDue(less, now + 2 * hour).blocked())
    assertEquals(less, StateCodec.decode(StateCodec.encode(less)))
  }

  @Test fun `blocking everything again blocks the exceptions too, unless they are kept`() {
    val p = work().copy(
      otherApps = AppAccess.BLOCKED,
      appRules = mapOf("maps" to AppRule.ALLOWED),
      categoryRules = mapOf(social to CategoryRule(AppRule.ALLOWED)),
    )
    val waiting = strict(p).edit { it.copy(otherApps = AppAccess.ALLOWED, appRules = emptyMap(), categoryRules = emptyMap()) }
    val again = waiting.edit(now + 60_000) { it.copy(otherApps = AppAccess.BLOCKED) }
    assertTrue(again.pending.isEmpty())
    assertEquals(emptyMap<String, Any>(), again.profile("work")!!.run { appRules + categoryRules })
    val kept = waiting.edit(now + 60_000) { it.copy(otherApps = AppAccess.BLOCKED, appRules = p.appRules) }
    assertEquals(p.appRules, kept.profile("work")!!.appRules)
    assertEquals(strict(p).profiles, TimeDelay.cancelAll(waiting).profiles)
  }

  private val ig = "com.instagram.android"
  private val tiktok = "com.zhiliaoapp.musically"
  private fun withSocial(block: () -> Unit) {
    Categories.byPackage = mapOf(ig to social, tiktok to social)
    try { block() } finally { Categories.byPackage = emptyMap() }
  }
  private fun AppState.blocks(pkg: String, minutes: Map<String, Int>): Boolean {
    val p = profile("work")!!
    val ms = minutes.mapValues { it.value * MINUTE_MS }
    val shared = ms.entries.sumOf { (k, v) -> if (p.countsToward(k) == social) v else 0L }
    val usage = ProfileUsage("2026-12-09", ms, msByCategory = mapOf(social to shared))
    return BlockEngine.decideApp(this, pkg, Conditions(now, ROME, UsageLedger(mapOf("work" to usage))), emptySet()) != null
  }

  @Test fun `an app blocked out of a limited category gives its time back only after the delay`() = withSocial {
    val used = mapOf(ig to 40, tiktok to 20)
    val limited = work().copy(alwaysOn = true, appRules = emptyMap(), categoryRules = mapOf(social to CategoryRule(AppRule.limited(60, null))))
    val ways = listOf<Pair<Profile, (Profile) -> Profile>>(
      limited.copy(otherApps = AppAccess.BLOCKED) to { it.copy(categoryRules = mapOf(social to CategoryRule(AppRule.limited(60, null), setOf(ig)))) },
      limited to { it.copy(appRules = mapOf(ig to AppRule.BLOCKED)) },
    )
    for ((start, edit) in ways) {
      assertTrue(strict(start).blocks(tiktok, used))
      val out = strict(start).edit(f = edit)
      assertTrue(out.blocks(ig, emptyMap()))
      assertTrue(out.blocks(tiktok, used))
      assertFalse("The old count, not a block", out.blocks(tiktok, mapOf(ig to 10, tiktok to 20)))
      assertEquals(SetCategoryUse("work", social, ig, counted = false), out.pending.single().change)
      assertEquals(out, StateCodec.decode(StateCodec.encode(out)))
      val done = TimeDelay.applyDue(out, now + hour)
      assertFalse(done.blocks(tiktok, used))
      assertTrue(done.blocks(ig, emptyMap()))
    }
  }

  @Test fun `an app limited on its own in a limited category has both limits`() = withSocial {
    val p = work().copy(
      alwaysOn = true,
      appRules = mapOf(ig to AppRule.limited(15, null)),
      categoryRules = mapOf(social to CategoryRule(AppRule.limited(60, null))),
    )
    val s = strict(p)
    assertTrue(s.blocks(ig, mapOf(ig to 15)))
    assertFalse(s.blocks(tiktok, mapOf(ig to 15, tiktok to 44)))
    assertTrue(s.blocks(tiktok, mapOf(ig to 15, tiktok to 45)))
    assertTrue(s.blocks(ig, mapOf(ig to 5, tiktok to 55)))
    // Either limit going waits, also where the app would be blocked without it.
    assertEquals(1, s.edit { it.copy(appRules = emptyMap()) }.pending.size)
    val blocksOthers = strict(p.copy(otherApps = AppAccess.BLOCKED))
    assertEquals(1, blocksOthers.edit { it.copy(categoryRules = emptyMap()) }.pending.size)
  }

  @Test fun `an app losing its own limit and its category's in one edit is blocked at once`() = withSocial {
    val shared = AppRule.limited(60, null)
    val start = strict(
      work().copy(
        alwaysOn = true,
        otherApps = AppAccess.BLOCKED,
        appRules = mapOf(ig to AppRule.limited(15, null)),
        categoryRules = mapOf(social to CategoryRule(shared)),
      ),
    )
    val out = start.edit { it.copy(appRules = emptyMap(), categoryRules = mapOf(social to CategoryRule(shared, setOf(ig)))) }
    assertTrue(out.blocks(ig, emptyMap()))
    assertEquals(emptyMap<String, AppRule>(), out.profile("work")!!.appRules)
    // The others get its share back only after the delay.
    assertTrue(out.blocks(tiktok, mapOf(ig to 10, tiktok to 50)))
    assertEquals(SetCategoryUse("work", social, ig, counted = false), out.pending.single().change)
    assertFalse(TimeDelay.applyDue(out, now + hour).blocks(tiktok, mapOf(ig to 10, tiktok to 50)))
    // The whole category unchecked: all of its apps.
    val all = start.edit { it.copy(appRules = emptyMap(), categoryRules = emptyMap()) }
    assertTrue(all.pending.isEmpty())
    assertTrue(all.blocks(ig, emptyMap()) && all.blocks(tiktok, emptyMap()))
    // Only its own limit: still in the category, never blocked, and the limit waits to go.
    val own = start.edit { it.copy(appRules = emptyMap()) }
    assertFalse(own.blocks(ig, emptyMap()))
    assertTrue(own.blocks(ig, mapOf(ig to 15)))
    val later = TimeDelay.applyDue(own, now + hour)
    assertFalse(later.blocks(ig, mapOf(ig to 59)))
    assertTrue(later.blocks(ig, mapOf(ig to 60)))
  }

  @Test fun `waiting lists saved by older versions become one change for each time and place`() {
    val office = Place("Office", 45.0, 9.0, 150)
    val gym = Place("Gym", 45.2, 9.2, 100)
    val old = strict(work().copy(windows = listOf(morning, afternoon), places = listOf(office, gym))).copy(
      pending = listOf(
        PendingChange("t", SetWindows("work", listOf(morning, evening)), now, now + hour),
        PendingChange("p", SetPlaces("work", listOf(office), PlaceMode.BLOCK_EVERYWHERE_BUT_HERE), now, now + 2 * hour),
      ),
    )
    val read = StateCodec.decode(StateCodec.encode(old))
    assertEquals(
      listOf(SetWindow("work", afternoon, evening), SetPlaceMode("work", PlaceMode.BLOCK_EVERYWHERE_BUT_HERE, listOf(office))),
      read.pending.map { it.change },
    )
    assertEquals(2, read.pending.map { it.id }.toSet().size)
    assertEquals(TimeDelay.applyDue(old, now + 2 * hour).profiles, TimeDelay.applyDue(read, now + 2 * hour).profiles)
  }

  private val social = "social"
  private fun blockedBut(vararg out: String) = mapOf(social to CategoryRule(AppRule.BLOCKED, out.toSet()))
  private val AppState.out get() = profile("work")!!.categoryRules.getValue(social).except

  @Test fun `each app taken out of a category waits on its own, and one put back blocks at once`() {
    val start = strict(work().copy(categoryRules = blockedBut("chat")))
    val first = start.edit { it.copy(categoryRules = blockedBut("chat", "a")) }
    val second = first.edit(now + 60_000) { it.copy(categoryRules = blockedBut("a", "b")) }
    assertEquals(emptySet<String>(), second.out)
    assertEquals(listOf(now + hour, now + 60_000 + hour), second.pending.map { it.appliesAt })
    assertEquals(setOf("a"), TimeDelay.applyDue(second, now + hour).out)
    // Its limit changing meanwhile doesn't bring back the apps as they were.
    val limits = strict(work().copy(categoryRules = mapOf(social to CategoryRule(AppRule.limited(30, null), setOf("chat")))))
      .edit { it.copy(categoryRules = mapOf(social to CategoryRule(AppRule.limited(60, null), setOf("chat")))) }
      .edit(now + 60_000) { it.copy(categoryRules = mapOf(social to CategoryRule(AppRule.limited(60, null)))) }
    assertEquals(CategoryRule(AppRule.limited(30, null)), limits.profile("work")!!.categoryRules[social])
    assertEquals(CategoryRule(AppRule.limited(60, null)), TimeDelay.applyDue(limits, now + hour).profile("work")!!.categoryRules[social])
  }

  /** The same for an app's limits and a category's. */
  private fun eachLimit(check: (set: (Profile, AppRule?) -> Profile, get: (AppState) -> AppRule) -> Unit) {
    check({ p, r -> p.copy(appRules = r?.let { mapOf("x" to it) }.orEmpty()) }, { it.profile("work")!!.appRules.getValue("x") })
    check(
      { p, r -> p.copy(categoryRules = r?.let { mapOf(social to CategoryRule(it, setOf("chat"))) }.orEmpty()) },
      { it.profile("work")!!.categoryRules.getValue(social).rule },
    )
  }

  @Test fun `the time and the opens of a limit wait on their own, and a lower one applies at once`() = eachLimit { set, get ->
    fun AppState.limit(at: Long, minutes: Int?, opens: Int?) = edit(at) { set(it, AppRule.limited(minutes, opens)) }
    val time = strict(set(work(), AppRule.limited(30, 5))).limit(now, 60, 5)
    val both = time.limit(now + 60_000, 60, 10)
    assertEquals(AppRule.limited(30, 5), get(both))
    assertEquals(listOf(now + hour, now + 60_000 + hour), both.pending.map { it.appliesAt })
    assertEquals(AppRule.limited(60, 5), get(TimeDelay.applyDue(both, now + hour)))
    assertEquals(AppRule.limited(30, 10), get(TimeDelay.applyDue(TimeDelay.cancel(both, both.pending.first().id), now + 2 * hour)))
    // Lowered: at once, and the other keeps waiting.
    val lower = both.limit(now + 90_000, 60, 3)
    assertEquals(AppRule.limited(30, 3), get(lower))
    assertEquals(now + hour, lower.pending.single().appliesAt)
    // One given up for the other: the new one applies at once.
    val swapped = strict(set(work(), AppRule.limited(30, null))).limit(now, null, 5)
    assertEquals(AppRule.limited(30, 5), get(swapped))
    assertEquals(AppRule.limited(null, 5), get(TimeDelay.applyDue(swapped, now + hour)))
    assertEquals(swapped, StateCodec.decode(StateCodec.encode(swapped)))
  }

  @Test fun `options of a limit turn on at once and wait to turn off, each on its own`() = eachLimit { set, get ->
    fun AppState.rule(at: Long, r: AppRule) = edit(at) { set(it, r) }
    val base = AppRule.limited(30, null).copy(pauseSeconds = 5, breakMinutes = 60)
    val all = base.copy(longerPause = true, grayscale = true, countPlayback = true)
    val on = strict(set(work(), base)).rule(now, all)
    assertEquals(all, get(on))
    assertTrue(on.pending.isEmpty())
    val off = on.rule(now, base)
    assertEquals(all, get(off))
    assertEquals(3, off.pending.size)
    assertEquals(off, StateCodec.decode(StateCodec.encode(off)))
    assertEquals(base, get(TimeDelay.applyDue(off, now + hour)))
    // Turned on again while it waits: nothing changes any more.
    assertTrue(off.rule(now + 60_000, all).pending.isEmpty())
    // Grayscale alone is a rule, and the last limit can be given up for it.
    val gray = AppRule.limited(null, null).copy(grayscale = true)
    val swapped = strict(set(work(), AppRule.limited(30, null))).rule(now, gray)
    assertEquals(gray.copy(minutes = 30), get(swapped))
    assertEquals(gray, get(TimeDelay.applyDue(swapped, now + hour)))
  }

  @Test fun `a longer time per use waits, and so does not asking any more`() = eachLimit { set, get ->
    val asks = AppRule.limited(null, null).copy(breakMinutes = 60)
    fun waits(from: AppRule, to: AppRule) = strict(set(work(), from)).edit { set(it, to) }.let { s ->
      assertEquals(if (s.pending.isEmpty()) to else from, get(s))
      s.pending.isNotEmpty()
    }
    val fixed = asks.copy(fixedStayMinutes = 15)
    assertTrue(waits(asks, fixed))
    assertTrue(waits(fixed, asks.copy(fixedStayMinutes = 16)))
    assertFalse(waits(fixed, asks.copy(fixedStayMinutes = 14)))
    assertFalse(waits(fixed, asks))
    assertTrue("up to 20 m instead of 15", waits(fixed, asks.copy(stayMinutes = listOf(5, 10, 20))))
  }

  @Test fun `blocking a limited app or category drops its waiting limits, and a new limit its waiting removal`() = eachLimit { set, get ->
    val start = strict(set(work(), AppRule.limited(30, 5)))
    val raised = start.edit { set(it, AppRule.limited(60, 10)) }
    assertEquals(2, raised.pending.size)
    val blocked = raised.edit(now + 60_000) { set(it, AppRule.BLOCKED) }
    assertEquals(AppRule.BLOCKED, get(blocked))
    assertTrue(blocked.pending.isEmpty())
    val removed = start.edit { set(it, null) }
    assertEquals(1, removed.pending.size)
    val kept = removed.edit(now + 60_000) { set(it, AppRule.limited(60, 3)) }
    assertEquals(AppRule.limited(30, 3), get(kept))
    assertEquals(AppRule.limited(60, 3), get(TimeDelay.applyDue(kept, now + 2 * hour)))
    // The same limits as before: nothing waits any more.
    assertTrue(removed.edit(now + 60_000) { set(it, AppRule.limited(30, 5)) }.pending.isEmpty())
  }

  @Test fun `a waiting limit saved by an older version becomes one change for each amount`() {
    val old = strict(work().copy(appRules = mapOf("x" to AppRule.limited(30, 5)))).copy(
      pending = listOf(PendingChange("l", SetAppRule("work", "x", AppRule.limited(60, 10)), now, now + hour)),
    )
    val read = StateCodec.decode(StateCodec.encode(old))
    assertEquals(
      listOf(SetLimit("work", LimitAmount.MINUTES, 60, "x"), SetLimit("work", LimitAmount.OPENS, 10, "x")),
      read.pending.map { it.change },
    )
    assertEquals(TimeDelay.applyDue(old, now + hour).profiles, TimeDelay.applyDue(read, now + hour).profiles)
  }

  @Test fun `an app allowed before and after all apps are blocked or unblocked is never blocked`() {
    val only = work().copy(appRules = mapOf("x" to AppRule.BLOCKED), otherApps = AppAccess.ALLOWED)
    val allBut = work().copy(
      appRules = mapOf("y" to AppRule.ALLOWED),
      categoryRules = mapOf(social to CategoryRule(AppRule.ALLOWED)),
      otherApps = AppAccess.BLOCKED,
    )
    fun swap(from: Profile, to: Profile) = strict(from).edit { from.copy(appRules = to.appRules, categoryRules = to.categoryRules, otherApps = to.otherApps) }
    val blocking = swap(only, allBut)
    assertEquals(AppRule.ALLOWED, blocking.profile("work")!!.ruleFor("y"))
    assertEquals(AppRule.ALLOWED, blocking.profile("work")!!.categoryRules[social]?.rule)
    assertEquals(AppRule.BLOCKED, blocking.profile("work")!!.ruleFor("z"))
    val unblocking = swap(allBut, only)
    assertEquals(AppRule.ALLOWED, unblocking.profile("work")!!.ruleFor("y"))
    assertEquals(AppRule.BLOCKED, unblocking.profile("work")!!.ruleFor("z"))
    assertEquals(only, TimeDelay.applyDue(unblocking, now + hour).profile("work"))
  }

  @Test fun `changing a waiting delay again replaces it and waits from the start`() {
    val first = TimeDelay.submit(strict(work(), delaySeconds = 1800), SetDelay(60), now, newId()).state
    val second = TimeDelay.submit(first, SetDelay(120), now + 60_000, newId()).state
    assertEquals(SetDelay(120), second.pending.single().change)
    assertEquals(now + 60_000 + 1800_000, second.pending.single().appliesAt)
    // Back to the delay in force: nothing waits any more.
    assertTrue(TimeDelay.submit(second, SetDelay(1800), now + 90_000, newId()).state.pending.isEmpty())
  }

  @Test fun `times wait only when some blocked minute is no longer covered`() {
    fun waits(st: AppState, vararg w: TimeWindow) = st.waits { it.copy(windows = w.toList()) }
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
    fun waits(start: Int, end: Int) = strict(night()).waits("night") { it.copy(windows = listOf(TimeWindow(start, end))) }
    assertFalse(waits(22 * 60, 7 * 60))
    assertTrue(waits(0, 7 * 60))
    assertFalse(waits(23 * 60, 8 * 60))
    assertTrue(waits(23 * 60, 6 * 60))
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
    assertTrue(strict(work()).waits { it.copy(places = listOf(here)) })
    val s = strict(work().copy(places = listOf(here)))
    assertFalse(s.waits { it.copy(places = emptyList()) })
    assertFalse(s.waits { it.copy(places = listOf(here.copy(radiusMeters = 300))) })
    assertTrue(s.waits { it.copy(places = listOf(here.copy(radiusMeters = 50))) })
    assertTrue(s.waits { it.copy(places = listOf(here.copy(latitude = 45.1))) })
    assertFalse(s.waits { it.copy(places = listOf(here.copy(label = "Work"))) })
  }

  @Test fun `places - with block here, adding a place is immediate and removing one waits`() {
    val office = Place("Office", 45.0, 9.0, 150)
    val gym = Place("Gym", 45.2, 9.2, 100)
    val s = strict(work().copy(places = listOf(office)))
    assertFalse(s.waits { it.copy(places = listOf(office, gym)) })
    val both = strict(work().copy(places = listOf(office, gym)))
    assertTrue(both.waits { it.copy(places = listOf(office)) })
    assertFalse(both.waits { it.copy(places = listOf(gym, office)) })
    assertTrue(both.waits { it.copy(placeMode = PlaceMode.BLOCK_EVERYWHERE_BUT_HERE) })
  }

  @Test fun `places - with everywhere but here, adding a place waits and removing one is immediate`() {
    val home = Place("Home", 45.0, 9.0, 150)
    val parents = Place("Parents", 45.2, 9.2, 100)
    val but = PlaceMode.BLOCK_EVERYWHERE_BUT_HERE
    val s = strict(work().copy(places = listOf(home), placeMode = but))
    assertTrue(s.waits { it.copy(places = listOf(home, parents)) })
    assertTrue(s.waits { it.copy(places = listOf(home.copy(radiusMeters = 300))) })
    val both = strict(work().copy(places = listOf(home, parents), placeMode = but))
    assertFalse(both.waits { it.copy(places = listOf(parents)) })
    assertFalse(both.waits { it.copy(places = emptyList()) })
  }

  @Test fun `options - turning one off waits`() {
    val s = strict(work().copy(options = ProfileOptions(doNotDisturb = true)))
    assertNotNull(TimeDelay.submit(s, SetOption("work", ProfileOption.DO_NOT_DISTURB, false), now, newId()).queued)
    assertNull(TimeDelay.submit(s, SetOption("work", ProfileOption.PAUSE_PLAYBACK, true), now, newId()).queued)
  }

  @Test fun `deleting an enabled profile waits, and its waiting changes go with it`() {
    var s = TimeDelay.submit(strict(work()), SetWindow("work", TimeWindow(9 * 60, 18 * 60), TimeWindow(10 * 60, 18 * 60)), now, newId()).state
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
    assertNull(TimeDelay.submit(s, SetMascot(Mascot.NOVA), now, newId()).queued)
    // Time left pill: turning on is immediate, turning off waits per kind.
    val pillOn = TimeDelay.submit(s, SetTimePill(TimePill.CHOSEN_STAYS, true), now, newId())
    assertNull(pillOn.queued)
    assertTrue(TimePill.CHOSEN_STAYS in pillOn.state.settings.persistentPill)
    val pillOff = TimeDelay.submit(pillOn.state, SetTimePill(TimePill.CHOSEN_STAYS, false), now, newId())
    assertNotNull(pillOff.queued)
    assertTrue(TimePill.CHOSEN_STAYS in pillOff.state.settings.persistentPill)
    // Turning on another kind at the same time is still immediate and independent.
    val otherOn = TimeDelay.submit(pillOff.state, SetTimePill(TimePill.DAILY_LIMITS, true), now, newId())
    assertNull(otherOn.queued)
    assertTrue(TimePill.DAILY_LIMITS in otherOn.state.settings.persistentPill)
    assertEquals(1, otherOn.state.pending.size)
    // Time used pill: the same.
    val usedOn = TimeDelay.submit(s, SetUsedPill(true), now, newId())
    assertNull(usedOn.queued)
    assertTrue(usedOn.state.settings.usedPill)
    val usedOff = TimeDelay.submit(usedOn.state, SetUsedPill(false), now, newId())
    assertNotNull(usedOff.queued)
    assertTrue(usedOff.state.settings.usedPill)
  }

  @Test fun `excluding from screen time always waits for Time Delay while removing is immediate`() {
    val yazio = "com.yazio.android"
    // Even without any Screen time limit, excluding waits so stats can't be hidden on impulse.
    val noLimit = strict(work(enabled = false))
    val queued = TimeDelay.submit(noLimit, SetScreenTimeExcluded(yazio, true), now, newId())
    assertNotNull(queued.queued)
    assertFalse(yazio in queued.state.settings.excludedFromScreenTime)

    // Undoing while waiting cancels the pending change immediately.
    val cancelled = TimeDelay.submit(queued.state, SetScreenTimeExcluded(yazio, false), now, newId())
    assertNull(cancelled.queued)
    assertTrue(cancelled.state.pending.isEmpty())

    // Once applied, re-submitting excluded=true is a no-op, and removing is immediate.
    val atDue = queued.queued!!.appliesAt
    val applied = TimeDelay.applyDue(queued.state, atDue)
    assertTrue(yazio in applied.settings.excludedFromScreenTime)
    assertNull(TimeDelay.submit(applied, SetScreenTimeExcluded(yazio, true), atDue, newId()).queued)
    val removed = TimeDelay.submit(applied, SetScreenTimeExcluded(yazio, false), atDue, newId())
    assertNull(removed.queued)
    assertFalse(yazio in removed.state.settings.excludedFromScreenTime)
  }

  @Test fun `Strict mode off waits when Time Delay is positive`() {
    val s0 = AppState(settings = Settings(delaySeconds = 3600, preventBypasses = true))
    val res = TimeDelay.submit(s0, SetPreventBypasses(false), now, newId())
    assertNotNull("Positive delay must queue turning off Strict mode", res.queued)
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
    val changes = listOf(SetAppRule("work", "com.reddit.frontpage", AppRule.BLOCKED), SetWindow("work", TimeWindow(9 * 60, 18 * 60), TimeWindow(10 * 60, 18 * 60)))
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
