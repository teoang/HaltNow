package io.github.teoang.haltnow.ui.home

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.os.SystemClock
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.app.ActivityCompat
import io.github.teoang.haltnow.R
import io.github.teoang.haltnow.core.LocationAccess
import io.github.teoang.haltnow.core.Permission
import io.github.teoang.haltnow.guard.AdminReceiver
import io.github.teoang.haltnow.guard.AntiTamper
import io.github.teoang.haltnow.guard.PermissionCheck
import io.github.teoang.haltnow.ui.profile.openNotificationAccess
import io.github.teoang.haltnow.ui.profile.openUsageAccess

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
        openLocationSettings(context)
      }
    }
    onFixed()
  }
  val notifications = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
    AntiTamper.grantDialogDone()
    // Denied for good: Android doesn't show the dialog any more, only the settings page can.
    if (!granted) openNotificationSettings(context)
    onFixed()
  }
  val admin = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { onFixed() }
  MissingPermissionsList(missing, modifier) { p ->
    if (onFix != null) {
      onFix(p)
      return@MissingPermissionsList
    }
    when (p) {
      // While Accessibility is off HaltNow can't block anything, so the page is never covered.
      Permission.ACCESSIBILITY -> open(context, Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
      Permission.DEVICE_ADMIN -> admin.launch(AdminReceiver.requestIntent(context))
      Permission.NOTIFICATION_ACCESS -> openNotificationAccess(context)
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
      // Android's own dialog: it can only grant. The App battery page stays protected.
      Permission.BATTERY -> open(
        context,
        Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, android.net.Uri.parse("package:${context.packageName}")),
      )
      // HaltNow's own Usage access page: free while access is missing (#59).
      Permission.USAGE_ACCESS -> openUsageAccess(context)
      // The dialog grants the permission; a channel turned off, or a permission denied for good,
      // needs HaltNow's notification settings page, free while notifications are off (#44).
      Permission.NOTIFICATIONS -> if (context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == android.content.pm.PackageManager.PERMISSION_GRANTED) {
        openNotificationSettings(context)
      } else {
        AntiTamper.allowGrantDialog()
        notifications.launch(Manifest.permission.POST_NOTIFICATIONS)
      }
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
        Row(Modifier.padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
          Text(stringResource(label(p)), style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
          FilledTonalButton(onClick = { onFix(p) }) { Text(stringResource(R.string.missing_fix)) }
        }
      }
    }
  }
}

private fun label(p: Permission) = when (p) {
  Permission.ACCESSIBILITY -> R.string.missing_accessibility
  Permission.DEVICE_ADMIN -> R.string.missing_device_admin
  Permission.NOTIFICATION_ACCESS -> R.string.missing_notification_access
  Permission.LOCATION -> R.string.missing_location
  Permission.NOTIFICATIONS -> R.string.missing_notifications
  Permission.BATTERY -> R.string.missing_battery
  Permission.USAGE_ACCESS -> R.string.missing_usage_access
}

/** Threshold below which a denied background-location request was suppressed without showing UI. */
internal const val SUPPRESSED_REQUEST_MS = 500L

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
  if (granted) return false
  if (rationaleBefore || rationaleAfter) return false
  return if (permission == Manifest.permission.ACCESS_BACKGROUND_LOCATION) {
    elapsedMs < SUPPRESSED_REQUEST_MS
  } else {
    true
  }
}

internal fun locationSettingsIntent(): Intent = Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS)

/** Opens Settings -> Location (safe even with Prevent bypasses mode on; reaches App location permissions). */
fun openLocationSettings(context: Context) {
  open(context, locationSettingsIntent())
}

/** Opens HaltNow's own notification settings page, free while notifications are missing (#44). */
fun openNotificationSettings(context: Context) {
  open(context, Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName))
}

internal tailrec fun Context.findActivity(): Activity? = when (this) {
  is Activity -> this
  is ContextWrapper -> baseContext.findActivity()
  else -> null
}

private fun open(context: Context, intent: Intent) {
  runCatching { context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
}
