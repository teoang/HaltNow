package io.github.teoang.haltnow.core

import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/** A location fix: where the phone is estimated to be, and when. */
data class Fix(val latitude: Double, val longitude: Double, val time: Long)

object Geo {

  /** A fix older than this doesn't tell where the phone is: place blocks act as unknown. */
  const val MAX_FIX_AGE_MS = 10 * 60_000L

  private const val EARTH_RADIUS_M = 6_371_008.8

  /** Great-circle distance in meters. */
  fun distanceMeters(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
    val dLat = Math.toRadians(lat2 - lat1)
    val dLon = Math.toRadians(lon2 - lon1)
    val a = sin(dLat / 2).pow(2) + cos(Math.toRadians(lat1)) * cos(Math.toRadians(lat2)) * sin(dLon / 2).pow(2)
    return 2 * EARTH_RADIUS_M * asin(sqrt(a.coerceIn(0.0, 1.0)))
  }

  /**
   * Whether the phone is in [place]. Only the center of the estimate counts, not its accuracy
   * (SPEC §1). No fix, or a stale one, is [PlaceStatus.UNKNOWN], which blocks.
   */
  fun status(place: Place, fix: Fix?, now: Long): PlaceStatus {
    if (fix == null || now - fix.time > MAX_FIX_AGE_MS) return PlaceStatus.UNKNOWN
    val d = distanceMeters(place.latitude, place.longitude, fix.latitude, fix.longitude)
    return if (d <= place.radiusMeters) PlaceStatus.INSIDE else PlaceStatus.OUTSIDE
  }

  /** Inside any of [places], outside all of them, or unknown. */
  fun status(places: List<Place>, fix: Fix?, now: Long): PlaceStatus {
    val each = places.map { status(it, fix, now) }
    return when {
      PlaceStatus.UNKNOWN in each -> PlaceStatus.UNKNOWN
      PlaceStatus.INSIDE in each -> PlaceStatus.INSIDE
      else -> PlaceStatus.OUTSIDE
    }
  }

  /** Place status for every profile that has places. */
  fun statuses(state: AppState, fix: Fix?, now: Long): Map<String, PlaceStatus> =
    state.profiles.filter { it.places.isNotEmpty() }.associate { p -> p.id to status(p.places, fix, now) }
}
