package io.github.teoang.haltnow.ui.profile

import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.teoang.haltnow.R
import io.github.teoang.haltnow.ui.components.groupShape
import io.github.teoang.haltnow.ui.components.segmentTick
import io.github.teoang.haltnow.ui.theme.LocalHaltColors

/** A profile's Material Symbols Rounded icon: outlined while idle, filled when active or in Android Modes. */
data class ProfileIcon(
  val id: String,
  @DrawableRes val outlined: Int,
  @DrawableRes val filled: Int = outlined,
)

/** The 35 Material Symbols Rounded profile icons, by group, plus compatibility with legacy emoji values. */
object ProfileIcons {

  private val shield = ProfileIcon("shield", R.drawable.ic_profile_shield, R.drawable.ic_profile_shield_filled)

  /** Seven each: one row per group. */
  val groups: List<Pair<Int, List<ProfileIcon>>> = listOf(
    R.string.emoji_blocking to listOf(
      shield,
      ProfileIcon("block", R.drawable.ic_profile_block, R.drawable.ic_profile_block_filled),
      ProfileIcon("do_not_disturb_on", R.drawable.ic_profile_do_not_disturb_on, R.drawable.ic_profile_do_not_disturb_on_filled),
      ProfileIcon("lock", R.drawable.ic_profile_lock, R.drawable.ic_profile_lock_filled),
      ProfileIcon("phonelink_erase", R.drawable.ic_profile_phonelink_erase, R.drawable.ic_profile_phonelink_erase_filled),
      ProfileIcon("front_hand", R.drawable.ic_profile_front_hand, R.drawable.ic_profile_front_hand_filled),
      ProfileIcon("home", R.drawable.ic_profile_home, R.drawable.ic_profile_home_filled),
    ),
    R.string.emoji_productivity to listOf(
      ProfileIcon("work", R.drawable.ic_profile_work, R.drawable.ic_profile_work_filled),
      ProfileIcon("laptop_mac", R.drawable.ic_profile_laptop_mac, R.drawable.ic_profile_laptop_mac_filled),
      ProfileIcon("target", R.drawable.ic_profile_target),
      ProfileIcon("check_circle", R.drawable.ic_profile_check_circle, R.drawable.ic_profile_check_circle_filled),
      ProfileIcon("trending_up", R.drawable.ic_profile_trending_up),
      ProfileIcon("timer", R.drawable.ic_profile_timer, R.drawable.ic_profile_timer_filled),
      ProfileIcon("psychology", R.drawable.ic_profile_psychology, R.drawable.ic_profile_psychology_filled),
    ),
    R.string.emoji_wellbeing to listOf(
      ProfileIcon("self_improvement", R.drawable.ic_profile_self_improvement),
      ProfileIcon("eco", R.drawable.ic_profile_eco, R.drawable.ic_profile_eco_filled),
      ProfileIcon("bedtime", R.drawable.ic_profile_bedtime, R.drawable.ic_profile_bedtime_filled),
      ProfileIcon("nights_stay", R.drawable.ic_profile_nights_stay, R.drawable.ic_profile_nights_stay_filled),
      ProfileIcon("light_mode", R.drawable.ic_profile_light_mode, R.drawable.ic_profile_light_mode_filled),
      ProfileIcon("local_cafe", R.drawable.ic_profile_local_cafe, R.drawable.ic_profile_local_cafe_filled),
      ProfileIcon("waves", R.drawable.ic_profile_waves),
    ),
    R.string.emoji_study to listOf(
      ProfileIcon("auto_stories", R.drawable.ic_profile_auto_stories, R.drawable.ic_profile_auto_stories_filled),
      ProfileIcon("menu_book", R.drawable.ic_profile_menu_book, R.drawable.ic_profile_menu_book_filled),
      ProfileIcon("edit", R.drawable.ic_profile_edit, R.drawable.ic_profile_edit_filled),
      ProfileIcon("description", R.drawable.ic_profile_description, R.drawable.ic_profile_description_filled),
      ProfileIcon("school", R.drawable.ic_profile_school, R.drawable.ic_profile_school_filled),
      ProfileIcon("lightbulb", R.drawable.ic_profile_lightbulb, R.drawable.ic_profile_lightbulb_filled),
      ProfileIcon("science", R.drawable.ic_profile_science, R.drawable.ic_profile_science_filled),
    ),
    R.string.emoji_activities to listOf(
      ProfileIcon("directions_run", R.drawable.ic_profile_directions_run),
      ProfileIcon("directions_bike", R.drawable.ic_profile_directions_bike),
      ProfileIcon("fitness_center", R.drawable.ic_profile_fitness_center),
      ProfileIcon("sports_soccer", R.drawable.ic_profile_sports_soccer),
      ProfileIcon("palette", R.drawable.ic_profile_palette, R.drawable.ic_profile_palette_filled),
      ProfileIcon("music_note", R.drawable.ic_profile_music_note),
      ProfileIcon("sports_esports", R.drawable.ic_profile_sports_esports, R.drawable.ic_profile_sports_esports_filled),
    ),
  )

  private val byId: Map<String, ProfileIcon> = groups.flatMap { it.second }.associateBy { it.id }

  /** Maps emoji strings stored by older versions or backups onto the matching Material Symbol. */
  private val legacyEmoji: Map<String, String> = mapOf(
    "🛑" to "shield", "🚫" to "block", "⛔" to "do_not_disturb_on", "🔒" to "lock", "📵" to "phonelink_erase", "✋" to "front_hand", "🛡" to "shield", "🏠" to "home",
    "💼" to "work", "💻" to "laptop_mac", "🎯" to "target", "✅" to "check_circle", "📈" to "trending_up", "⏱" to "timer", "🧠" to "psychology",
    "🧘" to "self_improvement", "🌿" to "eco", "😴" to "bedtime", "🌙" to "nights_stay", "☀" to "light_mode", "🍵" to "local_cafe", "🌊" to "waves",
    "📚" to "auto_stories", "📖" to "menu_book", "✏" to "edit", "📝" to "description", "🎓" to "school", "💡" to "lightbulb", "🔬" to "science",
    "🏃" to "directions_run", "🚴" to "directions_bike", "🏋" to "fitness_center", "⚽" to "sports_soccer", "🎨" to "palette", "🎸" to "music_note", "🎮" to "sports_esports",
  )

  /** Picked for a new profile until the user chooses another. */
  const val DEFAULT = "shield"

  fun find(value: String?): ProfileIcon? {
    val clean = value?.replace("\uFE0F", "")?.takeIf { it.isNotEmpty() } ?: return null
    return byId[clean] ?: legacyEmoji[clean]?.let(byId::get)
  }

  /** Icon drawable for Android Modes (Do Not Disturb) and the status bar. */
  @DrawableRes
  fun modeIconRes(value: String?): Int = find(value)?.filled ?: R.drawable.ic_stat_haltnow
}

/** A profile's Material Symbol icon, outlined while idle and filled when [filled] is true. */
@Composable
fun ProfileIconImage(
  icon: String?,
  size: Dp,
  modifier: Modifier = Modifier,
  filled: Boolean = false,
  tint: Color = LocalContentColor.current,
) {
  val item = ProfileIcons.find(icon) ?: ProfileIcons.find(ProfileIcons.DEFAULT)!!
  Icon(
    painter = painterResource(if (filled) item.filled else item.outlined),
    contentDescription = null,
    tint = tint,
    modifier = modifier.size(size),
  )
}

/** The picker: one card per group. [container] is the card's color, lighter than what is behind it. */
@Composable
fun ProfileIconPicker(
  selected: String?,
  onSelect: (String) -> Unit,
  modifier: Modifier = Modifier,
  container: Color = LocalHaltColors.current.card,
) {
  val tick = segmentTick()
  val colors = MaterialTheme.colorScheme
  val selectedId = ProfileIcons.find(selected)?.id
  Column(modifier, verticalArrangement = Arrangement.spacedBy(3.dp)) {
    ProfileIcons.groups.forEachIndexed { g, (title, icons) ->
      Column(
        Modifier.background(container, groupShape(g, ProfileIcons.groups.size)).padding(start = 10.dp, end = 10.dp, top = 9.dp, bottom = 7.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
      ) {
        Text(
          stringResource(title),
          style = MaterialTheme.typography.labelLarge,
          color = colors.onSurfaceVariant,
          modifier = Modifier.padding(start = 8.dp),
        )
        // Seven tiles sharing the width, so a group is one row on any screen.
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
          icons.forEach { item ->
            val on = item.id == selectedId
            Box(
              Modifier
                .weight(1f)
                .aspectRatio(1f)
                .clip(CircleShape)
                .then(if (on) Modifier.background(colors.primaryContainer).border(2.5.dp, colors.primary, CircleShape) else Modifier)
                .semantics { contentDescription = item.id }
                .selectable(on, role = Role.RadioButton) {
                  if (!on) tick()
                  onSelect(item.id)
                },
              contentAlignment = Alignment.Center,
            ) {
              Icon(
                painter = painterResource(if (on) item.filled else item.outlined),
                contentDescription = null,
                tint = if (on) colors.onPrimaryContainer else colors.onSurface,
                modifier = Modifier.size(26.dp),
              )
            }
          }
        }
      }
    }
  }
}
