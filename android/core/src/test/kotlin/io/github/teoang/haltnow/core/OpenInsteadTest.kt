package io.github.teoang.haltnow.core

import org.junit.Assert.assertEquals
import org.junit.Test

/** `Open instead`: which apps a block offers. */
class OpenInsteadTest {
  private val insta = "com.instagram.android"
  private val noon = cond("2026-12-09T12:00")
  private val study = work().copy(openInstead = listOf("kindle", "duolingo"))
  private val sleep = Profile(
    id = "sleep", name = "Sleep", enabled = true, alwaysOn = true, appRules = blocked(insta),
    openInstead = listOf("kindle", "spotify", "calm"),
  )

  private fun offered(state: AppState, c: Conditions = noon, canOpen: (String) -> Boolean = { true }): List<String> {
    val reason = BlockEngine.decideApp(state, insta, c, emptySet())!!
    return OpenInstead.suggestions(state, reason, c, emptySet(), emptySet(), canOpen)
  }

  @Test fun `the apps of every profile that blocks are offered once each, three at most`() {
    assertEquals(listOf("kindle", "duolingo", "spotify"), offered(strict(study, sleep)))
  }

  @Test fun `a profile that doesn't block now offers nothing`() {
    assertEquals(listOf("kindle", "spotify", "calm"), offered(strict(study, sleep), cond("2026-12-09T20:00")))
  }

  @Test fun `an app blocked by any profile or gone from the phone leaves its place to the next`() {
    val other = Profile(id = "other", name = "Other", enabled = true, alwaysOn = true, appRules = blocked("duolingo"))
    assertEquals(listOf("spotify", "calm"), offered(strict(study, sleep, other)) { it != "kindle" })
  }

  @Test fun `an app whose limit ran out isn't offered`() {
    val p = study.copy(appRules = study.appRules + ("kindle" to AppRule.limited(10, null)))
    val usage = UsageLedger(mapOf("work" to ProfileUsage(day = "2026-12-09", msByApp = mapOf("kindle" to 10 * 60_000L))))
    assertEquals(listOf("duolingo"), offered(strict(p), cond("2026-12-09T12:00", usage)))
  }

  @Test fun `nothing is offered during Dumbphone mode`() {
    val state = strict(study).copy(quickBlock = QuickBlock(noon.now + 60_000, setOf("kindle")))
    assertEquals(emptyList<String>(), offered(state))
  }

  @Test fun `changing the apps is immediate on an enabled profile, and keeps three`() {
    val before = strict(study)
    val changes = ProfileDiff.changes(study, study.copy(openInstead = listOf("a", "b", "c", "d")), state = before)
    val (after, queued) = TimeDelay.submitAll(before, changes, noon.now, newId())
    assertEquals(emptyList<PendingChange>(), queued)
    assertEquals(listOf("a", "b", "c"), after.profile("work")!!.openInstead)
  }
}
