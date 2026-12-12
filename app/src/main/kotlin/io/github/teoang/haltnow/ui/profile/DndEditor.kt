package io.github.teoang.haltnow.ui.profile

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Alarm
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.Contrast
import androidx.compose.material.icons.rounded.People
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import io.github.teoang.haltnow.R
import io.github.teoang.haltnow.core.Conversations
import io.github.teoang.haltnow.core.DndKey
import io.github.teoang.haltnow.core.DndPage
import io.github.teoang.haltnow.core.Profile
import io.github.teoang.haltnow.core.Senders
import io.github.teoang.haltnow.core.dnd
import io.github.teoang.haltnow.core.withDnd
import io.github.teoang.haltnow.ui.components.ChangeText
import io.github.teoang.haltnow.ui.components.Group
import io.github.teoang.haltnow.ui.components.SectionHeader
import io.github.teoang.haltnow.ui.components.SettingRow

/** Title of a Do Not Disturb settings page. */
fun dndPageTitle(page: DndPage): Int = when (page) {
  DndPage.PEOPLE -> R.string.dnd_people
  DndPage.APPS -> R.string.dnd_apps
  DndPage.OTHER -> R.string.dnd_other
  DndPage.DISPLAY -> R.string.dnd_display
  DndPage.FILTERED -> R.string.dnd_filtered
}

/** The page a sub-page goes back to, null for the options. */
fun DndPage.parent(): DndPage? = if (this == DndPage.FILTERED) DndPage.DISPLAY else null

/**
 * The entries to a profile's Do Not Disturb pages, under the option, laid out like Android's
 * mode settings (#64): filters first, then display settings.
 */
@Composable
fun DndEntries(profile: Profile, onOpen: (DndPage) -> Unit) {
  val context = LocalContext.current
  val o = profile.options
  fun on(k: DndKey) = o.dnd(k) == 1
  SectionHeader(stringResource(R.string.dnd_filters_header))
  Group {
    SettingRow(
      stringResource(R.string.dnd_people),
      subtitle = stringResource(
        R.string.dnd_people_summary,
        ChangeText.sendersText(context, o.dnd(DndKey.CALLS)),
        ChangeText.sendersText(context, o.dnd(DndKey.MESSAGES)),
      ),
      icon = Icons.Rounded.People,
      onClick = { onOpen(DndPage.PEOPLE) },
      trailing = { Chevron() },
    )
    SettingRow(
      stringResource(R.string.dnd_apps),
      subtitle = stringResource(if (on(DndKey.PRIORITY_APPS)) R.string.dnd_apps_on else R.string.dnd_apps_off),
      icon = Icons.Rounded.Apps,
      onClick = { onOpen(DndPage.APPS) },
      trailing = { Chevron() },
    )
    val allowed = DndKey.entries.filter { it.page == DndPage.OTHER && on(it) }
    SettingRow(
      stringResource(R.string.dnd_other),
      subtitle = if (allowed.isEmpty()) stringResource(R.string.dnd_nothing)
      else stringResource(R.string.dnd_can_interrupt, allowed.joinToString(", ") { ChangeText.dndTitle(context, it) }),
      icon = Icons.Rounded.Alarm,
      onClick = { onOpen(DndPage.OTHER) },
      trailing = { Chevron() },
    )
  }
  SectionHeader(stringResource(R.string.dnd_more_header))
  Group {
    val effects = DndKey.entries.filter { it.page == DndPage.DISPLAY && on(it) }
    SettingRow(
      stringResource(R.string.dnd_display),
      subtitle = if (effects.isEmpty()) stringResource(R.string.dnd_display_none)
      else effects.joinToString(", ") { ChangeText.dndTitle(context, it) },
      icon = Icons.Rounded.Contrast,
      onClick = { onOpen(DndPage.DISPLAY) },
      trailing = { Chevron() },
    )
  }
  Spacer(Modifier.height(8.dp))
}

/** One page of a profile's Do Not Disturb settings. */
@Composable
fun DndEditor(profile: Profile, page: DndPage, onChange: (Profile) -> Unit, onOpen: (DndPage) -> Unit, status: StatusSlot) {
  val context = LocalContext.current
  val o = profile.options
  fun set(k: DndKey, v: Int) = onChange(profile.copy(options = o.withDnd(k, v)))
  @Composable
  fun Toggle(k: DndKey, desc: Int?) {
    val on = o.dnd(k) == 1
    SettingRow(
      ChangeText.dndTitle(context, k),
      subtitle = desc?.let { stringResource(it) },
      onClick = { set(k, if (on) 0 else 1) },
      trailing = { Switch(checked = on, onCheckedChange = { set(k, if (it) 1 else 0) }) },
    )
    Column(Modifier.padding(horizontal = 16.dp)) { status("p/${profile.id}/dnd/${k.name}") }
  }
  @Composable
  fun Choice(k: DndKey, values: List<Int>, label: (Int) -> String) {
    val current = o.dnd(k)
    values.forEach { v ->
      Row(
        Modifier.fillMaxWidth()
          .selectable(selected = v == current, role = Role.RadioButton, onClick = { set(k, v) })
          .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
      ) {
        RadioButton(selected = v == current, onClick = null)
        Text(label(v), style = MaterialTheme.typography.bodyLarge)
      }
    }
    Column(Modifier.padding(horizontal = 16.dp)) { status("p/${profile.id}/dnd/${k.name}") }
  }

  Column(Modifier.padding(top = 8.dp), verticalArrangement = Arrangement.spacedBy(0.dp)) {
    when (page) {
      DndPage.PEOPLE -> {
        SectionHeader(stringResource(R.string.dnd_section_conversations))
        Group { Choice(DndKey.CONVERSATIONS, Conversations.all) { ChangeText.conversationsText(context, it) } }
        SectionHeader(stringResource(R.string.dnd_section_calls))
        Group {
          Choice(DndKey.CALLS, Senders.all) { ChangeText.sendersText(context, it) }
          Toggle(DndKey.REPEAT_CALLERS, R.string.dnd_repeat_callers_desc)
        }
        SectionHeader(stringResource(R.string.dnd_section_messages))
        Group { Choice(DndKey.MESSAGES, Senders.all) { ChangeText.sendersText(context, it) } }
      }
      DndPage.APPS -> Group { Toggle(DndKey.PRIORITY_APPS, R.string.dnd_priority_apps_desc) }
      DndPage.OTHER -> Group {
        Toggle(DndKey.ALARMS, null)
        Toggle(DndKey.MEDIA, R.string.dnd_media_desc)
        Toggle(DndKey.TOUCH_SOUNDS, R.string.dnd_touch_desc)
        Toggle(DndKey.REMINDERS, null)
        Toggle(DndKey.EVENTS, null)
      }
      DndPage.DISPLAY -> {
        SectionHeader(stringResource(R.string.dnd_display_options))
        Group {
          SettingRow(
            stringResource(R.string.dnd_filtered),
            subtitle = stringResource(R.string.dnd_filtered_desc),
            onClick = { onOpen(DndPage.FILTERED) },
            trailing = { Chevron() },
          )
        }
        Spacer(Modifier.height(16.dp))
        Group {
          Toggle(DndKey.GRAYSCALE, R.string.dnd_grayscale_desc)
          Toggle(DndKey.KEEP_SCREEN_DARK, R.string.dnd_dark_screen_desc)
          Toggle(DndKey.DIM_WALLPAPER, R.string.dnd_dim_wallpaper_desc)
          Toggle(DndKey.DARK_THEME, R.string.dnd_dark_theme_desc)
        }
      }
      DndPage.FILTERED -> {
        SectionHeader(stringResource(R.string.dnd_screen_off))
        Group {
          Toggle(DndKey.HIDE_FULL_SCREEN, null)
          Toggle(DndKey.HIDE_AMBIENT, null)
        }
        SectionHeader(stringResource(R.string.dnd_screen_on))
        Group {
          Toggle(DndKey.HIDE_BADGES, null)
          Toggle(DndKey.HIDE_STATUS_BAR, null)
          Toggle(DndKey.HIDE_PEEK, null)
          Toggle(DndKey.HIDE_NOTIFICATION_LIST, null)
        }
      }
    }
  }
}

@Composable
private fun Chevron() = Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
