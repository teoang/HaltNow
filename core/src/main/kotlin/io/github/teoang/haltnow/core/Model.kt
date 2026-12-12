package io.github.teoang.haltnow.core

import kotlinx.serialization.Serializable

const val MINUTES_PER_DAY = 24 * 60
const val SECOND_MS = 1_000L
const val MINUTE_MS = 60_000L

@Serializable
enum class BlockMode {
  /** Block the listed items. */
  ONLY_THESE,

  /** Block everything except the listed items. */
  ALL_EXCEPT,
}

@Serializable
enum class ThemeMode { SYSTEM, LIGHT, DARK }

/** Daily limit kinds. Counters only count use while the profile is on (SPEC §2). */
@Serializable
enum class LimitKind { MINUTES_PER_APP, OPENS_PER_APP, MINUTES_ALL_APPS }

@Serializable
data class Limit(
  val id: String,
  val kind: LimitKind,
  /** Package for per-app limits, null for [LimitKind.MINUTES_ALL_APPS]. */
  val packageName: String? = null,
  /** Minutes or opens per day. */
  val amount: Int,
)

/** How a profile's places restrict it. */
@Serializable
enum class PlaceMode {
  /** Block while inside any of the places. */
  BLOCK_HERE,

  /** Block while outside all of the places. */
  BLOCK_EVERYWHERE_BUT_HERE,
}

/** A circle on the map. */
@Serializable
data class Place(
  val label: String,
  val latitude: Double,
  val longitude: Double,
  val radiusMeters: Int,
) {
  fun sameCenter(other: Place) = latitude == other.latitude && longitude == other.longitude
}

/** Options that apply while the profile blocks (SPEC §6, Profiles). */
@Serializable
data class ProfileOptions(
  val blockNewApps: Boolean = false,
  val hideNotifications: Boolean = false,
  val doNotDisturb: Boolean = false,
  val pausePlayback: Boolean = false,
  /** Blocks YouTube Shorts, in the app and on youtube.com (#27). */
  val blockShorts: Boolean = false,
  /** Blocks Instagram Reels, in the app and on instagram.com. */
  val blockReels: Boolean = false,
  /** The Do Not Disturb mode's settings that differ from Android's defaults (#64). */
  val dndSettings: Map<DndKey, Int> = emptyMap(),
)

/**
 * A profile: what to block (apps, websites, limits) and when (always while on, or [days]
 * between [startMinute] and [endMinute], optionally only in or out of its [places]).
 *
 * Days use ISO numbering (1 = Monday … 7 = Sunday). When [endMinute] <= [startMinute] the
 * window crosses midnight and belongs to the day it starts on; equal values mean 24 h.
 */
@Serializable
data class Profile(
  val id: String,
  val name: String,
  val enabled: Boolean = false,
  val appMode: BlockMode = BlockMode.ONLY_THESE,
  val apps: Set<String> = emptySet(),
  val siteMode: BlockMode = BlockMode.ONLY_THESE,
  val sites: Set<String> = emptySet(),
  val limits: List<Limit> = emptyList(),
  val alwaysOn: Boolean = false,
  val days: Set<Int> = (1..5).toSet(),
  val startMinute: Int = 9 * 60,
  val endMinute: Int = 18 * 60,
  /** No places: the profile isn't tied to a place. */
  val places: List<Place> = emptyList(),
  val placeMode: PlaceMode = PlaceMode.BLOCK_HERE,
  val options: ProfileOptions = ProfileOptions(),
  /** Apps installed while [ProfileOptions.blockNewApps] was on; blocked until unblocked. */
  val newApps: Set<String> = emptySet(),
)

/** Dumbphone mode: everything except [allowed] is blocked until [endsAt]. */
@Serializable
data class QuickBlock(
  val endsAt: Long,
  val allowed: Set<String> = emptySet(),
)

@Serializable
data class Vacation(val startsAt: Long, val endsAt: Long)

@Serializable
data class Settings(
  /** The Time Delay `D`, in seconds. Default 1 min, minimum 0. */
  val delaySeconds: Long = 60,
  val strictMode: Boolean = false,
  val onboardingDone: Boolean = false,
  val preventBypasses: Boolean = false,
  val theme: ThemeMode = ThemeMode.SYSTEM,
  val advancedMode: Boolean = false,
  /** Daily counters reset at this minute of the day (default 04:00). */
  val dayStartMinute: Int = 4 * 60,
  val lessPreciseLocation: Boolean = false,
  val vacation: Vacation? = null,
  /** Uninstall unlocked: Prevent bypasses mode and Device Admin stay off. */
  val uninstallUnlocked: Boolean = false,
  /** "Help improve HaltNow": crash reports and feature usage. Opt-in, off by default. */
  val analytics: Boolean = false,
  /** Advanced: tapping Update waits for the Time Delay, then the update installs by itself (#5). */
  val updatesWaitForDelay: Boolean = false,
  /** An update the user asked for whose delay is over: the app installs the latest version. */
  val updateApproved: Boolean = false,
)

/** A loosening change waiting for the Time Delay. [appliesAt] is fixed when it is queued. */
@Serializable
data class PendingChange(
  val id: String,
  val change: Change,
  val createdAt: Long,
  val appliesAt: Long,
)

@Serializable
data class AppState(
  val settings: Settings = Settings(),
  val profiles: List<Profile> = emptyList(),
  val quickBlock: QuickBlock? = null,
  val pending: List<PendingChange> = emptyList(),
) {
  fun profile(id: String): Profile? = profiles.firstOrNull { it.id == id }

  fun pendingFor(profileId: String): List<PendingChange> =
    pending.filter { it.change.profileId == profileId }

  fun pendingOn(field: String): PendingChange? = pending.firstOrNull { it.change.field == field }

  /** Places already saved in any profile, to reuse in another one (#24). */
  fun savedPlaces(): List<Place> = profiles.flatMap { it.places }.distinct()

  fun activeQuickBlock(now: Long): QuickBlock? = quickBlock?.takeIf { now < it.endsAt }

  /** Vacation Mode's switch: on while a period is scheduled or running. */
  fun vacationSet(now: Long): Boolean = settings.vacation?.let { now < it.endsAt } == true

  fun onVacation(now: Long): Boolean =
    settings.vacation?.let { now >= it.startsAt && now < it.endsAt } == true
}
