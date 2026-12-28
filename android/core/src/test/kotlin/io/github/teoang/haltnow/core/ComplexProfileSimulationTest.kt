package io.github.teoang.haltnow.core

import io.github.teoang.haltnow.core.sections.SectionCatalog
import io.github.teoang.haltnow.core.sections.blocking
import java.time.Instant
import java.time.ZonedDateTime
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * Deep end-to-end simulations of complex multi-profile setups, adversarial anti-bypass attacks,
 * Openings + Emergency/Pause/Place/DayRollover interactions, DST transitions, split-screen + PiP
 * usage accounting, noisy GPS commutes, and browser/section/tamper edge cases.
 */
class ComplexProfileSimulationTest {

  private val ig = "com.instagram.android"
  private val tiktok = "com.zhiliaoapp.musically"
  private val yt = "com.google.android.youtube"
  private val wa = "com.whatsapp"
  private val chrome = "com.android.chrome"
  private val opera = "com.opera.browser"
  private val unknownBrowser = "com.sketchy.browser"
  private val maps = "com.google.android.apps.maps"
  private val launcher = "com.google.android.apps.nexuslauncher"
  private val alwaysAllowed = setOf(launcher, "com.android.systemui")

  private val home = Place("Home", 45.4642, 9.1900, 150, id = "home")
  private val office = Place("Office", 45.4780, 9.2100, 200, id = "office")

  @Before fun setupCategories() {
    Categories.byPackage = mapOf(
      ig to "social",
      tiktok to "social",
      yt to "video",
      wa to "messaging",
    )
  }

  @After fun resetCategories() {
    Categories.byPackage = emptyMap()
  }

  private fun AppState.edit(id: String, now: Long, f: (Profile) -> Profile): AppState {
    val shown = TimeDelay.projectedProfile(this, id)!!
    return TimeDelay.submitAll(this, ProfileDiff.changes(shown, f(shown), savedPlaces(), this), now, newId()).first
  }

  // ============================================================================================
  // 1. Openings (Pause before opening + Ask how long) deep interaction & anti-bypass simulations
  // ============================================================================================

  @Test fun `Emergency mode does not erase an active BREAK or UseSession`() {
    val t0 = at("2026-12-09T10:00")
    val day = "2026-12-09"
    val rule = AppRule.limited(60, null).copy(pauseSeconds = 10, breakMinutes = Openings.UNTIL_TOMORROW)
    val state = AppState(
      settings = Settings(delaySeconds = 3600, onboardingDone = true, emergencyModeEnabled = true, emergencyDurationSeconds = 30),
      profiles = listOf(Profile("p", "Detox", enabled = true, alwaysOn = true, appRules = mapOf(ig to rule))),
    )

    fun condAt(ms: Long, usedMin: Int, sessions: Map<String, UseSession>) = Conditions(
      now = ms,
      zone = ROME,
      usage = UsageLedger(
        byProfile = mapOf("p" to ProfileUsage(day, mapOf(ig to usedMin * MINUTE_MS))),
        sessions = sessions,
      ),
    )

    // User chooses 5 min and uses all 5 min -> BREAK until tomorrow (04:00 next day).
    val started = Openings.start(state, ig, 5, condAt(t0, 0, emptyMap())).sessions
    val onBreak = Openings.update(state, condAt(t0 + 5 * MINUTE_MS, 5, started))
    assertEquals(BlockReason.Kind.BREAK, BlockEngine.decideApp(state, ig, condAt(t0 + 6 * MINUTE_MS, 5, onBreak), alwaysAllowed)?.kind)

    // Activate 30-second Emergency mode at t0 + 6 min.
    val emAt = t0 + 6 * MINUTE_MS
    val inEmergency = TimeDelay.submit(state, ActivateEmergencyMode(emAt), emAt, newId()).state
    assertTrue(inEmergency.inEmergency(emAt + 10 * SECOND_MS))
    // During Emergency mode, ig is temporarily unblocked...
    assertNull(BlockEngine.decideApp(inEmergency, ig, condAt(emAt + 10 * SECOND_MS, 5, onBreak), alwaysAllowed))
    // ...AND Guard calls Openings.update() during Emergency mode!
    val duringEmergencySessions = Openings.update(inEmergency, condAt(emAt + 10 * SECOND_MS, 5, onBreak))

    // Emergency ends 30 seconds later -> BREAK MUST STILL BE IN FORCE!
    val afterEmergency = emAt + 35 * SECOND_MS
    assertFalse(inEmergency.inEmergency(afterEmergency))
    val afterSessions = Openings.update(inEmergency, condAt(afterEmergency, 5, duringEmergencySessions))
    val reasonAfter = BlockEngine.decideApp(inEmergency, ig, condAt(afterEmergency, 5, afterSessions), alwaysAllowed)
    assertEquals("30s Emergency mode must NOT erase an UNTIL_TOMORROW break", BlockReason.Kind.BREAK, reasonAfter?.kind)
  }

  @Test fun `brief profile Pause, stepping out of Place, or gap between schedule windows does not erase a BREAK`() {
    val day = "2026-12-09"
    val rule = AppRule.limited(null, null).copy(breakMinutes = Openings.UNTIL_TOMORROW)
    val profile = Profile(
      id = "work",
      name = "Work",
      enabled = true,
      days = setOf(3),
      windows = listOf(TimeWindow(9 * 60, 12 * 60), TimeWindow(13 * 60, 18 * 60)),
      places = listOf(office),
      placeMode = PlaceMode.BLOCK_HERE,
      appRules = mapOf(ig to rule),
    )
    val state = AppState(settings = Settings(delaySeconds = 0, onboardingDone = true), profiles = listOf(profile))

    fun condAt(iso: String, usedMin: Int, sessions: Map<String, UseSession>, place: PlaceStatus = PlaceStatus.INSIDE) =
      Conditions(at(iso), ROME, UsageLedger(mapOf("work" to ProfileUsage(day, mapOf(ig to usedMin * MINUTE_MS))), sessions = sessions), mapOf("work" to place))

    val started = Openings.start(state, ig, 5, condAt("2026-12-09T11:50", 0, emptyMap())).sessions
    var sessions = Openings.update(state, condAt("2026-12-09T11:55", 5, started))
    assertEquals(BlockReason.Kind.BREAK, BlockEngine.decideApp(state, ig, condAt("2026-12-09T11:56", 5, sessions), alwaysAllowed)?.kind)

    // 1) Brief GPS flicker OUTSIDE at 11:57 -> back INSIDE at 11:58: break survives!
    sessions = Openings.update(state, condAt("2026-12-09T11:57", 5, sessions, PlaceStatus.OUTSIDE))
    sessions = Openings.update(state, condAt("2026-12-09T11:58", 5, sessions, PlaceStatus.INSIDE))
    assertEquals(BlockReason.Kind.BREAK, BlockEngine.decideApp(state, ig, condAt("2026-12-09T11:58", 5, sessions), alwaysAllowed)?.kind)

    // 2) Lunch gap between windows (12:00 - 13:00): NOT blocked at 12:30, STILL on BREAK at 13:05!
    sessions = Openings.update(state, condAt("2026-12-09T12:30", 5, sessions))
    assertNull(BlockEngine.decideApp(state, ig, condAt("2026-12-09T12:30", 5, sessions), alwaysAllowed))
    sessions = Openings.update(state, condAt("2026-12-09T13:05", 5, sessions))
    assertEquals(BlockReason.Kind.BREAK, BlockEngine.decideApp(state, ig, condAt("2026-12-09T13:05", 5, sessions), alwaysAllowed)?.kind)

    // 3) 30-min profile pause (14:00 - 14:30): unblocked during pause, STILL on BREAK at 14:35!
    val paused = state.copy(profiles = listOf(profile.copy(pause = Pause(at("2026-12-09T14:00"), at("2026-12-09T14:30")))))
    sessions = Openings.update(paused, condAt("2026-12-09T14:15", 5, sessions))
    assertNull(BlockEngine.decideApp(paused, ig, condAt("2026-12-09T14:15", 5, sessions), alwaysAllowed))
    sessions = Openings.update(paused, condAt("2026-12-09T14:35", 5, sessions))
    assertEquals(BlockReason.Kind.BREAK, BlockEngine.decideApp(paused, ig, condAt("2026-12-09T14:35", 5, sessions), alwaysAllowed)?.kind)

    // 4) Next day at 04:00 -> break expires cleanly!
    sessions = Openings.update(state, condAt("2026-12-10T04:00", 0, sessions))
    assertTrue(sessions.isEmpty())
  }

  @Test fun `Openings handles stale expired break before update runs and day rollover without phantom minutes`() {
    val rule = AppRule.limited(null, null).copy(breakMinutes = 30, stayMinutes = listOf(5, 10, 15))
    val state = AppState(
      settings = Settings(delaySeconds = 3600, onboardingDone = true, dayStartMinute = 4 * 60),
      profiles = listOf(Profile("p", "Focus", enabled = true, alwaysOn = true, appRules = mapOf(ig to rule))),
    )

    // Case A: Stale expired break (blockedUntil <= now) still sitting in usage.sessions when Openings.of / start runs
    val tEnd = at("2026-12-09T11:00")
    val staleSessions = mapOf("p/app/$ig" to UseSession(5, "2026-12-09", 0L, blockedUntil = tEnd))
    val cJustAfter = Conditions(tEnd + 500, ROME, UsageLedger(sessions = staleSessions))
    assertNull(BlockEngine.decideApp(state, ig, cJustAfter, alwaysAllowed))
    val opening = Openings.of(state, ig, cJustAfter)
    assertNotNull("Must still ask how long when a stale expired break hasn't been pruned yet", opening)
    assertEquals(listOf(5, 10, 15), opening!!.choices)
    val started = Openings.start(state, ig, 10, cJustAfter)
    assertNull("Openings.start must replace an expired break instead of keeping it", started.sessions["p/app/$ig"]?.blockedUntil)
    assertEquals(10, started.sessions["p/app/$ig"]?.minutes)

    // Case B: Day rollover at 04:00 — an unfinished stay session from yesterday must NOT grant a full fresh stay without asking
    val cBeforeRollover = Conditions(
      at("2026-12-09T03:50"),
      ROME,
      UsageLedger(mapOf("p" to ProfileUsage("2026-12-08", mapOf(ig to 10 * MINUTE_MS)))),
    )
    val oldSession = Openings.start(state, ig, 15, cBeforeRollover).sessions
    val cAfterRollover = Conditions(
      at("2026-12-09T04:01"),
      ROME,
      UsageLedger(mapOf("p" to ProfileUsage("2026-12-09", mapOf(ig to 1 * MINUTE_MS))), sessions = oldSession),
    )
    val updated = Openings.update(state, cAfterRollover)
    assertTrue("Unfinished stay session from previous day should reset on new day", updated.isEmpty())
    val openingNewDay = Openings.of(state, ig, cAfterRollover.copy(usage = cAfterRollover.usage.copy(sessions = updated)))
    assertEquals(listOf(5, 10, 15), openingNewDay!!.choices)
  }

  // ============================================================================================
  // 2. Adversarial Anti-Bypass & Edge-Case Tests
  // ============================================================================================

  @Test fun `tightening both own limit and category limit to BLOCKED applies at once regardless of otherApps or category mode`() {
    val now = at("2026-12-09T10:00")

    // Case A: otherApps changes ALLOWED -> BLOCKED while ig leaves both its own limit and social's limit
    val pA = Profile(
      id = "p",
      name = "Focus",
      enabled = true,
      alwaysOn = true,
      otherApps = AppAccess.ALLOWED,
      appRules = mapOf(ig to AppRule.limited(15, null)),
      categoryRules = mapOf("social" to CategoryRule(AppRule.limited(30, null))),
    )
    val sA = strict(pA).edit("p", now) {
      it.copy(
        otherApps = AppAccess.BLOCKED,
        appRules = emptyMap(),
        categoryRules = mapOf("social" to CategoryRule(AppRule.limited(30, null), except = setOf(ig))),
      )
    }
    assertEquals(AppRule.Access.BLOCKED, sA.profile("p")!!.ruleFor(ig).access)
    // ig's prior use MUST still count toward social while SetCategoryUse waits!
    assertEquals("social", sA.profile("p")!!.countsToward(ig))
    assertEquals(listOf(FieldKeys.categoryUse("p", "social", ig)), sA.pending.map { it.change.field })

    // Case B: social changes LIMITED -> BLOCKED while ig removes its own LIMITED rule (follows social = BLOCKED)
    val sB = strict(pA).edit("p", now) {
      it.copy(
        appRules = emptyMap(),
        categoryRules = mapOf("social" to CategoryRule(AppRule.BLOCKED)),
      )
    }
    assertEquals(AppRule.Access.BLOCKED, sB.profile("p")!!.ruleFor(ig).access)
    assertEquals(AppRule.Access.BLOCKED, sB.profile("p")!!.ruleFor(tiktok).access)
    assertTrue("No change should wait when tightening both category and app to BLOCKED", sB.pending.isEmpty())
  }

  @Test fun `OPENS_PER_CATEGORY activeOpens lets current app stay open without letting another app in the same category open`() {
    val now = at("2026-12-09T10:00")
    val day = "2026-12-09"
    val p = Profile(
      id = "p",
      name = "Social",
      enabled = true,
      alwaysOn = true,
      categoryRules = mapOf("social" to CategoryRule(AppRule.limited(null, 3))),
    )
    val state = strict(p)
    // 3 opens used in social (2 ig + 1 tiktok), user is currently inside ig (activeOpens = {ig}).
    val usage = UsageLedger(
      mapOf(
        "p" to ProfileUsage(
          day = day,
          opensByApp = mapOf(ig to 2, tiktok to 1),
          activeOpens = setOf(ig),
        ),
      ),
    )
    val c = Conditions(now, ROME, usage)
    // Staying in ig is still allowed (it is the active 3rd open)...
    assertNull(BlockEngine.decideApp(state, ig, c, alwaysAllowed))
    // ...but opening tiktok (e.g. split screen or before activeOpens clears) MUST be blocked!
    assertEquals(BlockReason.Kind.LIMIT_APP_OPENS, BlockEngine.decideApp(state, tiktok, c, alwaysAllowed)?.kind)
  }

  @Test fun `removing the last waiting place under a pending SetPlaceMode clears the ghost pending change`() {
    val now = at("2026-12-09T10:00")
    val p = work().copy(places = listOf(home), placeMode = PlaceMode.BLOCK_HERE)
    var s = strict(p)

    // Switch mode to BLOCK_EVERYWHERE_BUT_HERE keeping Home -> in-force becomes empty places, SetPlaceMode waits.
    s = s.edit("work", now) { it.copy(placeMode = PlaceMode.BLOCK_EVERYWHERE_BUT_HERE, places = listOf(home)) }
    assertEquals(PlaceMode.BLOCK_EVERYWHERE_BUT_HERE, s.profile("work")!!.placeMode)
    assertTrue(s.profile("work")!!.places.isEmpty())
    assertEquals(1, s.pending.size)

    // Now remove Home in the editor -> matches in-force (empty places, BLOCK_EVERYWHERE_BUT_HERE), so queue must be empty!
    s = s.edit("work", now + 1000) { it.copy(places = emptyList()) }
    assertTrue("No ghost SetPlaceMode(empty) should stay in pending: ${s.pending}", s.pending.isEmpty())
  }

  @Test fun `UsageFromEvents withoutWaits preserves zero-duration opens outside earlier waits`() {
    val t0 = at("2026-12-09T10:00")
    val wait = Wait(ig, t0, t0 + 10 * SECOND_MS, opened = true)
    val zeroDurationNow = t0 + HOUR_MS
    val openNow = Session(ig, zeroDurationNow, zeroDurationNow, isOpen = true, goesOn = true)
    val result = UsageFromEvents.withoutWaits(listOf(openNow), listOf(wait), zeroDurationNow)
    assertEquals(listOf(openNow), result)

    // Meanwhile a zero-duration open INSIDE a wait IS suppressed!
    val insideWait = Session(ig, t0 + 5 * SECOND_MS, t0 + 5 * SECOND_MS, isOpen = true, goesOn = true)
    assertTrue(UsageFromEvents.withoutWaits(listOf(insideWait), listOf(wait), t0 + 5 * SECOND_MS).isEmpty())
  }

  // ============================================================================================
  // 3. DST Spring-Forward & Fall-Back 25-Hour Simulation
  // ============================================================================================

  @Test fun `DST fall-back and spring-forward keep windowEnd, nextStart, TimeEdges, and BlockReason until strictly in the future`() {
    // Europe/Rome 2026-10-25 (Sunday): clocks fall back from 03:00+02:00 to 02:00+01:00.
    // Night window crosses midnight Saturday 22:00 -> Sunday 02:30.
    val nightCross = Profile(
      id = "night",
      name = "Night",
      enabled = true,
      days = setOf(6, 7),
      windows = listOf(TimeWindow(22 * 60, 2 * 60 + 30)),
      appRules = mapOf(ig to AppRule.BLOCKED),
    )
    // Morning window starts right in the ambiguous hour: 02:30 - 05:00 on Sunday.
    val ambiguousStart = Profile(
      id = "early",
      name = "Early",
      enabled = true,
      days = setOf(7),
      windows = listOf(TimeWindow(2 * 60 + 30, 5 * 60)),
      appRules = mapOf(tiktok to AppRule.BLOCKED),
    )
    val state = strict(nightCross, ambiguousStart)

    // Walk the ENTIRE 25-hour fall-back day (2026-10-25 00:00+02:00 .. 2026-10-26 00:00+01:00) in 5-min steps!
    val fallStart = ZonedDateTime.of(2026, 10, 25, 0, 0, 0, 0, ROME).toInstant().toEpochMilli()
    val fallEnd = ZonedDateTime.of(2026, 10, 26, 0, 0, 0, 0, ROME).toInstant().toEpochMilli()
    assertEquals(25 * HOUR_MS, fallEnd - fallStart)

    var t = fallStart
    while (t < fallEnd) {
      val c = Conditions(t, ROME)
      val rIg = BlockEngine.decideApp(state, ig, c, alwaysAllowed)
      if (rIg?.until != null) {
        assertTrue("Fall-back ig until=${rIg.until} <= now=$t (${Instant.ofEpochMilli(t).atZone(ROME)})", rIg.until > t)
      }
      val rTt = BlockEngine.decideApp(state, tiktok, c, alwaysAllowed)
      if (rTt?.until != null) {
        assertTrue("Fall-back tiktok until=${rTt.until} <= now=$t (${Instant.ofEpochMilli(t).atZone(ROME)})", rTt.until > t)
      }
      val edge = TimeEdges.next(state, t, ROME)
      assertNotNull(edge)
      assertTrue("Fall-back TimeEdges=$edge <= now=$t", edge!! > t)
      t += 5 * MINUTE_MS
    }

    // Specifically check the SECOND 02:15 (+01:00) on fall-back Sunday!
    val second0215 = ZonedDateTime.of(2026, 10, 25, 2, 15, 0, 0, ROME).withLaterOffsetAtOverlap()
    val second0230 = ZonedDateTime.of(2026, 10, 25, 2, 30, 0, 0, ROME).withLaterOffsetAtOverlap()
    assertEquals(second0230, Schedule.windowEnd(nightCross, second0215))
    assertEquals(second0230, Schedule.nextStart(ambiguousStart, second0215))
    assertEquals(second0230.toInstant().toEpochMilli(), TimeEdges.next(state, second0215.toInstant().toEpochMilli(), ROME))

    // Also walk the 23-hour spring-forward day (2026-03-29 in Europe/Rome: 02:00 jumps to 03:00)!
    val springStart = ZonedDateTime.of(2026, 3, 29, 0, 0, 0, 0, ROME).toInstant().toEpochMilli()
    val springEnd = ZonedDateTime.of(2026, 3, 30, 0, 0, 0, 0, ROME).toInstant().toEpochMilli()
    assertEquals(23 * HOUR_MS, springEnd - springStart)
    t = springStart
    while (t < springEnd) {
      val c = Conditions(t, ROME)
      BlockEngine.decideApp(state, ig, c, alwaysAllowed)?.until?.let { assertTrue(it > t) }
      BlockEngine.decideApp(state, tiktok, c, alwaysAllowed)?.until?.let { assertTrue(it > t) }
      val edge = TimeEdges.next(state, t, ROME)
      assertNotNull(edge)
      assertTrue(edge!! > t)
      t += 5 * MINUTE_MS
    }
  }

  // ============================================================================================
  // 4. 48-Hour Full-Stack Power-User Gauntlet (5 profiles + Events + Split-screen + PiP + Waits +
  //    Openings + Places + Unblock + Dumbphone + Emergency + DND + Stats)
  // ============================================================================================

  @Test fun `48-hour full-stack multi-profile simulation with split screen, PiP, waits, places, unblock, Dumbphone and DND`() {
    val t0 = at("2026-12-09T09:00") // Wednesday 09:00
    val work = Profile(
      id = "work",
      name = "Work",
      enabled = true,
      days = (1..5).toSet(),
      windows = listOf(TimeWindow(9 * 60, 18 * 60)),
      places = listOf(office),
      placeMode = PlaceMode.BLOCK_HERE,
      appRules = mapOf(
        ig to AppRule.limited(15, 3).copy(pauseSeconds = 20, breakMinutes = 30, stayMinutes = listOf(3, 5, 10)),
      ),
      categoryRules = mapOf(
        "social" to CategoryRule(AppRule.limited(25, 5).copy(pauseSeconds = 10, breakMinutes = 60, stayMinutes = listOf(5, 10, 15))),
      ),
      sites = setOf("reddit.com/r/popular"),
      options = ProfileOptions(doNotDisturb = true, dndSettings = mapOf(DndKey.GRAYSCALE to 1)),
      sections = blocking(SectionCatalog.YOUTUBE_SHORTS),
    )
    val detox = Profile(
      id = "detox",
      name = "Detox",
      enabled = true,
      alwaysOn = true,
      screenTimeMinutes = 40,
      sites = setOf("twitter.com"),
      sections = blocking(SectionCatalog.INSTAGRAM_REELS, SectionCatalog.WHATSAPP_UPDATES, SectionCatalog.WHATSAPP_COMMUNITIES, SectionCatalog.YOUTUBE_SUBSCRIPTIONS),
    )
    val night = Profile(
      id = "night",
      name = "Night",
      enabled = true,
      days = (1..7).toSet(),
      windows = listOf(TimeWindow(18 * 60, 7 * 60)), // Handover right at 18:00!
      otherApps = AppAccess.BLOCKED,
      appRules = mapOf(maps to AppRule.ALLOWED),
      options = ProfileOptions(doNotDisturb = true, dndSettings = mapOf(DndKey.DARK_THEME to 1)),
    )

    var state = AppState(
      settings = Settings(delaySeconds = 600, onboardingDone = true, emergencyModeEnabled = true, emergencyDurationSeconds = 30),
      profiles = listOf(work, detox, night),
    )
    val atOffice = mapOf("work" to PlaceStatus.INSIDE)

    // 09:00: Check merged Opening for ig (Work own + Work social category):
    // max pause = 20s, tightest stay = [3, 5, 10], max break = 60 min!
    val opening0 = Openings.of(state, ig, Conditions(t0, ROME, places = atOffice))!!
    assertEquals(20, opening0.pauseSeconds)
    assertEquals(listOf(3, 5, 10), opening0.choices)
    assertEquals(60, opening0.breakMinutes)

    // Simulate realistic Android usage events from 09:00 to 09:30:
    // - 09:00:00 - 09:00:10: User tries ig, refuses on waiting screen (Wait opened=false) -> 0 opens, 0 ms!
    // - 09:02:00 - 09:02:20: User opens ig, waits 20s (Wait opened=true), picks 5 min, uses ig until 09:07:20 (5 min).
    // - 09:04:20 - 09:07:20: User ALSO puts tiktok in split screen alongside ig (3 min overlap: social counts 5 min total, NOT 8 min!).
    // - 09:08:00 - 09:15:00: User watches YouTube in PiP (paused activity with window shown until 09:15:00) -> 7 min screenTime!
    val events = listOf(
      AppEvent(t0, ig, "Main", resumed = true),
      AppEvent(t0 + 10 * SECOND_MS, ig, "Main", resumed = false),
      AppEvent(t0 + 10 * SECOND_MS, ig, "Main", resumed = false, stopped = true),
      AppEvent(t0 + 10 * SECOND_MS, launcher, "Home", resumed = true),
      AppEvent(t0 + 2 * MINUTE_MS, launcher, "Home", resumed = false),
      AppEvent(t0 + 2 * MINUTE_MS, ig, "Main", resumed = true),
      AppEvent(t0 + 4 * MINUTE_MS + 20 * SECOND_MS, tiktok, "Main", resumed = true),
      AppEvent(t0 + 7 * MINUTE_MS + 20 * SECOND_MS, ig, "Main", resumed = false),
      AppEvent(t0 + 7 * MINUTE_MS + 20 * SECOND_MS, ig, "Main", resumed = false, stopped = true),
      AppEvent(t0 + 7 * MINUTE_MS + 20 * SECOND_MS, tiktok, "Main", resumed = false),
      AppEvent(t0 + 7 * MINUTE_MS + 20 * SECOND_MS, tiktok, "Main", resumed = false, stopped = true),
      AppEvent(t0 + 7 * MINUTE_MS + 20 * SECOND_MS, yt, "Player", resumed = true),
      AppEvent(t0 + 8 * MINUTE_MS, yt, "Player", resumed = false), // enters PiP!
      AppEvent(t0 + 8 * MINUTE_MS, maps, "Map", resumed = true),
      AppEvent(t0 + 15 * MINUTE_MS, maps, "Map", resumed = false),
      AppEvent(t0 + 15 * MINUTE_MS, maps, "Map", resumed = false, stopped = true),
    )
    val windows = listOf(
      WindowChange(t0 + 7 * MINUTE_MS + 20 * SECOND_MS, yt, shown = true),
      WindowChange(t0 + 15 * MINUTE_MS, yt, shown = false), // PiP dismissed!
    )
    val waits = listOf(
      Wait(ig, t0, t0 + 10 * SECOND_MS, opened = false),
      Wait(ig, t0 + 2 * MINUTE_MS, t0 + 2 * MINUTE_MS + 20 * SECOND_MS, opened = true),
    )

    val tPick = t0 + 2 * MINUTE_MS + 20 * SECOND_MS
    val tCheck = t0 + 15 * MINUTE_MS
    val activeLog = UsageFromEvents.record(ActiveLog(), state, Conditions(tCheck, ROME, places = atOffice))
    val dayStart = UsageFromEvents.dayStart(state, tCheck, ROME)
    val sessions = UsageFromEvents.withoutWaits(UsageFromEvents.sessions(events, dayStart, tCheck), waits, tCheck)
    val behind = UsageFromEvents.withoutWaits(UsageFromEvents.behind(events, windows, dayStart, tCheck), waits, tCheck)

    // User started 5-min session for ig at 09:02:20 (starts BOTH work/app/ig and work/cat/social!)
    val chosenLedger = Openings.start(state, ig, 5, Conditions(tPick, ROME, places = atOffice))
    val byProfile = UsageFromEvents.usage(state, activeLog, sessions, alwaysAllowed, Conditions(tCheck, ROME, places = atOffice), behind = behind)
    val ledgerBeforeUpdate = chosenLedger.copy(byProfile = byProfile, active = activeLog, waits = waits)

    // Verify exact accounting:
    // - ig: 1 open (refused open NOT counted!), 5 min used (wait NOT counted!)
    // - tiktok: 1 open, 3 min used
    // - social category: 5 min used (3 min split-screen overlap counted ONCE!)
    // - yt: 40s foreground + 7 min PiP = 7m40s
    // - maps: 7 min foreground
    // - detox totalMs: 5m (ig+tiktok) + 40s (yt) + 7m (maps+yt PiP overlap counted once) = 12m40s
    val workUsage = byProfile.getValue("work")
    assertEquals(1, workUsage.opensByApp[ig])
    assertEquals(5 * MINUTE_MS, workUsage.msByApp[ig])
    assertEquals(3 * MINUTE_MS, workUsage.msByApp[tiktok])
    assertEquals(5 * MINUTE_MS, workUsage.msByCategory["social"])
    assertEquals(7 * MINUTE_MS + 40 * SECOND_MS, byProfile.getValue("detox").msByApp[yt])
    assertEquals(12 * MINUTE_MS + 40 * SECOND_MS, byProfile.getValue("detox").totalMs)

    // Update Openings at 09:15: both ig (30 min break) and social (60 min break) are now used up!
    val finalSessions = Openings.update(state, Conditions(tCheck, ROME, ledgerBeforeUpdate, atOffice))
    val ledger = ledgerBeforeUpdate.copy(sessions = finalSessions)
    val c15 = Conditions(tCheck, ROME, ledger, atOffice)

    // ig is on BREAK until 09:15 + 60m = 10:15 (max of own 30m and social 60m), tiktok is ALSO on BREAK until 10:15!
    val igBlock = BlockEngine.decideApp(state, ig, c15, alwaysAllowed)!!
    assertEquals(BlockReason.Kind.BREAK, igBlock.kind)
    assertEquals(tCheck + 60 * MINUTE_MS, igBlock.until)
    assertEquals(tCheck + 60 * MINUTE_MS, BlockEngine.decideApp(state, tiktok, c15, alwaysAllowed)?.until)

    // Single-item Unblock for ig (requested at 09:15 with 10-min delay, covering 09:15..09:45 -> effective 09:25..09:45):
    state = TimeDelay.submit(state, SetUnblock(UnblockTarget.app(ig), Pause(tCheck, tCheck + 30 * MINUTE_MS)), tCheck, newId()).state
    assertEquals(Pause(tCheck + 10 * MINUTE_MS, tCheck + 30 * MINUTE_MS), state.unblockWaiting(UnblockTarget.app(ig), tCheck))
    // Still blocked at 09:24, unblocked at 09:25 while tiktok stays blocked!
    state = TimeDelay.applyDue(state, tCheck + 10 * MINUTE_MS)
    val c25 = Conditions(tCheck + 10 * MINUTE_MS, ROME, ledger, atOffice)
    assertNull(BlockEngine.decideApp(state, ig, c25, alwaysAllowed))
    assertNull(Openings.of(state, ig, c25))
    assertEquals(BlockReason.Kind.BREAK, BlockEngine.decideApp(state, tiktok, c25, alwaysAllowed)?.kind)

    // At 09:45 unblock ends -> ig is STILL on BREAK until 10:15!
    val c45 = Conditions(tCheck + 30 * MINUTE_MS, ROME, ledger, atOffice)
    assertEquals(BlockReason.Kind.BREAK, BlockEngine.decideApp(state, ig, c45, alwaysAllowed)?.kind)

    // Handover at 18:00: Work blocks reddit.com/r/popular until 18:00; Night blocks ig from 18:00 to 07:00!
    val c1750 = Conditions(at("2026-12-09T17:50"), ROME, places = atOffice)
    // ig isn't blocked at 17:50 (break ended at 10:15), but Shorts IS blocked by Work until 18:00:
    assertEquals(at("2026-12-09T18:00"), BlockEngine.decideSection(state, c1750, SectionCatalog.YOUTUBE_SHORTS)?.until)
    // Unsupported browser blocked by Detox (alwaysOn) -> until = null!
    assertNull(BlockEngine.decideBrowser(state, unknownBrowser, setOf(chrome, opera, unknownBrowser), c1750)!!.until)
    // Supported browsers allowed as apps (only pages blocked):
    assertNull(BlockEngine.decideBrowser(state, chrome, setOf(chrome, opera, unknownBrowser), c1750))
    assertEquals("reddit.com/r/popular", BlockEngine.decideSite(state, "https://www.reddit.com/r/popular/hot?t=day", c1750)?.link)
    assertNull(BlockEngine.decideSite(state, "https://www.reddit.com/r/popular_science", c1750))

    // DND rules: at 17:50 Work DND is active, Night DND is inactive; at 18:00 Work DND is inactive, Night DND is active!
    val dnd1750 = DndRules.wanted(state, c1750).associate { it.profileId to it.active }
    assertEquals(true, dnd1750["work"])
    assertEquals(false, dnd1750["night"])
    assertEquals(false, dnd1750[DndRules.DUMBPHONE_ID])
    val dnd1800 = DndRules.wanted(state, Conditions(at("2026-12-09T18:00"), ROME, places = atOffice)).associate { it.profileId to it.active }
    assertEquals(false, dnd1800["work"])
    assertEquals(true, dnd1800["night"])

    // Start Dumbphone mode at 18:00 for 30 min -> DND for Dumbphone becomes active, then Emergency suspends BOTH!
    state = TimeDelay.submit(state, SetQuickBlockEnd(at("2026-12-09T18:30"), setOf(maps)), at("2026-12-09T18:00"), newId()).state
    val dndQb = DndRules.wanted(state, Conditions(at("2026-12-09T18:05"), ROME, places = atOffice)).associate { it.profileId to it.active }
    assertEquals(true, dndQb[DndRules.DUMBPHONE_ID])
    assertEquals(true, dndQb["night"])
    val em = TimeDelay.submit(state, ActivateEmergencyMode(at("2026-12-09T18:05")), at("2026-12-09T18:05"), newId()).state
    val dndEm = DndRules.wanted(em, Conditions(at("2026-12-09T18:05") + 5_000L, ROME, places = atOffice)).associate { it.profileId to it.active }
    assertEquals(false, dndEm[DndRules.DUMBPHONE_ID])
    assertEquals(false, dndEm["night"])
  }

  // ============================================================================================
  // 5. Noisy GPS Commute & Multi-Place Simulation
  // ============================================================================================

  @Test fun `noisy GPS commute never falsely leaves Home and respects multi-place UNKNOWN semantics`() {
    var kHome = PlaceKnowledge()
    var kOffice = PlaceKnowledge()
    val t0 = 1_000_000L

    // 1) Initial accurate fix at Home -> INSIDE (proven)
    kHome = PlaceCheck.check(home, kHome, Reading(45.4642, 9.1900, 20.0, t0))
    assertEquals(PlaceKnowledge(inside = true, proven = true), kHome)

    // 2) Wild Wi-Fi glitch 500m away with 200m error (beyond = 350m <= 6 * 200m = 1200m) -> keeps INSIDE, unproven!
    kHome = PlaceCheck.check(home, kHome, Reading(45.4687, 9.1900, 200.0, t0 + 60_000L))
    assertEquals(PlaceKnowledge(inside = true, proven = false), kHome)

    // 3) Actually commuting to Office (2.2 km away, 15m GPS error -> beyond > 6 * 15) -> OUTSIDE Home, INSIDE Office!
    kHome = PlaceCheck.check(home, kHome, Reading(45.4780, 9.2100, 15.0, t0 + 10 * MINUTE_MS))
    kOffice = PlaceCheck.check(office, kOffice, Reading(45.4780, 9.2100, 15.0, t0 + 10 * MINUTE_MS))
    assertEquals(PlaceKnowledge(inside = false, proven = true), kHome)
    assertEquals(PlaceKnowledge(inside = true, proven = true), kOffice)

    // 4) Multi-place status aggregation:
    //    - INSIDE any place -> INSIDE (even if another place is unknown!)
    //    - OUTSIDE one + UNKNOWN another -> UNKNOWN (fail-closed: blocks!)
    //    - OUTSIDE all -> OUTSIDE
    val pBoth = Profile("p1", "Both", enabled = true, alwaysOn = true, places = listOf(home, office))
    val pOnlyHome = Profile("p2", "HomeOnly", enabled = true, alwaysOn = true, places = listOf(home))
    val s = strict(pBoth, pOnlyHome)

    assertEquals(
      mapOf("p1" to PlaceStatus.INSIDE, "p2" to PlaceStatus.OUTSIDE),
      PlaceStates.statuses(s, mapOf(PlaceStates.key(home) to false, PlaceStates.key(office) to true)),
    )
    assertEquals(
      mapOf("p1" to PlaceStatus.UNKNOWN, "p2" to PlaceStatus.OUTSIDE),
      PlaceStates.statuses(s, mapOf(PlaceStates.key(home) to false)),
    )
    assertEquals(
      mapOf("p1" to PlaceStatus.OUTSIDE, "p2" to PlaceStatus.OUTSIDE),
      PlaceStates.statuses(s, mapOf(PlaceStates.key(home) to false, PlaceStates.key(office) to false)),
    )
  }

  // ============================================================================================
  // 6. Browser URL, RTL Bidi, Preview, Firefox Compose Bar, and Tamper Edge Cases
  // ============================================================================================

  @Test fun `browser address parsing handles RTL marks, userinfo, ports, multi-slashes, Brave suffixes and Firefox descriptions`() {
    // RTL bidi marks + port + userinfo + query + fragment + multi-slashes
    val weird = "\u200Ehttps://user:pass@WWW.Reddit.com:8443//r//popular/?sort=hot#top\u200F"
    val parsed = Sites.parse(weird)!!
    assertEquals("www.reddit.com", parsed.host)
    assertEquals("/r/popular", parsed.path)
    assertTrue(Sites.covers("reddit.com/r/popular", parsed))
    assertFalse(Sites.covers("reddit.com/r/pop", parsed))

    // Brave accessibility suffix after ". "
    assertEquals("reddit.com/r/popular", Browsers.addressFromBar("reddit.com/r/popular. Connection is not secure"))
    assertEquals("reddit.com", Browsers.hostFromBar("reddit.com. Connection is secure", focused = false))
    assertNull(Browsers.hostFromBar("reddit.com", focused = true))

    // Firefox Compose bar descriptions (normal, cached page, custom tab with website in title, search term)
    assertEquals("reddit.com", Browsers.addressInDescription(" reddit.com. Search or enter address"))
    assertEquals("youtube.com", Browsers.addressInDescription(" Cached page | youtube.com. Search or enter address"))
    assertEquals("reddit.com", Browsers.addressInDescription("example.org news reddit.com. Search or enter address"))
    assertNull(Browsers.addressInDescription(" how to cook pasta. Search or enter address"))

    // Shorts, Subscriptions, Reels URL edge cases
    assertEquals(SectionCatalog.YOUTUBE_SHORTS, SectionCatalog.atAddress("https://m.youtube.com/shorts/abc123?feature=share"))
    assertNotEquals(SectionCatalog.YOUTUBE_SHORTS, SectionCatalog.atAddress("https://m.youtube.com/shorts_info"))
    assertEquals(SectionCatalog.YOUTUBE_SUBSCRIPTIONS, SectionCatalog.atAddress("https://youtube.com/feed/subscriptions/"))
    assertEquals(SectionCatalog.INSTAGRAM_REELS, SectionCatalog.atAddress("https://www.instagram.com/reel/XYZ/"))
    assertEquals(SectionCatalog.INSTAGRAM_REELS, SectionCatalog.atAddress("https://instagram.com/reels/"))
    assertNotEquals(SectionCatalog.INSTAGRAM_REELS, SectionCatalog.atAddress("https://instagram.com/reeltalk/"))
  }
}
