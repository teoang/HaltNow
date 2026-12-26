package io.github.teoang.haltnow.guard

import android.Manifest
import android.app.NotificationManager
import android.os.PowerManager
import android.content.Context
import android.content.pm.PackageManager
import io.github.teoang.haltnow.HaltNowApp
import io.github.teoang.haltnow.core.Granted
import io.github.teoang.haltnow.core.LocationAccess

/** Reads what the phone has granted HaltNow right now. */
object PermissionCheck {

  fun granted(context: Context): Granted {
    return Granted(
      // Turned on and running, or enabled and briefly rebinding after a restart (#63).
      accessibility = GuardService.isHealthy(context),
      deviceAdmin = AdminReceiver.isActive(context),
      notificationAccess = NotificationGuard.isGranted(context),
      location = location(context),
      notifications = notifications(context),
      battery = battery(context),
      usageAccess = usageAccess(context),
      locationSettings = (context.applicationContext as? HaltNowApp)?.places?.settingsOk ?: true,
    )
  }

  /** Usage access, for daily limits (#59). */
  fun usageAccess(context: Context): Boolean {
    val ops = context.getSystemService(android.app.AppOpsManager::class.java)
    val mode = ops.checkOpNoThrow(
      android.app.AppOpsManager.OPSTR_GET_USAGE_STATS,
      android.os.Process.myUid(),
      context.packageName,
      context.attributionTag,
    )
    return mode == android.app.AppOpsManager.MODE_ALLOWED
  }

  /** Excluded from battery optimization. */
  fun battery(context: Context): Boolean =
    context.getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(context.packageName)

  /**
   * HaltNow's notifications are on, Dumbphone mode's channel included (the Live Update), and the
   * Updates channel too unless update notifications are off in HaltNow (#44).
   */
  fun notifications(context: Context): Boolean {
    val app = context.applicationContext as HaltNowApp
    val nm = context.getSystemService(NotificationManager::class.java)
    fun channelOn(id: String) = nm.getNotificationChannel(id)?.importance != NotificationManager.IMPORTANCE_NONE
    return context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED &&
      nm.areNotificationsEnabled() &&
      channelOn(HaltNowApp.CHANNEL_DUMBPHONE) &&
      (channelOn(HaltNowApp.CHANNEL_UPDATES) || !app.updater.notify.value)
  }

  /** Whether HaltNow can actually post an update notification (permission, app switch, and Updates channel). */
  fun updateNotifications(context: Context): Boolean {
    val nm = context.getSystemService(NotificationManager::class.java)
    val channelOn = !isChannelMuted(nm, HaltNowApp.CHANNEL_UPDATES)
    return context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED &&
      nm.areNotificationsEnabled() &&
      channelOn
  }

  /**
   * Returns a required notification channel that is currently muted while app-level notifications
   * are still on (Android 15+ hides unused categories under "Show unused categories"), or null.
   */
  fun mutedNotificationChannel(context: Context, preferredChannelId: String? = null): String? {
    val nm = context.getSystemService(NotificationManager::class.java)
    if (!nm.areNotificationsEnabled()) return null
    if (preferredChannelId != null && isChannelMuted(nm, preferredChannelId)) return preferredChannelId
    if (isChannelMuted(nm, HaltNowApp.CHANNEL_DUMBPHONE)) return HaltNowApp.CHANNEL_DUMBPHONE
    val app = context.applicationContext as? HaltNowApp
    if (app?.updater?.notify?.value != false && isChannelMuted(nm, HaltNowApp.CHANNEL_UPDATES)) {
      return HaltNowApp.CHANNEL_UPDATES
    }
    return null
  }

  private fun isChannelMuted(nm: NotificationManager, id: String): Boolean =
    nm.getNotificationChannel(id)?.importance == NotificationManager.IMPORTANCE_NONE

  /** Safe before the first unlock: the anti-tampering exceptions need only this. */
  fun location(context: Context): LocationAccess {
    val places = (context.applicationContext as HaltNowApp).places
    return when {
      places.hasPermission() -> LocationAccess.ALWAYS
      places.hasForegroundPermission() -> LocationAccess.WHILE_IN_USE
      else -> LocationAccess.DENIED
    }
  }
}
