package io.github.teoang.haltnow.ui.home

import android.Manifest
import android.content.Context
import android.content.Intent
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import io.github.teoang.haltnow.R
import io.github.teoang.haltnow.core.LocationAccess
import io.github.teoang.haltnow.core.Permission
import io.github.teoang.haltnow.guard.AdminReceiver
import io.github.teoang.haltnow.guard.AntiTamper
import io.github.teoang.haltnow.guard.PermissionCheck
import io.github.teoang.haltnow.ui.profile.openNotificationAccess

/** Red card listing what HaltNow is missing, each with a Fix button. Shown only when something is. */
@Composable
fun MissingPermissionsCard(missing: List<Permission>, onFixed: () -> Unit) {
  val context = LocalContext.current
  val grant = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
    AntiTamper.grantDialogDone()
    onFixed()
  }
  val notifications = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
    AntiTamper.grantDialogDone()
    // Denied for good: Android doesn't show the dialog any more, only the settings page can.
    if (!granted) open(context, notificationSettings(context))
    onFixed()
  }
  val admin = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { onFixed() }
  MissingPermissionsList(missing) { p ->
    when (p) {
      // While Accessibility is off HaltNow can't block anything, so the page is never covered.
      Permission.ACCESSIBILITY -> open(context, Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
      Permission.DEVICE_ADMIN -> admin.launch(AdminReceiver.requestIntent(context))
      Permission.NOTIFICATION_ACCESS -> openNotificationAccess(context)
      // The system dialog first: it can only grant. "All the time" is then a Settings page that
      // anti-tampering leaves free until it's granted.
      Permission.LOCATION -> if (PermissionCheck.location(context) == LocationAccess.DENIED) {
        AntiTamper.allowGrantDialog()
        grant.launch(Manifest.permission.ACCESS_FINE_LOCATION)
      } else {
        grant.launch(Manifest.permission.ACCESS_BACKGROUND_LOCATION)
      }
      // The dialog grants the permission; a channel turned off, or a permission denied for good,
      // needs HaltNow's notification settings page, free while notifications are off (#44).
      // Android's own dialog: it can only grant. The App battery page stays protected.
      Permission.BATTERY -> open(
        context,
        Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, android.net.Uri.parse("package:${context.packageName}")),
      )
      // HaltNow's own Usage access page: free while access is missing (#59).
      Permission.USAGE_ACCESS -> open(
        context,
        Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS, android.net.Uri.parse("package:${context.packageName}")),
      )
      Permission.NOTIFICATIONS -> if (context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == android.content.pm.PackageManager.PERMISSION_GRANTED) {
        open(context, notificationSettings(context))
      } else {
        AntiTamper.allowGrantDialog()
        notifications.launch(Manifest.permission.POST_NOTIFICATIONS)
      }
    }
  }
}

/** Stateless: [onFix] is called with the permission whose Fix was tapped. */
@Composable
internal fun MissingPermissionsList(missing: List<Permission>, onFix: (Permission) -> Unit) {
  Card(
    modifier = Modifier.fillMaxWidth(),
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

private fun notificationSettings(context: Context) =
  Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)

private fun open(context: Context, intent: Intent) {
  runCatching { context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
}
