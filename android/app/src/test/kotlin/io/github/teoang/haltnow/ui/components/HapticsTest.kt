package io.github.teoang.haltnow.ui.components

import android.view.HapticFeedbackConstants.CLOCK_TICK
import android.view.HapticFeedbackConstants.CONFIRM
import android.view.HapticFeedbackConstants.REJECT
import android.view.HapticFeedbackConstants.SEGMENT_TICK
import android.view.HapticFeedbackConstants.TOGGLE_OFF
import android.view.HapticFeedbackConstants.TOGGLE_ON
import io.github.teoang.haltnow.core.DeleteProfile
import io.github.teoang.haltnow.core.SetPause
import io.github.teoang.haltnow.core.SetQuickBlockEnd
import io.github.teoang.haltnow.core.SetUnblock
import io.github.teoang.haltnow.ui.hapticForChanges
import org.junit.Assert.assertEquals
import org.junit.Test

/** One vibration per frame: the one that tells the user most (#37). */
class HapticsTest {

  private fun played(vararg asked: Int) = asked.reduce(::strongestHaptic)

  @Test fun `a switch whose change waits for the Time Delay ticks instead of toggling`() {
    assertEquals(CLOCK_TICK, played(TOGGLE_OFF, CLOCK_TICK))
  }

  @Test fun `an important change confirms instead of toggling`() {
    assertEquals(CONFIRM, played(TOGGLE_ON, CONFIRM))
  }

  @Test fun `a refusal wins over everything`() {
    assertEquals(REJECT, played(CONFIRM, REJECT, CLOCK_TICK))
  }

  @Test fun `a plain switch toggles, and the first of equals plays`() {
    assertEquals(TOGGLE_ON, played(TOGGLE_ON))
    assertEquals(TOGGLE_ON, played(TOGGLE_ON, SEGMENT_TICK))
    assertEquals(SEGMENT_TICK, played(SEGMENT_TICK, SEGMENT_TICK))
  }

  @Test fun `deleting a profile, resuming, re-blocking, or stopping Dumbphone right away confirms`() {
    assertEquals(CONFIRM, hapticForChanges(listOf(DeleteProfile("p1")), emptyList()))
    assertEquals(CONFIRM, hapticForChanges(listOf(SetPause("p1", null)), emptyList()))
    assertEquals(CONFIRM, hapticForChanges(listOf(SetUnblock("app:com.example", null)), emptyList()))
    assertEquals(CONFIRM, hapticForChanges(listOf(SetQuickBlockEnd(0L)), emptyList()))
  }
}
