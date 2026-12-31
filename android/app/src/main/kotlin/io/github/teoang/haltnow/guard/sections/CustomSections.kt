@file:OptIn(UsersOwn::class)

package io.github.teoang.haltnow.guard.sections

import android.graphics.Rect
import android.view.accessibility.AccessibilityNodeInfo
import io.github.teoang.haltnow.core.UsersOwn
import io.github.teoang.haltnow.core.sections.Box
import io.github.teoang.haltnow.core.sections.CustomSection
import io.github.teoang.haltnow.core.sections.PageSign
import io.github.teoang.haltnow.core.sections.SectionTarget
import io.github.teoang.haltnow.core.sections.ViewFinder
import io.github.teoang.haltnow.core.sections.ViewNode
import io.github.teoang.haltnow.core.sections.ViewTree

/** Copies a window out of the app, for [ViewFinder]. Slow: never on the main thread. */
internal object ViewTrees {
  /** Pages that go on forever stop here. */
  private const val MAX_VIEWS = 1500
  private const val MAX_DEPTH = 80
  /** A word can be in every post: the whole window is read anyway. */
  private const val MAX_FOUND = 20
  private const val AHEAD =
    AccessibilityNodeInfo.FLAG_PREFETCH_DESCENDANTS_DEPTH_FIRST or AccessibilityNodeInfo.FLAG_PREFETCH_SIBLINGS

  fun read(screen: Screen): ViewTree {
    val nodes = ArrayList<ViewNode>()

    fun add(n: AccessibilityNodeInfo, parent: Int, depth: Int) {
      if (nodes.size >= MAX_VIEWS || depth > MAX_DEPTH) return
      val area = screen.area(n)
      val at = nodes.size
      nodes += copy(n, parent, area, screen.bounds)
      // What is outside the screen has nothing on it. A view without a size can still have some around it.
      if (area == null && depth > 0 && !Rect().also(n::getBoundsInScreen).isEmpty) return
      for (i in 0 until n.childCount) n.getChild(i, AHEAD)?.let { add(it, at, depth + 1) }
    }

    add(screen.root, -1, 0)
    return ViewTree(screen.bounds.width(), screen.bounds.height(), nodes)
  }

  /**
   * Only the views that can tell that the page of [target] is open, and what they are in: a few
   * questions instead of one for each view. Null when one of them isn't there.
   */
  fun readSigns(screen: Screen, target: SectionTarget): ViewTree? {
    val nodes = arrayListOf(copy(screen.root, -1, screen.area(screen.root), screen.bounds))

    fun add(n: AccessibilityNodeInfo, withParents: Boolean) {
      val up = if (withParents) generateSequence(n) { it.getParent(AccessibilityNodeInfo.FLAG_PREFETCH_ANCESTORS) }.take(MAX_DEPTH).toList() else listOf(n)
      var parent = 0
      for (v in up.asReversed()) if (v != screen.root) {
        nodes += copy(v, parent, screen.area(v), screen.bounds)
        parent = nodes.lastIndex
      }
    }

    fun byText(text: String) = screen.root.findAccessibilityNodeInfosByText(text).orEmpty()

    when (target) {
      is SectionTarget.OneView -> return null
      is SectionTarget.Page -> for (s in target.signs) {
        val found = if (s.kind == PageSign.Kind.ID) screen.nodes(s.value) else byText(s.value)
        if (found.isEmpty()) return null
        // A title is told by its place alone.
        for (n in found.take(MAX_FOUND)) add(n, withParents = s.kind != PageSign.Kind.TITLE)
      }
      is SectionTarget.Words -> for (w in target.words) for (n in byText(w.trim()).take(MAX_FOUND)) add(n, withParents = false)
    }
    return ViewTree(screen.bounds.width(), screen.bounds.height(), nodes)
  }

  private fun copy(n: AccessibilityNodeInfo, parent: Int, area: Rect?, origin: Rect) = ViewNode(
    parent = parent,
    kind = n.className?.toString().orEmpty().substringAfterLast('.'),
    box = (area ?: Rect()).let { Box(it.left - origin.left, it.top - origin.top, it.right - origin.left, it.bottom - origin.top) },
    id = n.viewIdResourceName?.ifEmpty { null },
    text = n.text?.toString(),
    description = n.contentDescription?.toString(),
    isShown = area != null,
    isSelected = n.isSelected,
    isClickable = n.isClickable,
    scrolls = n.isScrollable,
    isField = n.isEditable || n.isPassword,
  )
}

/**
 * Where the pages the user hides were the last time, to cover them as soon as they open again: only
 * reading the whole window tells where a page is, and that takes longer. Used by one thread.
 */
internal class KnownPages {
  private class Place(val window: Rect, val areas: List<Rect>)

  private val places = HashMap<CustomSection, Place>()

  /** What to cover for [s], nothing when it isn't open or its place isn't known. */
  fun find(s: CustomSection, screen: Screen): List<Rect> {
    val place = places[s]?.takeIf { it.window == screen.bounds } ?: return emptyList()
    val signs = ViewTrees.readSigns(screen, s.target) ?: return emptyList()
    return if (ViewFinder.isPageOpen(s.target, signs)) place.areas else emptyList()
  }

  /** The whole window was read, and [s] is in [areas]. */
  fun learn(s: CustomSection, screen: Screen, areas: List<Rect>) {
    if (areas.isNotEmpty()) places[s] = Place(Rect(screen.bounds), areas)
  }
}
