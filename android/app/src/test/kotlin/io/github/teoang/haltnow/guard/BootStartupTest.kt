package io.github.teoang.haltnow.guard

import android.content.ComponentName
import android.content.pm.PackageManager
import android.view.ViewGroup
import androidx.lifecycle.findViewTreeLifecycleOwner
import androidx.savedstate.findViewTreeSavedStateRegistryOwner
import io.github.teoang.haltnow.HaltNowApp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

/** Regression tests for boot-to-armed startup optimizations (Direct Boot & deferred Compose overlay). */
@RunWith(RobolectricTestRunner::class)
class BootStartupTest {

  @Test
  fun `guard services and boot receivers stay directBootAware in manifest`() {
    val ctx = RuntimeEnvironment.getApplication()
    val pm = ctx.packageManager
    val flags = PackageManager.MATCH_DIRECT_BOOT_AWARE or PackageManager.MATCH_DIRECT_BOOT_UNAWARE

    for (svc in listOf(GuardService::class.java, ProtectionService::class.java, NotificationGuard::class.java)) {
      val info = pm.getServiceInfo(ComponentName(ctx, svc), flags)
      assertTrue("${svc.simpleName} must be directBootAware", info.directBootAware)
    }
    for (rcv in listOf(EdgeReceiver::class.java, AdminReceiver::class.java, BootReceiver::class.java)) {
      val info = pm.getReceiverInfo(ComponentName(ctx, rcv), flags)
      assertTrue("${rcv.simpleName} must be directBootAware", info.directBootAware)
    }
  }

  @Test
  fun `OverlayHost parks lightweight FrameLayout and attaches ViewTree owners on root during warmUp`() {
    val service = Robolectric.setupService(GuardService::class.java)
    val host = OverlayHost(service)

    host.prepare()
    val root = requireNotNull(host.rootView)
    // No ComposeView yet during boot prepare().
    assertEquals(0, root.childCount)

    // Showing before warmUp immediately covers the screen without waiting for Compose.
    host.show { }
    assertTrue(host.isShown)
    host.hide()

    // warmUp mounts ComposeView and attaches Lifecycle/SavedState owners on the root FrameLayout
    // (WindowRecomposer looks them up on the window root view).
    host.warmUp({ })
    assertEquals(1, root.childCount)
    assertNotNull(root.findViewTreeLifecycleOwner())
    assertNotNull(root.findViewTreeSavedStateRegistryOwner())

    // A block during warm-up still fills the whole window.
    host.show { }
    assertEquals(ViewGroup.LayoutParams.MATCH_PARENT, root.getChildAt(0).layoutParams.width)
    assertEquals(ViewGroup.LayoutParams.MATCH_PARENT, root.getChildAt(0).layoutParams.height)

    host.destroy()
  }

  @Test
  fun `BootReceiver ignores unrelated actions`() {
    val app = RuntimeEnvironment.getApplication() as HaltNowApp
    // Must not throw on unexpected or missing actions.
    BootReceiver().onReceive(app, android.content.Intent("unrelated.action"))
  }
}
