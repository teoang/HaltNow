package io.github.teoang.haltnow.ui.profile

import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.selection.triStateToggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Chat
import androidx.compose.material.icons.rounded.AccountBalance
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Casino
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.Forum
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.WorkOutline
import androidx.compose.material.icons.rounded.Newspaper
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.ShoppingBag
import androidx.compose.material.icons.rounded.SmartDisplay
import androidx.compose.material.icons.rounded.SportsEsports
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TriStateCheckbox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogWindowProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import androidx.compose.ui.window.DialogProperties
import io.github.teoang.haltnow.R
import io.github.teoang.haltnow.core.AppCategory
import io.github.teoang.haltnow.core.AppRule
import io.github.teoang.haltnow.data.AppEntry
import io.github.teoang.haltnow.ui.components.AppIcon
import io.github.teoang.haltnow.ui.components.Format
import io.github.teoang.haltnow.ui.components.SectionHeader
import io.github.teoang.haltnow.ui.components.StatusCard
import io.github.teoang.haltnow.ui.components.rememberToggleWithHaptic

private const val MOST_USED = 5
private const val MINUTE_MS = 60_000L
private const val DISABLED_ALPHA = 0.38f

enum class PickMode { BLOCK, LIMIT }

@StringRes
fun AppCategory.title(): Int = when (this) {
  AppCategory.SOCIAL -> R.string.category_social
  AppCategory.VIDEO -> R.string.category_video
  AppCategory.MUSIC -> R.string.category_music
  AppCategory.MESSAGING -> R.string.category_messaging
  AppCategory.FORUMS -> R.string.category_forums
  AppCategory.BROWSERS -> R.string.category_browsers
  AppCategory.NEWS -> R.string.category_news
  AppCategory.GAMES -> R.string.category_games
  AppCategory.SHOPPING -> R.string.category_shopping
  AppCategory.DATING -> R.string.category_dating
  AppCategory.BETTING -> R.string.category_betting
  AppCategory.AI -> R.string.category_ai
  AppCategory.PAYMENTS -> R.string.category_payments
  AppCategory.PRODUCTIVITY -> R.string.category_productivity
}

fun AppCategory.icon(): ImageVector = when (this) {
  AppCategory.SOCIAL -> Icons.Rounded.Groups
  AppCategory.VIDEO -> Icons.Rounded.SmartDisplay
  AppCategory.MUSIC -> Icons.Rounded.Headphones
  AppCategory.MESSAGING -> Icons.AutoMirrored.Rounded.Chat
  AppCategory.FORUMS -> Icons.Rounded.Forum
  AppCategory.BROWSERS -> Icons.Rounded.Language
  AppCategory.NEWS -> Icons.Rounded.Newspaper
  AppCategory.GAMES -> Icons.Rounded.SportsEsports
  AppCategory.SHOPPING -> Icons.Rounded.ShoppingBag
  AppCategory.DATING -> Icons.Rounded.Favorite
  AppCategory.BETTING -> Icons.Rounded.Casino
  AppCategory.AI -> Icons.Rounded.AutoAwesome
  AppCategory.PAYMENTS -> Icons.Rounded.AccountBalance
  AppCategory.PRODUCTIVITY -> Icons.Rounded.WorkOutline
}

/** A category's icon in a tinted square, the size of an app icon. */
@Composable
fun CategoryIcon(c: AppCategory) {
  Box(
    Modifier.size(40.dp).clip(RoundedCornerShape(12.dp)).background(MaterialTheme.colorScheme.secondaryContainer),
    contentAlignment = Alignment.Center,
  ) { Icon(c.icon(), null, tint = MaterialTheme.colorScheme.onSecondaryContainer, modifier = Modifier.size(22.dp)) }
}

/**
 * Full screen picker of the apps to block or limit: most used today, categories (each can be
 * opened to uncheck single apps) and every app. Typing in the search field shows one list of the
 * matching apps and categories. Checks stay the same wherever an app shows.
 *
 * [categoryOf] gives an app's category; [members] the apps of each category shown. [locked]
 * apps and categories have a rule of the other kind (a limited app when blocking): they show it
 * and can't be checked here. [stillIn] apps were unchecked by a change that waits: they show
 * checked, with the text given (its countdown) and Cancel, which checks them again. [focus]
 * opens the picker on one of them: a package, or
 * `cat/<id>` for a category, shown open.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppPicker(
  mode: PickMode,
  apps: List<AppEntry>,
  initial: AppSelection,
  categoryOf: (String) -> String?,
  members: Map<AppCategory, List<AppEntry>>,
  locked: Map<String, AppRule.Access>,
  lockedCategories: Map<String, AppRule.Access>,
  usageToday: Map<String, Long>,
  stillIn: Map<String, String> = emptyMap(),
  onDone: (AppSelection) -> Unit,
  onDismiss: () -> Unit,
  focus: String? = null,
  /** Whether Done leads to another step for [AppSelection], so the button says Next. */
  needsNext: (AppSelection) -> Boolean = { false },
) {
  var sel by remember { mutableStateOf(initial) }
  var query by rememberSaveable { mutableStateOf("") }
  val focusCategory = focus?.removePrefix("cat/")?.takeIf { focus.startsWith("cat/") }?.let(AppCategory::of)
  var open by remember { mutableStateOf(setOfNotNull(focusCategory)) }
  val listState = rememberLazyListState()
  val context = LocalContext.current
  val res = LocalResources.current
  val free = remember(apps, locked) { apps.filter { it.packageName !in locked } }
  val mostUsed = remember(apps, usageToday) {
    apps.filter { (usageToday[it.packageName] ?: 0L) >= MINUTE_MS }
      .sortedByDescending { usageToday[it.packageName] }
      .take(MOST_USED)
  }
  // The focused row's index in the list as it first shows: categories closed but the focused one.
  LaunchedEffect(Unit) {
    if (focus == null) return@LaunchedEffect
    var index = if (mostUsed.isNotEmpty()) 1 + mostUsed.size else 0
    if (members.isNotEmpty()) index += 1
    if (focusCategory != null) {
      val at = members.keys.indexOf(focusCategory)
      if (at >= 0) listState.scrollToItem(index + at)
      return@LaunchedEffect
    }
    val at = apps.indexOfFirst { it.packageName == focus }
    if (at >= 0) listState.scrollToItem(index + members.size + 1 + at)
  }
  // Unchecked by a change that waits, and not checked again here.
  fun waits(pkg: String) = pkg in stillIn && !sel.isSelected(pkg, categoryOf)
  fun shownOn(pkg: String) = pkg in stillIn || sel.isSelected(pkg, categoryOf)
  fun categoryName(pkg: String) = categoryOf(pkg)?.let(AppCategory::of)?.let { res.getString(it.title()) }

  @Composable
  fun appRow(a: AppEntry, subtitle: String?, indent: Boolean = false) {
    val lock = locked[a.packageName]
    val waits = stillIn[a.packageName]?.takeIf { waits(a.packageName) }
    PickRow(
      checked = lock == null && shownOn(a.packageName),
      enabled = lock == null && waits == null,
      title = a.label,
      subtitle = lock?.let { stringResource(accessTitle(it)) } ?: subtitle,
      indent = indent,
      onToggle = { sel = sel.withApp(a.packageName, it, categoryOf) },
      leading = { AppIcon(a.packageName) },
    )
    // The card of a waiting change, as under its row in the profile. Cancel checks the app again:
    // blocked right away on Save, while the other apps of that change keep waiting.
    if (waits != null) {
      StatusCard(
        text = waits,
        action = stringResource(R.string.cancel),
        onAction = { sel = sel.withApp(a.packageName, true, categoryOf) },
        modifier = Modifier.padding(start = if (indent) 72.dp else 16.dp, end = 16.dp, bottom = 6.dp),
      )
    }
  }

  fun LazyListScope.categoryItems(c: AppCategory, list: List<AppEntry>, expandable: Boolean) {
    item(key = "cat/${c.id}") {
      val lock = lockedCategories[c.id]
      val freeMembers = list.filter { it.packageName !in locked }
      val on = freeMembers.count { shownOn(it.packageName) }
      val state = when {
        lock != null || on == 0 -> ToggleableState.Off
        on == freeMembers.size -> ToggleableState.On
        else -> ToggleableState.Indeterminate
      }
      val out = freeMembers.filter { !shownOn(it.packageName) }
      val size = pluralStringResource(R.plurals.summary_apps, list.size, list.size)
      CategoryRow(
        category = c,
        state = state,
        enabled = lock == null,
        subtitle = when {
          lock != null -> stringResource(accessTitle(lock))
          state == ToggleableState.Indeterminate && out.size <= 2 ->
            stringResource(R.string.category_all_but, size, out.joinToString(stringResource(R.string.apps_list_separator)) { it.label })
          state == ToggleableState.Indeterminate -> stringResource(R.string.picker_selected_of, on, freeMembers.size)
          else -> size
        },
        stateText = stringResource(R.string.picker_selected_of, on, freeMembers.size),
        expanded = c in open,
        onExpand = if (expandable && lock == null) ({ open = if (c in open) open - c else open + c }) else null,
        onToggle = { sel = sel.withCategory(c.id, state != ToggleableState.On, freeMembers.map { it.packageName }) },
      )
    }
    if (expandable && c in open && lockedCategories[c.id] == null) {
      items(list, key = { "cat/${c.id}/${it.packageName}" }) { appRow(it, null, indent = true) }
    }
  }

  Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
    // Full screen under the system bars: their icons follow the theme like the app's.
    val view = LocalView.current
    val dark = MaterialTheme.colorScheme.surface.luminance() < 0.5f
    SideEffect {
      (view.parent as? DialogWindowProvider)?.window?.let { w ->
        WindowCompat.getInsetsController(w, view).run {
          isAppearanceLightStatusBars = !dark
          isAppearanceLightNavigationBars = !dark
        }
      }
    }
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
      Scaffold(
        topBar = {
          TopAppBar(
            title = { Text(stringResource(if (mode == PickMode.BLOCK) R.string.picker_block_title else R.string.picker_limit_title)) },
            navigationIcon = {
              IconButton(onClick = onDismiss) { Icon(Icons.Rounded.Close, stringResource(R.string.close)) }
            },
          )
        },
        bottomBar = {
          Button(
            onClick = { onDone(sel) },
            modifier = Modifier.fillMaxWidth().navigationBarsPadding().imePadding().padding(horizontal = 16.dp, vertical = 12.dp),
          ) {
            Text(stringResource(if (needsNext(sel)) R.string.next else R.string.save))
          }
        },
      ) { padding ->
        Column(Modifier.padding(padding)) {
          OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            leadingIcon = { Icon(Icons.Rounded.Search, null) },
            placeholder = { Text(stringResource(R.string.picker_search)) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
          )
          LazyColumn(Modifier.fillMaxSize(), state = listState, contentPadding = PaddingValues(bottom = 16.dp)) {
            val q = query.trim()
            if (q.isNotEmpty()) {
              val cats = members.filterKeys { res.getString(it.title()).contains(q, ignoreCase = true) }
              val found = apps.filter { it.label.contains(q, ignoreCase = true) }
              cats.forEach { (c, list) -> categoryItems(c, list, expandable = false) }
              items(found, key = { it.packageName }) { a ->
                appRow(a, categoryName(a.packageName)?.let { res.getString(R.string.picker_in_category, it) })
              }
              if (cats.isEmpty() && found.isEmpty()) {
                item {
                  Text(
                    stringResource(R.string.picker_no_results),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(24.dp),
                  )
                }
              }
              return@LazyColumn
            }
            if (mostUsed.isNotEmpty()) {
              item(key = "h/used") { SectionHeader(stringResource(R.string.picker_most_used)) }
              items(mostUsed, key = { "used/${it.packageName}" }) { a ->
                appRow(a, Format.duration(context, usageToday[a.packageName] ?: 0L))
              }
            }
            if (members.isNotEmpty()) {
              item(key = "h/cats") { SectionHeader(stringResource(R.string.picker_categories)) }
              members.forEach { (c, list) -> categoryItems(c, list, expandable = true) }
            }
            item(key = "h/all") {
              Row(verticalAlignment = Alignment.CenterVertically) {
                SectionHeader(stringResource(R.string.picker_all_apps, apps.size), Modifier.weight(1f))
                // Everything blocked is the profile's "all apps" rule: only when blocking.
                if (mode == PickMode.BLOCK) {
                  // Like the rows: an app whose unchecking waits shows checked.
                  val all = when (free.count { shownOn(it.packageName) }) {
                    0 -> ToggleableState.Off
                    free.size -> ToggleableState.On
                    else -> ToggleableState.Indeterminate
                  }
                  val toggleAll = rememberToggleWithHaptic { on -> sel = sel.withAll(on) }
                  Row(
                    Modifier.padding(top = 16.dp, end = 4.dp).clip(RoundedCornerShape(20.dp))
                      .triStateToggleable(state = all, role = Role.Checkbox, onClick = { toggleAll(all != ToggleableState.On) })
                      .padding(start = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                  ) {
                    Text(stringResource(R.string.picker_select_all), style = MaterialTheme.typography.labelLarge)
                    TriStateCheckbox(state = all, onClick = null, modifier = Modifier.padding(12.dp))
                  }
                }
              }
            }
            items(apps, key = { "all/${it.packageName}" }) { a -> appRow(a, null) }
          }
        }
      }
    }
  }
}

@StringRes
private fun accessTitle(a: AppRule.Access) = when (a) {
  AppRule.Access.BLOCKED -> R.string.rule_blocked
  AppRule.Access.LIMITED -> R.string.rule_limited
  AppRule.Access.ALLOWED -> R.string.rule_allowed
}

/** An app with a checkbox: the whole row toggles it. */
@Composable
private fun PickRow(
  checked: Boolean,
  enabled: Boolean,
  title: String,
  subtitle: String?,
  indent: Boolean,
  onToggle: (Boolean) -> Unit,
  leading: @Composable () -> Unit,
) {
  Row(
    Modifier.fillMaxWidth()
      .toggleable(value = checked, enabled = enabled, role = Role.Checkbox, onValueChange = rememberToggleWithHaptic(onToggle))
      .alpha(if (enabled) 1f else DISABLED_ALPHA)
      .padding(start = if (indent) 72.dp else 16.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(16.dp),
  ) {
    leading()
    Column(Modifier.weight(1f)) {
      Text(title, style = MaterialTheme.typography.bodyLarge)
      if (subtitle != null) {
        Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
      }
    }
    Checkbox(checked = checked, onCheckedChange = null, enabled = enabled, modifier = Modifier.padding(12.dp))
  }
}

/** A category: the row checks all its apps, the chevron shows them to uncheck single ones. */
@Composable
private fun CategoryRow(
  category: AppCategory,
  state: ToggleableState,
  enabled: Boolean,
  subtitle: String,
  stateText: String,
  expanded: Boolean,
  onExpand: (() -> Unit)?,
  onToggle: () -> Unit,
) {
  // A partly checked category gets checked, like an unchecked one.
  val toggle = rememberToggleWithHaptic { onToggle() }
  Row(
    Modifier.fillMaxWidth()
      .triStateToggleable(state = state, enabled = enabled, role = Role.Checkbox, onClick = { toggle(state != ToggleableState.On) })
      .semantics { stateDescription = stateText }
      .alpha(if (enabled) 1f else DISABLED_ALPHA)
      .padding(start = 16.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(16.dp),
  ) {
    CategoryIcon(category)
    Column(Modifier.weight(1f)) {
      Text(stringResource(category.title()), style = MaterialTheme.typography.bodyLarge)
      Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    if (onExpand != null) {
      IconButton(onClick = onExpand) {
        Icon(
          if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
          stringResource(if (expanded) R.string.picker_hide_apps else R.string.picker_show_apps),
        )
      }
    }
    TriStateCheckbox(state = state, onClick = null, enabled = enabled, modifier = Modifier.padding(12.dp))
  }
}
