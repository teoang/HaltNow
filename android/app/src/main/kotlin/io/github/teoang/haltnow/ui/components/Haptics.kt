package io.github.teoang.haltnow.ui.components

import android.view.HapticFeedbackConstants
import androidx.compose.material3.DatePickerState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.TimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.staticCompositionLocalOf
import kotlinx.coroutines.flow.drop

/**
 * Asks for a touch vibration (#37), a [HapticFeedbackConstants] value. The app plays at most one
 * per frame, the one that matters most: a switch that turns a profile on asks for TOGGLE_ON,
 * the change it submits for CONFIRM, and only CONFIRM is felt. All of them follow the phone's
 * touch vibration setting.
 */
val LocalHaptics = staticCompositionLocalOf<(Int) -> Unit> { {} }

/** The tick of picking another segment or option, like the tabs of the navigation bar. */
@Composable
fun segmentTick(): () -> Unit {
  val haptic = LocalHaptics.current
  return { haptic(HapticFeedbackConstants.SEGMENT_TICK) }
}

/** The light tick of each step of a slider; call it only when the value really changes. */
@Composable
fun stepTick(): () -> Unit {
  val haptic = LocalHaptics.current
  return { haptic(HapticFeedbackConstants.SEGMENT_FREQUENT_TICK) }
}

/**
 * The system clock's tick at each hour or minute the hand of [state] moves to: Material 3's
 * time picker doesn't vibrate on its own.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TimePickerTicks(state: TimePickerState) {
  val haptic = LocalHaptics.current
  LaunchedEffect(state) {
    snapshotFlow { state.hour * 60 + state.minute }.drop(1).collect { haptic(HapticFeedbackConstants.CLOCK_TICK) }
  }
}

/** A light tick when picking another day in a Material 3 date picker, which doesn't vibrate on its own. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DatePickerTicks(state: DatePickerState) {
  val haptic = LocalHaptics.current
  LaunchedEffect(state) {
    snapshotFlow { state.selectedDateMillis }.drop(1).collect {
      if (it != null) haptic(HapticFeedbackConstants.SEGMENT_TICK)
    }
  }
}

/** The vibration to play when several are asked for in the same frame. */
internal fun strongestHaptic(first: Int, second: Int): Int =
  if (hapticRank(second) > hapticRank(first)) second else first

/**
 * What the user must feel first: a refusal, then a change left waiting for the Time Delay
 * (the switch didn't move), then a confirmation, then the plain touch feedback.
 */
private fun hapticRank(feedback: Int): Int = when (feedback) {
  HapticFeedbackConstants.REJECT -> 5
  HapticFeedbackConstants.CLOCK_TICK -> 4
  HapticFeedbackConstants.CONFIRM -> 3
  HapticFeedbackConstants.TOGGLE_ON, HapticFeedbackConstants.TOGGLE_OFF -> 2
  else -> 1
}
