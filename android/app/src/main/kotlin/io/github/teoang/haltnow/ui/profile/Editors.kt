package io.github.teoang.haltnow.ui.profile

import android.content.Context
import android.view.HapticFeedbackConstants
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSerializable
import androidx.compose.runtime.setValue
import io.github.teoang.haltnow.core.UsersOwn
import io.github.teoang.haltnow.core.sections.SectionCatalog
import io.github.teoang.haltnow.core.sections.with
import io.github.teoang.haltnow.core.sections.withException
import io.github.teoang.haltnow.diagnostics.Shown
import io.github.teoang.haltnow.ui.components.EyeButton
import io.github.teoang.haltnow.ui.components.NameText
import io.github.teoang.haltnow.ui.sections.SectionTexts
import kotlinx.serialization.Serializable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import androidx.core.content.edit
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import io.github.teoang.haltnow.R
import io.github.teoang.haltnow.core.BlockMode
import io.github.teoang.haltnow.core.FieldKeys
import io.github.teoang.haltnow.core.MINUTES_PER_DAY
import io.github.teoang.haltnow.core.Permission
import io.github.teoang.haltnow.core.Profile
import io.github.teoang.haltnow.core.ProfileOption
import io.github.teoang.haltnow.core.Sites
import io.github.teoang.haltnow.core.TimeWindow
import io.github.teoang.haltnow.core.get
import io.github.teoang.haltnow.core.with
import io.github.teoang.haltnow.guard.NotificationGuard
import io.github.teoang.haltnow.ui.components.AddRow
import io.github.teoang.haltnow.ui.components.ChangeText
import io.github.teoang.haltnow.ui.components.CollapsibleHeader
import io.github.teoang.haltnow.ui.components.DISABLED
import io.github.teoang.haltnow.ui.components.FieldShape
import io.github.teoang.haltnow.ui.components.Format
import io.github.teoang.haltnow.ui.components.Group
import io.github.teoang.haltnow.ui.components.GroupStatus
import io.github.teoang.haltnow.ui.components.LeadIcon
import io.github.teoang.haltnow.ui.components.LocalHaptics
import io.github.teoang.haltnow.ui.components.SectionHeader
import io.github.teoang.haltnow.ui.components.Segments
import io.github.teoang.haltnow.ui.components.SplitSwitchSettingRow
import io.github.teoang.haltnow.ui.components.SwitchSettingRow
import io.github.teoang.haltnow.ui.components.TimeDialog
import io.github.teoang.haltnow.ui.components.groupCard
import io.github.teoang.haltnow.ui.components.haltFieldColors
import io.github.teoang.haltnow.ui.components.rememberToggleWithHaptic
import io.github.teoang.haltnow.ui.components.segmentTick
import io.github.teoang.haltnow.ui.components.weekShapes
import io.github.teoang.haltnow.ui.home.MissingPermissionsCard
import io.github.teoang.haltnow.ui.theme.LocalHaltColors
import kotlinx.coroutines.delay
import io.github.teoang.haltnow.ui.components.AppIcons
import androidx.compose.ui.res.painterResource

/** Slot for the waiting-change card under an element; empty in the wizard (nothing waits there). */
typealias StatusSlot = @Composable (field: String) -> Unit

val NoStatus: StatusSlot = {}

// The field needs the real name; what it shows of it is up to Shown.
@OptIn(UsersOwn::class)
@Composable
fun NameEditor(
  profile: Profile,
  onChange: (Profile) -> Unit,
  modifier: Modifier = Modifier,
  autoFocus: Boolean = true,
  emoji: String? = Shown.emoji(profile),
  container: Color = LocalHaltColors.current.card,
) {
  val hidden = if (Shown.isOn) Shown.ofField(profile) else null
  val isShown = hidden == null || Shown.isShown(hidden)
  val focus = remember { FocusRequester() }
  if (autoFocus) LaunchedEffect(Unit) { focus.requestFocus() }
  var field by rememberSaveable(stateSaver = TextFieldValue.Saver) { mutableStateOf(TextFieldValue(profile.name, TextRange(profile.name.length))) }
  if (field.text != profile.name) {
    field = TextFieldValue(profile.name, TextRange(profile.name.length))
  }
  TextField(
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
    visualTransformation = Shown.typed(isShown),
    keyboardOptions = Shown.keyboard(KeyboardOptions(capitalization = KeyboardCapitalization.Sentences), isShown),
    trailingIcon = hidden?.let { { EyeButton(isShown, { on -> Shown.show(it, on) }) } },
    textStyle = MaterialTheme.typography.headlineSmall,
    // The icon picked below, inside the field: how the profile will look in the list.
    leadingIcon = emoji?.takeIf { it.isNotEmpty() }?.let { e ->
      { ProfileIconImage(e, 32.dp, Modifier.padding(start = 16.dp, end = 8.dp), filled = true, tint = MaterialTheme.colorScheme.primary) }
    },
    shape = MaterialTheme.shapes.extraLarge,
    colors = haltFieldColors(container),
    modifier = modifier.fillMaxWidth().focusRequester(focus)
      .border(2.5.dp, MaterialTheme.colorScheme.primary, MaterialTheme.shapes.extraLarge),
  )
}

@OptIn(UsersOwn::class)
@Composable
fun SitesEditor(
  profile: Profile,
  onChange: (Profile) -> Unit,
  contentPadding: PaddingValues,
  status: StatusSlot = NoStatus,
  header: @Composable () -> Unit = {},
  waiting: Profile? = null,
  isPending: (field: String) -> Boolean = { false },
) {
  var input by rememberSaveable { mutableStateOf("") }
  var error by rememberSaveable { mutableStateOf(false) }
  var isShown by rememberSaveable { mutableStateOf(!Shown.isOn) }
  val haptic = LocalHaptics.current
  val add = {
    val d = Sites.normalizeEntry(input)
    if (d == null) {
      haptic(HapticFeedbackConstants.REJECT)
      error = true
    } else {
      haptic(HapticFeedbackConstants.CONFIRM)
      // One typed for all to see stays so.
      if (Shown.isOn && isShown) Shown.show(Shown.ofSite(d))
      onChange(profile.copy(sites = profile.sites + d)); input = ""; error = false
    }
  }
  val current = profile.sites.sorted()
  val removed = waiting?.sites.orEmpty().minus(profile.sites).sorted()
  val total = current.size + removed.size
  val only = profile.siteMode == BlockMode.ONLY_THESE
  val tick = segmentTick()
  LazyColumn(contentPadding = contentPadding) {
    item {
      Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        header()
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          TextField(
            value = input,
            onValueChange = { input = it.trim(); error = false },
            placeholder = { Text("example.com") },
            leadingIcon = { Icon(painterResource(AppIcons.Language), null) },
            isError = error,
            supportingText = if (error) ({ Text(stringResource(R.string.site_invalid)) }) else null,
            singleLine = true,
            visualTransformation = Shown.typed(isShown || !Shown.isOn),
            keyboardOptions = Shown.keyboard(KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Done), isShown || !Shown.isOn),
            trailingIcon = if (Shown.isOn) ({ EyeButton(isShown, { isShown = it }) }) else null,
            keyboardActions = KeyboardActions(onDone = { if (input.isNotBlank()) add() }),
            shape = FieldShape,
            colors = haltFieldColors(),
            modifier = Modifier.weight(1f),
          )
          Button(onClick = add, enabled = input.isNotBlank(), modifier = Modifier.heightIn(min = 56.dp)) { Text(stringResource(R.string.add)) }
        }
        // Only here: for the exceptions a whole website is what makes sense.
        if (only) {
          Text(
            stringResource(R.string.sites_hint),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 6.dp),
          )
        }
      }
    }
    if (total > 0) item { Spacer(Modifier.height(12.dp)) }
    itemsIndexed(current, key = { _, it -> it }) { i, site ->
      val siteField = FieldKeys.site(profile.id, site)
      Column(Modifier.groupCard(i, total)) {
        SiteRow(site) {
          IconButton(
            onClick = { onChange(profile.copy(sites = profile.sites - site)) },
            enabled = !isPending(siteField),
          ) {
            Icon(painterResource(AppIcons.Close), stringResource(R.string.remove))
          }
        }
        Column(Modifier.padding(horizontal = 14.dp)) { status(siteField) }
      }
    }
    // Removed, but still in force while the removal waits: its status and Cancel stay visible.
    itemsIndexed(removed, key = { _, it -> "waiting/$it" }) { i, site ->
      Column(Modifier.groupCard(current.size + i, total)) {
        SiteRow(site)
        Column(Modifier.padding(start = 14.dp, end = 14.dp, bottom = 8.dp)) { status(FieldKeys.site(profile.id, site)) }
      }
    }
    // Always here, also without websites: all but none is every website.
    item(key = "mode") {
      SectionHeader(stringResource(R.string.sites_mode))
      Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Segments(
          labels = listOf(stringResource(R.string.sites_only), stringResource(R.string.sites_except)),
          selected = if (only) 0 else 1,
          onSelect = { i ->
            val mode = if (i == 0) BlockMode.ONLY_THESE else BlockMode.ALL_EXCEPT
            if (profile.siteMode != mode) tick()
            onChange(profile.copy(siteMode = mode))
          },
        )
        status(FieldKeys.siteMode(profile.id))
        Text(
          stringResource(
            when {
              only && current.isEmpty() -> R.string.sites_result_none
              only -> R.string.sites_result_only
              current.isEmpty() -> R.string.sites_result_all
              else -> R.string.sites_result_except
            },
          ),
          style = MaterialTheme.typography.bodyMedium,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          modifier = Modifier.padding(horizontal = 6.dp),
        )
        Text(
          stringResource(R.string.sites_browsers_note),
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          modifier = Modifier.padding(start = 6.dp, end = 6.dp, top = 12.dp),
        )
      }
    }
  }
}

@Composable
private fun SiteRow(site: String, trailing: @Composable () -> Unit = {}) {
  Row(
    Modifier.fillMaxWidth().heightIn(min = 64.dp).padding(start = 14.dp, end = 6.dp),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(14.dp),
  ) {
    LeadIcon(AppIcons.Language, tone = LocalHaltColors.current.icons.other)
    NameText(
      Shown.site(site),
      style = MaterialTheme.typography.titleMedium,
      color = MaterialTheme.colorScheme.onSurface,
      modifier = Modifier.weight(1f),
    )
    trailing()
  }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WhenEditor(
  profile: Profile,
  onChange: (Profile) -> Unit,
  status: StatusSlot = NoStatus,
  modifier: Modifier = Modifier,
  waiting: List<String> = emptyList(),
) {
  val context = LocalContext.current
  // While a change waits only its switch or button is locked. Times stay open: each one waits on
  // its own, and editing it again replaces its change.
  val alwaysField = FieldKeys.alwaysOn(profile.id)
  val dayNames = stringArrayResource(R.array.days_short)
  val weekDays = remember(LocalConfiguration.current) { Format.weekDays() }
  // The time being added (null index) or edited, and whether its start is chosen. Saved only with
  // both: half an edit could block at once, and correcting it would wait for the Time Delay.
  var picking by rememberSerializable { mutableStateOf<TimePick?>(null) }
  val tick = segmentTick()
  Column(modifier) {
    Column(Modifier.padding(horizontal = 16.dp)) {
      Segments(
        labels = listOf(stringResource(R.string.when_always), stringResource(R.string.when_scheduled)),
        selected = if (profile.alwaysOn) 0 else 1,
        onSelect = { i ->
          val always = i == 0
          if (profile.alwaysOn != always) tick()
          onChange(profile.copy(alwaysOn = always))
        },
        enabled = alwaysField !in waiting,
      )
      status(alwaysField)
    }
    if (!profile.alwaysOn) {
      SectionHeader(stringResource(R.string.field_days))
      // The bar of the profile cards, tall enough to tap.
      Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
        weekDays.forEachIndexed { i, d ->
          DayToggle(dayNames[d - 1], d in profile.days, FieldKeys.day(profile.id, d) !in waiting, DayShapes[i], Modifier.weight(1f)) {
            onChange(profile.copy(days = if (d in profile.days) profile.days - d else profile.days + d))
          }
        }
      }
      Column(Modifier.padding(horizontal = 16.dp)) { weekDays.forEach { d -> status(FieldKeys.day(profile.id, d)) } }
      SectionHeader(stringResource(R.string.field_times))
      Group {
        profile.windows.forEachIndexed { i, w ->
          Column(Modifier.padding(horizontal = 14.dp, vertical = 11.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
              TimeButton(stringResource(R.string.field_start), Format.minuteOfDay(context, w.startMinute), Modifier.weight(1f)) {
                picking = TimePick(i, w)
              }
              TimeButton(stringResource(R.string.field_end), Format.minuteOfDay(context, w.endMinute), Modifier.weight(1f)) {
                picking = TimePick(i, w)
              }
              if (profile.windows.size > 1) {
                IconButton(
                  onClick = { onChange(profile.copy(windows = profile.windows.filterIndexed { j, _ -> j != i })) },
                  modifier = Modifier.width(40.dp),
                ) {
                  Icon(painterResource(AppIcons.Close), stringResource(R.string.remove))
                }
              }
            }
            if (w.endMinute <= w.startMinute) {
              Text(
                stringResource(R.string.when_overnight),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 6.dp, top = 6.dp),
              )
            }
          }
        }
        AddRow(stringResource(R.string.when_add_time)) {
          // It proposes an hour after the last one ends, or the default window.
          val next = profile.windows.lastOrNull()?.let { last ->
            val start = (last.endMinute + 60) % MINUTES_PER_DAY
            TimeWindow(start, (start + 60) % MINUTES_PER_DAY)
          } ?: TimeWindow(9 * 60, 18 * 60)
          picking = TimePick(null, next)
        }
        // Together at the end: a time waiting to be removed has no row any more.
        GroupStatus { waiting.filter { it.startsWith(FieldKeys.windows(profile.id)) }.forEach { key(it) { status(it) } } }
      }
    }
  }
  picking?.let { (index, w, hasStart) ->
    key(hasStart) {
      TimeDialog(
        initial = if (hasStart) w.endMinute else w.startMinute,
        title = stringResource(if (hasStart) R.string.field_end else R.string.field_start),
        confirm = stringResource(if (hasStart) R.string.save else R.string.next),
        onDismiss = { picking = null },
        onPicked = { m ->
          if (hasStart) {
            val new = w.copy(endMinute = m)
            val windows = if (index == null) profile.windows + new else profile.windows.mapIndexed { i, old -> if (i == index) new else old }
            onChange(profile.copy(windows = windows.distinct()))
            picking = null
          } else {
            // A new one ends an hour later until its end is chosen.
            picking = TimePick(index, TimeWindow(m, if (index == null) (m + 60) % MINUTES_PER_DAY else w.endMinute), hasStart = true)
          }
        },
      )
    }
  }
}

@Serializable
private data class TimePick(val index: Int?, val window: TimeWindow, val hasStart: Boolean = false)

private val DayHeight = 48.dp
private val DayShapes = weekShapes(DayHeight)

/** A day in the week row: no inner padding, so "Wed" fits even on narrow screens. */
@Composable
private fun DayToggle(label: String, selected: Boolean, enabled: Boolean, shape: Shape, modifier: Modifier, onClick: () -> Unit) {
  val colors = MaterialTheme.colorScheme
  val toggle = rememberToggleWithHaptic { onClick() }
  Surface(
    selected = selected,
    onClick = { toggle(!selected) },
    enabled = enabled,
    shape = shape,
    color = if (selected) colors.primary else LocalHaltColors.current.neutral,
    contentColor = if (selected) colors.onPrimary else colors.onSurface,
    modifier = modifier.height(DayHeight).alpha(if (enabled) 1f else DISABLED),
  ) {
    Box(contentAlignment = Alignment.Center) {
      Text(label, style = MaterialTheme.typography.labelLarge, maxLines = 1, softWrap = false)
    }
  }
}

@Composable
private fun TimeButton(label: String, value: String, modifier: Modifier, onClick: () -> Unit) {
  Surface(
    onClick = onClick,
    shape = MaterialTheme.shapes.medium,
    color = LocalHaltColors.current.field,
    contentColor = MaterialTheme.colorScheme.onSurface,
    modifier = modifier,
  ) {
    Column(Modifier.padding(vertical = 12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
      Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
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
    Group {
      listOf(ProfileOption.HIDE_NOTIFICATIONS, ProfileOption.PAUSE_PLAYBACK, ProfileOption.DO_NOT_DISTURB).forEach { o ->
        val field = FieldKeys.option(profile.id, o)
        val on = profile.options.get(o)
        val locked = isPending(field)
        val set: (Boolean) -> Unit = { onChange(profile.copy(options = profile.options.with(o, it))) }
        if (o == ProfileOption.DO_NOT_DISTURB && onOpenDnd != null) {
          // Tapping the text opens Do Not Disturb's page with its display settings (#66).
          SplitSwitchSettingRow(
            icon = AppIcons.DoNotDisturbOn,
            title = ChangeText.optionTitle(context, o),
            subtitle = if (on) dndEffects(context, profile) else stringResource(R.string.option_dnd_desc),
            checked = on,
            enabled = !locked,
            onCheckedChange = set,
            onClick = onOpenDnd,
          )
        } else {
          SwitchSettingRow(
            icon = when (o) {
              ProfileOption.HIDE_NOTIFICATIONS -> AppIcons.NotificationsOff
              ProfileOption.PAUSE_PLAYBACK -> AppIcons.Pause
              else -> AppIcons.DoNotDisturbOn
            },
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
        GroupStatus { status(field) }
      }
    }
  }
}

/** The apps closed in App sections, by name: kept on this phone, for every profile. All open at first. */
private class ClosedSectionApps(context: Context) {
  private val prefs = context.createDeviceProtectedStorageContext().getSharedPreferences("app_sections", Context.MODE_PRIVATE)
  var names by mutableStateOf(prefs.getStringSet(KEY, null).orEmpty().toSet())
    private set

  /** Opens the app of [section] (`AppSection.id`). */
  fun open(section: String?) {
    val name = SectionCatalog.byId(section ?: return)?.app?.name
    if (name != null && name in names) set(name, isClosed = false)
  }

  fun set(name: String, isClosed: Boolean) {
    names = if (isClosed) names + name else names - name
    prefs.edit { putStringSet(KEY, names) }
  }

  private companion object {
    const val KEY = "closed"
  }
}

/** The parts of apps a profile blocks, from [SectionCatalog] (#27). */
@Composable
fun AppSectionsEditor(
  profile: Profile,
  onChange: (Profile) -> Unit,
  status: StatusSlot = NoStatus,
  modifier: Modifier = Modifier,
  isPending: (field: String) -> Boolean = { false },
  /** The section to scroll to and highlight (`AppSection.id`). */
  highlight: String? = null,
  onHighlightConsumed: () -> Unit = {},
  /** What the user adds by themselves. Not while a profile is being made: it's chosen in the app, for a saved one. */
  custom: (@Composable () -> Unit)? = null,
) {
  val context = LocalContext.current
  // What the page was opened for is in sight from the start.
  val closed = remember { ClosedSectionApps(context).apply { open(highlight) } }
  val highlightBringIntoView = remember { BringIntoViewRequester() }
  val highlightAlpha = remember { Animatable(0f) }
  LaunchedEffect(highlight) {
    if (highlight == null) return@LaunchedEffect
    closed.open(highlight)
    delay(250)
    highlightBringIntoView.bringIntoView()
    repeat(2) {
      highlightAlpha.animateTo(1f, tween(300))
      delay(300)
      highlightAlpha.animateTo(0f, tween(450))
    }
    onHighlightConsumed()
  }
  Column(modifier) {
    Text(
      stringResource(R.string.app_section_not_on_website),
      style = MaterialTheme.typography.bodyMedium,
      color = MaterialTheme.colorScheme.error,
      modifier = Modifier.padding(start = 22.dp, end = 22.dp, top = 8.dp),
    )
    custom?.invoke()
    // One group per app, under its name, like the sections of Settings.
    SectionCatalog.all.groupBy { it.app }.forEach { (app, sections) ->
      val isOpen = app.name !in closed.names
      CollapsibleHeader(app.name, isOpen, onToggle = { closed.set(app.name, isOpen) })
      AnimatedVisibility(isOpen, enter = expandVertically() + fadeIn(), exit = shrinkVertically() + fadeOut()) {
        Group {
          for (s in sections) {
            val rule = profile.sections[s.id]
            val field = FieldKeys.section(profile.id, s.id)
            SectionSwitch(
              SectionTexts.option(s),
              checked = rule != null,
              enabled = !isPending(field),
              onWebsite = s.website != null,
              onChange = { onChange(profile.copy(sections = profile.sections.with(s.id, it))) },
              modifier = if (s.id != highlight) Modifier
              else Modifier
                .bringIntoViewRequester(highlightBringIntoView)
                .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = highlightAlpha.value)),
            )
            GroupStatus { status(field) }
            if (rule == null) continue
            for (e in s.exceptions) {
              val exceptionField = FieldKeys.sectionException(profile.id, s.id, e.id)
              SectionSwitch(
                SectionTexts.option(s, e),
                checked = e.id in rule.exceptions,
                enabled = !isPending(exceptionField),
                // What can stay available is only told apart in the app.
                onWebsite = false,
                onChange = { onChange(profile.copy(sections = profile.sections.withException(s.id, e.id, it))) },
                modifier = Modifier.padding(start = 16.dp),
              )
              GroupStatus { status(exceptionField) }
            }
          }
        }
      }
    }
    Text(
      stringResource(R.string.app_sections_footer),
      style = MaterialTheme.typography.bodyMedium,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
      modifier = Modifier.padding(horizontal = 32.dp, vertical = 16.dp),
    )
  }
}

@Composable
private fun SectionSwitch(
  option: SectionTexts.Option,
  checked: Boolean,
  enabled: Boolean,
  onWebsite: Boolean,
  onChange: (Boolean) -> Unit,
  modifier: Modifier,
) = SwitchSettingRow(
  title = stringResource(option.title),
  subtitle = stringResource(option.description),
  checked = checked,
  enabled = enabled,
  footnote = !onWebsite,
  onCheckedChange = onChange,
  modifier = modifier,
)
