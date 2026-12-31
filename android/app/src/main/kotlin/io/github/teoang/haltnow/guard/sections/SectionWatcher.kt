package io.github.teoang.haltnow.guard.sections

import android.accessibilityservice.AccessibilityService
import android.os.Handler
import android.os.HandlerThread
import android.os.Process
import android.os.SystemClock
import android.view.accessibility.AccessibilityWindowInfo
import io.github.teoang.haltnow.core.ThemeMode
import io.github.teoang.haltnow.diagnostics.DiagnosticLog
import io.github.teoang.haltnow.ui.theme.isDarkTheme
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
  private val thread = HandlerThread("SectionWatcher", Process.THREAD_PRIORITY_DISPLAY).apply { start() }
  private val handler = Handler(thread.looper)

  private val overlay = SectionCoverOverlay(service)

  @Volatile private var rules = SectionRules.NONE

  /** The apps on screen at the last [onWindows]. */
  private var onScreen: Set<String> = emptySet()

  /** Events not seen by [thread] yet: the most important kind. */
  private val waiting = AtomicInteger(NOTHING)
  /** When the first of them came. */
  @Volatile private var waitingSince = 0L

  /** Counts the times the covers were taken off, so a look started before can't put them back. */
  private var cleared = 0
  private val lock = Any()

  // Only on [thread].
  private val pace = LookPace()
  private val timing = CoverTiming()
  private val search = ViewSearch()
  private val pages = KnownPages()
  private var nextLook: Long? = null
  private var afterEvent = false
  /** Also those of windows not on screen now: see [keep]. */
  private var covers: Map<Int, WindowCovers> = emptyMap()
  private var coversNight = false
  private var coversRules = SectionRules.NONE
  private var coversCleared = 0
  private var watching = false
  /** Windows changed, and may still be: until looks stop, as nothing new happens. */
  private var windowsMoved = false

  private val wake = Runnable {
    // Before they are taken: the next one writes its own.
    val since = waitingSince
    val kind = waiting.getAndSet(NOTHING)
    timing.onEvent(since, contentOnly = kind == CONTENT)
    afterEvent = true
    if (kind == WINDOWS) windowsMoved = true
    schedule(pace.onEvent(SystemClock.uptimeMillis(), contentOnly = kind == CONTENT))
  }

  private val look = Runnable {
    nextLook = null
    val start = SystemClock.uptimeMillis()
    val changed = try {
      lookNow()
    } catch (e: Exception) {
      // The app closed while it was read: the next event says what is there now.
      DiagnosticLog.detail("sections") { "not read, ${e.javaClass.simpleName} at ${e.stackTrace.firstOrNull()}" }
      false
    }
    val end = SystemClock.uptimeMillis()
    if (end - start >= SLOW_MS) DiagnosticLog.detail("sections") { "${end - start} ms to look at the screen" }
    val next = pace.onLooked(start, end, changed)
    if (next != null && watching) {
      schedule(next)
    } else {
      pace.stop()
      windowsMoved = false
    }
  }

  /** What is blocked now, and the apps on screen: [unread] when some aren't known yet. */
  fun onWindows(rules: SectionRules, packages: Collection<String>, unread: Boolean) {
    val changed = !rules.sameAs(this.rules)
    this.rules = rules
    val follow = !rules.isEmpty && (unread || packages.any(rules::has))
    if (follow && packages.any { it !in onScreen }) overlay.attachReturning()
    onScreen = packages.toSet()
    if (follow) wake(WINDOWS) else if (changed) clear()
  }

  /** Something moved in [pkg]. [contentOnly]: its content changed, maybe by itself. */
  fun onEvent(pkg: String, contentOnly: Boolean) {
    if (rules.has(pkg)) wake(if (contentOnly) CONTENT else SCROLL)
  }

  /** Takes all covers off at once. */
  private fun clear() = synchronized(lock) {
    cleared++
    overlay.apply(emptyMap(), night = false)
  }

  fun destroy() {
    // On its thread, so no look is left waiting for an answer.
    handler.post(search::destroy)
    thread.quitSafely()
    overlay.destroy()
  }

  private fun wake(kind: Int) {
    if (waiting.getAndAccumulate(kind, ::maxOf) != NOTHING) return
    waitingSince = SystemClock.uptimeMillis()
    handler.post(wake)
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
      timing.onCleared()
    }
    val rules = rules
    // What is over the app is over its covers too: they can stay.
    if (!isAllowed()) {
      watching = false
      timing.reset()
      return false
    }
    // Android keeps what it read until an event says it changed. Without one, ask again.
    if (!afterEvent) service.clearCache()
    afterEvent = false
    val start = SystemClock.uptimeMillis()
    val windows = windows()
    val busy = SystemClock.uptimeMillis() - start >= ViewSearch.BUSY_MS
    val known = SectionReader.readKnown(windows, rules, covers, pages)
    val early = known.covers.isNotEmpty() && (covers + known.covers).let { next ->
      show(next, round, rules.theme, timing.onLooked(start, SystemClock.uptimeMillis(), known.found, next.keys))
    }
    val result = read(windows, rules, busy)
    watching = result.watched
    if (result.leave) {
      DiagnosticLog.detail("sections") { "one to leave is open" }
      onLeave()
    }
    val next = keep(windows, rules) + result.covers
    coversRules = rules
    val new = timing.onLooked(start, SystemClock.uptimeMillis(), result.found, next.keys)
    val changed = show(next, round, rules.theme, new) || early
    if (changed || windowsMoved) overlay.attach()
    return changed
  }

  private fun read(windows: List<SectionReader.Window>, rules: SectionRules, busy: Boolean): SectionReader.Result {
    val searches = ArrayList<ViewSearch.Look>()
    try {
      return SectionReader.read(windows, rules, covers, pages) { root -> Screen(root, search.begin(root, busy).also(searches::add)) }
    } finally {
      searches.forEach { it.end() }
    }
  }

  /**
   * The covers of apps that just left the screen, while the rules are the same: they are still there
   * when the app comes back, before it can be read again, and in its picture in Recents.
   */
  private fun keep(windows: List<SectionReader.Window>, rules: SectionRules): Map<Int, WindowCovers> {
    if (!rules.sameAs(coversRules)) return emptyMap()
    val shown = windows.mapTo(HashSet()) { it.id }
    return covers.entries.filter { it.key !in shown && it.value.areas.isNotEmpty() }.takeLast(MAX_KEPT).associate { it.toPair() }
  }

  /** [new] only tells what to write in the log. */
  private fun show(next: Map<Int, WindowCovers>, round: Int, theme: ThemeMode, new: Map<Int, NewCover>): Boolean {
    val night = isDarkTheme(service, theme)
    if (next == covers && night == coversNight) return false
    synchronized(lock) {
      if (cleared != round) return false
      overlay.apply(next, night) { window, at -> new[window]?.let { log(it, at) } }
    }
    DiagnosticLog.log("sections") { "covers " + next.entries.joinToString { (window, c) -> "window $window ${c.areas.map { it.bounds.toShortString() }}" }.ifEmpty { "none" } }
    covers = next
    coversNight = night
    return true
  }

  private fun log(c: NewCover, drawn: Long) =
    if (c.isLate(drawn)) DiagnosticLog.warn { "sections ${c.text(drawn)}" } else DiagnosticLog.log("sections") { c.text(drawn) }

  private fun windows(): List<SectionReader.Window> = service.windows
    .filter { it.type == AccessibilityWindowInfo.TYPE_APPLICATION && !it.isInPictureInPictureMode }
    .map { SectionReader.Window(it.id, it.root) }

  private companion object {
    const val NOTHING = 0
    const val CONTENT = 1
    const val SCROLL = 2
    const val WINDOWS = 3
    /** For the Diagnostic log. */
    const val SLOW_MS = 200L
    /** Switching between two apps with covers. Each one keeps a picture as large as the screen in memory. */
    const val MAX_KEPT = 2
  }
}
