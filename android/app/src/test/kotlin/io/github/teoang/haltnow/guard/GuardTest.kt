package io.github.teoang.haltnow.guard

import android.accessibilityservice.AccessibilityService
import android.app.ActivityManager
import android.app.KeyguardManager
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Rect
import android.net.Uri
import android.os.PowerManager
import android.os.SystemClock
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import androidx.test.core.app.ApplicationProvider
import io.github.teoang.haltnow.HaltNowApp
import io.github.teoang.haltnow.R
import io.github.teoang.haltnow.core.AppRule
import io.github.teoang.haltnow.core.AppState
import io.github.teoang.haltnow.core.Banner
import io.github.teoang.haltnow.core.BlockReason
import io.github.teoang.haltnow.core.Profile
import io.github.teoang.haltnow.core.ProfileOptions
import io.github.teoang.haltnow.core.Settings
import io.github.teoang.haltnow.core.UsageLedger
import io.github.teoang.haltnow.core.sections.SectionCatalog
import io.github.teoang.haltnow.core.sections.SectionRule
import io.github.teoang.haltnow.guard.sections.YouTubeSections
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
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.annotation.RealObject
import org.robolectric.shadow.api.Shadow
import org.robolectric.shadows.ShadowAccessibilityNodeInfo
import org.robolectric.shadows.ShadowAccessibilityRecord
import org.robolectric.shadows.ShadowChoreographer
import org.robolectric.shadows.ShadowLooper
import org.robolectric.shadows.ShadowUsageStatsManager
import android.media.AudioManager

/** [Guard] from outside: windows and events go in, covers and Home or Back come out. */
@RunWith(RobolectricTestRunner::class)
@Config(shadows = [NodesById::class])
class GuardTest {

  private lateinit var app: HaltNowApp
  private lateinit var service: GuardService
  private lateinit var guard: Guard
  private var nextWindow = 1

  @Before fun setUp() {
    // Frames follow the clock of the test: a cover that is animated would never let it be idle.
    ShadowChoreographer.setPaused(true)
    ShadowChoreographer.setFrameDelay(Duration.ofMillis(16))
    app = ApplicationProvider.getApplicationContext()
    // Not just turned on: some waits are counted from the last time something was done.
    SystemClock.setCurrentTimeMillis(60_000)
    app.clock = { NOON + SystemClock.elapsedRealtime() }
    shadowOf(app.getSystemService(PowerManager::class.java)).setIsInteractive(true)
    service = Robolectric.setupService(GuardService::class.java)
    guard = Guard(service)
    app.repository.updateUsage { UsageLedger() }
    rules()
    guard.start()
    idle(3_000)
  }

  @After fun tearDown() {
    guard.stop()
    app.repository.replace(AppState())
    idle(0)
  }

  private fun rules(vararg apps: Pair<String, AppRule> = arrayOf(BLOCKED to AppRule.BLOCKED), edit: (Profile) -> Profile = { it }) {
    val p = Profile(id = "p", name = "Work", enabled = true, alwaysOn = true, appRules = mapOf(*apps))
    app.repository.replace(AppState(settings = Settings(onboardingDone = true), profiles = listOf(edit(p))))
    idle(0)
  }

  private fun idle(ms: Long) = ShadowLooper.idleMainLooper(ms, TimeUnit.MILLISECONDS)

  private class Win(val pkg: String, val focused: Boolean = true, val pip: Boolean = false, val onDismiss: () -> Unit = {}, val views: List<AccessibilityNodeInfo> = emptyList(), val type: Int = AccessibilityWindowInfo.TYPE_APPLICATION, val isRead: Boolean = true, val bounds: Rect = Rect())

  /** Puts these windows on screen, topmost first, without any event. */
  private fun screen(vararg wins: Win, divider: Boolean = false) {
    val all = wins.map { w ->
      val root = AccessibilityNodeInfo().apply { packageName = w.pkg }
      shadowOf(root).setOnPerformActionListener { action, _ ->
        if (action == AccessibilityNodeInfo.ACTION_DISMISS) w.onDismiss()
        true
      }
      w.views.forEach(shadowOf(root)::addChild)
      AccessibilityWindowInfo().also {
        shadowOf(it).apply {
          setId(nextWindow++)
          setType(w.type)
          setRoot(root.takeIf { w.isRead })
          setFocused(w.focused)
          setPictureInPicture(w.pip)
          setBoundsInScreen(w.bounds)
        }
      }
    } + if (divider) listOf(AccessibilityWindowInfo().also { shadowOf(it).setType(AccessibilityWindowInfo.TYPE_SPLIT_SCREEN_DIVIDER) }) else emptyList()
    shadowOf(service).setWindows(all)
  }

  private fun screen(pkg: String) = screen(Win(pkg))

  /** An activity of [pkg] comes up: by default its window isn't listed yet. */
  private fun named(pkg: String, windowId: Int = 9_999) {
    val e = AccessibilityEvent(AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED).apply { packageName = pkg }
    Shadow.extract<ShadowAccessibilityRecord>(e).setWindowId(windowId)
    guard.onEvent(e)
  }

  private fun windowsChanged() = guard.onEvent(AccessibilityEvent(AccessibilityEvent.TYPE_WINDOWS_CHANGED))

  private fun show(pkg: String) { screen(pkg); windowsChanged() }

  private val actions: List<Int> get() = shadowOf(service).globalActionsPerformed
  private val blocked get() = guard.shownBanner as? Banner.Blocked
  private fun locked(on: Boolean) = shadowOf(app.getSystemService(KeyguardManager::class.java)).setKeyguardLocked(on)
  private fun pinned(on: Boolean) = shadowOf(app.getSystemService(ActivityManager::class.java))
    .setLockTaskModeState(if (on) ActivityManager.LOCK_TASK_MODE_PINNED else ActivityManager.LOCK_TASK_MODE_NONE)

  // ---- Blocked apps ----

  @Test fun `a blocked app is covered on the event that names it, before its window is listed`() {
    screen(HOME)
    named(BLOCKED)
    assertEquals(BlockReason.Kind.LISTED_APP, blocked?.reason?.kind)
    assertEquals(listOf(AccessibilityService.GLOBAL_ACTION_HOME), actions)
  }

  @Test fun `an allowed app is left alone`() {
    show(ALLOWED)
    named(ALLOWED)
    assertFalse(guard.isCovered)
    assertEquals(emptyList<Int>(), actions)
  }

  @Test fun `Home is asked once in 400 ms, however many events come`() {
    show(BLOCKED)
    repeat(5) { windowsChanged() }
    assertEquals(1, actions.size)
    idle(400)
    windowsChanged()
    assertEquals(2, actions.size)
  }

  @Test fun `a rule that starts blocks the app in use`() {
    show(ALLOWED)
    rules(ALLOWED to AppRule.BLOCKED)
    assertEquals(ALLOWED, blocked?.what)
  }

  @Test fun `an unfocused blocked app in split screen is covered too`() {
    screen(Win(ALLOWED), Win(BLOCKED, focused = false), divider = true)
    windowsChanged()
    assertEquals(BLOCKED, blocked?.what)
  }

  @Test fun `a blocked picture in picture window is dismissed, as Home leaves it there`() {
    var dismissed = 0
    screen(Win(ALLOWED), Win(BLOCKED, focused = false, pip = true, onDismiss = { dismissed++ }))
    windowsChanged()
    assertEquals(1, dismissed)
    assertEquals(BLOCKED, blocked?.what)
  }

  // ---- Lock screen ----

  @Test fun `locked, an app that only sends events isn't in use`() {
    locked(true)
    screen()
    named(BLOCKED)
    assertFalse(guard.isCovered)
  }

  @Test fun `locked, an app on top is closed with Back`() {
    locked(true)
    show(BLOCKED)
    assertEquals(BLOCKED, blocked?.what)
    assertEquals(listOf(AccessibilityService.GLOBAL_ACTION_BACK), actions)
  }

  private fun screenOff() {
    shadowOf(app.getSystemService(PowerManager::class.java)).setIsInteractive(false)
    app.sendBroadcast(Intent(Intent.ACTION_SCREEN_OFF))
    idle(0)
  }

  @Test fun `turning the screen off takes the banner away, unless the app is still there`() {
    show(BLOCKED)
    screen(HOME)
    screenOff()
    idle(150)
    assertFalse(guard.isCovered)

    idle(5_000)
    show(BLOCKED)
    screenOff()
    idle(150)
    assertEquals(BLOCKED, blocked?.what)
  }

  @Test fun `the banner of a protected screen leaves the lock screen only once that is closed`() {
    val state = app.repository.state.value
    app.repository.replace(state.copy(settings = state.settings.copy(preventBypasses = true)))
    idle(0)
    val page = listOf(service.getString(R.string.app_name), "Force stop").map { AccessibilityNodeInfo().apply { text = it } }
    screen(Win(SETTINGS, views = page))
    named(SETTINGS)
    assertEquals(Banner.Protected, guard.shownBanner)
    locked(true)
    screenOff()
    idle(3_000)
    assertEquals("still open", Banner.Protected, guard.shownBanner)
    screen(HOME)
    idle(3_000)
    assertFalse(guard.anti.isOpen)
    assertFalse(guard.isCovered)
    // The last one started comes first.
    assertTrue("nothing of Settings in front after unlocking", shadowOf(app).nextStartedActivity.hasCategory(Intent.CATEGORY_HOME))
  }

  // ---- Closing the banner ----

  @Test fun `the banner goes away once closed, and comes back if the app is still there`() {
    show(BLOCKED)
    screen(HOME)
    guard.closeBanner()
    assertFalse(guard.isCovered)
    idle(150)
    assertFalse(guard.isCovered)

    idle(5_000)
    show(BLOCKED)
    guard.closeBanner()
    assertFalse(guard.isCovered)
    idle(150)
    assertEquals(BLOCKED, blocked?.what)
  }

  @Test fun `a late event of the app sent away doesn't bring the banner back`() {
    show(BLOCKED)
    screen(HOME)
    windowsChanged()
    guard.closeBanner()
    idle(2_000)
    named(BLOCKED)
    assertFalse("another app is in front", guard.isCovered)
    idle(1_500)
    named(BLOCKED)
    assertTrue("opened again", guard.isCovered)
  }

  @Test fun `a late event behind the banner doesn't ask Home again, the app coming back does`() {
    show(BLOCKED)
    show(HOME)
    idle(500)
    named(BLOCKED)
    assertEquals(1, actions.size)
    show(BLOCKED)
    assertEquals(2, actions.size)
    assertEquals(BLOCKED, blocked?.what)
  }

  @Test fun `an app slow to start is sent away again once its window is there`() {
    show(HOME)
    named(BLOCKED)
    assertEquals(1, actions.size)
    idle(600)
    named(BLOCKED)
    show(BLOCKED)
    assertEquals(2, actions.size)
    idle(500)
    windowsChanged()
    assertEquals("Home didn't work", 3, actions.size)
  }

  // ---- Pinned apps ----

  @Test fun `a pinned app stays covered until the pin ends, then goes Home`() {
    pinned(true)
    show(BLOCKED)
    assertEquals(true, blocked?.pinned)
    assertEquals("Home can't work", emptyList<Int>(), actions)
    guard.closeBanner()
    assertTrue(guard.isCovered)
    idle(500)
    assertEquals(true, blocked?.pinned)
    pinned(false)
    idle(500)
    assertEquals(false, blocked?.pinned)
    assertEquals(listOf(AccessibilityService.GLOBAL_ACTION_HOME), actions)
  }

  // ---- Protected screens ----

  @Test fun `a protected screen takes the place of a block, and closes when nothing is open behind it`() {
    show(BLOCKED)
    guard.showProtected()
    assertEquals(Banner.Protected, guard.shownBanner)
    screen(HOME)
    guard.closeBanner()
    assertFalse(guard.isCovered)
  }

  @Test fun `an app blocked over a protected screen never takes its banner`() {
    val state = app.repository.state.value
    app.repository.replace(state.copy(settings = state.settings.copy(preventBypasses = true)))
    idle(0)
    val page = listOf(service.getString(R.string.app_name), "Force stop").map { AccessibilityNodeInfo().apply { text = it } }
    screen(Win(SETTINGS, views = page))
    windowsChanged()
    named(SETTINGS)
    assertTrue(guard.anti.isOpen)
    val before = actions.size
    // The assistant comes up over the page, and a timer sees it before the next event.
    screen(Win(BLOCKED), Win(SETTINGS, focused = false, views = page))
    guard.evaluate()
    assertEquals(Banner.Protected, guard.shownBanner)
    assertEquals("only Strict mode acts", before, actions.size)
    guard.closeBanner()
    assertEquals("OK does nothing while the page is open", Banner.Protected, guard.shownBanner)
    screen(BLOCKED)
    idle(2_000)
    assertFalse(guard.anti.isOpen)
    guard.evaluate()
    assertEquals(Banner.Protected, guard.shownBanner)
    assertEquals(AccessibilityService.GLOBAL_ACTION_HOME, actions.last())
    guard.closeBanner()
    idle(150)
    assertEquals("still in front", BLOCKED, blocked?.what)
  }

  // ---- Before opening ----

  private val asks = AppRule.limited(30, null).copy(pauseSeconds = 10)
  private val waits get() = app.repository.usage.value.waits

  @Test fun `an app with a pause is covered, and used once opened`() {
    rules(ALLOWED to asks)
    show(ALLOWED)
    assertEquals(ALLOWED, guard.shownWait)
    assertNull(guard.shownBanner)
    assertEquals(null, waits.single().end)
    guard.chooseOpen(null)
    assertFalse(guard.isCovered)
    assertTrue(waits.single().opened)
    idle(1_000)
    windowsChanged()
    assertFalse("it was opened already", guard.isCovered)
    assertEquals(emptyList<Int>(), actions)
  }

  @Test fun `coming back within a minute is the same use, later it asks again`() {
    rules(ALLOWED to asks)
    show(ALLOWED)
    guard.chooseOpen(null)
    idle(1_000)
    show(HOME)
    idle(59_000)
    show(ALLOWED)
    assertFalse(guard.isCovered)
    show(HOME)
    idle(61_000)
    show(ALLOWED)
    assertEquals(ALLOWED, guard.shownWait)
  }

  @Test fun `giving up goes Home behind a goodbye`() {
    rules(ALLOWED to asks)
    show(ALLOWED)
    guard.chooseRefuse()
    assertEquals(listOf(AccessibilityService.GLOBAL_ACTION_HOME), actions)
    assertFalse(waits.single().opened)
    assertTrue(waits.single().end != null)
    screen(HOME)
    idle(900)
    windowsChanged()
    assertTrue("the goodbye stays", guard.isCovered)
    idle(200)
    assertFalse(guard.isCovered)
  }

  @Test fun `leaving the app ends the wait, but not before its window had time to come up`() {
    rules(ALLOWED to asks)
    screen(HOME)
    named(ALLOWED)
    assertEquals(ALLOWED, guard.shownWait)
    windowsChanged()
    assertTrue(guard.isCovered)
    idle(1_000)
    assertFalse(guard.isCovered)
    assertFalse(waits.single().opened)
  }

  @Test fun `turning the screen off ends the wait`() {
    rules(ALLOWED to asks)
    show(ALLOWED)
    app.sendBroadcast(Intent(Intent.ACTION_SCREEN_OFF))
    idle(0)
    assertFalse(guard.isCovered)
    assertTrue(waits.all { it.end != null && !it.opened })
  }

  @Test fun `a block that starts during the wait takes its place`() {
    rules(ALLOWED to asks)
    show(ALLOWED)
    rules(ALLOWED to AppRule.BLOCKED)
    assertNull(guard.shownWait)
    assertEquals(ALLOWED, blocked?.what)
    assertTrue(waits.single().end != null)
  }

  @Test fun `behind a dialog of another app nothing is asked, in split screen it is`() {
    rules(ALLOWED to asks)
    screen(Win(OTHER), Win(ALLOWED, focused = false))
    windowsChanged()
    assertFalse(guard.isCovered)
    screen(Win(OTHER), Win(ALLOWED, focused = false), divider = true)
    windowsChanged()
    assertEquals(ALLOWED, guard.shownWait)
  }

  // ---- Windows ----

  @Test fun `an overlay of a blocked app isn't the app`() {
    screen(Win(ALLOWED), Win(BLOCKED, focused = false, type = AccessibilityWindowInfo.TYPE_ACCESSIBILITY_OVERLAY))
    windowsChanged()
    assertFalse(guard.isCovered)
  }

  @Test fun `the app in front is the focused one, not the topmost`() {
    rules(ALLOWED to AppRule.limited(30, null).copy(pauseSeconds = 10))
    screen(Win(OTHER, focused = false), Win(ALLOWED))
    windowsChanged()
    assertEquals(ALLOWED, guard.shownWait)
  }

  @Test fun `a window without content yet is looked at again, without any event`() {
    screen(Win(BLOCKED, isRead = false))
    windowsChanged()
    assertFalse(guard.isCovered)
    screen(BLOCKED)
    idle(20)
    assertTrue(guard.isCovered)
  }

  @Test fun `a window not known yet doesn't end the wait of the app covered`() {
    rules(ALLOWED to AppRule.limited(30, null).copy(pauseSeconds = 10))
    show(ALLOWED)
    idle(5_000)
    screen(Win(OTHER), Win(ALLOWED, focused = false, isRead = false))
    windowsChanged()
    assertEquals(ALLOWED, guard.shownWait)
    show(OTHER)
    assertEquals(null, guard.shownWait)
  }

  // ---- Time ----

  private fun used(pkg: String, resumed: Boolean) =
    used(pkg, if (resumed) UsageEvents.Event.ACTIVITY_RESUMED else UsageEvents.Event.ACTIVITY_STOPPED)

  private fun used(pkg: String, event: Int) {
    val e = ShadowUsageStatsManager.EventBuilder.buildEvent().setPackage(pkg).setClass("$pkg.Main").setTimeStamp(app.repository.now())
      .setEventType(event).build()
    shadowOf(app.getSystemService(UsageStatsManager::class.java)).addEvent(e)
  }

  @Test fun `an app in use is blocked when its time runs out, without any event`() {
    rules(ALLOWED to AppRule.limited(2, null))
    used(ALLOWED, resumed = true)
    show(ALLOWED)
    idle(115_000)
    assertFalse(guard.isCovered)
    idle(10_000)
    assertEquals(BlockReason.Kind.LIMIT_APP_TIME, blocked?.reason?.kind)
    assertEquals(listOf(AccessibilityService.GLOBAL_ACTION_HOME), actions)
  }

  @Test fun `a new limit doesn't count the time used before it`() {
    rules(ALLOWED to AppRule.ALLOWED)
    used(ALLOWED, resumed = true)
    show(ALLOWED)
    idle(300_000)
    rules(ALLOWED to AppRule.limited(2, null))
    idle(100_000)
    assertFalse(guard.isCovered)
    idle(30_000)
    assertEquals(BlockReason.Kind.LIMIT_APP_TIME, blocked?.reason?.kind)
  }

  @Test fun `opening an app while it's blocked doesn't use up its opens`() {
    val blocks = Profile(id = "blocks", name = "Work", enabled = true, alwaysOn = true, appRules = mapOf(ALLOWED to AppRule.BLOCKED))
    val limits = blocks.copy(id = "limits", appRules = mapOf(ALLOWED to AppRule.limited(null, 1)))
    fun rules(vararg p: Profile) {
      app.repository.replace(AppState(settings = Settings(onboardingDone = true), profiles = p.toList()))
      idle(0)
    }
    fun open() { used(HOME, resumed = false); used(ALLOWED, resumed = true); show(ALLOWED) }
    fun leave() { used(ALLOWED, resumed = false); used(HOME, resumed = true); show(HOME); guard.closeBanner() }
    rules(blocks, limits)
    repeat(3) {
      open()
      assertEquals(BlockReason.Kind.LISTED_APP, blocked?.reason?.kind)
      idle(300)
      leave()
      idle(60_000)
    }
    rules(limits)
    open()
    assertFalse("its only open is still there", guard.isCovered)
    idle(60_000)
    assertFalse(guard.isCovered)
    leave()
    idle(60_000)
    open()
    assertEquals(BlockReason.Kind.LIMIT_APP_OPENS, blocked?.reason?.kind)
  }

  @Test fun `a small window counts until it's gone, even if Android never says so`() {
    rules(ALLOWED to AppRule.limited(30, null))
    used(ALLOWED, resumed = true)
    show(ALLOWED)
    idle(60_000)
    used(ALLOWED, UsageEvents.Event.ACTIVITY_PAUSED)
    screen(Win(HOME), Win(ALLOWED, focused = false, pip = true))
    windowsChanged()
    idle(60_000)
    show(HOME)
    idle(60_000)
    show(OTHER)
    assertEquals(120L, app.repository.usage.value.byProfile["p"]?.msByApp?.get(ALLOWED)?.div(1000))
  }

  /** Statistics are read off the main thread. */
  private fun awaitPills(vararg texts: String) {
    val until = System.nanoTime() + 5_000_000_000
    while (pills != texts.toList() && System.nanoTime() < until) { Thread.sleep(5); idle(0) }
    assertEquals(texts.toList(), pills)
  }

  private val pills get() = guard.shownPills.map { it.text }

  @Test fun `in split screen and in a small window each app has its own pill`() {
    rules(ALLOWED to AppRule.limited(1, null))
    app.repository.replace(app.repository.state.value.let { it.copy(settings = it.settings.copy(usedPill = true)) })
    used(ALLOWED, resumed = true)
    used(OTHER, resumed = true)
    screen(Win(ALLOWED, bounds = Rect(0, 0, 1000, 990)), Win(OTHER, focused = false, bounds = Rect(0, 1010, 1000, 2000)), divider = true)
    windowsChanged()
    awaitPills("60 s left", "< 1 m today")
    val small = Win(ALLOWED, focused = false, pip = true, bounds = Rect(600, 1500, 900, 1700))
    screen(Win(OTHER, bounds = Rect(0, 0, 1000, 2000)), small)
    windowsChanged()
    awaitPills("< 1 m today", "60 s left")
    assertEquals(listOf(false, true), guard.shownPills.map { it.spot.small })
    screen(Win(HOME, bounds = Rect(0, 0, 1000, 2000)), small)
    windowsChanged()
    awaitPills("60 s left")
    idle(65_000)
    assertEquals(BlockReason.Kind.LIMIT_APP_TIME, blocked?.reason?.kind)
    awaitPills()
  }

  @Test fun `the time used pill shows today's time without any limit, but not for apps left out`() {
    used(ALLOWED, resumed = true)
    show(ALLOWED)
    idle(180_000)
    used(ALLOWED, resumed = false)
    show(HOME)
    val pill = Settings(onboardingDone = true, usedPill = true)
    app.repository.replace(AppState(settings = pill))
    idle(0)
    assertEquals("never on Home", emptyList<String>(), pills)
    used(ALLOWED, resumed = true)
    show(ALLOWED)
    awaitPills("3 m today")
    idle(60_000)
    awaitPills("4 m today")
    used(ALLOWED, resumed = false)
    used(OTHER, resumed = true)
    show(OTHER)
    assertEquals("not the time of the app before", emptyList<String>(), pills)
    awaitPills("< 1 m today")
    show(HOME)
    assertEquals(emptyList<String>(), pills)
    app.repository.replace(AppState(settings = pill.copy(excludedFromScreenTime = setOf(ALLOWED))))
    used(OTHER, resumed = false)
    used(ALLOWED, resumed = true)
    show(ALLOWED)
    repeat(20) { Thread.sleep(10); idle(0) }
    assertEquals(emptyList<String>(), pills)
  }

  @Test fun `the time chosen starts a break when it is over, and after it the app asks again`() {
    startBreak()
    assertEquals(BlockReason.Kind.BREAK, blocked?.reason?.kind)
    used(ALLOWED, resumed = false)
    screen(HOME)
    guard.closeBanner()
    assertFalse(app.repository.usage.value.sessions.isEmpty())
    idle(61_000)
    assertTrue("the break ends on time, with nothing happening", app.repository.usage.value.sessions.isEmpty())
    show(ALLOWED)
    assertEquals(ALLOWED, guard.shownWait)
  }

  // ---- While in use ----

  private fun checksIn() = rules(ALLOWED to AppRule.limited(60, null)) { it.copy(checkInMinutes = 5) }

  @Test fun `after a while in an app it asks, and done goes Home`() {
    checksIn()
    show(ALLOWED)
    idle(4 * 60_000)
    assertFalse(guard.isCovered)
    idle(61_000)
    assertEquals(ALLOWED, guard.shownCheckIn)
    guard.closeBanner()
    assertEquals("only an answer closes it", ALLOWED, guard.shownCheckIn)
    guard.chooseDone()
    assertEquals(listOf(AccessibilityService.GLOBAL_ACTION_HOME), actions)
    screen(HOME)
    idle(1_500)
    assertFalse(guard.isCovered)
  }

  @Test fun `keep going gives the app back, and the screen off takes the question away`() {
    checksIn()
    show(ALLOWED)
    idle(5 * 60_000 + 1_000)
    guard.chooseKeepGoing()
    assertFalse(guard.isCovered)
    idle(19 * 60_000)
    assertFalse(guard.isCovered)
    idle(2 * 60_000)
    assertEquals(ALLOWED, guard.shownCheckIn)
    assertEquals(emptyList<Int>(), actions)
    screenOff()
    assertFalse(guard.isCovered)
  }

  @Test fun `it waits for a call to end, and closes only a small window`() {
    checksIn()
    val audio = app.getSystemService(AudioManager::class.java)
    audio.mode = AudioManager.MODE_IN_COMMUNICATION
    var closed = false
    screen(Win(HOME), Win(ALLOWED, focused = false, pip = true, onDismiss = { closed = true }))
    windowsChanged()
    idle(6 * 60_000)
    assertFalse(guard.isCovered)
    audio.mode = AudioManager.MODE_NORMAL
    idle(11_000)
    assertEquals(ALLOWED, guard.shownCheckIn)
    guard.chooseDone()
    assertTrue(closed)
    assertEquals(emptyList<Int>(), actions)
  }

  /** One minute chosen and used up, with a break of a minute after it. */
  private fun startBreak() {
    rules(ALLOWED to AppRule.limited(30, null).copy(breakMinutes = 1, stayMinutes = listOf(1, 2, 3)))
    used(ALLOWED, resumed = true)
    show(ALLOWED)
    guard.chooseOpen(1)
    assertFalse(guard.isCovered)
    idle(65_000)
  }

  // ---- Background playback ----

  private val msUsed get() = app.repository.usage.value.byProfile["p"]?.msByApp?.get(ALLOWED) ?: 0L

  private fun plays(vararg pkgs: String) {
    app.playing.value = pkgs.toSet()
    idle(0)
  }

  @Test fun `what an app plays in the background uses up its time, without any event`() {
    rules(ALLOWED to AppRule.limited(2, null).copy(countPlayback = true))
    show(HOME)
    plays(ALLOWED)
    idle(125_000)
    assertTrue("counted $msUsed ms", msUsed >= 120_000)
    assertFalse("nothing to cover on Home", guard.isCovered)
    show(ALLOWED)
    assertEquals(BlockReason.Kind.LIMIT_APP_TIME, blocked?.reason?.kind)
  }

  @Test fun `playback counts only until it stops`() {
    rules(ALLOWED to AppRule.limited(2, null).copy(countPlayback = true))
    show(HOME)
    plays(ALLOWED)
    idle(60_000)
    plays()
    idle(300_000)
    show(ALLOWED)
    assertFalse(guard.isCovered)
    assertEquals(60L, msUsed / 1000)
  }

  // ---- New apps ----

  private val newAppRule get() = app.repository.state.value.profile("p")?.appRules?.get(NEW)

  private fun blockNewApps() = rules { it.copy(options = ProfileOptions(blockNewApps = true)) }

  /** Puts [NEW] on the phone, with an icon in the launcher. */
  private fun install() {
    val activity = ComponentName(NEW, "$NEW.Main")
    shadowOf(app.packageManager).apply {
      addActivityIfNotPresent(activity)
      addIntentFilterForActivity(activity, IntentFilter(Intent.ACTION_MAIN).apply { addCategory(Intent.CATEGORY_LAUNCHER) })
    }
  }

  private fun packageAdded(isUpdate: Boolean) {
    app.sendBroadcast(Intent(Intent.ACTION_PACKAGE_ADDED, Uri.parse("package:$NEW")).putExtra(Intent.EXTRA_REPLACING, isUpdate))
    idle(0)
  }

  /** Apps are read off the main thread. */
  private fun await(what: String, isDone: () -> Boolean) {
    val until = System.nanoTime() + 5_000_000_000
    while (!isDone() && System.nanoTime() < until) { Thread.sleep(5); idle(0) }
    assertTrue(what, isDone())
  }

  @Test fun `an app is blocked once installed, but not when it's only updated`() {
    blockNewApps()
    install()
    packageAdded(isUpdate = true)
    // Saved last, after new apps are blocked.
    val saved = app.createDeviceProtectedStorageContext().getSharedPreferences("packages", Context.MODE_PRIVATE)
    await("the apps on the phone are saved") { NEW in saved.getStringSet("known", null).orEmpty() }
    assertNull(newAppRule)
    packageAdded(isUpdate = false)
    await("the new app is blocked") { newAppRule == AppRule.BLOCKED }
    show(NEW)
    assertEquals(BlockReason.Kind.LISTED_APP, blocked?.reason?.kind)
  }

  @Test fun `an app installed while the guard was off is blocked when it starts again`() {
    blockNewApps()
    guard.stop()
    install()
    guard = Guard(service)
    guard.start()
    idle(3_000)
    assertEquals(AppRule.BLOCKED, newAppRule)
  }

  // ---- Websites ----

  private fun view(id: String, text: String? = null, description: String? = null, focused: Boolean = false, onAction: (Int) -> Unit = {}) =
    AccessibilityNodeInfo().apply {
      viewIdResourceName = id
      this.text = text
      contentDescription = description
      isFocused = focused
      isVisibleToUser = true
    }.also { n -> shadowOf(n).setOnPerformActionListener { action, _ -> onAction(action); true } }

  private fun sites() = rules { it.copy(sites = setOf("reddit.com")) }

  private fun browse(pkg: String, vararg views: AccessibilityNodeInfo) {
    screen(Win(pkg, views = views.toList()))
    windowsChanged()
  }

  @Test fun `Chrome leaves a blocked website for a new tab, without going Home`() {
    sites()
    val done = mutableListOf<Int>()
    browse(CHROME, view("$CHROME:id/url_bar", "reddit.com/r/all", onAction = done::add))
    assertEquals(BlockReason.Kind.LISTED_SITE, blocked?.reason?.kind)
    assertEquals(true, blocked?.isSite)
    assertTrue(AccessibilityNodeInfo.ACTION_SET_TEXT in done)
    assertEquals(AccessibilityNodeInfo.AccessibilityAction.ACTION_IME_ENTER.id, done.last())
    assertEquals(emptyList<Int>(), actions)
  }

  @Test fun `an address being typed and an allowed website are left alone`() {
    sites()
    browse(CHROME, view("$CHROME:id/url_bar", "reddit.com", focused = true))
    assertFalse(guard.isCovered)
    browse(CHROME, view("$CHROME:id/url_bar", "wikipedia.org"))
    assertFalse(guard.isCovered)
  }

  @Test fun `Firefox opens a new tab, and is left when the page is still there`() {
    sites()
    val page = view("ADDRESSBAR_URL_BOX", description = " reddit.com. Search or enter address")
    browse(FIREFOX, page)
    assertTrue(guard.isCovered)
    assertEquals("org.mozilla.fenix.OPEN_TAB", shadowOf(app).nextStartedActivity?.action)
    assertEquals(emptyList<Int>(), actions)
    idle(2_100)
    windowsChanged()
    assertTrue(AccessibilityService.GLOBAL_ACTION_HOME in actions)
  }

  @Test fun `a preview of a blocked website is closed with Back, and after three tries the browser is left`() {
    sites()
    screen(Win(CHROME, views = listOf(view("$CHROME:id/url_bar", "wikipedia.org"), view("$CHROME:id/origin", "reddit.com"))))
    windowsChanged()
    assertTrue(guard.isCovered)
    idle(4_000)
    assertEquals(List(3) { AccessibilityService.GLOBAL_ACTION_BACK } + AccessibilityService.GLOBAL_ACTION_HOME, actions.take(4))
  }

  @Test fun `the browser not in use in split screen is checked too, and left with Home`() {
    sites()
    val preview = arrayOf(view("$CHROME:id/url_bar", "wikipedia.org"), view("$CHROME:id/origin", "reddit.com"))
    screen(Win(ALLOWED), Win(CHROME, focused = false, views = preview.toList()))
    windowsChanged()
    assertEquals(BlockReason.Kind.LISTED_SITE, blocked?.reason?.kind)
    assertEquals(listOf(AccessibilityService.GLOBAL_ACTION_HOME), actions)
  }

  @Test fun `a page opened in the browser not in use is found when its content changes`() {
    sites()
    screen(Win(ALLOWED), Win(CHROME, focused = false, views = listOf(view("$CHROME:id/url_bar", "wikipedia.org"))))
    windowsChanged()
    idle(1_000)
    screen(Win(ALLOWED), Win(CHROME, focused = false, views = listOf(view("$CHROME:id/url_bar", "reddit.com"))))
    guard.onEvent(AccessibilityEvent(AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED).apply { packageName = CHROME })
    assertEquals(BlockReason.Kind.LISTED_SITE, blocked?.reason?.kind)
  }

  @Test fun `a preview kept hidden by the browser isn't blocked`() {
    sites()
    browse(CHROME, view("$CHROME:id/url_bar", "wikipedia.org"), view("$CHROME:id/origin", "reddit.com").apply { isVisibleToUser = false })
    assertFalse(guard.isCovered)
  }

  // ---- Sections ----

  @Test fun `the tries to leave a section start again when the app does`() {
    rules { it.copy(sections = mapOf(SectionCatalog.YOUTUBE_SHORTS.id to SectionRule())) }
    val youtube = "com.google.android.youtube"
    fun shorts() { screen(Win(youtube, views = listOf(view("$youtube:id/${YouTubeSections.shortsPlayer.first()}")))); windowsChanged() }
    shorts()
    idle(1_000)
    guard.closeBanner()
    show(HOME)
    idle(1_000)
    val before = actions.size
    shorts()
    idle(1_000)
    assertEquals(List(2) { AccessibilityService.GLOBAL_ACTION_BACK }, actions.drop(before))
    assertEquals(List(2) { AccessibilityService.GLOBAL_ACTION_BACK }, actions.take(before))
  }

  @Test fun `a section that fills the screen is left with Back, then Home`() {
    val yt = SectionCatalog.YOUTUBE_SHORTS
    rules { it.copy(sections = mapOf(yt.id to SectionRule())) }
    val shorts = Win("com.google.android.youtube", views = listOf(view("com.google.android.youtube:id/${YouTubeSections.shortsPlayer.first()}")))
    screen(shorts)
    windowsChanged()
    assertEquals(BlockReason.Kind.APP_SECTION, blocked?.reason?.kind)
    idle(4_000)
    assertEquals(List(3) { AccessibilityService.GLOBAL_ACTION_BACK } + AccessibilityService.GLOBAL_ACTION_HOME, actions.take(4))
  }

  // ---- Stopping ----

  @Test fun `nothing is left to run once stopped`() {
    startBreak()
    guard.stop()
    idle(0)
    val before = app.repository.usage.value
    idle(120_000)
    assertEquals("the break was counted again by a guard that is gone", before, app.repository.usage.value)
    assertFalse(guard.isCovered)
  }

  private companion object {
    const val NOON = 1_796_810_400_000L // 2026-12-09T10:00Z
    const val CHROME = "com.android.chrome"
    const val FIREFOX = "org.mozilla.firefox"
    const val HOME = "com.android.systemui"
    const val SETTINGS = "com.android.settings"
    const val BLOCKED = "com.example.blocked"
    const val ALLOWED = "com.example.allowed"
    const val NEW = "com.example.new"
    const val OTHER = "com.example.other"
  }
}

/** Android looks views up in the other app; here in the fake window. */
@Implements(AccessibilityNodeInfo::class)
class NodesById : ShadowAccessibilityNodeInfo() {
  @RealObject private lateinit var root: AccessibilityNodeInfo

  @Implementation fun findAccessibilityNodeInfosByViewId(id: String): List<AccessibilityNodeInfo> = buildList {
    val queue = ArrayDeque(listOf(root))
    while (queue.isNotEmpty()) {
      val node = queue.removeFirst()
      if (node.viewIdResourceName == id) add(node)
      for (i in 0 until node.childCount) node.getChild(i)?.let(queue::add)
    }
  }
}
