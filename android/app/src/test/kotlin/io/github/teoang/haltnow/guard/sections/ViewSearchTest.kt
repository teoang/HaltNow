package io.github.teoang.haltnow.guard.sections

import android.view.accessibility.AccessibilityNodeInfo
import java.util.concurrent.CountDownLatch
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.TimeUnit
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class ViewSearchTest {
  private val search = ViewSearch()
  private val asked = CopyOnWriteArrayList<String>()

  @After fun close() = search.destroy()

  private fun root(onAsk: (String) -> Unit = {}) = object : AccessibilityNodeInfo() {
    override fun getPackageName(): CharSequence = "app"
    override fun findAccessibilityNodeInfosByViewId(viewId: String): MutableList<AccessibilityNodeInfo> {
      asked += viewId
      onAsk(viewId)
      return if (viewId == "none") mutableListOf() else mutableListOf(this)
    }
  }

  @Test fun `a quick app is only asked what is needed, once`() {
    search.begin(root(), busy = false).run { invoke("a"); invoke("b"); end() }
    asked.clear()
    search.begin(root(), busy = false).run { invoke("a"); invoke("a"); end() }
    assertEquals(listOf("a"), asked)
  }

  @Test fun `a busy app is asked everything at the same time`() {
    val ids = listOf("a", "b", "none")
    search.begin(root(), busy = false).run { ids.forEach(::invoke); end() }
    // Nobody gets an answer until all have asked: one by one, this would never end.
    val all = CountDownLatch(ids.size)
    var together = true
    val busy = root { all.countDown(); if (!all.await(5, TimeUnit.SECONDS)) together = false }
    val look = search.begin(busy, busy = true)
    assertEquals(listOf(1, 1, 0), ids.map { look(it).size })
    look.end()
    assertTrue(together)
  }
}
