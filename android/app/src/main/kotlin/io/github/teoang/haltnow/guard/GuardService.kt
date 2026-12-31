package io.github.teoang.haltnow.guard

import android.accessibilityservice.AccessibilityService
import android.content.ComponentName
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityManager
import java.util.concurrent.Executor
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * The accessibility service: sees which app is in front, blocks it, and guards the system
 * surfaces that could switch HaltNow off (see local-only/ANTI-TAMPERING.md).
 */
class GuardService : AccessibilityService() {

  @Volatile private var guard: Guard? = null
  @Volatile private var isConnected = false
  private var isStopped = false

  @Volatile internal var early: EarlyCover? = null
    private set

  /**
   * Android asks for this executor once, in onBind, and calls the service on it from then on: with the
   * one of [EarlyCover] an event never waits for the main thread. After that it's the usual one.
   */
  override fun getMainExecutor(): Executor {
    if (isConnected) return super.getMainExecutor()
    val cover = early ?: EarlyCover(this) { guard }.also { early = it }
    return Executor(cover::execute)
  }

  override fun onServiceConnected() {
    super.onServiceConnected()
    isConnected = true
    // Before the window of the banner, which has to be over this one.
    early?.attach()
    Handler(Looper.getMainLooper()).post(::connect)
  }

  private fun connect() {
    if (isStopped) return
    running = this
    _isRunning.value = true
    guard = Guard(this).also { it.start() }
    ProtectionService.start(this)
  }

  override fun onAccessibilityEvent(event: AccessibilityEvent?) {
    event?.let { early?.onEvent(it) }
  }

  override fun onInterrupt() {}

  /** Opens [pkg] to choose what to hide in it. Main thread. */
  fun pickSection(profileId: String, pkg: String, page: Boolean) {
    guard?.pickSection(profileId, pkg, page)
  }

  /** Opens the app of a section that is being tried. Main thread. */
  fun trySection(profileId: String, sectionId: String) {
    guard?.trySection(profileId, sectionId)
  }

  override fun onUnbind(intent: android.content.Intent?): Boolean {
    stopGuard()
    markStopped()
    ProtectionService.stop()
    return super.onUnbind(intent)
  }

  override fun onDestroy() {
    stopGuard()
    markStopped()
    super.onDestroy()
  }

  private fun stopGuard() {
    isStopped = true
    guard?.stop()
    guard = null
    early?.destroy()
    early = null
  }

  private fun markStopped() {
    if (running === this) {
      running = null
      stoppedAt = SystemClock.elapsedRealtime()
      _isRunning.value = false
    }
  }

  companion object {
    /** Short window after process start or unbind while Android rebinds an enabled service (#63). */
    const val REBIND_GRACE_MS = 3_000L

    @Volatile var running: GuardService? = null
      private set

    @Volatile private var stoppedAt: Long = SystemClock.elapsedRealtime()

    private val _isRunning = MutableStateFlow(false)
    val isRunning: StateFlow<Boolean> = _isRunning.asStateFlow()

    fun component(context: Context) = ComponentName(context, GuardService::class.java)

    /**
     * Whether Accessibility is healthy: either running right now, or enabled and still inside the
     * brief [REBIND_GRACE_MS] window after process start / unbind while Android reconnects (#63).
     */
    fun isHealthy(context: Context, nowElapsedMs: Long = SystemClock.elapsedRealtime()): Boolean =
      isHealthy(
        enabled = isEnabled(context),
        running = running != null,
        elapsedSinceStopMs = (nowElapsedMs - stoppedAt).coerceAtLeast(0L),
      )

    internal fun isHealthy(enabled: Boolean, running: Boolean, elapsedSinceStopMs: Long): Boolean =
      enabled && (running || elapsedSinceStopMs < REBIND_GRACE_MS)

    /** Whether the user has turned HaltNow on in Accessibility settings. */
    fun isEnabled(context: Context): Boolean {
      val am = context.getSystemService(AccessibilityManager::class.java)
      val me = component(context)
      if (am != null && am.getEnabledAccessibilityServiceList(-1).any {
          it.resolveInfo.serviceInfo.let { s -> s.packageName == me.packageName && s.name == me.className }
        }) return true
      val list = Settings.Secure.getString(context.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES)
      return list?.split(':')?.any { ComponentName.unflattenFromString(it) == me } == true
    }
  }
}
