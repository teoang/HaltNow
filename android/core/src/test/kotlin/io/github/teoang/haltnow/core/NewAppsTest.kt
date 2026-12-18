package io.github.teoang.haltnow.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** SPEC §1: newly installed apps stay blocked until unblocked through the Time Delay. */
class NewAppsTest {

  private val tiktok = "com.zhiliaoapp.musically"
  private fun guarded() = work().copy(options = ProfileOptions(blockNewApps = true))

  @Test fun `new app is caught at once by profiles with the option, even in strict mode`() {
    val s = strict(guarded(), night())
    val changes = NewApps.catch(s, listOf(tiktok))
    assertEquals(listOf(SetAppRule("work", tiktok, AppRule.BLOCKED)), changes)
    val (next, queued) = TimeDelay.submitAll(s, changes, at("2026-12-09T10:00"), newId())
    assertTrue(queued.isEmpty())
    assertNotNull(BlockEngine.decideApp(next, tiktok, cond("2026-12-09T10:00"), emptySet()))
    assertNull(BlockEngine.decideApp(next, tiktok, cond("2026-12-09T19:00"), emptySet()))
  }

  @Test fun `unblocking a new app waits for the delay`() {
    val s = strict(guarded().copy(appRules = guarded().appRules + (tiktok to AppRule.BLOCKED)))
    val r = TimeDelay.submit(s, SetAppRule("work", tiktok, null), at("2026-12-09T10:00"), newId())
    assertNotNull(r.queued)
  }

  @Test fun `apps installed while HaltNow was off are found, but not on first run`() {
    assertEquals(setOf("b"), NewApps.appeared(setOf("a"), setOf("a", "b")))
    assertEquals(emptySet<String>(), NewApps.appeared(emptySet(), setOf("a", "b")))
    assertEquals(emptySet<String>(), NewApps.appeared(setOf("a", "b"), setOf("a")))
  }

  @Test fun `apps with a rule keep it, and profiles blocking other apps catch nothing`() {
    val s = strict(guarded().copy(appRules = guarded().appRules + (tiktok to AppRule.ALLOWED)))
    assertTrue(NewApps.catch(s, listOf(tiktok)).isEmpty())
    val allowlist = strict(guarded().copy(otherApps = AppAccess.BLOCKED))
    assertTrue(NewApps.catch(allowlist, listOf(tiktok)).isEmpty())
  }
}
