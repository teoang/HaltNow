package io.github.teoang.haltnow.guard

import android.accessibilityservice.AccessibilityService
import android.app.KeyguardManager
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
import io.github.teoang.haltnow.core.TamperDetector
import io.github.teoang.haltnow.core.TamperHit
import io.github.teoang.haltnow.core.TamperVocab
import io.github.teoang.haltnow.core.ThreatEffect
import io.github.teoang.haltnow.core.ThreatStep
import io.github.teoang.haltnow.core.ThreatWatch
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

  /** Changed by the main thread only. */
  @Volatile private var watch = ThreatWatch()
  private var scanQueued = false
  private var lastScan = 0L

  /** For the Diagnostic log: the last ones written. */
  private var freeBefore = emptySet<CriticalPoint>()
  private var wordsBefore = ""

  val isOpen get() = watch.isOpen

  private val scanRunnable = Runnable { safe { scan() } }

  fun start() = go(
    watch.restore(
      store.getString(KEY_POINT, null)?.let { p ->
        runCatching { TamperHit(CriticalPoint.valueOf(p), store.getString(KEY_PKG, "")!!) }.getOrNull()
      },
    ),
  )

  fun stop() = handler.removeCallbacksAndMessages(null)

  /** Any thread. */
  val isActive get() = active()

  private fun active(): Boolean = app.repository.state.value.settings.preventBypasses

  /** Returns true when the event was about a critical point (the guard can skip it). */
  fun onEvent(e: AccessibilityEvent): Boolean {
    val pkg = e.packageName?.toString() ?: return false
    if (!watch.concerns(pkg)) return false
    if (!active()) return false
    if (e.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED && opening(e, pkg)) return true
    // Already covered, and the next look is on its way. An app closing a page is slow to answer, and the
    // banner can't be drawn while the main thread waits for it.
    if (isOpen && scanQueued) return true
    when (e.eventType) {
      AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED, AccessibilityEvent.TYPE_WINDOWS_CHANGED -> scan()
      // A page that is filling in is read right away, then at most every 80 ms.
      else -> queueScan((lastScan + SCAN_GAP_MS - SystemClock.elapsedRealtime()).coerceIn(0, SCAN_GAP_MS))
    }
    return isOpen
  }

  /** Reacts to a page the event itself names, without waiting to read it (#33). */
  private fun opening(e: AccessibilityEvent, pkg: String): Boolean {
    val point = TamperDetector.detectOpening(pkg, e.className?.toString(), e.text.map { it.toString() }, vocab) ?: return false
    val step = watch.opening(TamperHit(point, pkg), exceptions())
    go(step)
    return step.effects.isNotEmpty()
  }

  /** Any thread: whether [e] alone names a page to cover. */
  fun names(e: AccessibilityEvent): Boolean {
    if (e.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED || !active()) return false
    val pkg = e.packageName?.toString() ?: return false
    val point = TamperDetector.detectOpening(pkg, e.className?.toString(), e.text.map { it.toString() }, vocab) ?: return false
    return watch.opening(TamperHit(point, pkg), free()).effects.isNotEmpty()
  }

  /**
   * Any thread: whether the window [e] comes from is a page of Settings to cover, asked to the window
   * itself as Android may not list it yet. Only a page with HaltNow's name on it is read.
   */
  fun shows(e: AccessibilityEvent): Boolean {
    var root = e.source ?: return false
    var steps = 0
    while (steps++ < MAX_DEPTH) root = root.parent ?: break
    val named = root.findAccessibilityNodeInfosByText(vocab.label).orEmpty().mapNotNull { it.text?.toString() }
    if (named.isEmpty()) return false
    val free = free()
    // The words of its Accessibility page have the name in them. Any other page has to be read whole.
    return covers(named, free) == CriticalPoint.CP31_ACCESSIBILITY_PAGE || covers(texts(root), free) != null
  }

  private fun covers(texts: List<String>, free: Set<CriticalPoint>) =
    watch.covers(listOf(WindowSnap(TamperDetector.SETTINGS, texts)), free, vocab)

  fun recheck() = safe { scan() }

  private fun queueScan(delay: Long) {
    if (scanQueued) return
    scanQueued = true
    handler.postDelayed(scanRunnable, delay)
  }

  private fun scan() {
    // This look is the one that was on its way: what it finds says when to look next.
    handler.removeCallbacks(scanRunnable)
    scanQueued = false
    check()
    lastScan = SystemClock.elapsedRealtime()
  }

  private fun check() {
    if (!active()) return go(watch.off())
    val windows = snapshot()
    val step = watch.seen(windows, exceptions(), vocab, SystemClock.elapsedRealtime())
    if (step.effects.isEmpty()) logWords(windows)
    go(step)
  }

  private fun go(step: ThreatStep) {
    watch = step.state
    step.effects.forEach(::run)
  }

  private fun run(e: ThreatEffect) {
    when (e) {
      ThreatEffect.Cover -> guard.showProtected()
      is ThreatEffect.Save -> persist(e.hit)
      is ThreatEffect.Forget -> {
        DiagnosticLog.log("strict") { "closed ${e.point.name}" }
        disk.execute { store.edit().clear().commit() }
        guard.onProtectedClosed()
      }
      is ThreatEffect.GoBack -> {
        DiagnosticLog.log("strict") { "go back, ${e.from.name}" }
        service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK)
      }
      ThreatEffect.CloseShade -> {
        DiagnosticLog.log("strict") { "close the notification shade" }
        service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_DISMISS_NOTIFICATION_SHADE)
      }
      ThreatEffect.GoHome -> goHome()
      ThreatEffect.RestartSettings -> restartSettings()
      is ThreatEffect.TapCard -> tapCard(e.hit, e.target)
      is ThreatEffect.TapCancel -> tapCancel(e.hit, e.target)
      is ThreatEffect.LookAgain -> queueScan(e.ms)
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

  /** Closes only HaltNow's card (#3), never another one: see [findCardDismissButton]. */
  private fun tapCard(hit: TamperHit, target: Set<String>) {
    val x = roots(hit.pkg).firstNotNullOfOrNull { findCardDismissButton(it, vocab, target) }
    val worked = x?.performAction(AccessibilityNodeInfo.ACTION_CLICK) == true
    DiagnosticLog.log("strict") { "${if (worked) "close only the card" else if (x != null) "the card can't be tapped" else "the card has no X"}, ${hit.point.name}" }
    go(watch.cardTapped(found = x != null, SystemClock.elapsedRealtime()))
  }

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
  private fun tapCancel(hit: TamperHit, target: Set<String>) {
    for (r in roots(hit.pkg)) {
      if (TamperDetector.detect(listOf(WindowSnap(hit.pkg, texts(r))), vocab)?.point != hit.point) continue
      val btn = find(r) { n ->
        val t = n.text?.toString()?.trim()
        val d = n.contentDescription?.toString()?.trim()
        target.any { it.equals(t, ignoreCase = true) || it.equals(d, ignoreCase = true) }
      }?.let(::clickable) ?: continue
      go(watch.cancelTapped(SystemClock.elapsedRealtime()))
      DiagnosticLog.log("strict") { "tap Cancel, ${hit.point.name}" }
      btn.performAction(AccessibilityNodeInfo.ACTION_CLICK)
      return
    }
  }

  /**
   * Relaunches the Settings tasks on innocent pages with CLEAR_TASK, destroying whatever was
   * stacked in them. Settings uses two task affinities: the home page has its own, the pages
   * opened directly (Accessibility, App info…) share the other one.
   */
  private fun restartSettings() {
    DiagnosticLog.log("strict") { "restart Settings" }
    for (action in listOf(Settings.ACTION_ACCESSIBILITY_SETTINGS, Settings.ACTION_SETTINGS)) {
      service.startActivity(Intent(action).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK))
    }
  }

  /**
   * Home does nothing on the lock screen, and the restarted Settings would be in front after
   * unlocking: the launcher is opened behind it instead.
   */
  private fun goHome() {
    if (service.getSystemService(KeyguardManager::class.java).isKeyguardLocked) {
      service.startActivity(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    } else {
      service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_HOME)
    }
  }

  /** Written at once, but off the main thread: the cover never waits for the disk. */
  private fun persist(hit: TamperHit) {
    DiagnosticLog.log("strict") { "protected screen ${hit.point.name} in ${hit.pkg}" }
    disk.execute { store.edit().putString(KEY_POINT, hit.point.name).putString(KEY_PKG, hit.pkg).commit() }
  }

  /** The points left open right now. */
  private fun exceptions(): Set<CriticalPoint> {
    val free = free()
    if (free != freeBefore) DiagnosticLog.log("strict") { "pages left open, as something is missing: ${free.map { it.name }}" }
    freeBefore = free
    return free
  }

  /** Any thread. */
  private fun free(): Set<CriticalPoint> {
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
    private const val MAX_DEPTH = 40
    private const val SCAN_GAP_MS = 80L
    /** One thread, so a threat opened and closed is always written in that order. */
    private val disk = Executors.newSingleThreadExecutor()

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
      accessCard = words(
        d.accessCard,
        "accessibility_access_reminder_notification_title",
        "notification_listener_reminder_notification_title",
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
