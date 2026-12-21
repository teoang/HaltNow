package io.github.teoang.haltnow.data

import android.app.backup.BackupAgent
import android.app.backup.BackupDataInput
import android.app.backup.BackupDataOutput
import android.content.Context
import android.os.ParcelFileDescriptor
import android.util.AtomicFile
import android.util.Log
import io.github.teoang.haltnow.core.Backup
import io.github.teoang.haltnow.core.StateCodec
import java.io.File

/**
 * Android Auto Backup / device-to-device transfer agent.
 *
 * Rules live in device-protected `state.json` (included by `data_extraction_rules.xml`). When
 * Android restores that file onto a new phone, [onRestoreFinished] resets Time Delay to 0, turns
 * Prevent bypasses mode off, and clears transient old-device state (pending changes, active
 * Dumbphone / Emergency sessions, approved update) so the user can finish configuring the new
 * device right away.
 *
 * Android runs BackupAgent in restricted mode with a base [android.app.Application], so this class
 * never touches `HaltNowApp`.
 */
class HaltNowBackupAgent : BackupAgent() {

  override fun onBackup(
    oldState: ParcelFileDescriptor?,
    data: BackupDataOutput?,
    newState: ParcelFileDescriptor?,
  ) = Unit

  override fun onRestore(
    data: BackupDataInput?,
    appVersionCode: Int,
    newState: ParcelFileDescriptor?,
  ) = Unit

  override fun onRestoreFinished() {
    super.onRestoreFinished()
    sanitizeRestoredState(this)
  }

  companion object {
    private const val TAG = "HaltNowBackup"

    internal fun sanitizeRestoredState(context: Context) {
      val file = AtomicFile(File(context.createDeviceProtectedStorageContext().filesDir, "state.json"))
      if (!file.baseFile.exists()) return
      try {
        val restored = StateCodec.decode(String(file.readFully()))
        val sanitized = Backup.sanitizeRestored(restored)
        val out = file.startWrite()
        try {
          out.write(StateCodec.encode(sanitized).toByteArray())
          file.finishWrite(out)
        } catch (e: Exception) {
          file.failWrite(out)
          throw e
        }
      } catch (e: Exception) {
        Log.e(TAG, "Failed to sanitize restored state; removing corrupt file", e)
        file.delete()
      }
    }
  }
}
