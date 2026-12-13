package io.github.teoang.haltnow.guard

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** #70: AppReset removes Device Admin and Zen rules before calling clearApplicationUserData. */
@RunWith(RobolectricTestRunner::class)
class AppResetTest {

  @Test fun `perform clears admin, zen rules and user data in order`() {
    val ctx = ApplicationProvider.getApplicationContext<Application>()
    val order = mutableListOf<String>()

    val ok = AppReset.perform(
      context = ctx,
      removeAdmin = { order += "admin" },
      clearZenRules = { order += "zen" },
      clearUserData = { order += "clear"; true },
    )

    assertTrue(ok)
    assertEquals(listOf("admin", "zen", "clear"), order)
  }

  @Test fun `perform still clears user data even if admin or zen cleanup throws`() {
    val ctx = ApplicationProvider.getApplicationContext<Application>()
    var cleared = false

    val ok = AppReset.perform(
      context = ctx,
      removeAdmin = { error("no admin") },
      clearZenRules = { error("no zen") },
      clearUserData = { cleared = true; true },
    )

    assertTrue(ok)
    assertTrue(cleared)
  }
}
