package io.github.teoang.haltnow.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.HourglassTop
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.teoang.haltnow.R
import io.github.teoang.haltnow.core.Change
import io.github.teoang.haltnow.core.PendingChange
import io.github.teoang.haltnow.core.SetCategoryApp
import io.github.teoang.haltnow.core.SetCategoryUse
import io.github.teoang.haltnow.core.SetDumbphoneApp
import io.github.teoang.haltnow.core.SetPlace
import io.github.teoang.haltnow.core.SetPlaceMode
import io.github.teoang.haltnow.core.SetWindow
import io.github.teoang.haltnow.ui.MainViewModel
import io.github.teoang.haltnow.ui.theme.LocalHaltColors

/**
 * The status card under an element with a waiting change: orange "Locked for …"
 * with Cancel while it waits. It goes away when the change applies (#16).
 */
@Composable
fun FieldStatus(
  vm: MainViewModel,
  field: String,
  modifier: Modifier = Modifier,
  showValue: Boolean = true,
  color: Color = MaterialTheme.colorScheme.onSurfaceVariant,
  /** For a narrow tile: smaller text and no icon. */
  narrow: Boolean = false,
) {
  val state by vm.state.collectAsStateWithLifecycle()
  val pending = state.pendingOn(field)
  // Kept while the card animates out after the change applies.
  var last by remember(field) { mutableStateOf<PendingChange?>(null) }
  if (pending != null) last = pending

  AnimatedVisibility(
    visible = pending != null,
    enter = fadeIn() + expandVertically(),
    exit = fadeOut() + shrinkVertically(),
    modifier = modifier,
  ) {
    val shown = pending ?: last ?: return@AnimatedVisibility
    val now by vm.now.collectAsStateWithLifecycle()
    val context = LocalContext.current
    Column(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
      val line = ChangeText.describe(context, shown.change, state, vm::label, appliesAt = shown.appliesAt, includeScope = !shown.change.isListed())
      if (showValue && line.detail != null) {
        Text(
          if (shown.change.isListed()) "${line.item} ${line.detail}" else line.detail,
          style = MaterialTheme.typography.bodyMedium,
          color = color,
          modifier = Modifier.padding(start = 4.dp, bottom = 4.dp),
        )
      }
      StatusCard(
        text = stringResource(line.countdownRes, Format.waiting(context, shown, now)),
        action = stringResource(R.string.cancel),
        onAction = { if (pending != null) vm.cancel(pending.id) },
        narrow = narrow,
      )
    }
  }
}

/** One of the items of a list, whose cards are together under it: the card says which one. */
private fun Change.isListed() =
  this is SetWindow || this is SetPlace || this is SetPlaceMode || this is SetCategoryApp || this is SetCategoryUse || this is SetDumbphoneApp

/**
 * One slim row at any width: the text takes a second line before Cancel is moved. Cancel can be
 * touched a little above and below the row too, so nothing here clips it.
 */
@Composable
fun StatusCard(text: String, action: String?, onAction: () -> Unit, modifier: Modifier = Modifier, narrow: Boolean = false) {
  val colors = LocalHaltColors.current
  val style = if (narrow) MaterialTheme.typography.labelMedium else MaterialTheme.typography.labelLarge
  val shape = RoundedCornerShape(14.dp)
  Row(
    modifier.fillMaxWidth().background(colors.waiting, shape).heightIn(min = 34.dp).padding(start = 10.dp, end = if (action != null) 2.dp else 10.dp),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(if (narrow) 2.dp else 6.dp),
  ) {
    // In a narrow tile its room goes to the text: the color already says that something waits.
    if (!narrow) Icon(Icons.Rounded.HourglassTop, null, Modifier.size(16.dp), tint = colors.onWaiting)
    Text(text, style = style, color = colors.onWaiting, modifier = Modifier.weight(1f).padding(vertical = 4.dp))
    if (action != null) {
      Text(
        action,
        style = style,
        color = colors.onWaiting,
        maxLines = 1,
        softWrap = false,
        modifier = Modifier.clip(shape).clickable(role = Role.Button, onClick = onAction).padding(horizontal = if (narrow) 6.dp else 10.dp, vertical = 7.dp),
      )
    }
  }
}
