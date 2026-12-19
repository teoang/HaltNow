package io.github.teoang.haltnow.core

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

  @Test fun `backup round trip and restore of an identical backup with zero delay does nothing`() {
    val s = strict(work(), night(), delaySeconds = 0)
    val b = StateCodec.decodeBackup(StateCodec.encodeBackup(Backup.of(s)))
    assertTrue(Backup.restoreChanges(s, b).isEmpty())
    assertTrue(RestoreBackup(b).isNoOp(s))
  }

  @Test fun `backup is 1-to-1 including Vacation Mode and all settings, forcing only Time Delay to zero`() {
    val vac = Vacation(startsAt = 1_800_000_000_000L, endsAt = 1_800_500_000_000L)
    val full = AppState(
      profiles = listOf(work(), night()),
      settings = Settings(
        delaySeconds = 900,
        onboardingDone = true,
        preventBypasses = true,
        theme = ThemeMode.DARK,
        dayStartMinute = 5 * 60,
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
    assertEquals(vac, decoded.vacation)
    assertTrue(decoded.preventBypasses)

    // Restore onto a zero-delay state (onboardingDone preserved, Time Delay forced to 0).
    val target = AppState(settings = Settings(delaySeconds = 0, onboardingDone = true))
    val (restored, queued) = TimeDelay.submit(target, RestoreBackup(decoded), now, newId())
    assertTrue(queued == null)
    assertEquals(full.profiles, restored.profiles)
    assertEquals(full.settings.copy(delaySeconds = 0L), restored.settings)
    assertEquals(0L, restored.settings.delaySeconds)
    assertTrue(restored.settings.preventBypasses)
    assertEquals(vac, restored.settings.vacation)
  }

  @Test fun `restoring a backup while Time Delay is set resets Time Delay to zero and keeps Prevent bypasses`() {
    val current = strict(work()).let { it.copy(settings = it.settings.copy(preventBypasses = true)) }
    val b = Backup.of(current)
    val (queuedState, queued) = TimeDelay.submit(current, RestoreBackup(b), now, newId())
    assertTrue(queued != null)
    assertEquals(3600L, queuedState.settings.delaySeconds)

    val applied = TimeDelay.applyDue(queuedState, now + hour)
    assertEquals(0L, applied.settings.delaySeconds)
    assertTrue(applied.settings.preventBypasses)
  }

  @Test fun `restoring a looser backup waits for D`() {
    val s = strict(work(), night())
    val b = Backup.of(strict(work()))
    val (out, queued) = TimeDelay.submitAll(s, Backup.restoreChanges(s, b), now, newId())
    assertEquals(listOf("p/night/delete", "settings/delay"), queued.map { it.change.field })
    assertTrue(out.profile("night") != null)
  }

  @Test fun `restoring a backup with a new profile adds it`() {
    val s = strict(work(), delaySeconds = 0)
    val b = Backup.of(strict(work(), night()))
    val (out, queued) = TimeDelay.submitAll(s, Backup.restoreChanges(s, b), now, newId())
    assertTrue(queued.isEmpty())
    assertEquals(night(), out.profile("night"))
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
    val turnsOff = Backup.of(strict(night())).copy(preventBypasses = false)
    val (out, queued) = TimeDelay.submit(s, RestoreBackup(turnsOff), now, newId())
    assertTrue(queued == null)
    assertFalse(out.settings.preventBypasses)
    assertEquals(listOf(night()), out.profiles)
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
    assertEquals(listOf(work(), night()), out.profiles)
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
    assertEquals(listOf(work()), out.profiles)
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

  // ---- Profiles saved before app rules ----

  private val insta = "com.instagram.android"
  private val reddit = "com.reddit.frontpage"
  private val maps = "com.google.android.apps.maps"

  /** A profile as older versions saved it: a list of apps, separate limits, caught new apps. */
  private fun legacy(mode: BlockMode) = Profile(
    id = "work",
    name = "Work",
    enabled = true,
    alwaysOn = true,
    legacyAppMode = mode,
    legacyApps = setOf(insta, maps),
    legacyLimits = listOf(
      Limit("a", LimitKind.MINUTES_PER_APP, reddit, 30),
      Limit("b", LimitKind.OPENS_PER_APP, reddit, 5),
      Limit("c", LimitKind.MINUTES_PER_APP, maps, 20),
      Limit("d", LimitKind.MINUTES_ALL_APPS, null, 120),
    ),
    legacyNewApps = setOf("com.new.game"),
  )

  private fun decoded(vararg profiles: Profile, pending: List<PendingChange> = emptyList()) =
    StateCodec.decode(StateCodec.encode(strict(*profiles).copy(pending = pending)))

  @Test fun `an old block list becomes rules that block the same apps`() {
    val p = decoded(legacy(BlockMode.ONLY_THESE)).profile("work")!!
    assertEquals(AppAccess.ALLOWED, p.otherApps)
    assertEquals(
      mapOf(
        insta to AppRule.BLOCKED,
        // Its limit never applied: the app was blocked anyway.
        maps to AppRule.BLOCKED,
        reddit to AppRule.limited(30, 5),
        "com.new.game" to AppRule.BLOCKED,
      ),
      p.appRules,
    )
    assertEquals(120, p.screenTimeMinutes)
    assertFalse(LegacyRules.hasLegacy(p))
  }

  @Test fun `an old allow list becomes Allowed and Limited apps, with other apps blocked`() {
    val p = decoded(legacy(BlockMode.ALL_EXCEPT)).profile("work")!!
    assertEquals(AppAccess.BLOCKED, p.otherApps)
    assertEquals(
      mapOf(insta to AppRule.ALLOWED, maps to AppRule.limited(20, null), "com.new.game" to AppRule.BLOCKED),
      p.appRules,
    )
    val s = strict(p)
    val c = cond("2026-12-09T10:00")
    assertEquals(null, BlockEngine.decideApp(s, insta, c, emptySet()))
    assertEquals(BlockReason.Kind.NOT_IN_ALLOWED_APPS, BlockEngine.decideApp(s, reddit, c, emptySet())!!.kind)
  }

  @Test fun `a waiting old change becomes the change it now means, still waiting`() {
    val unblock = PendingChange("x", SetApp("work", insta, false), now, now + hour)
    val out = decoded(legacy(BlockMode.ONLY_THESE), pending = listOf(unblock))
    assertEquals(listOf(SetAppRule("work", insta, null)), out.pending.map { it.change })
    assertEquals(now + hour, out.pending.single().appliesAt)
    assertEquals(AppRule.BLOCKED, out.profile("work")!!.appRules[insta])
    assertEquals(null, TimeDelay.applyDue(out, now + hour).profile("work")!!.appRules[insta])
  }

  @Test fun `an old backup restores as rules`() {
    val text = StateCodec.encodeBackup(Backup.of(strict(legacy(BlockMode.ONLY_THESE))))
    val p = StateCodec.decodeBackup(text).profiles.single()
    assertEquals(AppRule.limited(30, 5), p.appRules[reddit])
    assertFalse(LegacyRules.hasLegacy(p))
  }

  @Test fun `an old start and end become the only time window, and a waiting old start still waits`() {
    val old = work().copy(legacyStartMinute = 23 * 60, legacyEndMinute = 7 * 60)
    val later = PendingChange("x", SetStart("work", 0), now, now + hour)
    val out = decoded(old, pending = listOf(later))
    assertEquals(listOf(TimeWindow(23 * 60, 7 * 60)), out.profile("work")!!.windows)
    assertFalse(LegacyRules.hasLegacy(out.profile("work")!!))
    assertEquals(listOf(SetWindows("work", listOf(TimeWindow(0, 7 * 60)))), out.pending.map { it.change })
    assertEquals(now + hour, out.pending.single().appliesAt)
  }

  @Test fun `states and backups that still have Advanced mode decode`() {
    val state = StateCodec.decode("""{"settings":{"delaySeconds":120,"advancedMode":true}}""")
    assertEquals(120L, state.settings.delaySeconds)
    val backup = StateCodec.decodeBackup("""{"profiles":[],"delaySeconds":300,"advancedMode":true}""")
    assertEquals(300L, backup.delaySeconds)
  }
}
