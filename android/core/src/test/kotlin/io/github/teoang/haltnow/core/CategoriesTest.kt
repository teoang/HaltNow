package io.github.teoang.haltnow.core

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** Category rules: the apps of a category follow it, the more specific rule always wins. */
class CategoriesTest {

  private val instagram = "com.instagram.android"
  private val tiktok = "com.zhiliaoapp.musically"
  private val whatsapp = "com.whatsapp"
  private val chess = "com.chess"
  private val candy = "com.king.candycrushsaga"
  private val maps = "com.google.android.apps.maps"
  private val social = AppCategory.SOCIAL.id
  private val games = AppCategory.GAMES.id
  private val now = "2026-12-09T10:00"

  @Before fun categories() {
    Categories.byPackage = mapOf(
      instagram to social, tiktok to social, whatsapp to social, chess to games, candy to games,
    )
  }

  @After fun reset() {
    Categories.byPackage = emptyMap()
  }

  private fun profile(
    categoryRules: Map<String, CategoryRule> = mapOf(social to CategoryRule(AppRule.BLOCKED)),
    appRules: Map<String, AppRule> = emptyMap(),
    otherApps: AppAccess = AppAccess.ALLOWED,
  ) = work().copy(appRules = appRules, categoryRules = categoryRules, otherApps = otherApps)

  private fun decide(s: AppState, pkg: String, c: Conditions = cond(now)) = BlockEngine.decideApp(s, pkg, c, emptySet())

  @Test fun `a blocked category blocks its apps, also ones it didn't know when it was set`() {
    val s = strict(profile())
    assertEquals(BlockReason.Kind.LISTED_APP, decide(s, instagram)?.kind)
    assertNotNull(decide(s, tiktok))
    assertNull(decide(s, maps))
    assertNull(decide(s, chess))
  }

  @Test fun `an app taken out of its category follows other apps`() {
    val s = strict(profile(mapOf(social to CategoryRule(AppRule.BLOCKED, except = setOf(whatsapp)))))
    assertNull(decide(s, whatsapp))
    assertNotNull(decide(s, instagram))
    val allExcept = strict(profile(mapOf(social to CategoryRule(AppRule.ALLOWED, except = setOf(whatsapp))), otherApps = AppAccess.BLOCKED))
    assertEquals(BlockReason.Kind.NOT_IN_ALLOWED_APPS, decide(allExcept, whatsapp)?.kind)
    assertNull(decide(allExcept, instagram))
  }

  @Test fun `an app's own rule beats its category, and the category beats other apps`() {
    val own = strict(profile(appRules = mapOf(instagram to AppRule.ALLOWED)))
    assertNull(decide(own, instagram))
    assertNotNull(decide(own, tiktok))
    val allowedCategory = strict(profile(mapOf(social to CategoryRule(AppRule.ALLOWED)), otherApps = AppAccess.BLOCKED))
    assertNull(decide(allowedCategory, instagram))
    assertNotNull(decide(allowedCategory, maps))
  }

  /** The category is blocked at once, other apps are only allowed when the delay is over. */
  @Test fun `an app that loses its own rule follows its newly blocked category, also when other apps are allowed again`() {
    val old = profile(emptyMap(), mapOf(instagram to AppRule.ALLOWED), otherApps = AppAccess.BLOCKED)
    val new = profile()
    val start = strict(old)
    val (submitted, _) = TimeDelay.submitAll(start, ProfileDiff.changes(old, new, state = start), cond(now).now, newId())
    val after = TimeDelay.applyDue(submitted, TimeDelay.nextDue(submitted)!!)
    assertEquals(new, after.profile("work"))
    assertNotNull(decide(after, instagram))
  }

  @Test fun `a limited category shares its minutes among its apps`() {
    val s = strict(profile(mapOf(games to CategoryRule(AppRule.limited(minutes = 30, opens = null)))))
    fun usage(vararg ms: Pair<String, Long>) =
      UsageLedger(mapOf("work" to ProfileUsage("2026-12-09", msByCategory = mapOf(games to ms.sumOf { it.second }))))
    assertNull(decide(s, candy, cond(now, usage(chess to 20 * MINUTE_MS))))
    val spent = usage(chess to 20 * MINUTE_MS, candy to 10 * MINUTE_MS)
    assertEquals(BlockReason.Kind.LIMIT_APP_TIME, decide(s, candy, cond(now, spent))?.kind)
    assertNotNull(decide(s, chess, cond(now, spent)))
    assertNull(decide(s, maps, cond(now, spent)))
  }

  @Test fun `two apps of a category in split screen use up its minutes once, other apps don't`() {
    val s = strict(profile(mapOf(games to CategoryRule(AppRule.limited(minutes = 30, opens = null)))))
    val start = at("2026-12-09T10:00")
    // Maps before, then two games side by side.
    val events = listOf(
      AppEvent(at("2026-12-09T09:00"), maps, "Main", true), AppEvent(start, maps, "Main", false),
      AppEvent(start, chess, "Main", true), AppEvent(start, candy, "Main", true),
    )
    fun decideAt(iso: String): BlockReason? {
      val c = cond(iso)
      val log = UsageFromEvents.record(ActiveLog(), s, c)
      val sessions = UsageFromEvents.sessions(events, UsageFromEvents.dayStart(s, c.now, c.zone), c.now)
      return decide(s, chess, c.copy(usage = UsageLedger(UsageFromEvents.usage(s, log, sessions, emptySet(), c), log)))
    }
    assertNull(decideAt("2026-12-09T10:29"))
    assertEquals(BlockReason.Kind.LIMIT_APP_TIME, decideAt("2026-12-09T10:30")?.kind)
  }

  @Test fun `a limited category shares its opens among its apps`() {
    val s = strict(profile(mapOf(games to CategoryRule(AppRule.limited(minutes = null, opens = 3)))))
    val usage = UsageLedger(mapOf("work" to ProfileUsage("2026-12-09", opensByApp = mapOf(chess to 2, candy to 1))))
    assertNotNull(decide(s, candy, cond(now, usage)))
    // An app with its own rule doesn't count toward the category, nor is limited by it.
    val own = strict(profile(mapOf(games to CategoryRule(AppRule.limited(null, 3))), appRules = mapOf(chess to AppRule.ALLOWED)))
    assertNull(decide(own, candy, cond(now, usage)))
    assertNull(decide(own, chess, cond(now, usage)))
  }

  private fun loosens(p: Profile, c: Change) = c.loosens(strict(p), at(now))

  @Test fun `taking an app out of a blocked category waits, putting it back doesn't`() {
    val p = profile()
    assertTrue(loosens(p, SetCategoryRule("work", social, CategoryRule(AppRule.BLOCKED, setOf(whatsapp)))))
    val out = profile(mapOf(social to CategoryRule(AppRule.BLOCKED, setOf(whatsapp))))
    assertFalse(loosens(out, SetCategoryRule("work", social, CategoryRule(AppRule.BLOCKED))))
  }

  @Test fun `removing or softening a category waits, adding or hardening it doesn't`() {
    val p = profile()
    assertTrue(loosens(p, SetCategoryRule("work", social, null)))
    assertTrue(loosens(p, SetCategoryRule("work", social, CategoryRule(AppRule.limited(30, null)))))
    assertFalse(loosens(p, SetCategoryRule("work", games, CategoryRule(AppRule.BLOCKED))))
    val limited = profile(mapOf(games to CategoryRule(AppRule.limited(30, null))))
    assertFalse(loosens(limited, SetCategoryRule("work", games, CategoryRule(AppRule.limited(15, null)))))
    assertTrue(loosens(limited, SetCategoryRule("work", games, CategoryRule(AppRule.limited(45, null)))))
  }

  @Test fun `in all except mode allowing a category waits, and an app taken out of an allowed category doesn't`() {
    val p = profile(emptyMap(), otherApps = AppAccess.BLOCKED)
    assertTrue(loosens(p, SetCategoryRule("work", social, CategoryRule(AppRule.ALLOWED))))
    val allowed = profile(mapOf(social to CategoryRule(AppRule.ALLOWED)), otherApps = AppAccess.BLOCKED)
    assertFalse(loosens(allowed, SetCategoryRule("work", social, CategoryRule(AppRule.ALLOWED, setOf(whatsapp)))))
  }

  @Test fun `an app's own rule is judged against its category`() {
    val p = profile()
    assertTrue(loosens(p, SetAppRule("work", instagram, AppRule.ALLOWED)))
    val own = profile(appRules = blocked(instagram))
    assertFalse(loosens(own, SetAppRule("work", instagram, null)))
  }

  @Test fun `the profile diff sets categories before apps`() {
    val old = profile(emptyMap(), appRules = blocked(instagram))
    val new = profile(appRules = emptyMap())
    val changes = ProfileDiff.changes(old, new)
    assertEquals(listOf(SetCategoryRule("work", social, CategoryRule(AppRule.BLOCKED)), SetAppRule("work", instagram, null)), changes)
    val (next, queued) = TimeDelay.submitAll(strict(old), changes, at(now), newId())
    assertTrue(queued.isEmpty())
    assertEquals(new, next.profile("work"))
  }

  @Test fun `new apps of a category with a rule follow it`() {
    val s = strict(profile(mapOf(games to CategoryRule(AppRule.limited(30, null)))).copy(options = ProfileOptions(blockNewApps = true)))
    assertEquals(listOf(SetAppRule("work", maps, AppRule.BLOCKED)), NewApps.catch(s, listOf(candy, maps)))
  }

  @Test fun `category rules survive a backup`() {
    val p = profile(mapOf(social to CategoryRule(AppRule.BLOCKED, setOf(whatsapp))))
    val json = kotlinx.serialization.json.Json.encodeToString(Backup.serializer(), Backup.of(strict(p)))
    assertEquals(p, kotlinx.serialization.json.Json.decodeFromString(Backup.serializer(), json).profiles.single())
  }
}
