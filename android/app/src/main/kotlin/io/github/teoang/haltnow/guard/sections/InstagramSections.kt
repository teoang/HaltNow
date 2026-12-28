package io.github.teoang.haltnow.guard.sections

import android.graphics.Rect
import android.view.accessibility.AccessibilityNodeInfo
import io.github.teoang.haltnow.core.sections.SectionCatalog

/** Where the sections of the Instagram app are. It shows different layouts to different people. */
internal object InstagramSections {
  /** Buttons of the bottom bar that every layout has. */
  val tabs = listOf("profile_tab", "search_tab", "direct_tab")
  /** The Home button: selected itself, or its icon. */
  val homeTabs = listOf("feed_tab", "feed_switcher")
  val tabIcon = "tab_icon"

  /** Newer layouts give Home its own pages, For you and Following. */
  val homePager = "merged_feed_view_pager"
  val homeTabTitle = "tab_title"
  private const val FOLLOWING_TAB = "Following"

  val feed = "swipeable_tab_view_pager"
  /** A button of Home's top bar: its bottom is the bar's. */
  val topBar = "news_tab"
  val stories = "reels_tray_container"
  private const val STORIES_DESCRIPTION = "reels tray container"

  val searchBar = "action_bar_search_edit_text"
  val exploreGrid = listOf("grid_card_layout_container", "image_preview")

  /** Instagram calls Reels "clips" internally. */
  val reelsViewer = listOf("clips_viewer_view_pager", "clips_viewer_fragment_container")
  /** The reply bar under a Reel opened from a message. */
  val messageReply = "reply_bar_container_scroll_view"

  val detectors = listOf(
    SectionDetector(
      SectionCatalog.INSTAGRAM_HOME,
      hides = ::home,
      open = { if (onFollowing(it)) setOf(SectionCatalog.FOLLOWING) else emptySet() },
    ),
    SectionDetector(SectionCatalog.INSTAGRAM_STORIES, hides = ::storiesBar),
    SectionDetector(SectionCatalog.INSTAGRAM_EXPLORE, hides = ::explore),
    SectionDetector(
      SectionCatalog.INSTAGRAM_REELS,
      hides = ::reelsOnHome,
      leaves = { s -> viewers(s).any { !isOnHome(s, it) } },
      open = { if (it.area(messageReply) != null) setOf(SectionCatalog.IN_MESSAGES) else emptySet() },
    ),
  )

  /** The posts, from under the top bar and the Stories to the bottom bar. */
  private fun home(s: Screen): List<Rect> {
    val bottom = bottomBar(s)?.top ?: return emptyList()
    if (!onHome(s)) return emptyList()
    val feed = s.area(feed) ?: return emptyList()
    return s.part(maxOf(feed.top, topBarBottom(s), storiesArea(s)?.bottom ?: 0), bottom)
  }

  private fun storiesBar(s: Screen): List<Rect> {
    val bottom = bottomBar(s)?.top ?: return emptyList()
    if (!onHome(s)) return emptyList()
    val stories = storiesArea(s) ?: return emptyList()
    return s.part(maxOf(stories.top, topBarBottom(s)), minOf(stories.bottom, bottom))
  }

  /**
   * The newer Home opens on a Reel, in its For you page: leaving it would close Instagram as soon
   * as it opens. Hidden under the names of the pages, so Following can still be picked.
   */
  private fun reelsOnHome(s: Screen): List<Rect> {
    val bottom = bottomBar(s)?.top ?: return emptyList()
    val viewer = viewers(s).firstOrNull { isOnHome(s, it) }?.let(s::area) ?: return emptyList()
    val pageNames = s.nodes(homeTabTitle).mapNotNull(s::area).filter { it.bottom < s.bounds.centerY() }.maxOfOrNull { it.bottom } ?: 0
    return s.part(maxOf(viewer.top, topBarBottom(s), pageNames), minOf(viewer.bottom, bottom))
  }

  private fun viewers(s: Screen): List<AccessibilityNodeInfo> = reelsViewer.flatMap(s::nodes).filter { s.area(it) != null }

  private fun isOnHome(s: Screen, viewer: AccessibilityNodeInfo): Boolean = s.isInside(viewer, homePager, levels = 8)

  /** The grid under the search bar, which stays usable. */
  private fun explore(s: Screen): List<Rect> {
    val bottom = bottomBar(s)?.top ?: return emptyList()
    val search = s.area(searchBar) ?: return emptyList()
    if (exploreGrid.none { s.area(it) != null }) return emptyList()
    return s.part(search.bottom, bottom)
  }

  private fun bottomBar(s: Screen): Rect? = tabs.firstNotNullOfOrNull(s::area)

  private fun topBarBottom(s: Screen): Int = s.area(topBar)?.bottom ?: 0

  /** Only on Home: elsewhere something else could have the same description. */
  private fun storiesArea(s: Screen): Rect? = s.area(stories) ?: s.described(STORIES_DESCRIPTION).firstNotNullOfOrNull(s::area)

  private fun onHome(s: Screen): Boolean =
    s.area(stories) != null || s.area(homePager) != null ||
      homeTabs.any { id ->
        s.nodes(id).any { tab ->
          s.area(tab) != null &&
            (tab.isSelected || s.nodesIn(tab, tabIcon).any { it.isSelected && it.isVisibleToUser })
        }
      }

  private fun onFollowing(s: Screen): Boolean =
    s.nodes(homeTabTitle).any { it.isSelected && s.area(it) != null && it.text?.trim()?.toString() == FOLLOWING_TAB }
}
