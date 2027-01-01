package io.github.teoang.haltnow.diagnostics

import io.github.teoang.haltnow.core.Aliases
import io.github.teoang.haltnow.core.AppState
import io.github.teoang.haltnow.core.BlockReason
import io.github.teoang.haltnow.core.Profile
import io.github.teoang.haltnow.core.UsersOwn
import io.github.teoang.haltnow.core.Banner
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ShownTest {

  private val work = Profile(id = "a", name = "Work", emoji = "work", sites = setOf("example.com"))
  private val home = Profile(id = "b", name = "Home")
  private val state = AppState(profiles = listOf(work, home))

  @After fun off() {
    Shown.turn(false)
    Aliases.clear()
  }

  @Test fun `only the names the user shows are there, in any sentence`() {
    assertEquals("Work", Shown.name(work))
    Shown.turn(true)
    Shown.learn(state)
    val text = "Blocked by ${Shown.name(work)} and ${Shown.name(home)}: ${Shown.site("example.com")}"
    assertFalse(listOf("Work", "Home", "example").any { it in text || it in Shown.plain(text) })
    assertEquals(null, Shown.emoji(work))
    Shown.show(Shown.ofField(work))
    // The text made before shows it too: the block screen is already there when its eye is tapped.
    assertTrue(Shown.plain(text).startsWith("Blocked by Work and "))
    assertFalse("Home" in Shown.plain(text) || "example" in Shown.plain(text))
    assertEquals("work", Shown.emoji(work))
    Shown.learn(state.copy(profiles = listOf(work.copy(name = "Office"), home)))
    assertTrue("Office" in Shown.plain(text))
    Shown.show(Shown.ofField(work), false)
    assertFalse("Office" in Shown.plain(text))
  }

  /** Statistics and the check of whether the banner is the same one read it: Diagnostic mode can't change them. */
  @OptIn(UsersOwn::class)
  @Test fun `a block screen hides the website only when shown`() {
    val b = Banner.Blocked("example.com", BlockReason(BlockReason.Kind.LISTED_SITE, "a", "Work"), isSite = true)
    assertEquals("example.com", Shown.blocked(b))
    Shown.turn(true)
    Shown.learn(state)
    assertFalse("example" in Shown.plain(Shown.blocked(b)))
    assertEquals("example.com", b.what)
    assertEquals("Chrome", Shown.blocked(Banner.Blocked("Chrome", b.reason)))
  }

  @OptIn(UsersOwn::class)
  @Test fun `showing the name of a profile doesn't show its reason`() {
    val p = work.copy(reason = "Less drinking")
    assertEquals("Less drinking", Shown.reason(p))
    assertEquals(null, Shown.reason(home))
    Shown.turn(true)
    Shown.learn(AppState(profiles = listOf(p)))
    Shown.show(Shown.ofField(p))
    assertFalse("drinking" in Shown.plain(Shown.reason(p)!!))
    Shown.show(Shown.ofReason(p))
    assertEquals("Less drinking", Shown.plain(Shown.reason(p)!!))
  }

  @Test fun `each time it starts with everything hidden`() {
    Shown.turn(true)
    Shown.learn(state)
    Shown.showAll(true)
    assertTrue(Shown.areAllShown)
    // Not after a pause, when it's still the same log.
    Shown.turn(false, keepNames = true)
    Shown.turn(true, keepNames = true)
    assertTrue(Shown.areAllShown)
    Shown.turn(false)
    Shown.turn(true)
    assertTrue(Shown.names.isEmpty())
  }
}
