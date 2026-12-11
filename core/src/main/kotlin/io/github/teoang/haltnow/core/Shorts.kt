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
