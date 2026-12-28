package io.github.teoang.haltnow.guard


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
import android.os.PowerManager
import android.os.SystemClock
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.core.net.toUri
import io.github.teoang.haltnow.HaltNowApp
import io.github.teoang.haltnow.MainActivity
import io.github.teoang.haltnow.R
import io.github.teoang.haltnow.core.ActivateEmergencyMode
import io.github.teoang.haltnow.core.AppState
import io.github.teoang.haltnow.core.BlockEngine
import io.github.teoang.haltnow.core.BlockReason
import io.github.teoang.haltnow.core.BlockingNow
import io.github.teoang.haltnow.core.Browsers
import io.github.teoang.haltnow.core.Conditions
import io.github.teoang.haltnow.core.LockScreen
import io.github.teoang.haltnow.core.MINUTE_MS
import io.github.teoang.haltnow.core.NewApps
import io.github.teoang.haltnow.core.Opening
import io.github.teoang.haltnow.core.Openings
import io.github.teoang.haltnow.core.PlaceStatus
import io.github.teoang.haltnow.core.Reels
import io.github.teoang.haltnow.core.SetUnblock
import io.github.teoang.haltnow.core.Shorts
import io.github.teoang.haltnow.core.Sites
import io.github.teoang.haltnow.core.UsageCounter
import io.github.teoang.haltnow.core.UsageFromEvents
import io.github.teoang.haltnow.core.Wait
import io.github.teoang.haltnow.core.WhatsApp
import io.github.teoang.haltnow.core.WindowChange
import io.github.teoang.haltnow.ui.components.UnblockSheet
import io.github.teoang.haltnow.ui.hapticForChanges
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Blocking. Runs on the main thread of the accessibility service:
 * - finds the app in front on every window change and blocks it if a rule says so;
 * - reads the address bar of supported browsers and blocks listed websites;
 * - counts time and opens for limits when the apps on screen change and when a limit is about to
 *   run out;
 * - checks again when [io.github.teoang.haltnow.data.Blocking] says something changed, so a limit
 *   that runs out or a schedule that starts blocks the app while it's in use.
 *
 * Every entry point catches everything: a crash would make Android unbind the service.
 */
class Guard(private val service: GuardService) {

  private val app = service.application as HaltNowApp
  private val repo = app.repository
  private val installed = app.installedApps
  private val handler = Handler(Looper.getMainLooper())
  private val overlay = OverlayHost(service)
  private val recents = RecentsDismiss(service, handler, installed::defaultLauncher, ::blockedRecentsLabels)
  private val countdown = CountdownOverlay(service, repo::now)
  private val keyguard = service.getSystemService(KeyguardManager::class.java)

  private val alwaysAllowed: Set<String> get() = installed.alwaysAllowed()
  private val browsers: Set<String> get() = installed.browsers()

  /** The app in front. */
  private var foreground: String? = null
  private var foregroundSince = 0L
  /** Packages currently visible in any application window (split screen, behind dialogs). */
  private var visiblePackages: Set<String> = emptySet()
  private val usageSource = UsageSource(service)
  /** Apps with a window on screen, and today's changes: time in a small window counts until it's gone. */
  private var windowed: Set<String> = emptySet()
  private val windowChanges = ArrayList<WindowChange>()

  private var banner: Banner? = null
  /** Brings back what was just blocked if the user lifts the block while the banner is still up. */
  private var bannerReopen: (() -> Unit)? = null
  private var lastGlobalAction = 0L
  private var lastSiteCheck = 0L
  private var siteBacks = 0
  private var lastFlush = 0L
  @Volatile private var statsDay: String? = null
  /** The rules and places in force since usage was last counted: the time up to now is theirs. */
  private var countedState: AppState? = null
  private var countedPlaces: Map<String, PlaceStatus> = emptyMap()
  private var following: Job? = null

  /** The screen covering an app about to be opened (`Pause before opening`, `Ask how long`). */
  private class Waiting(val pkg: String, val splitScreen: Boolean) {
    val since = SystemClock.elapsedRealtime()
    /** Given up: the screen says goodbye while the app is sent away. */
    var refused = false
  }

  private val silence = WaitingSilence(service)
  private var waiting: Waiting? = null
    set(value) {
      field = value
      if (value != null) silence.start() else silence.stop()
    }
  /** Apps that went through it and are still in use, and when they left the screen. */
  private val passed = HashSet<String>()
  private val passedLeftAt = HashMap<String, Long>()
  /** When the current app's active time limit runs out, while it is in its last minute. */
  private var limitEndsAt: Long? = null

  /** Cached blocked app labels for fast Recents sweeping; invalidated on any blocking change. */
  private var cachedBlockedLabels: Set<String>? = null
  private var cachedBlockedLabelsAt = 0L

  val anti = AntiTamper(service, this)

  /** A time limit runs out about now, if the apps on screen stayed the same. */
  private val limitCheck = Runnable { safe { countUsage(); recheck() } }

  /** A block after the time chosen is over: the app can be opened again. */
  private val breakEnd = Runnable { safe { countUsage() } }

  /** The time left of Dumbphone mode, shown in minutes. */
  private val dumbphoneMinute = Runnable { safe { showDumbphoneTime() } }

  /** Location permission and settings, and registering geofences again: Android doesn't report them all. */
  private val placesTick = object : Runnable {
    override fun run() {
      handler.removeCallbacks(this)
      if (!isScreenOn() || repo.state.value.profiles.none { it.places.isNotEmpty() }) return
      safe { app.places.sync(repo.state.value, repo.now()) }
      handler.postDelayed(this, PLACES_MS)
    }
  }

  private val receiver = object : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
      safe {
        when (intent.action) {
          Intent.ACTION_SCREEN_OFF -> {
            // The seconds don't go by with the screen off, and an app left on it is opened again.
            if (waiting != null) endWaiting(opened = false)
            for (pkg in passed) passedLeftAt.putIfAbsent(pkg, SystemClock.elapsedRealtime())
            countUsage()
            app.scope.launch(Dispatchers.IO) { safe { repo.flushUsage() } }
            refreshStats(save = true)
            handler.removeCallbacks(placesTick)
            handler.removeCallbacks(dumbphoneMinute)
            limitEndsAt = null
            countdown.hide()
            app.places.sync(repo.state.value, repo.now(), screenOn = false)
          }
          Intent.ACTION_SCREEN_ON, Intent.ACTION_USER_PRESENT -> {
            app.places.sync(repo.state.value, repo.now(), screenOn = true)
            // Asleep, Android can deliver a time edge late.
            EdgeAlarm.onEdge(app)
            onScreenOn()
            countUsage()
            recheck()
          }
          Intent.ACTION_TIME_TICK -> refreshStats()
          Intent.ACTION_PACKAGE_ADDED, Intent.ACTION_PACKAGE_REMOVED, Intent.ACTION_PACKAGE_CHANGED -> {
            installed.invalidate()
            cachedBlockedLabels = null
            val added = intent.action == Intent.ACTION_PACKAGE_ADDED && !intent.getBooleanExtra(Intent.EXTRA_REPLACING, false)
            val pkg = if (added) intent.data?.schemeSpecificPart else null
            app.scope.launch(Dispatchers.IO) {
              safe {
                // Before catching the new app: one in a category with a rule follows its category.
                app.refreshCategories()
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
        // Every minute, with the screen on: screen time is shown in minutes.
        addAction(Intent.ACTION_TIME_TICK)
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
    anti.start()
    app.scope.launch(Dispatchers.IO) {
      safe {
        installed.defaultLauncher()
        installed.alwaysAllowed()
        installed.browsers()
        installed.launchable()
      }
    }
    // Left by a process that was stopped: how long it covered the app isn't known.
    repo.updateUsage { l -> l.copy(waits = l.waits.map { if (it.end == null) it.copy(end = it.start) else it }) }
    onScreenOn()
    // Also applies what is blocked right away.
    following = app.scope.launch(Dispatchers.Main) { app.blocking.now.collect { safe { onBlockingChanged() } } }
    handler.postDelayed(
      {
        safe {
          val s = repo.state.value.settings
          val blocked = Banner.Blocked("HaltNow", BlockReason(BlockReason.Kind.LISTED_APP, profileId = "", profileName = "HaltNow", until = repo.now()))
          overlay.warmUp(
            { BannerScreen(blocked, {}, {}, autoConfirmSeconds = 0, theme = s.theme, mascot = s.mascot, onColor = { overlay.coverColor = it }) },
            { BannerScreen(Banner.Protected, {}, {}, autoConfirmSeconds = 0, theme = s.theme) },
          )
        }
      },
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
    following?.cancel()
    runCatching { service.unregisterReceiver(receiver) }
    countUsage()
    handler.removeCallbacks(limitCheck)
    repo.flushUsage()
    banner = null
    bannerReopen = null
    waiting = null
    limitEndsAt = null
    recents.stop()
    overlay.destroy()
    countdown.hide()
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
    if (repo.state.value.settings.clearFromRecents && !overlay.isShown) recents.onEvent(e)
  }

  private fun blockedRecentsLabels(): Set<String> {
    val now = SystemClock.uptimeMillis()
    val cached = cachedBlockedLabels
    if (cached != null && now - cachedBlockedLabelsAt < 1_000L) return cached
    val state = repo.state.value
    val c = conditions()
    val allowed = alwaysAllowed
    val browserPkgs = browsers
    return RecentsDismiss.unambiguousBlockedLabels(installed.launchable()) { pkg ->
      BlockEngine.decideApp(state, pkg, c, allowed) != null ||
        BlockEngine.decideBrowser(state, pkg, browserPkgs, c) != null
    }.also {
      cachedBlockedLabels = it
      cachedBlockedLabelsAt = now
    }
  }

  // ---- Decisions ----

  private fun conditions() = app.blocking.conditions()

  /** Rules, time, place or limits changed what is blocked: the app in use may be blocked now. */
  private fun onBlockingChanged() {
    cachedBlockedLabels = null
    countUsage()
    recheck()
    handler.post(placesTick)
    showDumbphoneTime()
    showCountdown()
  }

  /** Checks what is on screen without waiting for its next event. */
  private fun recheck() {
    evaluate()
    if (overlay.isShown) return
    // Locked, the last app seen in front isn't in use: only one shown on top counts (#57).
    val locked = keyguard.isKeyguardLocked
    LockScreen.appToCheck(locked, foreground, if (locked) topWindow(visibleApps())?.pkg else null)?.let { checkApp(it) }
  }

  private fun onScreenOn() {
    refreshStats()
    handler.post(placesTick)
    showDumbphoneTime()
    showCountdown()
  }

  private fun showDumbphoneTime() {
    handler.removeCallbacks(dumbphoneMinute)
    val now = repo.now()
    DumbphoneLiveUpdate.sync(service, repo.state.value, now)
    val end = repo.state.value.activeQuickBlock(now)?.endsAt ?: return
    if (isScreenOn()) handler.postDelayed(dumbphoneMinute, (end - now - 1) % 60_000 + 1)
  }

  /** Never over a banner: a protected screen is covered during Emergency mode too. */
  private fun showCountdown() {
    if (overlay.isShown || !isScreenOn()) countdown.hide() else countdown.sync(repo.state.value, limitEndsAt)
  }

  private fun isScreenOn() = service.getSystemService(PowerManager::class.java).isInteractive

  /** Re-reads which app is in front and blocks it if needed. */
  fun evaluate() {
    val visible = visibleApps()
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
    onScreen(visible, top)
    checkWaiting(visible, top)
    if (top != null) {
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

  /** Counts usage when the apps on screen change, so the next check for a limit fits them. */
  private fun onScreen(visible: List<AppWindow>, top: AppWindow?) {
    val packages = visible.mapTo(HashSet()) { it.pkg }
    if (!unreadWindows && packages != windowed) {
      val now = repo.now()
      for (pkg in windowed - packages) windowChanges += WindowChange(now, pkg, shown = false)
      for (pkg in packages - windowed) windowChanges += WindowChange(now, pkg, shown = true)
      windowed = packages
    }
    followPassed(packages)
    val switched = top != null && top.pkg != foreground
    if (!switched && packages == visiblePackages) return
    visiblePackages = packages
    if (switched) {
      foreground = top.pkg
      foregroundSince = repo.now()
      siteBacks = 0
      repo.updateUsage(persist = false) { UsageCounter.clearActiveOpens(it) }
    }
    countUsage()
  }

  private fun checkApp(pkg: String, root: AccessibilityNodeInfo? = null, isFocused: Boolean = true) {
    if (pkg in alwaysAllowed) return
    val state = repo.state.value
    val c = conditions()
    val reason = BlockEngine.decideApp(state, pkg, c, alwaysAllowed)
      ?: BlockEngine.decideBrowser(state, pkg, browsers, c)
    if (reason != null) {
      closeSmallWindow(pkg)
      block(Banner.Blocked(installed.label(pkg), reason), GlobalAction.HOME) { openPackage(pkg) }
      return
    }
    if (askFirst(pkg, state, c, isFocused)) return
    if (watchesContent(pkg)) checkSite(pkg, root, isFocused)
  }

  // ---- Before opening ----

  /**
   * Covers [pkg] if it has something to go through before being used: the wait starts again each time
   * it is opened. Returns whether it is covered, or closed.
   */
  private fun askFirst(pkg: String, state: AppState, c: Conditions, isFocused: Boolean): Boolean {
    if (keyguard.isKeyguardLocked || !isScreenOn()) return false
    val w = waiting
    if (w?.refused == true) return w.pkg == pkg
    val opening = Openings.of(state, pkg, c) ?: return false
    if (opening.choices.isEmpty() && hasPassed(pkg)) return false
    val windows = service.windows
    val own = windows.filter { it.type == AccessibilityWindowInfo.TYPE_APPLICATION && it.root?.packageName?.toString() == pkg }
    if (own.isNotEmpty() && own.all { it.isInPictureInPictureMode }) {
      closeSmallWindow(pkg)
      return true
    }
    val split = windows.any { it.type == AccessibilityWindowInfo.TYPE_SPLIT_SCREEN_DIVIDER }
    if (w?.pkg == pkg && w.splitScreen == split) return true
    // Behind a dialog of another app: when it is back in front.
    if (!isFocused && !split) return false
    startWaiting(pkg, opening, split)
    return true
  }

  private fun startWaiting(pkg: String, opening: Opening, split: Boolean) {
    if (waiting != null) recordWait(opened = false)
    val w = Waiting(pkg, split)
    waiting = w
    banner = null
    bannerReopen = null
    passed -= pkg
    val state = repo.state.value
    repo.updateUsage(persist = false) { it.copy(waits = it.waits + Wait(pkg, repo.now())) }
    // Counted without this open, if it already was.
    countUsage()
    val before = repo.usage.value.byProfile.values.maxOfOrNull { it.opensByApp[pkg] ?: 0 } ?: 0
    overlay.show {
      key(w) {
        OpeningScreen(
          app = installed.label(pkg),
          opening = opening,
          times = before + 1,
          splitScreen = split,
          onOpen = { minutes -> safe { open(w, minutes) } },
          onRefuse = { safe { refuse(w) } },
          theme = state.settings.theme,
          mascot = state.settings.mascot,
          onColor = { overlay.coverColor = it },
        )
      }
    }
    limitEndsAt = null
    showCountdown()
  }

  private fun open(w: Waiting, minutes: Int?) {
    if (waiting !== w) return
    passed += w.pkg
    passedLeftAt -= w.pkg
    endWaiting(opened = true)
    if (minutes != null) {
      repo.updateUsage { Openings.start(repo.state.value, w.pkg, minutes, conditions()) }
      countUsage()
    }
    handler.postDelayed({ safe { evaluate() } }, 150)
  }

  private fun refuse(w: Waiting) {
    if (waiting !== w) return
    w.refused = true
    recordWait(opened = false)
    service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_HOME)
    handler.postDelayed(
      {
        safe {
          if (waiting === w) {
            waiting = null
            overlay.hide()
            showCountdown()
            countUsage()
            evaluate()
          }
        }
      },
      GOODBYE_MS,
    )
  }

  private fun endWaiting(opened: Boolean) {
    recordWait(opened)
    waiting = null
    overlay.hide()
    showCountdown()
    countUsage()
  }

  private fun recordWait(opened: Boolean) {
    val now = repo.now()
    repo.updateUsage { l -> l.copy(waits = l.waits.map { if (it.end == null) it.copy(end = now, opened = opened) else it }) }
  }

  /** Whoever leaves the app doesn't wait: the seconds stop, and start again next time. */
  private fun checkWaiting(visible: List<AppWindow>, top: AppWindow?) {
    val w = waiting ?: return
    if (w.refused || unreadWindows || top == null) return
    if (if (w.splitScreen) visible.any { it.pkg == w.pkg } else top.pkg == w.pkg) return
    // The event that names an app comes before its window.
    val age = SystemClock.elapsedRealtime() - w.since
    if (age < OPENING_MS) {
      handler.removeCallbacks(retryEvaluate)
      handler.postDelayed(retryEvaluate, OPENING_MS - age)
    } else {
      endWaiting(opened = false)
    }
  }

  private fun hasPassed(pkg: String): Boolean {
    val left = passedLeftAt[pkg]
    return pkg in passed && (left == null || SystemClock.elapsedRealtime() - left <= SAME_USE_MS)
  }

  /** Coming back from another app soon (a photo, a message) is still the same use. */
  private fun followPassed(packages: Set<String>) {
    if (passed.isEmpty() || unreadWindows || !isScreenOn() || keyguard.isKeyguardLocked) return
    passed.removeAll { !hasPassed(it) }
    for (pkg in passed) {
      if (pkg in packages) passedLeftAt -= pkg else passedLeftAt.putIfAbsent(pkg, SystemClock.elapsedRealtime())
    }
    passedLeftAt.keys.retainAll(passed)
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
    val top = topWindow(visible)
    onScreen(visible, top)
    if (visible.isEmpty()) {
      foreground?.takeIf(::watchesContent)?.let { checkSite(it) }
      return
    }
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
    val window = root ?: rootOf(pkg) ?: return
    val bar = readBar(pkg, window)
    val page = bar?.let { siteBanner(it.address, it.node.isFocused) }
    if (page != null) {
      val address = bar.address?.toString()
      // The blocked page is replaced by the browser's new tab page, in the same tab: Back or Home
      // left the tab in place, and reopening the browser blocked it again (#58).
      block(page, GlobalAction.NONE) { openUrl(pkg, address) }
      if (!replaceWithNeutralPage(pkg, bar.node)) service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_HOME)
      handler.postDelayed(siteCheck, 700)
      return
    }
    // A link previewed over an allowed page: Back closes the preview and leaves the page.
    val previewNode = Browsers.previewId(pkg)
      ?.let { id -> window.findAccessibilityNodeInfosByViewId(id).firstOrNull { it.isVisibleToUser } }
    val previewAddress = Browsers.addressFromBar(previewNode?.text)
    val preview = previewAddress?.let { siteBanner(it, focused = false) }
    if (preview == null) {
      siteBacks = 0
      return
    }
    siteBacks++
    block(preview, if (isFocused && siteBacks <= 3) GlobalAction.BACK else GlobalAction.HOME) { openUrl(pkg, previewAddress) }
    handler.postDelayed(siteCheck, 700)
  }

  /** What to show if the website at [address] is blocked now, or null if it isn't. */
  private fun siteBanner(address: CharSequence?, focused: Boolean): Banner.Blocked? {
    val host = Browsers.hostFromBar(address, focused) ?: return null
    val state = repo.state.value
    val c = conditions()
    val reason = when {
      Shorts.isShortsUrl(address) -> BlockEngine.decideShorts(state, c)
      Shorts.isSubscriptionsUrl(address) -> BlockEngine.decideYouTubeSubscriptions(state, c)
      Reels.isReelsUrl(address) -> BlockEngine.decideReels(state, c)
      else -> null
    } ?: BlockEngine.decideSite(state, address.toString(), c) ?: return null
    val what = when (reason.kind) {
      BlockReason.Kind.SHORTS -> service.getString(R.string.shorts_label)
      BlockReason.Kind.YOUTUBE_SUBSCRIPTIONS -> service.getString(R.string.youtube_subscriptions_label)
      BlockReason.Kind.REELS -> service.getString(R.string.reels_label)
      else -> reason.link ?: host.removePrefix("www.")
    }
    return Banner.Blocked(what, reason)
  }

  private class AddressBar(val node: AccessibilityNodeInfo, val address: CharSequence?)

  private fun readBar(pkg: String, root: AccessibilityNodeInfo? = null): AddressBar? {
    val window = root ?: rootOf(pkg) ?: return null
    for (id in Browsers.urlBarIds(pkg)) {
      window.findAccessibilityNodeInfosByViewId(id).firstOrNull()?.let {
        return AddressBar(it, Browsers.addressFromBar(it.text))
      }
    }
    val tag = Browsers.composeBarTag(pkg) ?: return null
    return findByTag(window, tag)?.let { AddressBar(it, Browsers.addressInDescription(it.contentDescription)) }
  }

  /** Looks for a Compose test tag, level by level. Web pages are skipped: they can be huge. */
  private fun findByTag(root: AccessibilityNodeInfo, tag: String): AccessibilityNodeInfo? {
    val queue = ArrayDeque(listOf(root))
    var seen = 0
    while (queue.isNotEmpty() && seen++ < MAX_TAG_NODES) {
      val node = queue.removeFirst()
      if (node.viewIdResourceName == tag) return node
      if (node.className == "android.webkit.WebView") continue
      for (i in 0 until node.childCount) node.getChild(i)?.let(queue::add)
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
    block(
      Banner.Blocked(service.getString(label), reason),
      action,
      reopen = if (action == GlobalAction.HOME) ({ openPackage(pkg) }) else null,
    )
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

  /** Home leaves a picture-in-picture window where it is, and it would be blocked again and again. */
  private fun closeSmallWindow(pkg: String) {
    for (w in service.windows) {
      if (!w.isInPictureInPictureMode) continue
      w.root?.takeIf { it.packageName?.toString() == pkg }?.performAction(AccessibilityNodeInfo.ACTION_DISMISS)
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
    // Neither does the app just sent away, when the banner opens HaltNow: its last events come
    // late and would put the banner back on top. If it really returns, [evaluate] sees its window.
    val w = service.windows.firstOrNull { it.id == e.windowId }
      ?: return !keyguard.isKeyguardLocked && SystemClock.elapsedRealtime() - leftForHaltNow > LATE_EVENTS_MS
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
    if (Browsers.composeBarTag(pkg) != null) {
      // This bar can't be typed in. If a new tab was opened and the page is still there, leave.
      if (now - lastNeutralPage < NEW_TAB_MS || !openFirefoxTab(pkg)) return false
      lastNeutralPage = now
      return true
    }
    bar.performAction(AccessibilityNodeInfo.ACTION_FOCUS)
    bar.performAction(AccessibilityNodeInfo.ACTION_CLICK)
    val args = android.os.Bundle().apply {
      putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, Browsers.neutralPage(pkg))
    }
    // The focused bar can be a new node: look it up again.
    val edit = readBar(pkg)?.node?.takeIf { it.isFocused } ?: bar
    if (!edit.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)) return false
    if (!edit.performAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_IME_ENTER.id)) return false
    lastNeutralPage = now
    return true
  }

  /** Opens a new tab like the shortcut of Firefox's icon, so the browser stays usable (#58). */
  private fun openFirefoxTab(pkg: String): Boolean = runCatching {
    service.startActivity(
      Intent(Browsers.openTabAction(pkg))
        .setClassName(pkg, "org.mozilla.fenix.IntentReceiverActivity")
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
    )
  }.isSuccess

  private fun block(b: Banner, action: GlobalAction, reopen: (() -> Unit)? = null) {
    // A pinned app can't be left with Home or Back: cover it for good and unpin it.
    if (isPinned()) {
      showBanner(if (b is Banner.Blocked) b.copy(pinned = true) else b, reopen)
      unpin()
      recordBlockedAsync(b)
      return
    }
    showBanner(b, reopen)
    val now = SystemClock.elapsedRealtime()
    if (now - lastGlobalAction >= 400) {
      lastGlobalAction = now
      val leave = if (action == GlobalAction.HOME && LockScreen.closeWithBack(keyguard.isKeyguardLocked)) GlobalAction.BACK else action
      when (leave) {
        GlobalAction.HOME -> service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_HOME)
        GlobalAction.BACK -> service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK)
        GlobalAction.NONE -> {}
      }
      countUsage()
    }
    recordBlockedAsync(b)
  }

  private fun recordBlockedAsync(b: Banner) {
    if (b !is Banner.Blocked) return
    app.scope.launch(Dispatchers.IO) { safe { app.stats.recordBlocked(b.what, b.reason.kind) } }
  }

  fun showBanner(b: Banner, reopen: (() -> Unit)? = null) {
    if (banner == b && overlay.isShown) return
    if (waiting != null) recordWait(opened = false)
    waiting = null
    val fresh = !overlay.isShown
    banner = b
    bannerReopen = reopen
    handler.removeCallbacks(pinWatch)
    if (b is Banner.Blocked && b.pinned) handler.postDelayed(pinWatch, PIN_WATCH_MS)
    val state = repo.state.value
    val now = repo.now()
    val emergency = if (b is Banner.Blocked && state.settings.emergencyModeEnabled) {
      EmergencyBannerAction(
        cooldownLeftMs = state.emergencyCooldownLeft(now),
        onActivate = {
          safe {
            val changes = listOf(ActivateEmergencyMode(repo.now()))
            val queued = repo.submit(changes)
            // Felt like the other changes that matter, before the cover goes away.
            hapticForChanges(changes, queued)?.let { overlay.haptic(it) }
            val action = bannerReopen
            closeBanner()
            action?.invoke()
          }
        },
      )
    } else null
    val target = (b as? Banner.Blocked)?.reason?.target
    overlay.show(opaque = b is Banner.Blocked && b.pinned) {
      // Live: while it is on screen an unblock can be cancelled, or start.
      val live by repo.state.collectAsState()
      val blocking by app.blocking.now.collectAsState()
      val waiting = target?.let { live.unblockWaiting(it, repo.now()) }
      val startsAt = waiting?.startsAt
      LaunchedEffect(target, startsAt) {
        if (target == null || startsAt == null) return@LaunchedEffect
        val wait = startsAt - repo.now()
        if (wait > 0) delay(wait)
        safe {
          repo.tick()
          app.blocking.refresh()
        }
      }
      BannerScreen(
        b,
        onClose = { safe { closeBanner() } },
        onOpenProfile = { id -> safe { closeBanner(); openProfile(id, (b as? Banner.Blocked)?.reason?.kind) } },
        onOpenApp = { safe { closeBanner(); openApp() } },
        emergency = emergency,
        unblock = target?.let { t ->
          UnblockBannerAction(
            waiting = waiting,
            unblocked = t in blocking.unblocked || live.isUnblocked(t, repo.now()),
            now = repo::now,
            onCancel = {
              safe {
                val changes = listOf(SetUnblock(t, null))
                val queued = repo.submit(changes)
                hapticForChanges(changes, queued)?.let { overlay.haptic(it) }
              }
            },
            onUnblocked = {
              safe {
                val action = bannerReopen
                closeBanner()
                action?.invoke()
              }
            },
            sheet = { onDismiss ->
              UnblockSheet(live, t, repo::now, installed::label, onDismiss) { pause ->
                safe {
                  val changes = listOf(SetUnblock(t, pause))
                  val queued = repo.submit(changes)
                  hapticForChanges(changes, queued)?.let { overlay.haptic(it) }
                }
              }
            },
          )
        },
        theme = state.settings.theme,
        mascot = state.settings.mascot,
        onColor = { overlay.coverColor = it },
      )
    }
    limitEndsAt = null
    showCountdown()
    // Felt once per banner (#37): a light rejection for a block, a stronger double buzz for a bypass attempt.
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
    bannerReopen = null
    overlay.hide()
    showCountdown()
    // If something blocked is still in front (Home didn't work), block it again.
    handler.postDelayed({ safe { anti.recheck(); evaluate() } }, 150)
  }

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
    block(b.copy(pinned = false), GlobalAction.HOME, bannerReopen)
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

  /** When a button of the banner last opened HaltNow. */
  private var leftForHaltNow = -LATE_EVENTS_MS

  private fun openApp() {
    leftForHaltNow = SystemClock.elapsedRealtime()
    service.startActivity(
      Intent(service, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
    )
  }

  private fun openProfile(id: String, reason: BlockReason.Kind? = null) {
    leftForHaltNow = SystemClock.elapsedRealtime()
    service.startActivity(
      Intent(service, MainActivity::class.java)
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        .putExtra(MainActivity.EXTRA_OPEN, MainActivity.OPEN_PROFILE)
        .putExtra(MainActivity.EXTRA_PROFILE_ID, id)
        .apply { reason?.let { putExtra(MainActivity.EXTRA_BLOCK_REASON, it.name) } },
    )
  }

  private fun openPackage(pkg: String) {
    val intent = service.packageManager.getLaunchIntentForPackage(pkg) ?: return
    runCatching { service.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
  }

  private fun openUrl(browserPkg: String, address: CharSequence?) {
    val raw = Sites.clean(address?.toString().orEmpty())
    if (raw.isEmpty()) return
    val uri = (if ("://" in raw) raw else "https://$raw").toUri()
    val intent = Intent(Intent.ACTION_VIEW, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    if (runCatching { service.startActivity(Intent(intent).setPackage(browserPkg)) }.isFailure) {
      runCatching { service.startActivity(intent) }
    }
  }

  // ---- Time ----

  /**
   * Today's screen time and unlocks, for Statistics and the ongoing notification.
   */
  private fun refreshStats(save: Boolean = false) {
    app.scope.launch(Dispatchers.IO) {
      safe {
        val today = app.stats.refreshToday(save)
        val elapsed = app.stats.elapsedToday()
        ProtectionService.showToday(service, today?.let { ProtectionService.Today(it.screenMs, it.unlocks, elapsed) })
        // A new day: save the one that just ended in full.
        val day = app.stats.today().toString()
        if (statsDay != null && day != statsDay) app.stats.backfill()
        statsDay = day
      }
    }
  }

  /**
   * Brings today's limits up to date from Android's usage events, counting only the use inside the
   * spans each profile was active (#59). Keeps counting what happened while HaltNow was stopped.
   * Without Usage access nothing is counted, and the missing permission is shown instead.
   */
  private fun countUsage() {
    handler.removeCallbacks(limitCheck)
    handler.removeCallbacks(breakEnd)
    limitEndsAt = null
    val state = repo.state.value
    val c = conditions()
    // Until this moment the rules and places of the last count held, not the ones of now.
    val before = countedState ?: state
    val then = c.copy(places = if (countedState == null) c.places else countedPlaces)
    countedState = state
    countedPlaces = c.places
    if (!PermissionCheck.usageAccess(service) ||
      (before.profiles.none { it.enabled && it.hasLimits() } && state.profiles.none { it.enabled && it.hasLimits() })
    ) {
      showCountdown()
      return
    }
    val log = UsageFromEvents.record(repo.usage.value.active, before, then)
    val dayStart = UsageFromEvents.dayStart(state, c.now, c.zone)
    val events = usageSource.events(dayStart, c.now)
    val waits = repo.usage.value.waits.filter { (it.end ?: c.now) >= dayStart }
    val sessions = UsageFromEvents.withoutWaits(UsageFromEvents.sessions(events, dayStart, c.now), waits, c.now)
    windowChanges.removeAll { it.time < dayStart || it.time > c.now }
    val behind = UsageFromEvents.withoutWaits(UsageFromEvents.behind(events, windowChanges, dayStart, c.now), waits, c.now)
    val byProfile = UsageFromEvents.usage(state, log, sessions, alwaysAllowed, c, visiblePackages + listOfNotNull(foreground), foregroundSince, behind)
    repo.updateUsage(persist = false) {
      val counted = it.copy(byProfile = byProfile, active = log, waits = waits)
      counted.copy(sessions = Openings.update(state, c.copy(usage = counted)))
    }
    repo.usage.value.sessions.values.mapNotNull { it.blockedUntil }.minOrNull()
      ?.let { handler.postDelayed(breakEnd, (it - c.now).coerceAtLeast(0) + 1) }
    val now = SystemClock.elapsedRealtime()
    if (now - lastFlush > FLUSH_MS) {
      lastFlush = now
      app.scope.launch(Dispatchers.IO) { safe { repo.flushUsage() } }
    }
    if (!isScreenOn() || keyguard.isKeyguardLocked) {
      showCountdown()
      return
    }
    val inUse = (visiblePackages + listOfNotNull(foreground)) - alwaysAllowed
    val cNow = conditions()
    val next = if (waiting == null) BlockingNow.nextLimitIn(state, cNow, inUse) else null
    val pillLeft = if (waiting == null) BlockingNow.pillLeftIn(state, cNow, inUse) else null
    limitEndsAt = pillLeft?.let { repo.now() + it }
    showCountdown()
    val checkIn = next?.let { if (pillLeft != null) it else it - MINUTE_MS }
    checkIn?.let { handler.postDelayed(limitCheck, it.coerceAtLeast(MIN_LIMIT_CHECK_MS)) }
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
    private const val LATE_EVENTS_MS = 3_000L
    private const val PLACES_MS = 2_000L
    private const val FLUSH_MS = 30_000L
    /** How long an app can take to show its window after the event that names it. */
    private const val OPENING_MS = 1_000L
    /** Back within this time, an app doesn't make you wait again. */
    private const val SAME_USE_MS = 60_000L
    private const val GOODBYE_MS = 1_500L
    /** Android's events can come a moment late: a limit almost reached is counted again. */
    private const val MIN_LIMIT_CHECK_MS = 1_000L
    private const val NAV_MODE_GESTURAL = 2
    /** Far more than a browser's own controls. */
    private const val MAX_TAG_NODES = 500
    private const val NEW_TAB_MS = 10_000L

    inline fun safe(block: () -> Unit) {
      try {
        block()
      } catch (t: Throwable) {
        android.util.Log.w("HaltNow", "guard", t)
      }
    }
  }
}
