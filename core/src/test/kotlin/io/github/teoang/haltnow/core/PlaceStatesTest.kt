package io.github.teoang.haltnow.core

import org.junit.Assert.assertEquals
import org.junit.Test

/** #56: place status from geofence reports and on-demand fixes. */
class PlaceStatesTest {

  private val duomo = Place("Duomo", 45.46420, 9.18998, radiusMeters = 200)
  private val east = Place("East", 45.46420, 9.19380, radiusMeters = 50)
  private val near = Fix(45.46425, 9.19100, time = 0)

  private fun state(vararg p: Profile) = AppState(profiles = p.toList())

  @Test fun `only the places of profiles that are on are watched`() {
    val on = work().copy(enabled = true, places = listOf(duomo))
    val off = work().copy(id = "off", enabled = false, places = listOf(east))
    assertEquals(setOf(PlaceStates.key(duomo)), PlaceStates.wanted(state(on, off)).keys)
  }

  @Test fun `a fix tells inside or outside for every place`() {
    assertEquals(
      mapOf(PlaceStates.key(duomo) to true, PlaceStates.key(east) to false),
      PlaceStates.fromFix(listOf(duomo, east), near),
    )
  }

  @Test fun `a place with no report is unknown, inside any is inside, outside all is outside`() {
    val s = state(work().copy(places = listOf(duomo, east)))
    val d = PlaceStates.key(duomo)
    val e = PlaceStates.key(east)
    assertEquals(PlaceStatus.UNKNOWN, PlaceStates.statuses(s, emptyMap())["work"])
    assertEquals(PlaceStatus.UNKNOWN, PlaceStates.statuses(s, mapOf(d to true))["work"])
    assertEquals(PlaceStatus.INSIDE, PlaceStates.statuses(s, mapOf(d to false, e to true))["work"])
    assertEquals(PlaceStatus.OUTSIDE, PlaceStates.statuses(s, mapOf(d to false, e to false))["work"])
    assertEquals(null, PlaceStates.statuses(state(work()), emptyMap())["work"])
  }

  @Test fun `a geofence exit makes a place-only profile stop blocking, unknown blocks`() {
    val p = work().copy(alwaysOn = true, places = listOf(duomo))
    val s = strict(p)
    fun blocks(inside: Map<String, Boolean>) = BlockEngine.decideApp(
      s, "com.instagram.android", Conditions(0, ROME, places = PlaceStates.statuses(s, inside)), emptySet(),
    ) != null
    assertEquals(true, blocks(mapOf(PlaceStates.key(duomo) to true)))
    assertEquals(false, blocks(mapOf(PlaceStates.key(duomo) to false)))
    assertEquals(true, blocks(emptyMap()))
  }
}
