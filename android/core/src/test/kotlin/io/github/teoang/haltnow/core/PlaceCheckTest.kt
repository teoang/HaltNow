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

  private fun check(known: PlaceKnowledge, r: Reading, still: Boolean = false) = PlaceCheck.check(home, known, r, still)

  /** What is known after two of these locations, the second [later] ms after the first. */
  private fun twice(known: PlaceKnowledge, meters: Int, error: Int, later: Long, still: Boolean = false) =
    check(check(known, at(meters, error, 1_000), still), at(meters, error, 1_000 + later), still).inside

  @Test fun `a location surely inside counts at once, whatever was known`() {
    for (known in listOf(inside, outside, unknown)) assertEquals(inside, check(known, at(20, error = 15)))
  }

  @Test fun `one location never takes the phone out, however precise`() {
    // Wi-Fi in the wrong place: the phone looked outside until the next good location.
    val doubt = check(inside, at(5_000, error = 5, time = 1_000))
    assertEquals(true, doubt.inside)
    assertEquals(1_000 + PlaceCheck.CONFIRM_PRECISE_MS, doubt.confirmAt)
    // A good one in between starts the wait again.
    assertEquals(inside, check(doubt, at(20, error = 15, time = 10_000)))
  }

  @Test fun `a second location confirms an exit, sooner if it is as precise as GPS`() {
    val s = 1_000L
    assertEquals(true, twice(inside, 400, error = 10, later = 19 * s))
    assertEquals(false, twice(inside, 400, error = 10, later = 20 * s))
    assertEquals(true, twice(inside, 400, error = 60, later = 119 * s))
    assertEquals(false, twice(inside, 400, error = 60, later = 120 * s))
    assertEquals(false, twice(unknown, 400, error = 10, later = 20 * s))
  }

  @Test fun `a phone that hasn't moved needs ten minutes to be outside`() {
    assertEquals(true, twice(inside, 400, error = 10, later = 9 * MINUTE_MS, still = true))
    assertEquals(false, twice(inside, 400, error = 10, later = 10 * MINUTE_MS, still = true))
  }

  @Test fun `a rough location keeps what was known`() {
    // Shutters closed: only cell towers, with an error of 800 m.
    for (known in listOf(inside, outside, unknown)) {
      for (meters in listOf(20, 600, 1_700)) assertEquals(PlaceKnowledge(known.inside), check(known, at(meters, error = 800)))
    }
    val noError = Reading(home.latitude + 1, home.longitude, Double.POSITIVE_INFINITY, 0)
    assertEquals(true, check(inside, noError).inside)
  }

  @Test fun `with a fair signal the center of the location tells the phone is inside`() {
    // 100 m of error can't prove it: unknown used to stay so, and blocked, for as long as it lasted.
    assertEquals(true, check(unknown, at(60, error = 100)).inside)
    assertEquals(inside, check(inside, at(60, error = 100)))
    assertEquals(false, twice(outside, 60, error = 100, later = 119_000))
    assertEquals(true, twice(outside, 60, error = 100, later = 120_000))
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
