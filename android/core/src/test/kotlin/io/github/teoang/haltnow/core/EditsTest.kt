package io.github.teoang.haltnow.core

import io.github.teoang.haltnow.core.sections.SectionCatalog
import io.github.teoang.haltnow.core.sections.blocking
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Editor diffs and backup restore. */
class EditsTest {

  private val now = at("2026-12-09T10:00")

  @Test fun `diff of an unchanged profile is empty`() {
    assertTrue(ProfileDiff.changes(work(), work()).isEmpty())
  }

  @Test fun `diff applied when delay is zero reproduces the edited profile`() {
    val old = work()
    val new = old.copy(
      name = "Deep work",
      appRules = old.appRules - "com.instagram.android" + ("com.reddit.frontpage" to AppRule.BLOCKED) + ("com.whatsapp" to AppRule.limited(null, 5)),
      sites = setOf("reddit.com"),
      days = setOf(1, 2, 3),
      windows = listOf(TimeWindow(8 * 60, 18 * 60), TimeWindow(19 * 60, 20 * 60)),
      emoji = "📚",
      options = ProfileOptions(doNotDisturb = true),
    )
    val s = strict(old, delaySeconds = 0)
    val (out, queued) = TimeDelay.submitAll(s, ProfileDiff.changes(old, new), now, newId())
    assertTrue(queued.isEmpty())
    assertEquals(new, out.profile("work"))
  }

  @Test fun `in strict mode only the loosening parts of a save wait`() {
    val old = work()
    val new = old.copy(appRules = old.appRules - "com.instagram.android" + ("com.reddit.frontpage" to AppRule.BLOCKED))
    val (out, queued) = TimeDelay.submitAll(strict(old), ProfileDiff.changes(old, new), now, newId())
    assertEquals(listOf("p/work/app/com.instagram.android"), queued.map { it.change.field })
    assertTrue("com.reddit.frontpage" in out.profile("work")!!.appRules)
    assertTrue("com.instagram.android" in out.profile("work")!!.appRules)
  }

  @Test fun `new profile from the wizard starts off`() {
    val changes = ProfileDiff.changes(null, work(enabled = false))
    val (out, _) = TimeDelay.submitAll(strict(), changes, now, newId())
    assertFalse(out.profile("work")!!.enabled)
  }

  @Test fun `backup round trip and restore of an identical backup with zero delay and disabled profiles does nothing`() {
    val s = strict(work(enabled = false), night(enabled = false), delaySeconds = 0)
    val b = StateCodec.decodeBackup(StateCodec.encodeBackup(Backup.of(s)))
    assertTrue(RestoreBackup(b).isNoOp(s))
  }

  @Test fun `in a backup file the settings are next to the profiles, as older versions wrote them`() {
    val s = strict(work()).let { it.copy(settings = it.settings.copy(theme = ThemeMode.DARK)) }
    val file = StateCodec.json.parseToJsonElement(StateCodec.encodeBackup(Backup.of(s))).jsonObject
    assertEquals("DARK", file.getValue("theme").jsonPrimitive.content)
    assertFalse("settings" in file)
    val queued = """{"pending":[{"id":"1","change":{"type":"restore_backup","backup":{"version":2,"profiles":[],"theme":"DARK"}},"createdAt":0,"appliesAt":1}]}"""
    assertEquals(ThemeMode.DARK, (StateCodec.decode(queued).pending.single().change as RestoreBackup).backup.settings.theme)
  }

  @Test fun `a restore doesn't bring back the onboarding or an update of the old phone`() {
    val s = strict(work(), delaySeconds = 0).let { it.copy(settings = it.settings.copy(onboardingDone = true)) }
    val old = Backup(profiles = emptyList(), settings = Settings(onboardingDone = false, updateApproved = true))
    val out = RestoreBackup(old).apply(s)
    assertTrue(out.settings.onboardingDone)
    assertFalse(out.settings.updateApproved)
  }

  @Test fun `backup restore keeps rules and settings 1-to-1 while disabling profiles, forcing Time Delay to 0 and Strict mode off`() {
    val vac = Pause(startsAt = 1_800_000_000_000L, endsAt = 1_800_500_000_000L)
    val full = AppState(
      profiles = listOf(work(), night()),
      settings = Settings(
        delaySeconds = 900,
        onboardingDone = true,
        preventBypasses = true,
        theme = ThemeMode.DARK,
        mascot = Mascot.PIP,
        dayStartMinute = 5 * 60,
        persistentPill = setOf(TimePill.CHOSEN_STAYS, TimePill.DAILY_LIMITS),
        lessPreciseLocation = true,
        vacation = vac,
        analytics = true,
        updatesWaitForDelay = true,
        skipDumbphoneCountdown = true,
        emergencyModeEnabled = true,
        emergencyDurationSeconds = 45,
        emergencyCooldownHours = 12,
      ),
    )
    val encoded = StateCodec.encodeBackup(Backup.of(full))
    val decoded = StateCodec.decodeBackup(encoded)
    assertEquals(vac, decoded.settings.vacation)
    assertTrue(decoded.settings.preventBypasses)

    // Restore onto a zero-delay state: all profiles start off, Time Delay 0, Strict mode off.
    val target = AppState(settings = Settings(delaySeconds = 0, onboardingDone = true))
    val (restored, queued) = TimeDelay.submit(target, RestoreBackup(decoded), now, newId())
    assertTrue(queued == null)
    assertEquals(full.profiles.map { it.copy(enabled = false, pause = null) }, restored.profiles)
    assertEquals(full.settings.copy(delaySeconds = 0L, preventBypasses = false), restored.settings)
    assertEquals(0L, restored.settings.delaySeconds)
    assertFalse(restored.settings.preventBypasses)
    assertEquals(vac, restored.settings.vacation)
  }

  @Test fun `restoring a backup while Time Delay is set resets Time Delay to 0, disables profiles and turns Strict mode off`() {
    val current = strict(work()).let { it.copy(settings = it.settings.copy(preventBypasses = true)) }
    val b = Backup.of(current)
    val (queuedState, queued) = TimeDelay.submit(current, RestoreBackup(b), now, newId())
    assertTrue(queued != null)
    assertEquals(3600L, queuedState.settings.delaySeconds)

    val applied = TimeDelay.applyDue(queuedState, now + hour)
    assertEquals(0L, applied.settings.delaySeconds)
    assertFalse(applied.settings.preventBypasses)
    assertFalse(applied.profile("work")!!.enabled)
  }

  @Test fun `restoring a backup with a new profile adds it disabled`() {
    val s = strict(work(enabled = false), delaySeconds = 0)
    val b = Backup.of(strict(work(), night()))
    val (out, queued) = TimeDelay.submit(s, RestoreBackup(b), now, newId())
    assertTrue(queued == null)
    assertEquals(night(enabled = false), out.profile("night"))
  }

  // ---- Auto-saved profile edits (#20) ----

  private fun autoSave(s: AppState, at: Long = now, edit: (Profile) -> Profile): AppState {
    val shown = TimeDelay.projectedProfile(s, "work")!!
    return TimeDelay.submitAll(s, ProfileDiff.changes(shown, edit(shown)), at, newId()).first
  }

  @Test fun `an auto-saved loosening edit waits at once and the editor shows it`() {
    val s = autoSave(strict(work())) { it.copy(appRules = it.appRules - "com.instagram.android") }
    assertEquals(listOf("p/work/app/com.instagram.android"), s.pending.map { it.change.field })
    assertTrue("com.instagram.android" in s.profile("work")!!.appRules)
    assertFalse("com.instagram.android" in TimeDelay.projectedProfile(s, "work")!!.appRules)
  }

  @Test fun `an auto-saved tightening edit applies at once`() {
    val s = autoSave(strict(work())) { it.copy(appRules = it.appRules + ("com.reddit.frontpage" to AppRule.BLOCKED)) }
    assertTrue(s.pending.isEmpty())
    assertTrue("com.reddit.frontpage" in s.profile("work")!!.appRules)
  }

  @Test fun `undoing a waiting edit in the editor cancels it`() {
    var s = autoSave(strict(work())) { it.copy(appRules = it.appRules - "com.instagram.android") }
    s = autoSave(s, now + 1) { it.copy(appRules = it.appRules + ("com.instagram.android" to AppRule.BLOCKED)) }
    assertTrue(s.pending.isEmpty())
    assertEquals(work(), s.profile("work"))
  }

  @Test fun `a second edit keeps the first one waiting`() {
    var s = autoSave(strict(work())) { it.copy(appRules = it.appRules - "com.instagram.android") }
    s = autoSave(s, now + 1) { it.copy(days = it.days - 5) }
    assertEquals(
      setOf("p/work/app/com.instagram.android", "p/work/day/5"),
      s.pending.map { it.change.field }.toSet(),
    )
  }

  @Test fun `projectedProfile keeps current state for pending option and DND switches`() {
    val withDnd = work().copy(
      options = ProfileOptions(
        hideNotifications = true,
        doNotDisturb = true,
      ).withDnd(DndKey.DARK_THEME, 1).withDnd(DndKey.GRAYSCALE, 1),
    )
    var s = autoSave(strict(withDnd)) {
      it.copy(options = it.options.withDnd(DndKey.DARK_THEME, 0))
    }
    assertEquals(listOf("p/work/dnd/DARK_THEME"), s.pending.map { it.change.field })
    // Switch stays in its actual saved state while waiting for the Time Delay.
    assertEquals(1, TimeDelay.projectedProfile(s, "work")!!.options.dnd(DndKey.DARK_THEME))

    // Toggling another DND switch keeps the first pending change intact.
    s = autoSave(s, now + 1) {
      it.copy(options = it.options.withDnd(DndKey.GRAYSCALE, 0))
    }
    assertEquals(
      setOf("p/work/dnd/DARK_THEME", "p/work/dnd/GRAYSCALE"),
      s.pending.map { it.change.field }.toSet(),
    )
    assertEquals(1, TimeDelay.projectedProfile(s, "work")!!.options.dnd(DndKey.DARK_THEME))
    assertEquals(1, TimeDelay.projectedProfile(s, "work")!!.options.dnd(DndKey.GRAYSCALE))

    // Same for profile option switches (e.g. Hide notifications, Do Not Disturb).
    s = autoSave(s, now + 2) {
      it.copy(options = it.options.with(ProfileOption.HIDE_NOTIFICATIONS, false))
    }
    assertTrue(TimeDelay.projectedProfile(s, "work")!!.options.hideNotifications)
    assertTrue(s.pendingOn("p/work/option/HIDE_NOTIFICATIONS") != null)
  }

  // ---- Backup restore as one change (#1) ----

  private val hour = 3_600_000L

  @Test fun `in strict mode a restore queues exactly one entry, even when it only tightens`() {
    val s = strict(work())
    val b = Backup.of(strict(work(), night())) // only adds a profile: tightening
    val (state, queued) = TimeDelay.submit(s, RestoreBackup(b), now, newId())
    val out = state
    assertTrue(queued != null)
    assertEquals(listOf<Change>(RestoreBackup(b)), out.pending.map { it.change })
    assertEquals(s.profiles, out.profiles)
  }

  @Test fun `with zero delay a restore applies right away`() {
    val s = strict(work(), delaySeconds = 0).let {
      it.copy(settings = it.settings.copy(preventBypasses = true))
    }
    val turnsOff = Backup.of(strict(night()))
    val (out, queued) = TimeDelay.submit(s, RestoreBackup(turnsOff), now, newId())
    assertTrue(queued == null)
    assertFalse(out.settings.preventBypasses)
    assertEquals(listOf(night(enabled = false)), out.profiles)
    assertEquals(0L, out.settings.delaySeconds)
  }

  @Test fun `a restore waits for the delay in force, not the backup's`() {
    val s = strict(work(), delaySeconds = 3600)
    val b = Backup.of(strict(work(), delaySeconds = 60))
      .copy(profiles = listOf(night()))
    val (_, queued) = TimeDelay.submit(s, RestoreBackup(b), now, newId())
    assertEquals(now + hour, queued!!.appliesAt)
  }

  @Test fun `earlier changes apply first, then the backup wins and the queue is cleared`() {
    var s = strict(work(), night())
    // Queued before the restore: due first.
    s = TimeDelay.submit(s, SetEnabled("night", false), now, newId()).state
    val b = Backup.of(strict(work(), night(), delaySeconds = 7200))
    s = TimeDelay.submit(s, RestoreBackup(b), now + 60_000, newId()).state
    // Queued after the restore: would apply later, but the restore drops it.
    s = TimeDelay.submit(s, SetAppRule("work", "com.instagram.android", null), now + 120_000, newId()).state
    assertEquals(3, s.pending.size)

    val afterFirst = TimeDelay.applyDue(s, now + hour + 1)
    assertEquals(false, afterFirst.profile("night")!!.enabled)
    assertEquals(2, afterFirst.pending.size)

    val out = TimeDelay.applyDue(s, now + 2 * hour)
    assertEquals(listOf(work(enabled = false), night(enabled = false)), out.profiles)
    assertEquals(0L, out.settings.delaySeconds)
    assertTrue(out.pending.isEmpty())
  }

  @Test fun `changes made while the restore waits are overwritten`() {
    var s = strict(work())
    val b = Backup.of(strict(work()))
    s = TimeDelay.submit(s, RestoreBackup(b), now, newId()).state
    // Immediate, tightening: blocks one more app right away.
    s = TimeDelay.submit(s, SetAppRule("work", "com.reddit.frontpage", AppRule.BLOCKED), now + 1, newId()).state
    assertTrue("com.reddit.frontpage" in s.profile("work")!!.appRules)
    val out = TimeDelay.applyDue(s, now + hour)
    assertEquals(listOf(work(enabled = false)), out.profiles)
  }

  @Test fun `a second restore replaces the first one`() {
    var s = strict(work())
    s = TimeDelay.submit(s, RestoreBackup(Backup.of(strict(night()))), now, newId()).state
    val second = RestoreBackup(Backup.of(strict(work(), night())))
    s = TimeDelay.submit(s, second, now + 1, newId()).state
    assertEquals(listOf<Change>(second), s.pending.map { it.change })
  }

  @Test fun `a queued restore survives the state codec`() {
    val s = TimeDelay.submit(strict(work()), RestoreBackup(Backup.of(strict(work(), night()))), now, newId()).state
    assertEquals(s, StateCodec.decode(StateCodec.encode(s)))
  }

  @Test fun `analytics opt-in and opt-out are immediate even in strict mode`() {
    val on = TimeDelay.submit(strict(work()), SetAnalytics(true), now, newId())
    assertTrue(on.queued == null && on.state.settings.analytics)
    val off = TimeDelay.submit(on.state, SetAnalytics(false), now, newId())
    assertTrue(off.queued == null && !off.state.settings.analytics)
  }

  @Test fun `blank profile names are rejected on create and rename`() {
    val emptyCreate = TimeDelay.submit(AppState(), CreateProfile(Profile(id = "p", name = "   ")), now, newId()).state
    assertTrue(emptyCreate.profiles.isEmpty())

    val created = TimeDelay.submit(AppState(), CreateProfile(Profile(id = "p", name = "  Work  ")), now, newId()).state
    assertEquals("Work", created.profile("p")?.name)

    val renamedBlank = TimeDelay.submit(created, RenameProfile("p", " \t "), now, newId()).state
    assertEquals("Work", renamedBlank.profile("p")?.name)
  }

  @Test fun `states and backups that still have Advanced mode decode`() {
    val state = StateCodec.decode("""{"settings":{"delaySeconds":120,"advancedMode":true}}""")
    assertEquals(120L, state.settings.delaySeconds)
    val backup = StateCodec.decodeBackup("""{"profiles":[],"delaySeconds":300,"advancedMode":true}""")
    assertEquals(300L, backup.settings.delaySeconds)
  }

  @Test fun `duplicating a profile copies all rules, starts off and unpaused, and is immediate even with a time delay`() {
    val original = work().copy(
      enabled = true,
      emoji = "💼",
      screenTimeMinutes = 45,
      sites = setOf("reddit.com"),
      places = listOf(Place("Office", 45.0, 9.0, 150, id = "place-office")),
      placeMode = PlaceMode.BLOCK_EVERYWHERE_BUT_HERE,
      options = ProfileOptions(doNotDisturb = true, dndSettings = mapOf(DndKey.GRAYSCALE to 1)),
      sections = blocking(SectionCatalog.YOUTUBE_SHORTS),
      pause = Pause(now, now + hour),
    )
    val start = strict(original)
    val copy = original.duplicate(newId = "work-copy", newName = "  Work (copy)  ", newEmoji = "🏠")
    val changes = ProfileDiff.changes(null, copy, start.savedPlaces())
    val (after, queued) = TimeDelay.submitAll(start, changes, now, newId())

    assertTrue(queued.isEmpty())
    assertEquals(original, after.profile("work"))
    val savedCopy = after.profile("work-copy")!!
    assertEquals("Work (copy)", savedCopy.name)
    assertEquals("🏠", savedCopy.emoji)
    assertFalse(savedCopy.enabled)
    assertEquals(null, savedCopy.pause)
    assertEquals(original.appRules, savedCopy.appRules)
    assertEquals(original.screenTimeMinutes, savedCopy.screenTimeMinutes)
    assertEquals(original.sites, savedCopy.sites)
    assertEquals(original.days, savedCopy.days)
    assertEquals(original.windows, savedCopy.windows)
    assertEquals(original.places, savedCopy.places)
    assertEquals(original.placeMode, savedCopy.placeMode)
    assertEquals(original.options, savedCopy.options)
  }

  @Test fun `auto-restore keeps rules and settings 1-to-1 while disabling profiles, forcing Time Delay to 0 and Strict mode off`() {
    val vac = Pause(startsAt = now, endsAt = now + hour)
    val restored = AppState(
      profiles = listOf(work().copy(pause = vac), night()),
      settings = Settings(
        delaySeconds = 3600L,
        onboardingDone = true,
        preventBypasses = true,
        theme = ThemeMode.DARK,
        mascot = Mascot.PIP,
        dayStartMinute = 5 * 60,
        excludedFromScreenTime = setOf("com.yazio.android", "com.google.android.apps.maps"),
        persistentPill = setOf(TimePill.CHOSEN_STAYS, TimePill.DAILY_LIMITS),
        lessPreciseLocation = true,
        vacation = vac,
        analytics = true,
        updatesWaitForDelay = true,
        updateApproved = true,
        skipDumbphoneCountdown = true,
        emergencyModeEnabled = true,
        emergencyDurationSeconds = 45,
        emergencyCooldownHours = 6,
        clearFromRecents = true,
        usedPill = true,
      ),
      quickBlock = QuickBlock(endsAt = now + hour, allowed = setOf("com.android.dialer")),
      emergency = EmergencySession(startedAt = now, endsAt = now + 30_000L, cooldownEndsAt = now + hour),
      pending = listOf(PendingChange("p1", SetDelay(0), now, now + hour)),
    )

    val sanitized = Backup.sanitizeRestored(restored)
    assertEquals(listOf(work(enabled = false), night(enabled = false)), sanitized.profiles)
    assertEquals(0L, sanitized.settings.delaySeconds)
    assertFalse(sanitized.settings.preventBypasses)
    assertFalse(sanitized.settings.updateApproved)
    assertTrue(sanitized.settings.onboardingDone)
    assertEquals(ThemeMode.DARK, sanitized.settings.theme)
    assertEquals(Mascot.PIP, sanitized.settings.mascot)
    assertEquals(5 * 60, sanitized.settings.dayStartMinute)
    assertEquals(setOf("com.yazio.android", "com.google.android.apps.maps"), sanitized.settings.excludedFromScreenTime)
    assertEquals(setOf(TimePill.CHOSEN_STAYS, TimePill.DAILY_LIMITS), sanitized.settings.persistentPill)
    val roundTripped = RestoreBackup(Backup.of(restored)).apply(AppState())
    assertEquals(setOf("com.yazio.android", "com.google.android.apps.maps"), roundTripped.settings.excludedFromScreenTime)
    assertTrue(sanitized.settings.lessPreciseLocation)
    assertEquals(vac, sanitized.settings.vacation)
    assertTrue(sanitized.settings.analytics)
    assertTrue(sanitized.settings.updatesWaitForDelay)
    assertTrue(sanitized.settings.skipDumbphoneCountdown)
    assertTrue(sanitized.settings.emergencyModeEnabled)
    assertEquals(45, sanitized.settings.emergencyDurationSeconds)
    assertEquals(6, sanitized.settings.emergencyCooldownHours)
    assertTrue(sanitized.settings.clearFromRecents)
    assertTrue(roundTripped.settings.clearFromRecents)
    assertTrue(sanitized.settings.usedPill)
    assertTrue(roundTripped.settings.usedPill)
    assertEquals(null, sanitized.quickBlock)
    assertEquals(null, sanitized.emergency)
    assertTrue(sanitized.pending.isEmpty())
  }

  @Test fun `manual backup validation rejects out-of-range settings and invalid profiles`() {
    val valid = Backup.of(strict(work(), night()))
    assertTrue(Backup.isValid(valid))
    assertFalse(Backup.isValid(valid.copy(settings = valid.settings.copy(delaySeconds = -1L))))
    assertFalse(Backup.isValid(valid.copy(settings = valid.settings.copy(dayStartMinute = MINUTES_PER_DAY))))
    assertFalse(Backup.isValid(valid.copy(settings = valid.settings.copy(emergencyDurationSeconds = 0))))
    assertFalse(Backup.isValid(valid.copy(settings = valid.settings.copy(emergencyCooldownHours = 99))))
    assertFalse(Backup.isValid(valid.copy(profiles = listOf(work(), work()))))
    assertFalse(Backup.isValid(valid.copy(profiles = listOf(work().copy(id = " ")))))
    assertFalse(Backup.isValid(valid.copy(profiles = listOf(work().copy(days = setOf(0, 1))))))
    assertFalse(Backup.isValid(valid.copy(profiles = listOf(work().copy(windows = emptyList())))))
    assertFalse(Backup.isValid(valid.copy(profiles = listOf(work().copy(places = listOf(Place("Bad", 91.0, 0.0, 100)))))))
    assertFalse(Backup.isValid(valid.copy(profiles = listOf(work().copy(places = listOf(Place("Bad", 45.0, 9.0, 0)))))))
    val badStats = StatsLog(mapOf("2026-12-26" to DayStats(screenByHour = listOf(1L, 2L))))
    assertFalse(Backup.isValid(valid.copy(stats = badStats)))
    val goodStats = StatsLog(mapOf("2026-12-26" to DayStats(screenMs = 60_000L, unlocks = 5)))
    val withStats = Backup.of(strict(work()), goodStats)
    assertTrue(Backup.isValid(withStats))
    assertEquals(goodStats, StateCodec.decodeBackup(StateCodec.encodeBackup(withStats)).stats)
  }

  @Test fun `new-install defaults stay off when decoding older state or backups`() {
    assertEquals(setOf(TimePill.CHOSEN_STAYS), Settings.NEW_INSTALL.persistentPill)
    assertTrue(Settings.NEW_INSTALL.emergencyModeEnabled)
    // Files saved before a setting existed (or before the new-install default changed).
    val decodedState = StateCodec.decode("""{"settings":{"delaySeconds":60}}""")
    assertEquals(emptySet<TimePill>(), decodedState.settings.persistentPill)
    assertFalse(decodedState.settings.emergencyModeEnabled)
    val decodedBackup = StateCodec.decodeBackup("""{"profiles":[]}""")
    assertEquals(emptySet<TimePill>(), decodedBackup.settings.persistentPill)
    assertFalse(decodedBackup.settings.emergencyModeEnabled)
    assertFalse(decodedBackup.settings.clearFromRecents)
    assertFalse(Settings.NEW_INSTALL.clearFromRecents)
    assertFalse(decodedState.settings.usedPill)
    assertFalse(decodedBackup.settings.usedPill)
    assertFalse(Settings.NEW_INSTALL.usedPill)
  }

  @Test fun `clearFromRecents turns on immediately and turning off waits for Time Delay`() {
    val base = AppState(settings = Settings(delaySeconds = 300))
    val on = TimeDelay.submit(base, SetClearFromRecents(true), now) { "1" }
    assertTrue(on.state.settings.clearFromRecents)
    assertTrue(on.state.pending.isEmpty())

    val off = TimeDelay.submit(on.state, SetClearFromRecents(false), now + 1000L) { "2" }
    assertTrue(off.state.settings.clearFromRecents)
    assertEquals(1, off.state.pending.size)

    val applied = TimeDelay.applyDue(off.state, now + 301_000L)
    assertFalse(applied.settings.clearFromRecents)
    assertTrue(applied.pending.isEmpty())
  }

  @Test fun `older and unknown mascot names decode cleanly in state and backups`() {
    assertEquals(Mascot.HAL, StateCodec.decode("""{"settings":{"mascot":"BLOB"}}""").settings.mascot)
    assertEquals(Mascot.VOLT, StateCodec.decode("""{"settings":{"mascot":"FUZZY"}}""").settings.mascot)
    assertEquals(Mascot.NOVA, StateCodec.decode("""{"settings":{"mascot":"MOCHI"}}""").settings.mascot)
    assertEquals(Mascot.HAL, StateCodec.decode("""{"settings":{"mascot":"UNKNOWN"}}""").settings.mascot)
    assertEquals(Mascot.VOLT, StateCodec.decodeBackup("""{"profiles":[],"mascot":"FUZZY"}""").settings.mascot)
    assertEquals(Mascot.PIP, StateCodec.decode(StateCodec.encode(AppState(settings = Settings(mascot = Mascot.PIP)))).settings.mascot)
  }
}
