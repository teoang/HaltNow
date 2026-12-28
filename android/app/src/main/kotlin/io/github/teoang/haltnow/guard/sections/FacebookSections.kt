package io.github.teoang.haltnow.guard.sections

import android.view.accessibility.AccessibilityNodeInfo
import io.github.teoang.haltnow.core.sections.SectionCatalog

/**
 * Where the sections of the Facebook app are. Its views have no ids and its labels are translated,
 * so a Reel is known by its shape.
 */
internal object FacebookSections {
  private const val LIST = "androidx.recyclerview.widget.RecyclerView"
  private const val FRAME = "android.widget.FrameLayout"
  /** Older versions label the Reels screen. */
  private const val REELS_DESCRIPTION = "Reels tab details"

  val detectors = listOf(SectionDetector(SectionCatalog.FACEBOOK_REELS, leaves = ::reels))

  private fun reels(s: Screen): Boolean = findList(s, s.root, depth = 0) || s.described(REELS_DESCRIPTION).isNotEmpty()

  /** A list that fills the screen, with Reels for pages. Only a view as large can have it inside. */
  private fun findList(s: Screen, node: AccessibilityNodeInfo, depth: Int): Boolean {
    val r = s.area(node) ?: return false
    if (r.width() < s.bounds.width() * 0.9 || r.height() < s.bounds.height() * 0.7 || depth > MAX_DEPTH) return false
    val children = (0 until node.childCount).asSequence().mapNotNull(node::getChild)
    if (node.className == LIST && children.any { isReel(s, it) }) return true
    return children.any { findList(s, it, depth + 1) }
  }

  /**
   * Its first views, one inside the other, lead to a video that covers it. A post of the feed
   * starts with a small header instead.
   */
  private fun isReel(s: Screen, page: AccessibilityNodeInfo): Boolean {
    val r = s.area(page) ?: return false
    if (r.width() < s.bounds.width() * 0.9) return false
    var node = page
    repeat(8) {
      node = if (node.childCount > 0) node.getChild(0) ?: return false else return false
      val inner = s.area(node) ?: return false
      if (inner.width() < r.width() * 0.5 || inner.height() < r.height() * 0.5) return false
      if (node.className == FRAME) return true
    }
    return false
  }

  private const val MAX_DEPTH = 30
}
