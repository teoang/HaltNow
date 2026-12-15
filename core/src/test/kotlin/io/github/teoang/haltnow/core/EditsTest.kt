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

  @Test fun `diff applied in setup mode reproduces the edited profile`() {
    val old = work()
    val new = old.copy(
      name = "Deep work",
      apps = old.apps - "com.instagram.android" + "com.reddit.frontpage",
      sites = setOf("reddit.com"),
      limits = listOf(Limit("l1", LimitKind.OPENS_PER_APP, "com.whatsapp", 5)),
      days = setOf(1, 2, 3),
      startMinute = 8 * 60,
      options = ProfileOptions(doNotDisturb = true),
    )
    val s = strict(old).copy(settings = Settings(strictMode = false))
    val (out, queued) = TimeDelay.submitAll(s, ProfileDiff.changes(old, new), now, newId())
    assertTrue(queued.isEmpty())
    assertEquals(new, out.profile("work"))
  }

  @Test fun `in strict mode only the loosening parts of a save wait`() {
    val old = work()
    val new = old.copy(apps = old.apps - "com.instagram.android" + "com.reddit.frontpage")
    val (out, queued) = TimeDelay.submitAll(strict(old), ProfileDiff.changes(old, new), now, newId())
    assertEquals(listOf("p/work/app/com.instagram.android"), queued.map { it.change.field })
    assertTrue("com.reddit.frontpage" in out.profile("work")!!.apps)
    assertTrue("com.instagram.android" in out.profile("work")!!.apps)
  }

  @Test fun `new profile from the wizard starts off`() {
    val changes = ProfileDiff.changes(null, work(enabled = false))
    val (out, _) = TimeDelay.submitAll(strict(), changes, now, newId())
    assertFalse(out.profile("work")!!.enabled)
  }

  @Test fun `backup round trip and restore of an identical backup in setup mode does nothing`() {
    val s = strict(work(), night()).let { it.copy(settings = it.settings.copy(strictMode = false)) }
    val b = StateCodec.decodeBackup(StateCodec.encodeBackup(Backup.of(s)))
    assertTrue(Backup.restoreChanges(s, b).isEmpty())
    assertTrue(RestoreBackup(b).isNoOp(s))
  }

  @Test fun `backup is 1-to-1 including Vacation Mode and all settings, forcing only Strict Mode off`() {
    val vac = Vacation(startsAt = 1_800_000_000_000L, endsAt = 1_800_500_000_000L)
    val full = AppState(
      profiles = listOf(work(), night()),
      settings = Settings(
        delaySeconds = 900,
        strictMode = true,
        onboardingDone = true,
        preventBypasses = true,
        theme = ThemeMode.DARK,
        advancedMode = true,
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

    // Restore onto a fresh setup-mode state (onboardingDone preserved, Strict Mode forced off).
    val target = AppState(settings = Settings(onboardingDone = true, strictMode = false))
    val (restored, queued) = TimeDelay.submit(target, RestoreBackup(decoded), now, newId())
    assertTrue(queued == null)
    assertEquals(full.profiles, restored.profiles)
    assertEquals(full.settings.copy(strictMode = false), restored.settings)
    assertFalse(restored.settings.strictMode)
    assertTrue(restored.settings.preventBypasses)
    assertEquals(vac, restored.settings.vacation)
  }

  @Test fun `restoring a backup while in Strict Mode turns Strict Mode off and keeps Prevent bypasses`() {
    val current = strict(work()).let { it.copy(settings = it.settings.copy(preventBypasses = true)) }
    val b = Backup.of(current)
    val (queuedState, queued) = TimeDelay.submit(current, RestoreBackup(b), now, newId())
    assertTrue(queued != null)
    assertTrue(queuedState.settings.strictMode)

    val applied = TimeDelay.applyDue(queuedState, now + hour)
    assertFalse(applied.settings.strictMode)
    assertTrue(applied.settings.preventBypasses)
  }

  @Test fun `legacy v1 backup without preventBypasses or vacation decodes and keeps preventBypasses`() {
    val v1 = """{"version":1,"profiles":[],"delaySeconds":120,"dayStartMinute":240,"lessPreciseLocation":false,"theme":"DARK"}"""
    val b = StateCodec.decodeBackup(v1)
    val current = AppState(settings = Settings(strictMode = false, preventBypasses = true, onboardingDone = true))
    val applied = RestoreBackup(b).apply(current)
    assertFalse(applied.settings.strictMode)
    assertTrue(applied.settings.preventBypasses)
    assertEquals(120L, applied.settings.delaySeconds)
    assertEquals(ThemeMode.DARK, applied.settings.theme)
  }

  @Test fun `restoring a looser backup waits for D`() {
    val s = strict(work(), night())
    val b = Backup.of(strict(work()))
    val (out, queued) = TimeDelay.submitAll(s, Backup.restoreChanges(s, b), now, newId())
    assertEquals(listOf("p/night/delete", "settings/strict"), queued.map { it.change.field })
    assertTrue(out.profile("night") != null)
  }

  @Test fun `restoring a backup with a new profile adds it`() {
    val s = strict(work()).let { it.copy(settings = it.settings.copy(strictMode = false)) }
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
    val s = autoSave(strict(work())) { it.copy(apps = it.apps - "com.instagram.android") }
    assertEquals(listOf("p/work/app/com.instagram.android"), s.pending.map { it.change.field })
    assertTrue("com.instagram.android" in s.profile("work")!!.apps)
    assertFalse("com.instagram.android" in TimeDelay.projectedProfile(s, "work")!!.apps)
  }

  @Test fun `an auto-saved tightening edit applies at once`() {
    val s = autoSave(strict(work())) { it.copy(apps = it.apps + "com.reddit.frontpage") }
    assertTrue(s.pending.isEmpty())
    assertTrue("com.reddit.frontpage" in s.profile("work")!!.apps)
  }

  @Test fun `undoing a waiting edit in the editor cancels it`() {
    var s = autoSave(strict(work())) { it.copy(apps = it.apps - "com.instagram.android") }
    s = autoSave(s, now + 1) { it.copy(apps = it.apps + "com.instagram.android") }
    assertTrue(s.pending.isEmpty())
    assertEquals(work(), s.profile("work"))
  }

  @Test fun `a second edit keeps the first one waiting`() {
    var s = autoSave(strict(work())) { it.copy(apps = it.apps - "com.instagram.android") }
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

  @Test fun `in setup mode a restore applies right away`() {
    val s = strict(work()).let { it.copy(settings = it.settings.copy(strictMode = false)) }
    val b = Backup.of(strict(night()))
    val (out, queued) = TimeDelay.submit(s, RestoreBackup(b), now, newId())
    assertTrue(queued == null)
    assertEquals(listOf(night()), out.profiles)
  }

  @Test fun `in setup mode a restore that turns off Prevent bypasses waits for the delay`() {
    val s = strict(work()).let {
      it.copy(settings = it.settings.copy(strictMode = false, preventBypasses = true))
    }
    val turnsOff = Backup.of(strict(night())).copy(preventBypasses = false)
    val (out, queued) = TimeDelay.submit(s, RestoreBackup(turnsOff), now, newId())
    assertTrue(queued != null)
    assertEquals(now + hour, queued!!.appliesAt)
    assertTrue(out.settings.preventBypasses)
    assertEquals(listOf(work()), out.profiles)

    // Keeping Prevent bypasses on (or a v1 backup that leaves it unchanged) still applies right away.
    val keepsOn = turnsOff.copy(preventBypasses = true)
    val (keptOut, keptQueued) = TimeDelay.submit(s, RestoreBackup(keepsOn), now, newId())
    assertTrue(keptQueued == null)
    assertTrue(keptOut.settings.preventBypasses)
    assertEquals(listOf(night()), keptOut.profiles)

    val v1 = turnsOff.copy(version = 1)
    val (v1Out, v1Queued) = TimeDelay.submit(s, RestoreBackup(v1), now, newId())
    assertTrue(v1Queued == null)
    assertTrue(v1Out.settings.preventBypasses)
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
    s = TimeDelay.submit(s, SetApp("work", "com.instagram.android", false), now + 120_000, newId()).state
    assertEquals(3, s.pending.size)

    val afterFirst = TimeDelay.applyDue(s, now + hour + 1)
    assertEquals(false, afterFirst.profile("night")!!.enabled)
    assertEquals(2, afterFirst.pending.size)

    val out = TimeDelay.applyDue(s, now + 2 * hour)
    assertEquals(listOf(work(), night()), out.profiles)
    assertEquals(7200L, out.settings.delaySeconds)
    assertTrue(out.pending.isEmpty())
  }

  @Test fun `changes made while the restore waits are overwritten`() {
    var s = strict(work())
    val b = Backup.of(strict(work()))
    s = TimeDelay.submit(s, RestoreBackup(b), now, newId()).state
    // Immediate, tightening: blocks one more app right away.
    s = TimeDelay.submit(s, SetApp("work", "com.reddit.frontpage", true), now + 1, newId()).state
    assertTrue("com.reddit.frontpage" in s.profile("work")!!.apps)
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
}
