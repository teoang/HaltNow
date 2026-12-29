package io.github.teoang.haltnow.core

import io.github.teoang.haltnow.core.ThreatEffect.Cover
import io.github.teoang.haltnow.core.ThreatEffect.Forget
import io.github.teoang.haltnow.core.ThreatEffect.GoBack
import io.github.teoang.haltnow.core.ThreatEffect.GoHome
import io.github.teoang.haltnow.core.ThreatEffect.LookAgain
import io.github.teoang.haltnow.core.ThreatEffect.RestartSettings
import io.github.teoang.haltnow.core.ThreatEffect.Save
import io.github.teoang.haltnow.core.ThreatEffect.TapCancel
import io.github.teoang.haltnow.core.ThreatEffect.TapCard
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ThreatWatchTest {

  private val v = TamperVocab(label = "HaltNow")
  private val appInfo = TamperHit(CriticalPoint.CP06_APP_INFO, TamperDetector.SETTINGS)
  private val location = CriticalPoint.CP02_LOCATION_PERMISSION

  private fun settings(vararg texts: String) = listOf(WindowSnap(TamperDetector.SETTINGS, texts.toList()))
  private val appInfoPage = settings("HaltNow", "Force stop")
  private val cardPage = settings("App displays over other apps", "HaltNow")
  private val cardHit = TamperHit(CriticalPoint.CP30_PLAY_PROTECT_CARD, TamperDetector.SETTINGS)
  private val locationPage = settings("HaltNow", "Ask every time")
  private val dialog = listOf(WindowSnap(TamperDetector.SYSTEM_UI, listOf("Allow USB debugging?")))
  private val nothing = emptyList<WindowSnap>()

  private fun ThreatWatch.sees(windows: List<WindowSnap>, at: Long, free: Set<CriticalPoint> = emptySet()) = seen(windows, free, v, at)

  @Test fun `a page is covered first, then saved and left`() {
    val s = ThreatWatch().sees(appInfoPage, at = 1_000)
    assertEquals(listOf(Cover, Save(appInfo), GoBack(appInfo.point), LookAgain(350)), s.effects)
    assertEquals(appInfo, s.state.threat)
  }

  @Test fun `Back waits 300 ms from the last one`() {
    val open = ThreatWatch().sees(appInfoPage, at = 1_000).state
    assertEquals(listOf(Cover, LookAgain(350)), open.sees(appInfoPage, at = 1_299).effects)
    assertEquals(listOf(Cover, GoBack(appInfo.point), LookAgain(350)), open.sees(appInfoPage, at = 1_300).effects)
  }

  @Test fun `a page of Settings is closed only after restarting it`() {
    val open = ThreatWatch().sees(appInfoPage, at = 1_000).state
    val restarted = open.sees(nothing, at = 1_350)
    assertEquals(listOf(RestartSettings, LookAgain(600)), restarted.effects)
    assertTrue(restarted.state.isOpen)
    val closed = restarted.state.sees(nothing, at = 1_950)
    assertEquals(listOf(GoHome, Forget(appInfo.point)), closed.effects)
    assertFalse(closed.state.isOpen)
  }

  @Test fun `seen again right after a Back it doesn't need another restart, after a new Back it does`() {
    val restarted = ThreatWatch().sees(appInfoPage, at = 1_000).state.sees(nothing, at = 1_350).state
    val tooSoon = restarted.sees(appInfoPage, at = 1_290).state
    assertEquals(GoHome, tooSoon.sees(nothing, at = 1_295).effects.first())
    val again = restarted.sees(appInfoPage, at = 1_950).state
    assertEquals(RestartSettings, again.sees(nothing, at = 2_300).effects.first())
  }

  @Test fun `a threat found on disk starts from scratch`() {
    val s = ThreatWatch().restore(appInfo)
    assertEquals(listOf(LookAgain(0)), s.effects)
    assertEquals(RestartSettings, s.state.sees(nothing, at = 0).effects.first())
    assertTrue(ThreatWatch().restore(null).effects.isEmpty())
    val restarted = s.state.sees(nothing, at = 0).state
    assertEquals(RestartSettings, restarted.restore(appInfo).state.sees(nothing, at = 0).effects.first())
  }

  @Test fun `with Strict mode off an open threat is only forgotten`() {
    assertEquals(listOf(Forget(appInfo.point)), ThreatWatch(threat = appInfo).off().effects)
    assertTrue(ThreatWatch().off().effects.isEmpty())
  }

  @Test fun `until a page is gone what any app does matters`() {
    assertFalse(ThreatWatch().concerns("com.example.other"))
    assertTrue(ThreatWatch(threat = appInfo).concerns("com.example.other"))
    assertTrue(ThreatWatch().concerns(TamperDetector.SETTINGS))
  }

  @Test fun `an opening page is left with Home, and saved once`() {
    val page = TamperHit(CriticalPoint.CP23_NOTIFICATION_SETTINGS, TamperDetector.SETTINGS)
    val s = ThreatWatch().opening(page, free = emptySet())
    assertEquals(listOf(Cover, Save(page), GoHome, LookAgain(350)), s.effects)
    assertEquals(listOf(Cover, GoHome, LookAgain(350)), s.state.opening(page, free = emptySet()).effects)
    val free = ThreatWatch().opening(page, free = setOf(page.point))
    assertTrue(free.effects.isEmpty())
    assertTrue("granted right there, it stays open", free.state.opening(page, free = emptySet()).effects.isEmpty())
  }

  @Test fun `a permission granted on its page leaves it open until it goes away`() {
    val missing = ThreatWatch().sees(locationPage, at = 1_000, free = setOf(location))
    assertTrue(missing.effects.isEmpty())
    val granted = missing.state.sees(locationPage, at = 2_000)
    assertTrue(granted.effects.isEmpty())
    assertTrue("another app may be what took its place", granted.state.concerns("com.example.other"))
    val left = granted.state.sees(nothing, at = 3_000)
    assertFalse(left.state.concerns("com.example.other"))
    assertEquals(Cover, left.state.sees(locationPage, at = 4_000).effects.first())
  }

  @Test fun `a page HaltNow sends the user to has no such grace`() {
    val s = ThreatWatch().sees(appInfoPage, at = 1_000, free = setOf(appInfo.point))
    assertTrue(s.effects.isEmpty())
    assertEquals(Cover, s.state.sees(appInfoPage, at = 2_000).effects.first())
  }

  @Test fun `a card is tapped twice, then its page goes`() {
    val first = ThreatWatch().sees(cardPage, at = 1_000)
    assertEquals(listOf(TapCard(cardHit, v.dismissCard)), first.effects)
    val tapped = first.state.cardTapped(cardHit, found = true, worked = true, v, at = 1_000)
    assertEquals(listOf(LookAgain(400)), tapped.effects)
    assertNull(tapped.state.threat)
    assertEquals(listOf(LookAgain(400)), tapped.state.sees(cardPage, at = 1_299).effects)
    val second = tapped.state.sees(cardPage, at = 1_400)
    assertEquals(listOf(TapCard(cardHit, v.dismissCard)), second.effects)
    val third = second.state.cardTapped(cardHit, found = true, worked = true, v, at = 1_400).state.sees(cardPage, at = 1_800)
    assertEquals(listOf(Cover, Save(cardHit), GoBack(cardHit.point), LookAgain(350)), third.effects)
  }

  @Test fun `each card has its own tries`() {
    var s = ThreatWatch().sees(cardPage, at = 1_000).state
    s = s.cardTapped(cardHit, found = true, worked = true, v, at = 1_000).state.sees(cardPage, at = 1_400).state
    s = s.cardTapped(cardHit, found = true, worked = true, v, at = 1_400).state
    val other = settings("Review app with background location access", "HaltNow")
    assertEquals(listOf(TapCard(TamperHit(CriticalPoint.CP21_LOCATION_CARD, TamperDetector.SETTINGS), v.dismissCard)), s.sees(other, at = 1_800).effects)
  }

  @Test fun `a card without its X goes with its page at once, one whose tap failed after a moment`() {
    val s = ThreatWatch().sees(cardPage, at = 1_000).state
    assertEquals(
      listOf(Cover, Save(cardHit), GoBack(cardHit.point), LookAgain(350)),
      s.cardTapped(cardHit, found = false, worked = false, v, at = 1_000).effects,
    )
    assertEquals(listOf(Cover, Save(cardHit), LookAgain(350)), s.cardTapped(cardHit, found = true, worked = false, v, at = 1_000).effects)
  }

  @Test fun `a card met while closing a page isn't worth a tap`() {
    val s = ThreatWatch(threat = appInfo).sees(cardPage, at = 1_000)
    assertEquals(listOf(Cover, GoBack(appInfo.point), LookAgain(350)), s.effects)
  }

  @Test fun `a confirmation is cancelled, again only after 300 ms from a real tap`() {
    val hit = TamperHit(CriticalPoint.CP28_USB_DEBUGGING, TamperDetector.SYSTEM_UI)
    val s = ThreatWatch().sees(dialog, at = 1_000)
    assertEquals(listOf(Cover, Save(hit), TapCancel(hit, v.cancel), LookAgain(350)), s.effects)
    assertTrue("its button wasn't there", TapCancel(hit, v.cancel) in s.state.sees(dialog, at = 1_100).effects)
    val tapped = s.state.cancelTapped(1_000).state
    assertEquals(listOf(Cover, LookAgain(350)), tapped.sees(dialog, at = 1_299).effects)
    assertTrue(TapCancel(hit, v.cancel) in tapped.sees(dialog, at = 1_300).effects)
    assertEquals(listOf(GoHome, Forget(hit.point)), tapped.sees(nothing, at = 1_350).effects)
  }

  @Test fun `a confirmation in Settings that is back after the restart needs another one`() {
    val page = settings("Allow USB debugging?")
    val restarted = ThreatWatch().sees(page, at = 1_000).state.cancelTapped(1_000).state.sees(nothing, at = 1_350)
    assertEquals(RestartSettings, restarted.effects.first())
    val again = restarted.state.sees(page, at = 1_950).state.cancelTapped(1_950).state
    assertEquals(RestartSettings, again.sees(nothing, at = 2_300).effects.first())
  }
}
