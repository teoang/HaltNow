package io.github.teoang.haltnow.ui.profile

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performTextInput
import io.github.teoang.haltnow.core.Profile
import io.github.teoang.haltnow.ui.theme.HaltNowTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class NameEditorTest {

  @get:Rule val compose = createComposeRule()

  @Test fun `starts cursor at end of existing profile name so typing appends`() {
    var profile by mutableStateOf(Profile(id = "p1", name = "Work"))
    compose.setContent {
      HaltNowTheme {
        NameEditor(profile = profile, onChange = { profile = it })
      }
    }

    compose.onNodeWithText("Work").performTextInput(" 2")
    assertEquals("Work 2", profile.name)
  }
}
