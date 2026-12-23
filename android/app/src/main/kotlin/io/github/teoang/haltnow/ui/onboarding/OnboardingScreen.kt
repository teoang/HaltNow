package io.github.teoang.haltnow.ui.onboarding

import android.app.AppOpsManager
import android.content.Context
import android.os.LocaleList
import android.view.HapticFeedbackConstants
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Error
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.min
import androidx.compose.ui.zIndex
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.teoang.haltnow.R
import io.github.teoang.haltnow.core.FinishOnboarding
import io.github.teoang.haltnow.core.SetDelay
import io.github.teoang.haltnow.core.SetPreventBypasses
import io.github.teoang.haltnow.guard.AdminReceiver
import io.github.teoang.haltnow.guard.GuardService
import io.github.teoang.haltnow.guard.PermissionCheck
import io.github.teoang.haltnow.guard.PermissionIntents
import io.github.teoang.haltnow.ui.MainViewModel
import io.github.teoang.haltnow.ui.components.BigButton
import io.github.teoang.haltnow.ui.components.CardShape
import io.github.teoang.haltnow.ui.components.DelayPicker
import io.github.teoang.haltnow.ui.components.Format
import io.github.teoang.haltnow.ui.components.LocalHaptics
import io.github.teoang.haltnow.ui.components.NumberedSteps
import io.github.teoang.haltnow.ui.components.SheetShape
import io.github.teoang.haltnow.ui.components.groupShape
import io.github.teoang.haltnow.ui.components.isSideways
import io.github.teoang.haltnow.ui.components.rememberToggleWithHaptic
import io.github.teoang.haltnow.ui.components.statusBarIcons
import io.github.teoang.haltnow.ui.home.rememberNotificationPermissionLauncher
import io.github.teoang.haltnow.ui.theme.LocalHaltColors
import java.util.Locale

internal enum class OnboardingStep {
  WELCOME,
  FEATURES,
  LANGUAGE,
  PERMISSIONS_OVERVIEW,
  ACCESSIBILITY,
  NOTIFICATIONS,
  BATTERY,
  USAGE_ACCESS,
  DELAY,
  RECAP,
  BYPASSES,
}

/**
 * State of Android's Enhanced Confirmation ("Allow restricted settings") for this app.
 * [DENIED] means Android already blocked a restricted setting attempt and unlocked the
 * ⋮ → "Allow restricted settings" menu in App info.
 */
internal enum class RestrictedState {
  UNKNOWN,
  DENIED,
  ALLOWED,
}

internal data class OnboardingStatus(
  val english: Boolean,
  val restricted: RestrictedState,
  val accessibilityOn: Boolean,
  val notificationsOn: Boolean,
  val batteryExcluded: Boolean,
  val usageAccessOn: Boolean,
  val adminOn: Boolean,
  val resumeTick: Int = 0,
)

private enum class PendingReturn {
  NONE,
  ACCESSIBILITY,
  APP_INFO,
}

internal data class OnboardingActions(
  val openLanguageSettings: () -> Unit,
  val openAppInfo: () -> Unit,
  val openAccessibility: () -> Unit,
  val requestNotifications: () -> Unit,
  val requestBattery: () -> Unit,
  val requestUsageAccess: () -> Unit,
  val requestAdmin: () -> Unit,
  val onFinish: (delaySeconds: Long, preventBypasses: Boolean) -> Unit,
)

/**
 * First launch onboarding flow (#68):
 * 1. Welcome, 2. Feature overview, 3. Language gate (only if non-English),
 * 4. Permissions overview, 5. Accessibility (with reactive Allow restricted settings when Android
 * blocks a sideloaded app), 6. Notifications (POST_NOTIFICATIONS only), 7. Battery optimization,
 * 8. Usage access (#59), 9. Time Delay, 10. Final recap with Fix buttons, 11. Prevent bypasses mode.
 */
@Composable
fun OnboardingScreen(vm: MainViewModel) {
  val context = LocalContext.current
  val guardOn by vm.guardOn.collectAsStateWithLifecycle()
  val adminOn by vm.adminOn.collectAsStateWithLifecycle()
  var refresh by remember { mutableIntStateOf(0) }
  LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { refresh++ }

  val requestNotifications = rememberNotificationPermissionLauncher {
    refresh++
  }
  val adminLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
    refresh++
  }

  val status = remember(guardOn, adminOn, refresh) {
    OnboardingStatus(
      english = isPrimaryLanguageEnglish(),
      restricted = restrictedSettingsState(context),
      accessibilityOn = guardOn || GuardService.isEnabled(context),
      notificationsOn = PermissionCheck.notifications(context),
      batteryExcluded = PermissionCheck.battery(context),
      usageAccessOn = PermissionCheck.usageAccess(context),
      adminOn = adminOn || AdminReceiver.isActive(context),
      resumeTick = refresh,
    )
  }

  val actions = remember(context, requestNotifications) {
    OnboardingActions(
      openLanguageSettings = { PermissionIntents.openLanguageSettings(context) },
      openAppInfo = { PermissionIntents.openAppInfo(context) },
      openAccessibility = { PermissionIntents.openAccessibility(context) },
      requestNotifications = requestNotifications,
      requestBattery = { PermissionIntents.openBatteryOptimization(context) },
      requestUsageAccess = { PermissionIntents.openUsageAccess(context) },
      requestAdmin = { adminLauncher.launch(AdminReceiver.requestIntent(context)) },
      onFinish = { delay, preventBypasses ->
        vm.submit(SetDelay(delay), SetPreventBypasses(preventBypasses), FinishOnboarding)
      },
    )
  }

  OnboardingContent(status = status, actions = actions)
}

@Composable
internal fun OnboardingContent(
  status: OnboardingStatus,
  actions: OnboardingActions,
) {
  val context = LocalContext.current
  var step by rememberSaveable { mutableStateOf(OnboardingStep.WELCOME) }
  var delay by rememberSaveable { mutableLongStateOf(io.github.teoang.haltnow.core.Settings().delaySeconds) }
  var wantsBypasses by rememberSaveable { mutableStateOf(false) }
  var showRestricted by rememberSaveable { mutableStateOf(false) }
  var returnedFromAppInfo by rememberSaveable { mutableStateOf(false) }
  var pendingReturn by rememberSaveable { mutableStateOf(PendingReturn.NONE) }
  var lastHandledResume by remember { mutableIntStateOf(status.resumeTick) }

  // If the primary language changes away from English at any point during onboarding after the
  // intro screens, return to the Language screen and keep onboarding blocked until English again.
  LaunchedEffect(status.english, step) {
    if (!status.english && step.ordinal > OnboardingStep.LANGUAGE.ordinal) {
      step = OnboardingStep.LANGUAGE
    } else if (status.english && step == OnboardingStep.LANGUAGE) {
      step = OnboardingStep.PERMISSIONS_OVERVIEW
    }
  }

  LaunchedEffect(step) {
    if (step != OnboardingStep.ACCESSIBILITY) {
      pendingReturn = PendingReturn.NONE
    }
  }

  // If the user just granted Device Admin after toggling Prevent bypasses on, keep it enabled.
  LaunchedEffect(status.adminOn) {
    if (!status.adminOn) wantsBypasses = false
  }

  // Back from the system page with the permission granted: the step is done (#37).
  val haptic = LocalHaptics.current
  val granted = listOf(status.accessibilityOn, status.notificationsOn, status.batteryExcluded, status.usageAccessOn, status.adminOn)
    .count { it }
  var lastGranted by remember { mutableIntStateOf(granted) }
  LaunchedEffect(granted) {
    if (granted > lastGranted) haptic(HapticFeedbackConstants.CONFIRM)
    lastGranted = granted
  }

  // Direct AppOps signal (works when Android lets the app read ACCESS_RESTRICTED_SETTINGS).
  LaunchedEffect(status.restricted, status.accessibilityOn) {
    if (status.accessibilityOn || status.restricted == RestrictedState.ALLOWED) {
      showRestricted = false
    } else if (status.restricted == RestrictedState.DENIED) {
      showRestricted = true
    }
  }

  // On Android 14+, reading ACCESS_RESTRICTED_SETTINGS throws SecurityException (restrictRead=true).
  // Switch reactively when a sideloaded user returns from Accessibility with it still off, and
  // switch back to Accessibility when they return from App info.
  LaunchedEffect(status.resumeTick) {
    if (status.resumeTick == lastHandledResume) return@LaunchedEffect
    lastHandledResume = status.resumeTick
    when (pendingReturn) {
      PendingReturn.ACCESSIBILITY -> {
        pendingReturn = PendingReturn.NONE
        if (!status.accessibilityOn && status.restricted != RestrictedState.ALLOWED) {
          showRestricted = true
        }
      }
      PendingReturn.APP_INFO -> {
        pendingReturn = PendingReturn.NONE
        showRestricted = false
        returnedFromAppInfo = true
      }
      PendingReturn.NONE -> Unit
    }
  }

  // Turning Accessibility on moves forward automatically from the Accessibility step,
  // without trapping the user if they later navigate Back to it.
  var wasAccessibilityOn by remember { mutableStateOf(status.accessibilityOn) }
  LaunchedEffect(status.accessibilityOn, step) {
    val justEnabled = status.accessibilityOn && !wasAccessibilityOn
    wasAccessibilityOn = status.accessibilityOn
    if (justEnabled && step == OnboardingStep.ACCESSIBILITY) {
      showRestricted = false
      pendingReturn = PendingReturn.NONE
      step = OnboardingStep.NOTIFICATIONS
    }
  }

  val visibleSteps = remember(status.english) {
    OnboardingStep.entries.filter { it != OnboardingStep.LANGUAGE || !status.english }
  }
  val currentIndex = visibleSteps.indexOf(step).coerceAtLeast(0)

  val sideways = isSideways()
  fun nextStep() {
    val next = visibleSteps.getOrNull(currentIndex + 1) ?: return
    if (next == OnboardingStep.LANGUAGE && status.english) {
      step = OnboardingStep.PERMISSIONS_OVERVIEW
    } else {
      step = next
    }
  }

  fun prevStep() {
    if (currentIndex > 0) step = visibleSteps[currentIndex - 1]
  }

  BackHandler(enabled = currentIndex > 0 || (step == OnboardingStep.ACCESSIBILITY && showRestricted)) {
    if (step == OnboardingStep.ACCESSIBILITY && showRestricted) {
      showRestricted = false
    } else {
      prevStep()
    }
  }

  RestoreStatusBar()
  val progress = currentIndex.toFloat() / visibleSteps.lastIndex.coerceAtLeast(1)
      AnimatedContent(
        step,
        transitionSpec = {
          val dir = if (targetState.ordinal >= initialState.ordinal) 1 else -1
          slideInHorizontally { dir * it } togetherWith slideOutHorizontally { -dir * it }
        },
        label = "onboarding",
        modifier = Modifier.fillMaxSize(),
      ) { s ->
        when (s) {
          OnboardingStep.WELCOME -> Welcome(onStart = ::nextStep)

          OnboardingStep.FEATURES -> Page(
            scene = FeaturesScene,
            title = stringResource(R.string.onb_features_title),
            body = stringResource(R.string.onb_features_body),
            primary = stringResource(R.string.next),
            onPrimary = ::nextStep,
            progress = progress,
            onBack = ::prevStep,
          )

          OnboardingStep.LANGUAGE -> Page(
            scene = LanguageScene,
            title = stringResource(R.string.onb_language_title),
            body = stringResource(R.string.onb_language_body),
            primary = stringResource(R.string.onb_language_open),
            onPrimary = actions.openLanguageSettings,
            progress = progress,
            onBack = ::prevStep,
          )

          OnboardingStep.PERMISSIONS_OVERVIEW -> Page(
            scene = PermissionsScene,
            title = stringResource(R.string.onb_permissions_title),
            body = stringResource(R.string.onb_permissions_body),
            primary = stringResource(R.string.next),
            onPrimary = ::nextStep,
            progress = progress,
            onBack = ::prevStep,
          )

          OnboardingStep.ACCESSIBILITY -> {
            if (!status.accessibilityOn && showRestricted) {
              Page(
                scene = RestrictedScene,
                title = stringResource(R.string.onb_restricted_title),
                body = stringResource(R.string.onb_restricted_body),
                steps = listOf(
                  stringResource(R.string.onb_restricted_step1),
                  stringResource(R.string.onb_restricted_step2),
                  stringResource(R.string.onb_restricted_step3),
                ),
                primary = stringResource(R.string.onb_restricted_open),
                onPrimary = {
                  pendingReturn = PendingReturn.APP_INFO
                  actions.openAppInfo()
                },
                progress = progress,
                onBack = { showRestricted = false },
              )
            } else {
              val restrictedUnlocked = status.restricted == RestrictedState.ALLOWED
              val showRestrictedHint = !status.accessibilityOn && !restrictedUnlocked && !returnedFromAppInfo
              Page(
                scene = if (status.accessibilityOn || restrictedUnlocked) AccessibilityOnScene else AccessibilityScene,
                title = stringResource(R.string.onb_accessibility_title),
                body = stringResource(R.string.onb_accessibility_body),
                steps = if (showRestrictedHint) {
                  listOf(
                    stringResource(R.string.onb_accessibility_step1),
                    stringResource(R.string.onb_accessibility_step2),
                    stringResource(R.string.onb_accessibility_step3_restricted),
                  )
                } else {
                  listOf(
                    stringResource(R.string.onb_accessibility_step1),
                    stringResource(R.string.onb_accessibility_step2),
                  )
                },
                primary = stringResource(if (status.accessibilityOn) R.string.next else R.string.onb_accessibility_open),
                onPrimary = if (status.accessibilityOn) {
                  ::nextStep
                } else {
                  {
                    pendingReturn = PendingReturn.ACCESSIBILITY
                    actions.openAccessibility()
                  }
                },
                progress = progress,
                onBack = ::prevStep,
                doneText = when {
                  status.accessibilityOn -> stringResource(R.string.onb_accessibility_on)
                  restrictedUnlocked -> stringResource(R.string.onb_restricted_on)
                  else -> null
                },
              )
            }
          }

          OnboardingStep.NOTIFICATIONS -> Page(
            scene = if (status.notificationsOn) NotificationsOnScene else NotificationsScene,
            title = stringResource(R.string.onb_notifications_title),
            body = stringResource(R.string.onb_notifications_body),
            primary = stringResource(if (status.notificationsOn) R.string.next else R.string.onb_notifications_open),
            onPrimary = if (status.notificationsOn) ::nextStep else actions.requestNotifications,
            progress = progress,
            onBack = ::prevStep,
            doneText = if (status.notificationsOn) stringResource(R.string.onb_notifications_on) else null,
          )

          OnboardingStep.BATTERY -> Page(
            scene = BatteryScene,
            title = stringResource(R.string.onb_battery_title),
            body = stringResource(R.string.onb_battery_body),
            primary = stringResource(if (status.batteryExcluded) R.string.next else R.string.onb_battery_open),
            onPrimary = if (status.batteryExcluded) ::nextStep else actions.requestBattery,
            progress = progress,
            onBack = ::prevStep,
            doneText = if (status.batteryExcluded) stringResource(R.string.onb_battery_on) else null,
          )

          OnboardingStep.USAGE_ACCESS -> Page(
            scene = if (status.usageAccessOn) UsageOnScene else UsageScene,
            title = stringResource(R.string.onb_usage_title),
            body = stringResource(R.string.onb_usage_body),
            primary = stringResource(if (status.usageAccessOn) R.string.next else R.string.onb_usage_open),
            onPrimary = if (status.usageAccessOn) ::nextStep else actions.requestUsageAccess,
            progress = progress,
            onBack = ::prevStep,
            doneText = if (status.usageAccessOn) stringResource(R.string.onb_usage_on) else null,
          )

          OnboardingStep.DELAY -> Page(
            scene = DelayScene,
            title = stringResource(R.string.onb_delay_title),
            aboveButtons = if (sideways) ({ DelayPicker(delay, { delay = it }, Modifier.padding(bottom = 12.dp), low = true) }) else null,
            body = stringResource(R.string.onb_delay_body),
            primary = stringResource(R.string.next),
            onPrimary = ::nextStep,
            progress = progress,
            onBack = ::prevStep,
          ) {
            Surface(
              color = LocalHaltColors.current.outside,
              contentColor = LocalHaltColors.current.onOutside,
              shape = CardShape,
              modifier = Modifier.fillMaxWidth().padding(top = 14.dp),
            ) {
              Row(Modifier.padding(horizontal = 16.dp, vertical = 13.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Icon(Icons.Rounded.Warning, null)
                Text(stringResource(R.string.onb_delay_warning), style = MaterialTheme.typography.bodyMedium)
              }
            }
            if (!sideways) DelayPicker(delay, { delay = it })
            Text(
              stringResource(R.string.onb_delay_hint),
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
              textAlign = if (sideways) TextAlign.Start else TextAlign.Center,
              modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
            )
          }

          OnboardingStep.RECAP -> {
            val allComplete = status.accessibilityOn && status.notificationsOn && status.batteryExcluded && status.usageAccessOn
            Page(
              scene = if (allComplete) RecapDoneScene else RecapScene,
              title = stringResource(R.string.onb_recap_title),
              body = stringResource(if (allComplete) R.string.onb_recap_body_complete else R.string.onb_recap_body_missing),
              primary = stringResource(R.string.next),
              onPrimary = ::nextStep,
              primaryEnabled = allComplete,
              progress = progress,
              onBack = ::prevStep,
            ) {
              RecapRows(
                listOf(
                  Recap(stringResource(R.string.onb_recap_accessibility), status.accessibilityOn, actions.openAccessibility),
                  Recap(stringResource(R.string.onb_recap_notifications), status.notificationsOn, actions.requestNotifications),
                  Recap(stringResource(R.string.onb_recap_battery), status.batteryExcluded, actions.requestBattery),
                  Recap(stringResource(R.string.onb_recap_usage), status.usageAccessOn, actions.requestUsageAccess),
                  Recap(stringResource(R.string.onb_recap_delay, Format.delay(context, delay)), complete = true, onFix = null),
                ),
              )
            }
          }

          OnboardingStep.BYPASSES -> Page(
            scene = BypassesScene,
            title = stringResource(R.string.onb_bypasses_title),
            body = stringResource(R.string.onb_bypasses_body),
            primary = stringResource(R.string.onb_finish),
            onPrimary = { actions.onFinish(delay, wantsBypasses && status.adminOn) },
            progress = progress,
            onBack = ::prevStep,
          ) {
            Surface(
              color = LocalHaltColors.current.field,
              contentColor = MaterialTheme.colorScheme.onSurface,
              shape = MaterialTheme.shapes.extraLarge,
              modifier = Modifier.fillMaxWidth().padding(top = 18.dp),
            ) {
              Row(
                Modifier.padding(horizontal = 20.dp, vertical = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp),
              ) {
                Column(Modifier.weight(1f)) {
                  Text(stringResource(R.string.setting_prevent_bypasses), style = MaterialTheme.typography.titleMedium)
                  Text(
                    stringResource(R.string.prevent_bypasses_desc),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                  )
                }
                Switch(
                  checked = wantsBypasses && status.adminOn,
                  onCheckedChange = rememberToggleWithHaptic { on ->
                    if (!on) {
                      wantsBypasses = false
                    } else if (status.adminOn) {
                      wantsBypasses = true
                    } else {
                      wantsBypasses = true
                      actions.requestAdmin()
                    }
                  },
                )
              }
            }
          }
        }
      }
}

private class Recap(val label: String, val complete: Boolean, val onFix: (() -> Unit)?)

/** One under the other; sideways, two by two with the long middle one alone, so they all fit. */
@Composable
private fun RecapRows(rows: List<Recap>) {
  Column(Modifier.padding(top = if (isSideways()) 12.dp else 16.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
    if (isSideways()) {
      val outer = 28.dp
      val inner = 8.dp
      Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
        RecapRow(rows[0], RoundedCornerShape(outer, inner, inner, inner), Modifier.weight(1f).fillMaxHeight())
        RecapRow(rows[1], RoundedCornerShape(inner, outer, inner, inner), Modifier.weight(1f).fillMaxHeight())
      }
      RecapRow(rows[2], RoundedCornerShape(inner), Modifier.fillMaxWidth())
      Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
        RecapRow(rows[3], RoundedCornerShape(inner, inner, inner, outer), Modifier.weight(1f).fillMaxHeight())
        RecapRow(rows[4], RoundedCornerShape(inner, inner, outer, inner), Modifier.weight(1f).fillMaxHeight())
      }
    } else {
      rows.forEachIndexed { i, r -> RecapRow(r, groupShape(i, rows.size), Modifier.fillMaxWidth()) }
    }
  }
}

@Composable
private fun RecapRow(row: Recap, shape: Shape, modifier: Modifier) {
  val complete = row.complete
  val onFix = row.onFix
  val colors = MaterialTheme.colorScheme
  val halt = LocalHaltColors.current
  Surface(
    color = if (complete) halt.field else halt.outside,
    contentColor = if (complete) colors.onSurface else halt.onOutside,
    shape = shape,
    modifier = modifier,
  ) {
    Row(
      Modifier.heightIn(min = 48.dp).padding(start = 14.dp, end = 10.dp, top = 6.dp, bottom = 6.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      Icon(
        if (complete) Icons.Rounded.CheckCircle else Icons.Rounded.Error,
        contentDescription = stringResource(if (complete) R.string.onb_recap_done else R.string.onb_recap_missing),
        tint = if (complete) colors.primary else halt.onOutside,
        modifier = Modifier.size(30.dp),
      )
      Text(row.label, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
      if (!complete && onFix != null) {
        Button(onClick = onFix, colors = ButtonDefaults.buttonColors(containerColor = halt.onOutside, contentColor = halt.outside)) {
          Text(stringResource(R.string.missing_fix))
        }
      }
    }
  }
}

/**
 * The picture on top and the sheet over its lower edge. With the phone sideways, the words are on
 * the left and the picture stands on the buttons on the right, like the block banner.
 * [progress] is null outside the first run: no Back and no progress. [gap]: between words and buttons.
 * [aboveButtons] is only for the phone sideways: it takes room from the picture.
 */
@Composable
private fun SceneAndSheet(
  scene: Scene,
  progress: Float?,
  onBack: () -> Unit,
  gap: Dp,
  aboveButtons: (@Composable () -> Unit)? = null,
  words: @Composable ColumnScope.() -> Unit,
  buttons: @Composable ColumnScope.() -> Unit,
) {
  val halt = LocalHaltColors.current
  val sideways = isSideways()
  val sceneColors = scene.colors(halt)
  // The clock and battery sit on the picture: light on a dark one. [RestoreStatusBar] undoes it.
  // Sideways they sit on the sheet.
  val behindBar = if (sideways) halt.card else sceneColors.background
  val window = LocalActivity.current?.window
  LaunchedEffect(window, behindBar, halt.dark) { window?.statusBarIcons(dark = behindBar.luminance() > 0.4f) }
  if (sideways) {
    val colors = MaterialTheme.colorScheme
    Surface(color = halt.card, contentColor = colors.onSurface) {
      Row(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Left))) {
        Column(Modifier.weight(1.15f).fillMaxHeight()) {
          // As tall on the pages without Back, so every title starts at the same height.
          Box(Modifier.fillMaxWidth().height(48.dp)) {
            if (progress != null) BackAndProgress(progress, onBack, colors.primary, halt.field, Modifier.padding(start = 12.dp, end = 24.dp))
          }
          Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState())
              .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom))
              .padding(start = 28.dp, end = 24.dp, bottom = 2.dp),
            content = words,
          )
        }
        Column(Modifier.weight(0.9f).fillMaxHeight()) {
          SceneBox(scene, Modifier.weight(1f).clip(RoundedCornerShape(topStart = 28.dp, bottomStart = 28.dp)).background(sceneColors.background))
          Column(
            Modifier.windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom + WindowInsetsSides.Right))
              .padding(start = 24.dp, end = 24.dp, top = 18.dp, bottom = 16.dp),
          ) {
            aboveButtons?.invoke()
            buttons()
          }
        }
      }
    }
    return
  }
  BoxWithConstraints(Modifier.fillMaxSize().background(sceneColors.background)) {
    // The sheet is as tall as its text needs, but always leaves some of the picture, and room for
    // Back and the progress in a low window, like half of a split screen.
    val bar = WindowInsets.safeDrawing.asPaddingValues().calculateTopPadding()
    // The sheet's top is 38 dp higher than this: it is pulled up over the picture.
    val tallest = min(maxHeight * 0.78f, maxHeight - bar - 54.dp - 38.dp)
    Column(Modifier.fillMaxSize()) {
      SceneBox(scene, Modifier.weight(1f).zIndex(-1f))
      Surface(
        color = LocalHaltColors.current.card,
        contentColor = MaterialTheme.colorScheme.onSurface,
        shape = SheetShape,
        modifier = Modifier.fillMaxWidth().heightIn(max = tallest + 38.dp).pullUp(38.dp),
      ) {
        Column(
          Modifier.windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom))
            .padding(start = 24.dp, end = 24.dp, top = 26.dp, bottom = 16.dp),
        ) {
          Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()), content = words)
          Spacer(Modifier.height(gap))
          buttons()
        }
      }
    }
    if (progress != null) {
      BackAndProgress(
        progress,
        onBack,
        sceneColors.content,
        sceneColors.shape,
        Modifier.windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Top))
          .padding(start = 12.dp, end = 24.dp, top = 6.dp),
      )
    }
  }
}

@Composable
private fun BackAndProgress(progress: Float, onBack: () -> Unit, color: Color, track: Color, modifier: Modifier) {
  Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.back), tint = color) }
    LinearProgressIndicator(
      progress = { progress },
      color = color,
      trackColor = track,
      drawStopIndicator = {},
      modifier = Modifier.padding(start = 8.dp).weight(1f).height(8.dp),
    )
  }
}

/** Gives the status bar back its theme's icons when the pictures go away. */
@Composable
private fun RestoreStatusBar() {
  val window = LocalActivity.current?.window
  val dark = LocalHaltColors.current.dark
  DisposableEffect(window, dark) { onDispose { window?.statusBarIcons(dark = !dark) } }
}

/** Starts [by] higher than its place, over what is above it. */
private fun Modifier.pullUp(by: Dp) = layout { measurable, constraints ->
  val p = measurable.measure(constraints)
  val up = by.roundToPx()
  layout(p.width, (p.height - up).coerceAtLeast(0)) { p.place(0, -up) }
}

@Composable
private fun Welcome(onStart: () -> Unit) {
  SceneAndSheet(
    WelcomeScene,
    progress = null,
    onBack = {},
    gap = 28.dp,
    words = {
      Text(
        stringResource(R.string.onb_welcome_tagline),
        style = if (isSideways()) MaterialTheme.typography.displaySmall else MaterialTheme.typography.headlineSmall,
      )
    },
    buttons = { BigButton(stringResource(R.string.onb_get_started), onStart, Modifier.heightIn(min = 62.dp)) },
  )
}

@Composable
private fun Page(
  scene: Scene,
  title: String,
  body: String,
  primary: String,
  onPrimary: () -> Unit,
  primaryEnabled: Boolean = true,
  steps: List<String> = emptyList(),
  /** Null outside the first run: no Back and no progress. */
  progress: Float? = null,
  onBack: () -> Unit = {},
  secondary: String? = null,
  onSecondary: () -> Unit = {},
  doneText: String? = null,
  aboveButtons: (@Composable () -> Unit)? = null,
  extra: @Composable () -> Unit = {},
) {
  val sideways = isSideways()
  SceneAndSheet(
    scene,
    progress,
    onBack,
    gap = 22.dp,
    aboveButtons = aboveButtons,
    words = {
      Text(title, style = MaterialTheme.typography.headlineMedium, modifier = Modifier.semantics { heading() })
      Text(
        body,
        style = if (sideways) MaterialTheme.typography.bodyMedium else MaterialTheme.typography.bodyLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(top = if (sideways) 6.dp else 10.dp),
      )
      if (steps.isNotEmpty()) NumberedSteps(steps, Modifier.padding(top = if (sideways) 10.dp else 14.dp))
      if (doneText != null) {
        Row(Modifier.padding(top = 16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
          Icon(Icons.Rounded.CheckCircle, null, Modifier.size(32.dp), tint = MaterialTheme.colorScheme.primary)
          Text(doneText, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
        }
      }
      extra()
    },
    buttons = {
      BigButton(primary, onPrimary, Modifier.heightIn(min = 60.dp), enabled = primaryEnabled)
      if (secondary != null) {
        TextButton(onClick = onSecondary, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
          Text(secondary, style = MaterialTheme.typography.titleMedium)
        }
      }
    },
  )
}

/** Screen shown when Accessibility is off after setup: HaltNow can't block anything without it. */
@Composable
fun AccessibilityRequiredScreen() {
  RestoreStatusBar()
  val context = LocalContext.current
  Page(
    scene = OffScene,
    title = stringResource(R.string.a11y_required_title),
    body = stringResource(R.string.a11y_required_body),
    steps = listOf(stringResource(R.string.onb_accessibility_step1), stringResource(R.string.onb_accessibility_step2)),
    primary = stringResource(R.string.onb_accessibility_open),
    onPrimary = { PermissionIntents.openAccessibility(context) },
    secondary = stringResource(R.string.onb_restricted_open),
    onSecondary = { PermissionIntents.openAppInfo(context) },
  )
}

/** Checks whether Android's primary system language is English (#68). */
internal fun isPrimaryLanguageEnglish(): Boolean {
  val locales = LocaleList.getDefault()
  val primary = if (locales.isEmpty) Locale.getDefault() else locales[0]
  return primary.language.equals("en", ignoreCase = true)
}

/** State of Android's "Allow restricted settings" appop for this package. */
private fun restrictedSettingsState(context: Context): RestrictedState = try {
  val ops = context.getSystemService(AppOpsManager::class.java)
  when (ops.unsafeCheckOpNoThrow("android:access_restricted_settings", context.applicationInfo.uid, context.packageName)) {
    AppOpsManager.MODE_ALLOWED -> RestrictedState.ALLOWED
    AppOpsManager.MODE_IGNORED, AppOpsManager.MODE_ERRORED -> RestrictedState.DENIED
    else -> RestrictedState.UNKNOWN
  }
} catch (_: Exception) {
  RestrictedState.UNKNOWN
}
