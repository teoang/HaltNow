package io.github.teoang.haltnow.guard


import io.github.teoang.haltnow.ui.hapticForChanges
import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.app.ActivityManager
import android.app.KeyguardManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Path
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import io.github.teoang.haltnow.HaltNowApp
import io.github.teoang.haltnow.MainActivity
import io.github.teoang.haltnow.core.ActivateEmergencyMode
import io.github.teoang.haltnow.core.BlockEngine
import io.github.teoang.haltnow.core.BlockReason
import io.github.teoang.haltnow.core.Browsers
import io.github.teoang.haltnow.core.Shorts
import io.github.teoang.haltnow.core.Reels
import io.github.teoang.haltnow.core.WhatsApp
import io.github.teoang.haltnow.core.AppState
import io.github.teoang.haltnow.R
import io.github.teoang.haltnow.core.Conditions
import io.github.teoang.haltnow.core.NewApps
import io.github.teoang.haltnow.core.UsageCounter
import io.github.teoang.haltnow.core.LockScreen
import io.github.teoang.haltnow.core.UsageFromEvents
import java.time.ZoneId
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * Blocking. Runs on the main thread of the accessibility service:
 * - finds the app in front on every window change and blocks it if a rule says so;
 * - reads the address bar of supported browsers and blocks listed websites;
 * - counts time and opens for limits, and re-checks every second, so a limit that runs out
 *   or a schedule that starts blocks the app while it's in use.
 *
 * Every entry point catches everything: a crash would make Android unbind the service.
 */
class Guard(private val service: GuardService) {

  private val app = service.application as HaltNowApp
  private val repo = app.repository
  private val installed = app.installedApps
  private val handler = Handler(Looper.getMainLooper())
  private val overlay = OverlayHost(service)
  private val keyguard = service.getSystemService(KeyguardManager::class.java)

  private val alwaysAllowed: Set<String> get() = installed.alwaysAllowed()
  private val browsers: Set<String> get() = installed.browsers()

  /** The app in front. */
  private var foreground: String? = null
  /** Packages currently visible in any application window (split screen, behind dialogs). */
  private var visiblePackages: Set<String> = emptySet()
  private val usageSource = UsageSource(service)

  private var banner: Banner? = null
  private var lastGlobalAction = 0L
  private var lastSiteCheck = 0L
  private var siteBacks = 0
  private var lastFlush = 0L
  private var lastEffects = 0L
  private var lastStats = 0L
  @Volatile private var statsDay: String? = null
  private var lastUsageDayStart = 0L
  private var lastUsageProfiles: List<io.github.teoang.haltnow.core.Profile>? = null
  private var lastUsageSpans: Map<String, List<io.github.teoang.haltnow.core.Span>>? = null
  private var lastUsageForeground: String? = null

  val anti = AntiTamper(service, this)

  private val ticker = object : Runnable {
    override fun run() {
      safe { tick() }
      handler.postDelayed(this, 1000)
    }
  }

  private val receiver = object : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
      safe {
        when (intent.action) {
          Intent.ACTION_SCREEN_OFF -> {
            countUsage(force = true)
            app.scope.launch(Dispatchers.IO) { safe { repo.flushUsage() } }
            refreshStats(save = true)
            handler.removeCallbacks(ticker)
            app.places.sync(repo.state.value, repo.now(), screenOn = false)
          }
          Intent.ACTION_SCREEN_ON, Intent.ACTION_USER_PRESENT -> {
            lastStats = 0L
            handler.removeCallbacks(ticker)
            handler.post(ticker)
            app.places.sync(repo.state.value, repo.now(), screenOn = true)
            evaluate()
          }
          Intent.ACTION_PACKAGE_ADDED, Intent.ACTION_PACKAGE_REMOVED, Intent.ACTION_PACKAGE_CHANGED -> {
            installed.invalidate()
            val added = intent.action == Intent.ACTION_PACKAGE_ADDED && !intent.getBooleanExtra(Intent.EXTRA_REPLACING, false)
            val pkg = if (added) intent.data?.schemeSpecificPart else null
            app.scope.launch(Dispatchers.IO) {
              safe {
                // Before catching the new app: one in a category with a rule follows its category.
                app.categories.refresh()
                pkg?.let { catchNewApps(setOf(it)) }
                saveKnownPackages()
              }
            }
          }
        }
      }
    }
  }

  fun start() = safe {
    overlay.prepare()
    service.registerReceiver(
      receiver,
      IntentFilter().apply {
        addAction(Intent.ACTION_SCREEN_OFF)
        addAction(Intent.ACTION_SCREEN_ON)
        addAction(Intent.ACTION_USER_PRESENT)
      },
    )
    service.registerReceiver(
      receiver,
      IntentFilter().apply {
        addAction(Intent.ACTION_PACKAGE_ADDED)
        addAction(Intent.ACTION_PACKAGE_REMOVED)
        addAction(Intent.ACTION_PACKAGE_CHANGED)
        addDataScheme("package")
      },
    )
    handler.post(ticker)
    anti.start()
    evaluate()
    handler.postDelayed(
      { safe { overlay.warmUp { BannerScreen(Banner.Protected, {}, {}, autoConfirmSeconds = 0) } } },
      400,
    )
    // Apps installed while HaltNow wasn't running: off the synchronous boot path.
    handler.postDelayed(
      {
        safe {
          catchNewApps(NewApps.appeared(knownPackages(), installed.launchablePackages()))
          saveKnownPackages()
        }
      },
      2_000,
    )
  }

  fun stop() = safe {
    handler.removeCallbacksAndMessages(null)
    runCatching { service.unregisterReceiver(receiver) }
    countUsage(force = true)
    repo.flushUsage()
    overlay.destroy()
    anti.stop()
    app.places.stop()
  }

  fun onEvent(e: AccessibilityEvent) = safe {
    if (anti.onEvent(e)) return@safe
    when (e.eventType) {
      AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED -> {
        // The event names the app before the window list catches up with it: check it first,
        // so the banner covers a blocked app on its very first frame.
        e.packageName?.toString()?.let { if (isAppEvent(e)) checkApp(it) }
        evaluate()
      }
      AccessibilityEvent.TYPE_WINDOWS_CHANGED -> evaluate()
      AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED, AccessibilityEvent.TYPE_VIEW_TEXT_CHANGED -> {
        val pkg = e.packageName?.toString() ?: return@safe
        if (watchesContent(pkg) && (pkg == foreground || pkg in visiblePackages)) checkSiteSoon()
      }
    }
  }

  // ---- Decisions ----

  private fun conditions() = Conditions(repo.now(), ZoneId.systemDefault(), repo.usage.value, app.places.status())

  /** Re-reads which app is in front and blocks it if needed. */
  fun evaluate() {
    val visible = visibleApps()
    visiblePackages = visible.mapTo(HashSet()) { it.pkg }
    // A window that is just being added has no content yet: look again very soon, so the
    // banner doesn't wait for the app's next event.
    if (unreadWindows && evaluateRetries < 20) {
      evaluateRetries++
      handler.removeCallbacks(retryEvaluate)
      handler.postDelayed(retryEvaluate, 16)
    } else if (!unreadWindows) {
      evaluateRetries = 0
    }
    val top = topWindow(visible)
    if (top != null) {
      if (top.pkg != foreground) switchTo(top.pkg)
      checkApp(top.pkg, top.root, isFocused = true)
    }
    // A blocked app, unsupported browser, or blocked site/section stays blocked while any of its
    // windows is on screen, also behind a dialog of another app or in split screen.
    if (overlay.isShown) return
    for (w in visible) {
      if (w === top || w.pkg in alwaysAllowed) continue
      checkApp(w.pkg, w.root, isFocused = false)
      if (overlay.isShown) return
    }
  }

  private fun switchTo(pkg: String) {
    countUsage()
    foreground = pkg
    siteBacks = 0
    repo.updateUsage(persist = false) { UsageCounter.clearActiveOpen(it) }
  }

  private fun checkApp(pkg: String, root: AccessibilityNodeInfo? = null, isFocused: Boolean = true) {
    if (pkg in alwaysAllowed) return
    val state = repo.state.value
    val c = conditions()
    val reason = BlockEngine.decideApp(state, pkg, c, alwaysAllowed)
      ?: BlockEngine.decideBrowser(state, pkg, browsers, c)
    if (reason != null) {
      block(Banner.Blocked(installed.label(pkg), reason), GlobalAction.HOME)
      return
    }
    if (watchesContent(pkg)) checkSite(pkg, root, isFocused)
  }

  /**
   * Apps whose content is read: browsers for the address, YouTube and Instagram for their players,
   * YouTube also for its Subscriptions tab, WhatsApp for its Updates and Communities.
   */
  private fun watchesContent(pkg: String) =
    Browsers.isSupported(pkg) || pkg == Shorts.YOUTUBE || pkg == Reels.INSTAGRAM || pkg == WhatsApp.PACKAGE

  private fun checkSiteSoon() {
    val now = SystemClock.elapsedRealtime()
    if (now - lastSiteCheck < 250) {
      handler.removeCallbacks(siteCheck)
      handler.postDelayed(siteCheck, 250)
      return
    }
    lastSiteCheck = now
    checkVisibleSites()
  }

  private val siteCheck = Runnable { safe { lastSiteCheck = SystemClock.elapsedRealtime(); checkVisibleSites() } }

  private fun checkVisibleSites() {
    val visible = visibleApps()
    visiblePackages = visible.mapTo(HashSet()) { it.pkg }
    if (visible.isEmpty()) {
      foreground?.takeIf(::watchesContent)?.let { checkSite(it) }
      return
    }
    val top = topWindow(visible)
    if (top != null && watchesContent(top.pkg)) {
      checkSite(top.pkg, top.root, isFocused = true)
      if (overlay.isShown) return
    }
    for (w in visible) {
      if (w === top || !watchesContent(w.pkg)) continue
      checkSite(w.pkg, w.root, isFocused = false)
      if (overlay.isShown) return
    }
  }

  private fun checkSite(pkg: String, root: AccessibilityNodeInfo? = null, isFocused: Boolean = true) {
    if (pkg == Shorts.YOUTUBE) {
      checkSections(
        { checkPlayerApp(pkg, root, Shorts.playerIds, R.string.shorts_label, BlockEngine::decideShorts, isFocused) },
        { checkPlayerApp(pkg, root, ::onSubscriptionsTab, R.string.youtube_subscriptions_label, BlockEngine::decideYouTubeSubscriptions, isFocused) },
      )
      return
    }
    if (pkg == Reels.INSTAGRAM) {
      checkSections({ checkPlayerApp(pkg, root, Reels.viewerIds, R.string.reels_label, BlockEngine::decideReels, isFocused) })
      return
    }
    if (pkg == WhatsApp.PACKAGE) {
      checkSections(
        { checkPlayerApp(pkg, root, WhatsApp.updatesIds, R.string.whatsapp_updates_label, BlockEngine::decideWhatsAppUpdates, isFocused) },
        { checkPlayerApp(pkg, root, WhatsApp.communitiesIds, R.string.whatsapp_communities_label, BlockEngine::decideWhatsAppCommunities, isFocused) },
      )
      return
    }
    val bar = readBar(pkg, root) ?: return
    val host = Browsers.hostFromBar(bar.text, bar.isFocused) ?: return
    val state = repo.state.value
    val c = conditions()
    val reason = when {
      bar.isFocused -> null
      Shorts.isShortsUrl(bar.text) -> BlockEngine.decideShorts(state, c)
      Shorts.isSubscriptionsUrl(bar.text) -> BlockEngine.decideYouTubeSubscriptions(state, c)
      Reels.isReelsUrl(bar.text) -> BlockEngine.decideReels(state, c)
      else -> null
    } ?: BlockEngine.decideSite(state, bar.text.toString(), c)
    if (reason == null) {
      siteBacks = 0
      return
    }
    val what = when (reason.kind) {
      BlockReason.Kind.SHORTS -> service.getString(R.string.shorts_label)
      BlockReason.Kind.YOUTUBE_SUBSCRIPTIONS -> service.getString(R.string.youtube_subscriptions_label)
      BlockReason.Kind.REELS -> service.getString(R.string.reels_label)
      else -> reason.link ?: host.removePrefix("www.")
    }
    // The blocked page is replaced by the browser's new tab page, in the same tab: Back or Home
    // left the tab in place, and reopening the browser blocked it again (#58).
    block(Banner.Blocked(what, reason), GlobalAction.NONE)
    if (!replaceWithNeutralPage(pkg, bar)) service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_HOME)
    handler.postDelayed(siteCheck, 700)
  }

  private fun readBar(pkg: String, root: AccessibilityNodeInfo? = null): AccessibilityNodeInfo? {
    val node = root ?: rootOf(pkg) ?: return null
    for (id in Browsers.urlBarIds(pkg)) {
      node.findAccessibilityNodeInfosByViewId(id).firstOrNull()?.let { return it }
    }
    return null
  }

  /**
   * The sections of one app, checked in turn until one blocks. Back is counted across them, so
   * after a few tries in any of them the app is left: it is reset only when none is shown.
   */
  private fun checkSections(vararg checks: () -> Boolean) {
    if (checks.none { it() }) siteBacks = 0
  }

  private fun checkPlayerApp(
    pkg: String,
    root: AccessibilityNodeInfo?,
    ids: List<String>,
    label: Int,
    decide: (AppState, Conditions) -> BlockReason?,
    isFocused: Boolean,
  ): Boolean =
    checkPlayerApp(pkg, root, { r -> ids.any { id -> r.findAccessibilityNodeInfosByViewId(id).any { it.isVisibleToUser } } }, label, decide, isFocused)

  /** YouTube's Subscriptions tab is open: the selected button of the bottom bar is named so. */
  private fun onSubscriptionsTab(root: AccessibilityNodeInfo): Boolean {
    val bar = root.findAccessibilityNodeInfosByViewId(Shorts.tabBarId).firstOrNull { it.isVisibleToUser } ?: return false
    val selected = ArrayList<String>()
    fun visit(n: AccessibilityNodeInfo, depth: Int) {
      if (n.isSelected) n.contentDescription?.let { selected += it.toString() }
      if (depth < 4) for (i in 0 until n.childCount) n.getChild(i)?.let { visit(it, depth + 1) }
    }
    visit(bar, 0)
    return Shorts.isSubscriptionsTab(selected)
  }

  /**
   * A section inside an app (YouTube Shorts #27 and Subscriptions, Instagram Reels, WhatsApp's
   * Updates and Communities), told by [shown]: Back leaves it, the rest of the app stays usable.
   * When the window is not focused (e.g. split screen), Back would go to the other window, so
   * Home is used instead. Returns whether it blocked.
   */
  private fun checkPlayerApp(
    pkg: String,
    root: AccessibilityNodeInfo?,
    shown: (AccessibilityNodeInfo) -> Boolean,
    label: Int,
    decide: (AppState, Conditions) -> BlockReason?,
    isFocused: Boolean,
  ): Boolean {
    val reason = decide(repo.state.value, conditions()) ?: return false
    val node = root ?: rootOf(pkg) ?: return false
    if (!shown(node)) return false
    siteBacks++
    val action = if (isFocused && siteBacks <= 3) GlobalAction.BACK else GlobalAction.HOME
    block(Banner.Blocked(service.getString(label), reason), action)
    handler.postDelayed(siteCheck, 700)
    return true
  }

  // ---- Windows ----

  private class AppWindow(val pkg: String, val focused: Boolean, val active: Boolean, val root: AccessibilityNodeInfo)

  private var unreadWindows = false
  private var evaluateRetries = 0
  private val retryEvaluate = Runnable { safe { evaluate() } }

  /** App windows on screen, topmost first. Sets [unreadWindows] if some have no content yet. */
  private fun visibleApps(): List<AppWindow> {
    unreadWindows = false
    return service.windows.mapNotNull { w ->
      if (w.type != AccessibilityWindowInfo.TYPE_APPLICATION) return@mapNotNull null
      val root = w.root
      val pkg = root?.packageName?.toString()
      if (root == null || pkg == null) {
        unreadWindows = true
        return@mapNotNull null
      }
      AppWindow(pkg, w.isFocused, w.isActive, root)
    }
  }

  /** The focused app window on the default display; falls back to the topmost app window. */
  private fun topWindow(apps: List<AppWindow>): AppWindow? =
    apps.firstOrNull { it.focused } ?: apps.firstOrNull { it.active } ?: apps.firstOrNull()

  /**
   * Whether a window-state event comes from an app window. Windows already listed say so by
   * their type; a brand-new window isn't listed yet, and only activities are that fast.
   * Overlays of other kinds (chat heads, floating widgets) are listed and skipped.
   */
  private fun isAppEvent(e: AccessibilityEvent): Boolean {
    // Locked, an app in the background can still send events: only a window on screen counts.
    val w = service.windows.firstOrNull { it.id == e.windowId } ?: return !keyguard.isKeyguardLocked
    return w.type == AccessibilityWindowInfo.TYPE_APPLICATION
  }

  private fun rootOf(pkg: String): AccessibilityNodeInfo? =
    service.windows.firstNotNullOfOrNull { w ->
      if (w.type != AccessibilityWindowInfo.TYPE_APPLICATION) null
      else w.root?.takeIf { it.packageName?.toString() == pkg }
    }

  // ---- Blocking ----

  enum class GlobalAction { HOME, BACK, NONE }

  private var lastNeutralPage = 0L

  /**
   * Types the browser's neutral page into its address bar and confirms it. At most once every
   * 2 s, while the browser is still loading the last one.
   */
  private fun replaceWithNeutralPage(pkg: String, bar: AccessibilityNodeInfo): Boolean {
    val now = SystemClock.elapsedRealtime()
    if (now - lastNeutralPage < 2_000) return true
    lastNeutralPage = now
    bar.performAction(AccessibilityNodeInfo.ACTION_FOCUS)
    bar.performAction(AccessibilityNodeInfo.ACTION_CLICK)
    val args = android.os.Bundle().apply {
      putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, Browsers.neutralPage(pkg))
    }
    // The focused bar can be a new node: look it up again.
    val edit = readBar(pkg)?.takeIf { it.isFocused } ?: bar
    if (!edit.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)) return false
    return edit.performAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_IME_ENTER.id)
  }

  private fun block(b: Banner, action: GlobalAction) {
    // A pinned app can't be left with Home or Back: cover it for good and unpin it.
    if (isPinned()) {
      showBanner(if (b is Banner.Blocked) b.copy(pinned = true) else b)
      unpin()
      recordBlockedAsync(b)
      return
    }
    showBanner(b)
    val now = SystemClock.elapsedRealtime()
    if (now - lastGlobalAction >= 400) {
      lastGlobalAction = now
      val leave = if (action == GlobalAction.HOME && LockScreen.closeWithBack(keyguard.isKeyguardLocked)) GlobalAction.BACK else action
      when (leave) {
        GlobalAction.HOME -> service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_HOME)
        GlobalAction.BACK -> service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK)
        GlobalAction.NONE -> {}
      }
      countUsage(force = true)
    }
    recordBlockedAsync(b)
  }

  private fun recordBlockedAsync(b: Banner) {
    if (b !is Banner.Blocked) return
    app.scope.launch(Dispatchers.IO) { safe { app.stats.recordBlocked(b.what, b.reason.kind) } }
  }

  fun showBanner(b: Banner) {
    if (banner == b && overlay.isShown) return
    val fresh = !overlay.isShown
    banner = b
    handler.removeCallbacks(pinWatch)
    if (b is Banner.Blocked && b.pinned) handler.postDelayed(pinWatch, PIN_WATCH_MS)
    val state = repo.state.value
    val now = repo.now()
    val emergency = if (b is Banner.Blocked && state.settings.emergencyModeEnabled) {
      EmergencyBannerAction(
        durationSeconds = state.settings.emergencyDurationSeconds,
        cooldownLeftMs = state.emergencyCooldownLeft(now),
        onActivate = {
          safe {
            val changes = listOf(ActivateEmergencyMode(repo.now()))
            val queued = repo.submit(changes)
            // Felt like the other changes that matter, before the cover goes away.
            hapticForChanges(changes, queued, repo.now())?.let { overlay.haptic(it) }
            NotificationGuard.running?.apply()
            closeBanner()
          }
        },
      )
    } else null
    overlay.show(opaque = b is Banner.Blocked && b.pinned) {
      BannerScreen(
        b,
        onClose = { safe { closeBanner() } },
        onOpenProfile = { id -> safe { closeBanner(); openProfile(id, (b as? Banner.Blocked)?.reason?.kind) } },
        onOpenApp = { safe { closeBanner(); openApp() } },
        emergency = emergency,
      )
    }
    // Felt once per banner (#37): a firm click for a block, a stronger double buzz for a bypass attempt.
    if (fresh) {
      triggerBannerFeedback(
        banner = b,
        onBlockHaptic = { overlay.haptic(it) },
        onBypassBuzz = { overlay.strongBypassBuzz() },
      )
    }
  }

  fun closeBanner() {
    // A protected screen's banner stays until the screen is verified closed.
    if (banner == Banner.Protected && anti.isOpen) return
    // A pinned blocked app is still right behind the banner.
    if ((banner as? Banner.Blocked)?.pinned == true && isPinned()) return
    banner = null
    overlay.hide()
    // If something blocked is still in front (Home didn't work), block it again.
    handler.postDelayed({ safe { anti.recheck(); evaluate() } }, 150)
  }

  val bannerShown get() = overlay.isShown

  // ---- App pinning ----

  private var lastUnpin = 0L

  private val pinWatch = Runnable { safe { checkPinEnded() } }

  /**
   * The pinned banner has no OK button, since the app is still right behind it. Once the pin
   * ends (by our gesture or by the user), switch to the normal banner and send the app home.
   */
  private fun checkPinEnded() {
    val b = banner as? Banner.Blocked ?: return
    if (!b.pinned || !overlay.isShown) return
    if (isPinned()) {
      handler.postDelayed(pinWatch, PIN_WATCH_MS)
      return
    }
    block(b.copy(pinned = false), GlobalAction.HOME)
  }

  private fun isPinned() =
    service.getSystemService(ActivityManager::class.java).lockTaskModeState == ActivityManager.LOCK_TASK_MODE_PINNED

  /**
   * With gesture navigation, a pinned app is unpinned by swiping up from the bottom edge and
   * holding: do that gesture. With buttons it takes holding Back and Overview together, which
   * can't be injected; the banner leaves the navigation bar free and says how.
   */
  private fun unpin() {
    val now = SystemClock.elapsedRealtime()
    if (now - lastUnpin < 4000 || !gestureNavigation()) return
    lastUnpin = now
    val bounds = service.getSystemService(WindowManager::class.java).currentWindowMetrics.bounds
    val x = bounds.width() / 2f
    val path = Path().apply {
      moveTo(x, bounds.height() - 2f)
      lineTo(x, bounds.height() - bounds.height() / 5f)
    }
    service.dispatchGesture(
      GestureDescription.Builder().addStroke(GestureDescription.StrokeDescription(path, 0, UNPIN_GESTURE_MS)).build(),
      null,
      null,
    )
  }

  private fun gestureNavigation(): Boolean {
    val res = service.resources
    @Suppress("DiscouragedApi")
    val id = res.getIdentifier("config_navBarInteractionMode", "integer", "android")
    return id != 0 && res.getInteger(id) == NAV_MODE_GESTURAL
  }

  private fun openApp() {
    service.startActivity(
      Intent(service, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
    )
  }

  private fun openProfile(id: String, reason: BlockReason.Kind? = null) {
    service.startActivity(
      Intent(service, MainActivity::class.java)
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        .putExtra(MainActivity.EXTRA_OPEN, MainActivity.OPEN_PROFILE)
        .putExtra(MainActivity.EXTRA_PROFILE_ID, id)
        .apply { reason?.let { putExtra(MainActivity.EXTRA_BLOCK_REASON, it.name) } },
    )
  }

  // ---- Time ----

  private fun tick() {
    repo.tick()
    anti.tick()
    countUsage()
    // Locked, the last app seen in front isn't in use: only one shown on top counts (#57).
    val locked = keyguard.isKeyguardLocked
    val visible = if (locked || visiblePackages.size > 1) visibleApps() else null
    val top = visible?.let(::topWindow)
    LockScreen.appToCheck(locked, foreground, if (locked) top?.pkg else null)?.let { checkApp(it) }
    if (!locked && !overlay.isShown && visible != null) {
      for (w in visible) {
        if (w === top || w.pkg in alwaysAllowed) continue
        checkApp(w.pkg, w.root, isFocused = false)
        if (overlay.isShown) break
      }
    }
    val now = SystemClock.elapsedRealtime()
    if (now - lastEffects > 2_000) {
      lastEffects = now
      NotificationGuard.running?.let { safe { it.apply() } }
      safe { DumbphoneLiveUpdate.sync(service, repo.state.value, repo.now()) }
      safe { app.places.sync(repo.state.value, repo.now()) }
    }
    if (now - lastFlush > 30_000) {
      lastFlush = now
      app.scope.launch(Dispatchers.IO) { safe { repo.flushUsage() } }
    }
    if (lastStats == 0L || now - lastStats > 60_000) {
      lastStats = now
      refreshStats()
    }
  }

  /**
   * Today's screen time for Statistics and the ongoing notification. Once a minute while the
   * screen is on: the notification shows minutes, and only changes when they do.
   */
  private fun refreshStats(save: Boolean = false) {
    app.scope.launch(Dispatchers.IO) {
      safe {
        val today = app.stats.refreshToday(save)
        ProtectionService.showScreenTime(service, today?.screenMs)
        // A new day: save the one that just ended in full.
        val day = app.stats.today().toString()
        if (statsDay != null && day != statsDay) app.stats.backfill()
        statsDay = day
      }
    }
  }

  /**
   * Brings today's usage up to date. It comes only from Android's usage events: without Usage
   * access nothing is counted, and the missing permission is shown instead (#59).
   */
  private fun countUsage(force: Boolean = false) {
    if (PermissionCheck.usageAccess(service)) countFromEvents(force)
  }

  /**
   * Today's limits from Android's usage events, counting only the use inside the spans each
   * profile was active (#59). Keeps counting what happened while HaltNow was stopped.
   */
  private fun countFromEvents(force: Boolean = false) {
    val state = repo.state.value
    if (state.profiles.none { it.enabled && it.hasLimits() }) return
    val c = conditions()
    val log = UsageFromEvents.record(repo.usage.value.active, state, c)
    val dayStart = UsageFromEvents.dayStart(state, c.now, c.zone)
    val anyActive = state.profiles.any { it.enabled && it.hasLimits() && BlockEngine.isActive(it, state, c) }
    val sameContext = !force && dayStart == lastUsageDayStart && state.profiles == lastUsageProfiles
    val idleWhileInactive = sameContext && !anyActive && log.byProfile == lastUsageSpans
    val idleOnAllowedApp = sameContext &&
      foreground != null &&
      foreground in alwaysAllowed &&
      foreground == lastUsageForeground &&
      !keyguard.isKeyguardLocked &&
      repo.usage.value.byProfile.values.none { it.activeOpen != null }
    if (idleWhileInactive || idleOnAllowedApp) {
      repo.updateUsage(persist = false) { it.copy(active = log) }
      return
    }
    lastUsageDayStart = dayStart
    lastUsageProfiles = state.profiles
    lastUsageSpans = log.byProfile
    lastUsageForeground = foreground
    val sessions = UsageFromEvents.sessions(usageSource.events(dayStart, c.now), dayStart, c.now)
    val byProfile = UsageFromEvents.usage(state, log, sessions, alwaysAllowed, c)
      .mapValues { (_, u) -> if (u.activeOpen != null && u.activeOpen != foreground) u.copy(activeOpen = null) else u }
    repo.updateUsage(persist = false) { it.copy(byProfile = byProfile, active = log) }
  }

  fun label(pkg: String) = installed.label(pkg)

  // ---- New apps ----

  private val known = service.createDeviceProtectedStorageContext().getSharedPreferences("packages", Context.MODE_PRIVATE)

  private fun knownPackages(): Set<String> = known.getStringSet("known", null).orEmpty()

  private fun saveKnownPackages() {
    known.edit().putStringSet("known", installed.launchablePackages()).apply()
  }

  private fun catchNewApps(pkgs: Set<String>) {
    if (pkgs.isEmpty()) return
    // Only apps a user can open: libraries and overlays installed in the background don't count.
    val launchable = installed.launchablePackages()
    val fresh = pkgs.filter { it != service.packageName && it in launchable }
    if (fresh.isEmpty()) return
    val changes = NewApps.catch(repo.state.value, fresh)
    if (changes.isNotEmpty()) repo.submit(changes)
  }

  companion object {
    /** Long enough for the system to read it as swipe-and-hold. */
    private const val UNPIN_GESTURE_MS = 2500L
    private const val PIN_WATCH_MS = 500L
    private const val NAV_MODE_GESTURAL = 2

    inline fun safe(block: () -> Unit) {
      try {
        block()
      } catch (t: Throwable) {
        android.util.Log.w("HaltNow", "guard", t)
      }
    }
  }
}
