package io.github.teoang.haltnow.guard.sections

import android.graphics.Rect
import android.view.accessibility.AccessibilityNodeInfo
import io.github.teoang.haltnow.core.sections.SectionCatalog

/** Where the sections of the YouTube app are. */
internal object YouTubeSections {
  val shortsPlayer = listOf("reel_player_page_container", "reel_watch_player")

  /**
   * The bottom bar: one button per tab, named by its label, the open one selected. The tabs have
   * no ids of their own, so they are told by their label: English only.
   */
  val tabBar = "pivot_bar"
  private const val HOME_TAB = "Home"
  private const val SUBSCRIPTIONS_TAB = "Subscriptions"

  /**
   * It stays in the tree on the tabs with a feed, also when the top bar scrolls away, and isn't
   * there on search results, the You tab and a video's page.
   */
  val logo = "youtube_logo"
  val searchInput = "search_edit_text"
  val appBar = "appbar_layout"
  val feed = "results"
  /** What Home shows while the feed loads. */
  val pane = "pane_fragment_contents"
  val miniPlayer = "floaty_bar_controls_view"
  /** What is below the player on a video's page. */
  val watchList = "watch_list"

  val commentViews =
    listOf("comments_header_layout", "comments_title", "comment_section_title", "comment_dialog_root")
  /** The panel over a video's page: comments, but also the description or the chapters, told by the title. */
  val panel = "engagement_panel"
  val panelTopBar = "engagement_panel_top_bar"
  private val commentTitles = listOf("Comments", "Replies")

  val detectors = listOf(
    SectionDetector(SectionCatalog.YOUTUBE_HOME, hides = { feedOf(it, HOME_TAB) }),
    SectionDetector(SectionCatalog.YOUTUBE_SHORTS, leaves = { it.shows(shortsPlayer) }),
    SectionDetector(SectionCatalog.YOUTUBE_SUBSCRIPTIONS, hides = { feedOf(it, SUBSCRIPTIONS_TAB) }),
    SectionDetector(SectionCatalog.YOUTUBE_COMMENTS, hides = ::comments),
    SectionDetector(
      SectionCatalog.YOUTUBE_WATCH_FEED,
      hides = { s -> s.area(watchList)?.let { s.part(it.top, it.bottom, it.left, it.right) }.orEmpty() },
    ),
  )

  /**
   * The feed of [tab], between the top bar and the tabs, without the mini-player: a video playing
   * stays reachable. A tab that isn't known is taken for Home, the one YouTube opens on.
   */
  private fun feedOf(s: Screen, tab: String): List<Rect> {
    if (s.area(watchList) != null || s.area(searchInput) != null || s.nodes(logo).isEmpty()) return emptyList()
    if ((openTab(s) ?: HOME_TAB) != tab) return emptyList()
    val feed = s.area(feed) ?: s.area(pane) ?: return emptyList()
    val top = maxOf(feed.top, s.area(appBar)?.bottom ?: feed.top)
    val bottom = minOf(feed.bottom, s.area(tabBar)?.top ?: feed.bottom)
    val shown = s.part(top, bottom, feed.left, feed.right)
    val mini = s.area(miniPlayer) ?: return shown
    return shown.flatMap { it.minus(mini) }
  }

  /** Null when the bar isn't there, or doesn't say. */
  private fun openTab(s: Screen): String? {
    var tab: String? = null
    s.nodes(tabBar).firstOrNull { it.isVisibleToUser }?.anyInside(depth = 4) { n ->
      if (n.isSelected) tab = n.contentDescription?.toString()
      tab != null
    }
    return tab
  }

  /** The comments under the panel's title, so its close button stays, or the views that only comments have. */
  private fun comments(s: Screen): List<Rect> {
    val panels = s.nodes(panel).mapNotNull(s::area)
    val bars = s.nodes(panelTopBar).filter { s.area(it) != null }
    val titles = bars.filter(::saysComments).mapNotNull(s::area)
    val open = when {
      titles.isNotEmpty() -> titles.flatMap { bar ->
        val panel = panels.firstOrNull { Rect.intersects(it, bar) }
        s.part(bar.bottom, panel?.bottom ?: s.bounds.bottom, bar.left, bar.right)
      }
      bars.isEmpty() -> s.nodes(panel).filter(::saysComments).mapNotNull(s::area)
      else -> emptyList()
    }
    return open.ifEmpty { commentViews.firstNotNullOfOrNull(s::area)?.let(::listOf).orEmpty() }
  }

  private fun saysComments(node: AccessibilityNodeInfo): Boolean = node.anyInside(depth = 4) { n ->
    commentTitles.any { it.equals(n.text?.trim()?.toString(), true) || it.equals(n.contentDescription?.trim()?.toString(), true) }
  }
}
