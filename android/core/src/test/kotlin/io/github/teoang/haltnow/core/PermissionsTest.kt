package io.github.teoang.haltnow.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PermissionsTest {

  private val ok = Granted(
    accessibility = true,
    deviceAdmin = true,
    notificationAccess = true,
    location = LocationAccess.ALWAYS,
    notifications = true,
  )
  private val place = Place("Office", 45.0, 9.0, 150)
  private val listener = ProfileOptions(hideNotifications = true)

  private fun state(placeProfile: Boolean = true, preventBypasses: Boolean = true, options: ProfileOptions = listener) =
    strict(work().copy(places = if (placeProfile) listOf(place) else emptyList(), options = options))
      .let { it.copy(settings = it.settings.copy(preventBypasses = preventBypasses)) }

  @Test fun `nothing missing when everything is in place`() {
    assertEquals(emptyList<Permission>(), Permissions.missing(ok, state()))
  }

  @Test fun `location while in use is missing only with a place-based profile`() {
    val whileInUse = ok.copy(location = LocationAccess.WHILE_IN_USE)
    assertEquals(listOf(Permission.LOCATION), Permissions.missing(whileInUse, state()))
    assertEquals(emptyList<Permission>(), Permissions.missing(whileInUse, state(placeProfile = false)))
  }

  @Test fun `location settings are missing only for geofences, once the permission is there`() {
    val off = ok.copy(locationSettings = false)
    assertEquals(listOf(Permission.LOCATION_SETTINGS), Permissions.missing(off, state()))
    assertEquals(emptyList<Permission>(), Permissions.missing(off, state(placeProfile = false)))
    val lessPrecise = state().let { it.copy(settings = it.settings.copy(lessPreciseLocation = true)) }
    assertEquals(emptyList<Permission>(), Permissions.missing(off, lessPrecise))
    assertEquals(listOf(Permission.LOCATION), Permissions.missing(off.copy(location = LocationAccess.WHILE_IN_USE), state()))
  }

  @Test fun `device admin is missing only with Strict mode on`() {
    val noAdmin = ok.copy(deviceAdmin = false)
    assertEquals(listOf(Permission.DEVICE_ADMIN), Permissions.missing(noAdmin, state()))
    assertEquals(emptyList<Permission>(), Permissions.missing(noAdmin, state(preventBypasses = false)))
  }

  @Test fun `each other permission is missing on its own`() {
    assertEquals(listOf(Permission.ACCESSIBILITY), Permissions.missing(ok.copy(accessibility = false), state()))
    assertEquals(listOf(Permission.NOTIFICATION_ACCESS), Permissions.missing(ok.copy(notificationAccess = false), state()))
    assertEquals(listOf(Permission.NOTIFICATIONS), Permissions.missing(ok.copy(notifications = false), state()))
  }

  @Test fun `notification access is needed only when profiles or Dumbphone mode use it`() {
    val none = ok.copy(notificationAccess = false)
    val dumbphoneOff = state(options = ProfileOptions()).let {
      it.copy(
        settings = it.settings.copy(
          dumbphone = DumbphoneSettings(
            hideNotifications = false,
            doNotDisturb = false,
            pausePlayback = false,
            dndSettings = emptyMap(),
          ),
        ),
      )
    }
    assertEquals(emptyList<Permission>(), Permissions.missing(none, dumbphoneOff))
    val dumbphoneDefault = state(options = ProfileOptions())
    assertEquals(listOf(Permission.NOTIFICATION_ACCESS), Permissions.missing(none, dumbphoneDefault))
  }

  @Test fun `location page is free until Allow all the time`() {
    for (l in listOf(LocationAccess.DENIED, LocationAccess.WHILE_IN_USE)) {
      assertTrue(CriticalPoint.CP02_LOCATION_PERMISSION in Permissions.exceptions(true, l, emptySet()))
    }
    assertFalse(CriticalPoint.CP02_LOCATION_PERMISSION in Permissions.exceptions(true, LocationAccess.ALWAYS, emptySet()))
  }

  @Test fun `notification access page is free only when HaltNow sent the user there, while missing`() {
    val sent = setOf(CriticalPoint.CP07_SPECIAL_ACCESS)
    assertTrue(CriticalPoint.CP07_SPECIAL_ACCESS in Permissions.exceptions(false, LocationAccess.ALWAYS, sent))
    assertFalse(CriticalPoint.CP07_SPECIAL_ACCESS in Permissions.exceptions(true, LocationAccess.ALWAYS, sent))
    assertFalse(CriticalPoint.CP07_SPECIAL_ACCESS in Permissions.exceptions(false, LocationAccess.ALWAYS, emptySet()))
  }

  @Test fun `a missing permission never frees App info or other unrelated points`() {
    val free = Permissions.exceptions(false, LocationAccess.DENIED, emptySet())
    assertEquals(setOf(CriticalPoint.CP02_LOCATION_PERMISSION, CriticalPoint.CP32_PERMISSION_DIALOG), free)
    assertFalse(CriticalPoint.CP03_APP_PERMISSIONS in free)
    assertFalse(CriticalPoint.CP06_APP_INFO in free)
  }

  @Test fun `permission grant dialog is free only while notifications or location are missing`() {
    assertFalse(CriticalPoint.CP32_PERMISSION_DIALOG in Permissions.exceptions(true, LocationAccess.ALWAYS, emptySet(), notifications = true))
    assertTrue(CriticalPoint.CP32_PERMISSION_DIALOG in Permissions.exceptions(true, LocationAccess.ALWAYS, emptySet(), notifications = false))
    assertTrue(CriticalPoint.CP32_PERMISSION_DIALOG in Permissions.exceptions(true, LocationAccess.DENIED, emptySet(), notifications = true))
    assertFalse(CriticalPoint.CP03_APP_PERMISSIONS in Permissions.exceptions(true, LocationAccess.DENIED, emptySet(), notifications = false))
  }

  @Test fun `usage access is always required, and its page is free only while missing`() {
    val noAccess = ok.copy(usageAccess = false)
    assertEquals(listOf(Permission.USAGE_ACCESS), Permissions.missing(noAccess, state()))
    val limited = strict(work().copy(screenTimeMinutes = 60))
    assertEquals(listOf(Permission.USAGE_ACCESS), Permissions.missing(noAccess, limited))
    val page = listOf(WindowSnap(TamperDetector.SETTINGS, listOf("Usage access", "HaltNow", "Permit usage access")))
    assertEquals(CriticalPoint.CP25_USAGE_ACCESS, TamperDetector.detect(page, TamperVocab(label = "HaltNow"))?.point)
    assertFalse(CriticalPoint.CP25_USAGE_ACCESS in Permissions.exceptions(true, LocationAccess.ALWAYS, emptySet()))
    assertTrue(CriticalPoint.CP25_USAGE_ACCESS in Permissions.exceptions(true, LocationAccess.ALWAYS, emptySet(), usageAccess = false))
  }

  @Test fun `battery optimization is always required, and its dialog is free only while missing`() {
    assertEquals(listOf(Permission.BATTERY), Permissions.missing(ok.copy(battery = false), state()))
    assertFalse(CriticalPoint.CP24_BATTERY_DIALOG in Permissions.exceptions(true, LocationAccess.ALWAYS, emptySet()))
    assertTrue(CriticalPoint.CP24_BATTERY_DIALOG in Permissions.exceptions(true, LocationAccess.ALWAYS, emptySet(), battery = false))
    val dialog = listOf(WindowSnap(TamperDetector.SETTINGS, listOf("Let app always run in background?", "Allowing HaltNow to always run in the background may reduce battery life.", "Deny", "Allow")))
    assertEquals(CriticalPoint.CP24_BATTERY_DIALOG, TamperDetector.detect(dialog, TamperVocab(label = "HaltNow"))?.point)
  }

  @Test fun `notification settings are free only while HaltNow's notifications are off`() {
    val on = Permissions.exceptions(true, LocationAccess.ALWAYS, emptySet(), notifications = true)
    val off = Permissions.exceptions(true, LocationAccess.ALWAYS, emptySet(), notifications = false)
    assertFalse(CriticalPoint.CP23_NOTIFICATION_SETTINGS in on)
    assertEquals(setOf(CriticalPoint.CP23_NOTIFICATION_SETTINGS, CriticalPoint.CP32_PERMISSION_DIALOG), off)
  }

  @Test fun `every permission grant page is in GRANT_PAGES so granting never triggers anti-tampering mid-flow`() {
    val allMissing = Permissions.exceptions(
      notificationAccess = false,
      location = LocationAccess.DENIED,
      allowed = setOf(CriticalPoint.CP07_SPECIAL_ACCESS),
      notifications = false,
      battery = false,
      usageAccess = false,
    )
    assertTrue(CriticalPoint.CP02_LOCATION_PERMISSION in Permissions.GRANT_PAGES)
    assertTrue(CriticalPoint.CP07_SPECIAL_ACCESS in Permissions.GRANT_PAGES)
    assertTrue(CriticalPoint.CP23_NOTIFICATION_SETTINGS in Permissions.GRANT_PAGES)
    assertTrue(CriticalPoint.CP24_BATTERY_DIALOG in Permissions.GRANT_PAGES)
    assertTrue(CriticalPoint.CP25_USAGE_ACCESS in Permissions.GRANT_PAGES)
    assertTrue(CriticalPoint.CP32_PERMISSION_DIALOG in Permissions.GRANT_PAGES)
    assertTrue(allMissing.all { it in Permissions.GRANT_PAGES })
  }
}
