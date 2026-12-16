package io.github.teoang.haltnow

/**
 * Runs work that needs credential-encrypted storage only once the user has unlocked the phone.
 *
 * The accessibility service is direct-boot aware, so after a reboot the process starts before the
 * first unlock. Anything that reads normal SharedPreferences or files then (Firebase, for one)
 * throws and takes the whole process down.
 */
class UnlockGate(
  private val isUnlocked: () -> Boolean,
  /** Calls the given callback once, when the user unlocks. */
  private val awaitUnlock: (() -> Unit) -> Unit,
) {
  fun run(block: () -> Unit) {
    if (isUnlocked()) {
      block()
      return
    }
    var done = false
    val once = {
      if (!done) {
        done = true
        block()
      }
    }
    awaitUnlock(once)
    // The user may have unlocked between the first check and the registration.
    if (isUnlocked()) once()
  }
}
