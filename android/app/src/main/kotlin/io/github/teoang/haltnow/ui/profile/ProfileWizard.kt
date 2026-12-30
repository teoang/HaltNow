package io.github.teoang.haltnow.ui.profile

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSerializable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.teoang.haltnow.R
import io.github.teoang.haltnow.core.AppAccess
import io.github.teoang.haltnow.core.BlockMode
import io.github.teoang.haltnow.core.DeleteProfile
import io.github.teoang.haltnow.core.Profile
import io.github.teoang.haltnow.core.ProfileDiff
import io.github.teoang.haltnow.core.TimeDelay
import io.github.teoang.haltnow.core.UsersOwn
import io.github.teoang.haltnow.core.isNamed
import io.github.teoang.haltnow.core.siteCount
import io.github.teoang.haltnow.diagnostics.Shown
import io.github.teoang.haltnow.ui.MainViewModel
import androidx.navigationevent.NavigationEventInfo
import androidx.navigationevent.compose.NavigationBackHandler
import androidx.navigationevent.compose.rememberNavigationEventState
import io.github.teoang.haltnow.ui.components.BigButton
import io.github.teoang.haltnow.ui.components.BigOutlinedButton
import io.github.teoang.haltnow.ui.components.FieldStatus
import io.github.teoang.haltnow.ui.components.HaltSheet
import io.github.teoang.haltnow.ui.components.LeadIcon
import io.github.teoang.haltnow.ui.components.ListPane
import io.github.teoang.haltnow.ui.components.PaneItem
import io.github.teoang.haltnow.ui.components.ScreenScaffold
import io.github.teoang.haltnow.ui.components.SquareIconButton
import io.github.teoang.haltnow.ui.components.isSideways
import io.github.teoang.haltnow.ui.settings.ScreenTimeExcludedSheet
import io.github.teoang.haltnow.ui.theme.LocalHaltColors
import io.github.teoang.haltnow.ui.twoPanes
import java.util.UUID
import io.github.teoang.haltnow.ui.components.AppIcons

private enum class WizardStep(val title: Int, val skippable: Boolean = false, val section: Section? = null) {
  NAME(R.string.wizard_name),
  APPS(R.string.field_apps, true, Section.APPS),
  SITES(R.string.field_sites, true, Section.SITES),
  APP_SECTIONS(R.string.section_app_sections, true, Section.APP_SECTIONS),
  WHEN(R.string.field_when, section = Section.WHEN),
  PLACES(R.string.field_place, true, Section.PLACE),
  DND(R.string.option_dnd, section = Section.DND),
}

/**
 * New profile, one screen per step. Past its name the profile is saved, off, and the other steps
 * edit it as [ProfileScreen] does: closing HaltNow halfway loses nothing. With room for it, the steps are a
 * [ListPane] on the left, as the profiles and Settings have: each shows what was chosen, and opens with a tap.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProfileWizard(vm: MainViewModel, onDone: (String) -> Unit, onCancel: () -> Unit) {
  val apps by vm.apps.collectAsStateWithLifecycle()
  val alwaysAllowed by vm.alwaysAllowed.collectAsStateWithLifecycle()
  val state by vm.state.collectAsStateWithLifecycle()
  val id = rememberSaveable { UUID.randomUUID().toString() }
  // The name and the icon, saved when their step is left: not at every letter.
  var typed by rememberSerializable { mutableStateOf(Profile(id = id, name = "", emoji = ProfileIcons.DEFAULT)) }
  val saved = state.profile(id)
  val draft = remember(state) { TimeDelay.projectedProfile(state, id) ?: saved }
  @OptIn(UsersOwn::class)
  val profile = draft?.copy(name = typed.name, emoji = typed.emoji) ?: typed
  @OptIn(UsersOwn::class)
  val edit: (Profile) -> Unit = { new ->
    val name = new.name.trim().ifEmpty { draft?.name.orEmpty() }
    vm.submit(ProfileDiff.changes(draft, new.copy(name = name, enabled = draft?.enabled == true), state.savedPlaces(), state))
  }
  // The profile is off, but a place it shares with one that is on can wait.
  val status: StatusSlot = { field -> FieldStatus(vm, field) }
  var index by rememberSaveable { mutableIntStateOf(0) }
  var excludedSheet by rememberSaveable { mutableStateOf(false) }
  var keepSheet by rememberSaveable { mutableStateOf(false) }
  val step = WizardStep.entries[index]
  val goTo: (Int) -> Unit = { i ->
    if (step == WizardStep.NAME) edit(profile)
    index = i
  }
  val close: () -> Unit = {
    if (saved == null) {
      onCancel()
    } else {
      if (step == WizardStep.NAME) edit(profile)
      keepSheet = true
    }
  }
  val back: () -> Unit = {
    if (index > 0) index-- else close()
  }
  NavigationBackHandler(
    state = rememberNavigationEventState(NavigationEventInfo.None),
    isBackEnabled = index > 0 || saved != null,
    onBackCompleted = back,
  )

  val context = LocalContext.current
  val low = isSideways()
  val pane = twoPanes()
  // No height or no need for a bar at the bottom: the button is up, next to the title.
  val buttonOnTop = low || pane
  val forward: @Composable (Modifier) -> Unit = { modifier ->
    // One button in the same spot (#39): a light Skip while nothing is chosen, a filled
    // Next once something is.
    val empty = step.skippable && when (step) {
      WizardStep.APPS -> profile.appRules.isEmpty() && profile.categoryRules.isEmpty() &&
        profile.otherApps == AppAccess.ALLOWED && profile.screenTimeMinutes == null &&
        with(profile.options) { !blockNewApps && !hideNotifications && !pausePlayback }
      WizardStep.SITES -> profile.siteCount == 0 && profile.siteMode == BlockMode.ONLY_THESE
      WizardStep.APP_SECTIONS -> profile.sections.isEmpty() && profile.customSections.isEmpty()
      WizardStep.PLACES -> profile.places.isEmpty()
      else -> false
    }
    if (empty) {
      BigOutlinedButton(stringResource(R.string.skip), { goTo(index + 1) }, modifier)
    } else if (step == WizardStep.DND) {
      BigButton(stringResource(R.string.done), { onDone(id) }, modifier)
    } else {
      BigButton(
        stringResource(R.string.next),
        { goTo(index + 1) },
        modifier,
        enabled = step != WizardStep.NAME || profile.isNamed,
      )
    }
  }

  LaunchedEffect(profile) { Shown.update(profile) }
  Row(Modifier.fillMaxSize()) {
    if (pane) {
      val items = WizardStep.entries.mapIndexed { i, s ->
        val section = s.section
        PaneItem(
          key = s.name,
          title = if (section == null) stringResource(R.string.field_name).takeUnless { profile.isNamed } ?: Shown.name(profile) else stringResource(s.title),
          subtitle = if (section == null) stringResource(s.title) else sectionSummary(context, section, profile, vm::label),
          selected = i == index,
          icon = {
            if (section == null) ProfileIconImage(Shown.emoji(profile), 30.dp, filled = true, tint = MaterialTheme.colorScheme.primary)
            else LeadIcon(section.icon, tone = section.tone())
          },
          // As with Next: the name comes first.
          enabled = section == null || profile.isNamed,
          onClick = { goTo(i) },
        )
      }
      ListPane(stringResource(R.string.new_profile), items, onBack = close, close = true)
    }
    Box(Modifier.weight(1f).then(if (pane) Modifier.consumeWindowInsets(WindowInsets.safeDrawing.only(WindowInsetsSides.Start)) else Modifier)) {
      ScreenScaffold(
        topBar = {
          Row(
            Modifier.fillMaxWidth().statusBarsPadding().padding(start = 16.dp, end = if (buttonOnTop) 16.dp else 22.dp, top = if (low) 2.dp else 8.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
          ) {
            if (!pane) SquareIconButton(AppIcons.Close, stringResource(R.string.cancel), close)
            if (buttonOnTop) {
              Column(Modifier.weight(1f).padding(horizontal = 6.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Text(
                  stringResource(step.title),
                  style = MaterialTheme.typography.headlineSmall,
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis,
                  modifier = Modifier.semantics { heading() },
                )
                if (!pane) StepsBar(index + 1, WizardStep.entries.size)
              }
              forward(Modifier.widthIn(min = 120.dp).width(IntrinsicSize.Max))
            } else {
              Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                Text(stringResource(R.string.new_profile), style = MaterialTheme.typography.titleSmall)
                StepsBar(index + 1, WizardStep.entries.size)
              }
            }
          }
        },
        bottomBar = {
          if (!buttonOnTop) {
            Surface(color = LocalHaltColors.current.navBar) {
              Row(
                Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 16.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
              ) {
                TextButton(onClick = back, modifier = Modifier.heightIn(min = 56.dp), contentPadding = PaddingValues(horizontal = 24.dp)) {
                  Text(
                    stringResource(if (index == 0) R.string.cancel else R.string.back),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                  )
                }
                forward(Modifier.weight(1f))
              }
            }
          }
        },
      ) { padding ->
        AnimatedContent(
          step,
          transitionSpec = {
            if (targetState.ordinal > initialState.ordinal) slideInHorizontally { it } togetherWith slideOutHorizontally { -it }
            else slideInHorizontally { -it } togetherWith slideOutHorizontally { it }
          },
          label = "wizard",
          modifier = Modifier.fillMaxSize(),
        ) { s ->
          val title: @Composable () -> Unit = {
            if (!buttonOnTop) Text(
              stringResource(s.title),
              style = MaterialTheme.typography.headlineMedium,
              modifier = Modifier.padding(horizontal = 6.dp, vertical = 6.dp).semantics { heading() },
            )
          }
          // The top bar is see-through: the lists start under it instead of scrolling behind it.
          val belowBar = Modifier.padding(top = padding.calculateTopPadding())
          val listPadding = PaddingValues(bottom = padding.calculateBottomPadding() + 16.dp)
          val scrolling = @Composable { belowBar.verticalScroll(rememberScrollState()).padding(listPadding) }
          when (s) {
            WizardStep.NAME -> if (low) {
              Row(scrolling().padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Column(Modifier.weight(0.9f)) { NameEditor(typed, { typed = it }) }
                Column(Modifier.weight(1.1f)) { ProfileIconPicker(Shown.emoji(typed), { typed = typed.copy(emoji = it) }) }
              }
            } else {
              Column(scrolling().padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                title()
                Text(
                  stringResource(R.string.wizard_name_hint),
                  style = MaterialTheme.typography.bodyLarge,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                  modifier = Modifier.padding(horizontal = 6.dp),
                )
                NameEditor(typed, { typed = it })
                ProfileIconPicker(Shown.emoji(typed), { typed = typed.copy(emoji = it) })
              }
            }
            WizardStep.APPS -> Box(belowBar) {
              val stats by vm.stats.collectAsStateWithLifecycle()
              AppsEditor(
                profile, apps, edit, listPadding,
                header = title,
                alwaysAllowed = alwaysAllowed,
                usageToday = stats.days[vm.statsToday().toString()]?.msByApp.orEmpty(),
                excludedFromScreenTime = state.settings.excludedFromScreenTime,
                excludedStatus = { ExcludedStatus(vm, state) },
                onEditExcluded = { excludedSheet = true },
              )
            }
            WizardStep.SITES -> Box(belowBar) { SitesEditor(profile, edit, listPadding, header = title) }
            WizardStep.APP_SECTIONS -> Column(scrolling()) {
              Column(Modifier.padding(horizontal = 16.dp)) { title() }
              AppSectionsEditor(
                profile,
                edit,
                modifier = Modifier.padding(top = 8.dp),
                custom = { CustomSectionsGroup(vm, profile, status, isPending = { state.pendingOn(it) != null }) },
              )
            }
            WizardStep.WHEN -> Column(scrolling()) {
              Column(Modifier.padding(horizontal = 16.dp)) { title() }
              WhenEditor(profile, edit, modifier = Modifier.padding(top = 8.dp))
            }
            WizardStep.PLACES -> Column(scrolling()) {
              Column(Modifier.padding(horizontal = 16.dp)) { title() }
              PlacesEditor(
                profile,
                state.savedPlaces(),
                edit,
                status,
                Modifier.padding(top = 8.dp),
                lessPreciseLocation = state.settings.lessPreciseLocation,
                canAddNew = state.canAddPlace(profile),
                waiting = state.pendingFor(id).map { it.change.field },
              )
            }
            WizardStep.DND -> Column(scrolling()) {
              Column(Modifier.padding(horizontal = 16.dp)) { title() }
              DndDisplayEditor(profile, edit)
            }
          }
        }
      }
    }
  }
  if (excludedSheet) ScreenTimeExcludedSheet(vm = vm, onDismiss = { excludedSheet = false })
  if (keepSheet) {
    HaltSheet(
      title = stringResource(R.string.wizard_keep_title, Shown.name(profile)),
      subtitle = stringResource(R.string.wizard_keep_body),
      onDismiss = { keepSheet = false },
      confirm = stringResource(R.string.wizard_keep),
      onConfirm = { onDone(id) },
      other = stringResource(R.string.delete),
      otherDanger = true,
      onOther = {
        if (keepSheet) {
          keepSheet = false
          vm.submit(DeleteProfile(id))
          onCancel()
        }
      },
    )
  }
}

/** One segment per step, filled up to the current one. */
@Composable
private fun StepsBar(done: Int, steps: Int) {
  val colors = MaterialTheme.colorScheme
  Row(
    Modifier.fillMaxWidth().semantics { progressBarRangeInfo = ProgressBarRangeInfo(done.toFloat(), 0f..steps.toFloat()) },
    horizontalArrangement = Arrangement.spacedBy(4.dp),
  ) {
    repeat(steps) { i ->
      Spacer(Modifier.weight(1f).height(8.dp).background(if (i < done) colors.primary else colors.surfaceContainerHighest, CircleShape))
    }
  }
}
