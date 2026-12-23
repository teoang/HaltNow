package io.github.teoang.haltnow.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.BarChart
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.BarChart
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import io.github.teoang.haltnow.R
import io.github.teoang.haltnow.ui.components.CardShape
import io.github.teoang.haltnow.ui.theme.LocalHaltColors

private data class NavItem(val screen: Screen, val label: Int, val selectedIcon: ImageVector, val icon: ImageVector)

private val items = listOf(
  NavItem(Screen.Home, R.string.nav_home, Icons.Rounded.Home, Icons.Outlined.Home),
  NavItem(Screen.Stats, R.string.nav_stats, Icons.Rounded.BarChart, Icons.Outlined.BarChart),
  NavItem(Screen.Settings(), R.string.nav_settings, Icons.Rounded.Settings, Icons.Outlined.Settings),
)

private fun isSelected(item: NavItem, current: Screen) =
  item.screen == current || (item.screen is Screen.Settings && current is Screen.Settings)

@Composable
private fun NavIcon(item: NavItem, selected: Boolean, settingsBadge: Boolean) =
  BadgedBox(badge = { if (settingsBadge && item.screen is Screen.Settings) Badge() }) {
    Icon(if (selected) item.selectedIcon else item.icon, contentDescription = null)
  }

@Composable
private fun NavLabel(item: NavItem, selected: Boolean) =
  Text(stringResource(item.label), style = MaterialTheme.typography.labelMedium, fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium)

/** Darker than Material's grey, which is too faint on the tinted bar for text this small. */
private fun unselected(scheme: ColorScheme) = lerp(scheme.onSurfaceVariant, scheme.onSurface, 0.4f)

/** Wide windows (a phone on its side, a tablet) have [NavSideBar] instead of [FloatingNavBar]: Material's 600 dp. */
@Composable
fun navOnSide(): Boolean = LocalWindowInfo.current.containerDpSize.width >= 600.dp

/** From here a list and what is open from it fit side by side: Material's expanded width, 840 dp. */
@Composable
fun twoPanes(): Boolean = LocalWindowInfo.current.containerDpSize.width >= 840.dp

private val BAR_HEIGHT = 68.dp
private val BAR_MARGIN = 4.dp

/** What the floating bar covers at the bottom of a page, above the system's own bar: 0 on the pages without it. */
val LocalFloatingBarSpace = staticCompositionLocalOf { 0.dp }
val FLOATING_BAR_SPACE = BAR_HEIGHT + BAR_MARGIN + 12.dp

/**
 * The navigation bar, floating over the page: Home, Statistics, Settings. Only the selected item
 * has its name next to the icon; the others say it to screen readers. [onAdd] is the round-cornered
 * button beside it, null on the pages without one. [settingsBadge]: an update is available.
 */
@Composable
fun FloatingNavBar(
  current: Screen,
  settingsBadge: Boolean,
  onSelect: (Screen) -> Unit,
  onAdd: (() -> Unit)?,
  modifier: Modifier = Modifier,
) {
  val halt = LocalHaltColors.current
  Row(
    modifier
      .fillMaxWidth()
      .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom))
      .padding(start = 16.dp, end = 16.dp, bottom = BAR_MARGIN),
  ) {
    Surface(
      color = halt.floatingBar,
      contentColor = halt.onFloatingBar,
      shape = CircleShape,
      border = BorderStroke(1.dp, halt.floatingBarLine),
      shadowElevation = 6.dp,
      modifier = Modifier.weight(1f).height(BAR_HEIGHT),
    ) {
      Row(
        Modifier.selectableGroup().padding(horizontal = 9.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        for (item in items) {
          val selected = isSelected(item, current)
          val label = stringResource(item.label)
          Row(
            Modifier
              .height(50.dp)
              .widthIn(min = 64.dp)
              .clip(CircleShape)
              .background(if (selected) halt.floatingBarSelected else Color.Transparent)
              .selectable(selected = selected, role = Role.Tab, onClick = { onSelect(item.screen) })
              .semantics { if (!selected) contentDescription = label }
              .padding(horizontal = 18.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            CompositionLocalProvider(LocalContentColor provides if (selected) halt.onFloatingBarSelected else halt.onFloatingBar) {
              NavIcon(item, selected, settingsBadge)
              if (selected) Text(label, style = MaterialTheme.typography.titleSmall, maxLines = 1, softWrap = false)
            }
          }
        }
      }
    }
    AnimatedVisibility(
      visible = onAdd != null,
      enter = fadeIn(tween(200)) + expandHorizontally(tween(200), clip = false),
      exit = fadeOut(tween(120)) + shrinkHorizontally(tween(200), clip = false),
    ) {
      FloatingActionButton(
        onClick = { onAdd?.invoke() },
        shape = CardShape,
        containerColor = halt.fab,
        contentColor = halt.onFab,
        modifier = Modifier.padding(start = 10.dp).size(BAR_HEIGHT),
      ) { Icon(Icons.Rounded.Add, stringResource(R.string.new_profile), Modifier.size(30.dp)) }
    }
  }
}

/** The same items on the side: at the bottom it would take a quarter of a phone on its side. */
@Composable
fun NavSideBar(current: Screen, settingsBadge: Boolean, onSelect: (Screen) -> Unit) {
  val scheme = MaterialTheme.colorScheme
  val colors = NavigationRailItemDefaults.colors(
    selectedIconColor = scheme.onPrimary,
    indicatorColor = scheme.primary,
    selectedTextColor = scheme.onSurface,
    unselectedIconColor = unselected(scheme),
    unselectedTextColor = unselected(scheme),
  )
  NavigationRail(
    containerColor = LocalHaltColors.current.navBar,
    windowInsets = WindowInsets.safeDrawing.only(WindowInsetsSides.Start + WindowInsetsSides.Vertical),
  ) {
    Spacer(Modifier.weight(1f))
    for (item in items) {
      val selected = isSelected(item, current)
      NavigationRailItem(
        selected = selected,
        onClick = { onSelect(item.screen) },
        icon = { NavIcon(item, selected, settingsBadge) },
        label = { NavLabel(item, selected) },
        colors = colors,
        modifier = Modifier.padding(vertical = 4.dp),
      )
    }
    Spacer(Modifier.weight(1f))
  }
}
