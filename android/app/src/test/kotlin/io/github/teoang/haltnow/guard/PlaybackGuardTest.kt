package io.github.teoang.haltnow.guard

import android.content.Context
import android.media.session.MediaController
import android.media.session.MediaSession
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.ShadowLooper

/** Nothing polls playback: each way an app can end up playing while blocked must pause it by itself. */
@RunWith(RobolectricTestRunner::class)
class PlaybackGuardTest {

  private val context = ApplicationProvider.getApplicationContext<Context>()
  private val manager = shadowOf(context.getSystemService(MediaSessionManager::class.java))
  private val blocked = mutableSetOf("com.spotify.music")
  private val paused = mutableListOf<String>()
  private lateinit var guard: PlaybackGuard

  @Before fun setUp() {
    guard = PlaybackGuard(context, NotificationGuard.component(context), { paused += it.packageName }) { it in blocked }
  }

  private fun player(pkg: String, state: Int) = MediaController(context, MediaSession(context, pkg).sessionToken).also {
    shadowOf(it).setPackageName(pkg)
    shadowOf(it).setPlaybackState(state(state))
  }

  private fun state(state: Int) = PlaybackState.Builder().setState(state, 0, 1f).build()

  private fun MediaController.report(state: Int) {
    shadowOf(this).setPlaybackState(state(state))
    shadowOf(this).executeOnPlaybackStateChanged(state(state))
    ShadowLooper.idleMainLooper()
  }

  private fun appears(c: MediaController) {
    manager.addController(c)
    ShadowLooper.idleMainLooper()
  }

  @Test fun `a blocked app already playing, or appearing while playing, is paused`() {
    manager.addController(player("com.spotify.music", PlaybackState.STATE_PLAYING))
    guard.start()
    assertEquals(listOf("com.spotify.music"), paused)
    blocked += "org.podcasts"
    appears(player("org.podcasts", PlaybackState.STATE_PLAYING))
    assertEquals("org.podcasts", paused.last())
  }

  @Test fun `a blocked app is paused each time it starts playing, others never`() {
    val music = player("com.spotify.music", PlaybackState.STATE_PAUSED)
    val radio = player("org.radio", PlaybackState.STATE_PAUSED)
    guard.start()
    appears(music)
    appears(radio)
    assertEquals(emptyList<String>(), paused)
    music.report(PlaybackState.STATE_PLAYING)
    radio.report(PlaybackState.STATE_PLAYING)
    music.report(PlaybackState.STATE_PAUSED)
    music.report(PlaybackState.STATE_PLAYING)
    assertEquals(listOf("com.spotify.music", "com.spotify.music"), paused)
  }

  @Test fun `an app that becomes blocked while playing is paused when told`() {
    blocked.clear()
    guard.start()
    appears(player("com.spotify.music", PlaybackState.STATE_PLAYING))
    assertEquals(emptyList<String>(), paused)
    blocked += "com.spotify.music"
    guard.pauseBlocked()
    assertEquals(listOf("com.spotify.music"), paused)
  }

  @Test fun `once stopped nothing is paused`() {
    val music = player("com.spotify.music", PlaybackState.STATE_PAUSED)
    guard.start()
    appears(music)
    guard.stop()
    music.report(PlaybackState.STATE_PLAYING)
    assertEquals(emptyList<String>(), paused)
  }
}
