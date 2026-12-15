package io.github.teoang.haltnow.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Uninstall and Reset app are gated on Prevent bypasses mode: turning it off waits for the
 * configured Time Delay when > 0, applies immediately when 0, and can be cancelled.
 */
class ResetAppTest {

  @Test fun `turning off Prevent bypasses waits for Time Delay when positive`() {
    val now = 10_000L
    val state = AppState(settings = Settings(delaySeconds = 120, preventBypasses = true))
    val submitted = TimeDelay.submit(state, SetPreventBypasses(false), now) { "p1" }
    assertNotNull("Positive delay must queue SetPreventBypasses(false)", submitted.queued)
    assertTrue(submitted.state.settings.preventBypasses)
    assertEquals(now + 120_000L, submitted.queued!!.appliesAt)

    // Still protected just before due time.
    val before = TimeDelay.applyDue(submitted.state, now + 119_999L)
    assertTrue(before.settings.preventBypasses)

    // Protection turns off once due.
    val due = TimeDelay.applyDue(submitted.state, now + 120_000L)
    assertFalse(due.settings.preventBypasses)
  }

  @Test fun `turning off Prevent bypasses applies immediately when delay is zero`() {
    val state = AppState(settings = Settings(delaySeconds = 0, preventBypasses = true))
    val res = TimeDelay.submit(state, SetPreventBypasses(false), now = 1_000L) { "p1" }
    assertNull(res.queued)
    assertFalse(res.state.settings.preventBypasses)
  }

  @Test fun `turning off Prevent bypasses can be cancelled while waiting for Time Delay`() {
    val state = AppState(settings = Settings(delaySeconds = 60, preventBypasses = true))
    val res = TimeDelay.submit(state, SetPreventBypasses(false), now = 1_000L) { "p1" }
    val cancelled = TimeDelay.cancel(res.state, "p1")
    assertTrue(cancelled.pending.isEmpty())
    assertTrue(TimeDelay.applyDue(cancelled, now = 100_000L).settings.preventBypasses)
  }

  @Test fun `legacy state json with removed uninstallUnlocked and resetApproved still decodes`() {
    val legacy = """{"settings":{"preventBypasses":true,"uninstallUnlocked":false,"resetApproved":false}}"""
    val decoded = StateCodec.decode(legacy)
    assertTrue(decoded.settings.preventBypasses)
  }
}
