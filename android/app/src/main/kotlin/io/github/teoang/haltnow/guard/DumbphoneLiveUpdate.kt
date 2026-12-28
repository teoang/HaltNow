package io.github.teoang.haltnow.guard

import android.Manifest
import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.drawable.Icon
import android.util.Log
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.toArgb
import io.github.teoang.haltnow.HaltNowApp
import io.github.teoang.haltnow.MainActivity
import io.github.teoang.haltnow.R
import io.github.teoang.haltnow.core.AppState
import io.github.teoang.haltnow.core.Mascot
import io.github.teoang.haltnow.core.SetQuickBlockEnd
import io.github.teoang.haltnow.diagnostics.DiagnosticLog
import io.github.teoang.haltnow.ui.components.Format
import io.github.teoang.haltnow.ui.components.Mood
import io.github.teoang.haltnow.ui.components.checkBitmap
import io.github.teoang.haltnow.ui.components.mascotBitmap
import io.github.teoang.haltnow.ui.theme.liveColors

/**
 * An active Dumbphone mode session as an Android Live Update (#40, #46): the time left counts
 * down on the lock screen and in the status bar chip, with a progress bar and a "+15 m"
 * action. There is no way to end the session from it: that would be a shortcut around the block.
 */
object DumbphoneLiveUpdate {

  private const val ID = 200
  private const val EXTEND_MS = 15 * 60_000L

  /** Twice what Android shows them at, so they stay sharp. */
  private const val ICON_DP = 48

  /** What is on screen, so each tick posts again only when something visible changes. */
  private var shownEnd = 0L
  private var shownMinutes = -1L
  private var shownMascot: Mascot? = null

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
    val mascot = state.settings.mascot
    if (end == shownEnd && minutesLeft == shownMinutes && mascot == shownMascot && nm.activeNotifications.any { it.id == ID }) return
    shownEnd = end
    shownMinutes = minutesLeft
    shownMascot = mascot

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
    // The mascot rides the end of the bar back to the check: when they meet, the session is over.
    val colors = liveColors(context)
    val accent = colors.accent.toArgb()
    val px = (ICON_DP * context.resources.displayMetrics.density).toInt()
    val rider = mascotBitmap(mascot, Mood.CALM, colors.mascots.getValue(mascot), px, look = Offset(-1f, 0f))
    val progress = Notification.ProgressStyle()
      .setStyledByProgress(true)
      .setProgressSegments(segments(totalMinutes).map { Notification.ProgressStyle.Segment(it).setColor(accent) })
      .setProgressTrackerIcon(Icon.createWithBitmap(rider))
      .setProgressStartIcon(Icon.createWithBitmap(checkBitmap(colors.accent, colors.onAccent, px)))
      .setProgress(leftMinutes)
    val n = Notification.Builder(context, HaltNowApp.CHANNEL_DUMBPHONE)
      .setSmallIcon(R.drawable.ic_stat_haltnow)
      .setColor(accent)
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

  /** The bar in parts of a quarter of an hour, or longer ones when they would be too many; a short rest joins the last. */
  private fun segments(minutes: Int): List<Int> {
    val part = listOf(15, 30, 60, 120).firstOrNull { minutes / it <= 8 } ?: 240
    val rest = minutes % part
    val whole = List(minutes / part) { part }
    return when {
      rest == 0 -> whole
      whole.isEmpty() || rest * 3 >= part -> whole + rest
      else -> whole.dropLast(1) + (part + rest)
    }
  }

  /** How long the session ending at [end] lasts in all, for the ring on Home; an hour if its start isn't known. */
  fun length(context: Context, end: Long): Long {
    val start = EffectsPrefs.get(context).getLong("dumbphone_start", 0L)
    return if (start in 1..<end) end - start else 60 * 60_000L
  }

  /** Time left for the status bar chip, kept short: "23m", "1h 5m". */
  private fun chip(minutes: Long): String =
    if (minutes < 60) "${minutes}m" else if (minutes % 60 == 0L) "${minutes / 60}h" else "${minutes / 60}h ${minutes % 60}m"

  /** "+15 m" from the notification: stricter, so it applies right away. */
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
      DiagnosticLog.error("15 more minutes of Dumbphone mode", e)
    }
  }
}
