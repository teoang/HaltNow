package io.github.teoang.haltnow.core

import io.github.teoang.haltnow.core.sections.AppSection
import io.github.teoang.haltnow.core.sections.CustomSection
import io.github.teoang.haltnow.core.sections.SectionRule
import kotlinx.serialization.EncodeDefault
import kotlinx.serialization.EncodeDefault.Mode.NEVER
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.descriptors.PrimitiveKind
import kotlinx.serialization.descriptors.PrimitiveSerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import kotlinx.serialization.json.JsonDecoder
import kotlinx.serialization.json.jsonArray

const val MINUTES_PER_DAY = 24 * 60
const val SECOND_MS = 1_000L
const val MINUTE_MS = 60_000L
const val HOUR_MS = 3_600_000L

/** The longest wait before opening an app. */
const val MIN_PAUSE_SECONDS = 5
const val MAX_PAUSE_SECONDS = 60

/** What `Longer each open` adds each time. */
const val LONGER_PAUSE_SECONDS = 5

/** The times `Ask each time` offers, unless changed: always three, in order. */
val DEFAULT_STAY_MINUTES = listOf(5, 10, 15)
const val MAX_STAY_MINUTES = 60
const val DEFAULT_FIXED_STAY_MINUTES = 15

const val EMERGENCY_MIN_SECONDS = 1
const val EMERGENCY_DEFAULT_SECONDS = 30
const val EMERGENCY_MAX_SECONDS = 60
const val EMERGENCY_MIN_COOLDOWN_HOURS = 1
const val EMERGENCY_DEFAULT_COOLDOWN_HOURS = 12
const val EMERGENCY_MAX_COOLDOWN_HOURS = 24

val DUMBPHONE_DEFAULT_DURATIONS = listOf(15, 30, 60, 180)
const val DUMBPHONE_MIN_MINUTES = 5
const val DUMBPHONE_MAX_MINUTES = MINUTES_PER_DAY
val DUMBPHONE_OPTIONS = listOf(
  ProfileOption.HIDE_NOTIFICATIONS,
  ProfileOption.DO_NOT_DISTURB,
  ProfileOption.PAUSE_PLAYBACK,
)
/** Display settings enabled by default for Dumbphone mode's Do Not Disturb. */
val DUMBPHONE_DEFAULT_DND = mapOf(
  DndKey.GRAYSCALE to 1,
  DndKey.KEEP_SCREEN_DARK to 1,
  DndKey.DIM_WALLPAPER to 1,
  DndKey.DARK_THEME to 1,
)

/** Different places in all the profiles together: Google watches at most 100 geofences per app. */
const val MAX_PLACES = 100

@Serializable
enum class BlockMode {
  /** Block the listed items. */
  ONLY_THESE,

  /** Block everything except the listed items. */
  ALL_EXCEPT,
}

@Serializable
enum class ThemeMode { SYSTEM, LIGHT, DARK }

/** The character that keeps the user company, chosen in Settings. */
@Serializable(with = MascotSerializer::class)
enum class Mascot { HAL, PIP, VOLT, NOVA }

/** Maps older mascot names (`BLOB`, `FUZZY`, `MOCHI`) and unknown values cleanly on decode. */
object MascotSerializer : KSerializer<Mascot> {
  override val descriptor = PrimitiveSerialDescriptor("Mascot", PrimitiveKind.STRING)
  override fun serialize(encoder: Encoder, value: Mascot) = encoder.encodeString(value.name)
  override fun deserialize(decoder: Decoder): Mascot = when (decoder.decodeString()) {
    "HAL", "BLOB" -> Mascot.HAL
    "PIP" -> Mascot.PIP
    "VOLT", "FUZZY" -> Mascot.VOLT
    "NOVA", "MOCHI" -> Mascot.NOVA
    else -> Mascot.HAL
  }
}

/** Daily limit kinds, derived from a profile's rules. Counters only count use while the profile is on. */
@Serializable
enum class LimitKind { MINUTES_PER_APP, OPENS_PER_APP, MINUTES_ALL_APPS, MINUTES_PER_CATEGORY, OPENS_PER_CATEGORY }

@Serializable
data class Limit(
  val id: String,
  val kind: LimitKind,
  /** Package for per-app limits, null for [LimitKind.MINUTES_ALL_APPS]. */
  val packageName: String? = null,
  /** Minutes or opens per day. */
  val amount: Int,
  /** Category id for per-category limits: the category's apps share them. */
  val category: String? = null,
)

/** How a profile's places restrict it. */
@Serializable
enum class PlaceMode {
  /** Block while inside any of the places. */
  BLOCK_HERE,

  /** Block while outside all of the places. */
  BLOCK_EVERYWHERE_BUT_HERE,
}

/**
 * A profile's copy of a shared place (#79). [identity] identifies the place across profiles:
 * renaming it ([RenamePlace]) or changing its center or radius ([EditPlace]) updates every
 * profile that uses it. Copies saved by older versions can still differ until the next edit.
 */
@Serializable
data class Place(
  @property:UsersOwn val label: String,
  @property:UsersOwn val latitude: Double,
  @property:UsersOwn val longitude: Double,
  val radiusMeters: Int,
  val id: String = "",
) {
  /** Shared identity across profiles; legacy places without an id fall back to coordinates. */
  fun identity(): String = id.ifEmpty { "$latitude,$longitude" }

  /** This place with the center and radius of [other]. */
  fun shapedLike(other: Place) =
    copy(latitude = other.latitude, longitude = other.longitude, radiusMeters = other.radiusMeters)

  fun sameShape(other: Place) = sameCenter(other) && radiusMeters == other.radiusMeters

  fun sameCenter(other: Place) = latitude == other.latitude && longitude == other.longitude

  fun matchesName(other: String): Boolean = label.trim().equals(other.trim(), ignoreCase = true)
}

/** Options that apply while the profile blocks. */
@Serializable
data class ProfileOptions(
  val blockNewApps: Boolean = false,
  val hideNotifications: Boolean = false,
  val doNotDisturb: Boolean = false,
  val pausePlayback: Boolean = false,
  /** The Do Not Disturb mode's display settings that differ from Android's defaults (#64, #66). */
  @Serializable(with = DndSettingsSerializer::class)
  val dndSettings: Map<DndKey, Int> = emptyMap(),
)

/** What happens to the apps a profile has no rule for. */
@Serializable
enum class AppAccess { ALLOWED, BLOCKED }

/**
 * One app's rule in a profile: blocked, limited or allowed. A limited app has at least one of the
 * four amounts or [grayscale], each on its own: a daily limit isn't needed for the others.
 * What is off isn't saved: a profile can have hundreds of rules, read at every start.
 */
@OptIn(ExperimentalSerializationApi::class)
@Serializable
data class AppRule(
  val access: Access,
  /** For [Access.LIMITED]: minutes a day, null for no time limit. */
  @EncodeDefault(NEVER) val minutes: Int? = null,
  /** For [Access.LIMITED]: opens a day, null for no opens limit. */
  @EncodeDefault(NEVER) val opens: Int? = null,
  /** For [Access.LIMITED]: seconds to wait before each opening, null for none. */
  @EncodeDefault(NEVER) val pauseSeconds: Int? = null,
  /**
   * For [Access.LIMITED]: `Time per use`. Once the time of a use is over, the app is blocked for
   * these minutes ([Openings.UNTIL_TOMORROW] at most). Null for no time per use.
   */
  @EncodeDefault(NEVER) val breakMinutes: Int? = null,
  /** The times to choose from when it asks, in minutes. */
  val stayMinutes: List<Int> = DEFAULT_STAY_MINUTES,
  /** The time of every use, in minutes. Null asks each time, among [stayMinutes]. */
  @EncodeDefault(NEVER) val fixedStayMinutes: Int? = null,
  /** `Longer each open`: every wait gone through in the day adds [LONGER_PAUSE_SECONDS] to the next. */
  @EncodeDefault(NEVER) val longerPause: Boolean = false,
  /** The screen is black and white while the app is on it. */
  @EncodeDefault(NEVER) val grayscale: Boolean = false,
  /** What the app plays counts as use, with the screen off or in another app too. */
  @EncodeDefault(NEVER) val countPlayback: Boolean = false,
) {
  /** Whether nothing is limited, waited for, asked or changed: like no rule. */
  val isEmpty: Boolean get() = access == Access.LIMITED && !grayscale && LimitAmount.entries.all { it.of(this) == null }

  /** The longest a use can last. */
  val longestStay: Int get() = fixedStayMinutes ?: stayMinutes.max()

  @Serializable
  enum class Access { BLOCKED, LIMITED, ALLOWED }

  companion object {
    val BLOCKED = AppRule(Access.BLOCKED)
    val ALLOWED = AppRule(Access.ALLOWED)
    fun limited(minutes: Int?, opens: Int?) = AppRule(Access.LIMITED, minutes, opens)
  }
}

/**
 * A time of day the profile blocks, from [startMinute] to [endMinute]. When [endMinute] <=
 * [startMinute] it crosses midnight and belongs to the day it starts on; equal values mean 24 h.
 */
@Serializable
data class TimeWindow(val startMinute: Int, val endMinute: Int)

/**
 * A profile: what to block (apps, websites, limits) and when (always while on, or on [days]
 * during its [windows], optionally only in or out of its [places]).
 *
 * Apps: each app in [appRules] is blocked, limited or allowed; an app without a rule follows
 * its category's rule in [categoryRules], and every other app follows [otherApps]. The more
 * specific rule always wins, but limits add up: an app limited on its own in a limited category
 * has both ([Profile.countsToward]). [screenTimeMinutes] caps the time in all apps together.
 *
 * Days use ISO numbering (1 = Monday … 7 = Sunday).
 */
@Serializable
data class Profile(
  val id: String,
  @property:UsersOwn val name: String,
  val enabled: Boolean = false,
  val otherApps: AppAccess = AppAccess.ALLOWED,
  val appRules: Map<String, AppRule> = emptyMap(),
  /** Per category id (see [AppCategory]). */
  val categoryRules: Map<String, CategoryRule> = emptyMap(),
  /** Minutes a day in all apps together, null for no limit. */
  val screenTimeMinutes: Int? = null,
  val siteMode: BlockMode = BlockMode.ONLY_THESE,
  @property:UsersOwn val sites: Set<String> = emptySet(),
  val alwaysOn: Boolean = false,
  val days: Set<Int> = (1..5).toSet(),
  /** At least one; they may overlap. */
  val windows: List<TimeWindow> = listOf(TimeWindow(9 * 60, 18 * 60)),
  /** An emoji chosen for the profile, shown next to its name. */
  @property:UsersOwn val emoji: String? = null,
  /** No places: the profile isn't tied to a place. */
  val places: List<Place> = emptyList(),
  val placeMode: PlaceMode = PlaceMode.BLOCK_HERE,
  val options: ProfileOptions = ProfileOptions(),
  /** The parts of apps to block, by [AppSection.id]. Ids this version does not know are kept. */
  val sections: Map<String, SectionRule> = emptyMap(),
  /** The parts of apps the user chose by themselves (BETA). */
  val customSections: List<CustomSection> = emptyList(),
  /** This profile alone stops blocking for a while; the switch stays on. Cleared when it is turned off. */
  val pause: Pause? = null,
  /** `Open instead`: the apps offered when this profile blocks something, at most [MAX_OPEN_INSTEAD]. */
  val openInstead: List<String> = emptyList(),
  /** `Your reason`: why the user made this profile, shown when it blocks something. At most [MAX_REASON] long. */
  @property:UsersOwn val reason: String? = null,
  /** `Check in`: after how many minutes in an app to ask whether to go on ([CheckIns]). Null for never. */
  val checkInMinutes: Int? = null,
) {
  /** The daily limits in force: each limited app's, and the screen time. */
  fun dailyLimits(): List<Limit> = buildList {
    for ((pkg, r) in appRules) {
      if (r.access != AppRule.Access.LIMITED) continue
      r.minutes?.let { add(Limit("app/$pkg/minutes", LimitKind.MINUTES_PER_APP, pkg, it)) }
      r.opens?.let { add(Limit("app/$pkg/opens", LimitKind.OPENS_PER_APP, pkg, it)) }
    }
    for ((cat, c) in categoryRules) {
      if (c.rule.access != AppRule.Access.LIMITED) continue
      c.rule.minutes?.let { add(Limit("cat/$cat/minutes", LimitKind.MINUTES_PER_CATEGORY, amount = it, category = cat)) }
      c.rule.opens?.let { add(Limit("cat/$cat/opens", LimitKind.OPENS_PER_CATEGORY, amount = it, category = cat)) }
    }
    screenTimeMinutes?.let { add(Limit(SCREEN_TIME_LIMIT_ID, LimitKind.MINUTES_ALL_APPS, null, it)) }
  }

  fun hasLimits(): Boolean =
    screenTimeMinutes != null || appRules.values.any { it.access == AppRule.Access.LIMITED } ||
      categoryRules.values.any { it.rule.access == AppRule.Access.LIMITED }

  /** Whether an option or a limit works only with notification access. */
  val needsNotificationAccess: Boolean
    get() = options.hideNotifications || options.doNotDisturb || options.pausePlayback || limitsNeedNotificationAccess

  val limitsNeedNotificationAccess: Boolean get() = hasLimitOption(LimitOption.GRAYSCALE) || hasLimitOption(LimitOption.COUNT_PLAYBACK)

  /** Whether some app or category has [option] on, and it does something there. */
  fun hasLimitOption(option: LimitOption): Boolean =
    (appRules.values + categoryRules.values.map { it.rule }).any { it.access == AppRule.Access.LIMITED && option.isOn(it) }

  /** The rule for apps with no rule of their own and no category rule. */
  val otherRule: AppRule get() = if (otherApps == AppAccess.BLOCKED) AppRule.BLOCKED else AppRule.ALLOWED

  /**
   * The limited category whose shared limits [pkg] uses up, null when none. An app with limits of
   * its own has both. One that is [CategoryRule.stillCounted] doesn't follow the limits any more.
   */
  fun countsToward(pkg: String): String? {
    if (categoryRules.isEmpty()) return null
    val cat = Categories.of(pkg) ?: return null
    val c = categoryRules[cat]?.takeIf { it.rule.access == AppRule.Access.LIMITED } ?: return null
    val own = appRules[pkg]
    val follows = pkg !in c.except && (own == null || own.access == AppRule.Access.LIMITED)
    return cat.takeIf { follows || pkg in c.stillCounted && ruleFor(pkg).access == AppRule.Access.BLOCKED }
  }

  /** The category whose rule [pkg] follows, null when it has its own rule or none applies. */
  fun categoryFor(pkg: String): String? {
    if (pkg in appRules || categoryRules.isEmpty()) return null
    val cat = Categories.of(pkg) ?: return null
    val c = categoryRules[cat] ?: return null
    return cat.takeIf { pkg !in c.except }
  }

  /** The rule [pkg] follows: its own, its category's, or the one for other apps. */
  fun ruleFor(pkg: String): AppRule =
    appRules[pkg] ?: categoryFor(pkg)?.let { categoryRules.getValue(it).rule } ?: otherRule

  /** A new disabled copy of this profile (all rules, schedule, places and options kept; pause cleared). */
  fun duplicate(newId: String, newName: String, newEmoji: String? = emoji): Profile =
    copy(id = newId, name = newName.trim(), emoji = newEmoji, enabled = false, pause = null, customSections = customSections.filterNot { it.isTest })

  companion object {
    const val SCREEN_TIME_LIMIT_ID = "screen_time"
  }
}

/** Dumbphone mode: everything except [allowed] is blocked until [endsAt]. */
@Serializable
data class QuickBlock(
  val endsAt: Long,
  val allowed: Set<String> = emptySet(),
)

/**
 * User configuration for Dumbphone mode.
 *
 * [allowedApps] is null until customized, in which case the platform defaults (messages and maps)
 * apply; always-allowed system apps (such as the dialer) remain available regardless.
 */
@Serializable
data class DumbphoneSettings(
  val allowedApps: Set<String>? = null,
  val durations: List<Int> = DUMBPHONE_DEFAULT_DURATIONS,
  val hideNotifications: Boolean = true,
  val doNotDisturb: Boolean = true,
  val pausePlayback: Boolean = true,
  @Serializable(with = DndSettingsSerializer::class)
  val dndSettings: Map<DndKey, Int> = DUMBPHONE_DEFAULT_DND,
) {
  fun dnd(k: DndKey): Int = dndSettings[k] ?: k.default

  fun withDnd(k: DndKey, value: Int): DumbphoneSettings =
    copy(dndSettings = if (value == k.default) dndSettings - k else dndSettings + (k to value))

  fun allDnd(): Map<DndKey, Int> = DndKey.entries.associateWith { dnd(it) }

  fun get(o: ProfileOption): Boolean = when (o) {
    ProfileOption.HIDE_NOTIFICATIONS -> hideNotifications
    ProfileOption.DO_NOT_DISTURB -> doNotDisturb
    ProfileOption.PAUSE_PLAYBACK -> pausePlayback
    else -> false
  }

  fun with(o: ProfileOption, on: Boolean): DumbphoneSettings = when (o) {
    ProfileOption.HIDE_NOTIFICATIONS -> copy(hideNotifications = on)
    // Mode settings only exist while the option is on: turning it off drops them (#66);
    // turning it back on restores Dumbphone mode's default display settings.
    ProfileOption.DO_NOT_DISTURB -> copy(
      doNotDisturb = on,
      dndSettings = when {
        !on -> emptyMap()
        doNotDisturb -> dndSettings
        else -> DUMBPHONE_DEFAULT_DND
      },
    )
    ProfileOption.PAUSE_PLAYBACK -> copy(pausePlayback = on)
    else -> this
  }

  val needsNotificationAccess: Boolean get() = hideNotifications || doNotDisturb || pausePlayback
}

/**
 * A period when profiles stop blocking: every profile (Vacation Mode, [Settings.vacation]) or
 * one ([Profile.pause]). The same rules for both, including the Time Delay ([loosens]).
 */
@Serializable
data class Pause(val startsAt: Long, val endsAt: Long) {
  /** Running now. */
  fun covers(now: Long): Boolean = now >= startsAt && now < endsAt

  /** Scheduled or running: its switch or button shows it on. */
  fun isSet(now: Long): Boolean = now < endsAt

  companion object {
    /**
     * Going from [old] to [new] ([new] = null cancels): a new pause, a later end or an earlier
     * start loosen. Ending early or shortening is immediate.
     */
    fun loosens(old: Pause?, new: Pause?, now: Long): Boolean {
      if (new == null) return false
      val current = old?.takeIf { it.isSet(now) } ?: return true
      return new.endsAt > current.endsAt || new.startsAt < current.startsAt
    }
  }
}

/**
 * What can be unblocked on its own, whichever profiles block it: an app, a website entry (which
 * covers what [Sites.covers] says) or a section inside an app. Written as one key, so it is also
 * the field of its waiting change.
 */
/** What the screens need to know about the user's own words without reading them. */
val Profile.isNamed: Boolean get() = name.isNotBlank()
val Profile.siteCount: Int get() = sites.size

object UnblockTarget {
  private const val APP = "app/"
  private const val SITE = "site/"
  private const val SECTION = "section/"

  fun app(packageName: String) = APP + packageName
  fun site(entry: String) = SITE + entry
  /** [id]: see [AppSection.id]. */
  fun section(id: String) = SECTION + id

  fun appOf(target: String): String? = target.takeIf { it.startsWith(APP) }?.removePrefix(APP)
  @UsersOwn fun siteOf(target: String): String? = target.takeIf { it.startsWith(SITE) }?.removePrefix(SITE)
  fun sectionOf(target: String): String? = target.takeIf { it.startsWith(SECTION) }?.removePrefix(SECTION)
}

/**
 * An Emergency Mode activation (#77). Persisted so remaining suspension time and cooldown
 * survive device reboots accurately. Cooldown starts at [startedAt], not [endsAt].
 */
@Serializable
data class EmergencySession(
  val startedAt: Long,
  val endsAt: Long,
  val cooldownEndsAt: Long,
)

/** Limits whose remaining time can stay visible in the countdown pill before the last minute. */
@Serializable
enum class TimePill { CHOSEN_STAYS, DAILY_LIMITS, SCREEN_TIME }

@Serializable
data class Settings(
  /** The Time Delay `D`, in seconds. Default 30 s, minimum 0. */
  val delaySeconds: Long = 30,
  val onboardingDone: Boolean = false,
  val preventBypasses: Boolean = false,
  val theme: ThemeMode = ThemeMode.SYSTEM,
  val mascot: Mascot = Mascot.HAL,
  /** Daily counters reset at this minute of the day (default 04:00). */
  val dayStartMinute: Int = 4 * 60,
  /** Apps left out of Statistics and daily Screen time limits (and not blocked when Screen time runs out). */
  val excludedFromScreenTime: Set<String> = emptySet(),
  /** Limits whose countdown pill stays on screen the whole time instead of only the last minute. */
  val persistentPill: Set<TimePill> = emptySet(),
  /** Shows today's time in the app in use, as in Statistics, while no time left is shown. */
  val usedPill: Boolean = false,
  val lessPreciseLocation: Boolean = false,
  val vacation: Pause? = null,
  /** "Help improve HaltNow": crash reports and feature usage. Opt-in, off by default. */
  val analytics: Boolean = false,
  /** Advanced: tapping Update waits for the Time Delay, then the update installs by itself (#5). */
  val updatesWaitForDelay: Boolean = false,
  /** An update the user asked for whose delay is over: the app installs the latest version. */
  val updateApproved: Boolean = false,
  /** Advanced: skip the 5-second pre-start countdown before Dumbphone mode activates (#75). */
  val skipDumbphoneCountdown: Boolean = false,
  /** User customization for Dumbphone mode (allowed apps, durations, options and DND). */
  val dumbphone: DumbphoneSettings = DumbphoneSettings(),
  /** Advanced: Emergency Mode lets the user briefly suspend all blocks from the block banner (#77). */
  val emergencyModeEnabled: Boolean = false,
  val emergencyDurationSeconds: Int = EMERGENCY_DEFAULT_SECONDS,
  val emergencyCooldownHours: Int = EMERGENCY_DEFAULT_COOLDOWN_HOURS,
  /** Removes blocked apps' cards from the Recents (multitasking) screen when opened. */
  val clearFromRecents: Boolean = false,
) {
  companion object {
    /**
     * Settings of a new installation. Not the defaults of [Settings] itself: files saved before a
     * setting existed (or with it off) don't have it, and an update must not turn it on by itself.
     */
    val NEW_INSTALL = Settings(
      persistentPill = setOf(TimePill.CHOSEN_STAYS),
      emergencyModeEnabled = true,
    )
  }
}

/** A loosening change waiting for the Time Delay. [appliesAt] is fixed when it is queued. */
@Serializable
data class PendingChange(
  val id: String,
  val change: Change,
  val createdAt: Long,
  val appliesAt: Long,
)

/**
 * Leaves out the waiting changes it can't read, like a kind that was removed from HaltNow. Only what
 * loosens waits, so without them the rules stay stricter.
 */
object PendingSerializer : KSerializer<List<PendingChange>> {
  private val all = ListSerializer(PendingChange.serializer())
  override val descriptor = all.descriptor
  override fun serialize(encoder: Encoder, value: List<PendingChange>) = all.serialize(encoder, value)
  override fun deserialize(decoder: Decoder): List<PendingChange> {
    decoder as JsonDecoder
    return decoder.decodeJsonElement().jsonArray.mapNotNull { e ->
      runCatching { decoder.json.decodeFromJsonElement(PendingChange.serializer(), e) }.getOrNull()
    }
  }
}

@Serializable
data class AppState(
  val settings: Settings = Settings(),
  val profiles: List<Profile> = emptyList(),
  val quickBlock: QuickBlock? = null,
  val emergency: EmergencySession? = null,
  @Serializable(with = PendingSerializer::class)
  val pending: List<PendingChange> = emptyList(),
  /** When each [UnblockTarget] is unblocked: no profile blocks it meanwhile. */
  val unblocked: Map<String, Pause> = emptyMap(),
) {
  fun isUnblocked(target: String, now: Long): Boolean = unblocked[target]?.covers(now) == true

  /** The effective window of an unblock of [target] that waits for the Time Delay, or for its own start. */
  fun unblockWaiting(target: String, now: Long): Pause? {
    val waiting = pendingOn(FieldKeys.unblock(target))
    val pause = (waiting?.change as? SetUnblock)?.pause
    if (waiting != null && pause != null) {
      val start = maxOf(waiting.appliesAt, pause.startsAt)
      return if (start < pause.endsAt) Pause(start, pause.endsAt) else null
    }
    return unblocked[target]?.takeIf { it.startsAt > now }
  }

  /** When an unblock of [target] that waits for the Time Delay, or for its own start, begins. */
  fun unblockStart(target: String, now: Long): Long? = unblockWaiting(target, now)?.startsAt

  /** Unblocking a site opens all of it; unblocking a link only the pages under it. */
  fun isSiteUnblocked(address: Sites.Address, now: Long): Boolean = unblocked.any { (target, pause) ->
    pause.covers(now) && UnblockTarget.siteOf(target)?.let { Sites.covers(it, address) } == true
  }

  fun profile(id: String): Profile? = profiles.firstOrNull { it.id == id }

  fun pendingFor(profileId: String): List<PendingChange> =
    pending.filter { it.change.profileId == profileId }

  fun pendingOn(field: String): PendingChange? = pending.firstOrNull { it.change.field == field }

  /**
   * Distinct shared places currently referenced by at least one profile (#24, #79). A place stays
   * here while any profile references it and disappears once no profile does.
   */
  fun savedPlaces(): List<Place> =
    (profiles.flatMap { it.places } + pending.flatMap { (it.change as? SetPlaceMode)?.places.orEmpty() }).distinctBy { it.identity() }

  /**
   * Whether a new place fits within [MAX_PLACES], next to the ones in [draft], a profile being
   * edited. Places waiting for the Time Delay count too, or a queue of them could pass the limit.
   */
  fun canAddPlace(draft: Profile): Boolean {
    val waiting = pending.mapNotNull { (it.change as? SetPlace)?.takeIf(SetPlace::on)?.place }
    return (savedPlaces() + waiting + draft.places).distinctBy { it.identity() }.size < MAX_PLACES
  }

  /** Whether another distinct saved place already uses [name] (case-insensitive, #79). */
  fun isPlaceNameTaken(name: String, excludeIdentity: String? = null): Boolean =
    savedPlaces().any { it.identity() != excludeIdentity && it.matchesName(name) }

  fun activeQuickBlock(now: Long): QuickBlock? = quickBlock?.takeIf { now < it.endsAt }

  /** Vacation Mode's switch: on while a period is scheduled or running. */
  fun vacationSet(now: Long): Boolean = settings.vacation?.isSet(now) == true

  fun onVacation(now: Long): Boolean = settings.vacation?.covers(now) == true

  fun inEmergency(now: Long): Boolean =
    emergency?.let { now >= it.startedAt && now < it.endsAt } == true

  fun emergencyCooldownLeft(now: Long): Long =
    emergency?.let { (it.cooldownEndsAt - now).coerceAtLeast(0L) } ?: 0L

  fun canActivateEmergency(now: Long): Boolean =
    settings.emergencyModeEnabled && !inEmergency(now) && emergencyCooldownLeft(now) == 0L

  /** Shared global pause mechanism for Vacation Mode and Emergency Mode (#77). */
  fun isGloballyPaused(now: Long): Boolean = onVacation(now) || inEmergency(now)

  /** [p] doesn't block now: every profile is paused, or [p] alone is (its Pause). */
  fun isPaused(p: Profile, now: Long): Boolean = isGloballyPaused(now) || p.pause?.covers(now) == true

  /**
   * When the Pause of [p] that runs now ends, if [p] really blocks again then: null without one, or
   * when Vacation Mode or Emergency Mode go on for longer and make it irrelevant.
   */
  fun ownPauseEnd(p: Profile, now: Long): Long? {
    val end = p.pause?.takeIf { it.covers(now) }?.endsAt ?: return null
    val vacationEnd = settings.vacation?.takeIf { it.covers(now) }?.endsAt ?: 0L
    val emergencyEnd = emergency?.takeIf { inEmergency(now) }?.endsAt ?: 0L
    return end.takeIf { it > maxOf(vacationEnd, emergencyEnd) }
  }
}
