package io.github.teoang.haltnow.ui.onboarding

import android.app.AppOpsManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.os.LocaleList
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.teoang.haltnow.R
import io.github.teoang.haltnow.core.FinishOnboarding
import io.github.teoang.haltnow.core.SetDelay
import io.github.teoang.haltnow.core.SetPreventBypasses
import io.github.teoang.haltnow.guard.AdminReceiver
import io.github.teoang.haltnow.guard.AntiTamper
import io.github.teoang.haltnow.guard.GuardService
import io.github.teoang.haltnow.guard.PermissionCheck
import io.github.teoang.haltnow.ui.MainViewModel
import io.github.teoang.haltnow.ui.components.DelayPicker
import io.github.teoang.haltnow.ui.components.rememberToggleWithHaptic
import io.github.teoang.haltnow.ui.components.Format
import io.github.teoang.haltnow.ui.components.Hal
import io.github.teoang.haltnow.ui.components.HalMood
import io.github.teoang.haltnow.ui.components.NumberedSteps
import io.github.teoang.haltnow.ui.home.rememberNotificationPermissionLauncher
import io.github.teoang.haltnow.ui.profile.openUsageAccess
import io.github.teoang.haltnow.ui.startActivitySafely
import java.util.Locale
import io.github.teoang.haltnow.ui.components.LocalHaptics
import android.view.HapticFeedbackConstants
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material.icons.rounded.Warning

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
      openLanguageSettings = { openLanguageSettings(context) },
      openAppInfo = { openAppInfo(context) },
      openAccessibility = { openAccessibility(context) },
      requestNotifications = requestNotifications,
      requestBattery = { openBatteryOptimization(context) },
      requestUsageAccess = { openUsageAccess(context) },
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

  Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
    Column(Modifier.fillMaxSize().safeDrawingPadding()) {
      if (step != OnboardingStep.WELCOME) {
        LinearProgressIndicator(
          progress = { currentIndex.toFloat() / visibleSteps.lastIndex.coerceAtLeast(1) },
          modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 16.dp),
        )
      }
      AnimatedContent(
        step,
        transitionSpec = {
          val dir = if (targetState.ordinal >= initialState.ordinal) 1 else -1
          slideInHorizontally { dir * it } togetherWith slideOutHorizontally { -dir * it }
        },
        label = "onboarding",
        modifier = Modifier.weight(1f),
      ) { s ->
        when (s) {
          OnboardingStep.WELCOME -> Welcome(onStart = ::nextStep)

          OnboardingStep.FEATURES -> Page(
            mood = HalMood.PROUD,
            title = stringResource(R.string.onb_features_title),
            body = stringResource(R.string.onb_features_body),
            primary = stringResource(R.string.next),
            onPrimary = ::nextStep,
            secondary = stringResource(R.string.back),
            onSecondary = ::prevStep,
          )

          OnboardingStep.LANGUAGE -> Page(
            mood = HalMood.WAITING,
            title = stringResource(R.string.onb_language_title),
            body = stringResource(R.string.onb_language_body),
            primary = stringResource(R.string.onb_language_open),
            onPrimary = actions.openLanguageSettings,
            secondary = stringResource(R.string.back),
            onSecondary = ::prevStep,
          )

          OnboardingStep.PERMISSIONS_OVERVIEW -> Page(
            mood = HalMood.NEUTRAL,
            title = stringResource(R.string.onb_permissions_title),
            body = stringResource(R.string.onb_permissions_body),
            primary = stringResource(R.string.next),
            onPrimary = ::nextStep,
            secondary = stringResource(R.string.back),
            onSecondary = ::prevStep,
          )

          OnboardingStep.ACCESSIBILITY -> {
            if (!status.accessibilityOn && showRestricted) {
              Page(
                mood = HalMood.WAITING,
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
                secondary = stringResource(R.string.back),
                onSecondary = { showRestricted = false },
              )
            } else {
              val restrictedUnlocked = status.restricted == RestrictedState.ALLOWED
              val showRestrictedHint = !status.accessibilityOn && !restrictedUnlocked && !returnedFromAppInfo
              Page(
                mood = if (status.accessibilityOn || restrictedUnlocked) HalMood.PROUD else HalMood.NEUTRAL,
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
                secondary = stringResource(R.string.back),
                onSecondary = ::prevStep,
                doneText = when {
                  status.accessibilityOn -> stringResource(R.string.onb_accessibility_on)
                  restrictedUnlocked -> stringResource(R.string.onb_restricted_on)
                  else -> null
                },
              )
            }
          }

          OnboardingStep.NOTIFICATIONS -> Page(
            mood = if (status.notificationsOn) HalMood.PROUD else HalMood.NEUTRAL,
            title = stringResource(R.string.onb_notifications_title),
            body = stringResource(R.string.onb_notifications_body),
            primary = stringResource(if (status.notificationsOn) R.string.next else R.string.onb_notifications_open),
            onPrimary = if (status.notificationsOn) ::nextStep else actions.requestNotifications,
            secondary = stringResource(R.string.back),
            onSecondary = ::prevStep,
            doneText = if (status.notificationsOn) stringResource(R.string.onb_notifications_on) else null,
          )

          OnboardingStep.BATTERY -> Page(
            mood = if (status.batteryExcluded) HalMood.PROUD else HalMood.NEUTRAL,
            title = stringResource(R.string.onb_battery_title),
            body = stringResource(R.string.onb_battery_body),
            primary = stringResource(if (status.batteryExcluded) R.string.next else R.string.onb_battery_open),
            onPrimary = if (status.batteryExcluded) ::nextStep else actions.requestBattery,
            secondary = stringResource(R.string.back),
            onSecondary = ::prevStep,
            doneText = if (status.batteryExcluded) stringResource(R.string.onb_battery_on) else null,
          )

          OnboardingStep.USAGE_ACCESS -> Page(
            mood = if (status.usageAccessOn) HalMood.PROUD else HalMood.NEUTRAL,
            title = stringResource(R.string.onb_usage_title),
            body = stringResource(R.string.onb_usage_body),
            primary = stringResource(if (status.usageAccessOn) R.string.next else R.string.onb_usage_open),
            onPrimary = if (status.usageAccessOn) ::nextStep else actions.requestUsageAccess,
            secondary = stringResource(R.string.back),
            onSecondary = ::prevStep,
            doneText = if (status.usageAccessOn) stringResource(R.string.onb_usage_on) else null,
          )

          OnboardingStep.DELAY -> Page(
            mood = HalMood.WAITING,
            title = stringResource(R.string.onb_delay_title),
            body = stringResource(R.string.onb_delay_body),
            primary = stringResource(R.string.next),
            onPrimary = ::nextStep,
            secondary = stringResource(R.string.back),
            onSecondary = ::prevStep,
          ) {
            Card(
              modifier = Modifier.fillMaxWidth().padding(top = 16.dp),
              colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.errorContainer,
                contentColor = MaterialTheme.colorScheme.onErrorContainer,
              ),
              shape = MaterialTheme.shapes.large,
            ) {
              Row(Modifier.padding(16.dp)) {
                Icon(Icons.Rounded.Warning, null)
                Text(
                  stringResource(R.string.onb_delay_warning),
                  style = MaterialTheme.typography.bodyLarge,
                  modifier = Modifier.padding(start = 12.dp),
                )
              }
            }
            DelayPicker(delay, { delay = it }, Modifier.padding(top = 8.dp))
            Text(
              stringResource(R.string.onb_delay_hint),
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
              textAlign = TextAlign.Center,
              modifier = Modifier.fillMaxWidth().padding(top = 16.dp),
            )
          }

          OnboardingStep.RECAP -> {
            val allComplete = status.accessibilityOn && status.notificationsOn && status.batteryExcluded && status.usageAccessOn
            Page(
              mood = if (allComplete) HalMood.PROUD else HalMood.WAITING,
              title = stringResource(R.string.onb_recap_title),
              body = stringResource(if (allComplete) R.string.onb_recap_body_complete else R.string.onb_recap_body_missing),
              primary = stringResource(R.string.next),
              onPrimary = ::nextStep,
              primaryEnabled = allComplete,
              secondary = stringResource(R.string.back),
              onSecondary = ::prevStep,
            ) {
              Spacer(Modifier.height(16.dp))
              Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                RecapRow(
                  label = stringResource(R.string.onb_recap_accessibility),
                  complete = status.accessibilityOn,
                  onFix = actions.openAccessibility,
                )
                RecapRow(
                  label = stringResource(R.string.onb_recap_notifications),
                  complete = status.notificationsOn,
                  onFix = actions.requestNotifications,
                )
                RecapRow(
                  label = stringResource(R.string.onb_recap_battery),
                  complete = status.batteryExcluded,
                  onFix = actions.requestBattery,
                )
                RecapRow(
                  label = stringResource(R.string.onb_recap_usage),
                  complete = status.usageAccessOn,
                  onFix = actions.requestUsageAccess,
                )
                RecapRow(
                  label = stringResource(R.string.onb_recap_delay, Format.delay(context, delay)),
                  complete = true,
                  onFix = null,
                )
              }
            }
          }

          OnboardingStep.BYPASSES -> Page(
            mood = HalMood.PROUD,
            title = stringResource(R.string.onb_bypasses_title),
            body = stringResource(R.string.onb_bypasses_body),
            primary = stringResource(R.string.onb_finish),
            onPrimary = { actions.onFinish(delay, wantsBypasses && status.adminOn) },
            secondary = stringResource(R.string.back),
            onSecondary = ::prevStep,
          ) {
            Surface(
              color = MaterialTheme.colorScheme.surfaceContainerHigh,
              shape = MaterialTheme.shapes.extraLarge,
              modifier = Modifier.fillMaxWidth().padding(top = 16.dp),
            ) {
              Row(Modifier.padding(20.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                  Text(stringResource(R.string.setting_prevent_bypasses), style = MaterialTheme.typography.titleMedium)
                  Text(
                    stringResource(R.string.onb_bypasses_switch_hint),
                    style = MaterialTheme.typography.bodyMedium,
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
  }
}

@Composable
private fun RecapRow(label: String, complete: Boolean, onFix: (() -> Unit)?) {
  Surface(
    color = if (complete) MaterialTheme.colorScheme.surfaceContainerHigh else MaterialTheme.colorScheme.errorContainer,
    contentColor = if (complete) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onErrorContainer,
    shape = MaterialTheme.shapes.large,
    modifier = Modifier.fillMaxWidth(),
  ) {
    Row(
      Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      Icon(
        if (complete) Icons.Rounded.CheckCircle else Icons.Rounded.ErrorOutline,
        contentDescription = stringResource(if (complete) R.string.onb_recap_done else R.string.onb_recap_missing),
        tint = if (complete) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
      )
      Text(label, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
      if (!complete && onFix != null) {
        FilledTonalButton(onClick = onFix) { Text(stringResource(R.string.missing_fix)) }
      }
    }
  }
}

@Composable
private fun Welcome(onStart: () -> Unit) {
  Column(
    Modifier.fillMaxSize().padding(32.dp),
    horizontalAlignment = Alignment.CenterHorizontally,
    verticalArrangement = Arrangement.Center,
  ) {
    Spacer(Modifier.weight(1f))
    Hal(HalMood.NEUTRAL, size = 200.dp)
    Spacer(Modifier.height(24.dp))
    Text(
      stringResource(R.string.app_name),
      style = MaterialTheme.typography.displayMedium,
      fontWeight = FontWeight.Bold,
      color = MaterialTheme.colorScheme.primary,
    )
    Spacer(Modifier.height(12.dp))
    Text(
      stringResource(R.string.onb_welcome_tagline),
      style = MaterialTheme.typography.titleMedium,
      textAlign = TextAlign.Center,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    Spacer(Modifier.weight(1.2f))
    Button(onClick = onStart, modifier = Modifier.fillMaxWidth().height(56.dp)) {
      Text(stringResource(R.string.onb_get_started), style = MaterialTheme.typography.titleMedium)
    }
  }
}

@Composable
private fun Page(
  mood: HalMood,
  title: String,
  body: String,
  primary: String,
  onPrimary: () -> Unit,
  primaryEnabled: Boolean = true,
  steps: List<String> = emptyList(),
  secondary: String? = null,
  onSecondary: () -> Unit = {},
  doneText: String? = null,
  extra: @Composable () -> Unit = {},
) {
  Column(Modifier.fillMaxSize().padding(horizontal = 24.dp)) {
    Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
      Hal(mood, size = 112.dp, modifier = Modifier.align(Alignment.CenterHorizontally))
      Spacer(Modifier.height(16.dp))
      Text(title, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.SemiBold)
      Spacer(Modifier.height(12.dp))
      Text(body, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
      if (steps.isNotEmpty()) {
        Spacer(Modifier.height(20.dp))
        NumberedSteps(steps)
      }
      if (doneText != null) {
        Row(Modifier.padding(top = 20.dp), verticalAlignment = Alignment.CenterVertically) {
          Icon(Icons.Rounded.CheckCircle, null, tint = MaterialTheme.colorScheme.primary)
          Text(
            doneText,
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(start = 8.dp),
          )
        }
      }
      extra()
    }
    Column(Modifier.padding(vertical = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
      Button(onClick = onPrimary, enabled = primaryEnabled, modifier = Modifier.fillMaxWidth().height(56.dp)) { Text(primary) }
      if (secondary != null) {
        TextButton(onClick = onSecondary, modifier = Modifier.fillMaxWidth()) { Text(secondary) }
      }
    }
  }
}

/** Screen shown when Accessibility is off after setup: HaltNow can't block anything without it. */
@Composable
fun AccessibilityRequiredScreen() {
  val context = LocalContext.current
  Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
    Column(Modifier.fillMaxSize().safeDrawingPadding()) {
      Page(
        mood = HalMood.NEUTRAL,
        title = stringResource(R.string.a11y_required_title),
        body = stringResource(R.string.a11y_required_body),
        steps = listOf(stringResource(R.string.onb_accessibility_step1), stringResource(R.string.onb_accessibility_step2)),
        primary = stringResource(R.string.onb_accessibility_open),
        onPrimary = { openAccessibility(context) },
        secondary = stringResource(R.string.onb_restricted_open),
        onSecondary = { openAppInfo(context) },
      )
    }
  }
}

/** Checks whether Android's primary system language is English (#68). */
internal fun isPrimaryLanguageEnglish(): Boolean {
  val locales = LocaleList.getDefault()
  val primary = if (locales.isEmpty) Locale.getDefault() else locales[0]
  return primary.language.equals("en", ignoreCase = true)
}

private fun openLanguageSettings(context: Context) {
  context.startActivitySafely(Intent(Settings.ACTION_LOCALE_SETTINGS), Intent(Settings.ACTION_SETTINGS))
}

private fun openAppInfo(context: Context) {
  context.startActivitySafely(
    Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null)),
    Intent(Settings.ACTION_SETTINGS),
  )
}

private fun openBatteryOptimization(context: Context) {
  context.startActivitySafely(
    Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:${context.packageName}")),
    Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS),
    Intent(Settings.ACTION_SETTINGS),
  )
}

/**
 * Opens Accessibility settings with HaltNow highlighted. The direct details page needs a
 * system permission, so the list is opened instead.
 */
private fun openAccessibility(context: Context) {
  val key = GuardService.component(context).flattenToString()
  val intent = Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)
    .putExtra(":settings:fragment_args_key", key)
    .putExtra(":settings:show_fragment_args", Bundle().apply { putString(":settings:fragment_args_key", key) })
  context.startActivitySafely(
    intent,
    Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS),
    Intent(Settings.ACTION_SETTINGS),
  )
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
