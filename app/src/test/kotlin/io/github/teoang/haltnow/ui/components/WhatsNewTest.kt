package io.github.teoang.haltnow.ui.components

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.LinkAnnotation
import org.junit.Assert.assertEquals
import org.junit.Test

class WhatsNewTest {

  @Test fun `parseReleaseNotes groups flat bullets under default heading and respects markdown headings`() {
    val flat = parseReleaseNotes(
      """
      - Add onboarding flow (#68)
      - Fix update card layout
      """.trimIndent(),
      defaultHeading = "New features",
    )
    assertEquals(
      listOf(ReleaseSection("New features", listOf("Add onboarding flow (#68)", "Fix update card layout"))),
      flat,
    )

    val sectioned = parseReleaseNotes(
      """
      ## New features
      - Add Emergency Mode (#69)

      ## Bug fixes
      - Fix restricted settings step (#68)
      """.trimIndent(),
      defaultHeading = "New features",
    )
    assertEquals(
      listOf(
        ReleaseSection("New features", listOf("Add Emergency Mode (#69)")),
        ReleaseSection("Bug fixes", listOf("Fix restricted settings step (#68)")),
      ),
      sectioned,
    )
  }

  @Test fun `linkifyIssues attaches clickable GitHub issue URLs only to issue numbers`() {
    val opened = mutableListOf<String>()
    val annotated = linkifyIssues(
      "Add onboarding flow (#68) and emergency mode (#69), plus #65–#80",
      repo = "teoang/HaltNow",
      linkColor = Color.Blue,
      onOpenUrl = { opened += it },
    )

    val links = annotated.getLinkAnnotations(0, annotated.length)
    assertEquals(4, links.size)
    val urls = links.map { (it.item as LinkAnnotation.Url).url }
    assertEquals(
      listOf(
        "https://github.com/teoang/HaltNow/issues/68",
        "https://github.com/teoang/HaltNow/issues/69",
        "https://github.com/teoang/HaltNow/issues/65",
        "https://github.com/teoang/HaltNow/issues/80",
      ),
      urls,
    )
    assertEquals("#68", annotated.text.substring(links[0].start, links[0].end))

    val first = links[0].item as LinkAnnotation.Url
    first.linkInteractionListener?.onClick(first)
    assertEquals(listOf("https://github.com/teoang/HaltNow/issues/68"), opened)
  }
}
