package io.github.teoang.haltnow.core

import org.junit.Assert.assertEquals
import org.junit.Test

/** #52: one Do Not Disturb rule per profile with the option, on while the profile blocks. */
class DndRulesTest {

  private val dnd = ProfileOptions(doNotDisturb = true)
  private val state = strict(work().copy(options = dnd), night(), work().copy(id = "gym", name = "Gym", options = dnd, enabled = false))

  @Test fun `a rule for each profile with the option, on only while it blocks`() {
    val during = DndRules.wanted(state, cond("2026-12-09T10:00"))
    assertEquals(
      listOf(DndRules.Wanted("work", "Work", true), DndRules.Wanted("gym", "Gym", false)),
      during,
    )
    assertEquals(false, DndRules.wanted(state, cond("2026-12-09T20:00")).first { it.profileId == "work" }.active)
  }

  @Test fun `rules of deleted profiles, or with the option off, are removed`() {
    val wanted = DndRules.wanted(state, cond("2026-12-09T10:00"))
    val existing = mapOf("r1" to "work", "r2" to "night", "r3" to "deleted", "r4" to null)
    assertEquals(listOf("r2", "r3", "r4"), DndRules.stale(existing, wanted))
  }
}
