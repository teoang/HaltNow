package io.github.teoang.haltnow.ui

import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.test.core.app.ApplicationProvider
import io.github.teoang.haltnow.HaltNowApp
import io.github.teoang.haltnow.core.AppState
import io.github.teoang.haltnow.core.DndKey
import io.github.teoang.haltnow.core.PendingChange
import io.github.teoang.haltnow.core.Profile
import io.github.teoang.haltnow.core.ProfileOption
import io.github.teoang.haltnow.core.ProfileOptions
import io.github.teoang.haltnow.core.SetDnd
import io.github.teoang.haltnow.core.SetEmergencyModeEnabled
import io.github.teoang.haltnow.core.SetEnabled
import io.github.teoang.haltnow.core.SetLessPreciseLocation
import io.github.teoang.haltnow.core.SetOption
import io.github.teoang.haltnow.core.SetPreventBypasses
import io.github.teoang.haltnow.core.SetUpdatesWait
import io.github.teoang.haltnow.core.SetVacation
import io.github.teoang.haltnow.core.Settings
import io.github.teoang.haltnow.core.Pause
import io.github.teoang.haltnow.core.withDnd
import io.github.teoang.haltnow.ui.home.HomeScreen
import io.github.teoang.haltnow.ui.profile.DndDisplayEditor
import io.github.teoang.haltnow.ui.profile.ProfileScreen
import io.github.teoang.haltnow.ui.settings.SettingsPageScreen
import io.github.teoang.haltnow.ui.settings.SettingsScreen
import io.github.teoang.haltnow.ui.theme.HaltNowTheme
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Every switch that triggers a Time Delay must behave consistently: stay in its actual current
 * state and become disabled (greyed out) until the pending change applies or is cancelled.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w411dp-h915dp")
class PendingSwitchesTest {

  @get:Rule val compose = createComposeRule()

  private val store = ViewModelStore()
  private val app get() = ApplicationProvider.getApplicationContext<HaltNowApp>()

  @After fun tearDown() {
    store.clear()
    app.repository.replace(AppState())
  }

  private fun vm(): MainViewModel = ViewModelProvider(
    store,
    ViewModelProvider.AndroidViewModelFactory(app),
  )[MainViewModel::class.java]

  /** Finds the toggleable Switch vertically aligned with the row titled [rowTitle]. */
  private fun switchForRow(rowTitle: String): SemanticsNodeInteraction {
    val label = compose.onAllNodesWithText(rowTitle).fetchSemanticsNodes().last()
    val labelCenterY = (label.boundsInRoot.top + label.boundsInRoot.bottom) / 2f
    val switches = compose.onAllNodes(isToggleable()).fetchSemanticsNodes()
    val idx = switches.indices.minBy { i ->
      val b = switches[i].boundsInRoot
      kotlin.math.abs((b.top + b.bottom) / 2f - labelCenterY)
    }
    return compose.onAllNodes(isToggleable())[idx]
  }

  @Test fun `settings switches stay in their current state and disable while waiting for delay`() {
    val now = app.repository.now()
    val later = now + 3_600_000L
    app.repository.replace(
      AppState(
        settings = Settings(
          delaySeconds = 3600,
          preventBypasses = true,
          lessPreciseLocation = false,
          updatesWaitForDelay = true,
          emergencyModeEnabled = false,
          onboardingDone = true,
        ),
        pending = listOf(
          PendingChange("2", SetPreventBypasses(false), now, later),
          PendingChange("3", SetVacation(Pause(now, later + 3_600_000L)), now, later),
          PendingChange("4", SetLessPreciseLocation(true), now, later),
          PendingChange("5", SetUpdatesWait(false), now, later),
          PendingChange("6", SetEmergencyModeEnabled(true), now, later),
        ),
      ),
    )

    val viewModel = vm()
    val page = mutableStateOf<SettingsPage?>(null)
    compose.setContent {
      HaltNowTheme {
        val p = page.value
        if (p == null) SettingsScreen(vm = viewModel, navigate = {}, onBack = {})
        else SettingsPageScreen(viewModel, p, onBack = {})
      }
    }

    compose.waitForIdle()
    compose.onNodeWithText("Strict mode").performScrollTo()
    switchForRow("Strict mode").assertIsOn().assertIsNotEnabled()

    compose.onNodeWithText("Vacation mode").performScrollTo()
    switchForRow("Vacation mode").assertIsOff().assertIsNotEnabled()

    page.value = SettingsPage.PRIVACY
    compose.waitForIdle()
    compose.onNodeWithText("Privacy-preserving location").performScrollTo()
    switchForRow("Privacy-preserving location").assertIsOff().assertIsNotEnabled()

    page.value = SettingsPage.UPDATES
    compose.waitForIdle()
    compose.onNodeWithText("Updates wait for the time delay").performScrollTo()
    switchForRow("Updates wait for the time delay").assertIsOn().assertIsNotEnabled()

    page.value = SettingsPage.EMERGENCY
    compose.waitForIdle()
    switchForRow("Emergency mode").assertIsOff().assertIsNotEnabled()

    page.value = null
    compose.waitForIdle()
    // Cancelling Strict mode's pending change re-enables its switch immediately.
    viewModel.cancel("2")
    compose.waitForIdle()
    compose.onNodeWithText("Strict mode").performScrollTo()
    switchForRow("Strict mode").assertIsOn().assertIsEnabled()
  }

  @Test fun `home profile switch stays on and disables while turning off waits for delay`() {
    val work = Profile(id = "work", name = "Work", enabled = true, alwaysOn = true)
    app.repository.replace(
      AppState(
        settings = Settings(delaySeconds = 3600, onboardingDone = true),
        profiles = listOf(work),
      ),
    )

    val viewModel = vm()
    compose.setContent {
      HaltNowTheme {
        HomeScreen(vm = viewModel, navigate = {})
      }
    }

    compose.onNode(hasScrollAction()).performScrollToNode(hasText("Work"))
    switchForRow("Work").assertIsOn().assertIsEnabled()
    switchForRow("Work").performClick()
    compose.waitForIdle()

    val pending = app.repository.state.value.pendingOn("p/work/enabled")
    assertEquals(SetEnabled("work", false), pending?.change)
    switchForRow("Work").assertIsOn().assertIsNotEnabled()

    // Cancelling re-enables the switch (swipe to the bottom so the FAB doesn't cover Cancel).
    compose.onNode(hasScrollAction()).performTouchInput { swipeUp() }
    compose.onNodeWithText("Cancel").performClick()
    compose.waitForIdle()
    assertNull(app.repository.state.value.pendingOn("p/work/enabled"))
    switchForRow("Work").assertIsOn().assertIsEnabled()
  }

  @Test fun `profile option and DND display switches stay on and disable while waiting for delay`() {
    val work = Profile(
      id = "work",
      name = "Work",
      enabled = true,
      alwaysOn = true,
      options = ProfileOptions(
        hideNotifications = true,
        doNotDisturb = true,
      ).withDnd(DndKey.DARK_THEME, 1),
    )
    app.repository.replace(
      AppState(
        settings = Settings(delaySeconds = 3600, onboardingDone = true),
        profiles = listOf(work),
      ),
    )

    val viewModel = vm()
    compose.setContent {
      HaltNowTheme {
        ProfileScreen(vm = viewModel, id = "work", onBack = {})
      }
    }

    // Open Apps -> turn off Hide notifications.
    compose.onNodeWithText("Apps").performScrollTo().performClick()
    compose.waitForIdle()

    compose.onNodeWithText("Hide notifications from blocked apps").performScrollTo()
    switchForRow("Hide notifications from blocked apps").assertIsOn().assertIsEnabled()
    switchForRow("Hide notifications from blocked apps").performClick()
    compose.waitForIdle()

    assertEquals(
      SetOption("work", ProfileOption.HIDE_NOTIFICATIONS, false),
      app.repository.state.value.pendingOn("p/work/option/HIDE_NOTIFICATIONS")?.change,
    )
    switchForRow("Hide notifications from blocked apps").assertIsOn().assertIsNotEnabled()
    // Tapping the row text while pending must not cancel or re-trigger the change.
    compose.onNodeWithText("Hide notifications from blocked apps").performClick()
    compose.waitForIdle()
    assertEquals(
      SetOption("work", ProfileOption.HIDE_NOTIFICATIONS, false),
      app.repository.state.value.pendingOn("p/work/option/HIDE_NOTIFICATIONS")?.change,
    )

    // Back, then open Do Not Disturb -> turn off Enable dark theme.
    compose.onNodeWithContentDescription("Back").performClick()
    compose.waitForIdle()
    compose.onNodeWithText("Do Not Disturb").performScrollTo().performClick()
    compose.waitForIdle()

    compose.onNodeWithText("Enable dark theme").performScrollTo()
    switchForRow("Enable dark theme").assertIsOn().assertIsEnabled()
    switchForRow("Enable dark theme").performClick()
    compose.waitForIdle()

    assertEquals(
      SetDnd("work", DndKey.DARK_THEME, 0),
      app.repository.state.value.pendingOn("p/work/dnd/DARK_THEME")?.change,
    )
    switchForRow("Enable dark theme").assertIsOn().assertIsNotEnabled()
    // Tapping the row text while pending must not cancel or re-trigger the change.
    compose.onNodeWithText("Enable dark theme").performScrollTo().performClick()
    compose.waitForIdle()
    assertEquals(
      SetDnd("work", DndKey.DARK_THEME, 0),
      app.repository.state.value.pendingOn("p/work/dnd/DARK_THEME")?.change,
    )

    // Cancelling via the Cancel button re-enables Enable dark theme.
    compose.onNodeWithText("Done").assertDoesNotExist()
    compose.onNodeWithText("Unless all notifications", substring = true).performScrollTo()
    compose.onNodeWithText("Cancel").performClick()
    compose.waitForIdle()
    assertNull(app.repository.state.value.pendingOn("p/work/dnd/DARK_THEME"))
    switchForRow("Enable dark theme").assertIsOn().assertIsEnabled()

    // Turning on Allow all notifications loosens and waits for the delay.
    compose.onNodeWithText("Allow all notifications").performScrollTo()
    switchForRow("Allow all notifications").assertIsOff().assertIsEnabled()
    switchForRow("Allow all notifications").performClick()
    compose.waitForIdle()
    assertEquals(
      SetDnd("work", DndKey.ALLOW_ALL_NOTIFICATIONS, 1),
      app.repository.state.value.pendingOn("p/work/dnd/ALLOW_ALL_NOTIFICATIONS")?.change,
    )
    switchForRow("Allow all notifications").assertIsOff().assertIsNotEnabled()
  }

  @Test fun `DndDisplayEditor disables row click and switch when field is pending`() {
    var changes = 0
    val p = Profile(
      id = "p",
      name = "Work",
      options = ProfileOptions(doNotDisturb = true).withDnd(DndKey.DARK_THEME, 1),
    )
    compose.setContent {
      HaltNowTheme {
        DndDisplayEditor(
          profile = p,
          onChange = { changes++ },
          isPending = { it == "p/p/dnd/DARK_THEME" },
        )
      }
    }
    switchForRow("Enable dark theme").assertIsOn().assertIsNotEnabled()
    compose.onNodeWithText("Enable dark theme").performClick()
    assertEquals(0, changes)
  }
}
