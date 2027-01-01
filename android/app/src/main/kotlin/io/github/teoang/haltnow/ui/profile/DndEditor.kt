package io.github.teoang.haltnow.ui.profile

import android.content.Context
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import io.github.teoang.haltnow.R
import io.github.teoang.haltnow.core.DndKey
import io.github.teoang.haltnow.core.FieldKeys
import io.github.teoang.haltnow.core.Permission
import io.github.teoang.haltnow.core.Profile
import io.github.teoang.haltnow.core.ProfileOption
import io.github.teoang.haltnow.core.dnd
import io.github.teoang.haltnow.core.with
import io.github.teoang.haltnow.core.withDnd
import io.github.teoang.haltnow.guard.NotificationGuard
import io.github.teoang.haltnow.ui.components.ChangeText
import io.github.teoang.haltnow.ui.components.Format
import io.github.teoang.haltnow.ui.components.Group
import io.github.teoang.haltnow.ui.components.GroupStatus
import io.github.teoang.haltnow.ui.components.GroupSubOptions
import io.github.teoang.haltnow.ui.components.SectionHeader
import io.github.teoang.haltnow.ui.components.SwitchSettingRow
import io.github.teoang.haltnow.ui.home.MissingPermissionsCard
import kotlinx.coroutines.delay

private fun effects(dnd: (DndKey) -> Int) = DndKey.entries.filter { it != DndKey.GRAYSCALE_EXCEPT_CALLS && dnd(it) == 1 }

/** What a Do Not Disturb mode changes, for its row (#66). */
fun dndEffects(context: Context, dnd: (DndKey) -> Int): String {
  val effects = effects(dnd)
  return if (effects.isEmpty()) context.getString(R.string.dnd_display_none)
  else Format.list(context, effects.map { ChangeText.dndTitle(context, it) })
}

/** A profile's Do Not Disturb in a line: off, or what it changes (#66). */
fun dndSummary(context: Context, profile: Profile): String {
  val o = profile.options
  return when {
    !o.doNotDisturb -> context.getString(R.string.value_off)
    effects(o::dnd).isEmpty() -> context.getString(R.string.option_dnd_desc)
    else -> dndEffects(context, o::dnd)
  }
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
  hasNotificationAccess: (Context) -> Boolean = NotificationGuard::isGranted,
) {
  val o = profile.options
  val context = LocalContext.current
  var resumeTick by remember { mutableIntStateOf(0) }
  LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { resumeTick++ }
  val granted by produceState(hasNotificationAccess(context), o.doNotDisturb, resumeTick) {
    value = hasNotificationAccess(context)
    while (o.doNotDisturb && !value) {
      delay(1000)
      value = hasNotificationAccess(context)
    }
  }
  if (o.doNotDisturb && !granted) {
    MissingPermissionsCard(
      missing = listOf(Permission.NOTIFICATION_ACCESS),
      modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
      onFixed = { resumeTick++ },
    )
  }
  DndDisplayEditor(
    doNotDisturb = o.doNotDisturb,
    dnd = o::dnd,
    onToggleDnd = { onChange(profile.copy(options = o.with(ProfileOption.DO_NOT_DISTURB, it))) },
    onSetDnd = { k, v -> onChange(profile.copy(options = o.withDnd(k, v))) },
    dndField = FieldKeys.option(profile.id, ProfileOption.DO_NOT_DISTURB),
    keyField = { FieldKeys.dnd(profile.id, it) },
    dndDescription = stringResource(R.string.option_dnd_desc),
    status = status,
    isPending = isPending,
  )
}

/** Shared Do Not Disturb editor for both profiles and Dumbphone mode (#66). */
@Composable
fun DndDisplayEditor(
  doNotDisturb: Boolean,
  dnd: (DndKey) -> Int,
  onToggleDnd: (Boolean) -> Unit,
  onSetDnd: (DndKey, Int) -> Unit,
  dndField: String,
  keyField: (DndKey) -> String,
  dndDescription: String,
  status: StatusSlot = NoStatus,
  isPending: (field: String) -> Boolean = { false },
) {
  val context = LocalContext.current
  @Composable
  fun Toggle(k: DndKey, desc: Int, title: String = ChangeText.dndTitle(context, k)) {
    val field = keyField(k)
    val on = dnd(k) == 1
    val locked = isPending(field)
    SwitchSettingRow(
      title = title,
      subtitle = stringResource(desc),
      checked = on,
      enabled = !locked,
      onCheckedChange = { onSetDnd(k, if (it) 1 else 0) },
    )
    GroupStatus { status(field) }
  }

  Column(Modifier.padding(top = 8.dp)) {
    Group {
      SwitchSettingRow(
        title = ChangeText.optionTitle(context, ProfileOption.DO_NOT_DISTURB),
        subtitle = dndDescription,
        checked = doNotDisturb,
        enabled = !isPending(dndField),
        onCheckedChange = onToggleDnd,
      )
      GroupStatus { status(dndField) }
    }
    // Mode settings only exist while the option is on: they go with it.
    AnimatedVisibility(visible = doNotDisturb) {
      Column {
        SectionHeader(stringResource(R.string.dnd_notifications))
        Group {
          Toggle(DndKey.ALLOW_ALL_NOTIFICATIONS, R.string.dnd_allow_all_notifications_desc)
        }
        SectionHeader(stringResource(R.string.dnd_display))
        Group {
          Toggle(DndKey.GRAYSCALE, R.string.dnd_grayscale_desc)
          GroupSubOptions(visible = dnd(DndKey.GRAYSCALE) == 1) {
            Toggle(DndKey.GRAYSCALE_EXCEPT_CALLS, R.string.dnd_except_calls_desc, stringResource(R.string.dnd_except_calls))
          }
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
