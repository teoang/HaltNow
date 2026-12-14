package io.github.teoang.haltnow.ui.profile

import android.provider.Settings
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import io.github.teoang.haltnow.core.Limit
import io.github.teoang.haltnow.core.LimitKind
import io.github.teoang.haltnow.core.Profile
import io.github.teoang.haltnow.ui.theme.HaltNowTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class LimitsEditorTest {

  @get:Rule val compose = createComposeRule()

  private val baseProfile = Profile(id = "p1", name = "Work")

  @Test fun `requests usage access before opening dialog, shows error on denial, and re-requests cleanly`() {
    var granted = false
    var requests = 0
    var pendingReturn: (() -> Unit)? = null

    compose.setContent {
      HaltNowTheme {
        LimitsEditor(
          profile = baseProfile,
          apps = emptyList(),
          appLabel = { it },
          onChange = {},
          contentPadding = PaddingValues(0.dp),
          hasUsageAccess = { granted },
          onRequestUsageAccess = { onReturned ->
            requests++
            pendingReturn = onReturned
          },
        )
      }
    }

    // First tap asks for Usage access instead of opening LimitDialog.
    compose.onNodeWithText("Add a limit").performClick()
    assertEquals(1, requests)
    compose.onNodeWithText("Daily limit").assertDoesNotExist()

    // User returns without granting: show the same MissingPermissionsCard used on Home.
    compose.runOnIdle { pendingReturn!!.invoke() }
    compose.onNodeWithText("HaltNow is missing permissions").assertExists()
    compose.onNodeWithText("Usage access is off: daily limits can't count").assertExists()
    compose.onNodeWithText("Fix").assertExists()
    compose.onNodeWithText("Daily limit").assertDoesNotExist()

    // Tapping Add a limit again re-requests Usage access; granting opens LimitDialog and clears banner.
    compose.onNodeWithText("Add a limit").performClick()
    assertEquals(2, requests)
    granted = true
    compose.runOnIdle { pendingReturn!!.invoke() }
    compose.onNodeWithText("Daily limit").assertExists()
    compose.onNodeWithText("Usage access is off: daily limits can't count").assertDoesNotExist()
  }

  @Test fun `shows unified missing-permissions banner and Fix button when profile already has limits without usage access`() {
    var granted = false
    var requests = 0
    var pendingReturn: (() -> Unit)? = null
    val withLimit = baseProfile.copy(limits = listOf(Limit("l1", LimitKind.MINUTES_ALL_APPS, null, 30)))

    compose.setContent {
      HaltNowTheme {
        LimitsEditor(
          profile = withLimit,
          apps = emptyList(),
          appLabel = { it },
          onChange = {},
          contentPadding = PaddingValues(0.dp),
          hasUsageAccess = { granted },
          onRequestUsageAccess = { onReturned ->
            requests++
            pendingReturn = onReturned
          },
        )
      }
    }

    compose.onNodeWithText("HaltNow is missing permissions").assertExists()
    compose.onNodeWithText("Usage access is off: daily limits can't count").assertExists()
    compose.onNodeWithText("Fix").performClick()
    assertEquals(1, requests)

    granted = true
    compose.runOnIdle { pendingReturn!!.invoke() }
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

  @Test fun `switching between minutes and opens picks sensible default amounts`() {
    compose.setContent {
      HaltNowTheme {
        LimitsEditor(
          profile = baseProfile,
          apps = emptyList(),
          appLabel = { it },
          onChange = {},
          contentPadding = PaddingValues(0.dp),
          hasUsageAccess = { true },
          onRequestUsageAccess = {},
        )
      }
    }

    compose.onNodeWithText("Add a limit").performClick()
    compose.onNodeWithText("30 min").assertExists()

    compose.onNodeWithText("Opens of one app").performClick()
    compose.onNodeWithText("5 opens a day").assertExists()

    compose.onNodeWithText("Time in one app").performClick()
    compose.onNodeWithText("30 min").assertExists()
  }
}
