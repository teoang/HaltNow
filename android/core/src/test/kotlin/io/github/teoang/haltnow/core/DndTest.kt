package io.github.teoang.haltnow.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** #64, #66: Do Not Disturb display settings, under the Do Not Disturb option. */
class DndTest {

  private val now = at("2026-12-09T10:00")
  private fun dnd(vararg set: Pair<DndKey, Int>): AppState {
    var o = ProfileOptions(doNotDisturb = true)
    for ((k, v) in set) o = o.withDnd(k, v)
    return strict(work().copy(options = o))
  }
  private fun submit(s: AppState, k: DndKey, v: Int) = TimeDelay.submit(s, SetDnd("work", k, v), now, newId())

  // A HaltNow mode's page and the Modes list, recorded on the API 37 emulator (debug build).
  private val trigger = "While this HaltNow profile is blocking"
  private val vocab = TamperVocab(label = "HaltNow Dev", modeTrigger = setOf(trigger))
  private val modePage = WindowSnap(
    TamperDetector.SETTINGS,
    listOf(
      "Focus", "Navigate up", "More options", "Minimize interruptions by only allowing important people and apps to reach you",
      "Turn off", "When to turn on automatically", "App settings", trigger, "App settings", "Notification filters",
      "Allow all notifications", "People", "Some people can interrupt", "Apps", "Google Play services can interrupt",
    ),
  )

  @Test fun `a HaltNow mode's page is a critical point`() {
    assertEquals(CriticalPoint.CP26_DND_MODE, TamperDetector.detect(listOf(modePage), vocab)?.point)
    // Under the release name too, where the trigger also names the app.
    assertEquals(CriticalPoint.CP26_DND_MODE, TamperDetector.detect(listOf(modePage), vocab.copy(label = "HaltNow"))?.point)
  }

  @Test fun `other modes and the list of modes stay usable`() {
    val bedtime = modePage.copy(texts = modePage.texts.map { if (it == trigger) "From 11:00 PM – 7:00 AM" else it })
    assertNull(TamperDetector.detect(listOf(bedtime), vocab))
    // Recorded on the emulator, with a HaltNow mode on.
    val list = WindowSnap(
      TamperDetector.SETTINGS,
      listOf(
        "Modes", "Navigate up",
        "Minimize distractions and take control of your attention with modes for sleep, work, driving, and everything in between",
        "Do Not Disturb", "Bedtime", "Not set", "Driving", "Not set", "Focus", "ON • $trigger",
        "Transit", "Set volume, Bluetooth, and more", "Create your own mode",
      ),
    )
    // Under the release name, whose trigger names the app: the list was closed as CP01.
    for (label in listOf("HaltNow Dev", "HaltNow")) assertNull(label, TamperDetector.detect(listOf(list), vocab.copy(label = label)))
    assertNull(TamperDetector.detect(listOf(bedtime), vocab.copy(label = "HaltNow")))
  }

  @Test fun `allow all notifications and the display settings exist and default to off`() {
    assertEquals(
      setOf(
        DndKey.ALLOW_ALL_NOTIFICATIONS,
        DndKey.GRAYSCALE,
        DndKey.KEEP_SCREEN_DARK,
        DndKey.DIM_WALLPAPER,
        DndKey.DARK_THEME,
        DndKey.GRAYSCALE_EXCEPT_CALLS,
      ),
      DndKey.entries.toSet(),
    )
    val d = ProfileOptions().allDnd()
    for (k in DndKey.entries) assertEquals(k.name, 0, d[k])
  }

  @Test fun `only values that differ from the defaults are stored`() {
    val o = ProfileOptions().withDnd(DndKey.GRAYSCALE, 1).withDnd(DndKey.DARK_THEME, 0)
    assertEquals(mapOf(DndKey.GRAYSCALE to 1), o.dndSettings)
    assertTrue(o.withDnd(DndKey.GRAYSCALE, 0).dndSettings.isEmpty())
  }

  @Test fun `display effects - on is immediate, off waits`() {
    assertNull(submit(dnd(), DndKey.GRAYSCALE, 1).queued)
    assertNotNull(submit(dnd(DndKey.GRAYSCALE to 1), DndKey.GRAYSCALE, 0).queued)
    assertNull(submit(dnd(), DndKey.DIM_WALLPAPER, 1).queued)
    assertNotNull(submit(dnd(DndKey.DIM_WALLPAPER to 1), DndKey.DIM_WALLPAPER, 0).queued)
  }

  @Test fun `allow all notifications - on waits, off is immediate`() {
    assertNotNull(submit(dnd(), DndKey.ALLOW_ALL_NOTIFICATIONS, 1).queued)
    assertNull(submit(dnd(DndKey.ALLOW_ALL_NOTIFICATIONS to 1), DndKey.ALLOW_ALL_NOTIFICATIONS, 0).queued)
    assertNotNull(submit(dnd(DndKey.GRAYSCALE to 1), DndKey.GRAYSCALE_EXCEPT_CALLS, 1).queued)
    assertNull(submit(dnd(DndKey.GRAYSCALE_EXCEPT_CALLS to 1), DndKey.GRAYSCALE_EXCEPT_CALLS, 0).queued)
  }

  @Test fun `turning Do Not Disturb off turns its settings off, back on starts from the defaults`() {
    val s = dnd(DndKey.GRAYSCALE to 1, DndKey.DARK_THEME to 1)
    val off = TimeDelay.submit(s, SetOption("work", ProfileOption.DO_NOT_DISTURB, false), now, newId())
    assertNotNull(off.queued) // loosens: waits
    val applied = TimeDelay.applyDue(off.state, now + 10 * 3600_000).profile("work")!!
    assertFalse(applied.options.doNotDisturb)
    assertTrue(applied.options.dndSettings.isEmpty())
    val on = ProfileOptions(doNotDisturb = true, dndSettings = mapOf(DndKey.GRAYSCALE to 1)).with(ProfileOption.DO_NOT_DISTURB, false)
    assertTrue(on.with(ProfileOption.DO_NOT_DISTURB, true).dndSettings.isEmpty())
  }

  @Test fun `a setting is ignored once Do Not Disturb is off`() {
    val s = strict(work())
    assertTrue(SetDnd("work", DndKey.GRAYSCALE, 1).apply(s).profile("work")!!.options.dndSettings.isEmpty())
  }

  @Test fun `the editor's draft becomes one change per setting, after the option`() {
    val old = work()
    val new = old.copy(options = ProfileOptions(doNotDisturb = true).withDnd(DndKey.GRAYSCALE, 1).withDnd(DndKey.DARK_THEME, 1))
    val changes = ProfileDiff.changes(old, new)
    assertEquals(SetOption("work", ProfileOption.DO_NOT_DISTURB, true), changes.first())
    assertTrue(SetDnd("work", DndKey.GRAYSCALE, 1) in changes)
    assertTrue(SetDnd("work", DndKey.DARK_THEME, 1) in changes)
    assertEquals(3, changes.size)
    // Turning it off doesn't list every setting: they go with it.
    val back = ProfileDiff.changes(new, new.copy(options = new.options.with(ProfileOption.DO_NOT_DISTURB, false)))
    assertEquals(listOf(SetOption("work", ProfileOption.DO_NOT_DISTURB, false)), back)
  }

  @Test fun `each setting is its own field`() {
    assertEquals("p/work/dnd/GRAYSCALE", SetDnd("work", DndKey.GRAYSCALE, 1).field)
  }

  @Test fun `a rule that doesn't match the profile is replaced`() {
    val w = DndRules.wanted(dnd(DndKey.GRAYSCALE to 1), cond("2026-12-09T10:00")).first { it.profileId == "work" }
    assertFalse(DndRules.needsNewRule(w.settings, isEnabled = true, w))
    // The user turned greyscale off by hand in Settings.
    assertTrue(DndRules.needsNewRule(w.settings + (DndKey.GRAYSCALE to 0), isEnabled = true, w))
    // Disabled in Settings: replaced while the profile blocks, left alone otherwise.
    assertTrue(DndRules.needsNewRule(w.settings, isEnabled = false, w.copy(active = true)))
    assertFalse(DndRules.needsNewRule(w.settings, isEnabled = false, w.copy(active = false)))
  }

  @Test fun `settings survive saving, and removed notification filter keys from older states are ignored`() {
    val s = dnd(DndKey.GRAYSCALE to 1, DndKey.DARK_THEME to 1)
    assertEquals(s, StateCodec.decode(StateCodec.encode(s)))
    val legacyJson = StateCodec.encode(s).replace("\"GRAYSCALE\":1", "\"GRAYSCALE\":1,\"ALARMS\":0,\"CALLS\":3")
    assertEquals(s, StateCodec.decode(legacyJson))
  }
}
