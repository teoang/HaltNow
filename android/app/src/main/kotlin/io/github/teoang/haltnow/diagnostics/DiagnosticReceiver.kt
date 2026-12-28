package io.github.teoang.haltnow.diagnostics

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import io.github.teoang.haltnow.HaltNowApp

/** Pause and Play in the notification of Diagnostic mode, without opening HaltNow. */
class DiagnosticReceiver : BroadcastReceiver() {
  override fun onReceive(context: Context, intent: Intent) {
    val diagnostics = (context.applicationContext as HaltNowApp).diagnostics
    // Stopped meanwhile, an old notification mustn't start a new log.
    if (diagnostics.session.value == null) return
    if (intent.action == PLAY) diagnostics.play() else diagnostics.pause()
  }

  companion object {
    private const val PLAY = "play"
    private const val PAUSE = "pause"

    fun intent(context: Context, play: Boolean): PendingIntent = PendingIntent.getBroadcast(
      context, 0, Intent(context, DiagnosticReceiver::class.java).setAction(if (play) PLAY else PAUSE), PendingIntent.FLAG_IMMUTABLE,
    )
  }
}
