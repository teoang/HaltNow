package io.github.teoang.haltnow.ui.profile

import android.content.Context
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.HourglassTop
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import io.github.teoang.haltnow.R
import io.github.teoang.haltnow.core.AppAccess
import io.github.teoang.haltnow.core.AppRule
import io.github.teoang.haltnow.core.Permission
import io.github.teoang.haltnow.core.Profile
import io.github.teoang.haltnow.core.ProfileOption
import io.github.teoang.haltnow.core.ProfileUsage
import io.github.teoang.haltnow.core.with
import io.github.teoang.haltnow.data.AppEntry
import io.github.teoang.haltnow.guard.PermissionCheck
import io.github.teoang.haltnow.ui.components.AppIcon
import io.github.teoang.haltnow.ui.components.Format
import io.github.teoang.haltnow.ui.components.Group
import io.github.teoang.haltnow.ui.components.SectionHeader
import io.github.teoang.haltnow.ui.home.MissingPermissionsCard
import io.github.teoang.haltnow.ui.theme.LocalStatusColors

private const val MINUTE_MS = 60_000L
private const val DEFAULT_MINUTES = 30
private const val DEFAULT_SCREEN_TIME = 120

/**
 * A profile's apps: each app in the list is Blocked, Limited or Allowed, every other app follows
 * "All other apps", and the screen time caps all apps together. [profile] is the profile as it
 * will be once waiting changes apply; [waiting] the one in force, so a rule whose removal waits
 * stays in the list with its status. [usage] is today's, to show how much of a limit is used.
 */
@OptIn(ExperimentalMaterial3Api::class)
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
  usage: ProfileUsage? = null,
  hasUsageAccess: (Context) -> Boolean = PermissionCheck::usageAccess,
  onRequestUsageAccess: ((onReturned: () -> Unit) -> Unit)? = null,
) {
  val context = LocalContext.current
  val access = rememberUsageAccess(hasUsageAccess, onRequestUsageAccess)
  val labels = remember(apps) { apps.associate { it.packageName to it.label } }
  fun label(pkg: String) = labels[pkg] ?: pkg
  // Rules removed but still in force while the removal waits keep their row.
  val listed = remember(profile, waiting, apps) {
    val leaving = waiting?.appRules?.keys.orEmpty().filter { it !in profile.appRules && isPending(ruleField(profile.id, it)) }
    (profile.appRules.keys + leaving).sortedBy { label(it).lowercase() }
  }
  var editing by remember { mutableStateOf<String?>(null) }
  var adding by remember { mutableStateOf(false) }
  var otherSheet by remember { mutableStateOf(false) }
  var laterSheet by remember { mutableStateOf(false) }
  var screenSheet by remember { mutableStateOf(false) }
  val otherCount = apps.count { it.packageName !in profile.appRules && it.packageName !in alwaysAllowed }
  val newAppsField = "p/${profile.id}/option/${ProfileOption.BLOCK_NEW_APPS.name}"
  val laterBlocked = profile.otherApps == AppAccess.BLOCKED || profile.options.blockNewApps

  LazyColumn(contentPadding = contentPadding) {
    item {
      Column(Modifier.padding(horizontal = 16.dp)) { header() }
      if (access.denied || (profile.hasLimits() && !access.granted)) {
        MissingPermissionsCard(
          missing = listOf(Permission.USAGE_ACCESS),
          onFix = { access.request() },
          modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
        )
      }
      SectionHeader(stringResource(R.string.apps_rules_title))
    }
    item {
      Group {
        listed.forEach { pkg ->
          val own = profile.appRules[pkg]
          RuleRow(
            pkg = pkg,
            label = label(pkg),
            rule = own ?: profile.ruleFor(pkg),
            follows = own == null,
            usage = usage,
            onClick = { editing = pkg },
          )
          Column(Modifier.padding(horizontal = 16.dp)) { status(ruleField(profile.id, pkg)) }
        }
        IconRow(
          icon = Icons.Rounded.Add,
          title = stringResource(R.string.apps_add),
          tint = MaterialTheme.colorScheme.primary,
          onClick = { adding = true },
        )
      }
    }
    item {
      SectionHeader(stringResource(R.string.apps_everything_else))
      Group {
        IconRow(
          icon = Icons.Rounded.Apps,
          title = stringResource(R.string.apps_other),
          subtitle = pluralStringResource(R.plurals.apps_other_count, otherCount, otherCount),
          onClick = { otherSheet = true },
          trailing = { AccessLabel(if (profile.otherApps == AppAccess.BLOCKED) AppRule.Access.BLOCKED else AppRule.Access.ALLOWED) },
        )
        Column(Modifier.padding(horizontal = 16.dp)) { status("p/${profile.id}/other_apps") }
        IconRow(
          icon = Icons.Rounded.Download,
          title = stringResource(R.string.apps_later),
          subtitle = stringResource(
            when {
              profile.otherApps == AppAccess.BLOCKED -> R.string.apps_later_like_other_blocked
              profile.options.blockNewApps -> R.string.apps_later_blocked_until
              else -> R.string.apps_later_like_other_allowed
            },
          ),
          onClick = if (profile.otherApps == AppAccess.ALLOWED) ({ laterSheet = true }) else null,
          trailing = { AccessLabel(if (laterBlocked) AppRule.Access.BLOCKED else AppRule.Access.ALLOWED) },
        )
        Column(Modifier.padding(horizontal = 16.dp)) { status(newAppsField) }
      }
    }
    item {
      SectionHeader(stringResource(R.string.screen_time_title))
      Group {
        val total = profile.screenTimeMinutes
        IconRow(
          icon = Icons.Rounded.HourglassTop,
          title = stringResource(R.string.screen_time_row),
          subtitle = if (total == null) stringResource(R.string.screen_time_none) else null,
          onClick = { screenSheet = true },
          below = if (total != null) ({ UsedLine(used = usage?.totalMs, limitMs = total * MINUTE_MS) }) else null,
          trailing = if (total != null) ({ AccessLabel(AppRule.Access.LIMITED) }) else null,
        )
        Column(Modifier.padding(horizontal = 16.dp)) { status("p/${profile.id}/screen_time") }
      }
      Text(
        stringResource(R.string.screen_time_hint),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(horizontal = 32.dp, vertical = 8.dp),
      )
    }
  }

  editing?.let { pkg ->
    RuleSheet(
      pkg = pkg,
      label = label(pkg),
      initial = profile.appRules[pkg] ?: profile.ruleFor(pkg),
      otherApps = profile.otherApps,
      enabled = true,
      withUsageAccess = access.withAccess,
      onSave = { onChange(profile.copy(appRules = profile.appRules + (pkg to it))) },
      onRemove = { onChange(profile.copy(appRules = profile.appRules - pkg)) },
      onDismiss = { editing = null },
    )
  }
  if (adding) {
    AddAppSheet(
      apps = apps.filter { it.packageName !in profile.appRules && it.packageName !in alwaysAllowed },
      otherApps = profile.otherApps,
      onPick = { pkg ->
        adding = false
        // An app is added to do something other than what other apps get.
        val rule = if (profile.otherApps == AppAccess.BLOCKED) AppRule.ALLOWED else AppRule.BLOCKED
        onChange(profile.copy(appRules = profile.appRules + (pkg to rule)))
        editing = pkg
      },
      onDismiss = { adding = false },
    )
  }
  if (otherSheet) {
    ChoiceSheet(
      title = stringResource(R.string.apps_other),
      subtitle = stringResource(R.string.apps_other_sheet_desc),
      selected = profile.otherApps == AppAccess.BLOCKED,
      allowedDesc = stringResource(R.string.apps_other_allowed_desc),
      blockedDesc = stringResource(R.string.apps_other_blocked_desc),
      onSelect = { blocked -> onChange(profile.copy(otherApps = if (blocked) AppAccess.BLOCKED else AppAccess.ALLOWED)) },
      onDismiss = { otherSheet = false },
    )
  }
  if (laterSheet) {
    ChoiceSheet(
      title = stringResource(R.string.apps_later),
      subtitle = null,
      selected = profile.options.blockNewApps,
      allowedDesc = stringResource(R.string.apps_later_allowed_desc),
      blockedDesc = stringResource(R.string.apps_later_blocked_desc),
      onSelect = { blocked -> onChange(profile.copy(options = profile.options.with(ProfileOption.BLOCK_NEW_APPS, blocked))) },
      onDismiss = { laterSheet = false },
    )
  }
  if (screenSheet) {
    ScreenTimeSheet(
      initial = profile.screenTimeMinutes,
      withUsageAccess = access.withAccess,
      onSave = { onChange(profile.copy(screenTimeMinutes = it)) },
      onDismiss = { screenSheet = false },
    )
  }
}

private fun ruleField(profileId: String, pkg: String) = "p/$profileId/app/$pkg"

@Composable
private fun RuleRow(pkg: String, label: String, rule: AppRule, follows: Boolean, usage: ProfileUsage?, onClick: () -> Unit) {
  val context = LocalContext.current
  Row(
    Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 10.dp),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(16.dp),
  ) {
    AppIcon(pkg)
    Column(Modifier.weight(1f)) {
      Text(label, style = MaterialTheme.typography.bodyLarge)
      when {
        follows -> Text(
          stringResource(R.string.apps_follows_other),
          style = MaterialTheme.typography.bodyMedium,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        rule.access == AppRule.Access.LIMITED -> {
          val m = rule.minutes
          if (m != null) UsedLine(used = usage?.msByApp?.get(pkg), limitMs = m * MINUTE_MS)
          rule.opens?.let { o ->
            val opened = usage?.opensByApp?.get(pkg)
            Text(
              if (opened != null) context.getString(R.string.apps_opens_used, opened.coerceAtMost(o), o)
              else context.resources.getQuantityString(R.plurals.limit_opens_value, o, o),
              style = MaterialTheme.typography.bodyMedium,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
        }
      }
    }
    AccessLabel(rule.access)
  }
}

/** A progress bar and "12 min of 30 min today"; just "30 min a day" when usage isn't known. */
@Composable
private fun UsedLine(used: Long?, limitMs: Long) {
  val context = LocalContext.current
  if (used == null) {
    Text(
      context.getString(R.string.limit_minutes_value, Format.duration(context, limitMs)),
      style = MaterialTheme.typography.bodyMedium,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    return
  }
  val shown = used.coerceAtMost(limitMs)
  LinearProgressIndicator(
    progress = { if (limitMs == 0L) 1f else shown.toFloat() / limitMs },
    color = MaterialTheme.colorScheme.tertiary,
    modifier = Modifier.fillMaxWidth().padding(top = 6.dp, bottom = 4.dp).clip(CircleShape),
    drawStopIndicator = {},
  )
  Text(
    context.getString(
      R.string.apps_minutes_used,
      if (shown < MINUTE_MS) context.getString(R.string.apps_less_than_minute) else Format.duration(context, shown),
      Format.duration(context, limitMs),
    ),
    style = MaterialTheme.typography.bodyMedium,
    color = MaterialTheme.colorScheme.onSurfaceVariant,
  )
}

@Composable
private fun accessColor(a: AppRule.Access): Color = when (a) {
  AppRule.Access.BLOCKED -> MaterialTheme.colorScheme.error
  AppRule.Access.LIMITED -> MaterialTheme.colorScheme.tertiary
  AppRule.Access.ALLOWED -> LocalStatusColors.current.onActive
}

@Composable
private fun accessContainer(a: AppRule.Access): Color = when (a) {
  AppRule.Access.BLOCKED -> MaterialTheme.colorScheme.errorContainer
  AppRule.Access.LIMITED -> MaterialTheme.colorScheme.tertiaryContainer
  AppRule.Access.ALLOWED -> LocalStatusColors.current.active
}

private fun accessText(a: AppRule.Access) = when (a) {
  AppRule.Access.BLOCKED -> R.string.rule_blocked
  AppRule.Access.LIMITED -> R.string.rule_limited
  AppRule.Access.ALLOWED -> R.string.rule_allowed
}

private fun accessIcon(a: AppRule.Access): ImageVector = when (a) {
  AppRule.Access.BLOCKED -> Icons.Rounded.Block
  AppRule.Access.LIMITED -> Icons.Rounded.HourglassTop
  AppRule.Access.ALLOWED -> Icons.Rounded.CheckCircle
}

/** A colored dot and the state's name. */
@Composable
private fun AccessLabel(a: AppRule.Access) {
  Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
    Box(Modifier.size(8.dp).clip(CircleShape).background(accessColor(a)))
    Text(stringResource(accessText(a)), style = MaterialTheme.typography.labelLarge, color = accessColor(a))
  }
}

@Composable
private fun IconRow(
  icon: ImageVector,
  title: String,
  subtitle: String? = null,
  tint: Color = MaterialTheme.colorScheme.onSurfaceVariant,
  onClick: (() -> Unit)? = null,
  below: (@Composable () -> Unit)? = null,
  trailing: (@Composable () -> Unit)? = null,
) {
  Row(
    Modifier.fillMaxWidth()
      .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
      .padding(horizontal = 16.dp, vertical = 12.dp),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(16.dp),
  ) {
    Box(Modifier.size(40.dp), contentAlignment = Alignment.Center) { Icon(icon, null, tint = tint) }
    Column(Modifier.weight(1f)) {
      Text(
        title,
        style = MaterialTheme.typography.bodyLarge,
        color = if (tint == MaterialTheme.colorScheme.primary) tint else MaterialTheme.colorScheme.onSurface,
      )
      if (subtitle != null) {
        Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
      }
      below?.invoke()
    }
    trailing?.invoke()
  }
}

/** A choice in a sheet: icon in the state's color, name, one line on what it does. */
@Composable
private fun OptionCard(a: AppRule.Access, desc: String, selected: Boolean, enabled: Boolean = true, onClick: () -> Unit) {
  val shape = RoundedCornerShape(16.dp)
  Row(
    Modifier.fillMaxWidth()
      .clip(shape)
      .border(
        if (selected) 2.dp else 1.dp,
        if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
        shape,
      )
      .clickable(enabled = enabled, role = Role.RadioButton, onClick = onClick)
      .padding(12.dp),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(12.dp),
  ) {
    Box(
      Modifier.size(36.dp).clip(RoundedCornerShape(10.dp)).background(accessContainer(a)),
      contentAlignment = Alignment.Center,
    ) { Icon(accessIcon(a), null, tint = accessColor(a), modifier = Modifier.size(20.dp)) }
    Column(Modifier.weight(1f)) {
      Text(stringResource(accessText(a)), style = MaterialTheme.typography.bodyLarge)
      Text(desc, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
  }
}

/** "−  30 min  +": steps through values, the lowest being "No limit" (null). */
@Composable
private fun Stepper(title: String, value: Int?, text: (Int) -> String, onChange: (Int?) -> Unit, step: Int, max: Int) {
  Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
    Text(title, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
    FilledTonalIconButton(onClick = {
      val v = value ?: return@FilledTonalIconButton
      onChange((v - step).takeIf { it > 0 })
    }) { Text("−", style = MaterialTheme.typography.titleMedium) }
    Text(
      value?.let(text) ?: stringResource(R.string.rule_no_limit),
      style = MaterialTheme.typography.bodyLarge,
      textAlign = TextAlign.Center,
      modifier = Modifier.padding(horizontal = 4.dp).heightIn(min = 24.dp).fillMaxWidth(0.28f),
    )
    FilledTonalIconButton(onClick = { onChange(((value ?: 0) + step).coerceAtMost(max)) }) {
      Text("+", style = MaterialTheme.typography.titleMedium)
    }
  }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun RuleSheet(
  pkg: String,
  label: String,
  initial: AppRule,
  otherApps: AppAccess,
  enabled: Boolean,
  withUsageAccess: (() -> Unit) -> Unit,
  onSave: (AppRule) -> Unit,
  onRemove: () -> Unit,
  onDismiss: () -> Unit,
) {
  val context = LocalContext.current
  var rule by remember(pkg) { mutableStateOf(initial) }
  // What "All other apps" gives: a rule with the same access changes nothing, so it isn't
  // offered (Remove does that), unless it's the rule the app already has.
  val asOthers = if (otherApps == AppAccess.BLOCKED) AppRule.Access.BLOCKED else AppRule.Access.ALLOWED
  fun offered(a: AppRule.Access) = a != asOthers || initial.access == a
  // Saves and closes: one change however many amounts were stepped through.
  val save = {
    if (rule != initial) onSave(rule)
    onDismiss()
  }
  // Blocked and Allowed have nothing more to set: picking one saves and closes, like the
  // choice for other apps. Limited stays open for its amounts, saved with Save. Closing the
  // sheet any other way (outside tap, swipe, back) drops the edit.
  fun pick(r: AppRule) {
    rule = r
    save()
  }
  ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
    Column(Modifier.padding(horizontal = 20.dp).padding(bottom = 16.dp).navigationBarsPadding()) {
      Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        AppIcon(pkg)
        Text(label, style = MaterialTheme.typography.titleLarge)
      }
      Spacer(Modifier.height(16.dp))
      Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (offered(AppRule.Access.BLOCKED)) {
          OptionCard(AppRule.Access.BLOCKED, stringResource(R.string.rule_blocked_desc), rule.access == AppRule.Access.BLOCKED, enabled) {
            pick(AppRule.BLOCKED)
          }
        }
        OptionCard(AppRule.Access.LIMITED, stringResource(R.string.rule_limited_desc), rule.access == AppRule.Access.LIMITED, enabled) {
          if (rule.access != AppRule.Access.LIMITED) withUsageAccess { rule = AppRule.limited(DEFAULT_MINUTES, null) }
        }
        if (offered(AppRule.Access.ALLOWED)) {
          OptionCard(AppRule.Access.ALLOWED, stringResource(R.string.rule_allowed_desc), rule.access == AppRule.Access.ALLOWED, enabled) {
            pick(AppRule.ALLOWED)
          }
        }
      }
      if (rule.access == AppRule.Access.LIMITED) {
        Spacer(Modifier.height(8.dp))
        // At least one of the two limits stays: removing the last one keeps its lowest value.
        Stepper(
          title = stringResource(R.string.rule_minutes),
          value = rule.minutes,
          text = { Format.duration(context, it * MINUTE_MS) },
          onChange = { v -> rule = rule.copy(minutes = v ?: if (rule.opens == null) 5 else null) },
          step = 5,
          max = 24 * 60,
        )
        Stepper(
          title = stringResource(R.string.rule_opens),
          value = rule.opens,
          text = { it.toString() },
          onChange = { v -> rule = rule.copy(opens = v ?: if (rule.minutes == null) 1 else null) },
          step = 1,
          max = 999,
        )
        // Saves and closes, as picking Blocked or Allowed does.
        Button(onClick = save, modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) {
          Text(stringResource(R.string.save))
        }
      }
      Spacer(Modifier.height(8.dp))
      TextButton(
        onClick = {
          onRemove()
          onDismiss()
        },
        modifier = Modifier.fillMaxWidth(),
      ) {
        Text(stringResource(R.string.rule_remove), color = MaterialTheme.colorScheme.error)
      }
    }
  }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AddAppSheet(apps: List<AppEntry>, otherApps: AppAccess, onPick: (String) -> Unit, onDismiss: () -> Unit) {
  var query by remember { mutableStateOf("") }
  ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
    Column(Modifier.padding(horizontal = 20.dp)) {
      Text(stringResource(R.string.apps_add), style = MaterialTheme.typography.titleLarge)
      OutlinedTextField(
        value = query,
        onValueChange = { query = it },
        leadingIcon = { Icon(Icons.Rounded.Search, null) },
        placeholder = { Text(stringResource(R.string.search_apps)) },
        singleLine = true,
        modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp),
      )
    }
    val shown = apps.filter { query.isBlank() || it.label.contains(query, ignoreCase = true) }
    LazyColumn(Modifier.heightIn(max = 480.dp), contentPadding = PaddingValues(bottom = 24.dp)) {
      items(shown, key = { it.packageName }) { a ->
        Row(
          Modifier.fillMaxWidth().clickable { onPick(a.packageName) }.padding(horizontal = 20.dp, vertical = 8.dp),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
          AppIcon(a.packageName)
          Text(a.label, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
          AccessLabel(if (otherApps == AppAccess.BLOCKED) AppRule.Access.BLOCKED else AppRule.Access.ALLOWED)
        }
      }
    }
  }
}

/** Allowed or Blocked, for other apps and for apps installed later. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ChoiceSheet(
  title: String,
  subtitle: String?,
  selected: Boolean,
  allowedDesc: String,
  blockedDesc: String,
  onSelect: (blocked: Boolean) -> Unit,
  onDismiss: () -> Unit,
) {
  ModalBottomSheet(onDismissRequest = onDismiss) {
    Column(Modifier.padding(horizontal = 20.dp).padding(bottom = 24.dp).navigationBarsPadding()) {
      Text(title, style = MaterialTheme.typography.titleLarge)
      if (subtitle != null) {
        Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
      }
      Spacer(Modifier.height(16.dp))
      Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        OptionCard(AppRule.Access.ALLOWED, allowedDesc, !selected) { onSelect(false); onDismiss() }
        OptionCard(AppRule.Access.BLOCKED, blockedDesc, selected) { onSelect(true); onDismiss() }
      }
    }
  }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ScreenTimeSheet(initial: Int?, withUsageAccess: (() -> Unit) -> Unit, onSave: (Int?) -> Unit, onDismiss: () -> Unit) {
  val context = LocalContext.current
  var minutes by remember { mutableStateOf(initial) }
  // Like an app's rule: Save keeps the amount, closing the sheet any other way drops it.
  val save = {
    if (minutes != initial) onSave(minutes)
    onDismiss()
  }
  ModalBottomSheet(onDismissRequest = onDismiss) {
    Column(Modifier.padding(horizontal = 20.dp).padding(bottom = 24.dp).navigationBarsPadding()) {
      Text(stringResource(R.string.screen_time_row), style = MaterialTheme.typography.titleLarge)
      Text(
        stringResource(R.string.screen_time_hint),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
      Spacer(Modifier.height(12.dp))
      Stepper(
        title = stringResource(R.string.screen_time_a_day),
        value = minutes,
        text = { Format.duration(context, it * MINUTE_MS) },
        onChange = { v ->
          if (minutes == null && v != null) withUsageAccess { minutes = DEFAULT_SCREEN_TIME } else minutes = v
        },
        step = 15,
        max = 24 * 60,
      )
      Button(onClick = save, modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) {
        Text(stringResource(R.string.save))
      }
    }
  }
}

/** Usage access, asked for before a limit is set: limits count from Android's usage statistics (#59). */
private class UsageAccess(val granted: Boolean, val denied: Boolean, val request: () -> Unit, val withAccess: (() -> Unit) -> Unit)

@Composable
private fun rememberUsageAccess(
  hasUsageAccess: (Context) -> Boolean,
  onRequestUsageAccess: ((onReturned: () -> Unit) -> Unit)?,
): UsageAccess {
  val context = LocalContext.current
  var granted by remember { mutableStateOf(hasUsageAccess(context)) }
  var denied by remember { mutableStateOf(false) }
  // Runs once access is granted after coming back from Settings.
  var after by remember { mutableStateOf<(() -> Unit)?>(null) }
  fun returned() {
    val ok = hasUsageAccess(context)
    granted = ok
    denied = !ok
    if (ok) after?.invoke()
    after = null
  }
  LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
    granted = hasUsageAccess(context)
    if (granted) denied = false
  }
  val launcher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { returned() }
  fun request() {
    if (onRequestUsageAccess != null) {
      onRequestUsageAccess(::returned)
      return
    }
    for (intent in usageAccessIntents(context)) {
      if (runCatching { launcher.launch(intent) }.isSuccess) return
    }
    denied = true
    after = null
  }
  return UsageAccess(
    granted = granted,
    denied = denied,
    request = {
      after = null
      request()
    },
    withAccess = { action ->
      if (hasUsageAccess(context)) {
        granted = true
        denied = false
        action()
      } else {
        after = action
        request()
      }
    },
  )
}
