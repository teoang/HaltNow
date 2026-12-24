package io.github.teoang.haltnow.ui.components

import android.util.LruCache
import android.view.HapticFeedbackConstants
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsTopHeight
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LargeTopAppBar
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.TopAppBarScrollBehavior
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.neverEqualPolicy
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.layoutId
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.graphics.drawable.toBitmap
import io.github.teoang.haltnow.HaltNowApp
import io.github.teoang.haltnow.R
import io.github.teoang.haltnow.core.BlockEngine
import io.github.teoang.haltnow.core.Pause
import io.github.teoang.haltnow.ui.LocalFloatingBarSpace
import io.github.teoang.haltnow.ui.theme.IconTone
import io.github.teoang.haltnow.ui.theme.LocalHaltColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Every screen's frame: the tinted background is drawn once behind them all, by the activity. */
@Composable
fun ScreenScaffold(
  modifier: Modifier = Modifier,
  topBar: @Composable () -> Unit = {},
  bottomBar: @Composable () -> Unit = {},
  floatingActionButton: @Composable () -> Unit = {},
  /** Only for a bar that holds the field itself: any other makes room for it, see [typingSideways]. */
  barWhileTyping: Boolean = false,
  content: @Composable (PaddingValues) -> Unit,
) {
  val typing = typingSideways()
  val showBar = !typing || barWhileTyping
  val bar = LocalFloatingBarSpace.current
  val edge = remember { BarEdge() }
  CompositionLocalProvider(LocalBarEdge provides edge) {
    Scaffold(
      modifier = modifier.then(if (typing) Modifier.imePadding() else Modifier).then(if (showBar) Modifier.barIntoCutout(edge) else Modifier),
      topBar = {
        // Without its bar the page would scroll behind the clock.
        if (showBar) topBar() else Spacer(Modifier.fillMaxWidth().windowInsetsTopHeight(WindowInsets.statusBars).background(LocalHaltColors.current.navBar))
      },
      bottomBar = bottomBar,
      floatingActionButton = floatingActionButton,
      containerColor = Color.Transparent,
      contentColor = MaterialTheme.colorScheme.onSurface,
      // The page goes on under the floating bar, and can scroll past it.
      content = { p ->
        content(if (bar == 0.dp) p else PaddingValues(top = p.calculateTopPadding(), bottom = p.calculateBottomPadding() + bar))
      },
    )
  }
}

/** See-through at rest, so the background shape shows; solid once the content scrolls under it. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun barColors() = TopAppBarDefaults.topAppBarColors(
  containerColor = LocalHaltColors.current.navBar.copy(alpha = 0f),
  scrolledContainerColor = LocalHaltColors.current.navBar,
)

/** The bar on top of a page, as seen by what draws it beside the camera: how tall, and how solid from 0 to 1. */
internal class BarEdge {
  var height by mutableIntStateOf(0)
  var solid by mutableFloatStateOf(0f)
}

internal val LocalBarEdge = staticCompositionLocalOf { BarEdge() }

/**
 * Sideways the camera leaves a strip beside the page: the bar's color goes on over it, up to the
 * edge of the screen. Drawn outside the page's Scaffold, which cuts whatever goes past its own edges.
 */
@Composable
private fun Modifier.barIntoCutout(edge: BarEdge): Modifier {
  val color = LocalHaltColors.current.navBar
  val insets = WindowInsets.safeDrawing
  val alpha by animateFloatAsState(edge.solid, label = "bar")
  // On the left only when the page starts right after the camera: not next to the menu or the list of profiles.
  var left by remember { mutableFloatStateOf(Float.MAX_VALUE) }
  return onGloballyPositioned { left = it.positionInWindow().x }.drawBehind {
    val before = insets.getLeft(this, layoutDirection).toFloat()
    val after = insets.getRight(this, layoutDirection).toFloat()
    val height = edge.height.toFloat()
    if (left <= before) drawRect(color, Offset(-left, 0f), Size(left, height), alpha)
    drawRect(color, Offset(size.width, 0f), Size(after, height), alpha)
  }
}

/** Tells the page how tall and how solid its bar is, for the strip beside the camera. */
@Composable
private fun barEdge(solid: () -> Float): Modifier {
  val edge = LocalBarEdge.current
  LaunchedEffect(edge) { snapshotFlow(solid).collect { edge.solid = it } }
  return Modifier.onSizeChanged { edge.height = it.height }
}

/** For [BackTopBar]: upright the big title shrinks into the bar, sideways the bar is already one row and stays. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun backBarScroll(): TopAppBarScrollBehavior =
  if (isSideways()) TopAppBarDefaults.pinnedScrollBehavior() else TopAppBarDefaults.exitUntilCollapsedScrollBehavior()

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BackTopBar(
  title: String,
  /** Null on the screens of the navigation bar: they have no Back arrow. */
  onBack: (() -> Unit)?,
  scroll: TopAppBarScrollBehavior? = null,
  actions: @Composable RowScope.() -> Unit = {},
) {
  // The screens of the navigation bar use the small bar: the large one leaves its
  // top row empty there, with no Back arrow to fill it.
  if (onBack == null) {
    TopAppBar(
      modifier = barEdge { if ((scroll?.state?.overlappedFraction ?: 0f) > 0.01f) 1f else 0f },
      title = { Text(title, style = MaterialTheme.typography.headlineLarge, modifier = Modifier.padding(start = 6.dp)) },
      actions = actions,
      scrollBehavior = scroll,
      colors = barColors(),
    )
    return
  }
  // On its side a phone has no height for a title of its own: it goes next to Back, as it does upright after scrolling.
  if (isSideways()) {
    TopAppBar(
      modifier = barEdge { if ((scroll?.state?.overlappedFraction ?: 0f) > 0.01f) 1f else 0f },
      title = {
        Text(title, style = MaterialTheme.typography.headlineSmall, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(start = 8.dp))
      },
      navigationIcon = {
        SquareIconButton(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.back), onBack, Modifier.padding(start = 12.dp))
      },
      actions = {
        Row(Modifier.padding(end = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) { actions() }
      },
      scrollBehavior = scroll,
      colors = barColors(),
    )
    return
  }
  LargeTopAppBar(
    modifier = barEdge { FastOutLinearInEasing.transform(scroll?.state?.collapsedFraction ?: 0f) },
    title = { Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(start = 6.dp)) },
    navigationIcon = {
      SquareIconButton(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.back), onBack, Modifier.padding(start = 12.dp, end = 4.dp))
    },
    actions = {
      Row(Modifier.padding(end = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) { actions() }
    },
    scrollBehavior = scroll,
    colors = barColors(),
  )
}

/** Only Back, if any, and the page's actions: the page shows its own big title below. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TopRow(onBack: (() -> Unit)?, scroll: TopAppBarScrollBehavior, actions: @Composable RowScope.() -> Unit = {}) = TopAppBar(
  title = {},
  navigationIcon = {
    if (onBack != null) SquareIconButton(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.back), onBack, Modifier.padding(start = 12.dp))
  },
  actions = {
    Row(Modifier.padding(end = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) { actions() }
  },
  scrollBehavior = scroll,
  colors = barColors(),
)

/** The one floating button of a screen: New profile, Done. */
@Composable
fun MainFab(text: String, icon: ImageVector, onClick: () -> Unit) {
  ExtendedFloatingActionButton(
    onClick = onClick,
    shape = FieldShape,
    containerColor = LocalHaltColors.current.fab,
    contentColor = LocalHaltColors.current.onFab,
  ) {
    // Laid out here: the button's own text slot hides the words from screen readers.
    Icon(icon, null)
    Text(text, Modifier.padding(start = 12.dp), style = MaterialTheme.typography.titleMedium)
  }
}

@Composable
fun SectionHeader(text: String, modifier: Modifier = Modifier) {
  Text(
    text,
    style = MaterialTheme.typography.titleSmall,
    color = MaterialTheme.colorScheme.primary,
    modifier = modifier.padding(start = 22.dp, end = 22.dp, top = 20.dp, bottom = 8.dp),
  )
}

private val GROUP_GAP = 2.dp
private val GROUP_OUTER = 28.dp
private val GROUP_INNER = 8.dp

/** Marks the part of a [Group] that sits on the same card as the row above it. */
private object SameCard

/** What belongs to the row above it: its waiting change, on the same card. Empty, it takes no room. */
@Composable
fun GroupStatus(content: @Composable () -> Unit) {
  Layout(content, Modifier.layoutId(SameCard)) { measurables, constraints ->
    val inner = constraints.copy(minHeight = 0, minWidth = 0, maxWidth = (constraints.maxWidth - 28.dp.roundToPx()).coerceAtLeast(0))
    val placed = measurables.map { it.measure(inner) }
    val height = placed.sumOf { it.height }
    layout(constraints.maxWidth, if (height == 0) 0 else height + 8.dp.roundToPx()) {
      var y = 0
      placed.forEach { it.place(14.dp.roundToPx(), y); y += it.height }
    }
  }
}

/**
 * A group of rows: each one on its own card, 2 dp apart, with large corners only at the two ends
 * of the group. One layout pass and no extra composition: the cards are drawn behind the rows, and
 * each row is clipped to its card.
 */
@Composable
fun Group(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
  val card = LocalHaltColors.current.card
  // Top and bottom of every card, filled while placing and read while drawing.
  val cards = remember { mutableStateOf(IntArray(0), neverEqualPolicy()) }
  Layout(
    content,
    modifier.fillMaxWidth().padding(horizontal = 16.dp).drawWithCache {
      val outer = CornerRadius(GROUP_OUTER.toPx())
      val inner = CornerRadius(GROUP_INNER.toPx())
      val edges = cards.value
      val path = Path()
      for (i in edges.indices step 2) {
        val top = if (i == 0) outer else inner
        val bottom = if (i == edges.size - 2) outer else inner
        path.addRoundRect(RoundRect(Rect(0f, edges[i].toFloat(), size.width, edges[i + 1].toFloat()), top, top, bottom, bottom))
      }
      onDrawBehind { drawPath(path, card) }
    },
  ) { measurables, constraints ->
    val gap = GROUP_GAP.roundToPx()
    val placed = measurables.map { it.measure(constraints.copy(minHeight = 0)) }
    val same = BooleanArray(placed.size) { measurables[it].layoutId === SameCard }
    // The card each part is on: a part with no height starts none.
    val edges = ArrayList<Int>()
    val y = IntArray(placed.size)
    var at = 0
    placed.forEachIndexed { i, p ->
      if (p.height > 0) {
        if (same[i] && edges.isNotEmpty()) {
          y[i] = at
          at += p.height
          edges[edges.lastIndex] = at
        } else {
          if (edges.isNotEmpty()) at += gap
          y[i] = at
          edges += at
          at += p.height
          edges += at
        }
      }
    }
    layout(constraints.maxWidth, at) {
      cards.value = edges.toIntArray()
      placed.forEachIndexed { i, p ->
        if (p.height == 0) {
          p.place(0, 0)
        } else {
          val first = y[i] == 0
          val last = y[i] + p.height == at
          val starts = !same[i]
          val ends = last || edges.contains(y[i] + p.height)
          val top = if (first) GROUP_OUTER else if (starts) GROUP_INNER else 0.dp
          val bottom = if (last) GROUP_OUTER else if (ends) GROUP_INNER else 0.dp
          p.placeWithLayer(0, y[i]) {
            clip = true
            shape = RoundedCornerShape(top, top, bottom, bottom)
          }
        }
      }
    }
  }
}

@Composable
fun Chevron() = Icon(
  Icons.AutoMirrored.Rounded.KeyboardArrowRight,
  null,
  tint = MaterialTheme.colorScheme.onSurfaceVariant,
)

@Composable
private fun RowScope.RowText(title: String, subtitle: String?, alpha: Float, titleColor: Color = MaterialTheme.colorScheme.onSurface) {
  Column(Modifier.weight(1f)) {
    Text(title, style = MaterialTheme.typography.titleMedium, color = titleColor.copy(alpha = alpha))
    if (subtitle != null) {
      Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = alpha))
    }
  }
}

private fun Modifier.rowPadding() = heightIn(min = 64.dp).padding(horizontal = 14.dp, vertical = 11.dp)

@Composable
fun SettingRow(
  title: String,
  modifier: Modifier = Modifier,
  subtitle: String? = null,
  icon: ImageVector? = null,
  iconTone: IconTone = LocalHaltColors.current.icons.soft,
  enabled: Boolean = true,
  onClick: (() -> Unit)? = null,
  /** Off for rows that act right here instead of opening something. */
  chevron: Boolean = onClick != null,
  trailing: (@Composable () -> Unit)? = null,
) {
  Row(
    modifier
      .fillMaxWidth()
      .then(if (onClick != null && enabled) Modifier.clickable(onClick = onClick) else Modifier)
      .rowPadding(),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(14.dp),
  ) {
    if (icon != null) LeadIcon(icon, enabled = enabled, tone = iconTone)
    RowText(title, subtitle, if (enabled) 1f else DISABLED)
    if (trailing != null || chevron) {
      Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        trailing?.invoke()
        if (chevron) Chevron()
      }
    }
  }
}

/** The last row of a list: adds one more to it, or edits it. */
@Composable
fun AddRow(text: String, modifier: Modifier = Modifier, icon: ImageVector = Icons.Rounded.Add, enabled: Boolean = true, onClick: () -> Unit) {
  Row(
    modifier.fillMaxWidth().clickable(enabled = enabled, role = Role.Button, onClick = onClick).rowPadding(),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(14.dp),
  ) {
    LeadIcon(icon, enabled = enabled, tone = LocalHaltColors.current.icons.strong)
    RowText(text, null, if (enabled) 1f else DISABLED, MaterialTheme.colorScheme.primary)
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
  iconTone: IconTone = LocalHaltColors.current.icons.soft,
  enabled: Boolean = true,
) {
  val toggle = rememberToggleWithHaptic(onCheckedChange)
  Row(
    modifier
      .fillMaxWidth()
      .toggleable(
        value = checked,
        enabled = enabled,
        role = Role.Switch,
        onValueChange = toggle,
      )
      .rowPadding(),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(14.dp),
  ) {
    if (icon != null) LeadIcon(icon, enabled = enabled, tone = iconTone)
    RowText(title, subtitle, if (enabled) 1f else DISABLED)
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
      Modifier.weight(1f).clickable(onClick = onClick).heightIn(min = 64.dp).padding(start = 14.dp, end = 12.dp, top = 11.dp, bottom = 11.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
      if (icon != null) LeadIcon(icon)
      RowText(title, subtitle, 1f)
    }
    VerticalDivider(Modifier.fillMaxHeight().padding(vertical = 14.dp), color = MaterialTheme.colorScheme.outline.copy(alpha = 0.5f))
    Box(
      Modifier.fillMaxHeight().toggleable(value = checked, enabled = enabled, role = Role.Switch, onValueChange = toggle)
        .padding(horizontal = 14.dp),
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

/**
 * What a profile does right now, with an icon and in words: not only with the color of its card.
 * One label for every state, always in the same place. A pause wins over its hours and its place;
 * [pausedUntil] is null when something else decides when it ends, like Vacation mode.
 */
@Composable
fun StatusLabel(
  status: BlockEngine.Status,
  paused: Boolean,
  pausedUntil: Long?,
  modifier: Modifier = Modifier,
) {
  val halt = LocalHaltColors.current
  val isOff = status == BlockEngine.Status.OFF
  val blocking = status == BlockEngine.Status.BLOCKING && !paused
  val (icon, text) = when {
    isOff -> Icons.Rounded.PowerSettingsNew to stringResource(R.string.value_off)
    paused -> Icons.Rounded.Pause to
      if (pausedUntil == null) stringResource(R.string.status_paused)
      else stringResource(R.string.profile_paused_until, Format.dateTime(LocalContext.current, pausedUntil))
    blocking -> Icons.Rounded.Lock to stringResource(R.string.status_blocking)
    else -> Icons.Rounded.LockOpen to stringResource(R.string.status_not_blocking)
  }
  Surface(
    color = if (blocking) halt.blockingButton else halt.neutral,
    contentColor = when {
      isOff -> MaterialTheme.colorScheme.onSurfaceVariant
      blocking -> halt.onBlockingButton
      else -> MaterialTheme.colorScheme.onSurface
    },
    shape = CircleShape,
    modifier = modifier,
  ) {
    Row(
      Modifier.padding(start = 8.dp, end = 11.dp, top = 4.dp, bottom = 4.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
      Icon(icon, null, Modifier.size(16.dp))
      Text(text, style = MaterialTheme.typography.labelLarge)
    }
  }
}

/** A pause of one profile that starts later: until then the profile goes on, and [StatusLabel] says how. */
@Composable
fun ScheduledPause(pause: Pause, container: Color, content: Color, enabled: Boolean, onCancel: () -> Unit, modifier: Modifier = Modifier) {
  val context = LocalContext.current
  Surface(color = container, contentColor = content, shape = FieldShape, modifier = modifier.fillMaxWidth()) {
    Row(Modifier.padding(start = 12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
      Icon(Icons.Rounded.Pause, null, Modifier.size(20.dp))
      Column(Modifier.weight(1f).padding(vertical = 8.dp)) {
        Text(stringResource(R.string.profile_pause_scheduled), style = MaterialTheme.typography.labelLarge)
        // On one line when both fit, else one each: never broken in the middle of a date.
        FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
          Text(stringResource(R.string.profile_pause_start, Format.dateTime(context, pause.startsAt)), style = MaterialTheme.typography.bodySmall)
          Text(stringResource(R.string.profile_pause_end, Format.dateTime(context, pause.endsAt)), style = MaterialTheme.typography.bodySmall)
        }
      }
      IconButton(onClick = onCancel, enabled = enabled) {
        Icon(Icons.Rounded.Close, stringResource(R.string.profile_pause_cancel), Modifier.size(20.dp))
      }
    }
  }
}

/** How many changes wait inside what a row opens. */
@Composable
fun CountBadge(count: Int) {
  val halt = LocalHaltColors.current
  Surface(color = halt.waiting, contentColor = halt.onWaiting, shape = CircleShape) {
    Box(Modifier.defaultMinSize(24.dp, 24.dp).padding(horizontal = 6.dp), contentAlignment = Alignment.Center) {
      Text(count.toString(), style = MaterialTheme.typography.labelLarge)
    }
  }
}

/** Behind the name of a section, setting or button inside a sentence: a tint of the text's own color, right on any card. */
@Composable
fun nameBackground(): Color = LocalContentColor.current.copy(alpha = 0.12f)

fun AnnotatedString.Builder.appendName(name: String, background: Color) =
  withStyle(SpanStyle(background = background, fontWeight = FontWeight.Medium)) { append("\u00A0$name\u00A0") }

/** [text] with the names in backticks (`Time delay`) on a tinted background, like in What's new. */
@Composable
fun withNames(text: String): AnnotatedString {
  val background = nameBackground()
  return remember(text, background) {
    buildAnnotatedString {
      text.split('`').forEachIndexed { i, part -> if (i % 2 == 1) appendName(part, background) else append(part) }
    }
  }
}

/** Numbered step instructions (used in onboarding and guided sheets), as a group of small cards. */
@Composable
fun NumberedSteps(steps: List<String>, modifier: Modifier = Modifier) {
  val low = isSideways()
  val colors = MaterialTheme.colorScheme
  Column(modifier, verticalArrangement = Arrangement.spacedBy(2.dp)) {
    steps.forEachIndexed { i, text ->
      Row(
        Modifier.fillMaxWidth()
          .background(LocalHaltColors.current.field, groupShape(i, steps.size))
          .padding(horizontal = 14.dp, vertical = if (low) 4.dp else 11.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
      ) {
        StepNumber(i + 1, colors.primary, colors.onPrimary, 30.dp)
        Text(
          withNames(text),
          style = if (low) MaterialTheme.typography.bodyMedium else MaterialTheme.typography.bodyLarge,
          modifier = Modifier.weight(1f),
        )
      }
    }
  }
}

@Composable
fun StepNumber(number: Int, color: Color, contentColor: Color, size: Dp) {
  Box(Modifier.size(size).background(color, CircleShape), contentAlignment = Alignment.Center) {
    Text(number.toString(), style = MaterialTheme.typography.labelLarge, color = contentColor)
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
