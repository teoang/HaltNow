package io.github.teoang.haltnow.ui.profile

import android.location.Address
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.hasSetTextAction
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class PlaceSearchTest {

  @get:Rule val compose = createComposeRule()

  private fun address(feature: String? = null, line: String? = null, lat: Double? = 45.0, lng: Double? = 9.0) =
    Address(Locale.ITALY).apply {
      featureName = feature
      if (line != null) setAddressLine(0, line)
      if (lat != null) latitude = lat
      if (lng != null) longitude = lng
    }

  @Test
  fun `address maps to a result with its name and first address line`() {
    val r = PlaceResults.from(address(feature = "Duomo", line = "Piazza del Duomo, Milano"))!!
    assertEquals(PlaceResult("Duomo", "Piazza del Duomo, Milano", 45.0, 9.0), r)
  }

  @Test
  fun `missing fields fall back, missing coordinates drop the result`() {
    val noName = PlaceResults.from(address(line = "Via Roma 1, Torino"))!!
    assertEquals("Via Roma 1, Torino", noName.title)
    val parts = Address(Locale.ITALY).apply {
      thoroughfare = "Via Roma"; locality = "Torino"; latitude = 1.0; longitude = 2.0
    }
    assertEquals("Via Roma, Torino", PlaceResults.from(parts)!!.address)
    val numberOnly = Address(Locale.ITALY).apply {
      featureName = "1"; subThoroughfare = "1"; setAddressLine(0, "Via Roma 1"); latitude = 1.0; longitude = 2.0
    }
    assertEquals("Via Roma 1", PlaceResults.from(numberOnly)!!.title)
    assertNull(PlaceResults.from(address(feature = "X", lat = null)))
    assertNull(PlaceResults.from(Address(Locale.ITALY).apply { latitude = 1.0; longitude = 2.0 }))
  }

  private val duomo = PlaceResult("Duomo", "Piazza del Duomo, Milano", 45.46, 9.19)

  private fun search(results: List<PlaceResult>, name: String = ""): MutableList<Triple<Double, Double, String>> {
    val picked = mutableListOf<Triple<Double, Double, String>>()
    compose.setContent {
      PlaceSearchField(PlaceGeocoder { results }, currentName = name, onPick = { r, n -> picked += Triple(r.latitude, r.longitude, n) })
    }
    compose.onNode(hasSetTextAction()).performTextInput("duomo")
    compose.onNode(hasSetTextAction()).performImeAction()
    return picked
  }

  @Test
  fun `results are shown and picking one moves the pin and fills an empty name`() {
    val picked = search(listOf(duomo, PlaceResult("Other", "Somewhere", 1.0, 2.0)))
    compose.onNodeWithText("Other").assertExists()
    compose.onNodeWithText("Duomo").performClick()
    assertEquals(listOf(Triple(45.46, 9.19, "Piazza del Duomo, Milano")), picked)
    compose.onNodeWithText("Other").assertDoesNotExist()
  }

  @Test
  fun `a name already typed is kept`() {
    val picked = search(listOf(duomo), name = "Work")
    compose.onNodeWithText("Duomo").performClick()
    assertEquals(listOf(Triple(45.46, 9.19, "Work")), picked)
  }

  @Test
  fun `suggestions come while typing, from the third letter and once for each pause`() {
    val asked = mutableListOf<String>()
    compose.setContent {
      PlaceSearchField(PlaceGeocoder { asked += it; listOf(duomo) }, currentName = "", onPick = { _, _ -> })
    }
    val field = compose.onNode(hasSetTextAction())
    field.performTextInput("du")
    compose.mainClock.advanceTimeBy(1_000)
    assertEquals(emptyList<String>(), asked)
    field.performTextInput("o")
    compose.mainClock.advanceTimeBy(100)
    field.performTextInput("m")
    compose.mainClock.advanceTimeBy(1_000)
    assertEquals(listOf("duom"), asked)
    compose.onNodeWithText("Duomo").assertExists()
  }

  @Test
  fun `no results says so`() {
    search(emptyList())
    compose.onNodeWithText("No places found").assertExists()
  }

  @Test
  fun `hidden without a geocoder`() {
    compose.setContent { PlaceSearchField(null, currentName = "", onPick = { _, _ -> }) }
    compose.onNodeWithText("Search for a place").assertDoesNotExist()
    compose.onNode(hasSetTextAction()).assertDoesNotExist()
  }
}
