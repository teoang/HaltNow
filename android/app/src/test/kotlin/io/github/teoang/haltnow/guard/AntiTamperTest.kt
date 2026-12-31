package io.github.teoang.haltnow.guard

import android.Manifest
import android.accessibilityservice.AccessibilityService
import android.content.Context
import android.os.SystemClock
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import androidx.test.core.app.ApplicationProvider
import io.github.teoang.haltnow.HaltNowApp
import io.github.teoang.haltnow.core.AppState
import io.github.teoang.haltnow.core.Banner
import io.github.teoang.haltnow.core.CriticalPoint
import io.github.teoang.haltnow.core.Settings
import io.github.teoang.haltnow.core.TamperDetector
import io.github.teoang.haltnow.update.SelfUpdate
import java.time.Duration
import java.util.concurrent.TimeUnit
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowChoreographer
import org.robolectric.shadows.ShadowLooper

/** [AntiTamper] from outside: system pages and events go in, covers, taps, Back and Home come out. */
@RunWith(RobolectricTestRunner::class)
@Config(shadows = [NodesById::class])
class AntiTamperTest {

  private lateinit var app: HaltNowApp
  private lateinit var service: GuardService
  private lateinit var guard: Guard
  private lateinit var anti: AntiTamper
  private val taps = ArrayList<String>()

  private val store by lazy {
    app.createDeviceProtectedStorageContext().getSharedPreferences("threat", Context.MODE_PRIVATE)
  }
  private val label get() = app.tamperVocab.label

  @Before fun setUp() {
    ShadowChoreographer.setPaused(true)
    ShadowChoreographer.setFrameDelay(Duration.ofMillis(16))
    app = ApplicationProvider.getApplicationContext()
    SystemClock.setCurrentTimeMillis(60_000)
    shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
    service = Robolectric.setupService(GuardService::class.java)
    guard = Guard(service)
    strict(true)
    // Shared by the whole process: other tests may have left some.
    CriticalPoint.entries.forEach { AntiTamper.allow(it, 0) }
    anti = AntiTamper(service, guard)
    anti.start()
    idle(0)
  }

  @After fun tearDown() {
    anti.stop()
    guard.stop()
    CriticalPoint.entries.forEach { AntiTamper.allow(it, 0) }
    SelfUpdate.end(app)
    app.repository.replace(AppState())
    idle(0)
  }

  private fun strict(on: Boolean) {
    app.repository.replace(AppState(settings = Settings(onboardingDone = true, preventBypasses = on)))
    idle(0)
  }

  private fun idle(ms: Long) = ShadowLooper.idleMainLooper(ms, TimeUnit.MILLISECONDS)

  private fun view(text: String, children: List<AccessibilityNodeInfo> = emptyList()) = AccessibilityNodeInfo().apply {
    this.text = text
    isClickable = true
    val shadow = shadowOf(this)
    shadow.setOnPerformActionListener { action, _ ->
      if (action == AccessibilityNodeInfo.ACTION_CLICK) taps += text
      true
    }
    children.forEach(shadow::addChild)
  }

  /** What the phone shows from now on, without any event. */
  private fun screen(pkg: String, vararg texts: String) {
    val root = AccessibilityNodeInfo().apply { packageName = pkg }
    texts.forEach { shadowOf(root).addChild(view(it)) }
    shadowOf(service).setWindows(listOf(AccessibilityWindowInfo().also { shadowOf(it).setRoot(root) }))
  }

  private fun event(pkg: String, type: Int = AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED, className: String? = null, title: String? = null) =
    anti.onEvent(
      AccessibilityEvent(type).apply {
        packageName = pkg
        if (className != null) this.className = className
        if (title != null) text.add(title)
      },
    )

  private fun appInfo() = screen(SETTINGS, label, "Force stop")
  private fun openAppInfo(): Boolean { appInfo(); return event(SETTINGS) }

  private val actions: List<Int> get() = shadowOf(service).globalActionsPerformed
  private val isCovered get() = guard.shownBanner == Banner.Protected
  /** The pages opened since the last time, in order: the last one is given first. */
  private fun started() = generateSequence { shadowOf(app).nextStartedActivity }.map { it.action }.toList().reversed()

  /** What is on disk, once the thread that writes is done. */
  private fun saved(expected: String?): String? {
    repeat(200) {
      if (store.getString("point", null) == expected) return expected
      Thread.sleep(5)
    }
    return store.getString("point", null)
  }

  // ---- Leaving a page ----

  @Test fun `a page that can turn HaltNow off is covered and left with Back`() {
    assertTrue(openAppInfo())
    assertTrue(isCovered)
    assertTrue(anti.isOpen)
    assertEquals(listOf(BACK), actions)
    assertEquals("CP06_APP_INFO", saved("CP06_APP_INFO"))
    assertEquals(SETTINGS, store.getString("pkg", null))
  }

  @Test fun `a harmless page is left alone`() {
    screen(SETTINGS, "Display", "Brightness")
    assertFalse(event(SETTINGS))
    idle(5_000)
    assertFalse(isCovered)
    assertTrue(actions.isEmpty())
  }

  @Test fun `Back is pressed again as long as the page is there, never twice in a moment`() {
    openAppInfo()
    event(SETTINGS)
    event(SETTINGS)
    assertEquals(listOf(BACK), actions)
    idle(349)
    assertEquals(listOf(BACK), actions)
    idle(1)
    assertEquals(listOf(BACK, BACK), actions)
    idle(3_500)
    assertEquals(12, actions.size)
    assertTrue(anti.isOpen)
  }

  @Test fun `once the page is gone Settings is restarted, then Home closes the threat`() {
    openAppInfo()
    started()
    screen(LAUNCHER)
    idle(350)
    assertEquals(listOf(android.provider.Settings.ACTION_ACCESSIBILITY_SETTINGS, android.provider.Settings.ACTION_SETTINGS), started())
    assertTrue(anti.isOpen)
    assertEquals(listOf(BACK), actions)
    idle(599)
    assertTrue(anti.isOpen)
    idle(1)
    assertFalse(anti.isOpen)
    assertEquals(listOf(BACK, HOME), actions)
    assertNull(saved(null))
    assertTrue("the banner stays until the user closes it", isCovered)
    idle(10_000)
    assertEquals(listOf(BACK, HOME), actions)
    assertTrue(started().isEmpty())
  }

  @Test fun `a page that is back after the restart is closed from scratch`() {
    openAppInfo()
    screen(LAUNCHER)
    idle(350)
    assertEquals(2, started().size)
    appInfo()
    idle(600)
    assertEquals(listOf(BACK, BACK), actions)
    screen(LAUNCHER)
    idle(350)
    assertEquals("Settings is restarted again", 2, started().size)
    idle(600)
    assertFalse(anti.isOpen)
  }

  @Test fun `a page outside Settings goes without restarting it`() {
    screen(INSTALLER, "Do you want to uninstall $label?")
    assertTrue(event(INSTALLER))
    assertEquals(listOf(BACK), actions)
    screen(LAUNCHER)
    idle(350)
    assertEquals(listOf(BACK, HOME), actions)
    assertTrue(started().isEmpty())
    assertFalse(anti.isOpen)
  }

  @Test fun `the first page counts when another one follows`() {
    screen(INSTALLER, "Do you want to uninstall $label?")
    event(INSTALLER)
    appInfo()
    idle(350)
    assertEquals("CP18_PACKAGE_INSTALLER", saved("CP18_PACKAGE_INSTALLER"))
    screen(LAUNCHER)
    idle(350)
    assertTrue(started().isEmpty())
    assertFalse(anti.isOpen)
  }

  // ---- When the screen is read ----

  @Test fun `a page that is filling in is read at most every 80 ms`() {
    screen(SETTINGS, label)
    event(SETTINGS)
    appInfo()
    assertFalse(event(SETTINGS, CONTENT))
    event(SETTINGS, CONTENT)
    idle(79)
    assertFalse(isCovered)
    idle(1)
    assertTrue(isCovered)
    assertEquals(listOf(BACK), actions)
  }

  @Test fun `a page that fills in later is read right away`() {
    screen(SETTINGS, label)
    event(SETTINGS)
    idle(80)
    appInfo()
    event(SETTINGS, CONTENT)
    idle(0)
    assertTrue(isCovered)
  }

  /** An app closing a page takes hundreds of ms to answer, and the banner is drawn only after that. */
  @Test fun `once covered no event makes it read the screen before the next look`() {
    openAppInfo()
    screen(LAUNCHER)
    for (type in listOf(AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED, AccessibilityEvent.TYPE_WINDOWS_CHANGED, CONTENT)) assertTrue(event(SETTINGS, type))
    idle(349)
    assertTrue("read too soon", started().isEmpty())
    idle(1)
    assertEquals(2, started().size)
  }

  @Test fun `a look that was on its way doesn't come right after the cover`() {
    screen(SETTINGS, label)
    event(SETTINGS)
    event(SETTINGS, CONTENT)
    openAppInfo()
    screen(LAUNCHER)
    idle(349)
    assertTrue("read too soon", started().isEmpty())
  }

  @Test fun `other apps are not looked at`() {
    appInfo()
    assertFalse(event("com.example.other"))
    assertFalse(isCovered)
  }

  @Test fun `with a page open events of any app are about it`() {
    openAppInfo()
    assertTrue(event("com.example.other"))
  }

  @Test fun `an event without an app says nothing`() {
    appInfo()
    assertFalse(anti.onEvent(AccessibilityEvent(AccessibilityEvent.TYPE_WINDOWS_CHANGED)))
    assertFalse(isCovered)
    anti.recheck()
    assertTrue(isCovered)
  }

  // ---- A page named by its event ----

  @Test fun `a page named by its event is covered and left with Home before it can be read`() {
    screen(LAUNCHER)
    assertTrue(event(SETTINGS, className = NOTIFICATIONS_PAGE, title = label))
    assertTrue(isCovered)
    assertTrue(anti.isOpen)
    assertEquals(listOf(HOME), actions)
    assertEquals("CP23_NOTIFICATION_SETTINGS", saved("CP23_NOTIFICATION_SETTINGS"))
    started()
    idle(349)
    assertTrue(started().isEmpty())
    idle(1)
    assertEquals(2, started().size)
    idle(600)
    assertFalse(anti.isOpen)
    assertEquals(listOf(HOME, HOME), actions)
  }

  /** Reading it takes hundreds of ms, with its switch in reach: the cover must never wait for that. */
  @Test fun `the Accessibility page is covered by its event alone, before anything is read`() {
    screen(LAUNCHER)
    assertTrue(event(SETTINGS, className = SUB_PAGE, title = label))
    assertTrue(isCovered)
    assertEquals(listOf(HOME), actions)
    assertEquals("CP31_ACCESSIBILITY_PAGE", saved("CP31_ACCESSIBILITY_PAGE"))
    idle(350)
    assertEquals("not left in Recents", 2, started().size)
    idle(600)
    assertFalse(anti.isOpen)
  }

  @Test fun `the page of another app named by its event is left alone`() {
    screen(LAUNCHER)
    assertFalse(event(SETTINGS, className = NOTIFICATIONS_PAGE, title = "Maps"))
    assertFalse(isCovered)
  }

  @Test fun `with its notifications off their page is free, also when the event names it`() {
    shadowOf(app).denyPermissions(Manifest.permission.POST_NOTIFICATIONS)
    screen(SETTINGS, "All $label notifications")
    assertFalse(event(SETTINGS, className = NOTIFICATIONS_PAGE, title = label))
    idle(2_000)
    assertFalse(isCovered)
    // Turned on right there: the user isn't thrown out.
    shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
    assertFalse(event(SETTINGS, className = NOTIFICATIONS_PAGE, title = label))
    assertFalse(event(SETTINGS))
    assertFalse(isCovered)
    // Out of the page, even in another app, it is protected again.
    screen("com.example.other")
    event("com.example.other")
    screen(SETTINGS, "All $label notifications")
    assertTrue(event(SETTINGS))
    assertTrue(isCovered)
  }

  // ---- Pages left open ----

  @Test fun `where HaltNow sends the user stays open for as long as it said`() {
    AntiTamper.allow(CriticalPoint.CP05_DEVICE_ADMIN, 60_000)
    screen(SETTINGS, label, "Deactivate this device admin app")
    assertFalse(event(SETTINGS))
    assertFalse(isCovered)
    AntiTamper.allow(CriticalPoint.CP05_DEVICE_ADMIN, 0)
    assertTrue(event(SETTINGS))
    assertTrue(isCovered)
  }

  @Test fun `any other page stays protected meanwhile`() {
    AntiTamper.allow(CriticalPoint.CP05_DEVICE_ADMIN, 60_000)
    assertTrue(openAppInfo())
  }

  @Test fun `the installer is free only while HaltNow updates itself`() {
    screen(INSTALLER, "Do you want to update $label?")
    SelfUpdate.begin(app, 1)
    assertFalse(event(INSTALLER))
    SelfUpdate.end(app)
    assertTrue(event(INSTALLER))
  }

  // ---- Only a piece of the page ----

  private fun card() = screen(SETTINGS, "Security and privacy", "App displays over other apps", label, "Dismiss")

  @Test fun `only the card about HaltNow is closed, and the page stays`() {
    card()
    assertFalse(event(SETTINGS))
    assertEquals(listOf("Dismiss"), taps)
    screen(SETTINGS, "Security and privacy")
    idle(5_000)
    assertFalse(isCovered)
    assertTrue(actions.isEmpty())
  }

  @Test fun `a card slow to go away is tapped again, and never covers its page`() {
    card()
    event(SETTINGS)
    event(SETTINGS)
    assertEquals("not twice in a moment", 1, taps.size)
    idle(4_000)
    assertTrue(taps.size > 5)
    assertFalse(isCovered)
    assertTrue(actions.isEmpty())
  }

  @Test fun `a card whose X comes later is closed then`() {
    screen(SETTINGS, "Security and privacy", "App displays over other apps", label)
    assertFalse(event(SETTINGS))
    assertFalse(isCovered)
    card()
    idle(400)
    assertEquals(listOf("Dismiss"), taps)
    assertTrue(actions.isEmpty())
  }

  // ---- Confirmations ----

  @Test fun `a confirmation is covered and cancelled, never left with Back`() {
    screen(TamperDetector.SYSTEM_UI, "Allow USB debugging?", "Cancel", "Allow")
    assertTrue(event(TamperDetector.SYSTEM_UI))
    assertTrue(isCovered)
    assertEquals(listOf("Cancel"), taps)
    assertTrue(actions.isEmpty())
    event(TamperDetector.SYSTEM_UI)
    assertEquals(1, taps.size)
    idle(350)
    assertEquals(2, taps.size)
    screen(LAUNCHER)
    idle(350)
    assertEquals(listOf(HOME), actions)
    assertFalse(anti.isOpen)
  }

  @Test fun `a confirmation without its button is looked at again`() {
    screen(TamperDetector.SYSTEM_UI, "Allow USB debugging?", "Allow")
    event(TamperDetector.SYSTEM_UI)
    assertTrue(isCovered)
    assertTrue(taps.isEmpty() && actions.isEmpty())
    screen(TamperDetector.SYSTEM_UI, "Allow USB debugging?", "Cancel")
    idle(350)
    assertEquals(listOf("Cancel"), taps)
  }

  // ---- Turning it on and off ----

  @Test fun `without Strict mode nothing is protected`() {
    strict(false)
    assertFalse(openAppInfo())
    anti.recheck()
    assertFalse(isCovered)
  }

  @Test fun `turning Strict mode off lets an open page be`() {
    openAppInfo()
    strict(false)
    idle(350)
    assertFalse(anti.isOpen)
    assertEquals(listOf(BACK), actions)
    assertNull(saved(null))
  }

  @Test fun `a page open when the phone was turned off is closed for good`() {
    store.edit().putString("point", "CP06_APP_INFO").putString("pkg", SETTINGS).commit()
    screen(LAUNCHER)
    started()
    anti.start()
    assertTrue(anti.isOpen)
    assertFalse(isCovered)
    idle(0)
    assertEquals(2, started().size)
    idle(600)
    assertFalse(anti.isOpen)
    assertEquals(listOf(HOME), actions)
  }

  @Test fun `a saved page this version doesn't know is ignored`() {
    store.edit().putString("point", "CP99_FUTURE").putString("pkg", SETTINGS).commit()
    anti.start()
    assertFalse(anti.isOpen)
    store.edit().clear().commit()
  }

  @Test fun `nothing is left to run once stopped`() {
    openAppInfo()
    anti.stop()
    idle(5_000)
    assertEquals(listOf(BACK), actions)
  }

  private companion object {
    const val SETTINGS = TamperDetector.SETTINGS
    const val INSTALLER = "com.google.android.packageinstaller"
    const val LAUNCHER = "com.example.launcher"
    const val NOTIFICATIONS_PAGE = "com.android.settings.Settings\$AppNotificationSettingsActivity"
    const val SUB_PAGE = "com.android.settings.SubSettings"
    const val CONTENT = AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED
    const val BACK = AccessibilityService.GLOBAL_ACTION_BACK
    const val HOME = AccessibilityService.GLOBAL_ACTION_HOME
  }
}
