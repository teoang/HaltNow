package io.github.teoang.haltnow.data

import android.app.backup.BackupAgent
import android.app.backup.BackupDataInput
import android.app.backup.BackupDataOutput
import android.content.Context
import android.os.ParcelFileDescriptor
import android.util.Log
import io.github.teoang.haltnow.core.Backup
import io.github.teoang.haltnow.core.StateCodec

/**
 * Android Auto Backup / device-to-device transfer agent.
 *
 * Rules live in device-protected `state.json` (included by `data_extraction_rules.xml`). When
 * Android restores that file onto a new phone, [onRestoreFinished] resets Time Delay to 0, turns
 * Strict mode off, and clears transient old-device state (pending changes, active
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
      val files = StateFiles(context)
      val restored = files.read()
      if (restored == null || !files.write(StateCodec.encode(Backup.sanitizeRestored(restored)))) {
        // Never the old phone's rules as they are: they could be on, with Strict mode.
        Log.e(TAG, "Nothing to restore, or it can't be saved")
        files.delete()
      }
    }
  }
}
