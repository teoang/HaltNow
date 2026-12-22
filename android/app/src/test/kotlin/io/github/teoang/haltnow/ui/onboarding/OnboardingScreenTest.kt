package io.github.teoang.haltnow.ui.onboarding

import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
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

/** #68: onboarding flow, reactive restricted settings inside Accessibility, Back button, and language gate. */
@RunWith(RobolectricTestRunner::class)
class OnboardingScreenTest {

  @get:Rule val compose = createComposeRule()

  @Test fun `reactive restricted settings flow works on resume when AppOps is unreadable and never shows Skip for now`() {
    var status by mutableStateOf(
      OnboardingStatus(
        english = true,
        restricted = RestrictedState.UNKNOWN,
        accessibilityOn = false,
        notificationsOn = false,
        batteryExcluded = false,
        usageAccessOn = false,
        adminOn = false,
        resumeTick = 1,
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
            requestUsageAccess = { calls += "usage" },
            requestAdmin = { calls += "admin" },
            onFinish = { d, b -> finished = d to b },
          ),
        )
      }
    }

    // 1. Welcome
    compose.onNodeWithText("Put a pause between you and everything that steals your time").assertExists()
    compose.onNodeWithContentDescription("Back").assertDoesNotExist()
    compose.onNodeWithText("Get started").performClick()

    // 2. Feature overview
    compose.onNodeWithText(
      "With HaltNow, you can block apps and websites, including Instagram Reels and YouTube Shorts. Set daily limits and schedule blocks by time or place.",
    ).assertExists()
    compose.onNodeWithContentDescription("Back").assertExists()
    compose.onNodeWithText("Next").performClick()

    // 3. Language screen is skipped for English -> 4. Permissions overview (must NOT list permissions)
    compose.onNodeWithText("English required").assertDoesNotExist()
    compose.onNodeWithText("A few essential permissions").assertExists()
    compose.onNodeWithText("Accessibility", substring = true).assertDoesNotExist()
    compose.onNodeWithText("Notifications", substring = true).assertDoesNotExist()
    compose.onNodeWithText("Battery", substring = true).assertDoesNotExist()
    compose.onNodeWithText("Next").performClick()

    // 5. Accessibility (no separate Restricted step before it; no Skip for now; Back goes to previous step)
    compose.onNodeWithText("Turn on Accessibility").assertExists()
    compose.onNodeWithText("Controlled by Restricted Setting", substring = true).assertExists()
    compose.onNodeWithText("Skip for now").assertDoesNotExist()
    compose.onNodeWithContentDescription("Back").assertExists()
    compose.onNodeWithText("Open Accessibility").performClick()
    assertEquals(listOf("a11y"), calls)

    // User returned from Accessibility after Android showed "App was denied access" (AppOps still UNKNOWN on Android 14+).
    status = status.copy(resumeTick = status.resumeTick + 1)
    compose.onNodeWithText("Allow restricted settings").assertExists()
    compose.onNodeWithText("Skip for now").assertDoesNotExist()

    // Back from Allow restricted settings returns to Turn on Accessibility.
    compose.onNodeWithContentDescription("Back").performClick()
    compose.onNodeWithText("Turn on Accessibility").assertExists()

    // Tapping Open Accessibility again and returning switches back to Allow restricted settings.
    compose.onNodeWithText("Open Accessibility").performClick()
    status = status.copy(resumeTick = status.resumeTick + 1)
    compose.onNodeWithText("Allow restricted settings").assertExists()
    compose.onNodeWithText("Open App info").performClick()
    assertEquals(listOf("a11y", "a11y", "app_info"), calls)

    // User returned from App info after allowing restricted settings -> switches back to Turn on Accessibility (clean 2 steps).
    status = status.copy(resumeTick = status.resumeTick + 1)
    compose.onNodeWithText("Turn on Accessibility").assertExists()
    compose.onNodeWithText("Controlled by Restricted Setting", substring = true).assertDoesNotExist()

    // User turns Accessibility on -> automatically advances to Notifications.
    status = status.copy(accessibilityOn = true, resumeTick = status.resumeTick + 1)
    compose.onNodeWithText("Dumbphone mode countdowns", substring = true).assertExists()
    compose.onNodeWithText("Read, reply", substring = true).assertDoesNotExist()
    compose.onNodeWithText("Skip for now").assertDoesNotExist()

    // Tapping Back from Notifications returns to Accessibility without bouncing forward.
    compose.onNodeWithContentDescription("Back").performClick()
    compose.onNodeWithText("Turn on Accessibility").assertExists()
    compose.onNodeWithText("Accessibility is on").assertExists()
    compose.onNodeWithText("Next").performClick()

    // 6. Notifications: must grant to advance.
    compose.onAllNodesWithText("Allow notifications")[1].performClick()
    assertTrue("notif" in calls)
    status = status.copy(notificationsOn = true)
    compose.onNodeWithText("Notifications are allowed").assertExists()
    compose.onNodeWithText("Next").performClick()

    // 7. Battery: no Skip for now; must grant to advance.
    compose.onNodeWithText("Android may limit background apps", substring = true).assertExists()
    compose.onNodeWithText("Skip for now").assertDoesNotExist()
    compose.onAllNodesWithText("Exclude from battery optimization")[1].performClick()
    assertTrue("battery" in calls)
    status = status.copy(batteryExcluded = true)
    compose.onNodeWithText("Excluded from battery optimization").assertExists()
    compose.onNodeWithText("Next").performClick()

    // 8. Usage access: no Skip for now; must grant to advance.
    compose.onNodeWithText("Allow usage access").assertExists()
    compose.onNodeWithText("Skip for now").assertDoesNotExist()
    compose.onNodeWithText("Open usage access").performClick()
    assertTrue("usage" in calls)
    status = status.copy(usageAccessOn = true)
    compose.onNodeWithText("Usage access is allowed").assertExists()
    compose.onNodeWithText("Next").performClick()

    // 9. Time Delay (clearly states it is NOT a timer)
    compose.onNodeWithText("the delay is not a timer!", substring = true).assertExists()
    compose.onNodeWithText("Next").performClick()

    // 10. Recap: if a permission was revoked before recap, Fix still works and updates live.
    status = status.copy(batteryExcluded = false)
    compose.onNodeWithText("Setup summary").assertExists()
    compose.onAllNodesWithText("Fix").assertCountEquals(1)
    compose.onAllNodesWithText("Fix")[0].performScrollTo().performClick()
    status = status.copy(batteryExcluded = true)
    compose.onAllNodesWithText("Fix").assertCountEquals(0)
    compose.onNodeWithText("Next").performClick()

    // 11. Prevent bypasses mode
    compose.onNodeWithText("When on, Prevent bypasses mode stops you from trying to bypass HaltNow's protections.").assertExists()
    compose.onNodeWithText("Finish").performClick()
    assertEquals(30L to false, finished)
  }

  @Test fun `direct AppOps denied and allowed transitions still drive restricted sub-step`() {
    var status by mutableStateOf(
      OnboardingStatus(
        english = true,
        restricted = RestrictedState.UNKNOWN,
        accessibilityOn = false,
        notificationsOn = false,
        batteryExcluded = false,
        usageAccessOn = false,
        adminOn = false,
      ),
    )

    compose.setContent {
      HaltNowTheme {
        OnboardingContent(
          status = status,
          actions = OnboardingActions(
            openLanguageSettings = {},
            openAppInfo = {},
            openAccessibility = {},
            requestNotifications = {},
            requestBattery = {},
            requestUsageAccess = {},
            requestAdmin = {},
            onFinish = { _, _ -> },
          ),
        )
      }
    }

    compose.onNodeWithText("Get started").performClick()
    compose.onNodeWithText("Next").performClick()
    compose.onNodeWithText("Next").performClick()

    status = status.copy(restricted = RestrictedState.DENIED)
    compose.onNodeWithText("Allow restricted settings").assertExists()

    status = status.copy(restricted = RestrictedState.ALLOWED)
    compose.onNodeWithText("Turn on Accessibility").assertExists()
    compose.onNodeWithText("Restricted settings are allowed").assertExists()
  }

  @Test fun `non-English language blocks onboarding and mid-onboarding switch returns to Language screen`() {
    var status by mutableStateOf(
      OnboardingStatus(
        english = false,
        restricted = RestrictedState.UNKNOWN,
        accessibilityOn = false,
        notificationsOn = false,
        batteryExcluded = false,
        usageAccessOn = false,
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
            requestUsageAccess = {},
            requestAdmin = {},
            onFinish = { _, _ -> },
          ),
        )
      }
    }

    compose.onNodeWithText("Get started").performClick()
    compose.onNodeWithText("Next").performClick()

    // Blocked on Language screen: no Next or Skip button (Back returns to Features).
    compose.onNodeWithText("English required").assertExists()
    compose.onNodeWithText("HaltNow only works while your phone is set to English", substring = true).assertExists()
    compose.onNodeWithText("Next").assertDoesNotExist()
    compose.onNodeWithText("Skip for now").assertDoesNotExist()
    compose.onNodeWithContentDescription("Back").assertExists()
    compose.onNodeWithText("Open language settings").performClick()
    assertEquals(1, openedLang)

    // User switches to English -> automatically advances to Permissions overview.
    status = status.copy(english = true)
    compose.onNodeWithText("A few essential permissions").assertExists()
    compose.onNodeWithText("Next").performClick()
    compose.onNodeWithText("Turn on Accessibility").assertExists()

    // User switches language away from English mid-onboarding -> returned to Language screen & blocked.
    status = status.copy(english = false)
    compose.onNodeWithText("English required").assertExists()
    compose.onNodeWithText("Next").assertDoesNotExist()
  }

  @Test fun `recap disables Next until all required permissions are granted`() {
    var status by mutableStateOf(
      OnboardingStatus(
        english = true,
        restricted = RestrictedState.ALLOWED,
        accessibilityOn = true,
        notificationsOn = true,
        batteryExcluded = true,
        usageAccessOn = true,
        adminOn = false,
      ),
    )

    compose.setContent {
      HaltNowTheme {
        OnboardingContent(
          status = status,
          actions = OnboardingActions(
            openLanguageSettings = {},
            openAppInfo = {},
            openAccessibility = {},
            requestNotifications = {},
            requestBattery = {},
            requestUsageAccess = {},
            requestAdmin = {},
            onFinish = { _, _ -> },
          ),
        )
      }
    }

    // Advance Welcome -> Features -> Permissions -> Accessibility -> Notifications -> Battery -> Usage access -> Delay -> Recap.
    compose.onNodeWithText("Get started").performClick()
    repeat(7) { compose.onNodeWithText("Next").performClick() }
    compose.onNodeWithText("Setup summary").assertExists()
    compose.onNodeWithText("Next").assertIsEnabled()

    // Revoking a required permission disables Next until fixed.
    status = status.copy(batteryExcluded = false)
    compose.onNodeWithText("Next").assertIsNotEnabled()
    compose.onNodeWithText("Fix").assertExists()

    // Re-granting enables Next again.
    status = status.copy(batteryExcluded = true)
    compose.onNodeWithText("Next").assertIsEnabled()

    // Usage access is required too.
    status = status.copy(usageAccessOn = false)
    compose.onNodeWithText("Next").assertIsNotEnabled()
    status = status.copy(usageAccessOn = true)
    compose.onNodeWithText("Next").assertIsEnabled()
  }
}
