package io.github.teoang.haltnow.ui.components

import androidx.test.core.app.ApplicationProvider
import android.content.Context
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** #60: "Locked for …" countdowns always go down to the seconds. */
@RunWith(RobolectricTestRunner::class)
class CountdownFormatTest {

  private val context = ApplicationProvider.getApplicationContext<Context>()
  private fun f(seconds: Long) = Format.countdown(context, seconds * 1000)

  @Test fun `hours and minutes also show seconds`() {
    assertEquals("1 h 5 min 7 s", f(3600 + 5 * 60 + 7))
    assertEquals("2 d 3 h 0 min 5 s", f(2 * 86_400 + 3 * 3600 + 5))
  }

  @Test fun `inner zero units are kept, leading ones dropped`() {
    assertEquals("1 h 0 min 0 s", f(3600))
    assertEquals("42 min 10 s", f(42 * 60 + 10))
    assertEquals("9 s", f(9))
    assertEquals("0 s", f(0))
  }

  @Test fun `a partial second rounds up, so it never reads 0 s while waiting`() {
    assertEquals("1 s", Format.countdown(context, 1))
  }
}
