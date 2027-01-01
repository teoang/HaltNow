package io.github.teoang.haltnow.ui.profile

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import io.github.teoang.haltnow.R
import io.github.teoang.haltnow.core.AppRule
import io.github.teoang.haltnow.core.Categories
import io.github.teoang.haltnow.core.DEFAULT_CHECK_IN_MINUTES
import io.github.teoang.haltnow.core.FieldKeys
import io.github.teoang.haltnow.core.MAX_CHECK_IN_MINUTES
import io.github.teoang.haltnow.core.MAX_OPEN_INSTEAD
import io.github.teoang.haltnow.core.MAX_REASON
import io.github.teoang.haltnow.core.MINUTE_MS
import io.github.teoang.haltnow.core.MIN_CHECK_IN_MINUTES
import io.github.teoang.haltnow.core.Profile
import io.github.teoang.haltnow.core.UsersOwn
import io.github.teoang.haltnow.core.YourReason
import io.github.teoang.haltnow.data.AppEntry
import io.github.teoang.haltnow.diagnostics.Shown
import io.github.teoang.haltnow.ui.components.AddRow
import io.github.teoang.haltnow.ui.components.BigValue
import io.github.teoang.haltnow.ui.components.EyeButton
import io.github.teoang.haltnow.ui.components.FieldShape
import io.github.teoang.haltnow.ui.components.Format
import io.github.teoang.haltnow.ui.components.Group
import io.github.teoang.haltnow.ui.components.GroupStatus
import io.github.teoang.haltnow.ui.components.HaltSheet
import io.github.teoang.haltnow.ui.components.RemovableAppRow
import io.github.teoang.haltnow.ui.components.SectionHeader
import io.github.teoang.haltnow.ui.components.SettingRow
import io.github.teoang.haltnow.ui.components.StepSlider
import io.github.teoang.haltnow.ui.components.haltFieldColors
import io.github.teoang.haltnow.ui.theme.LocalHaltColors

/** What a profile does besides blocking: `Your reason`, `Open instead` and `Check in`. */
@Composable
fun NudgesEditor(
  profile: Profile,
  apps: List<AppEntry>,
  alwaysAllowed: Set<String>,
  label: (String) -> String,
  onChange: (Profile) -> Unit,
  status: StatusSlot,
  modifier: Modifier = Modifier,
) {
  var picking by rememberSaveable { mutableStateOf(false) }
  var writing by rememberSaveable { mutableStateOf(false) }
  var timing by rememberSaveable { mutableStateOf(false) }
  val chosen = profile.openInstead
  fun isBlocked(pkg: String) = pkg !in alwaysAllowed && profile.ruleFor(pkg).access == AppRule.Access.BLOCKED
  Column(modifier) {
    SectionHeader(stringResource(R.string.your_reason))
    Group {
      val reason = Shown.reason(profile)
      if (reason == null) AddRow(stringResource(R.string.your_reason_add)) { writing = true }
      else SettingRow(reason, subtitle = stringResource(R.string.your_reason_desc), onClick = { writing = true })
      GroupStatus { status(FieldKeys.reason(profile.id)) }
    }
    SectionHeader(stringResource(R.string.open_instead))
    Group {
      chosen.forEach { pkg ->
        key(pkg) {
          RemovableAppRow(
            pkg = pkg,
            label = label(pkg),
            onRemove = { onChange(profile.copy(openInstead = chosen - pkg)) },
            subtitle = if (isBlocked(pkg)) stringResource(R.string.open_instead_blocked) else null,
          )
        }
      }
      if (chosen.size < MAX_OPEN_INSTEAD) {
        AddRow(stringResource(R.string.add_apps)) { if (apps.isNotEmpty()) picking = true }
      }
    }
    Text(
      stringResource(R.string.open_instead_footer),
      style = MaterialTheme.typography.bodyMedium,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
      modifier = Modifier.padding(horizontal = 32.dp, vertical = 16.dp),
    )
    SectionHeader(stringResource(R.string.check_in))
    Group {
      val minutes = profile.checkInMinutes
      if (minutes == null) AddRow(stringResource(R.string.check_in_add)) { timing = true }
      else SettingRow(
        stringResource(R.string.check_in_after, Format.duration(LocalContext.current, minutes * MINUTE_MS)),
        subtitle = stringResource(R.string.check_in_desc),
        onClick = { timing = true },
      )
      GroupStatus { status(FieldKeys.checkIn(profile.id)) }
    }
    Text(
      stringResource(R.string.check_in_footer),
      style = MaterialTheme.typography.bodyMedium,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
      modifier = Modifier.padding(horizontal = 32.dp, vertical = 16.dp),
    )
  }
  if (timing) CheckInSheet(profile, { onChange(profile.copy(checkInMinutes = it)) }, onDismiss = { timing = false })
  if (writing) ReasonSheet(profile, { onChange(profile.copy(reason = it)) }, onDismiss = { writing = false })
  if (picking) {
    AppPicker(
      mode = PickMode.SUGGEST,
      apps = apps,
      initial = AppSelection(apps = chosen.associateWith { true }),
      categoryOf = Categories::of,
      members = emptyMap(),
      locked = apps.map { it.packageName }.filter(::isBlocked).associateWith { AppRule.Access.BLOCKED },
      lockedCategories = emptyMap(),
      // The most used apps are rarely the ones to go to instead.
      usageToday = emptyMap(),
      max = MAX_OPEN_INSTEAD,
      onDone = { sel ->
        picking = false
        // In the order they were chosen in: the new ones go last.
        val picked = sel.apps.filterValues { it }.keys
        onChange(profile.copy(openInstead = chosen.filter { it in picked } + (picked - chosen.toSet())))
      },
      onDismiss = { picking = false },
    )
  }
}

@Composable
private fun CheckInSheet(profile: Profile, onSave: (Int?) -> Unit, onDismiss: () -> Unit) {
  // As it was when the sheet opened, or the buttons would change while it slides away. 0 for off.
  val saved = rememberSaveable { profile.checkInMinutes ?: 0 }
  var minutes by rememberSaveable { mutableIntStateOf(if (saved == 0) DEFAULT_CHECK_IN_MINUTES else saved) }
  HaltSheet(
    title = stringResource(R.string.check_in),
    subtitle = stringResource(R.string.check_in_sheet),
    onDismiss = onDismiss,
    confirm = stringResource(R.string.save),
    onConfirm = { onSave(minutes) },
    confirmEnabled = minutes != saved,
    other = stringResource(if (saved == 0) R.string.cancel else R.string.remove),
    onOther = if (saved == 0) null else ({ onSave(null) }),
    otherCloses = true,
    otherDanger = saved != 0,
  ) {
    BigValue(Format.duration(LocalContext.current, minutes * MINUTE_MS))
    StepSlider(minutes, MIN_CHECK_IN_MINUTES..MAX_CHECK_IN_MINUTES, step = 5, showSteps = true) { minutes = it }
  }
}

// The field needs the real words; what it shows of them is up to Shown.
@OptIn(UsersOwn::class)
@Composable
private fun ReasonSheet(profile: Profile, onSave: (String?) -> Unit, onDismiss: () -> Unit) {
  val hidden = if (Shown.isOn) Shown.ofReason(profile) else null
  val isShown = hidden == null || Shown.isShown(hidden)
  // As it was when the sheet opened, or the buttons would change while it slides away.
  val saved = rememberSaveable { profile.reason.orEmpty() }.ifEmpty { null }
  // The cursor after the last letter, as in the name of a profile.
  var field by rememberSaveable(stateSaver = TextFieldValue.Saver) { mutableStateOf(TextFieldValue(saved.orEmpty(), TextRange(saved.orEmpty().length))) }
  val clean = YourReason.clean(field.text)
  val focus = remember { FocusRequester() }
  LaunchedEffect(Unit) { focus.requestFocus() }
  HaltSheet(
    title = stringResource(R.string.your_reason),
    subtitle = stringResource(R.string.your_reason_sheet),
    onDismiss = onDismiss,
    confirm = stringResource(R.string.save),
    onConfirm = { onSave(clean) },
    confirmEnabled = clean != null && clean != saved,
    other = stringResource(if (saved == null) R.string.cancel else R.string.remove),
    onOther = if (saved == null) null else ({ onSave(null) }),
    otherCloses = true,
    otherDanger = saved != null,
  ) {
    TextField(
      value = field,
      onValueChange = { next ->
        val capped = next.text.take(MAX_REASON)
        field = next.copy(
          text = capped,
          selection = TextRange(next.selection.start.coerceAtMost(capped.length), next.selection.end.coerceAtMost(capped.length)),
        )
      },
      placeholder = { Text(stringResource(R.string.your_reason_example)) },
      shape = FieldShape,
      colors = haltFieldColors(LocalHaltColors.current.field),
      maxLines = 3,
      visualTransformation = Shown.typed(isShown),
      keyboardOptions = Shown.keyboard(KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done), isShown),
      trailingIcon = hidden?.let { { EyeButton(isShown, { on -> Shown.show(it, on) }) } },
      modifier = Modifier.fillMaxWidth().focusRequester(focus),
    )
  }
}
