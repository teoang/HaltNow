package io.github.teoang.haltnow.guard

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import io.github.teoang.haltnow.HaltNowApp
import io.github.teoang.haltnow.core.AppState
import io.github.teoang.haltnow.core.AppsInUse
import io.github.teoang.haltnow.core.DiagnosticText
import io.github.teoang.haltnow.core.NextLimit
import io.github.teoang.haltnow.core.Openings
import io.github.teoang.haltnow.core.Playback
import io.github.teoang.haltnow.core.UsageFromEvents
import io.github.teoang.haltnow.core.UsageTracker
import io.github.teoang.haltnow.diagnostics.DiagnosticLog
import io.github.teoang.haltnow.guard.Guard.Companion.safe
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * Counts today's use for the limits, and knows when to count again: when a limit is about to run out,
 * or a break is over. Main thread only, and never later: who asks for a count uses it right after.
 */
internal class UsageMeter(
  private val context: Context,
  private val app: HaltNowApp,
  /** Something changes about now: time for another [count]. */
  private val onCountAgain: () -> Unit,
  /** The same, for a time limit of the apps in use: one of them may have to be blocked. */
  private val onLimit: () -> Unit,
) {
  private val repo = app.repository
  private val handler = Handler(Looper.getMainLooper())
  private val source = UsageSource(context)
  private var tracker = UsageTracker()
  private var lastFlush = 0L
  private var logged = ""

  /** The apps playing whose limits count it, as of the last count. */
  private var playing: Set<String> = emptySet()

  /** A time limit runs out about now, if the apps on screen stayed the same. */
  private val limitCheck = Runnable { safe { onLimit() } }

  /** A block after the time chosen is over: the app can be opened again. */
  private val breakEnd = Runnable { safe { onCountAgain() } }

  /** A time limit runs out about now for an app playing in the background. */
  private val playCheck = Runnable { safe { onCountAgain() } }

  private fun conditions() = app.blocking.conditions()

  /** The apps with a window on screen are now [packages]. */
  fun onWindows(packages: Set<String>) { tracker = tracker.onWindows(packages, repo.now()) }

  /** [pkg] was opened and found blocked: not an open. */
  fun onBlocked(pkg: String) {
    if (tracker.hasLimits(repo.state.value)) repo.updateUsage(persist = false) { it.blocked(pkg, repo.now()) }
  }

  /**
   * Brings today's limits up to date from Android's usage events, counting only the use inside the
   * spans each profile was active (#59). Keeps counting what happened while HaltNow was stopped.
   * Without Usage access nothing is counted, and the missing permission is shown instead.
   *
   * Returns when the limits of the apps [inUse] run out, for those whose time left is to be shown.
   * None [isRunning] down while the phone is locked or a screen covers the app before opening.
   */
  fun count(inUse: AppsInUse, isRunning: Boolean): Map<String, Long> {
    handler.removeCallbacks(limitCheck)
    handler.removeCallbacks(breakEnd)
    handler.removeCallbacks(playCheck)
    val state = repo.state.value
    val c = conditions()
    val last = tracker
    tracker = last.countedAt(state, c)
    if (!PermissionCheck.usageAccess(context) || !last.hasLimits(state)) return emptyMap()
    val alwaysAllowed = app.installedApps.alwaysAllowed()
    recordPlayback(state, c.now, alwaysAllowed)
    val dayStart = UsageFromEvents.dayStart(state, c.now, c.zone)
    val events = source.events(dayStart, c.now)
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
      }.takeIf { it.isNotEmpty() && it != logged }?.also { logged = it }
    }
    // Played without opening the app: its fixed time starts too.
    for (pkg in playing) if (Openings.startsByItself(state, pkg, conditions())) repo.updateUsage { Openings.start(state, pkg, null, conditions()) }
    playing.mapNotNull { Playback.leftMs(state, it, conditions()) }.minOrNull()?.let { handler.postDelayed(playCheck, it.coerceAtLeast(1_000L)) }
    NextLimit.breakEndIn(repo.usage.value, c.now)?.let { handler.postDelayed(breakEnd, it) }
    flushSometimes()
    if (!isRunning) return emptyMap()
    // One by one: in split screen each app shows its own.
    val counted = conditions()
    val next = inUse.counted(alwaysAllowed).associateWith { NextLimit.of(state, counted, setOf(it)) }
    next.values.mapNotNull { it.checkIn }.minOrNull()?.let { handler.postDelayed(limitCheck, it) }
    val at = repo.now()
    return buildMap { next.forEach { (pkg, limit) -> limit.pillLeft?.let { put(pkg, at + it) } } }
  }

  private fun flushSometimes() {
    val now = SystemClock.elapsedRealtime()
    if (now - lastFlush <= FLUSH_MS) return
    lastFlush = now
    app.scope.launch(Dispatchers.IO) { safe { repo.flushUsage() } }
  }

  /** Brings what is playing up to [now], for `Count background playback`. */
  private fun recordPlayback(state: AppState, now: Long, alwaysAllowed: Set<String>) {
    val current = app.playing.value.filterTo(HashSet()) { it !in alwaysAllowed && Playback.isCounted(state, it) }
    if (current.isEmpty() && playing.isEmpty()) return
    if (current != playing) DiagnosticLog.log("media") { "counting what plays in $current" }
    val before = playing
    playing = current
    repo.updateUsage(persist = false) { it.copy(plays = Playback.record(it.plays, before, current, now)) }
  }

  /** After the last count, which plans the next ones. */
  fun stop() = handler.removeCallbacksAndMessages(null)

  private companion object {
    const val FLUSH_MS = 30_000L
  }
}
