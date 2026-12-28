package io.github.teoang.haltnow.ui.settings

import android.content.Intent
import android.text.format.Formatter
import android.view.HapticFeedbackConstants
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.teoang.haltnow.BuildConfig
import io.github.teoang.haltnow.HaltNowApp
import io.github.teoang.haltnow.R
import io.github.teoang.haltnow.diagnostics.Diagnostics
import io.github.teoang.haltnow.ui.components.AppIcons
import io.github.teoang.haltnow.ui.components.BackTopBar
import io.github.teoang.haltnow.ui.components.CardShape
import io.github.teoang.haltnow.ui.components.FoldingRow
import io.github.teoang.haltnow.ui.components.Format
import io.github.teoang.haltnow.ui.components.Group
import io.github.teoang.haltnow.ui.components.HaltSheet
import io.github.teoang.haltnow.ui.components.LocalHaptics
import io.github.teoang.haltnow.ui.components.Notice
import io.github.teoang.haltnow.ui.components.NumberedSteps
import io.github.teoang.haltnow.ui.components.ScreenScaffold
import io.github.teoang.haltnow.ui.components.SectionHeader
import io.github.teoang.haltnow.ui.components.SettingRow
import io.github.teoang.haltnow.ui.components.StepSlider
import io.github.teoang.haltnow.ui.components.SwitchSettingRow
import io.github.teoang.haltnow.ui.components.backBarScroll
import io.github.teoang.haltnow.ui.startActivitySafely
import io.github.teoang.haltnow.ui.theme.IconTone
import io.github.teoang.haltnow.ui.theme.LocalHaltColors
import kotlinx.coroutines.delay

/** Where to go when something is wrong: from what helps with any problem to what almost nobody needs. */
@Composable
internal fun TroubleshootingPage(onLightLog: () -> Unit, onDiagnostics: () -> Unit) {
  val context = LocalContext.current
  val tones = LocalHaltColors.current.icons
  val logs = rememberLogs()
  Group(Modifier.padding(top = 8.dp)) {
    SettingRow(
      title = stringResource(R.string.about_report),
      subtitle = stringResource(R.string.report_desc),
      icon = AppIcons.Forum,
      onClick = { context.startActivitySafely(Intent(Intent.ACTION_VIEW, "https://github.com/${BuildConfig.GITHUB_REPO}/issues/new".toUri())) },
    )
    SettingRow(
      title = stringResource(R.string.light_log_header),
      subtitle = stringResource(R.string.light_log_desc),
      icon = AppIcons.Description,
      onClick = onLightLog,
    )
    SettingRow(
      title = stringResource(R.string.diagnostics_title),
      subtitle = stringResource(R.string.diagnostics_desc),
      icon = AppIcons.BugReport,
      iconTone = tones.danger,
      onClick = onDiagnostics,
    )
  }
  if (logs.saved.recordings.isNotEmpty() || logs.saved.hasLight) {
    var asking by remember { mutableStateOf(false) }
    Group(Modifier.padding(top = 12.dp)) {
      SettingRow(
        title = stringResource(R.string.diagnostics_delete),
        icon = AppIcons.Delete,
        iconTone = tones.danger,
        onClick = { asking = true },
        chevron = false,
      )
    }
    if (asking) {
      DeleteSheet(R.string.diagnostics_delete_title, R.string.diagnostics_delete_text, onDismiss = { asking = false }) {
        logs.diagnostics.deleteAll()
        logs.deleted()
      }
    }
  }
}

/** Diagnostic mode: how to record a problem, then the button, the logs to open, share or delete, and what is in them. */
@Composable
fun DiagnosticsScreen(onBack: () -> Unit) = LogPage(R.string.diagnostics_title, onBack) {
  val context = LocalContext.current
  val scope = rememberCoroutineScope()
  val haptic = LocalHaptics.current
  val tones = LocalHaltColors.current.icons
  val logs = rememberLogs()
  val diagnostics = logs.diagnostics
  val session by diagnostics.session.collectAsStateWithLifecycle()
  val details by diagnostics.details.collectAsStateWithLifecycle()
  Group(Modifier.padding(top = 4.dp)) { WhatIs(R.string.log_what_full, R.array.log_what_full_points) { Warning() } }
  SectionHeader(stringResource(R.string.log_how_header), Modifier.semantics { heading() })
  NumberedSteps(
    listOf(R.string.log_how_1, R.string.log_how_2, R.string.log_how_3, R.string.log_how_4, R.string.log_how_5).map { stringResource(it) },
    Modifier.padding(horizontal = 16.dp),
  )
  RecordCard(
    session,
    onPlay = {
      haptic(HapticFeedbackConstants.CONFIRM)
      if (it) diagnostics.play() else diagnostics.pause()
    },
    onStop = {
      haptic(HapticFeedbackConstants.CONFIRM)
      diagnostics.stop()
    },
  )
  Group {
    SwitchSettingRow(
      title = stringResource(R.string.diagnostic_details),
      subtitle = stringResource(R.string.diagnostic_details_desc),
      icon = AppIcons.Visibility,
      checked = details,
      onCheckedChange = diagnostics::setDetails,
    )
  }
  if (logs.saved.recordings.isNotEmpty()) {
    SectionHeader(stringResource(R.string.logs_header), Modifier.semantics { heading() })
    Group {
      logs.saved.recordings.forEach { r ->
        LogRow(
          Format.dateTime(context, r.startedAt),
          stringResource(R.string.log_length, Format.duration(context, r.lengthMs), Formatter.formatShortFileSize(context, r.bytes)),
          onExport = { diagnostics.export(context, scope, r, it) },
          onDelete = {
            diagnostics.delete(r)
            logs.deleted()
          },
        )
      }
    }
  }
  SectionHeader(stringResource(R.string.log_tips), Modifier.semantics { heading() })
  Group { TIPS.forEach { TipRow(it) } }
  SectionHeader(stringResource(R.string.log_about_full), Modifier.semantics { heading() })
  Group {
    Facts(R.string.log_has, AppIcons.Insights, tones.soft, FULL_HAS)
    Facts(R.string.log_never, AppIcons.PrivacyTip, tones.danger, FULL_NEVER)
    Facts(R.string.log_know, AppIcons.Info, tones.waiting, FULL_KNOW)
  }
}

/** The light log: its switch, the part of it to open or share, and what is in it. */
@Composable
fun LightLogScreen(onBack: () -> Unit) = LogPage(R.string.light_log_header, onBack) {
  val context = LocalContext.current
  val scope = rememberCoroutineScope()
  val tones = LocalHaltColors.current.icons
  val logs = rememberLogs()
  val diagnostics = logs.diagnostics
  val isOn by diagnostics.light.collectAsStateWithLifecycle()
  var minutes by rememberSaveable { mutableIntStateOf(Diagnostics.LIGHT_STEP_MINUTES) }
  LaunchedEffect(minutes) {
    // Not for each step while + is held.
    delay(PART_MS)
    diagnostics.setLightPart(minutes)
  }
  Group(Modifier.padding(top = 4.dp)) { WhatIs(R.string.log_what_light, R.array.log_what_light_points) }
  Group(Modifier.padding(top = 12.dp)) {
    SwitchSettingRow(
      title = stringResource(R.string.light_log),
      subtitle = stringResource(R.string.light_log_desc),
      icon = AppIcons.Description,
      checked = isOn,
      onCheckedChange = diagnostics::setLight,
    )
    if (isOn || logs.saved.hasLight) {
      Column {
        SettingRow(stringResource(R.string.light_log_part), subtitle = stringResource(R.string.light_log_part_desc), icon = AppIcons.Schedule)
        StepSlider(
          value = minutes,
          range = Diagnostics.LIGHT_STEP_MINUTES..Diagnostics.LIGHT_MAX_MINUTES,
          modifier = Modifier.padding(start = 14.dp, end = 14.dp, bottom = 14.dp),
          step = Diagnostics.LIGHT_STEP_MINUTES,
        ) { minutes = it }
      }
      val bytes = logs.saved.lightBytes
      LogRow(
        stringResource(R.string.light_log_last, Format.hoursMinutes(context, minutes * 60_000L)),
        if (bytes == 0L) stringResource(R.string.light_log_empty) else Formatter.formatShortFileSize(context, bytes),
        isEnabled = bytes > 0,
        canDelete = logs.saved.hasLight,
        deleteTitle = R.string.light_log_delete_title,
        deleteText = R.string.light_log_delete_text,
        onExport = { diagnostics.exportLight(context, scope, minutes, it) },
        onDelete = {
          diagnostics.deleteLight()
          logs.deleted()
        },
      )
    }
  }
  SectionHeader(stringResource(R.string.log_about_light), Modifier.semantics { heading() })
  Group {
    Facts(R.string.log_has, AppIcons.Insights, tones.soft, LIGHT_HAS)
    Facts(R.string.log_never, AppIcons.PrivacyTip, tones.danger, LIGHT_NEVER)
    Facts(R.string.log_know, AppIcons.Info, tones.waiting, LIGHT_KNOW)
  }
}

@Composable
private fun LogPage(title: Int, onBack: () -> Unit, content: @Composable () -> Unit) {
  val scroll = backBarScroll()
  ScreenScaffold(
    modifier = Modifier.nestedScroll(scroll.nestedScrollConnection),
    topBar = { BackTopBar(stringResource(title), onBack, scroll) },
  ) { padding ->
    Column(
      Modifier.padding(top = padding.calculateTopPadding()).verticalScroll(rememberScrollState()).padding(bottom = padding.calculateBottomPadding() + 24.dp),
    ) { content() }
  }
}

/** The logs there are, looked for again each time the page is back. [deleted]: says that some are gone. */
private class Logs(val diagnostics: Diagnostics, val saved: Diagnostics.Saved, val deleted: () -> Unit)

@Composable
private fun rememberLogs(): Logs {
  val context = LocalContext.current
  val haptic = LocalHaptics.current
  val diagnostics = remember { (context.applicationContext as HaltNowApp).diagnostics }
  val saved by diagnostics.saved.collectAsStateWithLifecycle()
  LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { diagnostics.refresh() }
  return Logs(diagnostics, saved) {
    haptic(HapticFeedbackConstants.CONFIRM)
    Toast.makeText(context, R.string.diagnostics_deleted, Toast.LENGTH_SHORT).show()
  }
}

/** One log: a tap opens it, and its buttons open, share and delete it. */
@Composable
private fun LogRow(
  title: String,
  subtitle: String,
  onExport: (share: Boolean) -> Unit,
  onDelete: () -> Unit,
  isEnabled: Boolean = true,
  canDelete: Boolean = isEnabled,
  deleteTitle: Int = R.string.log_delete_title,
  deleteText: Int = R.string.log_delete_text,
) {
  var asking by remember { mutableStateOf(false) }
  SettingRow(
    title = title,
    subtitle = subtitle,
    icon = AppIcons.Description,
    iconTone = LocalHaltColors.current.icons.quiet,
    onClick = if (isEnabled) ({ onExport(false) }) else null,
    chevron = false,
    trailing = {
      Row {
        LogButton(AppIcons.OpenInNew, R.string.log_open, isEnabled) { onExport(false) }
        LogButton(AppIcons.Share, R.string.log_share, isEnabled) { onExport(true) }
        LogButton(AppIcons.Delete, R.string.log_delete, canDelete) { asking = true }
      }
    },
  )
  if (asking) DeleteSheet(deleteTitle, deleteText, onDismiss = { asking = false }, onDelete = onDelete)
}

/** Three of them have to fit next to the name of a log. */
@Composable
private fun LogButton(icon: Int, label: Int, isEnabled: Boolean, onClick: () -> Unit) =
  IconButton(onClick = onClick, enabled = isEnabled, modifier = Modifier.size(40.dp)) { Icon(painterResource(icon), stringResource(label)) }

@Composable
private fun DeleteSheet(title: Int, text: Int, onDismiss: () -> Unit, onDelete: () -> Unit) {
  HaltSheet(
    title = stringResource(title),
    subtitle = stringResource(text),
    onDismiss = onDismiss,
    confirm = stringResource(R.string.log_delete),
    danger = true,
    onConfirm = onDelete,
  )
}

/** Something to know about a log. [points]: one or more lists, the first one the same for both kinds of log. */
private class Fact(val icon: Int, val title: Int, vararg val points: Int)

/** A problem to record, with its steps. */
private class Tip(val icon: Int, val title: Int, val steps: Int)

/** Closed until it's tapped, unless it [startsOpen]. */
@Composable
private fun Folding(title: Int, icon: Int, tone: IconTone, startsOpen: Boolean = false, content: @Composable () -> Unit) {
  var isOpen by rememberSaveable(title) { mutableStateOf(startsOpen) }
  Column {
    FoldingRow(stringResource(title), icon, isOpen, onToggle = { isOpen = !isOpen }, iconTone = tone)
    AnimatedVisibility(isOpen, enter = expandVertically() + fadeIn(), exit = shrinkVertically() + fadeOut()) { content() }
  }
}

@Composable
private fun WhatIs(title: Int, points: Int, below: (@Composable () -> Unit)? = null) = Folding(title, AppIcons.Info, LocalHaltColors.current.icons.soft, startsOpen = true) {
  Column {
    Points(listOf(points), Modifier.padding(start = 20.dp, end = 20.dp, bottom = 18.dp))
    below?.invoke()
  }
}

/** Diagnostic mode is for the few problems nobody can find in another way. */
@Composable
private fun Warning() {
  val halt = LocalHaltColors.current
  Notice(
    icon = AppIcons.ErrorOutline,
    title = stringResource(R.string.log_warning),
    text = stringResource(R.string.log_warning_text),
    tone = IconTone(halt.onOutside, halt.outside),
    container = halt.outside,
    content = halt.onOutside,
    modifier = Modifier.padding(start = 14.dp, end = 14.dp, bottom = 14.dp),
  )
}

@Composable
private fun TipRow(tip: Tip) = Folding(tip.title, tip.icon, LocalHaltColors.current.icons.soft) {
  NumberedSteps(stringArrayResource(tip.steps).toList(), Modifier.padding(start = 14.dp, end = 14.dp, bottom = 14.dp))
}

@Composable
private fun Facts(title: Int, icon: Int, tone: IconTone, facts: List<Fact>) = Folding(title, icon, tone) {
  Column(Modifier.padding(start = 20.dp, end = 20.dp, top = 4.dp, bottom = 20.dp), verticalArrangement = Arrangement.spacedBy(20.dp)) {
    facts.forEach { fact ->
      Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
          Icon(painterResource(fact.icon), null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.primary)
          Text(stringResource(fact.title), style = MaterialTheme.typography.titleSmall)
        }
        Points(fact.points.toList())
      }
    }
  }
}

@Composable
private fun Points(lists: List<Int>, modifier: Modifier = Modifier) = Column(modifier, verticalArrangement = Arrangement.spacedBy(10.dp)) {
  val color = MaterialTheme.colorScheme.onSurfaceVariant
  for (list in lists) for (text in stringArrayResource(list)) {
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
      Text("•", style = MaterialTheme.typography.bodyMedium, color = color)
      Text(text, style = MaterialTheme.typography.bodyMedium, color = color)
    }
  }
}

private const val PART_MS = 150L

private val TIPS = listOf(
  Tip(AppIcons.Block, R.string.log_tip_block, R.array.log_tip_block_steps),
  Tip(AppIcons.SystemUpdate, R.string.log_tip_update, R.array.log_tip_update_steps),
  Tip(AppIcons.Language, R.string.log_tip_browser, R.array.log_tip_browser_steps),
  Tip(AppIcons.Place, R.string.log_tip_place, R.array.log_tip_place_steps),
  Tip(AppIcons.DoNotDisturbOn, R.string.log_tip_modes, R.array.log_tip_modes_steps),
)

// These have to say all there is in a log: a new kind of line is described here too.
// What both kinds of log have in common is said once, with the same words.

private val APPS = Fact(AppIcons.Apps, R.string.log_apps, R.array.log_apps_points)
private val BLOCKS = Fact(AppIcons.Block, R.string.log_blocks, R.array.log_blocks_points)
private val SETUP = Fact(AppIcons.Tune, R.string.log_setup, R.array.log_setup_points)
private val MODES = Fact(AppIcons.DoNotDisturbOn, R.string.log_modes, R.array.log_modes_points)
private val PHONE = Fact(AppIcons.Settings, R.string.log_phone, R.array.log_phone_points)
private val ERRORS = Fact(AppIcons.ErrorOutline, R.string.log_errors, R.array.log_errors_points)

private val FULL_HAS = listOf(
  APPS,
  BLOCKS,
  SETUP,
  Fact(AppIcons.Visibility, R.string.log_full_names, R.array.log_full_names_points),
  Fact(AppIcons.Place, R.string.log_places, R.array.log_places_points, R.array.log_full_places_points),
  Fact(AppIcons.Code, R.string.log_full_screens, R.array.log_full_screens_points),
  Fact(AppIcons.Insights, R.string.log_full_events, R.array.log_full_events_points),
  MODES,
  Fact(AppIcons.Security, R.string.log_recents, R.array.log_recents_points, R.array.log_full_recents_points),
  PHONE,
  ERRORS,
  Fact(AppIcons.Schedule, R.string.log_full_before, R.array.log_full_before_points),
)

private val LIGHT_HAS = listOf(
  APPS,
  BLOCKS,
  SETUP,
  Fact(AppIcons.Place, R.string.log_places, R.array.log_places_points),
  MODES,
  Fact(AppIcons.Security, R.string.log_recents, R.array.log_recents_points),
  PHONE,
  ERRORS,
)

private val NEVER_SCREEN = Fact(AppIcons.VisibilityOff, R.string.log_never_screen, R.array.log_never_screen_points)
private val NEVER_SITES = Fact(AppIcons.Language, R.string.log_never_sites, R.array.log_never_sites_points)
private val NEVER_MESSAGES = Fact(AppIcons.Chat, R.string.log_never_messages, R.array.log_never_messages_points)
private val NEVER_YOU = Fact(AppIcons.PrivacyTip, R.string.log_never_you, R.array.log_never_you_points)

private val FULL_NEVER = listOf(
  NEVER_SCREEN,
  NEVER_SITES,
  NEVER_MESSAGES,
  Fact(AppIcons.LocationOn, R.string.log_never_where, R.array.log_never_where_points),
  Fact(AppIcons.Edit, R.string.log_never_names, R.array.log_never_names_points, R.array.log_full_never_names_points),
  NEVER_YOU,
)

private val LIGHT_NEVER = listOf(
  NEVER_SCREEN,
  NEVER_SITES,
  NEVER_MESSAGES,
  Fact(AppIcons.LocationOn, R.string.log_never_where, R.array.log_never_where_points, R.array.log_light_never_where_points),
  Fact(AppIcons.Edit, R.string.log_never_names, R.array.log_never_names_points),
  NEVER_YOU,
)

private val SAME = Fact(AppIcons.Security, R.string.log_same, R.array.log_same_points)

private val FULL_KNOW = listOf(
  Fact(AppIcons.Lock, R.string.log_keep, R.array.log_keep_points, R.array.log_full_keep_points),
  Fact(AppIcons.Share, R.string.log_before_share, R.array.log_before_share_points, R.array.log_full_before_share_points),
  SAME,
  Fact(AppIcons.HourglassTop, R.string.log_space, R.array.log_full_space_points),
)

private val LIGHT_KNOW = listOf(
  Fact(AppIcons.Lock, R.string.log_keep, R.array.log_keep_points, R.array.log_light_keep_points),
  Fact(AppIcons.Share, R.string.log_before_share, R.array.log_before_share_points),
  SAME,
  Fact(AppIcons.HourglassTop, R.string.log_space, R.array.log_light_space_points),
)

/** The round button that turns from Play to Pause and back, always on the same log until Stop. */
@Composable
private fun RecordCard(session: Diagnostics.Session?, onPlay: (Boolean) -> Unit, onStop: () -> Unit) {
  val context = LocalContext.current
  val isWriting = session?.isPaused == false
  var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
  LaunchedEffect(session) {
    now = System.currentTimeMillis()
    while (isWriting) {
      delay(1_000 - session.length(now) % 1_000)
      now = System.currentTimeMillis()
    }
  }
  val colors = MaterialTheme.colorScheme
  val halt = LocalHaltColors.current
  Row(
    Modifier.padding(horizontal = 16.dp, vertical = 12.dp).fillMaxWidth()
      .background(if (isWriting) halt.outside else halt.card, CardShape)
      .padding(20.dp),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(18.dp),
  ) {
    FilledIconButton(
      onClick = { onPlay(!isWriting) },
      modifier = Modifier.size(72.dp),
      shape = CircleShape,
      colors = IconButtonDefaults.filledIconButtonColors(
        containerColor = if (isWriting) halt.onOutside else colors.primary,
        contentColor = if (isWriting) halt.outside else colors.onPrimary,
      ),
    ) {
      Icon(
        painterResource(if (isWriting) AppIcons.Pause else AppIcons.PlayArrow),
        stringResource(if (isWriting) R.string.recording_pause else R.string.recording_play),
        Modifier.size(36.dp),
      )
    }
    val content = if (isWriting) halt.onOutside else colors.onSurface
    val length = session?.let { Format.duration(context, it.length(now) / 1_000 * 1_000) }.orEmpty()
    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
      Text(
        when {
          session == null -> stringResource(R.string.record_off)
          isWriting -> stringResource(R.string.recording_now, length)
          else -> stringResource(R.string.recording_paused, length)
        },
        style = MaterialTheme.typography.titleMedium,
        color = content,
      )
      Text(
        stringResource(if (session == null) R.string.record_off_desc else if (isWriting) R.string.recording_now_desc else R.string.diagnostic_mode_paused_text),
        style = MaterialTheme.typography.bodyMedium,
        color = if (isWriting) content else colors.onSurfaceVariant,
      )
      if (session != null) {
        OutlinedButton(onClick = onStop, colors = ButtonDefaults.outlinedButtonColors(contentColor = content), modifier = Modifier.padding(top = 4.dp)) {
          Icon(painterResource(AppIcons.Stop), null, Modifier.padding(end = 8.dp).size(18.dp))
          Text(stringResource(R.string.recording_stop))
        }
      }
    }
  }
}
