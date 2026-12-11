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
      // Turned on and actually running: "malfunctioning" counts as missing too.
      accessibility = GuardService.isEnabled(context) && GuardService.running != null,
      deviceAdmin = AdminReceiver.isActive(context),
      notificationAccess = NotificationGuard.isGranted(context),
      location = location(context),
      notifications = notifications(context),
      battery = battery(context),
      usageAccess = usageAccess(context),
    )
  }

  /** Usage access, for daily limits (#59). */
  fun usageAccess(context: Context): Boolean {
    val ops = context.getSystemService(android.app.AppOpsManager::class.java)
    val mode = ops.unsafeCheckOpNoThrow(android.app.AppOpsManager.OPSTR_GET_USAGE_STATS, android.os.Process.myUid(), context.packageName)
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
