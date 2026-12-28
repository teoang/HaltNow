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
import io.github.teoang.haltnow.core.Banner
import io.github.teoang.haltnow.core.BlockEngine
import io.github.teoang.haltnow.core.BlockReason
import io.github.teoang.haltnow.core.BlockingNow
import io.github.teoang.haltnow.core.Browsers
import io.github.teoang.haltnow.core.Conditions
import io.github.teoang.haltnow.core.Cover
import io.github.teoang.haltnow.core.CoverEffect
import io.github.teoang.haltnow.core.CoverStep
import io.github.teoang.haltnow.core.Covers
import io.github.teoang.haltnow.core.DiagnosticText
import io.github.teoang.haltnow.core.Leave
import io.github.teoang.haltnow.core.LockScreen
import io.github.teoang.haltnow.core.MINUTE_MS
import io.github.teoang.haltnow.core.NewApps
import io.github.teoang.haltnow.core.Opening
import io.github.teoang.haltnow.core.Openings
import io.github.teoang.haltnow.core.PlaceStatus
import io.github.teoang.haltnow.core.Reopen
import io.github.teoang.haltnow.core.SetUnblock
import io.github.teoang.haltnow.core.Sites
import io.github.teoang.haltnow.core.UsageCounter
import io.github.teoang.haltnow.core.UsageFromEvents
import io.github.teoang.haltnow.core.UsersOwn
import io.github.teoang.haltnow.core.Wait
import io.github.teoang.haltnow.core.WindowChange
import io.github.teoang.haltnow.core.sections.SectionCatalog
import io.github.teoang.haltnow.diagnostics.DiagnosticLog
import io.github.teoang.haltnow.diagnostics.DiagnosticPanel
import io.github.teoang.haltnow.diagnostics.PanelRow
import io.github.teoang.haltnow.diagnostics.PhoneInfo
import io.github.teoang.haltnow.guard.sections.Screen
import io.github.teoang.haltnow.guard.sections.SectionPicker
import io.github.teoang.haltnow.guard.sections.SectionRules
import io.github.teoang.haltnow.guard.sections.SectionWatcher
import io.github.teoang.haltnow.ui.components.UnblockSheet
import io.github.teoang.haltnow.ui.hapticForChanges
import io.github.teoang.haltnow.ui.sections.SectionTexts
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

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
  private val leavePosted = AtomicBoolean()
  private val sections = SectionWatcher(
    service,
    isAllowed = { !overlay.isShown && isScreenOn() && !keyguard.isKeyguardLocked },
    onLeave = { if (leavePosted.compareAndSet(false, true)) handler.post(leaveSection) },
  )
  private val picker = SectionPicker(service, repo, app.scope, isAllowed = { !overlay.isShown && it !in alwaysAllowed }, open = ::openPackage)
  private val leaveSection = Runnable { leavePosted.set(false); safe { checkVisibleSites() } }
  private val recents = RecentsDismiss(service, installed::defaultLauncher, installed::launchable, installed::labels)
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

  /** What covers the screen, and what did just before. It decides, [run] does. */
  private var covers = Covers()
  private var lastSiteCheck = 0L
  private var siteBacks = 0
  private var lastFlush = 0L
  @Volatile private var statsDay: String? = null
  /** The rules and places in force since usage was last counted: the time up to now is theirs. */
  private var countedState: AppState? = null
  private var countedPlaces: Map<String, PlaceStatus> = emptyMap()
  private var following: Job? = null

  private val silence = WaitingSilence(service)
  /** When the current app's active time limit runs out, while it is in its last minute. */
  private var limitEndsAt: Long? = null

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
      if (intent.action != Intent.ACTION_TIME_TICK) {
        DiagnosticLog.log("phone") { listOfNotNull(intent.action?.substringAfterLast('.'), intent.data?.schemeSpecificPart).joinToString(" ") }
      }
      safe {
        when (intent.action) {
          Intent.ACTION_SCREEN_OFF -> {
            go(covers.screenOff(SystemClock.elapsedRealtime()))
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
            app.diagnostics.onScreenOn()
            onScreenOn()
            countUsage()
            recheck()
          }
          Intent.ACTION_TIME_TICK -> refreshStats()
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
    runCatching { service.unregisterReceiver(receiver) }
    countUsage()
    // After the last count, which plans the next ones.
    handler.removeCallbacksAndMessages(null)
    repo.flushUsage()
    covers = Covers()
    silence.stop()
    limitEndsAt = null
    recents.stop()
    picker.close()
    sections.destroy()
    overlay.destroy()
    countdown.hide()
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
        if (pkg == foreground || pkg in visiblePackages) {
          if (Browsers.isSupported(pkg)) checkSiteSoon()
          sections.onEvent(pkg, contentOnly = true)
        }
      }
      AccessibilityEvent.TYPE_VIEW_SCROLLED -> {
        val pkg = e.packageName?.toString() ?: return@safe
        if (pkg == foreground || pkg in visiblePackages) sections.onEvent(pkg, contentOnly = false)
      }
    }
    if (recents.isAbout(e, foreground)) checkRecents()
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
    if (overlay.isShown || !isScreenOn()) picker.close()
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
    } else {
      DiagnosticLog.detail("app") { "a window can't be read yet, after ${evaluateRetries + 1} looks" }
    }
    val top = topWindow(visible)
    onScreen(visible, top)
    if (!unreadWindows) go(covers.onApps(visible.mapTo(HashSet()) { it.pkg }, top?.pkg, SystemClock.elapsedRealtime()))
    if (top != null) {
      if (top.pkg in alwaysAllowed && !overlay.isShown) DiagnosticLog.panel(PanelRow.RULE) { "${installed.label(top.pkg)}: never blocked" }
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
    followSections(visible)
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
    if (!unreadWindows) homeAsked?.takeIf { it.pkg !in packages }?.let(::logHomeWorked)
    if (packages != visiblePackages) DiagnosticLog.log("app") { "on screen: ${visible.map { it.pkg + if (it.pip) " (picture in picture)" else "" }}${if (unreadWindows) " and some not known yet" else ""}" }
    if (covers.passed.isNotEmpty() && !unreadWindows && isScreenOn() && !keyguard.isKeyguardLocked) {
      covers = covers.followPassed(packages, SystemClock.elapsedRealtime())
    }
    if (!unreadWindows) picker.onScreen(packages)
    val switched = top != null && top.pkg != foreground
    if (!switched && packages == visiblePackages) return
    visiblePackages = packages
    if (switched) {
      DiagnosticLog.log("app") { "in front: ${top.pkg}" }
      if (DiagnosticLog.isOn && versionsLogged.add(top.pkg)) {
        app.scope.launch(Dispatchers.IO) { DiagnosticLog.log("app") { "about ${PhoneInfo.about(app, top.pkg)}" } }
      }
      DiagnosticLog.panel(PanelRow.APP) { "${installed.label(top.pkg)}, ${top.pkg}" + if (top.pip) " (picture in picture)" else "" }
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
    val at = System.currentTimeMillis()
    if (reason != null) {
      closeSmallWindow(pkg)
      covers = covers.copy(blockedApp = pkg)
      block(pkg, Banner.Blocked(installed.label(pkg), reason), Leave.HOME, Reopen.App(pkg))
      logDecision(state, pkg, reason, c, at)
      return
    }
    logDecision(state, pkg, null, c, at)
    if (askFirst(pkg, state, c, isFocused)) return
    if (watchesContent(pkg)) checkSite(pkg, root, isFocused)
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
    if (pkg == foreground || reason != null) DiagnosticLog.panel(PanelRow.RULE) { "${installed.label(pkg)}: $text" }
  }

  // ---- Before opening ----

  /**
   * Covers [pkg] if it has something to go through before being used: the wait starts again each time
   * it is opened. Returns whether it is covered, or closed.
   */
  private fun askFirst(pkg: String, state: AppState, c: Conditions, isFocused: Boolean): Boolean {
    if (keyguard.isKeyguardLocked || !isScreenOn()) return false
    (covers.cover as? Cover.Goodbye)?.let { return it.pkg == pkg }
    val opening = Openings.of(state, pkg, c) ?: return false
    val at = SystemClock.elapsedRealtime()
    if (!covers.asks(pkg, opening, at)) return false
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
      CoverEffect.FollowSections -> handler.post { safe { followSections(visibleApps()) } }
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
    limitEndsAt = null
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
  private fun watchesContent(pkg: String) = Browsers.isSupported(pkg) || SectionCatalog.inApp(pkg).isNotEmpty()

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
    followSections(visible)
  }

  private fun checkSite(pkg: String, root: AccessibilityNodeInfo? = null, isFocused: Boolean = true) {
    if (!Browsers.isSupported(pkg)) {
      checkSections(pkg, root, isFocused)
      return
    }
    val window = root ?: rootOf(pkg) ?: return
    val bar = readBar(pkg, window)
    val page = bar?.let { siteBanner(it.address, it.node.isFocused) }
    logSite(pkg, bar, page)
    if (page != null) {
      val address = bar.address?.toString()
      // The blocked page is replaced by the browser's new tab page, in the same tab: Back or Home
      // left the tab in place, and reopening the browser blocked it again (#58).
      block(pkg, page, Leave.NONE, Reopen.Page(pkg, address))
      if (!replaceWithNeutralPage(pkg, bar.node)) {
        DiagnosticLog.log("site") { "$pkg: another page can't be opened, ask HOME" }
        service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_HOME)
      }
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
    block(pkg, preview, if (isFocused && siteBacks <= 3) Leave.BACK else Leave.HOME, Reopen.Page(pkg, previewAddress))
    handler.postDelayed(siteCheck, 700)
  }

  private var siteLogged = ""

  /** Whether the address could be read, never which one it is. */
  private fun logSite(pkg: String, bar: AddressBar?, page: Banner.Blocked?) {
    if (!DiagnosticLog.isOn) return
    val text = "$pkg: " + when {
      bar == null -> "address bar not found"
      page != null -> "website BLOCKED, ${DiagnosticText.reason(repo.state.value, page.reason)}"
      bar.address.isNullOrEmpty() -> "address bar without an address"
      bar.node.isFocused -> "address being typed"
      Browsers.hostFromBar(bar.address, false) == null -> "address bar not understood"
      else -> "website allowed"
    }
    if (text != siteLogged) DiagnosticLog.log("site") { text }
    siteLogged = text
    DiagnosticLog.panel(PanelRow.RULE) { "${installed.label(pkg)}: ${text.substringAfter(": ")}" }
  }

  /** What to show if the website at [address] is blocked now, or null if it isn't. */
  @OptIn(UsersOwn::class)
  private fun siteBanner(address: CharSequence?, focused: Boolean): Banner.Blocked? {
    val host = Browsers.hostFromBar(address, focused) ?: return null
    val state = repo.state.value
    val c = conditions()
    val reason = SectionCatalog.atAddress(address)?.let { BlockEngine.decideSection(state, c, it) } ?: BlockEngine.decideSite(state, address.toString(), c) ?: return null
    val section = reason.section?.let { SectionTexts.label(service, it) }
    return Banner.Blocked(section ?: reason.link ?: host.removePrefix("www."), reason, isSite = section == null)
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
   * The sections of [pkg] that can only be left: Back leaves one, the rest of the app stays usable.
   * Back is counted across them, so after a few tries in any of them the app is left. When the
   * window is not focused (e.g. split screen), Back would go to the other window, so Home is used
   * instead.
   */
  private fun checkSections(pkg: String, root: AccessibilityNodeInfo?, isFocused: Boolean) {
    val state = repo.state.value
    val c = conditions()
    val blocked = SectionRules(state, c).inApp(pkg).filter { it.leaves != null }
    if (blocked.isEmpty()) {
      siteBacks = 0
      return
    }
    val screen = Screen(root ?: rootOf(pkg) ?: return)
    val reason = blocked.firstNotNullOfOrNull { d ->
      if (d.leaves?.invoke(screen) == true) BlockEngine.decideSection(state, c, d.section, d.open(screen)) else null
    }
    if (reason == null) {
      siteBacks = 0
      return
    }
    siteBacks++
    val leave = if (isFocused && siteBacks <= 3) Leave.BACK else Leave.HOME
    block(
      pkg,
      Banner.Blocked(SectionTexts.label(service, reason.section.orEmpty()), reason),
      leave,
      reopen = if (leave == Leave.HOME) Reopen.App(pkg) else null,
    )
    handler.postDelayed(siteCheck, 700)
  }

  /** From here on [sections] follows the apps on screen by itself. */
  private fun followSections(visible: List<AppWindow>) =
    sections.onWindows(SectionRules(repo.state.value, conditions(), alwaysAllowed), visible.map { it.pkg }, unreadWindows)

  // ---- Windows ----

  private class AppWindow(val pkg: String, val focused: Boolean, val active: Boolean, val pip: Boolean, val root: AccessibilityNodeInfo)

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
      AppWindow(pkg, w.isFocused, w.isActive, w.isInPictureInPictureMode, root)
    }
  }

  /** Home leaves a picture-in-picture window where it is, and it would be blocked again and again. */
  private fun closeSmallWindow(pkg: String) {
    for (w in service.windows) {
      if (!w.isInPictureInPictureMode) continue
      val root = w.root?.takeIf { it.packageName?.toString() == pkg } ?: continue
      val done = root.performAction(AccessibilityNodeInfo.ACTION_DISMISS)
      DiagnosticLog.log("block") { "picture in picture of $pkg closed: $done" }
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
  private fun isAppEvent(e: AccessibilityEvent, pkg: String): Boolean {
    // Locked, an app in the background can still send events: only a window on screen counts.
    // Neither does the app just sent away: if it really returns, [evaluate] sees its window.
    val w = service.windows.firstOrNull { it.id == e.windowId } ?: return !keyguard.isKeyguardLocked && !isLate(pkg)
    val isApp = w.type == AccessibilityWindowInfo.TYPE_APPLICATION
    if (!isApp) DiagnosticLog.detail("app") { "event of $pkg not counted: its window is of type ${w.type}" }
    return isApp
  }

  private fun isLate(pkg: String): Boolean {
    val late = covers.isLate(pkg, visiblePackages, SystemClock.elapsedRealtime())
    if (late) DiagnosticLog.log("app") { "late event of $pkg, already sent away" }
    return late
  }

  private fun rootOf(pkg: String): AccessibilityNodeInfo? =
    service.windows.firstNotNullOfOrNull { w ->
      if (w.type != AccessibilityWindowInfo.TYPE_APPLICATION) null
      else w.root?.takeIf { it.packageName?.toString() == pkg }
    }

  // ---- Blocking ----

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
    if (!edit.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)) {
      DiagnosticLog.log("site") { "$pkg: the address bar can't be written in" }
      return false
    }
    if (!edit.performAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_IME_ENTER.id)) {
      DiagnosticLog.log("site") { "$pkg: the address bar can't be confirmed" }
      return false
    }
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

  private fun block(pkg: String, b: Banner.Blocked, leave: Leave, reopen: Reopen?) {
    val pinned = isPinned()
    if (pinned) DiagnosticLog.log("block") { "the app is pinned" }
    go(covers.block(pkg, b, leave, reopen, SystemClock.elapsedRealtime(), pinned, overlay.isShown))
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
    DiagnosticLog.detail("usage") {
      val inUse = visiblePackages + listOfNotNull(foreground)
      byProfile.entries.joinToString { (id, u) ->
        "${DiagnosticText.profile(state, id)}: ${u.totalMs / 1000} s in all, " + inUse.joinToString { "$it ${(u.msByApp[it] ?: 0) / 1000} s ${u.opensByApp[it] ?: 0} opens" }
      }.takeIf { it.isNotEmpty() && it != usageLogged }?.also { usageLogged = it }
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
    val next = if (!covers.isWaiting) BlockingNow.nextLimitIn(state, cNow, inUse) else null
    val pillLeft = if (!covers.isWaiting) BlockingNow.pillLeftIn(state, cNow, inUse) else null
    limitEndsAt = pillLeft?.let { repo.now() + it }
    showCountdown()
    val checkIn = next?.let { if (pillLeft != null) it else it - MINUTE_MS }
    checkIn?.let { handler.postDelayed(limitCheck, it.coerceAtLeast(MIN_LIMIT_CHECK_MS)) }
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
    /** Android's events can come a moment late: a limit almost reached is counted again. */
    private const val MIN_LIMIT_CHECK_MS = 1_000L
    private const val NAV_MODE_GESTURAL = 2
    /** Far more than a browser's own controls. */
    private const val MAX_TAG_NODES = 500
    private const val NEW_TAB_MS = 10_000L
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
