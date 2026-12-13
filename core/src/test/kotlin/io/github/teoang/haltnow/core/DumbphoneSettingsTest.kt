package io.github.teoang.haltnow.core

import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** #75: Advanced Mode option to skip Dumbphone pre-start countdown is never delayed. */
class DumbphoneSettingsTest {

  private fun strict() = AppState(
    settings = Settings(strictMode = true, delaySeconds = 3600, advancedMode = true),
  )

  @Test fun `toggling skipDumbphoneCountdown is immediate in both directions even in strict mode`() {
    val on = TimeDelay.submit(strict(), SetSkipDumbphoneCountdown(true), now = 1_000L) { "1" }
    assertNull("Enabling must not wait for Time Delay", on.queued)
    assertTrue(on.state.settings.skipDumbphoneCountdown)

    val off = TimeDelay.submit(on.state, SetSkipDumbphoneCountdown(false), now = 2_000L) { "2" }
    assertNull("Disabling must not wait for Time Delay", off.queued)
    assertFalse(off.state.settings.skipDumbphoneCountdown)
  }

  @Test fun `Advanced Mode cannot be turned off while skipDumbphoneCountdown is non-default`() {
    val modified = strict().copy(settings = strict().settings.copy(skipDumbphoneCountdown = true))
    assertFalse(AdvancedRules.canTurnOff(modified.settings))
    val after = SetAdvancedMode(false).apply(modified)
    assertTrue(after.settings.advancedMode)

    val restored = SetSkipDumbphoneCountdown(false).apply(modified)
    assertTrue(AdvancedRules.canTurnOff(restored.settings))
    assertFalse(SetAdvancedMode(false).apply(restored).settings.advancedMode)
  }
}
