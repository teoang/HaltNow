package io.github.teoang.haltnow.ui.profile

import android.provider.Settings
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import io.github.teoang.haltnow.core.AppRule
import io.github.teoang.haltnow.core.Profile
import io.github.teoang.haltnow.data.AppEntry
import io.github.teoang.haltnow.ui.theme.HaltNowTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class AppsEditorTest {

  @get:Rule val compose = createComposeRule()

  private val insta = "com.instagram.android"
  private val entries = listOf(AppEntry("com.android.dialer", "Phone"), AppEntry(insta, "Instagram"))
  private val alwaysAllowed = setOf("com.android.dialer")

  /** #78: apps that can never be blocked aren't offered; a picked app is added as Blocked. */
  @Test fun `adding an app offers only apps that can be blocked and adds it as Blocked`() {
    var profile by mutableStateOf(Profile(id = "p", name = "Work"))
    compose.setContent {
      HaltNowTheme { AppsEditor(profile, entries, { profile = it }, PaddingValues(), alwaysAllowed = alwaysAllowed) }
    }
    compose.onNodeWithText("Add an app").performClick()
    compose.onNodeWithText("Phone").assertDoesNotExist()
    compose.onNodeWithText("Instagram").performClick()
    assertEquals(mapOf(insta to AppRule.BLOCKED), profile.appRules)
  }

  @Test fun `choosing Limited asks for usage access first, shows the banner when denied, and goes on once granted`() {
    var granted = false
    var requests = 0
    var pendingReturn: (() -> Unit)? = null
    compose.setContent {
      HaltNowTheme {
        AppsEditor(
          profile = Profile(id = "p", name = "Work", appRules = mapOf(insta to AppRule.BLOCKED)),
          apps = entries,
          onChange = {},
          contentPadding = PaddingValues(),
          hasUsageAccess = { granted },
          onRequestUsageAccess = { onReturned ->
            requests++
            pendingReturn = onReturned
          },
        )
      }
    }
    compose.onNodeWithText("Instagram").performClick()
    compose.onNodeWithText("Limited").performClick()
    assertEquals(1, requests)
    compose.onNodeWithText("Time a day").assertDoesNotExist()

    compose.runOnIdle { pendingReturn!!.invoke() }
    compose.onNodeWithText("Usage access is off: daily limits can't count").assertExists()

    compose.onNodeWithText("Limited").performClick()
    assertEquals(2, requests)
    granted = true
    compose.runOnIdle { pendingReturn!!.invoke() }
    compose.onNodeWithText("Time a day").assertExists()
    compose.onNodeWithText("Usage access is off: daily limits can't count").assertDoesNotExist()
  }

  @Test fun `usageAccessIntents tries package detail first then falls back to general list`() {
    val context = ApplicationProvider.getApplicationContext<android.content.Context>()
    val intents = usageAccessIntents(context)
    assertEquals(2, intents.size)
    assertEquals(Settings.ACTION_USAGE_ACCESS_SETTINGS, intents[0].action)
    assertEquals("package:${context.packageName}", intents[0].dataString)
    assertEquals(Settings.ACTION_USAGE_ACCESS_SETTINGS, intents[1].action)
    assertNull(intents[1].data)
  }
}
