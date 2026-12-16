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

  @Test fun `several places - inside any is inside, outside all is outside`() {
    // A second place around the far point.
    val east = Place("East", far.latitude, far.longitude, radiusMeters = 50)
    val west = Place("West", 45.46420, 9.18000, radiusMeters = 50)
    assertEquals(PlaceStatus.INSIDE, Geo.status(listOf(duomo, east), far, now = 1000))
    assertEquals(PlaceStatus.INSIDE, Geo.status(listOf(duomo, east), near, now = 1000))
    assertEquals(PlaceStatus.OUTSIDE, Geo.status(listOf(duomo, west), far, now = 1000))
    assertEquals(PlaceStatus.UNKNOWN, Geo.status(listOf(duomo, east), null, now = 1000))

    val p = work().copy(alwaysOn = true, places = listOf(duomo, east))
    val c = Conditions(1000, ROME, places = Geo.statuses(strict(p), far, 1000))
    assertNotNull(BlockEngine.decideApp(strict(p), "com.instagram.android", c, emptySet()))
    val but = p.copy(placeMode = PlaceMode.BLOCK_EVERYWHERE_BUT_HERE)
    assertNull(BlockEngine.decideApp(strict(but), "com.instagram.android", c, emptySet()))
  }

  @Test fun `block here and block everywhere but here`() {
    val here = work().copy(alwaysOn = true, places = listOf(duomo))
    val elsewhere = here.copy(placeMode = PlaceMode.BLOCK_EVERYWHERE_BUT_HERE)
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

  @Test fun `geofence unavailable falls back to a fresh fix and fails closed when stale`() {
    val state = strict(work().copy(alwaysOn = true, places = listOf(duomo)))
    val k = PlaceStates.key(duomo)

    // Geofence registration failed (watched is empty), but a fresh GPS fix says we are outside.
    assertEquals(
      mapOf("work" to PlaceStatus.OUTSIDE),
      PlaceStates.statuses(state, inside = mapOf(k to false), watched = emptySet(), fallbackFix = far, now = 1000),
    )
    assertEquals(
      mapOf("work" to PlaceStatus.INSIDE),
      PlaceStates.statuses(state, inside = emptyMap(), watched = emptySet(), fallbackFix = near, now = 1000),
    )

    // Once the fallback fix goes stale (or disappears), it fails closed to UNKNOWN.
    assertEquals(
      mapOf("work" to PlaceStatus.UNKNOWN),
      PlaceStates.statuses(state, inside = mapOf(k to false), watched = emptySet(), fallbackFix = far, now = Geo.MAX_FIX_AGE_MS + 1),
    )
    assertEquals(
      mapOf("work" to PlaceStatus.UNKNOWN),
      PlaceStates.statuses(state, inside = emptyMap(), watched = emptySet(), fallbackFix = null, now = 1000),
    )

    // When the geofence IS watched, its report stays valid even without a fresh fallback fix.
    assertEquals(
      mapOf("work" to PlaceStatus.OUTSIDE),
      PlaceStates.statuses(state, inside = mapOf(k to false), watched = setOf(k), fallbackFix = null, now = Geo.MAX_FIX_AGE_MS + 1),
    )
  }
}
