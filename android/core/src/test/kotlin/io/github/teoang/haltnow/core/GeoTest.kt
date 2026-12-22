package io.github.teoang.haltnow.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

/** Place blocks; unknown location blocks. */
class GeoTest {

  // Piazza del Duomo, Milan, and a point about 300 m east of it.
  private val duomo = Place("Duomo", 45.46420, 9.18998, radiusMeters = 200)

  @Test fun `distance is right to a few meters`() {
    val d = Geo.distanceMeters(45.46420, 9.18998, 45.46420, 9.19380)
    assertEquals(298.0, d, 5.0)
  }

  @Test fun `block here and block everywhere but here`() {
    val here = work().copy(alwaysOn = true, places = listOf(duomo))
    val elsewhere = here.copy(placeMode = PlaceMode.BLOCK_EVERYWHERE_BUT_HERE)
    val insta = "com.instagram.android"
    fun decide(p: Profile, inside: Boolean?): BlockReason? {
      val s = strict(p)
      val now = at("2026-12-09T10:00")
      val known = inside?.let { mapOf(PlaceStates.key(duomo) to it) }.orEmpty()
      val c = Conditions(now, ROME, places = PlaceStates.statuses(s, known))
      return BlockEngine.decideApp(s, insta, c, emptySet())
    }
    assertNotNull(decide(here, true))
    assertNull(decide(here, false))
    assertNull(decide(elsewhere, true))
    assertNotNull(decide(elsewhere, false))
    // Location off or no permission: both block.
    assertNotNull(decide(here, null))
    assertNotNull(decide(elsewhere, null))
  }
}
