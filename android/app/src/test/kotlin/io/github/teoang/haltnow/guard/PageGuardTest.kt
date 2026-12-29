package io.github.teoang.haltnow.guard

import android.os.SystemClock
import android.view.accessibility.AccessibilityNodeInfo
import androidx.test.core.app.ApplicationProvider
import io.github.teoang.haltnow.HaltNowApp
import io.github.teoang.haltnow.core.AppState
import io.github.teoang.haltnow.core.Profile
import io.github.teoang.haltnow.core.Settings
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(shadows = [NodesById::class])
class PageGuardTest {

  private val app = ApplicationProvider.getApplicationContext<HaltNowApp>()

  @After fun tearDown() = app.repository.replace(AppState())

  @Test fun `Firefox gets a new tab right after the phone is turned on too`() {
    app.repository.replace(
      AppState(
        settings = Settings(onboardingDone = true),
        profiles = listOf(Profile(id = "p", name = "Work", enabled = true, alwaysOn = true, sites = setOf("reddit.com"))),
      ),
    )
    val service = Robolectric.setupService(GuardService::class.java)
    var blocks = 0
    val pages = PageGuard(service, app, block = { _, _, _, _ -> blocks++ }, lookAgain = {})
    val root = AccessibilityNodeInfo().apply { packageName = FIREFOX }
    shadowOf(root).addChild(
      AccessibilityNodeInfo().apply {
        viewIdResourceName = "ADDRESSBAR_URL_BOX"
        contentDescription = " reddit.com. Search or enter address"
      },
    )
    SystemClock.setCurrentTimeMillis(3_000)
    assertTrue(SystemClock.elapsedRealtime() < 10_000)

    pages.check(FIREFOX, root)

    assertEquals(1, blocks)
    assertEquals("org.mozilla.fenix.OPEN_TAB", shadowOf(app).nextStartedActivity?.action)
    assertEquals(emptyList<Int>(), shadowOf(service).globalActionsPerformed)
  }

  private companion object {
    const val FIREFOX = "org.mozilla.firefox"
  }
}
