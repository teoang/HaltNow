package io.github.teoang.haltnow.guard

import android.Manifest
import android.os.Looper
import android.os.SystemClock
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import androidx.test.core.app.ApplicationProvider
import io.github.teoang.haltnow.HaltNowApp
import io.github.teoang.haltnow.core.AppState
import io.github.teoang.haltnow.core.CriticalPoint
import io.github.teoang.haltnow.core.Settings
import io.github.teoang.haltnow.core.TamperDetector
import java.time.Duration
import java.util.concurrent.TimeUnit
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.annotation.RealObject
import org.robolectric.shadow.api.Shadow
import org.robolectric.shadows.ShadowAccessibilityNodeInfo
import org.robolectric.shadows.ShadowAccessibilityRecord
import org.robolectric.shadows.ShadowChoreographer
import org.robolectric.util.ReflectionHelpers

/** Events come as Android sends them, on the executor it asked for. The main thread is busy until [main]. */
@RunWith(RobolectricTestRunner::class)
@Config(shadows = [NodesByText::class])
class EarlyCoverTest {

  private lateinit var app: HaltNowApp
  private lateinit var service: GuardService
  private val executor by lazy { service.mainExecutor }
  private val early get() = requireNotNull(service.early)
  private val label get() = app.tamperVocab.label

  @Before fun setUp() {
    ShadowChoreographer.setPaused(true)
    ShadowChoreographer.setFrameDelay(Duration.ofMillis(16))
    app = ApplicationProvider.getApplicationContext()
    SystemClock.setCurrentTimeMillis(60_000)
    shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
    CriticalPoint.entries.forEach { AntiTamper.allow(it, 0) }
    strict(true)
    service = Robolectric.setupService(GuardService::class.java)
    executor.execute { ReflectionHelpers.callInstanceMethod<Unit>(service, "onServiceConnected") }
    cover()
    main(3_000)
    cover()
  }

  @After fun tearDown() {
    service.onUnbind(null)
    app.repository.replace(AppState())
    main(0)
  }

  private fun strict(on: Boolean) {
    app.repository.replace(AppState(settings = Settings(onboardingDone = true, preventBypasses = on)))
    main(0)
  }

  private fun cover() = shadowOf(early.looper).idle()
  private fun main(ms: Long) = shadowOf(Looper.getMainLooper()).idleFor(ms, TimeUnit.MILLISECONDS)

  private fun event(type: Int, window: Int, title: String? = null, page: List<String>? = null) {
    val e = AccessibilityEvent(type).apply {
      packageName = TamperDetector.SETTINGS
      className = "com.android.settings.SubSettings"
      eventTime = SystemClock.uptimeMillis()
      title?.let(text::add)
    }
    val shadow = Shadow.extract<ShadowAccessibilityRecord>(e)
    shadow.setWindowId(window)
    if (page != null) {
      val root = AccessibilityNodeInfo()
      page.forEach { shadowOf(root).addChild(AccessibilityNodeInfo().apply { text = it }) }
      shadow.setSourceNode(root)
    }
    executor.execute { service.onAccessibilityEvent(e) }
    cover()
  }

  private fun title(window: Int, title: String) = event(AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED, window, title)
  private fun content(window: Int, vararg page: String) = event(AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED, window, page = page.toList())

  @Test fun `a page named by its event is covered while the main thread is busy`() {
    assertNotSame(Looper.getMainLooper(), early.looper)
    title(7, label)
    assertTrue(early.isClosed)
    main(0)
    assertTrue("the banner is over it", service.running().isCovered)
  }

  @Test fun `a page is covered from its first event, before Android names it`() {
    content(7, label, "Force stop")
    assertTrue(early.isClosed)
  }

  @Test fun `pages that can't harm HaltNow are left alone`() {
    content(7, "Calculator", "Force stop")
    content(8, "App displays over other apps", label)
    title(9, "Calculator")
    assertFalse(early.isClosed)
  }

  @Test fun `without Strict mode nothing is covered`() {
    strict(false)
    content(7, label, "Force stop")
    title(7, label)
    assertFalse(early.isClosed)
  }

  @Test fun `the cover never stays without a banner`() {
    content(7, label, "Force stop")
    assertTrue(early.isClosed)
    // Strict mode finds nothing on screen.
    main(1_000)
    cover()
    assertFalse(early.isClosed)
  }

  private fun GuardService.running() = ReflectionHelpers.getField<Guard>(this, "guard")
}

/** Robolectric doesn't look for a text. */
@Implements(AccessibilityNodeInfo::class)
class NodesByText : ShadowAccessibilityNodeInfo() {
  @RealObject private lateinit var node: AccessibilityNodeInfo

  @Implementation
  fun findAccessibilityNodeInfosByText(text: String): List<AccessibilityNodeInfo> =
    (0 until node.childCount).mapNotNull(node::getChild).filter { it.text?.contains(text) == true }
}
