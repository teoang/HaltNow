package io.github.teoang.haltnow.guard

import android.accessibilityservice.AccessibilityService
import android.annotation.SuppressLint
import android.os.Handler
import android.os.SystemClock
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import io.github.teoang.haltnow.data.AppEntry
import io.github.teoang.haltnow.guard.Guard.Companion.safe

/**
 * Removes currently blocked apps' cards from the Recents (multitasking) screen whenever the user
 * opens or scrolls through Recents. Runs only when the optional `Clear blocked apps from Recents`
 * setting is enabled, and never interferes with normal app blocking.
 *
 * Targets launchers that expose AOSP/Launcher3 Recents task snapshots (`:id/snapshot`) and a native
 * accessibility Close/Clear action (the same one TalkBack uses). On unsupported launchers the single
 * view-ID lookup returns empty immediately with zero tree traversal.
 */
class RecentsDismiss(
  private val service: AccessibilityService,
  private val handler: Handler,
  private val launcherPackage: () -> String?,
  private val blockedLabels: () -> Set<String>,
) {

  internal data class CloseMatcher(val labels: Set<String>, val ids: Set<Int>)

  private var lastSweepAt = 0L
  private var trailingScheduled = false
  private var cachedLauncherPkg: String? = null
  private var cachedMatcher = CloseMatcher(DEFAULT_CLOSE_LABELS, emptySet())

  private val trailingSweep = Runnable {
    safe {
      trailingScheduled = false
      lastSweepAt = SystemClock.uptimeMillis()
      sweepNow()
    }
  }

  private val followUpSweep = Runnable {
    safe { sweepNow() }
  }

  /** Stops any scheduled sweeps. */
  fun stop() {
    trailingScheduled = false
    handler.removeCallbacks(trailingSweep)
    handler.removeCallbacks(followUpSweep)
  }

  /**
   * Called on accessibility events when `Clear blocked apps from Recents` is enabled and no block
   * banner is shown. Does nothing unless the event belongs to the launcher (or windows changed
   * while the launcher is in front).
   */
  fun onEvent(e: AccessibilityEvent) {
    val type = e.eventType
    if (type != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED &&
      type != AccessibilityEvent.TYPE_WINDOWS_CHANGED &&
      type != AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED &&
      type != AccessibilityEvent.TYPE_VIEW_SCROLLED
    ) return

    val launcher = launcherPackage() ?: return
    if (type != AccessibilityEvent.TYPE_WINDOWS_CHANGED && e.packageName?.toString() != launcher) return

    val now = SystemClock.uptimeMillis()
    val elapsed = now - lastSweepAt
    if (elapsed < SWEEP_MIN_INTERVAL_MS) {
      if (!trailingScheduled) {
        trailingScheduled = true
        handler.postDelayed(trailingSweep, SWEEP_MIN_INTERVAL_MS - elapsed)
      }
      return
    }
    trailingScheduled = false
    handler.removeCallbacks(trailingSweep)
    lastSweepAt = now
    sweepNow()
  }

  private fun sweepNow() {
    val launcher = launcherPackage() ?: return
    val root = findLauncherRoot(launcher) ?: return
    val labels = blockedLabels()
    if (labels.isEmpty()) return

    // Single-IPC lookup: returns all Recents snapshot nodes on Launcher3-based launchers, and
    // returns empty on the Home screen or unsupported launchers (no tree walk).
    val snapshots = root.findAccessibilityNodeInfosByViewId("$launcher:id/snapshot")
    if (snapshots.isEmpty()) return

    val matcher = closeMatcherFor(launcher)
    val match = findBlockedCardFromHits(snapshots, labels, matcher) ?: return
    if (match.first.performAction(match.second)) {
      // If another blocked card is right next to the one we just cleared, sweep again once the
      // launcher updates its layout.
      handler.removeCallbacks(followUpSweep)
      handler.postDelayed(followUpSweep, FOLLOW_UP_MS)
    }
  }

  private fun findLauncherRoot(launcher: String): AccessibilityNodeInfo? {
    val active = service.rootInActiveWindow
    if (active != null && active.packageName?.toString() == launcher) return active
    for (w in service.windows) {
      if (w.type != AccessibilityWindowInfo.TYPE_APPLICATION) continue
      val root = w.root ?: continue
      if (root.packageName?.toString() == launcher) return root
    }
    return null
  }

  @SuppressLint("DiscouragedApi")
  private fun closeMatcherFor(launcherPkg: String): CloseMatcher {
    if (cachedLauncherPkg == launcherPkg) return cachedMatcher
    val labels = LinkedHashSet(DEFAULT_CLOSE_LABELS)
    val ids = LinkedHashSet<Int>()
    try {
      val res = service.packageManager.getResourcesForApplication(launcherPkg)
      for (name in CLOSE_STRING_NAMES) {
        val id = res.getIdentifier(name, "string", launcherPkg)
        if (id != 0) {
          ids.add(id)
          res.getString(id).trim().takeIf { it.isNotEmpty() }?.let(labels::add)
        }
      }
    } catch (_: Exception) {}
    cachedLauncherPkg = launcherPkg
    cachedMatcher = CloseMatcher(labels, ids)
    return cachedMatcher
  }

  internal companion object {
    private const val SWEEP_MIN_INTERVAL_MS = 32L
    private const val FOLLOW_UP_MS = 120L
    private const val MAX_PARENT_HOPS = 5

    val DEFAULT_CLOSE_LABELS = setOf("Clear", "Close", "Dismiss")
    val CLOSE_STRING_NAMES = listOf(
      "recent_task_option_remove_task",
      "accessibility_close",
      "accessibility_close_task",
      "recent_task_option_close",
      "dismiss",
    )

    /**
     * Given snapshot nodes returned in a single IPC, filters in-memory against [blockedLabels]
     * (newest/rightmost first) and only walks up [AccessibilityNodeInfo.getParent] for a matching
     * blocked card to find its close/dismiss accessibility action.
     */
    fun findBlockedCardFromHits(
      hits: List<AccessibilityNodeInfo>,
      blockedLabels: Set<String>,
      matcher: CloseMatcher,
    ): Pair<AccessibilityNodeInfo, Int>? {
      if (blockedLabels.isEmpty()) return null
      for (i in hits.size - 1 downTo 0) {
        val hit = hits[i]
        val desc = hit.contentDescription?.toString()?.trim()
        val text = hit.text?.toString()?.trim()
        val matched = (desc != null && desc in blockedLabels) || (text != null && text in blockedLabels)
        if (!matched) continue
        var cur: AccessibilityNodeInfo? = hit
        var depth = 0
        while (cur != null && depth <= MAX_PARENT_HOPS) {
          val actionId = closeActionId(cur, matcher)
          if (actionId != null) return cur to actionId
          cur = cur.parent
          depth++
        }
      }
      return null
    }

    private fun closeActionId(node: AccessibilityNodeInfo, matcher: CloseMatcher): Int? {
      for (action in node.actionList) {
        if (action.id == AccessibilityNodeInfo.ACTION_DISMISS || action.id in matcher.ids) return action.id
        val text = action.label?.toString()?.trim() ?: continue
        if (text.isNotEmpty() && matcher.labels.any { it.equals(text, ignoreCase = true) }) return action.id
      }
      return null
    }

    /**
     * Computes labels of apps that are currently blocked and do NOT share a label with any
     * currently allowed app (preventing false positives when two installed apps share a name).
     */
    fun unambiguousBlockedLabels(
      entries: List<AppEntry>,
      isBlocked: (packageName: String) -> Boolean,
    ): Set<String> {
      val blocked = HashSet<String>()
      val allowed = HashSet<String>()
      for (entry in entries) {
        val label = entry.label.trim()
        if (label.isEmpty()) continue
        if (isBlocked(entry.packageName)) blocked += label else allowed += label
      }
      blocked.removeAll(allowed)
      return blocked
    }
  }
}
