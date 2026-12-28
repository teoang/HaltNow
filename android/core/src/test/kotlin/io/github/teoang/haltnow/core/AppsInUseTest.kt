package io.github.teoang.haltnow.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AppsInUseTest {
  private val a = AppsInUse().seen(setOf("a"), "a", 1_000)

  @Test fun `the app in front counts from when it came there`() {
    assertEquals(AppsInUse("a", 1_000, setOf("a")), a)
    assertEquals("still in front", a, a.seen(setOf("a"), "a", 2_000))
    assertEquals("another one next to it", AppsInUse("a", 1_000, setOf("a", "b")), a.seen(setOf("a", "b"), "a", 2_000))
    assertEquals(AppsInUse("b", 3_000, setOf("a", "b")), a.seen(setOf("a", "b"), "b", 3_000))
  }

  @Test fun `with no window known the last app stays in front`() {
    val none = a.seen(emptySet(), null, 2_000)
    assertEquals(AppsInUse("a", 1_000, emptySet()), none)
    assertTrue("a" in none)
    assertEquals(setOf("a"), none.all)
  }
}
