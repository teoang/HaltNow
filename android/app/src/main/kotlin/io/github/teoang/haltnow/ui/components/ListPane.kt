package io.github.teoang.haltnow.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.teoang.haltnow.R
import io.github.teoang.haltnow.ui.theme.LocalHaltColors

/** A line of [ListPane]: [icon] in front, [waiting] changes counted at the end. */
class PaneItem(
  val key: String,
  val title: String,
  val subtitle: String,
  val selected: Boolean = false,
  val waiting: Int = 0,
  val icon: (@Composable () -> Unit)? = null,
  val enabled: Boolean = true,
  val tick: Boolean = true,
  /** Null for the color of every other card. */
  val card: Color? = null,
  /** The title of the items from this one on. */
  val above: (@Composable () -> Unit)? = null,
  val onClick: () -> Unit,
)

/**
 * What can be opened, on the left of what is open when the window is wide enough: the profiles, or
 * the pages of Settings, or the steps of a new profile. One tap goes from one to the other; it takes the place of the navigation bar.
 */
@Composable
fun ListPane(title: String, items: List<PaneItem>, onBack: () -> Unit, close: Boolean = false) {
  val halt = LocalHaltColors.current
  val colors = MaterialTheme.colorScheme
  val tick = segmentTick()
  // Opened far down the list, or from outside it as Next does, the open one is still in sight.
  val open = items.indexOfFirst { it.selected }.coerceAtLeast(0)
  val list = rememberLazyListState(open)
  LaunchedEffect(open) {
    val whole = list.layoutInfo.run { visibleItemsInfo.filter { it.offset >= 0 && it.offset + it.size <= viewportEndOffset - afterContentPadding } }
    if (whole.isNotEmpty() && whole.none { it.index == open }) list.animateScrollToItem((open - 2).coerceAtLeast(0))
  }
  val insets = WindowInsets.safeDrawing
  Column(
    Modifier
      .fillMaxHeight()
      .background(halt.navBar)
      .windowInsetsPadding(insets.only(WindowInsetsSides.Start + WindowInsetsSides.Top))
      .width(262.dp)
      .padding(horizontal = 12.dp),
  ) {
    Row(
      Modifier.padding(bottom = 10.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      if (close) {
        SquareIconButton(AppIcons.Close, stringResource(R.string.cancel), onBack)
      } else {
        SquareIconButton(AppIcons.ArrowBack, stringResource(R.string.back), onBack)
      }
      Text(
        title,
        style = MaterialTheme.typography.headlineSmall,
        color = colors.onSurface,
        modifier = Modifier.semantics { heading() },
      )
    }
    LazyColumn(
      Modifier.weight(1f).selectableGroup(),
      state = list,
      contentPadding = PaddingValues(bottom = insets.only(WindowInsetsSides.Bottom).asPaddingValues().calculateBottomPadding() + 12.dp),
      verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
      items(items, key = { it.key }) { item ->
        item.above?.invoke()
        val content = if (item.selected) colors.onPrimary else colors.onSurface
        Row(
          Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(if (item.selected) colors.primary else item.card ?: halt.card)
            .alpha(if (item.enabled) 1f else DISABLED)
            .selectable(
              selected = item.selected,
              enabled = item.enabled,
              role = Role.Tab,
              onClick = {
                if (!item.selected) {
                  if (item.tick) tick()
                  item.onClick()
                }
              },
            )
            .heightIn(min = 58.dp)
            .padding(horizontal = 12.dp, vertical = 6.dp),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
          item.icon?.invoke()
          Column(Modifier.weight(1f)) {
            NameText(item.title, style = MaterialTheme.typography.titleMedium, color = content, maxLines = 1, overflow = TextOverflow.Ellipsis)
            NameText(
              item.subtitle,
              style = MaterialTheme.typography.bodySmall,
              color = if (item.selected) content else colors.onSurfaceVariant,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
          }
          if (item.waiting > 0) CountBadge(item.waiting)
        }
      }
    }
  }
}
