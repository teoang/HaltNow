package io.github.teoang.haltnow.guard.sections

import io.github.teoang.haltnow.core.sections.SectionCatalog

/** Where the sections of the Snapchat app are. */
internal object SnapchatSections {
  private const val TEXT = "android.widget.TextView"
  private const val STORIES_TITLE = "Stories"

  val spotlight = "spotlight_container"
  /** The like button of a Spotlight video, which can also open from Discover. */
  val like = "favorite"

  val detectors = listOf(
    SectionDetector(SectionCatalog.SNAPCHAT_STORIES, leaves = ::stories),
    SectionDetector(SectionCatalog.SNAPCHAT_SPOTLIGHT, leaves = { it.area(spotlight) != null || videoOpen(it) }),
  )

  /** The page's title is the first text right inside the window. */
  private fun stories(s: Screen): Boolean {
    val title = (0 until s.root.childCount).firstNotNullOfOrNull { i -> s.root.getChild(i)?.takeIf { it.className == TEXT } }
    return title?.text?.toString() == STORIES_TITLE
  }

  private fun videoOpen(s: Screen): Boolean = s.nodes(like).any { button ->
    val page = if (s.area(button) != null) button.parent?.let(s::area) else null
    page != null && page.width() >= s.bounds.width() * 0.8 && page.height() >= s.bounds.height() * 0.7
  }
}
