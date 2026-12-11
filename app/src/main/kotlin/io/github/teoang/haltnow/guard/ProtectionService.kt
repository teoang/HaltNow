package io.github.teoang.haltnow.guard

import android.app.Notification
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.IBinder
import android.util.Log
import io.github.teoang.haltnow.HaltNowApp
import io.github.teoang.haltnow.MainActivity
import io.github.teoang.haltnow.R

/**
 * A foreground service that runs while the accessibility service does (#30). It does no work of
 * its own: it marks HaltNow's process as in use, so phones that stop background apps more
 * aggressively than Android itself leave it, and its alarms and place checks, alone.
 */
class ProtectionService : Service() {

  override fun onBind(intent: Intent?): IBinder? = null

  override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
    runCatching {
      startForeground(ID, notification(this), ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
    }.onFailure { Log.w("HaltNow", "Protection service not started", it) }
    return START_STICKY
  }

  companion object {
    private const val ID = 300

    /** Called by the accessibility service, which may start a foreground service from the background. */
    fun start(context: Context) {
      runCatching { context.startForegroundService(Intent(context, ProtectionService::class.java)) }
        .onFailure { Log.w("HaltNow", "Protection service not started", it) }
    }

    fun stop(context: Context) {
      context.stopService(Intent(context, ProtectionService::class.java))
    }

    private fun notification(context: Context): Notification {
      val open = PendingIntent.getActivity(
        context, ID, Intent(context, MainActivity::class.java),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
      )
      return Notification.Builder(context, HaltNowApp.CHANNEL_PROTECTION)
        .setSmallIcon(R.drawable.ic_stat_haltnow)
        .setContentTitle(context.getString(R.string.protection_notification_title))
        .setContentText(context.getString(R.string.protection_notification_text))
        .setContentIntent(open)
        .setOngoing(true)
        .setShowWhen(false)
        .build()
    }
  }
}
