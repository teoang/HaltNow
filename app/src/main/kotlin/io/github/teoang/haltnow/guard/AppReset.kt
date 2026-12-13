package io.github.teoang.haltnow.guard

import android.app.ActivityManager
import android.content.Context
import android.util.Log
import io.github.teoang.haltnow.HaltNowApp
import io.github.teoang.haltnow.core.AppState
import io.github.teoang.haltnow.core.Conditions
import java.time.ZoneId
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/**
 * Clears HaltNow's application user data once a [io.github.teoang.haltnow.core.ResetApp] change's
 * Time Delay has elapsed (#70), using Android's official [ActivityManager.clearApplicationUserData].
 */
object AppReset {

  const val RESET_FIELD = "settings/reset"

  private val running = AtomicBoolean(false)

  fun start(app: HaltNowApp) {
    app.scope.launch {
      app.repository.state.map { it.settings.resetApproved }.distinctUntilChanged().collect { approved ->
        if (approved && running.compareAndSet(false, true)) {
          perform(app)
        }
      }
    }
  }

  /**
   * Deactivates Device Admin and clears Zen rules before calling
   * [ActivityManager.clearApplicationUserData] so Android can wipe all data cleanly.
   */
  internal fun perform(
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
