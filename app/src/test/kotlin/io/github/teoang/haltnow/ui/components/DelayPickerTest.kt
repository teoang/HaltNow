package io.github.teoang.haltnow.ui.components

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import io.github.teoang.haltnow.core.TimeDelay
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class DelayPickerTest {

  @get:Rule val compose = createComposeRule()

  private val addButtons = listOf("+1 d", "+1 h", "+10 m", "+1 m")
  private var value = 0L

  private fun show(start: Long) {
    compose.setContent {
      var seconds by remember { mutableLongStateOf(start) }
      DelayPicker(seconds, { seconds = it; value = it })
    }
  }

  @Test
  fun `add buttons are disabled at 7 days`() {
    show(TimeDelay.MAX_SECONDS)
    addButtons.forEach { compose.onNodeWithText(it).assertIsNotEnabled() }
  }

  @Test
  fun `adding never goes past 7 days`() {
    show(TimeDelay.MAX_SECONDS - 3_600)
    compose.onNodeWithText("+1 d").assertIsEnabled().performClick()
    assertEquals(TimeDelay.MAX_SECONDS, value)
    addButtons.forEach { compose.onNodeWithText(it).assertIsNotEnabled() }
  }
}
