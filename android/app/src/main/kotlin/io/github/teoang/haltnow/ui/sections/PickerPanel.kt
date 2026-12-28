@file:OptIn(UsersOwn::class)

package io.github.teoang.haltnow.ui.sections

import android.view.HapticFeedbackConstants
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.teoang.haltnow.R
import io.github.teoang.haltnow.core.ThemeMode
import io.github.teoang.haltnow.core.UsersOwn
import io.github.teoang.haltnow.core.sections.PageSign
import io.github.teoang.haltnow.guard.sections.SectionPicker
import io.github.teoang.haltnow.guard.sections.SectionPicker.Stage
import io.github.teoang.haltnow.ui.components.CardShape
import io.github.teoang.haltnow.ui.components.LocalHaptics
import io.github.teoang.haltnow.ui.components.rememberToggleWithHaptic
import io.github.teoang.haltnow.ui.components.segmentTick
import io.github.teoang.haltnow.ui.components.stepTick
import io.github.teoang.haltnow.ui.theme.HaltNowTheme
import io.github.teoang.haltnow.ui.theme.LocalHaltColors

/** The panel of [SectionPicker], over the app. As low as it can be: the app is what matters. */
@Composable
fun PickerPanel(theme: ThemeMode, stage: Stage, onTop: Boolean, actions: SectionPicker.Actions) = HaltNowTheme(theme) {
  val halt = LocalHaltColors.current
  val tick = segmentTick()
  val haptic = LocalHaptics.current
  Surface(
    shape = CardShape,
    color = MaterialTheme.colorScheme.surface,
    border = if (halt.dark) BorderStroke(1.dp, halt.floatingBarLine) else null,
    shadowElevation = 6.dp,
    modifier = Modifier.fillMaxWidth().padding(8.dp),
  ) {
    Column(Modifier.padding(start = 20.dp, end = 12.dp, top = 8.dp, bottom = 14.dp)) {
      Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        BetaBadge()
        // Whatever is under it can be chosen too, once it's out of the way.
        TextButton({ tick(); actions.move() }, Modifier.padding(start = 4.dp)) {
          Text(stringResource(if (onTop) R.string.picker_move_down else R.string.picker_move_up))
        }
        TextButton(actions::cancel, Modifier.weight(1f)) {
          Text(stringResource(if (stage is Stage.Testing) R.string.close else R.string.cancel), Modifier.fillMaxWidth(), textAlign = TextAlign.End)
        }
      }
      when (stage) {
        is Stage.Browse -> Browse(stage, actions)
        Stage.Reading -> LinearProgressIndicator(Modifier.fillMaxWidth().padding(vertical = 24.dp, horizontal = 8.dp))
        is Stage.Choose -> Choose(stage, actions)
        is Stage.Found -> Found(stage, actions)
        is Stage.Testing -> {
          Say(stringResource(R.string.picker_testing))
          Two(
            R.string.remove,
            { haptic(HapticFeedbackConstants.CONFIRM); actions.keep(false) },
            R.string.picker_keep,
            { haptic(HapticFeedbackConstants.CONFIRM); actions.keep(true) },
          )
        }
      }
    }
  }
}

@Composable
private fun Browse(stage: Stage.Browse, actions: SectionPicker.Actions) {
  val tick = segmentTick()
  stage.problem?.let { Say(stringResource(it), isProblem = true) }
  Say(
    stringResource(
      when (stage.step) {
        Stage.Step.VIEW -> R.string.picker_open_view
        Stage.Step.PAGE -> R.string.picker_open_page
        Stage.Step.PAGE_TO_KEEP -> R.string.picker_open_keep
      },
    ),
  )
  PanelButton(
    text = stringResource(
      when (stage.step) {
        Stage.Step.VIEW -> R.string.picker_choose
        Stage.Step.PAGE -> R.string.picker_hide_page
        Stage.Step.PAGE_TO_KEEP -> R.string.picker_keep_page
      },
    ),
    onClick = { tick(); actions.read() },
    modifier = Modifier.fillMaxWidth().padding(end = 8.dp),
  )
}

@Composable
private fun Choose(stage: Stage.Choose, actions: SectionPicker.Actions) {
  val step = stepTick()
  val toggleAll = rememberToggleWithHaptic(actions::all)
  Say(stringResource(if (stage.views == null) R.string.picker_tap else R.string.picker_red))
  if (stage.views == null) {
    PanelButton(
      text = stringResource(R.string.back),
      onClick = actions::back,
      primary = false,
      modifier = Modifier.fillMaxWidth().padding(end = 8.dp),
    )
    return
  }
  Row(Modifier.fillMaxWidth().padding(end = 8.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
    TextButton({ step(); actions.size(-1) }, enabled = stage.canBeSmaller) { Text(stringResource(R.string.picker_smaller)) }
    TextButton({ step(); actions.size(1) }, enabled = stage.canBeLarger) { Text(stringResource(R.string.picker_larger)) }
    Row(
      Modifier.weight(1f).toggleable(stage.all, role = Role.Switch, onValueChange = toggleAll),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
    ) {
      Text(stringResource(R.string.picker_all), Modifier.weight(1f, fill = false), style = MaterialTheme.typography.labelLarge)
      Switch(stage.all, null)
    }
  }
  Save(actions)
}

@Composable
private fun Found(stage: Stage.Found, actions: SectionPicker.Actions) {
  val step = stepTick()
  val sign = stage.sign
  Say(
    stringResource(
      when (sign.kind) {
        PageSign.Kind.SELECTED -> R.string.picker_by_selected
        PageSign.Kind.TITLE, PageSign.Kind.LABEL -> R.string.picker_by_text
        PageSign.Kind.ID -> R.string.picker_by_id
      },
      sign.value.substringAfterLast('/'),
    ),
  )
  if (stage.signs.size > 1) {
    TextButton({ step(); actions.nextSign() }) { Text(stringResource(R.string.picker_change, stage.at + 1, stage.signs.size)) }
  }
  Save(actions)
}

@Composable
private fun Save(actions: SectionPicker.Actions) {
  val haptic = LocalHaptics.current
  Two(
    R.string.picker_test,
    { haptic(HapticFeedbackConstants.CONFIRM); actions.save(isTest = true) },
    R.string.picker_hide,
    { haptic(HapticFeedbackConstants.CONFIRM); actions.save(isTest = false) },
  )
}

@Composable
private fun Two(first: Int, onFirst: () -> Unit, second: Int, onSecond: () -> Unit) {
  Row(
    Modifier.fillMaxWidth().padding(end = 8.dp).height(IntrinsicSize.Min),
    horizontalArrangement = Arrangement.spacedBy(6.dp),
  ) {
    PanelButton(stringResource(first), onFirst, primary = false, modifier = Modifier.weight(1f).fillMaxHeight())
    PanelButton(stringResource(second), onSecond, primary = true, modifier = Modifier.weight(1f).fillMaxHeight())
  }
}

@Composable
private fun PanelButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, primary: Boolean = true) {
  val colors = if (primary) ButtonDefaults.buttonColors()
  else ButtonDefaults.buttonColors(LocalHaltColors.current.card, MaterialTheme.colorScheme.onSurface)
  Button(onClick = onClick, colors = colors, modifier = modifier.heightIn(min = 48.dp)) {
    Text(text, style = MaterialTheme.typography.titleSmall, textAlign = TextAlign.Center)
  }
}

@Composable
private fun Say(text: String, isProblem: Boolean = false) = Text(
  text,
  style = MaterialTheme.typography.bodyMedium,
  color = if (isProblem) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
  maxLines = 4,
  overflow = TextOverflow.Ellipsis,
  modifier = Modifier.padding(end = 8.dp, bottom = 8.dp),
)

/** Next to what can still go wrong. */
@Composable
fun BetaBadge(modifier: Modifier = Modifier) {
  val tone = LocalHaltColors.current.icons.soft
  Surface(
    color = tone.background,
    contentColor = tone.content,
    shape = CircleShape,
    modifier = modifier,
  ) { Text(stringResource(R.string.beta), style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)) }
}
