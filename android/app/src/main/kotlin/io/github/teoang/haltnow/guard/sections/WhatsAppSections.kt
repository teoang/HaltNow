package io.github.teoang.haltnow.guard.sections

import android.graphics.Rect
import io.github.teoang.haltnow.core.sections.SectionCatalog

/**
 * Where the sections of the WhatsApp app are. Ids seen in WhatsApp 2.26.49 on a Pixel 9; they
 * don't depend on the language.
 */
internal object WhatsAppSections {
  /** The Updates tab: statuses and channels. */
  val updates = "updates_list"
  /**
   * What opens over the whole screen: the status viewer (reached from the tab, from a contact's
   * photo in Chats or from a notification), and the parts of a channel's messages that chats don't
   * have (its forward counter and quick-forward button). Left and not hidden: a hidden status would
   * go on playing, and count as seen.
   */
  val opened = listOf(
    "playback_pager",
    "newsletter_quick_forwarding_pill_container_key",
    "newsletter_forward_counter_text_key",
  )
  val communities = listOf("community_recycler_view", "community_fragment")

  val detectors = listOf(
    SectionDetector(
      SectionCatalog.WHATSAPP_UPDATES,
      hides = { tab(it, listOf(updates)) },
      leaves = { it.shows(opened) },
    ),
    SectionDetector(SectionCatalog.WHATSAPP_COMMUNITIES, hides = { tab(it, communities) }),
  )

  private fun tab(s: Screen, ids: List<String>): List<Rect> =
    ids.firstNotNullOfOrNull(s::area)?.let(s::aboveBottomBar).orEmpty()
}
