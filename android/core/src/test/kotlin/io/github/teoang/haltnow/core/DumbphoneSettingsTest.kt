package io.github.teoang.haltnow.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** #75 and customizable Dumbphone mode settings: Time Delay, serialization and backup rules. */
class DumbphoneSettingsTest {

  private fun strict() = AppState(
    settings = Settings(delaySeconds = 3600),
  )

  private val now = 10_000L
  private val end = now + 30 * MINUTE_MS
  private val sms = "com.android.messaging"
  private val maps = "com.google.android.apps.maps"
  private val music = "com.spotify.music"

  @Test fun `toggling skipDumbphoneCountdown is immediate in both directions even in strict mode`() {
    val on = TimeDelay.submit(strict(), SetSkipDumbphoneCountdown(true), now = 1_000L) { "1" }
    assertNull("Enabling must not wait for Time Delay", on.queued)
    assertTrue(on.state.settings.skipDumbphoneCountdown)

    val off = TimeDelay.submit(on.state, SetSkipDumbphoneCountdown(false), now = 2_000L) { "2" }
    assertNull("Disabling must not wait for Time Delay", off.queued)
    assertFalse(off.state.settings.skipDumbphoneCountdown)
  }

  @Test fun `Dumbphone mode defaults have notifications hidden, playback paused, and display settings on`() {
    val d = DumbphoneSettings()
    assertTrue(d.hideNotifications)
    assertTrue(d.pausePlayback)
    assertTrue(d.doNotDisturb)
    assertEquals(0, d.dnd(DndKey.ALLOW_ALL_NOTIFICATIONS))
    assertEquals(1, d.dnd(DndKey.GRAYSCALE))
    assertEquals(1, d.dnd(DndKey.KEEP_SCREEN_DARK))
    assertEquals(1, d.dnd(DndKey.DIM_WALLPAPER))
    assertEquals(1, d.dnd(DndKey.DARK_THEME))
  }

  @Test fun `customizing Dumbphone mode while inactive is immediate`() {
    var s = strict()
    val (after, queued) = TimeDelay.submitAll(
      s,
      listOf(
        SetDumbphoneAllowedApps(setOf(sms, music)),
        SetDumbphoneDurations(listOf(15, 45, 60, 120)),
        SetDumbphoneOption(ProfileOption.HIDE_NOTIFICATIONS, false),
        SetDumbphoneOption(ProfileOption.PAUSE_PLAYBACK, false),
        SetDumbphoneDnd(DndKey.GRAYSCALE, 0),
        SetDumbphoneDnd(DndKey.ALLOW_ALL_NOTIFICATIONS, 1),
      ),
      now,
      newId(),
    )
    assertTrue(queued.isEmpty())
    s = after
    assertEquals(setOf(sms, music), s.settings.dumbphone.allowedApps)
    assertEquals(listOf(15, 45, 60, 120), s.settings.dumbphone.durations)
    assertFalse(s.settings.dumbphone.hideNotifications)
    assertTrue(s.settings.dumbphone.doNotDisturb)
    assertFalse(s.settings.dumbphone.pausePlayback)
    assertEquals(0, s.settings.dumbphone.dnd(DndKey.GRAYSCALE))
    assertEquals(1, s.settings.dumbphone.dnd(DndKey.ALLOW_ALL_NOTIFICATIONS))

    // Turning DND off while inactive is immediate and clears its settings; turning it back on restores defaults.
    val off = TimeDelay.submit(s, SetDumbphoneOption(ProfileOption.DO_NOT_DISTURB, false), now, newId())
    assertNull(off.queued)
    assertFalse(off.state.settings.dumbphone.doNotDisturb)
    assertTrue(off.state.settings.dumbphone.dndSettings.isEmpty())

    val backOn = TimeDelay.submit(off.state, SetDumbphoneOption(ProfileOption.DO_NOT_DISTURB, true), now, newId())
    assertNull(backOn.queued)
    assertTrue(backOn.state.settings.dumbphone.doNotDisturb)
    assertEquals(DUMBPHONE_DEFAULT_DND, backOn.state.settings.dumbphone.dndSettings)
  }

  @Test fun `while Dumbphone mode is active, adding apps waits and removing apps applies immediately`() {
    val active = strict().copy(
      settings = Settings(delaySeconds = 3600, dumbphone = DumbphoneSettings(allowedApps = setOf(sms, maps))),
      quickBlock = QuickBlock(endsAt = end, allowed = setOf(sms, maps)),
    )
    // Adding an app loosens: waits for Time Delay and does not touch active session yet.
    val add = TimeDelay.submit(active, SetDumbphoneApp(music, true, emptySet()), now, newId())
    assertNotNull(add.queued)
    assertEquals(setOf(sms, maps), add.state.quickBlock!!.allowed)

    // Removing an app tightens: immediate and removes from active session right away, also while the other waits.
    val remove = TimeDelay.submit(add.state, SetDumbphoneApp(maps, false, emptySet()), now + 60_000, newId())
    assertNull(remove.queued)
    assertEquals(setOf(sms), remove.state.settings.dumbphone.allowedApps)
    assertEquals(setOf(sms), remove.state.quickBlock!!.allowed)
    val afterDelay = TimeDelay.applyDue(remove.state, add.queued!!.appliesAt)
    assertEquals(setOf(sms, music), afterDelay.settings.dumbphone.allowedApps)
    assertEquals(setOf(sms, music), afterDelay.quickBlock!!.allowed)

    // A list saved by an older version waits app by app, with the same countdown.
    val old = active.copy(pending = listOf(PendingChange("d", SetDumbphoneAllowedApps(setOf(sms, music)), now, end)))
    assertEquals(
      listOf(SetDumbphoneApp(music, true, setOf(sms, maps)), SetDumbphoneApp(maps, false, setOf(sms, maps))),
      StateCodec.decode(StateCodec.encode(old)).pending.map { it.change },
    )
  }

  @Test fun `while Dumbphone mode is active, loosening options or DND waits while tightening is immediate`() {
    val active = strict().copy(
      settings = Settings(
        delaySeconds = 3600,
        dumbphone = DumbphoneSettings(
          hideNotifications = true,
          doNotDisturb = true,
          pausePlayback = false,
          dndSettings = mapOf(DndKey.GRAYSCALE to 1),
        ),
      ),
      quickBlock = QuickBlock(endsAt = end, allowed = setOf(sms)),
    )
    // Tightening is immediate.
    assertNull(TimeDelay.submit(active, SetDumbphoneOption(ProfileOption.PAUSE_PLAYBACK, true), now, newId()).queued)
    assertNull(TimeDelay.submit(active, SetDumbphoneDnd(DndKey.DARK_THEME, 1), now, newId()).queued)
    // Durations only affect future starts: always immediate.
    assertNull(TimeDelay.submit(active, SetDumbphoneDurations(listOf(10, 20, 45, 90)), now, newId()).queued)
    // Loosening waits.
    assertNotNull(TimeDelay.submit(active, SetDumbphoneOption(ProfileOption.HIDE_NOTIFICATIONS, false), now, newId()).queued)
    assertNotNull(TimeDelay.submit(active, SetDumbphoneOption(ProfileOption.DO_NOT_DISTURB, false), now, newId()).queued)
    assertNotNull(TimeDelay.submit(active, SetDumbphoneDnd(DndKey.GRAYSCALE, 0), now, newId()).queued)
    assertNotNull(TimeDelay.submit(active, SetDumbphoneDnd(DndKey.ALLOW_ALL_NOTIFICATIONS, 1), now, newId()).queued)
  }

  @Test fun `Dumbphone settings survive state serialization, older JSON defaults, and backup restore`() {
    val custom = DumbphoneSettings(
      allowedApps = setOf(sms, music),
      durations = listOf(15, 45, 60, 120),
      hideNotifications = true,
      doNotDisturb = true,
      pausePlayback = true,
      dndSettings = mapOf(DndKey.GRAYSCALE to 1, DndKey.DARK_THEME to 1),
    )
    val state = AppState(settings = Settings(dumbphone = custom))
    assertEquals(state, StateCodec.decode(StateCodec.encode(state)))
    assertEquals(DumbphoneSettings(), StateCodec.decode("{}").settings.dumbphone)

    val backup = Backup.of(state)
    assertTrue(Backup.isValid(backup))
    val restored = RestoreBackup(backup).apply(AppState())
    assertEquals(custom, restored.settings.dumbphone)

    assertFalse(Backup.isValid(backup.copy(settings = Settings(dumbphone = custom.copy(durations = listOf(15, 30))))))
    assertFalse(Backup.isValid(backup.copy(settings = Settings(dumbphone = custom.copy(durations = listOf(1, 30, 60, 180))))))
  }
}
