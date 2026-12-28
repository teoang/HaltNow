package io.github.teoang.haltnow

import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.view.HapticFeedbackConstants
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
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
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSerializable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation3.runtime.NavBackStack
import androidx.navigation3.runtime.serialization.NavBackStackSerializer
import kotlinx.serialization.serializer
import io.github.teoang.haltnow.core.BlockReason
import io.github.teoang.haltnow.core.DiagnosticText
import io.github.teoang.haltnow.core.DndRules
import io.github.teoang.haltnow.diagnostics.DiagnosticLog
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
import io.github.teoang.haltnow.ui.SettingsHighlight
import io.github.teoang.haltnow.ui.SettingsPage
import io.github.teoang.haltnow.ui.about.AboutScreen
import io.github.teoang.haltnow.ui.components.LocalHaptics
import io.github.teoang.haltnow.ui.components.screenBackground
import io.github.teoang.haltnow.ui.components.strongestHaptic
import io.github.teoang.haltnow.ui.home.DumbphoneScreen
import io.github.teoang.haltnow.ui.home.HomeScreen
import io.github.teoang.haltnow.ui.navOnSide
import io.github.teoang.haltnow.ui.onboarding.AccessibilityRequiredScreen
import io.github.teoang.haltnow.ui.onboarding.OnboardingScreen
import io.github.teoang.haltnow.ui.pending.WaitingChangesScreen
import io.github.teoang.haltnow.ui.profile.ProfileListPane
import io.github.teoang.haltnow.ui.profile.ProfileScreen
import io.github.teoang.haltnow.ui.profile.ProfileWizard
import io.github.teoang.haltnow.ui.settings.SettingsListPane
import io.github.teoang.haltnow.ui.settings.DiagnosticsScreen
import io.github.teoang.haltnow.ui.settings.LightLogScreen
import io.github.teoang.haltnow.ui.settings.SettingsPageScreen
import io.github.teoang.haltnow.ui.settings.SettingsScreen
import io.github.teoang.haltnow.ui.settings.rememberLeaveActions
import io.github.teoang.haltnow.ui.settings.settingsPageOf
import io.github.teoang.haltnow.ui.stats.StatsScreen
import io.github.teoang.haltnow.ui.theme.HaltNowTheme
import io.github.teoang.haltnow.ui.theme.isDarkTheme
import io.github.teoang.haltnow.ui.twoPanes
import io.github.teoang.haltnow.update.UpdateState

class MainActivity : ComponentActivity() {

  private val vm: MainViewModel by viewModels()
  private val hapticSink: (Int) -> Unit = { vm.haptic(it) }
  private var pendingOpen by mutableStateOf<Screen?>(null)
  private var backStack: MutableList<Screen>? = null

  override fun onCreate(savedInstanceState: Bundle?) {
    enableEdgeToEdge()
    super.onCreate(savedInstanceState)
    // A recreated activity gets the same intent again: its screen is already in the saved stack.
    if (savedInstanceState == null) {
      pendingOpen = screenFor(intent)
      // Register before starting Dumbphone so a cold-start shortcut with Skip countdown plays CONFIRM.
      (application as HaltNowApp).foregroundHaptic = hapticSink
      startDumbphone(intent)
    }
    setContent {
      val state by vm.state.collectAsStateWithLifecycle()
      val guardOn by vm.guardOn.collectAsStateWithLifecycle()
      // Above the screens that can briefly replace everything (Accessibility off), so leaving
      // them doesn't drop the stack.
      val stack = rememberSerializable(serializer = NavBackStackSerializer<Screen>(serializer())) {
        NavBackStack(Screen.Home)
      }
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
          LaunchedEffect(top) {
            Telemetry.screen(screenName(top))
            DiagnosticLog.log("page") {
              "HaltNow shows ${screenName(top)}" + if (top is Screen.Profile) ", ${DiagnosticText.profile(vm.state.value, top.id)}" else ""
            }
          }
          val back: () -> Unit = { if (stack.size > 1) stack.removeAt(stack.lastIndex) }
          val navigate: (Screen) -> Unit = { stack.add(it) }
          val update by vm.updater.state.collectAsStateWithLifecycle()
          // The navigation bar shows only on its own screens, not on the ones opened from them.
          val tab = tabOf(stack)
          val onSide = navOnSide()
          val panes = twoPanes()
          // Like an open profile: the list of Settings takes the place of the navigation bar.
          val settingsPane = panes && isSettings(top)
          val sideBar = tab != null && onSide && !settingsPane
          val leaveSettings: () -> Unit = {
            while (stack.size > 1 && isSettings(stack.last())) stack.removeAt(stack.lastIndex)
          }
          // Next to their list the pages are all at the same level; only Emergency mode and the logs open from one of them.
          val paneBack = if (settingsPane && top != Screen.SettingsSub(SettingsPage.EMERGENCY) && !isLog(top)) leaveSettings else back
          var settingsPulse by remember { mutableIntStateOf(0) }
          val openSettings: (Screen) -> Unit = { target ->
            settingsPulse++
            leaveSettings()
            // Under a page there is always Settings, to go back to once the window is narrow.
            if (target !is Screen.Settings) stack.add(Screen.Settings())
            stack.add(target)
          }
          // Above both layouts of Settings, so turning the phone doesn't close their sheets.
          val leave = rememberLeaveActions(vm) { openSettings(Screen.Settings(SettingsHighlight.PREVENT_BYPASSES)) }
          val openProfile = (top as? Screen.Profile)?.id?.takeIf { panes }
          val badge = update is UpdateState.Available
          val select: (Screen) -> Unit = { target ->
            if (tab != null && !sameTab(target, tab)) {
              vm.haptic(HapticFeedbackConstants.SEGMENT_TICK)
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
                if (openProfile != null) {
                  ProfileListPane(vm, openProfile, onSelect = { stack[stack.lastIndex] = Screen.Profile(it) }, onBack = back)
                }
                if (settingsPane) {
                  SettingsListPane(
                    vm,
                    top,
                    onOpen = openSettings,
                    leave = leave,
                    onBack = leaveSettings,
                  )
                }
                // On its side, a phone has the camera or the system bar left and right of the page.
                val sides = WindowInsets.safeDrawing
                val page = if (panes && top == Screen.NewProfile) {
                  // Its list of steps goes up to the edge, as the others do.
                  Modifier.windowInsetsPadding(sides.only(WindowInsetsSides.End))
                } else if (sideBar || openProfile != null || settingsPane) {
                  Modifier.consumeWindowInsets(sides.only(WindowInsetsSides.Start)).windowInsetsPadding(sides.only(WindowInsetsSides.End))
                } else {
                  Modifier.windowInsetsPadding(sides.only(WindowInsetsSides.Horizontal))
                }
                Box(Modifier.weight(1f).then(page)) {
                  ScreenStack(stack, onBack = paneBack) { screen ->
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
                        is Screen.Settings -> {
                          val page = if (panes) settingsPageOf(screen) else null
                          if (page != null) {
                            SettingsPageScreen(vm, page, onBack = null, navigate)
                          } else {
                            SettingsScreen(
                              vm,
                              navigate,
                              onBack = if (tab == null && !panes) back else null,
                              highlight = screen.highlight,
                              pulse = settingsPulse,
                              pane = panes,
                              leave = leave,
                            )
                          }
                        }
                        Screen.About -> AboutScreen(vm, if (panes) null else back)
                        is Screen.SettingsSub ->
                          SettingsPageScreen(
                            vm,
                            screen.page,
                            if (panes && screen.page != SettingsPage.EMERGENCY) null else back,
                            navigate,
                          )
                        Screen.Diagnostics -> DiagnosticsScreen(back)
                        Screen.LightLog -> LightLogScreen(back)
                        Screen.NewProfile -> ProfileWizard(
                          vm,
                          onDone = { id ->
                            highlightProfileId = id
                            open(stack, Screen.Home)
                          },
                          onCancel = back,
                        )
                        is Screen.Dumbphone -> DumbphoneScreen(vm, back, openDnd = screen.openDnd)
                        is Screen.Profile -> ProfileScreen(
                          vm,
                          screen.id,
                          back,
                          highlight = screen.highlight,
                          highlightReason = screen.highlightReason,
                          appSection = screen.appSection,
                          pane = panes,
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
              if (tab != null && !onSide) {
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
    Screen.Diagnostics -> "Diagnostics"
    Screen.LightLog -> "LightLog"
    Screen.NewProfile -> "NewProfile"
    is Screen.Dumbphone -> "Dumbphone"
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

  private fun isSettings(s: Screen) = s is Screen.Settings || s is Screen.SettingsSub || s == Screen.About || isLog(s)

  private fun isLog(s: Screen) = s == Screen.Diagnostics || s == Screen.LightLog

  private fun sameTab(a: Screen, b: Screen) = a == b || (a is Screen.Settings && b is Screen.Settings)

  /** Home is the root; Statistics and Settings sit right above it, so Back goes to Home. */
  private fun selectTab(stack: MutableList<Screen>, target: Screen) {
    while (stack.size > 1) stack.removeAt(stack.lastIndex)
    if (target != Screen.Home) stack.add(target)
  }

  override fun onResume() {
    super.onResume()
    (application as HaltNowApp).foregroundHaptic = hapticSink
  }

  override fun onPause() {
    val app = application as HaltNowApp
    if (app.foregroundHaptic === hapticSink) app.foregroundHaptic = null
    super.onPause()
  }

  override fun onNewIntent(intent: Intent) {
    super.onNewIntent(intent)
    screenFor(intent)?.let { s -> backStack?.let { open(it, s) } ?: run { pendingOpen = s } }
    startDumbphone(intent)
  }

  /** Tapping a profile's or Dumbphone mode's Do Not Disturb rule in Android's settings opens it (#52). */
  private fun ruleScreen(intent: Intent?): Screen? {
    val ruleId = intent?.getStringExtra(android.app.NotificationManager.EXTRA_AUTOMATIC_RULE_ID) ?: return null
    val rule = runCatching { getSystemService(android.app.NotificationManager::class.java).getAutomaticZenRule(ruleId) }.getOrNull() ?: return null
    val id = ZenRules.profileOf(rule) ?: return null
    return when {
      id == DndRules.DUMBPHONE_ID -> Screen.Dumbphone(openDnd = true)
      vm.state.value.profile(id) != null -> Screen.Profile(id)
      else -> null
    }
  }

  /** Opens [s] on top of the stack; Home goes back to the root instead. */
  private fun open(stack: MutableList<Screen>, s: Screen) {
    when {
      s == Screen.Home -> while (stack.size > 1) stack.removeAt(stack.lastIndex)
      s is Screen.Profile && (stack.lastOrNull() as? Screen.Profile)?.id == s.id -> stack[stack.lastIndex] = s
      else -> {
        stack.removeAll { it == s }
        stack.add(s)
      }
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

  private fun screenFor(intent: Intent?): Screen? = ruleScreen(intent) ?: when (intent?.getStringExtra(EXTRA_OPEN)) {
    // Home shows the update card with its Update button.
    OPEN_UPDATE -> Screen.Home
    OPEN_DIAGNOSTICS -> {
      if (intent.getBooleanExtra(EXTRA_STOP_RECORDING, false)) (application as HaltNowApp).diagnostics.stop()
      Screen.Diagnostics
    }
    OPEN_PROFILE -> intent.getStringExtra(EXTRA_PROFILE_ID)?.let { id ->
      val reason = intent.getStringExtra(EXTRA_BLOCK_REASON)?.let { name ->
        BlockReason.Kind.entries.find { it.name == name }
      }
      Screen.Profile(id, highlightReason = reason, appSection = intent.getStringExtra(EXTRA_APP_SECTION))
    }
    else -> if (intent?.hasExtra(EXTRA_DUMBPHONE_MINUTES) == true) Screen.Home else null
  }

  companion object {
    const val EXTRA_OPEN = "open"
    const val EXTRA_DUMBPHONE_MINUTES = "dumbphone_minutes"
    const val EXTRA_PROFILE_ID = "profile_id"
    const val EXTRA_BLOCK_REASON = "block_reason"
    const val EXTRA_APP_SECTION = "app_section"
    const val OPEN_UPDATE = "update"
    const val OPEN_PROFILE = "profile"
    const val OPEN_DIAGNOSTICS = "diagnostics"
    const val EXTRA_STOP_RECORDING = "stop_recording"
    // AOSP EdgeToEdge default 3-button navigation bar scrims.
    private const val NAV_BAR_LIGHT_SCRIM = 0xE6FFFFFF.toInt()
    private const val NAV_BAR_DARK_SCRIM = 0x801B1B1B.toInt()
  }
}
