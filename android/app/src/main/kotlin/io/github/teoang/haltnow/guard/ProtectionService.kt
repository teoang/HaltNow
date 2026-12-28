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
import io.github.teoang.haltnow.diagnostics.DiagnosticLog
import io.github.teoang.haltnow.ui.components.Format
import kotlin.math.roundToInt

/**
 * A foreground service that runs while the accessibility service does (#30). It does no work of
 * its own: it marks HaltNow's process as in use, so phones that stop background apps more
 * aggressively than Android itself leave it, and its alarms and place checks, alone. While places
 * are tracked it's also a location service, so Android doesn't limit their checks.
 */
class ProtectionService : Service() {

  override fun onBind(intent: Intent?): IBinder? = null

  override fun onCreate() {
    super.onCreate()
    instance = this
  }

  override fun onDestroy() {
    if (instance === this) instance = null
    foreground = false
    super.onDestroy()
  }

  override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
    goForeground()
    // Stopped while this start was on its way: it had to go foreground first, now it can go.
    if (stopWanted) stopNow()
    return START_STICKY
  }

  /** Location is an extra: if Android refuses it, the service still has to go foreground. */
  private fun goForeground() {
    val base = ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
    if (tracksPlaces && enter(base or ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION)) return
    enter(base)
  }

  private fun enter(type: Int): Boolean = runCatching {
    startForeground(ID, notification(this, shown), type)
    foreground = true
  }.onFailure {
    Log.w("HaltNow", "Protection service not started", it)
    DiagnosticLog.error("protection service, type $type", it)
  }.isSuccess

  private fun stopNow() {
    stopForeground(STOP_FOREGROUND_REMOVE)
    stopSelf()
  }

  companion object {
    private const val ID = 300

    /** Today's numbers in the notification, null without usage access. */
    @Volatile private var shown: Today? = null

    // Main thread only: the accessibility service and this service both run there.
    private var instance: ProtectionService? = null
    private var foreground = false
    private var stopWanted = false
    private var tracksPlaces = false

    /** Whether places are being tracked: the service is a location one only meanwhile. */
    fun trackPlaces(on: Boolean) {
      if (on == tracksPlaces) return
      tracksPlaces = on
      if (foreground && !stopWanted) instance?.goForeground()
    }

    /**
     * Shows today's screen time and unlocks in the ongoing notification: nothing is posted until
     * the displayed minute or the unlocks change. The averages are as of then.
     */
    fun showToday(context: Context, today: Today?) {
      if (roundedMinutes(today?.screenMs) == roundedMinutes(shown?.screenMs) && today?.unlocks == shown?.unlocks) return
      shown = today
      if (!GuardService.isEnabled(context)) return
      runCatching { context.getSystemService(NotificationManager::class.java).notify(ID, notification(context, today)) }
        .onFailure { Log.w("HaltNow", "Protection notification not updated", it) }
    }

    private fun roundedMinutes(ms: Long?): Long? = ms?.let { (it.coerceAtLeast(0) + 30_000) / 60_000 }

    /** Called by the accessibility service, which may start a foreground service from the background. */
    fun start(context: Context) {
      stopWanted = false
      runCatching { context.startForegroundService(Intent(context, ProtectionService::class.java)) }
        .onFailure {
          Log.w("HaltNow", "Protection service not started", it)
          DiagnosticLog.error("start of the protection service", it)
        }
    }

    /**
     * Stopping a service started with startForegroundService before it called startForeground
     * crashes the whole app, accessibility service included. That happens when Accessibility
     * is turned off right after it was turned on: the stop then waits for the start.
     */
    fun stop() {
      stopWanted = true
      val s = instance
      if (s != null && foreground) s.stopNow()
    }

    private fun notification(context: Context, today: Today?): Notification {
      val open = PendingIntent.getActivity(
        context, ID, Intent(context, MainActivity::class.java),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
      )
      val text = today?.let { todayText(context, it) } ?: context.getString(R.string.protection_notification_text)
      return Notification.Builder(context, HaltNowApp.CHANNEL_PROTECTION)
        .setSmallIcon(R.drawable.ic_stat_haltnow)
        .setContentTitle(context.getString(R.string.protection_notification_title))
        .setContentText(text)
        // Closed, Android cuts it to one line; opened, it shows in full.
        .setStyle(Notification.BigTextStyle().bigText(text))
        .setContentIntent(open)
        .setOngoing(true)
        .setShowWhen(false)
        .build()
    }

    /** "Screen on 3 h 22 m (19%), unlocked 24 times (1/h)". Both averages are over the day so far. */
    private fun todayText(context: Context, today: Today): String {
      val time = Format.hoursMinutes(context, today.screenMs)
      val percent = (today.screenMs * 100.0 / today.elapsedMs.coerceAtLeast(1)).roundToInt().coerceIn(0, 100)
      val unlocks = context.resources.getQuantityString(R.plurals.today_unlocks, today.unlocks, today.unlocks)
      val perHour = (today.unlocks * HOUR_MS.toDouble() / today.elapsedMs.coerceAtLeast(1)).roundToInt()
      // Not in the first hour of the day, when a few unlocks would read as dozens an hour, nor as "0/h".
      val rate = if (perHour == 0 || today.elapsedMs < HOUR_MS) "" else " " + context.getString(R.string.today_rate, perHour)
      return context.getString(R.string.today_text, time, percent, unlocks + rate)
    }

    private const val HOUR_MS = 3_600_000L
  }

  /** Today so far: screen time, unlocks, and how long ago the day started. */
  data class Today(val screenMs: Long, val unlocks: Int, val elapsedMs: Long)
}
