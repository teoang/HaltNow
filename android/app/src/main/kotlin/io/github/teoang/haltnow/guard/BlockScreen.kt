package io.github.teoang.haltnow.guard

import android.content.Context
import android.view.HapticFeedbackConstants
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.IntState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.unit.constrainWidth
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.layout.layoutId
import androidx.compose.ui.layout.SubcomposeLayout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.teoang.haltnow.R
import io.github.teoang.haltnow.core.Banner
import io.github.teoang.haltnow.core.BlockReason
import io.github.teoang.haltnow.core.BlockReason.Kind
import io.github.teoang.haltnow.core.Covers
import io.github.teoang.haltnow.core.Mascot
import io.github.teoang.haltnow.core.Pause
import io.github.teoang.haltnow.core.ThemeMode
import io.github.teoang.haltnow.core.UsersOwn
import io.github.teoang.haltnow.data.AppEntry
import io.github.teoang.haltnow.diagnostics.Shown
import io.github.teoang.haltnow.ui.components.AppIcon
import io.github.teoang.haltnow.ui.components.BigButton
import io.github.teoang.haltnow.ui.components.Breath
import io.github.teoang.haltnow.ui.components.Format
import io.github.teoang.haltnow.ui.components.LocalHaptics
import io.github.teoang.haltnow.ui.components.MascotImage
import io.github.teoang.haltnow.ui.components.Mood
import io.github.teoang.haltnow.ui.components.NameText
import io.github.teoang.haltnow.ui.components.SheetShape
import io.github.teoang.haltnow.ui.components.isSideways
import io.github.teoang.haltnow.ui.components.scallop
import io.github.teoang.haltnow.ui.sections.SectionTexts
import io.github.teoang.haltnow.ui.theme.HaltNowTheme
import io.github.teoang.haltnow.ui.theme.LocalHaltColors
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import io.github.teoang.haltnow.ui.components.AppIcons
import androidx.compose.ui.res.painterResource

/** Seconds before a banner with an OK button confirms itself (#74). */
const val BANNER_AUTO_CONFIRM_SECONDS = 5

/** How long the mascot is glad that the user leaves. */
private const val LEAVING_MS = 500L

/** Emergency Mode button state shown in the "X is blocked" banner when enabled (#77). */
data class EmergencyBannerAction(
  val cooldownLeftMs: Long = 0L,
  val onActivate: () -> Unit,
)

/** What the "X is blocked" banner offers for the one thing it blocks. */
data class UnblockBannerAction(
  /** Effective window of an unblock already asked for, or null without one. */
  val waiting: Pause? = null,
  /** It is unblocked now: nothing is left to cover. */
  val unblocked: Boolean = false,
  val now: () -> Long,
  val onCancel: () -> Unit,
  /** Runs when it becomes unblocked while the banner is still open; defaults to closing it. */
  val onUnblocked: (() -> Unit)? = null,
  /** Asks for how long, over the banner. */
  val sheet: @Composable (onDismiss: () -> Unit) -> Unit,
)

/**
 * The full-screen banner: it covers the whole screen and explains why. It never needs to protect
 * anything by itself: whatever was behind it is already closed. One solid color, the theme's own
 * tone, with the mascot rising behind the buttons: the text and the buttons are there from the
 * first frame, the mascot comes after.
 */
@Composable
fun BannerScreen(
  banner: Banner,
  onClose: () -> Unit,
  onOpenProfile: (String) -> Unit,
  autoConfirmSeconds: Int = BANNER_AUTO_CONFIRM_SECONDS,
  emergency: EmergencyBannerAction? = null,
  unblock: UnblockBannerAction? = null,
  onOpenApp: () -> Unit = {},
  /** `Your reason`, of the profile that blocks it. */
  yourReason: String? = null,
  /** The apps to offer in place of what is blocked. */
  openInstead: List<AppEntry> = emptyList(),
  onOpenInstead: (String) -> Unit = {},
  theme: ThemeMode = ThemeMode.SYSTEM,
  mascot: Mascot = Mascot.HAL,
  onColor: (Int) -> Unit = {},
) {
  HaltNowTheme(theme) {
    val color = LocalHaltColors.current.banner.toArgb()
    SideEffect { onColor(color) }
    Surface(
      color = LocalHaltColors.current.banner,
      contentColor = LocalHaltColors.current.onBanner,
      modifier = Modifier
        .fillMaxSize()
        // Swallow every touch: nothing behind the banner can be used.
        .clickable(remember { MutableInteractionSource() }, indication = null) {},
    ) {
      when (banner) {
        is Banner.Blocked -> Blocked(banner, mascot, onClose, onOpenProfile, onOpenApp, autoConfirmSeconds, emergency, unblock, yourReason, openInstead, onOpenInstead)
        Banner.Protected -> Protected(onClose, autoConfirmSeconds)
      }
    }
  }
}

/** How much of the mascot shows above the buttons, and its whole size. */
private val PEEK = 300.dp
private val MASCOT_SIZE = 470.dp

/** The empty part above the mascot's head, of its whole size. */
private const val ABOVE_HEAD = 0.08f

/**
 * The words at the top, the [actions] at the bottom and the mascot rising from behind them. With the
 * phone sideways the words are on the left, the mascot and the buttons on the right. Without
 * [actions] there is nothing to put on the right: the words and the mascot take the whole screen.
 */
@Composable
internal fun BannerLayout(
  mascot: Mascot,
  mood: Mood,
  title: String,
  text: String,
  onText: (() -> Unit)? = null,
  breath: Breath? = null,
  /** Where the mascot looks, when not at the words. */
  look: Offset? = null,
  extra: @Composable () -> Unit = {},
  actions: (@Composable ColumnScope.() -> Unit)?,
) {
  if (isSideways() && actions != null) {
    Row(Modifier.fillMaxSize()) {
      Box(Modifier.weight(1f).fillMaxHeight(), contentAlignment = Alignment.CenterStart) {
        Words(title, text, WindowInsetsSides.Vertical + WindowInsetsSides.Left, onText, extra)
      }
      Column(Modifier.weight(1f).fillMaxHeight().clipToBounds()) {
        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
          // The fewer the buttons, the larger it is. Always cut below the eyes.
          val size = (maxHeight * 1.5f).coerceAtMost(400.dp)
          if (maxHeight > 100.dp) {
            BannerMascot(
              mascot,
              mood,
              size,
              Modifier.wrapContentSize(Alignment.TopCenter, unbounded = true).offset(y = maxHeight - size * 0.63f),
              breath,
              look,
            )
          }
        }
        Actions(WindowInsetsSides.Bottom + WindowInsetsSides.Right, actions)
      }
    }
    return
  }
  Column(Modifier.fillMaxSize()) {
    Layout(
      modifier = Modifier.weight(1f).fillMaxWidth(),
      content = {
        BannerMascot(mascot, mood, MASCOT_SIZE, breath = breath, look = look)
        Words(title, text, WindowInsetsSides.Top + WindowInsetsSides.Horizontal, onText, extra)
      },
    ) { (mascotBox, texts), constraints ->
      val t = texts.measure(constraints.copy(minWidth = 0, minHeight = 0))
      val m = mascotBox.measure(Constraints())
      layout(constraints.maxWidth, constraints.maxHeight) {
        // Always cut at the same point, below the eyes: with a long message it is smaller, not lower.
        val head = PEEK.toPx() - MASCOT_SIZE.toPx() * ABOVE_HEAD
        val scale = ((constraints.maxHeight - t.height) / head).coerceAtMost(1f)
        if (scale > 0.3f) {
          m.placeWithLayer((constraints.maxWidth - m.width) / 2, (constraints.maxHeight - PEEK.toPx() * scale).roundToInt()) {
            scaleX = scale
            scaleY = scale
            transformOrigin = TransformOrigin(0.5f, 0f)
          }
        }
        t.place(0, 0)
      }
    }
    actions?.let { Actions(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal, it) }
  }
}

@Composable
private fun BannerMascot(mascot: Mascot, mood: Mood, size: Dp, modifier: Modifier = Modifier, breath: Breath? = null, look: Offset? = null) {
  val halt = LocalHaltColors.current
  Box(
    modifier.requiredSize(size).drawWithCache {
      val scale = size / MASCOT_SIZE
      val shape = scallop(18, 0.05f, this.size.width / 2, (230.dp * scale).toPx(), (285.dp * scale).toPx())
      onDrawBehind {
        // The shape behind it opens and closes with its breath.
        val grown = 1f + 0.08f * (breath?.air?.invoke() ?: 0f)
        scale(grown, pivot = Offset(this.size.width / 2, (230.dp * scale).toPx())) { drawPath(shape, halt.bannerShape) }
      }
    },
  ) { MascotImage(mascot, mood, size = size, look = look ?: Offset(0f, if (mood == Mood.GUARD) -0.5f else -0.2f), tone = halt.bannerMascot, breath = breath) }
}

/**
 * The [title], the [text] and what there is to add, one below the other. When they don't all fit the
 * title gets smaller letters, and if that isn't enough [LAST] goes below the rest, where it is
 * scrolled to.
 */
@Composable
private fun Words(title: String, text: String, insets: WindowInsetsSides, onText: (() -> Unit)?, extra: @Composable () -> Unit) {
  val safe = WindowInsets.safeDrawing.only(insets)
  val measurer = rememberTextMeasurer()
  val type = MaterialTheme.typography
  val plain = Shown.plain(title)
  BoxWithConstraints {
    val screen = constraints.maxHeight
    SubcomposeLayout(
      Modifier
        .verticalScroll(rememberScrollState())
        .windowInsetsPadding(safe)
        .widthIn(max = 520.dp)
        .padding(start = 20.dp, end = 20.dp, top = WORDS_TOP, bottom = WORDS_BOTTOM),
    ) { constraints ->
      val room = screen - safe.getTop(this) - safe.getBottom(this) - (WORDS_TOP + WORDS_BOTTOM).roundToPx()
      val gap = 16.dp.roundToPx()
      val loose = constraints.copy(minWidth = 0, minHeight = 0)
      val below = subcompose("below") {
        Reason(text, onText)
        extra()
      }.map { it.layoutId to it.measure(loose) }
      val belowHeight = below.sumOf { (_, p) -> p.height + gap }
      // A long app name gets smaller letters rather than half the screen.
      val large = plain.length <= 28 &&
        measurer.measure(plain, type.displayLarge, constraints = Constraints(maxWidth = loose.maxWidth)).size.height + belowHeight <= room
      val name = subcompose("title") { NameText(title, style = if (large) type.displayLarge else type.displaySmall) }.map { it.measure(loose) }
      val height = name.sumOf { it.height } + belowHeight
      val rows = name + (if (height > room) below.sortedBy { (id, _) -> id == LAST } else below).map { it.second }
      layout(constraints.constrainWidth(rows.maxOf { it.width }), height) {
        var y = 0
        rows.forEach {
          it.placeRelative(0, y)
          y += it.height + gap
        }
      }
    }
  }
}

private val WORDS_TOP = 24.dp
private val WORDS_BOTTOM = 12.dp

/** The layoutId of what can wait, when there isn't room for everything. */
private const val LAST = "last"

/** Why, and with [onText] the way to what decides it. */
@Composable
private fun Reason(text: String, onText: (() -> Unit)?) {
  if (onText == null) {
    NameText(text, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Medium)
    return
  }
  Row(
    // The touch area is wider than the words, which stay in line with the title.
    Modifier.offset(x = (-12).dp).clip(MaterialTheme.shapes.medium).clickable(role = Role.Button, onClick = onText)
      .heightIn(min = 48.dp).padding(horizontal = 12.dp),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    NameText(text, Modifier.weight(1f, fill = false), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Medium)
    Icon(painterResource(AppIcons.KeyboardArrowRight), null)
  }
}

/** The buttons, on a sheet that covers the lower part of the mascot. */
@Composable
private fun Actions(insets: WindowInsetsSides, content: @Composable ColumnScope.() -> Unit) {
  Surface(
    color = LocalHaltColors.current.card,
    contentColor = MaterialTheme.colorScheme.onSurface,
    shape = SheetShape,
    modifier = Modifier.fillMaxWidth(),
  ) {
    Column(
      Modifier
        .verticalScroll(rememberScrollState())
        .windowInsetsPadding(WindowInsets.safeDrawing.only(insets))
        .padding(start = 24.dp, end = 24.dp, top = 12.dp, bottom = 16.dp),
      horizontalAlignment = Alignment.CenterHorizontally,
      verticalArrangement = Arrangement.spacedBy(8.dp),
      content = content,
    )
  }
}

/**
 * Seconds left before the banner confirms itself (#74); 0 [seconds] never does. Kept outside
 * [BannerLayout]: turning the phone swaps the layout, and the countdown must not start again.
 * While [held] it waits, and then starts over.
 */
@Composable
private fun autoConfirm(key: Any, seconds: Int, onClose: () -> Unit, held: Boolean = false): IntState {
  val remaining = remember(key, seconds) { mutableIntStateOf(seconds) }
  val close by rememberUpdatedState(onClose)
  LaunchedEffect(key, seconds, held) {
    remaining.intValue = seconds
    if (seconds <= 0 || held) return@LaunchedEffect
    while (remaining.intValue > 0) {
      delay(1_000L)
      remaining.intValue--
    }
    close()
  }
  return remaining
}

/** Closes the banner, showing the seconds left of [autoConfirm]. */
@Composable
private fun AutoConfirmButton(text: String, remaining: IntState, onClose: () -> Unit) {
  val left = remaining.intValue
  BigButton(
    if (left > 0) stringResource(R.string.banner_countdown, text, left) else text,
    onClose,
    Modifier.widthIn(max = 480.dp),
  )
}

@Composable
private fun Blocked(
  b: Banner.Blocked,
  mascot: Mascot,
  onClose: () -> Unit,
  onOpenProfile: (String) -> Unit,
  onOpenApp: () -> Unit,
  autoConfirmSeconds: Int,
  emergency: EmergencyBannerAction?,
  unblock: UnblockBannerAction?,
  yourReason: String?,
  openInstead: List<AppEntry>,
  onOpenInstead: (String) -> Unit,
) {
  val context = LocalContext.current
  // A pinned app is still right behind: that banner never closes by itself.
  var asking by remember(b) { mutableStateOf(false) }
  val hold = rememberHold { emergency?.onActivate?.invoke() }
  // The app of Open instead that was tapped. It is a good choice, as giving up an app before opening it: said the same way.
  var chosen by remember(b) { mutableStateOf<String?>(null) }
  val open by rememberUpdatedState(onOpenInstead)
  LaunchedEffect(chosen) {
    chosen?.let {
      delay(Covers.GOODBYE_MS)
      open(it)
    }
  }
  // Tapped, not run out: the mascot is glad for a moment before it closes.
  var leaving by remember(b) { mutableStateOf(false) }
  val close by rememberUpdatedState(onClose)
  LaunchedEffect(leaving) {
    if (leaving) {
      delay(LEAVING_MS)
      close()
    }
  }
  val haptic = LocalHaptics.current
  val remaining = autoConfirm(b, if (b.pinned || chosen != null || leaving) 0 else autoConfirmSeconds, onClose, held = asking || hold.isHeld)
  if (asking) unblock?.sheet { asking = false }
  val finish by rememberUpdatedState(unblock?.onUnblocked ?: onClose)
  // Once the sheet is gone: it slides away over the banner.
  val done = unblock?.unblocked == true && !asking && chosen == null && !leaving
  LaunchedEffect(done) { if (done) finish() }
  val waiting = unblock?.waiting
  BannerLayout(
    mascot,
    when {
      chosen != null || leaving -> Mood.HAPPY
      hold.isHeld -> Mood.CALM
      else -> Mood.GUARD
    },
    if (chosen != null) stringResource(R.string.opening_refused) else stringResource(R.string.banner_blocked_title, Shown.blocked(b)),
    if (chosen != null) stringResource(R.string.opening_refused_text, Shown.blocked(b)) else reasonText(context, b.reason),
    // Wide awake, at the finger.
    look = if (hold.isHeld) Offset(0.4f, 0.7f) else null,
    // To the profile that blocks it, or to the app, where all of them are.
    onText = b.reason.profileId?.takeIf { !b.pinned && chosen == null }?.let { id ->
      if (b.reason.profileIds.size > 1) onOpenApp else ({ onOpenProfile(id) })
    },
    extra = {
      if (chosen != null) return@BannerLayout
      yourReason?.let { YourReasonBubble(it) }
      b.reason.until?.let {
        val halt = LocalHaltColors.current
        Surface(color = halt.onBanner, contentColor = halt.banner, shape = CircleShape) {
          Row(
            Modifier.heightIn(min = 42.dp).padding(start = 13.dp, end = 18.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            Icon(painterResource(AppIcons.Schedule), null, Modifier.size(20.dp))
            Text(stringResource(R.string.banner_until, Format.dateTime(context, it)), style = MaterialTheme.typography.titleMedium)
          }
        }
      }
      if (b.pinned) {
        Text(
          stringResource(R.string.banner_pinned_hint),
          style = MaterialTheme.typography.bodyLarge,
          fontWeight = FontWeight.Medium,
        )
      }
    },
    // Pinned, it can't be closed from here.
    actions = if (b.pinned) null else {
      {
        if (openInstead.isNotEmpty()) OpenInsteadApps(openInstead) {
          haptic(HapticFeedbackConstants.CONFIRM)
          chosen = it
        }
        AutoConfirmButton(stringResource(R.string.banner_leave), remaining, onClose = {
          haptic(HapticFeedbackConstants.CONFIRM)
          leaving = true
        })
        val buttons = buildList<@Composable (Modifier) -> Unit> {
          if (unblock != null) add { if (waiting == null) UnblockButton({ asking = true }, it) else UnblockWaiting(waiting, unblock, it) }
          emergency?.let { em -> add { EmergencyButton(em, hold, it) } }
        }
        val modifier = Modifier.widthIn(max = 480.dp).fillMaxWidth()
        if (LocalDensity.current.fontScale > 1.15f) {
          buttons.forEach { it(modifier) }
        } else if (buttons.isNotEmpty()) {
          Row(modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            buttons.forEach { it(Modifier.weight(1f).fillMaxHeight()) }
          }
        }
      }
    },
  )
  // On the way out: nothing else can be tapped.
  if (chosen != null || leaving) Box(Modifier.fillMaxSize().pointerInput(Unit) { detectTapGestures { } })
}

/** What the user says to themselves: a bubble from the words above. */
@Composable
private fun YourReasonBubble(reason: String) {
  val halt = LocalHaltColors.current
  Surface(Modifier.layoutId(LAST), color = halt.onBanner, contentColor = halt.banner, shape = BubbleShape) {
    NameText(
      reason,
      Modifier.padding(horizontal = 20.dp, vertical = 14.dp),
      style = MaterialTheme.typography.titleLarge,
      fontWeight = FontWeight.Medium,
    )
  }
}

private val BubbleShape = RoundedCornerShape(topStart = 6.dp, topEnd = 24.dp, bottomStart = 24.dp, bottomEnd = 24.dp)

/** On one line, lighter than the buttons below. Only the icons: the names are for TalkBack. */
@Composable
private fun OpenInsteadApps(apps: List<AppEntry>, onOpen: (String) -> Unit) {
  Row(
    // As far from the button below as from the edge of the sheet.
    Modifier.widthIn(max = 480.dp).fillMaxWidth().padding(bottom = 4.dp),
    horizontalArrangement = Arrangement.spacedBy(8.dp),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Text(
      stringResource(R.string.open_instead),
      modifier = Modifier.weight(1f).padding(start = 8.dp),
      style = MaterialTheme.typography.titleMedium,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    apps.forEach { app ->
      Surface(
        onClick = { onOpen(app.packageName) },
        shape = CircleShape,
        color = Color.Transparent,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.size(48.dp).semantics {
          contentDescription = app.label
          role = Role.Button
        },
      ) {
        Box(contentAlignment = Alignment.Center) { AppIcon(app.packageName, 28.dp) }
      }
    }
  }
}

@Composable
private fun UnblockButton(onClick: () -> Unit, modifier: Modifier) {
  FilledTonalButton(onClick, modifier.heightIn(min = 54.dp), contentPadding = PaddingValues(horizontal = 12.dp)) {
    Text(stringResource(R.string.unblock), style = MaterialTheme.typography.titleMedium)
  }
}

/** It opens everything: held, not tapped. Held, it empties until it looks as it does while it waits for the next time. */
@Composable
private fun EmergencyButton(em: EmergencyBannerAction, hold: HoldState, modifier: Modifier) {
  val coolingDown = em.cooldownLeftMs > 0L
  val halt = LocalHaltColors.current
  val label = stringResource(if (hold.showsHint() && !coolingDown) R.string.hold_to_open else R.string.banner_emergency)
  Surface(
    shape = ButtonDefaults.shape,
    color = MaterialTheme.colorScheme.surfaceContainerHighest,
    contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
    modifier = modifier.heightIn(min = 54.dp)
      .then(if (coolingDown) Modifier.semantics(mergeDescendants = true) { role = Role.Button; disabled() } else Modifier.holdable(hold)),
  ) {
    Box(contentAlignment = Alignment.Center, propagateMinConstraints = true) {
      EmergencyLabel(label, if (coolingDown) em.cooldownLeftMs else null)
      if (!coolingDown) {
        // The same words in both colors, each on its own part of the button.
        Surface(
          color = halt.outside,
          contentColor = halt.onOutside,
          modifier = Modifier.matchParentSize().empties(hold).clearAndSetSemantics {},
        ) { EmergencyLabel(label, null) }
      }
    }
  }
}

@Composable
private fun EmergencyLabel(label: String, cooldownLeftMs: Long?) {
  Column(
    Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
    horizontalAlignment = Alignment.CenterHorizontally,
    verticalArrangement = Arrangement.Center,
  ) {
    Text(label, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
    cooldownLeftMs?.let {
      Text(
        stringResource(R.string.banner_emergency_left, Format.duration(LocalContext.current, it)),
        style = MaterialTheme.typography.bodySmall,
      )
    }
  }
}

/** In place of [UnblockButton], once it was asked for: how long it still waits. A tap gives it up. */
@Composable
private fun UnblockWaiting(waiting: Pause, unblock: UnblockBannerAction, modifier: Modifier) {
  val halt = LocalHaltColors.current
  var left by remember(waiting.startsAt) { mutableLongStateOf(waiting.startsAt - unblock.now()) }
  LaunchedEffect(waiting.startsAt) {
    while (left > 0) {
      delay(left.coerceAtMost(1_000L))
      left = waiting.startsAt - unblock.now()
    }
  }
  Surface(
    onClick = unblock.onCancel,
    shape = ButtonDefaults.shape,
    color = halt.waiting,
    contentColor = halt.onWaiting,
    modifier = modifier.heightIn(min = 54.dp).semantics { role = Role.Button },
  ) {
    Column(
      Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
      horizontalAlignment = Alignment.CenterHorizontally,
      verticalArrangement = Arrangement.Center,
    ) {
      // No seconds over an hour: half the screen is all it has. The time stays on one line.
      Text(
        stringResource(R.string.unblocks_in, Format.duration(LocalContext.current, left).replace(' ', '\u00A0')),
        style = MaterialTheme.typography.labelLarge,
        textAlign = TextAlign.Center,
      )
      Text(stringResource(R.string.tap_to_cancel), style = MaterialTheme.typography.bodySmall)
    }
  }
}

@Composable
private fun Protected(onClose: () -> Unit, autoConfirmSeconds: Int) {
  // Always Hal, whoever is on Home: it is his line.
  val remaining = autoConfirm(Banner.Protected, autoConfirmSeconds, onClose)
  BannerLayout(Mascot.HAL, Mood.CALM, stringResource(R.string.banner_protected_title), stringResource(R.string.banner_protected_text)) {
    AutoConfirmButton(stringResource(R.string.banner_ok), remaining, onClose)
  }
}

fun reasonText(context: Context, r: BlockReason): String {
  val profiles = Shown.names(r)
  val p = profiles.firstOrNull().orEmpty()
  val amount = r.limit?.amount ?: 0
  if (profiles.size > 1 && r.kind != Kind.QUICK_BLOCK) {
    // Each profile may block it for its own reason: name them all, not the first one's.
    val names = Format.list(context, profiles)
    return if (r.kind == Kind.UNSUPPORTED_BROWSER) context.getString(R.string.reason_unsupported_browser, names)
    else context.getString(R.string.reason_blocked_by, names)
  }
  return when (r.kind) {
    Kind.QUICK_BLOCK -> context.getString(R.string.reason_quick_block)
    Kind.LISTED_APP -> context.getString(R.string.reason_listed_app, p)
    Kind.NOT_IN_ALLOWED_APPS -> context.getString(R.string.reason_not_allowed_app, p)
    Kind.LIMIT_APP_TIME -> context.getString(R.string.reason_limit_time, Format.duration(context, amount * 60_000L), p)
    Kind.LIMIT_APP_OPENS -> context.resources.getQuantityString(R.plurals.reason_limit_opens, amount, amount, p)
    Kind.LIMIT_TOTAL_TIME -> context.getString(R.string.reason_limit_total, Format.duration(context, amount * 60_000L), p)
    Kind.BREAK -> context.getString(R.string.reason_break, p)
    Kind.LISTED_SITE -> context.getString(R.string.reason_listed_site, p)
    Kind.NOT_IN_ALLOWED_SITES -> context.getString(R.string.reason_not_allowed_site, p)
    Kind.UNSUPPORTED_BROWSER -> context.getString(R.string.reason_unsupported_browser, p)
    Kind.APP_SECTION -> context.getString(R.string.reason_app_section, p, SectionTexts.label(context, r.section.orEmpty()))
  }
}
