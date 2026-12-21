package io.github.teoang.haltnow.ui.components

import android.text.format.DateFormat
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.teoang.haltnow.R
import io.github.teoang.haltnow.core.Pause
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZoneOffset

/**
 * Picks a [Pause]: from when (now by default) until when ([defaultEnd] by default). The same
 * dialog for Vacation Mode and for pausing one profile.
 */
@Composable
fun PauseDialog(
  title: String,
  body: String,
  initial: Pause?,
  defaultEnd: Long,
  now: Long,
  onDismiss: () -> Unit,
  onSave: (Pause) -> Unit,
) {
  val context = LocalContext.current
  var start by remember { mutableLongStateOf(initial?.startsAt ?: now) }
  var end by remember { mutableLongStateOf(initial?.endsAt ?: defaultEnd) }
  var picking by remember { mutableStateOf<Boolean?>(null) }
  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text(title) },
    text = {
      Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(body, style = MaterialTheme.typography.bodyMedium)
        OutlinedButton(onClick = { picking = true }, modifier = Modifier.fillMaxWidth()) {
          Text(stringResource(R.string.vacation_start, Format.dateTime(context, start)))
        }
        OutlinedButton(onClick = { picking = false }, modifier = Modifier.fillMaxWidth()) {
          Text(stringResource(R.string.vacation_finish, Format.dateTime(context, end)))
        }
      }
    },
    confirmButton = {
      TextButton(enabled = end > start && end > now, onClick = { onSave(Pause(start, end)) }) { Text(stringResource(R.string.save)) }
    },
    dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
  )
  picking?.let { isStart ->
    DateTimePicker(
      initial = if (isStart) start else end,
      // The start can't be in the past, and the end stays after the start (#18).
      notBefore = if (isStart) now else maxOf(start, now) + 60_000L,
      onDismiss = { picking = null },
      onPicked = { t -> if (isStart) start = t else end = t; picking = null },
    )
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
