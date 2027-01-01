package io.github.teoang.haltnow.guard

import android.accessibilityservice.AccessibilityService
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.accessibility.AccessibilityWindowInfo
import io.github.teoang.haltnow.HaltNowApp
import io.github.teoang.haltnow.core.CheckIns
import io.github.teoang.haltnow.diagnostics.DiagnosticLog
import io.github.teoang.haltnow.guard.Guard.Companion.safe

/**
 * How long each app has been used without a stop, and when to ask about it, for `Check in`. [Guard]
 * shows the question and says what was answered. Main thread only.
 */
internal class CheckInWatcher(
  private val service: AccessibilityService,
  private val app: HaltNowApp,
  /** Whether nothing else covers the screen, with the use counted up to now. */
  private val canAsk: () -> Boolean,
  private val isPinned: () -> Boolean,
  private val onDue: (pkg: String) -> Unit,
) {
  private val repo = app.repository
  private val audio = service.getSystemService(AudioManager::class.java)
  private val handler = Handler(Looper.getMainLooper())
  private val tick = Runnable { safe { check() } }
  private var uses = CheckIns()

  /** The apps being used are now [inUse]. */
  fun follow(inUse: Set<String>) {
    if (repo.state.value.profiles.none { it.checkInMinutes != null }) return stop()
    val at = SystemClock.elapsedRealtime()
    uses = uses.seen(inUse, at)
    schedule(at)
  }

  fun stop() {
    handler.removeCallbacks(tick)
    uses = CheckIns()
  }

  /** The question about [pkg] is being shown. Returns how long it had been used. */
  fun onAsked(pkg: String): Long {
    val at = SystemClock.elapsedRealtime()
    val usedMs = uses.usedMs(pkg, at)
    uses = uses.asked(at)
    DiagnosticLog.log("check in") { "asks about $pkg after ${usedMs / 1_000} s" }
    return usedMs
  }

  fun onKept(pkg: String) {
    DiagnosticLog.log("check in") { "keeps going in $pkg" }
    uses = uses.kept(pkg, SystemClock.elapsedRealtime())
  }

  fun onDone(pkg: String) {
    DiagnosticLog.log("check in") { "done with $pkg" }
    uses = uses.done(pkg)
  }

  private fun schedule(at: Long) {
    handler.removeCallbacks(tick)
    uses.nextIn(at, minutes())?.let { handler.postDelayed(tick, it.coerceAtLeast(1_000)) }
  }

  private fun check() {
    if (!canAsk()) return
    val at = SystemClock.elapsedRealtime()
    val pkg = uses.due(at, minutes()) ?: return
    if (isBusy() || pkg !in AppsOnScreen.read(service).packages) {
      uses = uses.later(at)
      schedule(at)
    } else onDue(pkg)
  }

  private fun minutes(): (String) -> Int? {
    val state = repo.state.value
    val c = app.blocking.conditions()
    return { CheckIns.minutes(state, it, c) }
  }

  /** In a call, writing, or in a pinned app, which can't be left. */
  private fun isBusy() =
    audio.mode != AudioManager.MODE_NORMAL || isPinned() || service.windows.any { it.type == AccessibilityWindowInfo.TYPE_INPUT_METHOD }
}
