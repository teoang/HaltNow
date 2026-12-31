package io.github.teoang.haltnow.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Critical points are detected; innocent lookalikes are not. */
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
    assertEquals(CriticalPoint.CP31_ACCESSIBILITY_PAGE, hit(settings, "HaltNow", "Use HaltNow", "HaltNow shortcut"))
    assertEquals(CriticalPoint.CP31_ACCESSIBILITY_PAGE, hit(settings, "HaltNow shortcut"))
    assertEquals(CriticalPoint.CP01_APP_PAGE, hit(settings, "Stop HaltNow?", "Cancel", "Stop"))
    assertEquals(CriticalPoint.CP23_NOTIFICATION_SETTINGS, hit(settings, "Notifications", "All HaltNow notifications"))
  }

  @Test fun `Notification history listing HaltNow's notifications stays usable`() {
    val history = arrayOf(
      "Notification history", "Use notification history", "Recently dismissed",
      "HaltNow", "1:32 PM", "HaltNow is on", "2 m of screen time today", "Last 24 hours", "Collapse",
    )
    assertNull(hit(settings, *history))
    // Without the history title, the same texts are a page about HaltNow.
    assertEquals(CriticalPoint.CP01_APP_PAGE, hit(settings, "HaltNow", "HaltNow is on"))
    // Its entries open HaltNow's notification settings: still closed as soon as they open.
    val page = "com.android.settings.Settings\$AppNotificationSettingsActivity"
    assertEquals(CriticalPoint.CP23_NOTIFICATION_SETTINGS, TamperDetector.detectOpening(settings, page, listOf("HaltNow"), v))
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

  @Test fun `cards about HaltNow's own access are dismissed, not their page`() {
    val cards = mapOf(
      "Review app with full device access" to "View apps with full access",
      "Review app with access to your notifications" to "See more options",
    )
    for (pkg in listOf(settings, perms)) for ((title, more) in cards) {
      val card = listOf("Security & privacy", title, "Dismiss", "Remove access", more)
      val found = TamperDetector.detect(listOf(WindowSnap(pkg, card + "HaltNow")), v)!!
      assertEquals(CriticalPoint.CP33_ACCESS_CARD, found.point)
      assertEquals(TamperAction.Dismiss(setOf("Dismiss")), TamperDetector.action(found, v))
      assertNull(TamperDetector.detect(listOf(WindowSnap(pkg, card + "Maps")), v))
    }
    assertEquals(CriticalPoint.CP10_REMOVE_ACCESS, hit(settings, "HaltNow", "Remove access"))
  }

  @Test fun `Play Protect live threat card is dismissed via X for HaltNow and ignored for other apps`() {
    val card = arrayOf(
      "Security and privacy",
      "Looks good",
      "Checking device settings...",
      "App security",
      "Dismiss",
      "App displays over other apps",
      "Review settings",
      "Uninstall",
      "1 More alerts",
      "Security",
      "Continuously scans apps for security threats",
      "Device unlock",
    )
    val haltNowBody = "Play Protect’s live threat detection found unusual behaviour from 'HaltNow'."
    val haltNowTexts = card.toList() + listOf("HaltNow", haltNowBody)

    // Safety Center hosted in permissioncontroller: dismissed via X, not Back.
    val inPerms = TamperDetector.detect(listOf(WindowSnap(perms, haltNowTexts)), v)!!
    assertEquals(CriticalPoint.CP30_PLAY_PROTECT_CARD, inPerms.point)
    assertEquals(TamperAction.Dismiss(setOf("Dismiss")), TamperDetector.action(inPerms, v))

    // Also when hosted in Settings (even though the card contains an "Uninstall" button).
    val inSettings = TamperDetector.detect(listOf(WindowSnap(settings, haltNowTexts)), v)!!
    assertEquals(CriticalPoint.CP30_PLAY_PROTECT_CARD, inSettings.point)
    assertEquals(TamperAction.Dismiss(setOf("Dismiss")), TamperDetector.action(inSettings, v))

    // Other Play Protect live threat detection wording (US English) is dismissed too.
    val otherTitle = listOf(
      "Security and privacy",
      "App security",
      "Dismiss",
      "Unusual app behavior",
      "HaltNow",
      "Play Protect's live threat detection found unusual behavior from 'HaltNow'.",
      "Review settings",
      "Uninstall",
    )
    val otherHit = TamperDetector.detect(listOf(WindowSnap(perms, otherTitle)), v)!!
    assertEquals(CriticalPoint.CP30_PLAY_PROTECT_CARD, otherHit.point)
    assertEquals(TamperAction.Dismiss(setOf("Dismiss")), TamperDetector.action(otherHit, v))

    // Same card for another app stays untouched.
    val otherAppBody = "Play Protect’s live threat detection found unusual behaviour from 'Maps'."
    assertNull(hit(perms, *card, "Maps", otherAppBody))
    assertNull(hit(settings, *card, "Maps", otherAppBody))

    // Normal App info and Display over other apps pages still use their own CPs.
    assertEquals(
      CriticalPoint.CP06_APP_INFO,
      hit(settings, "App info", "HaltNow", "Open", "Uninstall", "Force stop", "Display over other apps"),
    )
    assertEquals(
      CriticalPoint.CP07_SPECIAL_ACCESS,
      hit(settings, "Display over other apps", "HaltNow", "Allow display over other apps"),
    )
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

  @Test fun `HaltNow's Accessibility page is critical as soon as it opens`() {
    val page = "com.android.settings.SubSettings"
    assertEquals(CriticalPoint.CP31_ACCESSIBILITY_PAGE, TamperDetector.detectOpening(settings, page, listOf("HaltNow"), v))
    assertNull(TamperDetector.detectOpening(settings, page, listOf("TalkBack"), v))
    assertNull(TamperDetector.detectOpening(settings, page, listOf("Use HaltNow"), v))
    assertNull(TamperDetector.detectOpening("com.whatsapp", page, listOf("HaltNow"), v))
  }

  @Test fun `device admin page is critical only when it can deactivate`() {
    assertEquals(CriticalPoint.CP05_DEVICE_ADMIN, hit(settings, "HaltNow", "Deactivate this device admin app"))
    assertNull(
      hit(
        settings,
        "Activate device admin app?",
        "HaltNow",
        "While HaltNow is a device admin, it can't be uninstalled. Turn off Strict mode in HaltNow Settings first.",
        "Activating this admin app will allow the app HaltNow to perform the following operations:",
        "Activate this device admin app",
        "Cancel",
      ),
    )
  }

  @Test fun `permission pages for HaltNow are critical, and grant dialogs use their own point`() {
    assertEquals(CriticalPoint.CP02_LOCATION_PERMISSION, hit(perms, "Location permission", "HaltNow", "Allow all the time", "Don’t allow"))
    assertEquals(CriticalPoint.CP03_APP_PERMISSIONS, hit(perms, "App permissions", "HaltNow", "Allowed", "Not allowed"))
    assertEquals(
      CriticalPoint.CP32_PERMISSION_DIALOG,
      hit(perms, "Allow HaltNow to access this device’s location?", "While using the app", "Only this time", "Don’t allow"),
    )
    assertEquals(
      CriticalPoint.CP32_PERMISSION_DIALOG,
      hit(perms, "Allow HaltNow to send you notifications?", "Allow", "Don’t allow"),
    )
    assertNull(hit(perms, "Location permission", "Maps", "Allow all the time", "Don’t allow"))
    assertNull(hit(perms, "Location", "Allowed all the time", "Maps", "HaltNow"))
  }

  @Test fun `system pages that can bypass the delay are critical`() {
    assertEquals(CriticalPoint.CP11_DATE_TIME, hit(settings, "Date & time", "Set time automatically"))
    assertEquals(CriticalPoint.CP14_RESET_PREFERENCES, hit(settings, "Reset options", "Reset app preferences"))
    assertEquals(CriticalPoint.CP15_MOCK_LOCATION, hit(settings, "Select mock location app", "None"))
    assertEquals(CriticalPoint.CP15_MOCK_LOCATION, hit(settings, "Select application", "Nothing"))
    // Scrolling Developer options past "USB debugging" still shows "Developer options" at top: never triggers.
    assertNull(hit(settings, "Developer options", "USB debugging", "Select mock location app"))
    assertNull(hit(settings, "Developer options", "Location", "Select mock location app", "No mock location app set"))
  }

  @Test fun `Private space setup and settings are critical while Security and privacy stays usable`() {
    assertEquals(
      CriticalPoint.CP12_USERS,
      hit(
        settings,
        "Private space",
        "Hide or lock private apps in a separate space. Use a dedicated Google Account for extra security.",
        "Set up",
      ),
    )
    assertEquals(
      CriticalPoint.CP12_USERS,
      hit(settings, "Private space", "Private space lock", "Hide private space", "Delete private space"),
    )
    // Security & privacy parent screen only shows the row title and summary: stays open.
    assertNull(hit(settings, "Security & privacy", "Private space", "Keep private apps locked and hidden"))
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
    // Android 17 renamed the title to plural and shortened the empty state.
    assertEquals(
      CriticalPoint.CP27_EXTERNAL_DISPLAY,
      hit(
        settings,
        "External displays",
        "No display connected",
        "Connect an external display to get started, or try using a different cable",
      ),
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

  @Test fun `Developer options Running services page for HaltNow is critical, list stays usable`() {
    assertEquals(
      CriticalPoint.CP06_APP_INFO,
      hit(settings, "Running app", "HaltNow", "SERVICES", "ProtectionService", "Stop", "Report"),
    )
    // Other apps' running service details and the Running services list itself stay usable.
    assertNull(hit(settings, "Running app", "Maps", "SERVICES", "Stop"))
    assertNull(hit(settings, "Running services", "HaltNow", "1 process and 3 services"))
  }

  @Test fun `Wireless debugging confirmation dialog uses Cancel and sub-page is blocked`() {
    val dialog = WindowSnap(
      TamperDetector.SYSTEM_UI,
      listOf("Allow wireless debugging on this network?", "Cancel", "Allow"),
    )
    val dialogHit = TamperDetector.detect(listOf(dialog), v)!!
    assertEquals(CriticalPoint.CP28_USB_DEBUGGING, dialogHit.point)
    assertEquals(TamperAction.CancelDialog(setOf("Cancel")), TamperDetector.action(dialogHit, v))

    val pairDialog = WindowSnap(settings, listOf("Pair with device", "Wi-Fi pairing code", "Cancel"))
    val pairHit = TamperDetector.detect(listOf(pairDialog), v)!!
    assertEquals(CriticalPoint.CP28_USB_DEBUGGING, pairHit.point)
    assertEquals(TamperAction.CancelDialog(setOf("Cancel")), TamperDetector.action(pairHit, v))

    assertEquals(
      CriticalPoint.CP29_WIRELESS_DEBUGGING,
      hit(settings, "Wireless debugging", "Use wireless debugging", "To see and use available devices, turn on wireless debugging"),
    )
    assertEquals(
      CriticalPoint.CP29_WIRELESS_DEBUGGING,
      hit(settings, "Wireless debugging", "Use wireless debugging", "Pair device with QR code", "Pair device with pairing code"),
    )
  }

  @Test fun `other apps and exceptions never trigger`() {
    assertNull(hit("io.github.teoang.haltnow", "HaltNow", "Uninstall HaltNow", "Force stop"))
    assertNull(hit("com.whatsapp", "HaltNow", "Force stop"))
    val w = listOf(WindowSnap(settings, listOf("HaltNow", "Deactivate this device admin app")))
    assertNull(TamperDetector.detect(w, v, allowed = setOf(CriticalPoint.CP05_DEVICE_ADMIN)))
  }
}
