package io.github.teoang.haltnow.guard

import android.content.Context
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.teoang.haltnow.R
import io.github.teoang.haltnow.core.BlockReason
import io.github.teoang.haltnow.core.BlockReason.Kind
import io.github.teoang.haltnow.core.Mascot
import io.github.teoang.haltnow.core.Pause
import io.github.teoang.haltnow.core.ThemeMode
import io.github.teoang.haltnow.core.UsersOwn
import io.github.teoang.haltnow.diagnostics.Shown
import io.github.teoang.haltnow.ui.components.BigButton
import io.github.teoang.haltnow.ui.components.Breath
import io.github.teoang.haltnow.ui.components.Format
import io.github.teoang.haltnow.ui.components.MascotImage
import io.github.teoang.haltnow.ui.components.Mood
import io.github.teoang.haltnow.ui.components.NameText
import io.github.teoang.haltnow.ui.components.Notice
import io.github.teoang.haltnow.ui.components.SheetShape
import io.github.teoang.haltnow.ui.components.isSideways
import io.github.teoang.haltnow.ui.components.scallop
import io.github.teoang.haltnow.ui.sections.SectionTexts
import io.github.teoang.haltnow.ui.theme.HaltNowTheme
import io.github.teoang.haltnow.ui.theme.IconTone
import io.github.teoang.haltnow.ui.theme.LocalHaltColors
import kotlinx.coroutines.delay
import io.github.teoang.haltnow.ui.components.AppIcons
import androidx.compose.ui.res.painterResource

/** Seconds before a banner with an OK button confirms itself (#74). */
const val BANNER_AUTO_CONFIRM_SECONDS = 5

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

/** What the overlay shows: a blocked app or website, or a protected system screen. */
sealed interface Banner {
  /**
   * [what]: always the real name, for a website too ([isSite]): only the screen hides it in Diagnostic mode.
   * [pinned]: the app is pinned to the screen, so it stays behind the banner until unpinned.
   */
  data class Blocked(
    @property:UsersOwn val what: String,
    val reason: BlockReason,
    val pinned: Boolean = false,
    val isSite: Boolean = false,
  ) : Banner
  data object Protected : Banner
}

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
  theme: ThemeMode = ThemeMode.SYSTEM,
  mascot: Mascot = Mascot.BLOB,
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
        is Banner.Blocked -> Blocked(banner, mascot, onClose, onOpenProfile, onOpenApp, autoConfirmSeconds, emergency, unblock)
        Banner.Protected -> Protected(onClose, autoConfirmSeconds)
      }
    }
  }
}

/** How much of the mascot shows above the buttons, and its whole size. */
private val PEEK = 300.dp
private val MASCOT_SIZE = 470.dp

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
  extra: @Composable ColumnScope.() -> Unit = {},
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
        BannerMascot(mascot, mood, MASCOT_SIZE, breath = breath)
        Words(title, text, WindowInsetsSides.Top + WindowInsetsSides.Horizontal, onText, extra)
      },
    ) { (mascotBox, texts), constraints ->
      val t = texts.measure(constraints.copy(minWidth = 0, minHeight = 0))
      val m = mascotBox.measure(Constraints())
      layout(constraints.maxWidth, constraints.maxHeight) {
        // Never behind the words: with a long message it peeks out less.
        val y = maxOf(constraints.maxHeight - PEEK.roundToPx(), t.height)
        if (constraints.maxHeight - y > 72.dp.roundToPx()) m.place((constraints.maxWidth - m.width) / 2, y)
        t.place(0, 0)
      }
    }
    actions?.let { Actions(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal, it) }
  }
}

@Composable
private fun BannerMascot(mascot: Mascot, mood: Mood, size: Dp, modifier: Modifier = Modifier, breath: Breath? = null) {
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
  ) { MascotImage(mascot, mood, size = size, look = Offset(0f, if (mood == Mood.GUARD) -0.5f else -0.2f), tone = halt.bannerMascot, breath = breath) }
}

@Composable
private fun Words(title: String, text: String, insets: WindowInsetsSides, onText: (() -> Unit)?, extra: @Composable ColumnScope.() -> Unit) {
  Column(
    Modifier
      .verticalScroll(rememberScrollState())
      .windowInsetsPadding(WindowInsets.safeDrawing.only(insets))
      .widthIn(max = 520.dp)
      .padding(start = 28.dp, end = 28.dp, top = 24.dp, bottom = 12.dp),
    horizontalAlignment = Alignment.Start,
    verticalArrangement = Arrangement.spacedBy(16.dp),
  ) {
    // A long app name gets smaller letters rather than half the screen.
    val large = Shown.plain(title).length <= 28
    NameText(title, style = if (large) MaterialTheme.typography.displayLarge else MaterialTheme.typography.displaySmall)
    if (onText == null) {
      NameText(text, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Medium)
    } else {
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
    extra()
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
        .padding(start = 24.dp, end = 24.dp, top = 20.dp, bottom = 16.dp),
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

/** OK button showing the seconds left of [autoConfirm]. */
@Composable
private fun AutoConfirmOkButton(remaining: IntState, onClose: () -> Unit) {
  val left = remaining.intValue
  BigButton(
    if (left > 0) stringResource(R.string.banner_ok_countdown, left) else stringResource(R.string.banner_ok),
    onClose,
    Modifier.widthIn(max = 480.dp).heightIn(min = 62.dp),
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
) {
  val context = LocalContext.current
  // A pinned app is still right behind: that banner never closes by itself.
  var asking by remember(b) { mutableStateOf(false) }
  val remaining = autoConfirm(b, if (b.pinned) 0 else autoConfirmSeconds, onClose, held = asking)
  if (asking) unblock?.sheet { asking = false }
  val finish by rememberUpdatedState(unblock?.onUnblocked ?: onClose)
  // Once the sheet is gone: it slides away over the banner.
  val done = unblock?.unblocked == true && !asking
  LaunchedEffect(done) { if (done) finish() }
  val waiting = unblock?.waiting
  BannerLayout(
    mascot,
    Mood.GUARD,
    stringResource(R.string.banner_blocked_title, Shown.blocked(b)),
    reasonText(context, b.reason),
    // To the profile that blocks it, or to the app, where all of them are.
    onText = b.reason.profileId?.takeIf { !b.pinned }?.let { id ->
      if (b.reason.profileIds.size > 1) onOpenApp else ({ onOpenProfile(id) })
    },
    extra = {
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
      if (!b.pinned && waiting != null) UnblockWaiting(waiting, unblock)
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
        AutoConfirmOkButton(remaining, onClose)
        val buttons = buildList<@Composable (Modifier) -> Unit> {
          if (unblock != null && waiting == null) add { UnblockButton({ asking = true }, it) }
          emergency?.let { em -> add { EmergencyButton(em, it) } }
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
}

@Composable
private fun UnblockButton(onClick: () -> Unit, modifier: Modifier) {
  FilledTonalButton(onClick, modifier.heightIn(min = 54.dp), contentPadding = PaddingValues(horizontal = 12.dp)) {
    Text(stringResource(R.string.unblock), style = MaterialTheme.typography.titleMedium)
  }
}

@Composable
private fun EmergencyButton(em: EmergencyBannerAction, modifier: Modifier) {
  val coolingDown = em.cooldownLeftMs > 0L
  Button(
    onClick = em.onActivate,
    enabled = !coolingDown,
    colors = ButtonDefaults.buttonColors(
      containerColor = LocalHaltColors.current.outside,
      contentColor = LocalHaltColors.current.onOutside,
      disabledContainerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
      disabledContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
    ),
    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
    modifier = modifier.heightIn(min = 54.dp),
  ) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
      Text(stringResource(R.string.banner_emergency), style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
      if (coolingDown) {
        Text(
          stringResource(R.string.banner_emergency_left, Format.duration(LocalContext.current, em.cooldownLeftMs)),
          style = MaterialTheme.typography.bodySmall,
        )
      }
    }
  }
}

/** The unblock was already asked for: how long it still waits, its window, and the way to cancel it. */
@Composable
private fun UnblockWaiting(waiting: Pause, unblock: UnblockBannerAction) {
  val context = LocalContext.current
  val halt = LocalHaltColors.current
  var left by remember(waiting.startsAt) { mutableLongStateOf(waiting.startsAt - unblock.now()) }
  LaunchedEffect(waiting.startsAt) {
    while (left > 0) {
      delay(left.coerceAtMost(1_000L))
      left = waiting.startsAt - unblock.now()
    }
  }
  Notice(
    icon = AppIcons.HourglassTop,
    title = stringResource(R.string.unblocks_in, Format.countdown(context, left)),
    text = stringResource(R.string.time_range, Format.dateTime(context, waiting.startsAt), Format.dateTime(context, waiting.endsAt)),
    tone = IconTone(halt.waiting, halt.onWaiting),
    trailing = { TextButton(onClick = unblock.onCancel) { Text(stringResource(R.string.cancel)) } },
  )
}

@Composable
private fun Protected(onClose: () -> Unit, autoConfirmSeconds: Int) {
  // Always Hal, whoever is on Home: it is his line.
  val remaining = autoConfirm(Banner.Protected, autoConfirmSeconds, onClose)
  BannerLayout(Mascot.HAL, Mood.CALM, stringResource(R.string.banner_protected_title), stringResource(R.string.banner_protected_text)) {
    AutoConfirmOkButton(remaining, onClose)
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
