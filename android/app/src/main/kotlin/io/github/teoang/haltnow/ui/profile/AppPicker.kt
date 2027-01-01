package io.github.teoang.haltnow.ui.profile

import androidx.annotation.StringRes
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.selection.triStateToggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TriStateCheckbox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSerializable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import io.github.teoang.haltnow.R
import io.github.teoang.haltnow.core.AppCategory
import io.github.teoang.haltnow.core.AppRule
import io.github.teoang.haltnow.data.AppEntry
import io.github.teoang.haltnow.ui.components.AppIcon
import io.github.teoang.haltnow.ui.components.BigButton
import io.github.teoang.haltnow.ui.components.DISABLED
import io.github.teoang.haltnow.ui.components.Format
import io.github.teoang.haltnow.ui.components.LeadIcon
import io.github.teoang.haltnow.ui.components.ScreenScaffold
import io.github.teoang.haltnow.ui.components.SectionHeader
import io.github.teoang.haltnow.ui.components.SquareIconButton
import io.github.teoang.haltnow.ui.components.StatusCard
import io.github.teoang.haltnow.ui.components.ThemedDialogBars
import io.github.teoang.haltnow.ui.components.haltFieldColors
import io.github.teoang.haltnow.ui.components.isSideways
import io.github.teoang.haltnow.ui.components.rememberToggleWithHaptic
import io.github.teoang.haltnow.ui.components.screenBackground
import io.github.teoang.haltnow.ui.theme.IconTone
import io.github.teoang.haltnow.ui.theme.LocalHaltColors
import io.github.teoang.haltnow.ui.components.AppIcons
import androidx.compose.ui.res.painterResource

private const val MOST_USED = 5
private const val MINUTE_MS = 60_000L

enum class PickMode { BLOCK, LIMIT, ALLOW, EXCLUDE, SUGGEST }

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

fun AppCategory.icon(): Int = when (this) {
  AppCategory.SOCIAL -> AppIcons.Groups
  AppCategory.VIDEO -> AppIcons.SmartDisplay
  AppCategory.MUSIC -> AppIcons.Headphones
  AppCategory.MESSAGING -> AppIcons.Chat
  AppCategory.FORUMS -> AppIcons.Forum
  AppCategory.BROWSERS -> AppIcons.Language
  AppCategory.NEWS -> AppIcons.Newspaper
  AppCategory.GAMES -> AppIcons.SportsEsports
  AppCategory.SHOPPING -> AppIcons.ShoppingBag
  AppCategory.DATING -> AppIcons.Favorite
  AppCategory.BETTING -> AppIcons.Casino
  AppCategory.AI -> AppIcons.AutoAwesome
  AppCategory.PAYMENTS -> AppIcons.AccountBalance
  AppCategory.PRODUCTIVITY -> AppIcons.WorkOutline
}

/** A category's icon, the size of an app icon. */
@Composable
fun CategoryIcon(c: AppCategory) = LeadIcon(c.icon())

/**
 * Full screen picker of the apps to block or limit: most used today, categories (tiles, each can be
 * opened to uncheck single apps) and every app. Typing in the search field shows one list of the
 * matching apps and categories. Checks stay the same wherever an app shows.
 *
 * [categoryOf] gives an app's category; [members] the apps of each category shown. [locked]
 * apps and categories have a rule of the other kind (a limited app when blocking): they show it
 * and can't be checked here. [stillIn] apps were unchecked by a change that waits: they show
 * checked, with the text given (its countdown) and Cancel, which checks them again.
 * [alwaysAvailable] apps can't be picked: they show with a lock among all apps and in the search,
 * out of every count. [focus]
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
  alwaysAvailable: List<AppEntry> = emptyList(),
  onDone: (AppSelection) -> Unit,
  onDismiss: () -> Unit,
  focus: String? = null,
  /** Whether Done leads to another step for [AppSelection], so the button says Next. */
  needsNext: (AppSelection) -> Boolean = { false },
  /** How many apps can be checked: then the others can't, until one is unchecked. */
  max: Int? = null,
) {
  var sel by rememberSerializable { mutableStateOf(initial) }
  var query by rememberSaveable { mutableStateOf("") }
  val focusCategory = focus?.removePrefix("cat/")?.takeIf { focus.startsWith("cat/") }?.let(AppCategory::of)
  // One at a time: a category's apps open right under its tile.
  var open by rememberSaveable { mutableStateOf(focusCategory) }
  val maxColumns = appColumns()
  // Two apps on their own fill the line instead of leaving a hole.
  fun columnsFor(count: Int) = maxColumns.coerceAtMost(count.coerceAtLeast(1))
  val tileColumns = tileColumns()
  val listState = rememberLazyListState()
  val context = LocalContext.current
  val res = LocalResources.current
  // An app keeps its own limit in a category limited too: it has both.
  val ownLimits = remember(initial) { if (mode == PickMode.LIMIT) initial.apps.keys else emptySet() }
  val always = remember(alwaysAvailable) { alwaysAvailable.mapTo(HashSet()) { it.packageName } }
  val listed = remember(apps, alwaysAvailable) { if (alwaysAvailable.isEmpty()) apps else (apps + alwaysAvailable).sortedBy { it.label.lowercase() } }
  val mostUsed = remember(apps, usageToday) {
    apps.filter { (usageToday[it.packageName] ?: 0L) >= MINUTE_MS }
      .sortedByDescending { usageToday[it.packageName] }
      .take(MOST_USED)
  }
  // The focused row's index in the list as it first shows: categories closed but the focused one.
  LaunchedEffect(Unit) {
    if (focus == null) return@LaunchedEffect
    var index = if (mostUsed.isNotEmpty()) 1 + lines(mostUsed.size, columnsFor(mostUsed.size)) else 0
    if (members.isNotEmpty()) index += 1
    if (focusCategory != null) {
      val at = members.keys.indexOf(focusCategory)
      if (at >= 0) listState.scrollToItem(index + at / tileColumns)
      return@LaunchedEffect
    }
    val at = listed.indexOfFirst { it.packageName == focus }
    if (at >= 0) listState.scrollToItem(index + lines(members.size, tileColumns) + 1 + at / columnsFor(listed.size))
  }
  // Opened near the bottom, its apps would be below the edge: the list moves up as far as it
  // takes to show them, never past the tile itself.
  LaunchedEffect(open) {
    val c = open ?: return@LaunchedEffect
    val at = members.keys.indexOf(c)
    if (at < 0) return@LaunchedEffect
    withFrameNanos { }
    val info = listState.layoutInfo
    val tile = info.visibleItemsInfo.find { it.key == tileKey(at / tileColumns) } ?: return@LaunchedEffect
    val last = tile.index + members.getValue(c).size.let { lines(it, columnsFor(it)) }
    val end = info.viewportEndOffset - info.afterContentPadding
    val bottom = info.visibleItemsInfo.find { it.index == last }?.let { it.offset + it.size }
    val hidden = if (bottom == null) tile.offset else (bottom - end).coerceAtMost(tile.offset)
    if (hidden > 0) listState.animateScrollBy(hidden.toFloat())
  }
  // Unchecked by a change that waits, and not checked again here.
  fun waits(pkg: String) = pkg in stillIn && !sel.isSelected(pkg, categoryOf)
  fun shownOn(pkg: String) = pkg in stillIn || sel.isSelected(pkg, categoryOf)
  fun categoryName(pkg: String) = categoryOf(pkg)?.let(AppCategory::of)?.let { res.getString(it.title()) }

  @Composable
  fun appRow(a: AppEntry, subtitle: String?, card: Modifier, columns: Int) = Column(card) {
    if (a.packageName in always) {
      AlwaysAvailableRow(a)
      return@Column
    }
    val lock = locked[a.packageName]
    val waits = stillIn[a.packageName]?.takeIf { waits(a.packageName) }
    val full = max != null && !shownOn(a.packageName) && sel.apps.count { it.value } >= max
    PickRow(
      checked = lock == null && shownOn(a.packageName),
      enabled = lock == null && waits == null && !full,
      faded = lock != null || full,
      title = a.label,
      subtitle = when {
        lock != null -> stringResource(accessTitle(lock))
        waits == null && sel.isLimited(a.packageName, categoryOf) -> stringResource(R.string.rule_limited)
        else -> subtitle
      },
      onToggle = { on -> sel = sel.withApp(a.packageName, on, categoryOf, initial).let { if (on && a.packageName in ownLimits) it.copy(apps = it.apps + (a.packageName to true)) else it } },
      leading = { AppIcon(a.packageName, 42.dp) },
    )
    // The card of a waiting change, as under its row in the profile. Cancel checks the app again:
    // blocked right away on Save, while the other apps of that change keep waiting.
    if (waits != null) {
      StatusCard(
        text = waits,
        action = stringResource(R.string.cancel),
        onAction = { sel = sel.withApp(a.packageName, true, categoryOf) },
        modifier = Modifier.padding(start = 10.dp, end = 10.dp, bottom = 10.dp),
        narrow = columns > 1,
      )
    }
  }

  /** Apps side by side as one group of cards. */
  fun LazyListScope.appLines(prefix: String, list: List<AppEntry>, subtitle: (AppEntry) -> String?) {
    val columns = columnsFor(list.size)
    items(lines(list.size, columns), key = { "$prefix/${list[it * columns].packageName}" }) { line ->
      val from = line * columns
      TileLine(columns, 2.dp, Modifier.animateItem(fadeInSpec = null, fadeOutSpec = null).padding(start = 16.dp, end = 16.dp, bottom = 2.dp)) { col, cell ->
        list.getOrNull(from + col)?.let { a ->
          appRow(a, subtitle(a), cell.clip(gridShape(from + col, list.size, columns)).background(LocalHaltColors.current.card), columns)
        }
      }
    }
  }

  /**
   * Categories as tiles. The open one grows down into a panel as wide as the page that holds its
   * apps, like the tab of a folder: same color, so what is checked shows on both.
   */
  fun LazyListScope.categoryTiles(shown: Map<AppCategory, List<AppEntry>>) {
    val cats = shown.keys.toList()
    fun freeMembers(c: AppCategory) = shown.getValue(c).filter { it.packageName !in locked }
    fun state(c: AppCategory): ToggleableState {
      val members = freeMembers(c)
      val on = members.count { shownOn(it.packageName) }
      return when {
        c.id in lockedCategories || on == 0 -> ToggleableState.Off
        on == members.size -> ToggleableState.On
        else -> ToggleableState.Indeterminate
      }
    }
    cats.chunked(tileColumns).forEachIndexed { line, row ->
      item(key = tileKey(line)) {
        TileLine(tileColumns, TILE_GAP, Modifier.animateItem(fadeInSpec = null, fadeOutSpec = null).padding(horizontal = 16.dp)) { col, cell ->
          val c = row.getOrNull(col) ?: return@TileLine
          val lock = lockedCategories[c.id]
          val members = freeMembers(c)
          val on = members.count { shownOn(it.packageName) }
          val state = state(c)
          CategoryTile(
            category = c,
            state = state,
            enabled = lock == null,
            count = when {
              lock != null -> stringResource(accessTitle(lock))
              state == ToggleableState.Off && c.id in sel.limitedCategories -> stringResource(R.string.rule_limited)
              state == ToggleableState.Indeterminate -> stringResource(R.string.picker_part_of, on, members.size)
              else -> shown.getValue(c).size.let { pluralStringResource(R.plurals.summary_apps, it, it) }
            },
            stateText = stringResource(R.string.picker_selected_of, on, members.size),
            open = c == open,
            first = col == 0,
            last = col == tileColumns - 1,
            onOpen = if (lock == null) ({ open = if (c == open) null else c }) else null,
            onToggle = { sel = sel.withCategory(c.id, state != ToggleableState.On, members.map { it.packageName } - ownLimits, initial) },
            modifier = cell,
          )
        }
      }
      val c = row.find { it == open && it.id !in lockedCategories } ?: return@forEachIndexed
      val list = shown.getValue(c)
      val columns = columnsFor(list.size)
      val count = lines(list.size, columns)
      items(count, key = { "cat/${c.id}/${list[it * columns].packageName}" }) { i ->
        val from = i * columns
        val top = i == 0
        val bottom = i == count - 1
        val color by animateColorAsState(tileColor(state(c)), label = "folder")
        val inside by animateColorAsState(
          LocalHaltColors.current.let { if (state(c) == ToggleableState.Off) it.field else it.card },
          label = "sheet",
        )
        val col = row.indexOf(c)
        TileLine(
          columns,
          2.dp,
          Modifier.animateItem()
            .padding(start = 16.dp, end = 16.dp, bottom = if (bottom) TILE_GAP else 0.dp)
            .background(
              color,
              RoundedCornerShape(
                // Straight where the tile comes down into it.
                topStart = if (top && col != 0) TILE_CORNER else 0.dp,
                topEnd = if (top && col != tileColumns - 1) TILE_CORNER else 0.dp,
                bottomStart = if (bottom) TILE_CORNER else 0.dp,
                bottomEnd = if (bottom) TILE_CORNER else 0.dp,
              ),
            )
            .padding(start = 6.dp, end = 6.dp, top = if (top) 6.dp else 0.dp, bottom = if (bottom) 6.dp else 2.dp),
        ) { at, cell ->
          list.getOrNull(from + at)?.let { a ->
            appRow(a, null, cell.clip(gridShape(from + at, list.size, columns, outer = TILE_CORNER - 6.dp)).background(inside), columns)
          }
        }
      }
    }
  }

  val low = isSideways()
  val title = stringResource(
    when (mode) {
      PickMode.BLOCK -> R.string.picker_block_title
      PickMode.LIMIT -> R.string.picker_limit_title
      PickMode.ALLOW -> R.string.picker_allow_title
      PickMode.EXCLUDE -> R.string.picker_exclude_title
      PickMode.SUGGEST -> R.string.picker_suggest_title
    },
  )
  val save = @Composable { modifier: Modifier -> BigButton(stringResource(if (needsNext(sel)) R.string.next else R.string.save), { onDone(sel) }, modifier) }
  val search = @Composable { modifier: Modifier, hint: String ->
    TextField(
      value = query,
      onValueChange = { query = it },
      leadingIcon = { Icon(painterResource(AppIcons.Search), null, Modifier.padding(start = 6.dp)) },
      placeholder = { Text(hint, maxLines = 1, overflow = TextOverflow.Ellipsis) },
      singleLine = true,
      keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
      shape = CircleShape,
      colors = haltFieldColors(MaterialTheme.colorScheme.surfaceContainerHighest),
      modifier = modifier.fillMaxWidth(),
    )
  }

  Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
    ThemedDialogBars()
    Box(Modifier.fillMaxSize().screenBackground()) {
      ScreenScaffold(
        barWhileTyping = true,
        topBar = {
          if (low) {
            // One row, or no app would fit below it.
            Row(
              Modifier.windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))
                .padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 8.dp),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
              SquareIconButton(AppIcons.Close, stringResource(R.string.close), onDismiss)
              search(Modifier.weight(1f), title)
              save(Modifier.widthIn(min = 120.dp).width(IntrinsicSize.Max))
            }
          } else {
            Column(Modifier.statusBarsPadding().padding(horizontal = 16.dp).padding(top = 8.dp, bottom = 10.dp)) {
              Row(Modifier.padding(bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                SquareIconButton(AppIcons.Close, stringResource(R.string.close), onDismiss)
                Text(
                  title,
                  style = MaterialTheme.typography.headlineSmall,
                  modifier = Modifier.padding(start = 12.dp).semantics { heading() },
                )
              }
              search(Modifier, stringResource(if (members.isEmpty()) R.string.picker_search_apps else R.string.picker_search))
            }
          }
        },
        bottomBar = {
          if (!low) {
            Surface(color = LocalHaltColors.current.navBar) {
              save(Modifier.navigationBarsPadding().imePadding().padding(horizontal = 16.dp, vertical = 12.dp))
            }
          }
        },
      ) { padding ->
        // The last row scrolls past the system bar.
        Column(Modifier.padding(top = padding.calculateTopPadding()).windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))) {
          LazyColumn(Modifier.fillMaxSize(), state = listState, contentPadding = PaddingValues(bottom = padding.calculateBottomPadding() + 16.dp)) {
            val q = query.trim()
            if (q.isNotEmpty()) {
              val cats = members.filterKeys { res.getString(it.title()).contains(q, ignoreCase = true) }
              val found = listed.filter { it.label.contains(q, ignoreCase = true) }
              categoryTiles(cats)
              if (cats.isNotEmpty() && found.isNotEmpty()) item(key = "found/gap") { Spacer(Modifier.height(8.dp)) }
              appLines("found", found) { a -> categoryName(a.packageName)?.let { res.getString(R.string.picker_in_category, it) } }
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
              appLines("used", mostUsed) { Format.duration(context, usageToday[it.packageName] ?: 0L) }
            }
            if (members.isNotEmpty()) {
              item(key = "h/cats") { SectionHeader(stringResource(R.string.picker_categories), Modifier.animateItem(fadeInSpec = null, fadeOutSpec = null)) }
              categoryTiles(members)
            }
            item(key = "h/all") {
              Row(Modifier.animateItem(fadeInSpec = null, fadeOutSpec = null), verticalAlignment = Alignment.CenterVertically) {
                SectionHeader(stringResource(R.string.picker_all_apps, apps.size), Modifier.weight(1f))
                // Everything blocked is the profile's "all apps" rule: only when blocking.
                if (mode == PickMode.BLOCK) {
                  // Like the rows: an app whose unchecking waits shows checked. Limits stay as they are.
                  val free = apps.filter { it.packageName !in locked && !sel.isLimited(it.packageName, categoryOf) }
                  val all = when (free.count { shownOn(it.packageName) }) {
                    0 -> ToggleableState.Off
                    free.size -> ToggleableState.On
                    else -> ToggleableState.Indeterminate
                  }
                  val toggleAll = rememberToggleWithHaptic { on -> sel = sel.withAll(on, categoryOf, initial) }
                  Row(
                    Modifier.padding(top = 12.dp, end = 18.dp).clip(RoundedCornerShape(20.dp))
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
            appLines("all", listed) { null }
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

/** An app with a checkbox: the whole row toggles it. While its change waits only the checkbox is grayed, not [faded] text. */
@Composable
private fun PickRow(
  checked: Boolean,
  enabled: Boolean,
  faded: Boolean,
  title: String,
  subtitle: String?,
  onToggle: (Boolean) -> Unit,
  leading: @Composable () -> Unit,
) {
  Row(
    Modifier.fillMaxWidth()
      .toggleable(value = checked, enabled = enabled, role = Role.Checkbox, onValueChange = rememberToggleWithHaptic(onToggle))
      .alpha(if (faded) DISABLED else 1f)
      .heightIn(min = 64.dp)
      .padding(start = 14.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(14.dp),
  ) {
    leading()
    Column(Modifier.weight(1f)) {
      Text(title, style = MaterialTheme.typography.titleMedium)
      if (subtitle != null) {
        Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
      }
    }
    Checkbox(checked = checked, onCheckedChange = null, enabled = enabled, modifier = Modifier.padding(12.dp))
  }
}

/** An app no profile can block, like the phone: only shown, with a lock instead of the checkbox. */
@Composable
private fun AlwaysAvailableRow(app: AppEntry) {
  Row(
    Modifier.fillMaxWidth()
      .semantics(mergeDescendants = true) {}
      .heightIn(min = 64.dp)
      .padding(start = 14.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(14.dp),
  ) {
    Row(
      Modifier.weight(1f).alpha(DISABLED),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
      AppIcon(app.packageName, 42.dp)
      Column {
        Text(app.label, style = MaterialTheme.typography.titleMedium)
        Text(
          stringResource(R.string.apps_always_available),
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
    }
    Icon(painterResource(AppIcons.Lock), null, Modifier.padding(10.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
  }
}

private val TILE_GAP = 6.dp
private val TILE_CORNER = 22.dp

private fun tileKey(line: Int) = "tiles/$line"

/** How many lines [count] things take, [columns] on each. */
private fun lines(count: Int, columns: Int) = (count + columns - 1) / columns

/** Apps side by side: as many as leave room for the name, fewer with larger text. */
@Composable
private fun appColumns(): Int = columnsOf(240, 1..3)

@Composable
private fun tileColumns(): Int = columnsOf(110, 2..6)

@Composable
private fun columnsOf(width: Int, range: IntRange): Int {
  val windowWidth = LocalWindowInfo.current.containerDpSize.width.value
  val fontScale = LocalDensity.current.fontScale.coerceAtLeast(1f)
  return ((windowWidth - 32f) / (width * fontScale)).toInt().coerceIn(range)
}

/** Corners of the card at [index] of [count] in a grid that reads as one group (see [groupShape]). */
private fun gridShape(index: Int, count: Int, columns: Int, outer: Dp = 28.dp, inner: Dp = 8.dp): RoundedCornerShape {
  val left = index % columns == 0
  val right = index % columns == columns - 1 || index == count - 1
  val top = index < columns
  val bottom = index + columns >= count
  fun corner(end: Boolean) = if (end) outer else inner
  return RoundedCornerShape(corner(top && left), corner(top && right), corner(bottom && right), corner(bottom && left))
}

/** One line of a grid: [columns] cells as wide and as high as each other. A missing one leaves its place empty. */
@Composable
private fun TileLine(columns: Int, gap: Dp, modifier: Modifier = Modifier, cell: @Composable (Int, Modifier) -> Unit) {
  Row(modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(gap)) {
    repeat(columns) { col -> Box(Modifier.weight(1f).fillMaxHeight(), propagateMinConstraints = true) { cell(col, Modifier) } }
  }
}

@Composable
private fun tileColor(state: ToggleableState): Color = when (state) {
  ToggleableState.On -> MaterialTheme.colorScheme.primary
  ToggleableState.Indeterminate -> MaterialTheme.colorScheme.primaryContainer
  ToggleableState.Off -> LocalHaltColors.current.card
}

/**
 * A category: the tile checks all its apps, the line at its bottom opens them. [first] and [last]
 * are the ends of its line, where the open tile and its panel share a straight side.
 */
@Composable
private fun CategoryTile(
  category: AppCategory,
  state: ToggleableState,
  enabled: Boolean,
  count: String,
  stateText: String,
  open: Boolean,
  first: Boolean,
  last: Boolean,
  onOpen: (() -> Unit)?,
  onToggle: () -> Unit,
  modifier: Modifier = Modifier,
) {
  // A partly checked category gets checked, like an unchecked one.
  val toggle = rememberToggleWithHaptic { onToggle() }
  val scheme = MaterialTheme.colorScheme
  val color by animateColorAsState(tileColor(state), label = "tile")
  val content = when (state) {
    ToggleableState.On -> scheme.onPrimary
    ToggleableState.Indeterminate -> scheme.onPrimaryContainer
    ToggleableState.Off -> scheme.onSurface
  }
  val turn by animateFloatAsState(if (open) 180f else 0f, label = "chevron")
  val base = if (open) 0.dp else TILE_CORNER
  Column(
    modifier
      .padding(bottom = if (open) 0.dp else TILE_GAP)
      .drawBehind { if (open) drawFillets(color, TILE_GAP.toPx(), start = !first, end = !last) }
      .clip(RoundedCornerShape(TILE_CORNER, TILE_CORNER, base, base))
      .background(color)
      .triStateToggleable(state = state, enabled = enabled, role = Role.Checkbox, onClick = { toggle(state != ToggleableState.On) })
      .semantics { stateDescription = stateText }
      .alpha(if (enabled) 1f else DISABLED)
      .padding(bottom = if (open) TILE_GAP else 0.dp),
  ) {
    Row(Modifier.fillMaxWidth().padding(start = 10.dp, end = 8.dp, top = 10.dp), horizontalArrangement = Arrangement.SpaceBetween) {
      // On the lighter tile the usual circle would be the color of the tile.
      if (state == ToggleableState.Indeterminate) {
        LeadIcon(category.icon(), tone = IconTone(LocalHaltColors.current.card, scheme.onSurface))
      } else {
        CategoryIcon(category)
      }
      TriStateCheckbox(
        state = state,
        onClick = null,
        enabled = enabled,
        colors = if (state == ToggleableState.On) {
          CheckboxDefaults.colors(checkedColor = scheme.onPrimary, checkmarkColor = scheme.primary)
        } else {
          CheckboxDefaults.colors()
        },
        modifier = Modifier.padding(4.dp),
      )
    }
    Text(
      stringResource(category.title()),
      style = MaterialTheme.typography.titleSmall,
      color = content,
      modifier = Modifier.padding(start = 12.dp, end = 8.dp, top = 8.dp),
    )
    Spacer(Modifier.weight(1f))
    Row(
      Modifier.fillMaxWidth()
        .then(
          if (onOpen == null) Modifier
          else Modifier.clickable(role = Role.Button, onClick = onOpen),
        )
        .heightIn(min = 40.dp)
        .padding(start = 12.dp, end = 10.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Text(count, Modifier.weight(1f), style = MaterialTheme.typography.bodySmall, color = content)
      if (onOpen != null) {
        Icon(painterResource(AppIcons.ExpandMore),
          stringResource(if (open) R.string.picker_hide_apps else R.string.picker_show_apps),
          Modifier.size(22.dp).rotate(turn),
          tint = content,
        )
      }
    }
  }
}

/** The curves where an open tile widens into its panel, outside its two bottom corners. */
private fun DrawScope.drawFillets(color: Color, r: Float, start: Boolean, end: Boolean) {
  val ltr = layoutDirection == LayoutDirection.Ltr
  fun fillet(x: Float, side: Float) = drawPath(
    Path().apply {
      moveTo(x, size.height - r)
      quadraticTo(x, size.height, x + side * r, size.height)
      lineTo(x, size.height)
      close()
    },
    color,
  )
  if (if (ltr) start else end) fillet(0f, -1f)
  if (if (ltr) end else start) fillet(size.width, 1f)
}
