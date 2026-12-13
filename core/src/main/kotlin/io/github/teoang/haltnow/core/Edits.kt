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

/** A backup: profiles and the settings that are rules (not onboarding or Strict Mode). */
@Serializable
data class Backup(
  val version: Int = 1,
  val profiles: List<Profile>,
  val delaySeconds: Long,
  val dayStartMinute: Int,
  val lessPreciseLocation: Boolean,
  val theme: ThemeMode,
) {
  companion object {
    fun of(state: AppState) = Backup(
      profiles = state.profiles,
      delaySeconds = state.settings.delaySeconds,
      dayStartMinute = state.settings.dayStartMinute,
      lessPreciseLocation = state.settings.lessPreciseLocation,
      theme = state.settings.theme,
    )

    /** Changes that turn [state] into the backup. Loosening ones go through the delay as usual. */
    fun restoreChanges(state: AppState, backup: Backup): List<Change> = buildList {
      val current = state.profiles.associateBy { it.id }
      for (p in backup.profiles) addAll(ProfileDiff.changes(current[p.id], p))
      val kept = backup.profiles.map { it.id }.toSet()
      for (p in state.profiles) if (p.id !in kept) add(DeleteProfile(p.id))
      val s = state.settings
      if (backup.delaySeconds != s.delaySeconds) add(SetDelay(backup.delaySeconds))
      if (backup.dayStartMinute != s.dayStartMinute || backup.lessPreciseLocation != s.lessPreciseLocation) {
        add(SetAdvancedMode(true))
      }
      if (backup.dayStartMinute != s.dayStartMinute) add(SetDayStart(backup.dayStartMinute))
      if (backup.lessPreciseLocation != s.lessPreciseLocation) add(SetLessPreciseLocation(backup.lessPreciseLocation))
      if (backup.theme != s.theme) add(SetTheme(backup.theme))
    }
  }
}

/**
 * Restores a backup as one change. It always waits for the delay in force (immediate only in
 * setup mode), whatever the backup contains. When it applies the backup wins: profiles and
 * settings become the backup's, overwriting anything changed meanwhile, and every change still
 * waiting is dropped. A new restore replaces the one waiting (same [field]).
 */
@Serializable
@SerialName("restore_backup")
data class RestoreBackup(val backup: Backup) : Change {
  override val field get() = "backup/restore"
  override fun loosens(state: AppState, now: Long) = true

  override fun apply(state: AppState): AppState =
    Backup.restoreChanges(state, backup)
      .fold(state) { s, c -> c.apply(s) }
      .copy(profiles = backup.profiles, pending = emptyList())

  /** Whether restoring would change nothing. */
  fun isNoOp(state: AppState): Boolean = Backup.restoreChanges(state, backup).isEmpty()
}
