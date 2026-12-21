package io.github.teoang.haltnow.ui.profile

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.text.format.DateFormat
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import io.github.teoang.haltnow.R
import io.github.teoang.haltnow.core.BlockMode
import io.github.teoang.haltnow.core.CriticalPoint
import io.github.teoang.haltnow.core.MINUTES_PER_DAY
import io.github.teoang.haltnow.core.Permission
import io.github.teoang.haltnow.core.Profile
import io.github.teoang.haltnow.core.ProfileOption
import io.github.teoang.haltnow.core.Sites
import io.github.teoang.haltnow.core.TimeWindow
import io.github.teoang.haltnow.core.get
import io.github.teoang.haltnow.core.with
import io.github.teoang.haltnow.data.AppEntry
import io.github.teoang.haltnow.guard.AntiTamper
import io.github.teoang.haltnow.guard.NotificationGuard
import io.github.teoang.haltnow.guard.PermissionCheck
import io.github.teoang.haltnow.ui.components.AppIcon
import io.github.teoang.haltnow.ui.components.ChangeText
import io.github.teoang.haltnow.ui.components.Format
import io.github.teoang.haltnow.ui.components.Group
import io.github.teoang.haltnow.ui.components.SectionHeader
import io.github.teoang.haltnow.ui.components.SplitSwitchSettingRow
import io.github.teoang.haltnow.ui.components.SwitchSettingRow
import kotlinx.coroutines.delay
import io.github.teoang.haltnow.ui.home.MissingPermissionsCard
import io.github.teoang.haltnow.ui.startActivitySafely
import java.util.UUID
import io.github.teoang.haltnow.ui.components.segmentTick
import io.github.teoang.haltnow.ui.components.TimePickerTicks
import io.github.teoang.haltnow.ui.components.LocalHaptics
import android.view.HapticFeedbackConstants

/** Slot for the waiting-change card under an element; empty in the wizard (nothing waits there). */
typealias StatusSlot = @Composable (field: String) -> Unit

val NoStatus: StatusSlot = {}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ModeSelector(mode: BlockMode, apps: Boolean, enabled: Boolean, onChange: (BlockMode) -> Unit) {
  val context = LocalContext.current
  val tick = segmentTick()
  SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
    BlockMode.entries.forEachIndexed { i, m ->
      SegmentedButton(
        selected = mode == m,
        onClick = { if (mode != m) tick(); onChange(m) },
        enabled = enabled,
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
fun SitesEditor(
  profile: Profile,
  onChange: (Profile) -> Unit,
  contentPadding: PaddingValues,
  status: StatusSlot = NoStatus,
  header: @Composable () -> Unit = {},
  waiting: Profile? = null,
  isPending: (field: String) -> Boolean = { false },
) {
  var input by remember { mutableStateOf("") }
  var error by remember { mutableStateOf(false) }
  val haptic = LocalHaptics.current
  val add = {
    val d = Sites.normalizeEntry(input)
    if (d == null) {
      haptic(HapticFeedbackConstants.REJECT)
      error = true
    } else {
      haptic(HapticFeedbackConstants.CONFIRM)
      onChange(profile.copy(sites = profile.sites + d)); input = ""; error = false
    }
  }
  LazyColumn(contentPadding = contentPadding) {
    item {
      Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        header()
        ModeSelector(profile.siteMode, apps = false, enabled = !isPending("p/${profile.id}/site_mode")) {
          onChange(profile.copy(siteMode = it))
        }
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
          IconButton(
            onClick = { onChange(profile.copy(sites = profile.sites - site)) },
            enabled = !isPending("p/${profile.id}/site/$site"),
          ) {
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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WhenEditor(
  profile: Profile,
  onChange: (Profile) -> Unit,
  status: StatusSlot = NoStatus,
  modifier: Modifier = Modifier,
  isPending: (field: String) -> Boolean = { false },
) {
  val context = LocalContext.current
  // Like every waiting change: its controls are grayed until it applies or is canceled.
  val alwaysLocked = isPending("p/${profile.id}/always")
  val windowsLocked = isPending("p/${profile.id}/windows")
  val dayNames = context.resources.getStringArray(R.array.days_short)
  // The window being edited, and true for its start, false for its end.
  var picking by remember { mutableStateOf<Pair<Int, Boolean>?>(null) }
  val tick = segmentTick()
  Column(modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
    listOf(true to R.string.when_always_long, false to R.string.when_scheduled_long).forEach { (always, label) ->
      Row(
        Modifier.fillMaxWidth().selectable(profile.alwaysOn == always, enabled = !alwaysLocked, role = Role.RadioButton) {
          if (profile.alwaysOn != always) tick()
          onChange(profile.copy(alwaysOn = always))
        }.padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        RadioButton(selected = profile.alwaysOn == always, onClick = null, enabled = !alwaysLocked)
        Text(
          stringResource(label),
          style = MaterialTheme.typography.bodyLarge,
          color = MaterialTheme.colorScheme.onSurface.copy(alpha = if (alwaysLocked) 0.38f else 1f),
          modifier = Modifier.padding(start = 12.dp),
        )
      }
    }
    status("p/${profile.id}/always")
    if (!profile.alwaysOn) {
      Text(stringResource(R.string.field_days), style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 8.dp))
      // One row, every day the same width.
      Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        (1..7).forEach { d ->
          DayToggle(dayNames[d - 1], d in profile.days, !isPending("p/${profile.id}/day/$d"), Modifier.weight(1f)) {
            onChange(profile.copy(days = if (d in profile.days) profile.days - d else profile.days + d))
          }
        }
      }
      (1..7).forEach { d -> status("p/${profile.id}/day/$d") }
      Text(stringResource(R.string.field_times), style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 8.dp))
      profile.windows.forEachIndexed { i, w ->
        Row(
          horizontalArrangement = Arrangement.spacedBy(12.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          TimeButton(stringResource(R.string.field_start), Format.minuteOfDay(context, w.startMinute), !windowsLocked, Modifier.weight(1f)) {
            picking = i to true
          }
          TimeButton(stringResource(R.string.field_end), Format.minuteOfDay(context, w.endMinute), !windowsLocked, Modifier.weight(1f)) {
            picking = i to false
          }
          if (profile.windows.size > 1) {
            IconButton(
              onClick = { onChange(profile.copy(windows = profile.windows.filterIndexed { j, _ -> j != i })) },
              enabled = !windowsLocked,
            ) {
              Icon(Icons.Rounded.Close, stringResource(R.string.remove))
            }
          }
        }
        if (w.endMinute <= w.startMinute) {
          Text(
            stringResource(R.string.when_overnight),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
      }
      OutlinedButton(enabled = !windowsLocked, onClick = {
        // The new time starts an hour after the last one ends.
        val last = profile.windows.last()
        val start = (last.endMinute + 60) % MINUTES_PER_DAY
        onChange(profile.copy(windows = profile.windows + TimeWindow(start, (start + 60) % MINUTES_PER_DAY)))
      }) {
        Icon(Icons.Rounded.Add, null)
        Text(stringResource(R.string.when_add_time), Modifier.padding(start = 8.dp))
      }
      status("p/${profile.id}/windows")
    }
  }
  picking?.let { (index, start) ->
    val w = profile.windows.getOrNull(index) ?: return@let
    val initial = if (start) w.startMinute else w.endMinute
    val tp = rememberTimePickerState(initial / 60, initial % 60, DateFormat.is24HourFormat(context))
    TimePickerTicks(tp)
    AlertDialog(
      onDismissRequest = { picking = null },
      title = { Text(stringResource(if (start) R.string.field_start else R.string.field_end)) },
      text = { TimePicker(tp) },
      confirmButton = {
        TextButton(onClick = {
          val m = tp.hour * 60 + tp.minute
          val edited = if (start) w.copy(startMinute = m) else w.copy(endMinute = m)
          onChange(profile.copy(windows = profile.windows.mapIndexed { j, old -> if (j == index) edited else old }))
          picking = null
        }) { Text(stringResource(R.string.save)) }
      },
      dismissButton = { TextButton(onClick = { picking = null }) { Text(stringResource(R.string.cancel)) } },
    )
  }
}

/** A day in the week row: no inner padding, so "Wed" fits even on narrow screens. */
@Composable
private fun DayToggle(label: String, selected: Boolean, enabled: Boolean, modifier: Modifier, onClick: () -> Unit) {
  val shape = RoundedCornerShape(8.dp)
  Surface(
    selected = selected,
    onClick = onClick,
    enabled = enabled,
    shape = shape,
    color = if (selected) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent,
    contentColor = if (selected) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
    border = if (selected) null else BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
    modifier = modifier.height(40.dp).alpha(if (enabled) 1f else 0.38f),
  ) {
    Box(contentAlignment = Alignment.Center) {
      Text(label, style = MaterialTheme.typography.labelLarge, maxLines = 1, softWrap = false)
    }
  }
}

@Composable
private fun TimeButton(label: String, value: String, enabled: Boolean, modifier: Modifier, onClick: () -> Unit) {
  OutlinedButton(onClick = onClick, enabled = enabled, modifier = modifier, contentPadding = PaddingValues(16.dp)) {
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
    Group {
      listOf(ProfileOption.HIDE_NOTIFICATIONS, ProfileOption.PAUSE_PLAYBACK, ProfileOption.DO_NOT_DISTURB).forEach { o ->
        val field = "p/${profile.id}/option/${o.name}"
        val on = profile.options.get(o)
        val locked = isPending(field)
        val set: (Boolean) -> Unit = { onChange(profile.copy(options = profile.options.with(o, it))) }
        if (o == ProfileOption.DO_NOT_DISTURB && onOpenDnd != null) {
          // Tapping the text opens Do Not Disturb's page with its display settings (#66).
          SplitSwitchSettingRow(
            title = ChangeText.optionTitle(context, o),
            subtitle = if (on) dndEffects(context, profile) else stringResource(R.string.option_dnd_desc),
            checked = on,
            enabled = !locked,
            onCheckedChange = set,
            onClick = onOpenDnd,
          )
        } else {
          SwitchSettingRow(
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

/** The parts of apps a profile blocks: YouTube Shorts and Subscriptions, Instagram Reels, WhatsApp's Updates and Communities (#27). */
@Composable
fun AppSectionsEditor(
  profile: Profile,
  onChange: (Profile) -> Unit,
  status: StatusSlot = NoStatus,
  modifier: Modifier = Modifier,
  isPending: (field: String) -> Boolean = { false },
  highlightOption: ProfileOption? = null,
  onHighlightConsumed: () -> Unit = {},
) {
  val context = LocalContext.current
  val highlightBringIntoView = remember { BringIntoViewRequester() }
  val highlight = remember { Animatable(0f) }
  LaunchedEffect(highlightOption) {
    if (highlightOption == null) return@LaunchedEffect
    delay(250)
    highlightBringIntoView.bringIntoView()
    repeat(2) {
      highlight.animateTo(1f, tween(300))
      delay(300)
      highlight.animateTo(0f, tween(450))
    }
    onHighlightConsumed()
  }
  Column(modifier) {
    // One group per app, under its name, like the sections of Settings.
    ProfileOption.entries.filter { it.group == ProfileOption.Group.APP_SECTIONS }.groupBy(::appOf).forEach { (app, options) ->
      SectionHeader(app)
      Group {
        options.forEach { o ->
          val field = "p/${profile.id}/option/${o.name}"
          SwitchSettingRow(
            title = ChangeText.optionTitle(context, o),
            subtitle = stringResource(
              when (o) {
                ProfileOption.BLOCK_SHORTS -> R.string.option_block_shorts_desc
                ProfileOption.BLOCK_YOUTUBE_SUBSCRIPTIONS -> R.string.option_block_youtube_subscriptions_desc
                ProfileOption.BLOCK_REELS -> R.string.option_block_reels_desc
                ProfileOption.BLOCK_WHATSAPP_UPDATES -> R.string.option_block_whatsapp_updates_desc
                else -> R.string.option_block_whatsapp_communities_desc
              },
            ),
            checked = profile.options.get(o),
            enabled = !isPending(field),
            onCheckedChange = { onChange(profile.copy(options = profile.options.with(o, it))) },
            modifier = if (o == highlightOption) {
              Modifier
                .bringIntoViewRequester(highlightBringIntoView)
                .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = highlight.value))
            } else {
              Modifier
            },
          )
          Column(Modifier.padding(horizontal = 16.dp)) { status(field) }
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

/** The app an App section belongs to, as its title. Brand names: not translated. */
private fun appOf(o: ProfileOption): String = when (o) {
  ProfileOption.BLOCK_SHORTS, ProfileOption.BLOCK_YOUTUBE_SUBSCRIPTIONS -> "YouTube"
  ProfileOption.BLOCK_REELS -> "Instagram"
  else -> "WhatsApp"
}

/** Opens HaltNow's notification access page. Anti-tampering lets it through while access is missing. */
fun openNotificationAccess(context: Context) {
  AntiTamper.allow(CriticalPoint.CP07_SPECIAL_ACCESS, 3 * 60_000L)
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
