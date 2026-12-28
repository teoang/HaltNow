package io.github.teoang.haltnow.guard.sections

import android.graphics.Rect
import io.github.teoang.haltnow.core.sections.SectionCatalog

/** Where the sections of the TikTok app are. */
internal object TikTokSections {
  val viewer = "view_pager_layout_wrapper"
  /** TikTok says it isn't visible even while it is. */
  val video = "long_press_layout"

  val detectors = listOf(SectionDetector(SectionCatalog.TIKTOK_VIDEOS, hides = ::videos))

  /** The videos that fill the screen. Not left with Back: TikTok opens on them, so it would close. */
  private fun videos(s: Screen): List<Rect> {
    val r = s.area(viewer) ?: return emptyList()
    if (r.width() < s.bounds.width() * 0.9 || r.height() < s.bounds.height() * 0.75) return emptyList()
    return if (s.nodes(video).isEmpty()) emptyList() else s.aboveBottomBar(r)
  }
}
