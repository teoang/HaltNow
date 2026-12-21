package io.github.teoang.haltnow.ui.home

import android.content.Context
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.BeachAccess
import androidx.compose.material.icons.rounded.HourglassTop
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.graphics.drawable.toBitmap
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.teoang.haltnow.R
import io.github.teoang.haltnow.core.AppAccess
import io.github.teoang.haltnow.core.AppRule
import io.github.teoang.haltnow.core.AppState
import io.github.teoang.haltnow.core.BlockEngine
import io.github.teoang.haltnow.core.BlockMode
import io.github.teoang.haltnow.core.FieldKeys
import io.github.teoang.haltnow.core.MoveProfile
import io.github.teoang.haltnow.core.Permissions
import io.github.teoang.haltnow.core.Profile
import io.github.teoang.haltnow.core.QuickBlock
import io.github.teoang.haltnow.core.SetEnabled
import io.github.teoang.haltnow.core.SetPause
import io.github.teoang.haltnow.core.UsageFromEvents
import io.github.teoang.haltnow.guard.GuardService
import io.github.teoang.haltnow.guard.PendingDumbphone
import io.github.teoang.haltnow.guard.PermissionCheck
import io.github.teoang.haltnow.ui.MainViewModel
import io.github.teoang.haltnow.ui.Screen
import io.github.teoang.haltnow.ui.SettingsHighlight
import io.github.teoang.haltnow.ui.components.ChangeText
import io.github.teoang.haltnow.ui.components.DumbphoneIcon
import io.github.teoang.haltnow.ui.components.FieldStatus
import io.github.teoang.haltnow.ui.components.Format
import io.github.teoang.haltnow.ui.components.Hal
import io.github.teoang.haltnow.ui.components.HalMood
import io.github.teoang.haltnow.ui.components.PauseDialog
import io.github.teoang.haltnow.ui.components.StatusChip
import io.github.teoang.haltnow.ui.components.WhatsNewBanner
import io.github.teoang.haltnow.ui.components.WhatsNewDialog
import io.github.teoang.haltnow.ui.components.rememberToggleWithHaptic
import io.github.teoang.haltnow.ui.profile.displayName
import io.github.teoang.haltnow.ui.theme.LocalStatusColors
import io.github.teoang.haltnow.update.Release
import io.github.teoang.haltnow.update.UPDATE_FIELD
import io.github.teoang.haltnow.update.UpdateState
import kotlinx.coroutines.delay
import sh.calvin.reorderable.ReorderableItem
import sh.calvin.reorderable.rememberReorderableLazyListState

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
  vm: MainViewModel,
  navigate: (Screen) -> Unit,
  highlightProfileId: String? = null,
  onHighlightConsumed: () -> Unit = {},
) {
  val state by vm.state.collectAsStateWithLifecycle()
  val now by vm.now.collectAsStateWithLifecycle()
  val update by vm.updater.state.collectAsStateWithLifecycle()
  val whatsNew by vm.whatsNew.collectAsStateWithLifecycle()
  var notes by remember { mutableStateOf(false) }
  val scroll = TopAppBarDefaults.pinnedScrollBehavior()
  val conditions = remember(state, now / 1000) { vm.conditions() }
  // Checked again when the user comes back from a Settings page, right when GuardService
  // reconnects (#63), every second while it is disconnected, and every few seconds otherwise.
  val context = LocalContext.current
  val guardRunning by GuardService.isRunning.collectAsStateWithLifecycle()
  var permissionsChecked by remember { mutableIntStateOf(0) }
  LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { permissionsChecked++ }
  val permissionTick = if (guardRunning) now / 5000 else now / 1000
  val missing = remember(state, permissionTick, guardRunning, permissionsChecked) {
    Permissions.missing(PermissionCheck.granted(context), state)
  }
  // Drag to reorder (#61): the order changes locally while dragging and is saved on drop.
  val listState = rememberLazyListState()
  ScrollToTopWhenShown(missing.isNotEmpty(), listState)
  val haptic = LocalHapticFeedback.current
  var order by remember(state.profiles) { mutableStateOf(state.profiles) }
  val reorder = rememberReorderableLazyListState(listState) { from, to ->
    val f = order.indexOfFirst { it.id == from.key }
    val t = order.indexOfFirst { it.id == to.key }
    if (f >= 0 && t >= 0) {
      order = order.toMutableList().apply { add(t, removeAt(f)) }
      haptic.performHapticFeedback(HapticFeedbackType.SegmentFrequentTick)
    }
  }
  fun saveOrder(id: String) {
    val i = order.indexOfFirst { it.id == id }
    if (i >= 0 && i != state.profiles.indexOfFirst { it.id == id }) vm.submit(MoveProfile(id, i))
  }
  val copyHighlight = remember { Animatable(0f) }
  var highlightedId by remember { mutableStateOf<String?>(null) }
  // Android Settings-style scroll and highlight pulse when arriving from Copy profile.
  LaunchedEffect(highlightProfileId) {
    val target = highlightProfileId ?: return@LaunchedEffect
    val index = order.indexOfFirst { it.id == target }
    if (index < 0) {
      onHighlightConsumed()
      return@LaunchedEffect
    }
    highlightedId = target
    copyHighlight.snapTo(0f)
    delay(250)
    val total = listState.layoutInfo.totalItemsCount
    val lazyIndex = (total - order.size + index).coerceAtLeast(0)
    listState.animateScrollToItem(lazyIndex)
    repeat(2) {
      copyHighlight.animateTo(1f, tween(300))
      delay(300)
      copyHighlight.animateTo(0f, tween(450))
    }
    highlightedId = null
    onHighlightConsumed()
  }

  Scaffold(
    modifier = Modifier.nestedScroll(scroll.nestedScrollConnection),
    topBar = {
      TopAppBar(
        title = {
          Row(verticalAlignment = Alignment.CenterVertically) {
            val icon = remember { ContextCompat.getDrawable(context, R.mipmap.ic_launcher)!!.toBitmap(128, 128).asImageBitmap() }
            Image(icon, null, Modifier.size(32.dp))
            Spacer(Modifier.width(12.dp))
            Text(stringResource(R.string.app_name), fontWeight = FontWeight.SemiBold)
          }
        },
        scrollBehavior = scroll,
      )
    },
    floatingActionButton = {
      ExtendedFloatingActionButton(
        onClick = { navigate(Screen.NewProfile) },
        icon = { Icon(Icons.Rounded.Add, null) },
        text = { Text(stringResource(R.string.new_profile)) },
      )
    },
  ) { padding ->
    LazyColumn(
      state = listState,
      contentPadding = PaddingValues(
        top = padding.calculateTopPadding() + 8.dp,
        bottom = padding.calculateBottomPadding() + 96.dp,
        start = 16.dp,
        end = 16.dp,
      ),
      verticalArrangement = Arrangement.spacedBy(12.dp),
      modifier = Modifier.fillMaxSize(),
    ) {
      // Waiting changes left the top bar for this card, above everything else.
      if (state.pending.isNotEmpty()) item("waiting") { WaitingCard(state, onClick = { navigate(Screen.Waiting) }) }
      val u = update
      if (u is UpdateState.Available || u is UpdateState.Downloading || u is UpdateState.Installing) {
        item("update") {
          UpdateCard(
            u,
            waiting = state.pendingOn(UPDATE_FIELD) != null,
            onClick = { navigate(Screen.Settings(SettingsHighlight.UPDATES)) },
            onUpdate = vm::installUpdate,
            fieldStatus = { FieldStatus(vm, UPDATE_FIELD, Modifier.padding(top = 8.dp), showValue = false) },
          )
        }
      }
      if (whatsNew) item("whats_new") { WhatsNewBanner(onClick = { vm.whatsNewSeen(); notes = true }) }
      if (missing.isNotEmpty()) item("missing") { MissingPermissionsCard(missing) { permissionsChecked++ } }
      if (state.settings.delaySeconds == 0L) item("setup") { NoDelayCard(onSetDelay = { navigate(Screen.Settings(SettingsHighlight.DELAY)) }) }
      if (state.inEmergency(now)) item("emergency") { EmergencyCard(state, now, onClick = { navigate(Screen.Settings(SettingsHighlight.EMERGENCY)) }) }
      if (state.onVacation(now)) item("vacation") { VacationCard(state, onClick = { navigate(Screen.Settings(SettingsHighlight.VACATION)) }) }
      // Above the Profiles header, so it doesn't read as one more profile (#25).
      item("quick") { QuickBlockCard(vm, state, now) }
      if (state.profiles.isEmpty()) {
        item("empty") { EmptyProfiles() }
      } else {
        item("profiles_header") {
          Text(
            stringResource(R.string.profiles_title),
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(start = 4.dp, top = 20.dp),
          )
        }
        items(order, key = { it.id }) { p ->
          ReorderableItem(reorder, key = p.id) { dragging ->
            val i = order.indexOf(p)
            val moveUp = stringResource(R.string.move_up)
            val moveDown = stringResource(R.string.move_down)
            ProfileCard(
              vm = vm,
              profile = p,
              status = BlockEngine.status(p, state, conditions),
              paused = state.isPaused(p, now),
              now = now,
              pauseEnd = { UsageFromEvents.nextDayStart(state, now, conditions.zone) },
              pendingCount = state.pendingFor(p.id).size,
              togglePending = state.pendingOn(FieldKeys.enabled(p.id)) != null,
              pausePending = state.pendingOn(FieldKeys.pause(p.id)) != null,
              dragging = dragging,
              highlightAlpha = if (p.id == highlightedId) copyHighlight.value else 0f,
              onClick = { navigate(Screen.Profile(p.id)) },
              // Dragging isn't available to screen readers: offer moves as actions.
              moveActions = buildList {
                if (i > 0) add(CustomAccessibilityAction(moveUp) { vm.submit(MoveProfile(p.id, i - 1)); true })
                if (i < order.lastIndex) add(CustomAccessibilityAction(moveDown) { vm.submit(MoveProfile(p.id, i + 1)); true })
              },
              modifier = Modifier.longPressDraggableHandle(
                onDragStarted = { haptic.performHapticFeedback(HapticFeedbackType.LongPress) },
                onDragStopped = { saveOrder(p.id) },
              ),
            )
          }
        }
      }
    }
  }
  if (notes) WhatsNewDialog(vm, onDismiss = { notes = false })
}

/**
 * Scrolls back to item 0 when a top banner appears while the user is already near the top, so
 * LazyColumn's key-anchoring on the item below doesn't hide the new banner behind the TopAppBar.
 */
@Composable
internal fun ScrollToTopWhenShown(visible: Boolean, listState: LazyListState) {
  LaunchedEffect(visible) {
    if (visible && listState.firstVisibleItemIndex <= 1) listState.scrollToItem(0)
  }
}

@Composable
private fun ProfileCard(
  vm: MainViewModel,
  profile: Profile,
  status: BlockEngine.Status,
  paused: Boolean,
  now: Long,
  /** Where the Pause dialog ends by default: the start of the next day. */
  pauseEnd: () -> Long,
  pendingCount: Int,
  togglePending: Boolean,
  pausePending: Boolean,
  dragging: Boolean,
  highlightAlpha: Float = 0f,
  onClick: () -> Unit,
  moveActions: List<CustomAccessibilityAction>,
  modifier: Modifier = Modifier,
) {
  val context = LocalContext.current
  val blocking = status == BlockEngine.Status.BLOCKING && !paused
  val sc = LocalStatusColors.current
  val colors = MaterialTheme.colorScheme
  val pause = profile.pause?.takeIf { profile.enabled && it.isSet(now) }
  var pauseDialog by remember { mutableStateOf(false) }
  // Three looks beyond the switch (#28): blocking now, on (tonal), off (outlined and muted).
  // During Vacation Mode or its Pause an enabled profile keeps its look, faded: it stays on, just paused.
  // Not Card(onClick): its clickable Surface adds Material3's internal childSemantics node,
  // which throws "visitAncestors called on an unattached node" when the item is detached while
  // dragging with auto-scroll. Semantics run whenever an accessibility service is on, and
  // GuardService always is, so the crash also took GuardService down. The click goes on the
  // content instead, which the Card already clips to its shape.
  Card(
    modifier = modifier.fillMaxWidth().alpha(if (paused && profile.enabled) 0.5f else 1f),
    elevation = CardDefaults.cardElevation(defaultElevation = if (dragging) 8.dp else 0.dp),
    colors = CardDefaults.cardColors(
      containerColor = when {
        blocking -> sc.blocking
        profile.enabled -> colors.secondaryContainer
        else -> colors.surface
      },
      contentColor = when {
        blocking -> sc.onBlocking
        profile.enabled -> colors.onSecondaryContainer
        else -> colors.onSurfaceVariant
      },
    ),
    border = if (profile.enabled) null else BorderStroke(1.dp, colors.outlineVariant),
    shape = MaterialTheme.shapes.extraLarge,
  ) {
    Column(
      Modifier
        .fillMaxWidth()
        .background(colors.primaryContainer.copy(alpha = highlightAlpha))
        .clickable(onClick = onClick)
        .semantics { customActions = moveActions }
        .padding(start = 20.dp, end = 12.dp, top = 16.dp, bottom = 12.dp),
    ) {
      Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
          Text(displayName(profile.emoji, profile.name), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
          Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            StatusChip(status, paused)
            if (pendingCount > 0) {
              Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.HourglassTop, null, Modifier.padding(end = 2.dp), tint = LocalStatusColors.current.onWaiting)
                Text(
                  pluralStringResource(R.plurals.waiting_count, pendingCount, pendingCount),
                  style = MaterialTheme.typography.labelMedium,
                )
              }
            }
          }
        }
        // Pause when on; Resume (immediate) while a pause is scheduled or running.
        IconButton(
          onClick = { if (pause != null) vm.submit(SetPause(profile.id, null)) else pauseDialog = true },
          enabled = profile.enabled && !pausePending && !togglePending,
        ) {
          Icon(
            if (pause != null) Icons.Rounded.PlayArrow else Icons.Rounded.Pause,
            stringResource(if (pause != null) R.string.profile_resume else R.string.profile_pause),
          )
        }
        Switch(
          checked = profile.enabled,
          enabled = !togglePending,
          onCheckedChange = rememberToggleWithHaptic { vm.submit(SetEnabled(profile.id, it)) },
        )
      }
      Spacer(Modifier.height(8.dp))
      Text(summary(context, profile), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(end = 8.dp))
      if (pause != null) {
        Text(
          if (pause.covers(now)) stringResource(R.string.profile_paused_until, Format.dateTime(context, pause.endsAt))
          else stringResource(R.string.profile_pause_scheduled, Format.dateTime(context, pause.startsAt), Format.dateTime(context, pause.endsAt)),
          style = MaterialTheme.typography.bodyMedium,
          fontWeight = FontWeight.Medium,
          modifier = Modifier.padding(end = 8.dp, top = 4.dp),
        )
      }
      // Changes to the profile as a whole; edits inside it stay in the profile screen (#45).
      FieldStatus(vm, FieldKeys.enabled(profile.id), Modifier.padding(end = 8.dp, top = 4.dp))
      FieldStatus(vm, FieldKeys.deleteProfile(profile.id), Modifier.padding(end = 8.dp, top = 4.dp))
      FieldStatus(vm, FieldKeys.pause(profile.id), Modifier.padding(end = 8.dp, top = 4.dp))
    }
  }
  if (pauseDialog) {
    PauseDialog(
      title = stringResource(R.string.profile_pause_title, displayName(profile.emoji, profile.name)),
      body = stringResource(R.string.profile_pause_body),
      initial = null,
      defaultEnd = remember { pauseEnd() },
      now = now,
      onDismiss = { pauseDialog = false },
      onSave = { p -> pauseDialog = false; vm.submit(SetPause(profile.id, p)) },
    )
  }
}

private fun summary(context: Context, p: Profile): String {
  val parts = buildList {
    val blocked = p.appRules.values.count { it.access == AppRule.Access.BLOCKED }
    val blockedCats = p.categoryRules.values.count { it.rule.access == AppRule.Access.BLOCKED }
    val apps = when {
      p.otherApps == AppAccess.BLOCKED ->
        context.getString(R.string.summary_all_apps_except, p.appRules.size - blocked + p.categoryRules.size - blockedCats)
      blocked > 0 -> context.resources.getQuantityString(R.plurals.summary_apps, blocked, blocked)
      else -> null
    }
    if (p.otherApps != AppAccess.BLOCKED && blockedCats > 0) {
      add(context.resources.getQuantityString(R.plurals.summary_categories, blockedCats, blockedCats))
    }
    apps?.let(::add)
    val sites = when {
      p.siteMode == BlockMode.ALL_EXCEPT -> context.getString(R.string.summary_all_sites_except, p.sites.size)
      p.sites.isNotEmpty() -> context.resources.getQuantityString(R.plurals.summary_sites, p.sites.size, p.sites.size)
      else -> null
    }
    sites?.let(::add)
    val limits = p.appRules.values.count { it.access == AppRule.Access.LIMITED } +
      p.categoryRules.values.count { it.rule.access == AppRule.Access.LIMITED } + if (p.screenTimeMinutes != null) 1 else 0
    if (limits > 0) add(context.resources.getQuantityString(R.plurals.summary_limits, limits, limits))
  }
  val what = parts.joinToString(" · ").ifEmpty { context.getString(R.string.summary_nothing) }
  val whenText = if (p.alwaysOn) context.getString(R.string.when_always)
  else context.getString(
    R.string.summary_schedule,
    Format.days(context, p.days),
    Format.windows(context, p.windows),
  )
  val place = if (p.places.isEmpty()) "" else " · " + ChangeText.placesText(context, p.places, p.placeMode)
  return "$what\n$whenText$place"
}

@Composable
private fun QuickBlockCard(vm: MainViewModel, state: AppState, now: Long) {
  val countdown by vm.dumbphoneCountdown.collectAsStateWithLifecycle()
  QuickBlockCardContent(
    active = state.activeQuickBlock(now),
    countdown = countdown,
    now = now,
    stopPending = state.pendingOn(FieldKeys.QUICK_BLOCK_END) != null,
    onStart = vm::startQuickBlock,
    onExtend = { vm.extendQuickBlock(15) },
    onStop = vm::stopQuickBlock,
    onCancelCountdown = vm::cancelQuickBlockCountdown,
    fieldStatus = { FieldStatus(vm, FieldKeys.QUICK_BLOCK_END, Modifier.padding(top = 8.dp)) },
  )
}

@Composable
internal fun QuickBlockCardContent(
  active: QuickBlock?,
  countdown: PendingDumbphone?,
  now: Long,
  stopPending: Boolean,
  onStart: (Int) -> Unit,
  onExtend: () -> Unit,
  onStop: () -> Unit,
  onCancelCountdown: () -> Unit,
  fieldStatus: @Composable () -> Unit = {},
) {
  val context = LocalContext.current
  val sc = LocalStatusColors.current
  val containerColor = when {
    countdown != null -> sc.outside
    active != null -> sc.blocking
    else -> MaterialTheme.colorScheme.primaryContainer
  }
  val contentColor = when {
    countdown != null -> sc.onOutside
    active != null -> sc.onBlocking
    else -> MaterialTheme.colorScheme.onPrimaryContainer
  }
  Card(
    modifier = Modifier.fillMaxWidth(),
    colors = CardDefaults.cardColors(containerColor = containerColor, contentColor = contentColor),
    shape = MaterialTheme.shapes.extraLarge,
  ) {
    Column(Modifier.padding(20.dp)) {
      Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(DumbphoneIcon, null)
        Text(
          stringResource(if (active != null && countdown == null) R.string.quick_block_active else R.string.quick_block_title),
          style = MaterialTheme.typography.titleLarge,
          fontWeight = FontWeight.SemiBold,
          modifier = Modifier.padding(start = 12.dp),
        )
      }
      Spacer(Modifier.height(4.dp))
      when {
        countdown != null -> {
          Text(
            stringResource(
              R.string.quick_block_countdown,
              Format.duration(context, countdown.minutes * 60_000L),
              countdown.secondsRemaining,
            ),
            style = MaterialTheme.typography.bodyLarge,
          )
          Spacer(Modifier.height(12.dp))
          QuickBlockCancelButton(stringResource(R.string.cancel), onCancelCountdown)
        }
        active != null -> {
          Text(
            stringResource(R.string.quick_block_remaining, Format.duration(context, active.endsAt - now), Format.time(context, active.endsAt)),
            style = MaterialTheme.typography.bodyLarge,
          )
          Spacer(Modifier.height(12.dp))
          Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilledTonalButton(onClick = onExtend) { Text(stringResource(R.string.quick_block_extend)) }
            // Like every waiting change: grayed until it applies or is canceled below.
            QuickBlockCancelButton(stringResource(R.string.quick_block_stop), onStop, enabled = !stopPending)
          }
          fieldStatus()
        }
        else -> {
          Text(stringResource(R.string.quick_block_subtitle), style = MaterialTheme.typography.bodyMedium)
          Spacer(Modifier.height(12.dp))
          QuickBlockDurations(onStart)
        }
      }
    }
  }
}

/** Shared button styling for cancelling the countdown and stopping an active session (#75). */
@Composable
private fun QuickBlockCancelButton(text: String, onClick: () -> Unit, enabled: Boolean = true) {
  val contentColor = LocalContentColor.current
  OutlinedButton(
    onClick = onClick,
    enabled = enabled,
    colors = ButtonDefaults.outlinedButtonColors(contentColor = contentColor, disabledContentColor = contentColor.copy(alpha = 0.38f)),
    border = BorderStroke(1.dp, contentColor.copy(alpha = if (enabled) 0.5f else 0.12f)),
  ) { Text(text) }
}

/** The quick block lengths, in minutes. One row at any width or font size: the buttons share it equally. */
@Composable
internal fun QuickBlockDurations(onStart: (Int) -> Unit) {
  val context = LocalContext.current
  Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
    listOf(15, 30, 60, 180).forEach { m ->
      Button(
        onClick = { onStart(m) },
        contentPadding = PaddingValues(horizontal = 4.dp, vertical = 8.dp),
        modifier = Modifier.weight(1f),
      ) { Text(Format.duration(context, m * 60_000L), maxLines = 1, softWrap = false) }
    }
  }
}

/** How many changes wait for the Time Delay; opens Waiting changes. */
@Composable
private fun WaitingCard(state: AppState, onClick: () -> Unit) {
  val sc = LocalStatusColors.current
  val count = state.pending.size
  Card(
    onClick = onClick,
    modifier = Modifier.fillMaxWidth(),
    colors = CardDefaults.cardColors(containerColor = sc.waiting, contentColor = sc.onWaiting),
    shape = MaterialTheme.shapes.extraLarge,
  ) {
    Row(Modifier.padding(20.dp), verticalAlignment = Alignment.CenterVertically) {
      Icon(Icons.Rounded.HourglassTop, null)
      Column(Modifier.padding(start = 12.dp).weight(1f)) {
        Text(
          pluralStringResource(R.plurals.waiting_card_title, count, count),
          style = MaterialTheme.typography.titleMedium,
          fontWeight = FontWeight.SemiBold,
        )
        Text(stringResource(R.string.waiting_card_hint), style = MaterialTheme.typography.bodyMedium)
      }
      Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null)
    }
  }
}

@Composable
private fun NoDelayCard(onSetDelay: () -> Unit) {
  Card(
    modifier = Modifier.fillMaxWidth(),
    colors = CardDefaults.cardColors(
      containerColor = MaterialTheme.colorScheme.tertiaryContainer,
      contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
    ),
    shape = MaterialTheme.shapes.extraLarge,
  ) {
    Column(Modifier.padding(20.dp)) {
      Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(Icons.Rounded.HourglassTop, null)
        Text(
          stringResource(R.string.no_delay_title),
          style = MaterialTheme.typography.titleMedium,
          fontWeight = FontWeight.SemiBold,
          modifier = Modifier.padding(start = 12.dp),
        )
      }
      Spacer(Modifier.height(4.dp))
      Text(stringResource(R.string.no_delay_body), style = MaterialTheme.typography.bodyMedium)
      Spacer(Modifier.height(12.dp))
      Button(onClick = onSetDelay) { Text(stringResource(R.string.set_time_delay)) }
    }
  }
}

@Composable
private fun EmergencyCard(state: AppState, now: Long, onClick: () -> Unit) {
  val context = LocalContext.current
  val e = state.emergency ?: return
  val left = (e.endsAt - now).coerceAtLeast(0L)
  val sc = LocalStatusColors.current
  Card(
    onClick = onClick,
    modifier = Modifier.fillMaxWidth(),
    colors = CardDefaults.cardColors(containerColor = sc.outside, contentColor = sc.onOutside),
    shape = MaterialTheme.shapes.extraLarge,
  ) {
    Row(Modifier.padding(20.dp), verticalAlignment = Alignment.CenterVertically) {
      Icon(Icons.Rounded.Warning, null)
      Column(Modifier.padding(start = 12.dp).weight(1f)) {
        Text(stringResource(R.string.emergency_active), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        Text(stringResource(R.string.emergency_remaining, Format.duration(context, left)), style = MaterialTheme.typography.bodyMedium)
      }
      Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null)
    }
  }
}

@Composable
private fun VacationCard(state: AppState, onClick: () -> Unit) {
  val context = LocalContext.current
  val v = state.settings.vacation ?: return
  Card(onClick = onClick, modifier = Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.extraLarge) {
    Row(Modifier.padding(20.dp), verticalAlignment = Alignment.CenterVertically) {
      Icon(Icons.Rounded.BeachAccess, null)
      Column(Modifier.padding(start = 12.dp).weight(1f)) {
        Text(stringResource(R.string.vacation_active), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        Text(stringResource(R.string.vacation_until, Format.dateTime(context, v.endsAt)), style = MaterialTheme.typography.bodyMedium)
      }
      Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null)
    }
  }
}

/** A new version is out: Update starts it right here; the rest of the card opens Settings. */
@Composable
private fun UpdateCard(
  update: UpdateState,
  waiting: Boolean,
  onClick: () -> Unit,
  onUpdate: (Release) -> Unit,
  fieldStatus: @Composable () -> Unit = {},
) {
  Card(
    modifier = Modifier.fillMaxWidth(),
    onClick = onClick,
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
    shape = MaterialTheme.shapes.extraLarge,
  ) {
    Column(
      Modifier.fillMaxWidth().padding(
        start = 20.dp,
        end = 20.dp,
        top = 20.dp,
        bottom = if (waiting) 16.dp else 20.dp,
      ),
    ) {
      Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Icon(Icons.Rounded.SystemUpdate, null)
        Column(Modifier.padding(start = 12.dp).weight(1f)) {
          Text(stringResource(R.string.update_available_home), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
          when (update) {
            is UpdateState.Downloading -> Text(stringResource(R.string.update_downloading), style = MaterialTheme.typography.bodyMedium)
            is UpdateState.Installing -> Text(stringResource(R.string.update_installing), style = MaterialTheme.typography.bodyMedium)
            else -> if (waiting) Text(stringResource(R.string.update_waiting), style = MaterialTheme.typography.bodyMedium)
          }
        }
        if (update is UpdateState.Available && !waiting) {
          Button(onClick = { onUpdate(update.release) }, modifier = Modifier.padding(start = 12.dp)) {
            Text(stringResource(R.string.update_now))
          }
        }
      }
      if (update is UpdateState.Downloading) {
        // The snapshot [update], never the live state: see the progress bar in Settings.
        LinearProgressIndicator(
          progress = { update.progress },
          modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
        )
      }
      fieldStatus()
    }
  }
}

@Composable
private fun EmptyProfiles() {
  Column(
    Modifier.fillMaxWidth().padding(top = 32.dp),
    horizontalAlignment = Alignment.CenterHorizontally,
  ) {
    Hal(HalMood.NEUTRAL, size = 140.dp)
    Text(
      stringResource(R.string.no_profiles_title),
      style = MaterialTheme.typography.titleLarge,
      modifier = Modifier.padding(top = 16.dp),
    )
    Text(
      stringResource(R.string.no_profiles_body),
      style = MaterialTheme.typography.bodyMedium,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
      modifier = Modifier.padding(top = 4.dp, start = 24.dp, end = 24.dp),
      textAlign = TextAlign.Center,
    )
  }
}
