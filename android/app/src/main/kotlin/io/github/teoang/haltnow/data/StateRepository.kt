package io.github.teoang.haltnow.data

import android.content.Context
import android.util.AtomicFile
import io.github.teoang.haltnow.core.AppState
import io.github.teoang.haltnow.core.Change
import io.github.teoang.haltnow.core.DiagnosticText
import io.github.teoang.haltnow.core.PendingChange
import io.github.teoang.haltnow.core.Settings
import io.github.teoang.haltnow.core.StateCodec
import io.github.teoang.haltnow.core.StatsLog
import io.github.teoang.haltnow.core.TimeDelay
import io.github.teoang.haltnow.core.UsageLedger
import io.github.teoang.haltnow.diagnostics.DiagnosticLog
import java.io.File
import java.util.UUID
import java.util.concurrent.Executor
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Single source of truth for rules and usage. Stored in device-protected storage, so the
 * accessibility service can read it before the first unlock after a reboot.
 *
 * Waiting changes are applied by comparing their time with the phone clock ([tick]); there is
 * no timer to lose when the app is killed or the phone is off.
 *
 * Disk writes run on [disk] (an ordered single-thread executor in production, direct in tests)
 * so UI interactions never block the main thread on `fsync`.
 */
class StateRepository(
  context: Context,
  private val disk: Executor = Executor(Runnable::run),
  private val onRestoreStats: ((StatsLog) -> Unit)? = null,
  private val clock: () -> Long = System::currentTimeMillis,
) {

  private val files = StateFiles(context)
  private val usageFile = AtomicFile(File(context.createDeviceProtectedStorageContext().filesDir, "usage.json"))
  private val lock = Any()

  private val _state = MutableStateFlow(load())
  val state: StateFlow<AppState> = _state.asStateFlow()

  /** The saved rules couldn't be read, and the user hasn't seen it yet. */
  private val _rulesLost = MutableStateFlow(files.hasDamaged)
  val rulesLost: StateFlow<Boolean> = _rulesLost.asStateFlow()

  private val _usage = MutableStateFlow(loadUsage())
  val usage: StateFlow<UsageLedger> = _usage.asStateFlow()

  init {
    tick()
  }

  fun now(): Long = clock()

  /** Applies waiting changes that are due. Cheap when nothing is due. */
  fun tick() {
    val restoredStats = synchronized(lock) {
      val s = _state.value
      val now = clock()
      val next = TimeDelay.nextDue(s) ?: return
      if (next > now) return
      DiagnosticLog.log("change") { "applies now: " + s.pending.filter { it.appliesAt <= now }.joinToString("; ") { DiagnosticText.change(s, it.change) } }
      write(TimeDelay.applyDue(s, now))
      TimeDelay.statsToRestore(s, now)
    }
    restoredStats?.let { onRestoreStats?.invoke(it) }
  }

  /** Submits changes in order. Returns the ones that were queued. */
  fun submit(vararg changes: Change): List<PendingChange> = submit(changes.toList())

  fun submit(changes: List<Change>): List<PendingChange> {
    var restoredStats: StatsLog? = null
    val queued = synchronized(lock) {
      val now = clock()
      val before = _state.value
      val base = TimeDelay.applyDue(before, now)
      val (next, queued) = TimeDelay.submitAll(base, changes, now) { UUID.randomUUID().toString() }
      restoredStats = TimeDelay.statsToRestore(before, now, changes, queued)
      DiagnosticLog.log("change") {
        val waiting = queued.associate { it.change to it.appliesAt }
        changes.joinToString("; ") { c -> DiagnosticText.change(before, c) + (waiting[c]?.let { ", waits until ${DiagnosticText.time(it)}" } ?: ", now") }
      }
      write(next)
      queued
    }
    restoredStats?.let { onRestoreStats?.invoke(it) }
    return queued
  }

  fun preview(changes: List<Change>): Pair<List<Change>, List<PendingChange>> =
    TimeDelay.preview(_state.value, changes, clock())

  fun cancel(pendingId: String) = synchronized(lock) {
    DiagnosticLog.log("change") { "cancelled a waiting change" }
    write(TimeDelay.cancel(_state.value, pendingId))
  }

  fun cancelAll() = synchronized(lock) {
    DiagnosticLog.log("change") { "cancelled all waiting changes" }
    write(TimeDelay.cancelAll(_state.value))
  }

  /** Replaces the whole state (restore after validation by the caller). */
  fun replace(state: AppState) = synchronized(lock) { write(state) }

  private var usageDirty = false

  /**
   * Updates usage counters. With [persist] false the change stays in memory until the next
   * [flushUsage]: the guard counts time often and must not write a file each time.
   */
  fun updateUsage(persist: Boolean = true, f: (UsageLedger) -> UsageLedger) = synchronized(lock) {
    val next = f(_usage.value)
    if (next == _usage.value) return@synchronized
    _usage.value = next
    usageDirty = true
    if (persist) flushUsage()
  }

  fun flushUsage() = synchronized(lock) {
    if (!usageDirty) return@synchronized
    usageDirty = false
    val encoded = StateCodec.encodeUsage(_usage.value)
    disk.execute { usageFile.save(encoded) }
  }

  private fun write(next: AppState) {
    if (next == _state.value) return
    _state.value = next
    val encoded = StateCodec.encode(next)
    disk.execute { files.write(encoded) }
  }

  fun rulesLostSeen() {
    _rulesLost.value = false
    disk.execute { files.damagedSeen() }
  }

  private fun load(): AppState {
    val saved = files.read() ?: return AppState(settings = Settings.NEW_INSTALL)
    disk.execute { files.keepGood(saved) }
    return saved
  }

  private fun loadUsage(): UsageLedger = try {
    if (usageFile.baseFile.exists()) StateCodec.decodeUsage(String(usageFile.readFully())) else UsageLedger()
  } catch (e: Exception) {
    DiagnosticLog.error("${usageFile.baseFile.name} can't be read, starting from nothing", e)
    UsageLedger()
  }
}
