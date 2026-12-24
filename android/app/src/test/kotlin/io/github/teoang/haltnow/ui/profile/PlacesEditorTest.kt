package io.github.teoang.haltnow.ui.profile

import android.Manifest
import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import io.github.teoang.haltnow.core.FieldKeys
import io.github.teoang.haltnow.core.Place
import io.github.teoang.haltnow.core.PlaceMode
import io.github.teoang.haltnow.core.Profile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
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
    compose.onNodeWithText("Don't block").performClick()
    assertEquals(PlaceMode.BLOCK_EVERYWHERE_BUT_HERE, profile().placeMode)
  }

  @Test fun `at the limit only saved places can be added`() {
    var profile by mutableStateOf(Profile("p", "P", places = listOf(office)))
    compose.setContent { PlacesEditor(profile, listOf(office, home), { profile = it }, canAddNew = false) }
    compose.onNodeWithText("Add a place").performClick()
    compose.onNodeWithText("New place on the map").assertIsNotEnabled()
    compose.onNodeWithText("Home").performClick()
    assertEquals(listOf(office, home), profile.places)
    compose.onNodeWithText("Add a place").assertIsNotEnabled()
  }

  @Test fun `while an edit of a shared place waits, only that place is locked, and it can still be removed`() {
    var profile by mutableStateOf(Profile("p", "P", places = listOf(office, home)))
    compose.setContent {
      PlacesEditor(profile, listOf(office, home), { profile = it }, isPending = { it == FieldKeys.editPlace(home.identity()) })
    }
    compose.onNodeWithText("Home").assertIsNotEnabled()
    compose.onNodeWithText("Office").assertIsEnabled()
    compose.onNodeWithContentDescription("Remove Home").performClick()
    assertEquals(listOf(office), profile.places)
  }

  @Test fun `zoom adapts to place radius and zooms closer than the old fixed level for small places`() {
    val z100 = zoomForRadius(latitude = 45.0, radiusMeters = 100, viewportDp = 400f)
    val z150 = zoomForRadius(latitude = 45.0, radiusMeters = 150, viewportDp = 400f)
    val z500 = zoomForRadius(latitude = 45.0, radiusMeters = 500, viewportDp = 400f)
    val z2000 = zoomForRadius(latitude = 45.0, radiusMeters = 2000, viewportDp = 400f)
    assertTrue("Expected 150m zoom ($z150) > 15.5", z150 > 15.5)
    assertTrue("Smaller radius zooms closer", z100 > z150 && z150 > z500 && z500 > z2000)
    assertTrue("Clamped within valid zoom bounds", z2000 >= 11.0 && z100 <= 18.0)
  }

  @Test fun `tapping inside the circle unlocks editing and tapping outside locks it`() {
    assertTrue(isPointInCircle(x = 120f, y = 100f, centerX = 100f, centerY = 100f, radiusPx = 50f, minHitRadiusPx = 40f))
    assertFalse(isPointInCircle(x = 160f, y = 100f, centerX = 100f, centerY = 100f, radiusPx = 50f, minHitRadiusPx = 40f))
    // When zoomed out (small visual radius), minimum hit target still allows tapping the circle.
    assertTrue(isPointInCircle(x = 130f, y = 100f, centerX = 100f, centerY = 100f, radiusPx = 8f, minHitRadiusPx = 40f))

    assertTrue(nextEditingStateOnTap(currentlyEditing = false, tappedInside = true))
    assertFalse(nextEditingStateOnTap(currentlyEditing = false, tappedInside = false))
    assertTrue(nextEditingStateOnTap(currentlyEditing = true, tappedInside = true))
    assertFalse(nextEditingStateOnTap(currentlyEditing = true, tappedInside = false))
  }
}
