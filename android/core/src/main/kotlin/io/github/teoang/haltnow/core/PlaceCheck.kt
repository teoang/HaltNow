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
 * What HaltNow knows about one place: [inside], outside, or null for unknown. [doubtSince] is when
 * locations started saying otherwise, and [confirmAt] when one more that agrees settles it.
 * [proven] is whether the last reading settled the matter.
 */
data class PlaceKnowledge(
  val inside: Boolean? = null,
  val doubtSince: Long? = null,
  val confirmAt: Long? = null,
  val proven: Boolean = false,
)

/**
 * Decides inside or outside a place. One location is never enough to say the phone left, however
 * precise it claims to be: Wi-Fi can be wrong by hundreds of meters.
 */
object PlaceCheck {

  /** A reading as precise as GPS counts once another this much later agrees. */
  const val CONFIRM_PRECISE_MS = 20_000L

  /** The same for any other reading. Wi-Fi is often wrong for a minute or so. */
  const val CONFIRM_MS = 2 * 60_000L

  /** The same for a phone that hasn't moved since it was inside: likely the location is wrong. */
  const val CONFIRM_STILL_MS = 10 * 60_000L

  /** Older readings don't tell where the phone is now. */
  const val MAX_READING_AGE_MS = 2 * 60_000L

  /** GPS in the open is this precise. */
  private const val PRECISE_METERS = 20

  /** With an error up to this, or up to the radius, the center of a reading means something. */
  private const val FAIR_ERROR_METERS = 100

  /** Waits between checks while in doubt; the last one repeats. */
  private val RETRY_MS = longArrayOf(60_000L, 2 * 60_000L, 5 * 60_000L, 10 * 60_000L)

  /** How long to wait after [checksDone] checks that left a doubt. */
  fun retryDelayMs(checksDone: Int): Long = RETRY_MS[(checksDone - 1).coerceIn(RETRY_MS.indices)]

  /**
   * The whole algorithm. This function is `check`; PlaceTracker does the rest.
   *
   * ```
   * check(location):
   *     distance = meters from the center of the place
   *     beyond   = distance - radius                  // meters past the edge
   *     error    = estimated error of the location
   *
   *     if distance + error <= radius:
   *         state = INSIDE                            // proof
   *     else if beyond > 2 * error:                   // it says outside
   *         state = OUTSIDE once another location agrees:
   *             10 minutes later if the phone hasn't moved since it was INSIDE
   *             20 seconds later if it's as precise as GPS
   *             2 minutes later otherwise
   *     else if distance <= radius and error is fair: // likely inside
   *         state = INSIDE, if it was OUTSIDE once another location agrees 2 minutes later
   *     else:
   *         keep the state                            // it says nothing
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
   *     state = INSIDE, unless its location clearly says outside: then check(it)
   *     if it came without a recent location: a doubt, see below
   *
   * WHEN Google says "LEFT":
   *     if state is not already OUTSIDE:
   *         check(the location that came with the report)
   *
   * WHILE there is a doubt (no proof, or Google disagrees with the state):
   *     use GPS for up to 30 seconds, now, when a second location can settle it, or else
   *     after 1, 2, 5, 10, 10... minutes
   *     (after the first time, only if the screen is on or a profile acts with it off, and
   *     not while the phone hasn't moved since it was INSIDE, unless a location says outside)
   *
   * WHILE the screen is on, since Google can report a crossing late or never:
   *     every 3 minutes, or 1 if OUTSIDE within 3 km, check(a location from Wi-Fi and
   *     mobile networks)
   *     if none came for twice as long and the phone has moved: use GPS as above
   *
   * WITHOUT Google (its geofences don't work, or "Privacy-preserving location" is on):
   *     check(location) as often, or every 10 seconds while one says the state changed, and
   *     for 30 seconds if none came for twice as long and the phone has moved
   * ```
   */
  fun check(place: Place, known: PlaceKnowledge, reading: Reading, still: Boolean = false): PlaceKnowledge {
    val distance = distance(place, reading)
    val error = reading.accuracyMeters
    return when {
      distance + error <= place.radiusMeters -> INSIDE
      distance - place.radiusMeters > 2 * error -> {
        val wait = when {
          still && known.inside == true -> CONFIRM_STILL_MS
          error <= PRECISE_METERS -> CONFIRM_PRECISE_MS
          else -> CONFIRM_MS
        }
        if (known.inside == false) OUTSIDE else confirm(known, reading.time, wait, OUTSIDE)
      }
      distance <= place.radiusMeters && error <= maxOf(place.radiusMeters, FAIR_ERROR_METERS) -> when (known.inside) {
        true -> INSIDE
        false -> confirm(known, reading.time, CONFIRM_MS, INSIDE)
        null -> PlaceKnowledge(inside = true)
      }
      else -> PlaceKnowledge(known.inside)
    }
  }

  /** [then] if readings have been saying so for [wait], else the same as [known] and since when. */
  private fun confirm(known: PlaceKnowledge, now: Long, wait: Long, then: PlaceKnowledge): PlaceKnowledge {
    val since = known.doubtSince ?: now
    return if (known.doubtSince != null && now - since >= wait) then
    else PlaceKnowledge(known.inside, doubtSince = since, confirmAt = since + wait)
  }

  /**
   * Google says the phone entered [place]: true unless [reading] clearly says otherwise. Without
   * a recent one it still has to be checked: after a restart Google can go by an old location.
   */
  fun entered(place: Place, known: PlaceKnowledge, reading: Reading?): PlaceKnowledge {
    if (reading == null) return PlaceKnowledge(inside = true)
    val clearlyOutside = distance(place, reading) - place.radiusMeters > 2 * reading.accuracyMeters
    return if (clearlyOutside) check(place, known, reading) else INSIDE
  }

  private fun distance(place: Place, r: Reading) =
    Geo.distanceMeters(place.latitude, place.longitude, r.latitude, r.longitude)

  private val INSIDE = PlaceKnowledge(inside = true, proven = true)
  private val OUTSIDE = PlaceKnowledge(inside = false, proven = true)
}
