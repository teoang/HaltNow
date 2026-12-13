package io.github.teoang.haltnow.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** SPEC §4: critical points are detected; innocent lookalikes are not. */
class TamperTest {

  private val v = TamperVocab(label = "HaltNow")
  private val settings = TamperDetector.SETTINGS
  private val perms = "com.google.android.permissioncontroller"

  private fun hit(pkg: String, vararg texts: String) = TamperDetector.detect(listOf(WindowSnap(pkg, texts.toList())), v)?.point

  @Test fun `app info of HaltNow is critical, of another app is not`() {
    assertEquals(CriticalPoint.CP06_APP_INFO, hit(settings, "App info", "HaltNow", "Open", "Uninstall", "Force stop"))
    assertNull(hit(settings, "App info", "Instagram", "Open", "Uninstall", "Force stop"))
  }

  @Test fun `app lists that only mention HaltNow are not critical`() {
    assertNull(hit(settings, "All apps", "Chrome", "HaltNow", "Maps"))
    assertNull(hit(settings, "Accessibility", "Downloaded apps", "HaltNow", "Blocks the apps and websites in your profiles"))
  }

  @Test fun `pages about HaltNow are critical`() {
    assertEquals(CriticalPoint.CP01_APP_PAGE, hit(settings, "HaltNow", "Use HaltNow", "HaltNow shortcut"))
    assertEquals(CriticalPoint.CP01_APP_PAGE, hit(settings, "Stop HaltNow?", "Cancel", "Stop"))
    assertEquals(CriticalPoint.CP23_NOTIFICATION_SETTINGS, hit(settings, "Notifications", "All HaltNow notifications"))
  }

  @Test fun `app notifications list is critical only while HaltNow's switch is on screen`() {
    assertEquals(
      CriticalPoint.CP16_APP_NOTIFICATIONS,
      hit(settings, "App notifications", "Most recent", "WhatsApp", "4 minutes ago", "HaltNow", "3 hours ago", "Telegram"),
    )
    assertNull(hit(settings, "App notifications", "Most recent", "WhatsApp", "4 minutes ago", "Telegram"))
  }

  @Test fun `background location card is dismissed for HaltNow, ignored for other apps`() {
    val card = arrayOf(
      "Security & privacy", "Review app with background location access",
      "This app can always access your location, even when it’s closed.",
      "Allow only while using the app", "Dismiss", "App security", "Screen lock",
    )
    val found = TamperDetector.detect(listOf(WindowSnap(perms, card.toList() + "HaltNow")), v)!!
    assertEquals(CriticalPoint.CP21_LOCATION_CARD, found.point)
    // Not the generic Back: only the card's X.
    assertEquals(TamperAction.Dismiss(setOf("Dismiss")), TamperDetector.action(found, v))
    assertNull(hit(perms, *card, "Maps"))
  }

  @Test fun `notification access confirmation is the special access point, not a permission page`() {
    assertEquals(
      CriticalPoint.CP07_SPECIAL_ACCESS,
      hit(settings, "Allow notification access for HaltNow?", "The HaltNow app will be able to read all notifications", "Allow", "Don’t allow"),
    )
  }

  @Test fun `location permission page still closes with Back`() {
    val found = TamperDetector.detect(listOf(WindowSnap(perms, listOf("Location permission", "HaltNow", "Allow all the time", "Allow only while using the app", "Don’t allow"))), v)!!
    assertEquals(CriticalPoint.CP02_LOCATION_PERMISSION, found.point)
    assertEquals(TamperAction.Back, TamperDetector.action(found, v))
  }

  @Test fun `HaltNow's notification page is critical as soon as it opens`() {
    val page = "com.android.settings.Settings\$AppNotificationSettingsActivity"
    assertEquals(CriticalPoint.CP23_NOTIFICATION_SETTINGS, TamperDetector.detectOpening(settings, page, listOf("HaltNow"), v))
    assertNull(TamperDetector.detectOpening(settings, page, listOf("WhatsApp"), v))
    assertNull(TamperDetector.detectOpening(settings, "com.android.settings.Settings\$AccessibilitySettingsActivity", listOf("HaltNow"), v))
    assertNull(TamperDetector.detectOpening("com.whatsapp", page, listOf("HaltNow"), v))
  }

  @Test fun `device admin page is critical only when it can deactivate`() {
    assertEquals(CriticalPoint.CP05_DEVICE_ADMIN, hit(settings, "HaltNow", "Deactivate this device admin app"))
    assertNull(hit(settings, "HaltNow", "Activate this device admin app"))
  }

  @Test fun `permission pages for HaltNow are critical`() {
    assertEquals(CriticalPoint.CP02_LOCATION_PERMISSION, hit(perms, "Location permission", "HaltNow", "Allow all the time", "Don’t allow"))
    assertEquals(CriticalPoint.CP03_APP_PERMISSIONS, hit(perms, "App permissions", "HaltNow", "Allowed", "Not allowed"))
    assertNull(hit(perms, "Location permission", "Maps", "Allow all the time", "Don’t allow"))
    assertNull(hit(perms, "Location", "Allowed all the time", "Maps", "HaltNow"))
  }

  @Test fun `system pages that can bypass the delay are critical`() {
    assertEquals(CriticalPoint.CP11_DATE_TIME, hit(settings, "Date & time", "Set time automatically"))
    assertEquals(CriticalPoint.CP14_RESET_PREFERENCES, hit(settings, "Reset options", "Reset app preferences"))
    assertEquals(CriticalPoint.CP15_MOCK_LOCATION, hit(settings, "Select mock location app", "None"))
    assertNull(hit(settings, "Developer options", "USB debugging", "Select mock location app"))
  }

  @Test fun `package installer showing HaltNow is critical`() {
    assertEquals(CriticalPoint.CP18_PACKAGE_INSTALLER, hit("com.google.android.packageinstaller", "HaltNow", "Do you want to uninstall this app?"))
    assertNull(hit("com.google.android.packageinstaller", "Instagram", "Do you want to uninstall this app?"))
  }

  @Test fun `privacy dialog that can close HaltNow is critical`() {
    val ui = TamperDetector.SYSTEM_UI
    assertEquals(
      CriticalPoint.CP09_PRIVACY_PANEL,
      hit(ui, "Microphone, camera and location", "Recent app use", "Location", "In use by HaltNow", "Close this app", "Manage access"),
    )
    // Collapsed row: nothing to tap yet.
    assertNull(hit(ui, "Recent app use", "Location", "In use by HaltNow", "See recent access", "Done"))
    assertNull(hit(ui, "Recent app use", "Location", "In use by Maps", "Close this app", "Manage access"))
  }

  @Test fun `notification sheet of a HaltNow notification is critical`() {
    val ui = TamperDetector.SYSTEM_UI
    // Live Update notification, as seen on Android 17.
    assertEquals(
      CriticalPoint.CP22_NOTIFICATION_SHEET,
      hit(ui, "Dumbphone mode", "HaltNow", "Live updates", "Turn off", "Dismiss", "Done"),
    )
    assertEquals(
      CriticalPoint.CP22_NOTIFICATION_SHEET,
      hit(ui, "Updates", "HaltNow", "Automatic", "Default", "Silent", "Turn off notifications", "Done"),
    )
    // The shade itself, or another app's sheet.
    assertNull(hit(ui, "HaltNow", "Version 0.1.20 is ready to install", "Silent", "Clear all"))
    assertNull(hit(ui, "Messages", "Automatic", "Silent", "Turn off notifications", "Done"))
  }

  @Test fun `#65 Priority apps flow blocks only the notification channel settings window`() {
    // Intermediate pages stay usable: Add apps list and HaltNow's channel list for Priority apps.
    assertNull(hit(settings, "Add apps", "Chrome", "HaltNow", "Maps"))
    assertNull(hit(settings, "HaltNow", "Allow all notifications", "Dumbphone mode", "Protection", "Updates"))
    // Final window: the category's own page where HaltNow notifications can be switched off.
    assertEquals(
      CriticalPoint.CP23_NOTIFICATION_SETTINGS,
      hit(settings, "Protection", "HaltNow", "Show notifications", "Default", "Silent", "Override Do Not Disturb"),
    )
    // Another app's notification category page stays usable.
    assertNull(hit(settings, "Messages", "WhatsApp", "Show notifications", "Default", "Silent"))
  }

  @Test fun `#69 External display settings is a critical point, Connected devices is not`() {
    assertNull(hit(settings, "Connected devices", "Pair new device", "External display", "Connection preferences"))
    assertEquals(
      CriticalPoint.CP27_EXTERNAL_DISPLAY,
      hit(settings, "External display", "Use external display", "Connect to an external display"),
    )
    assertEquals(
      CriticalPoint.CP27_EXTERNAL_DISPLAY,
      hit(settings, "External display", "Display size", "Rotation", "Resolution"),
    )
  }

  @Test fun `#71 USB debugging confirmation dialog is critical and uses Cancel, not Back`() {
    val dialog = WindowSnap(
      settings,
      listOf(
        "Allow USB debugging?",
        "USB debugging is intended for development purposes only.",
        "Cancel",
        "OK",
      ),
    )
    val found = TamperDetector.detect(listOf(dialog), v)!!
    assertEquals(CriticalPoint.CP28_USB_DEBUGGING, found.point)
    assertEquals(TamperAction.CancelDialog(setOf("Cancel")), TamperDetector.action(found, v))
    // Developer options itself stays usable.
    assertNull(hit(settings, "Developer options", "USB debugging", "Wireless debugging"))
  }

  @Test fun `other apps and exceptions never trigger`() {
    assertNull(hit("io.github.teoang.haltnow", "HaltNow", "Uninstall HaltNow", "Force stop"))
    assertNull(hit("com.whatsapp", "HaltNow", "Force stop"))
    val w = listOf(WindowSnap(settings, listOf("HaltNow", "Deactivate this device admin app")))
    assertNull(TamperDetector.detect(w, v, allowed = setOf(CriticalPoint.CP05_DEVICE_ADMIN)))
  }
}
