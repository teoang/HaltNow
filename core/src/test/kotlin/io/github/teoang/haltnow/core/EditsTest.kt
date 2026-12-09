package io.github.teoang.haltnow.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Editor diffs, Relock and backup restore. */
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

  @Test fun `relock undoes an applied loosening immediately`() {
    val before = strict(work())
    val change = SetApp("work", "com.instagram.android", false)
    val applied = change.apply(before)
    val relock = Relock.of(change, before)!!
    assertFalse(relock.loosens(applied, now))
    assertEquals(before.profile("work"), relock.apply(applied).profile("work"))
  }

  @Test fun `relock of a delay change restores the old delay`() {
    val before = strict(delaySeconds = 3600)
    val relock = Relock.of(SetDelay(60), before)
    assertEquals(SetDelay(3600), relock)
  }

  @Test fun `backup round trip and restore of an identical backup does nothing`() {
    val s = strict(work(), night())
    val b = StateCodec.decodeBackup(StateCodec.encodeBackup(Backup.of(s)))
    assertTrue(Backup.restoreChanges(s, b).isEmpty())
  }

  @Test fun `restoring a looser backup waits for D`() {
    val s = strict(work(), night())
    val b = Backup.of(strict(work()))
    val (out, queued) = TimeDelay.submitAll(s, Backup.restoreChanges(s, b), now, newId())
    assertEquals(listOf("p/night/delete"), queued.map { it.change.field })
    assertTrue(out.profile("night") != null)
  }

  @Test fun `restoring a backup with a new profile adds it`() {
    val s = strict(work())
    val b = Backup.of(strict(work(), night()))
    val (out, queued) = TimeDelay.submitAll(s, Backup.restoreChanges(s, b), now, newId())
    assertTrue(queued.isEmpty())
    assertEquals(night(), out.profile("night"))
  }

  @Test fun `analytics opt-in and opt-out are immediate even in strict mode`() {
    val on = TimeDelay.submit(strict(work()), SetAnalytics(true), now, newId())
    assertTrue(on.queued == null && on.state.settings.analytics)
    val off = TimeDelay.submit(on.state, SetAnalytics(false), now, newId())
    assertTrue(off.queued == null && !off.state.settings.analytics)
  }
}
