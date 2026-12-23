package io.github.teoang.haltnow.guard

import android.content.res.Configuration
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import io.github.teoang.haltnow.core.BlockReason
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** #72 (protected screen message), #74 (5s auto-confirm countdown), and #77 (Emergency Mode action). */
@RunWith(RobolectricTestRunner::class)
class BlockScreenTest {

  @get:Rule val compose = createComposeRule()

  @Test fun `#72 and #74 protected banner shows new text and auto-confirms after 5 seconds`() {
    var closed = 0
    compose.mainClock.autoAdvance = false
    compose.setContent {
      BannerScreen(Banner.Protected, onClose = { closed++ }, onOpenProfile = {})
    }
    compose.mainClock.advanceTimeByFrame()
    compose.onNodeWithText("I'm sorry, Dave. I'm afraid I can't do that. It could interfere with HaltNow.\n\nIf you need to change any HaltNow settings, open the app.")
      .assertExists()
    compose.onNodeWithText("OK (5)").assertExists()

    compose.mainClock.advanceTimeBy(1_000)
    compose.onNodeWithText("OK (4)").assertExists()
    assertEquals(0, closed)

    compose.mainClock.advanceTimeBy(4_000)
    assertEquals(1, closed)
  }

  @Test fun `#74 blocked banner counts down and tapping OK dismisses immediately`() {
    var closed = 0
    val b = Banner.Blocked("Instagram", BlockReason(BlockReason.Kind.LISTED_APP, "work", "Work"))
    compose.mainClock.autoAdvance = false
    compose.setContent {
      BannerScreen(b, onClose = { closed++ }, onOpenProfile = {})
    }
    compose.mainClock.advanceTimeByFrame()
    compose.onNodeWithText("OK (5)").assertExists()
    compose.onNodeWithText("OK (5)").performClick()
    assertEquals(1, closed)
  }

  @Test fun `turning the phone does not restart the countdown`() {
    var closed = 0
    var turned by mutableStateOf(false)
    compose.mainClock.autoAdvance = false
    compose.setContent {
      val upright = LocalConfiguration.current
      val sideways = Configuration(upright).apply { screenWidthDp = 900; screenHeightDp = 400 }
      CompositionLocalProvider(LocalConfiguration provides if (turned) sideways else upright) {
        BannerScreen(Banner.Protected, onClose = { closed++ }, onOpenProfile = {})
      }
    }
    compose.mainClock.advanceTimeByFrame()
    compose.mainClock.advanceTimeBy(2_000)
    compose.onNodeWithText("OK (3)").assertExists()
    turned = true
    compose.mainClock.advanceTimeByFrame()
    compose.mainClock.advanceTimeByFrame()
    compose.onNodeWithText("OK (3)").assertExists()
    compose.mainClock.advanceTimeBy(3_000)
    assertEquals(1, closed)
  }

  @Test fun `#74 pinned banner has no OK button and does not auto-confirm`() {
    var closed = 0
    val b = Banner.Blocked("Instagram", BlockReason(BlockReason.Kind.LISTED_APP, "work", "Work"), pinned = true)
    compose.mainClock.autoAdvance = false
    compose.setContent {
      BannerScreen(b, onClose = { closed++ }, onOpenProfile = {})
    }
    compose.mainClock.advanceTimeByFrame()
    compose.onNodeWithText("OK (5)").assertDoesNotExist()
    compose.mainClock.advanceTimeBy(6_000)
    assertEquals(0, closed)
  }

  @Test fun `#77 blocked banner shows Emergency Mode button when enabled and triggers activation`() {
    var activated = 0
    val b = Banner.Blocked("Instagram", BlockReason(BlockReason.Kind.LISTED_APP, "work", "Work"))
    compose.setContent {
      BannerScreen(
        b,
        onClose = {},
        onOpenProfile = {},
        autoConfirmSeconds = 0,
        emergency = EmergencyBannerAction(cooldownLeftMs = 0L, onActivate = { activated++ }),
      )
    }
    compose.onNodeWithText("Emergency mode").assertIsEnabled().performClick()
    assertEquals(1, activated)
  }

  @Test fun `#77 Emergency Mode button stays visible but disabled with remaining cooldown`() {
    var activated = 0
    val b = Banner.Blocked("Instagram", BlockReason(BlockReason.Kind.LISTED_APP, "work", "Work"))
    compose.setContent {
      BannerScreen(
        b,
        onClose = {},
        onOpenProfile = {},
        autoConfirmSeconds = 0,
        emergency = EmergencyBannerAction(
          cooldownLeftMs = 2 * 3_600_000L,
          onActivate = { activated++ },
        ),
      )
    }
    compose.onNodeWithText("Emergency mode · 2 h left").assertIsNotEnabled()
    assertEquals(0, activated)
  }
}
