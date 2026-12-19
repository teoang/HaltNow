package io.github.teoang.haltnow.ui.profile

import android.provider.Settings
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import io.github.teoang.haltnow.core.AppAccess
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
    compose.onNodeWithText("Remove from list").assertDoesNotExist()
    assertEquals(emptyMap<String, AppRule>(), profile.appRules)
    compose.onNodeWithText("Save").performClick()
    assertEquals(mapOf(insta to AppRule.BLOCKED), profile.appRules)
  }

  /** A tap on a choice only selects it: nothing changes until Save. */
  @Test fun `choices for other apps are kept only with Save`() {
    var profile by mutableStateOf(Profile(id = "p", name = "Work"))
    compose.setContent {
      HaltNowTheme { AppsEditor(profile, entries, { profile = it }, PaddingValues()) }
    }
    compose.onNodeWithText("All other apps").performClick()
    compose.onNodeWithText("Blocked").performClick()
    assertEquals(AppAccess.ALLOWED, profile.otherApps)
    compose.onNodeWithText("Save").performClick()
    assertEquals(AppAccess.BLOCKED, profile.otherApps)
  }

  /** A waiting change grays its row: only Cancel under it changes it. */
  @Test fun `a rule with a waiting change is grayed`() {
    val profile = Profile(id = "p", name = "Work", appRules = mapOf(insta to AppRule.limited(30, null)))
    compose.setContent {
      HaltNowTheme { AppsEditor(profile, entries, {}, PaddingValues(), isPending = { it == "p/p/app/$insta" }) }
    }
    compose.onNodeWithText("Instagram").assertIsNotEnabled()
    compose.onNodeWithText("All other apps").assertIsEnabled()
  }

  /** Like location for places: the missing permission shows where it's needed, only with a limit. */
  @Test fun `missing usage access shows in the editor only when the profile has a limit`() {
    var profile by mutableStateOf(Profile(id = "p", name = "Work", appRules = mapOf(insta to AppRule.BLOCKED)))
    compose.setContent {
      HaltNowTheme { AppsEditor(profile, entries, {}, PaddingValues(), hasUsageAccess = { false }) }
    }
    compose.onNodeWithText("Usage access is off: daily limits can't count").assertDoesNotExist()
    profile = profile.copy(appRules = mapOf(insta to AppRule.limited(30, null)))
    compose.onNodeWithText("Usage access is off: daily limits can't count").assertExists()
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
