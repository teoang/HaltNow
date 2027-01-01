package io.github.teoang.haltnow.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/** What can't be seen from outside the guard: late taps and timers, and who wins between two covers. */
class CoverTest {
  private val pause = Opening(pauseSeconds = 10, choices = emptyList(), breakMinutes = null, leftMs = null)
  private val blocked = Banner.Blocked("App", BlockReason(BlockReason.Kind.LISTED_APP))
  private val on = setOf("app")

  private fun waiting(from: Covers = Covers(), pkg: String = "app", at: Long = 10_000) =
    from.ask(pkg, pause, splitScreen = false, isFocused = true, at)!!.state

  private fun block(from: Covers, at: Long, pinned: Boolean = false, protectedOpen: Boolean = false) =
    from.block("app", blocked, Leave.HOME, Reopen.App("app"), at, pinned, isShown = from.cover != Cover.None, protectedOpen)

  @Test fun `a tap or a timer of a wait that is over does nothing`() {
    val first = waiting()
    val id = (first.cover as Cover.Waiting).id
    val second = waiting(first, "other")
    for (step in listOf(second.open(id, 5), second.refuse(id), second.goodbyeOver(id))) {
      assertSame(second, step.state)
      assertEquals(emptyList<CoverEffect>(), step.effects)
    }
  }

  @Test fun `the goodbye of one app doesn't uncover the next`() {
    val first = waiting()
    val id = (first.cover as Cover.Waiting).id
    val blockedMeanwhile = block(first.refuse(id).state, at = 11_000).state
    assertEquals(blocked, blockedMeanwhile.goodbyeOver(id).state.cover)
  }

  @Test fun `a second tap after giving up changes nothing`() {
    val first = waiting()
    val id = (first.cover as Cover.Waiting).id
    val goodbye = first.refuse(id).state
    for (step in listOf(goodbye.open(id, 5), goodbye.refuse(id))) {
      assertSame(goodbye, step.state)
      assertEquals(emptyList<CoverEffect>(), step.effects)
    }
  }

  @Test fun `a block during a wait ends it before the banner is up`() {
    val step = block(waiting(), at = 11_000)
    assertEquals(CoverEffect.EndWait("app", opened = false), step.effects.first())
    assertEquals(CoverEffect.ShowBanner(blocked, fresh = false), step.effects[1])
    assertFalse(step.state.isWaiting)
  }

  @Test fun `a block takes the place of a check in, and its late answers do nothing`() {
    val asked = Covers().checkIn("app").state
    val id = (asked.cover as Cover.CheckIn).id
    val banner = block(asked, at = 11_000).state
    assertEquals(blocked, banner.cover)
    for (step in listOf(banner.keepGoing(id), banner.doneWith(id, inSmallWindow = false), banner.checkIn("app"))) assertSame(banner, step.state)
  }

  @Test fun `a wait can't be closed like a banner`() {
    val w = waiting()
    assertSame(w, w.close(11_000, protectedOpen = false, isPinned = { false }).state)
  }

  @Test fun `the banner is up before the app is left, and is shown again if it isn't on the screen`() {
    val step = block(Covers(), at = 10_000)
    assertEquals(
      listOf(CoverEffect.ShowBanner(blocked, fresh = true), CoverEffect.GoAway("app", Leave.HOME), CoverEffect.CountUsage),
      step.effects,
    )
    val lost = step.state.block("app", blocked, Leave.HOME, null, 10_100, pinned = false, isShown = false, protectedOpen = false)
    assertTrue(CoverEffect.ShowBanner(blocked, fresh = true) in lost.effects)
  }

  @Test fun `a protected screen holds its banner, whatever was blocked before`() {
    val s = block(Covers(), at = 10_000).state.show(Banner.Protected, null, isShown = true).state
    assertNull("nothing to go back to", s.reopen)
    assertEquals(Banner.Protected, s.close(11_000, protectedOpen = true, isPinned = { false }).state.cover)
    assertEquals(Cover.None, s.close(11_000, protectedOpen = false, isPinned = { false }).state.cover)
  }

  private val protectedUp = Covers().show(Banner.Protected, null, isShown = false).state

  @Test fun `while a protected screen is open a blocked app changes nothing`() {
    for (pinned in listOf(false, true)) {
      val step = block(protectedUp, at = 10_000, pinned, protectedOpen = true)
      assertSame(protectedUp, step.state)
      assertEquals(emptyList<CoverEffect>(), step.effects)
    }
  }

  @Test fun `once it is closed a blocked app is left behind the same banner`() {
    val step = block(protectedUp, at = 10_000)
    assertEquals(Banner.Protected, step.state.cover)
    assertEquals(listOf(CoverEffect.GoAway("app", Leave.HOME), CoverEffect.CountUsage), step.effects)
    val again = block(step.state, at = 10_100)
    assertEquals(listOf(CoverEffect.AlreadyAsked(Leave.HOME, 100)), again.effects)
  }

  @Test fun `once it is closed a pinned app says how to unpin it`() {
    assertEquals(blocked.copy(pinned = true), block(protectedUp, at = 10_000, pinned = true).state.cover)
  }

  @Test fun `an app that asks first waits for the banner of a protected screen to be closed`() {
    assertSame(protectedUp, waiting(protectedUp))
    val closed = protectedUp.close(11_000, protectedOpen = false, isPinned = { false })
    assertTrue(CoverEffect.LookAgain(Covers.LOOK_AGAIN_MS, settings = true) in closed.effects)
    assertTrue(waiting(closed.state).isWaiting)
  }

  @Test fun `a new wait asks again also the app that had passed`() {
    val w = waiting()
    val open = w.open((w.cover as Cover.Waiting).id, null).state
    assertTrue(open.hasPassed("app", 20_000))
    assertFalse(waiting(open).hasPassed("app", 20_000))
  }

  @Test fun `with the screen off an app in use starts being away`() {
    val w = waiting()
    val open = w.open((w.cover as Cover.Waiting).id, null).state.followPassed(on, 20_000)
    val off = open.screenOff(30_000).state
    assertTrue(off.hasPassed("app", 90_000))
    assertFalse(off.hasPassed("app", 90_001))
    assertTrue("back in time", off.followPassed(on, 60_000).hasPassed("app", 500_000))
  }

  @Test fun `an app just sent away is late, for longer when another one is in front`() {
    val s = block(Covers(blockedApp = "app"), at = 10_000).state.close(20_000, protectedOpen = false, isPinned = { false }).state
    assertTrue(s.isLate("app", emptySet(), 20_700))
    assertFalse(s.isLate("app", emptySet(), 20_701))
    assertTrue(s.isLate("app", setOf("other"), 23_000))
    assertFalse(s.isLate("app", setOf("other"), 23_001))
    assertFalse("it is on the screen", s.isLate("app", on, 20_701))
    assertFalse(s.isLate("other", emptySet(), 20_000))
  }

  @Test fun `events are late right after HaltNow is opened from a banner`() {
    val s = Covers().leftForHaltNow(10_000)
    assertTrue(s.isLate("any", emptySet(), 13_000))
    assertFalse(s.isLate("any", emptySet(), 13_001))
  }

  @Test fun `a page is left with Back three times, then with Home`() {
    val tries = generateSequence(Backs().next()) { it.next() }.take(4).toList()
    assertEquals(listOf(Leave.BACK, Leave.BACK, Leave.BACK, Leave.HOME), tries.map { it.leave(isFocused = true) })
    assertEquals("Back would go to the other window", Leave.HOME, tries.first().leave(isFocused = false))
  }
}
