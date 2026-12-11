package io.github.teoang.haltnow.guard

import android.Manifest
import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import io.github.teoang.haltnow.HaltNowApp
import io.github.teoang.haltnow.MainActivity
import io.github.teoang.haltnow.R
import io.github.teoang.haltnow.core.AppState
import io.github.teoang.haltnow.ui.components.Format

/**
 * An active Dumbphone mode session as an Android Live Update (#40): the time left counts down
 * on the lock screen and in the status bar, so there's no need to open the phone to check it.
 * There is no way to end the session from it: that would be a shortcut around the block.
 */
object DumbphoneLiveUpdate {

  private const val ID = 200
  /** The session end already on screen, so each tick doesn't post it again. */
  private var shownEnd = 0L

  fun sync(context: Context, state: AppState, now: Long) {
    val nm = context.getSystemService(NotificationManager::class.java)
    val end = state.activeQuickBlock(now)?.endsAt
    if (end == null || context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
      if (shownEnd != 0L) nm.cancel(ID)
      shownEnd = 0L
      return
    }
    if (end == shownEnd) return
    shownEnd = end
    val open = PendingIntent.getActivity(
      context, ID, Intent(context, MainActivity::class.java),
      PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )
    val n = Notification.Builder(context, HaltNowApp.CHANNEL_DUMBPHONE)
      .setSmallIcon(R.drawable.ic_stat_haltnow)
      .setContentTitle(context.getString(R.string.quick_block_title))
      .setContentText(context.getString(R.string.dumbphone_live_until, Format.time(context, end)))
      .setContentIntent(open)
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
}
