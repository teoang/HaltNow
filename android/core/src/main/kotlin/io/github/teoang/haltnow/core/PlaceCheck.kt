package io.github.teoang.haltnow.core

/**
 * One location reading. [accuracyMeters] is Android's estimated error: infinite when the reading
 * doesn't say. [time] comes from a clock that only goes forward (time since boot).
 */
data class Reading(
  val latitude: Double,
  val longitude: Double,
  val accuracyMeters: Double,
  val time: Long,
)

/**
 * What HaltNow knows about one place: [inside], outside, or null for unknown. [proven] is whether
 * the last reading settled the matter.
 */
data class PlaceKnowledge(
  val inside: Boolean? = null,
  val proven: Boolean = false,
)

/**
 * Decides inside or outside a place. Its rules and numbers were chosen by simulating many users,
 * to have the least time at home believed outside: that would leave blocked apps open.
 */
object PlaceCheck {

  /**
   * To be outside, a reading must be past the edge by this many times its own error. Android's
   * error is too small one time in three, and Wi-Fi can be wrong by hundreds of meters.
   */
  private const val CLEARLY_OUTSIDE = 6

  /** Older readings don't tell where the phone is now. */
  const val MAX_READING_AGE_MS = 2 * 60_000L

  /** With an error up to this, or up to the radius, the center of a reading means something. */
  private const val FAIR_ERROR_METERS = 100

  /** Outside and this close to the edge, the phone could come in before anything reports it. */
  private const val NEAR_METERS = 1_000

  /** How fast the phone may be coming back since its last reading: 20 m/s is 72 km/h. */
  private const val BACK_METERS_PER_SECOND = 20

  /** Waits between checks while in doubt; the last one repeats. */
  private val RETRY_MS = longArrayOf(60_000L, 2 * 60_000L, 5 * 60_000L, 10 * 60_000L)

  /** How long to wait after [checksDone] checks that left a doubt. */
  fun retryDelayMs(checksDone: Int): Long = RETRY_MS[(checksDone - 1).coerceIn(RETRY_MS.indices)]

  /**
   * The whole algorithm. This function is `check`; [PlaceWatch] does the rest.
   *
   * ```
   * check(location):
   *     distance = meters from the center of the place
   *     beyond   = distance - radius                  // meters past the edge
   *     error    = estimated error of the location
   *
   *     if distance + error <= radius:                // surely inside
   *         state = INSIDE
   *     else if distance <= radius and error is fair: // likely inside
   *         state = INSIDE
   *     else if beyond > 6 * error:                   // clearly outside
   *         state = OUTSIDE
   *     else:
   *         keep the state                            // rough: it says nothing
   *
   * WHEN tracking starts, or geofences fail:
   *     state = last saved state, or UNKNOWN if there is none    // UNKNOWN blocks
   *     get a location and check(it)
   *
   * WHEN location or Google Location Accuracy is turned off, or the permission is removed:
   *     forget the saved state
   *     state = UNKNOWN
   *
   * Locations made up by another app are ignored.
   *
   * WHEN Google says "ENTERED":
   *     state = INSIDE, unless its location says outside: then check(it)
   *     if it came without a recent location: a doubt, see below
   *
   * WHEN Google says "LEFT":
   *     if state is not already OUTSIDE:
   *         check(the location that came with the report)
   *
   * WHILE there is a doubt (no proof, or Google disagrees with the state):
   *     use GPS for up to 30 seconds, now and then after 1, 2, 5, 10, 10... minutes
   *     (after the first time, only if the screen is on or a profile acts with it off, and
   *     not while the phone hasn't moved since it was INSIDE)
   *     if 30 seconds weren't enough for a place it was INSIDE, until the phone moves the next
   *     checks don't wait for it: they end once the other doubts do
   *
   * WHILE OUTSIDE, since Google can report an entry late or never:
   *     when the screen turns on, and every 2 minutes while it's on, if the phone may be within
   *     1 km (it may have come 20 meters closer every second since the last location):
   *         check(a location from Wi-Fi and mobile networks)
   *         if it's rough, or none comes, and the phone has moved:
   *             use GPS for up to 30 seconds
   *             if it's still not clear: state = UNKNOWN, and a doubt as above
   *
   * WITHOUT Google (its geofences don't work, or "Privacy-preserving location" is on):
   *     check(location) every 3 minutes, or 1 if not INSIDE and maybe near
   *     if none came for twice as long, or it's rough while OUTSIDE, and the phone has moved:
   *         ask every 10 seconds for 30 seconds
   *         if it was OUTSIDE and it's still not clear: state = UNKNOWN
   * ```
   */
  fun check(place: Place, known: PlaceKnowledge, reading: Reading): PlaceKnowledge {
    val distance = distance(place, reading)
    val error = reading.accuracyMeters
    return when {
      distance + error <= place.radiusMeters -> INSIDE
      distance <= place.radiusMeters && error <= maxOf(place.radiusMeters, FAIR_ERROR_METERS) -> INSIDE
      distance - place.radiusMeters > CLEARLY_OUTSIDE * error -> OUTSIDE
      else -> PlaceKnowledge(known.inside)
    }
  }

  /**
   * Google says the phone entered [place]: true unless [reading] says otherwise. Without a recent
   * one it still has to be checked: after a restart Google can go by an old location.
   */
  fun entered(place: Place, known: PlaceKnowledge, reading: Reading?): PlaceKnowledge {
    if (reading == null) return PlaceKnowledge(inside = true)
    val outside = distance(place, reading) - place.radiusMeters > 2 * reading.accuracyMeters
    return if (outside) check(place, known, reading) else INSIDE
  }

  /** Whether a phone last seen at [last] may be close to [place] by [now]. */
  fun maybeNear(place: Place, last: Reading?, now: Long): Boolean {
    if (last == null) return true
    val closer = BACK_METERS_PER_SECOND * (now - last.time) / 1_000.0
    return distance(place, last) - place.radiusMeters - last.accuracyMeters - closer < NEAR_METERS
  }

  internal fun distance(place: Place, r: Reading) =
    Geo.distanceMeters(place.latitude, place.longitude, r.latitude, r.longitude)

  private val INSIDE = PlaceKnowledge(inside = true, proven = true)
  private val OUTSIDE = PlaceKnowledge(inside = false, proven = true)
}
