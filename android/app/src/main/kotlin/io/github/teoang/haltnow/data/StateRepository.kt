package io.github.teoang.haltnow.data

import android.content.Context
import android.util.AtomicFile
import android.util.Log
import io.github.teoang.haltnow.core.AppState
import io.github.teoang.haltnow.core.Change
import io.github.teoang.haltnow.core.DiagnosticText
import io.github.teoang.haltnow.core.PendingChange
import io.github.teoang.haltnow.core.RestoreBackup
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

  private val dir: File = context.createDeviceProtectedStorageContext().filesDir
  private val stateFile = AtomicFile(File(dir, "state.json"))
  private val usageFile = AtomicFile(File(dir, "usage.json"))
  private val lock = Any()

  private val _state = MutableStateFlow(load(stateFile, AppState(settings = Settings.NEW_INSTALL), StateCodec::decode))
  val state: StateFlow<AppState> = _state.asStateFlow()

  private val _usage = MutableStateFlow(load(usageFile, UsageLedger(), StateCodec::decodeUsage))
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
      val stats = s.pending.filter { it.appliesAt <= now }.sortedBy { it.appliesAt }
        .mapNotNull { (it.change as? RestoreBackup)?.backup?.stats }.lastOrNull()
      write(TimeDelay.applyDue(s, now))
      stats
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
      restoredStats = before.pending.filter { it.appliesAt <= now }.sortedBy { it.appliesAt }
        .mapNotNull { (it.change as? RestoreBackup)?.backup?.stats }.lastOrNull()
      val base = TimeDelay.applyDue(before, now)
      val (next, queued) = TimeDelay.submitAll(base, changes, now) { UUID.randomUUID().toString() }
      val queuedChanges = queued.map { it.change }.toSet()
      val appliedNow = changes.filterNot { it in queuedChanges }
        .mapNotNull { (it as? RestoreBackup)?.backup?.stats }.lastOrNull()
      if (appliedNow != null) restoredStats = appliedNow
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
    disk.execute { save(usageFile, encoded) }
  }

  private fun write(next: AppState) {
    if (next == _state.value) return
    _state.value = next
    val encoded = StateCodec.encode(next)
    disk.execute { save(stateFile, encoded) }
  }

  private fun save(file: AtomicFile, text: String) {
    val out = file.startWrite()
    try {
      out.write(text.toByteArray())
      file.finishWrite(out)
    } catch (e: Exception) {
      file.failWrite(out)
      Log.e("HaltNow", "Failed to save ${file.baseFile.name}", e)
      DiagnosticLog.error("save ${file.baseFile.name}", e)
    }
  }

  private fun <T> load(file: AtomicFile, default: T, decode: (String) -> T): T = try {
    if (file.baseFile.exists()) decode(String(file.readFully())) else default
  } catch (e: Exception) {
    DiagnosticLog.error("${file.baseFile.name} can't be read, starting from nothing", e)
    // A corrupt file must never unlock anything silently; but we can't do better than the
    // last good write, which AtomicFile already guarantees. Fall back to defaults.
    default
  }
}
