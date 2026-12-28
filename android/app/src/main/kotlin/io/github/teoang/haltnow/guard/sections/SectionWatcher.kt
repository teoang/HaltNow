package io.github.teoang.haltnow.guard.sections

import android.accessibilityservice.AccessibilityService
import android.graphics.Rect
import android.graphics.Region
import android.graphics.RegionIterator
import android.os.Handler
import android.os.HandlerThread
import android.os.Process
import android.os.SystemClock
import android.view.accessibility.AccessibilityWindowInfo
import java.util.concurrent.atomic.AtomicInteger

/**
 * Follows the apps that have a blocked section and covers it, or says that it must be left.
 *
 * It reads the screen on its own thread, because reading an app's views can take longer than a
 * frame and the main thread has to block apps at once. Events only wake it up: it always reads
 * the screen as it is by then, so any number of them make one look ([LookPace]).
 */
class SectionWatcher(
  private val service: AccessibilityService,
  /** Whether sections can be blocked now: no banner, screen on and unlocked. Called on its thread. */
  private val isAllowed: () -> Boolean,
  /** A section that can't be covered is open. Called on its thread, at every look until it's left. */
  private val onLeave: () -> Unit,
) {
  private val overlay = SectionCoverOverlay(service)
  private val thread = HandlerThread("SectionWatcher", Process.THREAD_PRIORITY_DISPLAY).apply { start() }
  private val handler = Handler(thread.looper)

  @Volatile private var rules = SectionRules.NONE

  /** Events not seen by [thread] yet: the most important kind. */
  private val waiting = AtomicInteger(NOTHING)

  /** Counts the times the covers were taken off, so a look started before can't put them back. */
  private var cleared = 0
  private val lock = Any()

  // Only on [thread].
  private val pace = LookPace()
  private val search = ViewSearch()
  private var nextLook: Long? = null
  private var afterEvent = false
  private var covers: Map<Int, List<CoverRect>> = emptyMap()
  private var coversCleared = 0
  private var watching = false

  private val wake = Runnable {
    val contentOnly = waiting.getAndSet(NOTHING) == CONTENT
    afterEvent = true
    schedule(pace.onEvent(SystemClock.uptimeMillis(), contentOnly))
  }

  private val look = Runnable {
    nextLook = null
    val start = SystemClock.uptimeMillis()
    val changed = try {
      lookNow()
    } catch (_: Exception) {
      // The app closed while it was read: the next event says what is there now.
      false
    }
    val next = pace.onLooked(start, SystemClock.uptimeMillis(), changed)
    if (next != null && watching) schedule(next) else pace.stop()
  }

  /** What is blocked now, and the apps on screen: [unread] when some aren't known yet. */
  fun onWindows(rules: SectionRules, packages: Collection<String>, unread: Boolean) {
    this.rules = rules
    val follow = !rules.isEmpty && (unread || packages.any { rules.inApp(it).isNotEmpty() })
    if (follow) wake(WINDOWS) else clear()
  }

  /** Something moved in [pkg]. [contentOnly]: its content changed, maybe by itself. */
  fun onEvent(pkg: String, contentOnly: Boolean) {
    if (rules.inApp(pkg).isNotEmpty()) wake(if (contentOnly) CONTENT else WINDOWS)
  }

  /** Takes the covers off at once. */
  fun clear() = synchronized(lock) {
    cleared++
    overlay.clear()
  }

  fun destroy() {
    // On its thread, so no look is left waiting for an answer.
    handler.post(search::destroy)
    thread.quitSafely()
    overlay.destroy()
  }

  private fun wake(kind: Int) {
    if (waiting.getAndAccumulate(kind, ::maxOf) == NOTHING) handler.post(wake)
  }

  private fun schedule(at: Long) {
    if (nextLook?.let { it <= at } == true) return
    handler.removeCallbacks(look)
    handler.postAtTime(look, at)
    nextLook = at
  }

  /** Returns whether what is covered changed. */
  private fun lookNow(): Boolean {
    val round = synchronized(lock) { cleared }
    if (round != coversCleared) {
      covers = emptyMap()
      coversCleared = round
    }
    val rules = rules
    if (!isAllowed()) {
      watching = false
      return show(emptyMap(), round)
    }
    // Android keeps what it read until an event says it changed. Without one, ask again.
    if (!afterEvent) service.clearCache()
    afterEvent = false
    val start = SystemClock.uptimeMillis()
    val windows = windows()
    val result = read(windows, rules, busy = SystemClock.uptimeMillis() - start >= ViewSearch.BUSY_MS)
    // Ready before the section appears, so its first cover doesn't wait for a window.
    if (result.watched && !watching) overlay.prepare()
    watching = result.watched
    if (result.leave) onLeave()
    return show(result.covers, round)
  }

  private fun read(windows: List<SectionReader.Window>, rules: SectionRules, busy: Boolean): SectionReader.Result {
    val searches = ArrayList<ViewSearch.Look>()
    try {
      return SectionReader.read(windows, rules, covers) { root, bounds ->
        Screen(root, bounds, search.begin(root, busy).also(searches::add))
      }
    } finally {
      searches.forEach { it.end() }
    }
  }

  private fun show(next: Map<Int, List<CoverRect>>, round: Int): Boolean {
    if (next == covers) return false
    synchronized(lock) {
      if (cleared != round) return false
      overlay.apply(next.values.flatten())
    }
    covers = next
    return true
  }

  private fun windows(): List<SectionReader.Window> {
    val all = service.windows
    val bounds = all.map { Rect().also(it::getBoundsInScreen) }
    val screenBottom = bounds.maxOfOrNull { it.bottom } ?: return emptyList()
    val gestureBar = (GESTURE_BAR_DP * service.resources.displayMetrics.density).toInt()
    return all.zip(bounds) { w, b ->
      // HaltNow's own covers, and other accessibility services' windows.
      if (w.type == AccessibilityWindowInfo.TYPE_ACCESSIBILITY_OVERLAY) return@zip null
      if (w.type == AccessibilityWindowInfo.TYPE_SYSTEM && SectionReader.isGestureBar(b, screenBottom, gestureBar)) return@zip null
      val isApp = w.type == AccessibilityWindowInfo.TYPE_APPLICATION && !w.isInPictureInPictureMode
      SectionReader.Window(w.id, isApp, if (isApp) w.root else null, b, touchable(w))
    }.filterNotNull()
  }

  /** A system window can be larger than what it shows: only where it takes touches counts. */
  private fun touchable(w: AccessibilityWindowInfo): List<Rect> {
    val region = Region().also(w::getRegionInScreen)
    return buildList {
      val parts = RegionIterator(region)
      val r = Rect()
      while (parts.next(r)) add(Rect(r))
    }
  }

  private companion object {
    const val NOTHING = 0
    const val CONTENT = 1
    const val WINDOWS = 2
    /** Android makes it 24 dp tall, and the bar with buttons 48. */
    const val GESTURE_BAR_DP = 32
  }
}
