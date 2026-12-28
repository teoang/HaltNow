package io.github.teoang.haltnow.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.graphics.lerp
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
import io.github.teoang.haltnow.core.SetScreenTimeExcluded
import io.github.teoang.haltnow.core.SetTimePill
import io.github.teoang.haltnow.core.SetWindow
import io.github.teoang.haltnow.ui.MainViewModel
import io.github.teoang.haltnow.ui.theme.LocalHaltColors
import androidx.compose.ui.res.painterResource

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
      val header = when {
        !showValue -> null
        shown.change.isListed() -> listOfNotNull(line.item, line.detail).joinToString(" ")
        else -> line.detail
      }
      if (header != null) {
        NameText(
          header,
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
  this is SetWindow || this is SetPlace || this is SetPlaceMode || this is SetCategoryApp ||
    this is SetCategoryUse || this is SetDumbphoneApp || this is SetScreenTimeExcluded || this is SetTimePill

/**
 * One chunky row at any width: the text takes a second line before Cancel is moved, and Cancel
 * sits on its own warm pill button so it reads clearly as an action.
 */
@Composable
fun StatusCard(text: String, action: String?, onAction: () -> Unit, modifier: Modifier = Modifier, narrow: Boolean = false) {
  val colors = LocalHaltColors.current
  val style = if (narrow) MaterialTheme.typography.labelMedium else MaterialTheme.typography.labelLarge
  val shape = RoundedCornerShape(if (narrow) 18.dp else 24.dp)
  val buttonBg = lerp(colors.waiting, Color.White, 0.52f)
  Row(
    modifier
      .fillMaxWidth()
      .background(colors.waiting, shape)
      .heightIn(min = if (narrow) 42.dp else 52.dp)
      .padding(
        start = if (narrow) 11.dp else 16.dp,
        end = if (action != null) (if (narrow) 5.dp else 7.dp) else if (narrow) 11.dp else 16.dp,
        top = if (narrow) 5.dp else 6.dp,
        bottom = if (narrow) 5.dp else 6.dp,
      ),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(if (narrow) 6.dp else 10.dp),
  ) {
    // In a narrow tile its room goes to the text: the color already says that something waits.
    if (!narrow) Icon(painterResource(AppIcons.HourglassTop), null, Modifier.size(20.dp), tint = colors.onWaiting)
    Text(text, style = style, color = colors.onWaiting, modifier = Modifier.weight(1f).padding(vertical = 2.dp))
    if (action != null) {
      Box(
        Modifier
          .clip(CircleShape)
          .background(buttonBg)
          .clickable(role = Role.Button, onClick = onAction)
          .heightIn(min = if (narrow) 32.dp else 40.dp)
          .padding(horizontal = if (narrow) 11.dp else 16.dp),
        contentAlignment = Alignment.Center,
      ) {
        Text(
          action,
          style = style,
          color = colors.onWaiting,
          maxLines = 1,
          softWrap = false,
        )
      }
    }
  }
}
