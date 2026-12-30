package io.github.teoang.haltnow.guard

import android.content.ComponentName
import android.content.Context
import android.media.session.MediaController
import android.media.session.MediaSession
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.Handler
import android.os.Looper
import io.github.teoang.haltnow.diagnostics.DiagnosticLog
import io.github.teoang.haltnow.guard.Guard.Companion.safe

/**
 * Pauses the media of the apps [isBlocked] says, with the screen off too: Android reports each
 * player that appears and each time it starts playing. An app that becomes blocked while it's
 * already playing reports nothing, so whoever blocks it calls [pauseBlocked]. Main thread only.
 */
class PlaybackGuard(
  context: Context,
  private val listener: ComponentName,
  private val pause: (MediaController) -> Unit = { it.transportControls.pause() },
  /** The apps playing on this phone, not on a TV or a speaker elsewhere, each time they can have changed. */
  private val onPlaying: (Set<String>) -> Unit = {},
  private val isBlocked: (String) -> Boolean,
) {
  private val manager = context.getSystemService(MediaSessionManager::class.java)
  private val handler = Handler(Looper.getMainLooper())
  private val players = HashMap<MediaSession.Token, Player>()

  private inner class Player(val controller: MediaController) : MediaController.Callback() {
    override fun onPlaybackStateChanged(state: PlaybackState?) = safe {
      check(state)
      report()
      DiagnosticLog.detail("media") { "${controller.packageName} state ${state?.state}, to pause ${isBlocked(controller.packageName)}" }
    }

    fun check(state: PlaybackState? = controller.playbackState) {
      if (state?.state != PlaybackState.STATE_PLAYING || !isBlocked(controller.packageName)) return
      DiagnosticLog.log("media") { "paused ${controller.packageName}" }
      pause(controller)
    }
  }

  private val onPlayersChanged = MediaSessionManager.OnActiveSessionsChangedListener { safe { watch(it.orEmpty()) } }

  fun start() {
    manager.addOnActiveSessionsChangedListener(onPlayersChanged, listener, handler)
    watch(manager.getActiveSessions(listener))
  }

  fun stop() {
    manager.removeOnActiveSessionsChangedListener(onPlayersChanged)
    watch(emptyList())
  }

  /** Something other than playback changed what is blocked. */
  fun pauseBlocked() = players.values.forEach { it.check() }

  private fun watch(active: List<MediaController>) {
    val byToken = active.associateBy { it.sessionToken }
    (players.keys - byToken.keys).forEach { token -> players.remove(token)?.let { it.controller.unregisterCallback(it) } }
    for ((token, controller) in byToken) {
      if (token in players) continue
      val player = Player(controller)
      players[token] = player
      controller.registerCallback(player, handler)
      player.check()
    }
    report()
  }

  private fun report() = onPlaying(
    players.values.map { it.controller }.filter {
      it.playbackState?.state == PlaybackState.STATE_PLAYING && it.playbackInfo?.playbackType != MediaController.PlaybackInfo.PLAYBACK_TYPE_REMOTE
    }.mapTo(HashSet()) { it.packageName },
  )
}
