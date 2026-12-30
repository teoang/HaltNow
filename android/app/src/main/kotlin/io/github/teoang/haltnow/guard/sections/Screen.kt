package io.github.teoang.haltnow.guard.sections

import android.graphics.Rect
import android.view.accessibility.AccessibilityNodeInfo
import kotlin.math.roundToInt

/**
 * One window of an app, as the detectors read it. What was looked up once isn't asked to the app
 * again, so sections that need the same view cost one search: a new [Screen] for each look.
 *
 * Every area is in the window's own coordinates: on the screen they change while Android moves or
 * shrinks the window, like on the way to the Home screen.
 */
class Screen(
  val root: AccessibilityNodeInfo,
  private val search: (String) -> List<AccessibilityNodeInfo> = root::findAccessibilityNodeInfosByViewId,
) {
  private val onScreen = Rect().also(root::getBoundsInScreen)
  /** The whole window. */
  val bounds: Rect = Rect().also(root::getBoundsInWindow).takeIf { !it.isEmpty } ?: Rect(0, 0, onScreen.width(), onScreen.height())
  private val byId = HashMap<String, List<AccessibilityNodeInfo>>()

  private val hidden = LinkedHashSet<String>()
  /** For the log: the ids whose [area] was asked, that are there but not visible. */
  val notVisible: Set<String> get() = hidden

  /** Views are named after the app's own package, so a modified version of it works too. */
  private val prefix = "${root.packageName}:id/"

  /** The views with [id], also those not visible now: "name", or "package:id/name" for one that isn't the app's. */
  fun nodes(id: String): List<AccessibilityNodeInfo> = byId.getOrPut(id) { search(fullId(id)) }

  /** The views with [id] inside [parent]. */
  fun nodesIn(parent: AccessibilityNodeInfo, id: String): List<AccessibilityNodeInfo> =
    parent.findAccessibilityNodeInfosByViewId(fullId(id))

  /** Whether [node] is inside a view with [id], at most [levels] above it. */
  fun isInside(node: AccessibilityNodeInfo, id: String, levels: Int): Boolean =
    generateSequence(node.parent) { it.parent }.take(levels).any { it.viewIdResourceName == fullId(id) }

  private fun fullId(id: String) = if (':' in id) id else prefix + id

  /** Whether a view with one of [ids] is visible. */
  fun shows(ids: List<String>): Boolean = ids.any { id -> nodes(id).any { it.isVisibleToUser } }

  /** Where the first visible view with [id] is, null when there is none in this window. */
  fun area(id: String): Rect? = nodes(id).firstNotNullOfOrNull(::area).also { if (it == null && nodes(id).isNotEmpty()) hidden += id }

  fun area(node: AccessibilityNodeInfo): Rect? {
    if (!node.isVisibleToUser) return null
    return place(node).takeIf { !it.isEmpty && Rect.intersects(it, bounds) }
  }

  /** Not every app's views know their place in the window: then it comes from the one on screen. */
  private fun place(node: AccessibilityNodeInfo): Rect {
    val r = Rect().also(node::getBoundsInWindow)
    if (!r.isEmpty || onScreen.isEmpty) return r
    node.getBoundsInScreen(r)
    val x = bounds.width().toFloat() / onScreen.width()
    val y = bounds.height().toFloat() / onScreen.height()
    return Rect(
      bounds.left + ((r.left - onScreen.left) * x).roundToInt(),
      bounds.top + ((r.top - onScreen.top) * y).roundToInt(),
      bounds.left + ((r.right - onScreen.left) * x).roundToInt(),
      bounds.top + ((r.bottom - onScreen.top) * y).roundToInt(),
    )
  }

  /** The visible views told only by their [description]. */
  fun described(description: String): List<AccessibilityNodeInfo> =
    root.findAccessibilityNodeInfosByText(description).orEmpty().filter {
      it.contentDescription?.toString().equals(description, ignoreCase = true) && area(it) != null
    }

  /** The part of this window between [top] and [bottom], as wide as [left] to [right]. Empty when there is none. */
  fun part(top: Int, bottom: Int, left: Int = bounds.left, right: Int = bounds.right): List<Rect> {
    val r = Rect(maxOf(left, bounds.left), maxOf(top, bounds.top), minOf(right, bounds.right), minOf(bottom, bounds.bottom))
    return if (r.isEmpty) emptyList() else listOf(r)
  }

  /**
   * The part of [page] that leaves the app's bottom bar usable, for apps whose bar isn't known by
   * name. A page that ends above it is taken whole, one that goes on behind it is cut short.
   */
  fun aboveBottomBar(page: Rect): List<Rect> {
    val height = bounds.height()
    val behind = page.bottom > bounds.bottom - height * BAR_LEAST
    return part(page.top, if (behind) bounds.bottom - (height * BAR_MOST).toInt() else page.bottom, page.left, page.right)
  }

  private companion object {
    /** How much of the window a bottom bar and Android's own take, on a phone held upright. */
    const val BAR_LEAST = 0.08f
    const val BAR_MOST = 0.14f
  }
}

/** Whether [match] is true for this view or one at most [depth] levels inside it. */
internal fun AccessibilityNodeInfo.anyInside(depth: Int, match: (AccessibilityNodeInfo) -> Boolean): Boolean {
  if (match(this)) return true
  if (depth == 0) return false
  return (0 until childCount).any { getChild(it)?.anyInside(depth - 1, match) == true }
}

/** What is left of this rectangle without [hole]: up to 4 that don't overlap. */
internal fun Rect.minus(hole: Rect): List<Rect> {
  val h = Rect(hole)
  if (!h.intersect(this)) return listOf(this)
  return listOf(
    Rect(left, top, right, h.top),
    Rect(left, h.top, h.left, h.bottom),
    Rect(h.right, h.top, right, h.bottom),
    Rect(left, h.bottom, right, bottom),
  ).filter { !it.isEmpty }
}
