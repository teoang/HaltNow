package io.github.teoang.haltnow.core

/**
 * Where the phone is, place by place, as geofences report it (#56). A geofence entry or exit
 * updates its place; a fresh location (on unlock, when an app opens) updates them all. The last
 * report stays true until the next one: geofences report every crossing, so it doesn't age.
 * A place with no report yet is unknown, and unknown blocks.
 */
object PlaceStates {

  /** Identifies a circle: the geofence id. Places with the same circle share it. */
  fun key(p: Place) = "${p.latitude},${p.longitude},${p.radiusMeters}"

  /** The circles to watch: the places of the profiles that are on. */
  fun wanted(state: AppState): Map<String, Place> =
    state.profiles.filter { it.enabled }.flatMap { it.places }.associateBy(::key)

  /** Inside or outside each of [places], from a [fix]. Only its center counts (SPEC §1). */
  fun fromFix(places: Collection<Place>, fix: Fix): Map<String, Boolean> =
    places.associate { key(it) to (Geo.distanceMeters(it.latitude, it.longitude, fix.latitude, fix.longitude) <= it.radiusMeters) }

  /**
   * Each profile with places: inside if inside any of them, outside if outside all, unknown
   * while any of them has no report.
   */
  fun statuses(state: AppState, inside: Map<String, Boolean>): Map<String, PlaceStatus> =
    state.profiles.filter { it.places.isNotEmpty() }.associate { p ->
      val each = p.places.map { inside[key(it)] }
      p.id to when {
        null in each -> PlaceStatus.UNKNOWN
        true in each -> PlaceStatus.INSIDE
        else -> PlaceStatus.OUTSIDE
      }
    }
}
