package io.github.teoang.haltnow.guard

import android.content.Context
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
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
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.teoang.haltnow.R
import io.github.teoang.haltnow.core.BlockReason
import io.github.teoang.haltnow.core.BlockReason.Kind
import io.github.teoang.haltnow.core.Mascot
import io.github.teoang.haltnow.core.ThemeMode
import io.github.teoang.haltnow.ui.components.BigButton
import io.github.teoang.haltnow.ui.components.Format
import io.github.teoang.haltnow.ui.components.MascotImage
import io.github.teoang.haltnow.ui.components.Mood
import io.github.teoang.haltnow.ui.components.SheetShape
import io.github.teoang.haltnow.ui.components.scallop
import io.github.teoang.haltnow.ui.theme.HaltNowTheme
import io.github.teoang.haltnow.ui.theme.LocalHaltColors
import kotlinx.coroutines.delay

/** Seconds before a banner with an OK button confirms itself (#74). */
const val BANNER_AUTO_CONFIRM_SECONDS = 5

/** Emergency Mode button state shown in the "X is blocked" banner when enabled (#77). */
data class EmergencyBannerAction(
  val cooldownLeftMs: Long = 0L,
  val onActivate: () -> Unit,
)

/** What the overlay shows: a blocked app or website, or a protected system screen. */
sealed interface Banner {
  /** [pinned]: the app is pinned to the screen, so it stays behind the banner until unpinned. */
  data class Blocked(val what: String, val reason: BlockReason, val pinned: Boolean = false) : Banner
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
        is Banner.Blocked -> Blocked(banner, mascot, onClose, onOpenProfile, onOpenApp, autoConfirmSeconds, emergency)
        Banner.Protected -> Protected(onClose, autoConfirmSeconds)
      }
    }
  }
}

/** How much of the mascot shows above the buttons, and its whole size. */
private val PEEK = 300.dp
private val MASCOT_SIZE = 470.dp

/** A phone held sideways: too low for the words above the buttons, so they go side by side. */
@Composable
private fun isSideways(): Boolean {
  val c = LocalConfiguration.current
  return c.screenWidthDp > c.screenHeightDp && c.screenHeightDp < 480
}

/**
 * The words at the top, the [actions] at the bottom and the mascot rising from behind them. With the
 * phone sideways the words are on the left, the mascot and the buttons on the right. Without
 * [actions] there is nothing to put on the right: the words and the mascot take the whole screen.
 */
@Composable
private fun BannerLayout(
  mascot: Mascot,
  mood: Mood,
  title: String,
  text: String,
  extra: @Composable ColumnScope.() -> Unit = {},
  actions: (@Composable ColumnScope.() -> Unit)?,
) {
  if (isSideways() && actions != null) {
    Row(Modifier.fillMaxSize()) {
      Box(Modifier.weight(1f).fillMaxHeight(), contentAlignment = Alignment.CenterStart) {
        Words(title, text, WindowInsetsSides.Vertical + WindowInsetsSides.Left, extra)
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
        BannerMascot(mascot, mood, MASCOT_SIZE)
        Words(title, text, WindowInsetsSides.Top + WindowInsetsSides.Horizontal, extra)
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
private fun BannerMascot(mascot: Mascot, mood: Mood, size: Dp, modifier: Modifier = Modifier) {
  val halt = LocalHaltColors.current
  Box(
    modifier.requiredSize(size).drawWithCache {
      val scale = size / MASCOT_SIZE
      val shape = scallop(18, 0.05f, this.size.width / 2, (230.dp * scale).toPx(), (285.dp * scale).toPx())
      onDrawBehind { drawPath(shape, halt.bannerShape) }
    },
  ) { MascotImage(mascot, mood, size = size, look = Offset(0f, if (mood == Mood.GUARD) -0.5f else -0.2f), tone = halt.bannerMascot) }
}

@Composable
private fun Words(title: String, text: String, insets: WindowInsetsSides, extra: @Composable ColumnScope.() -> Unit) {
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
    val large = title.length <= 28
    Text(title, style = if (large) MaterialTheme.typography.displayLarge else MaterialTheme.typography.displaySmall)
    Text(text, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Medium)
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
 */
@Composable
private fun autoConfirm(key: Any, seconds: Int, onClose: () -> Unit): IntState {
  val remaining = remember(key, seconds) { mutableIntStateOf(seconds) }
  val close by rememberUpdatedState(onClose)
  LaunchedEffect(key, seconds) {
    if (seconds <= 0) return@LaunchedEffect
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
) {
  val context = LocalContext.current
  // A pinned app is still right behind: that banner never closes by itself.
  val remaining = autoConfirm(b, if (b.pinned) 0 else autoConfirmSeconds, onClose)
  BannerLayout(
    mascot,
    Mood.GUARD,
    stringResource(R.string.banner_blocked_title, b.what),
    reasonText(context, b.reason),
    extra = {
      b.reason.until?.let {
        val halt = LocalHaltColors.current
        Surface(color = halt.onBanner, contentColor = halt.banner, shape = CircleShape) {
          Row(
            Modifier.heightIn(min = 42.dp).padding(start = 13.dp, end = 18.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            Icon(Icons.Rounded.Schedule, null, Modifier.size(20.dp))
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
        AutoConfirmOkButton(remaining, onClose)
        emergency?.let { em ->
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
            modifier = Modifier.widthIn(max = 480.dp).fillMaxWidth().heightIn(min = 54.dp),
          ) {
            Text(
              style = MaterialTheme.typography.titleMedium,
              text = if (coolingDown) stringResource(R.string.banner_emergency_cooldown, Format.duration(context, em.cooldownLeftMs))
              else stringResource(R.string.banner_emergency),
            )
          }
        }
        if (b.reason.profileNames.size > 1) {
          // Several profiles: the app, where all of them are.
          TextButton(onClick = onOpenApp) { Text(stringResource(R.string.banner_open_app), style = MaterialTheme.typography.titleMedium) }
        } else {
          b.reason.profileId?.let { id ->
            TextButton(onClick = { onOpenProfile(id) }) {
              Text(stringResource(R.string.banner_open_profile, b.reason.profileName.orEmpty()), style = MaterialTheme.typography.titleMedium)
            }
          }
        }
      }
    },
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

/** "Work", "Work and Night", "Work, Night and Study", "Work, Night and 2 more". */
fun profileNames(context: Context, names: List<String>): String = when {
  names.size <= 1 -> names.firstOrNull().orEmpty()
  names.size <= 3 -> context.getString(R.string.names_and, names.dropLast(1).joinToString(", "), names.last())
  else -> context.resources.getQuantityString(R.plurals.names_more, names.size - 2, names.take(2).joinToString(", "), names.size - 2)
}

fun reasonText(context: Context, r: BlockReason): String {
  val p = r.profileName.orEmpty()
  val amount = r.limit?.amount ?: 0
  if (r.profileNames.size > 1 && r.kind != Kind.QUICK_BLOCK) {
    // Each profile may block it for its own reason: name them all, not the first one's.
    val names = profileNames(context, r.profileNames)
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
    Kind.LISTED_SITE -> context.getString(R.string.reason_listed_site, p)
    Kind.NOT_IN_ALLOWED_SITES -> context.getString(R.string.reason_not_allowed_site, p)
    Kind.UNSUPPORTED_BROWSER -> context.getString(R.string.reason_unsupported_browser, p)
    Kind.SHORTS -> context.getString(R.string.reason_shorts, p)
    Kind.YOUTUBE_SUBSCRIPTIONS -> context.getString(R.string.reason_youtube_subscriptions, p)
    Kind.REELS -> context.getString(R.string.reason_reels, p)
    Kind.WHATSAPP_UPDATES -> context.getString(R.string.reason_whatsapp_updates, p)
    Kind.WHATSAPP_COMMUNITIES -> context.getString(R.string.reason_whatsapp_communities, p)
  }
}
