package io.github.teoang.haltnow.ui.profile

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.teoang.haltnow.R
import io.github.teoang.haltnow.core.BlockMode
import io.github.teoang.haltnow.core.Profile
import io.github.teoang.haltnow.core.ProfileDiff
import io.github.teoang.haltnow.core.ProfileOption
import io.github.teoang.haltnow.core.get
import io.github.teoang.haltnow.ui.MainViewModel
import io.github.teoang.haltnow.ui.SubpageStack
import io.github.teoang.haltnow.ui.components.ChangeText
import io.github.teoang.haltnow.ui.components.Format
import kotlinx.serialization.json.Json
import java.util.UUID

private enum class WizardStep(val title: Int, val skippable: Boolean = false) {
  NAME(R.string.wizard_name),
  APPS(R.string.wizard_apps, true),
  SITES(R.string.wizard_sites, true),
  LIMITS(R.string.wizard_limits, true),
  WHEN(R.string.wizard_when),
  PLACES(R.string.wizard_places, true),
  OPTIONS(R.string.wizard_options),
  SUMMARY(R.string.wizard_summary),
}

private val ProfileJson = Json { ignoreUnknownKeys = true }
private val ProfileSaver = Saver<Profile, String>(
  save = { ProfileJson.encodeToString(Profile.serializer(), it) },
  restore = { ProfileJson.decodeFromString(Profile.serializer(), it) },
)

/** New profile, one screen per step (SPEC §6). The profile is created off. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProfileWizard(vm: MainViewModel, onDone: (String) -> Unit, onCancel: () -> Unit) {
  val apps by vm.apps.collectAsStateWithLifecycle()
  val alwaysAllowed by vm.alwaysAllowed.collectAsStateWithLifecycle()
  val state by vm.state.collectAsStateWithLifecycle()
  val id = rememberSaveable { UUID.randomUUID().toString() }
  var profile by rememberSaveable(stateSaver = ProfileSaver) { mutableStateOf(Profile(id = id, name = "")) }
  var index by rememberSaveable { mutableIntStateOf(0) }
  var dndDisplay by rememberSaveable { mutableStateOf(false) }
  val step = WizardStep.entries[index]
  if (dndDisplay && (step != WizardStep.OPTIONS || !profile.options.doNotDisturb)) dndDisplay = false
  val back: () -> Unit = {
    when {
      dndDisplay -> dndDisplay = false
      index > 0 -> index--
      else -> onCancel()
    }
  }
  BackHandler(onBack = back)

  Scaffold(
    topBar = {
      Column {
        TopAppBar(
          title = { Text(stringResource(if (dndDisplay) R.string.dnd_display else R.string.new_profile)) },
          navigationIcon = {
            if (dndDisplay) {
              IconButton(onClick = { dndDisplay = false }) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.back))
              }
            } else {
              IconButton(onClick = onCancel) { Icon(Icons.Rounded.Close, stringResource(R.string.cancel)) }
            }
          },
        )
        if (!dndDisplay) {
          LinearProgressIndicator(
            progress = { (index + 1f) / WizardStep.entries.size },
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
          )
        }
      }
    },
    bottomBar = {
      Surface(tonalElevation = 3.dp) {
        Row(
          Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 16.dp, vertical = 12.dp),
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          if (dndDisplay) {
            androidx.compose.foundation.layout.Spacer(Modifier.weight(1f))
            Button(onClick = { dndDisplay = false }) { Text(stringResource(R.string.done)) }
          } else {
            TextButton(onClick = back) { Text(stringResource(if (index == 0) R.string.cancel else R.string.back)) }
            androidx.compose.foundation.layout.Spacer(Modifier.weight(1f))
            // One button in the same spot (#39): a light Skip while nothing is chosen, a filled
            // Next once something is.
            val empty = step.skippable && when (step) {
              WizardStep.APPS -> profile.apps.isEmpty() && profile.appMode == BlockMode.ONLY_THESE
              WizardStep.SITES -> profile.sites.isEmpty() && profile.siteMode == BlockMode.ONLY_THESE
              WizardStep.LIMITS -> profile.limits.isEmpty()
              WizardStep.PLACES -> profile.places.isEmpty()
              else -> false
            }
            if (empty) {
              OutlinedButton(onClick = { index++ }) { Text(stringResource(R.string.skip)) }
            } else if (step == WizardStep.SUMMARY) {
              Button(
                enabled = profile.name.isNotBlank(),
                onClick = {
                  vm.submit(ProfileDiff.changes(null, profile.copy(name = profile.name.trim()), state.savedPlaces()))
                  onDone(profile.id)
                },
              ) { Text(stringResource(R.string.create_profile)) }
            } else {
              Button(
                enabled = step != WizardStep.NAME || profile.name.isNotBlank(),
                onClick = { index++ },
              ) { Text(stringResource(R.string.next)) }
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
        Text(
          stringResource(s.title),
          style = MaterialTheme.typography.headlineSmall,
          fontWeight = FontWeight.SemiBold,
          modifier = Modifier.padding(top = 16.dp),
        )
      }
      val listPadding = PaddingValues(top = padding.calculateTopPadding(), bottom = padding.calculateBottomPadding() + 16.dp)
      when (s) {
        WizardStep.NAME -> Column(Modifier.padding(padding).padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
          title()
          Text(stringResource(R.string.wizard_name_hint), color = MaterialTheme.colorScheme.onSurfaceVariant)
          NameEditor(profile, { profile = it })
        }
        WizardStep.APPS -> AppsEditor(profile, apps, { profile = it }, listPadding, header = title, alwaysAllowed = alwaysAllowed)
        WizardStep.SITES -> SitesEditor(profile, { profile = it }, listPadding, header = title)
        WizardStep.LIMITS -> LimitsEditor(profile, apps, vm::label, { profile = it }, listPadding, header = title)
        WizardStep.WHEN -> Column(Modifier.padding(padding).verticalScroll(rememberScrollState())) {
          Column(Modifier.padding(horizontal = 16.dp)) { title() }
          WhenEditor(profile, { profile = it }, modifier = Modifier.padding(top = 8.dp))
        }
        WizardStep.PLACES -> Column(Modifier.padding(padding).verticalScroll(rememberScrollState())) {
          Column(Modifier.padding(horizontal = 16.dp)) { title() }
          PlacesEditor(profile, state.savedPlaces(), { profile = it }, modifier = Modifier.padding(top = 8.dp))
        }
        // Display settings is available during creation too (#66), keeping Options' scroll position (#67).
        WizardStep.OPTIONS -> SubpageStack(if (dndDisplay) listOf("options", "dnd_display") else listOf("options")) { page ->
          Column(Modifier.padding(padding).verticalScroll(rememberScrollState())) {
            if (page == "dnd_display") {
              DndDisplayEditor(profile, { profile = it })
            } else {
              Column(Modifier.padding(horizontal = 16.dp)) { title() }
              OptionsEditor(
                profile,
                { profile = it },
                modifier = Modifier.padding(top = 8.dp),
                onOpenDndDisplay = { dndDisplay = true },
              )
            }
          }
        }
        WizardStep.SUMMARY -> Column(Modifier.padding(padding).padding(horizontal = 16.dp).verticalScroll(rememberScrollState())) {
          title()
          Summary(vm, profile)
        }
      }
    }
  }
}

@Composable
private fun Summary(vm: MainViewModel, p: Profile) {
  val context = LocalContext.current
  val rows = buildList {
    add(context.getString(R.string.field_name) to p.name.trim())
    add(
      context.getString(R.string.field_apps) to
        "${ChangeText.modeText(context, p.appMode, true)}: " +
        (p.apps.map(vm::label).sorted().joinToString(", ").ifEmpty { context.getString(R.string.none) }),
    )
    add(
      context.getString(R.string.field_sites) to
        "${ChangeText.modeText(context, p.siteMode, false)}: " +
        (p.sites.sorted().joinToString(", ").ifEmpty { context.getString(R.string.none) }),
    )
    add(
      context.getString(R.string.wizard_limits) to
        (p.limits.joinToString("\n") { "${ChangeText.limitTitle(context, it, vm::label)}: ${ChangeText.limitValue(context, it)}" }
          .ifEmpty { context.getString(R.string.none) }),
    )
    add(
      context.getString(R.string.field_when) to
        if (p.alwaysOn) context.getString(R.string.when_always_long)
        else context.getString(
          R.string.summary_schedule,
          Format.days(context, p.days),
          Format.minuteOfDay(context, p.startMinute),
          Format.minuteOfDay(context, p.endMinute),
        ),
    )
    add(context.getString(R.string.field_place) to ChangeText.placesText(context, p.places, p.placeMode))
    add(
      context.getString(R.string.wizard_options) to
        (ProfileOption.entries.filter { p.options.get(it) }.joinToString(", ") { ChangeText.optionTitle(context, it) }
          .ifEmpty { context.getString(R.string.none) }),
    )
  }
  Column(Modifier.padding(vertical = 16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
    rows.forEach { (k, v) ->
      Column {
        Text(k, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
        Text(v, style = MaterialTheme.typography.bodyLarge)
      }
    }
    Surface(color = MaterialTheme.colorScheme.secondaryContainer, shape = MaterialTheme.shapes.large) {
      Text(stringResource(R.string.wizard_created_off), Modifier.padding(16.dp), style = MaterialTheme.typography.bodyMedium)
    }
  }
}
