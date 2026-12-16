package io.github.teoang.haltnow.ui.home

import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.performClick
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
class QuickBlockDurationsTest {

  @get:Rule val compose = createComposeRule()

  private val started = mutableListOf<Int>()

  private fun assertOneRow() {
    compose.setContent { QuickBlockDurations { started += it } }
    val buttons = compose.onAllNodes(hasClickAction()).fetchSemanticsNodes()
    assertEquals(4, buttons.size)
    val tops = buttons.map { it.boundsInRoot.top }.toSet()
    assertEquals("all buttons on one row", 1, tops.size)
  }

  @Test fun `one row at the default size`() = assertOneRow()

  @Test @Config(fontScale = 1.3f) fun `one row with large text`() = assertOneRow()

  @Test @Config(qualifiers = "w320dp-h640dp") fun `one row on a narrow screen`() = assertOneRow()

  @Test
  fun `each button starts its length`() {
    compose.setContent { QuickBlockDurations { started += it } }
    compose.onAllNodes(hasClickAction()).fetchSemanticsNodes().indices.forEach {
      compose.onAllNodes(hasClickAction())[it].performClick()
    }
    assertEquals(listOf(15, 30, 60, 180), started)
  }
}
