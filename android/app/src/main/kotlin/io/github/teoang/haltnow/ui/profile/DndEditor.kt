package io.github.teoang.haltnow.ui.profile

import android.content.Context
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.teoang.haltnow.R
import io.github.teoang.haltnow.core.DndKey
import io.github.teoang.haltnow.core.FieldKeys
import io.github.teoang.haltnow.core.Profile
import io.github.teoang.haltnow.core.ProfileOption
import io.github.teoang.haltnow.core.dnd
import io.github.teoang.haltnow.core.with
import io.github.teoang.haltnow.core.withDnd
import io.github.teoang.haltnow.ui.components.ChangeText
import io.github.teoang.haltnow.ui.components.Format
import io.github.teoang.haltnow.ui.components.Group
import io.github.teoang.haltnow.ui.components.GroupStatus
import io.github.teoang.haltnow.ui.components.SectionHeader
import io.github.teoang.haltnow.ui.components.SwitchSettingRow

/** What a profile's Do Not Disturb changes, for its row in Options (#66). */
fun dndEffects(context: Context, profile: Profile): String {
  val effects = DndKey.entries.filter { profile.options.dnd(it) == 1 }
  return if (effects.isEmpty()) context.getString(R.string.dnd_display_none)
  else Format.list(context, effects.map { ChangeText.dndTitle(context, it) })
}

/**
 * Do Not Disturb's own page (#66): the option, whether all notifications are allowed, and the
 * display settings it applies. When notifications are filtered, Android's defaults apply.
 */
@Composable
fun DndDisplayEditor(
  profile: Profile,
  onChange: (Profile) -> Unit,
  status: StatusSlot = NoStatus,
  isPending: (field: String) -> Boolean = { false },
) {
  val context = LocalContext.current
  val o = profile.options
  fun set(k: DndKey, v: Int) = onChange(profile.copy(options = o.withDnd(k, v)))
  @Composable
  fun Toggle(k: DndKey, desc: Int) {
    val field = FieldKeys.dnd(profile.id, k)
    val on = o.dnd(k) == 1
    val locked = isPending(field)
    SwitchSettingRow(
      title = ChangeText.dndTitle(context, k),
      subtitle = stringResource(desc),
      checked = on,
      enabled = !locked,
      onCheckedChange = { set(k, if (it) 1 else 0) },
    )
    GroupStatus { status(field) }
  }

  Column(Modifier.padding(top = 8.dp)) {
    val dndField = FieldKeys.option(profile.id, ProfileOption.DO_NOT_DISTURB)
    Group {
      SwitchSettingRow(
        title = ChangeText.optionTitle(context, ProfileOption.DO_NOT_DISTURB),
        subtitle = stringResource(R.string.option_dnd_desc),
        checked = o.doNotDisturb,
        enabled = !isPending(dndField),
        onCheckedChange = { onChange(profile.copy(options = o.with(ProfileOption.DO_NOT_DISTURB, it))) },
      )
      GroupStatus { status(dndField) }
    }
    // Mode settings only exist while the option is on: they go with it.
    AnimatedVisibility(visible = o.doNotDisturb) {
      Column {
        SectionHeader(stringResource(R.string.dnd_notifications))
        Group {
          Toggle(DndKey.ALLOW_ALL_NOTIFICATIONS, R.string.dnd_allow_all_notifications_desc)
        }
        SectionHeader(stringResource(R.string.dnd_display))
        Group {
          Toggle(DndKey.GRAYSCALE, R.string.dnd_grayscale_desc)
          Toggle(DndKey.KEEP_SCREEN_DARK, R.string.dnd_dark_screen_desc)
          Toggle(DndKey.DIM_WALLPAPER, R.string.dnd_dim_wallpaper_desc)
          Toggle(DndKey.DARK_THEME, R.string.dnd_dark_theme_desc)
        }
      }
    }
    Text(
      stringResource(R.string.dnd_footer),
      style = MaterialTheme.typography.bodyMedium,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
      modifier = Modifier.padding(horizontal = 32.dp, vertical = 16.dp),
    )
  }
}
