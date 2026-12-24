package io.github.teoang.haltnow.ui.components

import android.graphics.BitmapFactory
import android.util.LruCache
import android.view.Window
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonColors
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextFieldColors
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.CacheDrawScope
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.view.WindowCompat
import io.github.teoang.haltnow.ui.profile.ProfileEmojis
import io.github.teoang.haltnow.ui.theme.IconTone
import io.github.teoang.haltnow.ui.theme.LocalHaltColors
import io.github.teoang.haltnow.ui.theme.SceneColors
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** The tinted screen with the soft scalloped shape behind its top right corner. */
@Composable
fun Modifier.screenBackground(): Modifier {
  val screen = MaterialTheme.colorScheme.surface
  val shape = LocalHaltColors.current.scallop
  // The path is built once per size, never while scrolling.
  return drawWithCache {
    val path = cornerScallop()
    onDrawBehind {
      drawRect(screen)
      drawPath(path, shape)
    }
  }
}

/**
 * A phone held sideways: too low for the words above the buttons, so they go side by side. Android's
 * own limits: 480 dp high, and 600 dp wide, or half of a split screen would get two columns too.
 */
@Composable
fun isSideways(): Boolean {
  val c = LocalConfiguration.current
  return c.screenWidthDp >= 600 && c.screenHeightDp < 480
}

/**
 * Whether the keyboard is open on a phone on its side. It takes half of the screen: titles, bars
 * and buttons leave what is left to the field, and come back when it closes.
 */
@Composable
fun typingSideways(): Boolean {
  val ime = WindowInsets.ime
  val density = LocalDensity.current
  val open by remember(ime, density) { derivedStateOf { ime.getBottom(density) > 0 } }
  return open && isSideways()
}

/** The corners of every card; the fields and tiles inside one are less round. */
val CardShape = RoundedCornerShape(28.dp)

/** The top of what covers the page from below: the sheet of Home and of the block screen, the panel of the first run. */
private val SHEET_CORNER = 28.dp
val SheetShape = RoundedCornerShape(topStart = SHEET_CORNER, topEnd = SHEET_CORNER)

/** Corners of the item at [index] of [count] stacked cards that read as one group. */
fun groupShape(index: Int, count: Int, outer: Dp = 28.dp, inner: Dp = 8.dp): RoundedCornerShape {
  val top = if (index == 0) outer else inner
  val bottom = if (index == count - 1) outer else inner
  return RoundedCornerShape(top, top, bottom, bottom)
}

/** A row of a lazy list on its own card, one of [count] that read as one group (see [Group]). */
@Composable
fun Modifier.groupCard(index: Int, count: Int): Modifier = fillMaxWidth()
  .padding(start = 16.dp, end = 16.dp, bottom = if (index == count - 1) 0.dp else 2.dp)
  .clip(groupShape(index, count))
  .background(LocalHaltColors.current.card)

private val emojiCache = LruCache<Pair<Int, Int>, ImageBitmap>(48)

/**
 * A profile's emoji: the bundled 3D image, the same on every phone. One that isn't in the picker
 * (an old profile or backup) falls back to the phone's own. [async] is for the picker, which
 * shows them all at once: they are decoded away from the main thread.
 */
@Composable
fun EmojiImage(emoji: String, size: Dp, modifier: Modifier = Modifier, async: Boolean = false) {
  val id = ProfileEmojis.image(emoji)
  if (id == null) {
    Box(modifier.size(size), contentAlignment = Alignment.Center) {
      Text(emoji, fontSize = with(LocalDensity.current) { (size * 0.8f).toSp() }, lineHeight = with(LocalDensity.current) { size.toSp() })
    }
    return
  }
  val res = LocalContext.current.resources
  // Small ones are decoded at half size: a quarter of the memory.
  val sample = if (with(LocalDensity.current) { size.toPx() } <= 96f) 2 else 1
  val key = id to sample
  fun decode(): ImageBitmap {
    val options = BitmapFactory.Options().apply { inSampleSize = sample; inScaled = false }
    return BitmapFactory.decodeResource(res, id, options).asImageBitmap().also { emojiCache.put(key, it) }
  }
  val cached = remember(key) { emojiCache.get(key) ?: if (async) null else decode() }
  val bitmap by produceState(cached, key) {
    value = cached ?: withContext(Dispatchers.IO) { decode() }
  }
  val b = bitmap
  if (b != null) Image(b, null, modifier.size(size)) else Spacer(modifier.size(size))
}

/** The one main action of a page, sheet or step. */
@Composable
fun BigButton(
  text: String,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
  enabled: Boolean = true,
  colors: ButtonColors = ButtonDefaults.buttonColors(),
) {
  Button(
    onClick = onClick,
    enabled = enabled,
    colors = colors,
    modifier = modifier.fillMaxWidth().heightIn(min = 56.dp),
  ) { Text(text, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center) }
}

@Composable
fun BigOutlinedButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
  OutlinedButton(onClick = onClick, modifier = modifier.fillMaxWidth().heightIn(min = 56.dp)) {
    Text(text, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
  }
}

/** A square, soft icon button on a card color: Back, Close, Copy, Delete. */
@Composable
fun SquareIconButton(
  icon: ImageVector,
  description: String,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
  enabled: Boolean = true,
  container: Color = LocalHaltColors.current.card,
  content: Color = MaterialTheme.colorScheme.onSurface,
) {
  FilledIconButton(
    onClick = onClick,
    enabled = enabled,
    shape = FieldShape,
    colors = IconButtonDefaults.filledIconButtonColors(
      containerColor = container,
      contentColor = content,
      disabledContainerColor = container.copy(alpha = 0.5f),
      disabledContentColor = content.copy(alpha = DISABLED),
    ),
    modifier = modifier.size(48.dp),
  ) { Icon(icon, description) }
}

/** The icon of a row, in a circle of the color of its [tone]. */
@Composable
fun LeadIcon(icon: ImageVector, enabled: Boolean = true, tone: IconTone = LocalHaltColors.current.icons.soft) {
  Box(
    Modifier.size(42.dp).alpha(if (enabled) 1f else DISABLED)
      .background(tone.background, CircleShape),
    contentAlignment = Alignment.Center,
  ) {
    Icon(icon, null, Modifier.size(22.dp), tint = tone.content)
  }
}

internal const val DISABLED = 0.38f

/** One choice out of a few, side by side: connected buttons, the chosen one solid. */
@Composable
fun Segments(
  labels: List<String>,
  selected: Int,
  onSelect: (Int) -> Unit,
  modifier: Modifier = Modifier,
  enabled: Boolean = true,
  check: Boolean = true,
) {
  val colors = MaterialTheme.colorScheme
  Row(modifier.fillMaxWidth().alpha(if (enabled) 1f else DISABLED), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
    labels.forEachIndexed { i, label ->
      val on = i == selected
      val start = if (i == 0) 23.dp else 8.dp
      val end = if (i == labels.lastIndex) 23.dp else 8.dp
      val shape = RoundedCornerShape(topStart = start, bottomStart = start, topEnd = end, bottomEnd = end)
      Surface(
        color = if (on) colors.primary else colors.surfaceContainerHighest,
        contentColor = if (on) colors.onPrimary else colors.onSurface,
        shape = shape,
        modifier = Modifier.weight(1f).clip(shape)
          .selectable(on, enabled = enabled, role = Role.RadioButton, onClick = { onSelect(i) }),
      ) {
        Row(
          Modifier.heightIn(min = 46.dp).padding(horizontal = 6.dp, vertical = 4.dp),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.Center,
        ) {
          if (on && check) {
            Icon(Icons.Rounded.Check, null, Modifier.size(17.dp))
            Spacer(Modifier.width(5.dp))
          }
          Text(
            label,
            style = MaterialTheme.typography.labelLarge.copy(fontSize = if (labels.size == 2) 14.sp else 15.sp, lineHeight = 17.sp),
            textAlign = TextAlign.Center,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
          )
        }
      }
    }
  }
}

/** On the solid card of a profile that blocks now, the track is a lighter tone, never white. */
@Composable
fun CardSwitch(checked: Boolean, enabled: Boolean, blocking: Boolean, onCheckedChange: ((Boolean) -> Unit)?) {
  val halt = LocalHaltColors.current
  Switch(
    checked = checked,
    enabled = enabled,
    onCheckedChange = onCheckedChange,
    colors = if (blocking) {
      SwitchDefaults.colors(
        checkedTrackColor = halt.blockingTrack,
        checkedThumbColor = halt.blockingThumb,
        disabledCheckedTrackColor = halt.blockingTrack.copy(alpha = 0.4f),
        disabledCheckedThumbColor = halt.blockingThumb.copy(alpha = 0.7f),
      )
    } else {
      SwitchDefaults.colors()
    },
  )
}

/** Filled, rounded text fields without the line at the bottom. */
@Composable
fun haltFieldColors(container: Color = LocalHaltColors.current.card): TextFieldColors = TextFieldDefaults.colors(
  focusedContainerColor = container,
  unfocusedContainerColor = container,
  errorContainerColor = container,
  focusedIndicatorColor = Color.Transparent,
  unfocusedIndicatorColor = Color.Transparent,
  errorIndicatorColor = Color.Transparent,
  disabledIndicatorColor = Color.Transparent,
)

/** What sits inside a card or stands on its own but small: fields, tiles, status rows, icon buttons. */
val FieldShape = RoundedCornerShape(20.dp)

/** Keeps the clock and the icons of the status bar readable once a list scrolls under them. */
@Composable
fun StatusBarScrim(height: Dp, visible: () -> Boolean) {
  val color = MaterialTheme.colorScheme.surface
  Spacer(Modifier.fillMaxWidth().height(height).drawBehind { if (visible()) drawRect(color, alpha = 0.94f) })
}

/** The clock and the battery: [dark] on a light background, light on a dark one. */
fun Window.statusBarIcons(dark: Boolean) {
  WindowCompat.getInsetsController(this, decorView).isAppearanceLightStatusBars = dark
}

/** The scallop of [screenBackground], for something as wide as the screen. */
private fun CacheDrawScope.cornerScallop() = scallop(12, 0.075f, size.width - 70.dp.toPx(), 66.dp.toPx(), 147.dp.toPx())

/** The pages that have the full-color block under the status bar: two while one opens over the other. */
private var pagesWithHeader = 0

/** A light clock and battery while [onHeader], whatever the theme; the theme's own once no page asks for them. */
@Composable
fun LightStatusBar(onHeader: Boolean) {
  val window = LocalActivity.current?.window
  val dark = LocalHaltColors.current.dark
  DisposableEffect(window, onHeader, dark) {
    if (onHeader) pagesWithHeader++
    window?.statusBarIcons(dark = pagesWithHeader == 0 && !dark)
    onDispose {
      if (onHeader) pagesWithHeader--
      window?.statusBarIcons(dark = pagesWithHeader == 0 && !dark)
    }
  }
}

/**
 * The background of Home and of a profile: a full-color block behind the title and, over its lower
 * edge, the rounded sheet with the cards. [sheetTop] is read only while drawing, so scrolling moves the sheet
 * without recomposing anything. [barHeight] is the status bar: the corners close as they reach it.
 * [cutout] and [cutoutLeft]: how much further it goes at the sides, under the camera of a phone
 * on its side.
 */
fun Modifier.headerAndSheet(
  header: SceneColors,
  sheet: Color,
  barHeight: Dp,
  cutout: Density.() -> Int,
  cutoutLeft: Density.() -> Int = { 0 },
  sheetTop: Density.() -> Float,
): Modifier = drawWithCache {
  val shape = cornerScallop()
  val corner = SHEET_CORNER.toPx()
  val bar = barHeight.toPx()
  val left = -cutoutLeft().toFloat()
  val right = size.width + cutout()
  val width = right - left
  onDrawBehind {
    val top = sheetTop()
    if (top <= bar) {
      drawRect(sheet, Offset(left, 0f), Size(width, size.height))
      return@onDrawBehind
    }
    clipRect(left = left, right = right, bottom = top + corner) {
      drawRect(header.background, Offset(left, 0f), Size(width, size.height))
      drawPath(shape, header.shape)
    }
    clipRect(left = left, right = right) {
      drawRoundRect(sheet, Offset(left, top), Size(width, size.height - top + corner), CornerRadius((top - bar).coerceAtMost(corner)))
    }
  }
}

/** [StatusBarScrim] for [headerAndSheet]: the block while [onHeader], then the sheet. */
@Composable
fun HeaderScrim(height: Dp, header: SceneColors, sheet: Color, onHeader: () -> Boolean, visible: () -> Boolean) {
  Spacer(
    Modifier.fillMaxWidth().height(height).drawWithCache {
      val shape = cornerScallop()
      onDrawBehind {
        if (visible()) {
          if (onHeader()) {
            clipRect {
              drawRect(header.background)
              drawPath(shape, header.shape)
            }
          } else {
            drawRect(sheet, alpha = 0.94f)
          }
        }
      }
    },
  )
}

/** The status bar next to the side bar, in its color: one light or dark clock fits both. */
@Composable
fun StatusBarStrip(height: Dp) {
  val color = LocalHaltColors.current.navBar
  val edge = LocalBarEdge.current
  DisposableEffect(edge) {
    edge.solid = 1f
    onDispose { edge.solid = 0f }
  }
  Spacer(Modifier.fillMaxWidth().height(height).onSizeChanged { edge.height = it.height }.background(color))
}

/**
 * A card with something to know or to do: an icon, a title, a line of text, an arrow if it opens something.
 * All on the color of the other cards: only [tone] tells them apart. Red all over is for what must be fixed.
 */
@Composable
fun Notice(
  icon: ImageVector,
  title: String,
  modifier: Modifier = Modifier,
  text: String? = null,
  tone: IconTone = LocalHaltColors.current.icons.soft,
  container: Color = LocalHaltColors.current.card,
  content: Color = MaterialTheme.colorScheme.onSurface,
  onClick: (() -> Unit)? = null,
  trailing: (@Composable () -> Unit)? = null,
  below: (@Composable ColumnScope.() -> Unit)? = null,
) {
  val inside: @Composable () -> Unit = {
    Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
      Row(
        Modifier.heightIn(min = 42.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
      ) {
        LeadIcon(icon, tone = tone)
        Column(Modifier.weight(1f)) {
          Text(title, style = MaterialTheme.typography.titleMedium)
          if (text != null) Text(text, style = MaterialTheme.typography.bodyMedium)
        }
        if (trailing != null) trailing() else if (onClick != null) Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null)
      }
      below?.invoke(this)
    }
  }
  if (onClick != null) {
    Surface(onClick = onClick, color = container, contentColor = content, shape = CardShape, modifier = modifier.fillMaxWidth(), content = inside)
  } else {
    Surface(color = container, contentColor = content, shape = CardShape, modifier = modifier.fillMaxWidth(), content = inside)
  }
}

/** A thick, rounded progress bar. */
@Composable
fun ProgressLine(modifier: Modifier = Modifier, color: Color = MaterialTheme.colorScheme.primary, progress: () -> Float) {
  LinearProgressIndicator(
    progress = progress,
    color = color,
    trackColor = LocalHaltColors.current.neutral,
    modifier = modifier.fillMaxWidth().height(8.dp),
    drawStopIndicator = {},
  )
}

/**
 * A countdown: the wavy line is the time [left] (0 to 1), the thin one the time gone, so it
 * empties clockwise. Drawn again only when [left] changes.
 */
@Composable
fun TimeRing(left: Float, size: Dp, line: Color, track: Color, content: @Composable ColumnScope.() -> Unit) {
  val gone = 1f - left.coerceIn(0f, 1f)
  Box(
    Modifier.size(size).drawWithCache {
      val scale = this.size.width / 200f
      val stroke = Stroke(12f * scale, cap = StrokeCap.Round, join = StrokeJoin.Round)
      fun arc(from: Float, to: Float, wave: Float): Path? {
        if (to <= from) return null
        val steps = (220 * (to - from)).toInt().coerceAtLeast(2)
        return Path().apply {
          for (i in 0..steps) {
            val f = from + (to - from) * i / steps
            val t = 2 * PI * f - PI / 2
            val r = 86f + wave * sin(2 * PI * 16 * f)
            val x = ((100 + r * cos(t)) * scale).toFloat()
            val y = ((100 + r * sin(t)) * scale).toFloat()
            if (i == 0) moveTo(x, y) else lineTo(x, y)
          }
        }
      }
      val spent = arc(0.02f, gone - 0.02f, 0f)
      val rest = arc(if (gone == 0f) 0f else gone + 0.02f, if (gone == 0f) 1f else 0.98f, 4.5f)
      onDrawBehind {
        spent?.let { drawPath(it, track, style = stroke) }
        rest?.let { drawPath(it, line, style = stroke) }
      }
    },
    contentAlignment = Alignment.Center,
  ) { Column(horizontalAlignment = Alignment.CenterHorizontally, content = content) }
}

/** For a full-screen dialog, under the system bars: their icons follow the theme like the app's. */
@Composable
fun ThemedDialogBars() {
  val view = LocalView.current
  val dark = LocalHaltColors.current.dark
  SideEffect {
    (view.parent as? DialogWindowProvider)?.window?.let { w ->
      WindowCompat.getInsetsController(w, view).run {
        isAppearanceLightStatusBars = !dark
        isAppearanceLightNavigationBars = !dark
      }
    }
  }
}
