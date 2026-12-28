package io.github.teoang.haltnow.guard

import android.accessibilityservice.AccessibilityService
import android.annotation.SuppressLint
import android.graphics.Rect
import android.os.Handler
import android.os.HandlerThread
import android.os.Process
import android.os.SystemClock
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import io.github.teoang.haltnow.core.DiagnosticText
import io.github.teoang.haltnow.data.AppEntry
import io.github.teoang.haltnow.diagnostics.DiagnosticLog
import io.github.teoang.haltnow.guard.Guard.Companion.safe

/**
 * Closes the cards of blocked apps while Recents is open: `Clear blocked apps from Recents`.
 *
 * Works with launchers made from Android's own (Launcher3), whose cards have an `:id/snapshot` view
 * and a close action for screen readers. With any other launcher it finds no card and does nothing.
 *
 * It asks the launcher on its own thread: while it animates it can take long to answer, and the main
 * thread has to block apps at once.
 */
class RecentsDismiss(
  private val service: AccessibilityService,
  private val launcherPackage: () -> String?,
  /** The apps that can be opened, with their names. Called on its thread. */
  private val apps: () -> List<AppEntry>,
  /** The names of all apps, also those that can't be opened. Called on its thread. */
  private val allLabels: () -> Set<String>,
) {
  private val thread = HandlerThread("RecentsDismiss", Process.THREAD_PRIORITY_DISPLAY).apply { start() }
  private val handler = Handler(thread.looper)

  /** What is blocked, as of the last event. */
  @Volatile private var isBlocked: (packageName: String) -> Boolean = { false }

  // Only on [thread].
  private val cards = RecentsCards(report = ::report)
  private var seenBefore: Map<String, Boolean> = emptyMap()
  private var nextLook: Long? = null
  private var restUntil = 0L
  private var matcherOf: String? = null
  private var matcher = CloseMatcher(DEFAULT_CLOSE_LABELS, emptySet())

  private val look = Runnable {
    nextLook = null
    val start = SystemClock.uptimeMillis()
    var again: Long? = null
    safe { again = lookNow() }
    val end = SystemClock.uptimeMillis()
    // A launcher that is slow to answer is busy animating: it gets as long to go on with it.
    restUntil = end + (end - start).coerceIn(MIN_REST_MS, MAX_REST_MS)
    again?.let { schedule(end + it) }
  }

  /**
   * Whether [e] can change what Recents shows: then call [check]. Also when what was above it goes
   * away, like the banner of a block, as the launcher itself says nothing then.
   */
  fun isAbout(e: AccessibilityEvent, foreground: String?): Boolean = when (e.eventType) {
    AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED,
    AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED,
    AccessibilityEvent.TYPE_VIEW_SCROLLED -> e.packageName?.toString() == launcherPackage()
    AccessibilityEvent.TYPE_WINDOWS_CHANGED -> foreground == launcherPackage()
    else -> false
  }

  /** Closes the cards of the apps that are blocked now, if Recents is open. [isBlocked] is called on another thread. */
  fun check(isBlocked: (packageName: String) -> Boolean) {
    this.isBlocked = isBlocked
    handler.post { schedule(SystemClock.uptimeMillis()) }
  }

  fun stop() {
    handler.removeCallbacksAndMessages(null)
    thread.quitSafely()
  }

  /** Any number of events make one look, and an earlier one isn't put off. */
  private fun schedule(at: Long) {
    val time = maxOf(at, restUntil)
    if (nextLook?.let { it <= time } == true) return
    handler.removeCallbacks(look)
    handler.postAtTime(look, time)
    nextLook = time
  }

  /** Returns how long to wait before looking again, null to wait for an event. */
  private fun lookNow(): Long? {
    val launcher = launcherPackage() ?: return null
    val isBlocked = isBlocked
    val metrics = service.resources.displayMetrics
    val seen = LinkedHashMap<String, Boolean>()
    return cards.look(
      SystemClock.uptimeMillis(),
      reach = minOf(metrics.widthPixels, metrics.heightPixels),
      matcherFor(launcher),
      isBlocked = { name -> isBlockedName(name, apps(), allLabels, isBlocked).also { seen[name] = it } },
      // One question for all cards. None on the Home screen.
      snapshots = { rootOf(launcher)?.findAccessibilityNodeInfosByViewId("$launcher:id/snapshot").orEmpty() },
    ).also { report(seen, isBlocked) }
  }

  /** For the Diagnostic log: the cards there are, when they change, and the apps with their names. */
  private fun report(seen: Map<String, Boolean>, isBlocked: (packageName: String) -> Boolean) {
    if (!DiagnosticLog.isOn || seen.isEmpty() || seen == seenBefore) return
    seenBefore = seen
    DiagnosticLog.log("recents") {
      val apps = apps()
      seen.entries.joinToString("; ") { (name, blocked) ->
        val same = sameName(name, apps).map { "${it.packageName} ${if (isBlocked(it.packageName)) "blocked" else "allowed"}" }
        "card ${DiagnosticText.cardName(name, apps.map { it.label.trim() })} ${if (blocked) "to close" else "stays"}, apps with this name $same"
      }
    }
  }

  private fun report(name: String, what: String) =
    DiagnosticLog.log("recents") { "$what ${DiagnosticText.cardName(name, apps().map { it.label.trim() })}" }

  /** Kept while its window is there, because each question waits for the launcher to end a frame. */
  private var root: AccessibilityNodeInfo? = null

  private fun rootOf(launcher: String): AccessibilityNodeInfo? {
    val windows = service.windows.filter { it.type == AccessibilityWindowInfo.TYPE_APPLICATION }
    root?.takeIf { r -> r.packageName?.toString() == launcher && windows.any { it.id == r.windowId } }?.let { return it }
    // 0: nothing else. By default Android also makes the launcher describe the views inside.
    root = windows.firstNotNullOfOrNull { w -> w.getRoot(0)?.takeIf { it.packageName?.toString() == launcher } }
    return root
  }

  @SuppressLint("DiscouragedApi")
  private fun matcherFor(launcher: String): CloseMatcher {
    if (matcherOf == launcher) return matcher
    val labels = LinkedHashSet(DEFAULT_CLOSE_LABELS)
    val ids = LinkedHashSet<Int>()
    safe {
      val res = service.packageManager.getResourcesForApplication(launcher)
      for (name in CLOSE_STRING_NAMES) {
        val id = res.getIdentifier(name, "string", launcher)
        if (id == 0) continue
        ids += id
        res.getString(id).trim().takeIf { it.isNotEmpty() }?.let(labels::add)
      }
    }
    matcherOf = launcher
    return CloseMatcher(labels, ids).also { matcher = it }
  }

  /** How to tell a card's close action: by its id in the launcher, or by its name. */
  internal class CloseMatcher(private val labels: Set<String>, private val ids: Set<Int>) {
    fun matches(a: AccessibilityNodeInfo.AccessibilityAction): Boolean {
      if (a.id == AccessibilityNodeInfo.ACTION_DISMISS || a.id in ids) return true
      val name = a.label?.toString()?.trim() ?: return false
      return labels.any { it.equals(name, ignoreCase = true) }
    }
  }

  internal companion object {
    private const val MIN_REST_MS = 16L
    private const val MAX_REST_MS = 48L

    val DEFAULT_CLOSE_LABELS = setOf("Clear", "Close", "Dismiss")
    val CLOSE_STRING_NAMES = listOf(
      "recent_task_option_remove_task",
      "accessibility_close",
      "accessibility_close_task",
      "recent_task_option_close",
      "dismiss",
    )

    /** Whether a card called [name] can be of an app called [label]: a part of an app with its own name has it after the app's, like "Google Gemini". */
    private fun isOf(label: String, name: String) = label.isNotEmpty() && (name == label || name.startsWith("$label "))

    /** The apps a card called [name] can be of: "YouTube Music" is never of "YouTube" when there is an app with that name. */
    private fun sameName(name: String, apps: List<AppEntry>): List<AppEntry> {
      val all = apps.filter { isOf(it.label.trim(), name) }
      val longest = all.maxOfOrNull { it.label.trim().length }
      return all.filter { it.label.trim().length == longest }
    }

    /** Cards only tell their app by its [name]: when an allowed app has the same one, they stay. */
    fun isBlockedName(name: String, apps: List<AppEntry>, allLabels: () -> Set<String>, isBlocked: (packageName: String) -> Boolean): Boolean {
      val same = sameName(name, apps)
      if (same.isEmpty() || !same.all { isBlocked(it.packageName) }) return false
      val label = same.first().label.trim()
      return name == label || allLabels().none { it.trim().length > label.length && isOf(it.trim(), name) }
    }
  }
}

/**
 * Closes one card at a time, and asks for it only once: the launcher ends an animation at once when
 * another card is closed, so the cards would jump.
 */
internal class RecentsCards(
  private val parentOf: (AccessibilityNodeInfo) -> AccessibilityNodeInfo? = { it.getParent(AccessibilityNodeInfo.FLAG_PREFETCH_ANCESTORS) },
  /** For the Diagnostic log: the name of a card, and what happened to it. */
  private val report: (name: String, what: String) -> Unit = { _, _ -> },
) {
  /** A card on its way out. It stays in the list, with its name, until its animation ends. */
  private class Closing(val snapshot: AccessibilityNodeInfo, val name: String, val giveUpAt: Long) {
    fun isOver(now: Long) = now >= giveUpAt || !snapshot.refresh() || snapshot.appName() != name
  }

  private var closing: Closing? = null

  /**
   * Closes the blocked card that shows the most among [snapshots], or the next to come on screen,
   * unless one is closing already. Returns how long to wait before calling it again, null when
   * nothing is left to do.
   *
   * Cards farther than [reach] pixels are left for later: while Recents opens, the launcher still
   * has the cards of the last time there, and gives them to other apps.
   */
  fun look(
    now: Long,
    reach: Int,
    matcher: RecentsDismiss.CloseMatcher,
    isBlocked: (name: String) -> Boolean,
    snapshots: () -> List<AccessibilityNodeInfo>,
  ): Long? {
    if (closing?.isOver(now) == false) return CHECK_MS
    closing?.let { report(it.name, if (now >= it.giveUpAt) "not gone after $GIVE_UP_MS ms:" else "gone:") }
    closing = null
    val found = snapshots().filter { card -> card.appName()?.let(isBlocked) == true }.sortedByDescending { it.shown() }
    for (snapshot in found) {
      if (snapshot.shown() < -reach) break
      val name = snapshot.appName() ?: continue
      val (card, action) = closeAction(snapshot, matcher) ?: run { report(name, "no way to close"); continue }
      // Finding the action took a while: it must still be the same app's card.
      if (!snapshot.refresh() || snapshot.appName() != name || !card.performAction(action)) continue
      closing = Closing(snapshot, name, now + GIVE_UP_MS)
      report(name, "closing")
      return CHECK_MS
    }
    return if (found.isEmpty()) null else FAR_MS
  }

  /** How much of a card is on screen, whichever way they scroll. Android cuts its bounds there: below 0 is the distance to it. */
  private fun AccessibilityNodeInfo.shown(): Int = Rect().also(::getBoundsInScreen).let { minOf(it.width(), it.height()) }

  private fun closeAction(snapshot: AccessibilityNodeInfo, matcher: RecentsDismiss.CloseMatcher): Pair<AccessibilityNodeInfo, Int>? =
    generateSequence(snapshot, parentOf).take(MAX_LEVELS).firstNotNullOfOrNull { node ->
      node.actionList.firstOrNull(matcher::matches)?.let { node to it.id }
    }

  private companion object {
    const val CHECK_MS = 64L
    /** For cards still to come: scrolling to them sends events anyway. */
    const val FAR_MS = 300L
    const val GIVE_UP_MS = 1_500L
    const val MAX_LEVELS = 6
  }
}

private fun AccessibilityNodeInfo.appName(): String? = (contentDescription ?: text)?.toString()?.trim()?.ifEmpty { null }
