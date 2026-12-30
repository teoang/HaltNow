package io.github.teoang.haltnow.ui.profile

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import io.github.teoang.haltnow.ui.components.CollapsibleHeader
import android.content.Context
import androidx.annotation.StringRes
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSerializable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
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
import io.github.teoang.haltnow.core.DEFAULT_FIXED_STAY_MINUTES
import io.github.teoang.haltnow.core.FieldKeys
import io.github.teoang.haltnow.core.LONGER_PAUSE_SECONDS
import io.github.teoang.haltnow.core.LimitAmount
import io.github.teoang.haltnow.core.LimitOption
import io.github.teoang.haltnow.core.MAX_PAUSE_SECONDS
import io.github.teoang.haltnow.core.MAX_STAY_MINUTES
import io.github.teoang.haltnow.core.MIN_PAUSE_SECONDS
import io.github.teoang.haltnow.core.Openings
import io.github.teoang.haltnow.core.Permission
import io.github.teoang.haltnow.core.Profile
import io.github.teoang.haltnow.core.ProfileOption
import io.github.teoang.haltnow.core.ProfileUsage
import io.github.teoang.haltnow.core.get
import io.github.teoang.haltnow.core.with
import io.github.teoang.haltnow.data.AppEntry
import io.github.teoang.haltnow.guard.NotificationGuard
import io.github.teoang.haltnow.guard.PermissionCheck
import io.github.teoang.haltnow.ui.components.AddRow
import io.github.teoang.haltnow.ui.components.AppIcon
import io.github.teoang.haltnow.ui.components.AppIcons
import io.github.teoang.haltnow.ui.components.ChangeText
import io.github.teoang.haltnow.ui.components.Chevron
import io.github.teoang.haltnow.ui.components.Format
import io.github.teoang.haltnow.ui.components.Group
import io.github.teoang.haltnow.ui.components.GroupStatus
import io.github.teoang.haltnow.ui.components.HaltSheet
import io.github.teoang.haltnow.ui.components.LeadIcon
import io.github.teoang.haltnow.ui.components.ProgressLine
import io.github.teoang.haltnow.ui.components.SectionHeader
import io.github.teoang.haltnow.ui.components.Segments
import io.github.teoang.haltnow.ui.components.StepButton
import io.github.teoang.haltnow.ui.components.SwitchSettingRow
import io.github.teoang.haltnow.ui.components.segmentTick
import io.github.teoang.haltnow.ui.components.stepTick
import io.github.teoang.haltnow.ui.home.MissingPermissionsCard
import io.github.teoang.haltnow.ui.settings.excludedScreenTimeSubtitle
import io.github.teoang.haltnow.ui.theme.IconTone
import io.github.teoang.haltnow.ui.theme.LocalHaltColors
import kotlinx.coroutines.delay
import kotlinx.serialization.Serializable

private const val MINUTE_MS = 60_000L
private const val DEFAULT_MINUTES = 30
private const val DEFAULT_OPENS = 5
private const val DEFAULT_SCREEN_TIME = 120
private const val DEFAULT_PAUSE_SECONDS = 10
private const val DEFAULT_BREAK_MINUTES = 60
private const val BREAK_STEP_MINUTES = 5

/** The names [ClosedSections] keeps the page's sections by. */
private const val BLOCKED = "blocked"
private const val LIMITED = "limited"
private const val MAX_BREAK_MINUTES = Openings.UNTIL_TOMORROW - BREAK_STEP_MINUTES

/** An app or a category with a rule in the profile, as a row of the editor. */
/** The picker open, on [focus] if given (a package, or `cat/<id>`). */
@Serializable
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
 * A profile's apps, in sections by what happens to them: Blocked (with apps installed later and
 * what else happens to blocked apps), Limited, and the screen time of all apps together. Apps and categories are added with a full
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
  hasNotificationAccess: (Context) -> Boolean = NotificationGuard::isGranted,
  /** "Locked for 58 s" for a field whose change waits, else null. */
  lockedFor: @Composable (field: String) -> String? = { null },
  highlightReason: BlockReason.Kind? = null,
  onHighlightConsumed: () -> Unit = {},
  excludedFromScreenTime: Set<String> = emptySet(),
  excludedStatus: @Composable () -> Unit = {},
  onEditExcluded: (() -> Unit)? = null,
) {
  val context = LocalContext.current
  // Limits count only with Usage access: shown missing here as on Home, like location for places.
  var usageAccess by remember { mutableStateOf(hasUsageAccess(context)) }
  var notificationAccess by remember { mutableStateOf(hasNotificationAccess(context)) }
  LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
    usageAccess = hasUsageAccess(context)
    notificationAccess = hasNotificationAccess(context)
  }
  val pickable = remember(apps, alwaysAllowed) { apps.filter { it.packageName !in alwaysAllowed } }
  val always = remember(apps, alwaysAllowed) { apps.filter { it.packageName in alwaysAllowed } }
  val labels = remember(apps) { apps.associate { it.packageName to it.label } }
  fun label(pkg: String) = labels[pkg] ?: pkg
  val members = remember(pickable) {
    val byId = pickable.groupBy { Categories.of(it.packageName) }
    AppCategory.entries.mapNotNull { c -> byId[c.id]?.let { c to it } }.toMap()
  }
  val items = remember(profile, waiting, apps) { items(profile, waiting, isPending, ::label) }
  var editingField by rememberSaveable { mutableStateOf<String?>(null) }
  val editing = editingField?.let { f -> items.find { it.field == f } }
  var picking by rememberSerializable { mutableStateOf<Pick?>(null) }
  // Apps and categories picked to limit, waiting for their amount.
  var toLimit by rememberSerializable { mutableStateOf<AppSelection?>(null) }
  // The limited category one of whose apps is about to get its own limit, then that app.
  var limitingIn by rememberSaveable { mutableStateOf<AppCategory?>(null) }
  var limitingApp by rememberSaveable { mutableStateOf<String?>(null) }
  var screenSheet by rememberSaveable { mutableStateOf(false) }
  val newAppsField = FieldKeys.option(profile.id, ProfileOption.BLOCK_NEW_APPS)
  val otherField = FieldKeys.otherApps(profile.id)
  val screenField = FieldKeys.screenTime(profile.id)
  // As in force: going back to allowed waits, under the All apps row.
  val allBlocked = (waiting ?: profile).otherApps == AppAccess.BLOCKED
  // Apps let through while other apps are allowed anyway: kept from older versions, or
  // taken out of a category by their own rule.
  val allowed = if (allBlocked) emptyList() else items.filter { it.access == AppRule.Access.ALLOWED }
  val closed = remember { ClosedSections(context, "apps_page") }
  val listState = rememberLazyListState()
  val highlight = remember { Animatable(0f) }
  val hasInnerHighlight = when (highlightReason) {
    BlockReason.Kind.NOT_IN_ALLOWED_APPS -> allBlocked
    BlockReason.Kind.LIMIT_APP_TIME,
    BlockReason.Kind.LIMIT_APP_OPENS,
    BlockReason.Kind.BREAK,
    BlockReason.Kind.LIMIT_TOTAL_TIME,
      -> true
    else -> false
  }
  LaunchedEffect(highlightReason) {
    // What the page was opened for is in sight.
    when (highlightReason) {
      null -> return@LaunchedEffect
      BlockReason.Kind.LISTED_APP, BlockReason.Kind.NOT_IN_ALLOWED_APPS -> closed.open(BLOCKED)
      BlockReason.Kind.LIMIT_APP_TIME, BlockReason.Kind.LIMIT_APP_OPENS, BlockReason.Kind.BREAK -> closed.open(LIMITED)
      else -> Unit
    }
    if (!hasInnerHighlight) {
      onHighlightConsumed()
      return@LaunchedEffect
    }
    delay(250)
    val targetIndex = when (highlightReason) {
      BlockReason.Kind.NOT_IN_ALLOWED_APPS -> 0
      BlockReason.Kind.LIMIT_APP_TIME, BlockReason.Kind.LIMIT_APP_OPENS, BlockReason.Kind.BREAK -> 1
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
  fun itemRow(item: Item, modifier: Modifier = Modifier) {
    // A limit is changed on its own; anything else opens the picker on the row, to uncheck it
    // (or the apps of a category one by one). The X button removes the rule straight from the list.
    val open = {
      if (item.access == AppRule.Access.LIMITED) editingField = item.field
      else picking = Pick(PickMode.BLOCK, if (item is Item.Category) "cat/${item.category.id}" else (item as Item.App).pkg)
    }
    val canRemove = !isPending(item.field)
    val remove = {
      when (item) {
        is Item.App -> onChange(profile.copy(appRules = profile.appRules - item.pkg))
        is Item.Category -> onChange(profile.copy(categoryRules = profile.categoryRules - item.category.id))
      }
    }
    when (item) {
      is Item.App -> RuleRow(item.pkg, label(item.pkg), item.rule, usage, open, remove, canRemove, modifier)
      is Item.Category -> CategoryRuleRow(waiting?.takeIf { item.category.id in it.categoryRules } ?: profile, item, members[item.category].orEmpty(), usage, open, remove, canRemove, modifier)
    }
    GroupStatus {
      ruleFields(item.field).forEach { key(it) { status(it) } }
      if (item is Item.Category) waitingApps(profile, waiting, item.category.id, isPending).forEach { key(it) { status(it) } }
    }
  }

  /** What else happens to the blocked apps. */
  @Composable
  fun blockedOption(o: ProfileOption, icon: Int, description: Int) {
    val field = FieldKeys.option(profile.id, o)
    SwitchSettingRow(
      title = ChangeText.optionTitle(context, o),
      subtitle = stringResource(description),
      checked = profile.options.get(o),
      onCheckedChange = { onChange(profile.copy(options = profile.options.with(o, it))) },
      icon = icon,
      enabled = !isPending(field),
    )
    GroupStatus { status(field) }
  }

  @Composable
  fun addRow(mode: PickMode, modifier: Modifier = Modifier) = AddRow(stringResource(R.string.apps_add_more), modifier) { picking = Pick(mode) }

  LazyColumn(state = listState, contentPadding = contentPadding) {
    // One item with the first section: an empty header would be a first item of no height, and
    // the list would stay on the next one when the card appears above it.
    item {
      Column(Modifier.padding(horizontal = 16.dp)) { header() }
      val missing = listOfNotNull(
        Permission.NOTIFICATION_ACCESS.takeIf {
          (profile.limitsNeedNotificationAccess || profile.options.hideNotifications || profile.options.pausePlayback) && !notificationAccess
        },
        Permission.USAGE_ACCESS.takeIf { profile.hasLimits() && !usageAccess },
      )
      if (missing.isNotEmpty()) {
        MissingPermissionsCard(
          missing = missing,
          modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
        )
      }
      // What's blocked now, like the rows: a change that waits isn't in force yet.
      val blockedCount = pickable.count { (waiting ?: profile).ruleFor(it.packageName).access == AppRule.Access.BLOCKED }
      FoldingSection(
        if (allBlocked || blockedCount == 0) stringResource(R.string.apps_blocked)
        else pluralStringResource(R.plurals.apps_blocked_count, blockedCount, blockedCount),
        closed,
        BLOCKED,
      ) {
        Group {
          if (allBlocked) {
            // Blocking all apps is one rule: the exceptions are what isn't blocked.
            // An app or category whose change waits isn't an exception yet: its own row below says so.
            val waitingItems = items.filter { isPending(it.field) || (it is Item.Category && waitingApps(profile, waiting, it.category.id, isPending).isNotEmpty()) }
            val except = items.filter { it.access == AppRule.Access.ALLOWED && it !in waitingItems }.map {
              when (it) {
                is Item.App -> label(it.pkg)
                is Item.Category -> stringResource(it.category.title())
              }
            }
            IconRow(
              icon = AppIcons.Apps,
              title = stringResource(R.string.apps_all),
              subtitle = if (except.isEmpty()) stringResource(R.string.apps_all_no_except)
              else stringResource(R.string.apps_all_except, Format.list(LocalContext.current, except)),
              onClick = { picking = Pick(PickMode.BLOCK) },
              modifier = if (highlightReason == BlockReason.Kind.NOT_IN_ALLOWED_APPS) {
                Modifier.background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = highlight.value))
              } else {
                Modifier
              },
            )
            GroupStatus { status(otherField) }
            waitingItems.forEach { itemRow(it) }
            AddRow(stringResource(R.string.edit), icon = AppIcons.Edit) { picking = Pick(PickMode.BLOCK) }
          } else {
            items.filter { it.access == AppRule.Access.BLOCKED }.forEach { itemRow(it) }
            addRow(PickMode.BLOCK)
          }
        }
        Spacer(Modifier.height(12.dp))
        Group {
          // All apps are blocked whatever this says: it shows so, and goes back to its own state after.
          SwitchSettingRow(
            title = stringResource(R.string.option_block_new_apps),
            subtitle = stringResource(if (allBlocked) R.string.option_block_new_apps_all else R.string.option_block_new_apps_desc),
            checked = allBlocked || profile.options.blockNewApps,
            onCheckedChange = { onChange(profile.copy(options = profile.options.with(ProfileOption.BLOCK_NEW_APPS, it))) },
            icon = AppIcons.Download,
            enabled = !allBlocked && !isPending(newAppsField),
          )
          GroupStatus { status(newAppsField) }
          blockedOption(ProfileOption.HIDE_NOTIFICATIONS, AppIcons.NotificationsOff, R.string.option_hide_notifications_desc)
          blockedOption(ProfileOption.PAUSE_PLAYBACK, AppIcons.Pause, R.string.option_pause_playback_desc)
        }
      }
    }
    item {
      val highlightLimited = highlightReason == BlockReason.Kind.LIMIT_APP_TIME || highlightReason == BlockReason.Kind.LIMIT_APP_OPENS || highlightReason == BlockReason.Kind.BREAK
      val limitedCount = pickable.count { (waiting ?: profile).ruleFor(it.packageName).access == AppRule.Access.LIMITED }
      FoldingSection(
        if (limitedCount == 0) stringResource(R.string.apps_limited)
        else pluralStringResource(R.plurals.apps_limited_count, limitedCount, limitedCount),
        closed,
        LIMITED,
      ) {
        Group {
          val mark = if (highlightLimited) {
            Modifier.background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = highlight.value))
          } else {
            Modifier
          }
          items.filter { it.access == AppRule.Access.LIMITED }.forEach { itemRow(it, mark) }
          addRow(PickMode.LIMIT, mark)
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
        val total = (waiting ?: profile).screenTimeMinutes
        IconRow(
          icon = AppIcons.HourglassTop,
          tone = LocalHaltColors.current.icons.other,
          title = stringResource(R.string.screen_time_row),
          subtitle = if (total == null) stringResource(R.string.screen_time_none) else null,
          onClick = { screenSheet = true },
          below = if (total != null) ({ UsedLine(used = usage?.totalMs, limitMs = total * MINUTE_MS) }) else null,
          modifier = if (highlightReason == BlockReason.Kind.LIMIT_TOTAL_TIME) {
            Modifier.background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = highlight.value))
          } else {
            Modifier
          },
        )
        GroupStatus { status(screenField) }
        if (onEditExcluded != null) {
          IconRow(
            icon = AppIcons.DoNotDisturbOn,
            tone = LocalHaltColors.current.icons.soft,
            title = stringResource(R.string.setting_screen_time_excluded),
            subtitle = excludedScreenTimeSubtitle(context, excludedFromScreenTime, ::label),
            onClick = onEditExcluded,
          )
          GroupStatus { excludedStatus() }
        }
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
    val current = when (item) {
      is Item.App -> profile.appRules[item.pkg]?.takeIf { it.access == AppRule.Access.LIMITED }
      is Item.Category -> profile.categoryRules[item.category.id]?.rule?.takeIf { it.access == AppRule.Access.LIMITED }
    }
    val inForce = when (item) {
      is Item.App -> waiting?.appRules?.get(item.pkg)?.takeIf { it.access == AppRule.Access.LIMITED }
      is Item.Category -> waiting?.categoryRules?.get(item.category.id)?.rule?.takeIf { it.access == AppRule.Access.LIMITED }
    } ?: current
    if (inForce == null) {
      LaunchedEffect(item.field) { editingField = null }
      return@let
    }
    when (item) {
      is Item.App -> LimitSheet(
        key = item.field,
        initial = current ?: inForce,
        inForce = inForce,
        ruleField = item.field,
        isPending = isPending,
        status = status,
        title = label(item.pkg),
        description = sharedLimitText(profile, item.pkg),
        lead = { AppIcon(item.pkg) },
        onSave = { onChange(profile.copy(appRules = profile.appRules + (item.pkg to it))) },
        onRemove = { onChange(profile.copy(appRules = profile.appRules - item.pkg)) },
        onDismiss = { editingField = null },
      )
      is Item.Category -> LimitSheet(
        key = item.field,
        initial = current ?: inForce,
        inForce = inForce,
        ruleField = item.field,
        isPending = isPending,
        status = status,
        title = stringResource(item.category.title()),
        lead = { CategoryIcon(item.category) },
        onSave = { r ->
          val except = profile.categoryRules[item.category.id]?.except ?: item.rule.except
          onChange(profile.copy(categoryRules = profile.categoryRules + (item.category.id to CategoryRule(r, except))))
        },
        onRemove = { onChange(profile.copy(categoryRules = profile.categoryRules - item.category.id)) },
        onDismiss = { editingField = null },
        onLimitApp = if (members[item.category].orEmpty().any { profile.sharesLimits(it.packageName) }) {
          {
            editingField = null
            limitingIn = item.category
          }
        } else {
          null
        },
      )
    }
  }
  limitingIn?.let { category ->
    HaltSheet(
      title = stringResource(R.string.limit_one_app),
      subtitle = stringResource(R.string.limit_one_app_desc, stringResource(category.title())),
      lead = { CategoryIcon(category) },
      onDismiss = { limitingIn = null },
      contentPadding = 0.dp,
    ) {
      Group {
        members[category].orEmpty().filter { profile.sharesLimits(it.packageName) }.forEach { app ->
          AppRow(app) {
            limitingIn = null
            limitingApp = app.packageName
          }
        }
      }
    }
  }
  limitingApp?.let { pkg ->
    LimitSheet(
      key = "own/$pkg",
      initial = AppRule.limited(null, null),
      title = label(pkg),
      description = sharedLimitText(profile, pkg),
      lead = { AppIcon(pkg) },
      onSave = { onChange(profile.copy(appRules = profile.appRules + (pkg to it))) },
      onDismiss = { limitingApp = null },
    )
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
        val cat = Categories.of(pkg)
        val field = listOfNotNull(
          ruleField(profile.id, pkg),
          cat?.let { FieldKeys.categoryApp(profile.id, it, pkg) },
          cat?.let { categoryField(profile.id, it) },
          otherField,
        )
          .firstOrNull(isPending)
        field?.let { lockedFor(it) }?.let { pkg to it }
      }.toMap()
    AppPicker(
      mode = mode,
      apps = pickable,
      alwaysAvailable = always,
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
      initial = AppRule.limited(null, null),
      title = stringResource(R.string.limit_sheet_title),
      description = stringResource(R.string.limit_sheet_desc),
      onSave = { onChange(profile.withLimited(sel, it)) },
      onDismiss = { toLimit = null },
    )
  }
  if (screenSheet) {
    ScreenTimeSheet(
      initial = (waiting ?: profile).screenTimeMinutes,
      locked = isPending(screenField),
      status = { status(screenField) },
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
  // Unblocking all apps drops the exceptions with it: until then they are still in force.
  val unblocksAll = waiting?.otherApps == AppAccess.BLOCKED && profile.otherApps == AppAccess.ALLOWED
  fun stillExcepted(r: AppRule) = unblocksAll && r.access == AppRule.Access.ALLOWED
  val cats = profile.categoryRules + waiting?.categoryRules.orEmpty()
    .filter { (c, r) -> ruleFields(categoryField(profile.id, c)).any(isPending) || waitingApps(profile, waiting, c, isPending).isNotEmpty() || stillExcepted(r.rule) }
  val apps = profile.appRules + waiting?.appRules.orEmpty()
    .filter { (pkg, r) -> ruleFields(ruleField(profile.id, pkg)).any(isPending) || stillExcepted(r) }
  return cats.mapNotNull { (id, r) -> AppCategory.of(id)?.let { Item.Category(it, r, categoryField(profile.id, id)) } }
    .sortedBy { it.category.ordinal } +
    apps.map { (pkg, r) -> Item.App(pkg, r, ruleField(profile.id, pkg)) }.sortedBy { label(it.pkg).lowercase() }
}

/** The fields of the apps waiting to go in or out of a category's rule, or to stop using up its limits. */
private fun waitingApps(profile: Profile, waiting: Profile?, category: String, isPending: (String) -> Boolean): List<String> =
  ((profile.categoryRules[category]?.except.orEmpty() + waiting?.categoryRules?.get(category)?.except.orEmpty())
    .map { FieldKeys.categoryApp(profile.id, category, it) } +
    waiting?.categoryRules?.get(category)?.stillCounted.orEmpty().map { FieldKeys.categoryUse(profile.id, category, it) })
    .filter(isPending)

/** Whether [pkg] has no limit but the one it shares with its category. */
private fun Profile.sharesLimits(pkg: String) = pkg !in appRules && categoryFor(pkg) != null && countsToward(pkg) != null

/** For an app that also shares its category's limits. */
@Composable
private fun sharedLimitText(profile: Profile, pkg: String): String? =
  profile.countsToward(pkg)?.let(AppCategory::of)?.let { stringResource(R.string.limit_shared_too, stringResource(it.title())) }

/** A rule's own field and the ones of its limits, which wait on their own. */
private fun ruleFields(field: String) =
  listOf(field, FieldKeys.stay(field)) + LimitAmount.entries.map { FieldKeys.limit(field, it) } + LimitOption.entries.map { FieldKeys.limitOption(field, it) }

private fun ruleField(profileId: String, pkg: String) = FieldKeys.appRule(profileId, pkg)

private fun categoryField(profileId: String, category: String) = FieldKeys.categoryRule(profileId, category)

/** A section under a header that opens and closes it, like the apps of App sections. */
@Composable
private fun FoldingSection(title: String, closed: ClosedSections, name: String, content: @Composable ColumnScope.() -> Unit) {
  val isOpen = name !in closed.names
  CollapsibleHeader(title, isOpen, onToggle = { closed.set(name, isOpen) })
  AnimatedVisibility(isOpen, enter = expandVertically() + fadeIn(), exit = shrinkVertically() + fadeOut()) { Column(content = content) }
}

@Composable
private fun AppRow(app: AppEntry, onClick: () -> Unit) {
  Row(
    Modifier.fillMaxWidth().clickable(onClick = onClick).heightIn(min = 64.dp).padding(horizontal = 14.dp, vertical = 11.dp),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(14.dp),
  ) {
    AppIcon(app.packageName, 42.dp)
    Text(app.label, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
    Chevron()
  }
}

@Composable
private fun RuleRow(
  pkg: String,
  label: String,
  rule: AppRule,
  usage: ProfileUsage?,
  onClick: () -> Unit,
  onRemove: () -> Unit,
  canRemove: Boolean,
  modifier: Modifier = Modifier,
) {
  Row(
    modifier.fillMaxWidth()
      .clickable(onClick = onClick)
      .heightIn(min = 64.dp)
      .padding(start = 14.dp, end = 6.dp, top = 11.dp, bottom = 11.dp),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(14.dp),
  ) {
    AppIcon(pkg, 42.dp)
    Column(Modifier.weight(1f)) {
      Text(label, style = MaterialTheme.typography.titleMedium)
      if (rule.access == AppRule.Access.LIMITED) {
        val m = rule.minutes
        if (m != null) UsedLine(used = usage?.msByApp?.get(pkg), limitMs = m * MINUTE_MS)
        rule.opens?.let { o ->
          val opened = usage?.opensByApp?.get(pkg)
          OpensLine(opened, o, second = m != null)
        }
        OptionLines(rule)
      }
    }
    IconButton(onClick = onRemove, enabled = canRemove) {
      Icon(painterResource(AppIcons.Close), stringResource(R.string.rule_remove_one, label))
    }
  }
}

/**
 * A category: how many of its apps, the ones taken out, and for a limit how much its apps used
 * together, by the rules [inForce]: an app whose leaving waits still counts.
 */
@Composable
private fun CategoryRuleRow(
  inForce: Profile,
  item: Item.Category,
  members: List<AppEntry>,
  usage: ProfileUsage?,
  onClick: () -> Unit,
  onRemove: () -> Unit,
  canRemove: Boolean,
  modifier: Modifier = Modifier,
) {
  val id = item.category.id
  val title = stringResource(item.category.title())
  val size = pluralStringResource(R.plurals.summary_apps, members.size, members.size)
  val out = members.filter { it.packageName in item.rule.except }.map { it.label }
  val rule = item.rule.rule
  Row(
    modifier.fillMaxWidth()
      .clickable(onClick = onClick)
      .heightIn(min = 64.dp)
      .padding(start = 14.dp, end = 6.dp, top = 11.dp, bottom = 11.dp),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(14.dp),
  ) {
    CategoryIcon(item.category)
    Column(Modifier.weight(1f)) {
      Text(title, style = MaterialTheme.typography.titleMedium)
      Text(
        when {
          out.isNotEmpty() -> stringResource(R.string.category_all_but, size, Format.list(LocalContext.current, out))
          rule.access == AppRule.Access.LIMITED && members.size > 1 -> stringResource(R.string.category_together, size)
          else -> size
        },
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
      if (rule.access == AppRule.Access.LIMITED) {
        val m = rule.minutes
        if (m != null) {
          UsedLine(used = usage?.let { it.msByCategory[id] ?: 0L }, limitMs = m * MINUTE_MS)
        }
        rule.opens?.let { o ->
          val opened = usage?.opensByApp?.entries?.sumOf { (pkg, n) -> if (inForce.countsToward(pkg) == id) n else 0 }
          OpensLine(opened, o, second = m != null)
        }
        OptionLines(rule)
      }
    }
    IconButton(onClick = onRemove, enabled = canRemove) {
      Icon(painterResource(AppIcons.Close), stringResource(R.string.rule_remove_one, title))
    }
  }
}

/** What a limit has besides its daily amounts, one line each. */
@Composable
private fun OptionLines(rule: AppRule) {
  val context = LocalContext.current
  val lines = buildList {
    rule.pauseSeconds?.let {
      add(
        AppIcons.HourglassTop to
          if (rule.longerPause && it < MAX_PAUSE_SECONDS) stringResource(R.string.limit_line_pause_longer, it, LONGER_PAUSE_SECONDS, MAX_PAUSE_SECONDS)
          else stringResource(R.string.limit_line_pause, it),
      )
    }
    rule.breakMinutes?.let {
      val stay = rule.fixedStayMinutes?.let { m -> Format.duration(context, m * MINUTE_MS) }
      val tomorrow = it >= Openings.UNTIL_TOMORROW
      val block = Format.duration(context, it * MINUTE_MS)
      add(
        AppIcons.Timer to when {
          stay != null && tomorrow -> stringResource(R.string.limit_line_fixed_tomorrow, stay)
          stay != null -> stringResource(R.string.limit_use_fixed_on, stay, block)
          tomorrow -> stringResource(R.string.limit_line_ask_tomorrow)
          else -> stringResource(R.string.limit_line_ask, block)
        },
      )
    }
    if (rule.grayscale) add(AppIcons.Palette to stringResource(R.string.limit_grayscale_desc))
    if (LimitOption.COUNT_PLAYBACK.isOn(rule)) add(AppIcons.Headphones to stringResource(R.string.limit_playback_desc))
  }
  if (lines.isEmpty()) return
  val daily = rule.minutes != null || rule.opens != null
  Column(Modifier.padding(top = if (daily) 14.dp else 5.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
    lines.forEach { (icon, text) ->
      Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Icon(painterResource(icon), null, Modifier.padding(top = 1.dp).size(18.dp), tint = MaterialTheme.colorScheme.primary)
        Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
      }
    }
  }
}

/** A progress bar and "2 of 5 opens today", like [UsedLine]; [second] when it's below the bar of the time. */
@Composable
private fun OpensLine(opened: Int?, limit: Int, second: Boolean) {
  if (opened != null) {
    ProgressLine(Modifier.padding(top = if (second) 12.dp else 7.dp, bottom = 5.dp)) {
      if (limit == 0) 1f else opened.coerceAtMost(limit).toFloat() / limit
    }
  }
  Text(
    if (opened != null) pluralStringResource(R.plurals.apps_opens_used, limit, opened.coerceAtMost(limit), limit)
    else pluralStringResource(R.plurals.limit_opens_value, limit, limit),
    style = MaterialTheme.typography.bodySmall,
    color = MaterialTheme.colorScheme.onSurfaceVariant,
  )
}

/** A progress bar and "12 m of 30 m today"; just "30 m a day" when usage isn't known. */
@Composable
private fun UsedLine(used: Long?, limitMs: Long) {
  val context = LocalContext.current
  if (used == null) {
    Text(
      stringResource(R.string.limit_minutes_value, Format.duration(context, limitMs)),
      style = MaterialTheme.typography.bodySmall,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    return
  }
  val shown = used.coerceAtMost(limitMs)
  ProgressLine(Modifier.padding(top = 7.dp, bottom = 5.dp)) { if (limitMs == 0L) 1f else shown.toFloat() / limitMs }
  Text(
    stringResource(
      R.string.apps_minutes_used,
      if (shown < MINUTE_MS) stringResource(R.string.apps_less_than_minute) else Format.duration(context, shown),
      Format.duration(context, limitMs),
    ),
    style = MaterialTheme.typography.bodySmall,
    color = MaterialTheme.colorScheme.onSurfaceVariant,
  )
}

@Composable
private fun IconRow(
  icon: Int,
  title: String,
  modifier: Modifier = Modifier,
  subtitle: String? = null,
  tone: IconTone = LocalHaltColors.current.icons.soft,
  onClick: (() -> Unit)? = null,
  below: (@Composable () -> Unit)? = null,
  trailing: (@Composable () -> Unit)? = null,
) {
  Row(
    modifier.fillMaxWidth()
      .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
      .heightIn(min = 64.dp)
      .padding(horizontal = 14.dp, vertical = 11.dp),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(14.dp),
  ) {
    LeadIcon(icon, tone = tone)
    Column(Modifier.weight(1f)) {
      Text(
        title,
        style = MaterialTheme.typography.titleMedium,
        color = MaterialTheme.colorScheme.onSurface,
      )
      if (subtitle != null) {
        Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
      }
      below?.invoke()
    }
    if (trailing != null) trailing() else if (onClick != null) Chevron()
  }
}

/** "−  30 m  +": steps through values, the lowest being "No limit" (null). */
@Composable
private fun Stepper(
  title: String,
  value: Int?,
  text: (Int) -> String,
  onChange: (Int?) -> Unit,
  step: Int,
  max: Int,
  enabled: Boolean = true,
) = StepRow(
  title = title,
  text = value?.let(text) ?: stringResource(R.string.rule_no_limit),
  onLess = value?.takeIf { enabled }?.let { v -> { onChange((v - step).takeIf { it > 0 }) } },
  onMore = { onChange(((value ?: 0) + step).coerceAtMost(max)) }.takeIf { enabled && (value ?: 0) < max },
  modifier = Modifier.padding(vertical = 2.dp).background(LocalHaltColors.current.field, MaterialTheme.shapes.large),
)

/** A value between two buttons; one that is null is off. */
@Composable
private fun StepRow(title: String, text: String, onLess: (() -> Unit)?, onMore: (() -> Unit)?, modifier: Modifier = Modifier) {
  val tick = stepTick()
  Row(
    modifier.fillMaxWidth().padding(start = 14.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Text(title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
    StepButton(AppIcons.Remove, stringResource(R.string.decrease), enabled = onLess != null) { onLess?.let { tick(); it() } }
    Text(
      text,
      style = MaterialTheme.typography.titleMedium,
      textAlign = TextAlign.Center,
      modifier = Modifier.width(92.dp),
    )
    StepButton(AppIcons.Add, stringResource(R.string.increase), enabled = onMore != null) { onMore?.let { tick(); it() } }
  }
}

/** What a limited app or category can have, each on its own. */
@Composable
private fun LimitOptions(
  rule: AppRule,
  onChange: (AppRule) -> Unit,
  inForce: AppRule = rule,
  ruleField: String? = null,
  isPending: (String) -> Boolean = { false },
  status: StatusSlot = NoStatus,
) {
  val context = LocalContext.current
  val ruleLocked = ruleField != null && isPending(ruleField)
  fun amountField(a: LimitAmount) = ruleField?.let { FieldKeys.limit(it, a) }
  fun locked(a: LimitAmount) = ruleLocked || amountField(a)?.let(isPending) == true
  val stayField = ruleField?.let(FieldKeys::stay)
  val stayPending = stayField?.let(isPending) == true

  fun optionField(o: LimitOption) = ruleField?.let { FieldKeys.limitOption(it, o) }
  @Composable
  fun optionRow(o: LimitOption, description: String, blocked: Boolean = false) {
    val field = optionField(o)
    val waits = field?.let(isPending) == true
    val isLocked = ruleLocked || blocked || waits
    SwitchSettingRow(
      title = stringResource(ChangeText.limitOptionTitle(o)),
      subtitle = description,
      checked = o.of(if (isLocked) inForce else rule),
      onCheckedChange = { onChange(o.set(rule, it)) },
      enabled = !isLocked,
    )
    if (waits && !ruleLocked) GroupStatus { status(field) }
  }

  LimitSection(R.string.limit_section_daily)
  val minutesField = amountField(LimitAmount.MINUTES)
  val minutesLocked = locked(LimitAmount.MINUTES)
  LimitOption(
    title = R.string.rule_minutes,
    description = { m ->
      if (m == null) stringResource(R.string.rule_minutes_desc) else stringResource(R.string.rule_minutes_on, Format.duration(context, m * MINUTE_MS))
    },
    value = if (minutesLocked) inForce.minutes else rule.minutes,
    default = DEFAULT_MINUTES,
    onChange = { onChange(rule.copy(minutes = it)) },
    enabled = !minutesLocked,
    status = { if (!ruleLocked && minutesField != null) status(minutesField) },
  ) { minutes, set ->
    AmountRow(R.string.limit_at_most, Format.duration(context, minutes * MINUTE_MS), minutes, step = 5, max = 24 * 60, set, enabled = !minutesLocked)
  }

  val opensField = amountField(LimitAmount.OPENS)
  val opensLocked = locked(LimitAmount.OPENS)
  LimitOption(
    title = R.string.rule_opens,
    description = { n -> if (n == null) stringResource(R.string.rule_opens_desc) else pluralStringResource(R.plurals.rule_opens_on, n, n) },
    value = if (opensLocked) inForce.opens else rule.opens,
    default = DEFAULT_OPENS,
    onChange = { onChange(rule.copy(opens = it)) },
    enabled = !opensLocked,
    status = { if (!ruleLocked && opensField != null) status(opensField) },
  ) { opens, set ->
    AmountRow(R.string.limit_at_most, opens.toString(), opens, step = 1, max = 999, set, enabled = !opensLocked)
  }

  LimitSection(R.string.limit_section_use)
  val pauseField = amountField(LimitAmount.PAUSE)
  val pauseLocked = locked(LimitAmount.PAUSE)
  LimitOption(
    title = R.string.limit_pause,
    description = { n -> if (n == null) stringResource(R.string.limit_pause_desc) else stringResource(R.string.limit_line_pause, n) },
    value = if (pauseLocked) inForce.pauseSeconds else rule.pauseSeconds,
    default = DEFAULT_PAUSE_SECONDS,
    onChange = { onChange(rule.copy(pauseSeconds = it)) },
    enabled = !pauseLocked,
    status = { if (!ruleLocked && pauseField != null) status(pauseField) },
  ) { seconds, set ->
    AmountRow(R.string.limit_pause_wait, stringResource(R.string.limit_seconds, seconds), seconds, step = 1, max = MAX_PAUSE_SECONDS, set, min = MIN_PAUSE_SECONDS, enabled = !pauseLocked)
    OptionDivider()
    optionRow(LimitOption.LONGER_PAUSE, longerPauseText(seconds), blocked = pauseLocked)
  }

  val breakField = amountField(LimitAmount.BREAK)
  val breakLocked = locked(LimitAmount.BREAK)
  val stayLocked = breakLocked || stayPending
  val fixed = (if (stayLocked) inForce else rule).fixedStayMinutes
  // Kept while it asks, so turning that off again goes back to it.
  var lastFixed by rememberSaveable { mutableIntStateOf(fixed ?: DEFAULT_FIXED_STAY_MINUTES) }
  if (fixed != null) lastFixed = fixed
  LimitOption(
    title = R.string.limit_use,
    description = { minutes ->
      val tomorrow = (minutes ?: 0) >= Openings.UNTIL_TOMORROW
      val stay = fixed?.let { Format.duration(context, it * MINUTE_MS) }
      when {
        minutes == null -> stringResource(R.string.limit_use_desc)
        stay != null && tomorrow -> stringResource(R.string.limit_use_fixed_on_tomorrow, stay)
        stay != null -> stringResource(R.string.limit_use_fixed_on, stay, Format.duration(context, minutes * MINUTE_MS))
        tomorrow -> stringResource(R.string.limit_use_ask_on_tomorrow)
        else -> stringResource(R.string.limit_use_ask_on, Format.duration(context, minutes * MINUTE_MS))
      }
    },
    value = if (breakLocked) inForce.breakMinutes else rule.breakMinutes,
    default = DEFAULT_BREAK_MINUTES,
    onChange = { onChange(rule.copy(breakMinutes = it)) },
    enabled = !stayLocked,
    status = {
      if (!ruleLocked) {
        if (stayField != null) status(stayField)
        if (breakField != null) status(breakField)
      }
    },
  ) { minutes, set ->
    SwitchSettingRow(
      title = stringResource(R.string.limit_ask_each),
      checked = fixed == null,
      onCheckedChange = { onChange(rule.copy(fixedStayMinutes = if (it) null else lastFixed)) },
      enabled = !stayLocked,
    )
    if (fixed != null) {
      AmountRow(
        R.string.limit_stay_for, Format.duration(context, fixed * MINUTE_MS), fixed, step = 1, max = MAX_STAY_MINUTES,
        { onChange(rule.copy(fixedStayMinutes = it)) }, enabled = !stayLocked,
      )
    } else StayTimes(if (stayLocked) inForce.stayMinutes else rule.stayMinutes, enabled = !stayLocked) { onChange(rule.copy(stayMinutes = it)) }
    OptionDivider()
    BreakDuration(minutes, enabled = !breakLocked, onChange = set)
  }

  LimitSection(R.string.limit_section_more)
  LimitCard {
    optionRow(LimitOption.GRAYSCALE, stringResource(R.string.limit_grayscale_desc))
    if (LimitOption.COUNT_PLAYBACK.applies(rule) || LimitOption.COUNT_PLAYBACK.isOn(inForce)) {
      OptionDivider()
      optionRow(LimitOption.COUNT_PLAYBACK, stringResource(R.string.limit_playback_desc))
    }
  }

  val untilTomorrow = (if (minutesLocked) inForce else rule).minutes != null || (if (opensLocked) inForce else rule).opens != null ||
    ((if (breakLocked) inForce else rule).breakMinutes ?: 0) >= Openings.UNTIL_TOMORROW
  if (untilTomorrow) {
    Text(
      stringResource(R.string.limit_tomorrow_note),
      style = MaterialTheme.typography.bodySmall,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
      modifier = Modifier.padding(start = 6.dp, end = 6.dp, top = 8.dp),
    )
  }
}

/** With the longest wait already chosen it has nothing to add. */
@Composable
private fun longerPauseText(seconds: Int): String =
  if (seconds >= MAX_PAUSE_SECONDS) stringResource(R.string.limit_pause_longer_max, seconds)
  else stringResource(R.string.limit_pause_longer_desc, LONGER_PAUSE_SECONDS, MAX_PAUSE_SECONDS)

@Composable
private fun LimitSection(@StringRes title: Int) = Text(
  stringResource(title),
  style = MaterialTheme.typography.titleSmall,
  color = MaterialTheme.colorScheme.primary,
  modifier = Modifier.padding(start = 6.dp, top = 14.dp, bottom = 4.dp).semantics { heading() },
)

@Composable
private fun OptionDivider() = HorizontalDivider(Modifier.padding(horizontal = 14.dp), color = MaterialTheme.colorScheme.outlineVariant)

@Composable
private fun LimitCard(content: @Composable ColumnScope.() -> Unit) = Column(
  Modifier.fillMaxWidth().padding(vertical = 4.dp)
    .clip(MaterialTheme.shapes.large)
    .background(LocalHaltColors.current.field)
    .animateContentSize(),
  content = content,
)

/** How long the app stays blocked after the chosen time is up: every 5 m, or until tomorrow. */
@Composable
private fun BreakDuration(minutes: Int, enabled: Boolean, onChange: (Int) -> Unit) {
  val context = LocalContext.current
  val tick = segmentTick()
  val untilTomorrow = minutes >= Openings.UNTIL_TOMORROW
  var customMinutes by rememberSaveable { mutableIntStateOf(if (untilTomorrow) DEFAULT_BREAK_MINUTES else minutes) }
  if (!untilTomorrow) customMinutes = minutes
  Text(
    stringResource(R.string.limit_ask_then),
    style = MaterialTheme.typography.labelLarge,
    color = MaterialTheme.colorScheme.onSurfaceVariant,
    modifier = Modifier.padding(start = 14.dp, end = 14.dp, top = 10.dp, bottom = 6.dp),
  )
  Segments(
    labels = listOf(stringResource(R.string.limit_break_set_duration), stringResource(R.string.limit_until_tomorrow)),
    selected = if (untilTomorrow) 1 else 0,
    onSelect = { i ->
      val pickTomorrow = i == 1
      if (pickTomorrow != untilTomorrow) {
        tick()
        onChange(if (pickTomorrow) Openings.UNTIL_TOMORROW else customMinutes)
      }
    },
    enabled = enabled,
    container = MaterialTheme.colorScheme.secondaryContainer,
    modifier = Modifier.padding(start = 14.dp, end = 14.dp, bottom = if (untilTomorrow) 12.dp else 4.dp),
  )
  if (!untilTomorrow) {
    val less = ((minutes - 1) / BREAK_STEP_MINUTES * BREAK_STEP_MINUTES).takeIf { it >= BREAK_STEP_MINUTES }
    val more = ((minutes / BREAK_STEP_MINUTES + 1) * BREAK_STEP_MINUTES).takeIf { it <= MAX_BREAK_MINUTES }
    StepRow(
      title = stringResource(R.string.limit_break_duration),
      text = Format.duration(context, minutes * MINUTE_MS),
      onLess = less?.takeIf { enabled }?.let { { onChange(it) } },
      onMore = more?.takeIf { enabled }?.let { { onChange(it) } },
    )
  }
}

/** The times to choose from: a tap on one shows how to change it, a minute at a time. */
@Composable
private fun StayTimes(stay: List<Int>, enabled: Boolean = true, onChange: (List<Int>) -> Unit) {
  val context = LocalContext.current
  var editing by rememberSaveable { mutableStateOf<Int?>(null) }
  if (!enabled && editing != null) editing = null
  val active = if (enabled) editing?.takeIf { it in stay } else null
  val tick = segmentTick()
  Segments(
    labels = stay.map { Format.duration(context, it * MINUTE_MS) },
    selected = if (enabled) stay.indexOf(active) else -1,
    onSelect = { i ->
      tick()
      editing = stay[i].takeIf { it != editing }
    },
    modifier = Modifier.padding(
      start = 14.dp,
      end = 14.dp,
      top = 10.dp,
      bottom = if (enabled && active == null) 6.dp else 10.dp,
    ),
    enabled = enabled,
    check = false,
    container = MaterialTheme.colorScheme.secondaryContainer,
  )
  if (active != null) {
    fun step(by: Int): (() -> Unit)? = Openings.nextStay(stay, active, by)?.let { next ->
      {
        editing = next
        onChange((stay - active + next).sorted())
      }
    }
    StepRow(stringResource(R.string.limit_stay_change), Format.duration(context, active * MINUTE_MS), onLess = step(-1), onMore = step(1))
  } else if (enabled) {
    Text(
      stringResource(R.string.limit_stay_hint),
      style = MaterialTheme.typography.bodySmall,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
      modifier = Modifier.padding(start = 14.dp, end = 14.dp, bottom = 10.dp),
    )
  }
}

/** One option in its own card: the switch and, once on, its [amount] below. */
@Composable
private fun LimitOption(
  @StringRes title: Int,
  description: @Composable (Int?) -> String,
  value: Int?,
  default: Int,
  onChange: (Int?) -> Unit,
  enabled: Boolean = true,
  status: @Composable () -> Unit = {},
  amount: @Composable (Int, (Int) -> Unit) -> Unit,
) {
  LimitCard {
    SwitchSettingRow(
      title = stringResource(title),
      subtitle = description(value),
      checked = value != null,
      onCheckedChange = { onChange(if (it) default else null) },
      enabled = enabled,
    )
    if (value != null) {
      OptionDivider()
      amount(value, onChange)
    }
    GroupStatus { status() }
  }
}

/** An amount from [min] to [max]. */
@Composable
private fun AmountRow(
  @StringRes title: Int,
  text: String,
  value: Int,
  step: Int,
  max: Int,
  onChange: (Int) -> Unit,
  min: Int = step,
  enabled: Boolean = true,
) = StepRow(
  title = stringResource(title),
  text = text,
  onLess = { onChange((value - step).coerceAtLeast(min)) }.takeIf { enabled && value > min },
  onMore = { onChange((value + step).coerceAtMost(max)) }.takeIf { enabled && value < max },
)

/**
 * What limits the apps and categories just picked, or one already limited (then with Remove, which
 * is also what saving it with everything off does). Save keeps it; closing the sheet any other way
 * drops the edit. Options waiting for the Time Delay stay in their in-force state, disabled, with
 * their waiting status card. [onLimitApp], for a category, goes on to limit one of its apps more.
 */
@Composable
private fun LimitSheet(
  key: String,
  initial: AppRule,
  title: String,
  onSave: (AppRule) -> Unit,
  onDismiss: () -> Unit,
  inForce: AppRule = initial,
  ruleField: String? = null,
  isPending: (String) -> Boolean = { false },
  status: StatusSlot = NoStatus,
  description: String? = null,
  lead: (@Composable () -> Unit)? = null,
  onRemove: (() -> Unit)? = null,
  onLimitApp: (() -> Unit)? = null,
) {
  val ruleLocked = ruleField != null && isPending(ruleField)
  var rule by rememberSerializable(key) { mutableStateOf(initial) }
  // Sync fields whose external projected value changed (e.g. a waiting change was cancelled or applied
  // while the sheet is open) without discarding unsaved edits on other fields.
  var prevInitial by remember(key) { mutableStateOf(initial) }
  if (initial != prevInitial) {
    rule = rule.copy(
      minutes = if (initial.minutes != prevInitial.minutes) initial.minutes else rule.minutes,
      opens = if (initial.opens != prevInitial.opens) initial.opens else rule.opens,
      pauseSeconds = if (initial.pauseSeconds != prevInitial.pauseSeconds) initial.pauseSeconds else rule.pauseSeconds,
      breakMinutes = if (initial.breakMinutes != prevInitial.breakMinutes) initial.breakMinutes else rule.breakMinutes,
      stayMinutes = if (initial.stayMinutes != prevInitial.stayMinutes) initial.stayMinutes else rule.stayMinutes,
      fixedStayMinutes = if (initial.fixedStayMinutes != prevInitial.fixedStayMinutes) initial.fixedStayMinutes else rule.fixedStayMinutes,
      longerPause = if (initial.longerPause != prevInitial.longerPause) initial.longerPause else rule.longerPause,
      grayscale = if (initial.grayscale != prevInitial.grayscale) initial.grayscale else rule.grayscale,
      countPlayback = if (initial.countPlayback != prevInitial.countPlayback) initial.countPlayback else rule.countPlayback,
    )
    prevInitial = initial
  }
  HaltSheet(
    title = title,
    subtitle = description,
    lead = lead,
    onDismiss = onDismiss,
    confirm = if (ruleLocked) null else stringResource(R.string.save),
    onConfirm = { if (rule.isEmpty) onRemove?.invoke() else if (rule != initial || onRemove == null) onSave(rule) },
    confirmEnabled = !rule.isEmpty || onRemove != null,
    other = stringResource(if (ruleLocked) R.string.close else R.string.cancel),
  ) {
    LimitOptions(rule, { rule = it }, inForce = inForce, ruleField = ruleField, isPending = isPending, status = status)
    if (ruleField != null) status(ruleField)
    if (onLimitApp != null && !ruleLocked) {
      TextButton(onClick = onLimitApp, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.limit_one_app)) }
    }
  }
}

@Composable
private fun ScreenTimeSheet(
  initial: Int?,
  onSave: (Int?) -> Unit,
  onDismiss: () -> Unit,
  locked: Boolean = false,
  status: @Composable () -> Unit = {},
) {
  val context = LocalContext.current
  var minutes by rememberSaveable { mutableStateOf(initial) }
  var prevInitial by remember { mutableStateOf(initial) }
  if (initial != prevInitial) {
    minutes = initial
    prevInitial = initial
  }
  // Like an app's rule: Save keeps the amount, closing the sheet any other way drops it.
  HaltSheet(
    title = stringResource(R.string.screen_time_row),
    subtitle = stringResource(R.string.screen_time_hint),
    onDismiss = onDismiss,
    confirm = if (locked) null else stringResource(R.string.save),
    onConfirm = { if (minutes != initial) onSave(minutes) },
    other = stringResource(if (locked) R.string.close else R.string.cancel),
  ) {
    Stepper(
      title = stringResource(R.string.screen_time_a_day),
      value = if (locked) initial else minutes,
      text = { Format.duration(context, it * MINUTE_MS) },
      onChange = { v -> minutes = if (minutes == null && v != null) DEFAULT_SCREEN_TIME else v },
      step = 5,
      max = 24 * 60,
      enabled = !locked,
    )
    status()
  }
}
