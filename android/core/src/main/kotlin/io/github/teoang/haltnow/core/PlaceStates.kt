package io.github.teoang.haltnow.core

import java.time.Instant
import java.time.ZoneId

/**
 * Where the phone is, place by place, as geofences report it (#56). A geofence entry or exit
 * updates its place; a single initial location on registration fills in places the phone starts
 * outside of. The last report stays true until the next one: geofences report every crossing,
 * so it doesn't age. A place with no report yet is unknown, and unknown blocks.
 */
object PlaceStates {

  /** Identifies a circle: the geofence id. Places with the same circle share it. */
  fun key(p: Place) = "${p.latitude},${p.longitude},${p.radiusMeters}"

  /** Whether [p] has any rule or option that can take effect when active. */
  fun hasRules(p: Profile): Boolean =
    p.otherApps == AppAccess.BLOCKED ||
      p.appRules.values.any { it.access == AppRule.Access.BLOCKED } ||
      p.siteMode == BlockMode.ALL_EXCEPT ||
      p.sites.isNotEmpty() ||
      p.hasLimits() ||
      ProfileOption.entries.any { it != ProfileOption.BLOCK_NEW_APPS && p.options.get(it) }

  /** Whether [p] has an effect that still runs while the screen is off. */
  fun actsWithScreenOff(p: Profile): Boolean =
    p.options.doNotDisturb || p.options.hideNotifications || p.options.pausePlayback

  /**
   * The circles to watch right now: the places of the profiles that are on, have at least one
   * active rule or option, and are in their schedule window (and not on vacation).
   *
   * When [screenOn] is false and [onlyScreenOffEffects] is true (periodic polling without
   * geofences), only profiles whose effects run with the screen off need location updates.
   */
  fun wanted(
    state: AppState,
    now: Long,
    zone: ZoneId,
    screenOn: Boolean = true,
    onlyScreenOffEffects: Boolean = false,
  ): Map<String, Place> {
    if (state.onVacation(now)) return emptyMap()
    val t = Instant.ofEpochMilli(now).atZone(zone)
    return state.profiles
      .filter {
        it.enabled &&
          hasRules(it) &&
          Schedule.inWindow(it, t) &&
          (screenOn || !onlyScreenOffEffects || actsWithScreenOff(it))
      }
      .flatMap { it.places }
      .associateBy(::key)
  }

  /** Inside or outside each of [places], from a [fix]. Only its center counts (SPEC §1). */
  fun fromFix(places: Collection<Place>, fix: Fix): Map<String, Boolean> =
    places.associate { key(it) to (Geo.distanceMeters(it.latitude, it.longitude, fix.latitude, fix.longitude) <= it.radiusMeters) }

  /**
   * Each profile with places: inside if inside any of them, outside if outside all, unknown
   * while any of them has no report.
   */
  fun statuses(state: AppState, inside: Map<String, Boolean>): Map<String, PlaceStatus> =
    statuses(state, inside, inside.keys, fallbackFix = null, now = 0L)

  /**
   * Status of each profile with places when using geofences: uses [inside] for places whose
   * geofence is currently registered ([watched]), and falls back to [fallbackFix] (subject to
   * [Geo.MAX_FIX_AGE_MS]) when geofences aren't available.
   */
  fun statuses(
    state: AppState,
    inside: Map<String, Boolean>,
    watched: Set<String>,
    fallbackFix: Fix?,
    now: Long,
  ): Map<String, PlaceStatus> =
    state.profiles.filter { it.places.isNotEmpty() }.associate { p ->
      val each = p.places.map { place ->
        val k = key(place)
        val report = if (k in watched) inside[k] else null
        when (report) {
          true -> PlaceStatus.INSIDE
          false -> PlaceStatus.OUTSIDE
          null -> Geo.status(place, fallbackFix, now)
        }
      }
      p.id to when {
        PlaceStatus.UNKNOWN in each -> PlaceStatus.UNKNOWN
        PlaceStatus.INSIDE in each -> PlaceStatus.INSIDE
        else -> PlaceStatus.OUTSIDE
      }
    }
}
