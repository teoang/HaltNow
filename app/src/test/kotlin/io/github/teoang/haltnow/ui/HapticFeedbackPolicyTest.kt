package io.github.teoang.haltnow.ui

import android.view.HapticFeedbackConstants
import io.github.teoang.haltnow.core.Backup
import io.github.teoang.haltnow.core.CreateProfile
import io.github.teoang.haltnow.core.PendingChange
import io.github.teoang.haltnow.core.Profile
import io.github.teoang.haltnow.core.RestoreBackup
import io.github.teoang.haltnow.core.SetDelay
import io.github.teoang.haltnow.core.SetEnabled
import io.github.teoang.haltnow.core.SetPreventBypasses
import io.github.teoang.haltnow.core.SetQuickBlockEnd
import io.github.teoang.haltnow.core.SetStrictMode
import io.github.teoang.haltnow.core.SetVacation
import io.github.teoang.haltnow.core.Vacation
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class HapticFeedbackPolicyTest {

  private val now = 10_000L

  @Test fun `queued changes always play CLOCK_TICK`() {
    val change = RestoreBackup(Backup(profiles = emptyList()))
    val queued = listOf(PendingChange("1", change, now, now + 60_000L))
    assertEquals(HapticFeedbackConstants.CLOCK_TICK, hapticForChanges(listOf(change), queued, now))
  }

  @Test fun `creating a profile plays CONFIRM`() {
    val change = CreateProfile(Profile(id = "p1", name = "Work"))
    assertEquals(HapticFeedbackConstants.CONFIRM, hapticForChanges(listOf(change), emptyList(), now))
  }

  @Test fun `extending Dumbphone mode plays CONFIRM while stopping it does not`() {
    assertEquals(
      HapticFeedbackConstants.CONFIRM,
      hapticForChanges(listOf(SetQuickBlockEnd(now + 300_000L)), emptyList(), now),
    )
    assertNull(hapticForChanges(listOf(SetQuickBlockEnd(now)), emptyList(), now))
  }

  @Test fun `immediate backup restore plays CONFIRM`() {
    val change = RestoreBackup(Backup(profiles = emptyList()))
    assertEquals(HapticFeedbackConstants.CONFIRM, hapticForChanges(listOf(change), emptyList(), now))
  }

  @Test fun `turning on core modes and profiles plays CONFIRM while ordinary edits do not`() {
    assertEquals(HapticFeedbackConstants.CONFIRM, hapticForChanges(listOf(SetStrictMode(true)), emptyList(), now))
    assertEquals(HapticFeedbackConstants.CONFIRM, hapticForChanges(listOf(SetPreventBypasses(true)), emptyList(), now))
    assertEquals(HapticFeedbackConstants.CONFIRM, hapticForChanges(listOf(SetVacation(Vacation(now, now + 60_000L))), emptyList(), now))
    assertEquals(HapticFeedbackConstants.CONFIRM, hapticForChanges(listOf(SetEnabled("p1", true)), emptyList(), now))
    assertNull(hapticForChanges(listOf(SetStrictMode(false)), emptyList(), now))
    assertNull(hapticForChanges(listOf(SetDelay(600)), emptyList(), now))
  }
}
