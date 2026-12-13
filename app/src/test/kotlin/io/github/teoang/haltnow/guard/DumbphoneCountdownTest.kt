package io.github.teoang.haltnow.guard

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import io.github.teoang.haltnow.ui.home.QuickBlockCardContent
import io.github.teoang.haltnow.ui.theme.HaltNowTheme
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** #75: cancellable 5-second Dumbphone mode pre-start countdown, vibration and UI. */
@RunWith(RobolectricTestRunner::class)
class DumbphoneCountdownTest {

  @get:Rule val compose = createComposeRule()

  private class FakeVibrator : DumbphoneVibrator {
    val events = mutableListOf<String>()
    override fun startCountdown() { events += "start" }
    override fun stopCountdown() { events += "stop" }
    override fun confirmActivation() { events += "confirm" }
  }

  @Test fun `counts down from 5 to 1, vibrates repeatedly, and activates only at zero excluding the 5 seconds`() {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
    try {
      val vibrator = FakeVibrator()
      val ticks = mutableListOf<CompletableDeferred<Unit>>()
      var now = 10_000L
      val activatedAt = mutableListOf<Pair<Int, Long>>()

      val controller = DumbphoneCountdown(
        scope = scope,
        vibrator = vibrator,
        skipCountdown = { false },
        isActive = { false },
        onActivate = { minutes -> activatedAt += minutes to now },
        delayMs = { ms ->
          val d = CompletableDeferred<Unit>()
          ticks += d
          d.await()
          now += ms
        },
      )

      controller.requestStart(30)
      assertEquals(listOf("start"), vibrator.events)
      assertEquals(PendingDumbphone(30, 5), controller.pending.value)
      assertTrue(activatedAt.isEmpty())

      for (expectedNext in listOf(4, 3, 2, 1)) {
        ticks.removeAt(0).complete(Unit)
        assertEquals(PendingDumbphone(30, expectedNext), controller.pending.value)
        assertTrue(activatedAt.isEmpty())
      }

      // Final second completes -> activates at now = 15_000L (5s excluded from the 30-min session).
      ticks.removeAt(0).complete(Unit)
      assertNull(controller.pending.value)
      assertEquals(listOf(30 to 15_000L), activatedAt)
      assertEquals(listOf("start", "confirm"), vibrator.events)
    } finally {
      scope.cancel()
    }
  }

  @Test fun `cancelling during countdown stops vibration and never activates`() {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
    try {
      val vibrator = FakeVibrator()
      val ticks = mutableListOf<CompletableDeferred<Unit>>()
      var activated = false

      val controller = DumbphoneCountdown(
        scope = scope,
        vibrator = vibrator,
        skipCountdown = { false },
        isActive = { false },
        onActivate = { activated = true },
        delayMs = {
          val d = CompletableDeferred<Unit>()
          ticks += d
          d.await()
        },
      )

      controller.requestStart(15)
      ticks.removeAt(0).complete(Unit)
      assertEquals(PendingDumbphone(15, 4), controller.pending.value)

      controller.cancel()
      assertNull(controller.pending.value)
      assertEquals(listOf("start", "stop"), vibrator.events)
      assertEquals(false, activated)
    } finally {
      scope.cancel()
    }
  }

  @Test fun `skipping countdown in Advanced Mode starts immediately with only confirmation vibration`() {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
    try {
      val vibrator = FakeVibrator()
      val activated = mutableListOf<Int>()

      val controller = DumbphoneCountdown(
        scope = scope,
        vibrator = vibrator,
        skipCountdown = { true },
        isActive = { false },
        onActivate = { activated += it },
      )

      controller.requestStart(60)
      assertNull(controller.pending.value)
      assertEquals(listOf(60), activated)
      assertEquals(listOf("confirm"), vibrator.events)
    } finally {
      scope.cancel()
    }
  }

  @Test fun `countdown card updates live inside the card and cancels on tap`() {
    var countdown by mutableStateOf<PendingDumbphone?>(PendingDumbphone(30, 5))
    var cancelled = false
    compose.setContent {
      HaltNowTheme {
        QuickBlockCardContent(
          active = null,
          countdown = countdown,
          now = 0L,
          stopPending = false,
          onStart = {},
          onExtend = {},
          onStop = {},
          onCancelCountdown = { cancelled = true; countdown = null },
        )
      }
    }

    compose.onNodeWithText("Starting for 30 min in 5 s").assertExists()
    countdown = PendingDumbphone(30, 3)
    compose.onNodeWithText("Starting for 30 min in 3 s").assertExists()
    compose.onNodeWithText("Cancel").performClick()
    assertTrue(cancelled)
    compose.onNodeWithText("Cancel").assertDoesNotExist()
  }
}
