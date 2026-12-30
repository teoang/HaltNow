package io.github.teoang.haltnow

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.UserManager
import android.util.Log
import android.view.HapticFeedbackConstants
import io.github.teoang.haltnow.core.SetQuickBlockEnd
import io.github.teoang.haltnow.core.TamperVocab
import io.github.teoang.haltnow.data.AppCategoryCatalog
import io.github.teoang.haltnow.data.Blocking
import io.github.teoang.haltnow.data.InstalledApps
import io.github.teoang.haltnow.data.PlaceTracker
import io.github.teoang.haltnow.data.StateRepository
import io.github.teoang.haltnow.guard.AdminReceiver
import io.github.teoang.haltnow.guard.AndroidDumbphoneVibrator
import io.github.teoang.haltnow.guard.CrashRestart
import io.github.teoang.haltnow.guard.DumbphoneCountdown
import io.github.teoang.haltnow.guard.DumbphoneLiveUpdate
import io.github.teoang.haltnow.guard.DumbphoneShortcuts
import io.github.teoang.haltnow.guard.EdgeAlarm
import io.github.teoang.haltnow.guard.GuardService
import io.github.teoang.haltnow.guard.Vocabulary
import io.github.teoang.haltnow.stats.StatsRepository
import io.github.teoang.haltnow.diagnostics.DiagnosticLog
import io.github.teoang.haltnow.diagnostics.Diagnostics
import io.github.teoang.haltnow.telemetry.Telemetry
import io.github.teoang.haltnow.update.Updater
import java.util.concurrent.Executors
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class HaltNowApp : Application() {

  /**
   * Long-lived scope for app-wide work (update checks, state ticks). A failure here is logged, not
   * thrown: it would kill the process, accessibility service included.
   */
  val scope = CoroutineScope(
    SupervisorJob() + Dispatchers.Default + CoroutineExceptionHandler { _, e ->
      Log.e("HaltNow", "Background work failed", e)
      DiagnosticLog.error("background work", e)
    },
  )

  private val stateDisk by lazy {
    Executors.newSingleThreadExecutor { r -> Thread(r, "haltnow-state-io").apply { isDaemon = true } }
  }
  /** The time rules and limits go by: tests move it. */
  @Volatile internal var clock: () -> Long = System::currentTimeMillis
  val repository: StateRepository by lazy {
    StateRepository(
      this,
      disk = stateDisk,
      onRestoreStats = { restored -> scope.launch(Dispatchers.IO) { stats.restore(restored) } },
      clock = { clock() },
    )
  }
  val installedApps by lazy { InstalledApps(this) }
  val categories by lazy { AppCategoryCatalog(this) }
  val updater by lazy { Updater(this) }
  val diagnostics by lazy { Diagnostics(this) }
  val places by lazy { PlaceTracker(this) }
  val blocking by lazy {
    // Without the accessibility service nothing is blocked by place: no reason to look for the phone.
    Blocking(repository, { places.status() }, scope) { if (GuardService.running != null) places.sync(it, repository.now()) }
  }
  /** Whether an app with `Grayscale` is on screen: [GuardService] sees it, the notification listener changes the colors. */
  val gray = MutableStateFlow(false)
  /** The apps playing audio or video on this phone: the other way round. */
  val playing = MutableStateFlow<Set<String>>(emptySet())
  val stats by lazy { StatsRepository(this, repository, installedApps) }
  val tamperVocab: TamperVocab by lazy { Vocabulary.load(this) }
  /** Delivers a touch haptic to the resumed [MainActivity], when on screen. */
  @Volatile var foregroundHaptic: ((Int) -> Unit)? = null

  val dumbphoneCountdown by lazy {
    DumbphoneCountdown(
      scope = scope,
      vibrator = AndroidDumbphoneVibrator(
        context = this,
        foregroundConfirm = {
          val sink = foregroundHaptic ?: return@AndroidDumbphoneVibrator false
          sink(HapticFeedbackConstants.CONFIRM)
          true
        },
      ),
      skipCountdown = { repository.state.value.settings.skipDumbphoneCountdown },
      isActive = { repository.state.value.activeQuickBlock(repository.now()) != null },
      onActivate = { minutes ->
        val now = repository.now()
        val allow = repository.state.value.settings.dumbphone.allowedApps ?: installedApps.quickBlockAllowlist()
        val change = SetQuickBlockEnd(now + minutes * 60_000L, allow)
        val queued = repository.submit(listOf(change))
        Telemetry.changes(listOf(change), queued.size)
        DumbphoneLiveUpdate.sync(this, repository.state.value, repository.now())
      },
    )
  }

  override fun onCreate() {
    super.onCreate()
    instance = this
    CrashRestart.install(this)
    diagnostics.start()
    // Firebase and Statistics backfill need credential-encrypted storage (and aren't needed on
    // the lock screen), so both wait for the first unlock after a reboot.
    UnlockGate({ getSystemService(UserManager::class.java).isUserUnlocked }, ::onUserUnlocked).run {
      scope.launch {
        repository.state.map { it.settings.analytics }.distinctUntilChanged().collect { Telemetry.apply(this@HaltNowApp, it) }
      }
      scope.launch {
        repository.state.map { it.settings.dumbphone.durations }.distinctUntilChanged().collect {
          DumbphoneShortcuts.sync(this@HaltNowApp, it)
        }
      }
      // Saves the past days Android still has usage events for (Statistics).
      scope.launch(Dispatchers.IO) {
        delay(2_000L)
        stats.backfill()
      }
    }
    // Every state change can move the next time edge (#41).
    scope.launch {
      repository.state.collect { EdgeAlarm.schedule(this@HaltNowApp, it, repository.now()) }
    }
    // Remove Device Admin when Strict mode turns off (in background, via backup, or at end of onboarding).
    scope.launch {
      repository.state
        .map { it.settings.onboardingDone && !it.settings.preventBypasses }
        .distinctUntilChanged()
        .collect { shouldRemove ->
          if (shouldRemove) AdminReceiver.sync(this@HaltNowApp, repository.state.value)
        }
    }
    // Pre-load anti-tampering vocabulary and system/browser package lists off the main thread so
    // GuardService and the first CP scan don't stall waiting for PackageManager / Resources IPC.
    scope.launch(Dispatchers.IO) { tamperVocab }
    scope.launch(Dispatchers.IO) {
      installedApps.alwaysAllowed()
      installedApps.browsers()
    }
    // Let GuardService arm first before scanning all installed apps for categories; still finishes
    // well before the user unlocks the phone.
    scope.launch(Dispatchers.IO) {
      delay(1_000L)
      refreshCategories()
    }
    io.github.teoang.haltnow.update.ApprovedUpdate.start(this)
    val nm = getSystemService(NotificationManager::class.java)
    nm.createNotificationChannel(
      NotificationChannel(CHANNEL_UPDATES, getString(R.string.channel_updates), NotificationManager.IMPORTANCE_DEFAULT),
    )
    // Silent: it only shows the time left of a session the user just started.
    // Minimal: collapsed at the bottom of the shade, no status bar icon.
    nm.createNotificationChannel(
      NotificationChannel(CHANNEL_PROTECTION, getString(R.string.channel_protection), NotificationManager.IMPORTANCE_MIN),
    )
    nm.createNotificationChannel(
      NotificationChannel(CHANNEL_DUMBPHONE, getString(R.string.quick_block_title), NotificationManager.IMPORTANCE_LOW),
    )
  }

  /** Reads which category each app is in; apps new to a category with a rule follow it from now. */
  suspend fun refreshCategories() {
    withContext(Dispatchers.IO) { categories.refresh() }
    withContext(Dispatchers.Main) { blocking.refresh() }
  }

  private fun onUserUnlocked(callback: () -> Unit) {
    registerReceiver(
      object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
          unregisterReceiver(this)
          callback()
        }
      },
      IntentFilter(Intent.ACTION_USER_UNLOCKED),
    )
  }

  companion object {
    const val CHANNEL_UPDATES = "updates"
    const val CHANNEL_DUMBPHONE = "dumbphone"
    const val CHANNEL_PROTECTION = "protection"
    lateinit var instance: HaltNowApp
      private set
  }
}
