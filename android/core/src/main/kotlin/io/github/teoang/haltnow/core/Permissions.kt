package io.github.teoang.haltnow.core

/** A permission HaltNow needs to work as configured. */
enum class Permission {
  ACCESSIBILITY,
  DEVICE_ADMIN,
  NOTIFICATION_ACCESS,
  LOCATION,
  /**
   * Location settings good enough for geofences, as Google's settings check says: location on,
   * Google Location Accuracy on. Without them places are unknown, so they block.
   */
  LOCATION_SETTINGS,
  NOTIFICATIONS,
  /** Excluded from battery optimization, so other phones don't stop HaltNow in the background. */
  BATTERY,
  /** Usage access: daily limits count from Android's usage statistics (#59). Always required. */
  USAGE_ACCESS,
}

enum class LocationAccess { DENIED, WHILE_IN_USE, ALWAYS }

/** What the phone has granted HaltNow right now. */
data class Granted(
  val accessibility: Boolean,
  val deviceAdmin: Boolean,
  val notificationAccess: Boolean,
  val location: LocationAccess,
  val notifications: Boolean,
  val battery: Boolean = true,
  val usageAccess: Boolean = true,
  val locationSettings: Boolean = true,
)

object Permissions {

  /**
   * The permissions that aren't in the state HaltNow needs, in display order. "Granted" isn't
   * enough: location counts only as "Allow all the time", because place blocks run in the
   * background.
   */
  fun missing(granted: Granted, state: AppState): List<Permission> = buildList {
    if (!granted.accessibility) add(Permission.ACCESSIBILITY)
    if (state.settings.preventBypasses && !granted.deviceAdmin) add(Permission.DEVICE_ADMIN)
    val o = state.profiles.map { it.options }
    val needsListener = o.any { it.hideNotifications || it.doNotDisturb || it.pausePlayback } ||
      state.settings.dumbphone.needsNotificationAccess
    if (needsListener && !granted.notificationAccess) add(Permission.NOTIFICATION_ACCESS)
    val needsLocation = state.profiles.any { it.places.isNotEmpty() }
    if (needsLocation && granted.location != LocationAccess.ALWAYS) add(Permission.LOCATION)
    // Geofences only, not "Less precise location". One fix at a time: the permission first.
    if (needsLocation && granted.location == LocationAccess.ALWAYS && !state.settings.lessPreciseLocation &&
      !granted.locationSettings
    ) {
      add(Permission.LOCATION_SETTINGS)
    }
    if (!granted.notifications) add(Permission.NOTIFICATIONS)
    if (!granted.battery) add(Permission.BATTERY)
    if (!granted.usageAccess) add(Permission.USAGE_ACCESS)
  }

  /**
   * The critical points anti-tampering lets through, given the points HaltNow has [allowed]
   * itself (it is sending the user to grant something). A missing permission frees only the page
   * that grants it back, and only while it is missing; every other point stays protected.
   * Accessibility needs nothing: while it's off, HaltNow can't block anything.
   */
  fun exceptions(
    notificationAccess: Boolean,
    location: LocationAccess,
    allowed: Set<CriticalPoint>,
    notifications: Boolean = true,
    battery: Boolean = true,
    usageAccess: Boolean = true,
  ): Set<CriticalPoint> = buildSet {
    addAll(allowed)
    // While Usage access is missing, its page can only grant it.
    if (!usageAccess) add(CriticalPoint.CP25_USAGE_ACCESS)
    // The "always run in the background" dialog names HaltNow, but while the exclusion is
    // missing it can only grant it.
    if (!battery) add(CriticalPoint.CP24_BATTERY_DIALOG)
    // With HaltNow's notifications off, their settings page can only turn them back on (#44).
    if (!notifications) add(CriticalPoint.CP23_NOTIFICATION_SETTINGS)
    // Special access pages are free only when HaltNow sent the user there, while access is missing.
    if (notificationAccess) remove(CriticalPoint.CP07_SPECIAL_ACCESS)
    // Until it's "Allow all the time", the location page can only grant it.
    if (location != LocationAccess.ALWAYS) add(CriticalPoint.CP02_LOCATION_PERMISSION)
    // System "Allow HaltNow to…?" dialogs can only grant a missing permission.
    if (!notifications || location != LocationAccess.ALWAYS) add(CriticalPoint.CP32_PERMISSION_DIALOG)
  }

  /**
   * System pages where granting a missing permission flips the state to "granted" while the user
   * is still on that page. Anti-tampering keeps these in grace until the user leaves the page,
   * so granting a permission never kicks the user out mid-flow.
   */
  val GRANT_PAGES: Set<CriticalPoint> = setOf(
    CriticalPoint.CP02_LOCATION_PERMISSION,
    CriticalPoint.CP07_SPECIAL_ACCESS,
    CriticalPoint.CP23_NOTIFICATION_SETTINGS,
    CriticalPoint.CP24_BATTERY_DIALOG,
    CriticalPoint.CP25_USAGE_ACCESS,
    CriticalPoint.CP32_PERMISSION_DIALOG,
  )
}
