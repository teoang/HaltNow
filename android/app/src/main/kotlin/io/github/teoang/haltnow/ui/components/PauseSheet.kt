package io.github.teoang.haltnow.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.BasicAlertDialog
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDefaults
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DatePickerState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import io.github.teoang.haltnow.R
import io.github.teoang.haltnow.core.Pause
import io.github.teoang.haltnow.ui.theme.LocalHaltColors
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.TextStyle

/** A length offered with one tap: when a pause that starts at the given time ends. */
class PauseLength(val label: String, val end: (start: Long) -> Long)

/** The lengths offered for Vacation mode. */
@Composable
fun vacationLengths(): List<PauseLength> = listOf(1, 3, 7, 14).map { d ->
  PauseLength(stringResource(R.string.unit_days, d.toLong())) { it + d * 24 * 3600_000L }
}

/** The lengths offered for one profile. The last one is up to the next start of the day ([nextDay]). */
@Composable
fun profileLengths(now: Long, nextDay: (Long) -> Long): List<PauseLength> {
  val context = LocalContext.current
  val zone = ZoneId.systemDefault()
  fun day(t: Long) = Instant.ofEpochMilli(t).atZone(zone).toLocalDate()
  // Before the day starts (at night, with a day that starts at 4) it is still today.
  val end = day(nextDay(now))
  val last = if (end == day(now).plusDays(1)) stringResource(R.string.pause_tomorrow)
  else end.dayOfWeek.getDisplayName(TextStyle.SHORT, LocalLocale.current.platformLocale)
  return listOf(30, 60, 180).map { m -> PauseLength(Format.duration(context, m * 60_000L)) { it + m * 60_000L } } +
    PauseLength(last, nextDay)
}

/**
 * Picks a [Pause]: how long with one tap, or from when until when. The same sheet for Vacation
 * mode, for pausing one profile and for unblocking one thing. The lengths count from the start, now unless it is changed.
 */
@Composable
fun PauseSheet(
  title: String,
  body: String,
  lead: @Composable () -> Unit,
  lengths: List<PauseLength>,
  defaultLength: Int,
  now: Long,
  onDismiss: () -> Unit,
  onSave: (Pause) -> Unit,
  confirm: String = stringResource(R.string.profile_pause),
) {
  val context = LocalContext.current
  val tick = segmentTick()
  // When the sheet opened: the clock goes on meanwhile, the start stays.
  val opened = rememberSaveable { now }
  var start by rememberSaveable { mutableLongStateOf(opened) }
  // The chosen length, or null once the end is picked by hand.
  var length by rememberSaveable { mutableStateOf<Int?>(defaultLength) }
  var pickedEnd by rememberSaveable { mutableLongStateOf(0L) }
  val end = length?.let { lengths[it].end(start) } ?: pickedEnd
  var picking by rememberSaveable { mutableStateOf<Boolean?>(null) }
  HaltSheet(
    title = title,
    subtitle = body,
    lead = lead,
    onDismiss = onDismiss,
    confirm = confirm,
    onConfirm = { onSave(Pause(start, end)) },
    confirmEnabled = end > start && end > now,
  ) {
    Segments(
      labels = lengths.map { it.label },
      selected = length ?: -1,
      onSelect = { if (length != it) tick(); length = it },
      check = false,
    )
    val from: @Composable (Shape, Modifier) -> Unit = { shape, modifier ->
      TimeRow(
        label = stringResource(R.string.pause_from),
        value = if (start == opened) stringResource(R.string.pause_now) else Format.dateTime(context, start),
        shape = shape,
        modifier = modifier,
      ) { picking = true }
    }
    val until: @Composable (Shape, Modifier) -> Unit = { shape, modifier ->
      TimeRow(stringResource(R.string.pause_until), Format.dateTime(context, end), shape, modifier) { picking = false }
    }
    if (isSideways()) {
      Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
        from(RoundedCornerShape(28.dp, 8.dp, 8.dp, 28.dp), Modifier.weight(1f).fillMaxHeight())
        until(RoundedCornerShape(8.dp, 28.dp, 28.dp, 8.dp), Modifier.weight(1f).fillMaxHeight())
      }
    } else {
      Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        from(groupShape(0, 2), Modifier)
        until(groupShape(1, 2), Modifier)
      }
    }
  }
  picking?.let { isStart ->
    DateTimePicker(
      initial = if (isStart) start else end,
      // The start can't be in the past, and the end stays after the start (#18).
      notBefore = if (isStart) now else maxOf(start, now) + 60_000L,
      onDismiss = { picking = null },
      onPicked = { t ->
        if (isStart) start = t else { pickedEnd = t; length = null }
        picking = null
      },
    )
  }
}

@Composable
private fun TimeRow(label: String, value: String, shape: Shape, modifier: Modifier = Modifier, onClick: () -> Unit) {
  Row(
    modifier.fillMaxWidth().clip(shape).background(LocalHaltColors.current.card)
      .clickable(role = Role.Button, onClick = onClick)
      .heightIn(min = 64.dp).padding(horizontal = 16.dp, vertical = 11.dp),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Column(Modifier.weight(1f)) {
      Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
      Text(value, style = MaterialTheme.typography.titleMedium)
    }
    Chevron()
  }
}

/** Which dates and times a picker offers: nothing before [notBefore], to the minute (#18). */
internal object NotBefore {
  fun date(utcDateMillis: Long, notBefore: Long, zone: ZoneId): Boolean {
    val day = Instant.ofEpochMilli(utcDateMillis).atZone(ZoneOffset.UTC).toLocalDate()
    return !day.isBefore(Instant.ofEpochMilli(notBefore).atZone(zone).toLocalDate())
  }

  fun year(year: Int, notBefore: Long, zone: ZoneId): Boolean =
    year >= Instant.ofEpochMilli(notBefore).atZone(zone).year

  fun time(date: LocalDate, hour: Int, minute: Int, notBefore: Long, zone: ZoneId): Boolean =
    date.atTime(hour, minute).atZone(zone).toInstant().toEpochMilli() >= notBefore - notBefore % 60_000L
}

/** With the phone sideways, Material's dialog hides the first weeks: here the date and buttons go beside the month. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SidewaysDateDialog(
  state: DatePickerState,
  onDismiss: () -> Unit,
  confirm: @Composable () -> Unit,
  dismiss: @Composable () -> Unit,
) {
  BasicAlertDialog(onDismissRequest = onDismiss, properties = dialogProperties(usePlatformDefaultWidth = false)) {
    Surface(shape = DatePickerDefaults.shape, color = DatePickerDefaults.colors().containerColor) {
      Row(Modifier.widthIn(max = 640.dp).heightIn(max = 372.dp)) {
        Column(Modifier.width(250.dp).fillMaxHeight().padding(start = 24.dp, end = 8.dp, top = 24.dp, bottom = 16.dp)) {
          ProvideTextStyle(MaterialTheme.typography.labelLarge) { DatePickerDefaults.DatePickerTitle(state.displayMode) }
          ProvideTextStyle(MaterialTheme.typography.headlineLarge) {
            DatePickerDefaults.DatePickerHeadline(
              state.selectedDateMillis,
              state.displayMode,
              remember { DatePickerDefaults.dateFormatter() },
              Modifier.padding(top = 10.dp),
              MaterialTheme.colorScheme.onSurface,
            )
          }
          Spacer(Modifier.weight(1f))
          Row(Modifier.offset(x = (-12).dp)) {
            dismiss()
            confirm()
          }
        }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
          DatePicker(state, title = null, headline = null, showModeToggle = false)
        }
      }
    }
  }
}

private val LocalDateSaver = Saver<LocalDate?, Long>(
  save = { it?.toEpochDay() ?: Long.MIN_VALUE },
  restore = { if (it == Long.MIN_VALUE) null else LocalDate.ofEpochDay(it) },
)

/** Date first, then time. Nothing before [notBefore] can be picked. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DateTimePicker(initial: Long, notBefore: Long, onDismiss: () -> Unit, onPicked: (Long) -> Unit) {
  val context = LocalContext.current
  val zone = ZoneId.systemDefault()
  val local = Instant.ofEpochMilli(maxOf(initial, notBefore)).atZone(zone)
  var date by rememberSaveable(stateSaver = LocalDateSaver) { mutableStateOf<LocalDate?>(null) }
  if (date == null) {
    val ds = rememberDatePickerState(
      initialSelectedDateMillis = local.toLocalDate().atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli(),
      selectableDates = object : SelectableDates {
        override fun isSelectableDate(utcTimeMillis: Long) = NotBefore.date(utcTimeMillis, notBefore, zone)
        override fun isSelectableYear(year: Int) = NotBefore.year(year, notBefore, zone)
      },
    )
    DatePickerTicks(ds)
    val confirm = @Composable {
      TextButton(onClick = {
        date = ds.selectedDateMillis?.let { Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate() } ?: local.toLocalDate()
      }) { Text(stringResource(R.string.next)) }
    }
    val dismiss = @Composable { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } }
    if (isSideways()) SidewaysDateDialog(ds, onDismiss, confirm, dismiss)
    else {
      DatePickerDialog(
        onDismissRequest = onDismiss,
        confirmButton = confirm,
        dismissButton = dismiss,
        properties = dialogProperties(usePlatformDefaultWidth = false),
      ) { DatePicker(ds) }
    }
  } else {
    val day = date!!
    TimeDialog(
      initial = local.hour * 60 + local.minute,
      confirm = stringResource(R.string.done),
      onDismiss = onDismiss,
      onPicked = { m -> onPicked(day.atTime(LocalTime.of(m / 60, m % 60)).atZone(zone).toInstant().toEpochMilli()) },
      allowed = { m -> NotBefore.time(day, m / 60, m % 60, notBefore, zone) },
    )
  }
}
