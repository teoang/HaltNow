package io.github.teoang.haltnow.guard

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import io.github.teoang.haltnow.core.CriticalPoint
import io.github.teoang.haltnow.ui.startActivitySafely

/** Single place that opens each system permission/settings page HaltNow needs. */
object PermissionIntents {

  /**
   * Opens Accessibility settings with HaltNow highlighted. The direct details page needs a
   * system permission, so the list is opened instead.
   */
  fun openAccessibility(context: Context) {
    val key = GuardService.component(context).flattenToString()
    val intent = Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)
      .putExtra(":settings:fragment_args_key", key)
      .putExtra(":settings:show_fragment_args", Bundle().apply { putString(":settings:fragment_args_key", key) })
    context.startActivitySafely(
      intent,
      Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS),
      Intent(Settings.ACTION_SETTINGS),
    )
  }

  /** Android's own battery optimization dialog, falling back to the list if unsupported. */
  fun openBatteryOptimization(context: Context) {
    context.startActivitySafely(
      Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:${context.packageName}")),
      Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS),
      Intent(Settings.ACTION_SETTINGS),
    )
  }

  /** Opens HaltNow's notification access page. Anti-tampering lets it through while access is missing. */
  fun openNotificationAccess(context: Context) {
    AntiTamper.allow(CriticalPoint.CP07_SPECIAL_ACCESS, 3 * 60_000L)
    val detail = Intent(Settings.ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS)
      .putExtra(Settings.EXTRA_NOTIFICATION_LISTENER_COMPONENT_NAME, NotificationGuard.component(context).flattenToString())
    context.startActivitySafely(
      detail,
      Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS),
      Intent(Settings.ACTION_SETTINGS),
    )
  }

  /** Intents for HaltNow's Usage access page, falling back to the general list if unsupported (#59). */
  internal fun usageAccessIntents(context: Context): List<Intent> = listOf(
    Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS, Uri.parse("package:${context.packageName}")),
    Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS),
  )

  /** Opens HaltNow's Usage access page, with fallback to the general Usage access list (#59). */
  fun openUsageAccess(context: Context) {
    val intents = usageAccessIntents(context) + Intent(Settings.ACTION_SETTINGS)
    context.startActivitySafely(*intents.toTypedArray())
  }

  internal fun locationSettingsIntent(): Intent = Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS)

  /** Opens Settings -> Location (safe even with Prevent bypasses mode on; reaches App location permissions). */
  fun openLocationSettings(context: Context) {
    context.startActivitySafely(locationSettingsIntent(), Intent(Settings.ACTION_SETTINGS))
  }

  /**
   * Intents for HaltNow's notification settings: jumps straight to a muted channel's page when
   * app-level notifications are on (Android 15+ hides unused categories), falling back to the app's
   * general notification settings.
   */
  internal fun notificationSettingsIntents(context: Context, preferredChannelId: String? = null): List<Intent> = buildList {
    val muted = PermissionCheck.mutedNotificationChannel(context, preferredChannelId)
    if (muted != null) {
      add(
        Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS)
          .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
          .putExtra(Settings.EXTRA_CHANNEL_ID, muted),
      )
    }
    add(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName))
    add(Intent(Settings.ACTION_SETTINGS))
  }

  /** Opens HaltNow's own notification settings page, free while notifications are missing (#44). */
  fun openNotificationSettings(context: Context, preferredChannelId: String? = null) {
    context.startActivitySafely(*notificationSettingsIntents(context, preferredChannelId).toTypedArray())
  }

  fun openAppInfo(context: Context) {
    context.startActivitySafely(
      Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null)),
      Intent(Settings.ACTION_SETTINGS),
    )
  }

  fun openLanguageSettings(context: Context) {
    context.startActivitySafely(Intent(Settings.ACTION_LOCALE_SETTINGS), Intent(Settings.ACTION_SETTINGS))
  }
}
