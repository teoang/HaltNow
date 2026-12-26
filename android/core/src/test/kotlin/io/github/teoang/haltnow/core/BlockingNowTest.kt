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
  }
}
