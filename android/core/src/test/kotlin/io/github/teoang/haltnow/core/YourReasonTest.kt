package io.github.teoang.haltnow.core

import org.junit.Assert.assertEquals
import org.junit.Test

/** `Your reason`: which words a block shows. */
@OptIn(UsersOwn::class)
class YourReasonTest {
  private val insta = "com.instagram.android"
  private val noon = cond("2026-12-09T12:00")
  private val sleep = Profile(id = "sleep", name = "Sleep", enabled = true, alwaysOn = true, appRules = blocked(insta), reason = "Rest")

  private fun shown(state: AppState): String? =
    YourReason.profile(state, BlockEngine.decideApp(state, insta, noon, emptySet())!!, noon)?.reason

  @Test fun `a block shows the first reason of the profiles that cause it`() {
    assertEquals("Focus", shown(strict(work().copy(reason = "Focus"), sleep)))
    assertEquals("Rest", shown(strict(work(), sleep)))
    assertEquals(null, shown(strict(work())))
  }

  @Test fun `nothing is shown during Dumbphone mode`() {
    assertEquals(null, shown(strict(sleep).copy(quickBlock = QuickBlock(noon.now + 60_000))))
  }

  private fun write(before: Profile, text: String?): Pair<AppState, List<PendingChange>> {
    val state = strict(before)
    return TimeDelay.submitAll(state, ProfileDiff.changes(before, before.copy(reason = text), state = state), noon.now, newId())
  }

  @Test fun `writing the first one is immediate, short and on one line`() {
    val none = sleep.copy(reason = null)
    fun written(text: String) = write(none, text).also { assertEquals(emptyList<PendingChange>(), it.second) }.first.profile("sleep")!!.reason
    assertEquals("Read a book", written("  Read\n a  book "))
    assertEquals(MAX_REASON, written("x".repeat(200))!!.length)
    assertEquals(null, written("  "))
  }

  @Test fun `changing or removing it waits on an enabled profile`() {
    for (text in listOf("Nothing", null, " ")) {
      val (after, queued) = write(sleep, text)
      assertEquals("Rest", after.profile("sleep")!!.reason)
      assertEquals(1, queued.size)
    }
    assertEquals(emptyList<PendingChange>(), write(sleep.copy(enabled = false), null).second)
  }
}
