package io.github.teoang.haltnow.data

import android.content.Context
import android.util.AtomicFile
import android.util.Log
import io.github.teoang.haltnow.core.AppState
import io.github.teoang.haltnow.core.StateCodec
import io.github.teoang.haltnow.diagnostics.DiagnosticLog
import java.io.File
import java.io.FileOutputStream

/** The rules on disk: `state.json`, and a copy of the last one that could be read. */
internal class StateFiles(context: Context) {

  private val dir: File = context.createDeviceProtectedStorageContext().filesDir
  private val current = AtomicFile(File(dir, "state.json"))
  private val good = AtomicFile(File(dir, "state-good.json"))
  private val damaged = File(dir, "state-damaged.json")

  /** `state.json` couldn't be read, and the user hasn't been told yet: also after a restart. */
  val hasDamaged: Boolean get() = damaged.exists()

  /** The saved rules, or the last good ones when they can't be read. Null when there are none. */
  fun read(): AppState? {
    if (!current.baseFile.exists()) return null
    decode(current)?.let { return it }
    // Out of the way: nothing written from now on replaces it.
    current.baseFile.renameTo(damaged)
    return decode(good)?.also { write(StateCodec.encode(it)) }
  }

  /** False when it couldn't be written: what was there stays. */
  fun write(text: String): Boolean = current.save(text)

  fun keepGood(state: AppState) {
    if (state != decode(good)) good.save(StateCodec.encode(state))
  }

  fun delete() = current.delete()

  fun damagedSeen() {
    damaged.delete()
  }

  private fun decode(file: AtomicFile): AppState? = try {
    if (file.baseFile.exists()) StateCodec.decode(String(file.readFully())) else null
  } catch (e: Exception) {
    DiagnosticLog.error("${file.baseFile.name} can't be read", e)
    null
  }
}

/** Writes all of [text] or nothing. An error, like a full disk, is logged and never thrown: it would end the process, blocks included. */
internal fun AtomicFile.save(text: String): Boolean {
  var out: FileOutputStream? = null
  return try {
    out = startWrite()
    out.write(text.toByteArray())
    finishWrite(out)
    true
  } catch (e: Exception) {
    out?.let(::failWrite)
    Log.e("HaltNow", "Failed to save ${baseFile.name}", e)
    DiagnosticLog.error("save ${baseFile.name}", e)
    false
  }
}
