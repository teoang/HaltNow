package io.github.teoang.haltnow

import org.junit.Assert.assertEquals
import org.junit.Test

class UnlockGateTest {

  private var unlocked = false
  private var waiting: (() -> Unit)? = null
  private var runs = 0
  private val gate = UnlockGate({ unlocked }, { waiting = it })

  @Test
  fun `runs at once when already unlocked`() {
    unlocked = true
    gate.run { runs++ }
    assertEquals(1, runs)
    assertEquals(null, waiting)
  }

  @Test
  fun `waits while locked and runs once on unlock`() {
    gate.run { runs++ }
    assertEquals(0, runs)
    unlocked = true
    waiting!!()
    assertEquals(1, runs)
    // A second unlock broadcast doesn't run it again.
    waiting!!()
    assertEquals(1, runs)
  }

  @Test
  fun `runs once when the unlock lands while registering`() {
    val gate = UnlockGate({ unlocked }, { waiting = it; unlocked = true })
    gate.run { runs++ }
    assertEquals(1, runs)
    waiting!!()
    assertEquals(1, runs)
  }
}
