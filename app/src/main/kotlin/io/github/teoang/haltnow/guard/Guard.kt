package io.github.teoang.haltnow.guard

import android.accessibilityservice.AccessibilityService
import android.app.KeyguardManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import io.github.teoang.haltnow.HaltNowApp
import io.github.teoang.haltnow.MainActivity
import io.github.teoang.haltnow.core.BlockEngine
import io.github.teoang.haltnow.core.BlockReason
import io.github.teoang.haltnow.core.Browsers
import io.github.teoang.haltnow.core.Conditions
import io.github.teoang.haltnow.core.NewApps
import io.github.teoang.haltnow.core.UsageCounter
import java.time.ZoneId

/**
 * Blocking (SPEC §1-2). Runs on the main thread of the accessibility service:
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
  private val power = service.getSystemService(PowerManager::class.java)

  private var alwaysAllowed: Set<String> = emptySet()
  private var browsers: Set<String> = emptySet()
  private var packagesLoadedAt = 0L

  /** The app in front, and since when (elapsed realtime) its time hasn't been counted. */
  private var foreground: String? = null
  private var countedUntil = 0L

  private var banner: Banner? = null
  private var lastGlobalAction = 0L
  private var lastSiteCheck = 0L
  private var siteBacks = 0
  private var lastFlush = 0L
  private var lastEffects = 0L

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
            creditTime()
            repo.flushUsage()
            handler.removeCallbacks(ticker)
          }
          Intent.ACTION_SCREEN_ON, Intent.ACTION_USER_PRESENT -> {
            countedUntil = SystemClock.elapsedRealtime()
            handler.removeCallbacks(ticker)
            handler.post(ticker)
            evaluate()
          }
          Intent.ACTION_PACKAGE_ADDED, Intent.ACTION_PACKAGE_REMOVED, Intent.ACTION_PACKAGE_CHANGED -> {
            packagesLoadedAt = 0
            if (intent.action == Intent.ACTION_PACKAGE_ADDED && !intent.getBooleanExtra(Intent.EXTRA_REPLACING, false)) {
              intent.data?.schemeSpecificPart?.let { catchNewApps(setOf(it)) }
            }
            saveKnownPackages()
          }
        }
      }
    }
  }

  fun start() = safe {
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
    countedUntil = SystemClock.elapsedRealtime()
    // Apps installed while HaltNow wasn't running (SPEC §1).
    catchNewApps(NewApps.appeared(knownPackages(), installed.launchablePackages()))
    saveKnownPackages()
    handler.post(ticker)
    anti.start()
    evaluate()
  }

  fun stop() = safe {
    handler.removeCallbacksAndMessages(null)
    runCatching { service.unregisterReceiver(receiver) }
    creditTime()
    repo.flushUsage()
    overlay.hide()
    anti.stop()
  }

  fun onEvent(e: AccessibilityEvent) = safe {
    if (anti.onEvent(e)) return@safe
    when (e.eventType) {
      AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED, AccessibilityEvent.TYPE_WINDOWS_CHANGED -> evaluate()
      AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED, AccessibilityEvent.TYPE_VIEW_TEXT_CHANGED -> {
        val fg = foreground ?: return@safe
        if (e.packageName?.toString() == fg && Browsers.isSupported(fg)) checkSiteSoon()
      }
    }
  }

  // ---- Decisions ----

  private fun conditions() = Conditions(repo.now(), ZoneId.systemDefault(), repo.usage.value, app.places.status())

  /** Re-reads which app is in front and blocks it if needed. */
  fun evaluate() {
    refreshPackages()
    val pkg = topApp() ?: return
    if (pkg != foreground) switchTo(pkg)
    checkApp(pkg)
  }

  private fun switchTo(pkg: String) {
    creditTime()
    foreground = pkg
    siteBacks = 0
    if (pkg in alwaysAllowed) return
    val state = repo.state.value
    val c = conditions()
    // An open that is refused doesn't count; the one that uses the last open does.
    if (BlockEngine.decideApp(state, pkg, c, alwaysAllowed) == null) {
      repo.updateUsage(persist = false) { UsageCounter.addOpen(state, it, pkg, c) }
    }
  }

  private fun checkApp(pkg: String) {
    if (pkg in alwaysAllowed) return
    val state = repo.state.value
    val c = conditions()
    val reason = BlockEngine.decideApp(state, pkg, c, alwaysAllowed)
      ?: BlockEngine.decideBrowser(state, pkg, browsers, c)
    if (reason != null) {
      block(Banner.Blocked(installed.label(pkg), reason), GlobalAction.HOME)
      return
    }
    if (Browsers.isSupported(pkg)) checkSite(pkg)
  }

  private fun checkSiteSoon() {
    val now = SystemClock.elapsedRealtime()
    if (now - lastSiteCheck < 250) {
      handler.removeCallbacks(siteCheck)
      handler.postDelayed(siteCheck, 250)
      return
    }
    lastSiteCheck = now
    foreground?.let(::checkSite)
  }

  private val siteCheck = Runnable { safe { lastSiteCheck = SystemClock.elapsedRealtime(); foreground?.let(::checkSite) } }

  private fun checkSite(pkg: String) {
    val host = readHost(pkg) ?: return
    val reason = BlockEngine.decideSite(repo.state.value, host, conditions())
    if (reason == null) {
      siteBacks = 0
      return
    }
    // Back leaves the page (or closes a tab opened from a link). If the site is still there
    // after a few tries, go Home.
    siteBacks++
    val action = if (siteBacks <= 3) GlobalAction.BACK else GlobalAction.HOME
    block(Banner.Blocked(host.removePrefix("www."), reason), action)
    handler.postDelayed(siteCheck, 700)
  }

  private fun readHost(pkg: String): String? {
    val root = rootOf(pkg) ?: return null
    for (id in Browsers.urlBarIds(pkg)) {
      val node = root.findAccessibilityNodeInfosByViewId(id).firstOrNull() ?: continue
      return Browsers.hostFromBar(node.text, node.isFocused)
    }
    return null
  }

  // ---- Windows ----

  /** The focused app window on the default display; falls back to the topmost app window. */
  private fun topApp(): String? {
    val apps = service.windows.filter { it.type == AccessibilityWindowInfo.TYPE_APPLICATION }
    val w = apps.firstOrNull { it.isFocused } ?: apps.firstOrNull { it.isActive } ?: apps.firstOrNull() ?: return null
    return w.root?.packageName?.toString()
  }

  private fun rootOf(pkg: String): AccessibilityNodeInfo? =
    service.windows.firstNotNullOfOrNull { w ->
      if (w.type != AccessibilityWindowInfo.TYPE_APPLICATION) null
      else w.root?.takeIf { it.packageName?.toString() == pkg }
    }

  // ---- Blocking ----

  enum class GlobalAction { HOME, BACK }

  private fun block(b: Banner, action: GlobalAction) {
    showBanner(b)
    val now = SystemClock.elapsedRealtime()
    if (now - lastGlobalAction < 400) return
    lastGlobalAction = now
    service.performGlobalAction(
      if (action == GlobalAction.HOME) AccessibilityService.GLOBAL_ACTION_HOME else AccessibilityService.GLOBAL_ACTION_BACK,
    )
    creditTime()
  }

  fun showBanner(b: Banner) {
    if (banner == b && overlay.isShown) return
    banner = b
    overlay.show {
      BannerScreen(
        b,
        repo.state.value.settings.theme,
        onClose = { safe { closeBanner() } },
        onOpenProfile = { id -> safe { closeBanner(); openProfile(id) } },
      )
    }
  }

  fun closeBanner() {
    // A protected screen's banner stays until the screen is verified closed.
    if (banner == Banner.Protected && anti.isOpen) return
    banner = null
    overlay.hide()
    // If something blocked is still in front (Home didn't work), block it again.
    handler.postDelayed({ safe { anti.recheck(); evaluate() } }, 150)
  }

  val bannerShown get() = overlay.isShown

  private fun openProfile(id: String) {
    service.startActivity(
      Intent(service, MainActivity::class.java)
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        .putExtra(MainActivity.EXTRA_OPEN, MainActivity.OPEN_PROFILE)
        .putExtra(MainActivity.EXTRA_PROFILE_ID, id),
    )
  }

  // ---- Time ----

  private fun tick() {
    repo.tick()
    anti.tick()
    creditTime()
    foreground?.let(::checkApp)
    val now = SystemClock.elapsedRealtime()
    if (now - lastEffects > 2_000) {
      lastEffects = now
      NotificationGuard.running?.let { safe { it.apply() } }
    }
    if (now - lastFlush > 30_000) {
      lastFlush = now
      repo.flushUsage()
    }
  }

  /** Adds the time since the last call to the app in front, if the phone is in use. */
  private fun creditTime() {
    val now = SystemClock.elapsedRealtime()
    val ms = now - countedUntil
    countedUntil = now
    val pkg = foreground ?: return
    if (ms <= 0 || ms > 5_000 || pkg in alwaysAllowed) return
    if (!power.isInteractive || keyguard.isKeyguardLocked || overlay.isShown) return
    val state = repo.state.value
    val c = conditions()
    repo.updateUsage(persist = false) { UsageCounter.addTime(state, it, pkg, ms, c) }
  }

  private fun refreshPackages() {
    val now = SystemClock.elapsedRealtime()
    if (packagesLoadedAt != 0L && now - packagesLoadedAt < 5 * 60_000) return
    packagesLoadedAt = now
    alwaysAllowed = installed.alwaysAllowed()
    browsers = installed.browsers()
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
    inline fun safe(block: () -> Unit) {
      try {
        block()
      } catch (t: Throwable) {
        android.util.Log.w("HaltNow", "guard", t)
      }
    }
  }
}
