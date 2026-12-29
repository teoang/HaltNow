package io.github.teoang.haltnow.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OptionBlocksTest {

  private val hide = ProfileOption.HIDE_NOTIFICATIONS
  private val instagram = "com.instagram.android"
  private val monday = cond("2026-03-02T10:00")
  private fun Profile.hiding() = copy(options = options.with(hide, true))
  private fun until(s: AppState, pkg: String = instagram, c: Conditions = monday, option: ProfileOption = hide, allowed: Set<String> = emptySet()) =
    OptionBlocks.until(s, pkg, c, option) { allowed }

  @Test fun `a blocked app is hidden until its block ends`() {
    assertEquals(at("2026-03-02T18:00"), until(strict(work().hiding())))
    assertNull("not blocked", until(strict(work().hiding()), "com.whatsapp"))
    assertNull("outside the hours", until(strict(work().hiding()), c = cond("2026-03-02T20:00")))
    assertFalse("nor is the option on then", OptionBlocks.isOn(strict(work().hiding()), cond("2026-03-02T20:00"), hide))
    assertNull("another option", until(strict(work().hiding()), option = ProfileOption.PAUSE_PLAYBACK))
    assertNull("never blocked", until(strict(work().hiding()), allowed = setOf(instagram)))
  }

  @Test fun `an option doesn't reach the apps only another profile blocks`() {
    val chat = Profile(id = "chat", name = "Chat", enabled = true, alwaysOn = true, appRules = blocked("com.whatsapp"))
    val s = strict(work(), chat.hiding())
    assertNull(until(s))
    assertTrue(OptionBlocks.isOn(s, monday, hide))
    // Nor is its end the one of the other profile.
    val both = strict(work().hiding(), chat.copy(appRules = blocked(instagram)))
    assertEquals(at("2026-03-02T18:00"), until(both))
  }

  @Test fun `without a planned end it is an hour at a time`() {
    val always = Profile(id = "a", name = "Always", enabled = true, alwaysOn = true, appRules = blocked(instagram)).hiding()
    assertEquals(monday.now + 3_600_000L, until(strict(always)))
  }

  @Test fun `Dumbphone mode has its own options, and none in an emergency`() {
    val end = at("2026-03-02T10:30")
    fun dumbphone(on: Boolean) = AppState(
      settings = Settings(dumbphone = DumbphoneSettings(hideNotifications = on)),
      quickBlock = QuickBlock(end),
    )
    assertEquals(end, until(dumbphone(true)))
    assertNull(until(dumbphone(false)))
    assertNull("over", until(dumbphone(true), c = cond("2026-03-02T10:30")))
    // A profile that hides doesn't make the ones of Dumbphone mode hidden.
    assertNull(until(dumbphone(false).copy(profiles = listOf(work().hiding())), "com.whatsapp"))
    val emergency = EmergencySession(startedAt = monday.now - 1_000, endsAt = monday.now + 60_000, cooldownEndsAt = monday.now + 120_000)
    assertFalse(OptionBlocks.isOn(dumbphone(true).copy(emergency = emergency), monday, hide))
  }

  @Test fun `nothing on doesn't even ask which apps are never blocked`() {
    assertNull(OptionBlocks.until(strict(work()), instagram, monday, hide) { error("asked") })
  }

  @Test fun `hidden for a minute at least and a day at most`() {
    assertEquals(60_000L, OptionBlocks.hideForMs(until = 10, now = 0))
    assertEquals(600_000L, OptionBlocks.hideForMs(until = 600_000, now = 0))
    assertEquals(86_400_000L, OptionBlocks.hideForMs(until = Long.MAX_VALUE, now = 0))
  }
}
