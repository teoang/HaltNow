package io.github.teoang.haltnow.ui.profile

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.ImeAction
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import io.github.teoang.haltnow.guard.PermissionCheck
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import io.github.teoang.haltnow.R
import io.github.teoang.haltnow.guard.NotificationGuard
import io.github.teoang.haltnow.core.BlockMode
import io.github.teoang.haltnow.core.Limit
import io.github.teoang.haltnow.core.LimitKind
import io.github.teoang.haltnow.core.Permission
import io.github.teoang.haltnow.core.Profile
import io.github.teoang.haltnow.core.get
import io.github.teoang.haltnow.core.with
import io.github.teoang.haltnow.core.ProfileOption
import io.github.teoang.haltnow.core.Sites
import io.github.teoang.haltnow.data.AppEntry
import io.github.teoang.haltnow.ui.components.AppIcon
import io.github.teoang.haltnow.ui.components.ChangeText
import io.github.teoang.haltnow.ui.components.Format
import io.github.teoang.haltnow.ui.home.MissingPermissionsCard
import io.github.teoang.haltnow.ui.startActivitySafely
import java.util.UUID

/** Slot for the waiting-change card under an element; empty in the wizard (nothing waits there). */
typealias StatusSlot = @Composable (field: String) -> Unit

val NoStatus: StatusSlot = {}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ModeSelector(mode: BlockMode, apps: Boolean, onChange: (BlockMode) -> Unit) {
  val context = LocalContext.current
  SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
    BlockMode.entries.forEachIndexed { i, m ->
      SegmentedButton(
        selected = mode == m,
        onClick = { onChange(m) },
        shape = SegmentedButtonDefaults.itemShape(i, BlockMode.entries.size),
      ) { Text(ChangeText.modeText(context, m, apps), maxLines = 1) }
    }
  }
}

@Composable
fun NameEditor(profile: Profile, onChange: (Profile) -> Unit, modifier: Modifier = Modifier, autoFocus: Boolean = true) {
  val focus = remember { FocusRequester() }
  if (autoFocus) LaunchedEffect(Unit) { focus.requestFocus() }
  var field by remember { mutableStateOf(TextFieldValue(profile.name, TextRange(profile.name.length))) }
  if (field.text != profile.name) {
    field = TextFieldValue(profile.name, TextRange(profile.name.length))
  }
  OutlinedTextField(
    value = field,
    onValueChange = { next ->
      val capped = next.text.take(40)
      val sel = TextRange(
        next.selection.start.coerceAtMost(capped.length),
        next.selection.end.coerceAtMost(capped.length),
      )
      field = next.copy(text = capped, selection = sel)
      if (capped != profile.name) onChange(profile.copy(name = capped))
    },
    label = { Text(stringResource(R.string.field_name)) },
    placeholder = { Text(stringResource(R.string.name_placeholder)) },
    singleLine = true,
    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
    modifier = modifier.fillMaxWidth().focusRequester(focus),
  )
}

@Composable
fun AppsEditor(
  profile: Profile,
  apps: List<AppEntry>,
  onChange: (Profile) -> Unit,
  contentPadding: PaddingValues,
  status: StatusSlot = NoStatus,
  header: @Composable () -> Unit = {},
  waiting: Profile? = null,
  alwaysAllowed: Set<String> = emptySet(),
  isPending: (field: String) -> Boolean = { false },
) {
  val context = LocalContext.current
  var query by remember { mutableStateOf("") }
  // Unblocked, but still blocked while the change waits: the row stays with its status.
  val newApps = profile.newApps + waiting?.newApps.orEmpty()
  // Listed apps first, in the order they were when the page opened, so rows don't jump.
  val initial = remember { profile.apps }
  val shown = remember(apps, query) {
    apps.filter { query.isBlank() || it.label.contains(query, ignoreCase = true) }
      .sortedBy { if (it.packageName in initial) 0 else 1 }
  }
  LazyColumn(contentPadding = contentPadding) {
    item {
      Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        header()
        ModeSelector(profile.appMode, apps = true) { onChange(profile.copy(appMode = it)) }
        status("p/${profile.id}/app_mode")
        Text(
          stringResource(if (profile.appMode == BlockMode.ONLY_THESE) R.string.apps_hint_only else R.string.apps_hint_except),
          style = MaterialTheme.typography.bodyMedium,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
    }
    // Only for a list of blocked apps: blocking all except some already blocks new apps.
    if (profile.appMode == BlockMode.ONLY_THESE) {
      item {
        val field = "p/${profile.id}/option/${ProfileOption.BLOCK_NEW_APPS.name}"
        io.github.teoang.haltnow.ui.components.Group(Modifier.padding(top = 12.dp)) {
          io.github.teoang.haltnow.ui.components.SwitchSettingRow(
            title = ChangeText.optionTitle(context, ProfileOption.BLOCK_NEW_APPS),
            subtitle = stringResource(R.string.option_block_new_apps_desc),
            checked = profile.options.blockNewApps,
            enabled = !isPending(field),
            onCheckedChange = { onChange(profile.copy(options = profile.options.with(ProfileOption.BLOCK_NEW_APPS, it))) },
          )
          Column(Modifier.padding(horizontal = 16.dp)) { status(field) }
        }
      }
    }
    item {
      Column(Modifier.padding(horizontal = 16.dp).padding(top = 12.dp)) {
        OutlinedTextField(
          value = query,
          onValueChange = { query = it },
          leadingIcon = { Icon(Icons.Rounded.Search, null) },
          placeholder = { Text(stringResource(R.string.search_apps)) },
          singleLine = true,
          modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
        )
      }
    }
    if (newApps.isNotEmpty()) {
      item {
        Text(
          stringResource(R.string.new_apps_title),
          style = MaterialTheme.typography.titleSmall,
          color = MaterialTheme.colorScheme.primary,
          modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 4.dp),
        )
      }
      items(newApps.sorted(), key = { "new/$it" }) { pkg ->
        Column {
          Row(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp),
          ) {
            AppIcon(pkg)
            Text(
              apps.firstOrNull { it.packageName == pkg }?.label ?: pkg,
              style = MaterialTheme.typography.bodyLarge,
              modifier = Modifier.weight(1f),
            )
            if (pkg in profile.newApps) {
              androidx.compose.material3.TextButton(onClick = { onChange(profile.copy(newApps = profile.newApps - pkg)) }) {
                Text(stringResource(R.string.new_apps_unblock))
              }
            }
          }
          Column(Modifier.padding(horizontal = 16.dp)) { status("p/${profile.id}/new_app/$pkg") }
        }
      }
      item { Spacer(Modifier.height(8.dp)) }
    }
    items(shown, key = { it.packageName }) { app ->
      val locked = app.packageName in alwaysAllowed
      val checked = when {
        !locked -> app.packageName in profile.apps
        profile.appMode == BlockMode.ONLY_THESE -> false
        else -> true
      }
      Column {
        Row(
          Modifier
            .fillMaxWidth()
            .selectable(checked, enabled = !locked, role = Role.Checkbox) {
              onChange(profile.copy(apps = if (checked) profile.apps - app.packageName else profile.apps + app.packageName))
            }
            .padding(horizontal = 16.dp, vertical = 8.dp),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
          AppIcon(app.packageName)
          Column(Modifier.weight(1f)) {
            Text(
              app.label,
              style = MaterialTheme.typography.bodyLarge,
              color = MaterialTheme.colorScheme.onSurface.copy(alpha = if (locked) 0.5f else 1f),
            )
            if (locked) {
              Text(
                stringResource(
                  if (profile.appMode == BlockMode.ONLY_THESE) R.string.app_cant_be_blocked else R.string.app_always_allowed,
                ),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
          }
          Checkbox(checked = checked, onCheckedChange = null, enabled = !locked)
        }
        Column(Modifier.padding(horizontal = 16.dp)) { status("p/${profile.id}/app/${app.packageName}") }
      }
    }
  }
}

@Composable
fun SitesEditor(
  profile: Profile,
  onChange: (Profile) -> Unit,
  contentPadding: PaddingValues,
  status: StatusSlot = NoStatus,
  header: @Composable () -> Unit = {},
  waiting: Profile? = null,
) {
  var input by remember { mutableStateOf("") }
  var error by remember { mutableStateOf(false) }
  val add = {
    val d = Sites.normalizeEntry(input)
    if (d == null) error = true else {
      onChange(profile.copy(sites = profile.sites + d)); input = ""; error = false
    }
  }
  LazyColumn(contentPadding = contentPadding) {
    item {
      Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        header()
        ModeSelector(profile.siteMode, apps = false) { onChange(profile.copy(siteMode = it)) }
        status("p/${profile.id}/site_mode")
        Text(
          stringResource(if (profile.siteMode == BlockMode.ONLY_THESE) R.string.sites_hint_only else R.string.sites_hint_except),
          style = MaterialTheme.typography.bodyMedium,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          OutlinedTextField(
            value = input,
            onValueChange = { input = it.trim(); error = false },
            placeholder = { Text("example.com") },
            leadingIcon = { Icon(Icons.Rounded.Language, null) },
            isError = error,
            supportingText = if (error) ({ Text(stringResource(R.string.site_invalid)) }) else null,
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { add() }),
            modifier = Modifier.weight(1f),
          )
          FilledTonalButton(onClick = add, enabled = input.isNotBlank()) { Text(stringResource(R.string.add)) }
        }
        Text(
          stringResource(R.string.sites_browsers_note),
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
    }
    items(profile.sites.sorted(), key = { it }) { site ->
      Column(Modifier.padding(horizontal = 16.dp)) {
        Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
          Text(site, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
          IconButton(onClick = { onChange(profile.copy(sites = profile.sites - site)) }) {
            Icon(Icons.Rounded.Close, stringResource(R.string.remove))
          }
        }
        status("p/${profile.id}/site/$site")
      }
    }
    // Removed, but still in force while the removal waits: its status and Cancel stay visible.
    items(waiting?.sites.orEmpty().minus(profile.sites).sorted(), key = { "waiting/$it" }) { site ->
      Column(Modifier.padding(horizontal = 16.dp)) {
        Text(
          site,
          style = MaterialTheme.typography.bodyLarge,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          modifier = Modifier.fillMaxWidth().padding(vertical = 16.dp),
        )
        status("p/${profile.id}/site/$site")
      }
    }
  }
}

@Composable
fun LimitsEditor(
  profile: Profile,
  apps: List<AppEntry>,
  appLabel: (String) -> String,
  onChange: (Profile) -> Unit,
  contentPadding: PaddingValues,
  status: StatusSlot = NoStatus,
  header: @Composable () -> Unit = {},
  waiting: Profile? = null,
  hasUsageAccess: (Context) -> Boolean = PermissionCheck::usageAccess,
  onRequestUsageAccess: ((onReturned: () -> Unit) -> Unit)? = null,
) {
  val context = LocalContext.current
  var editing by remember { mutableStateOf<Limit?>(null) }
  var usageGranted by remember { mutableStateOf(hasUsageAccess(context)) }
  var denied by remember { mutableStateOf(false) }
  // Runs once Usage access is granted after returning from Settings, matching PlacesEditor.
  var after by remember { mutableStateOf<(() -> Unit)?>(null) }
  fun onUsageAccessReturned() {
    val ok = hasUsageAccess(context)
    usageGranted = ok
    if (ok) {
      denied = false
      after?.invoke()
    } else {
      denied = true
    }
    after = null
  }
  LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
    val ok = hasUsageAccess(context)
    usageGranted = ok
    if (ok) denied = false
  }
  val usageLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
    onUsageAccessReturned()
  }
  fun requestUsageAccess() {
    if (onRequestUsageAccess != null) {
      onRequestUsageAccess(::onUsageAccessReturned)
      return
    }
    for (intent in usageAccessIntents(context)) {
      if (runCatching { usageLauncher.launch(intent) }.isSuccess) return
    }
    denied = true
    after = null
  }
  fun withUsageAccess(action: () -> Unit) {
    val ok = hasUsageAccess(context)
    usageGranted = ok
    if (ok) {
      denied = false
      action()
    } else {
      after = action
      requestUsageAccess()
    }
  }
  val removing = waiting?.limits.orEmpty().filter { w -> profile.limits.none { it.id == w.id } }
  LazyColumn(contentPadding = contentPadding) {
    item {
      Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        header()
        Text(
          stringResource(R.string.limits_hint),
          style = MaterialTheme.typography.bodyMedium,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        OutlinedButton(onClick = {
          withUsageAccess {
            editing = Limit(UUID.randomUUID().toString(), LimitKind.MINUTES_PER_APP, null, 30)
          }
        }) {
          Icon(Icons.Rounded.Add, null)
          Text(stringResource(R.string.add_limit), Modifier.padding(start = 8.dp))
        }
        if (denied || (profile.limits.isNotEmpty() && !usageGranted)) {
          MissingPermissionsCard(
            missing = listOf(Permission.USAGE_ACCESS),
            onFix = {
              after = null
              requestUsageAccess()
            },
          )
        }
      }
    }
    items(profile.limits, key = { it.id }) { l ->
      Column(Modifier.padding(horizontal = 16.dp)) {
        Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
          if (l.packageName != null) AppIcon(l.packageName!!) else Icon(Icons.Rounded.Timer, null)
          Column(Modifier.weight(1f).padding(start = 16.dp)) {
            Text(ChangeText.limitTitle(context, l, appLabel), style = MaterialTheme.typography.bodyLarge)
            Text(
              ChangeText.limitValue(context, l),
              style = MaterialTheme.typography.bodyMedium,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
          IconButton(onClick = { withUsageAccess { editing = l } }) { Icon(Icons.Rounded.Edit, stringResource(R.string.edit)) }
          IconButton(onClick = { onChange(profile.copy(limits = profile.limits.filterNot { it.id == l.id })) }) {
            Icon(Icons.Rounded.Close, stringResource(R.string.remove))
          }
        }
        status("p/${profile.id}/limit/${l.id}")
      }
    }
    // Removed, but still in force while the removal waits.
    items(removing, key = { "waiting/${it.id}" }) { l ->
      Column(Modifier.padding(horizontal = 16.dp)) {
        Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
          if (l.packageName != null) AppIcon(l.packageName!!) else Icon(Icons.Rounded.Timer, null)
          Column(Modifier.weight(1f).padding(start = 16.dp)) {
            Text(ChangeText.limitTitle(context, l, appLabel), style = MaterialTheme.typography.bodyLarge)
            Text(
              ChangeText.limitValue(context, l),
              style = MaterialTheme.typography.bodyMedium,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
        }
        status("p/${profile.id}/limit/${l.id}")
      }
    }
  }
  editing?.let { l ->
    LimitDialog(
      initial = l,
      apps = apps,
      onDismiss = { editing = null },
      onSave = { saved ->
        onChange(profile.copy(limits = profile.limits.filterNot { it.id == saved.id } + saved))
        editing = null
      },
    )
  }
}

@Composable
private fun LimitDialog(initial: Limit, apps: List<AppEntry>, onDismiss: () -> Unit, onSave: (Limit) -> Unit) {
  var kind by remember { mutableStateOf(initial.kind) }
  var pkg by remember { mutableStateOf(initial.packageName) }
  var amount by remember { mutableIntStateOf(initial.amount) }
  var query by remember { mutableStateOf("") }
  val needsApp = kind != LimitKind.MINUTES_ALL_APPS
  val minutes = kind != LimitKind.OPENS_PER_APP
  val context = LocalContext.current
  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text(stringResource(R.string.limit_dialog_title)) },
    text = {
      Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        LimitKind.entries.forEach { k ->
          Row(
            Modifier.fillMaxWidth().selectable(kind == k, role = Role.RadioButton) {
              val wasOpens = kind == LimitKind.OPENS_PER_APP
              val isOpens = k == LimitKind.OPENS_PER_APP
              if (wasOpens != isOpens) amount = if (isOpens) 5 else 30
              kind = k
            },
            verticalAlignment = Alignment.CenterVertically,
          ) {
            RadioButton(selected = kind == k, onClick = null)
            Text(
              stringResource(
                when (k) {
                  LimitKind.MINUTES_PER_APP -> R.string.limit_kind_minutes
                  LimitKind.OPENS_PER_APP -> R.string.limit_kind_opens
                  LimitKind.MINUTES_ALL_APPS -> R.string.limit_kind_total
                },
              ),
              Modifier.padding(start = 8.dp, top = 8.dp, bottom = 8.dp),
            )
          }
        }
        Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
          val step = if (minutes) 5 else 1
          OutlinedButton(onClick = { amount = (amount - step).coerceAtLeast(if (minutes) 5 else 1) }) { Text("−") }
          Text(
            if (minutes) Format.duration(context, amount * 60_000L)
            else context.resources.getQuantityString(R.plurals.limit_opens_value, amount, amount),
            style = MaterialTheme.typography.titleLarge,
            modifier = Modifier.weight(1f).padding(horizontal = 8.dp),
            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
          )
          OutlinedButton(onClick = { amount = (amount + step).coerceAtMost(if (minutes) 24 * 60 else 999) }) { Text("+") }
        }
        if (needsApp) {
          OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            leadingIcon = { Icon(Icons.Rounded.Search, null) },
            placeholder = { Text(stringResource(R.string.search_apps)) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
          )
          LazyColumn(Modifier.heightIn(max = 240.dp)) {
            items(apps.filter { query.isBlank() || it.label.contains(query, true) }, key = { it.packageName }) { a ->
              Row(
                Modifier.fillMaxWidth().selectable(pkg == a.packageName, role = Role.RadioButton) { pkg = a.packageName }.padding(vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
              ) {
                RadioButton(selected = pkg == a.packageName, onClick = null)
                AppIcon(a.packageName, 28.dp)
                Text(a.label, Modifier.padding(start = 12.dp))
              }
            }
          }
        }
      }
    },
    confirmButton = {
      TextButton(
        enabled = !needsApp || pkg != null,
        onClick = { onSave(Limit(initial.id, kind, if (needsApp) pkg else null, amount)) },
      ) { Text(stringResource(R.string.done)) }
    },
    dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
  )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WhenEditor(profile: Profile, onChange: (Profile) -> Unit, status: StatusSlot = NoStatus, modifier: Modifier = Modifier) {
  val context = LocalContext.current
  val dayNames = context.resources.getStringArray(R.array.days_short)
  var picking by remember { mutableStateOf<Boolean?>(null) } // true = start, false = end
  Column(modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
    listOf(true to R.string.when_always_long, false to R.string.when_scheduled_long).forEach { (always, label) ->
      Row(
        Modifier.fillMaxWidth().selectable(profile.alwaysOn == always, role = Role.RadioButton) {
          onChange(profile.copy(alwaysOn = always))
        }.padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        RadioButton(selected = profile.alwaysOn == always, onClick = null)
        Text(stringResource(label), style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(start = 12.dp))
      }
    }
    status("p/${profile.id}/always")
    if (!profile.alwaysOn) {
      Text(stringResource(R.string.field_days), style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 8.dp))
      FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        (1..7).forEach { d ->
          FilterChip(
            selected = d in profile.days,
            onClick = { onChange(profile.copy(days = if (d in profile.days) profile.days - d else profile.days + d)) },
            label = { Text(dayNames[d - 1]) },
          )
        }
      }
      (1..7).forEach { d -> status("p/${profile.id}/day/$d") }
      Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.padding(top = 8.dp)) {
        TimeButton(stringResource(R.string.field_start), Format.minuteOfDay(context, profile.startMinute), Modifier.weight(1f)) { picking = true }
        TimeButton(stringResource(R.string.field_end), Format.minuteOfDay(context, profile.endMinute), Modifier.weight(1f)) { picking = false }
      }
      if (profile.endMinute <= profile.startMinute) {
        Text(
          stringResource(R.string.when_overnight),
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
      status("p/${profile.id}/start")
      status("p/${profile.id}/end")
    }
  }
  picking?.let { start ->
    val initial = if (start) profile.startMinute else profile.endMinute
    val tp = rememberTimePickerState(initial / 60, initial % 60, android.text.format.DateFormat.is24HourFormat(context))
    AlertDialog(
      onDismissRequest = { picking = null },
      title = { Text(stringResource(if (start) R.string.field_start else R.string.field_end)) },
      text = { TimePicker(tp) },
      confirmButton = {
        TextButton(onClick = {
          val m = tp.hour * 60 + tp.minute
          onChange(if (start) profile.copy(startMinute = m) else profile.copy(endMinute = m))
          picking = null
        }) { Text(stringResource(R.string.done)) }
      },
      dismissButton = { TextButton(onClick = { picking = null }) { Text(stringResource(R.string.cancel)) } },
    )
  }
}

@Composable
private fun TimeButton(label: String, value: String, modifier: Modifier, onClick: () -> Unit) {
  OutlinedButton(onClick = onClick, modifier = modifier, contentPadding = PaddingValues(16.dp)) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
      Text(label, style = MaterialTheme.typography.labelMedium)
      Text(value, style = MaterialTheme.typography.headlineSmall)
    }
  }
}

@Composable
fun OptionsEditor(
  profile: Profile,
  onChange: (Profile) -> Unit,
  status: StatusSlot = NoStatus,
  modifier: Modifier = Modifier,
  onOpenDnd: (() -> Unit)? = null,
  isPending: (field: String) -> Boolean = { false },
  hasNotificationAccess: (Context) -> Boolean = NotificationGuard::isGranted,
) {
  val context = LocalContext.current
  val needsAccess = with(profile.options) { hideNotifications || doNotDisturb || pausePlayback }
  var resumeTick by remember { mutableIntStateOf(0) }
  LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { resumeTick++ }
  val granted by produceState(hasNotificationAccess(context), needsAccess, resumeTick) {
    value = hasNotificationAccess(context)
    while (needsAccess && !value) {
      kotlinx.coroutines.delay(1000)
      value = hasNotificationAccess(context)
    }
  }
  Column(modifier) {
    if (needsAccess && !granted) {
      MissingPermissionsCard(
        missing = listOf(Permission.NOTIFICATION_ACCESS),
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
        onFixed = { resumeTick++ },
      )
    }
    io.github.teoang.haltnow.ui.components.SectionHeader(
      stringResource(R.string.option_group_while_blocking),
      Modifier.padding(top = 0.dp),
    )
    io.github.teoang.haltnow.ui.components.Group {
      listOf(ProfileOption.HIDE_NOTIFICATIONS, ProfileOption.PAUSE_PLAYBACK, ProfileOption.DO_NOT_DISTURB).forEach { o ->
        val field = "p/${profile.id}/option/${o.name}"
        val on = profile.options.get(o)
        val locked = isPending(field)
        val set: (Boolean) -> Unit = { onChange(profile.copy(options = profile.options.with(o, it))) }
        if (o == ProfileOption.DO_NOT_DISTURB && onOpenDnd != null) {
          // Tapping the text opens Do Not Disturb's page with its display settings (#66).
          io.github.teoang.haltnow.ui.components.SplitSwitchSettingRow(
            title = ChangeText.optionTitle(context, o),
            subtitle = if (on) dndEffects(context, profile) else stringResource(R.string.option_dnd_desc),
            checked = on,
            enabled = !locked,
            onCheckedChange = set,
            onClick = onOpenDnd,
          )
        } else {
          io.github.teoang.haltnow.ui.components.SwitchSettingRow(
            title = ChangeText.optionTitle(context, o),
            subtitle = stringResource(
              when (o) {
                ProfileOption.HIDE_NOTIFICATIONS -> R.string.option_hide_notifications_desc
                ProfileOption.PAUSE_PLAYBACK -> R.string.option_pause_playback_desc
                else -> R.string.option_dnd_desc
              },
            ),
            checked = on,
            enabled = !locked,
            onCheckedChange = set,
          )
        }
        Column(Modifier.padding(horizontal = 16.dp)) { status(field) }
      }
    }
  }
}

/** The parts of apps a profile blocks: YouTube Shorts and Instagram Reels for now (#27). */
@Composable
fun ShortVideosEditor(
  profile: Profile,
  onChange: (Profile) -> Unit,
  status: StatusSlot = NoStatus,
  modifier: Modifier = Modifier,
  isPending: (field: String) -> Boolean = { false },
) {
  val context = LocalContext.current
  Column(modifier) {
    io.github.teoang.haltnow.ui.components.Group {
      ProfileOption.entries.filter { it.group == ProfileOption.Group.SHORT_VIDEOS }.forEach { o ->
        val field = "p/${profile.id}/option/${o.name}"
        io.github.teoang.haltnow.ui.components.SwitchSettingRow(
          title = ChangeText.optionTitle(context, o),
          subtitle = stringResource(if (o == ProfileOption.BLOCK_SHORTS) R.string.option_block_shorts_desc else R.string.option_block_reels_desc),
          checked = profile.options.get(o),
          enabled = !isPending(field),
          onCheckedChange = { onChange(profile.copy(options = profile.options.with(o, it))) },
        )
        Column(Modifier.padding(horizontal = 16.dp)) { status(field) }
      }
    }
    Text(
      stringResource(R.string.short_videos_footer),
      style = MaterialTheme.typography.bodyMedium,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
      modifier = Modifier.padding(horizontal = 32.dp, vertical = 16.dp),
    )
  }
}

/** Opens HaltNow's notification access page. Anti-tampering lets it through while access is missing. */
fun openNotificationAccess(context: Context) {
  io.github.teoang.haltnow.guard.AntiTamper.allow(io.github.teoang.haltnow.core.CriticalPoint.CP07_SPECIAL_ACCESS, 3 * 60_000L)
  val detail = Intent(Settings.ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS)
    .putExtra(Settings.EXTRA_NOTIFICATION_LISTENER_COMPONENT_NAME, NotificationGuard.component(context).flattenToString())
  context.startActivitySafely(
    detail,
    Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS),
    Intent(Settings.ACTION_SETTINGS),
  )
}

/** Intents for HaltNow's Usage access page, falling back to the general list if unsupported (#59). */
internal fun usageAccessIntents(context: Context): List<Intent> = listOf(
  Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS, Uri.parse("package:${context.packageName}")),
  Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS),
)

/** Opens HaltNow's Usage access page, with fallback to the general Usage access list (#59). */
fun openUsageAccess(context: Context) {
  val intents = usageAccessIntents(context) + Intent(Settings.ACTION_SETTINGS)
  context.startActivitySafely(*intents.toTypedArray())
}
