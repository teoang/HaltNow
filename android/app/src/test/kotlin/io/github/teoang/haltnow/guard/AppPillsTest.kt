package io.github.teoang.haltnow.guard

import android.content.Context
import android.graphics.Rect
import android.os.SystemClock
import android.view.accessibility.AccessibilityNodeInfo
import androidx.test.core.app.ApplicationProvider
import io.github.teoang.haltnow.core.ThemeMode
import java.util.concurrent.TimeUnit
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.shadows.ShadowLooper

@RunWith(RobolectricTestRunner::class)
class AppPillsTest {

  private val pills = AppPills(ApplicationProvider.getApplicationContext<Context>(), { SystemClock.uptimeMillis() }) { _, _ -> }
  private val spot = PillSpot("a", 1, 1000, 500, 0, small = false)
  private val start = SystemClock.uptimeMillis()
  private val texts get() = pills.shown.map { it.text }

  private fun sync(limitEndsAt: Long? = null, usedSince: Long? = null) = pills.sync(ThemeMode.DARK, listOf(AppTimes(spot, limitEndsAt, usedSince)))

  private fun passUntil(time: Long) = ShadowLooper.idleMainLooper(time - SystemClock.uptimeMillis(), TimeUnit.MILLISECONDS)

  @Test fun `time left goes by minutes, by seconds in the last one, and goes away by itself`() {
    sync(limitEndsAt = start + 90 * 60_000L)
    assertEquals(listOf("1 h 30 m left"), texts)
    sync(limitEndsAt = start + 3 * 60_000L)
    assertEquals(listOf("3 m left"), texts)
    passUntil(start + 60_000L)
    assertEquals(listOf("2 m left"), texts)
    passUntil(start + 2 * 60_000L)
    assertEquals(listOf("60 s left"), texts)
    passUntil(start + 2 * 60_000L + 1_000L)
    assertEquals(listOf("59 s left"), texts)
    passUntil(start + 3 * 60_000L)
    assertEquals(emptyList<String>(), texts)
  }

  @Test fun `time used counts up, and gives way to a time left`() {
    val since = start - 59 * 60_000L - 30_000L
    sync(usedSince = since)
    assertEquals(listOf("59 m today"), texts)
    passUntil(start + 30_000)
    assertEquals(listOf("1 h today"), texts)
    sync(limitEndsAt = start + 90_000, usedSince = since)
    assertEquals(listOf("60 s left"), texts)
    sync()
    assertEquals(emptyList<String>(), texts)
  }

  @Test fun `a limit that ends leaves the pill of the other app`() {
    pills.sync(ThemeMode.DARK, listOf(AppTimes(spot, limitEndsAt = start + 5_000), AppTimes(spot.copy(window = 2), usedSince = start - 58_000)))
    assertEquals(listOf("5 s left", "< 1 m today"), texts)
    passUntil(start + 2_000)
    assertEquals(listOf("3 s left", "1 m today"), texts)
    passUntil(start + 5_000)
    assertEquals(listOf("1 m today"), texts)
  }

  private fun window(pkg: String, id: Int, bounds: Rect, pip: Boolean = false) = AppWindow(pkg, id, bounds, focused = false, active = false, pip, AccessibilityNodeInfo())

  private fun places(vararg windows: AppWindow, before: List<PillPlace> = emptyList()) = PillPlace.of(windows.toList(), before)

  @Test fun `one pill per app, never on a dialog`() {
    val all = Rect(0, 0, 1000, 2000)
    val dialog = Rect(100, 800, 900, 1200)
    val app = window("a", 1, all)
    val video = window("v", 9, Rect(600, 1500, 900, 1700), pip = true)
    assertEquals(listOf(1, 9), places(app, video).map { it.window })
    assertEquals("over another app", listOf(1), places(window("b", 2, dialog), app).map { it.window })
    assertEquals("over its own app, no longer listed", listOf(1), places(window("a", 3, dialog), before = places(app)).map { it.window })
    assertEquals("the app in front of the one going away", listOf(4), places(window("b", 4, all), app).map { it.window })
    // While the bar of split screen is dragged up, the app above keeps its size under the other one.
    assertEquals(listOf(6, 5), places(window("b", 6, Rect(0, 510, 1000, 2000)), window("a", 5, Rect(0, 0, 1000, 990))).map { it.window })
  }
}
