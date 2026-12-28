package io.github.teoang.haltnow.guard.sections

import android.graphics.Rect
import io.github.teoang.haltnow.core.sections.SectionCatalog

/** Where the sections of the Pinterest app are. */
internal object PinterestSections {
  val homeIcon = "bottom_nav_home_icon"
  val feed = "home_feed_container"

  val detectors = listOf(SectionDetector(SectionCatalog.PINTEREST_HOME, hides = ::home))

  private fun home(s: Screen): List<Rect> {
    val icon = s.nodes(homeIcon).firstOrNull { it.isSelected }?.let(s::area) ?: return emptyList()
    val feed = s.area(feed) ?: return emptyList()
    return s.part(feed.top, icon.top)
  }
}
