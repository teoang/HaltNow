package io.github.teoang.haltnow.guard

import android.app.AutomaticZenRule
import android.app.NotificationManager
import android.content.Context
import android.service.notification.ZenDeviceEffects
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.teoang.haltnow.core.AppState
import io.github.teoang.haltnow.core.Conditions
import io.github.teoang.haltnow.core.DndKey
import io.github.teoang.haltnow.core.Profile
import io.github.teoang.haltnow.core.ProfileOptions
import io.github.teoang.haltnow.core.withDnd
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.time.ZoneId

/**
 * #64: a profile's Do Not Disturb mode carries the profile's settings, and a mode changed outside
 * HaltNow is replaced by a new one with HaltNow's settings, once, without a recreate loop.
 */
@RunWith(AndroidJUnit4::class)
class ZenRulesTest {

  private val context: Context = InstrumentationRegistry.getInstrumentation().targetContext
  private val nm = context.getSystemService(NotificationManager::class.java)
  private val listener = "${context.packageName}/${NotificationGuard::class.java.name}"

  private fun shell(cmd: String) {
    InstrumentationRegistry.getInstrumentation().uiAutomation.executeShellCommand(cmd).close()
    Thread.sleep(500)
  }

  private val state = AppState(
    profiles = listOf(
      Profile(
        id = "zen-itest",
        name = "Zen test",
        enabled = true,
        alwaysOn = true,
        sites = setOf("example.com"),
        options = ProfileOptions(doNotDisturb = true).withDnd(DndKey.GRAYSCALE, 1),
      ),
    ),
  )
  private val conditions get() = Conditions(System.currentTimeMillis(), ZoneId.systemDefault())

  private fun ours(): Map.Entry<String, AutomaticZenRule> =
    nm.automaticZenRules.entries.single { ZenRules.profileOf(it.value) == "zen-itest" }

  @Before fun setUp() {
    // The app's own sync would remove a rule for a profile it doesn't have.
    shell("cmd notification disallow_listener $listener")
    shell("cmd notification allow_dnd ${context.packageName}")
  }

  @After fun tearDown() {
    ZenRules.sync(context, AppState(), conditions)
    shell("cmd notification allow_listener $listener")
  }

  @Test fun aModeChangedOutsideHaltNowIsReplacedOnce() {
    ZenRules.sync(context, state, conditions)
    val (firstId, first) = ours()
    assertTrue(first.deviceEffects!!.shouldDisplayGrayscale())

    // Nothing changed: the same rule stays.
    ZenRules.sync(context, state, conditions)
    assertEquals(firstId, ours().key)

    // Greyscale turned off from outside.
    nm.updateAutomaticZenRule(
      firstId,
      AutomaticZenRule.Builder(first).setDeviceEffects(ZenDeviceEffects.Builder().setShouldUseNightMode(true).build()).build(),
    )
    ZenRules.sync(context, state, conditions)
    val (secondId, second) = ours()
    assertNotEquals(firstId, secondId)
    assertTrue(second.deviceEffects!!.shouldDisplayGrayscale())
    assertTrue(!second.deviceEffects!!.shouldUseNightMode())

    // And it stays.
    ZenRules.sync(context, state, conditions)
    ZenRules.sync(context, state, conditions)
    assertEquals(secondId, ours().key)
  }

  @Test fun allowAllNotificationsUsesFilterAllAndStaysActive() {
    val allowAll = state.copy(
      profiles = state.profiles.map {
        it.copy(options = it.options.withDnd(DndKey.ALLOW_ALL_NOTIFICATIONS, 1))
      },
    )
    ZenRules.sync(context, allowAll, conditions)
    val (firstId, first) = ours()
    assertEquals(NotificationManager.INTERRUPTION_FILTER_ALL, first.interruptionFilter)
    assertTrue(first.deviceEffects!!.shouldDisplayGrayscale())
    assertEquals(android.service.notification.Condition.STATE_TRUE, nm.getAutomaticZenRuleState(firstId))

    // Syncing again keeps the same active rule without recreating or toggling it.
    ZenRules.sync(context, allowAll, conditions)
    assertEquals(firstId, ours().key)
    assertEquals(android.service.notification.Condition.STATE_TRUE, nm.getAutomaticZenRuleState(firstId))

    // Changing interruption filter outside HaltNow replaces the rule once.
    nm.updateAutomaticZenRule(
      firstId,
      AutomaticZenRule.Builder(first).setInterruptionFilter(NotificationManager.INTERRUPTION_FILTER_PRIORITY).build(),
    )
    ZenRules.sync(context, allowAll, conditions)
    val (secondId, second) = ours()
    assertNotEquals(firstId, secondId)
    assertEquals(NotificationManager.INTERRUPTION_FILTER_ALL, second.interruptionFilter)
  }
}
