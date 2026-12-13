package io.github.teoang.haltnow.ui.profile

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Contrast
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.teoang.haltnow.R
import io.github.teoang.haltnow.core.DndKey
import io.github.teoang.haltnow.core.Profile
import io.github.teoang.haltnow.core.dnd
import io.github.teoang.haltnow.core.withDnd
import io.github.teoang.haltnow.ui.components.ChangeText
import io.github.teoang.haltnow.ui.components.Group
import io.github.teoang.haltnow.ui.components.SectionHeader
import io.github.teoang.haltnow.ui.components.SettingRow

/**
 * The Display settings entry under a profile's Do Not Disturb option (#66). HaltNow only controls
 * display settings and leaves the notification policy to Android's defaults.
 */
@Composable
fun DndEntries(profile: Profile, onOpenDisplay: () -> Unit) {
  val context = LocalContext.current
  val o = profile.options
  val effects = DndKey.entries.filter { o.dnd(it) == 1 }
  SectionHeader(stringResource(R.string.dnd_display))
  Group {
    SettingRow(
      stringResource(R.string.dnd_display),
      subtitle = if (effects.isEmpty()) stringResource(R.string.dnd_display_none)
      else effects.joinToString(", ") { ChangeText.dndTitle(context, it) },
      icon = Icons.Rounded.Contrast,
      onClick = onOpenDisplay,
      trailing = { Chevron() },
    )
  }
  Spacer(Modifier.height(8.dp))
}

/** Display settings for a profile's Do Not Disturb mode (#66). */
@Composable
fun DndDisplayEditor(profile: Profile, onChange: (Profile) -> Unit, status: StatusSlot = NoStatus) {
  val context = LocalContext.current
  val o = profile.options
  fun set(k: DndKey, v: Int) = onChange(profile.copy(options = o.withDnd(k, v)))
  @Composable
  fun Toggle(k: DndKey, desc: Int) {
    val on = o.dnd(k) == 1
    SettingRow(
      ChangeText.dndTitle(context, k),
      subtitle = stringResource(desc),
      onClick = { set(k, if (on) 0 else 1) },
      trailing = { Switch(checked = on, onCheckedChange = { set(k, if (it) 1 else 0) }) },
    )
    Column(Modifier.padding(horizontal = 16.dp)) { status("p/${profile.id}/dnd/${k.name}") }
  }

  Column(Modifier.padding(top = 8.dp)) {
    Group {
      Toggle(DndKey.GRAYSCALE, R.string.dnd_grayscale_desc)
      Toggle(DndKey.KEEP_SCREEN_DARK, R.string.dnd_dark_screen_desc)
      Toggle(DndKey.DIM_WALLPAPER, R.string.dnd_dim_wallpaper_desc)
      Toggle(DndKey.DARK_THEME, R.string.dnd_dark_theme_desc)
    }
  }
}

@Composable
private fun Chevron() = Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
