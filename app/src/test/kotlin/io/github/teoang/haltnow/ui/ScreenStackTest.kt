package io.github.teoang.haltnow.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class ScreenStackTest {

  @get:Rule val compose = createComposeRule()

  private val stack = mutableStateListOf<Screen>(Screen.Home)

  /** Each screen shows a saved step counter, like the wizard's current step. */
  private fun show() = compose.setContent {
    ScreenStack(stack) { screen ->
      var step by rememberSaveable { mutableIntStateOf(0) }
      Column {
        Text("${Screen.encode(screen)} step $step")
        Button(onClick = { step++ }) { Text("next") }
      }
    }
  }

  private fun go(change: () -> Unit) {
    compose.runOnIdle(change)
    compose.waitForIdle()
  }

  @Test fun `#55 a finished wizard opens again from its first step`() {
    show()
    go { stack.add(Screen.NewProfile) }
    repeat(3) { compose.onNodeWithText("next").performClick() }
    compose.onNodeWithText("${Screen.encode(Screen.NewProfile)} step 3").assertIsDisplayed()
    // Finishing the wizard replaces it with the new profile, without Back.
    go { stack.removeAt(stack.lastIndex); stack.add(Screen.Profile("p1")) }
    go { stack.removeAt(stack.lastIndex) }
    go { stack.add(Screen.NewProfile) }
    compose.onNodeWithText("${Screen.encode(Screen.NewProfile)} step 0").assertIsDisplayed()
  }

  @Test fun `#48 a screen under another one keeps its state`() {
    show()
    go { stack.add(Screen.Settings()) }
    compose.onNodeWithText("next").performClick()
    go { stack.add(Screen.About) }
    go { stack.removeAt(stack.lastIndex) }
    compose.onNodeWithText("${Screen.encode(Screen.Settings())} step 1").assertIsDisplayed()
  }
}
