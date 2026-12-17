package io.github.teoang.haltnow.guard

import android.app.Notification
import android.app.NotificationManager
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
import io.github.teoang.haltnow.ui.components.Format

/**
 * A foreground service that runs while the accessibility service does (#30). It does no work of
 * its own: it marks HaltNow's process as in use, so phones that stop background apps more
 * aggressively than Android itself leave it, and its alarms and place checks, alone.
 */
class ProtectionService : Service() {

  override fun onBind(intent: Intent?): IBinder? = null

  override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
    runCatching {
      startForeground(ID, notification(this, shownMs), ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
    }.onFailure { Log.w("HaltNow", "Protection service not started", it) }
    return START_STICKY
  }

  companion object {
    private const val ID = 300

    /** Today's screen time in the notification, null without usage access. */
    @Volatile private var shownMs: Long? = null

    /**
     * Shows today's screen time in the ongoing notification, in whole minutes: nothing is posted
     * while the minutes stay the same.
     */
    fun showScreenTime(context: Context, ms: Long?) {
      if (ms?.div(60_000) == shownMs?.div(60_000)) return
      shownMs = ms
      if (!GuardService.isEnabled(context)) return
      runCatching { context.getSystemService(NotificationManager::class.java).notify(ID, notification(context, ms)) }
        .onFailure { Log.w("HaltNow", "Protection notification not updated", it) }
    }

    /** Called by the accessibility service, which may start a foreground service from the background. */
    fun start(context: Context) {
      runCatching { context.startForegroundService(Intent(context, ProtectionService::class.java)) }
        .onFailure { Log.w("HaltNow", "Protection service not started", it) }
    }

    fun stop(context: Context) {
      context.stopService(Intent(context, ProtectionService::class.java))
    }

    private fun notification(context: Context, screenMs: Long?): Notification {
      val open = PendingIntent.getActivity(
        context, ID, Intent(context, MainActivity::class.java),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
      )
      return Notification.Builder(context, HaltNowApp.CHANNEL_PROTECTION)
        .setSmallIcon(R.drawable.ic_stat_haltnow)
        .setContentTitle(context.getString(R.string.protection_notification_title))
        .setContentText(screenMs?.let { screenTimeText(context, it) } ?: context.getString(R.string.protection_notification_text))
        .setContentIntent(open)
        .setOngoing(true)
        .setShowWhen(false)
        .build()
    }

    /** Notification text: "2 h 14 min of screen time today", "Less than 1 min of screen time today". */
    private fun screenTimeText(context: Context, ms: Long): String =
      if (ms < 60_000) context.getString(R.string.screen_time_today_none)
      else context.getString(R.string.screen_time_today, Format.hoursMinutes(context, ms))
  }
}
