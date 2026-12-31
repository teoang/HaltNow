package io.github.teoang.haltnow.guard.sections

import android.graphics.Rect
import android.view.accessibility.AccessibilityNodeInfo
import io.github.teoang.haltnow.core.AppState
import io.github.teoang.haltnow.core.Conditions
import io.github.teoang.haltnow.core.Profile
import io.github.teoang.haltnow.core.sections.CustomSection
import io.github.teoang.haltnow.core.sections.PageSign
import io.github.teoang.haltnow.core.sections.SectionTarget
import java.time.ZoneOffset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class KnownPagesTest {
  private val pages = KnownPages()

  /** Every way to tell a page. */
  private val targets = listOf(
    page(PageSign.Kind.TITLE, "discover"),
    page(PageSign.Kind.SELECTED, "home"),
    page(PageSign.Kind.ID, "$APP:id/feed_bar"),
    page(PageSign.Kind.LABEL, "find friends"),
    SectionTarget.Page(listOf(PageSign(PageSign.Kind.TITLE, "discover"), PageSign(PageSign.Kind.SELECTED, "home"))),
    SectionTarget.Words(listOf("friends"), wholePage = true),
  )

  @Test fun `a page seen before is covered the same without reading the whole window`() {
    for (target in targets) {
      val rules = rules(target)
      assertTrue("$target: its place isn't known yet", known(rules, feed()).isEmpty())
      val covers = read(rules, feed())
      assertEquals("$target", 1, covers.getValue(1).areas.size)
      assertTrue("$target: another page", known(rules, workout()).isEmpty())
      read(rules, workout())

      val again = feed()
      assertEquals("$target", covers, known(rules, again))
      // This is what makes it fast: an app can take half a second to give all of its views.
      assertEquals("$target: views read one by one", 0, again.childrenRead())
    }
  }

  @Test fun `a page that is covered already isn't looked for`() {
    val rules = rules(targets.first())
    val covers = read(rules, feed())
    assertTrue(SectionReader.readKnown(listOf(SectionReader.Window(1, feed())), rules, covers, pages).covers.isEmpty())
  }

  @Test fun `the place isn't used in a window of another size`() {
    val rules = rules(targets.first())
    read(rules, feed())
    assertTrue(known(rules, feed(Rect(0, 0, 1080, 1200))).isEmpty())
  }

  @Test fun `parts of a page are left to the whole read, as they move`() {
    val rules = rules(SectionTarget.Words(listOf("friends")))
    assertEquals(1, read(rules, feed()).getValue(1).areas.size)
    assertTrue(known(rules, feed()).isEmpty())
  }

  // ---- A fake app with two pages ----

  private fun feed(size: Rect = SCREEN) = window(
    View(Rect(0, 100, 1080, 250), id = "$APP:id/feed_bar", inside = listOf(View(Rect(40, 120, 400, 230), "Discover"))),
    View(Rect(0, 260, 1080, 360), "Find friends"),
    View(Rect(0, 360, 1080, 2200), scrolls = true, inside = List(5) { View(Rect(0, 400 + it * 300, 1080, 650 + it * 300), "Post") }),
    View(tab(0), selected = true, inside = listOf(View(tab(0), "Home"))),
    View(tab(1), inside = listOf(View(tab(1), "Workout"))),
    size = size,
  )

  private fun workout() = window(
    View(Rect(40, 120, 400, 230), "Workout"),
    // The same word, lower than a title is.
    View(Rect(0, 1200, 1080, 1300), "Discover"),
    View(tab(0), inside = listOf(View(tab(0), "Home"))),
    View(tab(1), selected = true, inside = listOf(View(tab(1), "Workout"))),
  )

  private fun tab(i: Int) = Rect(i * 540, 2200, (i + 1) * 540, 2400)

  private fun window(vararg views: View, size: Rect = SCREEN) = View(size, inside = views.toList())

  /** A subclass: Robolectric seals the real ones. */
  private class View(
    private val bounds: Rect,
    private val label: String? = null,
    private val id: String? = null,
    private val selected: Boolean = false,
    private val scrolls: Boolean = false,
    private val inside: List<View> = emptyList(),
  ) : AccessibilityNodeInfo() {
    private var up: View? = null
    private var read = 0

    init {
      inside.forEach { it.up = this }
    }

    private fun all(): List<View> = listOf(this) + inside.flatMap { it.all() }
    fun childrenRead(): Int = all().sumOf { it.read }

    override fun equals(other: Any?) = this === other
    override fun hashCode() = System.identityHashCode(this)
    override fun getPackageName(): CharSequence = APP
    override fun getClassName(): CharSequence = "android.view.View"
    override fun getText(): CharSequence? = label
    override fun getContentDescription(): CharSequence? = null
    override fun getViewIdResourceName(): String? = id
    override fun isSelected() = selected
    override fun isScrollable() = scrolls
    override fun isVisibleToUser() = true
    override fun refresh() = true
    override fun getBoundsInScreen(outBounds: Rect) = outBounds.set(bounds)
    override fun getBoundsInWindow(outBounds: Rect) = outBounds.set(bounds)
    override fun getParent(): AccessibilityNodeInfo? = up
    override fun getParent(prefetchingStrategy: Int): AccessibilityNodeInfo? = up
    override fun getChildCount() = inside.size
    override fun getChild(index: Int): AccessibilityNodeInfo = inside[index].also { read++ }
    override fun getChild(index: Int, prefetchingStrategy: Int): AccessibilityNodeInfo = getChild(index)
    override fun findAccessibilityNodeInfosByText(text: String): MutableList<AccessibilityNodeInfo> =
      all().filterTo(mutableListOf()) { it.label?.contains(text, ignoreCase = true) == true }
    override fun findAccessibilityNodeInfosByViewId(viewId: String): MutableList<AccessibilityNodeInfo> =
      all().filterTo(mutableListOf()) { it.id == viewId }
  }

  private fun page(kind: PageSign.Kind, value: String) = SectionTarget.Page(listOf(PageSign(kind, value)))

  private fun rules(target: SectionTarget) = SectionRules(
    AppState(profiles = listOf(Profile("p", "Work", enabled = true, alwaysOn = true, customSections = listOf(CustomSection("s", APP, target = target))))),
    Conditions(5, ZoneOffset.UTC),
  )

  private fun read(rules: SectionRules, app: View) =
    SectionReader.read(listOf(SectionReader.Window(1, app)), rules, emptyMap(), pages).covers

  private fun known(rules: SectionRules, app: View) =
    SectionReader.readKnown(listOf(SectionReader.Window(1, app)), rules, emptyMap(), pages).covers

  private companion object {
    const val APP = "com.example.app"
    val SCREEN = Rect(0, 0, 1080, 2400)
  }
}
