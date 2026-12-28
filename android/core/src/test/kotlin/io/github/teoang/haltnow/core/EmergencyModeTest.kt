package io.github.teoang.haltnow.core

import io.github.teoang.haltnow.core.sections.SectionCatalog
import io.github.teoang.haltnow.core.sections.blocking
import java.time.LocalDateTime
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** #77: configurable Emergency Mode, global pause, Dumbphone interaction, cooldown and persistence. */
class EmergencyModeTest {

  private val zone = ZoneId.of("Europe/Rome")
  private fun at(iso: String) = LocalDateTime.parse(iso).atZone(zone).toInstant().toEpochMilli()
  private fun cond(now: Long) = Conditions(now, zone)

  private fun strict(
    emergencyEnabled: Boolean = true,
    durationSec: Int = EMERGENCY_DEFAULT_SECONDS,
    cooldownHours: Int = EMERGENCY_DEFAULT_COOLDOWN_HOURS,
  ) = AppState(
    settings = Settings(
      delaySeconds = 300,
      emergencyModeEnabled = emergencyEnabled,
      emergencyDurationSeconds = durationSec,
      emergencyCooldownHours = cooldownHours,
    ),
  )

  @Test fun `defaults match spec and enabling, increasing duration, or shortening cooldown wait for Time Delay`() {
    val defaults = Settings()
    assertFalse(defaults.emergencyModeEnabled)
    assertEquals(30, defaults.emergencyDurationSeconds)
    assertEquals(12, defaults.emergencyCooldownHours)

    val base = strict(emergencyEnabled = false)
    val now = at("2026-12-09T10:00:00")

    // Enabling waits for Time Delay; disabling is immediate.
    val enableRes = TimeDelay.submit(base, SetEmergencyModeEnabled(true), now) { "1" }
    assertNotNull(enableRes.queued)
    assertFalse(enableRes.state.settings.emergencyModeEnabled)
    val enabled = TimeDelay.applyDue(enableRes.state, now + 300_000L)
    assertTrue(enabled.settings.emergencyModeEnabled)
    val disableRes = TimeDelay.submit(enabled, SetEmergencyModeEnabled(false), now + 301_000L) { "2" }
    assertNull(disableRes.queued)
    assertFalse(disableRes.state.settings.emergencyModeEnabled)

    // Increasing duration loosens (waits); decreasing is immediate; capped at 60s.
    val longer = TimeDelay.submit(enabled, SetEmergencyDuration(90), now) { "3" }
    assertNotNull(longer.queued)
    val afterLonger = TimeDelay.applyDue(longer.state, now + 300_000L)
    assertEquals(60, afterLonger.settings.emergencyDurationSeconds)
    val shorter = TimeDelay.submit(afterLonger, SetEmergencyDuration(15), now + 301_000L) { "4" }
    assertNull(shorter.queued)
    assertEquals(15, shorter.state.settings.emergencyDurationSeconds)

    // Decreasing cooldown loosens (waits); increasing is immediate; capped at 24h.
    val shorterCd = TimeDelay.submit(enabled, SetEmergencyCooldown(6), now) { "5" }
    assertNotNull(shorterCd.queued)
    val afterShorterCd = TimeDelay.applyDue(shorterCd.state, now + 300_000L)
    assertEquals(6, afterShorterCd.settings.emergencyCooldownHours)
    val longerCd = TimeDelay.submit(afterShorterCd, SetEmergencyCooldown(30), now + 301_000L) { "6" }
    assertNull(longerCd.queued)
    assertEquals(24, longerCd.state.settings.emergencyCooldownHours)
  }

  @Test fun `activating Emergency Mode suspends all profile blocks and Dumbphone Mode, while anti-tamper stays active`() {
    val start = at("2026-12-09T10:00:00")
    val profile = Profile(
      id = "work",
      name = "Work",
      enabled = true,
      alwaysOn = true,
      appRules = blocked("com.instagram.android"),
      sites = setOf("reddit.com"),
      sections = blocking(SectionCatalog.YOUTUBE_SHORTS, SectionCatalog.INSTAGRAM_REELS),
    )
    val base = strict(durationSec = 30, cooldownHours = 12).copy(
      profiles = listOf(profile),
      quickBlock = QuickBlock(endsAt = start + 15 * MINUTE_MS, allowed = emptySet()),
    )

    // Before emergency: everything is blocked.
    assertNotNull(BlockEngine.decideApp(base, "com.instagram.android", cond(start), emptySet()))
    assertNotNull(BlockEngine.decideApp(base, "com.other.app", cond(start), emptySet()))
    assertNotNull(BlockEngine.decideSite(base, "reddit.com", cond(start)))
    assertNotNull(BlockEngine.decideSection(base, cond(start), SectionCatalog.YOUTUBE_SHORTS))
    assertNotNull(BlockEngine.decideSection(base, cond(start), SectionCatalog.INSTAGRAM_REELS))

    val active = ActivateEmergencyMode(start).apply(base)
    assertTrue(active.inEmergency(start))
    assertTrue(active.isGloballyPaused(start))
    assertEquals(start + 30_000L, TimeEdges.next(active, start, zone))

    // During emergency: all profile blocks and Dumbphone mode are suspended.
    val during = start + 10_000L
    assertNull(BlockEngine.decideApp(active, "com.instagram.android", cond(during), emptySet()))
    assertNull(BlockEngine.decideApp(active, "com.other.app", cond(during), emptySet()))
    assertNull(BlockEngine.decideSite(active, "reddit.com", cond(during)))
    assertNull(BlockEngine.decideSection(active, cond(during), SectionCatalog.YOUTUBE_SHORTS))
    assertNull(BlockEngine.decideSection(active, cond(during), SectionCatalog.INSTAGRAM_REELS))
    assertFalse(BlockEngine.isActive(profile, active, cond(during)))

    // Anti-tampering protections are NOT suspended.
    val settingsScreen = WindowSnap(TamperDetector.SETTINGS, listOf("Accessibility", "HaltNow", "Use HaltNow"))
    assertNotNull(TamperDetector.detect(listOf(settingsScreen), TamperVocab(label = "HaltNow")))

    // After 30s: emergency ends and all blocks resume.
    val after = start + 30_000L
    assertFalse(active.inEmergency(after))
    assertFalse(active.isGloballyPaused(after))
    assertNotNull(BlockEngine.decideApp(active, "com.instagram.android", cond(after), emptySet()))
    assertNotNull(BlockEngine.decideApp(active, "com.other.app", cond(after), emptySet()))
    assertNotNull(BlockEngine.decideSite(active, "reddit.com", cond(after)))
  }

  @Test fun `Dumbphone Mode duration continues elapsing and does not resume if it expires during Emergency Mode`() {
    val start = at("2026-12-09T10:00:00")
    val base = strict(durationSec = 60).copy(
      quickBlock = QuickBlock(endsAt = start + 20_000L),
    )

    val active = ActivateEmergencyMode(start).apply(base)
    // Suspended during emergency.
    assertNull(BlockEngine.decideApp(active, "com.example.app", cond(start + 10_000L), emptySet()))
    // After emergency ends at +60s, Dumbphone ended at +20s so it must NOT reactivate.
    assertNull(active.activeQuickBlock(start + 60_000L))
    assertNull(BlockEngine.decideApp(active, "com.example.app", cond(start + 60_000L), emptySet()))
  }

  @Test fun `blocks activated or becoming due during Emergency Mode stay suspended until it expires`() {
    // Scheduled profile starts at 10:01:00 while emergency runs 10:00:30..10:01:30.
    val emStart = at("2026-12-09T10:00:30")
    val scheduled = Profile(
      id = "sched",
      name = "Scheduled",
      enabled = true,
      alwaysOn = false,
      days = setOf(3), // Wednesday 2026-12-09
      windows = listOf(TimeWindow(10 * 60 + 1, 11 * 60)),
      appRules = blocked("com.game.app"),
    )
    var state = ActivateEmergencyMode(emStart).apply(strict(durationSec = 60).copy(profiles = listOf(scheduled)))

    // Start a new Dumbphone session during Emergency Mode: registered, but suspended until 10:01:30.
    state = SetQuickBlockEnd(emStart + 5 * MINUTE_MS, emptySet()).apply(state)
    val mid = at("2026-12-09T10:01:15")
    assertNotNull(state.activeQuickBlock(mid))
    assertNull(BlockEngine.decideApp(state, "com.game.app", cond(mid), emptySet()))
    assertNull(BlockEngine.decideApp(state, "com.other.app", cond(mid), emptySet()))

    // Once Emergency Mode ends at 10:01:30, both Dumbphone and the scheduled profile take effect.
    val after = at("2026-12-09T10:01:30")
    assertEquals(BlockReason.Kind.QUICK_BLOCK, BlockEngine.decideApp(state, "com.other.app", cond(after), emptySet())?.kind)
    assertTrue(BlockEngine.isActive(scheduled, state, cond(after)))
  }

  @Test fun `cooldown starts at activation and persists accurately across reboot`() {
    val start = at("2026-12-09T10:00:00")
    val base = strict(durationSec = 45, cooldownHours = 12)
    val active = ActivateEmergencyMode(start).apply(base)

    // Cooldown ends at start + 12h (NOT start + 45s + 12h).
    assertEquals(start + 12 * HOUR_MS, active.emergency!!.cooldownEndsAt)
    assertFalse(active.canActivateEmergency(start + 45_000L))
    assertEquals(12 * HOUR_MS - 45_000L, active.emergencyCooldownLeft(start + 45_000L))

    // Simulate device reboot via JSON encode/decode 20 seconds after activation.
    val restored = StateCodec.decode(StateCodec.encode(active))
    val afterReboot = start + 20_000L
    assertTrue(restored.inEmergency(afterReboot))
    assertEquals(start + 45_000L, restored.emergency!!.endsAt)
    assertFalse(restored.inEmergency(start + 45_000L))

    // Re-activation is rejected during cooldown, allowed at start + 12h.
    val blockedRetry = ActivateEmergencyMode(start + 6 * HOUR_MS).apply(restored)
    assertEquals(start, blockedRetry.emergency!!.startedAt)

    val allowedAt = start + 12 * HOUR_MS
    assertTrue(restored.canActivateEmergency(allowedAt))
    val second = ActivateEmergencyMode(allowedAt).apply(restored)
    assertTrue(second.inEmergency(allowedAt))
    assertEquals(allowedAt + 45_000L, second.emergency!!.endsAt)
  }
}
