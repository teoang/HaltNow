package io.github.teoang.haltnow.guard

import android.content.Context
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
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

/** What the overlay shows: a blocked app or website, or a protected system screen. */
sealed interface Banner {
  /** [pinned]: the app is pinned to the screen, so it stays behind the banner until unpinned. */
  data class Blocked(val what: String, val reason: BlockReason, val pinned: Boolean = false) : Banner
  data object Protected : Banner
}

/**
 * The full-screen banner (SPEC §6): see-through, so it's clear where you are, and it explains
 * why. It never needs to protect anything by itself: whatever was behind it is already closed.
 */
@Composable
fun BannerScreen(banner: Banner, theme: ThemeMode, onClose: () -> Unit, onOpenProfile: (String) -> Unit) {
  HaltNowTheme(theme) {
    Box(
      Modifier
        .fillMaxSize()
        // The dim scrim is the overlay window's own background (OverlayHost), drawn before this.
        // Swallow every touch: nothing behind the banner can be used.
        .clickable(remember { MutableInteractionSource() }, indication = null) {}
        .safeDrawingPadding(),
      contentAlignment = Alignment.Center,
    ) {
      Surface(
        shape = RoundedCornerShape(32.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.94f),
        modifier = Modifier.padding(24.dp).widthIn(max = 420.dp).fillMaxWidth(),
      ) {
        Column(
          Modifier.padding(horizontal = 24.dp, vertical = 28.dp),
          horizontalAlignment = Alignment.CenterHorizontally,
          verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
          when (banner) {
            is Banner.Blocked -> Blocked(banner, onClose, onOpenProfile)
            Banner.Protected -> Protected(onClose)
          }
        }
      }
    }
  }
}

@Composable
private fun Blocked(b: Banner.Blocked, onClose: () -> Unit, onOpenProfile: (String) -> Unit) {
  val context = LocalContext.current
  Hal(HalMood.WAITING, size = 112.dp)
  Text(
    stringResource(R.string.banner_blocked_title, b.what),
    style = MaterialTheme.typography.headlineSmall,
    textAlign = TextAlign.Center,
  )
  Text(
    reasonText(context, b.reason),
    style = MaterialTheme.typography.bodyLarge,
    color = MaterialTheme.colorScheme.onSurfaceVariant,
    textAlign = TextAlign.Center,
  )
  b.reason.until?.let {
    Text(
      stringResource(R.string.banner_until, Format.dateTime(context, it)),
      style = MaterialTheme.typography.labelLarge,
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
    return
  }
  Spacer(Modifier.height(4.dp))
  Button(onClick = onClose, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.banner_ok)) }
  b.reason.profileId?.let { id ->
    TextButton(onClick = { onOpenProfile(id) }) {
      Text(stringResource(R.string.banner_open_profile, b.reason.profileName.orEmpty()))
    }
  }
}

@Composable
private fun Protected(onClose: () -> Unit) {
  Hal(HalMood.NEUTRAL, size = 112.dp)
  Text(
    stringResource(R.string.banner_protected_title),
    style = MaterialTheme.typography.headlineSmall,
    textAlign = TextAlign.Center,
  )
  Text(
    stringResource(R.string.banner_protected_text),
    style = MaterialTheme.typography.bodyLarge,
    color = MaterialTheme.colorScheme.onSurfaceVariant,
    textAlign = TextAlign.Center,
  )
  Spacer(Modifier.height(4.dp))
  Button(onClick = onClose, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.banner_ok)) }
}

fun reasonText(context: Context, r: BlockReason): String {
  val p = r.profileName.orEmpty()
  val amount = r.limit?.amount ?: 0
  return when (r.kind) {
    Kind.QUICK_BLOCK -> context.getString(R.string.reason_quick_block)
    Kind.LISTED_APP -> context.getString(R.string.reason_listed_app, p)
    Kind.NOT_IN_ALLOWED_APPS -> context.getString(R.string.reason_not_allowed_app, p)
    Kind.NEW_APP -> context.getString(R.string.reason_new_app, p)
    Kind.LIMIT_APP_TIME -> context.getString(R.string.reason_limit_time, Format.duration(context, amount * 60_000L), p)
    Kind.LIMIT_APP_OPENS -> context.resources.getQuantityString(R.plurals.reason_limit_opens, amount, amount, p)
    Kind.LIMIT_TOTAL_TIME -> context.getString(R.string.reason_limit_total, Format.duration(context, amount * 60_000L), p)
    Kind.LISTED_SITE -> context.getString(R.string.reason_listed_site, p)
    Kind.NOT_IN_ALLOWED_SITES -> context.getString(R.string.reason_not_allowed_site, p)
    Kind.UNSUPPORTED_BROWSER -> context.getString(R.string.reason_unsupported_browser, p)
    Kind.SHORTS -> context.getString(R.string.reason_shorts, p)
    Kind.REELS -> context.getString(R.string.reason_reels, p)
  }
}
