package io.github.teoang.haltnow.guard

import android.content.Context
import android.content.SharedPreferences
import android.os.UserManager

/**
 * What the effects remember (Dumbphone start, Do Not Disturb set by HaltNow), in device-protected
 * storage: GuardService and NotificationGuard run before the first unlock too, when the default
 * storage isn't available yet.
 */
object EffectsPrefs {

  private const val NAME = "effects"

  @Volatile private var moved = false

  fun get(context: Context): SharedPreferences {
    val storage = context.createDeviceProtectedStorageContext()
    // Older versions kept them in the default storage, readable only once unlocked.
    if (!moved && context.getSystemService(UserManager::class.java).isUserUnlocked) {
      storage.moveSharedPreferencesFrom(context, NAME)
      moved = true
    }
    return storage.getSharedPreferences(NAME, Context.MODE_PRIVATE)
  }
}
