package io.github.teoang.haltnow.ui.components

import android.view.WindowManager
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.BottomSheet
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetState
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.max
import androidx.compose.ui.unit.min
import androidx.compose.ui.window.Dialog
import io.github.teoang.haltnow.R
import io.github.teoang.haltnow.ui.theme.LocalHaltColors
import kotlinx.coroutines.launch

/**
 * The one window of the app: it comes up from the bottom with a title, what there is to choose
 * and two buttons side by side. Only the clock and the calendar, Android's own, stay in the middle.
 *
 * On a phone held sideways it is a low, wide window instead, with the buttons next to the title:
 * there is width to spare and no height.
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
  /** [onOther] also closes the sheet, as [onConfirm] does. Not when it goes back a step or opens a page. */
  otherCloses: Boolean = false,
  /** Red, when it is [other] that deletes something. */
  otherDanger: Boolean = false,
  /** 0 when the content is made of [Group]s, which have their own. */
  contentPadding: Dp = 16.dp,
  content: (@Composable ColumnScope.() -> Unit)? = null,
) {
  val colors = MaterialTheme.colorScheme
  val sheet = rememberBottomSheetState(
    initialValue = SheetValue.Hidden,
    enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
  )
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
  val heading: @Composable RowScope.() -> Unit = {
    lead?.invoke()
    Column(Modifier.weight(1f)) {
      NameText(title, style = MaterialTheme.typography.headlineSmall, modifier = Modifier.semantics { heading() })
      if (subtitle != null) Text(withNames(subtitle), style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
    }
  }
  val buttons: @Composable (Modifier, @Composable RowScope.() -> Modifier) -> Unit = { modifier, each ->
    Row(
      // As tall as the taller one: a long label takes two lines.
      modifier.height(IntrinsicSize.Min),
      horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
      if (other != null) {
        BigButton(
          other,
          {
            when {
              onOther == null -> close {}
              otherCloses -> close(onOther)
              else -> onOther()
            }
          },
          each().fillMaxHeight(),
          colors = if (otherDanger) ButtonDefaults.buttonColors(colors.error, colors.onError)
          else ButtonDefaults.buttonColors(LocalHaltColors.current.card, colors.onSurface),
        )
      }
      if (confirm != null) {
        BigButton(
          confirm,
          { close(onConfirm) },
          each().fillMaxHeight(),
          enabled = confirmEnabled,
          colors = if (danger) ButtonDefaults.buttonColors(colors.error, colors.onError) else ButtonDefaults.buttonColors(),
        )
      }
    }
  }
  val low = isSideways()
  val width = lowSheetWidth()
  // One sheet for both, or turning the phone would close it and open another.
  SheetWindow(
    onDismiss = onDismiss,
    onAskClose = { close {} },
    state = sheet,
    maxWidth = if (low) width else BottomSheetDefaults.SheetMaxWidth,
    // Low, the window drawn inside is what shows: round all around and off the bottom edge.
    color = if (low) Color.Transparent else colors.surface,
    dragHandle = if (low) null else ({ BottomSheetDefaults.DragHandle() }),
  ) {
    if (low) {
      val typing = content != null && typingSideways()
      Surface(Modifier.padding(bottom = 6.dp).fillMaxWidth(), shape = CardShape, color = colors.surface) {
        Column(Modifier.padding(vertical = if (typing) 8.dp else 16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
          if (!typing) {
            Row(
              Modifier.padding(start = 22.dp, end = 16.dp),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
              heading()
              // Each as wide as its label needs, and together never most of the row: the title needs room too.
              buttons(Modifier.widthIn(max = width * 0.6f)) { Modifier.widthIn(min = 104.dp).width(IntrinsicSize.Max) }
            }
          }
          if (content != null) {
            Column(
              Modifier.weight(1f, fill = false).fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = contentPadding),
              verticalArrangement = Arrangement.spacedBy(10.dp),
              content = content,
            )
          }
        }
      }
    } else {
      Column(Modifier.padding(bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Row(
          Modifier.padding(horizontal = 22.dp),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(14.dp),
          content = heading,
        )
        if (content != null) {
          Column(
            Modifier.weight(1f, fill = false).fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = contentPadding),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            content = content,
          )
        }
        buttons(Modifier.padding(horizontal = 16.dp)) { Modifier.weight(1f) }
      }
    }
  }
}

/**
 * Material's modal sheet, or the same sheet in a window of the accessibility service when it opens
 * on the block screen (see [LocalWindowType]): Material's own can only open from an activity.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SheetWindow(
  onDismiss: () -> Unit,
  onAskClose: () -> Unit,
  state: SheetState,
  maxWidth: Dp,
  color: Color,
  dragHandle: (@Composable () -> Unit)?,
  content: @Composable ColumnScope.() -> Unit,
) {
  val contentColor = MaterialTheme.colorScheme.onSurface
  if (LocalWindowType.current == WindowManager.LayoutParams.TYPE_APPLICATION) {
    ModalBottomSheet(
      onDismissRequest = onDismiss,
      sheetState = state,
      sheetMaxWidth = maxWidth,
      containerColor = color,
      contentColor = contentColor,
      dragHandle = dragHandle,
      content = content,
    )
    return
  }
  Dialog(
    onAskClose,
    // The scrim below comes and goes with the sheet: none from the window.
    dialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false, scrimAlpha = 0f),
  ) {
    val scrim by animateFloatAsState(if (state.targetValue == SheetValue.Hidden) 0f else 1f, label = "scrim")
    val scrimColor = BottomSheetDefaults.ScrimColor
    Box(Modifier.fillMaxSize()) {
      Box(
        Modifier.fillMaxSize()
          .drawBehind { drawRect(scrimColor, alpha = scrim) }
          .pointerInput(Unit) { detectTapGestures { onAskClose() } },
      )
      Box(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top))) {
        BottomSheet(
          modifier = Modifier.align(Alignment.TopCenter),
          state = state,
          onDismissRequest = onDismiss,
          maxWidth = maxWidth,
          containerColor = color,
          contentColor = contentColor,
          tonalElevation = 0.dp,
          dragHandle = dragHandle,
          contentWindowInsets = { WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom) },
          content = content,
        )
      }
    }
    LaunchedEffect(state) { state.show() }
  }
}

/** The widest a low window can be: it is centered, so it stays clear of the camera on both sides. */
@Composable
private fun lowSheetWidth(): Dp {
  val insets = WindowInsets.safeDrawing.asPaddingValues()
  val direction = LocalLayoutDirection.current
  val side = max(insets.calculateLeftPadding(direction), insets.calculateRightPadding(direction))
  return min(760.dp, LocalWindowInfo.current.containerDpSize.width - side * 2)
}
