package io.github.teoang.haltnow.guard

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import io.github.teoang.haltnow.HaltNowApp
import io.github.teoang.haltnow.core.AppState
import io.github.teoang.haltnow.core.TimeEdges
import java.time.ZoneId

/**
 * Wakes HaltNow exactly at the next time edge (#41), screen off and Doze included, so waiting
 * changes apply and Do Not Disturb, paused playback and hidden notifications follow the schedule
 * to the second instead of at the next screen on.
 */
object EdgeAlarm {

  internal const val ACTION_EDGE = "io.github.teoang.haltnow.action.TIME_EDGE"

  /** Sets the alarm for the next edge after [now], or cancels it when nothing changes with time. */
  fun schedule(context: Context, state: AppState, now: Long) {
    val am = context.getSystemService(AlarmManager::class.java)
    val intent = PendingIntent.getBroadcast(
      context,
      0,
      Intent(context, EdgeReceiver::class.java).setAction(ACTION_EDGE),
      PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )
    val at = TimeEdges.next(state, now, ZoneId.systemDefault())
    if (at == null) {
      am.cancel(intent)
      return
    }
    // USE_EXACT_ALARM is granted at install; the check only guards against odd builds.
    if (am.canScheduleExactAlarms()) {
      am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, intent)
    } else {
      am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, intent)
    }
  }

  /** Time may have changed what is blocked: an edge passed, or one was late because the phone slept. */
  fun onEdge(app: HaltNowApp) {
    try {
      val repo = app.repository
      repo.tick()
      val state = repo.state.value
      DumbphoneLiveUpdate.sync(app, state, repo.now())
      app.places.sync(state, repo.now())
      app.blocking.refresh()
    } catch (e: Exception) {
      Log.e("HaltNow", "Time edge failed", e)
    } finally {
      // A schedule edge doesn't change the state, so nothing else would set the next alarm.
      runCatching { schedule(app, app.repository.state.value, app.repository.now()) }
    }
  }
}

class EdgeReceiver : BroadcastReceiver() {
  override fun onReceive(context: Context, intent: Intent) {
    when (intent.action) {
      EdgeAlarm.ACTION_EDGE, Intent.ACTION_TIME_CHANGED, Intent.ACTION_TIMEZONE_CHANGED ->
        EdgeAlarm.onEdge(context.applicationContext as HaltNowApp)
    }
  }
}
