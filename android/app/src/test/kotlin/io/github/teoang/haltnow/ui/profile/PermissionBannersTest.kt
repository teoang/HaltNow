package io.github.teoang.haltnow.ui.profile

import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import io.github.teoang.haltnow.core.LocationAccess
import io.github.teoang.haltnow.core.Place
import io.github.teoang.haltnow.core.Profile
import io.github.teoang.haltnow.core.ProfileOptions
import io.github.teoang.haltnow.ui.theme.HaltNowTheme
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** Verifies PlacesEditor and OptionsEditor reuse the same MissingPermissionsCard banner as Home. */
@RunWith(RobolectricTestRunner::class)
class PermissionBannersTest {

  @get:Rule val compose = createComposeRule()

  private val samplePlace = Place(label = "Home", latitude = 45.0, longitude = 9.0, radiusMeters = 100, id = "home")

  @Test fun `PlacesEditor shows unified location banner when places exist without Allow all the time`() {
    val withPlace = Profile(id = "p1", name = "Work", places = listOf(samplePlace))
    compose.setContent {
      HaltNowTheme {
        PlacesEditor(
          profile = withPlace,
          saved = emptyList(),
          onChange = {},
          hasLocationAccess = { LocationAccess.WHILE_IN_USE },
        )
      }
    }

    compose.onNodeWithText("HaltNow is missing permissions").assertExists()
    compose.onNodeWithText("Location isn't set to Allow all the time").assertExists()
    compose.onNodeWithText("Fix").assertExists()
  }

  @Test fun `PlacesEditor hides location banner when Allow all the time is granted`() {
    val withPlace = Profile(id = "p1", name = "Work", places = listOf(samplePlace))
    compose.setContent {
      HaltNowTheme {
        PlacesEditor(
          profile = withPlace,
          saved = emptyList(),
          onChange = {},
          hasLocationAccess = { LocationAccess.ALWAYS },
        )
      }
    }

    compose.onNodeWithText("Location isn't set to Allow all the time").assertDoesNotExist()
  }

  @Test fun `OptionsEditor shows unified notification access banner at the top when needed and missing`() {
    val withHide = Profile(id = "p1", name = "Work", options = ProfileOptions(hideNotifications = true))
    compose.setContent {
      HaltNowTheme {
        OptionsEditor(
          profile = withHide,
          onChange = {},
          hasNotificationAccess = { false },
        )
      }
    }

    val bannerTop = compose.onNodeWithText("HaltNow is missing permissions").getUnclippedBoundsInRoot().top
    val optionsTop = compose.onNodeWithText("Hide notifications from blocked apps").getUnclippedBoundsInRoot().top
    assertTrue("Expected permission banner ($bannerTop) above the options ($optionsTop)", bannerTop < optionsTop)
    compose.onNodeWithText("Notification access is off").assertExists()
    compose.onNodeWithText("Fix").assertExists()
  }

  @Test fun `OptionsEditor hides notification access banner when granted or not needed`() {
    val withHide = Profile(id = "p1", name = "Work", options = ProfileOptions(hideNotifications = true))
    compose.setContent {
      HaltNowTheme {
        OptionsEditor(
          profile = withHide,
          onChange = {},
          hasNotificationAccess = { true },
        )
      }
    }

    compose.onNodeWithText("Notification access is off").assertDoesNotExist()
  }
}
