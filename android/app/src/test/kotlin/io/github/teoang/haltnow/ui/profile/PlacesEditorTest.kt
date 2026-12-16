package io.github.teoang.haltnow.ui.profile

import android.Manifest
import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import io.github.teoang.haltnow.core.Place
import io.github.teoang.haltnow.core.PlaceMode
import io.github.teoang.haltnow.core.Profile
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf

/** #24: a profile has several places, each removable on its own, and saved ones can be reused. */
@RunWith(RobolectricTestRunner::class)
class PlacesEditorTest {

  @get:Rule val compose = createComposeRule()

  private val office = Place("Office", 45.0, 9.0, 150, id = "place-office")
  private val gym = Place("Gym", 45.2, 9.2, 100, id = "place-gym")
  private val home = Place("Home", 45.4, 9.4, 200, id = "place-home")

  @Before fun allowLocation() {
    shadowOf(ApplicationProvider.getApplicationContext<Application>()).grantPermissions(
      Manifest.permission.ACCESS_FINE_LOCATION,
      Manifest.permission.ACCESS_COARSE_LOCATION,
      Manifest.permission.ACCESS_BACKGROUND_LOCATION,
    )
  }

  private fun show(start: Profile, saved: List<Place>): () -> Profile {
    var profile by mutableStateOf(start)
    compose.setContent { PlacesEditor(profile, saved, { profile = it }) }
    return { profile }
  }

  @Test fun `removing one place keeps the others`() {
    val profile = show(Profile("p", "P", places = listOf(office, gym)), saved = listOf(office, gym))
    compose.onNodeWithContentDescription("Remove Gym").performClick()
    assertEquals(listOf(office), profile().places)
  }

  @Test fun `a place saved in another profile can be added with same identity, and the mode applies to all places`() {
    val profile = show(Profile("p", "P", places = listOf(office)), saved = listOf(office, home))
    compose.onNodeWithText("Add a place").performClick()
    compose.onNodeWithText("New place on the map").assertExists()
    compose.onNodeWithText("Home").performClick()
    assertEquals(listOf(office, home), profile().places)
    assertEquals(home.identity(), profile().places.last().identity())
    compose.onNodeWithText("Everywhere else").performClick()
    assertEquals(PlaceMode.BLOCK_EVERYWHERE_BUT_HERE, profile().placeMode)
  }
}
