package io.github.teoang.haltnow.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

/** SPEC §1: place blocks; unknown location blocks. */
class GeoTest {

  // Piazza del Duomo, Milan, and a point about 300 m east of it.
  private val duomo = Place("Duomo", 45.46420, 9.18998, radiusMeters = 200)
  private val near = Fix(45.46425, 9.19100, time = 0)
  private val far = Fix(45.46420, 9.19380, time = 0)

  @Test fun `distance is right to a few meters`() {
    val d = Geo.distanceMeters(45.46420, 9.18998, 45.46420, 9.19380)
    assertEquals(298.0, d, 5.0)
  }

  @Test fun `inside, outside and unknown`() {
    assertEquals(PlaceStatus.INSIDE, Geo.status(duomo, near, now = 1000))
    assertEquals(PlaceStatus.OUTSIDE, Geo.status(duomo, far, now = 1000))
    assertEquals(PlaceStatus.UNKNOWN, Geo.status(duomo, null, now = 1000))
    assertEquals(PlaceStatus.UNKNOWN, Geo.status(duomo, near, now = Geo.MAX_FIX_AGE_MS + 1))
  }

  @Test fun `block here and block everywhere but here`() {
    val here = work().copy(alwaysOn = true, place = duomo)
    val elsewhere = here.copy(place = duomo.copy(mode = PlaceMode.BLOCK_EVERYWHERE_BUT_HERE))
    val insta = "com.instagram.android"
    fun decide(p: Profile, fix: Fix?): BlockReason? {
      val s = strict(p)
      val now = at("2026-12-09T10:00")
      val c = Conditions(now, ROME, places = Geo.statuses(s, fix?.copy(time = now), now))
      return BlockEngine.decideApp(s, insta, c, emptySet())
    }
    assertNotNull(decide(here, near))
    assertNull(decide(here, far))
    assertNull(decide(elsewhere, near))
    assertNotNull(decide(elsewhere, far))
    // Location off or no permission: both block.
    assertNotNull(decide(here, null))
    assertNotNull(decide(elsewhere, null))
  }
}
