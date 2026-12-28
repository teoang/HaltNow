package io.github.teoang.haltnow.guard

import android.accessibilityservice.AccessibilityService
import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import io.github.teoang.haltnow.HaltNowApp
import io.github.teoang.haltnow.R
import io.github.teoang.haltnow.core.CriticalPoint
import io.github.teoang.haltnow.core.Permissions
import io.github.teoang.haltnow.core.TamperAction
import io.github.teoang.haltnow.core.TamperDetector
import io.github.teoang.haltnow.core.TamperHit
import io.github.teoang.haltnow.core.TamperVocab
import io.github.teoang.haltnow.core.WindowSnap
import io.github.teoang.haltnow.diagnostics.DiagnosticLog
import io.github.teoang.haltnow.guard.Guard.Companion.safe
import io.github.teoang.haltnow.update.SelfUpdate
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * "Strict mode" (local-only/ANTI-TAMPERING.md).
 *
 * Detecting a critical point opens a *threat*, persisted in device-protected storage. The
 * threat stays open until the page is verified closed: Settings pages by resetting the
 * Settings task (atomic, also clears Recents), anything else by Back with a check after each
 * step. Then Home. The banner only explains; it goes away after the threat is closed.
 */
class AntiTamper(private val service: AccessibilityService, private val guard: Guard) {

  private val app = service.application as HaltNowApp
  private val handler = Handler(Looper.getMainLooper())
  private val store = service.createDeviceProtectedStorageContext().getSharedPreferences("threat", Context.MODE_PRIVATE)

  private val vocab: TamperVocab get() = app.tamperVocab

  private var threat: TamperHit? = null
  private var resets = 0
  private var lastAction = 0L
  private var scanQueued = false
  private var lastScan = 0L
  private var dismissTries = 0
  private var dismissPoint: CriticalPoint? = null

  /**
   * Points whose permission was missing when last checked. Granting it on the page itself must not
   * throw the user out mid-flow: the exception holds until that page leaves the screen.
   */
  private val grace = HashSet<CriticalPoint>()

  /** For the Diagnostic log: the last ones written. */
  private var freeBefore = emptySet<CriticalPoint>()
  private var wordsBefore = ""

  val isOpen get() = threat != null

  private val scanRunnable = Runnable { safe { scanQueued = false; scan() } }

  fun start() {
    threat = store.getString(KEY_POINT, null)?.let { p ->
      runCatching { TamperHit(CriticalPoint.valueOf(p), store.getString(KEY_PKG, "")!!) }.getOrNull()
    }
    // A threat left open (reboot, service restart): close it again from scratch.
    if (threat != null) {
      resets = 0
      queueScan(0)
    }
  }

  fun stop() = handler.removeCallbacksAndMessages(null)

  private fun active(): Boolean = app.repository.state.value.settings.preventBypasses

  /** Returns true when the event was about a critical point (the guard can skip it). */
  fun onEvent(e: AccessibilityEvent): Boolean {
    val pkg = e.packageName?.toString() ?: return false
    // While a grace is pending, any other window means the page may be gone: check it.
    if (pkg !in TamperDetector.WATCHED && threat == null && grace.isEmpty()) return false
    if (!active()) return false
    if (e.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED && opening(e, pkg)) return true
    when (e.eventType) {
      AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED, AccessibilityEvent.TYPE_WINDOWS_CHANGED -> scan()
      // A page that is filling in is read right away, then at most every 80 ms.
      else -> queueScan((lastScan + SCAN_GAP_MS - SystemClock.elapsedRealtime()).coerceIn(0, SCAN_GAP_MS))
    }
    return threat != null
  }

  /**
   * Reacts to a page the event itself names, without waiting to read it (#33). A page that is
   * still opening ignores Back for about a second, so this goes Home; the usual checks then
   * close the page for good.
   */
  private fun opening(e: AccessibilityEvent, pkg: String): Boolean {
    val point = TamperDetector.detectOpening(pkg, e.className?.toString(), e.text.map { it.toString() }, vocab) ?: return false
    if (point in exceptions() || point in grace) return false
    // The cover first: everything else can happen behind it.
    guard.showBanner(Banner.Protected)
    if (threat == null) {
      val hit = TamperHit(point, pkg)
      threat = hit
      resets = 0
      persist(hit)
    }
    service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_HOME)
    queueScan(350)
    return true
  }

  fun recheck() = safe { scan() }

  private fun queueScan(delay: Long) {
    if (scanQueued) return
    scanQueued = true
    handler.postDelayed(scanRunnable, delay)
  }

  private fun scan() = try {
    check()
  } finally {
    lastScan = SystemClock.elapsedRealtime()
    // Never left half closed, even if reading the screen failed.
    if (threat != null) queueScan(1_000)
  }

  private fun check() {
    if (!active()) {
      if (threat != null) close()
      return
    }
    val windows = snapshot()
    val allowed = exceptions()
    if (grace.isNotEmpty()) {
      grace.removeAll { p -> TamperDetector.detect(windows, vocab, CriticalPoint.entries.toSet() - p) == null }
    }
    val hit = TamperDetector.detect(windows, vocab, allowed + grace)
    val open = threat
    if (hit == null || hit.point != dismissPoint) {
      dismissTries = 0
      dismissPoint = hit?.takeIf { TamperDetector.action(it, vocab) is TamperAction.Dismiss }?.point
    }
    when {
      hit != null && open == null && dismiss(hit) -> queueScan(400)
      hit != null -> {
        guard.showBanner(Banner.Protected)
        if (open == null) {
          threat = hit
          resets = 0
          persist(hit)
        }
        when (val a = TamperDetector.action(hit, vocab)) {
          is TamperAction.CancelDialog -> cancelDialog(hit, a.target)
          else -> stepBack()
        }
        queueScan(350)
      }
      open == null -> logWords(windows)
      else -> {
        // The page is gone from the screen. Back destroyed it, unless the user left it in
        // Recents meanwhile: resetting the Settings tasks destroys hidden pages too.
        if (TamperDetector.isSettingsHosted(open) && resets == 0) {
          resetSettings()
          queueScan(600)
          return
        }
        service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_HOME)
        close()
      }
    }
  }

  /** Which of the words it looks for are on the page, never the page's own: a phone's maker can write them another way. */
  private fun logWords(windows: List<WindowSnap>) {
    if (!DiagnosticLog.isRecording) return
    val vocab = vocab
    app.scope.launch(Dispatchers.Default) {
      DiagnosticLog.detail("strict") {
        val found = windows.filter { it.pkg != TamperDetector.SYSTEM_UI }.joinToString("; ") { "${it.pkg}: ${vocab.found(it.texts)}" }
        found.takeIf { it.isNotEmpty() && it != wordsBefore }?.also { wordsBefore = it }?.let { "nothing to protect, words found in $it" }
      }
    }
  }

  /**
   * Closes only the piece of the page that threatens HaltNow (#3): taps its X. False when the
   * point has no such way out, or it didn't work: then the page goes as usual.
   */
  private fun dismiss(hit: TamperHit): Boolean {
    val a = TamperDetector.action(hit, vocab) as? TamperAction.Dismiss ?: return false
    if (dismissTries >= MAX_DISMISS_TRIES) return false
    val now = SystemClock.elapsedRealtime()
    if (now - lastAction < 300) return true
    for (r in roots(hit.pkg)) {
      val x = cardX(r, a.target) ?: continue
      lastAction = now
      dismissTries++
      DiagnosticLog.log("strict") { "close only the card, ${hit.point.name}" }
      return x.performAction(AccessibilityNodeInfo.ACTION_CLICK)
    }
    return false
  }

  /**
   * The X of the card naming HaltNow: the smallest container around HaltNow's name holding
   * exactly one control labelled [target]. Never a control of another card.
   */
  private fun cardX(root: AccessibilityNodeInfo, target: Set<String>): AccessibilityNodeInfo? =
    findCardDismissButton(root, vocab, target)

  private fun roots(pkg: String): List<AccessibilityNodeInfo> {
    val out = ArrayList<AccessibilityNodeInfo>()
    val all = service.windowsOnAllDisplays
    for (i in 0 until all.size()) for (w in all.valueAt(i)) {
      val root = w.root ?: continue
      if (root.packageName?.toString() == pkg) out += root
    }
    return out
  }

  /**
   * Dismisses a confirmation dialog by tapping its Cancel button rather than pressing Back (#71).
   * Only searches windows that actually match [hit], so it never taps an unrelated Cancel button.
   */
  private fun cancelDialog(hit: TamperHit, target: Set<String>) {
    val now = SystemClock.elapsedRealtime()
    if (now - lastAction < 300) return
    for (r in roots(hit.pkg)) {
      if (TamperDetector.detect(listOf(WindowSnap(hit.pkg, texts(r))), vocab)?.point != hit.point) continue
      val btn = find(r) { n ->
        val t = n.text?.toString()?.trim()
        val d = n.contentDescription?.toString()?.trim()
        target.any { it.equals(t, ignoreCase = true) || it.equals(d, ignoreCase = true) }
      }?.let(::clickable) ?: continue
      lastAction = now
      resets = 0
      DiagnosticLog.log("strict") { "tap Cancel, ${hit.point.name}" }
      btn.performAction(AccessibilityNodeInfo.ACTION_CLICK)
      return
    }
  }

  /** Back destroys the critical page itself; checked again after each step, never gives up. */
  private fun stepBack() {
    val now = SystemClock.elapsedRealtime()
    if (now - lastAction < 300) return
    lastAction = now
    resets = 0
    DiagnosticLog.log("strict") { "go back, ${threat?.point?.name}" }
    service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK)
  }

  /**
   * Relaunches the Settings tasks on innocent pages with CLEAR_TASK, destroying whatever was
   * stacked in them. Settings uses two task affinities: the home page has its own, the pages
   * opened directly (Accessibility, App info…) share the other one.
   */
  private fun resetSettings() {
    resets++
    DiagnosticLog.log("strict") { "restart Settings" }
    for (action in listOf(Settings.ACTION_ACCESSIBILITY_SETTINGS, Settings.ACTION_SETTINGS)) {
      try {
        service.startActivity(Intent(action).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK))
      } catch (_: Exception) {}
    }
  }

  private fun close() {
    DiagnosticLog.log("strict") { "closed ${threat?.point?.name}" }
    threat = null
    resets = 0
    disk.execute { store.edit().clear().commit() }
    // The banner stays until the user closes it; now there is nothing behind it.
  }

  /** Written at once, but off the main thread: the cover never waits for the disk. */
  private fun persist(hit: TamperHit) {
    DiagnosticLog.log("strict") { "protected screen ${hit.point.name} in ${hit.pkg}" }
    disk.execute { store.edit().putString(KEY_POINT, hit.point.name).putString(KEY_PKG, hit.pkg).commit() }
  }

  private fun exceptions(): Set<CriticalPoint> {
    val now = System.currentTimeMillis()
    val allowed = allowedUntil.filterValues { now < it }.keys
    // A missing permission frees only the page that grants it back, while it's missing (#10).
    val free = Permissions.exceptions(
      NotificationGuard.isGranted(service),
      PermissionCheck.location(service),
      allowed,
      PermissionCheck.notifications(service),
      PermissionCheck.battery(service),
      PermissionCheck.usageAccess(service),
    )
    // Granting it on the page itself must not throw the user out mid-flow.
    grace += free.intersect(Permissions.GRANT_PAGES)
    if (free != freeBefore) DiagnosticLog.log("strict") { "pages left open, as something is missing: ${free.map { it.name }}" }
    freeBefore = free
    return if (SelfUpdate.active(service)) free + CriticalPoint.CP18_PACKAGE_INSTALLER else free
  }

  /** Visible texts of the watched windows on every display. */
  private fun snapshot(): List<WindowSnap> {
    val out = ArrayList<WindowSnap>()
    val all = service.windowsOnAllDisplays
    for (i in 0 until all.size()) {
      for (w in all.valueAt(i)) {
        val root = w.root ?: continue
        val pkg = root.packageName?.toString() ?: continue
        if (pkg !in TamperDetector.WATCHED) continue
        out += WindowSnap(pkg, texts(root))
      }
    }
    return out
  }

  private fun texts(root: AccessibilityNodeInfo): List<String> {
    val out = ArrayList<String>()
    val queue = ArrayDeque<AccessibilityNodeInfo>()
    queue.add(root)
    var visited = 0
    while (queue.isNotEmpty() && visited < MAX_NODES) {
      val n = queue.removeFirst()
      visited++
      n.text?.let { if (it.isNotEmpty()) out += it.toString() }
      n.contentDescription?.let { if (it.isNotEmpty()) out += it.toString() }
      for (i in 0 until n.childCount) n.getChild(i)?.let(queue::add)
    }
    return out
  }

  companion object {
    private const val KEY_POINT = "point"
    private const val KEY_PKG = "pkg"
    private const val MAX_NODES = 1500
    private const val SCAN_GAP_MS = 80L
    /** One thread, so a threat opened and closed is always written in that order. */
    private val disk = Executors.newSingleThreadExecutor()
    /** Taps on the X before leaving the page as usual. */
    private const val MAX_DISMISS_TRIES = 2

    /**
     * Finds the clickable dismiss X inside the smallest container holding HaltNow's name and
     * exactly one control labelled [target], so another card's X is never tapped.
     */
    internal fun findCardDismissButton(
      root: AccessibilityNodeInfo,
      vocab: TamperVocab,
      target: Set<String>,
    ): AccessibilityNodeInfo? {
      val name = find(root) { n ->
        n.text?.toString()?.trim()?.let { it == vocab.label || (vocab.label in it && it !in vocab.ownTexts) } == true
      } ?: return null
      var box: AccessibilityNodeInfo? = name.parent
      while (box != null) {
        val xs = findAll(box) { n ->
          val d = n.contentDescription?.toString()?.trim()
          val t = n.text?.toString()?.trim()
          target.any { it.equals(d, ignoreCase = true) || it.equals(t, ignoreCase = true) }
        }
        if (xs.size == 1) return clickable(xs[0])
        if (xs.size > 1) return null
        box = box.parent
      }
      return null
    }

    private fun clickable(n: AccessibilityNodeInfo): AccessibilityNodeInfo? {
      var c: AccessibilityNodeInfo? = n
      while (c != null && !c.isClickable) c = c.parent
      return c
    }

    private fun find(root: AccessibilityNodeInfo, match: (AccessibilityNodeInfo) -> Boolean) =
      findAll(root, 1, match).firstOrNull()

    private fun findAll(
      root: AccessibilityNodeInfo,
      limit: Int = Int.MAX_VALUE,
      match: (AccessibilityNodeInfo) -> Boolean,
    ): List<AccessibilityNodeInfo> {
      val out = ArrayList<AccessibilityNodeInfo>()
      val queue = ArrayDeque<AccessibilityNodeInfo>()
      queue.add(root)
      var visited = 0
      while (queue.isNotEmpty() && visited < MAX_NODES && out.size < limit) {
        val n = queue.removeFirst()
        visited++
        if (match(n)) out += n
        for (i in 0 until n.childCount) n.getChild(i)?.let(queue::add)
      }
      return out
    }

    private val allowedUntil = ConcurrentHashMap<CriticalPoint, Long>()

    /**
     * HaltNow itself is sending the user to [point] to grant something it needs: don't
     * trigger there for [ms]. Every other point stays protected.
     */
    fun allow(point: CriticalPoint, ms: Long) {
      allowedUntil[point] = System.currentTimeMillis() + ms
    }
  }
}

/** Detection words in the phone's language, read from the system apps' own resources. */
internal object Vocabulary {

  fun load(context: Context): TamperVocab {
    val label = context.getString(R.string.app_name)
    val d = TamperVocab(label = label)
    val pm = context.packageManager
    val res = TamperDetector.WATCHED.mapNotNull { pkg -> runCatching { pkg to pm.getResourcesForApplication(pkg) }.getOrNull() }

    fun words(english: Set<String>, vararg names: String): Set<String> = buildSet {
      addAll(english)
      for ((pkg, r) in res) for (name in names) {
        val id = r.getIdentifier(name, "string", pkg)
        if (id != 0) runCatching { r.getString(id) }.getOrNull()?.takeIf { '%' !in it }?.let(::add)
      }
    }

    /** A system title with the app's name in it ("… for %1$s?"). */
    fun named(english: Set<String>, vararg names: String): Set<String> = buildSet {
      addAll(english)
      for ((pkg, r) in res) for (name in names) {
        val id = r.getIdentifier(name, "string", pkg)
        if (id != 0) runCatching { r.getString(id, label) }.getOrNull()?.let(::add)
      }
    }

    return d.copy(
      specialAccessDialog = named(d.specialAccessDialog, "notification_listener_security_warning_title"),
      accessibilityPage = named(d.accessibilityPage, "accessibility_service_primary_switch_title", "accessibility_shortcut_title"),
      ownTexts = setOf(
        context.getString(R.string.guard_service_summary),
        context.getString(R.string.guard_service_description),
      ),
      appInfo = words(d.appInfo, "force_stop", "uninstall_text", "clear_user_data_text", "clear_cache_btn_text", "disable_text"),
      runningApp = words(d.runningApp, "runningservicedetails_settings_title", "service_stop_description"),
      deviceAdminOff = words(d.deviceAdminOff, "remove_device_admin"),
      deviceAdminOn = words(d.deviceAdminOn, "add_device_admin"),
      dateTime = words(d.dateTime, "date_time_auto", "zone_auto_title"),
      resetPreferences = words(d.resetPreferences, "reset_app_preferences"),
      mockLocation = words(d.mockLocation, "mock_location_app", "select_application"),
      developerOptions = words(d.developerOptions, "development_settings_title", "enable_adb"),
      users = words(d.users, "multiple_users_main_switch_title", "user_add_user_menu", "guest_new_guest"),
      privateSpace = words(
        d.privateSpace,
        "private_space_description",
        "private_space_lock_setup_title",
        "private_space_setting_up_text",
        "private_space_lock_title",
        "private_space_auto_lock_title",
        "private_space_hide_page_title",
        "private_space_delete_title",
      ),
      removeAccess = words(d.removeAccess, "remove_access"),
      appNotifications = words(d.appNotifications, "app_notifications_title", "app_notification_field"),
      notificationHistory = words(d.notificationHistory, "notification_history"),
      locationCard = words(
        d.locationCard,
        "safety_center_background_location_access_reminder_title",
        "safety_center_background_location_access_notification_title",
      ),
      dismissCard = words(d.dismissCard, "safety_center_issue_card_dismiss_button"),
      notificationSheet = words(d.notificationSheet, "inline_turn_off_notifications", "inline_stop_button"),
      batteryDialog = words(d.batteryDialog, "high_power_prompt_title"),
      notificationChannel = words(d.notificationChannel, "notification_switch_label"),
      modePage = words(d.modePage, "mode_interruption_filter_title", "zen_mode_automatic_trigger_title"),
      modeTrigger = setOf(context.getString(R.string.dnd_rule_trigger)),
      externalDisplay = words(d.externalDisplay, "external_display_settings_title"),
      externalDisplaySettings = words(
        d.externalDisplaySettings,
        "external_display_use_title",
        "external_display_not_found_footer",
        "external_display_no_display_connected_screen_title",
        "external_display_no_display_connected_screen_summary",
        "external_display_connection_preference_desktop",
        "external_display_connection_preference_mirroring",
        "external_display_size",
        "external_display_rotation",
        "external_display_resolution_settings_title",
        "external_display_resolution_refresh_rate_settings_title",
        "external_display_topology",
        "external_display_mirroring_title",
      ),
      usbDebuggingDialog = words(
        d.usbDebuggingDialog,
        "adb_warning_title",
        "adb_keys_warning_message",
        "adbwifi_warning_title",
        "adb_pairing_device_dialog_title",
      ),
      wirelessDebugging = words(d.wirelessDebugging, "adb_wireless_settings", "enable_adb_wireless"),
      wirelessDebuggingSettings = words(
        d.wirelessDebuggingSettings,
        "wireless_debugging_main_switch_title",
        "adb_pair_method_qrcode_title",
        "adb_pair_method_code_title",
        "adb_wireless_ip_addr_preference_title",
        "adb_wireless_list_empty_off",
      ),
      cancel = words(d.cancel, "cancel") + context.getString(android.R.string.cancel),
      usageAccess = words(d.usageAccess, "permit_usage_access"),
      privacyPanel = words(
        d.privacyPanel,
        "privacy_dialog_close_app_button",
        "privacy_dialog_manage_permissions",
        "privacy_dialog_manage_service",
      ),
    )
  }
}
