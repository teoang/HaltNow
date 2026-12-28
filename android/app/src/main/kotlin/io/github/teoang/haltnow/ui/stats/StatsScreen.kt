package io.github.teoang.haltnow.ui.stats

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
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
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.teoang.haltnow.R
import io.github.teoang.haltnow.core.BlockGroup
import io.github.teoang.haltnow.core.Permission
import io.github.teoang.haltnow.core.SetScreenTimeExcluded
import io.github.teoang.haltnow.core.Stats
import io.github.teoang.haltnow.ui.MainViewModel
import io.github.teoang.haltnow.ui.components.AppIcon
import io.github.teoang.haltnow.ui.components.AppIcons
import io.github.teoang.haltnow.ui.components.BackTopBar
import io.github.teoang.haltnow.ui.components.CardShape
import io.github.teoang.haltnow.ui.components.FieldStatus
import io.github.teoang.haltnow.ui.components.Format
import io.github.teoang.haltnow.ui.components.ScreenScaffold
import io.github.teoang.haltnow.ui.components.Segments
import io.github.teoang.haltnow.ui.components.SettingRow
import io.github.teoang.haltnow.ui.components.isSideways
import io.github.teoang.haltnow.ui.components.segmentTick
import io.github.teoang.haltnow.ui.home.MissingPermissionsCard
import io.github.teoang.haltnow.ui.navOnSide
import io.github.teoang.haltnow.ui.settings.ScreenTimeExcludedSheet
import io.github.teoang.haltnow.ui.settings.excludedScreenTimeSubtitle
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
  var period by rememberSaveable { mutableStateOf(vm.statsPeriod()) }
  var excludedSheet by rememberSaveable { mutableStateOf(false) }
  var showAllApps by rememberSaveable { mutableStateOf(false) }
  var access by remember { mutableStateOf(vm.hasUsageAccess()) }
  LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
    access = vm.hasUsageAccess()
    vm.refreshStats()
  }
  val excluded = state.settings.excludedFromScreenTime
  val today = remember(log) { vm.statsToday() }
  val s = remember(log, period, today, excluded) {
    Stats.summary(log, period, today, excluded = excluded, todayOverride = vm.todayStatsFor(excluded))
  }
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

  val periods = Stats.Period.entries
  val tick = segmentTick()
  val picker: @Composable (Modifier) -> Unit = { modifier ->
    Segments(
      container = LocalHaltColors.current.card,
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
      onSelect = { i ->
        val next = periods[i]
        if (next != period) {
          tick()
          period = next
          vm.setStatsPeriod(next)
        }
      },
      modifier = modifier,
    )
  }
  val hasData = s.screenMs != null || s.blocked.isNotEmpty()
  val totalBlocked = s.blocked.values.sum()
  val screenTime = Metric(
    title = stringResource(R.string.stats_screen_time),
    value = s.screenMs?.let { Format.hoursMinutes(context, it) },
    comparison = compare(s.screenMs?.div(60_000), s.previousScreenMs?.div(60_000)) {
      Format.hoursMinutes(context, it * 60_000)
    },
    bars = s.screenBars.map { it?.toFloat() },
    color = MaterialTheme.colorScheme.primary,
  )
  val unlocks = Metric(
    title = stringResource(R.string.stats_unlocks),
    value = s.unlocks?.toString(),
    comparison = compare(s.unlocks?.toLong(), s.previousUnlocks?.toLong()) { it.toString() },
    bars = s.unlockBars.map { it?.toFloat() },
    color = MaterialTheme.colorScheme.primary,
  )
  val blocked = Metric(
    title = stringResource(R.string.stats_blocked),
    value = if (hasData) totalBlocked.toString() else null,
    comparison = compare(if (hasData) totalBlocked.toLong() else null, s.previousBlocked?.toLong()) { it.toString() },
    bars = s.blockedBars.map { it?.toFloat() },
    color = MaterialTheme.colorScheme.tertiary,
    detail = if (totalBlocked > 0) {
      stringResource(
        R.string.stats_blocked_split,
        s.blocked[BlockGroup.APP] ?: 0,
        s.blocked[BlockGroup.SITE] ?: 0,
        s.blocked[BlockGroup.SHORT_VIDEO] ?: 0,
      )
    } else {
      null
    },
  )
  val topApps: @Composable (Modifier, Int) -> Unit = { modifier, columns ->
    StatCard(modifier) {
      Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(
          stringResource(R.string.stats_top_apps),
          style = MaterialTheme.typography.titleSmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          modifier = Modifier.weight(1f),
        )
        if (perDay) {
          Text(
            stringResource(R.string.stats_per_day),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
      }
      val max = s.topApps.first().second.coerceAtLeast(1L)
      val primary = s.topApps.filter { it.second >= RELEVANT_APP_MS }.ifEmpty { s.topApps }
      val extra = s.topApps.drop(primary.size)
      val renderRows: @Composable (List<Pair<String, Long>>) -> Unit = { items ->
        items.chunked(columns).forEach { row ->
          Row(horizontalArrangement = Arrangement.spacedBy(24.dp)) {
            row.forEach { (pkg, ms) ->
              Box(Modifier.weight(1f)) { AppRow(pkg, vm.label(pkg), ms.toFloat() / max, Format.hoursMinutes(context, ms)) }
            }
            repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
          }
        }
      }
      renderRows(primary)
      if (extra.isNotEmpty()) {
        AnimatedVisibility(visible = showAllApps) {
          Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            renderRows(extra)
          }
        }
        val arrow by animateFloatAsState(if (showAllApps) 180f else 0f, label = "expandApps")
        Row(
          Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable { showAllApps = !showAllApps }
            .padding(vertical = 6.dp),
          horizontalArrangement = Arrangement.Center,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Text(
            if (showAllApps) stringResource(R.string.stats_show_less)
            else stringResource(R.string.stats_show_more, extra.size),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.primary,
          )
          Spacer(Modifier.width(4.dp))
          Icon(
            painterResource(AppIcons.ExpandMore),
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(18.dp).rotate(arrow),
          )
        }
      }
    }
  }

  BoxWithConstraints {
    val wide = navOnSide()
    val text = LocalDensity.current.fontScale.coerceAtLeast(1f)
    // As many cards side by side as fit without breaking their numbers.
    val columns = if (wide) ((maxWidth - 32.dp) / (CARD_WIDTH * text)).toInt().coerceIn(1, 3) else 1
    val pickerInBar = wide && maxWidth >= 540.dp * text
    ScreenScaffold(
      modifier = Modifier.nestedScroll(scroll.nestedScrollConnection),
      topBar = {
        BackTopBar(stringResource(R.string.stats_title), null, scroll) {
          if (pickerInBar) picker(Modifier.padding(end = 16.dp).width(324.dp * text))
        }
      },
    ) { padding ->
      LazyColumn(
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = padding.calculateTopPadding(), bottom = padding.calculateBottomPadding() + 24.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
      ) {
        if (!pickerInBar) item("period") { picker(Modifier.padding(bottom = 6.dp)) }
        if (!access) item("access") { MissingPermissionsCard(listOf(Permission.USAGE_ACCESS)) }
        if (wide) {
          val cards = buildList<@Composable (Modifier) -> Unit> {
            listOf(screenTime, unlocks, blocked).forEach { m -> add { MetricCard(m, perDay, labels, it) } }
            // Two by two, the apps take the fourth place.
            if (columns == 2 && s.topApps.isNotEmpty()) add { topApps(it, 1) }
          }
          cards.chunked(columns).forEachIndexed { i, row ->
            item("cards$i") {
              Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                row.forEach { it(Modifier.weight(1f).fillMaxHeight()) }
              }
            }
          }
          if (columns != 2 && s.topApps.isNotEmpty()) item("top_apps") { topApps(Modifier, if (columns == 3) 2 else 1) }
        } else {
          item("numbers") {
            Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
              NumberCard(screenTime, perDay, RoundedCornerShape(topStart = 28.dp, bottomStart = 28.dp, topEnd = 8.dp, bottomEnd = 8.dp), Modifier.weight(1f).fillMaxHeight())
              NumberCard(unlocks, perDay, RoundedCornerShape(topStart = 8.dp, bottomStart = 8.dp, topEnd = 28.dp, bottomEnd = 28.dp), Modifier.weight(1f).fillMaxHeight())
            }
          }
          item("blocked") { MetricCard(blocked, perDay, labels) }
          item("screen_chart") {
            StatCard {
              ChartTitle(stringResource(if (perDay) R.string.stats_by_day_screen else R.string.stats_by_hour_screen))
              Bars(screenTime.bars, labels, screenTime.color)
            }
          }
          item("unlock_chart") {
            StatCard {
              ChartTitle(stringResource(if (perDay) R.string.stats_by_day_unlocks else R.string.stats_by_hour_unlocks))
              Bars(unlocks.bars, labels, unlocks.color)
            }
          }
          if (s.topApps.isNotEmpty()) item("top_apps") { topApps(Modifier, 1) }
        }
        item("excluded") {
          Surface(shape = CardShape, color = LocalHaltColors.current.card, modifier = Modifier.fillMaxWidth()) {
            Column {
              SettingRow(
                title = stringResource(R.string.setting_screen_time_excluded),
                subtitle = excludedScreenTimeSubtitle(context, excluded, vm::label),
                icon = AppIcons.DoNotDisturbOn,
                onClick = { excludedSheet = true },
              )
              val pendingExcluded = state.pending.filter { it.change is SetScreenTimeExcluded }
              if (pendingExcluded.isNotEmpty()) {
                Column(Modifier.padding(start = 14.dp, end = 14.dp, bottom = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                  pendingExcluded.forEach { pending -> androidx.compose.runtime.key(pending.change.field) { FieldStatus(vm, pending.change.field) } }
                }
              }
            }
          }
        }
      }
    }
  }
  if (excludedSheet) {
    ScreenTimeExcludedSheet(vm = vm, onDismiss = { excludedSheet = false })
  }
}

private val CARD_WIDTH = 230.dp
private const val RELEVANT_APP_MS = 5 * 60_000L

/** One thing counted: its number for the period, how it changed, and a bar per hour or day. */
private class Metric(
  val title: String,
  val value: String?,
  val comparison: String?,
  val bars: List<Float?>,
  val color: Color,
  val detail: String? = null,
)

@Composable
private fun StatCard(modifier: Modifier = Modifier, shape: Shape = CardShape, content: @Composable ColumnScope.() -> Unit) {
  Card(
    modifier = modifier.fillMaxWidth(),
    colors = CardDefaults.cardColors(containerColor = LocalHaltColors.current.card, contentColor = MaterialTheme.colorScheme.onSurface),
    shape = shape,
  ) {
    Column(Modifier.fillMaxHeight().padding(16.dp), content = content)
  }
}

@Composable
private fun ChartTitle(text: String) {
  Text(text, style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(bottom = 12.dp))
}

/** A number and its chart. In a row the charts line up at the bottom, however long the text above. */
@Composable
private fun MetricCard(metric: Metric, perDay: Boolean, labels: List<String>, modifier: Modifier = Modifier) {
  StatCard(modifier) {
    Number(metric, perDay)
    Spacer(Modifier.weight(1f))
    // Lower on a phone held sideways, so the whole card is in view.
    Bars(metric.bars, labels, metric.color, Modifier.padding(top = 12.dp), if (isSideways()) 84.dp else 108.dp)
  }
}

@Composable
private fun NumberCard(metric: Metric, perDay: Boolean, shape: Shape, modifier: Modifier) {
  StatCard(modifier, shape) { Number(metric, perDay) }
}

/** A big number with its title, "per day" for week and month, and the change from the period before. */
@Composable
private fun Number(metric: Metric, perDay: Boolean) {
  val small = MaterialTheme.typography.bodySmall
  val soft = MaterialTheme.colorScheme.onSurfaceVariant
  Text(metric.title, style = MaterialTheme.typography.bodyMedium, color = soft)
  Text(
    metric.value ?: stringResource(R.string.stats_no_data),
    style = if (metric.value != null) MaterialTheme.typography.headlineMedium else MaterialTheme.typography.titleMedium,
  )
  val lines = listOfNotNull(if (perDay && metric.value != null) stringResource(R.string.stats_per_day) else null, metric.comparison)
  if (lines.isNotEmpty()) Text(lines.joinToString(" · "), style = small, color = soft)
  if (metric.detail != null) Text(metric.detail, style = small, color = soft)
}

/** Bar chart: one bar per value, empty slots (no data) faint, labels under the bars. */
@Composable
private fun Bars(values: List<Float?>, labels: List<String>, color: Color, modifier: Modifier = Modifier, height: Dp = 108.dp) {
  val max = values.filterNotNull().maxOrNull()?.takeIf { it > 0f } ?: 1f
  val gap = if (values.size > 10) 3.dp else 10.dp
  Spacer(
    modifier.fillMaxWidth().height(height).drawBehind {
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
