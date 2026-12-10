package io.github.teoang.haltnow.guard

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import io.github.teoang.haltnow.HaltNowApp
import io.github.teoang.haltnow.core.Granted
import io.github.teoang.haltnow.core.LocationAccess

/** Reads what the phone has granted HaltNow right now. */
object PermissionCheck {

  fun granted(context: Context): Granted {
    val app = context.applicationContext as HaltNowApp
    fun has(p: String) = context.checkSelfPermission(p) == PackageManager.PERMISSION_GRANTED
    return Granted(
      // Turned on and actually running: "malfunctioning" counts as missing too.
      accessibility = GuardService.isEnabled(context) && GuardService.running != null,
      deviceAdmin = AdminReceiver.isActive(context),
      notificationAccess = NotificationGuard.isGranted(context),
      location = location(context),
      // Only update notifications use them: with those off, nothing is missing.
      notifications = has(Manifest.permission.POST_NOTIFICATIONS) || !app.updater.notify.value,
    )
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
