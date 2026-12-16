package io.github.teoang.haltnow.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** #5: updates wait for the Time Delay. */
class UpdateWaitTest {

  private val now = at("2026-12-11T10:00")
  private val waiting = strict().let { it.copy(settings = it.settings.copy(updatesWaitForDelay = true)) }

  @Test fun `turning the option on is immediate, turning it off waits`() {
    val on = TimeDelay.submit(strict(), SetUpdatesWait(true), now, newId())
    assertNull(on.queued)
    assertTrue(on.state.settings.updatesWaitForDelay)

    val off = TimeDelay.submit(on.state, SetUpdatesWait(false), now, newId())
    assertEquals(now + 3600_000, off.queued!!.appliesAt)
    assertTrue(off.state.settings.updatesWaitForDelay)
  }

  @Test fun `with the option on, Update queues one waiting entry that approves the update`() {
    val r = TimeDelay.submit(waiting, ApproveUpdate, now, newId())
    assertEquals(now + 3600_000, r.queued!!.appliesAt)
    assertEquals(1, r.state.pending.size)
    assertFalse(r.state.settings.updateApproved)

    assertFalse(TimeDelay.applyDue(r.state, now + 3599_000).settings.updateApproved)
    val due = TimeDelay.applyDue(r.state, now + 3600_000)
    assertTrue(due.settings.updateApproved)
    assertTrue(due.pending.isEmpty())

    val handled = TimeDelay.submit(due, UpdateHandled, now, newId())
    assertNull(handled.queued)
    assertFalse(handled.state.settings.updateApproved)
  }

  @Test fun `with the option off, Update is not queued`() {
    val r = TimeDelay.submit(strict(), ApproveUpdate, now, newId())
    assertNull(r.queued)
    assertTrue(r.state.settings.updateApproved)
  }

  @Test fun `the option counts as in use for Advanced Mode`() {
    assertTrue(AdvancedRules.canTurnOff(Settings()))
    assertFalse(AdvancedRules.canTurnOff(Settings(updatesWaitForDelay = true)))
  }

  @Test fun `the waiting update survives encode and decode`() {
    val r = TimeDelay.submit(waiting, ApproveUpdate, now, newId())
    val back = StateCodec.decode(StateCodec.encode(r.state))
    assertEquals(r.state, back)
    assertNotNull(back.pendingOn("settings/update"))
  }
}
