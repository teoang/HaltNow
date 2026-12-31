package io.github.teoang.haltnow.core

/**
 * Critical points: system screens from which HaltNow could be switched off or weakened
 * without waiting for the Time Delay. This enum is the catalogue; local-only/ANTI-TAMPERING.md
 * has the threat model and what to test.
 */
enum class CriticalPoint {
  CP01_APP_PAGE, // Catch-all: any Settings page with a text naming HaltNow inside a sentence
  CP02_LOCATION_PERMISSION,
  CP03_APP_PERMISSIONS,
  CP05_DEVICE_ADMIN,
  CP06_APP_INFO,
  CP07_SPECIAL_ACCESS,
  CP09_PRIVACY_PANEL,
  CP10_REMOVE_ACCESS,
  CP11_DATE_TIME,
  CP12_USERS,
  CP13_LANGUAGE,
  CP14_RESET_PREFERENCES,
  CP15_MOCK_LOCATION,
  CP16_APP_NOTIFICATIONS, // the App notifications list, where each app has an on/off switch
  CP18_PACKAGE_INSTALLER,
  CP21_LOCATION_CARD, // Security and privacy card offering to take background location away
  CP22_NOTIFICATION_SHEET, // Long-press on a HaltNow notification, in the shade or on the lock screen (#44)
  CP23_NOTIFICATION_SETTINGS, // HaltNow's notification settings page in Settings (#44)
  CP24_BATTERY_DIALOG, // "Let app always run in background?" for HaltNow
  CP25_USAGE_ACCESS, // HaltNow's Usage access page: daily limits count from it (#59)
  CP26_DND_MODE, // A HaltNow profile's Do Not Disturb mode page: its settings are the profile's (#64)
  CP27_EXTERNAL_DISPLAY, // Settings → Connected devices → External display (#69)
  CP28_USB_DEBUGGING, // Developer options → USB / Wireless debugging confirmation dialog (#71)
  CP29_WIRELESS_DEBUGGING, // Developer options → Wireless debugging sub-page
  CP30_PLAY_PROTECT_CARD, // Security and privacy Play Protect live threat card offering to review or uninstall HaltNow
  CP31_ACCESSIBILITY_PAGE, // Accessibility → HaltNow: its switch and shortcut turn the guard off
  CP32_PERMISSION_DIALOG, // System "Allow HaltNow to…?" dialog: can only grant a missing permission
  CP33_ACCESS_CARD, // Security and privacy cards offering to remove HaltNow's Accessibility or notification access
}

/** One window as the accessibility service sees it, flattened to its visible texts. */
data class WindowSnap(val pkg: String, val texts: List<String>)

/**
 * The words detection looks for, in the phone's language. The app resolves them from the
 * system packages' own resources, so a language change doesn't blind detection, and adds
 * the English ones as a fallback.
 */
data class TamperVocab(
  /** HaltNow's name as Settings shows it. */
  val label: String,
  /** HaltNow's own texts that contain its name (e.g. the service summary): not a page title. */
  val ownTexts: Set<String> = emptySet(),
  val appInfo: Set<String> = setOf("Force stop", "Uninstall", "Clear storage", "Clear cache", "Disable"),
  /** Developer options → Running services → HaltNow ("Running app"), where Stop kills ProtectionService. */
  val runningApp: Set<String> = setOf(
    "Running app",
    "This service was started by its app. Stopping it may cause the app to fail.",
  ),
  val battery: Set<String> = setOf("Unrestricted", "Optimized", "Restricted"),
  val deviceAdminOff: Set<String> = setOf("Deactivate this device admin app"),
  /** Button on the Device Admin activation page: shown only while Device Admin is off. */
  val deviceAdminOn: Set<String> = setOf("Activate this device admin app"),
  /** The switch of an app's Usage access page. */
  val usageAccess: Set<String> = setOf("Permit usage access"),
  val specialAccess: Set<String> = setOf("Allow display over other apps", "Allow modifying system settings", "Allow notification access"),
  /** The confirmation the notification access switch opens; it names the app inside the title. */
  val specialAccessDialog: Set<String> = setOf("Allow notification access for $label?"),
  /** Prefix of the system runtime permission grant dialog ("Allow HaltNow to…?"). */
  val permissionDialog: Set<String> = setOf("Allow $label to "),
  val permissionChoice: Set<String> = setOf("Allow all the time", "Allow only while using the app", "Ask every time", "Don’t allow", "Don't allow"),
  /** Title of the list where every app has its own notifications switch. */
  val appNotifications: Set<String> = setOf("App notifications"),
  /** The switch and shortcut of HaltNow's page in Accessibility; they name the app inside. */
  val accessibilityPage: Set<String> = setOf("Use $label", "$label shortcut"),
  /**
   * Title of Settings' Notification history: it lists HaltNow's own notifications ("HaltNow is
   * on"), but nothing on it can switch HaltNow off. Its entries open the notification settings,
   * which are their own point.
   */
  val notificationHistory: Set<String> = setOf("Notification history"),
  val appPermissions: Set<String> = setOf("App permissions", "Unused app settings", "Pause app activity if unused", "Manage app if unused"),
  val removeAccess: Set<String> = setOf("Remove access"),
  val dateTime: Set<String> = setOf("Set time automatically", "Set time zone automatically", "Use network-provided time"),
  val users: Set<String> = setOf("Allow multiple users", "Add guest", "Add user"),
  /** Unique headers/rows inside Android 17 Private space setup and settings (never on Security & privacy). */
  val privateSpace: Set<String> = setOf(
    "Hide or lock private apps in a separate space. Use a dedicated Google Account for extra security.",
    "Choose a lock for your private space",
    "Setting up private space…",
    "Private space lock",
    "Lock private space automatically",
    "Hide private space",
    "Delete private space",
  ),
  val language: Set<String> = setOf("System languages", "App languages"),
  val resetPreferences: Set<String> = setOf("Reset app preferences"),
  val mockLocation: Set<String> = setOf("Select mock location app", "Select application"),
  val developerOptions: Set<String> = setOf("Developer options", "USB debugging"),
  val privacyPanel: Set<String> = setOf("Close app", "Close this app", "Manage access", "Manage permissions", "Manage service"),
  /** Title of the Security and privacy card about an app's background location. */
  val locationCard: Set<String> = setOf("Review app with background location access"),
  /** Titles of the Security and privacy cards about an app's Accessibility and notification access. */
  val accessCard: Set<String> = setOf("Review app with full device access", "Review app with access to your notifications"),
  /**
   * Title or distinctive phrase of a Security and privacy Play Protect live-threat card
   * targeting an app (e.g. "App displays over other apps").
   */
  val playProtectCard: Set<String> = setOf(
    "App displays over other apps",
    "live threat detection",
  ),
  /**
   * Buttons of the sheet a long-pressed notification opens: they turn off the app's
   * notifications or its Live Updates. The shade itself never shows them.
   */
  val notificationSheet: Set<String> = setOf("Turn off notifications", "Turn off", "Live updates"),
  /** Title of the dialog that excludes an app from battery optimization. */
  val batteryDialog: Set<String> = setOf("Let app always run in background?"),
  /** The main switch of HaltNow's notification settings page. */
  val notificationPage: Set<String> = setOf("All $label notifications"),
  /** The switch on a notification category's own page, reached e.g. via Priority apps (#65). */
  val notificationChannel: Set<String> = setOf("Show notifications"),
  /** Headers that only a mode's own page shows, not the list of modes. */
  val modePage: Set<String> = setOf("Notification filters", "When to turn on automatically"),
  /** The trigger HaltNow gives its modes, shown on their page. */
  val modeTrigger: Set<String> = emptySet(),
  /** Title and controls that identify Settings → Connected devices → External display(s) (#69). */
  val externalDisplay: Set<String> = setOf("External display", "External displays"),
  val externalDisplaySettings: Set<String> = setOf(
    "Use external display",
    "Connect to an external display",
    "No external display connected",
    "No display connected",
    "Connect an external display to get started, or try using a different cable",
    "Display size",
    "Mirror display",
    "Mirror built-in display",
    "Use as separate display",
    "Extend display",
    "Topology",
    "Rotation",
    "Resolution",
    "Resolution and refresh rate",
  ),
  /** Title of the USB / Wireless debugging confirmation dialogs (#71). */
  val usbDebuggingDialog: Set<String> = setOf(
    "Allow USB debugging?",
    "Allow wireless debugging on this network?",
    "Allow wireless debugging?",
    "Pair with device",
  ),
  /** Title and controls of Developer options → Wireless debugging sub-page. */
  val wirelessDebugging: Set<String> = setOf("Wireless debugging"),
  val wirelessDebuggingSettings: Set<String> = setOf(
    "Use wireless debugging",
    "Pair device with QR code",
    "Pair device with pairing code",
    "IP address & Port",
    "To see and use available devices, turn on wireless debugging",
  ),
  /** Negative button label of confirmation dialogs (#71). */
  val cancel: Set<String> = setOf("Cancel"),
  /** Label of a Security and privacy card's X. */
  val dismissCard: Set<String> = setOf("Dismiss"),
) {

  /** For the Diagnostic log: the names of the lists with a word in [texts], never the texts. */
  fun found(texts: List<String>): List<String> {
    val lists = mapOf(
      "appInfo" to appInfo, "runningApp" to runningApp, "battery" to battery, "deviceAdminOff" to deviceAdminOff,
      "deviceAdminOn" to deviceAdminOn, "usageAccess" to usageAccess, "specialAccess" to specialAccess,
      "specialAccessDialog" to specialAccessDialog, "permissionDialog" to permissionDialog, "permissionChoice" to permissionChoice,
      "appNotifications" to appNotifications, "accessibilityPage" to accessibilityPage, "notificationHistory" to notificationHistory,
      "appPermissions" to appPermissions, "removeAccess" to removeAccess, "dateTime" to dateTime, "users" to users,
      "privateSpace" to privateSpace, "language" to language, "resetPreferences" to resetPreferences, "mockLocation" to mockLocation,
      "developerOptions" to developerOptions, "privacyPanel" to privacyPanel, "locationCard" to locationCard, "accessCard" to accessCard,
      "playProtectCard" to playProtectCard, "notificationSheet" to notificationSheet, "batteryDialog" to batteryDialog,
      "notificationPage" to notificationPage, "notificationChannel" to notificationChannel, "modePage" to modePage,
      "modeTrigger" to modeTrigger, "externalDisplay" to externalDisplay, "externalDisplaySettings" to externalDisplaySettings,
      "usbDebuggingDialog" to usbDebuggingDialog, "wirelessDebugging" to wirelessDebugging,
      "wirelessDebuggingSettings" to wirelessDebuggingSettings, "cancel" to cancel, "dismissCard" to dismissCard,
    )
    val lower = texts.map { it.lowercase() }
    val found = lists.filterValues { words -> words.any { w -> lower.any { w.lowercase() in it } } }.keys.toList()
    return if (lower.any { label.lowercase() in it }) listOf("HaltNow") + found else found
  }
}

data class TamperHit(val point: CriticalPoint, val pkg: String)

/** How a critical point is closed. */
sealed interface TamperAction {
  /** Leave the page (Back, then the usual reset and Home). */
  data object Back : TamperAction

  /** Close the notification shade the page is in. It can ignore Back again and again. */
  data object CloseShade : TamperAction

  /**
   * Close only the piece that threatens HaltNow: tap the control labelled [target] next to its name,
   * again and again while it's there. The page is never covered or left.
   */
  data class Dismiss(val target: Set<String>) : TamperAction

  /** Dismiss a confirmation dialog by tapping its negative button ([target]), never Back (#71). */
  data class CancelDialog(val target: Set<String>) : TamperAction
}

object TamperDetector {

  const val SETTINGS = "com.android.settings"
  const val SYSTEM_UI = "com.android.systemui"
  val PERMISSION_CONTROLLERS = setOf("com.google.android.permissioncontroller", "com.android.permissioncontroller")
  val PACKAGE_INSTALLERS = setOf("com.google.android.packageinstaller", "com.android.packageinstaller")

  /** Packages whose windows can host a critical point. Events from others are ignored. */
  val WATCHED: Set<String> = setOf(SETTINGS, SYSTEM_UI) + PERMISSION_CONTROLLERS + PACKAGE_INSTALLERS

  /** How to close [hit]: most points close the whole page, a dismissible card only itself (#3). */
  fun action(hit: TamperHit, v: TamperVocab): TamperAction = when (hit.point) {
    CriticalPoint.CP21_LOCATION_CARD,
    CriticalPoint.CP30_PLAY_PROTECT_CARD,
    CriticalPoint.CP33_ACCESS_CARD,
    -> TamperAction.Dismiss(v.dismissCard)
    CriticalPoint.CP28_USB_DEBUGGING -> TamperAction.CancelDialog(v.cancel)
    CriticalPoint.CP22_NOTIFICATION_SHEET -> TamperAction.CloseShade
    else -> TamperAction.Back
  }

  /** Points where the page is a Settings page (closed by resetting the Settings task). */
  fun isSettingsHosted(hit: TamperHit) = hit.pkg == SETTINGS || hit.pkg in PERMISSION_CONTROLLERS

  /**
   * A critical point named by a window-state event alone, before the page can be read: Settings
   * answers content queries only after its first frames, which left the page usable for most of
   * a second (#33). [className] and [texts] are the event's own (the activity and its title).
   */
  fun detectOpening(pkg: String, className: String?, texts: List<String>, v: TamperVocab): CriticalPoint? {
    if (pkg != SETTINGS) return null
    if (texts.none { it.trim() == v.label }) return null
    return when {
      className?.substringAfterLast('$') in APP_PAGES_BY_TITLE -> CriticalPoint.CP23_NOTIFICATION_SETTINGS
      className == SUB_PAGE -> CriticalPoint.CP31_ACCESSIBILITY_PAGE
      else -> null
    }
  }

  /** Settings activities titled after the app they configure; HaltNow's must never stay open. */
  private val APP_PAGES_BY_TITLE = setOf("AppNotificationSettingsActivity")

  /** Any page opened from a list in Settings: titled HaltNow, it's its page in Accessibility. */
  private const val SUB_PAGE = "com.android.settings.SubSettings"

  /**
   * The first critical point visible in [windows], or null. [allowed] are points with an
   * active exception (HaltNow itself sent the user there to grant something).
   */
  fun detect(windows: List<WindowSnap>, v: TamperVocab, allowed: Set<CriticalPoint> = emptySet()): TamperHit? {
    for (w in windows) {
      val point = detect(w, v) ?: continue
      if (point !in allowed) return TamperHit(point, w.pkg)
    }
    return null
  }

  private fun detect(w: WindowSnap, v: TamperVocab): CriticalPoint? {
    if (w.pkg !in WATCHED) return null
    val texts = w.texts.map { it.trim() }.filter { it.isNotEmpty() }
    val labelExact = texts.any { it == v.label }
    // "Use HaltNow", "All HaltNow notifications", "Stop HaltNow?": a page about HaltNow.
    // Its modes' trigger names HaltNow too, also in the Modes list ("ON • While this HaltNow
    // profile is blocking"): only a mode's own page is closed, as CP26 (#64).
    fun isTrigger(t: String) = v.modeTrigger.any { it in t }
    val labelInside = texts.any { it != v.label && it.contains(v.label) && it !in v.ownTexts && !isTrigger(it) }
    fun has(words: Set<String>) = texts.any { it in words }
    fun hasPhrase(phrases: Set<String>) = texts.any { t -> phrases.any { p -> t.contains(p, ignoreCase = true) } }

    return when (w.pkg) {
      in PACKAGE_INSTALLERS -> if (labelExact || labelInside) CriticalPoint.CP18_PACKAGE_INSTALLER else null
      in PERMISSION_CONTROLLERS -> when {
        // Security and privacy stays usable: only HaltNow's card goes (its buttons could
        // take background location away, review settings, or uninstall HaltNow).
        (labelExact || labelInside) && has(v.locationCard) -> CriticalPoint.CP21_LOCATION_CARD
        (labelExact || labelInside) && hasPhrase(v.playProtectCard) -> CriticalPoint.CP30_PLAY_PROTECT_CARD
        (labelExact || labelInside) && has(v.accessCard) -> CriticalPoint.CP33_ACCESS_CARD
        (labelExact || labelInside) && has(v.removeAccess) -> CriticalPoint.CP10_REMOVE_ACCESS
        labelExact && has(v.appPermissions) -> CriticalPoint.CP03_APP_PERMISSIONS
        texts.any { t -> v.permissionDialog.any { t.startsWith(it) } } -> CriticalPoint.CP32_PERMISSION_DIALOG
        (labelExact || labelInside) && has(v.permissionChoice) -> CriticalPoint.CP02_LOCATION_PERMISSION
        labelInside -> CriticalPoint.CP03_APP_PERMISSIONS
        else -> null
      }
      // The privacy dialog names the app inside a sentence ("In use by HaltNow").
      SYSTEM_UI -> when {
        has(v.usbDebuggingDialog) -> CriticalPoint.CP28_USB_DEBUGGING
        (labelExact || labelInside) && has(v.privacyPanel) -> CriticalPoint.CP09_PRIVACY_PANEL
        labelExact && has(v.notificationSheet) -> CriticalPoint.CP22_NOTIFICATION_SHEET
        else -> null
      }
      SETTINGS -> when {
        has(v.usbDebuggingDialog) -> CriticalPoint.CP28_USB_DEBUGGING
        // Before appInfo and removeAccess: the cards also contain an "Uninstall" or "Remove access" button,
        // and only the card itself should be dismissed (keeping Security and privacy usable).
        (labelExact || labelInside) && hasPhrase(v.playProtectCard) -> CriticalPoint.CP30_PLAY_PROTECT_CARD
        (labelExact || labelInside) && has(v.locationCard) -> CriticalPoint.CP21_LOCATION_CARD
        (labelExact || labelInside) && has(v.accessCard) -> CriticalPoint.CP33_ACCESS_CARD
        labelExact && has(v.appInfo) -> CriticalPoint.CP06_APP_INFO
        labelExact && has(v.runningApp) -> CriticalPoint.CP06_APP_INFO
        labelExact && has(v.battery) -> CriticalPoint.CP06_APP_INFO
        labelExact && has(v.deviceAdminOff) -> CriticalPoint.CP05_DEVICE_ADMIN
        // Activation page (shown only while Device Admin is off): can only grant, never deactivate.
        labelExact && has(v.deviceAdminOn) -> null
        labelExact && has(v.usageAccess) -> CriticalPoint.CP25_USAGE_ACCESS
        labelExact && has(v.specialAccess) -> CriticalPoint.CP07_SPECIAL_ACCESS
        // Its "Don't allow" button made it look like a permission page (#10).
        has(v.specialAccessDialog) -> CriticalPoint.CP07_SPECIAL_ACCESS
        // HaltNow's row in the list carries a switch: only while that row is on screen.
        labelExact && has(v.appNotifications) -> CriticalPoint.CP16_APP_NOTIFICATIONS
        (labelExact || labelInside) && has(v.removeAccess) -> CriticalPoint.CP10_REMOVE_ACCESS
        (labelExact || labelInside) && has(v.permissionChoice) -> CriticalPoint.CP02_LOCATION_PERMISSION
        has(v.notificationPage) -> CriticalPoint.CP23_NOTIFICATION_SETTINGS
        // A notification category's own page, reached e.g. via Modes → Priority apps (#65).
        labelExact && has(v.notificationChannel) -> CriticalPoint.CP23_NOTIFICATION_SETTINGS
        (labelExact || labelInside) && has(v.batteryDialog) -> CriticalPoint.CP24_BATTERY_DIALOG
        has(v.modePage) && texts.any(::isTrigger) -> CriticalPoint.CP26_DND_MODE
        has(v.accessibilityPage) -> CriticalPoint.CP31_ACCESSIBILITY_PAGE
        labelInside && !has(v.notificationHistory) -> CriticalPoint.CP01_APP_PAGE
        has(v.dateTime) -> CriticalPoint.CP11_DATE_TIME
        has(v.resetPreferences) -> CriticalPoint.CP14_RESET_PREFERENCES
        has(v.users) || has(v.privateSpace) -> CriticalPoint.CP12_USERS
        has(v.language) -> CriticalPoint.CP13_LANGUAGE
        has(v.externalDisplay) && has(v.externalDisplaySettings) -> CriticalPoint.CP27_EXTERNAL_DISPLAY
        has(v.wirelessDebugging) && has(v.wirelessDebuggingSettings) -> CriticalPoint.CP29_WIRELESS_DEBUGGING
        has(v.mockLocation) && !has(v.developerOptions) -> CriticalPoint.CP15_MOCK_LOCATION
        else -> null
      }
      else -> null
    }
  }
}
