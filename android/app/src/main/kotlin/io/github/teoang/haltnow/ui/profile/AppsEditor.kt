package io.github.teoang.haltnow.ui.profile

import android.content.Context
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
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.HourglassTop
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import io.github.teoang.haltnow.R
import io.github.teoang.haltnow.core.AppAccess
import io.github.teoang.haltnow.core.AppCategory
import io.github.teoang.haltnow.core.AppRule
import io.github.teoang.haltnow.core.BlockReason
import io.github.teoang.haltnow.core.Categories
import io.github.teoang.haltnow.core.CategoryRule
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
import io.github.teoang.haltnow.ui.components.SwitchSettingRow
import io.github.teoang.haltnow.ui.home.MissingPermissionsCard
import kotlinx.coroutines.delay

private const val MINUTE_MS = 60_000L
private const val DEFAULT_MINUTES = 30
private const val DEFAULT_SCREEN_TIME = 120
private const val DISABLED_ALPHA = 0.38f
private const val NAMED_EXCEPTIONS = 3

/** An app or a category with a rule in the profile, as a row of the editor. */
/** The picker open, on [focus] if given (a package, or `cat/<id>`). */
private data class Pick(val mode: PickMode, val focus: String? = null)

private sealed interface Item {
  val field: String
  val access: AppRule.Access

  data class App(val pkg: String, val rule: AppRule, override val field: String) : Item {
    override val access get() = rule.access
  }

  data class Category(val category: AppCategory, val rule: CategoryRule, override val field: String) : Item {
    override val access get() = rule.rule.access
  }
}

/**
 * A profile's apps, in sections by what happens to them: Blocked (with apps installed later),
 * Limited, and the screen time of all apps together. Apps and categories are added with a full
 * screen picker. An app's own rule beats its category's, which beats the one for other apps.
 *
 * [profile] is the profile as it will be once waiting changes apply; [waiting] the one in force,
 * so a rule whose removal waits stays in its section with its status. [usage] is today's, to show
 * how much of a limit is used; [usageToday] every app's time today, for the picker.
 */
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
  usageToday: Map<String, Long> = emptyMap(),
  hasUsageAccess: (Context) -> Boolean = PermissionCheck::usageAccess,
  /** "Locked for 58 s" for a field whose change waits, else null. */
  lockedFor: @Composable (field: String) -> String? = { null },
  highlightReason: BlockReason.Kind? = null,
  onHighlightConsumed: () -> Unit = {},
) {
  val context = LocalContext.current
  // Limits count only with Usage access: shown missing here as on Home, like location for places.
  var usageAccess by remember { mutableStateOf(hasUsageAccess(context)) }
  LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { usageAccess = hasUsageAccess(context) }
  val pickable = remember(apps, alwaysAllowed) { apps.filter { it.packageName !in alwaysAllowed } }
  val labels = remember(apps) { apps.associate { it.packageName to it.label } }
  fun label(pkg: String) = labels[pkg] ?: pkg
  val members = remember(pickable) {
    val byId = pickable.groupBy { Categories.of(it.packageName) }
    AppCategory.entries.mapNotNull { c -> byId[c.id]?.let { c to it } }.toMap()
  }
  val items = remember(profile, waiting, apps) { items(profile, waiting, isPending, ::label) }
  var editing by remember { mutableStateOf<Item?>(null) }
  var picking by remember { mutableStateOf<Pick?>(null) }
  // Apps and categories picked to limit, waiting for their amount.
  var toLimit by remember { mutableStateOf<AppSelection?>(null) }
  var screenSheet by remember { mutableStateOf(false) }
  val newAppsField = "p/${profile.id}/option/${ProfileOption.BLOCK_NEW_APPS.name}"
  val otherField = "p/${profile.id}/other_apps"
  val screenField = "p/${profile.id}/screen_time"
  // As in force: going back to allowed waits, under the All apps row.
  val allBlocked = (waiting ?: profile).otherApps == AppAccess.BLOCKED
  // Apps let through while other apps are allowed anyway: kept from older versions, or
  // taken out of a category by their own rule.
  val allowed = if (allBlocked) emptyList() else items.filter { it.access == AppRule.Access.ALLOWED }
  val listState = rememberLazyListState()
  val highlight = remember { Animatable(0f) }
  val hasInnerHighlight = when (highlightReason) {
    BlockReason.Kind.NOT_IN_ALLOWED_APPS -> allBlocked
    BlockReason.Kind.LIMIT_APP_TIME,
    BlockReason.Kind.LIMIT_APP_OPENS,
    BlockReason.Kind.LIMIT_TOTAL_TIME,
      -> true
    else -> false
  }
  LaunchedEffect(highlightReason) {
    if (highlightReason == null) return@LaunchedEffect
    if (!hasInnerHighlight) {
      onHighlightConsumed()
      return@LaunchedEffect
    }
    delay(250)
    val targetIndex = when (highlightReason) {
      BlockReason.Kind.NOT_IN_ALLOWED_APPS -> 0
      BlockReason.Kind.LIMIT_APP_TIME, BlockReason.Kind.LIMIT_APP_OPENS -> 1
      BlockReason.Kind.LIMIT_TOTAL_TIME -> if (allowed.isNotEmpty()) 3 else 2
      else -> 0
    }
    listState.animateScrollToItem(targetIndex)
    repeat(2) {
      highlight.animateTo(1f, tween(300))
      delay(300)
      highlight.animateTo(0f, tween(450))
    }
    onHighlightConsumed()
  }

  @Composable
  fun itemRow(item: Item) {
    // Like every waiting change: grayed until it applies or is canceled. A category stays open:
    // its change covers many apps, and more of them can be taken out meanwhile.
    val enabled = item is Item.Category || !isPending(item.field)
    // A limit is changed on its own; anything else opens the picker on the row, to uncheck it
    // (or the apps of a category one by one).
    val open = {
      if (item.access == AppRule.Access.LIMITED) editing = item
      else picking = Pick(PickMode.BLOCK, if (item is Item.Category) "cat/${item.category.id}" else (item as Item.App).pkg)
    }
    when (item) {
      is Item.App -> RuleRow(item.pkg, label(item.pkg), item.rule, usage, enabled, open)
      is Item.Category -> CategoryRuleRow(profile, item, members[item.category].orEmpty(), usage, enabled, open)
    }
    Column(Modifier.padding(horizontal = 16.dp)) { status(item.field) }
  }

  @Composable
  fun addRow(mode: PickMode) = IconRow(
    icon = Icons.Rounded.Add,
    title = stringResource(R.string.apps_add_more),
    tint = MaterialTheme.colorScheme.primary,
    onClick = { picking = Pick(mode) },
  )

  LazyColumn(state = listState, contentPadding = contentPadding) {
    // One item with the first section: an empty header would be a first item of no height, and
    // the list would stay on the next one when the card appears above it.
    item {
      Column(Modifier.padding(horizontal = 16.dp)) { header() }
      if (profile.hasLimits() && !usageAccess) {
        MissingPermissionsCard(
          missing = listOf(Permission.USAGE_ACCESS),
          modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
        )
      }
      // What's blocked now, like the rows: a change that waits isn't in force yet.
      val blockedCount = pickable.count { (waiting ?: profile).ruleFor(it.packageName).access == AppRule.Access.BLOCKED }
      SectionHeader(
        if (allBlocked || blockedCount == 0) stringResource(R.string.apps_blocked)
        else pluralStringResource(R.plurals.apps_blocked_count, blockedCount, blockedCount),
      )
      Group {
        if (allBlocked) {
          // Blocking all apps is one rule: the exceptions are what isn't blocked.
          // An app or category whose change waits isn't an exception yet: its own row below says so.
          val waitingItems = items.filter { isPending(it.field) }
          val except = items.filter { it.access == AppRule.Access.ALLOWED && it !in waitingItems }.map {
            when (it) {
              is Item.App -> label(it.pkg)
              is Item.Category -> stringResource(it.category.title())
            }
          }
          IconRow(
            icon = Icons.Rounded.Apps,
            title = stringResource(R.string.apps_all),
            subtitle = if (except.isEmpty()) stringResource(R.string.apps_all_no_except)
            else stringResource(R.string.apps_all_except, names(except, stringResource(R.string.apps_list_separator))),
            onClick = { picking = Pick(PickMode.BLOCK) },
            enabled = !isPending(otherField),
            modifier = if (highlightReason == BlockReason.Kind.NOT_IN_ALLOWED_APPS) {
              Modifier.background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = highlight.value))
            } else {
              Modifier
            },
          )
          Column(Modifier.padding(horizontal = 16.dp)) { status(otherField) }
          waitingItems.forEach { itemRow(it) }
          IconRow(
            icon = Icons.Rounded.Edit,
            title = stringResource(R.string.edit),
            tint = MaterialTheme.colorScheme.primary,
            onClick = { picking = Pick(PickMode.BLOCK) },
          )
        } else {
          items.filter { it.access == AppRule.Access.BLOCKED }.forEach { itemRow(it) }
          addRow(PickMode.BLOCK)
        }
      }
      if (!allBlocked) {
        Spacer(Modifier.height(12.dp))
        Group {
          SwitchSettingRow(
            title = stringResource(R.string.apps_installed_later),
            subtitle = stringResource(R.string.apps_installed_later_desc),
            checked = profile.options.blockNewApps,
            onCheckedChange = { onChange(profile.copy(options = profile.options.with(ProfileOption.BLOCK_NEW_APPS, it))) },
            icon = Icons.Rounded.Download,
            enabled = !isPending(newAppsField),
          )
          Column(Modifier.padding(horizontal = 16.dp)) { status(newAppsField) }
        }
      }
    }
    item {
      val highlightLimited = highlightReason == BlockReason.Kind.LIMIT_APP_TIME || highlightReason == BlockReason.Kind.LIMIT_APP_OPENS
      SectionHeader(stringResource(R.string.apps_limited))
      Group {
        Column(
          if (highlightLimited) Modifier.background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = highlight.value))
          else Modifier,
        ) {
          items.filter { it.access == AppRule.Access.LIMITED }.forEach { itemRow(it) }
          addRow(PickMode.LIMIT)
        }
      }
    }
    if (allowed.isNotEmpty()) {
      item {
        SectionHeader(stringResource(R.string.apps_allowed))
        Group { allowed.forEach { itemRow(it) } }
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
          enabled = !isPending(screenField),
          below = if (total != null) ({ UsedLine(used = usage?.totalMs, limitMs = total * MINUTE_MS) }) else null,
          modifier = if (highlightReason == BlockReason.Kind.LIMIT_TOTAL_TIME) {
            Modifier.background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = highlight.value))
          } else {
            Modifier
          },
        )
        Column(Modifier.padding(horizontal = 16.dp)) { status(screenField) }
      }
      Text(
        stringResource(R.string.screen_time_hint),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(horizontal = 32.dp, vertical = 8.dp),
      )
    }
  }

  editing?.let { item ->
    when (item) {
      is Item.App -> LimitSheet(
        key = item.field,
        initial = profile.appRules[item.pkg] ?: item.rule,
        header = {
          AppIcon(item.pkg)
          Text(label(item.pkg), style = MaterialTheme.typography.titleLarge)
        },
        onSave = { onChange(profile.copy(appRules = profile.appRules + (item.pkg to it))) },
        onRemove = { onChange(profile.copy(appRules = profile.appRules - item.pkg)) },
        onDismiss = { editing = null },
      )
      is Item.Category -> LimitSheet(
        key = item.field,
        initial = profile.categoryRules[item.category.id]?.rule ?: item.rule.rule,
        header = {
          CategoryIcon(item.category)
          Text(stringResource(item.category.title()), style = MaterialTheme.typography.titleLarge)
        },
        onSave = { r ->
          val except = profile.categoryRules[item.category.id]?.except ?: item.rule.except
          onChange(profile.copy(categoryRules = profile.categoryRules + (item.category.id to CategoryRule(r, except))))
        },
        onRemove = { onChange(profile.copy(categoryRules = profile.categoryRules - item.category.id)) },
        onDismiss = { editing = null },
      )
    }
  }
  picking?.let { (mode, focus) ->
    // A rule of the other kind can't be changed here: it shows, and its row edits it.
    val other = if (mode == PickMode.BLOCK) setOf(AppRule.Access.LIMITED)
    else setOf(AppRule.Access.BLOCKED, AppRule.Access.ALLOWED)
    val lockedCats = profile.categoryRules.filterValues { it.rule.access in other }.mapValues { it.value.rule.access }
    // Apps taken out while that waits: still in force, so shown checked with their countdown.
    val access = if (mode == PickMode.BLOCK) AppRule.Access.BLOCKED else AppRule.Access.LIMITED
    val stillIn = if (waiting == null) emptyMap() else pickable.map { it.packageName }
      .filter { waiting.ruleFor(it).access == access && profile.ruleFor(it).access != access }
      .mapNotNull { pkg ->
        val field = listOfNotNull(ruleField(profile.id, pkg), Categories.of(pkg)?.let { categoryField(profile.id, it) }, otherField)
          .firstOrNull(isPending)
        field?.let { lockedFor(it) }?.let { pkg to it }
      }.toMap()
    AppPicker(
      mode = mode,
      apps = pickable,
      initial = if (mode == PickMode.BLOCK) AppSelection.blocked(profile) else AppSelection.limited(profile),
      categoryOf = { pkg -> Categories.of(pkg)?.takeIf { it !in lockedCats } },
      members = members,
      // An app's own rule, or its category's: a YouTube blocked with Video shows Blocked when limiting.
      locked = pickable.mapNotNull { a ->
        val rule = profile.appRules[a.packageName] ?: profile.categoryFor(a.packageName)?.let { profile.categoryRules.getValue(it).rule }
        rule?.access?.takeIf { it in other }?.let { a.packageName to it }
      }.toMap(),
      lockedCategories = lockedCats,
      stillIn = stillIn,
      usageToday = usageToday,
      focus = focus,
      needsNext = { mode == PickMode.LIMIT && profile.limitsNew(it) },
      onDone = { sel ->
        picking = null
        when {
          mode == PickMode.BLOCK -> onChange(profile.withBlocked(sel))
          profile.limitsNew(sel) -> toLimit = sel
          else -> onChange(profile.withLimited(sel, AppRule.limited(DEFAULT_MINUTES, null)))
        }
      },
      onDismiss = { picking = null },
    )
  }
  toLimit?.let { sel ->
    LimitSheet(
      key = "new",
      initial = AppRule.limited(DEFAULT_MINUTES, null),
      header = { Text(stringResource(R.string.limit_sheet_title), style = MaterialTheme.typography.titleLarge) },
      description = stringResource(R.string.limit_sheet_desc),
      onSave = { onChange(profile.withLimited(sel, it)) },
      onDismiss = { toLimit = null },
    )
  }
  if (screenSheet) {
    ScreenTimeSheet(
      initial = profile.screenTimeMinutes,
      onSave = { onChange(profile.copy(screenTimeMinutes = it)) },
      onDismiss = { screenSheet = false },
    )
  }
}

/**
 * The profile's apps and categories with a rule, categories first, each by name. A rule whose
 * change waits is still in force: its row shows it, from [waiting], and "Changing to" the new one.
 */
private fun items(profile: Profile, waiting: Profile?, isPending: (String) -> Boolean, label: (String) -> String): List<Item> {
  val cats = profile.categoryRules + waiting?.categoryRules.orEmpty()
    .filter { (c, _) -> isPending(categoryField(profile.id, c)) }
  val apps = profile.appRules + waiting?.appRules.orEmpty()
    .filter { (pkg, _) -> isPending(ruleField(profile.id, pkg)) }
  return cats.mapNotNull { (id, r) -> AppCategory.of(id)?.let { Item.Category(it, r, categoryField(profile.id, id)) } }
    .sortedBy { it.category.ordinal } +
    apps.map { (pkg, r) -> Item.App(pkg, r, ruleField(profile.id, pkg)) }.sortedBy { label(it.pkg).lowercase() }
}

/** "WhatsApp, Maps, Phone +2". */
private fun names(list: List<String>, separator: String): String =
  list.take(NAMED_EXCEPTIONS).joinToString(separator) + if (list.size > NAMED_EXCEPTIONS) " +${list.size - NAMED_EXCEPTIONS}" else ""

private fun ruleField(profileId: String, pkg: String) = "p/$profileId/app/$pkg"

private fun categoryField(profileId: String, category: String) = "p/$profileId/cat/$category"

@Composable
private fun RuleRow(
  pkg: String,
  label: String,
  rule: AppRule,
  usage: ProfileUsage?,
  enabled: Boolean,
  onClick: () -> Unit,
) {
  val context = LocalContext.current
  Row(
    Modifier.fillMaxWidth()
      .clickable(enabled = enabled, onClick = onClick)
      .alpha(if (enabled) 1f else DISABLED_ALPHA)
      .padding(horizontal = 16.dp, vertical = 10.dp),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(16.dp),
  ) {
    AppIcon(pkg)
    Column(Modifier.weight(1f)) {
      Text(label, style = MaterialTheme.typography.bodyLarge)
      if (rule.access == AppRule.Access.LIMITED) {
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
}

/** A category: how many of its apps, the ones taken out, and for a limit how much its apps used together. */
@Composable
private fun CategoryRuleRow(
  profile: Profile,
  item: Item.Category,
  members: List<AppEntry>,
  usage: ProfileUsage?,
  enabled: Boolean,
  onClick: () -> Unit,
) {
  val context = LocalContext.current
  val id = item.category.id
  val size = pluralStringResource(R.plurals.summary_apps, members.size, members.size)
  val out = members.filter { it.packageName in item.rule.except }.map { it.label }
  val rule = item.rule.rule
  Row(
    Modifier.fillMaxWidth()
      .clickable(enabled = enabled, onClick = onClick)
      .alpha(if (enabled) 1f else DISABLED_ALPHA)
      .padding(horizontal = 16.dp, vertical = 10.dp),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(16.dp),
  ) {
    CategoryIcon(item.category)
    Column(Modifier.weight(1f)) {
      Text(stringResource(item.category.title()), style = MaterialTheme.typography.bodyLarge)
      Text(
        when {
          out.isNotEmpty() -> stringResource(R.string.category_all_but, size, names(out, stringResource(R.string.apps_list_separator)))
          rule.access == AppRule.Access.LIMITED && members.size > 1 -> stringResource(R.string.category_together, size)
          else -> size
        },
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
      if (rule.access == AppRule.Access.LIMITED) {
        // Only the apps that follow the category count toward its limits.
        val m = rule.minutes
        if (m != null) {
          val used = usage?.msByApp?.entries?.sumOf { (pkg, ms) -> if (profile.categoryFor(pkg) == id) ms else 0L }
          UsedLine(used = used, limitMs = m * MINUTE_MS)
        }
        rule.opens?.let { o ->
          val opened = usage?.opensByApp?.entries?.sumOf { (pkg, n) -> if (profile.categoryFor(pkg) == id) n else 0 }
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
private fun IconRow(
  icon: ImageVector,
  title: String,
  modifier: Modifier = Modifier,
  subtitle: String? = null,
  tint: Color = MaterialTheme.colorScheme.onSurfaceVariant,
  onClick: (() -> Unit)? = null,
  enabled: Boolean = true,
  below: (@Composable () -> Unit)? = null,
  trailing: (@Composable () -> Unit)? = null,
) {
  Row(
    modifier.fillMaxWidth()
      .then(if (onClick != null) Modifier.clickable(enabled = enabled, onClick = onClick) else Modifier)
      .alpha(if (enabled) 1f else DISABLED_ALPHA)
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

/** Time and opens a day. At least one of the two stays: removing the last one keeps its lowest value. */
@Composable
private fun LimitSteppers(rule: AppRule, onChange: (AppRule) -> Unit) {
  val context = LocalContext.current
  Stepper(
    title = stringResource(R.string.rule_minutes),
    value = rule.minutes,
    text = { Format.duration(context, it * MINUTE_MS) },
    onChange = { v -> onChange(rule.copy(minutes = v ?: if (rule.opens == null) 5 else null)) },
    step = 5,
    max = 24 * 60,
  )
  Stepper(
    title = stringResource(R.string.rule_opens),
    value = rule.opens,
    text = { it.toString() },
    onChange = { v -> onChange(rule.copy(opens = v ?: if (rule.minutes == null) 1 else null)) },
    step = 1,
    max = 999,
  )
}

/**
 * A daily limit: for the apps and categories just picked, or one already limited (then with
 * Remove). Save keeps it; closing the sheet any other way drops the edit.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun LimitSheet(
  key: String,
  initial: AppRule,
  header: @Composable () -> Unit,
  onSave: (AppRule) -> Unit,
  onDismiss: () -> Unit,
  description: String? = null,
  onRemove: (() -> Unit)? = null,
) {
  var rule by remember(key) { mutableStateOf(initial) }
  ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
    Column(Modifier.padding(horizontal = 20.dp).padding(bottom = 16.dp).navigationBarsPadding()) {
      Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) { header() }
      if (description != null) {
        Text(description, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
      }
      Spacer(Modifier.height(12.dp))
      LimitSteppers(rule) { rule = it }
      Button(
        onClick = {
          if (rule != initial || onRemove == null) onSave(rule)
          onDismiss()
        },
        modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
      ) { Text(stringResource(R.string.save)) }
      if (onRemove != null) {
        TextButton(
          onClick = {
            onRemove()
            onDismiss()
          },
          modifier = Modifier.fillMaxWidth(),
        ) { Text(stringResource(R.string.rule_remove), color = MaterialTheme.colorScheme.error) }
      }
    }
  }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ScreenTimeSheet(initial: Int?, onSave: (Int?) -> Unit, onDismiss: () -> Unit) {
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
        onChange = { v -> minutes = if (minutes == null && v != null) DEFAULT_SCREEN_TIME else v },
        step = 15,
        max = 24 * 60,
      )
      Button(onClick = save, modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) {
        Text(stringResource(R.string.save))
      }
    }
  }
}
