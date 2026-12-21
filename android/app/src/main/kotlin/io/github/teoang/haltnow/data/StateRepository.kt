package io.github.teoang.haltnow.data

import android.content.Context
import android.util.AtomicFile
import io.github.teoang.haltnow.core.AppState
import io.github.teoang.haltnow.core.Change
import io.github.teoang.haltnow.core.PendingChange
import io.github.teoang.haltnow.core.StateCodec
import io.github.teoang.haltnow.core.TimeDelay
import io.github.teoang.haltnow.core.UsageLedger
import java.io.File
import java.util.UUID
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Single source of truth for rules and usage. Stored in device-protected storage, so the
 * accessibility service can read it before the first unlock after a reboot.
 *
 * Waiting changes are applied by comparing their time with the phone clock ([tick]); there is
 * no timer to lose when the app is killed or the phone is off.
 */
class StateRepository(context: Context, private val clock: () -> Long = System::currentTimeMillis) {

  private val dir: File = context.createDeviceProtectedStorageContext().filesDir
  private val stateFile = AtomicFile(File(dir, "state.json"))
  private val usageFile = AtomicFile(File(dir, "usage.json"))
  private val lock = Any()

  private val _state = MutableStateFlow(load(stateFile, AppState(), StateCodec::decode))
  val state: StateFlow<AppState> = _state.asStateFlow()

  private val _usage = MutableStateFlow(load(usageFile, UsageLedger(), StateCodec::decodeUsage))
  val usage: StateFlow<UsageLedger> = _usage.asStateFlow()

  init {
    tick()
  }

  fun now(): Long = clock()

  /** Applies waiting changes that are due. Cheap when nothing is due. */
  fun tick() {
    synchronized(lock) {
      val s = _state.value
      val next = TimeDelay.nextDue(s) ?: return
      if (next > clock()) return
      write(TimeDelay.applyDue(s, clock()))
    }
  }

  /** Submits changes in order. Returns the ones that were queued. */
  fun submit(vararg changes: Change): List<PendingChange> = submit(changes.toList())

  fun submit(changes: List<Change>): List<PendingChange> = synchronized(lock) {
    val now = clock()
    val base = TimeDelay.applyDue(_state.value, now)
    val (next, queued) = TimeDelay.submitAll(base, changes, now) { UUID.randomUUID().toString() }
    write(next)
    queued
  }

  fun preview(changes: List<Change>): Pair<List<Change>, List<PendingChange>> =
    TimeDelay.preview(_state.value, changes, clock())

  fun cancel(pendingId: String) = synchronized(lock) {
    write(TimeDelay.cancel(_state.value, pendingId))
  }

  fun cancelAll() = synchronized(lock) {
    write(TimeDelay.cancelAll(_state.value))
  }

  /** Replaces the whole state (restore after validation by the caller). */
  fun replace(state: AppState) = synchronized(lock) { write(state) }

  private var usageDirty = false

  /**
   * Updates usage counters. With [persist] false the change stays in memory until the next
   * [flushUsage]: the guard adds time every second and must not write a file each time.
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
    save(usageFile, StateCodec.encodeUsage(_usage.value))
  }

  private fun write(next: AppState) {
    if (next == _state.value) return
    _state.value = next
    save(stateFile, StateCodec.encode(next))
  }

  private fun save(file: AtomicFile, text: String) {
    val out = file.startWrite()
    try {
      out.write(text.toByteArray())
      file.finishWrite(out)
    } catch (e: Exception) {
      file.failWrite(out)
      throw e
    }
  }

  private fun <T> load(file: AtomicFile, default: T, decode: (String) -> T): T = try {
    if (file.baseFile.exists()) decode(String(file.readFully())) else default
  } catch (_: Exception) {
    // A corrupt file must never unlock anything silently; but we can't do better than the
    // last good write, which AtomicFile already guarantees. Fall back to defaults.
    default
  }
}
