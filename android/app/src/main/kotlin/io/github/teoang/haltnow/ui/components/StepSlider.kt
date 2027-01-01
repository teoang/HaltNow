package io.github.teoang.haltnow.ui.components

import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.Slider
import androidx.compose.material3.rememberSliderState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.teoang.haltnow.R
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import androidx.compose.ui.res.painterResource
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.ui.text.style.TextAlign

/** The value a [StepSlider] changes. */
@Composable
fun BigValue(text: String) = Text(
  text,
  style = MaterialTheme.typography.displayMedium,
  color = MaterialTheme.colorScheme.primary,
  textAlign = TextAlign.Center,
  modifier = Modifier.fillMaxWidth(),
)

/**
 * A slider over whole numbers in steps of [step], with − and + to move one step at a time;
 * each step has its light tick (#37). [showSteps] draws a mark for every value.
 */
@OptIn(ExperimentalMaterial3Api::class)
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
  val steps = if (showSteps) (range.last - range.first) / step - 1 else 0
  val state = rememberSliderState(
    value = value.toFloat(),
    steps = steps,
    trackRange = range.first.toFloat()..range.last.toFloat(),
  )
  state.value = value.toFloat()
  Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
    StepButton(AppIcons.Remove, stringResource(R.string.decrease), value > range.first) { set((value - 1).floorDiv(step) * step) }
    Slider(
      state = state,
      onValueChange = { set((it / step).roundToInt() * step) },
      modifier = Modifier.weight(1f),
    )
    StepButton(AppIcons.Add, stringResource(R.string.increase), value < range.last) { set((value.floorDiv(step) + 1) * step) }
  }
}

/** − or + beside a value: one step a tap, and one after the other while held. */
@Composable
fun StepButton(icon: Int, description: String, enabled: Boolean = true, onClick: () -> Unit) {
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
    Icon(painterResource(icon), description)
  }
}

private const val HOLD_MS = 450L
private const val HOLD_STEP_MS = 90L
