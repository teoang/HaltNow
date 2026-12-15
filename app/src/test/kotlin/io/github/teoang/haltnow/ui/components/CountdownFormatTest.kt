package io.github.teoang.haltnow.ui.components

import androidx.test.core.app.ApplicationProvider
import android.content.Context
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** #60: "Locked for …" countdowns omit zero units and keep non-zero ones down to seconds. */
@RunWith(RobolectricTestRunner::class)
class CountdownFormatTest {

  private val context = ApplicationProvider.getApplicationContext<Context>()
  private fun f(seconds: Long) = Format.countdown(context, seconds * 1000)

  @Test fun `non-zero units are shown down to seconds and zero units are omitted`() {
    assertEquals("1 h 5 min 7 s", f(3600 + 5 * 60 + 7))
    assertEquals("2 d 3 h 5 s", f(2 * 86_400 + 3 * 3600 + 5))
    assertEquals("5 h", f(5 * 3600))
    assertEquals("1 h", f(3600))
    assertEquals("42 min 10 s", f(42 * 60 + 10))
    assertEquals("9 s", f(9))
    assertEquals("0 s", f(0))
  }

  @Test fun `a partial second rounds up, so it never reads 0 s while waiting`() {
    assertEquals("1 s", Format.countdown(context, 1))
  }

  @Test fun `remaining clamps to createdAt so a lagging UI clock never shows delay plus 1 second`() {
    val createdAt = 1_000_650L
    val appliesAt = createdAt + 60_000L
    val laggingNow = 1_000_000L
    val rem = Format.remaining(appliesAt, createdAt, laggingNow)
    assertEquals(60_000L, rem)
    assertEquals("1 min", Format.countdown(context, rem))

    assertEquals(59_000L, Format.remaining(appliesAt, createdAt, createdAt + 1_000L))
    assertEquals(0L, Format.remaining(appliesAt, createdAt, appliesAt + 500L))
  }
}
