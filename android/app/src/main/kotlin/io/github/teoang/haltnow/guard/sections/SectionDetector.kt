package io.github.teoang.haltnow.guard.sections

import android.graphics.Rect
import io.github.teoang.haltnow.core.sections.AppSection
import io.github.teoang.haltnow.core.sections.SectionException

/**
 * How [section] is found on screen, and what blocks it. Hiding is better than leaving, as the rest
 * of the screen stays usable: [leaves] is for what fills the screen, or can't be covered well.
 * A section can have both.
 *
 * View ids aren't documented, and an update of the app can rename them: a section not found is
 * not blocked, and nothing else must be blocked by mistake.
 */
class SectionDetector(
  val section: AppSection,
  /** The areas to cover, empty when the section isn't shown. Null: it is never covered. */
  val hides: ((Screen) -> List<Rect>)? = null,
  /** Whether the section is shown and must be left, with Back. Null: it is never left. */
  val leaves: ((Screen) -> Boolean)? = null,
  /** Which of the section's exceptions is on screen. */
  val open: (Screen) -> Set<SectionException> = { emptySet() },
)

/** Every detector, in the order they are checked. */
internal object SectionDetectors {
  val all: List<SectionDetector> =
    YouTubeSections.detectors + InstagramSections.detectors + WhatsAppSections.detectors + FacebookSections.detectors +
      TikTokSections.detectors + SnapchatSections.detectors + XSections.detectors + PinterestSections.detectors
}
