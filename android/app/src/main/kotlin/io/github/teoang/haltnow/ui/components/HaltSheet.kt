package io.github.teoang.haltnow.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.teoang.haltnow.R
import io.github.teoang.haltnow.ui.theme.LocalHaltColors
import kotlinx.coroutines.launch

/**
 * The one window of the app: it comes up from the bottom with a title, what there is to choose
 * and two buttons side by side. Only the clock and the calendar, Android's own, stay in the middle.
 *
 * The title and the buttons stay put while the content scrolls. [confirm] is the main button (none
 * when a row of the content is the choice) and [other] the one on its left, which just closes the
 * sheet unless [onOther] is given. [onConfirm] runs at the tap, so nothing is lost while the sheet
 * slides away; [onDismiss] runs once it is gone, whatever closed it.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HaltSheet(
  title: String,
  onDismiss: () -> Unit,
  subtitle: String? = null,
  lead: (@Composable () -> Unit)? = null,
  confirm: String? = null,
  onConfirm: () -> Unit = {},
  confirmEnabled: Boolean = true,
  /** Red, for what deletes something. */
  danger: Boolean = false,
  other: String? = stringResource(R.string.cancel),
  onOther: (() -> Unit)? = null,
  /** 0 when the content is made of [Group]s, which have their own. */
  contentPadding: Dp = 16.dp,
  content: @Composable ColumnScope.() -> Unit = {},
) {
  val colors = MaterialTheme.colorScheme
  val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
  val scope = rememberCoroutineScope()
  // One tap counts, while the sheet slides away.
  var closing by remember { mutableStateOf(false) }
  val close = { first: () -> Unit ->
    if (!closing) {
      closing = true
      first()
      scope.launch { sheet.hide() }.invokeOnCompletion { onDismiss() }
    }
  }
  ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheet, containerColor = colors.surface) {
    Column(Modifier.padding(bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
      Row(
        Modifier.padding(horizontal = 22.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
      ) {
        lead?.invoke()
        Column(Modifier.weight(1f)) {
          Text(title, style = MaterialTheme.typography.headlineSmall, modifier = Modifier.semantics { heading() })
          if (subtitle != null) Text(withNames(subtitle), style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
        }
      }
      Column(
        Modifier.weight(1f, fill = false).fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = contentPadding),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        content = content,
      )
      Row(
        // As tall as the taller one: a long label takes two lines.
        Modifier.padding(horizontal = 16.dp).height(IntrinsicSize.Min),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
      ) {
        if (other != null) {
          BigButton(
            other,
            { if (onOther != null) onOther() else close {} },
            Modifier.weight(1f).fillMaxHeight(),
            colors = ButtonDefaults.buttonColors(LocalHaltColors.current.card, colors.onSurface),
          )
        }
        if (confirm != null) {
          BigButton(
            confirm,
            { close(onConfirm) },
            Modifier.weight(1f).fillMaxHeight(),
            enabled = confirmEnabled,
            colors = if (danger) ButtonDefaults.buttonColors(colors.error, colors.onError) else ButtonDefaults.buttonColors(),
          )
        }
      }
    }
  }
}
