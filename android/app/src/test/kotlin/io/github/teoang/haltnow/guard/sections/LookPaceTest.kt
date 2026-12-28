package io.github.teoang.haltnow.guard.sections

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LookPaceTest {
  private val pace = LookPace()

  /** Looks that take [took] ms, from the one an event at [now] asks for, until it stops by itself. */
  private fun follow(now: Long, took: Long, contentOnly: Boolean = false, changed: (Int) -> Boolean = { false }): List<Long> {
    val looks = ArrayList<Long>()
    var next: Long? = pace.onEvent(now, contentOnly)
    while (next != null && looks.size < 1_000) {
      looks += next
      next = pace.onLooked(next, next + took, changed(looks.size))
    }
    return looks
  }

  @Test fun `an event is seen at once, then it looks less and less and stops`() {
    val looks = follow(1_000, took = 4)
    assertEquals(1_000L, looks.first())
    val waits = looks.zipWithNext { a, b -> b - a - 4 }
    assertEquals(listOf<Long>(16, 32, 64, 128, 256, 512, 1024), waits)
  }

  @Test fun `while things move it looks as fast as it can, but rests as long as a look takes`() {
    val fast = follow(0, took = 2) { it <= 10 }
    assertTrue(fast.take(10).zipWithNext { a, b -> b - a }.all { it == 2L + LookPace.MIN_REST_MS })
    val slow = follow(100_000, took = 50) { it <= 10 }
    assertTrue(slow.take(10).zipWithNext { a, b -> b - a }.all { it == 100L })
    val stuck = follow(200_000, took = 500) { it <= 10 }
    assertTrue(stuck.take(10).zipWithNext { a, b -> b - a }.all { it == 500L + LookPace.MAX_REST_MS })
  }

  @Test fun `an event during the rest waits for its end`() {
    val at = pace.onEvent(0, contentOnly = false)
    pace.onLooked(at, 40, changed = false)
    assertEquals(80L, pace.onEvent(41, contentOnly = false))
  }

  @Test fun `content that changes by itself never keeps it busy`() {
    assertEquals(listOf(0L), follow(0, took = 4, contentOnly = true))
    // A playing video: an event every 5 ms.
    var looks = 0
    var next: Long? = null
    for (now in 1_000L..2_000L step 5) {
      if (next == null) next = pace.onEvent(now, contentOnly = true)
      if (now < next) continue
      looks++
      assertNull(pace.onLooked(now, now + 4, changed = false))
      next = null
    }
    assertTrue("$looks looks in a second", looks <= 11)
  }

  @Test fun `once stopped it waits for an event`() {
    pace.onEvent(0, contentOnly = false)
    pace.stop()
    assertNull(pace.onLooked(0, 4, changed = false))
  }
}
