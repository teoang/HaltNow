package io.github.teoang.haltnow.core

import java.time.Instant
import java.time.ZoneId

/**
 * Where the phone is, place by place, as [PlaceCheck] decides it from geofence reports (#56) and
 * locations. What is known stays true until there is proof of the opposite, so it doesn't age. A
 * place nothing is known about is unknown, and unknown blocks.
 */
object PlaceStates {

  /** Identifies a circle: the geofence id. Places with the same circle share it. */
  fun key(p: Place) = "${p.latitude},${p.longitude},${p.radiusMeters}"

  /** Whether [p] has any rule or option that can take effect when active. */
  fun hasRules(p: Profile): Boolean =
    p.otherApps == AppAccess.BLOCKED ||
      p.appRules.values.any { it.access == AppRule.Access.BLOCKED } ||
      p.categoryRules.values.any { it.rule.access == AppRule.Access.BLOCKED } ||
      p.siteMode == BlockMode.ALL_EXCEPT ||
      p.sites.isNotEmpty() ||
      p.hasLimits() ||
      p.sections.isNotEmpty() ||
      p.customSections.isNotEmpty() ||
      ProfileOption.entries.any { it != ProfileOption.BLOCK_NEW_APPS && p.options.get(it) }

  /** Whether [p] has an effect that still runs while the screen is off. */
  fun actsWithScreenOff(p: Profile): Boolean =
    p.options.doNotDisturb || p.options.hideNotifications || p.options.pausePlayback || p.hasLimitOption(LimitOption.COUNT_PLAYBACK)

  /**
   * The circles to watch right now: the places of the profiles that are on, have at least one
   * active rule or option, and are in their schedule window (and not paused).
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
          it.pause?.covers(now) != true &&
          hasRules(it) &&
          Schedule.inWindow(it, t) &&
          (screenOn || !onlyScreenOffEffects || actsWithScreenOff(it))
      }
      .flatMap { it.places }
      .associateBy(::key)
  }

  /**
   * Each profile with places: inside if inside any of them, unknown while none is known to be
   * inside and at least one is unknown, outside if outside all.
   */
  fun statuses(state: AppState, inside: Map<String, Boolean>): Map<String, PlaceStatus> =
    state.profiles.filter { it.places.isNotEmpty() }.associate { p ->
      val each = p.places.map { inside[key(it)] }
      p.id to when {
        true in each -> PlaceStatus.INSIDE
        null in each -> PlaceStatus.UNKNOWN
        else -> PlaceStatus.OUTSIDE
      }
    }
}
