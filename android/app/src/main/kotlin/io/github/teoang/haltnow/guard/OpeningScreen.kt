package io.github.teoang.haltnow.guard

import android.icu.text.MessageFormat
import android.view.HapticFeedbackConstants
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.teoang.haltnow.R
import io.github.teoang.haltnow.core.Mascot
import io.github.teoang.haltnow.core.Opening
import io.github.teoang.haltnow.core.Openings
import io.github.teoang.haltnow.core.ThemeMode
import io.github.teoang.haltnow.ui.components.BigButton
import io.github.teoang.haltnow.ui.components.Breath
import io.github.teoang.haltnow.ui.components.Format
import io.github.teoang.haltnow.ui.components.LocalHaptics
import io.github.teoang.haltnow.ui.components.Mood
import io.github.teoang.haltnow.ui.components.segmentTick
import io.github.teoang.haltnow.ui.theme.HaltNowTheme
import io.github.teoang.haltnow.ui.theme.LocalHaltColors
import java.util.Locale
import kotlin.math.PI
import kotlin.math.ceil
import kotlin.math.cos

private const val MINUTE_MS = 60_000L
private const val ORDINAL = "{0, selectordinal, one {#st} two {#nd} few {#rd} other {#th}}"

/** One breath: in for the first [INHALE] of it, then out. */
private const val BREATH_SECONDS = 5f
private const val INHALE = 0.44f

/** How full the lungs are, 0 to 1, [seconds] after starting to breathe in. */
private fun air(seconds: Float): Float {
  val f = seconds / BREATH_SECONDS % 1f
  return (if (f < INHALE) 0.5 - 0.5 * cos(PI * f / INHALE) else 0.5 + 0.5 * cos(PI * (f - INHALE) / (1 - INHALE))).toFloat()
}

/**
 * Before a limited app opens: the mascot wakes up while the seconds of `Pause before opening` go by,
 * then `Ask how long`. It covers the whole screen like a banner. In [splitScreen] nothing goes by:
 * the other half could be used meanwhile.
 */
@Composable
fun OpeningScreen(
  app: String,
  opening: Opening,
  times: Int,
  /** With the minutes chosen, null if they weren't asked. */
  onOpen: (Int?) -> Unit,
  onRefuse: () -> Unit,
  splitScreen: Boolean = false,
  theme: ThemeMode = ThemeMode.SYSTEM,
  mascot: Mascot = Mascot.BLOB,
  onColor: (Int) -> Unit = {},
) {
  HaltNowTheme(theme) {
    val halt = LocalHaltColors.current
    val color = halt.banner.toArgb()
    SideEffect { onColor(color) }
    Surface(
      color = halt.banner,
      contentColor = halt.onBanner,
      modifier = Modifier.fillMaxSize().clickable(remember { MutableInteractionSource() }, indication = null) {},
    ) {
      val total = opening.pauseSeconds.toFloat()
      var seconds by remember { mutableFloatStateOf(0f) }
      var still by remember { mutableStateOf(false) }
      var refused by remember { mutableStateOf(false) }
      val haptic = LocalHaptics.current
      val tick = segmentTick()
      LaunchedEffect(splitScreen) {
        if (splitScreen) return@LaunchedEffect
        // With Android's animations off only the seconds change.
        still = coroutineContext[MotionDurationScale]?.scaleFactor == 0f
        val start = withFrameMillis { it }
        while (true) {
          val before = seconds
          withFrameMillis { seconds = (it - start) / 1_000f }
          if (!refused && before < total) {
            if (seconds >= total) haptic(HapticFeedbackConstants.CONFIRM)
            else if (seconds.toInt() > before.toInt()) haptic(HapticFeedbackConstants.CLOCK_TICK)
          }
        }
      }
      val done by remember { derivedStateOf { !splitScreen && seconds >= total } }
      val left by remember { derivedStateOf { ceil(total - seconds).toInt().coerceAtLeast(1) } }
      val breathingIn by remember { derivedStateOf { seconds / BREATH_SECONDS % 1f < INHALE } }
      val breath = remember {
        Breath(
          awake = {
            when {
              splitScreen -> 0f
              total == 0f || seconds >= total -> 1f
              still -> 0f
              else -> (seconds / total).let { it * it * (3 - 2 * it) }
            }
          },
          air = { if (still || splitScreen) 0f else air(seconds) },
        )
      }
      val context = LocalContext.current
      val asks = opening.choices.isNotEmpty()
      val block = opening.breakMinutes
      BannerLayout(
        mascot = mascot,
        mood = if (refused) Mood.HAPPY else Mood.CALM,
        title = when {
          refused -> stringResource(R.string.opening_refused)
          splitScreen -> stringResource(R.string.opening_split, app)
          !done -> stringResource(if (breathingIn) R.string.opening_in else R.string.opening_out)
          asks -> stringResource(R.string.opening_how_long)
          else -> stringResource(R.string.opening_awake)
        },
        text = when {
          refused -> stringResource(R.string.opening_refused_text, app)
          splitScreen -> stringResource(R.string.opening_split_text)
          !done -> stringResource(R.string.opening_seconds, left)
          asks && block == Openings.UNTIL_TOMORROW -> stringResource(R.string.opening_then_tomorrow, app)
          asks && block != null -> stringResource(R.string.opening_then, app, Format.duration(context, block * MINUTE_MS))
          else -> opening.leftMs?.let { stringResource(R.string.opening_left, Format.duration(context, it.coerceAtLeast(MINUTE_MS))) }
            ?: stringResource(R.string.opening_still, app)
        },
        breath = breath.takeIf { !refused },
        extra = {
          if (times > 1 && !refused) {
            val ordinal = remember(times) { MessageFormat(ORDINAL, Locale.ENGLISH).format(arrayOf(times)) }
            Surface(color = halt.onBanner, contentColor = halt.banner, shape = CircleShape) {
              Box(Modifier.heightIn(min = 42.dp).padding(horizontal = 18.dp), contentAlignment = Alignment.Center) {
                Text(stringResource(R.string.opening_times, ordinal), style = MaterialTheme.typography.titleMedium)
              }
            }
          }
        },
      ) {
        val width = Modifier.widthIn(max = 480.dp).fillMaxWidth()
        val ready = done && !refused
        BigButton(
          stringResource(R.string.opening_not_now),
          {
            if (!refused) {
              refused = true
              haptic(HapticFeedbackConstants.CONFIRM)
              onRefuse()
            }
          },
          Modifier.widthIn(max = 480.dp).heightIn(min = 62.dp),
        )
        AnimatedVisibility(
          visible = ready,
          enter = fadeIn() + expandVertically(),
          exit = fadeOut() + shrinkVertically(),
        ) {
          if (asks) {
            val choices = opening.choices.map { Format.duration(context, it * MINUTE_MS) to it }
            if (LocalDensity.current.fontScale > 1.3f) {
              Column(width, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                choices.forEach { (label, minutes) -> Choice(label, ready, width) { tick(); onOpen(minutes) } }
              }
            } else {
              Row(width, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                choices.forEach { (label, minutes) -> Choice(label, ready, Modifier.weight(1f)) { tick(); onOpen(minutes) } }
              }
            }
          } else {
            TextButton(
              onClick = { onOpen(null) },
              enabled = ready,
              modifier = Modifier.widthIn(max = 480.dp).heightIn(min = 48.dp),
            ) {
              Text(
                stringResource(R.string.opening_open, app),
                style = MaterialTheme.typography.labelLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
              )
            }
          }
        }
      }
    }
  }
}

@Composable
private fun Choice(label: String, enabled: Boolean, modifier: Modifier, onClick: () -> Unit) {
  FilledTonalButton(onClick, modifier.heightIn(min = 48.dp), enabled = enabled) {
    Text(label, style = MaterialTheme.typography.titleMedium, maxLines = 1)
  }
}
