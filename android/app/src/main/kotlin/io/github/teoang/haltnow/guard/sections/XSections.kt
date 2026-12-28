package io.github.teoang.haltnow.guard.sections

import android.graphics.Rect
import io.github.teoang.haltnow.core.sections.SectionCatalog

/** Where the sections of the X app are. */
internal object XSections {
  const val FOR_YOU_TAB = "For you"
  val list = "android:id/list"

  val detectors = listOf(SectionDetector(SectionCatalog.X_FOR_YOU, hides = ::forYou))

  /** The posts under the tabs, so Following can still be picked. */
  private fun forYou(s: Screen): List<Rect> {
    val tab = s.described(FOR_YOU_TAB).firstOrNull { it.isSelected }?.let(s::area) ?: return emptyList()
    val posts = s.area(list) ?: return emptyList()
    return s.aboveBottomBar(Rect(posts.left, maxOf(posts.top, tab.bottom), posts.right, posts.bottom))
  }
}
