package io.github.teoang.haltnow.ui.stats

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.teoang.haltnow.R
import io.github.teoang.haltnow.core.BlockGroup
import io.github.teoang.haltnow.core.Permission
import io.github.teoang.haltnow.core.Stats
import io.github.teoang.haltnow.ui.MainViewModel
import io.github.teoang.haltnow.ui.components.AppIcon
import io.github.teoang.haltnow.ui.components.BackTopBar
import io.github.teoang.haltnow.ui.components.CardShape
import io.github.teoang.haltnow.ui.components.Format
import io.github.teoang.haltnow.ui.components.ScreenScaffold
import io.github.teoang.haltnow.ui.components.Segments
import io.github.teoang.haltnow.ui.components.segmentTick
import io.github.teoang.haltnow.ui.home.MissingPermissionsCard
import io.github.teoang.haltnow.ui.theme.LocalHaltColors
import java.time.format.TextStyle
import java.util.Locale
import kotlin.math.abs

/**
 * Statistics (a screen of the navigation bar): screen time, unlocks and blocked attempts for
 * today, the last 7 days or the last 30, against the period before. All of it stays on the phone.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StatsScreen(vm: MainViewModel) {
  val context = LocalContext.current
  val log by vm.stats.collectAsStateWithLifecycle()
  val state by vm.state.collectAsStateWithLifecycle()
  var period by rememberSaveable { mutableStateOf(Stats.Period.TODAY) }
  var access by remember { mutableStateOf(vm.hasUsageAccess()) }
  LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
    access = vm.hasUsageAccess()
    vm.refreshStats()
  }
  val today = remember(log) { vm.statsToday() }
  val s = remember(log, period, today) { Stats.summary(log, period, today) }
  val scroll = TopAppBarDefaults.pinnedScrollBehavior()

  val labels: List<String> = remember(context, LocalConfiguration.current, period, today, state.settings.dayStartMinute) {
    when (period) {
      // Hour slots count from the start of the day: label the clock hours 0, 6, 12, 18.
      Stats.Period.TODAY -> List(24) { i ->
        val hour = (state.settings.dayStartMinute / 60 + i) % 24
        if (hour % 6 == 0) Format.hour(context, hour) else ""
      }
      Stats.Period.WEEK -> s.days.map { it.dayOfWeek.getDisplayName(TextStyle.NARROW, Locale.getDefault()) }
      Stats.Period.MONTH -> s.days.mapIndexed { i, d -> if (i % 7 == 0 || i == s.days.lastIndex) d.dayOfMonth.toString() else "" }
    }
  }
  val perDay = period != Stats.Period.TODAY
  val vsRes = when (period) {
    Stats.Period.TODAY -> R.string.stats_vs_yesterday
    Stats.Period.WEEK -> R.string.stats_vs_last_week
    Stats.Period.MONTH -> R.string.stats_vs_last_month
  }
  val sameText = stringResource(R.string.stats_same)
  @Composable
  fun compare(now: Long?, before: Long?, format: (Long) -> String): String? {
    if (now == null || before == null) return null
    val d = now - before
    if (d == 0L) return sameText
    return stringResource(vsRes, (if (d > 0) "+" else "−") + format(abs(d)))
  }

  ScreenScaffold(
    modifier = Modifier.nestedScroll(scroll.nestedScrollConnection),
    topBar = { BackTopBar(stringResource(R.string.stats_title), null, scroll) },
  ) { padding ->
    LazyColumn(
      contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = padding.calculateTopPadding(), bottom = padding.calculateBottomPadding() + 24.dp),
      verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
      item("period") {
        val periods = Stats.Period.entries
        val tick = segmentTick()
        Segments(
          labels = periods.map {
            stringResource(
              when (it) {
                Stats.Period.TODAY -> R.string.stats_today
                Stats.Period.WEEK -> R.string.stats_week
                Stats.Period.MONTH -> R.string.stats_month
              },
            )
          },
          selected = periods.indexOf(period),
          onSelect = { i -> if (periods[i] != period) tick(); period = periods[i] },
          modifier = Modifier.padding(bottom = 6.dp),
        )
      }
      if (!access) item("access") { MissingPermissionsCard(listOf(Permission.USAGE_ACCESS)) }
      item("numbers") {
        Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
          Number(
            title = stringResource(R.string.stats_screen_time),
            value = s.screenMs?.let { Format.hoursMinutes(context, it) },
            perDay = perDay,
            comparison = compare(s.screenMs, s.previousScreenMs) { Format.hoursMinutes(context, it) },
            modifier = Modifier.weight(1f).fillMaxHeight(),
            shape = RoundedCornerShape(topStart = 28.dp, bottomStart = 28.dp, topEnd = 8.dp, bottomEnd = 8.dp),
          )
          Number(
            title = stringResource(R.string.stats_unlocks),
            value = s.unlocks?.toString(),
            perDay = perDay,
            comparison = compare(s.unlocks?.toLong(), s.previousUnlocks?.toLong()) { it.toString() },
            modifier = Modifier.weight(1f).fillMaxHeight(),
            shape = RoundedCornerShape(topStart = 8.dp, bottomStart = 8.dp, topEnd = 28.dp, bottomEnd = 28.dp),
          )
        }
      }
      item("blocked") {
        val total = s.blocked.values.sum()
        val hasData = s.screenMs != null || s.blocked.isNotEmpty()
        StatCard {
          Number(
            title = stringResource(R.string.stats_blocked),
            value = if (hasData) total.toString() else null,
            perDay = perDay,
            comparison = compare(if (hasData) total.toLong() else null, s.previousBlocked?.toLong()) { it.toString() },
            card = false,
          )
          if (total > 0) {
            Text(
              stringResource(
                R.string.stats_blocked_split,
                s.blocked[BlockGroup.APP] ?: 0,
                s.blocked[BlockGroup.SITE] ?: 0,
                s.blocked[BlockGroup.SHORT_VIDEO] ?: 0,
              ),
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
          Spacer(Modifier.height(12.dp))
          Bars(s.blockedBars.map { it?.toFloat() }, labels, MaterialTheme.colorScheme.tertiary)
        }
      }
      item("screen_chart") {
        StatCard {
          ChartTitle(stringResource(if (perDay) R.string.stats_by_day_screen else R.string.stats_by_hour_screen))
          Bars(s.screenBars.map { it?.toFloat() }, labels, MaterialTheme.colorScheme.primary)
        }
      }
      item("unlock_chart") {
        StatCard {
          ChartTitle(stringResource(if (perDay) R.string.stats_by_day_unlocks else R.string.stats_by_hour_unlocks))
          Bars(s.unlockBars.map { it?.toFloat() }, labels, MaterialTheme.colorScheme.primary)
        }
      }
      if (s.topApps.isNotEmpty()) {
        item("top_apps") {
          StatCard {
            ChartTitle(stringResource(R.string.stats_top_apps))
            val max = s.topApps.first().second.coerceAtLeast(1L)
            s.topApps.forEach { (pkg, ms) -> AppRow(pkg, vm.label(pkg), ms.toFloat() / max, Format.hoursMinutes(context, ms)) }
          }
        }
      }
      item("private") {
        Text(
          stringResource(R.string.stats_private),
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          textAlign = TextAlign.Center,
          modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
        )
      }
    }
  }
}

@Composable
private fun StatCard(content: @Composable () -> Unit) {
  Card(
    modifier = Modifier.fillMaxWidth(),
    colors = CardDefaults.cardColors(containerColor = LocalHaltColors.current.card, contentColor = MaterialTheme.colorScheme.onSurface),
    shape = CardShape,
  ) {
    Column(Modifier.padding(16.dp)) { content() }
  }
}

@Composable
private fun ChartTitle(text: String) {
  Text(text, style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(bottom = 12.dp))
}

/** A big number with its title, "per day" for week and month, and the change from the period before. */
@Composable
private fun Number(
  title: String,
  value: String?,
  perDay: Boolean,
  comparison: String?,
  modifier: Modifier = Modifier,
  card: Boolean = true,
  shape: Shape = CardShape,
) {
  val body: @Composable () -> Unit = {
    Text(title, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    Text(
      value ?: stringResource(R.string.stats_no_data),
      style = if (value != null) MaterialTheme.typography.headlineMedium else MaterialTheme.typography.titleMedium,
    )
    val lines = listOfNotNull(if (perDay && value != null) stringResource(R.string.stats_per_day) else null, comparison)
    if (lines.isNotEmpty()) {
      Text(lines.joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
  }
  if (!card) return Column(modifier) { body() }
  Card(
    modifier = modifier,
    colors = CardDefaults.cardColors(containerColor = LocalHaltColors.current.card, contentColor = MaterialTheme.colorScheme.onSurface),
    shape = shape,
  ) {
    Column(Modifier.fillMaxWidth().padding(16.dp)) { body() }
  }
}

/** Bar chart: one bar per value, empty slots (no data) faint, labels under the bars. */
@Composable
private fun Bars(values: List<Float?>, labels: List<String>, color: Color) {
  val max = values.filterNotNull().maxOrNull()?.takeIf { it > 0f } ?: 1f
  val gap = if (values.size > 10) 3.dp else 10.dp
  Spacer(
    Modifier.fillMaxWidth().height(108.dp).drawBehind {
      val space = gap.toPx()
      val width = (size.width - space * (values.size - 1)) / values.size
      val corner = CornerRadius(minOf(8.dp.toPx(), width / 2))
      values.forEachIndexed { i, v ->
        val h = (size.height * ((v ?: 0f) / max)).coerceIn(6.dp.toPx(), size.height)
        drawRoundRect(
          if (v == null || v == 0f) color.copy(alpha = 0.2f) else color,
          topLeft = Offset(i * (width + space), size.height - h),
          size = Size(width, h),
          cornerRadius = corner,
        )
      }
    },
  )
  Row(Modifier.fillMaxWidth().padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(gap)) {
    labels.forEach {
      Text(
        it,
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = 1,
        softWrap = false,
        overflow = TextOverflow.Visible,
        textAlign = TextAlign.Center,
        // Wider than its bar ("12 AM"), still centered under it.
        modifier = Modifier.weight(1f).wrapContentWidth(unbounded = true),
      )
    }
  }
}

@Composable
private fun AppRow(pkg: String, label: String, fraction: Float, time: String) {
  Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
    AppIcon(pkg, size = 38.dp)
    Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
      Text(label, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
      Box(
        Modifier
          .padding(top = 4.dp)
          .fillMaxWidth(fraction.coerceIn(0.02f, 1f))
          .height(8.dp)
          .clip(RoundedCornerShape(4.dp))
          .background(MaterialTheme.colorScheme.primary),
      )
    }
    Text(time, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.width(80.dp), textAlign = TextAlign.End)
  }
}
