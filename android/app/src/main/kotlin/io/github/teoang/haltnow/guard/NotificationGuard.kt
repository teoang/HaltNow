package io.github.teoang.haltnow.guard

import android.app.NotificationManager
import android.content.ComponentName
import android.content.Context
import android.database.ContentObserver
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import io.github.teoang.haltnow.HaltNowApp
import io.github.teoang.haltnow.core.Conditions
import io.github.teoang.haltnow.core.OptionBlocks
import io.github.teoang.haltnow.core.Playback
import io.github.teoang.haltnow.core.ProfileOption
import io.github.teoang.haltnow.data.Blocking
import io.github.teoang.haltnow.diagnostics.DiagnosticLog
import io.github.teoang.haltnow.guard.Guard.Companion.safe
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

/**
 * Profile options that need notification access, applied while a profile
 * with the option is blocking:
 * - hide notifications of the apps it blocks (snoozed, so they come back afterwards);
 * - Do Not Disturb, through one Android rule per profile ([ZenRules]);
 * - pause media playing in the background in the apps it blocks, or whose limits count it ([PlaybackGuard]);
 * - black and white in the apps with `Grayscale`, and for the profiles that stop it during calls,
 *   through a rule of its own.
 *
 * Everything follows [Blocking.now]. New notifications and playback, and changes made by hand to
 * the Do Not Disturb rules, are checked as they come.
 */
class NotificationGuard : NotificationListenerService() {

  private val app get() = application as HaltNowApp

  private var playback: PlaybackGuard? = null
  private var following: Job? = null
  private val audio by lazy { getSystemService(AudioManager::class.java) }

  /** A phone call, or a call or video call of an app: each sets how the phone's audio works while it lasts. */
  private val inCall = MutableStateFlow(false)
  private val onAudioMode = AudioManager.OnModeChangedListener { safe { setInCall(it) } }
  private val zenObserver = object : ContentObserver(Handler(Looper.getMainLooper())) {
    override fun onChange(selfChange: Boolean) = safe {
      if (ZenRules.available(this@NotificationGuard) && ZenRules.changedByOthers(this@NotificationGuard)) {
        DiagnosticLog.log("modes") { "changed by the user or by Android: ${ZenRules.states(this@NotificationGuard, app.repository.state.value)}" }
        syncZenRules()
      }
    }
  }

  override fun onListenerConnected() {
    DiagnosticLog.log("modes") { "notification access connected" }
    disconnect()
    safe {
      playback = PlaybackGuard(this, component(this), onPlaying = { app.playing.value = it }) { pkg ->
        val c = conditions()
        blockedBy(pkg, c, ProfileOption.PAUSE_PLAYBACK) != null || Playback.mustPause(app.repository.state.value, pkg, c)
      }.also { it.start() }
    }
    safe {
      audio.addOnModeChangedListener(mainExecutor, onAudioMode)
      setInCall(audio.mode)
    }
    safe { contentResolver.registerContentObserver(Settings.Global.getUriFor(ZEN_CONFIG), false, zenObserver) }
    // Also applies what is blocked right away.
    following = app.scope.launch(Dispatchers.Main) {
      launch { app.blocking.now.collect { safe { apply() } } }
      launch { app.gray.collect { safe { syncZenRules() } } }
      launch { inCall.collect { safe { syncZenRules() } } }
      // The limits of what plays run out as it's counted.
      launch { app.repository.usage.collect { safe { playback?.pauseBlocked() } } }
    }
  }

  override fun onListenerDisconnected() {
    DiagnosticLog.log("modes") { "notification access disconnected" }
    disconnect()
  }

  override fun onDestroy() {
    disconnect()
    super.onDestroy()
  }

  private fun disconnect() {
    following?.cancel()
    following = null
    contentResolver.unregisterContentObserver(zenObserver)
    safe { audio.removeOnModeChangedListener(onAudioMode) }
    safe { playback?.stop() }
    playback = null
  }

  private fun setInCall(mode: Int) {
    val now = mode == AudioManager.MODE_IN_CALL || mode == AudioManager.MODE_IN_COMMUNICATION
    if (now != inCall.value) DiagnosticLog.log("modes") { if (now) "a call started" else "the call ended" }
    inCall.value = now
  }

  override fun onNotificationPosted(sbn: StatusBarNotification) = safe {
    hideIfBlocked(sbn, conditions())
  }

  private fun conditions() = app.blocking.conditions()

  /** The end of the block of [pkg] by a profile or Dumbphone mode with [option] on, or null. */
  private fun blockedBy(pkg: String, c: Conditions, option: ProfileOption): Long? =
    if (pkg == packageName) null else OptionBlocks.until(app.repository.state.value, pkg, c, option, app.installedApps::alwaysAllowed)

  private fun hideIfBlocked(sbn: StatusBarNotification, c: Conditions) {
    if (!sbn.isClearable && sbn.isOngoing) { // calls, navigation, media: leave them
      DiagnosticLog.detail("notif") { "stays, from ${sbn.packageName}: it is ongoing".takeIf { _ -> blockedBy(sbn.packageName, c, ProfileOption.HIDE_NOTIFICATIONS) != null } }
      return
    }
    val until = blockedBy(sbn.packageName, c, ProfileOption.HIDE_NOTIFICATIONS) ?: return
    DiagnosticLog.log("notif") { "hidden, from ${sbn.packageName}" }
    snoozeNotification(sbn.key, OptionBlocks.hideForMs(until, c.now))
  }

  private fun apply() {
    syncZenRules()
    // Hide notifications that were already there when the block started.
    val c = conditions()
    if (OptionBlocks.isOn(app.repository.state.value, c, ProfileOption.HIDE_NOTIFICATIONS)) {
      runCatching { activeNotifications }.getOrNull()?.forEach { hideIfBlocked(it, c) }
    }
    playback?.pauseBlocked()
  }

  /** Do Not Disturb: one rule per profile (#52). Notification access grants managing them. */
  private fun syncZenRules() {
    if (!ZenRules.available(this)) DiagnosticLog.log("modes") { "not allowed to change Modes" }
    else ZenRules.sync(this, app.repository.state.value, conditions(), app.gray.value, inCall.value)
  }

  companion object {
    /** Android changes it with every change to a Do Not Disturb rule, by the user too. */
    private const val ZEN_CONFIG = "zen_mode_config_etag"

    fun component(context: Context) = ComponentName(context, NotificationGuard::class.java)

    fun isGranted(context: Context): Boolean =
      context.getSystemService(NotificationManager::class.java).isNotificationListenerAccessGranted(component(context))
  }
}
