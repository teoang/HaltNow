package io.github.teoang.haltnow.guard.sections

import android.graphics.Rect
import android.view.accessibility.AccessibilityNodeInfo
import io.github.teoang.haltnow.core.sections.Box
import io.github.teoang.haltnow.core.sections.ViewNode
import io.github.teoang.haltnow.core.sections.ViewTree

/** Copies a window out of the app, for [io.github.teoang.haltnow.core.sections.ViewFinder]. Slow: never on the main thread. */
internal object ViewTrees {
  /** Pages that go on forever stop here. */
  private const val MAX_VIEWS = 1500
  private const val MAX_DEPTH = 80
  private const val AHEAD =
    AccessibilityNodeInfo.FLAG_PREFETCH_DESCENDANTS_DEPTH_FIRST or AccessibilityNodeInfo.FLAG_PREFETCH_SIBLINGS

  fun read(screen: Screen): ViewTree {
    val nodes = ArrayList<ViewNode>()
    val origin = screen.bounds

    fun add(n: AccessibilityNodeInfo, parent: Int, depth: Int) {
      if (nodes.size >= MAX_VIEWS || depth > MAX_DEPTH) return
      val area = screen.area(n)
      val at = nodes.size
      nodes += ViewNode(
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
      // What is outside the screen has nothing on it. A view without a size can still have some around it.
      if (area == null && depth > 0 && !Rect().also(n::getBoundsInScreen).isEmpty) return
      for (i in 0 until n.childCount) n.getChild(i, AHEAD)?.let { add(it, at, depth + 1) }
    }

    add(screen.root, -1, 0)
    return ViewTree(origin.width(), origin.height(), nodes)
  }
}
