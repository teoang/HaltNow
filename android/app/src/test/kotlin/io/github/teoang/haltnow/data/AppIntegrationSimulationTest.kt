package io.github.teoang.haltnow.data

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import io.github.teoang.haltnow.core.ActivateEmergencyMode
import io.github.teoang.haltnow.core.AppAccess
import io.github.teoang.haltnow.core.AppRule
import io.github.teoang.haltnow.core.AppState
import io.github.teoang.haltnow.core.ApproveUpdate
import io.github.teoang.haltnow.core.Backup
import io.github.teoang.haltnow.core.BlockMode
import io.github.teoang.haltnow.core.BlockReason
import io.github.teoang.haltnow.core.Categories
import io.github.teoang.haltnow.core.CategoryRule
import io.github.teoang.haltnow.core.Change
import io.github.teoang.haltnow.core.CreateProfile
import io.github.teoang.haltnow.core.DeleteProfile
import io.github.teoang.haltnow.core.DndKey
import io.github.teoang.haltnow.core.EditPlace
import io.github.teoang.haltnow.core.EmergencySession
import io.github.teoang.haltnow.core.FinishOnboarding
import io.github.teoang.haltnow.core.HOUR_MS
import io.github.teoang.haltnow.core.LimitAmount
import io.github.teoang.haltnow.core.MINUTE_MS
import io.github.teoang.haltnow.core.Mascot
import io.github.teoang.haltnow.core.MoveProfile
import io.github.teoang.haltnow.core.Openings
import io.github.teoang.haltnow.core.Pause
import io.github.teoang.haltnow.core.Place
import io.github.teoang.haltnow.core.PlaceMode
import io.github.teoang.haltnow.core.PlaceStatus
import io.github.teoang.haltnow.core.Profile
import io.github.teoang.haltnow.core.ProfileOption
import io.github.teoang.haltnow.core.ProfileOptions
import io.github.teoang.haltnow.core.ProfileUsage
import io.github.teoang.haltnow.core.QuickBlock
import io.github.teoang.haltnow.core.RenamePlace
import io.github.teoang.haltnow.core.RenameProfile
import io.github.teoang.haltnow.core.RestoreBackup
import io.github.teoang.haltnow.core.SetAlwaysOn
import io.github.teoang.haltnow.core.SetAnalytics
import io.github.teoang.haltnow.core.SetAppRule
import io.github.teoang.haltnow.core.SetCategoryApp
import io.github.teoang.haltnow.core.SetCategoryRule
import io.github.teoang.haltnow.core.SetCategoryUse
import io.github.teoang.haltnow.core.SetDay
import io.github.teoang.haltnow.core.SetDayStart
import io.github.teoang.haltnow.core.SetDelay
import io.github.teoang.haltnow.core.SetDnd
import io.github.teoang.haltnow.core.SetDumbphoneAllowedApps
import io.github.teoang.haltnow.core.SetDumbphoneApp
import io.github.teoang.haltnow.core.SetDumbphoneDnd
import io.github.teoang.haltnow.core.SetDumbphoneDurations
import io.github.teoang.haltnow.core.SetDumbphoneOption
import io.github.teoang.haltnow.core.SetEmergencyCooldown
import io.github.teoang.haltnow.core.SetEmergencyDuration
import io.github.teoang.haltnow.core.SetEmergencyModeEnabled
import io.github.teoang.haltnow.core.SetEmoji
import io.github.teoang.haltnow.core.SetEnabled
import io.github.teoang.haltnow.core.SetLessPreciseLocation
import io.github.teoang.haltnow.core.SetLimit
import io.github.teoang.haltnow.core.SetMascot
import io.github.teoang.haltnow.core.SetOption
import io.github.teoang.haltnow.core.SetOtherApps
import io.github.teoang.haltnow.core.SetPause
import io.github.teoang.haltnow.core.SetPlace
import io.github.teoang.haltnow.core.SetPlaceMode
import io.github.teoang.haltnow.core.SetPlaces
import io.github.teoang.haltnow.core.SetPreventBypasses
import io.github.teoang.haltnow.core.SetQuickBlockEnd
import io.github.teoang.haltnow.core.SetScreenTime
import io.github.teoang.haltnow.core.SetSection
import io.github.teoang.haltnow.core.SetSectionException
import io.github.teoang.haltnow.core.SetSite
import io.github.teoang.haltnow.core.SetSiteMode
import io.github.teoang.haltnow.core.SetSkipDumbphoneCountdown
import io.github.teoang.haltnow.core.SetStay
import io.github.teoang.haltnow.core.SetTheme
import io.github.teoang.haltnow.core.SetUnblock
import io.github.teoang.haltnow.core.SetUpdatesWait
import io.github.teoang.haltnow.core.SetVacation
import io.github.teoang.haltnow.core.SetWindow
import io.github.teoang.haltnow.core.SetWindows
import io.github.teoang.haltnow.core.Settings
import io.github.teoang.haltnow.core.StateCodec
import io.github.teoang.haltnow.core.ThemeMode
import io.github.teoang.haltnow.core.TimeWindow
import io.github.teoang.haltnow.core.UnblockTarget
import io.github.teoang.haltnow.core.UpdateHandled
import io.github.teoang.haltnow.core.UseSession
import io.github.teoang.haltnow.core.sections.SectionCatalog
import io.github.teoang.haltnow.ui.components.ChangeText
import io.github.teoang.haltnow.ui.screenForChange
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.shadows.ShadowLooper

/**
 * Android integration simulations covering device-protected storage persistence across simulated
 * restarts, reactive [Blocking] recomputation, full [ChangeText] formatting for every [Change]
 * subtype, and [HaltNowBackupAgent] sanitization of all modern state fields.
 */
@RunWith(RobolectricTestRunner::class)
class AppIntegrationSimulationTest {

  private val app: Application get() = ApplicationProvider.getApplicationContext()
  private val ig = "com.instagram.android"
  private val home = Place("Home", 45.4642, 9.1900, 150, id = "place-home")

  private fun dir(): File = app.createDeviceProtectedStorageContext().filesDir

  @After fun cleanup() {
    Categories.byPackage = emptyMap()
    File(dir(), "state.json").delete()
    File(dir(), "usage.json").delete()
  }

  @Test fun `StateRepository and Blocking persist, tick, survive simulated reboot, and react to breaks and places`() {
    Categories.byPackage = mapOf(ig to "social")
    var clock = 1_796_810_400_000L // 2026-12-09T10:00Z
    val repo = StateRepository(app) { clock }
    var places = mapOf("work" to PlaceStatus.INSIDE)
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    try {
      val blocking = Blocking(repo, { places }, scope)
      val profile = Profile(
        id = "work",
        name = "Work",
        enabled = true,
        alwaysOn = true,
        places = listOf(home),
        placeMode = PlaceMode.BLOCK_HERE,
        appRules = mapOf(ig to AppRule.limited(30, 3).copy(pauseSeconds = 10, breakMinutes = 60)),
      )
      repo.replace(AppState(settings = Settings(delaySeconds = 3600, onboardingDone = true), profiles = listOf(profile)))
      ShadowLooper.idleMainLooper()
      assertTrue("work" in blocking.now.value.active)

      // Queue loosening change -> stays pending on disk across simulated process death & restart!
      val queued = repo.submit(SetLimit("work", LimitAmount.MINUTES, 60, packageName = ig))
      assertEquals(1, queued.size)

      // Persist an active Openings BREAK session in usage.json (memory-only first, then flush).
      repo.updateUsage(persist = false) {
        it.copy(
          byProfile = mapOf("work" to ProfileUsage("2026-12-09", mapOf(ig to 5 * MINUTE_MS))),
          sessions = mapOf("work/app/$ig" to UseSession(5, "2026-12-09", 0L, blockedUntil = clock + HOUR_MS)),
        )
      }
      ShadowLooper.idleMainLooper()
      assertTrue("work/app/$ig" in blocking.now.value.spent["work"].orEmpty())
      repo.flushUsage()

      // Simulate reboot 61 minutes later: new StateRepository loads both state.json & usage.json and ticks due changes!
      clock += 61 * MINUTE_MS
      val rebooted = StateRepository(app) { clock }
      assertEquals(60, rebooted.state.value.profile("work")!!.appRules[ig]?.minutes)
      assertTrue(rebooted.state.value.pending.isEmpty())
      assertNotNull(rebooted.usage.value.sessions["work/app/$ig"])

      // Leaving the place flips Blocking.now immediately upon refresh.
      places = mapOf("work" to PlaceStatus.OUTSIDE)
      blocking.refresh()
      assertFalse("work" in blocking.now.value.active)
    } finally {
      scope.cancel()
    }
  }

  @Test fun `ChangeText and screenForChange handle every Change subtype without crashes or blank labels`() {
    val now = 1_796_810_400_000L
    val profile = Profile(
      id = "work",
      name = "Work",
      enabled = true,
      alwaysOn = false,
      appRules = mapOf(ig to AppRule.limited(30, 5).copy(pauseSeconds = 10, breakMinutes = 60)),
      categoryRules = mapOf("social" to CategoryRule(AppRule.limited(60, 10).copy(breakMinutes = Openings.UNTIL_TOMORROW))),
      places = listOf(home),
      options = ProfileOptions(doNotDisturb = true),
    )
    val state = AppState(
      settings = Settings(delaySeconds = 3600, onboardingDone = true, emergencyModeEnabled = true),
      profiles = listOf(profile),
    )
    val pause = Pause(now, now + HOUR_MS)
    val backup = Backup.of(state)

    val allChanges: List<Change> = listOf(
      CreateProfile(profile.copy(id = "new")),
      DeleteProfile("work"),
      RenameProfile("work", "Deep Work"),
      MoveProfile("work", 0),
      SetEnabled("work", false),
      SetPause("work", pause),
      SetPause("work", null),
      SetOtherApps("work", AppAccess.BLOCKED),
      SetAppRule("work", ig, AppRule.BLOCKED),
      SetAppRule("work", ig, null),
      SetLimit("work", LimitAmount.MINUTES, 60, packageName = ig),
      SetLimit("work", LimitAmount.MINUTES, null, packageName = ig),
      SetLimit("work", LimitAmount.OPENS, 10, packageName = ig),
      SetLimit("work", LimitAmount.OPENS, null, packageName = ig),
      SetLimit("work", LimitAmount.PAUSE, 5, packageName = ig),
      SetLimit("work", LimitAmount.PAUSE, null, packageName = ig),
      SetLimit("work", LimitAmount.BREAK, 15, packageName = ig),
      SetLimit("work", LimitAmount.BREAK, Openings.UNTIL_TOMORROW, category = "social"),
      SetLimit("work", LimitAmount.BREAK, null, category = "social"),
      SetStay("work", listOf(5, 10, 30), packageName = ig),
      SetStay("work", listOf(3, 6, 12), category = "social"),
      SetCategoryRule("work", "social", CategoryRule(AppRule.BLOCKED)),
      SetCategoryRule("work", "social", null),
      SetCategoryApp("work", "social", ig, out = true),
      SetCategoryUse("work", "social", ig, counted = false),
      SetScreenTime("work", 90),
      SetScreenTime("work", null),
      SetSiteMode("work", BlockMode.ALL_EXCEPT, setOf("wikipedia.org")),
      SetSite("work", "reddit.com", listed = false),
      SetAlwaysOn("work", false),
      SetDay("work", 1, included = false),
      SetWindow("work", TimeWindow(9 * 60, 18 * 60), TimeWindow(10 * 60, 17 * 60)),
      SetWindow("work", TimeWindow(9 * 60, 18 * 60), null),
      SetWindow("work", null, TimeWindow(20 * 60, 22 * 60)),
      SetWindows("work", listOf(TimeWindow(10 * 60, 16 * 60))),
      SetEmoji("work", "🎯"),
      SetPlace("work", home, on = false),
      SetPlaceMode("work", PlaceMode.BLOCK_EVERYWHERE_BUT_HERE, listOf(home)),
      SetPlaces("work", listOf(home), PlaceMode.BLOCK_HERE),
      RenamePlace(home.identity(), "My Home"),
      EditPlace(home.identity(), 45.4700, 9.1900, 250),
      EditPlace(home.identity(), 45.4642, 9.1900, 250),
      SetOption("work", ProfileOption.DO_NOT_DISTURB, false),
      SetSection("work", SectionCatalog.YOUTUBE_SHORTS.id, false),
      SetSectionException("work", SectionCatalog.INSTAGRAM_REELS.id, SectionCatalog.IN_MESSAGES.id, true),
      SetDnd("work", DndKey.GRAYSCALE, 0),
      SetQuickBlockEnd(now + 10 * MINUTE_MS),
      SetQuickBlockEnd(now + 2 * HOUR_MS),
      SetDumbphoneApp(ig, allowed = true, defaults = emptySet()),
      SetDumbphoneAllowedApps(setOf(ig)),
      SetDumbphoneAllowedApps(emptySet()),
      SetDumbphoneAllowedApps(null),
      SetDumbphoneDurations(listOf(10, 20, 40, 80)),
      SetDumbphoneOption(ProfileOption.DO_NOT_DISTURB, false),
      SetDumbphoneDnd(DndKey.DARK_THEME, 0),
      SetDelay(300L),
      FinishOnboarding,
      SetPreventBypasses(false),
      SetTheme(ThemeMode.DARK),
      SetMascot(Mascot.MOCHI),
      SetDayStart(5 * 60),
      SetLessPreciseLocation(true),
      SetVacation(pause),
      SetVacation(null),
      SetUnblock(UnblockTarget.app(ig), pause),
      SetUnblock(UnblockTarget.site("reddit.com/r/popular"), pause),
      SetUnblock(UnblockTarget.section(SectionCatalog.YOUTUBE_SHORTS.id), pause),
      SetUnblock(UnblockTarget.section(SectionCatalog.INSTAGRAM_REELS.id), pause),
      SetUnblock(UnblockTarget.section(SectionCatalog.YOUTUBE_SUBSCRIPTIONS.id), pause),
      SetUnblock(UnblockTarget.section(SectionCatalog.WHATSAPP_UPDATES.id), pause),
      SetUnblock(UnblockTarget.section(SectionCatalog.WHATSAPP_COMMUNITIES.id), pause),
      SetAnalytics(true),
      SetUpdatesWait(false),
      ApproveUpdate,
      UpdateHandled,
      SetSkipDumbphoneCountdown(true),
      SetEmergencyModeEnabled(true),
      SetEmergencyDuration(45),
      SetEmergencyCooldown(6),
      ActivateEmergencyMode(now),
      RestoreBackup(backup),
    )

    for (ch in allChanges) {
      val line = ChangeText.describe(app, ch, state, { pkg -> "App($pkg)" }, appliesAt = now + HOUR_MS)
      assertTrue("Blank item for $ch", line.item.isNotBlank())
      val countdown = app.getString(line.countdownRes, "1h")
      assertTrue("Blank countdown for $ch", countdown.isNotBlank())
      // Also verify screenForChange never throws for any Change subtype.
      screenForChange(ch, state)
    }
  }

  @Test fun `HaltNowBackupAgent sanitizes unblocked targets, emergency sessions, and complex profile rules cleanly`() {
    val profile = Profile(
      id = "p1",
      name = "Complex",
      enabled = true,
      pause = Pause(1000L, 9000L),
      appRules = mapOf(ig to AppRule.limited(20, 4).copy(pauseSeconds = 15, breakMinutes = 30, stayMinutes = listOf(3, 5, 10))),
      categoryRules = mapOf("social" to CategoryRule(AppRule.limited(40, null), except = setOf("com.x"), stillCounted = setOf("com.y"))),
    )
    val original = AppState(
      profiles = listOf(profile),
      settings = Settings(delaySeconds = 7200, onboardingDone = true, preventBypasses = true, emergencyModeEnabled = true),
      quickBlock = QuickBlock(9_999_999L, setOf("com.maps")),
      emergency = EmergencySession(1000L, 31_000L, 43_201_000L),
      unblocked = mapOf(UnblockTarget.app(ig) to Pause(1000L, 9000L)),
    )
    val file = File(dir(), "state.json")
    file.parentFile?.mkdirs()
    file.writeText(StateCodec.encode(original))

    HaltNowBackupAgent.sanitizeRestoredState(app)

    val restored = StateCodec.decode(file.readText())
    assertEquals(0L, restored.settings.delaySeconds)
    assertFalse(restored.settings.preventBypasses)
    assertTrue(restored.settings.emergencyModeEnabled)
    assertNull(restored.quickBlock)
    assertNull(restored.emergency)
    assertTrue(restored.unblocked.isEmpty())
    val p = restored.profile("p1")!!
    assertFalse(p.enabled)
    assertNull(p.pause)
    assertEquals(profile.appRules, p.appRules)
    assertEquals(
      mapOf("social" to CategoryRule(AppRule.limited(40, null), except = setOf("com.x"), stillCounted = emptySet())),
      p.categoryRules,
    )
  }
}
