package io.github.teoang.haltnow.ui.profile

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import io.github.teoang.haltnow.core.BlockMode
import io.github.teoang.haltnow.core.Profile
import io.github.teoang.haltnow.data.AppEntry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** #78: always-allowed apps stay visible in the app selector, locked to the right selection state. */
@RunWith(RobolectricTestRunner::class)
class AppsEditorTest {

  @get:Rule val compose = createComposeRule()

  private val entries = listOf(
    AppEntry("com.android.dialer", "Phone"),
    AppEntry("com.instagram.android", "Instagram"),
  )
  private val alwaysAllowed = setOf("com.android.dialer")

  @Test fun `in Block these apps, always-allowed apps are unchecked, disabled, and cannot be selected`() {
    var profile by mutableStateOf(Profile(id = "p", name = "Work", appMode = BlockMode.ONLY_THESE))
    compose.setContent {
      AppsEditor(profile, entries, { profile = it }, PaddingValues(), alwaysAllowed = alwaysAllowed)
    }
    compose.onNodeWithText("Phone").assertExists()
    compose.onNodeWithText("Can't be blocked").assertExists()
    compose.onNodeWithText("Phone").assertIsNotSelected().assertIsNotEnabled()
    compose.onNodeWithText("Phone").performClick()
    assertFalse("com.android.dialer" in profile.apps)

    compose.onNodeWithText("Instagram").performClick()
    assertTrue("com.instagram.android" in profile.apps)
  }

  @Test fun `in Block all except these, always-allowed apps are checked, disabled, and cannot be deselected`() {
    var profile by mutableStateOf(Profile(id = "p", name = "Work", appMode = BlockMode.ALL_EXCEPT, apps = setOf("com.android.dialer")))
    compose.setContent {
      AppsEditor(profile, entries, { profile = it }, PaddingValues(), alwaysAllowed = alwaysAllowed)
    }
    compose.onNodeWithText("Phone").assertExists()
    compose.onNodeWithText("Always allowed").assertExists()
    compose.onNodeWithText("Phone").assertIsSelected().assertIsNotEnabled()
    compose.onNodeWithText("Phone").performClick()
    assertEquals(setOf("com.android.dialer"), profile.apps)

    // Even when not listed in profile.apps, it still shows checked and disabled.
    profile = profile.copy(apps = emptySet())
    compose.waitForIdle()
    compose.onNodeWithText("Phone").assertIsSelected().assertIsNotEnabled()
  }
}
