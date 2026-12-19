package io.github.teoang.haltnow.guard

import android.Manifest
import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.util.Log
import io.github.teoang.haltnow.HaltNowApp
import io.github.teoang.haltnow.MainActivity
import io.github.teoang.haltnow.R
import io.github.teoang.haltnow.core.AppState
import io.github.teoang.haltnow.core.SetQuickBlockEnd
import io.github.teoang.haltnow.ui.components.Format

/**
 * An active Dumbphone mode session as an Android Live Update (#40, #46): the time left counts
 * down on the lock screen and in the status bar chip, with a progress bar and a "+15 min"
 * action. There is no way to end the session from it: that would be a shortcut around the block.
 */
object DumbphoneLiveUpdate {

  private const val ID = 200
  private const val EXTEND_MS = 15 * 60_000L

  /** What is on screen, so each tick posts again only when something visible changes. */
  private var shownEnd = 0L
  private var shownMinutes = -1L

  fun sync(context: Context, state: AppState, now: Long) {
    val nm = context.getSystemService(NotificationManager::class.java)
    val prefs = EffectsPrefs.get(context)
    val end = state.activeQuickBlock(now)?.endsAt
    if (end == null || context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
      if (shownEnd != 0L) nm.cancel(ID)
      shownEnd = 0L
      shownMinutes = -1L
      if (end == null) prefs.edit().remove("dumbphone_start").apply()
      return
    }
    // The model keeps only the end: remember when the session started for the progress bar.
    // An extension keeps the start, so the bar fills up by the added time instead of starting over.
    var start = prefs.getLong("dumbphone_start", 0L)
    if (start == 0L || start > now || start >= end) {
      start = now
      prefs.edit().putLong("dumbphone_start", start).apply()
    }
    val minutesLeft = (end - now + 59_999) / 60_000
    // Also posted again when it's gone: an app update removes it after HaltNow has already restarted.
    if (end == shownEnd && minutesLeft == shownMinutes && nm.activeNotifications.any { it.id == ID }) return
    shownEnd = end
    shownMinutes = minutesLeft

    val open = PendingIntent.getActivity(
      context, ID, Intent(context, MainActivity::class.java),
      PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )
    val extend = PendingIntent.getBroadcast(
      context, ID, Intent(context, ExtendDumbphoneReceiver::class.java),
      PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )
    val totalMinutes = ((end - start + 59_999) / 60_000).toInt().coerceAtLeast(1)
    // Full at the start, empty at the end: the bar shows the time left, like the text and the chip.
    val leftMinutes = minutesLeft.toInt().coerceIn(0, totalMinutes)
    val progress = Notification.ProgressStyle()
      .setStyledByProgress(true)
      .setProgressSegments(listOf(Notification.ProgressStyle.Segment(totalMinutes)))
      .setProgress(leftMinutes)
    val n = Notification.Builder(context, HaltNowApp.CHANNEL_DUMBPHONE)
      .setSmallIcon(R.drawable.ic_stat_haltnow)
      .setContentTitle(context.getString(R.string.quick_block_title))
      .setContentText(context.getString(R.string.dumbphone_live_until, Format.time(context, end)))
      .setContentIntent(open)
      .setStyle(progress)
      .addAction(
        Notification.Action.Builder(null, context.getString(R.string.quick_block_extend), extend).build(),
      )
      // Nothing private in it: the countdown is most useful on the lock screen.
      .setVisibility(Notification.VISIBILITY_PUBLIC)
      .setShortCriticalText(chip(minutesLeft))
      .setOngoing(true)
      .setOnlyAlertOnce(true)
      .setCategory(Notification.CATEGORY_STATUS)
      .setWhen(end)
      .setShowWhen(true)
      .setUsesChronometer(true)
      .setChronometerCountDown(true)
      .setTimeoutAfter(end - now)
      .setRequestPromotedOngoing(true)
      .build()
    nm.notify(ID, n)
  }

  /** Time left for the status bar chip, kept short: "23m", "1h 5m". */
  private fun chip(minutes: Long): String =
    if (minutes < 60) "${minutes}m" else if (minutes % 60 == 0L) "${minutes / 60}h" else "${minutes / 60}h ${minutes % 60}m"

  /** "+15 min" from the notification: stricter, so it applies right away. */
  fun extend(context: Context) {
    val app = context.applicationContext as HaltNowApp
    val repo = app.repository
    val q = repo.state.value.activeQuickBlock(repo.now()) ?: return
    repo.submit(SetQuickBlockEnd(q.endsAt + EXTEND_MS))
    sync(app, repo.state.value, repo.now())
  }
}

class ExtendDumbphoneReceiver : BroadcastReceiver() {
  override fun onReceive(context: Context, intent: Intent) {
    try {
      DumbphoneLiveUpdate.extend(context)
    } catch (e: Exception) {
      Log.e("HaltNow", "Dumbphone extend failed", e)
    }
  }
}
