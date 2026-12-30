package io.github.teoang.haltnow.ui.profile

import android.provider.Settings
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertHasNoClickAction
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import io.github.teoang.haltnow.core.AppAccess
import io.github.teoang.haltnow.core.AppCategory
import io.github.teoang.haltnow.core.Categories
import io.github.teoang.haltnow.core.CategoryRule
import io.github.teoang.haltnow.core.AppRule
import io.github.teoang.haltnow.core.BlockReason
import io.github.teoang.haltnow.core.Profile
import io.github.teoang.haltnow.core.ProfileUsage
import io.github.teoang.haltnow.data.AppEntry
import io.github.teoang.haltnow.ui.theme.HaltNowTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
// Tall enough for the picker to show every app of these tests.
@Config(qualifiers = "w411dp-h915dp")
class AppsEditorTest {

  @get:Rule val compose = createComposeRule()

  private val insta = "com.instagram.android"
  private val entries = listOf(AppEntry("com.android.dialer", "Phone"), AppEntry(insta, "Instagram"))
  private val alwaysAllowed = setOf("com.android.dialer")

  private val tiktok = "com.zhiliaoapp.musically"
  private val social = AppCategory.SOCIAL.id

  @After fun resetCategories() {
    Categories.byPackage = emptyMap()
  }

  private fun editor(initial: Profile, apps: List<AppEntry> = entries): () -> Profile {
    var profile by mutableStateOf(initial)
    compose.setContent {
      HaltNowTheme { AppsEditor(profile, apps, { profile = it }, PaddingValues(), alwaysAllowed = alwaysAllowed) }
    }
    return { profile }
  }

  private fun add(section: Int) = compose.onAllNodesWithText("Add apps or categories")[section].performClick()

  /** #78: apps that can never be blocked only show, with why; nothing changes until the picker's button. */
  @Test fun `the picker offers only apps that can be blocked and blocks what's checked`() {
    val profile = editor(Profile(id = "p", name = "Work"))
    compose.onNodeWithText("Phone").assertDoesNotExist()
    add(0)
    compose.onNodeWithText("All apps · 1").assertExists()
    compose.onNode(hasText("Phone") and hasText("Always available")).assertHasNoClickAction()
    compose.onNodeWithText("Instagram").performClick()
    assertEquals(emptyMap<String, AppRule>(), profile().appRules)
    compose.onNodeWithText("Save").performClick()
    assertEquals(mapOf(insta to AppRule.BLOCKED), profile().appRules)
  }

  @Test fun `a closed section stays closed until the page is opened for one of its apps`() {
    val limited = Profile(id = "p", name = "Work", appRules = mapOf(insta to AppRule.limited(30, null)))
    var reason by mutableStateOf<BlockReason.Kind?>(null)
    compose.setContent {
      HaltNowTheme { AppsEditor(limited, entries, {}, PaddingValues(), highlightReason = reason) }
    }
    compose.onNodeWithText("Limited · 1 app").performClick()
    compose.onNodeWithText("Instagram").assertDoesNotExist()
    reason = BlockReason.Kind.LIMIT_APP_TIME
    compose.onNodeWithText("Instagram").assertExists()
  }

  @Test fun `select all blocks all apps as one rule, listing what isn't blocked`() {
    val profile = editor(Profile(id = "p", name = "Work"), entries + AppEntry(tiktok, "TikTok"))
    add(0)
    compose.onNodeWithText("Select all").performClick()
    compose.onAllNodesWithText("TikTok")[0].performClick()
    compose.onNodeWithText("Save").performClick()
    assertEquals(AppAccess.BLOCKED, profile().otherApps)
    assertEquals(mapOf(tiktok to AppRule.ALLOWED), profile().appRules)
    compose.onNodeWithText("Except TikTok").assertExists()
    // New apps are blocked too, whatever the switch was: it can't say otherwise.
    compose.onNode(isToggleable() and hasText("New apps are already blocked by All apps")).assertIsOn().assertIsNotEnabled()
    assertEquals(false, profile().options.blockNewApps)
  }

  @Test fun `a limited app can be blocked, and select all leaves limits alone`() {
    val limit = AppRule.limited(30, null)
    val profile = editor(Profile(id = "p", name = "Work", appRules = mapOf(insta to limit)), entries + AppEntry(tiktok, "TikTok"))
    add(0)
    compose.onNodeWithText("Select all").performClick()
    compose.onNodeWithText("Save").performClick()
    assertEquals(AppAccess.BLOCKED, profile().otherApps)
    assertEquals(mapOf(insta to limit), profile().appRules)
    compose.onNodeWithText("Edit").performClick()
    compose.onNode(isToggleable() and hasText("Instagram")).performClick()
    compose.onNodeWithText("Save").performClick()
    assertEquals(AppRule.BLOCKED, profile().ruleFor(insta))
  }

  @Test fun `an app of a limited category can be blocked on its own, and unchecking gives limits back`() {
    val of = { _: String -> social }
    Categories.byPackage = mapOf(insta to social, tiktok to social)
    val limit = CategoryRule(AppRule.limited(30, null))
    val start = Profile(id = "p", name = "Work", categoryRules = mapOf(social to limit), appRules = mapOf(tiktok to AppRule.limited(5, null)))
    val open = AppSelection.blocked(start)
    assertEquals(start, start.withBlocked(open))

    val one = start.withBlocked(open.withApp(insta, true, of, open))
    assertEquals(mapOf(social to limit), one.categoryRules)
    assertEquals(AppRule.BLOCKED, one.ruleFor(insta))
    // Still blocked with everything else, not back to the category's limit.
    val again = AppSelection.blocked(one)
    assertEquals(AppRule.BLOCKED, one.withBlocked(again.withAll(true, of, again)).ruleFor(insta))
    assertEquals(start, one.withBlocked(again.withApp(insta, false, of, again)))

    val both = setOf(insta, tiktok)
    val whole = open.withCategory(social, true, both, open)
    assertEquals(mapOf(social to CategoryRule(AppRule.BLOCKED)), start.withBlocked(whole).categoryRules)
    assertEquals(emptyMap<String, AppRule>(), start.withBlocked(whole).appRules)
    assertEquals(start, start.withBlocked(whole.withCategory(social, false, both, open)))
    assertEquals(start, start.withBlocked(whole.withAll(true, of, open).withAll(false, of, open)))
  }

  @Test fun `a checked category blocks its apps, and an app unchecked in it is taken out`() {
    Categories.byPackage = mapOf(insta to social, tiktok to social)
    val profile = editor(Profile(id = "p", name = "Work"), entries + AppEntry(tiktok, "TikTok"))
    add(0)
    compose.onNodeWithText("Social media").performClick()
    compose.onNodeWithText("Save").performClick()
    assertEquals(mapOf(social to CategoryRule(AppRule.BLOCKED)), profile().categoryRules)
    assertEquals(emptyMap<String, AppRule>(), profile().appRules)
    add(0)
    compose.onNodeWithContentDescription("Show apps").performClick()
    compose.onAllNodesWithText("TikTok")[0].performClick()
    compose.onNodeWithText("Save").performClick()
    assertEquals(mapOf(social to CategoryRule(AppRule.BLOCKED, except = setOf(tiktok))), profile().categoryRules)
  }

  @Test fun `apps picked to limit get the amount chosen next`() {
    val profile = editor(Profile(id = "p", name = "Work"))
    add(1)
    compose.onNodeWithText("Instagram").performClick()
    compose.onNodeWithText("Next").performClick()
    assertEquals(emptyMap<String, AppRule>(), profile().appRules)
    compose.onNodeWithText("Save").assertIsNotEnabled()
    compose.onNode(isToggleable() and hasText("Time a day")).performClick()
    compose.onNodeWithText("Save").assertIsEnabled().performClick()
    assertEquals(mapOf(insta to AppRule.limited(30, null)), profile().appRules)
  }

  @Test fun `a blocked category opens the picker on it, open, to take single apps out`() {
    Categories.byPackage = mapOf(insta to social, tiktok to social)
    val profile = editor(
      Profile(id = "p", name = "Work", categoryRules = mapOf(social to CategoryRule(AppRule.BLOCKED))),
      entries + AppEntry(tiktok, "TikTok"),
    )
    compose.onNodeWithText("Social media").performClick()
    compose.onNodeWithText("Choose apps to block").assertExists()
    compose.onNodeWithContentDescription("Hide apps").assertExists()
    compose.onAllNodesWithText("TikTok")[0].performClick()
    compose.onNodeWithText("Save").performClick()
    assertEquals(mapOf(social to CategoryRule(AppRule.BLOCKED, except = setOf(tiktok))), profile().categoryRules)
  }

  @Test fun `a limited app opens its limit, and its row X button removes it`() {
    val profile = editor(Profile(id = "p", name = "Work", appRules = mapOf(insta to AppRule.limited(30, null))))
    compose.onNodeWithText("Instagram").performClick()
    compose.onNodeWithText("Choose apps to block").assertDoesNotExist()
    compose.onNodeWithText("Cancel").performClick()
    compose.onNodeWithContentDescription("Remove Instagram").performClick()
    assertEquals(emptyMap<String, AppRule>(), profile().appRules)
  }

  @Test fun `blocked apps and categories can be removed from their row X button`() {
    Categories.byPackage = mapOf(tiktok to social)
    val profile = editor(
      Profile(
        id = "p",
        name = "Work",
        appRules = mapOf(insta to AppRule.BLOCKED),
        categoryRules = mapOf(social to CategoryRule(AppRule.BLOCKED)),
      ),
      entries + AppEntry(tiktok, "TikTok"),
    )
    compose.onNodeWithContentDescription("Remove Instagram").performClick()
    assertEquals(emptyMap<String, AppRule>(), profile().appRules)
    compose.onNodeWithContentDescription("Remove Social media").performClick()
    assertEquals(emptyMap<String, CategoryRule>(), profile().categoryRules)
  }

  /** A limit whose removal waits is still in force: its row opens it, and a new limit replaces the removal. */
  @Test fun `an app of a limited category can get its own limit, and keeps it`() {
    Categories.byPackage = mapOf(insta to social, tiktok to social)
    val start = Profile(id = "p", name = "Work", categoryRules = mapOf(social to CategoryRule(AppRule.limited(60, null))))
    val profile = editor(start, entries + AppEntry(tiktok, "TikTok"))
    compose.onNodeWithText("Social media").performClick()
    compose.onNodeWithText("Limit a single app").performScrollTo().performClick()
    compose.onNodeWithText("Instagram").performClick()
    compose.onNodeWithText("Save").assertIsNotEnabled()
    compose.onNode(isToggleable() and hasText("Time a day")).performClick()
    compose.onNodeWithText("Save").assertIsEnabled().performClick()
    compose.waitForIdle()
    assertEquals(mapOf(insta to AppRule.limited(30, null)), profile().appRules)
    assertEquals(start.categoryRules, profile().categoryRules)
    // Going through the picker changes nothing.
    add(1)
    compose.onNodeWithText("Save").performClick()
    compose.waitForIdle()
    assertEquals(mapOf(insta to AppRule.limited(30, null)), profile().appRules)
    assertEquals(start.categoryRules, profile().categoryRules)
  }

  @Test fun `a limit waiting to be removed stays locked in its sheet until cancelled`() {
    val saved = Profile(id = "p", name = "Work", appRules = mapOf(insta to AppRule.limited(30, null)))
    var profile by mutableStateOf(saved.copy(appRules = emptyMap()))
    var pending by mutableStateOf(true)
    compose.setContent {
      HaltNowTheme {
        AppsEditor(
          profile,
          entries,
          { profile = it },
          PaddingValues(),
          status = { field ->
            if (pending && field == "p/p/app/$insta") {
              TextButton(onClick = { pending = false; profile = saved }) { Text("Cancel pending") }
            }
          },
          waiting = saved,
          isPending = { pending && it == "p/p/app/$insta" },
        )
      }
    }
    compose.onNodeWithContentDescription("Remove Instagram").assertIsNotEnabled()
    compose.onNodeWithText("Instagram").performClick()
    compose.onNodeWithText("Save").assertDoesNotExist()
    compose.onAllNodesWithContentDescription("Increase")[0].assertIsNotEnabled()
    compose.onNode(isToggleable() and hasText("Time a day")).assertIsOn().assertIsNotEnabled()

    // Cancelling the pending removal inside the sheet unlocks editing again.
    compose.onNode(hasText("Cancel pending") and hasAnyAncestor(isDialog())).performScrollTo().performClick()
    compose.waitForIdle()
    compose.onNode(isToggleable() and hasText("Time a day")).assertIsOn().assertIsEnabled()
    compose.onAllNodesWithContentDescription("Increase")[0].performScrollTo().performClick()
    compose.onNodeWithText("Save").performClick()
    assertEquals(mapOf(insta to AppRule.limited(35, null)), profile.appRules)
  }

  @Test fun `a pending limit option stays in force and disabled while other options remain editable`() {
    val inForce = AppRule.limited(30, null).copy(pauseSeconds = 10)
    val saved = Profile(id = "p", name = "Work", appRules = mapOf(insta to inForce))
    var profile by mutableStateOf(saved.copy(appRules = mapOf(insta to inForce.copy(pauseSeconds = null))))
    var pausePending by mutableStateOf(true)
    val pauseField = "p/p/app/$insta#pause"
    compose.setContent {
      HaltNowTheme {
        AppsEditor(
          profile,
          entries,
          { profile = it },
          PaddingValues(),
          status = { field ->
            if (pausePending && field == pauseField) {
              TextButton(onClick = {
                pausePending = false
                profile = profile.copy(appRules = mapOf(insta to profile.appRules.getValue(insta).copy(pauseSeconds = 10)))
              }) { Text("Cancel pause") }
            }
          },
          waiting = saved,
          isPending = { pausePending && it == pauseField },
        )
      }
    }

    compose.onNodeWithText("Instagram").performClick()
    // Pause before opening stays ON at 10 s and disabled; Time a day stays editable.
    compose.onNodeWithText("10 s").assertExists()
    compose.onNode(isToggleable() and hasText("Time a day")).assertIsOn().assertIsEnabled()
    compose.onNode(isToggleable() and hasText("Pause before opening")).assertIsOn().assertIsNotEnabled()

    // Saving a change to Time a day keeps the pending pause removal untouched (pauseSeconds stays null).
    compose.onAllNodesWithContentDescription("Decrease")[0].performClick()
    compose.onNodeWithText("Save").performClick()
    assertEquals(AppRule.limited(25, null), profile.appRules[insta])

    // Reopening and cancelling the pending pause re-enables it at its in-force 10 s value.
    compose.onNodeWithText("Instagram").performClick()
    compose.onNode(isToggleable() and hasText("Pause before opening")).assertIsOn().assertIsNotEnabled()
    compose.onNode(hasText("Cancel pause") and hasAnyAncestor(isDialog())).performScrollTo().performClick()
    compose.waitForIdle()
    compose.onNode(isToggleable() and hasText("Pause before opening")).assertIsOn().assertIsEnabled()
    compose.onNodeWithText("10 s").assertExists()
  }

  /** A category's change covers many apps: while one waits, more can be taken out, and those waiting stay checked. */
  @Test fun `a category with a waiting change opens, showing the apps still blocked`() {
    Categories.byPackage = mapOf(insta to social, tiktok to social)
    val saved = Profile(id = "p", name = "Work", categoryRules = mapOf(social to CategoryRule(AppRule.BLOCKED)))
    var profile by mutableStateOf(saved.copy(categoryRules = mapOf(social to CategoryRule(AppRule.BLOCKED, except = setOf(tiktok)))))
    compose.setContent {
      HaltNowTheme {
        AppsEditor(
          profile, entries + AppEntry(tiktok, "TikTok"), { profile = it }, PaddingValues(),
          waiting = saved, isPending = { it == "p/p/cat/$social" }, lockedFor = { "Locked for 58 s" },
        )
      }
    }
    compose.onNodeWithText("Social media").performClick()
    compose.onAllNodesWithText("Locked for 58 s")[0].assertExists()
    compose.onAllNodesWithText("TikTok")[0].assertIsNotEnabled()
    compose.onAllNodesWithText("Instagram")[0].performClick()
    compose.onNodeWithText("Save").performClick()
    assertEquals(setOf(tiktok, insta), profile.categoryRules.getValue(social).except)
  }

  /** Until the wait ends, the app being taken out still uses the shared opens. */
  @Test fun `the opens of an app whose leaving waits still count in its category`() {
    Categories.byPackage = mapOf(insta to social, tiktok to social)
    val limit = CategoryRule(AppRule.limited(null, 2))
    val saved = Profile(id = "p", name = "Work", categoryRules = mapOf(social to limit))
    val draft = saved.copy(categoryRules = mapOf(social to limit.copy(except = setOf(tiktok))))
    compose.setContent {
      HaltNowTheme {
        AppsEditor(
          draft, entries + AppEntry(tiktok, "TikTok"), {}, PaddingValues(),
          waiting = saved, usage = ProfileUsage("2026-01-01", opensByApp = mapOf(insta to 1, tiktok to 1)),
        )
      }
    }
    compose.onNodeWithText("2 of 2 opens today", substring = true).assertExists()
  }

  /** Cancel under one app checks it again: blocked right away, the others keep waiting. */
  @Test fun `cancel in the picker checks one waiting app again`() {
    Categories.byPackage = mapOf(insta to social, tiktok to social)
    val saved = Profile(id = "p", name = "Work", categoryRules = mapOf(social to CategoryRule(AppRule.BLOCKED)))
    var profile by mutableStateOf(saved.copy(categoryRules = mapOf(social to CategoryRule(AppRule.BLOCKED, except = setOf(tiktok, insta)))))
    compose.setContent {
      HaltNowTheme {
        AppsEditor(
          profile, entries + AppEntry(tiktok, "TikTok"), { profile = it }, PaddingValues(),
          waiting = saved, isPending = { it == "p/p/cat/$social" }, lockedFor = { "Locked for 58 s" },
        )
      }
    }
    compose.onNodeWithText("Social media").performClick()
    compose.onAllNodesWithText("Cancel")[0].performClick()
    compose.onNodeWithText("Save").performClick()
    assertEquals(1, profile.categoryRules.getValue(social).except.size)
  }

  /** Like location for places: the missing permission shows where it's needed, only with a limit. */
  @Test fun `missing usage access shows in the editor only when the profile has a limit`() {
    var profile by mutableStateOf(Profile(id = "p", name = "Work", appRules = mapOf(insta to AppRule.BLOCKED)))
    compose.setContent {
      HaltNowTheme { AppsEditor(profile, entries, {}, PaddingValues(), hasUsageAccess = { false }) }
    }
    compose.onNodeWithText("Usage access is off: daily limits can't count").assertDoesNotExist()
    profile = profile.copy(appRules = mapOf(insta to AppRule.limited(30, null)))
    compose.onNodeWithText("Usage access is off: daily limits can't count").assertExists()
  }

  @Test fun `usageAccessIntents tries package detail first then falls back to general list`() {
    val context = ApplicationProvider.getApplicationContext<android.content.Context>()
    val intents = io.github.teoang.haltnow.guard.PermissionIntents.usageAccessIntents(context)
    assertEquals(2, intents.size)
    assertEquals(Settings.ACTION_USAGE_ACCESS_SETTINGS, intents[0].action)
    assertEquals("package:${context.packageName}", intents[0].dataString)
    assertEquals(Settings.ACTION_USAGE_ACCESS_SETTINGS, intents[1].action)
    assertNull(intents[1].data)
  }
}
