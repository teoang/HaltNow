package io.github.teoang.haltnow.ui.home

import android.Manifest
import android.provider.Settings
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import io.github.teoang.haltnow.core.Permission
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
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
    compose.onNodeWithText("HaltNow isn't running").assertExists()
    compose.onNodeWithText(" and tap HaltNow.", substring = true).assertExists()
    compose.onNodeWithText("Turn HaltNow off and back on.").assertExists()
    compose.onNodeWithText("Location isn't set to Allow all the time").assertExists()
    val buttons = compose.onAllNodes(hasClickAction())
    assertEquals(2, buttons.fetchSemanticsNodes().size)
    buttons[1].performClick()
    buttons[0].performClick()
    assertEquals(listOf(Permission.LOCATION, Permission.ACCESSIBILITY), fixed)
  }

  @Test
  fun `enabled accessibility service gets short rebind grace before reporting unhealthy`() {
    val grace = io.github.teoang.haltnow.guard.GuardService.REBIND_GRACE_MS
    assertTrue(io.github.teoang.haltnow.guard.GuardService.isHealthy(enabled = true, running = true, elapsedSinceStopMs = grace + 5_000))
    assertTrue(io.github.teoang.haltnow.guard.GuardService.isHealthy(enabled = true, running = false, elapsedSinceStopMs = 0))
    assertTrue(io.github.teoang.haltnow.guard.GuardService.isHealthy(enabled = true, running = false, elapsedSinceStopMs = grace - 1))
    assertFalse(io.github.teoang.haltnow.guard.GuardService.isHealthy(enabled = true, running = false, elapsedSinceStopMs = grace))
    assertFalse(io.github.teoang.haltnow.guard.GuardService.isHealthy(enabled = false, running = false, elapsedSinceStopMs = 0))
    assertFalse(io.github.teoang.haltnow.guard.GuardService.isHealthy(enabled = false, running = true, elapsedSinceStopMs = 0))
  }

  @Test
  fun `opens Location settings only when Android suppresses a denied location request`() {
    val fine = Manifest.permission.ACCESS_FINE_LOCATION
    val bg = Manifest.permission.ACCESS_BACKGROUND_LOCATION

    assertFalse(shouldOpenLocationSettings(fine, granted = true, rationaleBefore = false, rationaleAfter = false, elapsedMs = 50))
    // 1st foreground denial: dialog shown, rationaleAfter flips to true.
    assertFalse(shouldOpenLocationSettings(fine, granted = false, rationaleBefore = false, rationaleAfter = true, elapsedMs = 1500))
    // 2nd foreground denial: dialog shown (rationaleBefore was true), now marked USER_FIXED.
    assertFalse(shouldOpenLocationSettings(fine, granted = false, rationaleBefore = true, rationaleAfter = false, elapsedMs = 1500))
    // 3rd foreground attempt (USER_FIXED): suppressed, both rationales false -> open Location settings.
    assertTrue(shouldOpenLocationSettings(fine, granted = false, rationaleBefore = false, rationaleAfter = false, elapsedMs = 80))

    // Background location: user opened Settings and backed out without granting -> do not re-open.
    assertFalse(shouldOpenLocationSettings(bg, granted = false, rationaleBefore = false, rationaleAfter = false, elapsedMs = 2000))
    // Background location USER_FIXED: auto-denied immediately -> open Location settings.
    assertTrue(shouldOpenLocationSettings(bg, granted = false, rationaleBefore = false, rationaleAfter = false, elapsedMs = 80))
  }

  @Test
  fun `opens Notification settings only when Android suppresses the permission prompt`() {
    assertFalse(shouldOpenPermissionSettings(granted = true, rationaleBefore = false, rationaleAfter = false))
    // 1st active denial: system dialog was shown, rationaleAfter flips to true -> stay in app.
    assertFalse(shouldOpenPermissionSettings(granted = false, rationaleBefore = false, rationaleAfter = true))
    // 2nd active denial: dialog was shown (rationaleBefore was true), now USER_FIXED -> stay in app.
    assertFalse(shouldOpenPermissionSettings(granted = false, rationaleBefore = true, rationaleAfter = false))
    // 3rd attempt (USER_FIXED): dialog suppressed, both rationales false -> open Notification settings.
    assertTrue(shouldOpenPermissionSettings(granted = false, rationaleBefore = false, rationaleAfter = false))
  }

  @Test
  fun `locationSettingsIntent targets Settings Location screen`() {
    assertEquals(
      Settings.ACTION_LOCATION_SOURCE_SETTINGS,
      io.github.teoang.haltnow.guard.PermissionIntents.locationSettingsIntent().action,
    )
  }

  @Test
  fun `ScrollToTopWhenShown brings newly inserted top banner into view`() {
    var showBanner by mutableStateOf(false)
    lateinit var listState: LazyGridState
    compose.setContent {
      listState = rememberLazyGridState()
      ScrollToTopWhenShown(showBanner, listState)
      LazyVerticalGrid(GridCells.Fixed(1), state = listState, modifier = Modifier.height(200.dp)) {
        if (showBanner) item("missing") { Text("Missing", modifier = Modifier.height(120.dp)) }
        item("setup") { Text("Setup", modifier = Modifier.height(120.dp)) }
        item("quick") { Text("Quick", modifier = Modifier.height(120.dp)) }
      }
    }
    compose.waitForIdle()
    assertEquals(0, listState.firstVisibleItemIndex)

    showBanner = true
    compose.waitForIdle()
    assertEquals(0, listState.firstVisibleItemIndex)
    compose.onNodeWithText("Missing").assertExists()
  }
}
