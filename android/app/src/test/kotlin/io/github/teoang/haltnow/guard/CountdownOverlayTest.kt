package io.github.teoang.haltnow.guard

import android.content.Context
import android.os.SystemClock
import android.view.WindowManager
import androidx.test.core.app.ApplicationProvider
import io.github.teoang.haltnow.core.AppState
import io.github.teoang.haltnow.core.EmergencySession
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.shadows.ShadowLooper
import java.util.concurrent.TimeUnit

/** It covers the whole screen: it must never take a touch, nor stay after the countdown ends. */
@RunWith(RobolectricTestRunner::class)
class CountdownOverlayTest {

  private val overlay = CountdownOverlay(ApplicationProvider.getApplicationContext<Context>()) { SystemClock.uptimeMillis() }

  private fun emergency(ms: Long): AppState {
    val now = SystemClock.uptimeMillis()
    return AppState(emergency = EmergencySession(startedAt = now, endsAt = now + ms, cooldownEndsAt = now + 3_600_000))
  }

  /** Up to a moment, not for a while: starting the blink moves Robolectric's clock forward by itself. */
  private fun passUntil(time: Long) = ShadowLooper.idleMainLooper(time - SystemClock.uptimeMillis(), TimeUnit.MILLISECONDS)

  @Test fun `emergency counts down, lets touches through and goes away by itself`() {
    val start = SystemClock.uptimeMillis()
    overlay.sync(emergency(30_000))
    val params = overlay.view!!.layoutParams as WindowManager.LayoutParams
    assertTrue(params.flags and WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE != 0)
    assertEquals(CountdownOverlay.Mode.EMERGENCY, overlay.view!!.mode)
    assertEquals("30 s left", overlay.view!!.text)
    passUntil(start + 10_000)
    assertEquals("20 s left", overlay.view!!.text)
    passUntil(start + 29_999)
    assertNotNull(overlay.view)
    assertEquals("1 s left", overlay.view!!.text)
    passUntil(start + 30_000)
    assertNull(overlay.view)
  }

  @Test fun `goes away when the session is gone`() {
    overlay.sync(emergency(30_000))
    overlay.sync(AppState())
    assertNull(overlay.view)
  }

  @Test fun `limit pill counts down, lets touches through and hides when cleared`() {
    val start = SystemClock.uptimeMillis()
    overlay.sync(AppState(), limitEndsAt = start + 60_000)
    val params = overlay.view!!.layoutParams as WindowManager.LayoutParams
    assertTrue(params.flags and WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE != 0)
    assertEquals(CountdownOverlay.Mode.LIMIT, overlay.view!!.mode)
    assertEquals("60 s left", overlay.view!!.text)
    passUntil(start + 25_000)
    assertEquals("35 s left", overlay.view!!.text)
    overlay.sync(AppState(), limitEndsAt = null)
    assertNull(overlay.view)
  }

  @Test fun `emergency takes priority and hands off to limit pill without recreating the window`() {
    val start = SystemClock.uptimeMillis()
    overlay.sync(emergency(20_000), limitEndsAt = start + 50_000)
    val view = overlay.view!!
    assertEquals(CountdownOverlay.Mode.EMERGENCY, view.mode)
    assertEquals("20 s left", view.text)
    overlay.sync(AppState(), limitEndsAt = start + 50_000)
    assertSame(view, overlay.view)
    assertEquals(CountdownOverlay.Mode.LIMIT, view.mode)
    assertEquals("50 s left", view.text)
  }

  @Test fun `persistent limit pill shows minutes and hours before switching to seconds in the last minute`() {
    val start = SystemClock.uptimeMillis()
    overlay.sync(AppState(), limitEndsAt = start + 90 * 60_000L)
    assertEquals("1 h 30 m left", overlay.view!!.text)

    overlay.sync(AppState(), limitEndsAt = start + 3 * 60_000L)
    assertEquals("3 m left", overlay.view!!.text)
    passUntil(start + 60_000L)
    assertEquals("2 m left", overlay.view!!.text)
    passUntil(start + 2 * 60_000L)
    assertEquals("60 s left", overlay.view!!.text)
    passUntil(start + 2 * 60_000L + 1_000L)
    assertEquals("59 s left", overlay.view!!.text)
    passUntil(start + 3 * 60_000L)
    assertNull(overlay.view)
  }
}
