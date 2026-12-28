package io.github.teoang.haltnow.update

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import io.github.teoang.haltnow.HaltNowApp
import io.github.teoang.haltnow.diagnostics.DiagnosticLog
import io.github.teoang.haltnow.ui.startActivitySafely

/** Result of our own update session. Asks the user to confirm when Android requires it. */
class InstallResultReceiver : BroadcastReceiver() {
  override fun onReceive(context: Context, intent: Intent) {
    DiagnosticLog.log("update") { "installer says ${intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)}" }
    when (val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)) {
      PackageInstaller.STATUS_PENDING_USER_ACTION -> {
        val confirm = intent.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java) ?: return
        if (!context.startActivitySafely(confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))) {
          SelfUpdate.end(context)
          HaltNowApp.instance.updater.onInstallFailed("Unable to open installer")
        }
      }
      PackageInstaller.STATUS_SUCCESS -> SelfUpdate.end(context)
      else -> {
        SelfUpdate.end(context)
        val msg = intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE) ?: "status $status"
        HaltNowApp.instance.updater.onInstallFailed(msg)
      }
    }
  }
}
