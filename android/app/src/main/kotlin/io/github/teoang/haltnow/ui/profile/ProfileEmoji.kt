package io.github.teoang.haltnow.ui.profile

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.teoang.haltnow.R
import io.github.teoang.haltnow.ui.components.EmojiImage
import io.github.teoang.haltnow.ui.components.groupShape
import io.github.teoang.haltnow.ui.components.segmentTick
import io.github.teoang.haltnow.ui.theme.LocalHaltColors

/** The emojis a profile can have, by group. */
object ProfileEmojis {
  /** Seven each: one row per group. */
  val groups: List<Pair<Int, List<String>>> = listOf(
    R.string.emoji_blocking to listOf("🛑", "🚫", "⛔", "🔒", "📵", "✋", "🛡️"),
    R.string.emoji_productivity to listOf("💼", "💻", "🎯", "✅", "📈", "⏱️", "🧠"),
    R.string.emoji_wellbeing to listOf("🧘", "🌿", "😴", "🌙", "☀️", "🍵", "🌊"),
    R.string.emoji_study to listOf("📚", "📖", "✏️", "📝", "🎓", "💡", "🔬"),
    R.string.emoji_activities to listOf("🏃", "🚴", "🏋️", "⚽", "🎨", "🎸", "🎮"),
  )

  private val images: Map<String, Int> = groups.flatMap { it.second }.map(::plain).zip(
    listOf(
      R.drawable.emoji_1f6d1, R.drawable.emoji_1f6ab, R.drawable.emoji_26d4, R.drawable.emoji_1f512, R.drawable.emoji_1f4f5, R.drawable.emoji_270b, R.drawable.emoji_1f6e1,
      R.drawable.emoji_1f4bc, R.drawable.emoji_1f4bb, R.drawable.emoji_1f3af, R.drawable.emoji_2705, R.drawable.emoji_1f4c8, R.drawable.emoji_23f1, R.drawable.emoji_1f9e0,
      R.drawable.emoji_1f9d8, R.drawable.emoji_1f33f, R.drawable.emoji_1f634, R.drawable.emoji_1f319, R.drawable.emoji_2600, R.drawable.emoji_1f375, R.drawable.emoji_1f30a,
      R.drawable.emoji_1f4da, R.drawable.emoji_1f4d6, R.drawable.emoji_270f, R.drawable.emoji_1f4dd, R.drawable.emoji_1f393, R.drawable.emoji_1f4a1, R.drawable.emoji_1f52c,
      R.drawable.emoji_1f3c3, R.drawable.emoji_1f6b4, R.drawable.emoji_1f3cb, R.drawable.emoji_26bd, R.drawable.emoji_1f3a8, R.drawable.emoji_1f3b8, R.drawable.emoji_1f3ae,
    ),
  ).toMap()

  /** Without the invisible mark that asks for the color version: a backup may lack it. */
  private fun plain(emoji: String) = emoji.replace("\uFE0F", "")

  /** The bundled image of [emoji] (Google's Noto 3D set), or null for one that isn't in the picker. */
  fun image(emoji: String): Int? = images[plain(emoji)]

  /** Picked for a new profile until the user chooses another. */
  const val DEFAULT = "🛑"
}

/** The picker: one card per group. [container] is the card's color, lighter than what is behind it. */
@Composable
fun EmojiPicker(
  selected: String?,
  onSelect: (String) -> Unit,
  modifier: Modifier = Modifier,
  container: Color = LocalHaltColors.current.card,
) {
  val tick = segmentTick()
  val colors = MaterialTheme.colorScheme
  Column(modifier, verticalArrangement = Arrangement.spacedBy(3.dp)) {
    ProfileEmojis.groups.forEachIndexed { g, (title, emojis) ->
      Column(
        Modifier.background(container, groupShape(g, ProfileEmojis.groups.size)).padding(start = 10.dp, end = 10.dp, top = 9.dp, bottom = 7.dp),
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
          emojis.forEach { e ->
            val on = e == selected
            Box(
              Modifier
                .weight(1f)
                .aspectRatio(1f)
                .clip(CircleShape)
                .then(if (on) Modifier.background(colors.primaryContainer).border(2.5.dp, colors.primary, CircleShape) else Modifier)
                .semantics { contentDescription = e }
                .selectable(on, role = Role.RadioButton) {
                  if (!on) tick()
                  onSelect(e)
                },
              contentAlignment = Alignment.Center,
            ) { EmojiImage(e, 32.dp, async = true) }
          }
        }
      }
    }
  }
}
