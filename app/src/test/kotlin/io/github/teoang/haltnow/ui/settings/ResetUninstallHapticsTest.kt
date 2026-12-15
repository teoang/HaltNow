package io.github.teoang.haltnow.ui.settings

import android.view.HapticFeedbackConstants
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.test.core.app.ApplicationProvider
import io.github.teoang.haltnow.HaltNowApp
import io.github.teoang.haltnow.core.AppState
import io.github.teoang.haltnow.core.Settings
import io.github.teoang.haltnow.ui.MainViewModel
import io.github.teoang.haltnow.ui.theme.HaltNowTheme
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w411dp-h915dp")
class ResetUninstallHapticsTest {

  @get:Rule val compose = createComposeRule()

  private val store = ViewModelStore()
  private val app get() = ApplicationProvider.getApplicationContext<HaltNowApp>()

  @After fun tearDown() {
    store.clear()
    app.repository.replace(AppState())
  }

  private fun mount(preventBypasses: Boolean, haptics: MutableList<Int>) {
    app.repository.replace(
      AppState(settings = Settings(preventBypasses = preventBypasses, onboardingDone = true)),
    )
    val vm = ViewModelProvider(
      store,
      ViewModelProvider.AndroidViewModelFactory(app),
    )[MainViewModel::class.java]
    compose.setContent {
      HaltNowTheme {
        SettingsScreen(vm = vm, navigate = {}, onBack = {}, onHaptic = { haptics += it })
      }
    }
  }

  @Test fun `tapping Reset HaltNow while Prevent bypasses mode is on plays REJECT haptic`() {
    val haptics = mutableListOf<Int>()
    mount(preventBypasses = true, haptics = haptics)

    compose.onNodeWithText("Reset HaltNow").performScrollTo().performClick()

    assertEquals(listOf(HapticFeedbackConstants.REJECT), haptics)
  }

  @Test fun `tapping Uninstall HaltNow while Prevent bypasses mode is on plays REJECT haptic`() {
    val haptics = mutableListOf<Int>()
    mount(preventBypasses = true, haptics = haptics)

    compose.onNodeWithText("Uninstall HaltNow").performScrollTo().performClick()

    assertEquals(listOf(HapticFeedbackConstants.REJECT), haptics)
  }

  @Test fun `Reset HaltNow plays no haptic to open sheet and CONFIRM when confirmed`() {
    val haptics = mutableListOf<Int>()
    mount(preventBypasses = false, haptics = haptics)

    compose.onNodeWithText("Reset HaltNow").performScrollTo().performClick()
    compose.onNodeWithText("Reset HaltNow?").assertExists()
    assertTrue("Opening confirmation sheet should not vibrate", haptics.isEmpty())

    compose.onAllNodesWithText("Reset HaltNow").onLast().performClick()
    assertEquals(listOf(HapticFeedbackConstants.CONFIRM), haptics)
  }

  @Test fun `tapping Uninstall HaltNow while Prevent bypasses mode is off plays no haptic`() {
    val haptics = mutableListOf<Int>()
    mount(preventBypasses = false, haptics = haptics)

    compose.onNodeWithText("Uninstall HaltNow").performScrollTo().performClick()

    assertTrue(haptics.isEmpty())
  }
}
