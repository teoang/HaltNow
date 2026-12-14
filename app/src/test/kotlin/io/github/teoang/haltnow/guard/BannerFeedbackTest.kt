package io.github.teoang.haltnow.guard

import android.view.HapticFeedbackConstants
import io.github.teoang.haltnow.core.BlockReason
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class BannerFeedbackTest {

  @Test fun `bypass attempt triggers strong buzz instead of standard block haptic`() {
    val blockHaptics = mutableListOf<Int>()
    var bypassBuzzes = 0

    triggerBannerFeedback(
      banner = Banner.Protected,
      onBlockHaptic = { blockHaptics += it },
      onBypassBuzz = { bypassBuzzes++ },
    )

    assertEquals(1, bypassBuzzes)
    assertTrue(blockHaptics.isEmpty())
  }

  @Test fun `regular block triggers standard long-press haptic and not bypass buzz`() {
    val blockHaptics = mutableListOf<Int>()
    var bypassBuzzes = 0
    val blocked = Banner.Blocked(
      what = "YouTube",
      reason = BlockReason(BlockReason.Kind.LISTED_APP, "p1", "Focus"),
    )

    triggerBannerFeedback(
      banner = blocked,
      onBlockHaptic = { blockHaptics += it },
      onBypassBuzz = { bypassBuzzes++ },
    )

    assertEquals(0, bypassBuzzes)
    assertEquals(listOf(HapticFeedbackConstants.LONG_PRESS), blockHaptics)
  }

  @Test fun `bypass vibration uses full-amplitude double pulse`() {
    assertArrayEquals(longArrayOf(0L, 110L, 70L, 180L), BYPASS_VIBRATION_TIMINGS)
    assertArrayEquals(intArrayOf(0, 255, 0, 255), BYPASS_VIBRATION_AMPLITUDES)
    assertNotNull(bypassVibrationEffect())
  }
}
