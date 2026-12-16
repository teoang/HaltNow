package io.github.teoang.haltnow.guard

import android.app.NotificationManager
import android.content.ComponentName
import android.content.Context
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import io.github.teoang.haltnow.HaltNowApp
import io.github.teoang.haltnow.core.BlockEngine
import io.github.teoang.haltnow.core.Conditions
import io.github.teoang.haltnow.core.Profile
import io.github.teoang.haltnow.guard.Guard.Companion.safe
import java.time.ZoneId

/**
 * Profile options that need notification access (SPEC §6, Profiles), applied while a profile
 * with the option is blocking:
 * - hide notifications of the apps it blocks (snoozed, so they come back afterwards);
 * - Do Not Disturb (priority only), restored when no such profile blocks any more;
 * - pause media playing in the background in the apps it blocks.
 *
 * The guard calls [apply] every couple of seconds; new notifications are checked as they come.
 */
class NotificationGuard : NotificationListenerService() {

  private val app get() = application as HaltNowApp

  override fun onListenerConnected() {
    running = this
    safe { apply() }
  }

  override fun onListenerDisconnected() {
    if (running === this) running = null
  }

  override fun onDestroy() {
    if (running === this) running = null
    super.onDestroy()
  }

  override fun onNotificationPosted(sbn: StatusBarNotification) = safe {
    hideIfBlocked(sbn, conditions())
  }

  private fun conditions() = Conditions(app.repository.now(), ZoneId.systemDefault(), app.repository.usage.value, app.places.status())

  /** Profiles blocking right now that have [option] on. */
  private inline fun activeWith(c: Conditions, option: (Profile) -> Boolean): List<Profile> {
    val s = app.repository.state.value
    return s.profiles.filter { option(it) && BlockEngine.isActive(it, s, c) }
  }

  /** The end of the block of [pkg] by a profile with [option] on, or null if not blocked by one. */
  private inline fun blockedBy(pkg: String, c: Conditions, option: (Profile) -> Boolean): Long? {
    if (pkg == packageName) return null
    val s = app.repository.state.value
    val profiles = activeWith(c, option)
    if (profiles.isEmpty()) return null
    // Decide against those profiles only: the option belongs to the profile that blocks.
    val only = s.copy(profiles = profiles, quickBlock = null)
    val r = BlockEngine.decideApp(only, pkg, c, alwaysAllowed()) ?: return null
    return r.until ?: (c.now + 60 * 60_000L)
  }

  private var allowed: Set<String> = emptySet()
  private var allowedAt = 0L

  private fun alwaysAllowed(): Set<String> {
    val now = android.os.SystemClock.elapsedRealtime()
    if (allowedAt == 0L || now - allowedAt > 5 * 60_000) {
      allowed = app.installedApps.alwaysAllowed()
      allowedAt = now
    }
    return allowed
  }

  private fun hideIfBlocked(sbn: StatusBarNotification, c: Conditions) {
    if (!sbn.isClearable && sbn.isOngoing) return // calls, navigation, media: leave them
    val until = blockedBy(sbn.packageName, c) { it.options.hideNotifications } ?: return
    snoozeNotification(sbn.key, (until - c.now).coerceIn(60_000L, 24 * 60 * 60_000L))
  }

  fun apply() {
    val c = conditions()
    // Do Not Disturb.
    val dnd = activeWith(c) { it.options.doNotDisturb }.isNotEmpty()
    val prefs = getSharedPreferences("effects", Context.MODE_PRIVATE)
    val ours = prefs.getBoolean("dnd_set", false)
    if (ZenRules.available(this)) {
      // One rule per profile (#52). Undo once what the older way turned on.
      if (ours) {
        if (currentInterruptionFilter == INTERRUPTION_FILTER_PRIORITY) requestInterruptionFilter(INTERRUPTION_FILTER_ALL)
        prefs.edit().putBoolean("dnd_set", false).apply()
      }
      ZenRules.sync(this, app.repository.state.value, c)
    } else if (dnd && currentInterruptionFilter == INTERRUPTION_FILTER_ALL) {
      requestInterruptionFilter(INTERRUPTION_FILTER_PRIORITY)
      prefs.edit().putBoolean("dnd_set", true).apply()
    } else if (!dnd && ours) {
      // Only undo what HaltNow did: if the user changed it meanwhile, leave it.
      if (currentInterruptionFilter == INTERRUPTION_FILTER_PRIORITY) requestInterruptionFilter(INTERRUPTION_FILTER_ALL)
      prefs.edit().putBoolean("dnd_set", false).apply()
    }

    // Hide notifications that were already there when the block started.
    if (activeWith(c) { it.options.hideNotifications }.isNotEmpty()) {
      runCatching { activeNotifications }.getOrNull()?.forEach { hideIfBlocked(it, c) }
    }

    // Pause background playback.
    if (activeWith(c) { it.options.pausePlayback }.isNotEmpty()) {
      val msm = getSystemService(MediaSessionManager::class.java)
      val sessions = runCatching { msm.getActiveSessions(ComponentName(this, NotificationGuard::class.java)) }.getOrNull().orEmpty()
      for (ctl in sessions) {
        if (ctl.playbackState?.state != PlaybackState.STATE_PLAYING) continue
        if (blockedBy(ctl.packageName, c) { it.options.pausePlayback } != null) ctl.transportControls.pause()
      }
    }
  }

  companion object {
    @Volatile var running: NotificationGuard? = null
      private set

    fun component(context: Context) = ComponentName(context, NotificationGuard::class.java)

    fun isGranted(context: Context): Boolean =
      context.getSystemService(NotificationManager::class.java).isNotificationListenerAccessGranted(component(context))
  }
}
