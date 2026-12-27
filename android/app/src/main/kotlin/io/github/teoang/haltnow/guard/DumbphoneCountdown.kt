package io.github.teoang.haltnow.guard

import android.content.Context
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.VibratorManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** A Dumbphone mode start waiting on its 5-second pre-start countdown (#75). */
data class PendingDumbphone(val minutes: Int, val secondsRemaining: Int)

interface DumbphoneVibrator {
  fun startCountdown()
  fun stopCountdown()
  fun confirmActivation()
}

/**
 * Strong repeating vibration during countdown, and a light confirmation on activation (#75).
 * When the app is on screen, [foregroundConfirm] plays the same CONFIRM haptic as turning on a
 * profile; if the user left the app during the 5-second wait, a light notification click plays
 * instead (Android suppresses touch haptics from the background).
 */
class AndroidDumbphoneVibrator(
  private val context: Context,
  private val foregroundConfirm: () -> Boolean = { false },
) : DumbphoneVibrator {
  private val vibrator get() = context.getSystemService(VibratorManager::class.java)?.defaultVibrator
  private val alarm = VibrationAttributes.Builder().setUsage(VibrationAttributes.USAGE_ALARM).build()
  private val notification = VibrationAttributes.Builder().setUsage(VibrationAttributes.USAGE_NOTIFICATION).build()

  override fun startCountdown() {
    runCatching {
      val effect = VibrationEffect.createWaveform(longArrayOf(0L, 450L, 150L), intArrayOf(0, 255, 0), 0)
      vibrator?.vibrate(effect, alarm)
    }
  }

  override fun stopCountdown() {
    runCatching { vibrator?.cancel() }
  }

  /** The same light confirmation as turning on a profile: starting to block feels the same. */
  override fun confirmActivation() {
    runCatching { vibrator?.cancel() }
    if (foregroundConfirm()) return
    runCatching {
      vibrator?.vibrate(VibrationEffect.createPredefined(VibrationEffect.EFFECT_CLICK), notification)
    }
  }
}

/**
 * Coordinates the cancellable 5-second pre-start countdown before Dumbphone mode activates (#75).
 *
 * Lives only in process memory so a device reboot during the countdown always cancels it.
 * All entry points (Home screen, shortcuts, widgets, assistants) go through [requestStart].
 */
class DumbphoneCountdown(
  private val scope: CoroutineScope,
  private val vibrator: DumbphoneVibrator,
  private val skipCountdown: () -> Boolean,
  private val isActive: () -> Boolean,
  private val onActivate: (Int) -> Unit,
  private val delayMs: suspend (Long) -> Unit = { delay(it) },
) {
  private val _pending = MutableStateFlow<PendingDumbphone?>(null)
  val pending: StateFlow<PendingDumbphone?> = _pending.asStateFlow()

  private var job: Job? = null

  @Synchronized
  fun requestStart(minutes: Int) {
    if (minutes <= 0 || isActive() || _pending.value != null) return
    if (skipCountdown()) {
      vibrator.confirmActivation()
      onActivate(minutes)
      return
    }
    _pending.value = PendingDumbphone(minutes, COUNTDOWN_SECONDS)
    vibrator.startCountdown()
    job = scope.launch {
      try {
        for (remaining in COUNTDOWN_SECONDS downTo 1) {
          _pending.value = PendingDumbphone(minutes, remaining)
          delayMs(1_000L)
        }
        finish(minutes)
      } catch (e: kotlinx.coroutines.CancellationException) {
        throw e
      }
    }
  }

  @Synchronized
  private fun finish(minutes: Int) {
    if (_pending.value == null) return
    _pending.value = null
    job = null
    vibrator.confirmActivation()
    onActivate(minutes)
  }

  @Synchronized
  fun cancel() {
    job?.cancel()
    job = null
    if (_pending.value != null) {
      _pending.value = null
      vibrator.stopCountdown()
    }
  }

  companion object {
    const val COUNTDOWN_SECONDS = 5
  }
}
