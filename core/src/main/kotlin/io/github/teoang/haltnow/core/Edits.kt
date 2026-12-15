package io.github.teoang.haltnow.core

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * Turns edits made on a copy (a draft in the editor, a restored backup) into granular
 * [Change]s, so every field goes through the Time Delay on its own.
 */
object ProfileDiff {

  /**
   * Changes that turn [old] into [new]. [old] = null creates the profile (always off first).
   * When [savedPlaces] is given, renaming a shared place emits [RenamePlace] so every profile
   * referencing that place updates its name (#79).
   */
  fun changes(old: Profile?, new: Profile, savedPlaces: List<Place> = emptyList()): List<Change> {
    val savedById = savedPlaces.associateBy { it.identity() }
    if (old == null) {
      return buildList {
        add(CreateProfile(new.copy(enabled = false)))
        for (p in new.places) {
          val existing = savedById[p.identity()]
          if (existing != null && existing.label != p.label) add(RenamePlace(p.identity(), p.label))
        }
        if (new.enabled) add(SetEnabled(new.id, true))
      }
    }
    val id = new.id
    return buildList {
      if (old.name != new.name) add(RenameProfile(id, new.name))
      // Mode first: entries below are then judged against the new mode.
      if (old.appMode != new.appMode) add(SetAppMode(id, new.appMode))
      (new.apps - old.apps).sorted().forEach { add(SetApp(id, it, true)) }
      (old.apps - new.apps).sorted().forEach { add(SetApp(id, it, false)) }
      if (old.siteMode != new.siteMode) add(SetSiteMode(id, new.siteMode))
      (new.sites - old.sites).sorted().forEach { add(SetSite(id, it, true)) }
      (old.sites - new.sites).sorted().forEach { add(SetSite(id, it, false)) }
      val oldLimits = old.limits.associateBy { it.id }
      val newLimits = new.limits.associateBy { it.id }
      for ((lid, l) in newLimits) if (oldLimits[lid] != l) add(SetLimit(id, lid, l))
      for (lid in oldLimits.keys - newLimits.keys) add(SetLimit(id, lid, null))
      if (old.alwaysOn != new.alwaysOn) add(SetAlwaysOn(id, new.alwaysOn))
      (new.days - old.days).sorted().forEach { add(SetDay(id, it, true)) }
      (old.days - new.days).sorted().forEach { add(SetDay(id, it, false)) }
      if (old.startMinute != new.startMinute) add(SetStart(id, new.startMinute))
      if (old.endMinute != new.endMinute) add(SetEnd(id, new.endMinute))
      val oldById = old.places.associateBy { it.identity() }
      val renames = mutableListOf<RenamePlace>()
      for (p in new.places) {
        val prev = oldById[p.identity()] ?: savedById[p.identity()]
        if (prev != null && prev.label != p.label) renames += RenamePlace(p.identity(), p.label)
      }
      addAll(renames)
      // Emit SetPlaces when membership, geometry, radius or mode changed (not for rename-only).
      val oldNormalized = old.places.map { p ->
        val renamed = renames.firstOrNull { it.placeIdentity == p.identity() }?.label ?: p.label
        p.copy(label = renamed, id = p.identity())
      }
      val newNormalized = new.places.map { it.copy(id = it.identity()) }
      if (oldNormalized != newNormalized || old.placeMode != new.placeMode) add(SetPlaces(id, new.places, new.placeMode))
      for (o in ProfileOption.entries) {
        val was = old.options.get(o)
        val now = new.options.get(o)
        if (was != now) add(SetOption(id, o, now))
      }
      // After the option: Do Not Disturb turned on first, its settings then judged on their own.
      if (new.options.doNotDisturb) {
        for (k in DndKey.entries) {
          val now = new.options.dnd(k)
          if (old.options.dnd(k) != now) add(SetDnd(id, k, now))
        }
      }
      (new.newApps - old.newApps).sorted().forEach { add(SetNewApp(id, it, true)) }
      (old.newApps - new.newApps).sorted().forEach { add(SetNewApp(id, it, false)) }
      if (old.enabled != new.enabled) add(SetEnabled(id, new.enabled))
    }
  }
}

fun ProfileOptions.get(o: ProfileOption): Boolean = when (o) {
  ProfileOption.BLOCK_NEW_APPS -> blockNewApps
  ProfileOption.HIDE_NOTIFICATIONS -> hideNotifications
  ProfileOption.DO_NOT_DISTURB -> doNotDisturb
  ProfileOption.PAUSE_PLAYBACK -> pausePlayback
  ProfileOption.BLOCK_SHORTS -> blockShorts
  ProfileOption.BLOCK_REELS -> blockReels
}

fun ProfileOptions.with(o: ProfileOption, on: Boolean): ProfileOptions = when (o) {
  ProfileOption.BLOCK_NEW_APPS -> copy(blockNewApps = on)
  ProfileOption.HIDE_NOTIFICATIONS -> copy(hideNotifications = on)
  // Its settings go with it: turned back on, it starts from Android's defaults (#64).
  ProfileOption.DO_NOT_DISTURB -> copy(doNotDisturb = on, dndSettings = if (on) dndSettings else emptyMap())
  ProfileOption.PAUSE_PLAYBACK -> copy(pausePlayback = on)
  ProfileOption.BLOCK_SHORTS -> copy(blockShorts = on)
  ProfileOption.BLOCK_REELS -> copy(blockReels = on)
}

/**
 * A 1:1 backup of profiles and settings (including Vacation Mode and advanced options).
 * Restoring always forces the Time Delay to 0 so the user can review and adjust restored rules
 * right away (e.g. after moving to a new phone), while keeping everything else (including
 * Prevent bypasses mode if it was on) intact.
 */
@Serializable
data class Backup(
  val version: Int = 2,
  val profiles: List<Profile>,
  val delaySeconds: Long = Settings().delaySeconds,
  val preventBypasses: Boolean = false,
  val theme: ThemeMode = ThemeMode.SYSTEM,
  val advancedMode: Boolean = false,
  val dayStartMinute: Int = Settings().dayStartMinute,
  val lessPreciseLocation: Boolean = false,
  val vacation: Vacation? = null,
  val analytics: Boolean = false,
  val updatesWaitForDelay: Boolean = false,
  val skipDumbphoneCountdown: Boolean = false,
  val emergencyModeEnabled: Boolean = false,
  val emergencyDurationSeconds: Int = EMERGENCY_DEFAULT_SECONDS,
  val emergencyCooldownHours: Int = EMERGENCY_DEFAULT_COOLDOWN_HOURS,
) {
  companion object {
    fun of(state: AppState): Backup {
      val s = state.settings
      return Backup(
        version = 2,
        profiles = state.profiles,
        delaySeconds = s.delaySeconds,
        preventBypasses = s.preventBypasses,
        theme = s.theme,
        advancedMode = s.advancedMode,
        dayStartMinute = s.dayStartMinute,
        lessPreciseLocation = s.lessPreciseLocation,
        vacation = s.vacation,
        analytics = s.analytics,
        updatesWaitForDelay = s.updatesWaitForDelay,
        skipDumbphoneCountdown = s.skipDumbphoneCountdown,
        emergencyModeEnabled = s.emergencyModeEnabled,
        emergencyDurationSeconds = s.emergencyDurationSeconds,
        emergencyCooldownHours = s.emergencyCooldownHours,
      )
    }

    /** Changes that turn [state] into the backup (always forcing Time Delay to 0). */
    fun restoreChanges(state: AppState, backup: Backup): List<Change> = buildList {
      val current = state.profiles.associateBy { it.id }
      for (p in backup.profiles) addAll(ProfileDiff.changes(current[p.id], p))
      val kept = backup.profiles.map { it.id }.toSet()
      for (p in state.profiles) if (p.id !in kept) add(DeleteProfile(p.id))
      val s = state.settings
      val targetSettings = s.copy(
        delaySeconds = 0L,
        preventBypasses = backup.preventBypasses,
        theme = backup.theme,
        dayStartMinute = backup.dayStartMinute,
        lessPreciseLocation = backup.lessPreciseLocation,
        vacation = backup.vacation,
        analytics = backup.analytics,
        updatesWaitForDelay = backup.updatesWaitForDelay,
        skipDumbphoneCountdown = backup.skipDumbphoneCountdown,
        emergencyModeEnabled = backup.emergencyModeEnabled,
        emergencyDurationSeconds = backup.emergencyDurationSeconds,
        emergencyCooldownHours = backup.emergencyCooldownHours,
      )
      val targetAdvanced = backup.advancedMode || !AdvancedRules.canTurnOff(targetSettings)

      if (s.delaySeconds != 0L) add(SetDelay(0L))
      if (backup.preventBypasses != s.preventBypasses) add(SetPreventBypasses(backup.preventBypasses))
      if (backup.vacation != s.vacation) add(SetVacation(backup.vacation))
      if (backup.theme != s.theme) add(SetTheme(backup.theme))
      if (backup.dayStartMinute != s.dayStartMinute) add(SetDayStart(backup.dayStartMinute))
      if (backup.lessPreciseLocation != s.lessPreciseLocation) add(SetLessPreciseLocation(backup.lessPreciseLocation))
      if (backup.updatesWaitForDelay != s.updatesWaitForDelay) add(SetUpdatesWait(backup.updatesWaitForDelay))
      if (backup.skipDumbphoneCountdown != s.skipDumbphoneCountdown) add(SetSkipDumbphoneCountdown(backup.skipDumbphoneCountdown))
      if (backup.emergencyModeEnabled != s.emergencyModeEnabled) add(SetEmergencyModeEnabled(backup.emergencyModeEnabled))
      if (backup.emergencyDurationSeconds != s.emergencyDurationSeconds) add(SetEmergencyDuration(backup.emergencyDurationSeconds))
      if (backup.emergencyCooldownHours != s.emergencyCooldownHours) add(SetEmergencyCooldown(backup.emergencyCooldownHours))
      if (targetAdvanced != s.advancedMode) add(SetAdvancedMode(targetAdvanced))
      if (backup.analytics != s.analytics) add(SetAnalytics(backup.analytics))
    }
  }
}

/**
 * Restores a backup as one change. It waits for the Time Delay in force when the delay is > 0.
 * When it applies the backup wins: profiles and settings become the backup's (with Time Delay
 * forced to 0), overwriting anything changed meanwhile, and every change still waiting is
 * dropped. A new restore replaces the one waiting (same [field]).
 */
@Serializable
@SerialName("restore_backup")
data class RestoreBackup(val backup: Backup) : Change {
  override val field get() = "backup/restore"
  override fun loosens(state: AppState, now: Long) = true

  override fun apply(state: AppState): AppState =
    Backup.restoreChanges(state, backup)
      .fold(state) { s, c -> c.apply(s) }
      .let { it.copy(profiles = backup.profiles, pending = emptyList(), settings = it.settings.copy(delaySeconds = 0L)) }

  /** Whether restoring would change nothing. */
  fun isNoOp(state: AppState): Boolean = Backup.restoreChanges(state, backup).isEmpty()
}
