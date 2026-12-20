package io.github.teoang.haltnow.guard

import android.content.Context
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import io.github.teoang.haltnow.R
import io.github.teoang.haltnow.core.BlockReason
import io.github.teoang.haltnow.core.BlockReason.Kind
import io.github.teoang.haltnow.core.ThemeMode
import io.github.teoang.haltnow.ui.components.Format
import io.github.teoang.haltnow.ui.components.Hal
import io.github.teoang.haltnow.ui.components.HalMood
import io.github.teoang.haltnow.ui.theme.HaltNowTheme
import kotlinx.coroutines.delay

/** Near black, darker than the dark theme's surface. */
private val BANNER_BACKGROUND = Color(0xFF0B0B0D)

/** Seconds before a banner with an OK button confirms itself (#74). */
const val BANNER_AUTO_CONFIRM_SECONDS = 5

/** Emergency Mode button state shown in the "X is blocked" banner when enabled (#77). */
data class EmergencyBannerAction(
  val durationSeconds: Int,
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
 * The full-screen banner: it covers the whole screen and explains why. It never needs
 * to protect anything by itself: whatever was behind it is already closed. Always dark, whatever
 * the app's theme: a block should feel like the screen went off, not like another app.
 */
@Composable
fun BannerScreen(
  banner: Banner,
  onClose: () -> Unit,
  onOpenProfile: (String) -> Unit,
  autoConfirmSeconds: Int = BANNER_AUTO_CONFIRM_SECONDS,
  emergency: EmergencyBannerAction? = null,
  onOpenApp: () -> Unit = {},
) {
  HaltNowTheme(ThemeMode.DARK) {
    Surface(
      color = BANNER_BACKGROUND,
      contentColor = MaterialTheme.colorScheme.onSurface,
      modifier = Modifier
        .fillMaxSize()
        // Swallow every touch: nothing behind the banner can be used.
        .clickable(remember { MutableInteractionSource() }, indication = null) {},
    ) {
      Box(Modifier.fillMaxSize().safeDrawingPadding(), contentAlignment = Alignment.TopCenter) {
        Column(
          Modifier.widthIn(max = 480.dp).fillMaxSize().padding(horizontal = 24.dp, vertical = 24.dp),
          horizontalAlignment = Alignment.CenterHorizontally,
        ) {
          when (banner) {
            is Banner.Blocked -> Blocked(banner, onClose, onOpenProfile, onOpenApp, autoConfirmSeconds, emergency)
            Banner.Protected -> Protected(onClose, autoConfirmSeconds)
          }
        }
      }
    }
  }
}

/** Hal and the message, centered in the space above the buttons. */
@Composable
private fun ColumnScope.Message(mood: HalMood, title: String, text: String, extra: @Composable ColumnScope.() -> Unit = {}) {
  Column(
    Modifier.weight(1f).fillMaxWidth(),
    horizontalAlignment = Alignment.CenterHorizontally,
    verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
  ) {
    Hal(mood, size = 160.dp)
    Text(title, style = MaterialTheme.typography.headlineMedium, textAlign = TextAlign.Center)
    Text(
      text,
      style = MaterialTheme.typography.bodyLarge,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
      textAlign = TextAlign.Center,
    )
    extra()
  }
}

/** OK button with a countdown that auto-confirms when it reaches zero (#74). */
@Composable
private fun AutoConfirmOkButton(key: Any, seconds: Int, onClose: () -> Unit) {
  var remaining by remember(key, seconds) { mutableIntStateOf(seconds) }
  val close by rememberUpdatedState(onClose)
  LaunchedEffect(key, seconds) {
    if (seconds <= 0) return@LaunchedEffect
    var left = seconds
    remaining = left
    while (left > 0) {
      delay(1_000L)
      left--
      remaining = left
    }
    close()
  }
  Button(onClick = onClose, modifier = Modifier.fillMaxWidth().height(52.dp)) {
    Text(
      if (remaining > 0) stringResource(R.string.banner_ok_countdown, remaining)
      else stringResource(R.string.banner_ok),
    )
  }
}

@Composable
private fun ColumnScope.Blocked(
  b: Banner.Blocked,
  onClose: () -> Unit,
  onOpenProfile: (String) -> Unit,
  onOpenApp: () -> Unit,
  autoConfirmSeconds: Int,
  emergency: EmergencyBannerAction?,
) {
  val context = LocalContext.current
  Message(HalMood.WAITING, stringResource(R.string.banner_blocked_title, b.what), reasonText(context, b.reason)) {
    b.reason.until?.let {
      Text(
        stringResource(R.string.banner_until, Format.dateTime(context, it)),
        style = MaterialTheme.typography.titleMedium,
        color = MaterialTheme.colorScheme.primary,
      )
    }
    if (b.pinned) {
      Text(
        stringResource(R.string.banner_pinned_hint),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = TextAlign.Center,
      )
    }
  }
  if (b.pinned) return
  Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
    AutoConfirmOkButton(b, autoConfirmSeconds, onClose)
    emergency?.let { em ->
      val coolingDown = em.cooldownLeftMs > 0L
      Button(
        onClick = em.onActivate,
        enabled = !coolingDown,
        colors = ButtonDefaults.buttonColors(
          containerColor = MaterialTheme.colorScheme.error,
          contentColor = MaterialTheme.colorScheme.onError,
          disabledContainerColor = MaterialTheme.colorScheme.error.copy(alpha = 0.25f),
          disabledContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
        ),
        modifier = Modifier.fillMaxWidth().height(52.dp),
      ) {
        Text(
          if (coolingDown) stringResource(R.string.banner_emergency_cooldown, Format.duration(context, em.cooldownLeftMs))
          else stringResource(R.string.banner_emergency, em.durationSeconds),
        )
      }
    }
    if (b.reason.profileNames.size > 1) {
      // Several profiles: the app, where all of them are.
      TextButton(onClick = onOpenApp) { Text(stringResource(R.string.banner_open_app)) }
    } else {
      b.reason.profileId?.let { id ->
        TextButton(onClick = { onOpenProfile(id) }) {
          Text(stringResource(R.string.banner_open_profile, b.reason.profileName.orEmpty()))
        }
      }
    }
  }
}

@Composable
private fun ColumnScope.Protected(onClose: () -> Unit, autoConfirmSeconds: Int) {
  Message(HalMood.NEUTRAL, stringResource(R.string.banner_protected_title), stringResource(R.string.banner_protected_text))
  AutoConfirmOkButton(Banner.Protected, autoConfirmSeconds, onClose)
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
