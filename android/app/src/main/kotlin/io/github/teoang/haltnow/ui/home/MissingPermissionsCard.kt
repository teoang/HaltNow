package io.github.teoang.haltnow.ui.home

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.app.ActivityOptions
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.PackageManager
import android.os.SystemClock
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.app.ActivityCompat
import androidx.core.app.ActivityOptionsCompat
import com.google.android.gms.common.api.ResolvableApiException
import com.google.android.gms.location.LocationServices
import io.github.teoang.haltnow.HaltNowApp
import io.github.teoang.haltnow.R
import io.github.teoang.haltnow.core.LocationAccess
import io.github.teoang.haltnow.core.Permission
import io.github.teoang.haltnow.data.PlaceTracker
import io.github.teoang.haltnow.guard.AdminReceiver
import io.github.teoang.haltnow.guard.AntiTamper
import io.github.teoang.haltnow.guard.PermissionCheck
import io.github.teoang.haltnow.guard.PermissionIntents
import io.github.teoang.haltnow.ui.components.NumberedSteps

/**
 * Red card listing what HaltNow is missing, each with a Fix button. Reused on Home (all missing
 * permissions) and inside profile editors (a single permission) so the wording stays identical.
 */
@Composable
fun MissingPermissionsCard(
  missing: List<Permission>,
  modifier: Modifier = Modifier,
  onFix: ((Permission) -> Unit)? = null,
  onFixed: () -> Unit = {},
) {
  val context = LocalContext.current
  var requestedLocationPerm by remember { mutableStateOf<String?>(null) }
  var locationRationaleBefore by remember { mutableStateOf(false) }
  var locationRequestedAt by remember { mutableLongStateOf(0L) }
  val grant = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
    AntiTamper.grantDialogDone()
    val perm = requestedLocationPerm
    requestedLocationPerm = null
    if (perm != null) {
      val activity = context.findActivity()
      val rationaleAfter = activity?.let { ActivityCompat.shouldShowRequestPermissionRationale(it, perm) } ?: false
      val elapsed = SystemClock.elapsedRealtime() - locationRequestedAt
      if (shouldOpenLocationSettings(perm, granted, locationRationaleBefore, rationaleAfter, elapsed)) {
        PermissionIntents.openLocationSettings(context)
      }
    }
    onFixed()
  }
  val requestNotifications = rememberNotificationPermissionLauncher { onFixed() }
  val admin = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { onFixed() }
  val resolve = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) {
    (context.applicationContext as? HaltNowApp)?.places?.checkSettings(force = true)
    onFixed()
  }
  MissingPermissionsList(missing, modifier) { p ->
    if (onFix != null) {
      onFix(p)
      return@MissingPermissionsList
    }
    when (p) {
      // While Accessibility is off HaltNow can't block anything, so the page is never covered.
      Permission.ACCESSIBILITY -> PermissionIntents.openAccessibility(context)
      Permission.DEVICE_ADMIN -> admin.launch(AdminReceiver.requestIntent(context))
      Permission.NOTIFICATION_ACCESS -> PermissionIntents.openNotificationAccess(context)
      // The system dialog first: it can only grant. "All the time" is then a Settings page that
      // anti-tampering leaves free until it's granted. If Android suppresses the request
      // (USER_FIXED after prior denials), fall back to Settings -> Location so Fix always works.
      Permission.LOCATION -> {
        val perm = if (PermissionCheck.location(context) == LocationAccess.DENIED) {
          Manifest.permission.ACCESS_FINE_LOCATION
        } else {
          Manifest.permission.ACCESS_BACKGROUND_LOCATION
        }
        requestedLocationPerm = perm
        locationRationaleBefore = context.findActivity()?.let {
          ActivityCompat.shouldShowRequestPermissionRationale(it, perm)
        } ?: false
        locationRequestedAt = SystemClock.elapsedRealtime()
        AntiTamper.allowGrantDialog()
        grant.launch(perm)
      }
      // Google's own dialog turns on what's missing, location or its accuracy; Settings if it can't.
      Permission.LOCATION_SETTINGS -> fixLocationSettings(context) { request ->
        // Started while HaltNow is on screen: the dialog belongs to Google Play services. The
        // compat annotation predates ALLOW_IF_VISIBLE, the mode the docs recommend here.
        @SuppressLint("WrongConstant")
        val options = ActivityOptionsCompat.makeBasic()
          .setPendingIntentBackgroundActivityStartMode(ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOW_IF_VISIBLE)
        resolve.launch(request, options)
      }
      // Android's own dialog: it can only grant. The App battery page stays protected.
      Permission.BATTERY -> PermissionIntents.openBatteryOptimization(context)
      // HaltNow's own Usage access page: free while access is missing (#59).
      Permission.USAGE_ACCESS -> PermissionIntents.openUsageAccess(context)
      // The dialog grants the permission; a channel turned off, or a permission suppressed
      // (USER_FIXED), opens HaltNow's notification settings page, free while notifications are off (#44).
      Permission.NOTIFICATIONS -> requestNotifications()
    }
  }
}

/** Stateless: [onFix] is called with the permission whose Fix was tapped. */
@Composable
internal fun MissingPermissionsList(
  missing: List<Permission>,
  modifier: Modifier = Modifier,
  onFix: (Permission) -> Unit,
) {
  Card(
    modifier = modifier.fillMaxWidth(),
    colors = CardDefaults.cardColors(
      containerColor = MaterialTheme.colorScheme.errorContainer,
      contentColor = MaterialTheme.colorScheme.onErrorContainer,
    ),
    shape = MaterialTheme.shapes.extraLarge,
  ) {
    Column(Modifier.padding(20.dp)) {
      Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(Icons.Rounded.ErrorOutline, null)
        Text(
          stringResource(R.string.missing_title),
          style = MaterialTheme.typography.titleMedium,
          fontWeight = FontWeight.SemiBold,
          modifier = Modifier.padding(start = 12.dp),
        )
      }
      missing.forEach { p ->
        val steps = stepsFor(p)
        Row(Modifier.padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
          Text(stringResource(label(p)), style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
          FilledTonalButton(onClick = { onFix(p) }) { Text(stringResource(R.string.missing_fix)) }
        }
        if (steps.isNotEmpty()) {
          NumberedSteps(
            steps = steps.map { stringResource(it) },
            modifier = Modifier.padding(top = 4.dp),
            badgeColor = MaterialTheme.colorScheme.error,
            badgeContentColor = MaterialTheme.colorScheme.onError,
          )
        }
      }
    }
  }
}

private fun stepsFor(p: Permission): List<Int> = when (p) {
  Permission.ACCESSIBILITY -> listOf(
    R.string.missing_accessibility_step1,
    R.string.missing_accessibility_step2,
  )
  else -> emptyList()
}

private fun label(p: Permission) = when (p) {
  Permission.ACCESSIBILITY -> R.string.missing_accessibility
  Permission.DEVICE_ADMIN -> R.string.missing_device_admin
  Permission.NOTIFICATION_ACCESS -> R.string.missing_notification_access
  Permission.LOCATION -> R.string.missing_location
  Permission.LOCATION_SETTINGS -> R.string.missing_location_settings
  Permission.NOTIFICATIONS -> R.string.missing_notifications
  Permission.BATTERY -> R.string.missing_battery
  Permission.USAGE_ACCESS -> R.string.missing_usage_access
}

/** Threshold below which a denied background-location request was suppressed without showing UI. */
internal const val SUPPRESSED_REQUEST_MS = 500L

/**
 * Whether a denied runtime permission request (e.g. POST_NOTIFICATIONS) was silently suppressed
 * by Android (USER_FIXED) rather than actively dismissed by the user.
 */
internal fun shouldOpenPermissionSettings(
  granted: Boolean,
  rationaleBefore: Boolean,
  rationaleAfter: Boolean,
): Boolean = !granted && !rationaleBefore && !rationaleAfter

/**
 * Whether a denied location request was silently suppressed by Android (USER_FIXED) rather than
 * actively dismissed by the user, so we should open Settings -> Location instead of doing nothing.
 */
internal fun shouldOpenLocationSettings(
  permission: String,
  granted: Boolean,
  rationaleBefore: Boolean,
  rationaleAfter: Boolean,
  elapsedMs: Long,
): Boolean {
  if (!shouldOpenPermissionSettings(granted, rationaleBefore, rationaleAfter)) return false
  return if (permission == Manifest.permission.ACCESS_BACKGROUND_LOCATION) {
    elapsedMs < SUPPRESSED_REQUEST_MS
  } else {
    true
  }
}

/**
 * Returns a launcher for requesting POST_NOTIFICATIONS. Opens HaltNow's notification settings page
 * if the permission is already granted (e.g. a channel was turned off) or if Android silently
 * suppresses the dialog (USER_FIXED after prior denials), while staying in-app on active denials.
 */
@Composable
internal fun rememberNotificationPermissionLauncher(
  preferredChannelId: String? = null,
  onResult: (Boolean) -> Unit = {},
): () -> Unit {
  val context = LocalContext.current
  val latestOnResult by rememberUpdatedState(onResult)
  val rationaleBefore = remember { mutableStateOf(false) }
  val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
    AntiTamper.grantDialogDone()
    val rationaleAfter = context.findActivity()?.let {
      ActivityCompat.shouldShowRequestPermissionRationale(it, Manifest.permission.POST_NOTIFICATIONS)
    } ?: false
    if (shouldOpenPermissionSettings(granted, rationaleBefore.value, rationaleAfter)) {
      PermissionIntents.openNotificationSettings(context, preferredChannelId)
    }
    latestOnResult(granted)
  }
  return remember(context, launcher, preferredChannelId) {
    {
      if (context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED) {
        PermissionIntents.openNotificationSettings(context, preferredChannelId)
      } else {
        rationaleBefore.value = context.findActivity()?.let {
          ActivityCompat.shouldShowRequestPermissionRationale(it, Manifest.permission.POST_NOTIFICATIONS)
        } ?: false
        AntiTamper.allowGrantDialog()
        launcher.launch(Manifest.permission.POST_NOTIFICATIONS)
      }
    }
  }
}

/**
 * Asks Google what the location settings lack for geofences and shows its dialog to turn it on
 * ([resolve]), or opens Settings -> Location when the dialog can't fix it.
 */
private fun fixLocationSettings(context: Context, resolve: (IntentSenderRequest) -> Unit) {
  val places = (context.applicationContext as? HaltNowApp)?.places
  LocationServices.getSettingsClient(context).checkLocationSettings(PlaceTracker.settingsRequest())
    .addOnSuccessListener { places?.checkSettings(force = true) }
    .addOnFailureListener { e ->
      if (e is ResolvableApiException) resolve(IntentSenderRequest.Builder(e.resolution).build())
      else PermissionIntents.openLocationSettings(context)
    }
}

internal tailrec fun Context.findActivity(): Activity? = when (this) {
  is Activity -> this
  is ContextWrapper -> baseContext.findActivity()
  else -> null
}
