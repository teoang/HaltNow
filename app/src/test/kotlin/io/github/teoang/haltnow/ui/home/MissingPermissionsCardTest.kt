package io.github.teoang.haltnow.ui.home

import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import io.github.teoang.haltnow.core.Permission
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class MissingPermissionsCardTest {

  @get:Rule val compose = createComposeRule()

  @Test
  fun `one row per missing permission, each Fix for its own`() {
    val fixed = mutableListOf<Permission>()
    val missing = listOf(Permission.ACCESSIBILITY, Permission.LOCATION)
    compose.setContent { MissingPermissionsList(missing) { fixed += it } }
    compose.onNodeWithText("Accessibility is off").assertExists()
    compose.onNodeWithText("Location isn't set to Allow all the time").assertExists()
    val buttons = compose.onAllNodes(hasClickAction())
    assertEquals(2, buttons.fetchSemanticsNodes().size)
    buttons[1].performClick()
    buttons[0].performClick()
    assertEquals(listOf(Permission.LOCATION, Permission.ACCESSIBILITY), fixed)
  }
}
