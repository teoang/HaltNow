package io.github.teoang.haltnow.core

import java.time.ZoneId
import java.time.ZonedDateTime
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** `Pause before opening` and `Time per use`. */
class OpeningsTest {
  private val zone = ZoneId.of("Europe/Rome")
  private val now = ZonedDateTime.of(2026, 12, 9, 10, 0, 0, 0, zone).toInstant().toEpochMilli()
  private val day = "2026-12-09"
  private val ig = "com.instagram.android"
  private val tiktok = "com.zhiliaoapp.musically"
  private val social = "social"
  private val both = AppRule.limited(60, null).copy(pauseSeconds = 10, breakMinutes = 60)

  @After fun resetCategories() {
    Categories.byPackage = emptyMap()
  }

  private fun state(p: Profile = Profile("p", "Work", enabled = true, alwaysOn = true, appRules = mapOf(ig to both))) =
    AppState(profiles = listOf(p), settings = Settings(delaySeconds = 3600))

  private fun at(minutes: Int, used: Int, sessions: Map<String, UseSession> = emptyMap(), category: Int = 0) = Conditions(
    now + minutes * MINUTE_MS,
    zone,
    UsageLedger(mapOf("p" to ProfileUsage(day, mapOf(ig to used * MINUTE_MS), msByCategory = mapOf(social to category * MINUTE_MS))), sessions = sessions),
  )

  private fun AppState.reason(pkg: String, c: Conditions) = BlockEngine.decideApp(this, pkg, c, emptySet())

  @Test fun `the time chosen is counted in use, then the app is blocked for a while`() {
    val s = state()
    assertEquals(Opening(10, listOf(5, 10, 15), 60, null), Openings.of(s, ig, at(0, used = 20)))
    val chosen = Openings.start(s, ig, 10, at(0, used = 20)).sessions
    // Out of the app for half an hour: only the use counts. Opened again it waits, but doesn't ask.
    val later = at(30, used = 24, chosen)
    assertEquals(chosen, Openings.update(s, later))
    assertEquals(Opening(10, emptyList(), 60, 6 * MINUTE_MS), Openings.of(s, ig, later))
    assertEquals(6 * MINUTE_MS, BlockingNow.nextLimitIn(s, later, setOf(ig)))
    // Used up: blocked for an hour, also after a restart, then it asks again.
    val over = Openings.update(s, at(40, used = 30, chosen))
    val saved = StateCodec.decodeUsage(StateCodec.encodeUsage(UsageLedger(sessions = over))).sessions
    val reason = s.reason(ig, at(99, used = 30, saved))!!
    assertEquals(BlockReason.Kind.BREAK, reason.kind)
    assertEquals(now + 100 * MINUTE_MS, reason.until)
    assertEquals(emptyMap<String, UseSession>(), Openings.update(s, at(100, used = 30, saved)))
    assertNull(s.reason(ig, at(100, used = 30, saved)))
  }

  private fun profile(rule: AppRule) = Profile("p", "Work", enabled = true, alwaysOn = true, appRules = mapOf(ig to rule))

  private fun waited(times: Int, pkg: String = ig, opened: Boolean = true, at: Long = now - HOUR_MS) =
    Conditions(now, zone, UsageLedger(waits = List(times) { Wait(pkg, at, at + 5 * SECOND_MS, opened) }))

  @Test fun `longer each open adds five seconds after each wait gone through, up to a minute`() {
    val rule = AppRule.limited(null, null).copy(pauseSeconds = 47, longerPause = true)
    val s = state(profile(rule))
    fun pause(c: Conditions) = Openings.of(s, ig, c)!!.pauseSeconds
    assertEquals(listOf(47, 52, 57, 60, 60), (0..4).map { pause(waited(it)) })
    assertEquals("given up", 47, pause(waited(3, opened = false)))
    assertEquals("yesterday", 47, pause(waited(3, at = now - 24 * HOUR_MS)))
    val withoutWait = UsageLedger(mapOf("p" to ProfileUsage(day, opensByApp = mapOf(ig to 4))))
    assertEquals("back within a minute, four times", 47, pause(Conditions(now, zone, withoutWait)))
    // The apps of a category share their opens.
    Categories.byPackage = mapOf(ig to social, tiktok to social)
    val shared = state(Profile("p", "Work", enabled = true, alwaysOn = true, categoryRules = mapOf(social to CategoryRule(rule))))
    assertEquals(57, Openings.of(shared, ig, waited(2, tiktok))!!.pauseSeconds)
  }

  @Test fun `a fixed time starts by itself, asks nothing and ends in the same block`() {
    val s = state(profile(AppRule.limited(null, null).copy(breakMinutes = 60, fixedStayMinutes = 15)))
    val first = at(0, used = 20)
    assertNull(Openings.of(s, ig, first))
    assertTrue(Openings.startsByItself(s, ig, first))
    val running = Openings.start(s, ig, null, first).sessions
    // Back later: what was left goes on.
    val later = at(30, used = 24, running)
    assertFalse(Openings.startsByItself(s, ig, later))
    assertEquals(11 * MINUTE_MS, Openings.leftMs(s, ig, later))
    val over = Openings.update(s, at(41, used = 35, running))
    assertEquals(now + 101 * MINUTE_MS, s.reason(ig, at(42, used = 35, over))!!.until)
    assertFalse("not while it's blocked", Openings.startsByItself(s, ig, at(42, used = 35, over)))
  }

  @Test fun `an app that asks in a category with a fixed time starts both, each with its own`() {
    Categories.byPackage = mapOf(ig to social)
    val asks = AppRule.limited(null, null).copy(breakMinutes = 60)
    val s = state(profile(asks).copy(categoryRules = mapOf(social to CategoryRule(asks.copy(fixedStayMinutes = 30)))))
    assertEquals(listOf(5, 10, 15), Openings.of(s, ig, at(0, used = 0))!!.choices)
    assertEquals(listOf(10, 30), Openings.start(s, ig, 10, at(0, used = 0)).sessions.values.map { it.minutes }.sorted())
    assertEquals("nothing chosen yet", listOf(30), Openings.start(s, ig, null, at(0, used = 0)).sessions.values.map { it.minutes })
  }

  @Test fun `neither needs a daily limit`() {
    val rule = AppRule.limited(null, null).copy(pauseSeconds = 10, breakMinutes = 60)
    val s = state(Profile("p", "Work", enabled = true, alwaysOn = true, appRules = mapOf(ig to rule)))
    assertEquals(Opening(10, listOf(5, 10, 15), 60, null), Openings.of(s, ig, at(0, used = 200)))
    val over = Openings.update(s, at(10, used = 205, Openings.start(s, ig, 5, at(0, used = 200)).sessions))
    assertEquals(BlockReason.Kind.BREAK, s.reason(ig, at(11, used = 205, over))!!.kind)
    // The daily limit can go and leave them, after the delay; taking the pause away waits too.
    val limited = AppRule.limited(30, null)
    assertTrue(AppRules.looser(limited.copy(pauseSeconds = 10), rule.copy(breakMinutes = null)))
    assertTrue(AppRules.looser(rule.copy(breakMinutes = null), AppRule.limited(null, null)))
    val withLimit = state(Profile("p", "Work", enabled = true, alwaysOn = true, appRules = mapOf(ig to limited.copy(pauseSeconds = 10))))
    val after = SetLimit("p", LimitAmount.MINUTES, null, packageName = ig).apply(withLimit)
    assertEquals(rule.copy(breakMinutes = null), after.profiles.single().appRules[ig])
  }

  @Test fun `the times to choose from can change, and only a longer longest one waits`() {
    assertEquals(16, Openings.nextStay(listOf(5, 14, 15), 14, 1))
    assertNull(Openings.nextStay(listOf(1, 2, 60), 2, -1))
    val s = state()
    fun with(rule: AppRule) = state(s.profiles.single().copy(appRules = mapOf(ig to rule)))
    fun edit(stay: List<Int>, from: AppRule = both, to: AppRule = from) =
      SetAppRule("p", ig, to.copy(stayMinutes = stay)).split(with(from))
    val longer = edit(listOf(5, 10, 30)).single() as SetStay
    assertTrue(longer.loosens(s, now))
    assertFalse((edit(listOf(2, 12, 15)).single() as SetStay).loosens(s, now))
    assertEquals(listOf(5, 10, 30), Openings.of(longer.apply(s), ig, at(0, used = 0))!!.choices)
    assertEquals(longer, StateCodec.decode(StateCodec.encode(s.copy(pending = listOf(PendingChange("c", longer, now, now + 1))))).pending.single().change)
    // Turned on with longer times: nothing was asked before, so nothing waits.
    val off = both.copy(breakMinutes = null)
    edit(listOf(5, 10, 30), off, both).fold(with(off)) { at, change ->
      assertFalse(change.loosens(at, now))
      change.apply(at)
    }
  }

  @Test fun `only what is left of the day can be chosen, and a daily limit used up wins`() {
    val s = state()
    assertEquals(listOf(5, 7), Openings.of(s, ig, at(0, used = 53))!!.choices)
    assertEquals(listOf(3), Openings.of(s, ig, at(0, used = 57))!!.choices)
    assertEquals(BlockReason.Kind.LIMIT_APP_TIME, s.reason(ig, at(0, used = 60))!!.kind)
  }

  @Test fun `the apps of a category share the time chosen and the block`() {
    Categories.byPackage = mapOf(ig to social, tiktok to social)
    val s = state(Profile("p", "Work", enabled = true, alwaysOn = true, categoryRules = mapOf(social to CategoryRule(both))))
    val chosen = Openings.start(s, ig, 5, at(0, used = 0, category = 10)).sessions
    assertEquals(emptyList<Int>(), Openings.of(s, tiktok, at(1, used = 0, chosen, category = 12))!!.choices)
    val over = Openings.update(s, at(9, used = 0, chosen, category = 15))
    assertEquals(BlockReason.Kind.BREAK, s.reason(tiktok, at(9, used = 0, over, category = 15))!!.kind)
  }

  @Test fun `nothing is asked while the profile is not active or the app is unblocked`() {
    val s = state()
    assertNull(Openings.of(state(s.profiles[0].copy(enabled = false)), ig, at(0, 0)))
    assertNull(Openings.of(s.copy(unblocked = mapOf(UnblockTarget.app(ig) to Pause(now, now + HOUR_MS))), ig, at(0, 0)))
    assertNull(Openings.of(s, tiktok, at(0, 0)))
  }

  @Test fun `a shorter wait or block loosens, and each waits on its own`() {
    fun edit(rule: AppRule): AppState {
      val old = state().profiles[0]
      val changes = ProfileDiff.changes(old, old.copy(appRules = mapOf(ig to rule)), state = state())
      return TimeDelay.submitAll(state(), changes, now) { "id${counter++}" }.first
    }
    val shorter = edit(both.copy(pauseSeconds = 5, breakMinutes = null))
    assertEquals(both, shorter.profiles[0].appRules[ig])
    assertEquals(setOf(LimitAmount.PAUSE, LimitAmount.BREAK), shorter.pending.map { (it.change as SetLimit).amount }.toSet())
    val longer = edit(both.copy(pauseSeconds = 30, breakMinutes = 180))
    assertTrue(longer.pending.isEmpty())
    assertEquals(30, longer.profiles[0].appRules.getValue(ig).pauseSeconds)
    assertFalse(AppRules.looser(AppRule.limited(60, null), both))
    // Switching between a fixed break and Until tomorrow waits in both directions (neither always
    // outlasts the other across the day), while turning Ask how long on with Until tomorrow is immediate.
    assertTrue(AppRules.looser(both, both.copy(breakMinutes = Openings.UNTIL_TOMORROW)))
    assertTrue(AppRules.looser(both.copy(breakMinutes = Openings.UNTIL_TOMORROW), both.copy(breakMinutes = Openings.UNTIL_TOMORROW - 5)))
    assertFalse(AppRules.looser(both.copy(breakMinutes = null), both.copy(breakMinutes = Openings.UNTIL_TOMORROW)))
    val toTomorrow = edit(both.copy(breakMinutes = Openings.UNTIL_TOMORROW))
    assertEquals(setOf(LimitAmount.BREAK), toTomorrow.pending.map { (it.change as SetLimit).amount }.toSet())
  }

  private var counter = 0

  @Test fun `the wait before opening is not use, and giving up is not an open`() {
    val s = 1_000L
    fun session(start: Long, end: Long, isOpen: Boolean = true, goesOn: Boolean = false) = Session(ig, now + start * s, now + end * s, isOpen, goesOn)
    fun wait(start: Long, end: Long?, opened: Boolean) = Wait(ig, now + start * s, end?.let { now + it * s }, opened)
    val at = now + 100 * s
    assertEquals(emptyList<Session>(), UsageFromEvents.withoutWaits(listOf(session(0, 8)), listOf(wait(1, 7, false)), at))
    assertEquals(emptyList<Session>(), UsageFromEvents.withoutWaits(listOf(session(95, 100, goesOn = true)), listOf(wait(96, null, false)), at))
    assertEquals(listOf(session(11, 60)), UsageFromEvents.withoutWaits(listOf(session(0, 60)), listOf(wait(1, 11, true)), at))
    // Given up, then opened at once: Android sees one open, and it's this one.
    assertEquals(
      listOf(session(20, 60, isOpen = true)),
      UsageFromEvents.withoutWaits(listOf(session(0, 5), session(9, 60, isOpen = false)), listOf(wait(0, 5, false), wait(9, 20, true)), at),
    )
  }
}
