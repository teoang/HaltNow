package io.github.teoang.haltnow.ui.profile

import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.teoang.haltnow.R
import io.github.teoang.haltnow.ui.components.segmentTick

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

  /** Picked for a new profile until the user chooses another. */
  const val DEFAULT = "🛑"
}

/** A profile's name as shown in lists: "🛑 Work". */
fun displayName(emoji: String?, name: String) = if (emoji.isNullOrEmpty()) name else "$emoji $name"

@Composable
fun EmojiPicker(selected: String?, onSelect: (String) -> Unit, modifier: Modifier = Modifier) {
  val tick = segmentTick()
  Column(modifier, verticalArrangement = Arrangement.spacedBy(12.dp)) {
    ProfileEmojis.groups.forEach { (title, emojis) ->
      Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(stringResource(title), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
        // Seven tiles sharing the width, so a group is one row on any screen.
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
          emojis.forEach { e ->
            val on = e == selected
            val shape = RoundedCornerShape(12.dp)
            Surface(
              color = if (on) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent,
              shape = shape,
              modifier = Modifier
                .weight(1f)
                .aspectRatio(1f)
                .clip(shape)
                .then(if (on) Modifier.border(2.dp, MaterialTheme.colorScheme.primary, shape) else Modifier)
                .selectable(on, role = Role.RadioButton) {
                  if (!on) tick()
                  onSelect(e)
                },
            ) {
              Box(contentAlignment = Alignment.Center) { Text(e, fontSize = 24.sp, modifier = Modifier.padding(2.dp)) }
            }
          }
        }
      }
    }
  }
}
