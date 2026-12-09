package io.github.teoang.haltnow.ui.components

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LargeTopAppBar
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarScrollBehavior
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.graphics.drawable.toBitmap
import io.github.teoang.haltnow.HaltNowApp
import io.github.teoang.haltnow.R
import io.github.teoang.haltnow.core.BlockEngine
import io.github.teoang.haltnow.ui.theme.LocalStatusColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BackTopBar(title: String, onBack: () -> Unit, scroll: TopAppBarScrollBehavior? = null, actions: @Composable RowScope.() -> Unit = {}) {
  LargeTopAppBar(
    title = { Text(title) },
    navigationIcon = {
      IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.back)) }
    },
    actions = actions,
    scrollBehavior = scroll,
  )
}

@Composable
fun SectionHeader(text: String, modifier: Modifier = Modifier) {
  Text(
    text,
    style = MaterialTheme.typography.titleSmall,
    color = MaterialTheme.colorScheme.primary,
    modifier = modifier.padding(start = 16.dp, end = 16.dp, top = 24.dp, bottom = 8.dp),
  )
}

/** A rounded group of rows, Material 3 settings style. */
@Composable
fun Group(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
  Surface(
    color = MaterialTheme.colorScheme.surfaceContainer,
    shape = RoundedCornerShape(24.dp),
    modifier = modifier.fillMaxWidth().padding(horizontal = 16.dp),
  ) { Column(Modifier.padding(vertical = 4.dp)) { content() } }
}

@Composable
fun SettingRow(
  title: String,
  modifier: Modifier = Modifier,
  subtitle: String? = null,
  icon: ImageVector? = null,
  enabled: Boolean = true,
  onClick: (() -> Unit)? = null,
  trailing: (@Composable () -> Unit)? = null,
) {
  Row(
    modifier
      .fillMaxWidth()
      .then(if (onClick != null && enabled) Modifier.clickable(onClick = onClick) else Modifier)
      .padding(horizontal = 16.dp, vertical = 14.dp),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(16.dp),
  ) {
    if (icon != null) Icon(icon, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
    Column(Modifier.weight(1f)) {
      val alpha = if (enabled) 1f else 0.38f
      Text(title, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurface.copy(alpha = alpha))
      if (subtitle != null) {
        Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = alpha))
      }
    }
    trailing?.invoke()
  }
}

@Composable
fun AppIcon(packageName: String, size: Dp = 40.dp) {
  val context = LocalContext.current
  val px = with(androidx.compose.ui.platform.LocalDensity.current) { size.roundToPx() }
  val bitmap by produceState<ImageBitmap?>(null, packageName) {
    value = withContext(Dispatchers.IO) {
      HaltNowApp.instance.installedApps.icon(packageName)?.toBitmap(px, px)?.asImageBitmap()
    }
  }
  val b = bitmap
  if (b != null) {
    Image(b, null, Modifier.size(size))
  } else {
    Box(Modifier.size(size).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceVariant))
  }
}

/** Colored label for a profile's status (SPEC §6: "Blocking", "On, outside schedule", "Off"). */
@Composable
fun StatusChip(status: BlockEngine.Status, paused: Boolean = false) {
  val sc = LocalStatusColors.current
  val (bg, fg, text) = when {
    paused -> Triple(MaterialTheme.colorScheme.surfaceVariant, MaterialTheme.colorScheme.onSurfaceVariant, R.string.status_paused)
    status == BlockEngine.Status.BLOCKING -> Triple(sc.blocking, sc.onBlocking, R.string.status_blocking)
    status == BlockEngine.Status.ON_OUTSIDE_SCHEDULE ->
      Triple(MaterialTheme.colorScheme.secondaryContainer, MaterialTheme.colorScheme.onSecondaryContainer, R.string.status_on_outside)
    else -> Triple(MaterialTheme.colorScheme.surfaceVariant, MaterialTheme.colorScheme.onSurfaceVariant, R.string.status_off)
  }
  Surface(color = bg, contentColor = fg, shape = RoundedCornerShape(8.dp)) {
    Row(Modifier.padding(horizontal = 8.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
      if (status == BlockEngine.Status.BLOCKING && !paused) {
        Box(Modifier.size(8.dp).clip(CircleShape).background(fg))
        Box(Modifier.size(6.dp))
      }
      Text(stringResource(text), style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Medium)
    }
  }
}

@Composable
fun CountBadge(count: Int, color: Color = MaterialTheme.colorScheme.error) {
  Surface(color = color, contentColor = MaterialTheme.colorScheme.onError, shape = CircleShape) {
    Text(count.toString(), style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp))
  }
}
