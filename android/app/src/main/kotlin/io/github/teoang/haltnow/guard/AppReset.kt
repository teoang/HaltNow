package io.github.teoang.haltnow.guard

import android.app.ActivityManager
import android.content.Context
import android.util.Log
import io.github.teoang.haltnow.core.AppState
import io.github.teoang.haltnow.core.Conditions
import java.time.ZoneId

/**
 * Clears HaltNow's application user data (#70) using Android's official
 * [ActivityManager.clearApplicationUserData].
 */
object AppReset {

  /**
   * Deactivates Device Admin and clears Zen rules before calling
   * [ActivityManager.clearApplicationUserData] so Android can wipe all data cleanly.
   */
  fun perform(
    context: Context,
    now: Long = System.currentTimeMillis(),
    removeAdmin: () -> Unit = { AdminReceiver.remove(context) },
    clearZenRules: () -> Unit = { ZenRules.sync(context, AppState(), Conditions(now, ZoneId.systemDefault())) },
    clearUserData: () -> Boolean = {
      context.getSystemService(ActivityManager::class.java)?.clearApplicationUserData() == true
    },
  ): Boolean {
    runCatching { removeAdmin() }.onFailure { Log.w("HaltNow", "Reset: removeAdmin failed", it) }
    runCatching { clearZenRules() }.onFailure { Log.w("HaltNow", "Reset: clearZenRules failed", it) }
    return runCatching { clearUserData() }
      .onFailure { Log.e("HaltNow", "Reset: clearApplicationUserData failed", it) }
      .getOrDefault(false)
  }
}
