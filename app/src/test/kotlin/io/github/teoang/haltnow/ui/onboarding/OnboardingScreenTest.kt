package io.github.teoang.haltnow.ui.onboarding

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import io.github.teoang.haltnow.ui.theme.HaltNowTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** #68: rebuilt 11-step onboarding flow, language gate, and recap Fix buttons. */
@RunWith(RobolectricTestRunner::class)
class OnboardingScreenTest {

  @get:Rule val compose = createComposeRule()

  @Test fun `English flow walks all steps in order, skips language gate, and recap fixes missing permissions`() {
    var status by mutableStateOf(
      OnboardingStatus(
        english = true,
        restrictedAllowed = false,
        accessibilityOn = false,
        notificationsOn = false,
        batteryExcluded = false,
        adminOn = false,
      ),
    )
    val calls = mutableListOf<String>()
    var finished: Pair<Long, Boolean>? = null

    compose.setContent {
      HaltNowTheme {
        OnboardingContent(
          status = status,
          actions = OnboardingActions(
            openLanguageSettings = { calls += "lang" },
            openAppInfo = { calls += "app_info" },
            openAccessibility = { calls += "a11y" },
            requestNotifications = { calls += "notif" },
            requestBattery = { calls += "battery" },
            requestAdmin = { calls += "admin" },
            onFinish = { d, b -> finished = d to b },
          ),
        )
      }
    }

    // 1. Welcome
    compose.onNodeWithText("Put a pause between you and everything that steals your time").assertExists()
    compose.onNodeWithText("Get started").performClick()

    // 2. Feature overview
    compose.onNodeWithText(
      "With HaltNow, you can block apps and websites, including Instagram Reels and YouTube Shorts. Set daily limits and schedule blocks by time or place.",
    ).assertExists()
    compose.onNodeWithText("Next").performClick()

    // 3. Language screen is skipped for English -> 4. Permissions overview (must NOT list permissions)
    compose.onNodeWithText("English required").assertDoesNotExist()
    compose.onNodeWithText("A few essential permissions").assertExists()
    compose.onNodeWithText("Accessibility", substring = true).assertDoesNotExist()
    compose.onNodeWithText("Notifications", substring = true).assertDoesNotExist()
    compose.onNodeWithText("Battery", substring = true).assertDoesNotExist()
    compose.onNodeWithText("Next").performClick()

    // 5. Allow restricted settings (before Accessibility)
    compose.onNodeWithText("Allow restricted settings").assertExists()
    compose.onNodeWithText("Settings → Apps → HaltNow → ⋮ → Allow restricted settings", substring = true).assertExists()
    compose.onNodeWithText("Open App info").performClick()
    assertEquals(listOf("app_info"), calls)
    compose.onNodeWithText("I've done it").performClick()

    // 6. Accessibility
    compose.onNodeWithText("Turn on Accessibility").assertExists()
    compose.onNodeWithText("doesn't read your messages", substring = true).assertExists()
    compose.onNodeWithText("Skip for now").performClick()

    // 7. Notifications (must NOT request NotificationListener / "Read, reply, and control notifications")
    compose.onNodeWithText("Dumbphone Mode countdowns", substring = true).assertExists()
    compose.onNodeWithText("Read, reply", substring = true).assertDoesNotExist()
    compose.onNodeWithText("Skip for now").performClick()

    // 8. Battery
    compose.onNodeWithText("Android may limit background apps", substring = true).assertExists()
    compose.onNodeWithText("Skip for now").performClick()

    // 9. Time Delay (clearly states it is NOT a timer)
    compose.onNodeWithText("the delay is not a timer!", substring = true).assertExists()
    compose.onNodeWithText("Next").performClick()

    // 10. Final recap shows Fix for all 3 missing required permissions, then refreshes as they're granted.
    compose.onNodeWithText("Setup summary").assertExists()
    compose.onAllNodesWithText("Fix").assertCountEquals(3)
    compose.onAllNodesWithText("Fix")[0].performScrollTo().performClick()
    assertTrue("a11y" in calls)

    status = status.copy(accessibilityOn = true, notificationsOn = true)
    compose.onAllNodesWithText("Fix").assertCountEquals(1)
    compose.onAllNodesWithText("Fix")[0].performScrollTo().performClick()
    assertTrue("battery" in calls)

    status = status.copy(batteryExcluded = true)
    compose.onAllNodesWithText("Fix").assertCountEquals(0)
    compose.onNodeWithText("Next").performClick()

    // 11. Prevent bypasses mode
    compose.onNodeWithText("When on, Prevent bypasses mode stops you from trying to bypass HaltNow's protections.").assertExists()
    compose.onNodeWithText("Finish").performClick()
    assertEquals(60L to false, finished)
  }

  @Test fun `non-English language blocks onboarding and mid-onboarding switch returns to Language screen`() {
    var status by mutableStateOf(
      OnboardingStatus(
        english = false,
        restrictedAllowed = true,
        accessibilityOn = false,
        notificationsOn = false,
        batteryExcluded = false,
        adminOn = false,
      ),
    )
    var openedLang = 0

    compose.setContent {
      HaltNowTheme {
        OnboardingContent(
          status = status,
          actions = OnboardingActions(
            openLanguageSettings = { openedLang++ },
            openAppInfo = {},
            openAccessibility = {},
            requestNotifications = {},
            requestBattery = {},
            requestAdmin = {},
            onFinish = { _, _ -> },
          ),
        )
      }
    }

    compose.onNodeWithText("Get started").performClick()
    compose.onNodeWithText("Next").performClick()

    // Blocked on Language screen: no Next or Skip button.
    compose.onNodeWithText("English required").assertExists()
    compose.onNodeWithText("HaltNow only works while your phone is set to English", substring = true).assertExists()
    compose.onNodeWithText("Next").assertDoesNotExist()
    compose.onNodeWithText("Skip for now").assertDoesNotExist()
    compose.onNodeWithText("Open language settings").performClick()
    assertEquals(1, openedLang)

    // User switches to English -> automatically advances to Permissions overview.
    status = status.copy(english = true)
    compose.onNodeWithText("A few essential permissions").assertExists()
    compose.onNodeWithText("Next").performClick()
    compose.onNodeWithText("Allow restricted settings").assertExists()

    // User switches language away from English mid-onboarding -> returned to Language screen & blocked.
    status = status.copy(english = false)
    compose.onNodeWithText("English required").assertExists()
    compose.onNodeWithText("Next").assertDoesNotExist()
  }
}
