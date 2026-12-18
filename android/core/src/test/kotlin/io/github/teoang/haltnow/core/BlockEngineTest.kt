package io.github.teoang.haltnow.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** SPEC §1-2: what is blocked and when. */
class BlockEngineTest {

  private val allowed = setOf("io.github.teoang.haltnow", "com.android.systemui", "com.google.android.dialer")
  private val insta = "com.instagram.android"

  private fun decide(s: AppState, pkg: String, c: Conditions) = BlockEngine.decideApp(s, pkg, c, allowed)

  @Test fun `listed app is blocked inside the schedule only`() {
    val s = strict(work())
    assertNotNull(decide(s, insta, cond("2026-12-09T10:00"))) // Wednesday
    assertNull(decide(s, insta, cond("2026-12-09T18:00"))) // end is exclusive
    assertNull(decide(s, insta, cond("2026-12-12T10:00"))) // Saturday
    assertNull(decide(s, "com.whatsapp", cond("2026-12-09T10:00")))
  }

  @Test fun `until is the end of the window`() {
    val r = decide(strict(work()), insta, cond("2026-12-09T10:00"))!!
    assertEquals(at("2026-12-09T18:00"), r.until)
    assertEquals("work", r.profileId)
  }

  @Test fun `several profiles blocking at once are all named, and it ends when the last one does`() {
    // Work until 18:00, Evening 17:00-20:00 and Late 20:00-22:00 hand the block over to each other.
    val evening = work().copy(id = "evening", name = "Evening", windows = listOf(TimeWindow(17 * 60, 20 * 60)))
    val late = work().copy(id = "late", name = "Late", windows = listOf(TimeWindow(20 * 60, 22 * 60)))
    val s = strict(work(), evening, late)
    val r = decide(s, insta, cond("2026-12-09T17:30"))!!
    assertEquals(listOf("Work", "Evening"), r.profileNames)
    assertEquals("work", r.profileId)
    assertEquals(at("2026-12-09T22:00"), r.until)
    // A gap before the next block: it ends at the gap.
    val later = work().copy(id = "later", name = "Later", windows = listOf(TimeWindow(19 * 60, 20 * 60)))
    assertEquals(at("2026-12-09T18:00"), decide(strict(work(), later), insta, cond("2026-12-09T10:00"))!!.until)
    // One profile with no planned end: the block has none either.
    val always = work().copy(id = "always", name = "Always", alwaysOn = true)
    assertNull(decide(strict(work(), always), insta, cond("2026-12-09T10:00"))!!.until)
  }

  @Test fun `window crossing midnight belongs to the day it starts`() {
    // Night: every day 23:00-07:00, all apps except Maps.
    val s = strict(night().copy(days = setOf(3))) // Wednesday only
    assertNotNull(decide(s, insta, cond("2026-12-09T23:30"))) // Wed evening
    assertNotNull(decide(s, insta, cond("2026-12-10T06:59"))) // Thu morning, from Wed
    assertNull(decide(s, insta, cond("2026-12-10T23:30"))) // Thu evening
    assertNull(decide(s, insta, cond("2026-12-09T06:00"))) // Wed morning, from Tue
    assertEquals(at("2026-12-10T07:00"), decide(s, insta, cond("2026-12-09T23:30"))!!.until)
  }

  @Test fun `allow-list mode blocks everything except the list and the system`() {
    val s = strict(night())
    val c = cond("2026-12-09T23:30")
    assertEquals(BlockReason.Kind.NOT_IN_ALLOWED_APPS, decide(s, insta, c)!!.kind)
    assertNull(decide(s, "com.google.android.apps.maps", c))
    assertNull(decide(s, "com.google.android.dialer", c))
  }

  @Test fun `a profile that is off blocks nothing`() {
    assertNull(decide(strict(work(enabled = false)), insta, cond("2026-12-09T10:00")))
  }

  @Test fun `blocking wins between profiles`() {
    val s = strict(work().copy(appRules = emptyMap()), night().copy(alwaysOn = true))
    assertNotNull(decide(s, insta, cond("2026-12-09T10:00")))
  }

  @Test fun `quick block blocks everything but its allowlist until it ends`() {
    val s = strict().copy(quickBlock = QuickBlock(at("2026-12-09T11:00"), setOf("com.google.android.apps.maps")))
    assertEquals(BlockReason.Kind.QUICK_BLOCK, decide(s, insta, cond("2026-12-09T10:00"))!!.kind)
    assertNull(decide(s, "com.google.android.apps.maps", cond("2026-12-09T10:00")))
    assertNull(decide(s, insta, cond("2026-12-09T11:00")))
  }

  @Test fun `allow-list mode and quick block let system helpers through`() {
    val helper = "com.android.intentresolver"
    val withHelpers = allowed + helper
    val c = cond("2026-12-09T23:30")
    assertNull(BlockEngine.decideApp(strict(night()), helper, c, withHelpers))
    val quick = strict().copy(quickBlock = QuickBlock(at("2026-12-09T11:00"), emptySet()))
    assertNull(BlockEngine.decideApp(quick, helper, cond("2026-12-09T10:00"), withHelpers))
    // A user app outside the list is still blocked.
    assertNotNull(BlockEngine.decideApp(strict(night()), insta, c, withHelpers))
  }

  @Test fun `vacation pauses profiles but not the quick block`() {
    val v = Vacation(at("2026-12-09T00:00"), at("2026-12-10T00:00"))
    val s = strict(work()).let { it.copy(settings = it.settings.copy(vacation = v)) }
    assertNull(decide(s, insta, cond("2026-12-09T10:00")))
    val q = s.copy(quickBlock = QuickBlock(at("2026-12-09T11:00")))
    assertNotNull(decide(q, insta, cond("2026-12-09T10:00")))
    assertNotNull(decide(s, insta, cond("2026-12-10T10:00")))
  }

  @Test fun `daylight saving - schedule follows local time`() {
    // 2026-03-29: clocks jump 02:00 -> 03:00 in Rome. Night still covers the morning.
    val s = strict(night())
    assertNotNull(decide(s, insta, cond("2026-03-29T03:30")))
    assertNull(decide(s, insta, cond("2026-03-29T07:30")))
    // 2026-10-25: 03:00 -> 02:00.
    assertNotNull(decide(s, insta, cond("2026-10-25T06:59")))
  }

  @Test fun `place - block here, everywhere but here, and unknown location blocks`() {
    val here = work().copy(alwaysOn = true, places = listOf(Place("Office", 45.0, 9.0, 150)))
    val but = here.copy(placeMode = PlaceMode.BLOCK_EVERYWHERE_BUT_HERE)
    val t = "2026-12-09T10:00"
    assertNotNull(decide(strict(here), insta, cond(t, places = mapOf("work" to PlaceStatus.INSIDE))))
    assertNull(decide(strict(here), insta, cond(t, places = mapOf("work" to PlaceStatus.OUTSIDE))))
    assertNull(decide(strict(but), insta, cond(t, places = mapOf("work" to PlaceStatus.INSIDE))))
    assertNotNull(decide(strict(but), insta, cond(t, places = mapOf("work" to PlaceStatus.OUTSIDE))))
    assertNotNull(decide(strict(here), insta, cond(t)))
    assertNotNull(decide(strict(but), insta, cond(t)))
  }

  @Test fun `limits block when used up and reset at the start of the day`() {
    val reddit = "com.reddit.frontpage"
    val p = work().copy(
      alwaysOn = true,
      appRules = mapOf(reddit to AppRule.limited(30, null), insta to AppRule.limited(null, 2)),
    )
    val s = strict(p)
    var ledger = UsageLedger()
    val c1 = cond("2026-12-09T10:00")
    ledger = UsageCounter.addTime(s, ledger, reddit, 29 * MINUTE_MS, c1)
    assertNull(decide(s, reddit, cond("2026-12-09T10:00", ledger)))
    ledger = UsageCounter.addTime(s, ledger, reddit, MINUTE_MS, c1)
    val r = decide(s, reddit, cond("2026-12-09T10:00", ledger))!!
    assertEquals(BlockReason.Kind.LIMIT_APP_TIME, r.kind)
    assertEquals(at("2026-12-10T04:00"), r.until)

    ledger = UsageCounter.addOpen(s, ledger, insta, c1)
    assertEquals(1, BlockEngine.opensLeft(s, insta, cond("2026-12-09T10:00", ledger)))
    assertNull(decide(s, insta, cond("2026-12-09T10:00", ledger)))
    ledger = UsageCounter.clearActiveOpen(ledger)
    ledger = UsageCounter.addOpen(s, ledger, insta, c1)
    // Staying inside the last allowed open isn't blocked; leaving ends it and blocks the next open.
    assertNull(decide(s, insta, cond("2026-12-09T10:00", ledger)))
    ledger = UsageCounter.clearActiveOpen(ledger)
    assertEquals(BlockReason.Kind.LIMIT_APP_OPENS, decide(s, insta, cond("2026-12-09T10:00", ledger))!!.kind)

    // Before 04:00 next day it's still the same day; after, counters are fresh.
    assertNotNull(decide(s, reddit, cond("2026-12-10T03:59", ledger)))
    assertNull(decide(s, reddit, cond("2026-12-10T04:00", ledger)))
  }

  @Test fun `one open a day allows the first open and blocks the second`() {
    val p = work().copy(
      alwaysOn = true,
      appRules = mapOf(insta to AppRule.limited(null, 1)),
    )
    val s = strict(p)
    val c = cond("2026-12-09T10:00")
    // First open: allowed before and while staying inside it.
    var ledger = UsageCounter.addOpen(s, UsageLedger(), insta, c)
    assertNull(decide(s, insta, c.copy(usage = ledger)))
    // Leaving the app ends the first open; trying to open it again is blocked.
    ledger = UsageCounter.clearActiveOpen(ledger)
    assertEquals(BlockReason.Kind.LIMIT_APP_OPENS, decide(s, insta, c.copy(usage = ledger))!!.kind)
  }

  @Test fun `usage only counts while the profile is active`() {
    val p = work().copy(appRules = emptyMap(), screenTimeMinutes = 60)
    val s = strict(p)
    var ledger = UsageCounter.addTime(s, UsageLedger(), insta, 50 * MINUTE_MS, cond("2026-12-09T08:00"))
    assertTrue(ledger.byProfile.isEmpty())
    ledger = UsageCounter.addTime(s, ledger, insta, 60 * MINUTE_MS, cond("2026-12-09T10:00"))
    assertEquals(BlockReason.Kind.LIMIT_TOTAL_TIME, decide(s, "com.whatsapp", cond("2026-12-09T10:01", ledger))!!.kind)
  }

  @Test fun `apps follow their own rule, the rest follow other apps`() {
    val maps = "com.google.android.apps.maps"
    val c = cond("2026-12-09T10:00")
    val p = work().copy(alwaysOn = true, appRules = blocked(insta) + (maps to AppRule.ALLOWED))
    assertEquals(BlockReason.Kind.LISTED_APP, decide(strict(p), insta, c)!!.kind)
    assertNull(decide(strict(p), "com.whatsapp", c))
    // Blocking other apps doesn't touch the rules in the list.
    val allowlist = p.copy(otherApps = AppAccess.BLOCKED)
    assertEquals(BlockReason.Kind.LISTED_APP, decide(strict(allowlist), insta, c)!!.kind)
    assertNull(decide(strict(allowlist), maps, c))
    assertEquals(BlockReason.Kind.NOT_IN_ALLOWED_APPS, decide(strict(allowlist), "com.whatsapp", c)!!.kind)
  }

  @Test fun `sites match subdomains, allow-list mode blocks the rest`() {
    val s = strict(work().copy(sites = setOf("reddit.com")))
    val c = cond("2026-12-09T10:00")
    assertNotNull(BlockEngine.decideSite(s, "old.reddit.com", c))
    assertNotNull(BlockEngine.decideSite(s, "https://www.reddit.com/r/android", c))
    assertNull(BlockEngine.decideSite(s, "notreddit.com", c))
    assertTrue(BlockEngine.anySiteBlockActive(s, c))
    assertFalse(BlockEngine.anySiteBlockActive(s, cond("2026-12-12T10:00")))

    val allow = strict(work().copy(siteMode = BlockMode.ALL_EXCEPT, sites = setOf("wikipedia.org")))
    assertNull(BlockEngine.decideSite(allow, "it.wikipedia.org", c))
    assertNotNull(BlockEngine.decideSite(allow, "youtube.com", c))
  }

  @Test fun `entry normalization keeps the link path`() {
    assertEquals("reddit.com/r/x", Sites.normalizeEntry("https://www.Reddit.com/r/x/?y=1#top"))
    assertEquals("reddit.com", Sites.normalizeEntry("https://www.reddit.com/"))
    assertEquals("news.ycombinator.com", Sites.normalizeEntry("news.ycombinator.com"))
    assertNull(Sites.normalizeEntry("not a site"))
    assertNull(Sites.normalizeEntry("www.com"))
  }

  @Test fun `a link entry blocks that part of the site and the pages under it`() {
    val s = strict(work().copy(sites = setOf("reddit.com/r/popular")))
    val c = cond("2026-12-09T10:00")
    assertNotNull(BlockEngine.decideSite(s, "reddit.com/r/popular", c))
    assertNotNull(BlockEngine.decideSite(s, "https://www.reddit.com/r/popular/comments/1", c))
    assertNotNull(BlockEngine.decideSite(s, "m.reddit.com/r/popular?sort=new#x", c))
    assertNotNull(BlockEngine.decideSite(s, "https://reddit.com/R/Popular/", c))
    assertNull(BlockEngine.decideSite(s, "reddit.com/r/popularity", c)) // whole segments only
    assertNull(BlockEngine.decideSite(s, "reddit.com/r/android", c))
    assertNull(BlockEngine.decideSite(s, "reddit.com", c))
    assertNull(BlockEngine.decideSite(s, "reddit.com/?q=r/popular", c))
  }

  @Test fun `a site blocked by a link is named by that link`() {
    val c = cond("2026-12-09T10:00")
    val s = strict(work().copy(sites = setOf("reddit.com/r/popular")))
    assertEquals("reddit.com/r/popular", BlockEngine.decideSite(s, "www.reddit.com/r/popular/top", c)!!.link)
    val both = strict(work().copy(sites = setOf("reddit.com", "reddit.com/r/popular")))
    assertNull(BlockEngine.decideSite(both, "reddit.com/r/popular", c)!!.link) // the whole site is blocked
    assertNull(BlockEngine.decideSite(strict(work().copy(sites = setOf("reddit.com"))), "reddit.com/r/x", c)!!.link)
  }

  @Test fun `a link entry in allow-list mode allows only that part`() {
    val s = strict(work().copy(siteMode = BlockMode.ALL_EXCEPT, sites = setOf("youtube.com/feed/subscriptions")))
    val c = cond("2026-12-09T10:00")
    assertNull(BlockEngine.decideSite(s, "m.youtube.com/feed/subscriptions", c))
    assertNotNull(BlockEngine.decideSite(s, "m.youtube.com/shorts/abc", c))
    assertNotNull(BlockEngine.decideSite(s, "youtube.com", c))
  }

  @Test fun `profile status labels`() {
    val c = cond("2026-12-12T10:00")
    assertEquals(BlockEngine.Status.ON_OUTSIDE_SCHEDULE, BlockEngine.status(work(), strict(work()), c))
    assertEquals(BlockEngine.Status.OFF, BlockEngine.status(work(false), strict(work(false)), c))
    assertEquals(BlockEngine.Status.BLOCKING, BlockEngine.status(work(), strict(work()), cond("2026-12-09T10:00")))
  }

  @Test fun `in schedule but away from its place is outside area, not outside schedule`() {
    val home = work().copy(places = listOf(Place("Home", 45.0, 9.0, 150)))
    val inWindow = "2026-12-09T10:00"
    val away = mapOf("work" to PlaceStatus.OUTSIDE)
    assertEquals(BlockEngine.Status.ON_OUTSIDE_AREA, BlockEngine.status(home, strict(home), cond(inWindow, places = away)))
    // Outside the time window the schedule is the reason, wherever you are.
    assertEquals(BlockEngine.Status.ON_OUTSIDE_SCHEDULE, BlockEngine.status(home, strict(home), cond("2026-12-12T10:00", places = away)))
    // Everywhere but home: being at home is the mismatch.
    val but = home.copy(placeMode = PlaceMode.BLOCK_EVERYWHERE_BUT_HERE)
    assertEquals(
      BlockEngine.Status.ON_OUTSIDE_AREA,
      BlockEngine.status(but, strict(but), cond(inWindow, places = mapOf("work" to PlaceStatus.INSIDE))),
    )
    // Unknown location still blocks.
    assertEquals(BlockEngine.Status.BLOCKING, BlockEngine.status(home, strict(home), cond(inWindow)))
  }
}
