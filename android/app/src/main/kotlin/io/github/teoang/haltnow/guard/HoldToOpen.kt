package io.github.teoang.haltnow.guard

import android.view.HapticFeedbackConstants
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.LayoutDirection
import io.github.teoang.haltnow.ui.components.LocalHaptics
import kotlinx.coroutines.delay

/** How long a [HoldButton] must be held. */
internal const val HOLD_MS = 5_000L
/** Let go, it fills again this much faster than it emptied. */
private const val BACK_SPEED = 12
/** Shorter than this was a tap: the button says to hold it. */
private const val TAP_MS = 400L
private const val HINT_MS = 2_000L

/** A button that works only when held for [HOLD_MS], too long to be a habit. */
@Stable
internal class HoldState {
  var isHeld by mutableStateOf(false)
    private set
  /** 0 to 1: how much of the button is empty. Read only while drawing. */
  var progress by mutableFloatStateOf(0f)
  /** Counts the taps that were too short. */
  var taps by mutableIntStateOf(0)
    private set

  fun press() { isHeld = true }

  fun release() {
    if (!isHeld) return
    isHeld = false
    if (progress * HOLD_MS < TAP_MS) taps++
  }

  fun tap() { taps++ }
}

/** [onHeld] runs once, when it was held long enough. The time is the real one, also with Android's animations off. */
@Composable
internal fun rememberHold(onHeld: () -> Unit): HoldState {
  val state = remember { HoldState() }
  val haptic = LocalHaptics.current
  val held by rememberUpdatedState(onHeld)
  LaunchedEffect(state.isHeld) {
    var last = withFrameMillis { it }
    var sinceTick = 0L
    while (if (state.isHeld) state.progress < 1f else state.progress > 0f) {
      val now = withFrameMillis { it }
      val step = now - last
      last = now
      if (!state.isHeld) {
        state.progress = (state.progress - step * BACK_SPEED / HOLD_MS.toFloat()).coerceAtLeast(0f)
        continue
      }
      state.progress = (state.progress + step / HOLD_MS.toFloat()).coerceAtMost(1f)
      // Closer and closer.
      sinceTick += step
      if (sinceTick >= 450 - 350 * state.progress) {
        sinceTick = 0
        haptic(HapticFeedbackConstants.CLOCK_TICK)
      }
    }
    if (state.isHeld) held()
  }
  return state
}

/** Whether the last tap was too short, for a moment. */
@Composable
internal fun HoldState.showsHint(): Boolean {
  var shown by remember { mutableStateOf(false) }
  LaunchedEffect(taps) {
    if (taps == 0) return@LaunchedEffect
    shown = true
    delay(HINT_MS)
    shown = false
  }
  return shown
}

/** Only lifting the finger lets go: it may move, and the sheet below never scrolls instead. */
internal fun Modifier.holdable(state: HoldState): Modifier = this
  .semantics(mergeDescendants = true) {
    role = Role.Button
    onClick { state.tap(); true }
  }
  .pointerInput(state) {
    awaitEachGesture {
      val down = awaitFirstDown()
      down.consume()
      state.press()
      try {
        do {
          val event = awaitPointerEvent()
          event.changes.forEach { it.consume() }
        } while (event.changes.any { it.id == down.id && it.pressed })
      } finally {
        state.release()
      }
    }
  }

/**
 * A pill that is held, not tapped. Held, it empties of its [color] until it looks as it does when
 * not [enabled]: all in the [empty] one.
 */
@Composable
internal fun HoldButton(
  hold: HoldState,
  color: Color,
  contentColor: Color,
  modifier: Modifier = Modifier,
  enabled: Boolean = true,
  empty: Color = MaterialTheme.colorScheme.surfaceContainerHighest,
  content: @Composable () -> Unit,
) {
  Surface(
    shape = ButtonDefaults.shape,
    color = empty,
    contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
    modifier = modifier
      .then(if (enabled) Modifier.holdable(hold) else Modifier.semantics(mergeDescendants = true) { role = Role.Button; disabled() }),
  ) {
    Box(contentAlignment = Alignment.Center, propagateMinConstraints = true) {
      content()
      if (enabled) {
        // The same words in both colors, each on its own part of the button.
        Surface(
          color = color,
          contentColor = contentColor,
          modifier = Modifier.matchParentSize().empties(hold).clearAndSetSemantics {},
        ) { content() }
      }
    }
  }
}

/** What is left of the full button while it is held: it empties toward its start. */
internal fun Modifier.empties(state: HoldState): Modifier = drawWithContent {
  val left = size.width * (1f - state.progress)
  val rtl = layoutDirection == LayoutDirection.Rtl
  clipRect(left = if (rtl) size.width - left else 0f, right = if (rtl) size.width else left) {
    this@drawWithContent.drawContent()
  }
}
