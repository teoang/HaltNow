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
import io.github.teoang.haltnow.core.Opening
import io.github.teoang.haltnow.core.Openings
import io.github.teoang.haltnow.core.OpenInstead
import io.github.teoang.haltnow.core.Reopen
import io.github.teoang.haltnow.core.SetUnblock
import io.github.teoang.haltnow.core.Sites
import io.github.teoang.haltnow.core.UsageCounter
import io.github.teoang.haltnow.core.UsersOwn
import io.github.teoang.haltnow.core.Wait
import io.github.teoang.haltnow.core.YourReason
import io.github.teoang.haltnow.core.sections.SectionCatalog
import io.github.teoang.haltnow.data.AppEntry
import io.github.teoang.haltnow.diagnostics.DiagnosticLog
import io.github.teoang.haltnow.diagnostics.PanelRow
import io.github.teoang.haltnow.diagnostics.Shown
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
  private val log = GuardLog(service, app)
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
  private val newApps = NewAppsWatcher(service, repo, installed)
  private val countdown = CountdownOverlay(service, repo::now)
  private val pills = TimePills(service, app, onChanged = ::showCountdown)
  private val keyguard = service.getSystemService(KeyguardManager::class.java)

  private val alwaysAllowed: Set<String> get() = installed.alwaysAllowed()
  private val browsers: Set<String> get() = installed.browsers()

  /** The apps in use, as last seen on screen. */
  private var inUse = AppsInUse()
  private val meter = UsageMeter(service, app, onCountAgain = ::countUsage, onLimit = { countUsage(); recheck() })

  /** What covers the screen, and what did just before. It decides, [run] does. */
  private var covers = Covers()
  private var lastSiteCheck = 0L
  @Volatile private var statsDay: String? = null
  private var following: Job? = null
  private var followingPlayback: Job? = null

  private val silence = WaitingSilence(service)
  private val checkIns = CheckInWatcher(
    service,
    app,
    // A limit that is almost over is looked at too: from the use counted up to now.
    canAsk = { countUsage(); !overlay.isShown && covers.cover == Cover.None },
    isPinned = ::isPinned,
    onDue = { go(covers.checkIn(it)) },
  )

  val anti = AntiTamper(service, this)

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
            pills.clearLimits()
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
                pkg?.let { newApps.catch(setOf(it)) }
                newApps.save()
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
  internal val shownCheckIn: String? get() = (covers.cover as? Cover.CheckIn)?.pkg?.takeIf { overlay.isShown }
  internal val isCovered: Boolean get() = overlay.isShown
  internal val coverColor: Int get() = overlay.coverColor
  internal val shownPills: List<AppPills.Shown> get() = pills.shown
  internal fun chooseOpen(minutes: Int?) { waitId()?.let { open(it, minutes) } }
  internal fun chooseRefuse() { waitId()?.let(::refuse) }
  internal fun chooseKeepGoing() { (covers.cover as? Cover.CheckIn)?.let(::keepGoing) }
  internal fun chooseDone() { (covers.cover as? Cover.CheckIn)?.let(::doneWith) }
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
    handler.postDelayed({ safe { newApps.catchMissed() } }, 2_000)
  }

  fun stop() = safe {
    following?.cancel()
    followingPlayback?.cancel()
    app.gray.value = false
    runCatching { service.unregisterReceiver(receiver) }
    countUsage()
    meter.stop()
    handler.removeCallbacksAndMessages(null)
    repo.flushUsage()
    covers = Covers()
    checkIns.stop()
    silence.stop()
    recents.stop()
    picker.close()
    sections.destroy()
    overlay.destroy()
    countdown.hide()
    pills.stop()
    anti.stop()
    app.places.stop()
  }

  fun onEvent(e: AccessibilityEvent) {
    val start = SystemClock.uptimeMillis()
    val at = System.currentTimeMillis()
    handle(e)
    val took = SystemClock.uptimeMillis() - start
    // Only now: what is being written never comes before a block.
    log.onHandled(e, at, took)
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
    pills.show(state, isHidden || state.inEmergency(repo.now()))
    // Only what is used for real counts: not behind a cover, with the screen off or locked.
    checkIns.follow(if (isHidden || keyguard.isKeyguardLocked) emptySet() else inUse.all - alwaysAllowed)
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
    if (!screen.unread) meter.onWindows(packages)
    if (!screen.unread) log.onScreen(packages)
    if (packages != inUse.shown) DiagnosticLog.log("app") { "on screen: ${screen.windows.map { it.pkg + if (it.pip) " (picture in picture)" else "" }}${if (screen.unread) " and some not known yet" else ""}" }
    if (covers.passed.isNotEmpty() && !screen.unread && isScreenOn() && !keyguard.isKeyguardLocked) {
      covers = covers.followPassed(packages, SystemClock.elapsedRealtime())
    }
    if (!screen.unread) picker.onScreen(packages)
    val before = inUse
    inUse = before.seen(packages, top?.pkg, repo.now())
    val arePillsMoved = pills.onScreen(screen)
    if (inUse == before) {
      if (arePillsMoved) showCountdown()
      return
    }
    if (top != null && top.pkg != before.front) {
      log.onFront(top)
      pages.onSwitched()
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
      meter.onBlocked(pkg)
      block(pkg, Banner.Blocked(installed.label(pkg), reason), Leave.HOME, Reopen.App(pkg))
      log.onDecision(state, pkg, reason, c, at, isFront = pkg == inUse.front)
      return
    }
    log.onDecision(state, pkg, null, c, at, isFront = pkg == inUse.front)
    if (askFirst(pkg, state, c, isFocused)) return
    if (!isClosingProtected && pages.watches(pkg)) pages.check(pkg, root, isFocused)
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
    if (covers.isAsking) silence.start() else silence.stop()
    step.effects.forEach(::run)
  }

  private fun run(e: CoverEffect) {
    when (e) {
      is CoverEffect.ShowBanner -> showBanner(e.banner, e.fresh)
      is CoverEffect.ShowWaiting -> showWaiting(e.waiting, e.opening)
      is CoverEffect.ShowCheckIn -> showCheckIn(e.checkIn)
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
      is CoverEffect.AlreadyAsked -> log.onAlreadyAsked(e.leave, e.agoMs)
      is CoverEffect.SayGoodbye -> {
        e.smallWindow?.let(::closeSmallWindow) ?: service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_HOME)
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
    pills.clearLimits()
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

  // ---- While in use ----

  private fun showCheckIn(asked: Cover.CheckIn) {
    val usedMs = checkIns.onAsked(asked.pkg)
    val settings = repo.state.value.settings
    overlay.show {
      key(asked.id) {
        CheckInScreen(
          app = installed.label(asked.pkg),
          usedMs = usedMs,
          onDone = { safe { doneWith(asked) } },
          onKeepGoing = { safe { keepGoing(asked) } },
          theme = settings.theme,
          mascot = settings.mascot,
          onColor = { overlay.coverColor = it },
        )
      }
    }
    pills.clearLimits()
    showCountdown()
  }

  private fun keepGoing(asked: Cover.CheckIn) {
    if (covers.cover != asked) return
    checkIns.onKept(asked.pkg)
    go(covers.keepGoing(asked.id))
  }

  private fun doneWith(asked: Cover.CheckIn) {
    if (covers.cover != asked) return
    checkIns.onDone(asked.pkg)
    val own = AppsOnScreen.read(service).windows.filter { it.pkg == asked.pkg }
    go(covers.doneWith(asked.id, inSmallWindow = own.isNotEmpty() && own.all { it.pip }))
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
    log.onLeave(pkg, asked)
    val leave = if (asked == Leave.HOME && LockScreen.closeWithBack(keyguard.isKeyguardLocked)) Leave.BACK else asked
    val done = when (leave) {
      Leave.HOME -> service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_HOME)
      Leave.BACK -> service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK)
      Leave.NONE -> true
    }
    if (!done) DiagnosticLog.warn { "Android refused $leave" }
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
    val instead = (b as? Banner.Blocked)?.takeIf { !it.pinned }?.let {
      OpenInstead.suggestions(state, it.reason, conditions(), alwaysAllowed, browsers) { pkg ->
        service.packageManager.getLaunchIntentForPackage(pkg) != null
      }
    }.orEmpty().map { AppEntry(it, installed.label(it)) }
    val withReason = (b as? Banner.Blocked)?.takeIf { !it.pinned }?.let { YourReason.profile(state, it.reason, conditions()) }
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
        yourReason = withReason?.let(Shown::reason),
        openInstead = instead,
        onOpenInstead = { pkg ->
          safe {
            DiagnosticLog.log("banner") { "Open instead tapped" }
            closeBanner()
            openPackage(pkg)
          }
        },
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
    pills.clearLimits()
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
    val uri = Sites.link(raw).toUri()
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

  /** Brings the limits, and the times on the apps in use, up to date. */
  private fun countUsage() {
    countUsedToday()
    pills.clearLimits()
    pills.setLimits(meter.count(inUse, isRunning = isScreenOn() && !keyguard.isKeyguardLocked && !covers.isWaiting))
    showCountdown()
  }

  private fun countUsedToday() {
    val isOn = repo.state.value.settings.usedPill && isScreenOn() && !keyguard.isKeyguardLocked
    pills.countUsedToday(if (isOn) inUse.all - alwaysAllowed else emptySet())
  }

  fun label(pkg: String) = installed.label(pkg)

  companion object {
    /** Long enough for the system to read it as swipe-and-hold. */
    private const val UNPIN_GESTURE_MS = 2500L
    private const val PLACES_MS = 2_000L
    private const val NAV_MODE_GESTURAL = 2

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
