package io.github.teoang.haltnow.guard

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/**
 * Direct Boot fallback pre-warmer: wakes the process on [Intent.ACTION_LOCKED_BOOT_COMPLETED] so
 * [io.github.teoang.haltnow.HaltNowApp.onCreate] can start loading state and anti-tampering
 * resources early on phones where [NotificationGuard] is not enabled or [GuardService] binds late.
 */
class BootReceiver : BroadcastReceiver() {
  override fun onReceive(context: Context, intent: Intent) {
    if (intent.action != Intent.ACTION_LOCKED_BOOT_COMPLETED) return
  }
}
