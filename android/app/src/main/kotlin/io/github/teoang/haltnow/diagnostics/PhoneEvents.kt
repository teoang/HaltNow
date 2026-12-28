package io.github.teoang.haltnow.diagnostics

import android.app.AlarmManager
import android.app.NotificationManager
import android.content.BroadcastReceiver
import android.content.ComponentCallbacks
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.res.Configuration
import android.hardware.display.DisplayManager
import android.location.LocationManager
import android.media.AudioManager
import android.os.Handler
import android.os.HandlerThread
import android.os.PowerManager
import android.os.Process
import android.telecom.TelecomManager
import io.github.teoang.haltnow.HaltNowApp
import io.github.teoang.haltnow.guard.ZenRules

/**
 * While something is being written, what changes on the phone: it turns or folds, location goes off,
 * another app becomes the default one, a permission goes away. The top of a log only has how it was
 * at the start, and a log can go on for days.
 *
 * Only for the log: what HaltNow itself has to know, it hears by itself. On its own thread, where an
 * error may not get out, as it would end the process.
 */
internal class PhoneEvents(private val app: HaltNowApp) {

  private val thread = HandlerThread("PhoneEvents", Process.THREAD_PRIORITY_BACKGROUND).apply { start() }
  private val handler = Handler(thread.looper)
  private val displays = app.getSystemService(DisplayManager::class.java)

  /** Only on [thread]. */
  private var last = emptyMap<String, String>()

  private val look = Runnable {
    runCatching {
      val now = PhoneInfo.state(app)
      for ((key, text) in now) {
        val before = last[key] ?: continue
        if (text == before) continue
        val changed = text.split(", ") - before.split(", ").toSet()
        DiagnosticLog.log("phone") { "now $key: " + changed.ifEmpty { listOf(text) }.joinToString(", ") }
      }
      last = now
    }
  }

  private val receiver = object : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
      runCatching {
        if (isInitialStickyBroadcast) return
        // The guard writes these itself.
        if (intent.action !in SCREEN) DiagnosticLog.log("phone") { intent.action?.substringAfterLast('.') + more(intent) }
      }
      soon()
    }
  }

  private val turned = object : DisplayManager.DisplayListener {
    override fun onDisplayAdded(id: Int) = soon()
    override fun onDisplayRemoved(id: Int) = soon()
    override fun onDisplayChanged(id: Int) = soon()
  }

  private val configured = object : ComponentCallbacks {
    override fun onConfigurationChanged(newConfig: Configuration) = soon()

    @Deprecated("Never called on this Android")
    override fun onLowMemory() = Unit
  }

  fun start() {
    handler.post { runCatching { last = PhoneInfo.state(app) } }
    runCatching {
      val filter = IntentFilter().apply { (SCREEN + ACTIONS).forEach(::addAction) }
      app.registerReceiver(receiver, filter, null, handler, Context.RECEIVER_NOT_EXPORTED)
      displays.registerDisplayListener(turned, handler)
      app.registerComponentCallbacks(configured)
    }
  }

  fun stop() {
    runCatching { app.unregisterReceiver(receiver) }
    runCatching { displays.unregisterDisplayListener(turned) }
    app.unregisterComponentCallbacks(configured)
    handler.removeCallbacksAndMessages(null)
    thread.quitSafely()
  }

  /** What doesn't say when it changes, like the default apps. Any thread. */
  fun soon() {
    handler.removeCallbacks(look)
    handler.postDelayed(look, LOOK_MS)
  }

  private fun more(intent: Intent): String = when (intent.action) {
    AudioManager.RINGER_MODE_CHANGED_ACTION -> " ${PhoneInfo.ringer(intent.getIntExtra(AudioManager.EXTRA_RINGER_MODE, -1))}"
    NotificationManager.ACTION_AUTOMATIC_ZEN_RULE_STATUS_CHANGED -> {
      val status = when (val s = intent.getIntExtra(NotificationManager.EXTRA_AUTOMATIC_ZEN_RULE_STATUS, -1)) {
        NotificationManager.AUTOMATIC_RULE_STATUS_ENABLED -> "enabled"
        NotificationManager.AUTOMATIC_RULE_STATUS_DISABLED -> "disabled"
        NotificationManager.AUTOMATIC_RULE_STATUS_REMOVED -> "removed"
        NotificationManager.AUTOMATIC_RULE_STATUS_ACTIVATED -> "turned on"
        NotificationManager.AUTOMATIC_RULE_STATUS_DEACTIVATED -> "turned off"
        else -> "status $s"
      }
      val name = ZenRules.nameInLog(app, app.repository.state.value, intent.getStringExtra(NotificationManager.EXTRA_AUTOMATIC_ZEN_RULE_ID))
      " $name $status"
    }
    else -> ""
  }

  private companion object {
    /** After the last of many changes that come together, and after the guard did its own. */
    const val LOOK_MS = 1_000L
    val SCREEN = setOf(Intent.ACTION_SCREEN_ON, Intent.ACTION_SCREEN_OFF, Intent.ACTION_USER_PRESENT)
    val ACTIONS = setOf(
      Intent.ACTION_USER_UNLOCKED,
      Intent.ACTION_SHUTDOWN,
      Intent.ACTION_POWER_CONNECTED,
      Intent.ACTION_POWER_DISCONNECTED,
      Intent.ACTION_BATTERY_LOW,
      Intent.ACTION_BATTERY_OKAY,
      Intent.ACTION_AIRPLANE_MODE_CHANGED,
      Intent.ACTION_LOCALE_CHANGED,
      Intent.ACTION_MANAGED_PROFILE_AVAILABLE,
      Intent.ACTION_MANAGED_PROFILE_UNAVAILABLE,
      PowerManager.ACTION_POWER_SAVE_MODE_CHANGED,
      PowerManager.ACTION_DEVICE_IDLE_MODE_CHANGED,
      LocationManager.MODE_CHANGED_ACTION,
      LocationManager.PROVIDERS_CHANGED_ACTION,
      AudioManager.RINGER_MODE_CHANGED_ACTION,
      AlarmManager.ACTION_SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED,
      TelecomManager.ACTION_DEFAULT_DIALER_CHANGED,
      NotificationManager.ACTION_INTERRUPTION_FILTER_CHANGED,
      NotificationManager.ACTION_NOTIFICATION_POLICY_CHANGED,
      NotificationManager.ACTION_NOTIFICATION_POLICY_ACCESS_GRANTED_CHANGED,
      NotificationManager.ACTION_AUTOMATIC_ZEN_RULE_STATUS_CHANGED,
      NotificationManager.ACTION_APP_BLOCK_STATE_CHANGED,
      NotificationManager.ACTION_NOTIFICATION_CHANNEL_BLOCK_STATE_CHANGED,
    )
  }
}
