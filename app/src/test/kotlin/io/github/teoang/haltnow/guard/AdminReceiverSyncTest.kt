package io.github.teoang.haltnow.guard

import android.app.Application
import android.app.admin.DevicePolicyManager
import androidx.test.core.app.ApplicationProvider
import io.github.teoang.haltnow.core.AppState
import io.github.teoang.haltnow.core.Settings
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf

@RunWith(RobolectricTestRunner::class)
class AdminReceiverSyncTest {

  private val app: Application get() = ApplicationProvider.getApplicationContext()

  private fun activateAdmin() {
    val dpm = app.getSystemService(DevicePolicyManager::class.java)
    shadowOf(dpm).setActiveAdmin(AdminReceiver.component(app))
    assertTrue(AdminReceiver.isActive(app))
  }

  @Test fun `keeps Device Admin while onboarding is still in progress`() {
    activateAdmin()
    AdminReceiver.sync(app, AppState(settings = Settings(onboardingDone = false, preventBypasses = false)))
    assertTrue(AdminReceiver.isActive(app))
  }

  @Test fun `keeps Device Admin when Prevent bypasses is on after onboarding`() {
    activateAdmin()
    AdminReceiver.sync(app, AppState(settings = Settings(onboardingDone = true, preventBypasses = true)))
    assertTrue(AdminReceiver.isActive(app))
  }

  @Test fun `removes Device Admin when Prevent bypasses is off after onboarding`() {
    activateAdmin()
    AdminReceiver.sync(app, AppState(settings = Settings(onboardingDone = true, preventBypasses = false)))
    assertFalse(AdminReceiver.isActive(app))
  }
}
