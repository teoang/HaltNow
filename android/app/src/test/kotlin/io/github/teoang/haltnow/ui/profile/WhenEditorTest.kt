package io.github.teoang.haltnow.ui.profile

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import io.github.teoang.haltnow.core.Profile
import io.github.teoang.haltnow.core.TimeWindow
import io.github.teoang.haltnow.ui.theme.HaltNowTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class WhenEditorTest {
  @get:Rule val compose = createComposeRule()

  /** Bug: it was added with default hours, which blocked at once and could only be corrected after the Time Delay. */
  @Test fun `a time is saved only once its start and end are chosen`() {
    val day = TimeWindow(9 * 60, 18 * 60)
    var profile by mutableStateOf(Profile("p", "P", alwaysOn = false, windows = listOf(day)))
    compose.setContent {
      HaltNowTheme { WhenEditor(profile, { profile = it }) }
    }
    compose.onNodeWithText("Add a time").performClick()
    compose.onNodeWithText("Next").performClick()
    assertEquals(listOf(day), profile.windows)
    compose.onNodeWithText("Save").performClick()
    assertEquals(listOf(day, TimeWindow(19 * 60, 20 * 60)), profile.windows)
    // The same when changing one.
    val before = profile
    compose.onNodeWithText("Next").assertDoesNotExist()
    compose.onAllNodesWithText("End")[1].performClick()
    compose.onNodeWithText("Next").performClick()
    assertEquals(before, profile)
    compose.onNodeWithText("Save").performClick()
    assertEquals(before, profile)
  }
}
