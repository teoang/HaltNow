@file:OptIn(UsersOwn::class)

package io.github.teoang.haltnow.ui.profile

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import io.github.teoang.haltnow.R
import io.github.teoang.haltnow.core.FieldKeys
import io.github.teoang.haltnow.core.Profile
import io.github.teoang.haltnow.core.SetCustomSection
import io.github.teoang.haltnow.core.UsersOwn
import io.github.teoang.haltnow.core.sections.CustomSection
import io.github.teoang.haltnow.core.sections.SectionTarget
import io.github.teoang.haltnow.diagnostics.Shown
import io.github.teoang.haltnow.guard.GuardService
import io.github.teoang.haltnow.ui.MainViewModel
import io.github.teoang.haltnow.ui.components.AddRow
import io.github.teoang.haltnow.ui.components.AppIcon
import io.github.teoang.haltnow.ui.components.AppIcons
import io.github.teoang.haltnow.ui.components.BigButton
import io.github.teoang.haltnow.ui.components.FieldShape
import io.github.teoang.haltnow.ui.components.Group
import io.github.teoang.haltnow.ui.components.GroupStatus
import io.github.teoang.haltnow.ui.components.HaltSheet
import io.github.teoang.haltnow.ui.components.SectionHeader
import io.github.teoang.haltnow.ui.components.Segments
import io.github.teoang.haltnow.ui.components.SettingRow
import io.github.teoang.haltnow.ui.components.haltFieldColors
import io.github.teoang.haltnow.ui.components.segmentTick
import io.github.teoang.haltnow.ui.sections.BetaBadge
import io.github.teoang.haltnow.ui.theme.LocalHaltColors
import java.util.UUID

/** The parts of apps the user chose by themselves (BETA), for the apps the catalog doesn't know. */
@Composable
fun CustomSectionsGroup(vm: MainViewModel, profile: Profile, status: StatusSlot, isPending: (String) -> Boolean) {
  val isGuardOn by GuardService.isRunning.collectAsState()
  var isAdding by rememberSaveable { mutableStateOf(false) }
  var opened by rememberSaveable { mutableStateOf<String?>(null) }

  Row(verticalAlignment = Alignment.CenterVertically) {
    SectionHeader(stringResource(R.string.custom_sections_header), Modifier.weight(1f, fill = false))
    BetaBadge(Modifier.padding(top = 12.dp))
  }
  val byApp = remember(profile.customSections) { profile.customSections.groupBy { it.packageName } }
  Group {
    for ((pkg, sections) in byApp) key(pkg) {
      Column(Modifier.fillMaxWidth().padding(top = 12.dp, bottom = 4.dp)) {
        Row(
          Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 4.dp),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
          AppIcon(pkg, 32.dp)
          Text(vm.label(pkg), style = MaterialTheme.typography.titleMedium)
        }
        sections.forEachIndexed { index, s ->
          key(s.id) {
            if (index > 0) {
              HorizontalDivider(
                Modifier.padding(horizontal = 16.dp),
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f),
              )
            }
            val field = FieldKeys.customSection(profile.id, s.id)
            val title = nameOf(s)
            val items = itemsOf(s)
            val row = Modifier.fillMaxWidth()
              .let { if (s.isTest) it.clickable(enabled = !isPending(field), role = Role.Button) { opened = s.id } else it }
              .padding(start = 16.dp, end = 6.dp, top = 8.dp, bottom = 8.dp)
            Row(row, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
              Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                for (item in items) {
                  Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("•", style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(item, style = MaterialTheme.typography.bodyLarge)
                  }
                }
                Text(
                  listOfNotNull(stringResource(kindOf(s)), if (s.isTest) stringResource(R.string.custom_section_test) else null).joinToString(" · "),
                  style = MaterialTheme.typography.bodySmall,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                  modifier = Modifier.padding(start = 14.dp, top = 2.dp),
                )
              }
              IconButton(
                onClick = { vm.submit(SetCustomSection(profile.id, s.id, null)) },
                enabled = !isPending(field),
              ) {
                Icon(painterResource(AppIcons.Close), stringResource(R.string.rule_remove_one, title))
              }
            }
            GroupStatus { status(field) }
          }
        }
      }
    }
    AddRow(stringResource(R.string.custom_section_add), enabled = isGuardOn) { isAdding = true }
  }
  Text(
    stringResource(if (isGuardOn) R.string.custom_sections_footer else R.string.custom_sections_guard_off),
    style = MaterialTheme.typography.bodyMedium,
    color = MaterialTheme.colorScheme.onSurfaceVariant,
    modifier = Modifier.padding(horizontal = 22.dp, vertical = 8.dp),
  )

  if (isAdding) AddSheet(vm, profile, onDismiss = { isAdding = false })
  profile.customSections.find { it.id == opened && it.isTest }?.let { s ->
    HaltSheet(
      title = nameOf(s),
      subtitle = stringResource(R.string.custom_section_test_desc),
      onDismiss = { opened = null },
      confirm = stringResource(R.string.picker_keep),
      onConfirm = {
        vm.submit(SetCustomSection(profile.id, s.id, s.copy(isTest = false)))
        opened = null
      },
      contentPadding = 0.dp,
    ) {
      if (isGuardOn) Group {
        SettingRow(
          stringResource(R.string.custom_section_open),
          icon = AppIcons.PlayArrow,
          onClick = { opened = null; GuardService.running?.trySection(profile.id, s.id) },
        )
      }
    }
  }
}

@Composable
private fun nameOf(s: CustomSection): String = Shown.section(s).ifEmpty { stringResource(R.string.custom_section) }

@Composable
private fun itemsOf(s: CustomSection): List<String> = Shown.sectionLabels(s).ifEmpty { listOf(stringResource(R.string.custom_section)) }

private fun kindOf(s: CustomSection): Int = when (val t = s.target) {
  is SectionTarget.OneView -> R.string.custom_kind_view
  is SectionTarget.Page -> R.string.custom_kind_page
  is SectionTarget.Words -> if (t.wholePage) R.string.custom_kind_word_page else R.string.custom_kind_word
}

/** The app, then how to tell what to hide. */
@Composable
private fun AddSheet(vm: MainViewModel, profile: Profile, onDismiss: () -> Unit) {
  var pkg by rememberSaveable { mutableStateOf<String?>(null) }
  var isByWord by rememberSaveable { mutableStateOf(false) }
  val app = pkg
  if (app == null) AppSheet(vm, onDismiss) { pkg = it }
  else if (isByWord) WordSheet(vm, profile, app, vm.label(app), onDismiss, onBack = { isByWord = false })
  else {
    fun pick(page: Boolean) {
      onDismiss()
      GuardService.running?.pickSection(profile.id, app, page)
    }
    HaltSheet(vm.label(app), onDismiss, subtitle = stringResource(R.string.custom_how), other = stringResource(R.string.back), onOther = { pkg = null }, contentPadding = 0.dp) {
      Group {
        SettingRow(stringResource(R.string.custom_kind_view), subtitle = stringResource(R.string.custom_how_view), icon = AppIcons.Edit, onClick = { pick(page = false) })
        SettingRow(stringResource(R.string.custom_kind_page), subtitle = stringResource(R.string.custom_how_page), icon = AppIcons.VisibilityOff, onClick = { pick(page = true) })
        SettingRow(stringResource(R.string.custom_kind_word), subtitle = stringResource(R.string.custom_how_word), icon = AppIcons.Search, onClick = { isByWord = true })
      }
    }
  }
}

@Composable
private fun AppSheet(vm: MainViewModel, onDismiss: () -> Unit, onPick: (String) -> Unit) {
  val apps by vm.apps.collectAsState()
  val never by vm.alwaysAllowed.collectAsState()
  var query by rememberSaveable { mutableStateOf("") }
  val found = remember(apps, never, query) {
    apps.filter { it.packageName !in never && it.label.contains(query.trim(), ignoreCase = true) }.sortedBy { it.label.lowercase() }
  }
  HaltSheet(stringResource(R.string.custom_section_add), onDismiss, subtitle = stringResource(R.string.custom_which_app)) {
    TextField(
      query,
      { query = it },
      leadingIcon = { Icon(painterResource(AppIcons.Search), null) },
      placeholder = { Text(stringResource(R.string.custom_search)) },
      singleLine = true,
      keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
      shape = FieldShape,
      colors = haltFieldColors(MaterialTheme.colorScheme.surfaceContainerHighest),
      modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
    )
    for (a in found) key(a.packageName) {
      Row(
        Modifier.fillMaxWidth().clickable(role = Role.Button) { onPick(a.packageName) }.padding(horizontal = 8.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
      ) {
        AppIcon(a.packageName)
        Text(a.label, style = MaterialTheme.typography.titleMedium)
      }
    }
  }
}

@Composable
private fun WordSheet(vm: MainViewModel, profile: Profile, pkg: String, label: String, onDismiss: () -> Unit, onBack: () -> Unit) {
  val tick = segmentTick()
  var text by rememberSaveable { mutableStateOf("") }
  var what by rememberSaveable { mutableIntStateOf(0) }
  val words = remember(text) { text.split(',').map { it.trim() }.filter { it.isNotEmpty() }.distinctBy { it.lowercase() } }

  fun save(isTest: Boolean) {
    val labels = words.take(MAX_ITEMS).map { it.take(MAX_NAME) }
    val section = CustomSection(UUID.randomUUID().toString(), pkg, labels, SectionTarget.Words(words, wholePage = what == 1), isTest)
    onDismiss()
    vm.submit(SetCustomSection(profile.id, section.id, section))
    if (isTest) GuardService.running?.trySection(profile.id, section.id)
  }

  HaltSheet(
    stringResource(R.string.custom_kind_word),
    onDismiss,
    subtitle = label,
    confirm = stringResource(R.string.picker_hide),
    onConfirm = { save(isTest = false) },
    confirmEnabled = words.isNotEmpty(),
    other = stringResource(R.string.back),
    onOther = onBack,
  ) {
    TextField(
      text,
      { text = it.take(MAX_TYPED) },
      placeholder = { Text(stringResource(R.string.custom_word_hint)) },
      singleLine = true,
      visualTransformation = Shown.typed(!Shown.isOn),
      keyboardOptions = Shown.keyboard(KeyboardOptions(imeAction = ImeAction.Done), !Shown.isOn),
      shape = FieldShape,
      colors = haltFieldColors(MaterialTheme.colorScheme.surfaceContainerHighest),
      modifier = Modifier.fillMaxWidth(),
    )
    Segments(
      listOf(stringResource(R.string.custom_word_items), stringResource(R.string.custom_word_page)),
      what,
      { if (what != it) { tick(); what = it } },
      Modifier.padding(vertical = 12.dp),
    )
    Text(
      stringResource(if (what == 0) R.string.custom_word_items_desc else R.string.custom_word_page_desc),
      style = MaterialTheme.typography.bodyMedium,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    BigButton(
      stringResource(R.string.picker_test),
      { save(isTest = true) },
      Modifier.padding(top = 12.dp),
      enabled = words.isNotEmpty(),
      colors = ButtonDefaults.buttonColors(LocalHaltColors.current.card, MaterialTheme.colorScheme.onSurface),
    )
  }
}

private const val MAX_NAME = 40
private const val MAX_ITEMS = 5
private const val MAX_TYPED = 200
