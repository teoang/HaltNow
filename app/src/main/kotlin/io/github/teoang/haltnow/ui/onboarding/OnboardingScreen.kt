package io.github.teoang.haltnow.ui.onboarding

import android.app.AppOpsManager
import android.content.Context
import android.content.Intent
import android.net.Uri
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.teoang.haltnow.R
import io.github.teoang.haltnow.core.FinishOnboarding
import io.github.teoang.haltnow.core.SetDelay
import io.github.teoang.haltnow.core.SetPreventBypasses
import io.github.teoang.haltnow.guard.AdminReceiver
import io.github.teoang.haltnow.guard.GuardService
import io.github.teoang.haltnow.ui.MainViewModel
import io.github.teoang.haltnow.ui.components.DelayPicker
import io.github.teoang.haltnow.ui.components.Hal
import io.github.teoang.haltnow.ui.components.HalMood

private enum class Step { WELCOME, RESTRICTED, ACCESSIBILITY, DELAY, BYPASSES }

/**
 * First launch (SPEC §6): welcome, the two Accessibility steps, `D`, Prevent bypasses.
 * From Settings ([onDone] set) it starts from the current settings and goes back when done (#31);
 * what the user changes goes through the Time Delay like any other change.
 */
@Composable
fun OnboardingScreen(vm: MainViewModel, onDone: (() -> Unit)? = null) {
  val context = LocalContext.current
  val guardOn by vm.guardOn.collectAsStateWithLifecycle()
  val adminOn by vm.adminOn.collectAsStateWithLifecycle()
  val current = vm.state.value.settings
  var stepIndex by rememberSaveable { mutableIntStateOf(0) }
  var delay by rememberSaveable { mutableLongStateOf(if (onDone != null) current.delaySeconds else 60L) }
  var preventBypasses by rememberSaveable { mutableStateOf(onDone != null && current.preventBypasses) }

  val steps = Step.entries.filter { s ->
    when (s) {
      // Skipped when restricted settings are already allowed, or Accessibility is already on.
      Step.RESTRICTED -> !guardOn && !restrictedSettingsAllowed(context)
      else -> true
    }
  }
  val step = steps.getOrElse(stepIndex.coerceAtMost(steps.lastIndex)) { Step.WELCOME }
  val next = { stepIndex = (steps.indexOf(step) + 1).coerceAtMost(steps.lastIndex) }
  BackHandler(enabled = steps.indexOf(step) > 0 || onDone != null) {
    if (steps.indexOf(step) > 0) stepIndex = steps.indexOf(step) - 1 else onDone?.invoke()
  }

  // Turning Accessibility on moves forward by itself when the user comes back.
  LaunchedEffect(guardOn, step) {
    if (guardOn && (step == Step.ACCESSIBILITY || step == Step.RESTRICTED)) stepIndex = steps.indexOf(Step.DELAY)
  }

  val adminLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
    preventBypasses = AdminReceiver.isActive(context)
  }

  Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
    Column(Modifier.fillMaxSize().safeDrawingPadding()) {
      if (step != Step.WELCOME) {
        LinearProgressIndicator(
          progress = { steps.indexOf(step).toFloat() / steps.lastIndex },
          modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 16.dp),
        )
      }
      AnimatedContent(
        step,
        transitionSpec = { slideInHorizontally { it } togetherWith slideOutHorizontally { -it } },
        label = "onboarding",
        modifier = Modifier.weight(1f),
      ) { s ->
        when (s) {
          Step.WELCOME -> Welcome(onStart = next)
          Step.RESTRICTED -> Page(
            mood = HalMood.NEUTRAL,
            title = stringResource(R.string.onb_restricted_title),
            body = stringResource(R.string.onb_restricted_body),
            steps = listOf(
              stringResource(R.string.onb_restricted_step1),
              stringResource(R.string.onb_restricted_step2),
              stringResource(R.string.onb_restricted_step3),
            ),
            primary = stringResource(R.string.onb_restricted_open),
            onPrimary = {
              context.startActivity(
                Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null)),
              )
            },
            secondary = stringResource(R.string.onb_restricted_done),
            onSecondary = next,
          )
          Step.ACCESSIBILITY -> Page(
            mood = if (guardOn) HalMood.PROUD else HalMood.NEUTRAL,
            title = stringResource(R.string.onb_accessibility_title),
            body = stringResource(R.string.onb_accessibility_body),
            steps = listOf(
              stringResource(R.string.onb_accessibility_step1),
              stringResource(R.string.onb_accessibility_step2),
            ),
            primary = stringResource(if (guardOn) R.string.next else R.string.onb_accessibility_open),
            onPrimary = { if (guardOn) next() else openAccessibility(context) },
            done = guardOn,
          )
          Step.DELAY -> Page(
            mood = HalMood.WAITING,
            title = stringResource(R.string.onb_delay_title),
            body = stringResource(R.string.onb_delay_body),
            primary = stringResource(R.string.next),
            onPrimary = next,
          ) {
            DelayPicker(delay, { delay = it }, Modifier.padding(top = 8.dp))
            Text(
              stringResource(R.string.onb_delay_hint),
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
              textAlign = TextAlign.Center,
              modifier = Modifier.fillMaxWidth().padding(top = 16.dp),
            )
          }
          Step.BYPASSES -> Page(
            mood = HalMood.PROUD,
            title = stringResource(R.string.onb_bypasses_title),
            body = stringResource(R.string.onb_bypasses_body),
            primary = stringResource(R.string.onb_finish),
            onPrimary = {
              if (onDone == null) {
                vm.submit(SetDelay(delay), SetPreventBypasses(preventBypasses && adminOn), FinishOnboarding)
              } else {
                vm.submit(SetDelay(delay), SetPreventBypasses(preventBypasses && adminOn))
                onDone()
              }
            },
          ) {
            Surface(
              color = MaterialTheme.colorScheme.surfaceContainerHigh,
              shape = MaterialTheme.shapes.extraLarge,
              modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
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
                  checked = preventBypasses && adminOn,
                  onCheckedChange = { on ->
                    if (!on) preventBypasses = false
                    else if (adminOn) preventBypasses = true
                    else adminLauncher.launch(AdminReceiver.requestIntent(context))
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
  steps: List<String> = emptyList(),
  secondary: String? = null,
  onSecondary: () -> Unit = {},
  done: Boolean = false,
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
        steps.forEachIndexed { i, s ->
          Row(Modifier.padding(vertical = 6.dp), verticalAlignment = Alignment.Top) {
            Surface(color = MaterialTheme.colorScheme.primaryContainer, shape = CircleShape, modifier = Modifier.size(28.dp)) {
              Text(
                "${i + 1}",
                style = MaterialTheme.typography.labelLarge,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(top = 4.dp),
              )
            }
            Text(s, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(start = 12.dp, top = 2.dp))
          }
        }
      }
      if (done) {
        Row(Modifier.padding(top = 20.dp), verticalAlignment = Alignment.CenterVertically) {
          Icon(Icons.Rounded.CheckCircle, null, tint = MaterialTheme.colorScheme.primary)
          Text(
            stringResource(R.string.onb_accessibility_on),
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(start = 8.dp),
          )
        }
      }
      extra()
    }
    Column(Modifier.padding(vertical = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
      Button(onClick = onPrimary, modifier = Modifier.fillMaxWidth().height(56.dp)) { Text(primary) }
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
        onSecondary = {
          context.startActivity(
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null)),
          )
        },
      )
    }
  }
}

/**
 * Opens Accessibility settings with HaltNow highlighted. The direct details page needs a
 * system permission, so the list is opened instead.
 */
private fun openAccessibility(context: Context) {
  val key = GuardService.component(context).flattenToString()
  val intent = Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)
    .putExtra(":settings:fragment_args_key", key)
    .putExtra(":settings:show_fragment_args", android.os.Bundle().apply { putString(":settings:fragment_args_key", key) })
  try {
    context.startActivity(intent)
  } catch (_: Exception) {
    context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
  }
}

/** Whether "Allow restricted settings" was granted. Unknown counts as not granted. */
private fun restrictedSettingsAllowed(context: Context): Boolean = try {
  val ops = context.getSystemService(AppOpsManager::class.java)
  ops.unsafeCheckOpNoThrow("android:access_restricted_settings", context.applicationInfo.uid, context.packageName) ==
    AppOpsManager.MODE_ALLOWED
} catch (_: Exception) {
  false
}
