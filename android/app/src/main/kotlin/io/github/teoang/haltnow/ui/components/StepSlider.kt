package io.github.teoang.haltnow.ui.components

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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.teoang.haltnow.R
import kotlin.math.roundToInt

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

/** − or + beside a value. */
@Composable
fun StepButton(icon: ImageVector, description: String, enabled: Boolean = true, onClick: () -> Unit) {
  FilledTonalIconButton(onClick = onClick, enabled = enabled, shape = FieldShape, modifier = Modifier.size(48.dp)) {
    Icon(icon, description)
  }
}
