package io.github.teoang.haltnow.ui.components

import android.text.format.DateFormat
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AlertDialogDefaults
import androidx.compose.material3.BasicAlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimeInput
import androidx.compose.material3.TimePicker
import androidx.compose.material3.TimePickerLayoutType
import androidx.compose.material3.TimePickerState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.DialogProperties
import io.github.teoang.haltnow.R

/** Picks a time of the day, in minutes from midnight. [allowed] says which ones [confirm] accepts. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TimeDialog(
  initial: Int,
  confirm: String,
  onDismiss: () -> Unit,
  onPicked: (Int) -> Unit,
  title: String? = null,
  allowed: (Int) -> Boolean = { true },
) {
  val state = rememberTimePickerState(initial / 60, initial % 60, DateFormat.is24HourFormat(LocalContext.current))
  TimePickerTicks(state)
  val minute = state.hour * 60 + state.minute
  val done = @Composable { TextButton(enabled = allowed(minute), onClick = { onPicked(minute) }) { Text(confirm) } }
  val dismiss = @Composable { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } }
  val window = LocalWindowInfo.current.containerDpSize
  val wide = window.width > window.height
  if (wide && window.width >= WIDE_WIDTH + 32.dp) {
    // Android's dialog is too narrow for the time and the clock side by side.
    BasicAlertDialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
      WideTime(state, title, done, dismiss)
    }
  } else {
    AlertDialog(
      onDismissRequest = onDismiss,
      title = title?.let { { Text(it) } },
      // A low and narrow window, as in split screen, has no room for the clock: the time is typed.
      text = { if (wide) TimeInput(state) else TimePicker(state, layoutType = TimePickerLayoutType.Vertical) },
      confirmButton = done,
      dismissButton = dismiss,
    )
  }
}

/** Material's time display, the gap and its largest clock, with 24 dp around. */
private val WIDE_WIDTH = 24.dp + 216.dp + 36.dp + 256.dp + 24.dp

/** The time in the middle on the left, between the title and the buttons, and the clock on the right. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun WideTime(state: TimePickerState, title: String?, confirm: @Composable () -> Unit, dismiss: @Composable () -> Unit) {
  BoxWithConstraints {
    // From 330 dp up the clock is a size larger.
    val height = minOf(maxHeight, 332.dp)
    Surface(shape = AlertDialogDefaults.shape, color = AlertDialogDefaults.containerColor) {
      Box(Modifier.height(height).padding(horizontal = 24.dp)) {
        TimePicker(state, Modifier.align(Alignment.Center).fillMaxHeight(), layoutType = TimePickerLayoutType.Horizontal)
        if (title != null) {
          Text(
            title,
            style = MaterialTheme.typography.headlineSmall,
            color = AlertDialogDefaults.titleContentColor,
            maxLines = 1,
            autoSize = TextAutoSize.StepBased(minFontSize = 12.sp, maxFontSize = MaterialTheme.typography.headlineSmall.fontSize),
            modifier = Modifier.width(216.dp).padding(top = 22.dp),
          )
        }
        Row(Modifier.align(Alignment.BottomStart).offset(x = (-12).dp).padding(bottom = 10.dp)) {
          dismiss()
          confirm()
        }
      }
    }
  }
}
