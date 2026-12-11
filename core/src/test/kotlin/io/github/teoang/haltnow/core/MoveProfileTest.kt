package io.github.teoang.haltnow.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** #61: profiles can be reordered by dragging, right away even in Strict Mode. */
class MoveProfileTest {

  private val rest = work().copy(id = "rest", name = "Rest")
  private val state = strict(work(), night(), rest)

  private fun order(s: AppState) = s.profiles.map { it.id }

  @Test fun `moves down and up`() {
    assertEquals(listOf("night", "rest", "work"), order(MoveProfile("work", 2).apply(state)))
    assertEquals(listOf("rest", "work", "night"), order(MoveProfile("rest", 0).apply(state)))
  }

  @Test fun `out of range index is clamped, unknown profile is ignored`() {
    assertEquals(listOf("night", "rest", "work"), order(MoveProfile("work", 99).apply(state)))
    assertEquals(order(state), order(MoveProfile("missing", 0).apply(state)))
  }

  @Test fun `applies immediately in Strict Mode, even for an enabled profile`() {
    val r = TimeDelay.submit(state, MoveProfile("work", 1), 0, newId())
    assertNull(r.queued)
    assertEquals(listOf("night", "work", "rest"), order(r.state))
  }
}
