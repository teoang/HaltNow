package io.github.teoang.haltnow.update

import android.content.Context

/**
 * Exception token for anti-tampering: while our own update session is running, the package
 * installer's "update HaltNow" screen is not a critical point (CP18). Expires on its own so a
 * stale token never opens a hole.
 */
object SelfUpdate {
  private const val PREFS = "self_update"
  private const val KEY_SESSION = "session"
  private const val KEY_UNTIL = "until"
  private const val VALIDITY_MS = 5 * 60_000L

  fun begin(context: Context, sessionId: Int) {
    prefs(context).edit()
      .putInt(KEY_SESSION, sessionId)
      .putLong(KEY_UNTIL, System.currentTimeMillis() + VALIDITY_MS)
      .commit()
  }

  fun end(context: Context) {
    prefs(context).edit().clear().commit()
  }

  fun active(context: Context): Boolean = System.currentTimeMillis() < prefs(context).getLong(KEY_UNTIL, 0)

  private fun prefs(context: Context) =
    context.createDeviceProtectedStorageContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE)
}
