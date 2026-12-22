package io.github.teoang.haltnow.ui.components

import android.text.format.DateFormat
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.LocalContext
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
import java.util.Locale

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
  else end.dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.getDefault())
  return listOf(30, 60, 180).map { m -> PauseLength(Format.duration(context, m * 60_000L)) { it + m * 60_000L } } +
    PauseLength(last, nextDay)
}

/**
 * Picks a [Pause]: how long with one tap, or from when until when. The same sheet for Vacation
 * mode and for pausing one profile. The lengths count from the start, now unless it is changed.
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
) {
  val context = LocalContext.current
  val tick = segmentTick()
  // When the sheet opened: the clock goes on meanwhile, the start stays.
  val opened = remember { now }
  var start by remember { mutableLongStateOf(opened) }
  // The chosen length, or null once the end is picked by hand.
  var length by remember { mutableStateOf<Int?>(defaultLength) }
  var pickedEnd by remember { mutableLongStateOf(0L) }
  val end = length?.let { lengths[it].end(start) } ?: pickedEnd
  var picking by remember { mutableStateOf<Boolean?>(null) }
  HaltSheet(
    title = title,
    subtitle = body,
    lead = lead,
    onDismiss = onDismiss,
    confirm = stringResource(R.string.profile_pause),
    onConfirm = { onSave(Pause(start, end)) },
    confirmEnabled = end > start && end > now,
  ) {
    Segments(
      labels = lengths.map { it.label },
      selected = length ?: -1,
      onSelect = { if (length != it) tick(); length = it },
      check = false,
    )
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
      TimeRow(
        label = stringResource(R.string.pause_from),
        value = if (start == opened) stringResource(R.string.pause_now) else Format.dateTime(context, start),
        shape = groupShape(0, 2),
      ) { picking = true }
      TimeRow(stringResource(R.string.pause_until), Format.dateTime(context, end), groupShape(1, 2)) { picking = false }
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
private fun TimeRow(label: String, value: String, shape: Shape, onClick: () -> Unit) {
  Row(
    Modifier.fillMaxWidth().clip(shape).background(LocalHaltColors.current.card)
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

/** Date first, then time. Nothing before [notBefore] can be picked. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DateTimePicker(initial: Long, notBefore: Long, onDismiss: () -> Unit, onPicked: (Long) -> Unit) {
  val context = LocalContext.current
  val zone = ZoneId.systemDefault()
  val local = Instant.ofEpochMilli(maxOf(initial, notBefore)).atZone(zone)
  var date by remember { mutableStateOf<LocalDate?>(null) }
  if (date == null) {
    val ds = rememberDatePickerState(
      initialSelectedDateMillis = local.toLocalDate().atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli(),
      selectableDates = object : SelectableDates {
        override fun isSelectableDate(utcTimeMillis: Long) = NotBefore.date(utcTimeMillis, notBefore, zone)
        override fun isSelectableYear(year: Int) = NotBefore.year(year, notBefore, zone)
      },
    )
    DatePickerDialog(
      onDismissRequest = onDismiss,
      confirmButton = {
        TextButton(onClick = {
          date = ds.selectedDateMillis?.let { Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate() } ?: local.toLocalDate()
        }) { Text(stringResource(R.string.next)) }
      },
      dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    ) { DatePicker(ds) }
  } else {
    val tp = rememberTimePickerState(local.hour, local.minute, DateFormat.is24HourFormat(context))
    TimePickerTicks(tp)
    AlertDialog(
      onDismissRequest = onDismiss,
      text = { TimePicker(tp) },
      confirmButton = {
        TextButton(enabled = NotBefore.time(date!!, tp.hour, tp.minute, notBefore, zone), onClick = {
          onPicked(date!!.atTime(LocalTime.of(tp.hour, tp.minute)).atZone(zone).toInstant().toEpochMilli())
        }) { Text(stringResource(R.string.done)) }
      },
      dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
  }
}
