package io.github.teoang.haltnow.ui.profile

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.dp
import io.github.teoang.haltnow.core.DndKey
import io.github.teoang.haltnow.core.Profile
import io.github.teoang.haltnow.core.ProfileOptions
import io.github.teoang.haltnow.ui.SubpageStack
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** #66 (Display settings only under Do Not Disturb) and #67 (restore scroll on back from subpages). */
@RunWith(RobolectricTestRunner::class)
class DndAndScrollTest {

  @get:Rule val compose = createComposeRule()

  @Test fun `#66 DndEntries shows only Display settings, no Notification filters or More settings`() {
    var opened = false
    val p = Profile(id = "p", name = "Work", options = ProfileOptions(doNotDisturb = true))
    compose.setContent { DndEntries(p) { opened = true } }
    compose.onAllNodesWithText("Display settings").assertCountEquals(2) // header + row
    compose.onNodeWithText("Notification filters").assertDoesNotExist()
    compose.onNodeWithText("More settings").assertDoesNotExist()
    compose.onNodeWithText("No display changes").performClick()
    assertTrue(opened)
  }

  @Test fun `#66 DndDisplayEditor shows only the four display effects`() {
    var profile by mutableStateOf(Profile(id = "p", name = "Work", options = ProfileOptions(doNotDisturb = true)))
    compose.setContent { DndDisplayEditor(profile, { profile = it }) }
    compose.onNodeWithText("Grayscale").assertExists()
    compose.onNodeWithText("Keep the screen dark").assertExists()
    compose.onNodeWithText("Dim the wallpaper").assertExists()
    compose.onNodeWithText("Enable dark theme").assertExists()
    compose.onNodeWithText("Display options for filtered notifications").assertDoesNotExist()
    compose.onNodeWithText("Grayscale").performClick()
    assertEquals(1, profile.options.dndSettings[DndKey.GRAYSCALE])
  }

  @Test fun `#67 returning from a subpage restores the previous scroll position`() {
    val stack = mutableStateListOf("options")
    val states = mutableMapOf<String, ScrollState>()
    compose.setContent {
      Box(Modifier.height(200.dp)) {
        SubpageStack(stack) { page ->
          val scroll = rememberScrollState()
          states[page] = scroll
          Column(Modifier.verticalScroll(scroll)) {
            repeat(20) { Text("$page-item-$it", Modifier.height(40.dp)) }
            if (page == "options") {
              Button(onClick = { stack.add("dnd_display") }) { Text("Open display") }
            } else {
              Button(onClick = { stack.removeAt(stack.lastIndex) }) { Text("Go back") }
            }
          }
        }
      }
    }
    compose.onNodeWithText("Open display").performScrollTo()
    compose.waitForIdle()
    val scrolledBefore = states.getValue("options").value
    assertTrue("expected non-zero scroll before opening subpage", scrolledBefore > 0)

    compose.onNodeWithText("Open display").performClick()
    compose.waitForIdle()
    assertEquals(0, states.getValue("dnd_display").value)

    compose.onNodeWithText("Go back").performScrollTo().performClick()
    compose.waitForIdle()
    assertEquals(scrolledBefore, states.getValue("options").value)
  }
}
