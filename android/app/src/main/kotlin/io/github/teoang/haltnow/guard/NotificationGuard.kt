package io.github.teoang.haltnow.guard

import android.app.NotificationManager
import android.content.ComponentName
import android.content.Context
import android.database.ContentObserver
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import io.github.teoang.haltnow.HaltNowApp
import io.github.teoang.haltnow.core.BlockEngine
import io.github.teoang.haltnow.core.Conditions
import io.github.teoang.haltnow.core.Profile
import io.github.teoang.haltnow.core.ProfileOption
import io.github.teoang.haltnow.core.get
import io.github.teoang.haltnow.data.Blocking
import io.github.teoang.haltnow.diagnostics.DiagnosticLog
import io.github.teoang.haltnow.guard.Guard.Companion.safe
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * Profile options that need notification access, applied while a profile
 * with the option is blocking:
 * - hide notifications of the apps it blocks (snoozed, so they come back afterwards);
 * - Do Not Disturb, through one Android rule per profile ([ZenRules]);
 * - pause media playing in the background in the apps it blocks ([PlaybackGuard]).
 *
 * Everything follows [Blocking.now]. New notifications and playback, and changes made by hand to
 * the Do Not Disturb rules, are checked as they come.
 */
class NotificationGuard : NotificationListenerService() {

  private val app get() = application as HaltNowApp

  private var playback: PlaybackGuard? = null
  private var following: Job? = null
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
      playback = PlaybackGuard(this, component(this)) { pkg -> blockedBy(pkg, conditions(), ProfileOption.PAUSE_PLAYBACK) != null }
        .also { it.start() }
    }
    safe { contentResolver.registerContentObserver(Settings.Global.getUriFor(ZEN_CONFIG), false, zenObserver) }
    // Also applies what is blocked right away.
    following = app.scope.launch(Dispatchers.Main) { app.blocking.now.collect { safe { apply() } } }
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
    safe { playback?.stop() }
    playback = null
  }

  override fun onNotificationPosted(sbn: StatusBarNotification) = safe {
    hideIfBlocked(sbn, conditions())
  }

  private fun conditions() = app.blocking.conditions()

  /** Profiles blocking right now that have [option] on. */
  private inline fun activeWith(c: Conditions, option: (Profile) -> Boolean): List<Profile> {
    val s = app.repository.state.value
    return s.profiles.filter { option(it) && BlockEngine.isActive(it, s, c) }
  }

  /** Whether Dumbphone mode is currently blocking and has [option] on. */
  private fun dumbphoneActiveWith(c: Conditions, option: ProfileOption): Boolean {
    val s = app.repository.state.value
    return !s.inEmergency(c.now) && s.activeQuickBlock(c.now) != null && s.settings.dumbphone.get(option)
  }

  /** The end of the block of [pkg] by a profile or Dumbphone mode with [option] on, or null. */
  private fun blockedBy(pkg: String, c: Conditions, option: ProfileOption): Long? {
    if (pkg == packageName) return null
    val s = app.repository.state.value
    val profiles = activeWith(c) { it.options.get(option) }
    val dumbphone = dumbphoneActiveWith(c, option)
    if (profiles.isEmpty() && !dumbphone) return null
    // Decide against only what has the option on: the option belongs to what blocks.
    val only = s.copy(profiles = profiles, quickBlock = if (dumbphone) s.quickBlock else null)
    val r = BlockEngine.decideApp(only, pkg, c, app.installedApps.alwaysAllowed()) ?: return null
    return r.until ?: (c.now + 60 * 60_000L)
  }

  private fun hideIfBlocked(sbn: StatusBarNotification, c: Conditions) {
    if (!sbn.isClearable && sbn.isOngoing) { // calls, navigation, media: leave them
      DiagnosticLog.detail("notif") { "stays, from ${sbn.packageName}: it is ongoing".takeIf { _ -> blockedBy(sbn.packageName, c, ProfileOption.HIDE_NOTIFICATIONS) != null } }
      return
    }
    val until = blockedBy(sbn.packageName, c, ProfileOption.HIDE_NOTIFICATIONS) ?: return
    DiagnosticLog.log("notif") { "hidden, from ${sbn.packageName}" }
    snoozeNotification(sbn.key, (until - c.now).coerceIn(60_000L, 24 * 60 * 60_000L))
  }

  private fun apply() {
    syncZenRules()
    // Hide notifications that were already there when the block started.
    val c = conditions()
    if (activeWith(c) { it.options.hideNotifications }.isNotEmpty() || dumbphoneActiveWith(c, ProfileOption.HIDE_NOTIFICATIONS)) {
      runCatching { activeNotifications }.getOrNull()?.forEach { hideIfBlocked(it, c) }
    }
    playback?.pauseBlocked()
  }

  /** Do Not Disturb: one rule per profile (#52). Notification access grants managing them. */
  private fun syncZenRules() {
    if (!ZenRules.available(this)) DiagnosticLog.log("modes") { "not allowed to change Modes" }
    else ZenRules.sync(this, app.repository.state.value, conditions())
  }

  companion object {
    /** Android changes it with every change to a Do Not Disturb rule, by the user too. */
    private const val ZEN_CONFIG = "zen_mode_config_etag"

    fun component(context: Context) = ComponentName(context, NotificationGuard::class.java)

    fun isGranted(context: Context): Boolean =
      context.getSystemService(NotificationManager::class.java).isNotificationListenerAccessGranted(component(context))
  }
}
