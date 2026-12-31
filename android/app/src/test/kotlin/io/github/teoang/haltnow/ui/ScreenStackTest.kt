package io.github.teoang.haltnow.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import io.github.teoang.haltnow.core.AppState
import io.github.teoang.haltnow.core.BlockReason
import io.github.teoang.haltnow.core.DndKey
import io.github.teoang.haltnow.core.EditPlace
import io.github.teoang.haltnow.core.PendingChange
import io.github.teoang.haltnow.core.Place
import io.github.teoang.haltnow.core.Profile
import io.github.teoang.haltnow.core.ProfileOption
import io.github.teoang.haltnow.core.SetDay
import io.github.teoang.haltnow.core.SetDelay
import io.github.teoang.haltnow.core.SetDumbphoneAllowedApps
import io.github.teoang.haltnow.core.SetDumbphoneDnd
import io.github.teoang.haltnow.core.SetDumbphoneOption
import io.github.teoang.haltnow.core.SetQuickBlockEnd
import io.github.teoang.haltnow.core.SetScreenTimeExcluded
import io.github.teoang.haltnow.core.SetSectionException
import io.github.teoang.haltnow.core.SetSkipDumbphoneCountdown
import io.github.teoang.haltnow.core.SetVacation
import io.github.teoang.haltnow.ui.pending.WaitingGroup
import io.github.teoang.haltnow.ui.pending.changeInfo
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import io.github.teoang.haltnow.ui.settings.waitingIn

@RunWith(RobolectricTestRunner::class)
class ScreenStackTest {

  @get:Rule val compose = createComposeRule()

  private val stack = mutableStateListOf<Screen>(Screen.Home)

  /** Each screen shows a saved step counter, like the wizard's current step. */
  private fun show() = compose.setContent {
    ScreenStack(stack) { screen ->
      var step by rememberSaveable { mutableIntStateOf(0) }
      Column {
        Text("$screen step $step")
        Button(onClick = { step++ }) { Text("next") }
      }
    }
  }

  private fun go(change: () -> Unit) {
    compose.runOnIdle(change)
    compose.waitForIdle()
  }

  private fun roundTrip(s: Screen): Screen = Json.decodeFromString(Json.encodeToString(s))

  @Test fun `#55 a finished wizard opens again from its first step`() {
    show()
    go { stack.add(Screen.NewProfile) }
    repeat(3) { compose.onNodeWithText("next").performClick() }
    compose.onNodeWithText("${Screen.NewProfile} step 3").assertIsDisplayed()
    // Finishing the wizard replaces it with the new profile, without Back.
    go { stack.removeAt(stack.lastIndex); stack.add(Screen.Profile("p1")) }
    go { stack.removeAt(stack.lastIndex) }
    go { stack.add(Screen.NewProfile) }
    compose.onNodeWithText("${Screen.NewProfile} step 0").assertIsDisplayed()
  }

  @Test fun `#48 a screen under another one keeps its state`() {
    show()
    go { stack.add(Screen.Settings()) }
    compose.onNodeWithText("next").performClick()
    go { stack.add(Screen.About) }
    go { stack.removeAt(stack.lastIndex) }
    compose.onNodeWithText("${Screen.Settings()} step 1").assertIsDisplayed()
  }

  @Test fun `block reasons and waiting changes map to the matching screen and round-trip through serialization`() {
    assertEquals(ProfileHighlight.APPS, highlightSectionFor(BlockReason.Kind.LISTED_APP))
    assertEquals(ProfileHighlight.APPS, highlightSectionFor(BlockReason.Kind.LIMIT_APP_TIME))
    assertEquals(ProfileHighlight.SITES, highlightSectionFor(BlockReason.Kind.LISTED_SITE))
    assertEquals(ProfileHighlight.SITES, highlightSectionFor(BlockReason.Kind.UNSUPPORTED_BROWSER))
    assertEquals(ProfileHighlight.APP_SECTIONS, highlightSectionFor(BlockReason.Kind.APP_SECTION))
    assertNull(highlightSectionFor(BlockReason.Kind.QUICK_BLOCK))

    val profileWithReason = Screen.Profile("work", ProfileHighlight.APP_SECTIONS, BlockReason.Kind.APP_SECTION, "youtube.shorts")
    assertEquals(profileWithReason, roundTrip(profileWithReason))
    val profileWithSection = Screen.Profile("work", ProfileHighlight.WHEN)
    assertEquals(profileWithSection, roundTrip(profileWithSection))
    assertEquals(Screen.Profile("work"), roundTrip(Screen.Profile("work")))
    val vacationSettings = Screen.Settings(SettingsHighlight.VACATION)
    assertEquals(vacationSettings, roundTrip(vacationSettings))

    val state = AppState(profiles = listOf(Profile(id = "work", name = "Work")))
    assertEquals(Screen.Profile("work", ProfileHighlight.WHEN), changeInfo(SetDay("work", 1, false), state).screen)
    assertEquals(
      Screen.Profile("work", ProfileHighlight.APP_SECTIONS, appSection = "instagram.reels"),
      changeInfo(SetSectionException("work", "instagram.reels", "messages", true), state).screen,
    )
    val home = Place("Home", 45.0, 9.0, 200, "home")
    val atHome = AppState(profiles = listOf(Profile(id = "work", name = "Work", places = listOf(home))))
    val moved = changeInfo(EditPlace("home", 45.1, 9.0, 200), atHome)
    assertEquals(WaitingGroup.Profile("work"), moved.group)
    assertEquals(Screen.Profile("work", ProfileHighlight.PLACE), moved.screen)
    val excluding = AppState(pending = listOf(PendingChange("1", SetScreenTimeExcluded("com.maps", true), 0, 1)))
    assertEquals(1, excluding.waitingIn(SettingsHighlight.GENERAL))
    assertEquals(0, excluding.waitingIn(SettingsHighlight.PRIVACY))
    assertNull(changeInfo(SetDay("missing", 1, false), state).screen)
    assertEquals(Screen.Settings(SettingsHighlight.DELAY), changeInfo(SetDelay(60), state).screen)
    assertEquals(Screen.Settings(SettingsHighlight.VACATION), changeInfo(SetVacation(null), state).screen)
    assertEquals(Screen.Home, changeInfo(SetQuickBlockEnd(0L), state).screen)
    assertEquals(Screen.Dumbphone(), roundTrip(Screen.Dumbphone()))
    assertEquals(Screen.Dumbphone(openDnd = true), roundTrip(Screen.Dumbphone(openDnd = true)))
    assertEquals(Screen.Dumbphone(), changeInfo(SetDumbphoneAllowedApps(emptySet()), state).screen)
    assertEquals(Screen.Dumbphone(), changeInfo(SetDumbphoneOption(ProfileOption.HIDE_NOTIFICATIONS, true), state).screen)
    assertEquals(Screen.Dumbphone(), changeInfo(SetSkipDumbphoneCountdown(true), state).screen)
    assertEquals(Screen.Dumbphone(openDnd = true), changeInfo(SetDumbphoneDnd(DndKey.GRAYSCALE, 1), state).screen)
  }
}
