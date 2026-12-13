package io.github.teoang.haltnow.ui.components

import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import io.github.teoang.haltnow.core.BlockEngine.Status
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** Profile card status (#80): at most one indicator, and no On/Off text (the switch says that). */
@RunWith(RobolectricTestRunner::class)
class StatusChipTest {

  @get:Rule val compose = createComposeRule()

  @Test
  fun `one label at most, none for a profile that is off`() {
    assertEquals(StatusLabel.BLOCKING, statusLabel(Status.BLOCKING, paused = false))
    assertEquals(StatusLabel.OUTSIDE_SCHEDULE, statusLabel(Status.ON_OUTSIDE_SCHEDULE, paused = false))
    assertNull(statusLabel(Status.OFF, paused = false))
  }

  @Test
  fun `paused replaces blocking and outside schedule`() {
    assertEquals(StatusLabel.PAUSED, statusLabel(Status.BLOCKING, paused = true))
    assertEquals(StatusLabel.PAUSED, statusLabel(Status.ON_OUTSIDE_SCHEDULE, paused = true))
    assertNull(statusLabel(Status.OFF, paused = true))
  }

  @Test
  fun `chip texts`() {
    compose.setContent {
      androidx.compose.foundation.layout.Column {
        StatusChip(Status.BLOCKING)
        StatusChip(Status.ON_OUTSIDE_SCHEDULE)
        StatusChip(Status.ON_OUTSIDE_SCHEDULE, paused = true)
        StatusChip(Status.OFF)
      }
    }
    compose.onNodeWithText("Blocking").assertExists()
    compose.onNodeWithText("Outside schedule").assertExists()
    compose.onNodeWithText("Paused").assertExists()
    compose.onNodeWithText("Off").assertDoesNotExist()
    compose.onNodeWithText("On, outside schedule").assertDoesNotExist()
  }
}
