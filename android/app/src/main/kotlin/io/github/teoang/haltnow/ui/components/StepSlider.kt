package io.github.teoang.haltnow.ui.components

import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.Slider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.teoang.haltnow.R
import kotlin.math.roundToInt
import kotlinx.coroutines.delay

/**
 * A slider over whole numbers in steps of [step], with − and + to move one step at a time;
 * each step has its light tick (#37). [showSteps] draws a mark for every value.
 */
@Composable
fun StepSlider(
  value: Int,
  range: IntRange,
  modifier: Modifier = Modifier,
  step: Int = 1,
  showSteps: Boolean = false,
  onChange: (Int) -> Unit,
) {
  val tick = stepTick()
  fun set(new: Int) {
    val v = new.coerceIn(range)
    if (v != value) {
      tick()
      onChange(v)
    }
  }
  Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
    StepButton(Icons.Rounded.Remove, stringResource(R.string.decrease), value > range.first) { set(value - step) }
    Slider(
      value = value.toFloat(),
      onValueChange = { set((it / step).roundToInt() * step) },
      valueRange = range.first.toFloat()..range.last.toFloat(),
      steps = if (showSteps) (range.last - range.first) / step - 1 else 0,
      modifier = Modifier.weight(1f),
    )
    StepButton(Icons.Rounded.Add, stringResource(R.string.increase), value < range.last) { set(value + step) }
  }
}

/** − or + beside a value: one step a tap, and one after the other while held. */
@Composable
fun StepButton(icon: ImageVector, description: String, enabled: Boolean = true, onClick: () -> Unit) {
  val interactions = remember { MutableInteractionSource() }
  val pressed by interactions.collectIsPressedAsState()
  val step by rememberUpdatedState(onClick)
  val canStep by rememberUpdatedState(enabled)
  var held by remember { mutableStateOf(false) }
  LaunchedEffect(pressed) {
    if (!pressed) return@LaunchedEffect
    held = false
    delay(HOLD_MS)
    while (canStep) {
      held = true
      step()
      delay(HOLD_STEP_MS)
    }
  }
  FilledTonalIconButton(
    // Letting go after holding isn't one more step.
    onClick = { if (!held) onClick() },
    enabled = enabled,
    shape = FieldShape,
    modifier = Modifier.size(48.dp),
    interactionSource = interactions,
  ) {
    Icon(icon, description)
  }
}

private const val HOLD_MS = 450L
private const val HOLD_STEP_MS = 90L
