package io.github.teoang.haltnow.core

import io.github.teoang.haltnow.core.sections.AppSection
import io.github.teoang.haltnow.core.sections.SectionCatalog
import io.github.teoang.haltnow.core.sections.SectionRule
import java.time.Instant
import kotlin.random.Random
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * Deterministic randomized state-machine simulation ("fuzzer") exercising thousands of
 * combinations of profiles, app/category rules, daily limits, Openings (Pause before opening +
 * Ask how long), websites, schedules, shared places, pauses, Vacation mode, Emergency mode,
 * Dumbphone mode, single-item Unblock, Time Delay, Backup/Restore, and TimeEdges.
 *
 * Every transition asserts core security and consistency invariants.
 */
class DeepStateMachineSimulationTest {

  private val ig = "com.instagram.android"
  private val tiktok = "com.zhiliaoapp.musically"
  private val youtube = "com.google.android.youtube"
  private val whatsapp = "com.whatsapp"
  private val maps = "com.google.android.apps.maps"
  private val reddit = "com.reddit.frontpage"
  private val allApps = listOf(ig, tiktok, youtube, whatsapp, maps, reddit)
  private val allSites = listOf("reddit.com", "reddit.com/r/popular", "twitter.com", "wikipedia.org", "docs.google.com")
  private val allPlaces = listOf(
    Place("Home", 45.4642, 9.1900, 150, id = "place-home"),
    Place("Office", 45.4780, 9.2100, 200, id = "place-office"),
    Place("Gym", 45.4500, 9.1700, 100, id = "place-gym"),
  )
  private val baseTime = at("2026-12-07T08:00") // Monday 08:00 Rome

  @Before fun setupCategories() {
    Categories.byPackage = mapOf(
      ig to "social",
      tiktok to "social",
      youtube to "video",
      whatsapp to "messaging",
      reddit to "forums",
    )
  }

  @After fun resetCategories() {
    Categories.byPackage = emptyMap()
  }

  @Test fun `randomized adversarial state-machine simulation holds all invariants across 250 worlds`() {
    for (seed in 1..250) {
      runWorld(seed)
    }
  }

  /**
   * Chained multi-field editor saves while previous edits are still waiting:
   * after every pending change applies, the resulting profile MUST converge to the exact
   * profile the user last saved in the editor (except stillCounted, which drains separately,
   * and normalized redundant ALLOWED rules dropped when otherApps becomes ALLOWED).
   */
  @Test fun `chained multi-field editor saves converge to the exact target profile after Time Delay`() {
    for (seed in 1..200) {
      val rng = Random(seed * 77773L)
      var now = baseTime
      var idSeq = 0
      val mkId: () -> String = { "conv_${seed}_${idSeq++}" }
      val initial = randomProfile(rng, "p0", "Main", enabled = true).copy(
        // Keep options & DND fixed because projectedProfile intentionally leaves toggle switches out.
        options = ProfileOptions(),
        sections = emptyMap(),
      )
      var state = AppState(
        settings = Settings(delaySeconds = 3600, onboardingDone = true),
        profiles = listOf(initial),
      )

      var lastTarget = initial
      for (editStep in 0 until 8) {
        now += rng.nextLong(1, 1200) * SECOND_MS
        // Half the time advance & apply any pending changes that became due mid-editing!
        if (editStep == 4) {
          state = TimeDelay.applyDue(state, now)
        }
        val shown = TimeDelay.projectedProfile(state, "p0")!!
        val edited = mutateNonToggleFields(rng, shown)
        val changes = ProfileDiff.changes(shown, edited.copy(enabled = shown.enabled), state.savedPlaces(), state)
        val stateBefore = state
        state = TimeDelay.submitAll(state, changes, now, mkId).first
        lastTarget = edited

        // Check projection matches right away (modulo redundant ALLOWED rules when otherApps == ALLOWED
        // and stillCounted which is internal anti-bypass bookkeeping).
        val projectedAfter = TimeDelay.projectedProfile(state, "p0")!!
        val dbg = "seed=$seed editStep=$editStep\n" +
          "  inForceBefore=${stateBefore.profile("p0")}\n" +
          "  pendingBefore=${stateBefore.pending.map { "${it.appliesAt}:${it.change}" }}\n" +
          "  shown=$shown\n" +
          "  edited=$edited\n" +
          "  changes=$changes\n" +
          "  inForceAfter=${state.profile("p0")}\n" +
          "  pendingAfter=${state.pending.map { "${it.appliesAt}:${it.change}" }}\n" +
          "  projectedAfter=$projectedAfter"
        assertProfileEquivalent(dbg, lastTarget, projectedAfter)
      }

      // Now advance past every pending change and verify the real in-force profile converges!
      val maxDue = state.pending.maxOfOrNull { it.appliesAt } ?: now
      val finalState = TimeDelay.applyDue(state, maxDue + 1)
      assertTrue("seed=$seed: pending not empty after drain", finalState.pending.isEmpty())
      assertProfileEquivalent("seed=$seed (drained)", lastTarget, finalState.profile("p0")!!)
    }
  }

  private fun assertProfileEquivalent(ctx: String, expected: Profile, actual: Profile) {
    // Normalize: drop stillCounted and check semantic equivalence on every app, site, schedule, place, limit.
    assertEquals("$ctx: otherApps", expected.otherApps, actual.otherApps)
    assertEquals("$ctx: screenTimeMinutes", expected.screenTimeMinutes, actual.screenTimeMinutes)
    assertEquals("$ctx: siteMode", expected.siteMode, actual.siteMode)
    assertEquals("$ctx: sites", expected.sites, actual.sites)
    assertEquals("$ctx: alwaysOn", expected.alwaysOn, actual.alwaysOn)
    assertEquals("$ctx: days", expected.days, actual.days)
    assertEquals("$ctx: weekCoverage", Schedule.weekCoverage(expected), Schedule.weekCoverage(actual))
    assertEquals("$ctx: placeMode (when places non-empty)", expected.places.isNotEmpty(), actual.places.isNotEmpty())
    if (expected.places.isNotEmpty()) {
      assertEquals("$ctx: placeMode", expected.placeMode, actual.placeMode)
      assertEquals("$ctx: places", expected.places.map { it.identity() }.toSet(), actual.places.map { it.identity() }.toSet())
    }
    fun AppRule.normalized() = if (access != AppRule.Access.LIMITED || breakMinutes == null) copy(stayMinutes = DEFAULT_STAY_MINUTES) else this
    for (app in allApps) {
      assertEquals("$ctx: effective ruleFor($app)", expected.ruleFor(app).normalized(), actual.ruleFor(app).normalized())
      assertEquals("$ctx: countsToward($app)", expected.countsToward(app), actual.countsToward(app))
    }
  }

  private fun mutateNonToggleFields(rng: Random, p: Profile): Profile {
    var out = p
    repeat(rng.nextInt(1, 5)) {
      out = when (rng.nextInt(9)) {
        0 -> {
          val nextAccess = if (out.otherApps == AppAccess.ALLOWED) AppAccess.BLOCKED else AppAccess.ALLOWED
          if (nextAccess == AppAccess.ALLOWED) out.allowingOthers() else out.copy(otherApps = nextAccess)
        }
        1 -> {
          val app = allApps.random(rng)
          val r = if (rng.nextInt(3) == 0) null else randomAppRule(rng)
          out.copy(appRules = if (r == null) out.appRules - app else out.appRules + (app to r))
        }
        2 -> {
          val cat = listOf("social", "video", "forums").random(rng)
          val catApps = allApps.filter { Categories.of(it) == cat }
          val cr = if (rng.nextInt(3) == 0) null else CategoryRule(
            rule = randomAppRule(rng),
            except = catApps.filter { rng.nextInt(3) == 0 }.toSet(),
          )
          out.copy(categoryRules = if (cr == null) out.categoryRules - cat else out.categoryRules + (cat to cr))
        }
        3 -> out.copy(screenTimeMinutes = listOf(null, 15, 45, 90).random(rng))
        4 -> out.copy(
          siteMode = if (rng.nextInt(3) == 0) (if (out.siteMode == BlockMode.ONLY_THESE) BlockMode.ALL_EXCEPT else BlockMode.ONLY_THESE) else out.siteMode,
          sites = allSites.filter { rng.nextBoolean() }.toSet(),
        )
        5 -> out.copy(alwaysOn = !out.alwaysOn)
        6 -> {
          val day = rng.nextInt(1, 8)
          out.copy(days = if (day in out.days) out.days - day else out.days + day)
        }
        7 -> {
          val ws = when (rng.nextInt(3)) {
            0 -> (out.windows + randomWindow(rng)).distinct()
            1 -> if (out.windows.size > 1) out.windows - out.windows.random(rng) else listOf(randomWindow(rng))
            else -> out.windows.mapIndexed { i, w -> if (i == 0) randomWindow(rng) else w }.distinct()
          }
          out.copy(windows = ws.ifEmpty { listOf(randomWindow(rng)) })
        }
        else -> {
          val newMode = if (rng.nextInt(3) == 0) {
            if (out.placeMode == PlaceMode.BLOCK_HERE) PlaceMode.BLOCK_EVERYWHERE_BUT_HERE else PlaceMode.BLOCK_HERE
          } else out.placeMode
          val newPlaces = allPlaces.filter { rng.nextBoolean() }
          out.copy(placeMode = newMode, places = newPlaces)
        }
      }
    }
    return out
  }

  private fun runWorld(seed: Int) {
    val rng = Random(seed * 31337L)
    var now = baseTime + rng.nextLong(0, 7 * 24) * HOUR_MS
    var idSeq = 0
    val mkId: () -> String = { "s${seed}_${idSeq++}" }

    var state = AppState(
      settings = Settings(
        delaySeconds = listOf(60L, 600L, 3600L, 86_400L).random(rng),
        onboardingDone = true,
        preventBypasses = rng.nextBoolean(),
        dayStartMinute = listOf(0, 4 * 60, 5 * 60).random(rng),
        emergencyModeEnabled = rng.nextBoolean(),
        emergencyDurationSeconds = listOf(10, 30, 60).random(rng),
        emergencyCooldownHours = listOf(1, 6, 12).random(rng),
      ),
      profiles = List(rng.nextInt(2, 5)) { idx -> randomProfile(rng, "p$idx", "Profile $idx") },
    )

    val placeStatuses = state.profiles.associate { it.id to PlaceStatus.entries.random(rng) }
    val usage = randomUsage(rng, state, now)

    for (step in 0 until 35) {
      val ctx = "seed=$seed step=$step now=${Instant.ofEpochMilli(now)}"
      val c = Conditions(now, ROME, usage, placeStatuses)

      // Snapshot what is currently blocked (and Openings requirements) before the user attempts an action.
      val blockedAppsBefore = allApps.filter { BlockEngine.decideApp(state, it, c, emptySet()) != null }.toSet()
      val openingsBefore = allApps.associateWith { Openings.of(state, it, c) }
      val blockedSitesBefore = allSites.filter { BlockEngine.decideSite(state, it, c) != null }.toSet()
      val shortsBefore = BlockEngine.decideSection(state, c, SectionCatalog.YOUTUBE_SHORTS) != null
      val reelsBefore = BlockEngine.decideSection(state, c, SectionCatalog.INSTAGRAM_REELS) != null
      val delayBefore = state.settings.delaySeconds
      val strictBefore = state.settings.preventBypasses
      val qbBefore = state.activeQuickBlock(now)

      val actionKind = rng.nextInt(100)
      var isEmergencyActivation = false
      var isTimeAdvance = false
      var isCancel = false

      state = when {
        // 45%: Complex profile edit via editor flow (projectedProfile -> ProfileDiff -> submitAll)
        actionKind < 45 && state.profiles.isNotEmpty() -> {
          val target = state.profiles.random(rng)
          val shown = TimeDelay.projectedProfile(state, target.id)!!
          val edited = mutateProfile(rng, shown)
          val changes = ProfileDiff.changes(shown, edited.copy(enabled = shown.enabled), state.savedPlaces(), state)
          TimeDelay.submitAll(state, changes, now, mkId).first
        }
        // 10%: Toggle profile enabled or pause
        actionKind < 55 && state.profiles.isNotEmpty() -> {
          val target = state.profiles.random(rng)
          val change: Change = if (rng.nextBoolean()) {
            SetEnabled(target.id, !target.enabled)
          } else {
            val pause = if (rng.nextInt(3) == 0) null else randomPause(rng, now)
            SetPause(target.id, pause)
          }
          TimeDelay.submit(state, change, now, mkId).state
        }
        // 10%: Global Vacation / Unblock / Dumbphone / Emergency / Delay / Strict / DayStart
        actionKind < 65 -> {
          val change: Change = when (rng.nextInt(10)) {
            0 -> SetVacation(if (rng.nextBoolean()) randomPause(rng, now) else null)
            1 -> SetUnblock(UnblockTarget.app(allApps.random(rng)), if (rng.nextInt(3) == 0) null else randomPause(rng, now))
            2 -> SetUnblock(UnblockTarget.site(allSites.random(rng)), if (rng.nextInt(3) == 0) null else randomPause(rng, now))
            3 -> SetUnblock(UnblockTarget.section(SectionCatalog.YOUTUBE_SHORTS.id), if (rng.nextInt(3) == 0) null else randomPause(rng, now))
            4 -> SetQuickBlockEnd(now + listOf(-MINUTE_MS, 15 * MINUTE_MS, 60 * MINUTE_MS).random(rng), setOf(maps))
            5 -> SetDumbphoneApp(allApps.random(rng), rng.nextBoolean(), setOf(maps))
            6 -> SetDelay(listOf(0L, 60L, 600L, 3600L, 7200L).random(rng))
            7 -> SetPreventBypasses(rng.nextBoolean())
            8 -> {
              isEmergencyActivation = true
              ActivateEmergencyMode(now)
            }
            else -> SetDayStart(listOf(0, 3 * 60, 4 * 60, 6 * 60).random(rng))
          }
          TimeDelay.submit(state, change, now, mkId).state
        }
        // 10%: Shared place edit/rename or profile create/delete/move
        actionKind < 75 -> {
          val saved = state.savedPlaces()
          val change: Change? = when (rng.nextInt(5)) {
            0 -> saved.randomOrNull(rng)?.let { p ->
              EditPlace(p.identity(), p.latitude + rng.nextDouble(-0.01, 0.01), p.longitude + rng.nextDouble(-0.01, 0.01), listOf(50, 150, 300).random(rng))
            }
            1 -> saved.randomOrNull(rng)?.let { p -> RenamePlace(p.identity(), "Place-${rng.nextInt(50)}") }
            2 -> if (state.profiles.size < 5) CreateProfile(randomProfile(rng, "p_${idSeq++}", "New ${idSeq}", enabled = false)) else null
            3 -> if (state.profiles.size > 1) DeleteProfile(state.profiles.random(rng).id) else null
            else -> if (state.profiles.size > 1) MoveProfile(state.profiles.random(rng).id, rng.nextInt(state.profiles.size)) else null
          }
          if (change != null) TimeDelay.submit(state, change, now, mkId).state else state
        }
        // 10%: Cancel a random pending change
        actionKind < 85 && state.pending.isNotEmpty() -> {
          isCancel = true
          TimeDelay.cancel(state, state.pending.random(rng).id)
        }
        // 15%: Advance time and applyDue
        else -> {
          isTimeAdvance = true
          val jump = when (rng.nextInt(4)) {
            0 -> TimeDelay.nextDue(state)?.let { (it - now).coerceAtLeast(1L) } ?: (30 * MINUTE_MS)
            1 -> TimeEdges.next(state, now, ROME)?.let { (it - now).coerceAtLeast(1L) } ?: (30 * MINUTE_MS)
            2 -> rng.nextLong(1, 120) * MINUTE_MS
            else -> rng.nextLong(1, 90) * SECOND_MS
          }
          now += jump
          TimeDelay.applyDue(state, now)
        }
      }

      // ---- INVARIANT 1: Anti-bypass Time Delay ----
      // When delayBefore > 0 and we did NOT advance time or activate Emergency mode,
      // nothing that was blocked before may become unblocked immediately!
      if (!isTimeAdvance && !isEmergencyActivation && !isCancel && delayBefore > 0L) {
        val cAfter = Conditions(now, ROME, usage, placeStatuses)
        val blockedAppsAfter = allApps.filter { BlockEngine.decideApp(state, it, cAfter, emptySet()) != null }.toSet()
        val blockedSitesAfter = allSites.filter { BlockEngine.decideSite(state, it, cAfter) != null }.toSet()

        assertTrue(
          "$ctx: Time Delay bypassed for apps! Lost=${blockedAppsBefore - blockedAppsAfter}",
          blockedAppsAfter.containsAll(blockedAppsBefore),
        )
        // Openings anti-bypass: an unblocked app with Pause/Ask-how-long cannot have its wait shortened,
        // break shortened/removed, or max stay lengthened immediately (unless it became fully BLOCKED).
        for (app in allApps) {
          if (app in blockedAppsAfter) continue
          val before = openingsBefore[app] ?: continue
          val after = Openings.of(state, app, cAfter)
          assertNotNull("$ctx: Time Delay bypassed Openings for $app! before=$before", after)
          assertTrue(
            "$ctx: pauseSeconds decreased immediately for $app: ${before.pauseSeconds} -> ${after!!.pauseSeconds}",
            after.pauseSeconds >= before.pauseSeconds,
          )
          if (before.breakMinutes != null) {
            assertNotNull("$ctx: breakMinutes removed immediately for $app!", after.breakMinutes)
            assertTrue(
              "$ctx: breakMinutes shortened immediately for $app: ${before.breakMinutes} -> ${after.breakMinutes}",
              after.breakMinutes!! >= before.breakMinutes,
            )
            if (before.choices.isNotEmpty() && after.choices.isNotEmpty()) {
              assertTrue(
                "$ctx: max stay choice grew immediately for $app: ${before.choices} -> ${after.choices}",
                after.choices.max() <= before.choices.max(),
              )
            }
          }
        }
        assertTrue(
          "$ctx: Time Delay bypassed for sites! Lost=${blockedSitesBefore - blockedSitesAfter}",
          blockedSitesAfter.containsAll(blockedSitesBefore),
        )
        if (shortsBefore) {
          assertNotNull("$ctx: Time Delay bypassed for Shorts!", BlockEngine.decideSection(state, cAfter, SectionCatalog.YOUTUBE_SHORTS))
        }
        if (reelsBefore) {
          assertNotNull("$ctx: Time Delay bypassed for Reels!", BlockEngine.decideSection(state, cAfter, SectionCatalog.INSTAGRAM_REELS))
        }
        assertTrue(
          "$ctx: Delay decreased immediately from $delayBefore to ${state.settings.delaySeconds}",
          state.settings.delaySeconds >= delayBefore,
        )
        if (strictBefore) {
          assertTrue("$ctx: Strict mode turned off immediately!", state.settings.preventBypasses)
        }
        if (qbBefore != null) {
          val qbAfter = state.activeQuickBlock(now)
          assertNotNull("$ctx: Active Dumbphone stopped immediately!", qbAfter)
          assertTrue("$ctx: Active Dumbphone shortened immediately!", qbAfter!!.endsAt >= qbBefore.endsAt)
          assertTrue(
            "$ctx: Active Dumbphone gained allowed apps immediately! Added=${qbAfter.allowed - qbBefore.allowed}",
            qbBefore.allowed.containsAll(qbAfter.allowed),
          )
        }
      }

      // ---- INVARIANT 2: Queue hygiene (no duplicate fields, no ghost empty SetPlaceMode) ----
      val fields = state.pending.map { it.change.field }
      assertEquals("$ctx: Duplicate pending fields: $fields", fields.distinct(), fields)
      for (pc in state.pending) {
        assertTrue("$ctx: Pending appliesAt < createdAt", pc.appliesAt >= pc.createdAt)
        val ch = pc.change
        if (ch is SetPlaceMode && ch.places != null && ch.places.isEmpty()) {
          val p = state.profile(ch.profileId)
          assertFalse(
            "$ctx: Ghost no-op SetPlaceMode(empty) left in pending for ${ch.profileId}",
            p != null && p.placeMode == ch.mode && p.places.isEmpty(),
          )
        }
      }

      // ---- INVARIANT 3: BlockReason.until > now and unblocks at `until` ----
      val cNow = Conditions(now, ROME, usage, placeStatuses)
      for (app in allApps) {
        val r = BlockEngine.decideApp(state, app, cNow, emptySet())
        if (r?.until != null) {
          assertTrue("$ctx: decideApp($app).until=${r.until} <= now=$now", r.until > now)
          val atEnd = BlockEngine.decideApp(state, app, cNow.copy(now = r.until), emptySet())
          assertNull("$ctx: decideApp($app) still blocked at its own until=${r.until}: $atEnd", atEnd)
        }
      }
      for (site in allSites) {
        val r = BlockEngine.decideSite(state, site, cNow)
        if (r?.until != null) {
          assertTrue("$ctx: decideSite($site).until=${r.until} <= now=$now", r.until > now)
          val atEnd = BlockEngine.decideSite(state, site, cNow.copy(now = r.until))
          assertNull("$ctx: decideSite($site) still blocked at its own until=${r.until}: $atEnd", atEnd)
        }
      }

      // ---- INVARIANT 4: TimeEdges.next > now ----
      val nextEdge = TimeEdges.next(state, now, ROME)
      if (nextEdge != null) {
        assertTrue("$ctx: TimeEdges.next=$nextEdge <= now=$now", nextEdge > now)
      }

      // ---- INVARIANT 5: Every 5 steps check StateCodec & Backup round-trip ----
      if (step % 5 == 0) {
        val decoded = StateCodec.decode(StateCodec.encode(state))
        assertEquals("$ctx: StateCodec round-trip mismatch", state, decoded)

        val backup = Backup.of(state)
        assertTrue("$ctx: Backup.of(state) failed Backup.isValid", Backup.isValid(backup))
        assertEquals("$ctx: Backup round-trip mismatch", backup, StateCodec.decodeBackup(StateCodec.encodeBackup(backup)))

        val restored = RestoreBackup(backup).apply(state)
        assertEquals("$ctx: Restored delay != 0", 0L, restored.settings.delaySeconds)
        assertFalse("$ctx: Restored preventBypasses != false", restored.settings.preventBypasses)
        assertTrue("$ctx: Restored profiles not all disabled/unpaused", restored.profiles.all { !it.enabled && it.pause == null })
        assertNull("$ctx: Restored quickBlock not null", restored.quickBlock)
        assertNull("$ctx: Restored emergency not null", restored.emergency)
        assertTrue("$ctx: Restored unblocked not empty", restored.unblocked.isEmpty())
        assertTrue("$ctx: Restored pending not empty", restored.pending.isEmpty())
      }
    }

    // ---- INVARIANT 6: Final drain — applyDue past max appliesAt clears queue cleanly ----
    val maxDue = state.pending.maxOfOrNull { it.appliesAt }
    if (maxDue != null) {
      val drained = TimeDelay.applyDue(state, maxDue + 1)
      assertTrue("seed=$seed: Pending queue not empty after draining past maxDue", drained.pending.isEmpty())
    }
  }

  @Test fun `TimeEdges never skips a purely time-driven BlockingNow transition across complex multi-profile worlds`() {
    for (seed in 1..25) {
      val rng = Random(seed * 99991L)
      val start = at("2026-12-07T00:00")
      val state = AppState(
        settings = Settings(
          delaySeconds = 300,
          onboardingDone = true,
          dayStartMinute = listOf(0, 4 * 60).random(rng),
          vacation = if (rng.nextBoolean()) Pause(start + 10 * HOUR_MS, start + 12 * HOUR_MS) else null,
        ),
        profiles = List(3) { idx ->
          randomProfile(rng, "p$idx", "P$idx").copy(
            enabled = true,
            pause = if (rng.nextBoolean()) Pause(start + (idx + 2) * HOUR_MS, start + (idx + 3) * HOUR_MS) else null,
          )
        },
        quickBlock = if (rng.nextBoolean()) QuickBlock(start + 90 * MINUTE_MS, setOf(maps)) else null,
        emergency = if (rng.nextBoolean()) EmergencySession(start + 30 * MINUTE_MS, start + 30 * MINUTE_MS + 30_000L, start + 6 * HOUR_MS) else null,
        unblocked = mapOf(UnblockTarget.app(ig) to Pause(start + 5 * HOUR_MS, start + 6 * HOUR_MS)),
      )
      val places = state.profiles.associate { it.id to PlaceStatus.INSIDE }

      // Walk 24 hours in 1-minute steps; whenever BlockingNow changes between t-1min and t,
      // TimeEdges.next(state, t-1min, ROME) MUST be <= t!
      var prevT = start
      var prevBlocking = BlockingNow.of(state, Conditions(prevT, ROME, places = places))
      val end = start + 24 * HOUR_MS
      var t = start + MINUTE_MS
      while (t <= end) {
        val curBlocking = BlockingNow.of(state, Conditions(t, ROME, places = places))
        if (curBlocking != prevBlocking) {
          val edge = TimeEdges.next(state, prevT, ROME)
          assertNotNull("seed=$seed: BlockingNow changed at $t but TimeEdges.next($prevT) was null", edge)
          assertTrue(
            "seed=$seed: TimeEdges.next($prevT)=$edge skipped transition before or at $t",
            edge!! <= t,
          )
        }
        prevT = t
        prevBlocking = curBlocking
        t += MINUTE_MS
      }
    }
  }

  private fun randomProfile(rng: Random, id: String, name: String, enabled: Boolean = rng.nextBoolean()): Profile {
    val windows = List(rng.nextInt(1, 3)) { randomWindow(rng) }.distinct()
    val places = allPlaces.filter { rng.nextInt(3) == 0 }
    val appRules = allApps.filter { rng.nextInt(3) == 0 }.associateWith { randomAppRule(rng) }
    val catRules = listOf("social", "video", "forums").filter { rng.nextBoolean() }.associateWith { cat ->
      val catApps = allApps.filter { Categories.of(it) == cat }
      CategoryRule(
        rule = randomAppRule(rng),
        except = catApps.filter { rng.nextInt(4) == 0 }.toSet(),
      )
    }
    val dndOn = rng.nextBoolean()
    val dnd = if (dndOn) DndKey.entries.filter { rng.nextBoolean() }.associateWith { 1 } else emptyMap()
    return Profile(
      id = id,
      name = name,
      enabled = enabled,
      otherApps = if (rng.nextInt(4) == 0) AppAccess.BLOCKED else AppAccess.ALLOWED,
      appRules = appRules,
      categoryRules = catRules,
      screenTimeMinutes = if (rng.nextInt(3) == 0) listOf(30, 60, 120).random(rng) else null,
      siteMode = if (rng.nextInt(4) == 0) BlockMode.ALL_EXCEPT else BlockMode.ONLY_THESE,
      sites = allSites.filter { rng.nextInt(3) == 0 }.toSet(),
      alwaysOn = rng.nextInt(3) == 0,
      days = (1..7).filter { rng.nextBoolean() }.toSet().ifEmpty { setOf(1, 2, 3, 4, 5) },
      windows = windows,
      places = places,
      placeMode = PlaceMode.entries.random(rng),
      options = ProfileOptions(
        blockNewApps = rng.nextBoolean(),
        hideNotifications = rng.nextBoolean(),
        doNotDisturb = dndOn,
        pausePlayback = rng.nextBoolean(),
        dndSettings = dnd,
      ),
      sections = SectionCatalog.all.filter { rng.nextBoolean() }.associate { it.id to randomSectionRule(rng, it) },
    )
  }

  private fun randomSectionRule(rng: Random, s: AppSection) =
    SectionRule(s.exceptions.filter { rng.nextBoolean() }.map { it.id }.toSet())

  private fun mutateProfile(rng: Random, p: Profile): Profile {
    var out = p
    repeat(rng.nextInt(1, 4)) {
      out = when (rng.nextInt(12)) {
        0 -> out.copy(otherApps = if (out.otherApps == AppAccess.ALLOWED) AppAccess.BLOCKED else AppAccess.ALLOWED)
        1 -> {
          val app = allApps.random(rng)
          val r = if (rng.nextInt(3) == 0) null else randomAppRule(rng)
          out.copy(appRules = if (r == null) out.appRules - app else out.appRules + (app to r))
        }
        2 -> {
          val cat = listOf("social", "video", "forums").random(rng)
          val catApps = allApps.filter { Categories.of(it) == cat }
          val cr = if (rng.nextInt(3) == 0) null else CategoryRule(
            rule = randomAppRule(rng),
            except = catApps.filter { rng.nextInt(3) == 0 }.toSet(),
          )
          out.copy(categoryRules = if (cr == null) out.categoryRules - cat else out.categoryRules + (cat to cr))
        }
        3 -> out.copy(screenTimeMinutes = listOf(null, 15, 45, 90, 180).random(rng))
        4 -> out.copy(
          siteMode = if (rng.nextInt(3) == 0) (if (out.siteMode == BlockMode.ONLY_THESE) BlockMode.ALL_EXCEPT else BlockMode.ONLY_THESE) else out.siteMode,
          sites = allSites.filter { rng.nextBoolean() }.toSet(),
        )
        5 -> out.copy(alwaysOn = !out.alwaysOn)
        6 -> {
          val day = rng.nextInt(1, 8)
          out.copy(days = if (day in out.days) out.days - day else out.days + day)
        }
        7 -> {
          val ws = when (rng.nextInt(3)) {
            0 -> (out.windows + randomWindow(rng)).distinct()
            1 -> if (out.windows.size > 1) out.windows - out.windows.random(rng) else listOf(randomWindow(rng))
            else -> out.windows.mapIndexed { i, w -> if (i == 0) randomWindow(rng) else w }.distinct()
          }
          out.copy(windows = ws.ifEmpty { listOf(randomWindow(rng)) })
        }
        8 -> {
          val newMode = if (rng.nextInt(3) == 0) {
            if (out.placeMode == PlaceMode.BLOCK_HERE) PlaceMode.BLOCK_EVERYWHERE_BUT_HERE else PlaceMode.BLOCK_HERE
          } else out.placeMode
          val newPlaces = allPlaces.filter { rng.nextBoolean() }
          out.copy(placeMode = newMode, places = newPlaces)
        }
        9 -> {
          val opt = ProfileOption.entries.random(rng)
          out.copy(options = out.options.with(opt, !out.options.get(opt)))
        }
        10 -> {
          val s = SectionCatalog.all.random(rng)
          out.copy(sections = if (rng.nextBoolean()) out.sections - s.id else out.sections + (s.id to randomSectionRule(rng, s)))
        }
        else -> {
          if (out.options.doNotDisturb) {
            val k = DndKey.entries.random(rng)
            out.copy(options = out.options.withDnd(k, 1 - out.options.dnd(k)))
          } else {
            out.copy(name = "Edited ${rng.nextInt(100)}")
          }
        }
      }
    }
    return out
  }

  private fun randomAppRule(rng: Random): AppRule = when (rng.nextInt(4)) {
    0 -> AppRule.BLOCKED
    1 -> AppRule.ALLOWED
    else -> {
      val minutes = if (rng.nextBoolean()) listOf(10, 20, 30, 60).random(rng) else null
      val opens = if (rng.nextBoolean()) listOf(2, 5, 10).random(rng) else null
      val pause = if (rng.nextBoolean()) listOf(5, 10, 20, 60).random(rng) else null
      val brk = if (rng.nextBoolean()) listOf(15, 60, Openings.UNTIL_TOMORROW).random(rng) else null
      val stays = listOf(listOf(3, 5, 10), listOf(5, 10, 15), listOf(5, 15, 30), listOf(10, 20, 45)).random(rng)
      val r = AppRule(AppRule.Access.LIMITED, minutes, opens, pause, brk, stays)
      if (r.isEmpty) AppRule.limited(30, null) else r
    }
  }

  private fun randomWindow(rng: Random): TimeWindow = listOf(
    TimeWindow(9 * 60, 18 * 60),
    TimeWindow(9 * 60, 12 * 60),
    TimeWindow(13 * 60, 18 * 60),
    TimeWindow(10 * 60, 15 * 60),
    TimeWindow(22 * 60, 7 * 60),
    TimeWindow(0, 0),
  ).random(rng)

  private fun randomPause(rng: Random, now: Long): Pause {
    val startOffset = listOf(0L, 10 * MINUTE_MS, 60 * MINUTE_MS).random(rng)
    val duration = listOf(30 * MINUTE_MS, 2 * HOUR_MS, 24 * HOUR_MS).random(rng)
    return Pause(now + startOffset, now + startOffset + duration)
  }

  private fun randomUsage(rng: Random, state: AppState, now: Long): UsageLedger {
    val day = Schedule.dayKey(Instant.ofEpochMilli(now).atZone(ROME), state.settings.dayStartMinute).toString()
    val byProfile = state.profiles.associate { p ->
      p.id to ProfileUsage(
        day = day,
        msByApp = allApps.associateWith { rng.nextInt(0, 45) * MINUTE_MS },
        opensByApp = allApps.associateWith { rng.nextInt(0, 6) },
        msByCategory = mapOf("social" to rng.nextInt(0, 50) * MINUTE_MS, "video" to rng.nextInt(0, 40) * MINUTE_MS),
        totalMs = rng.nextInt(0, 100) * MINUTE_MS,
      )
    }
    return UsageLedger(byProfile = byProfile)
  }
}
