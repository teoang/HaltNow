package io.github.teoang.haltnow.guard

import android.app.Application
import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import androidx.test.core.app.ApplicationProvider
import io.github.teoang.haltnow.core.AppState
import io.github.teoang.haltnow.core.Settings
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.shadows.ShadowDevicePolicyManager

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

  @Config(shadows = [StrictDevicePolicyManager::class])
  @Test fun `removing an admin that is already gone does nothing`() {
    AdminReceiver.remove(app)
    assertFalse(AdminReceiver.isActive(app))
  }

  /** Android refuses to remove an admin that isn't active; Robolectric's own shadow lets it pass. */
  @Implements(DevicePolicyManager::class)
  class StrictDevicePolicyManager : ShadowDevicePolicyManager() {
    @Implementation
    override fun removeActiveAdmin(admin: ComponentName) {
      if (!isAdminActive(admin)) throw SecurityException("Admin $admin does not exist")
      super.removeActiveAdmin(admin)
    }
  }
}
