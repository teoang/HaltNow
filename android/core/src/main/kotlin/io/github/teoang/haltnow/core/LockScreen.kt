package io.github.teoang.haltnow.core

/**
 * Apps and the lock screen (#57). While the phone is locked, no app can be used except one shown
 * on top of the lock screen (Gemini, Google Wallet, the camera): only that one is checked. The
 * app used before locking, or playing audio in the background, isn't in front and isn't blocked.
 */
object LockScreen {

  /**
   * The app to check: [lastForeground] is the app HaltNow last saw in front, [shownOnTop] the app
   * whose window is on screen right now, if any.
   */
  fun appToCheck(locked: Boolean, lastForeground: String?, shownOnTop: String?): String? =
    if (locked) shownOnTop else lastForeground

  /** Home does nothing on the lock screen: an app shown on top of it is closed with Back. */
  fun closeWithBack(locked: Boolean): Boolean = locked
}
