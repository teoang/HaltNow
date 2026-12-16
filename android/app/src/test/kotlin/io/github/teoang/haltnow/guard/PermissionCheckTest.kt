package io.github.teoang.haltnow.guard

import android.Manifest
import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import androidx.test.core.app.ApplicationProvider
import io.github.teoang.haltnow.HaltNowApp
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf

@RunWith(RobolectricTestRunner::class)
class PermissionCheckTest {

  private val app: Application get() = ApplicationProvider.getApplicationContext()

  @Test fun `updateNotifications is false when the Updates channel is muted despite granted permission`() {
    val nm = app.getSystemService(NotificationManager::class.java)
    shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
    shadowOf(nm).setNotificationsEnabled(true)
    nm.createNotificationChannel(
      NotificationChannel(HaltNowApp.CHANNEL_UPDATES, "Updates", NotificationManager.IMPORTANCE_DEFAULT),
    )
    assertTrue(PermissionCheck.updateNotifications(app))

    // Muting the Updates channel turns updateNotifications off even though POST_NOTIFICATIONS stays granted.
    nm.getNotificationChannel(HaltNowApp.CHANNEL_UPDATES).importance = NotificationManager.IMPORTANCE_NONE
    assertFalse(PermissionCheck.updateNotifications(app))
  }

  @Test fun `updateNotifications is false when POST_NOTIFICATIONS is denied`() {
    val nm = app.getSystemService(NotificationManager::class.java)
    shadowOf(app).denyPermissions(Manifest.permission.POST_NOTIFICATIONS)
    shadowOf(nm).setNotificationsEnabled(true)
    assertFalse(PermissionCheck.updateNotifications(app))
  }

  @Test fun `notificationSettingsIntents jumps straight to muted channel when app notifications are on`() {
    val nm = app.getSystemService(NotificationManager::class.java)
    shadowOf(nm).setNotificationsEnabled(true)
    nm.createNotificationChannel(
      NotificationChannel(HaltNowApp.CHANNEL_DUMBPHONE, "Dumbphone", NotificationManager.IMPORTANCE_LOW),
    )
    nm.createNotificationChannel(
      NotificationChannel(HaltNowApp.CHANNEL_UPDATES, "Updates", NotificationManager.IMPORTANCE_DEFAULT),
    )
    nm.getNotificationChannel(HaltNowApp.CHANNEL_UPDATES).importance = NotificationManager.IMPORTANCE_NONE

    val intents = io.github.teoang.haltnow.ui.home.notificationSettingsIntents(app, HaltNowApp.CHANNEL_UPDATES)
    org.junit.Assert.assertEquals(android.provider.Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS, intents[0].action)
    org.junit.Assert.assertEquals(
      HaltNowApp.CHANNEL_UPDATES,
      intents[0].getStringExtra(android.provider.Settings.EXTRA_CHANNEL_ID),
    )
    org.junit.Assert.assertEquals(android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS, intents[1].action)

    // When master switch is off, go straight to app notification settings instead of a disabled channel screen.
    shadowOf(nm).setNotificationsEnabled(false)
    val appOnly = io.github.teoang.haltnow.ui.home.notificationSettingsIntents(app, HaltNowApp.CHANNEL_UPDATES)
    org.junit.Assert.assertEquals(android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS, appOnly[0].action)
  }
}
