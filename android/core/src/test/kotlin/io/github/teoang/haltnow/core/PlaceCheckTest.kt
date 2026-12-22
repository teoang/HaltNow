package io.github.teoang.haltnow.core

import org.junit.Assert.assertEquals
import org.junit.Test

/** Inside or outside a place, weighing how precise each location is. */
class PlaceCheckTest {

  private val home = Place("Home", 45.46420, 9.18998, radiusMeters = 150)
  private val inside = PlaceKnowledge(inside = true, proven = true)
  private val outside = PlaceKnowledge(inside = false, proven = true)
  private val unknown = PlaceKnowledge()

  /** A location this many meters north of home. */
  private fun at(meters: Int, error: Int, time: Long = 0) =
    Reading(home.latitude + meters / 111_195.0, home.longitude, error.toDouble(), time)

  private fun check(known: PlaceKnowledge, r: Reading) = PlaceCheck.check(home, known, r)

  @Test fun `a location surely inside counts at once, whatever was known`() {
    for (known in listOf(inside, outside, unknown)) assertEquals(inside, check(known, at(20, error = 15)))
  }

  @Test fun `a phone is outside only past the edge by more than 6 times the error`() {
    // The edge is at 150 m: 300 m past it is enough for an error under 50 m.
    for (known in listOf(inside, unknown)) {
      assertEquals(outside, check(known, at(450, error = 49)))
      assertEquals(PlaceKnowledge(known.inside), check(known, at(450, error = 51)))
    }
  }

  @Test fun `a rough location keeps what was known`() {
    // Shutters closed: only cell towers, with an error of 800 m.
    for (known in listOf(inside, outside, unknown)) {
      for (meters in listOf(20, 600, 4_900)) assertEquals(PlaceKnowledge(known.inside), check(known, at(meters, error = 800)))
    }
    val noError = Reading(home.latitude + 1, home.longitude, Double.POSITIVE_INFINITY, 0)
    assertEquals(PlaceKnowledge(true), check(inside, noError))
  }

  @Test fun `with a fair signal the center of the location tells the phone is inside`() {
    for (known in listOf(inside, outside, unknown)) assertEquals(inside, check(known, at(60, error = 100)))
  }

  @Test fun `the farther the last location, the longer the phone can't be near`() {
    fun near(meters: Int, seconds: Int, error: Int = 0) =
      PlaceCheck.maybeNear(home, at(meters, error, time = 5_000), now = 5_000L + seconds * 1_000)
    assertEquals(true, PlaceCheck.maybeNear(home, null, now = 0))
    assertEquals(true, near(1_100, seconds = 0))
    // 10 km past the edge: 9 km at 20 m/s are 450 seconds.
    assertEquals(false, near(10_150, seconds = 440))
    assertEquals(true, near(10_150, seconds = 460))
    assertEquals(true, near(10_150, seconds = 0, error = 9_500))
  }

  @Test fun `an entry counts unless its location clearly says the phone is outside`() {
    fun entered(r: Reading?) = PlaceCheck.entered(home, outside, r).inside
    assertEquals(true, entered(null))
    assertEquals(true, entered(at(600, error = 800)))
    assertEquals(true, entered(at(400, error = 150)))
    assertEquals(false, entered(at(5_000, error = 10)))
  }

  @Test fun `checks repeat after 1, 2, 5, 10 and then every 10 minutes`() {
    assertEquals(listOf(1L, 2L, 5L, 10L, 10L), (1..5).map { PlaceCheck.retryDelayMs(it) / 60_000 })
  }
}
