package io.github.teoang.haltnow.core

import kotlin.random.Random
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** Nothing checks again by itself: a block that [BlockingNow] doesn't report never happens. */
class BlockingNowTest {

  private val insta = "com.instagram.android"
  private val tiktok = "com.zhiliaoapp.musically"
  private val chess = "com.chess"
  private val apps = listOf(insta, tiktok, chess)
  private val social = AppCategory.SOCIAL.id
  private val day = "2026-12-09"

  @Before fun categories() {
    Categories.byPackage = mapOf(insta to social, tiktok to social)
  }

  @After fun reset() {
    Categories.byPackage = emptyMap()
  }

  private fun limited(minutes: Int? = null, opens: Int? = null) = AppRule(AppRule.Access.LIMITED, minutes, opens)

  private fun using(vararg ms: Pair<String, Long>, opens: Map<String, Int> = emptyMap(), open: String? = null) =
    UsageLedger(
      byProfile = mapOf(
        "work" to ProfileUsage(
          day, ms.toMap(), opens,
          msByCategory = mapOf(social to ms.toMap().filterKeys { it != chess }.values.sum()),
          totalMs = ms.sumOf { it.second },
          activeOpens = setOfNotNull(open),
        ),
      ),
    )

  @Test fun `whenever a decision changes, what is blocked now changes too`() {
    val r = Random(7)
    val rules = listOf(AppRule.BLOCKED, AppRule.ALLOWED, limited(minutes = 1), limited(opens = 2), limited(minutes = 2, opens = 1))
    val start = at("${day}T17:50")
    var changed = 0
    repeat(3_000) {
      val p = work().copy(
        appRules = apps.filter { r.nextBoolean() }.associateWith { rules.random(r) },
        categoryRules = if (r.nextBoolean()) mapOf(social to CategoryRule(rules.random(r))) else emptyMap(),
        otherApps = AppAccess.entries.random(r),
        screenTimeMinutes = if (r.nextInt(3) == 0) 3 else null,
        places = if (r.nextBoolean()) listOf(Place("Office", 45.0, 9.0, radiusMeters = 100)) else emptyList(),
      )
      val s = strict(p).copy(
        quickBlock = if (r.nextInt(4) == 0) QuickBlock(allowed = setOf(chess), endsAt = start + 5 * MINUTE_MS) else null,
      )
      fun moment() = Conditions(
        start + r.nextLong(20 * MINUTE_MS), cond("${day}T10:00").zone,
        using(
          *apps.map { it to r.nextLong(3 * MINUTE_MS) }.toTypedArray(),
          opens = apps.associateWith { r.nextInt(4) },
          open = (apps + null).random(r),
        ),
        mapOf("work" to PlaceStatus.entries.random(r)),
      )
      val a = moment()
      val b = moment()
      fun kinds(c: Conditions) = apps.map { BlockEngine.decideApp(s, it, c, emptySet())?.kind }
      if (kinds(a) != kinds(b)) {
        changed++
        assertTrue("$p\n$a\n$b", BlockingNow.of(s, a) != BlockingNow.of(s, b))
      }
    }
    assertTrue("too few changes to mean anything: $changed", changed > 500)
  }

  @Test fun `time used up to the limit changes nothing, the last moment does`() {
    val s = strict(work().copy(appRules = mapOf(insta to limited(minutes = 5))))
    fun now(ms: Long) = BlockingNow.of(s, cond("${day}T10:00", using(insta to ms)))
    assertEquals(now(0), now(5 * MINUTE_MS - 1))
    assertTrue(now(5 * MINUTE_MS - 1) != now(5 * MINUTE_MS))
  }

  @Test fun `an unblock starting or ending changes what is blocked now`() {
    val lunch = Pause(at("${day}T11:00"), at("${day}T12:00"))
    val s = strict(work()).copy(unblocked = mapOf(UnblockTarget.app(insta) to lunch))
    val before = BlockingNow.of(s, cond("${day}T10:59"))
    val during = BlockingNow.of(s, cond("${day}T11:00"))
    val after = BlockingNow.of(s, cond("${day}T12:00"))
    assertTrue(before != during)
    assertTrue(during != after)
  }

  @Test fun `the next check comes exactly when the first limit of an app on screen runs out`() {
    val s = strict(
      work().copy(
        appRules = mapOf(chess to limited(minutes = 10)),
        categoryRules = mapOf(social to CategoryRule(limited(minutes = 6))),
        screenTimeMinutes = 30,
      ),
    )
    val c = cond("${day}T10:00", using(insta to 2 * MINUTE_MS, tiktok to MINUTE_MS, chess to 9 * MINUTE_MS))
    fun next(vararg inUse: String, at: Conditions = c) = BlockingNow.nextLimitIn(s, at, inUse.toSet())
    assertEquals(3 * MINUTE_MS, next(insta))
    // In split screen the first one counts.
    assertEquals(MINUTE_MS, next(insta, chess))
    assertEquals(18 * MINUTE_MS, next("com.other"))
    assertNull(next())
    // Outside the schedule nothing runs down.
    assertNull(next(insta, at = c.copy(now = at("${day}T20:00"))))
    // A limit already used up doesn't hide the next one.
    val spent = cond("${day}T10:00", using(insta to 6 * MINUTE_MS))
    assertNotNull(BlockEngine.decideApp(s, insta, spent, emptySet()))
    assertEquals(24 * MINUTE_MS, next(insta, at = spent))
    // An unblocked app is not counting down to a block, while another app beside it still is.
    val unblocked = s.copy(unblocked = mapOf(UnblockTarget.app(chess) to Pause(at("${day}T09:00"), at("${day}T11:00"))))
    assertNull(BlockingNow.nextLimitIn(unblocked, c, setOf(chess)))
    assertEquals(3 * MINUTE_MS, BlockingNow.nextLimitIn(unblocked, c, setOf(insta, chess)))
  }

  @Test fun `pill stays hidden until the last minute unless that limit kind is persistent`() {
    val stay = AppRule(AppRule.Access.LIMITED, minutes = 20, breakMinutes = 30, stayMinutes = listOf(5, 10, 15))
    val base = strict(
      work().copy(
        appRules = mapOf(chess to limited(minutes = 10), insta to stay),
        screenTimeMinutes = 30,
      ),
    )
    val usage = using(chess to 9 * MINUTE_MS, insta to 2 * MINUTE_MS).copy(
      sessions = mapOf("work/app/$insta" to UseSession(minutes = 10, day = day, startMs = 2 * MINUTE_MS)),
    )
    val c = cond("${day}T10:00", usage)

    // Default (no persistent pill): only shows when <= 1 minute is left.
    assertEquals(MINUTE_MS, BlockingNow.pillLeftIn(base, c, setOf(chess)))
    assertNull(BlockingNow.pillLeftIn(base, c, setOf(insta)))
    assertNull(BlockingNow.pillLeftIn(base, c, setOf("com.other")))

    // Persistent for chosen stays: shows on insta (10 min left), not on an app with only screen time.
    val chosenOnly = base.copy(settings = base.settings.copy(persistentPill = setOf(TimePill.CHOSEN_STAYS)))
    assertEquals(10 * MINUTE_MS, BlockingNow.pillLeftIn(chosenOnly, c, setOf(insta)))
    assertNull(BlockingNow.pillLeftIn(chosenOnly, c, setOf("com.other")))

    // Persistent for daily limits: shows on insta (soonest is still 10 min chosen stay), not on screen-time-only app.
    val dailyOnly = base.copy(settings = base.settings.copy(persistentPill = setOf(TimePill.DAILY_LIMITS)))
    assertEquals(10 * MINUTE_MS, BlockingNow.pillLeftIn(dailyOnly, c, setOf(insta)))
    assertNull(BlockingNow.pillLeftIn(dailyOnly, c, setOf("com.other")))

    // Persistent for screen time: shows on any tracked app (19 min remaining out of 30 min total).
    val screenTimeOnly = base.copy(settings = base.settings.copy(persistentPill = setOf(TimePill.SCREEN_TIME)))
    assertEquals(19 * MINUTE_MS, BlockingNow.pillLeftIn(screenTimeOnly, c, setOf("com.other")))
  }

  @Test fun `excluded apps skip Screen time totals, blocks and pill while keeping all other rules`() {
    val yazio = "com.yazio.android"
    val base = strict(
      work().copy(
        appRules = mapOf(yazio to limited(minutes = 15, opens = 3)),
        screenTimeMinutes = 20,
      ),
    ).copy(settings = Settings(delaySeconds = 60, excludedFromScreenTime = setOf(yazio), persistentPill = setOf(TimePill.SCREEN_TIME)))

    // UsageFromEvents.usage excludes yazio from totalMs, while still counting its own minutes and opens.
    val dayStart = at("${day}T04:00")
    val events = listOf(
      AppEvent(at("${day}T10:00"), yazio, "Main", true),
      AppEvent(at("${day}T10:10"), yazio, "Main", false),
      AppEvent(at("${day}T10:10"), insta, "Main", true),
      AppEvent(at("${day}T10:30"), insta, "Main", false),
    )
    val log = ActiveLog(mapOf("work" to listOf(Span(at("${day}T09:00"), at("${day}T11:00")))), at("${day}T11:00"))
    val cAt = cond("${day}T11:00")
    val sessions = UsageFromEvents.sessions(events, dayStart, cAt.now)
    val byProfile = UsageFromEvents.usage(base, log, sessions, emptySet(), cAt)
    val u = byProfile.getValue("work")
    assertEquals(10 * MINUTE_MS, u.msByApp[yazio])
    assertEquals(1, u.opensByApp[yazio])
    assertEquals(20 * MINUTE_MS, u.totalMs) // only insta (20 min), not yazio (10 min)

    val spent = cond("${day}T11:00", UsageLedger(byProfile, log))
    // Screen time (20 min) is used up: insta is blocked, yazio is NOT blocked by LIMIT_TOTAL_TIME.
    assertEquals(BlockReason.Kind.LIMIT_TOTAL_TIME, BlockEngine.decideApp(base, insta, spent, emptySet())?.kind)
    assertNull(BlockEngine.decideApp(base, yazio, spent, emptySet()))

    // Screen time pill does not trigger for yazio alone, only when another app is also on screen;
    // yazio's own per-app limit (5 min left) still counts down.
    val remaining = cond(
      "${day}T10:15",
      UsageLedger(mapOf("work" to ProfileUsage(day, msByApp = mapOf(insta to 10 * MINUTE_MS, yazio to 10 * MINUTE_MS), totalMs = 10 * MINUTE_MS))),
    )
    assertEquals(5 * MINUTE_MS, BlockingNow.nextLimitIn(base, remaining, setOf(yazio)))
    assertNull(BlockingNow.pillLeftIn(base, remaining, setOf(yazio))) // persistentPill is SCREEN_TIME only
    assertEquals(5 * MINUTE_MS, BlockingNow.pillLeftIn(base, remaining, setOf(yazio, "com.other"))) // soonest (yazio 5m) shown because SCREEN_TIME (10m) is persistent!
    assertEquals(10 * MINUTE_MS, BlockingNow.pillLeftIn(base, remaining, setOf("com.other")))

    // yazio's own per-app limit (15 min) and Dumbphone mode still block yazio.
    val ownSpent = cond("${day}T11:00", using(yazio to 15 * MINUTE_MS))
    assertEquals(BlockReason.Kind.LIMIT_APP_TIME, BlockEngine.decideApp(base, yazio, ownSpent, emptySet())?.kind)
    val dumbphone = base.copy(quickBlock = QuickBlock(endsAt = at("${day}T12:00"), allowed = emptySet()))
    assertEquals(BlockReason.Kind.QUICK_BLOCK, BlockEngine.decideApp(dumbphone, yazio, spent, emptySet())?.kind)
  }
}
