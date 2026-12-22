package io.github.teoang.haltnow

import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.view.HapticFeedbackConstants
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.teoang.haltnow.core.BlockReason
import io.github.teoang.haltnow.guard.GuardService
import io.github.teoang.haltnow.guard.ZenRules
import io.github.teoang.haltnow.telemetry.Telemetry
import io.github.teoang.haltnow.ui.FLOATING_BAR_SPACE
import io.github.teoang.haltnow.ui.FloatingNavBar
import io.github.teoang.haltnow.ui.LocalFloatingBarSpace
import io.github.teoang.haltnow.ui.MainViewModel
import io.github.teoang.haltnow.ui.NavSideBar
import io.github.teoang.haltnow.ui.Screen
import io.github.teoang.haltnow.ui.ScreenStack
import io.github.teoang.haltnow.ui.about.AboutScreen
import io.github.teoang.haltnow.ui.components.LocalHaptics
import io.github.teoang.haltnow.ui.components.screenBackground
import io.github.teoang.haltnow.ui.components.strongestHaptic
import io.github.teoang.haltnow.ui.home.HomeScreen
import io.github.teoang.haltnow.ui.navOnSide
import io.github.teoang.haltnow.ui.onboarding.AccessibilityRequiredScreen
import io.github.teoang.haltnow.ui.onboarding.OnboardingScreen
import io.github.teoang.haltnow.ui.pending.WaitingChangesScreen
import io.github.teoang.haltnow.ui.profile.ProfileScreen
import io.github.teoang.haltnow.ui.profile.ProfileWizard
import io.github.teoang.haltnow.ui.settings.SettingsPageScreen
import io.github.teoang.haltnow.ui.settings.SettingsScreen
import io.github.teoang.haltnow.ui.stats.StatsScreen
import io.github.teoang.haltnow.ui.theme.HaltNowTheme
import io.github.teoang.haltnow.ui.theme.isDarkTheme
import io.github.teoang.haltnow.update.UpdateState

class MainActivity : ComponentActivity() {

  private val vm: MainViewModel by viewModels()
  private var pendingOpen by mutableStateOf<Screen?>(null)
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
      var highlightProfileId by remember { mutableStateOf<String?>(null) }
      backStack = stack
      val view = LocalView.current
      LaunchedEffect(Unit) {
        while (true) {
          var feedback = vm.haptics.receive()
          // A control and the change it submits ask in the same frame: only the strongest plays.
          withFrameNanos {}
          while (true) feedback = strongestHaptic(feedback, vm.haptics.tryReceive().getOrNull() ?: break)
          view.performHapticFeedback(feedback)
        }
      }
      val dark = isDarkTheme(state.settings.theme)
      DisposableEffect(dark) {
        enableEdgeToEdge(
          statusBarStyle = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT) { dark },
          navigationBarStyle = SystemBarStyle.auto(NAV_BAR_LIGHT_SCRIM, NAV_BAR_DARK_SCRIM) { dark },
        )
        onDispose {}
      }
      CompositionLocalProvider(LocalHaptics provides vm::haptic) {
        HaltNowTheme(state.settings.theme) {
          if (!state.settings.onboardingDone) {
            OnboardingScreen(vm)
            return@HaltNowTheme
          }
          // Without Accessibility nothing can be blocked: HaltNow doesn't start.
          if (!guardOn) {
            AccessibilityRequiredScreen()
            return@HaltNowTheme
          }
          LaunchedEffect(pendingOpen) {
            pendingOpen?.let {
              open(stack, it)
              pendingOpen = null
            }
          }
          val top = stack.last()
          LaunchedEffect(top) { Telemetry.screen(screenName(top)) }
          val back: () -> Unit = { if (stack.size > 1) stack.removeAt(stack.lastIndex) }
          BackHandler(enabled = stack.size > 1, onBack = back)
          val navigate: (Screen) -> Unit = { stack.add(it) }
          val update by vm.updater.state.collectAsStateWithLifecycle()
          // The navigation bar shows only on its own screens, not on the ones opened from them.
          val tab = tabOf(stack)
          val onSide = navOnSide()
          val sideBar = tab != null && onSide
          val badge = update is UpdateState.Available
          val select: (Screen) -> Unit = { target ->
            if (tab != null && !sameTab(target, tab)) {
              view.performHapticFeedback(HapticFeedbackConstants.SEGMENT_TICK)
              selectTab(stack, target)
            }
          }
          Scaffold(
            contentWindowInsets = WindowInsets(0),
            // The one background behind every screen: theirs are see-through, so it is drawn once.
            modifier = Modifier.screenBackground(),
            containerColor = androidx.compose.ui.graphics.Color.Transparent,
            contentColor = MaterialTheme.colorScheme.onSurface,
          ) { padding ->
            Box(Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding)) {
              Row(Modifier.fillMaxSize()) {
                if (sideBar) NavSideBar(tab, badge, select)
                // On its side, a phone has the camera or the system bar left and right of the page.
                val sides = WindowInsets.safeDrawing
                val page = if (sideBar) {
                  Modifier.consumeWindowInsets(sides.only(WindowInsetsSides.Start)).windowInsetsPadding(sides.only(WindowInsetsSides.End))
                } else {
                  Modifier.windowInsetsPadding(sides.only(WindowInsetsSides.Horizontal))
                }
                Box(Modifier.weight(1f).then(page)) {
                  ScreenStack(stack) { screen ->
                    // By screen, not by what is on top now: a page that is leaving doesn't move.
                    val hasBar = !onSide && (screen == Screen.Home || screen == Screen.Stats || screen is Screen.Settings)
                    CompositionLocalProvider(LocalFloatingBarSpace provides if (hasBar) FLOATING_BAR_SPACE else 0.dp) {
                      when (screen) {
                        Screen.Home -> HomeScreen(
                          vm,
                          navigate,
                          highlightProfileId = highlightProfileId,
                          onHighlightConsumed = { highlightProfileId = null },
                        )
                        Screen.Stats -> StatsScreen(vm)
                        Screen.Waiting -> WaitingChangesScreen(vm, back, onNavigate = { open(stack, it) })
                        is Screen.Settings -> SettingsScreen(
                          vm,
                          navigate,
                          onBack = if (tab == null) back else null,
                          highlight = screen.highlight,
                        )
                        Screen.About -> AboutScreen(vm, back)
                        is Screen.SettingsSub -> SettingsPageScreen(vm, screen.page, back)
                        Screen.NewProfile -> ProfileWizard(
                          vm,
                          onDone = { id ->
                            highlightProfileId = id
                            open(stack, Screen.Home)
                          },
                          onCancel = back,
                        )
                        is Screen.Profile -> ProfileScreen(
                          vm,
                          screen.id,
                          back,
                          highlight = screen.highlight,
                          highlightReason = screen.highlightReason,
                          onCopied = { copiedId ->
                            highlightProfileId = copiedId
                            open(stack, Screen.Home)
                          },
                        )
                      }
                    }
                  }
                }
              }
              if (tab != null && !sideBar) {
                FloatingNavBar(
                  tab,
                  badge,
                  select,
                  onAdd = if (tab == Screen.Home) ({ navigate(Screen.NewProfile) }) else null,
                  modifier = Modifier.align(Alignment.BottomCenter),
                )
              }
            }
          }
        }
      }
    }
  }

  /** Fixed screen names only: a profile's id or name is never sent. */
  private fun screenName(s: Screen) = when (s) {
    Screen.Home -> "Home"
    Screen.Stats -> "Stats"
    Screen.Waiting -> "Waiting"
    is Screen.Settings -> "Settings"
    Screen.About -> "About"
    is Screen.SettingsSub -> "Settings/" + s.page.name
    Screen.NewProfile -> "NewProfile"
    is Screen.Profile -> "Profile"
  }

  /** The screen of the navigation bar on top of [stack], or null when another screen is open on top of it. */
  private fun tabOf(stack: List<Screen>): Screen? {
    val top = stack.last()
    return when {
      stack.size == 1 && top == Screen.Home -> top
      stack.size == 2 && (top == Screen.Stats || top is Screen.Settings) -> top
      else -> null
    }
  }

  private fun sameTab(a: Screen, b: Screen) = a == b || (a is Screen.Settings && b is Screen.Settings)

  /** Home is the root; Statistics and Settings sit right above it, so Back goes to Home. */
  private fun selectTab(stack: MutableList<Screen>, target: Screen) {
    while (stack.size > 1) stack.removeAt(stack.lastIndex)
    if (target != Screen.Home) stack.add(target)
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
    when {
      s == Screen.Home -> while (stack.size > 1) stack.removeAt(stack.lastIndex)
      s is Screen.Profile && (stack.lastOrNull() as? Screen.Profile)?.id == s.id -> stack[stack.lastIndex] = s
      else -> stack.add(s)
    }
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
    if (
      !state.settings.onboardingDone ||
      !GuardService.isEnabled(this) ||
      state.activeQuickBlock(System.currentTimeMillis()) != null
    ) return
    vm.startQuickBlock(minutes)
  }

  private fun screenFor(intent: Intent?): Screen? = ruleProfile(intent)?.let { Screen.Profile(it) } ?: when (intent?.getStringExtra(EXTRA_OPEN)) {
    // Home shows the update card with its Update button.
    OPEN_UPDATE -> Screen.Home
    OPEN_PROFILE -> intent.getStringExtra(EXTRA_PROFILE_ID)?.let { id ->
      val reason = intent.getStringExtra(EXTRA_BLOCK_REASON)?.let { name ->
        BlockReason.Kind.entries.find { it.name == name }
      }
      Screen.Profile(id, highlightReason = reason)
    }
    else -> if (intent?.hasExtra(EXTRA_DUMBPHONE_MINUTES) == true) Screen.Home else null
  }

  companion object {
    const val EXTRA_OPEN = "open"
    const val EXTRA_DUMBPHONE_MINUTES = "dumbphone_minutes"
    const val EXTRA_PROFILE_ID = "profile_id"
    const val EXTRA_BLOCK_REASON = "block_reason"
    const val OPEN_UPDATE = "update"
    const val OPEN_PROFILE = "profile"
    // AOSP EdgeToEdge default 3-button navigation bar scrims.
    private const val NAV_BAR_LIGHT_SCRIM = 0xE6FFFFFF.toInt()
    private const val NAV_BAR_DARK_SCRIM = 0x801B1B1B.toInt()
  }
}
