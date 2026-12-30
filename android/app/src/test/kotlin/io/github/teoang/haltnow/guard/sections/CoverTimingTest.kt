package io.github.teoang.haltnow.guard.sections

import io.github.teoang.haltnow.core.sections.CustomSection
import io.github.teoang.haltnow.core.sections.PageSign
import io.github.teoang.haltnow.core.sections.SectionCatalog
import io.github.teoang.haltnow.core.sections.SectionTarget
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CoverTimingTest {
  private val timing = CoverTiming()
  private val page = CustomSection("s1", "com.app", listOf("Secret"), SectionTarget.Page(listOf(PageSign(PageSign.Kind.TITLE, "secret"))))
  private val updates = SectionCatalog.WHATSAPP_UPDATES

  private fun look(start: Long, end: Long, vararg sections: Any, window: Int = 1, views: Int = 0, notVisible: Set<String> = emptySet()) =
    timing.onLooked(start, end, mapOf(window to Found(sections.toSet(), views, notVisible)), kept = setOf(window))[window]

  @Test fun `a slow page counts from the event that came while it was read, without its words`() {
    look(1_000, 1_400, views = 200)
    // The first look started before the page changed.
    timing.onEvent(1_100, contentOnly = true)
    timing.onEvent(1_300, contentOnly = true)
    val new = look(1_480, 2_080, page, views = 214)!!
    assertEquals(
      "hidden com.app page by [TITLE] after 1000 ms: waited 380, read 600 for 214 views, drawn in 20; last look without it 1100 ms before",
      new.text(2_100),
    )
    assertFalse(new.isLate(2_100))
    assertTrue(new.isLate(2_101))
  }

  @Test fun `an app that shows its page late is told apart from a slow look`() {
    timing.onEvent(1_000, contentOnly = false)
    look(1_002, 1_010, notVisible = setOf("list"))
    timing.onEvent(1_300, contentOnly = false)
    look(1_302, 1_310, notVisible = setOf("list"))
    // No event says that it is visible now.
    assertEquals(
      "hidden whatsapp.updates after 148 ms: waited 128, read 10, drawn in 10; last look without it 148 ms before; " +
        "app moving for 450 ms; was there but not visible: list",
      look(1_430, 1_440, updates)!!.text(1_450),
    )
  }

  @Test fun `only what is new is written, and not the time when nothing is covered`() {
    assertEquals("hidden whatsapp.updates after 15 ms: waited 0, read 10, drawn in 5", look(1_000, 1_010, updates)!!.text(1_015))
    assertEquals(null, look(1_100, 1_110, updates))
    timing.onEvent(1_200, contentOnly = true)
    timing.reset()
    timing.onEvent(60_000, contentOnly = true)
    assertEquals("hidden whatsapp.updates after 20 ms: waited 5, read 10, drawn in 5", look(60_005, 60_015, updates)!!.text(60_020))
  }
}
