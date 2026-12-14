package io.github.teoang.haltnow.ui.components

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.ui.text.style.TextOverflow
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
fun BackTopBar(
  title: String,
  onBack: () -> Unit,
  scroll: TopAppBarScrollBehavior? = null,
  onTitleClick: (() -> Unit)? = null,
  titleClickLabel: String? = null,
  actions: @Composable RowScope.() -> Unit = {},
) {
  LargeTopAppBar(
    title = {
      if (onTitleClick != null) {
        Row(
          modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .clickable(onClickLabel = titleClickLabel, onClick = onTitleClick)
            .padding(horizontal = 4.dp, vertical = 2.dp),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
          Icon(
            Icons.Rounded.Edit,
            contentDescription = null,
            modifier = Modifier.size(18.dp),
            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
          )
        }
      } else {
        Text(title)
      }
    },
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

/**
 * Nested Material 3 card for sub-options that belong to the row above inside a [Group].
 * Indented under the parent row's content so the hierarchy reads at a glance.
 */
@Composable
fun SubOptions(
  modifier: Modifier = Modifier,
  indent: Dp = 56.dp,
  content: @Composable ColumnScope.() -> Unit,
) {
  Surface(
    color = MaterialTheme.colorScheme.surfaceContainerHigh,
    shape = RoundedCornerShape(16.dp),
    modifier = modifier.fillMaxWidth().padding(start = indent, end = 16.dp, top = 2.dp, bottom = 12.dp),
  ) { Column(Modifier.padding(vertical = 2.dp), content = content) }
}

@Composable
fun SubOptionsDivider(modifier: Modifier = Modifier) {
  HorizontalDivider(
    modifier = modifier.padding(horizontal = 16.dp),
    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
  )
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

/** What a profile's status row shows (#80): at most one indicator, nothing for a profile that is off. */
enum class StatusLabel { BLOCKING, OUTSIDE_SCHEDULE, PAUSED }

/**
 * The switch says whether a profile is on, so an off profile has no label. [paused]: blocking
 * is suspended for every profile (Vacation Mode, Emergency Mode), which replaces the rest.
 */
fun statusLabel(status: BlockEngine.Status, paused: Boolean): StatusLabel? = when {
  status == BlockEngine.Status.OFF -> null
  paused -> StatusLabel.PAUSED
  status == BlockEngine.Status.BLOCKING -> StatusLabel.BLOCKING
  else -> StatusLabel.OUTSIDE_SCHEDULE
}

/** A profile's status (#80): a green "Blocking" chip, a red "Outside schedule" one, or a grey "Paused". */
@Composable
fun StatusChip(status: BlockEngine.Status, paused: Boolean = false) {
  val label = statusLabel(status, paused) ?: return
  val sc = LocalStatusColors.current
  val (bg, fg, text) = when (label) {
    StatusLabel.PAUSED -> Triple(MaterialTheme.colorScheme.surfaceVariant, MaterialTheme.colorScheme.onSurfaceVariant, R.string.status_paused)
    StatusLabel.BLOCKING -> Triple(sc.active, sc.onActive, R.string.status_blocking)
    StatusLabel.OUTSIDE_SCHEDULE -> Triple(sc.outside, sc.onOutside, R.string.status_on_outside)
  }
  Surface(color = bg, contentColor = fg, shape = RoundedCornerShape(8.dp)) {
    Row(Modifier.padding(horizontal = 8.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
      when (label) {
        StatusLabel.PAUSED -> {
          Icon(Icons.Rounded.Pause, null, Modifier.size(14.dp))
          Box(Modifier.size(4.dp))
        }
        StatusLabel.BLOCKING -> {
          Box(Modifier.size(8.dp).clip(CircleShape).background(fg))
          Box(Modifier.size(6.dp))
        }
        StatusLabel.OUTSIDE_SCHEDULE -> {}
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
