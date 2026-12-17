package io.github.teoang.haltnow.ui

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.BarChart
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.rounded.BarChart
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import io.github.teoang.haltnow.R

private data class NavItem(val screen: Screen, val label: Int, val selectedIcon: ImageVector, val icon: ImageVector)

private val items = listOf(
  NavItem(Screen.Home, R.string.nav_home, Icons.Rounded.Home, Icons.Outlined.Home),
  NavItem(Screen.Stats, R.string.nav_stats, Icons.Rounded.BarChart, Icons.Outlined.BarChart),
  NavItem(Screen.Settings(), R.string.nav_settings, Icons.Rounded.Settings, Icons.Outlined.Settings),
)

/**
 * The navigation bar: Home, Statistics, Settings. The selected item has a filled icon, the
 * others an outlined one (Material 3). [settingsBadge]: an update is available.
 */
@Composable
fun NavBar(current: Screen, settingsBadge: Boolean, onSelect: (Screen) -> Unit) {
  NavigationBar {
    for (item in items) {
      val selected = item.screen == current || (item.screen is Screen.Settings && current is Screen.Settings)
      NavigationBarItem(
        selected = selected,
        onClick = { onSelect(item.screen) },
        icon = {
          BadgedBox(badge = { if (settingsBadge && item.screen is Screen.Settings) Badge() }) {
            Icon(if (selected) item.selectedIcon else item.icon, contentDescription = null)
          }
        },
        label = { Text(stringResource(item.label)) },
      )
    }
  }
}
