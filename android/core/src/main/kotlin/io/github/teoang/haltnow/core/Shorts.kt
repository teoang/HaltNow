package io.github.teoang.haltnow.core

/** Where YouTube Shorts and Subscriptions are shown (#27). */
object Shorts {
  const val YOUTUBE = "com.google.android.youtube"

  /** View ids of the Shorts player in the YouTube app ("pkg:id/name"). */
  val playerIds: List<String> =
    listOf("reel_player_page_container", "reel_watch_player").map { "$YOUTUBE:id/$it" }

  /**
   * The YouTube app's bottom bar: one button per tab, named by its label, the open one selected.
   * The tabs have no ids of their own, so Subscriptions is told by its label: English only.
   */
  val tabBarId: String = "$YOUTUBE:id/pivot_bar"
  val subscriptionsTabs: Set<String> = setOf("Subscriptions")

  /** Whether the open tab, by its label ([selected]: the labels of the selected buttons), is Subscriptions. */
  fun isSubscriptionsTab(selected: List<String>): Boolean = selected.any { it in subscriptionsTabs }

  /** Whether an address bar shows the Subscriptions page: youtube.com/feed/subscriptions on any YouTube host. */
  fun isSubscriptionsUrl(bar: CharSequence?): Boolean {
    val a = Sites.parse(bar?.toString() ?: return false) ?: return false
    if (!Sites.matches(a.host, "youtube.com")) return false
    return a.path.trimEnd('/') == "/feed/subscriptions"
  }

  /** Whether an address bar shows a Shorts page: youtube.com/shorts… on any YouTube host. */
  fun isShortsUrl(bar: CharSequence?): Boolean {
    val text = bar?.toString()?.trim()?.lowercase() ?: return false
    val noScheme = text.substringAfter("://")
    val host = noScheme.substringBefore('/').substringBefore('?')
    val path = noScheme.removePrefix(host)
    return Sites.matches(host, "youtube.com") && (path == "/shorts" || path.startsWith("/shorts/") || path.startsWith("/shorts?"))
  }
}

/**
 * WhatsApp's Updates and Communities tabs. View ids ("pkg:id/name") seen in WhatsApp 2.26.49 on
 * a Pixel 9; not documented: a WhatsApp update can rename them. They don't depend on the language.
 */
object WhatsApp {
  const val PACKAGE = "com.whatsapp"

  /**
   * Updates: the tab's list (statuses and channels), the status viewer (reached from the tab, from
   * a contact's photo in Chats or from a notification), and the parts of a channel's messages that
   * chats don't have (its forward counter and quick-forward button).
   */
  val updatesIds: List<String> = listOf(
    "updates_list",
    "playback_pager",
    "newsletter_quick_forwarding_pill_container_key",
    "newsletter_forward_counter_text_key",
  ).map { "$PACKAGE:id/$it" }

  /** The Communities tab. The groups of a community stay in Chats, like any group. */
  val communitiesIds: List<String> =
    listOf("community_fragment", "community_recycler_view").map { "$PACKAGE:id/$it" }
}

/** Where Instagram Reels are shown. */
object Reels {
  const val INSTAGRAM = "com.instagram.android"

  /**
   * View ids of the full-screen Reels viewer in the Instagram app ("pkg:id/name"). Instagram
   * calls Reels "clips" internally. Not documented: an Instagram update can rename them.
   */
  val viewerIds: List<String> =
    listOf("clips_viewer_view_pager", "clips_viewer_fragment_container").map { "$INSTAGRAM:id/$it" }

  /** Whether an address bar shows a Reels page: instagram.com/reel/… or /reels/… on any Instagram host. */
  fun isReelsUrl(bar: CharSequence?): Boolean {
    val a = Sites.parse(bar?.toString() ?: return false) ?: return false
    if (!Sites.matches(a.host, "instagram.com")) return false
    val first = a.path.removePrefix("/").substringBefore('/')
    return first == "reel" || first == "reels"
  }
}
