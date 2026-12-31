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
import android.view.WindowInsets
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
import io.github.teoang.haltnow.core.ActivateEmergencyMode
import io.github.teoang.haltnow.core.AppState
import io.github.teoang.haltnow.core.AppsInUse
import io.github.teoang.haltnow.core.Banner
import io.github.teoang.haltnow.core.BlockEngine
import io.github.teoang.haltnow.core.BlockReason
import io.github.teoang.haltnow.core.Browsers
import io.github.teoang.haltnow.core.Conditions
import io.github.teoang.haltnow.core.Cover
import io.github.teoang.haltnow.core.CoverEffect
import io.github.teoang.haltnow.core.CoverStep
import io.github.teoang.haltnow.core.Covers
import io.github.teoang.haltnow.core.DiagnosticText
import io.github.teoang.haltnow.core.DndRules
import io.github.teoang.haltnow.core.Leave
import io.github.teoang.haltnow.core.LockScreen
import io.github.teoang.haltnow.core.NewApps
import io.github.teoang.haltnow.core.NextLimit
import io.github.teoang.haltnow.core.Opening
import io.github.teoang.haltnow.core.Openings
import io.github.teoang.haltnow.core.Playback
import io.github.teoang.haltnow.core.Reopen
import io.github.teoang.haltnow.core.SetUnblock
import io.github.teoang.haltnow.core.Sites
import io.github.teoang.haltnow.core.ThemeMode
import io.github.teoang.haltnow.core.UsageCounter
import io.github.teoang.haltnow.core.UsageFromEvents
import io.github.teoang.haltnow.core.UsageTracker
import io.github.teoang.haltnow.core.UsersOwn
import io.github.teoang.haltnow.core.Wait
import io.github.teoang.haltnow.core.sections.SectionCatalog
import io.github.teoang.haltnow.diagnostics.DiagnosticLog
import io.github.teoang.haltnow.diagnostics.DiagnosticPanel
import io.github.teoang.haltnow.diagnostics.PanelRow
import io.github.teoang.haltnow.diagnostics.PhoneInfo
import io.github.teoang.haltnow.guard.sections.SectionPicker
import io.github.teoang.haltnow.guard.sections.SectionRules
import io.github.teoang.haltnow.guard.sections.SectionWatcher
import io.github.teoang.haltnow.ui.components.UnblockSheet
import io.github.teoang.haltnow.ui.hapticForChanges
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Blocking. Runs on the main thread of the accessibility service:
 * - finds the app in front on every window change and blocks it if a rule says so;
 * - looks for blocked websites and sections in the apps on screen, with [PageGuard];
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
  private val leavePosted = AtomicBoolean()
  private val sections = SectionWatcher(
    service,
    isAllowed = { !overlay.isShown && isScreenOn() && !keyguard.isKeyguardLocked },
    onLeave = { if (leavePosted.compareAndSet(false, true)) handler.post(leaveSection) },
  )
  private val picker = SectionPicker(service, repo, app.scope, isAllowed = { !overlay.isShown && it !in alwaysAllowed }, open = ::openPackage)
  private val leaveSection = Runnable { leavePosted.set(false); safe { checkVisibleSites() } }
  private val pages = PageGuard(service, app, block = ::block, lookAgain = { handler.postDelayed(siteCheck, 700) })
  private val recents = RecentsDismiss(service, installed::defaultLauncher, installed::launchable, installed::labels)
  private val countdown = CountdownOverlay(service, repo::now)
  private val pillSurfaces = PillSurfaces(service)
  private val pills = AppPills(service, repo::now, pillSurfaces::show)
  private val keyguard = service.getSystemService(KeyguardManager::class.java)

  private val alwaysAllowed: Set<String> get() = installed.alwaysAllowed()
  private val browsers: Set<String> get() = installed.browsers()

  /** The apps in use, as last seen on screen. */
  private var inUse = AppsInUse()
  private val usageSource = UsageSource(service)
  private var tracker = UsageTracker()

  /** What covers the screen, and what did just before. It decides, [run] does. */
  private var covers = Covers()
  private var lastSiteCheck = 0L
  private var lastFlush = 0L
  @Volatile private var statsDay: String? = null
  private var following: Job? = null
  private var followingPlayback: Job? = null

  private val silence = WaitingSilence(service)
  /** The windows of the apps that can have a pill. */
  private var pillPlaces: List<PillPlace> = emptyList()
  /** When the time limit of each app in use runs out, if its time left is to be shown. */
  private var limitEndsAt: Map<String, Long> = emptyMap()
  /** The apps whose time today is shown, and when it would have started if used without a break. */
  private var usedApps: Set<String> = emptySet()
  private var usedSince: Map<String, Long> = emptyMap()

  val anti = AntiTamper(service, this)

  /** A time limit runs out about now, if the apps on screen stayed the same. */
  private val limitCheck = Runnable { safe { countUsage(); recheck() } }

  /** A block after the time chosen is over: the app can be opened again. */
  private val breakEnd = Runnable { safe { countUsage() } }

  /** A time limit runs out about now for an app playing in the background. */
  private val playCheck = Runnable { safe { countUsage() } }

  /** The apps playing whose limits count it, as of the last count. */
  private var playing: Set<String> = emptySet()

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
      if (intent.action != Intent.ACTION_TIME_TICK) {
        DiagnosticLog.log("phone") { listOfNotNull(intent.action?.substringAfterLast('.'), intent.data?.schemeSpecificPart).joinToString(" ") }
      }
      safe {
        when (intent.action) {
          Intent.ACTION_SCREEN_OFF -> {
            go(covers.screenOff(SystemClock.elapsedRealtime()))
            // Never over the lock screen. If what it covers is still there, it stays or comes back.
            if (covers.cover is Banner) closeBanner()
            countUsage()
            app.scope.launch(Dispatchers.IO) { safe { repo.flushUsage() } }
            refreshStats(save = true)
            handler.removeCallbacks(placesTick)
            handler.removeCallbacks(dumbphoneMinute)
            limitEndsAt = emptyMap()
            showCountdown()
            app.places.sync(repo.state.value, repo.now(), screenOn = false)
          }
          Intent.ACTION_SCREEN_ON, Intent.ACTION_USER_PRESENT -> {
            app.places.sync(repo.state.value, repo.now(), screenOn = true)
            // Asleep, Android can deliver a time edge late.
            EdgeAlarm.onEdge(app)
            app.diagnostics.onScreenOn()
            onScreenOn()
            countUsage()
            recheck()
          }
          Intent.ACTION_TIME_TICK -> {
            refreshStats()
            countUsedToday()
          }
          Intent.ACTION_PACKAGE_ADDED, Intent.ACTION_PACKAGE_REMOVED, Intent.ACTION_PACKAGE_CHANGED -> {
            installed.invalidate()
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

  /** What covers the screen now, for tests: they check [Guard] from outside. */
  internal val shownBanner: Banner? get() = (covers.cover as? Banner)?.takeIf { overlay.isShown }
  internal val shownWait: String? get() = covers.waitingFor?.takeIf { overlay.isShown }
  internal val isCovered: Boolean get() = overlay.isShown
  internal val coverColor: Int get() = overlay.coverColor
  internal val shownPills: List<AppPills.Shown> get() = pills.shown
  internal fun chooseOpen(minutes: Int?) { waitId()?.let { open(it, minutes) } }
  internal fun chooseRefuse() { waitId()?.let(::refuse) }
  private fun waitId() = (covers.cover as? Cover.Waiting)?.id ?: (covers.cover as? Cover.Goodbye)?.id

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
    following = app.scope.launch(Dispatchers.Main) {
      app.blocking.now.collect {
        safe { onBlockingChanged() }
        app.diagnostics.onBlocking()
      }
    }
    followingPlayback = app.scope.launch(Dispatchers.Main) { app.playing.collect { safe { countUsage() } } }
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
    following?.cancel()
    followingPlayback?.cancel()
    app.gray.value = false
    runCatching { service.unregisterReceiver(receiver) }
    countUsage()
    // After the last count, which plans the next ones.
    handler.removeCallbacksAndMessages(null)
    usedApps = emptySet()
    usedSince = emptyMap()
    repo.flushUsage()
    covers = Covers()
    silence.stop()
    limitEndsAt = emptyMap()
    recents.stop()
    picker.close()
    sections.destroy()
    overlay.destroy()
    countdown.hide()
    pills.sync(ThemeMode.SYSTEM, emptyList())
    pillSurfaces.destroy()
    anti.stop()
    app.places.stop()
  }

  fun onEvent(e: AccessibilityEvent) {
    val start = SystemClock.uptimeMillis()
    val at = System.currentTimeMillis()
    handle(e)
    val took = SystemClock.uptimeMillis() - start
    // Only now: what is being written never comes before a block.
    logEvent(e, at)
    if (took >= SLOW_MS) DiagnosticLog.log("slow") { "$took ms for ${AccessibilityEvent.eventTypeToString(e.eventType)} of ${e.packageName ?: "Android"}" }
    if (took >= VERY_SLOW_MS) DiagnosticLog.warn { "HaltNow was busy for $took ms with ${AccessibilityEvent.eventTypeToString(e.eventType)} of ${e.packageName ?: "Android"}" }
  }

  /** Events that come by the dozen are written a few times a second, with how many there were. */
  private val busyEvents = HashMap<String, Int>()
  private var busyWritten = 0L

  private fun logEvent(e: AccessibilityEvent, at: Long) {
    if (!DiagnosticLog.isRecording) return
    val type = AccessibilityEvent.eventTypeToString(e.eventType).removePrefix("TYPE_")
    when (e.eventType) {
      AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED -> DiagnosticLog.detail("event", at) { "$type ${e.packageName} ${e.className} window ${e.windowId} changes ${e.contentChangeTypes}" }
      AccessibilityEvent.TYPE_WINDOWS_CHANGED -> DiagnosticLog.detail("event", at) { "$type window ${e.windowId} changes ${e.windowChanges}" }
      else -> {
        busyEvents.merge("$type ${e.packageName}", 1, Int::plus)
        app.diagnostics.onContentChanged()
        val now = SystemClock.uptimeMillis()
        if (now - busyWritten < BUSY_EVENTS_MS) return
        busyWritten = now
        DiagnosticLog.detail("event") { busyEvents.entries.joinToString { "${it.key} x${it.value}" } }
        busyEvents.clear()
        return
      }
    }
    app.diagnostics.onWindowsChanged()
  }

  private fun handle(e: AccessibilityEvent) = safe {
    if (anti.onEvent(e)) return@safe
    when (e.eventType) {
      AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED -> {
        // The event names the app before the window list catches up with it: check it first,
        // so the banner covers a blocked app on its very first frame.
        e.packageName?.toString()?.let { if (isAppEvent(e, it)) checkApp(it) }
        evaluate()
      }
      AccessibilityEvent.TYPE_WINDOWS_CHANGED -> evaluate()
      AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED, AccessibilityEvent.TYPE_VIEW_TEXT_CHANGED -> {
        val pkg = e.packageName?.toString() ?: return@safe
        if (pkg in inUse) {
          if (Browsers.isSupported(pkg)) checkSiteSoon()
          sections.onEvent(pkg, contentOnly = true)
        }
      }
      AccessibilityEvent.TYPE_VIEW_SCROLLED -> {
        val pkg = e.packageName?.toString() ?: return@safe
        if (pkg in inUse) sections.onEvent(pkg, contentOnly = false)
      }
    }
    if (recents.isAbout(e, inUse.front)) checkRecents()
  }

  private fun checkRecents() {
    val state = repo.state.value
    if (!state.settings.clearFromRecents || overlay.isShown) return
    val c = conditions()
    val allowed = alwaysAllowed
    val browserPkgs = browsers
    recents.check { pkg ->
      BlockEngine.decideApp(state, pkg, c, allowed) != null || BlockEngine.decideBrowser(state, pkg, browserPkgs, c) != null
    }
  }

  // ---- Decisions ----

  private fun conditions() = app.blocking.conditions()

  /** Rules, time, place or limits changed what is blocked: the app in use may be blocked now. */
  private fun onBlockingChanged() {
    countUsage()
    recheck()
    // Maybe Recents is open with a card of what was just blocked.
    checkRecents()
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
    LockScreen.appToCheck(locked, inUse.front, if (locked) AppsOnScreen.read(service).top?.pkg else null)?.let { checkApp(it) }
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
    if (overlay.isShown || !isScreenOn()) picker.close()
    val state = repo.state.value
    // With the screen off the colors stay as they are: they'd change in front of the user.
    if (isScreenOn()) app.gray.value = !keyguard.isKeyguardLocked && DndRules.isGray(state, inUse.all - alwaysAllowed, conditions())
    val isHidden = overlay.isShown || !isScreenOn()
    if (isHidden) countdown.hide() else countdown.sync(state)
    val none = isHidden || state.inEmergency(repo.now())
    pills.sync(state.settings.theme, pillSpots().map { if (none) AppTimes(it) else AppTimes(it, limitEndsAt[it.pkg], usedSince[it.pkg]) })
  }

  private fun pillSpots(): List<PillSpot> {
    if (pillPlaces.isEmpty()) return emptyList()
    val screen = service.getSystemService(WindowManager::class.java).maximumWindowMetrics
    val statusBar = screen.windowInsets.getInsetsIgnoringVisibility(WindowInsets.Type.statusBars() or WindowInsets.Type.displayCutout()).top
    return pillPlaces.map { p ->
      val b = p.bounds
      // In the part on screen: a small half of split screen goes on past the edge.
      val centerX = (maxOf(0, b.left) + minOf(screen.bounds.width(), b.right)) / 2 - b.left
      PillSpot(p.pkg, p.window, b.width(), centerX, if (p.pip) 0 else maxOf(0, statusBar - b.top), p.pip)
    }
  }

  private fun isScreenOn() = service.getSystemService(PowerManager::class.java).isInteractive

  /** Re-reads which app is in front and blocks it if needed. */
  fun evaluate() {
    val screen = AppsOnScreen.read(service)
    // A window that is just being added has no content yet: look again very soon, so the
    // banner doesn't wait for the app's next event.
    if (screen.unread && evaluateRetries < 20) {
      evaluateRetries++
      handler.removeCallbacks(retryEvaluate)
      handler.postDelayed(retryEvaluate, 16)
    } else if (!screen.unread) {
      evaluateRetries = 0
    } else {
      DiagnosticLog.detail("app") { "a window can't be read yet, after ${evaluateRetries + 1} looks" }
    }
    val top = screen.top
    onScreen(screen)
    if (!screen.unread) go(covers.onApps(screen.packages, top?.pkg, SystemClock.elapsedRealtime()))
    if (top != null) {
      if (top.pkg in alwaysAllowed && !overlay.isShown) DiagnosticLog.panel(PanelRow.RULE) { "${installed.label(top.pkg)}: never blocked" }
      checkApp(top.pkg, top.root, isFocused = true)
    }
    // A blocked app, unsupported browser, or blocked site/section stays blocked while any of its
    // windows is on screen, also behind a dialog of another app or in split screen.
    if (overlay.isShown) return
    for (w in screen.windows) {
      if (w === top || w.pkg in alwaysAllowed) continue
      checkApp(w.pkg, w.root, isFocused = false)
      if (overlay.isShown) return
    }
    followSections(screen)
  }

  /** Counts usage when the apps on screen change, so the next check for a limit fits them. */
  private fun onScreen(screen: AppsOnScreen) {
    val packages = screen.packages
    val top = screen.top
    if (!screen.unread) tracker = tracker.onWindows(packages, repo.now())
    if (!screen.unread) homeAsked?.takeIf { it.pkg !in packages }?.let(::logHomeWorked)
    if (packages != inUse.shown) DiagnosticLog.log("app") { "on screen: ${screen.windows.map { it.pkg + if (it.pip) " (picture in picture)" else "" }}${if (screen.unread) " and some not known yet" else ""}" }
    if (covers.passed.isNotEmpty() && !screen.unread && isScreenOn() && !keyguard.isKeyguardLocked) {
      covers = covers.followPassed(packages, SystemClock.elapsedRealtime())
    }
    if (!screen.unread) picker.onScreen(packages)
    val before = inUse
    inUse = before.seen(packages, top?.pkg, repo.now())
    val places = pillPlaces
    placePills(screen)
    if (inUse == before) {
      if (pillPlaces != places) showCountdown()
      return
    }
    if (top != null && top.pkg != before.front) {
      DiagnosticLog.log("app") { "in front: ${top.pkg}" }
      if (DiagnosticLog.isOn && versionsLogged.add(top.pkg)) {
        app.scope.launch(Dispatchers.IO) { DiagnosticLog.log("app") { "about ${PhoneInfo.about(app, top.pkg)}" } }
      }
      DiagnosticLog.panel(PanelRow.APP) { "${installed.label(top.pkg)}, ${top.pkg}" + if (top.pip) " (picture in picture)" else "" }
      pages.onSwitched()
      repo.updateUsage(persist = false) { UsageCounter.clearActiveOpens(it) }
    }
    countUsage()
  }

  /** While nothing better is known, the pills stay with the apps they were for. */
  private fun placePills(screen: AppsOnScreen) {
    if (screen.windows.isEmpty() || (screen.unread && pillPlaces.all { it.pkg in screen.packages })) return
    pillPlaces = PillPlace.of(screen.windows, pillPlaces).filter { it.pkg !in alwaysAllowed }
  }

  private fun checkApp(pkg: String, root: AccessibilityNodeInfo? = null, isFocused: Boolean = true) {
    if (pkg in alwaysAllowed) return
    val state = repo.state.value
    val c = conditions()
    val reason = BlockEngine.decideApp(state, pkg, c, alwaysAllowed)
      ?: BlockEngine.decideBrowser(state, pkg, browsers, c)
    val at = System.currentTimeMillis()
    if (reason != null) {
      closeSmallWindow(pkg)
      covers = covers.copy(blockedApp = pkg)
      if (tracker.hasLimits(state)) repo.updateUsage(persist = false) { it.blocked(pkg, repo.now()) }
      block(pkg, Banner.Blocked(installed.label(pkg), reason), Leave.HOME, Reopen.App(pkg))
      logDecision(state, pkg, reason, c, at)
      return
    }
    logDecision(state, pkg, null, c, at)
    if (askFirst(pkg, state, c, isFocused)) return
    if (!isClosingProtected && pages.watches(pkg)) pages.check(pkg, root, isFocused)
  }

  /** The last decision written for each app: the light log has only the ones that change. */
  private val decided = HashMap<String, String>()

  /** Apps whose version is in the log already. */
  private val versionsLogged = HashSet<String>()

  private fun logDecision(state: AppState, pkg: String, reason: BlockReason?, c: Conditions, at: Long) {
    if (!DiagnosticLog.isOn) return
    val text = if (reason == null) DiagnosticText.allowed(state, pkg, c) else "BLOCKED, ${DiagnosticText.reason(state, reason)}"
    // The time used goes on by itself: not another decision.
    val kind = text.replace(USED, "")
    if (decided.put(pkg, kind) != kind) DiagnosticLog.log("decide", at) { "$pkg: $text" } else DiagnosticLog.detail("decide", at) { "$pkg: $text (again)" }
    if (pkg == inUse.front || reason != null) DiagnosticLog.panel(PanelRow.RULE) { "${installed.label(pkg)}: $text" }
  }

  // ---- Before opening ----

  /**
   * Covers [pkg] if it has something to go through before being used: the wait starts again each time
   * it is opened. Returns whether it is covered, or closed.
   */
  private fun askFirst(pkg: String, state: AppState, c: Conditions, isFocused: Boolean): Boolean {
    if (keyguard.isKeyguardLocked || !isScreenOn()) return false
    (covers.cover as? Cover.Goodbye)?.let { return it.pkg == pkg }
    val opening = Openings.of(state, pkg, c)
    val at = SystemClock.elapsedRealtime()
    if (opening == null || !covers.asks(pkg, opening, at)) {
      startFixed(pkg, state, c)
      return false
    }
    val windows = service.windows
    val own = windows.filter { it.type == AccessibilityWindowInfo.TYPE_APPLICATION && it.root?.packageName?.toString() == pkg }
    if (own.isNotEmpty() && own.all { it.isInPictureInPictureMode }) {
      closeSmallWindow(pkg)
      return true
    }
    val split = windows.any { it.type == AccessibilityWindowInfo.TYPE_SPLIT_SCREEN_DIVIDER }
    go(covers.ask(pkg, opening, split, isFocused, at) ?: return false)
    return true
  }

  /** The fixed time per use of [pkg] starts by itself, now that it's used. */
  private fun startFixed(pkg: String, state: AppState, c: Conditions) {
    if (!Openings.startsByItself(state, pkg, c)) return
    // From the use counted up to now.
    countUsage()
    DiagnosticLog.log("wait") { "the time per use of $pkg starts" }
    repo.updateUsage { Openings.start(repo.state.value, pkg, null, conditions()) }
    countUsage()
  }

  /** Does what [step] says, in its order. */
  private fun go(step: CoverStep) {
    covers = step.state
    if (covers.isWaiting) silence.start() else silence.stop()
    step.effects.forEach(::run)
  }

  private fun run(e: CoverEffect) {
    when (e) {
      is CoverEffect.ShowBanner -> showBanner(e.banner, e.fresh)
      is CoverEffect.ShowWaiting -> showWaiting(e.waiting, e.opening)
      CoverEffect.Uncover -> {
        overlay.hide()
        service.early?.open()
        showCountdown()
      }
      is CoverEffect.EndWait -> {
        DiagnosticLog.log("wait") { "over for ${e.pkg}, opened ${e.opened}" }
        val now = repo.now()
        repo.updateUsage { l -> l.copy(waits = l.waits.map { if (it.end == null) it.copy(end = now, opened = e.opened) else it }) }
      }
      is CoverEffect.GoAway -> goAway(e.pkg, e.leave)
      is CoverEffect.AlreadyAsked -> {
        // Every event asks again: the light log has only the first.
        val text = "${e.leave} not asked, ${e.agoMs} ms after the last one"
        if (leftLogged) DiagnosticLog.detail("block") { text } else DiagnosticLog.log("block") { text }
        leftLogged = true
      }
      is CoverEffect.SayGoodbye -> {
        service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_HOME)
        handler.postDelayed({ safe { go(covers.goodbyeOver(e.id)) } }, e.ms)
      }
      CoverEffect.Unpin -> unpin()
      is CoverEffect.WatchPin -> handler.postDelayed(pinWatch, e.ms)
      is CoverEffect.StartUse -> repo.updateUsage { Openings.start(repo.state.value, e.pkg, e.minutes, conditions()) }
      CoverEffect.CountUsage -> countUsage()
      CoverEffect.FollowSections -> handler.post { safe { followSections(AppsOnScreen.read(service)) } }
      is CoverEffect.LookAgain -> if (e.ms == 0L) evaluate() else handler.postDelayed({ safe { if (e.settings) anti.recheck(); evaluate() } }, e.ms)
      is CoverEffect.AwaitWindow -> {
        handler.removeCallbacks(retryEvaluate)
        handler.postDelayed(retryEvaluate, e.ms)
      }
    }
  }

  private fun showWaiting(w: Cover.Waiting, opening: Opening) {
    DiagnosticLog.log("wait") { "covers ${w.pkg} before opening, split screen ${w.splitScreen}" }
    val state = repo.state.value
    repo.updateUsage(persist = false) { it.copy(waits = it.waits + Wait(w.pkg, repo.now())) }
    // Counted without this open, if it already was.
    countUsage()
    val before = repo.usage.value.byProfile.values.maxOfOrNull { it.opensByApp[w.pkg] ?: 0 } ?: 0
    overlay.show {
      key(w.id) {
        OpeningScreen(
          app = installed.label(w.pkg),
          opening = opening,
          times = before + 1,
          splitScreen = w.splitScreen,
          onOpen = { minutes -> safe { open(w.id, minutes) } },
          onRefuse = { safe { refuse(w.id) } },
          theme = state.settings.theme,
          mascot = state.settings.mascot,
          onColor = { overlay.coverColor = it },
        )
      }
    }
    limitEndsAt = emptyMap()
    showCountdown()
  }

  private fun open(id: Int, minutes: Int?) {
    DiagnosticLog.log("wait") { "open tapped for ${covers.waitingFor}, ${minutes ?: "no"} minutes" }
    go(covers.open(id, minutes))
  }

  private fun refuse(id: Int) {
    DiagnosticLog.log("wait") { "given up ${covers.waitingFor}" }
    go(covers.refuse(id))
  }

  /**
   * Apps whose content is read: browsers for the address, and the apps with sections
   * ([SectionCatalog]). Here only what must be left is looked for; [sections] follows the rest.
   */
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
    val screen = AppsOnScreen.read(service)
    val top = screen.top
    onScreen(screen)
    if (isClosingProtected) return
    if (screen.windows.isEmpty()) {
      inUse.front?.takeIf(pages::watches)?.let { pages.check(it) }
      return
    }
    if (top != null && pages.watches(top.pkg)) {
      pages.check(top.pkg, top.root, isFocused = true)
      if (overlay.isShown) return
    }
    for (w in screen.windows) {
      if (w === top || !pages.watches(w.pkg)) continue
      pages.check(w.pkg, w.root, isFocused = false)
      if (overlay.isShown) return
    }
    followSections(screen)
  }

  /** From here on [sections] follows the apps on screen by itself. */
  private fun followSections(screen: AppsOnScreen) =
    sections.onWindows(SectionRules(repo.state.value, conditions(), alwaysAllowed), screen.packages, screen.unread)

  // ---- Windows ----

  private var evaluateRetries = 0
  private val retryEvaluate = Runnable { safe { evaluate() } }

  /** Home leaves a picture-in-picture window where it is, and it would be blocked again and again. */
  private fun closeSmallWindow(pkg: String) {
    for (w in service.windows) {
      if (!w.isInPictureInPictureMode) continue
      val root = w.root?.takeIf { it.packageName?.toString() == pkg } ?: continue
      val done = root.performAction(AccessibilityNodeInfo.ACTION_DISMISS)
      DiagnosticLog.log("block") { "picture in picture of $pkg closed: $done" }
    }
  }

  /**
   * Whether a window-state event comes from an app window. Windows already listed say so by
   * their type; a brand-new window isn't listed yet, and only activities are that fast.
   * Overlays of other kinds (chat heads, floating widgets) are listed and skipped.
   */
  private fun isAppEvent(e: AccessibilityEvent, pkg: String): Boolean {
    // Locked, an app in the background can still send events: only a window on screen counts.
    // Neither does the app just sent away: if it really returns, [evaluate] sees its window.
    val w = service.windows.firstOrNull { it.id == e.windowId } ?: return !keyguard.isKeyguardLocked && !isLate(pkg)
    val isApp = w.type == AccessibilityWindowInfo.TYPE_APPLICATION
    if (!isApp) DiagnosticLog.detail("app") { "event of $pkg not counted: its window is of type ${w.type}" }
    return isApp
  }

  private fun isLate(pkg: String): Boolean {
    val late = covers.isLate(pkg, inUse.shown, SystemClock.elapsedRealtime())
    if (late) DiagnosticLog.log("app") { "late event of $pkg, already sent away" }
    return late
  }

  // ---- Blocking ----

  private fun block(pkg: String, b: Banner.Blocked, leave: Leave, reopen: Reopen?) {
    val pinned = isPinned()
    if (pinned) DiagnosticLog.log("block") { "the app is pinned" }
    go(covers.block(pkg, b, leave, reopen, SystemClock.elapsedRealtime(), pinned, overlay.isShown, anti.isOpen))
    recordBlockedAsync(b)
  }

  private fun goAway(pkg: String, asked: Leave) {
    DiagnosticLog.log("block") { "ask $asked" }
    leftLogged = false
    DiagnosticLog.panel(PanelRow.DID) { if (asked == Leave.NONE) "open another page" else asked.name.lowercase() }
    if (asked == Leave.HOME && DiagnosticLog.isOn) logAfterHome(pkg)
    val leave = if (asked == Leave.HOME && LockScreen.closeWithBack(keyguard.isKeyguardLocked)) Leave.BACK else asked
    val done = when (leave) {
      Leave.HOME -> service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_HOME)
      Leave.BACK -> service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK)
      Leave.NONE -> true
    }
    if (!done) DiagnosticLog.warn { "Android refused $leave" }
  }

  private var leftLogged = false

  private class HomeAsked(val pkg: String, val at: Long)

  /** For the Diagnostic log: the last Home, until its app is gone. */
  private var homeAsked: HomeAsked? = null
  private var afterHome: Job? = null

  /** Whether Home worked, behind the banner. Not on this thread: an app that is starting answers late. */
  private fun logAfterHome(pkg: String) {
    afterHome?.cancel()
    val asked = HomeAsked(pkg, SystemClock.uptimeMillis())
    homeAsked = asked
    afterHome = app.scope.launch(Dispatchers.Main) {
      delay(AFTER_HOME_MS)
      val apps = withContext(Dispatchers.IO) {
        service.windows.filter { it.type == AccessibilityWindowInfo.TYPE_APPLICATION && !it.isInPictureInPictureMode }
          .mapNotNull { it.root?.packageName?.toString() }
      }
      if (homeAsked !== asked) return@launch
      if (pkg !in apps) return@launch logHomeWorked(asked)
      homeAsked = null
      val took = SystemClock.uptimeMillis() - asked.at
      DiagnosticLog.warn { "Home did not work: $took ms later $pkg is still on the screen" }
      DiagnosticLog.panel(PanelRow.DID) { "home ${DiagnosticPanel.ALERT} did not work" }
    }
  }

  private fun logHomeWorked(asked: HomeAsked) {
    homeAsked = null
    val took = SystemClock.uptimeMillis() - asked.at
    DiagnosticLog.log("block") { "$took ms after Home, ${asked.pkg} is gone" }
    DiagnosticLog.panel(PanelRow.DID) { "home, worked in $took ms" }
  }

  @OptIn(UsersOwn::class)
  private fun recordBlockedAsync(b: Banner.Blocked) {
    app.scope.launch(Dispatchers.IO) { safe { app.stats.recordBlocked(b.reason.target ?: b.what, b.reason.kind) } }
  }

  /** A protected screen is still open behind its banner: only [anti] presses anything. */
  private val isClosingProtected get() = anti.isOpen && covers.cover == Banner.Protected

  /** A protected screen is closed for sure: its banner stays for the user to read, but not over the lock screen. */
  fun onProtectedClosed() {
    if (covers.cover == Banner.Protected && (keyguard.isKeyguardLocked || !isScreenOn())) closeBanner()
  }

  /** Covers a protected screen. */
  fun showProtected() = go(covers.show(Banner.Protected, null, overlay.isShown))

  private fun showBanner(b: Banner, fresh: Boolean) {
    DiagnosticLog.log("banner") {
      (if (fresh) "shown, " else "changes to ") + if (b is Banner.Blocked) DiagnosticText.reason(repo.state.value, b.reason) else "protected screen"
    }
    handler.removeCallbacks(pinWatch)
    val state = repo.state.value
    val now = repo.now()
    val emergency = if (b is Banner.Blocked && state.settings.emergencyModeEnabled) {
      EmergencyBannerAction(
        cooldownLeftMs = state.emergencyCooldownLeft(now),
        onActivate = {
          safe {
            DiagnosticLog.log("banner") { "Emergency mode tapped" }
            val changes = listOf(ActivateEmergencyMode(repo.now()))
            val queued = repo.submit(changes)
            // Felt like the other changes that matter, before the cover goes away.
            hapticForChanges(changes, queued)?.let { overlay.haptic(it) }
            closeAndReopen()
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
        onClose = { safe { DiagnosticLog.log("banner") { "OK tapped" }; closeBanner() } },
        onOpenProfile = { id -> safe { DiagnosticLog.log("banner") { "profile tapped" }; closeBanner(); openProfile(id, (b as? Banner.Blocked)?.reason) } },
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
                DiagnosticLog.log("banner") { "unblocked" }
                closeAndReopen()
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
    limitEndsAt = emptyMap()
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
    val before = covers.cover
    go(covers.close(SystemClock.elapsedRealtime(), anti.isOpen, isPinned = ::isPinned))
    DiagnosticLog.log("banner") { if (before != Cover.None && covers.cover == before) "stays: what it covers is still open" else "closed" }
  }

  /** What was blocked isn't any more: back to it. */
  @OptIn(UsersOwn::class)
  private fun closeAndReopen() {
    val back = covers.reopen
    closeBanner()
    when (back) {
      is Reopen.App -> openPackage(back.pkg)
      is Reopen.Page -> openUrl(back.browser, back.address)
      null -> Unit
    }
  }

  // ---- App pinning ----

  private var lastUnpin = 0L

  private val pinWatch = Runnable { safe { go(covers.pinWatched(SystemClock.elapsedRealtime(), isPinned(), overlay.isShown)) } }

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
    covers = covers.leftForHaltNow(SystemClock.elapsedRealtime())
    service.startActivity(
      Intent(service, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
    )
  }

  private fun openProfile(id: String, reason: BlockReason? = null) {
    covers = covers.leftForHaltNow(SystemClock.elapsedRealtime())
    service.startActivity(
      Intent(service, MainActivity::class.java)
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        .putExtra(MainActivity.EXTRA_OPEN, MainActivity.OPEN_PROFILE)
        .putExtra(MainActivity.EXTRA_PROFILE_ID, id)
        .putExtra(MainActivity.EXTRA_BLOCK_REASON, reason?.kind?.name)
        .putExtra(MainActivity.EXTRA_APP_SECTION, reason?.section),
    )
  }

  /** See [SectionPicker]. */
  fun pickSection(profileId: String, pkg: String, page: Boolean) = safe { picker.pick(profileId, pkg, page) }

  fun trySection(profileId: String, sectionId: String) = safe { picker.test(profileId, sectionId) }

  private fun openPackage(pkg: String) {
    val intent = service.packageManager.getLaunchIntentForPackage(pkg) ?: return DiagnosticLog.log("app") { "$pkg can't be opened again" }
    runCatching { service.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.onFailure { DiagnosticLog.error("open again", it) }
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
    countUsedToday()
    handler.removeCallbacks(limitCheck)
    handler.removeCallbacks(breakEnd)
    handler.removeCallbacks(playCheck)
    limitEndsAt = emptyMap()
    val state = repo.state.value
    val c = conditions()
    val last = tracker
    tracker = last.countedAt(state, c)
    if (!PermissionCheck.usageAccess(service) || !last.hasLimits(state)) {
      showCountdown()
      return
    }
    recordPlayback(state, c.now)
    val dayStart = UsageFromEvents.dayStart(state, c.now, c.zone)
    val events = usageSource.events(dayStart, c.now)
    val today = last.since(dayStart, c.now)
    tracker = today.countedAt(state, c)
    val count = today.count(repo.usage.value, state, c, events, inUse.all, inUse.since, alwaysAllowed)
    repo.updateUsage(persist = false) {
      val counted = it.copy(byProfile = count.byProfile, active = count.active, waits = count.waits, blocks = count.blocks, plays = count.plays)
      counted.copy(sessions = Openings.update(state, c.copy(usage = counted)))
    }
    DiagnosticLog.detail("usage") {
      count.byProfile.entries.joinToString { (id, u) ->
        "${DiagnosticText.profile(state, id)}: ${u.totalMs / 1000} s in all, " + inUse.all.joinToString { "$it ${(u.msByApp[it] ?: 0) / 1000} s ${u.opensByApp[it] ?: 0} opens" }
      }.takeIf { it.isNotEmpty() && it != usageLogged }?.also { usageLogged = it }
    }
    // Played without opening the app: its fixed time starts too.
    for (pkg in playing) if (Openings.startsByItself(state, pkg, conditions())) repo.updateUsage { Openings.start(state, pkg, null, conditions()) }
    playing.mapNotNull { Playback.leftMs(state, it, conditions()) }.minOrNull()?.let { handler.postDelayed(playCheck, it.coerceAtLeast(1_000L)) }
    NextLimit.breakEndIn(repo.usage.value, c.now)?.let { handler.postDelayed(breakEnd, it) }
    val now = SystemClock.elapsedRealtime()
    if (now - lastFlush > FLUSH_MS) {
      lastFlush = now
      app.scope.launch(Dispatchers.IO) { safe { repo.flushUsage() } }
    }
    if (!isScreenOn() || keyguard.isKeyguardLocked) {
      showCountdown()
      return
    }
    // One by one: in split screen each app shows its own.
    val counted = conditions()
    val next = if (covers.isWaiting) emptyMap() else (inUse.all - alwaysAllowed).associateWith { NextLimit.of(state, counted, setOf(it)) }
    val at = repo.now()
    limitEndsAt = buildMap { next.forEach { (pkg, limit) -> limit.pillLeft?.let { put(pkg, at + it) } } }
    showCountdown()
    next.values.mapNotNull { it.checkIn }.minOrNull()?.let { handler.postDelayed(limitCheck, it) }
  }

  /**
   * Today's time in the apps in use, for the time used pill. The number is the one of Statistics, not
   * of the limits: those count only while a profile is active. The pill then goes on by itself, and
   * is brought up to date every minute.
   */
  private fun countUsedToday() {
    val isOn = repo.state.value.settings.usedPill && isScreenOn() && !keyguard.isKeyguardLocked
    val apps = if (isOn) inUse.all - alwaysAllowed else emptySet()
    if (apps != usedApps) {
      usedApps = apps
      val kept = usedSince.filterKeys { it in apps }
      if (kept != usedSince) {
        usedSince = kept
        showCountdown()
      }
    }
    if (apps.isEmpty()) return
    app.scope.launch(Dispatchers.IO) {
      safe {
        val used = app.stats.usedToday(apps)
        val now = repo.now()
        handler.post {
          safe {
            // Read for the apps on screen then: others may be there now.
            if (apps == usedApps) {
              usedSince = used.mapValues { now - it.value }
              showCountdown()
            }
          }
        }
      }
    }
  }

  /** Brings what is playing up to [now], for `Count background playback`. */
  private fun recordPlayback(state: AppState, now: Long) {
    val current = app.playing.value.filterTo(HashSet()) { it !in alwaysAllowed && Playback.isCounted(state, it) }
    if (current.isEmpty() && playing.isEmpty()) return
    if (current != playing) DiagnosticLog.log("media") { "counting what plays in $current" }
    val before = playing
    playing = current
    repo.updateUsage(persist = false) { it.copy(plays = Playback.record(it.plays, before, current, now)) }
  }

  private var usageLogged = ""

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
    private const val PLACES_MS = 2_000L
    private const val FLUSH_MS = 30_000L
    private const val NAV_MODE_GESTURAL = 2
    /** For the Diagnostic log. */
    private const val SLOW_MS = 100L
    private const val VERY_SLOW_MS = 500L
    private const val BUSY_EVENTS_MS = 250L
    private const val AFTER_HOME_MS = 700L
    private val USED = Regex("""used \d+ min and \d+ opens, \d+ min in all""")

    inline fun safe(block: () -> Unit) {
      try {
        block()
      } catch (t: Throwable) {
        android.util.Log.w("HaltNow", "guard", t)
        DiagnosticLog.error("guard", t)
      }
    }
  }
}
