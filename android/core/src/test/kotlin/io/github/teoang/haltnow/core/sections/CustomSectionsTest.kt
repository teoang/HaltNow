@file:OptIn(UsersOwn::class)

package io.github.teoang.haltnow.core.sections

import io.github.teoang.haltnow.core.AppState
import io.github.teoang.haltnow.core.BlockEngine
import io.github.teoang.haltnow.core.DiagnosticText
import io.github.teoang.haltnow.core.Profile
import io.github.teoang.haltnow.core.SetCustomSection
import io.github.teoang.haltnow.core.StateCodec
import io.github.teoang.haltnow.core.TimeDelay
import io.github.teoang.haltnow.core.UsersOwn
import io.github.teoang.haltnow.core.at
import io.github.teoang.haltnow.core.cond
import io.github.teoang.haltnow.core.strict
import io.github.teoang.haltnow.core.work
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The sections the user makes (BETA): finding them again, and what removing them costs. */
class CustomSectionsTest {

  // ---- A screen of 1000 x 2000 ----

  private class Maker {
    val nodes = ArrayList<ViewNode>()

    fun add(
      kind: String, box: Box, id: String? = null, text: String? = null, selected: Boolean = false, clickable: Boolean = false,
      scrolls: Boolean = false, field: Boolean = false, parent: Int = 0, inside: (Int) -> Unit = {},
    ): Int {
      val at = nodes.size
      nodes += ViewNode(if (at == 0) -1 else parent, kind, box, id, text, isSelected = selected, isClickable = clickable, scrolls = scrolls, isField = field)
      inside(at)
      return at
    }
  }

  private fun screen(content: Maker.() -> Unit) = ViewTree(1000, 2000, Maker().apply { add("FrameLayout", Box(0, 0, 1000, 2000)); content() }.nodes)

  /** A feed with a title, [posts], and a bar where [tab] is selected. Without ids, like in React Native. */
  private fun feed(title: String, tab: String, posts: List<String>, scrolledBy: Int = 0) = screen {
    add("TextView", Box(0, 100, 1000, 200), text = title)
    add("ScrollView", Box(0, 200, 1000, 1800), scrolls = true) { list ->
      posts.forEachIndexed { i, text ->
        val top = 200 + i * 500 - scrolledBy
        add("ViewGroup", Box(0, top, 1000, top + 500), parent = list) { post ->
          add("TextView", Box(0, top, 1000, top + 300), text = text, parent = post)
          add("Button", Box(0, top + 400, 200, top + 500), text = "Like", clickable = true, parent = post)
        }
      }
    }
    listOf("Home", "Workout", "Profile").forEachIndexed { i, t ->
      add("Button", Box(i * 300, 1800, i * 300 + 300, 2000), text = t, selected = t == tab, clickable = true)
    }
  }

  private val home = feed("Home", "Home", listOf("A run by a friend", "My party", "Modern art"))
  private val discover = feed("Discover", "Home", listOf("Somebody else", "More people"))
  private val profile = feed("Me", "Profile", listOf("My stats", "My year"))

  private fun hides(target: SectionTarget, tree: ViewTree) = ViewFinder.hides(target, tree)
  private fun ViewTree.like(post: Int) = nodes.indices.filter { nodes[it].text == "Like" }[post]

  @Test fun `one view is found again, also as small as a button`() {
    val tab = home.nodes.indexOfFirst { it.text == "Workout" }
    assertEquals(tab, ViewFinder.at(home, 400, 1900).first())
    assertEquals(listOf(Box(300, 1800, 600, 2000)), hides(SectionTarget.OneView(ViewFinder.mark(home, tab)), profile))
  }

  @Test fun `the same button of every post is hidden only when asked`() {
    val one = ViewFinder.mark(home, home.like(1))
    val all = ViewFinder.mark(home, home.like(1), all = true)
    assertEquals(listOf(Box(0, 1100, 200, 1200)), hides(SectionTarget.OneView(one), home))
    assertEquals(3, hides(SectionTarget.OneView(all), home).size)
  }

  @Test fun `an id used many times needs something more`() {
    val rows = screen { repeat(3) { add("Row", Box(0, it * 100, 1000, it * 100 + 100), id = "row", text = listOf("One", "Two", "3 new")[it]) } }
    for (i in 1..3) assertEquals(listOf(i), ViewFinder.find(rows, ViewFinder.mark(rows, i)))
    assertEquals(3, ViewFinder.find(rows, ViewFinder.mark(rows, 1, all = true)).size)
  }

  @Test fun `a page is told from the one to keep, even inside the same tab`() {
    val signs = ViewFinder.signsOnlyIn(discover, listOf(home))
    assertEquals(PageSign(PageSign.Kind.TITLE, "discover"), signs.first())
    val page = SectionTarget.Page(signs.take(1))
    assertEquals(listOf(Box(0, 200, 1000, 1800)), hides(page, discover))
    assertTrue(hides(page, home).isEmpty())
    assertTrue(hides(page, profile).isEmpty())
  }

  @Test fun `the selected tab tells a page better than its title`() {
    assertEquals(PageSign(PageSign.Kind.SELECTED, "profile"), ViewFinder.signsOnlyIn(profile, listOf(home)).first())
  }

  @Test fun `two pages that look the same can't be told apart`() {
    assertTrue(ViewFinder.signsOnlyIn(home, listOf(home)).isEmpty())
    assertTrue(hides(SectionTarget.Page(emptyList()), home).isEmpty())
  }

  @Test fun `a word hides the post it is in, whole words only`() {
    assertEquals(listOf(Box(0, 1200, 1000, 1700)), hides(SectionTarget.Words(listOf("ART")), home))
    assertTrue(hides(SectionTarget.Words(listOf("par", " ")), home).isEmpty())
    // What is behind the title stays behind it.
    val scrolled = feed("Home", "Home", listOf("Modern art", "Other"), scrolledBy = 100)
    assertEquals(listOf(Box(0, 200, 1000, 600)), hides(SectionTarget.Words(listOf("art")), scrolled))
  }

  @Test fun `a word hides only its button, or the whole page`() {
    assertEquals(listOf(Box(300, 1800, 600, 2000)), hides(SectionTarget.Words(listOf("workout")), home))
    assertEquals(listOf(Box(0, 200, 1000, 1800)), hides(SectionTarget.Words(listOf("discover"), wholePage = true), discover))
    assertTrue(hides(SectionTarget.Words(listOf("discover"), wholePage = true), home).isEmpty())
  }

  @Test fun `words without spaces between them are found, and what is typed is not`() {
    val s = screen {
      add("TextView", Box(0, 0, 1000, 100), text = "今日のおすすめ動画")
      add("EditText", Box(0, 100, 1000, 200), text = "art", field = true)
    }
    assertEquals(1, hides(SectionTarget.Words(listOf("おすすめ")), s).size)
    assertTrue(hides(SectionTarget.Words(listOf("art")), s).isEmpty())
  }

  // ---- In a profile ----

  private val section = CustomSection("s1", "com.app", listOf("Secret name"), SectionTarget.Words(listOf("secret")))
  private val now = at("2026-12-09T10:00")

  private fun with(s: CustomSection, p: Profile = work()): AppState = strict(p.copy(customSections = listOf(s)))
  private fun submit(state: AppState, to: CustomSection?) = TimeDelay.submit(state, SetCustomSection("work", "s1", to), now) { "p" }.state

  @Test fun `one being tried goes at once, one that was kept waits`() {
    val tried = submit(strict(work()), section.copy(isTest = true))
    assertTrue(tried.profiles.single().customSections.single().isTest)
    assertTrue(submit(tried, null).profiles.single().customSections.isEmpty())

    val kept = submit(tried, section)
    assertEquals(listOf(section), kept.profiles.single().customSections)
    // Neither removing it nor making it a test again is a way out, nor hiding something else instead.
    for (to in listOf(null, section.copy(isTest = true), section.copy(target = SectionTarget.Words(listOf("other"))))) {
      val next = submit(kept, to)
      assertEquals(listOf(section), next.profiles.single().customSections)
      assertEquals(1, next.pending.size)
    }
  }

  @Test fun `it is hidden while the profile blocks, one being tried always`() {
    val evening = cond("2026-12-09T20:00")
    assertEquals(1, BlockEngine.customSections(with(section), cond("2026-12-09T10:00")).size)
    assertTrue(BlockEngine.customSections(with(section), evening).isEmpty())
    assertEquals(1, BlockEngine.customSections(with(section.copy(isTest = true)), evening).size)
  }

  @Test fun `labels inside a container list its distinct controls, without text fields`() {
    val s = screen {
      add("LinearLayout", Box(0, 0, 1000, 200)) { bar ->
        add("ImageButton", Box(0, 0, 200, 200), text = "Account", parent = bar)
        add("ImageButton", Box(200, 0, 400, 200), text = "Tabs", parent = bar) { tabs ->
          add("TextView", Box(250, 50, 350, 150), text = "3", parent = tabs)
        }
        add("EditText", Box(400, 0, 700, 200), text = "typed secret", field = true, parent = bar)
        add("ImageButton", Box(700, 0, 900, 200), text = "More options", parent = bar)
        add("ImageButton", Box(900, 0, 1000, 200), text = "account", parent = bar)
      }
    }
    assertEquals(listOf("Account", "Tabs", "More options"), s.labelsIn(1))
    assertEquals(listOf("Tabs"), s.labelsIn(3))
  }

  @Test fun `it is saved whole, and never written in the log`() {
    val targets = listOf(
      section.target,
      SectionTarget.OneView(ViewFinder.mark(home, home.like(1), all = true)),
      SectionTarget.Page(listOf(PageSign(PageSign.Kind.TITLE, "secret"))),
    )
    for (t in targets) {
      val state = with(section.copy(target = t, labels = listOf("Secret one", "Secret two")))
      assertEquals(state.profiles, StateCodec.decode(StateCodec.encode(state)).profiles)
      val log = DiagnosticText.customSection(state.profiles.single().customSections.single())
      assertFalse(log, log.contains("secret", ignoreCase = true))
    }
  }
}
