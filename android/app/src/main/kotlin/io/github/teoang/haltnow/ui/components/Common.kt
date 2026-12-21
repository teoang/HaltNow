package io.github.teoang.haltnow.ui.components

import android.util.LruCache
import android.view.HapticFeedbackConstants
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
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
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarScrollBehavior
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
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
  /** Null on the screens of the navigation bar: they have no Back arrow. */
  onBack: (() -> Unit)?,
  scroll: TopAppBarScrollBehavior? = null,
  onTitleClick: (() -> Unit)? = null,
  titleClickLabel: String? = null,
  /** Trailing icons placed on the same row as the title (aligned right). */
  titleActions: (@Composable RowScope.() -> Unit)? = null,
  actions: @Composable RowScope.() -> Unit = {},
) {
  // The screens of the navigation bar use the small bar, like Home: the large one leaves its
  // top row empty there, with no Back arrow to fill it.
  if (onBack == null) {
    TopAppBar(title = { Text(title, fontWeight = FontWeight.SemiBold) }, actions = actions, scrollBehavior = scroll)
    return
  }
  LargeTopAppBar(
    title = {
      val titleContent: @Composable () -> Unit = {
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
          Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
      }
      if (titleActions != null) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Box(Modifier.weight(1f)) { titleContent() }
          CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onSurfaceVariant) {
            Row(verticalAlignment = Alignment.CenterVertically, content = titleActions)
          }
        }
      } else {
        titleContent()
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
    val alpha = if (enabled) 1f else 0.38f
    if (icon != null) Icon(icon, null, tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = alpha))
    Column(Modifier.weight(1f)) {
      Text(title, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurface.copy(alpha = alpha))
      if (subtitle != null) {
        Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = alpha))
      }
    }
    trailing?.invoke()
  }
}

/** A settings row whose entire surface toggles a [Switch] with unified accessibility semantics. */
@Composable
fun SwitchSettingRow(
  title: String,
  checked: Boolean,
  onCheckedChange: (Boolean) -> Unit,
  modifier: Modifier = Modifier,
  subtitle: String? = null,
  icon: ImageVector? = null,
  enabled: Boolean = true,
) {
  val toggle = rememberToggleWithHaptic(onCheckedChange)
  val alpha = if (enabled) 1f else 0.38f
  Row(
    modifier
      .fillMaxWidth()
      .toggleable(
        value = checked,
        enabled = enabled,
        role = Role.Switch,
        onValueChange = toggle,
      )
      .padding(horizontal = 16.dp, vertical = 14.dp),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(16.dp),
  ) {
    if (icon != null) Icon(icon, null, tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = alpha))
    Column(Modifier.weight(1f)) {
      Text(title, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurface.copy(alpha = alpha))
      if (subtitle != null) {
        Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = alpha))
      }
    }
    Switch(checked = checked, onCheckedChange = null, enabled = enabled)
  }
}

/**
 * A switch with a page behind it, Android Settings style: tapping the text opens [onClick],
 * the switch on the right turns it on or off.
 */
@Composable
fun SplitSwitchSettingRow(
  title: String,
  checked: Boolean,
  onCheckedChange: (Boolean) -> Unit,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
  subtitle: String? = null,
  icon: ImageVector? = null,
  enabled: Boolean = true,
) {
  val toggle = rememberToggleWithHaptic(onCheckedChange)
  Row(modifier.fillMaxWidth().height(IntrinsicSize.Min), verticalAlignment = Alignment.CenterVertically) {
    Row(
      Modifier.weight(1f).clickable(onClick = onClick).padding(start = 16.dp, end = 12.dp, top = 14.dp, bottom = 14.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
      if (icon != null) Icon(icon, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
      Column(Modifier.weight(1f)) {
        Text(title, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurface)
        if (subtitle != null) {
          Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
      }
    }
    VerticalDivider(Modifier.fillMaxHeight().padding(vertical = 12.dp), color = MaterialTheme.colorScheme.outlineVariant)
    Box(
      Modifier.fillMaxHeight().toggleable(value = checked, enabled = enabled, role = Role.Switch, onValueChange = toggle)
        .padding(horizontal = 16.dp),
      contentAlignment = Alignment.Center,
    ) { Switch(checked = checked, onCheckedChange = null, enabled = enabled) }
  }
}

/** [onChange] with the system's switch vibration: TOGGLE_ON or TOGGLE_OFF (#37). */
@Composable
fun rememberToggleWithHaptic(onChange: (Boolean) -> Unit): (Boolean) -> Unit {
  val haptic = LocalHaptics.current
  val current by rememberUpdatedState(onChange)
  return remember(haptic) {
    { on ->
      haptic(if (on) HapticFeedbackConstants.TOGGLE_ON else HapticFeedbackConstants.TOGGLE_OFF)
      current(on)
    }
  }
}

private val appIconCache = LruCache<Pair<String, Int>, ImageBitmap>(128)

@Composable
fun AppIcon(packageName: String, size: Dp = 40.dp) {
  val px = with(LocalDensity.current) { size.roundToPx() }
  val key = packageName to px
  val cached = remember(key) { appIconCache.get(key) }
  val bitmap by produceState(cached, key) {
    if (value != null) return@produceState
    val loaded = withContext(Dispatchers.IO) {
      HaltNowApp.instance.installedApps.icon(packageName)?.toBitmap(px, px)?.asImageBitmap()
    }
    if (loaded != null) appIconCache.put(key, loaded)
    value = loaded
  }
  val b = bitmap
  if (b != null) {
    Image(b, null, Modifier.size(size))
  } else {
    Box(Modifier.size(size).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceVariant))
  }
}

/** What a profile's status row shows (#80): at most one indicator, nothing for a profile that is off. */
enum class StatusLabel { BLOCKING, OUTSIDE_SCHEDULE, OUTSIDE_AREA, PAUSED }

/**
 * The switch says whether a profile is on, so an off profile has no label. [paused]: blocking
 * is suspended for every profile (Vacation Mode, Emergency Mode), which replaces the rest.
 */
fun statusLabel(status: BlockEngine.Status, paused: Boolean): StatusLabel? = when {
  status == BlockEngine.Status.OFF -> null
  paused -> StatusLabel.PAUSED
  status == BlockEngine.Status.BLOCKING -> StatusLabel.BLOCKING
  status == BlockEngine.Status.ON_OUTSIDE_AREA -> StatusLabel.OUTSIDE_AREA
  else -> StatusLabel.OUTSIDE_SCHEDULE
}

/** A profile's status (#80): a green "Blocking" chip, a red "Outside schedule" or "Outside area" one, or a grey "Paused". */
@Composable
fun StatusChip(status: BlockEngine.Status, paused: Boolean = false) {
  val label = statusLabel(status, paused) ?: return
  val sc = LocalStatusColors.current
  val (bg, fg, text) = when (label) {
    StatusLabel.PAUSED -> Triple(MaterialTheme.colorScheme.surfaceVariant, MaterialTheme.colorScheme.onSurfaceVariant, R.string.status_paused)
    StatusLabel.BLOCKING -> Triple(sc.active, sc.onActive, R.string.status_blocking)
    StatusLabel.OUTSIDE_SCHEDULE -> Triple(sc.outside, sc.onOutside, R.string.status_on_outside)
    StatusLabel.OUTSIDE_AREA -> Triple(sc.outside, sc.onOutside, R.string.status_outside_area)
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
        StatusLabel.OUTSIDE_SCHEDULE, StatusLabel.OUTSIDE_AREA -> {}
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

/** Numbered step instructions with circular badges (used in onboarding and guided sheets). */
@Composable
fun NumberedSteps(
  steps: List<String>,
  modifier: Modifier = Modifier,
  badgeColor: Color = MaterialTheme.colorScheme.primaryContainer,
  badgeContentColor: Color = MaterialTheme.colorScheme.onPrimaryContainer,
) {
  Column(modifier) {
    steps.forEachIndexed { i, text ->
      Row(Modifier.padding(vertical = 6.dp), verticalAlignment = Alignment.Top) {
        Surface(
          color = badgeColor,
          contentColor = badgeContentColor,
          shape = CircleShape,
          modifier = Modifier.size(28.dp),
        ) {
          Box(contentAlignment = Alignment.Center) {
            Text("${i + 1}", style = MaterialTheme.typography.labelLarge)
          }
        }
        Text(
          text,
          style = MaterialTheme.typography.bodyLarge,
          modifier = Modifier.padding(start = 12.dp, top = 2.dp),
        )
      }
    }
  }
}

/** Classic Nokia 3310 feature-phone silhouette for Dumbphone mode. */
val DumbphoneIcon: ImageVector by lazy {
  ImageVector.Builder(
    name = "Dumbphone",
    defaultWidth = 24.dp,
    defaultHeight = 24.dp,
    viewportWidth = 24f,
    viewportHeight = 24f,
  ).apply {
    path(
      fill = SolidColor(Color.Black),
      pathFillType = PathFillType.EvenOdd,
    ) {
      // Classic slightly curved candybar silhouette
      moveTo(12f, 1.4f)
      curveTo(8.2f, 1.4f, 5.6f, 2.9f, 5.3f, 6.1f)
      curveTo(5.0f, 9.5f, 5.6f, 13.8f, 6.0f, 17.7f)
      curveTo(6.2f, 20.8f, 8.2f, 22.6f, 12f, 22.6f)
      curveTo(15.8f, 22.6f, 17.8f, 20.8f, 18.0f, 17.7f)
      curveTo(18.4f, 13.8f, 19.0f, 9.5f, 18.7f, 6.1f)
      curveTo(18.4f, 2.9f, 15.8f, 1.4f, 12f, 1.4f)
      close()

      // Earpiece slot
      moveTo(10.6f, 3.0f)
      horizontalLineTo(13.4f)
      arcTo(0.45f, 0.45f, 0f, false, true, 13.4f, 3.9f)
      horizontalLineTo(10.6f)
      arcTo(0.45f, 0.45f, 0f, false, true, 10.6f, 3.0f)
      close()

      // Monochrome screen
      moveTo(8.5f, 5.0f)
      horizontalLineTo(15.5f)
      arcTo(0.8f, 0.8f, 0f, false, true, 16.3f, 5.8f)
      verticalLineTo(9.4f)
      arcTo(0.8f, 0.8f, 0f, false, true, 15.5f, 10.2f)
      horizontalLineTo(8.5f)
      arcTo(0.8f, 0.8f, 0f, false, true, 7.7f, 9.4f)
      verticalLineTo(5.8f)
      arcTo(0.8f, 0.8f, 0f, false, true, 8.5f, 5.0f)
      close()

      // Central Navi key
      moveTo(10.2f, 11.4f)
      horizontalLineTo(13.8f)
      arcTo(0.55f, 0.55f, 0f, false, true, 13.8f, 12.5f)
      horizontalLineTo(10.2f)
      arcTo(0.55f, 0.55f, 0f, false, true, 10.2f, 11.4f)
      close()

      // 3x4 T9 keypad
      val xs = floatArrayOf(8.9f, 12.0f, 15.1f)
      val ys = floatArrayOf(14.3f, 16.2f, 18.1f, 20.0f)
      for (y in ys) {
        for (x in xs) {
          moveTo(x - 0.75f, y)
          arcTo(0.75f, 0.58f, 0f, true, true, x + 0.75f, y)
          arcTo(0.75f, 0.58f, 0f, true, true, x - 0.75f, y)
          close()
        }
      }
    }
  }.build()
}
