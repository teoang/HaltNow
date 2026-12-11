package io.github.teoang.haltnow

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.platform.LocalView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.teoang.haltnow.telemetry.Telemetry
import io.github.teoang.haltnow.ui.MainViewModel
import io.github.teoang.haltnow.ui.Screen
import io.github.teoang.haltnow.guard.ZenRules
import io.github.teoang.haltnow.ui.ScreenStack
import io.github.teoang.haltnow.ui.about.AboutScreen
import io.github.teoang.haltnow.ui.home.HomeScreen
import io.github.teoang.haltnow.ui.onboarding.AccessibilityRequiredScreen
import io.github.teoang.haltnow.ui.onboarding.OnboardingScreen
import io.github.teoang.haltnow.ui.pending.WaitingChangesScreen
import io.github.teoang.haltnow.ui.profile.ProfileScreen
import io.github.teoang.haltnow.ui.profile.ProfileWizard
import io.github.teoang.haltnow.ui.settings.SettingsScreen
import io.github.teoang.haltnow.ui.theme.HaltNowTheme

class MainActivity : ComponentActivity() {

  private val vm: MainViewModel by viewModels()
  private var pendingOpen: Screen? = null
  private var backStack: MutableList<Screen>? = null

  override fun onCreate(savedInstanceState: Bundle?) {
    enableEdgeToEdge()
    super.onCreate(savedInstanceState)
    // A recreated activity gets the same intent again: its screen is already in the saved stack.
    if (savedInstanceState == null) {
      pendingOpen = screenFor(intent)
      startDumbphone(intent)
    }
    setContent {
      val state by vm.state.collectAsStateWithLifecycle()
      val guardOn by vm.guardOn.collectAsStateWithLifecycle()
      // Above the screens that can briefly replace everything (Accessibility off), so leaving
      // them doesn't drop the stack.
      val stack = rememberSaveable(saver = Screen.BackStackSaver) { mutableStateListOf<Screen>(Screen.Home) }
      backStack = stack
      val view = LocalView.current
      LaunchedEffect(Unit) { vm.haptics.collect { view.performHapticFeedback(it) } }
      HaltNowTheme(state.settings.theme) {
        if (!state.settings.onboardingDone) {
          OnboardingScreen(vm)
          return@HaltNowTheme
        }
        // Without Accessibility nothing can be blocked: HaltNow doesn't start (SPEC §6).
        if (!guardOn) {
          AccessibilityRequiredScreen()
          return@HaltNowTheme
        }
        pendingOpen?.let { open(stack, it); pendingOpen = null }
        val top = stack.last()
        LaunchedEffect(top) { Telemetry.screen(screenName(top)) }
        val back: () -> Unit = { if (stack.size > 1) stack.removeAt(stack.lastIndex) }
        BackHandler(enabled = stack.size > 1, onBack = back)
        val navigate: (Screen) -> Unit = { stack.add(it) }
        ScreenStack(stack) { screen ->
          when (screen) {
            Screen.Home -> HomeScreen(vm, navigate)
            Screen.Waiting -> WaitingChangesScreen(vm, back)
            Screen.Settings -> SettingsScreen(vm, navigate, back)
            Screen.About -> AboutScreen(vm, back)
            Screen.Onboarding -> OnboardingScreen(vm, onDone = back)
            Screen.NewProfile -> ProfileWizard(vm, onDone = { id -> back(); navigate(Screen.Profile(id)) }, onCancel = back)
            is Screen.Profile -> ProfileScreen(vm, screen.id, back)
          }
        }
      }
    }
  }

  /** Fixed screen names only: a profile's id or name is never sent. */
  private fun screenName(s: Screen) = when (s) {
    Screen.Home -> "Home"
    Screen.Waiting -> "Waiting"
    Screen.Settings -> "Settings"
    Screen.About -> "About"
    Screen.NewProfile -> "NewProfile"
    Screen.Onboarding -> "Onboarding"
    is Screen.Profile -> "Profile"
  }

  override fun onNewIntent(intent: Intent) {
    super.onNewIntent(intent)
    screenFor(intent)?.let { s -> backStack?.let { open(it, s) } ?: run { pendingOpen = s } }
    startDumbphone(intent)
  }

  /** Tapping a profile's Do Not Disturb rule in Android's settings opens that profile (#52). */
  private fun ruleProfile(intent: Intent?): String? {
    val ruleId = intent?.getStringExtra(android.app.NotificationManager.EXTRA_AUTOMATIC_RULE_ID) ?: return null
    val rule = runCatching { getSystemService(android.app.NotificationManager::class.java).getAutomaticZenRule(ruleId) }.getOrNull() ?: return null
    return ZenRules.profileOf(rule)?.takeIf { vm.state.value.profile(it) != null }
  }

  /** Opens [s] on top of the stack; Home goes back to the root instead. */
  private fun open(stack: MutableList<Screen>, s: Screen) {
    if (s == Screen.Home) while (stack.size > 1) stack.removeAt(stack.lastIndex) else stack.add(s)
  }

  /**
   * An app shortcut starts Dumbphone mode (#51). Only when none is running: starting again
   * could set an earlier end, which would only loosen the block.
   */
  private fun startDumbphone(intent: Intent?) {
    if (intent?.hasExtra(EXTRA_DUMBPHONE_MINUTES) != true) return
    // The shortcut XML may deliver the value as a string or as an int.
    val minutes = intent.getStringExtra(EXTRA_DUMBPHONE_MINUTES)?.toIntOrNull()
      ?: intent.getIntExtra(EXTRA_DUMBPHONE_MINUTES, 0)
    if (minutes <= 0) return
    val state = vm.state.value
    if (!state.settings.onboardingDone || state.activeQuickBlock(System.currentTimeMillis()) != null) return
    vm.startQuickBlock(minutes)
  }

  private fun screenFor(intent: Intent?): Screen? = ruleProfile(intent)?.let { Screen.Profile(it) } ?: when (intent?.getStringExtra(EXTRA_OPEN)) {
    // Home shows the update card with its Update button.
    OPEN_UPDATE -> Screen.Home
    OPEN_PROFILE -> intent.getStringExtra(EXTRA_PROFILE_ID)?.let { Screen.Profile(it) }
    else -> null
  }

  companion object {
    const val EXTRA_OPEN = "open"
    const val EXTRA_DUMBPHONE_MINUTES = "dumbphone_minutes"
    const val EXTRA_PROFILE_ID = "profile_id"
    const val OPEN_UPDATE = "update"
    const val OPEN_PROFILE = "profile"
  }
}
