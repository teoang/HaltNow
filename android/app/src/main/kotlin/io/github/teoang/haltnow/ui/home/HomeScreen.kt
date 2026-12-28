package io.github.teoang.haltnow.ui.home

import android.content.Context
import android.view.HapticFeedbackConstants
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredHeight
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridItemSpanScope
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.teoang.haltnow.HaltNowApp
import io.github.teoang.haltnow.R
import io.github.teoang.haltnow.core.AppAccess
import io.github.teoang.haltnow.core.AppRule
import io.github.teoang.haltnow.core.AppState
import io.github.teoang.haltnow.core.BlockEngine
import io.github.teoang.haltnow.core.BlockMode
import io.github.teoang.haltnow.core.DUMBPHONE_DEFAULT_DURATIONS
import io.github.teoang.haltnow.core.FieldKeys
import io.github.teoang.haltnow.core.Mascot
import io.github.teoang.haltnow.core.MoveProfile
import io.github.teoang.haltnow.core.Pause
import io.github.teoang.haltnow.core.Permissions
import io.github.teoang.haltnow.core.Profile
import io.github.teoang.haltnow.core.QuickBlock
import io.github.teoang.haltnow.core.Schedule
import io.github.teoang.haltnow.core.SetEnabled
import io.github.teoang.haltnow.core.SetPause
import io.github.teoang.haltnow.core.SetUnblock
import io.github.teoang.haltnow.core.UsageFromEvents
import io.github.teoang.haltnow.core.siteCount
import io.github.teoang.haltnow.diagnostics.Shown
import io.github.teoang.haltnow.guard.DumbphoneCountdown.Companion.COUNTDOWN_SECONDS
import io.github.teoang.haltnow.guard.DumbphoneLiveUpdate
import io.github.teoang.haltnow.guard.GuardService
import io.github.teoang.haltnow.guard.PendingDumbphone
import io.github.teoang.haltnow.guard.PermissionCheck
import io.github.teoang.haltnow.ui.MainViewModel
import io.github.teoang.haltnow.ui.Screen
import io.github.teoang.haltnow.ui.SettingsHighlight
import io.github.teoang.haltnow.ui.components.CardShape
import io.github.teoang.haltnow.ui.components.CardSwitch
import io.github.teoang.haltnow.ui.components.ChangeText
import io.github.teoang.haltnow.ui.components.DISABLED
import io.github.teoang.haltnow.ui.components.DayStrip
import io.github.teoang.haltnow.ui.components.DiagnosticCard
import io.github.teoang.haltnow.ui.components.FieldStatus
import io.github.teoang.haltnow.ui.components.Format
import io.github.teoang.haltnow.ui.components.HeaderScrim
import io.github.teoang.haltnow.ui.components.LeadIcon
import io.github.teoang.haltnow.ui.components.LightStatusBar
import io.github.teoang.haltnow.ui.components.LocalHaptics
import io.github.teoang.haltnow.ui.components.MainFab
import io.github.teoang.haltnow.ui.components.MascotImage
import io.github.teoang.haltnow.ui.components.Mood
import io.github.teoang.haltnow.ui.components.NameText
import io.github.teoang.haltnow.ui.components.Notice
import io.github.teoang.haltnow.ui.components.PauseSheet
import io.github.teoang.haltnow.ui.components.ProgressLine
import io.github.teoang.haltnow.ui.components.ScheduledPause
import io.github.teoang.haltnow.ui.components.ScreenScaffold
import io.github.teoang.haltnow.ui.components.StatusBarStrip
import io.github.teoang.haltnow.ui.components.StatusLabel
import io.github.teoang.haltnow.ui.components.TimeRing
import io.github.teoang.haltnow.ui.components.WeekStrip
import io.github.teoang.haltnow.ui.components.WhatsNewBanner
import io.github.teoang.haltnow.ui.components.WhatsNewSheet
import io.github.teoang.haltnow.ui.components.headerAndSheet
import io.github.teoang.haltnow.ui.components.profileLengths
import io.github.teoang.haltnow.ui.components.rememberToggleWithHaptic
import io.github.teoang.haltnow.ui.navOnSide
import io.github.teoang.haltnow.ui.profile.ProfileIconImage
import io.github.teoang.haltnow.ui.theme.LocalHaltColors
import io.github.teoang.haltnow.update.Release
import io.github.teoang.haltnow.update.UPDATE_FIELD
import io.github.teoang.haltnow.update.UpdateState
import kotlinx.coroutines.delay
import sh.calvin.reorderable.ReorderableItem
import sh.calvin.reorderable.rememberReorderableLazyGridState
import io.github.teoang.haltnow.ui.components.AppIcons
import androidx.compose.ui.res.painterResource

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
  val diagnostics = remember { HaltNowApp.instance.diagnostics }
  val diagnosticSession by diagnostics.session.collectAsStateWithLifecycle()
  var notes by rememberSaveable { mutableStateOf(false) }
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
  val listState = rememberLazyGridState()
  ScrollToTopWhenShown(missing.isNotEmpty(), listState)
  val haptic = LocalHaptics.current
  var order by remember(state.profiles) { mutableStateOf(state.profiles) }
  val reorder = rememberReorderableLazyGridState(listState) { from, to ->
    val f = order.indexOfFirst { it.id == from.key }
    val t = order.indexOfFirst { it.id == to.key }
    if (f >= 0 && t >= 0) {
      order = order.toMutableList().apply { add(t, removeAt(f)) }
      haptic(HapticFeedbackConstants.SEGMENT_FREQUENT_TICK)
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
    // The profiles are the last items.
    val total = listState.layoutInfo.totalItemsCount
    listState.animateScrollToItem((total - order.size + index).coerceAtLeast(0))
    repeat(2) {
      copyHighlight.animateTo(1f, tween(300))
      delay(300)
      copyHighlight.animateTo(0f, tween(450))
    }
    highlightedId = null
    onHighlightConsumed()
  }

  val quickBlock = state.activeQuickBlock(now)
  val vacation = state.onVacation(now)
  val emergency = state.inEmergency(now)
  val statuses = remember(state, conditions) { state.profiles.associate { it.id to BlockEngine.status(it, state, conditions) } }
  val mood = when {
    emergency -> Mood.SLEEP
    quickBlock != null -> Mood.GUARD
    state.profiles.any { statuses[it.id] == BlockEngine.Status.BLOCKING && !state.isPaused(it, now) } -> Mood.CALM
    else -> Mood.SLEEP
  }
  // It rises when Home opens, not every time its header scrolls back into view.
  var risen by remember { mutableStateOf(false) }

  // The cards above the profiles, always in this order: see [NoticePanel].
  val u = update
  val notices = buildList<Pair<String, @Composable () -> Unit>> {
    diagnosticSession?.let { session ->
      add(
        "diagnostics" to {
          DiagnosticCard(session.isPaused, diagnostics::play, diagnostics::pause, diagnostics::stop, onClick = { navigate(Screen.Diagnostics) })
        },
      )
    }
    if (u is UpdateState.Available || u is UpdateState.Downloading || u is UpdateState.Installing) {
      add(
        "update" to {
          UpdateCard(
            u,
            waiting = state.pendingOn(UPDATE_FIELD) != null,
            onClick = { navigate(Screen.Settings(SettingsHighlight.UPDATES)) },
            onUpdate = vm::installUpdate,
            fieldStatus = { FieldStatus(vm, UPDATE_FIELD, Modifier.padding(top = 8.dp), showValue = false) },
          )
        },
      )
    }
    if (whatsNew) add("whats_new" to { WhatsNewBanner(onClick = { vm.whatsNewSeen(); notes = true }) })
    if (missing.isNotEmpty()) add("missing" to { MissingPermissionsCard(missing) { permissionsChecked++ } })
    if (state.pending.isNotEmpty()) add("waiting" to { WaitingCard(state, onClick = { navigate(Screen.Waiting) }) })
    if (state.settings.delaySeconds == 0L) add("setup" to { NoDelayCard(onSetDelay = { navigate(Screen.Settings(SettingsHighlight.DELAY)) }) })
    if (emergency) add("emergency" to { EmergencyCard(state, now, onClick = { navigate(Screen.Settings(SettingsHighlight.EMERGENCY)) }) })
    state.unblocked.filterValues { it.isSet(now) }.forEach { (target, pause) ->
      add("unblocked/$target" to { UnblockedCard(target, pause, now, vm::label, onBlock = { vm.submit(SetUnblock(target, null)) }) })
    }
    if (vacation) add("vacation" to { VacationCard(state, onClick = { navigate(Screen.Settings(SettingsHighlight.VACATION)) }) })
  }

  val halt = LocalHaltColors.current
  val header = halt.scenePrimary
  val sheet = MaterialTheme.colorScheme.surface
  val headerHeight = if (state.profiles.isEmpty()) 88.dp else 114.dp
  val headerPx = with(LocalDensity.current) { headerHeight.toPx() }
  // How far the sheet's edge is below the status bar: 0 or less once the header has scrolled away.
  val headerLeft = { if (listState.firstVisibleItemIndex > 0) 0f else headerPx - listState.firstVisibleItemScrollOffset }
  val onHeader by remember(headerPx) { derivedStateOf { headerLeft() > 0f } }
  val side = navOnSide()
  val insets = WindowInsets.safeDrawing
  val direction = LocalLayoutDirection.current
  val cutout: Density.() -> Int = { if (side) insets.getRight(this, direction) else 0 }
  LightStatusBar(onHeader && !side)

  var pausing by rememberSaveable { mutableStateOf<String?>(null) }
  // Here and not in its card, which can end up off the screen when the phone is turned.
  pausing?.let(state::profile)?.let { profile ->
    val lengths = profileLengths(now) { UsageFromEvents.nextDayStart(state, it, conditions.zone) }
    PauseSheet(
      title = stringResource(R.string.profile_pause_title, Shown.name(profile)),
      body = stringResource(R.string.profile_pause_body),
      lead = {
        val emoji = Shown.emoji(profile)
        if (emoji != null) ProfileIconImage(emoji, 34.dp, filled = true, tint = MaterialTheme.colorScheme.primary)
        else LeadIcon(AppIcons.Pause)
      },
      lengths = lengths,
      defaultLength = lengths.lastIndex,
      now = now,
      onDismiss = { pausing = null },
      onSave = { p -> vm.submit(SetPause(profile.id, p)) },
    )
  }

  val wholeRow: LazyGridItemSpanScope.() -> GridItemSpan = { GridItemSpan(maxLineSpan) }

  val bar = insets.asPaddingValues().calculateTopPadding()
  ScreenScaffold(
    // On the page and not on the list, which would be cut beside the camera.
    modifier = Modifier.headerAndSheet(header, sheet, bar, cutout) { bar.toPx() + headerLeft() },
    // With the floating bar, New profile is the button next to it.
    floatingActionButton = { if (side) MainFab(stringResource(R.string.new_profile), AppIcons.Add) { navigate(Screen.NewProfile) } },
  ) { padding ->
    LazyVerticalGrid(
      // Wide windows have room for square cards, as many per row as fit; an upright phone has one long card per row.
      columns = if (side) GridCells.Adaptive(SQUARE_CARD * LocalDensity.current.fontScale.coerceAtLeast(1f)) else GridCells.Fixed(1),
      state = listState,
      horizontalArrangement = Arrangement.spacedBy(6.dp),
      contentPadding = PaddingValues(
        top = padding.calculateTopPadding(),
        bottom = padding.calculateBottomPadding() + if (side) 96.dp else 4.dp,
        start = 16.dp,
        end = 16.dp,
      ),
      modifier = Modifier.fillMaxSize(),
    ) {
      item("header", span = wholeRow) {
        Row(
          // Cut at the bottom, where the sheet starts: the mascot stands behind it.
          Modifier.padding(bottom = 16.dp).fillMaxWidth().height(headerHeight).clipToBounds().padding(horizontal = 6.dp),
          verticalAlignment = Alignment.Bottom,
          horizontalArrangement = Arrangement.SpaceBetween,
        ) {
          Text(
            stringResource(R.string.app_name),
            style = MaterialTheme.typography.displaySmall,
            color = header.content,
            modifier = Modifier.padding(bottom = 20.dp).semantics { heading() },
          )
          if (state.profiles.isNotEmpty()) {
            // Taller than the header: it peeks from behind the sheet.
            MascotImage(
              state.settings.mascot,
              mood,
              Modifier.padding(end = 10.dp).wrapContentHeight(Alignment.Top, unbounded = true).requiredHeight(128.dp),
              look = Offset(-0.7f, 0.8f),
              tone = halt.mascotsOnDark.getValue(state.settings.mascot),
              enter = !risen,
            )
            LaunchedEffect(Unit) { risen = true }
          }
        }
      }
      if (notices.isNotEmpty()) item("notices", span = wholeRow) { NoticePanel(notices) }
      // Always above the profiles, so it stays in reach however many there are.
      item("quick", span = wholeRow) { Box(Modifier.padding(bottom = 6.dp)) { QuickBlockCard(vm, state, now, onCustomize = { navigate(Screen.Dumbphone()) }) } }
      if (state.profiles.isEmpty()) {
        item("empty", span = wholeRow) { EmptyProfiles(state.settings.mascot) }
      } else {
        itemsIndexed(order, key = { _, p -> p.id }) { i, p ->
          ReorderableItem(reorder, key = p.id) { dragging ->
            val moveUp = stringResource(R.string.move_up)
            val moveDown = stringResource(R.string.move_down)
            ProfileCard(
              vm = vm,
              profile = p,
              status = statuses[p.id] ?: BlockEngine.Status.OFF,
              paused = state.isPaused(p, now),
              pausedUntil = state.ownPauseEnd(p, now),
              // Its own pause can't make a difference until the vacation ends.
              canPause = !vacation,
              now = now,
              dayStartMinute = state.settings.dayStartMinute,
              togglePending = state.pendingOn(FieldKeys.enabled(p.id)) != null,
              pausePending = state.pendingOn(FieldKeys.pause(p.id)) != null,
              dragging = dragging,
              square = side,
              onPause = { pausing = p.id },
              shape = CardShape,
              highlight = { if (p.id == highlightedId) copyHighlight.value else 0f },
              onClick = { navigate(Screen.Profile(p.id)) },
              // Dragging isn't available to screen readers: offer moves as actions.
              moveActions = buildList {
                if (i > 0) add(CustomAccessibilityAction(moveUp) { vm.submit(MoveProfile(p.id, i - 1)); true })
                if (i < order.lastIndex) add(CustomAccessibilityAction(moveDown) { vm.submit(MoveProfile(p.id, i + 1)); true })
              },
              modifier = Modifier.padding(bottom = if (i == order.lastIndex) 12.dp else 6.dp).longPressDraggableHandle(
                onDragStarted = { haptic(HapticFeedbackConstants.LONG_PRESS) },
                onDragStopped = { saveOrder(p.id) },
              ),
            )
          }
        }
      }
    }
    if (side) {
      StatusBarStrip(padding.calculateTopPadding())
    } else {
      HeaderScrim(padding.calculateTopPadding(), header, sheet, { onHeader }) { listState.canScrollBackward }
    }
  }
  if (notes) WhatsNewSheet(vm, onDismiss = { notes = false })
}

/**
 * Scrolls back to item 0 when a top banner appears while the user is already near the top, so
 * the grid's key-anchoring on the item below doesn't hide the new banner behind the TopAppBar.
 */
@Composable
internal fun ScrollToTopWhenShown(visible: Boolean, listState: LazyGridState) {
  LaunchedEffect(visible) {
    if (visible && listState.firstVisibleItemIndex <= 1) listState.scrollToItem(0)
  }
}

private val SQUARE_CARD = 200.dp

/** As tall as it is wide, or taller when what is inside needs it. */
private fun Modifier.squareAtLeast() = layout { measurable, constraints ->
  val side = constraints.maxWidth.coerceAtLeast((SQUARE_CARD + 24.dp).roundToPx())
  val placeable = measurable.measure(constraints.copy(minHeight = side.coerceAtMost(constraints.maxHeight)))
  layout(placeable.width, placeable.height) { placeable.place(0, 0) }
}

@Composable
private fun ProfileCard(
  vm: MainViewModel,
  profile: Profile,
  status: BlockEngine.Status,
  paused: Boolean,
  /** The end of its own pause, when that decides: see [AppState.ownPauseEnd]. */
  pausedUntil: Long?,
  canPause: Boolean,
  now: Long,
  dayStartMinute: Int,
  togglePending: Boolean,
  pausePending: Boolean,
  dragging: Boolean,
  /** For a grid: the icon and the switch on top, the text below them, the times at the bottom. */
  square: Boolean,
  onPause: () -> Unit,
  shape: Shape,
  highlight: () -> Float,
  onClick: () -> Unit,
  moveActions: List<CustomAccessibilityAction>,
  modifier: Modifier = Modifier,
) {
  val context = LocalContext.current
  val blocking = status == BlockEngine.Status.BLOCKING && !paused
  val halt = LocalHaltColors.current
  val colors = MaterialTheme.colorScheme
  val pause = profile.pause?.takeIf { profile.enabled && it.isSet(now) }
  // Three looks beyond the switch (#28): blocking now (solid), on, off (muted). A paused profile
  // stays on: its text is as clear as ever, only its days and hours are muted. One that is off is
  // faded as a whole, except its switch, which still works.
  val content = if (blocking) halt.onBlocking else colors.onSurface
  val fade = Modifier.alpha(if (profile.enabled) 1f else DISABLED)
  val detail = if (blocking) halt.onBlocking else colors.onSurfaceVariant
  val (what, whenText, place) = remember(profile, context, Shown.isOn) { summary(context, profile) }
  // The same pieces in both shapes of the card; only where they go changes.
  val emoji: @Composable () -> Unit = {
    Shown.emoji(profile)?.let {
      ProfileIconImage(it, 34.dp, fade, filled = blocking, tint = if (blocking) halt.onBlocking else colors.primary)
    }
  }
  val name: @Composable (Modifier) -> Unit = {
    Column(it.then(fade)) {
      NameText(Shown.name(profile), style = MaterialTheme.typography.titleLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
      StatusLabel(status, paused, pausedUntil, Modifier.padding(top = 4.dp, bottom = 6.dp))
    }
  }
  // Pause when on; Resume (immediate) while a pause runs. One that is only scheduled has its own line below.
  val pauseButton = profile.enabled && canPause && (pause == null || pause.covers(now))
  val controls: @Composable () -> Unit = {
    if (pauseButton) {
      IconButton(
        onClick = { if (pause != null) vm.submit(SetPause(profile.id, null)) else onPause() },
        enabled = !pausePending,
        modifier = Modifier.height(36.dp),
      ) {
        Icon(
          painterResource(if (pause != null) AppIcons.PlayArrow else AppIcons.Pause),
          stringResource(if (pause != null) R.string.profile_resume else R.string.profile_pause),
        )
      }
    }
    CardSwitch(
      checked = profile.enabled,
      enabled = !togglePending,
      blocking = blocking,
      onCheckedChange = rememberToggleWithHaptic { vm.submit(SetEnabled(profile.id, it)) },
    )
  }
  val details: @Composable () -> Unit = {
    Column(fade, verticalArrangement = Arrangement.spacedBy(2.dp)) {
      // On one line when they fit, else the place goes below.
      FlowRow(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Detail(AppIcons.Block, what, detail)
        Detail(AppIcons.Place, place, detail)
      }
      if (profile.alwaysOn && !square) Detail(AppIcons.Schedule, whenText, detail)
    }
  }
  // When comes last on every card, as a line or as these bars, so the lines above never move.
  val times: @Composable () -> Unit = {
    if (profile.alwaysOn) {
      if (square) Box(fade) { Detail(AppIcons.Schedule, whenText, detail) }
    } else {
      val part = when {
        blocking -> halt.blockingTrack
        profile.enabled && !paused -> colors.primary
        else -> colors.outline
      }
      WeekStrip(
        profile.days,
        now = now,
        dayStartMinute = dayStartMinute,
        spoken = whenText,
        // Halfway to the card, or the letters would be hard to read on it.
        track = if (blocking) lerp(halt.blocking, halt.blockingLine, 0.5f) else halt.neutral,
        onTrack = content,
        part = part,
        onPart = when {
          blocking -> halt.blockingThumb
          profile.enabled && !paused -> colors.onPrimary
          else -> halt.card
        },
        todayLine = content,
        modifier = fade.padding(top = 8.dp),
      )
      DayStrip(
        profile,
        now = now,
        dayStartMinute = dayStartMinute,
        track = if (blocking) halt.blockingLine else halt.neutral,
        part = part,
        nowLine = content,
        behind = if (blocking) halt.blocking else halt.card,
        modifier = fade.padding(top = 3.dp),
      )
    }
  }
  val scheduledPause: @Composable () -> Unit = {
    // One that runs now is in the label under the name: this is for later, and the profile goes on until then.
    if (pause != null && !pause.covers(now)) {
      ScheduledPause(
        pause,
        // The same as the track of the days.
        container = if (blocking) lerp(halt.blocking, halt.blockingLine, 0.5f) else halt.neutral,
        content = content,
        enabled = !pausePending,
        onCancel = { vm.submit(SetPause(profile.id, null)) },
        modifier = Modifier.padding(top = 10.dp),
      )
    }
  }
  // Not Card(onClick): its clickable Surface adds Material3's internal childSemantics node,
  // which throws "visitAncestors called on an unattached node" when the item is detached while
  // dragging with auto-scroll. Semantics run whenever an accessibility service is on, and
  // GuardService always is, so the crash also took GuardService down. The click goes on the
  // content instead, which the Card already clips to its shape.
  Card(
    modifier = modifier.fillMaxWidth(),
    elevation = CardDefaults.cardElevation(defaultElevation = if (dragging) 8.dp else 0.dp),
    colors = CardDefaults.cardColors(containerColor = when {
      blocking -> halt.blocking
      profile.enabled -> halt.card
      // Opaque, or its shadow would show through while dragging.
      else -> lerp(colors.background, halt.card, DISABLED)
    }, contentColor = content),
    shape = shape,
  ) {
    val pulse = colors.primaryContainer
    Column(
      Modifier
        .fillMaxWidth()
        .drawBehind { highlight().let { if (it > 0f) drawRect(pulse, alpha = it) } }
        .clickable(onClick = onClick)
        .semantics { customActions = moveActions }
        .then(if (square) Modifier.squareAtLeast().padding(14.dp) else Modifier.padding(start = 14.dp, end = 14.dp, top = 9.dp, bottom = 11.dp)),
    ) {
      if (square) {
        Row(verticalAlignment = Alignment.CenterVertically) {
          emoji()
          Spacer(Modifier.weight(1f))
          controls()
        }
        name(Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 4.dp))
        details()
        Spacer(Modifier.weight(1f))
        times()
        scheduledPause()
      } else {
        Row(verticalAlignment = Alignment.CenterVertically) {
          Box(Modifier.width(42.dp), contentAlignment = Alignment.Center) { emoji() }
          Column(Modifier.weight(1f).padding(start = 12.dp)) {
            Row(Modifier.heightIn(min = 36.dp), verticalAlignment = Alignment.CenterVertically) {
              // The pause button has a margin of its own.
              name(Modifier.weight(1f).padding(end = if (pauseButton) 0.dp else 8.dp))
              controls()
            }
            details()
            times()
          }
        }
        scheduledPause()
      }
      // Changes to the profile as a whole; edits inside it stay in the profile screen (#45).
      val field = Modifier.padding(start = if (square) 0.dp else 4.dp, top = 4.dp)
      FieldStatus(vm, FieldKeys.enabled(profile.id), field, color = detail, narrow = square)
      FieldStatus(vm, FieldKeys.deleteProfile(profile.id), field, color = detail, narrow = square)
      FieldStatus(vm, FieldKeys.pause(profile.id), field, color = detail, narrow = square)
    }
  }
}

@Composable
private fun Detail(icon: Int, text: String, color: Color) {
  Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
    Icon(painterResource(icon), null, Modifier.padding(top = 2.dp).size(16.dp), tint = color)
    NameText(text, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium, color = color)
  }
}

/** What a profile blocks, when and where: one line each. */
private fun summary(context: Context, p: Profile): Triple<String, String, String> {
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
      p.siteMode == BlockMode.ALL_EXCEPT -> context.getString(R.string.summary_all_sites_except, p.siteCount)
      p.siteCount > 0 -> context.resources.getQuantityString(R.plurals.summary_sites, p.siteCount, p.siteCount)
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
  return Triple(what, whenText, ChangeText.placesText(context, p.places, p.placeMode))
}

@Composable
private fun QuickBlockCard(vm: MainViewModel, state: AppState, now: Long, onCustomize: () -> Unit) {
  val countdown by vm.dumbphoneCountdown.collectAsStateWithLifecycle()
  val apps by vm.apps.collectAsStateWithLifecycle()
  val alwaysAllowed by vm.alwaysAllowed.collectAsStateWithLifecycle()
  val context = LocalContext.current
  val d = state.settings.dumbphone
  val allowedLabels = remember(d.allowedApps, apps, alwaysAllowed) {
    d.allowedApps?.let { custom ->
      (custom - alwaysAllowed)
        .map { pkg -> apps.firstOrNull { it.packageName == pkg }?.label ?: vm.label(pkg) }
        .sortedBy { it.lowercase() }
    }
  }
  val subtitle = when {
    allowedLabels == null -> null
    allowedLabels.isEmpty() -> stringResource(R.string.quick_block_subtitle_none)
    else -> stringResource(
      R.string.quick_block_subtitle_apps,
      Format.list(context, listOf(stringResource(R.string.quick_block_calls)) + allowedLabels),
    )
  }
  QuickBlockCardContent(
    active = state.activeQuickBlock(now),
    countdown = countdown,
    now = now,
    stopPending = state.pendingOn(FieldKeys.QUICK_BLOCK_END) != null,
    onStart = vm::startQuickBlock,
    onExtend = { vm.extendQuickBlock(15) },
    onStop = vm::stopQuickBlock,
    onCancelCountdown = vm::cancelQuickBlockCountdown,
    durations = d.durations,
    subtitle = subtitle,
    onCustomize = onCustomize,
    fieldStatus = { FieldStatus(vm, FieldKeys.QUICK_BLOCK_END, Modifier.padding(top = 8.dp), color = LocalContentColor.current) },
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
  durations: List<Int> = DUMBPHONE_DEFAULT_DURATIONS,
  subtitle: String? = null,
  onCustomize: (() -> Unit)? = null,
  fieldStatus: @Composable () -> Unit = {},
) {
  val context = LocalContext.current
  val halt = LocalHaltColors.current
  val own = halt.dumbphone
  val (container, content) = when {
    countdown != null -> halt.outside to halt.onOutside
    active != null -> own.running to own.onRunning
    else -> own.card to own.onCard
  }
  Card(
    modifier = Modifier.fillMaxWidth(),
    colors = CardDefaults.cardColors(containerColor = container, contentColor = content),
    shape = MaterialTheme.shapes.extraLarge,
  ) {
    Column(Modifier.padding(16.dp)) {
      when {
        countdown != null -> Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
          TimeRing(
            left = countdown.secondsRemaining.toFloat() / COUNTDOWN_SECONDS,
            size = 104.dp,
            line = halt.onOutside,
            track = halt.onOutside.copy(alpha = 0.3f),
          ) { Text(countdown.secondsRemaining.toString(), style = MaterialTheme.typography.displayMedium) }
          Column(Modifier.weight(1f)) {
            Text(stringResource(R.string.quick_block_title), style = MaterialTheme.typography.titleLarge)
            Text(
              stringResource(
                R.string.quick_block_countdown,
                Format.duration(context, countdown.minutes * 60_000L),
                countdown.secondsRemaining,
              ),
              style = MaterialTheme.typography.bodyMedium,
              fontWeight = FontWeight.Medium,
              modifier = Modifier.padding(top = 2.dp, bottom = 10.dp),
            )
            QuickBlockCancelButton(stringResource(R.string.cancel), onCancelCountdown)
          }
        }
        active != null -> {
          Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            val left = (active.endsAt - now).coerceAtLeast(0L)
            val total = remember(active.endsAt, left / 60_000) { DumbphoneLiveUpdate.length(context, active.endsAt) }
            TimeRing(left = left.toFloat() / total, size = 118.dp, line = own.ring, track = own.ringTrack) {
              // Rounded up like the notification: "1 m left" until it ends.
              val minutes = ((left + 59_999) / 60_000).toInt()
              Text(
                if (minutes < 60) minutes.toString() else stringResource(R.string.unit_hours, minutes / 60L),
                style = MaterialTheme.typography.headlineMedium,
              )
              Text(
                if (minutes < 60) stringResource(R.string.quick_block_min_left)
                else stringResource(R.string.quick_block_h_min_left, minutes % 60),
                style = MaterialTheme.typography.labelMedium,
              )
            }
            Column(Modifier.weight(1f)) {
              // No end time: the ring already counts down to it.
              Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(bottom = 10.dp),
              ) {
                Text(
                  stringResource(R.string.quick_block_active),
                  style = MaterialTheme.typography.titleLarge,
                  modifier = Modifier.weight(1f),
                )
                if (onCustomize != null) {
                  IconButton(onClick = onCustomize, modifier = Modifier.size(36.dp)) {
                    Icon(painterResource(AppIcons.Tune), stringResource(R.string.quick_block_customize), tint = content)
                  }
                }
              }
              FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                  onClick = onExtend,
                  colors = ButtonDefaults.buttonColors(containerColor = own.runningButton, contentColor = own.onRunningButton),
                  contentPadding = PaddingValues(horizontal = 18.dp),
                ) { Text(stringResource(R.string.quick_block_extend)) }
                // Like every waiting change: grayed until it applies or is canceled below.
                QuickBlockCancelButton(stringResource(R.string.quick_block_stop), onStop, enabled = !stopPending)
              }
            }
          }
          fieldStatus()
        }
        else -> {
          Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Icon(painterResource(AppIcons.Dumbphone), null)
            Text(stringResource(R.string.quick_block_title), style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
            if (onCustomize != null) {
              IconButton(onClick = onCustomize, modifier = Modifier.size(36.dp)) {
                Icon(painterResource(AppIcons.Tune), stringResource(R.string.quick_block_customize), tint = content)
              }
            }
          }
          Text(
            subtitle ?: stringResource(R.string.quick_block_subtitle),
            style = MaterialTheme.typography.bodyMedium,
            color = own.detail,
            modifier = Modifier.padding(top = 3.dp, bottom = 12.dp),
          )
          QuickBlockDurations(durations, onStart)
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
    colors = ButtonDefaults.outlinedButtonColors(contentColor = contentColor, disabledContentColor = contentColor.copy(alpha = DISABLED)),
    border = BorderStroke(1.5.dp, contentColor.copy(alpha = if (enabled) 1f else 0.2f)),
    contentPadding = PaddingValues(horizontal = 18.dp),
  ) { Text(text) }
}

/** The quick block lengths, in minutes. One row at any width or font size: the buttons share it equally. */
@Composable
internal fun QuickBlockDurations(lengths: List<Int> = DUMBPHONE_DEFAULT_DURATIONS, onStart: (Int) -> Unit) {
  val context = LocalContext.current
  val own = LocalHaltColors.current.dumbphone
  Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
    lengths.forEachIndexed { i, m ->
      val start = if (i == 0) 24.dp else 8.dp
      val end = if (i == lengths.lastIndex) 24.dp else 8.dp
      Button(
        onClick = { onStart(m) },
        colors = ButtonDefaults.buttonColors(containerColor = own.button, contentColor = own.onButton),
        contentPadding = PaddingValues(horizontal = 4.dp, vertical = 8.dp),
        shape = RoundedCornerShape(topStart = start, bottomStart = start, topEnd = end, bottomEnd = end),
        modifier = Modifier.weight(1f).heightIn(min = 48.dp),
      ) { Text(Format.duration(context, m * 60_000L), maxLines = 1, softWrap = false) }
    }
  }
}

/** The notices on a background of their own, which sets them apart from Dumbphone mode and the profiles. */
@Composable
private fun NoticePanel(notices: List<Pair<String, @Composable () -> Unit>>) {
  Column(
    Modifier
      .padding(bottom = 6.dp)
      .fillMaxWidth()
      // Around the corners of the cards, 28, with the same space all along.
      .background(LocalHaltColors.current.neutral, RoundedCornerShape(34.dp))
      .padding(6.dp),
    verticalArrangement = Arrangement.spacedBy(6.dp),
  ) {
    notices.forEach { (id, card) -> key(id) { card() } }
  }
}

/** How many changes wait for the Time Delay; opens Waiting changes. */
@Composable
private fun WaitingCard(state: AppState, onClick: () -> Unit) {
  val count = state.pending.size
  Notice(
    icon = AppIcons.HourglassTop,
    title = pluralStringResource(R.plurals.waiting_card_title, count, count),
    text = stringResource(R.string.waiting_card_hint),
    tone = LocalHaltColors.current.icons.waiting,
    onClick = onClick,
  )
}

@Composable
private fun NoDelayCard(onSetDelay: () -> Unit) {
  Notice(
    icon = AppIcons.HourglassTop,
    title = stringResource(R.string.no_delay_title),
    text = stringResource(R.string.no_delay_body),
    tone = LocalHaltColors.current.icons.waiting,
  ) {
    // Under the text, past the icon.
    Button(onClick = onSetDelay, modifier = Modifier.padding(start = 56.dp, top = 8.dp, bottom = 2.dp)) {
      Text(stringResource(R.string.set_time_delay))
    }
  }
}

@Composable
private fun EmergencyCard(state: AppState, now: Long, onClick: () -> Unit) {
  val e = state.emergency ?: return
  val left = (e.endsAt - now).coerceAtLeast(0L)
  Notice(
    icon = AppIcons.Warning,
    title = stringResource(R.string.emergency_active),
    text = stringResource(R.string.emergency_remaining, Format.duration(LocalContext.current, left)),
    tone = LocalHaltColors.current.icons.danger,
    onClick = onClick,
  )
}

/** One thing unblocked from the block screen: until when, and the way to block it again at once. */
@Composable
private fun UnblockedCard(target: String, pause: Pause, now: Long, label: (String) -> String, onBlock: () -> Unit) {
  val context = LocalContext.current
  val running = pause.covers(now)
  Notice(
    icon = AppIcons.LockOpen,
    title = ChangeText.unblockName(context, target, label),
    text = if (running) stringResource(R.string.unblocked_until, Format.dateTime(context, pause.endsAt))
    else stringResource(R.string.unblock_scheduled, Format.dateTime(context, pause.startsAt)),
    tone = LocalHaltColors.current.icons.other,
    trailing = { TextButton(onClick = onBlock) { Text(stringResource(if (running) R.string.block_now else R.string.cancel)) } },
  )
}

@Composable
private fun VacationCard(state: AppState, onClick: () -> Unit) {
  val v = state.settings.vacation ?: return
  Notice(
    icon = AppIcons.BeachAccess,
    title = stringResource(R.string.vacation_active),
    text = stringResource(R.string.vacation_until, Format.dateTime(LocalContext.current, v.endsAt)),
    // The same as in Settings, like the one of the update.
    tone = LocalHaltColors.current.icons.other,
    onClick = onClick,
  )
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
  Notice(
    icon = AppIcons.SystemUpdate,
    title = stringResource(R.string.update_available_home),
    tone = LocalHaltColors.current.icons.other,
    text = when (update) {
      is UpdateState.Downloading -> stringResource(R.string.update_downloading)
      is UpdateState.Installing -> stringResource(R.string.update_installing)
      else -> if (waiting) stringResource(R.string.update_waiting) else null
    },
    onClick = onClick,
    trailing = if (update is UpdateState.Available && !waiting) ({
      Button(onClick = { onUpdate(update.release) }) { Text(stringResource(R.string.update_now)) }
    }) else null,
  ) {
    if (update is UpdateState.Downloading) {
      // The snapshot [update], never the live state: see the progress bar in Settings.
      ProgressLine(Modifier.padding(top = 10.dp, bottom = 4.dp)) { update.progress }
    }
    fieldStatus()
  }
}

@Composable
private fun EmptyProfiles(mascot: Mascot) {
  Column(
    Modifier.fillMaxWidth().padding(top = 44.dp, start = 22.dp, end = 22.dp),
    horizontalAlignment = Alignment.CenterHorizontally,
  ) {
    MascotImage(mascot, Mood.CALM, size = 190.dp, look = Offset(0.5f, 0.8f))
    Text(
      stringResource(R.string.no_profiles_title),
      style = MaterialTheme.typography.headlineSmall,
      modifier = Modifier.padding(top = 18.dp, bottom = 6.dp),
    )
    Text(
      stringResource(R.string.no_profiles_body),
      style = MaterialTheme.typography.bodyLarge,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
      textAlign = TextAlign.Center,
    )
  }
}
