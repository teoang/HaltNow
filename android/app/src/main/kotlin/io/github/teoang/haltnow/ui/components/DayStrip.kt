package io.github.teoang.haltnow.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.teoang.haltnow.core.MINUTES_PER_DAY
import io.github.teoang.haltnow.core.Profile
import io.github.teoang.haltnow.core.Schedule
import java.time.DayOfWeek
import java.time.Instant
import java.time.ZoneId
import java.time.format.TextStyle
import java.util.Locale

/**
 * Today in one bar, from the start of the day chosen in Settings: the parts the profile blocks and
 * where the day is now. The lines above say the same in words, so screen readers skip it.
 */
@Composable
fun DayStrip(
  profile: Profile,
  now: Long,
  dayStartMinute: Int,
  track: Color,
  part: Color,
  nowLine: Color,
  behind: Color,
  modifier: Modifier = Modifier,
) {
  val time = remember(now / 60_000) { Instant.ofEpochMilli(now).atZone(ZoneId.systemDefault()) }
  val day = today(now, dayStartMinute)
  val minute = (time.hour * 60 + time.minute - dayStartMinute + MINUTES_PER_DAY) % MINUTES_PER_DAY
  val parts = remember(profile.days, profile.windows, day, dayStartMinute) { Schedule.dayParts(profile, day, dayStartMinute) }
  Spacer(
    modifier.fillMaxWidth().height(20.dp).clearAndSetSemantics {}.drawBehind {
      val bar = 10.dp.toPx()
      val top = (size.height - bar) / 2
      val round = CornerRadius(bar / 2)
      drawRoundRect(track, Offset(0f, top), Size(size.width, bar), round)
      for (p in parts) {
        val from = size.width * p.startMinute / MINUTES_PER_DAY
        // A few minutes still show as a dot.
        val width = (size.width * (p.endMinute - p.startMinute) / MINUTES_PER_DAY).coerceAtLeast(bar)
        drawRoundRect(part, Offset(from.coerceAtMost(size.width - width), top), Size(width, bar), round)
      }
      val line = 4.dp.toPx()
      val gap = 3.dp.toPx()
      val x = (size.width * minute / MINUTES_PER_DAY - line / 2).coerceIn(0f, size.width - line)
      drawRect(behind, Offset(x - gap, top), Size(line + gap * 2, bar))
      drawRoundRect(nowLine, Offset(x, 0f), Size(line, size.height), CornerRadius(line / 2))
    },
  )
}

/** The day it is now, 1 = Monday, with days starting at [dayStartMinute]. */
@Composable
private fun today(now: Long, dayStartMinute: Int): Int = remember(now / 60_000, dayStartMinute) {
  Schedule.dayKey(Instant.ofEpochMilli(now).atZone(ZoneId.systemDefault()), dayStartMinute).dayOfWeek.value
}

/**
 * The week in one bar, from the first day set on the phone: the days the profile blocks and a line
 * under today. Screen readers get [spoken] instead, which has the hours of the [DayStrip] too.
 */
@Composable
fun WeekStrip(
  days: Set<Int>,
  now: Long,
  dayStartMinute: Int,
  spoken: String,
  track: Color,
  onTrack: Color,
  part: Color,
  onPart: Color,
  todayLine: Color,
  modifier: Modifier = Modifier,
) {
  val today = today(now, dayStartMinute)
  val week = remember(LocalConfiguration.current) {
    val locale = Locale.getDefault()
    Format.weekDays().map { it to DayOfWeek.of(it).getDisplayName(TextStyle.NARROW, locale) }
  }
  Row(
    modifier.fillMaxWidth().clearAndSetSemantics { contentDescription = spoken },
    horizontalArrangement = Arrangement.spacedBy(2.dp),
  ) {
    week.forEachIndexed { i, (day, letter) ->
      val on = day in days
      Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
          Modifier.fillMaxWidth().heightIn(min = 22.dp).background(if (on) part else track, StripShapes[i]),
          contentAlignment = Alignment.Center,
        ) {
          Text(
            letter,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = if (day == today) FontWeight.ExtraBold else FontWeight.SemiBold,
            color = if (on) onPart else onTrack,
            maxLines = 1,
            softWrap = false,
          )
        }
        Spacer(
          Modifier.padding(top = 3.dp).size(14.dp, 3.dp).drawBehind {
            if (day == today) drawRoundRect(todayLine, cornerRadius = CornerRadius(size.height / 2))
          },
        )
      }
    }
  }
}

/** The seven days as one bar [height] tall: round at its ends, nearly straight where the days touch. */
fun weekShapes(height: Dp): List<Shape> {
  val end = height / 2
  val join = 4.dp
  val middle = RoundedCornerShape(join)
  return listOf(RoundedCornerShape(topStart = end, bottomStart = end, topEnd = join, bottomEnd = join)) +
    List(5) { middle } +
    RoundedCornerShape(topStart = join, bottomStart = join, topEnd = end, bottomEnd = end)
}

private val StripShapes = weekShapes(22.dp)
