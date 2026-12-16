package io.github.teoang.haltnow.core

/** Where YouTube Shorts are shown (#27). */
object Shorts {
  const val YOUTUBE = "com.google.android.youtube"

  /** View ids of the Shorts player in the YouTube app ("pkg:id/name"). */
  val playerIds: List<String> =
    listOf("reel_player_page_container", "reel_watch_player").map { "$YOUTUBE:id/$it" }

  /** Whether an address bar shows a Shorts page: youtube.com/shorts… on any YouTube host. */
  fun isShortsUrl(bar: CharSequence?): Boolean {
    val text = bar?.toString()?.trim()?.lowercase() ?: return false
    val noScheme = text.substringAfter("://")
    val host = noScheme.substringBefore('/').substringBefore('?')
    val path = noScheme.removePrefix(host)
    return Sites.matches(host, "youtube.com") && (path == "/shorts" || path.startsWith("/shorts/") || path.startsWith("/shorts?"))
  }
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
