package io.github.teoang.haltnow.ui.profile

import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Place
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.SmartDisplay
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.teoang.haltnow.R
import io.github.teoang.haltnow.core.AppAccess
import io.github.teoang.haltnow.core.AppCategory
import io.github.teoang.haltnow.core.AppRule
import io.github.teoang.haltnow.core.BlockEngine
import io.github.teoang.haltnow.core.BlockMode
import io.github.teoang.haltnow.core.BlockReason
import io.github.teoang.haltnow.core.DeleteProfile
import io.github.teoang.haltnow.core.FieldKeys
import io.github.teoang.haltnow.core.Profile
import io.github.teoang.haltnow.core.ProfileDiff
import io.github.teoang.haltnow.core.ProfileOption
import io.github.teoang.haltnow.core.Schedule
import io.github.teoang.haltnow.core.SetEnabled
import io.github.teoang.haltnow.core.TimeDelay
import io.github.teoang.haltnow.core.get
import io.github.teoang.haltnow.ui.MainViewModel
import io.github.teoang.haltnow.ui.ProfileHighlight
import io.github.teoang.haltnow.ui.SubpageStack
import io.github.teoang.haltnow.ui.components.BackTopBar
import io.github.teoang.haltnow.ui.components.CardSwitch
import io.github.teoang.haltnow.ui.components.ChangeText
import io.github.teoang.haltnow.ui.components.CountBadge
import io.github.teoang.haltnow.ui.components.EmojiImage
import io.github.teoang.haltnow.ui.components.FieldStatus
import io.github.teoang.haltnow.ui.components.Format
import io.github.teoang.haltnow.ui.components.Group
import io.github.teoang.haltnow.ui.components.HaltSheet
import io.github.teoang.haltnow.ui.components.HeaderScrim
import io.github.teoang.haltnow.ui.components.LeadIcon
import io.github.teoang.haltnow.ui.components.isSideways
import io.github.teoang.haltnow.ui.components.LightStatusBar
import io.github.teoang.haltnow.ui.components.MainFab
import io.github.teoang.haltnow.ui.components.PausedChip
import io.github.teoang.haltnow.ui.components.ScreenScaffold
import io.github.teoang.haltnow.ui.components.SettingRow
import io.github.teoang.haltnow.ui.components.SquareIconButton
import io.github.teoang.haltnow.ui.components.StatusBarStrip
import io.github.teoang.haltnow.ui.components.headerAndSheet
import io.github.teoang.haltnow.ui.components.rememberToggleWithHaptic
import io.github.teoang.haltnow.ui.components.scallop
import io.github.teoang.haltnow.ui.highlightOptionFor
import io.github.teoang.haltnow.ui.highlightSectionFor
import io.github.teoang.haltnow.ui.theme.LocalHaltColors
import io.github.teoang.haltnow.ui.theme.SceneColors
import java.util.UUID
import kotlinx.coroutines.delay

private enum class Section(val title: Int, val prefix: String) {
  APPS(R.string.field_apps, "app"),
  SITES(R.string.field_sites, "site"),
  APP_SECTIONS(R.string.section_app_sections, "shorts"),
  WHEN(R.string.field_when, "when"),
  PLACE(R.string.field_place, "place"),
  OPTIONS(R.string.wizard_options, "option"),
}

/** Fields of a section, to count its waiting changes. */
private fun Section.owns(field: String, id: String): Boolean {
  val rest = field.removePrefix("p/$id/")
  return when (this) {
    Section.APPS -> rest.startsWith("app/") || rest.startsWith("cat/") || rest == "other_apps" || rest == "screen_time" ||
      rest == optionField(ProfileOption.BLOCK_NEW_APPS)
    Section.SITES -> rest.startsWith("site")
    Section.WHEN -> rest == "always" || rest.startsWith("day/") || rest == "windows"
    Section.PLACE -> rest == "place"
    Section.APP_SECTIONS -> ProfileOption.entries.any { it.group == ProfileOption.Group.APP_SECTIONS && rest == optionField(it) }
    Section.OPTIONS -> rest.startsWith("dnd/") ||
      ProfileOption.entries.any { it.group == ProfileOption.Group.WHILE_BLOCKING && rest == optionField(it) }
  }
}

private fun Section.matches(highlight: ProfileHighlight): Boolean = when (highlight) {
  ProfileHighlight.APPS -> this == Section.APPS
  ProfileHighlight.SITES -> this == Section.SITES
  ProfileHighlight.APP_SECTIONS -> this == Section.APP_SECTIONS
  ProfileHighlight.WHEN -> this == Section.WHEN
  ProfileHighlight.PLACE -> this == Section.PLACE
  ProfileHighlight.OPTIONS -> this == Section.OPTIONS
}

private fun optionField(o: ProfileOption) = "option/${o.name}"

private const val PAGE_ROOT = "root"
private const val PAGE_DND_DISPLAY = "dnd_display"

/**
 * Editing a profile. Every edit is saved at once as granular changes (#20): what tightens
 * applies right away, what loosens waits for the Time Delay with its status under the field.
 * The editor shows the profile as it will be once those waiting changes apply, so undoing one
 * cancels it.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProfileScreen(
  vm: MainViewModel,
  id: String,
  onBack: () -> Unit,
  highlight: ProfileHighlight? = null,
  highlightReason: BlockReason.Kind? = null,
  onCopied: (String) -> Unit = {},
  /** Next to [ProfileListPane], which has the way back: no Back arrow and no Done here. */
  pane: Boolean = false,
) {
  val state by vm.state.collectAsStateWithLifecycle()
  val apps by vm.apps.collectAsStateWithLifecycle()
  val alwaysAllowed by vm.alwaysAllowed.collectAsStateWithLifecycle()
  val saved = state.profile(id)
  if (saved == null) {
    LaunchedEffect(Unit) { onBack() }
    return
  }
  val context = LocalContext.current
  val draft = remember(state) { TimeDelay.projectedProfile(state, id) ?: saved }
  val edit: (Profile) -> Unit = { new -> vm.submit(ProfileDiff.changes(draft, new.copy(enabled = draft.enabled), state.savedPlaces())) }
  var section by rememberSaveable { mutableStateOf<Section?>(null) }
  var dndDisplay by rememberSaveable { mutableStateOf(false) }
  val goBack: () -> Unit = {
    when {
      dndDisplay -> dndDisplay = false
      section != null -> section = null
      else -> onBack()
    }
  }
  var confirmDelete by remember { mutableStateOf(false) }
  var renaming by remember { mutableStateOf(false) }
  val defaultCopyName = stringResource(R.string.copy_profile_default_name, draft.name)
  val sectionTarget = highlight ?: highlightSectionFor(highlightReason)
  var pendingInnerReason by remember(highlightReason) { mutableStateOf(highlightReason) }
  val sectionBringIntoView = remember { BringIntoViewRequester() }
  val sectionHighlight = remember { Animatable(0f) }
  // Android Settings-style scroll and highlight pulse when arriving from a block banner or waiting change.
  LaunchedEffect(sectionTarget, highlightReason) {
    if (sectionTarget == null) return@LaunchedEffect
    sectionHighlight.snapTo(0f)
    delay(250)
    sectionBringIntoView.bringIntoView()
    repeat(2) {
      sectionHighlight.animateTo(1f, tween(300))
      delay(300)
      sectionHighlight.animateTo(0f, tween(450))
    }
  }

  BackHandler(enabled = section != null) { goBack() }
  val status: StatusSlot = { field -> FieldStatus(vm, field) }
  val isPending: (String) -> Boolean = { field -> state.pendingOn(field) != null }
  val subpageStack = buildList {
    add(PAGE_ROOT)
    section?.let { s ->
      add("section:${s.name}")
      if (s == Section.OPTIONS && dndDisplay) add(PAGE_DND_DISPLAY)
    }
  }

  // Each subpage keeps its own scroll and top-bar state while a child page is open (#67).
  SubpageStack(subpageStack) { page ->
    val scroll = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    val halt = LocalHaltColors.current
    val header = halt.scenePrimary
    val sheet = MaterialTheme.colorScheme.surface
    val rootScroll = rememberScrollState()
    // Measured: the name can take more than one line.
    var headerHeight by remember { mutableIntStateOf(0) }
    val headerLeft = { headerHeight - rootScroll.value }
    val onHeader by remember { derivedStateOf { headerHeight == 0 || headerLeft() > 0 } }
    val insets = WindowInsets.safeDrawing
    val direction = LocalLayoutDirection.current
    val bar = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    // Next to the list the clock is on the list's light color, so the strip on top is light here too.
    val cutout: Density.() -> Int = { insets.getRight(this, direction) }
    if (page == PAGE_ROOT) LightStatusBar(onHeader && !pane)
    ScreenScaffold(
      modifier = if (page == PAGE_ROOT) {
        Modifier.headerAndSheet(
          header,
          sheet,
          bar,
          cutout = cutout,
          cutoutLeft = { if (pane) 0 else insets.getLeft(this, direction) },
        ) { bar.toPx() + headerLeft() }
      } else {
        Modifier.nestedScroll(scroll.nestedScrollConnection)
      },
      topBar = {
        if (page != PAGE_ROOT) {
          BackTopBar(
            title = if (page == PAGE_DND_DISPLAY) stringResource(R.string.option_dnd) else section?.let { stringResource(it.title) }.orEmpty(),
            onBack = goBack,
            scroll = scroll,
          )
        }
      },
      // Edits are saved as they're made: Done only leaves, within thumb reach (#38).
      floatingActionButton = {
        if (!pane || page != PAGE_ROOT) MainFab(stringResource(R.string.done), Icons.Rounded.Check) {
          when {
            dndDisplay -> dndDisplay = false
            section != null -> section = null
            else -> onBack()
          }
        }
      },
    ) { padding ->
      // Room for the Done button below the last row.
      val listPadding = PaddingValues(top = padding.calculateTopPadding(), bottom = padding.calculateBottomPadding() + 96.dp)
      when {
        page == PAGE_DND_DISPLAY -> Column(Modifier.padding(padding).verticalScroll(rememberScrollState()).padding(bottom = 96.dp)) {
          DndDisplayEditor(draft, edit, status, isPending)
        }
        section == Section.APPS -> {
          val now by vm.now.collectAsStateWithLifecycle()
          val usage = remember(now) { vm.todayUsage(id) }
          val stats by vm.stats.collectAsStateWithLifecycle()
          val usageToday = stats.days[vm.statsToday().toString()]?.msByApp.orEmpty()
          AppsEditor(
            draft, apps, edit, listPadding, status,
            waiting = saved, alwaysAllowed = alwaysAllowed, isPending = isPending, usage = usage, usageToday = usageToday,
            lockedFor = { field ->
              state.pendingOn(field)?.let {
                stringResource(R.string.locked_for, Format.waiting(LocalContext.current, it, now))
              }
            },
            highlightReason = pendingInnerReason?.takeIf { highlightSectionFor(it) == ProfileHighlight.APPS },
            onHighlightConsumed = { pendingInnerReason = null },
          )
        }
        section == Section.SITES -> SitesEditor(draft, edit, listPadding, status, waiting = saved, isPending = isPending)
        section == Section.WHEN -> Column(Modifier.padding(padding).verticalScroll(rememberScrollState()).padding(bottom = 96.dp)) {
          WhenEditor(draft, edit, status, isPending = isPending)
        }
        section == Section.PLACE -> Column(Modifier.padding(padding).verticalScroll(rememberScrollState()).padding(bottom = 96.dp)) {
          PlacesEditor(
            draft,
            state.savedPlaces(),
            edit,
            status,
            Modifier.padding(top = 8.dp),
            isPending = isPending,
            lessPreciseLocation = state.settings.lessPreciseLocation,
          )
        }
        section == Section.OPTIONS -> Column(Modifier.padding(padding).verticalScroll(rememberScrollState()).padding(bottom = 96.dp)) {
          OptionsEditor(draft, edit, status, Modifier.padding(top = 8.dp), onOpenDnd = { dndDisplay = true }, isPending = isPending)
        }
        section == Section.APP_SECTIONS -> Column(Modifier.padding(padding).verticalScroll(rememberScrollState()).padding(bottom = 96.dp)) {
          AppSectionsEditor(
            draft,
            edit,
            status,
            Modifier.padding(top = 8.dp),
            isPending = isPending,
            highlightOption = highlightOptionFor(pendingInnerReason),
            onHighlightConsumed = { pendingInnerReason = null },
          )
        }
        else -> {
          Column(Modifier.verticalScroll(rootScroll).padding(top = bar, bottom = padding.calculateBottomPadding() + 96.dp)) {
            ProfileHeader(
              vm,
              saved,
              draft,
              header,
              onBack = goBack,
              onRename = { renaming = true },
              onCopy = {
                val copy = draft.duplicate(newId = UUID.randomUUID().toString(), newName = defaultCopyName)
                // Without the saved places: a copy never renames or edits a shared place.
                vm.submit(ProfileDiff.changes(null, copy))
                onCopied(copy.id)
              },
              onDelete = { confirmDelete = true },
              pane = pane,
              modifier = Modifier.onSizeChanged { headerHeight = it.height },
            )
            Spacer(Modifier.height(18.dp))
            val fields = listOf(FieldKeys.enabled(id), FieldKeys.deleteProfile(id), FieldKeys.name(id))
            if (fields.any { state.pendingOn(it) != null }) {
              Column(Modifier.padding(horizontal = 16.dp).padding(bottom = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                fields.forEach { FieldStatus(vm, it) }
              }
            }
            Group {
              Section.entries.forEach { s ->
                val waiting = state.pendingFor(id).count { s.owns(it.change.field, id) } +
                  if (s == Section.PLACE) draft.places.count { isPending(FieldKeys.editPlace(it.identity())) } else 0
                val highlighted = sectionTarget != null && s.matches(sectionTarget)
                SettingRow(
                  title = stringResource(s.title),
                  subtitle = sectionSummary(context, s, draft, vm::label),
                  icon = when (s) {
                    Section.APPS -> Icons.Rounded.Apps
                    Section.SITES -> Icons.Rounded.Language
                    Section.APP_SECTIONS -> Icons.Rounded.SmartDisplay
                    Section.WHEN -> Icons.Rounded.Schedule
                    Section.PLACE -> Icons.Rounded.Place
                    Section.OPTIONS -> Icons.Rounded.Tune
                  },
                  iconTone = when (s) {
                    Section.APPS, Section.WHEN -> halt.icons.soft
                    Section.SITES, Section.PLACE -> halt.icons.other
                    Section.APP_SECTIONS -> halt.icons.strong
                    Section.OPTIONS -> halt.icons.quiet
                  },
                  onClick = { section = s },
                  trailing = if (waiting > 0) ({ CountBadge(waiting) }) else null,
                  modifier = if (highlighted) {
                    Modifier
                      .bringIntoViewRequester(sectionBringIntoView)
                      .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = sectionHighlight.value))
                  } else {
                    Modifier
                  },
                )
              }
            }
          }
          if (pane) StatusBarStrip(bar) else HeaderScrim(bar, header, sheet, { onHeader }) { rootScroll.canScrollBackward }
        }
      }
    }
  }

  if (confirmDelete) {
    HaltSheet(
      title = stringResource(R.string.delete_profile_title, saved.name),
      subtitle = if (saved.enabled && state.settings.delaySeconds > 0L) {
        stringResource(R.string.delete_profile_waits, Format.delay(context, state.settings.delaySeconds))
      } else {
        stringResource(R.string.delete_profile_body)
      },
      lead = { LeadIcon(Icons.Rounded.Delete, tone = LocalHaltColors.current.icons.danger) },
      onDismiss = { confirmDelete = false },
      confirm = stringResource(R.string.delete),
      onConfirm = {
        val queued = vm.submit(DeleteProfile(id))
        if (queued.isEmpty()) onBack()
      },
      danger = true,
    )
  }
  if (renaming) {
    var name by remember { mutableStateOf(draft.name) }
    var emoji by remember { mutableStateOf(draft.emoji) }
    HaltSheet(
      title = stringResource(R.string.rename),
      onDismiss = { renaming = false },
      confirm = stringResource(R.string.save),
      onConfirm = { edit(draft.copy(name = name.trim(), emoji = emoji)) },
      confirmEnabled = name.isNotBlank(),
    ) {
      if (isSideways()) {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
          Column(Modifier.weight(0.8f)) { NameEditor(draft.copy(name = name), { name = it.name }, emoji = emoji) }
          Column(Modifier.weight(1.2f)) { EmojiPicker(emoji, { emoji = it }) }
        }
      } else {
        NameEditor(draft.copy(name = name), { name = it.name }, emoji = emoji)
        EmojiPicker(emoji, { emoji = it })
      }
    }
  }
}

/**
 * The full-color top of a profile: its name (a button that opens Rename), what it is doing now
 * and its switch. No strip of the day here: the When row has the hours.
 */
@Composable
private fun ProfileHeader(
  vm: MainViewModel,
  saved: Profile,
  draft: Profile,
  colors: SceneColors,
  onBack: () -> Unit,
  onRename: () -> Unit,
  onCopy: () -> Unit,
  onDelete: () -> Unit,
  modifier: Modifier = Modifier,
  /** Lower, on one row: next to the list a phone on its side has little height. */
  pane: Boolean = false,
) {
  val context = LocalContext.current
  val halt = LocalHaltColors.current
  val state by vm.state.collectAsStateWithLifecycle()
  val now by vm.now.collectAsStateWithLifecycle()
  val conditions = remember(state, now / 1000) { vm.conditions() }
  val status = remember(saved, state, conditions) { BlockEngine.status(saved, state, conditions) }
  val paused = state.isPaused(saved, now)
  val blocking = status == BlockEngine.Status.BLOCKING && !paused
  val isPending = { field: String -> state.pendingOn(field) != null }
  val actions: @Composable () -> Unit = {
    SquareIconButton(Icons.Rounded.ContentCopy, stringResource(R.string.copy_profile), onCopy, container = colors.shape, content = colors.content)
    SquareIconButton(
      Icons.Rounded.Delete,
      stringResource(R.string.delete_profile),
      onDelete,
      enabled = !isPending(FieldKeys.deleteProfile(saved.id)),
      container = colors.shape,
      content = colors.content,
    )
  }
  Column(modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = if (pane) 6.dp else 0.dp, bottom = if (pane) 12.dp else 22.dp)) {
    if (!pane) {
      Row(Modifier.padding(vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        SquareIconButton(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.back), onBack, container = colors.shape, content = colors.content)
        Spacer(Modifier.weight(1f))
        actions()
      }
    }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
      Row(
        Modifier
          .weight(1f)
          .clip(MaterialTheme.shapes.extraLarge)
          .clickable(onClickLabel = stringResource(R.string.rename), onClick = onRename)
          .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
      ) {
        draft.emoji?.takeIf { it.isNotEmpty() }?.let { emoji ->
          Box(
            Modifier.size(if (pane) 64.dp else 88.dp).drawWithCache {
              val shape = scallop(9, 0.06f, size.width / 2, size.height / 2, size.width / 2)
              onDrawBehind { drawPath(shape, halt.blockingLine) }
            },
            contentAlignment = Alignment.Center,
          ) { EmojiImage(emoji, if (pane) 40.dp else 54.dp) }
        }
        Column(Modifier.weight(1f)) {
          Text(
            draft.name,
            style = if (pane) MaterialTheme.typography.headlineSmall else MaterialTheme.typography.headlineLarge,
            color = colors.content,
            maxLines = 3,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.semantics { heading() },
          )
          if (blocking) {
            val end = remember(saved, conditions) { Schedule.windowEnd(saved, conditions.time)?.toInstant()?.toEpochMilli() }
            Text(
              when {
                end == null -> stringResource(R.string.status_blocking)
                else -> stringResource(R.string.status_blocking_until, Format.dateTime(context, end))
              },
              style = MaterialTheme.typography.titleSmall,
              color = colors.content,
            )
          } else if (paused && status != BlockEngine.Status.OFF) {
            Box(Modifier.padding(top = 4.dp)) {
              PausedChip(saved.pause?.takeIf { it.covers(now) }?.let { stringResource(R.string.profile_paused_until, Format.dateTime(context, it.endsAt)) })
            }
          }
        }
      }
      if (pane) actions()
      val label = saved.name
      Box(Modifier.semantics { contentDescription = label }) {
        CardSwitch(
          checked = saved.enabled,
          enabled = !isPending(FieldKeys.enabled(saved.id)),
          blocking = true,
          onCheckedChange = rememberToggleWithHaptic { vm.submit(SetEnabled(saved.id, it)) },
        )
      }
    }
  }
}

private fun sectionSummary(context: Context, s: Section, p: Profile, label: (String) -> String): String = when (s) {
  Section.APPS -> appsSummary(context, p, label)
  Section.SITES -> when {
    p.siteMode == BlockMode.ALL_EXCEPT -> context.getString(R.string.summary_all_sites_except, p.sites.size)
    p.sites.isEmpty() -> context.getString(R.string.none)
    else -> p.sites.sorted().take(3).joinToString(", ") + if (p.sites.size > 3) " +${p.sites.size - 3}" else ""
  }
  Section.WHEN -> if (p.alwaysOn) context.getString(R.string.when_always_long)
  else context.getString(
    R.string.summary_schedule,
    Format.days(context, p.days),
    Format.windows(context, p.windows),
  )
  Section.PLACE -> ChangeText.placesText(context, p.places, p.placeMode)
  Section.APP_SECTIONS -> ProfileOption.entries.filter { it.group == ProfileOption.Group.APP_SECTIONS && p.options.get(it) }
    .joinToString(", ") { context.getString(appSectionShort(it)) }
    .ifEmpty { context.getString(R.string.none) }
  Section.OPTIONS -> ProfileOption.entries.filter { it.group == ProfileOption.Group.WHILE_BLOCKING && p.options.get(it) }
    .joinToString(", ") { ChangeText.optionTitle(context, it) }
    .ifEmpty { context.getString(R.string.none) }
}

/** "Instagram, TikTok, YouTube" (apps with a rule that restricts them), "All apps except 2", and the screen time. */
fun appsSummary(context: Context, p: Profile, label: (String) -> String): String {
  val parts = buildList {
    if (p.otherApps == AppAccess.BLOCKED) {
      val except = p.appRules.values.count { it.access != AppRule.Access.BLOCKED } +
        p.categoryRules.values.count { it.rule.access != AppRule.Access.BLOCKED }
      add(context.getString(R.string.summary_all_apps_except, except))
    } else {
      // Categories first, in their order, then apps by name.
      val restricted = AppCategory.entries.filter { c -> p.categoryRules[c.id]?.rule?.access.let { it != null && it != AppRule.Access.ALLOWED } }
        .map { context.getString(it.title()) } +
        p.appRules.filterValues { it.access != AppRule.Access.ALLOWED }.keys.map(label).sorted()
      if (restricted.isNotEmpty()) add(restricted.take(4).joinToString(", ") + if (restricted.size > 4) " +${restricted.size - 4}" else "")
    }
    p.screenTimeMinutes?.let { add(context.getString(R.string.summary_screen_time, Format.duration(context, it * 60_000L))) }
  }
  return parts.joinToString(" · ").ifEmpty { context.getString(R.string.none) }
}

/** The short name of an App section, for the profile's summary. */
private fun appSectionShort(o: ProfileOption): Int = when (o) {
  ProfileOption.BLOCK_SHORTS -> R.string.short_youtube
  ProfileOption.BLOCK_YOUTUBE_SUBSCRIPTIONS -> R.string.youtube_subscriptions_label
  ProfileOption.BLOCK_REELS -> R.string.short_instagram
  ProfileOption.BLOCK_WHATSAPP_UPDATES -> R.string.whatsapp_updates_label
  else -> R.string.whatsapp_communities_label
}
