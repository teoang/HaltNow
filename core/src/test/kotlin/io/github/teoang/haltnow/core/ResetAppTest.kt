package io.github.teoang.haltnow.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** #70: Reset app waits for the configured Time Delay before taking effect. */
class ResetAppTest {

  @Test fun `ResetApp waits for Time Delay in both Strict Mode and Setup Mode`() {
    val now = 10_000L
    for (strict in listOf(true, false)) {
      val state = AppState(settings = Settings(strictMode = strict, delaySeconds = 120, preventBypasses = true))
      val submitted = TimeDelay.submit(state, ResetApp, now) { "r1" }
      assertNotNull("strict=$strict must queue ResetApp", submitted.queued)
      assertFalse(submitted.state.settings.resetApproved)
      assertEquals(now + 120_000L, submitted.queued!!.appliesAt)

      // Still pending just before due time.
      val before = TimeDelay.applyDue(submitted.state, now + 119_999L)
      assertFalse(before.settings.resetApproved)

      // Applies once due: sets resetApproved and disables preventBypasses.
      val due = TimeDelay.applyDue(submitted.state, now + 120_000L)
      assertTrue(due.settings.resetApproved)
      assertFalse(due.settings.preventBypasses)
    }
  }

  @Test fun `ResetApp applies immediately when delay is zero`() {
    val state = AppState(settings = Settings(strictMode = true, delaySeconds = 0))
    val res = TimeDelay.submit(state, ResetApp, now = 1_000L) { "r1" }
    assertNull(res.queued)
    assertTrue(res.state.settings.resetApproved)
  }

  @Test fun `ResetApp can be cancelled while waiting for Time Delay`() {
    val state = AppState(settings = Settings(strictMode = true, delaySeconds = 60))
    val res = TimeDelay.submit(state, ResetApp, now = 1_000L) { "r1" }
    val cancelled = TimeDelay.cancel(res.state, "r1")
    assertTrue(cancelled.pending.isEmpty())
    assertFalse(TimeDelay.applyDue(cancelled, now = 100_000L).settings.resetApproved)
  }
}
