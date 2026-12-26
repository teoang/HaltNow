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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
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
import io.github.teoang.haltnow.core.Profile
import io.github.teoang.haltnow.core.ProfileDiff
import io.github.teoang.haltnow.core.ProfileOption
import io.github.teoang.haltnow.core.get
import io.github.teoang.haltnow.ui.MainViewModel
import androidx.navigationevent.NavigationEventInfo
import androidx.navigationevent.compose.NavigationBackHandler
import androidx.navigationevent.compose.rememberNavigationEventState
import io.github.teoang.haltnow.ui.SubpageStack
import io.github.teoang.haltnow.ui.components.BigButton
import io.github.teoang.haltnow.ui.components.BigOutlinedButton
import io.github.teoang.haltnow.ui.components.LeadIcon
import io.github.teoang.haltnow.ui.components.ListPane
import io.github.teoang.haltnow.ui.components.PaneItem
import io.github.teoang.haltnow.ui.components.ScreenScaffold
import io.github.teoang.haltnow.ui.components.SquareIconButton
import io.github.teoang.haltnow.ui.components.isSideways
import io.github.teoang.haltnow.ui.theme.LocalHaltColors
import io.github.teoang.haltnow.ui.twoPanes
import java.util.UUID
import kotlinx.serialization.json.Json
import io.github.teoang.haltnow.ui.components.AppIcons

private enum class WizardStep(val title: Int, val skippable: Boolean = false, val section: Section? = null) {
  NAME(R.string.wizard_name),
  APPS(R.string.field_apps, true, Section.APPS),
  SITES(R.string.field_sites, true, Section.SITES),
  APP_SECTIONS(R.string.section_app_sections, true, Section.APP_SECTIONS),
  WHEN(R.string.field_when, section = Section.WHEN),
  PLACES(R.string.field_place, true, Section.PLACE),
  OPTIONS(R.string.wizard_options, section = Section.OPTIONS),
}

private val ProfileJson = Json { ignoreUnknownKeys = true }
private val ProfileSaver = Saver<Profile, String>(
  save = { ProfileJson.encodeToString(Profile.serializer(), it) },
  restore = { ProfileJson.decodeFromString(Profile.serializer(), it) },
)

/**
 * New profile, one screen per step. The profile is created off. With room for it, the steps are a
 * [ListPane] on the left, as the profiles and Settings have: each shows what was chosen, and opens with a tap.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProfileWizard(vm: MainViewModel, onDone: (String) -> Unit, onCancel: () -> Unit) {
  val apps by vm.apps.collectAsStateWithLifecycle()
  val alwaysAllowed by vm.alwaysAllowed.collectAsStateWithLifecycle()
  val state by vm.state.collectAsStateWithLifecycle()
  val id = rememberSaveable { UUID.randomUUID().toString() }
  var profile by rememberSaveable(stateSaver = ProfileSaver) { mutableStateOf(Profile(id = id, name = "", emoji = ProfileIcons.DEFAULT)) }
  var index by rememberSaveable { mutableIntStateOf(0) }
  var dndDisplay by rememberSaveable { mutableStateOf(false) }
  val step = WizardStep.entries[index]
  if (dndDisplay && step != WizardStep.OPTIONS) dndDisplay = false
  val back: () -> Unit = {
    when {
      dndDisplay -> dndDisplay = false
      index > 0 -> index--
      else -> onCancel()
    }
  }
  NavigationBackHandler(
    state = rememberNavigationEventState(NavigationEventInfo.None),
    isBackEnabled = index > 0 && !dndDisplay,
    onBackCompleted = { index-- },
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
        !profile.options.blockNewApps
      WizardStep.SITES -> profile.sites.isEmpty() && profile.siteMode == BlockMode.ONLY_THESE
      WizardStep.APP_SECTIONS -> ProfileOption.entries.none { it.group == ProfileOption.Group.APP_SECTIONS && profile.options.get(it) }
      WizardStep.PLACES -> profile.places.isEmpty()
      else -> false
    }
    if (empty) {
      BigOutlinedButton(stringResource(R.string.skip), { index++ }, modifier)
    } else if (step == WizardStep.OPTIONS) {
      BigButton(
        stringResource(R.string.create_profile),
        enabled = profile.name.isNotBlank(),
        modifier = modifier,
        onClick = {
          vm.submit(ProfileDiff.changes(null, profile.copy(name = profile.name.trim()), state.savedPlaces()))
          onDone(profile.id)
        },
      )
    } else {
      BigButton(
        stringResource(R.string.next),
        { index++ },
        modifier,
        enabled = step != WizardStep.NAME || profile.name.isNotBlank(),
      )
    }
  }

  Row(Modifier.fillMaxSize()) {
    if (pane) {
      val items = WizardStep.entries.mapIndexed { i, s ->
        val section = s.section
        PaneItem(
          key = s.name,
          title = if (section == null) profile.name.ifBlank { stringResource(R.string.field_name) } else stringResource(s.title),
          subtitle = if (section == null) stringResource(s.title) else sectionSummary(context, section, profile, vm::label),
          selected = i == index,
          icon = {
            if (section == null) ProfileIconImage(profile.emoji, 30.dp, filled = true, tint = MaterialTheme.colorScheme.primary)
            else LeadIcon(section.icon, tone = section.tone())
          },
          // As with Next: the name comes first.
          enabled = section == null || profile.name.isNotBlank(),
          onClick = { index = i },
        )
      }
      ListPane(stringResource(R.string.new_profile), items, onBack = onCancel, close = true)
    }
    Box(Modifier.weight(1f).then(if (pane) Modifier.consumeWindowInsets(WindowInsets.safeDrawing.only(WindowInsetsSides.Start)) else Modifier)) {
      ScreenScaffold(
        topBar = {
          Row(
            Modifier.fillMaxWidth().statusBarsPadding().padding(start = 16.dp, end = if (buttonOnTop) 16.dp else 22.dp, top = if (low) 2.dp else 8.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
          ) {
            if (dndDisplay) {
              SquareIconButton(AppIcons.ArrowBack, stringResource(R.string.back), { dndDisplay = false })
              Text(stringResource(R.string.option_dnd), style = MaterialTheme.typography.headlineSmall)
            } else {
              if (!pane) SquareIconButton(AppIcons.Close, stringResource(R.string.cancel), onCancel)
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
          }
        },
        bottomBar = {
          if (!buttonOnTop) {
            Surface(color = LocalHaltColors.current.navBar) {
              Row(
                Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 16.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
              ) {
                if (dndDisplay) {
                  BigButton(stringResource(R.string.done), { dndDisplay = false })
                } else {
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
                Column(Modifier.weight(0.9f)) { NameEditor(profile, { profile = it }) }
                Column(Modifier.weight(1.1f)) { ProfileIconPicker(profile.emoji, { profile = profile.copy(emoji = it) }) }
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
                NameEditor(profile, { profile = it })
                ProfileIconPicker(profile.emoji, { profile = profile.copy(emoji = it) })
              }
            }
            WizardStep.APPS -> Box(belowBar) { AppsEditor(profile, apps, { profile = it }, listPadding, header = title, alwaysAllowed = alwaysAllowed) }
            WizardStep.SITES -> Box(belowBar) { SitesEditor(profile, { profile = it }, listPadding, header = title) }
            WizardStep.APP_SECTIONS -> Column(scrolling()) {
              Column(Modifier.padding(horizontal = 16.dp)) { title() }
              AppSectionsEditor(profile, { profile = it }, modifier = Modifier.padding(top = 8.dp))
            }
            WizardStep.WHEN -> Column(scrolling()) {
              Column(Modifier.padding(horizontal = 16.dp)) { title() }
              WhenEditor(profile, { profile = it }, modifier = Modifier.padding(top = 8.dp))
            }
            WizardStep.PLACES -> Column(scrolling()) {
              Column(Modifier.padding(horizontal = 16.dp)) { title() }
              PlacesEditor(
                profile,
                state.savedPlaces(),
                { profile = it },
                modifier = Modifier.padding(top = 8.dp),
                lessPreciseLocation = state.settings.lessPreciseLocation,
                canAddNew = state.canAddPlace(profile),
              )
            }
            // Display settings is available during creation too (#66), keeping Options' scroll position (#67).
            WizardStep.OPTIONS -> SubpageStack(
              stack = if (dndDisplay) listOf("options", "dnd_display") else listOf("options"),
              onBack = { dndDisplay = false },
              fullScreen = false,
            ) { page ->
              Column(scrolling()) {
                if (page == "dnd_display") {
                  DndDisplayEditor(profile, { profile = it })
                } else {
                  Column(Modifier.padding(horizontal = 16.dp)) { title() }
                  OptionsEditor(
                    profile,
                    { profile = it },
                    modifier = Modifier.padding(top = 8.dp),
                    onOpenDnd = { dndDisplay = true },
                  )
                }
              }
            }
          }
        }
      }
    }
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
