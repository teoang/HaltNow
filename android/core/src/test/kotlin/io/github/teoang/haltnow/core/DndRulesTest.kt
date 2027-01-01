package io.github.teoang.haltnow.core

import org.junit.Assert.assertEquals
import org.junit.Test

/** #52: one Do Not Disturb rule per profile with the option, on while the profile blocks. */
class DndRulesTest {

  private val dnd = ProfileOptions(doNotDisturb = true)
  private val noDumbphoneDnd = DumbphoneSettings(doNotDisturb = false, dndSettings = emptyMap())
  private val state = strict(work().copy(options = dnd), night(), work().copy(id = "gym", name = "Gym", options = dnd, enabled = false))
    .let { it.copy(settings = it.settings.copy(dumbphone = noDumbphoneDnd)) }

  @Test fun `a rule for each profile with the option, on only while it blocks`() {
    val during = DndRules.wanted(state, cond("2026-12-09T10:00"))
    assertEquals(
      listOf(DndRules.Wanted("work", "Work", true), DndRules.Wanted("gym", "Gym", false)),
      during,
    )
    assertEquals(false, DndRules.wanted(state, cond("2026-12-09T20:00")).first { it.profileId == "work" }.active)
  }

  @Test fun `Do Not Disturb turned off by hand while the profile blocks is turned back on`() {
    val on = DndRules.Wanted("work", "Work", true)
    assertEquals(listOf(false, true), DndRules.toSend(on, lastSent = true, ruleOn = false))
    assertEquals(emptyList<Boolean>(), DndRules.toSend(on, lastSent = true, ruleOn = true))
  }

  @Test fun `state changes are sent once`() {
    val off = DndRules.Wanted("work", "Work", false)
    assertEquals(listOf(false), DndRules.toSend(off, lastSent = true, ruleOn = true))
    assertEquals(emptyList<Boolean>(), DndRules.toSend(off, lastSent = false, ruleOn = false))
    assertEquals(listOf(false, true), DndRules.toSend(off.copy(active = true), lastSent = false, ruleOn = false))
  }

  @Test fun `rules of deleted profiles, or with the option off, are removed`() {
    val wanted = DndRules.wanted(state, cond("2026-12-09T10:00"))
    val existing = mapOf("r1" to "work", "r2" to "night", "r3" to "deleted", "r4" to null)
    assertEquals(listOf("r2", "r3", "r4"), DndRules.stale(existing, wanted))
  }

  @Test fun `a call gives the colors back and leaves the rest of the mode on`() {
    val options = dnd.withDnd(DndKey.GRAYSCALE, 1).withDnd(DndKey.DIM_WALLPAPER, 1)
    fun rules(o: ProfileOptions, at: String, inCall: Boolean, gray: Boolean = false) =
      DndRules.wanted(state.copy(profiles = listOf(work().copy(options = o))), cond(at), gray = gray, inCall = inCall)
    fun isGray(r: List<DndRules.Wanted>) = r.any { it.active && it.settings[DndKey.GRAYSCALE] == 1 }
    val during = "2026-12-09T10:00"
    val except = options.withDnd(DndKey.GRAYSCALE_EXCEPT_CALLS, 1)
    assertEquals(true, isGray(rules(except, during, inCall = false)))
    val inCall = rules(except, during, inCall = true)
    assertEquals(false, isGray(inCall))
    val work = inCall.first { it.profileId == "work" }
    assertEquals(true, work.active)
    assertEquals(1, work.settings[DndKey.DIM_WALLPAPER])
    assertEquals("the rule doesn't change with the call", rules(except, during, inCall = false).first { it.profileId == "work" }, work)
    assertEquals("without the option", true, isGray(rules(options, during, inCall = true)))
    assertEquals("an app with its own Grayscale", true, isGray(rules(except, during, inCall = true, gray = true)))
    assertEquals("not blocking", false, isGray(rules(except, "2026-12-09T20:00", inCall = false)))
  }

  @Test fun `Dumbphone mode with Do Not Disturb has its own rule, active only while running and not in emergency`() {
    val c = cond("2026-12-09T10:00")
    val d = DumbphoneSettings(doNotDisturb = true, dndSettings = mapOf(DndKey.GRAYSCALE to 1))
    val idle = AppState(settings = Settings(dumbphone = d))
    val idleRule = DndRules.wanted(idle, c, "Dumbphone mode").single()
    assertEquals(DndRules.DUMBPHONE_ID, idleRule.profileId)
    assertEquals(false, idleRule.active)
    assertEquals(1, idleRule.settings[DndKey.GRAYSCALE])

    val active = idle.copy(quickBlock = QuickBlock(endsAt = c.now + 30 * MINUTE_MS))
    assertEquals(true, DndRules.wanted(active, c, "Dumbphone mode").single().active)

    val inEmergency = active.copy(emergency = EmergencySession(c.now - 1_000L, c.now + 29_000L, c.now + HOUR_MS))
    assertEquals(false, DndRules.wanted(inEmergency, c, "Dumbphone mode").single().active)
  }
}
