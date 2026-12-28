package io.github.teoang.haltnow.guard

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import io.github.teoang.haltnow.diagnostics.DiagnosticLog
import io.github.teoang.haltnow.guard.Guard.Companion.safe

/**
 * No sound under the waiting screen: takes the audio focus for a while, so whatever plays pauses,
 * and goes on by itself once it's given back. Needs no permission. Main thread only.
 */
class WaitingSilence(context: Context) {
  private val audio = context.getSystemService(AudioManager::class.java)
  private val handler = Handler(Looper.getMainLooper())
  private var held = false
  private var retakes = 0

  private val request = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
    .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).build())
    .setOnAudioFocusChangeListener({ onChange(it) }, handler)
    .build()

  private val retake = Runnable { safe { if (held) audio.requestAudioFocus(request) } }

  fun start() {
    if (held) return
    held = true
    retakes = 0
    val result = audio.requestAudioFocus(request)
    DiagnosticLog.detail("media") { "silence asked, result $result" }
  }

  fun stop() {
    if (!held) return
    held = false
    handler.removeCallbacks(retake)
    audio.abandonAudioFocusRequest(request)
  }

  /** The app underneath started a video. A call or an alarm only borrows the focus: it keeps it. */
  private fun onChange(change: Int) {
    DiagnosticLog.detail("media") { "silence changed to $change" }
    if (held && change == AudioManager.AUDIOFOCUS_LOSS && retakes++ < MAX_RETAKES) handler.postDelayed(retake, RETAKE_MS)
  }

  private companion object {
    /** An app that insists isn't fought forever. */
    const val MAX_RETAKES = 5
    const val RETAKE_MS = 200L
  }
}
