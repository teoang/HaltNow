package io.github.teoang.haltnow.ui.home

import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import io.github.teoang.haltnow.core.QuickBlock
import io.github.teoang.haltnow.ui.theme.HaltNowTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class QuickBlockCardTest {

  @get:Rule val compose = createComposeRule()

  /** Like every waiting change: Stop stays in its place, grayed, while the stop waits. */
  @Test fun `Stop is grayed while stopping waits`() {
    compose.setContent {
      HaltNowTheme {
        QuickBlockCardContent(
          active = QuickBlock(endsAt = 30 * 60_000L),
          countdown = null,
          now = 0L,
          stopPending = true,
          onStart = {},
          onExtend = {},
          onStop = {},
          onCancelCountdown = {},
        )
      }
    }
    compose.onNodeWithText("Stop early").assertIsNotEnabled()
    compose.onNodeWithText("+15 min").assertIsEnabled()
  }
}
