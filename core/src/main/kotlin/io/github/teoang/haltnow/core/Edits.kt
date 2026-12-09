package io.github.teoang.haltnow.core

import kotlinx.serialization.Serializable

/**
 * Turns edits made on a copy (a draft in the editor, a restored backup) into granular
 * [Change]s, so every field goes through the Time Delay on its own.
 */
object ProfileDiff {

  /** Changes that turn [old] into [new]. [old] = null creates the profile (always off first). */
  fun changes(old: Profile?, new: Profile): List<Change> {
    if (old == null) {
      return buildList {
        add(CreateProfile(new.copy(enabled = false)))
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
      if (old.place != new.place) add(SetPlace(id, new.place))
      for (o in ProfileOption.entries) {
        val was = old.options.get(o)
        val now = new.options.get(o)
        if (was != now) add(SetOption(id, o, now))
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
}

fun ProfileOptions.with(o: ProfileOption, on: Boolean): ProfileOptions = when (o) {
  ProfileOption.BLOCK_NEW_APPS -> copy(blockNewApps = on)
  ProfileOption.HIDE_NOTIFICATIONS -> copy(hideNotifications = on)
  ProfileOption.DO_NOT_DISTURB -> copy(doNotDisturb = on)
  ProfileOption.PAUSE_PLAYBACK -> copy(pausePlayback = on)
}

/** "Relock" (SPEC §6): the change that undoes an applied loosening, computed from the state before it. */
object Relock {

  fun of(change: Change, before: AppState): Change? {
    val p = change.profileId?.let { before.profile(it) }
    return when (change) {
      is SetEnabled -> SetEnabled(change.profileId, true)
      is SetAppMode -> p?.let { SetAppMode(it.id, it.appMode) }
      is SetApp -> SetApp(change.profileId, change.packageName, !change.listed)
      is SetSiteMode -> p?.let { SetSiteMode(it.id, it.siteMode) }
      is SetSite -> SetSite(change.profileId, change.domain, !change.listed)
      is SetLimit -> p?.let { SetLimit(it.id, change.limitId, it.limits.firstOrNull { l -> l.id == change.limitId }) }
      is SetAlwaysOn -> SetAlwaysOn(change.profileId, true)
      is SetDay -> SetDay(change.profileId, change.day, true)
      is SetStart -> p?.let { SetStart(it.id, it.startMinute) }
      is SetEnd -> p?.let { SetEnd(it.id, it.endMinute) }
      is SetPlace -> p?.let { SetPlace(it.id, it.place) }
      is SetOption -> SetOption(change.profileId, change.option, true)
      is SetNewApp -> SetNewApp(change.profileId, change.packageName, true)
      is DeleteProfile -> p?.let { CreateProfile(it) }
      is SetQuickBlockEnd -> before.quickBlock?.let { SetQuickBlockEnd(it.endsAt) }
      is SetDelay -> SetDelay(before.settings.delaySeconds)
      is SetPreventBypasses -> SetPreventBypasses(true)
      is SetDayStart -> SetDayStart(before.settings.dayStartMinute)
      is SetLessPreciseLocation -> SetLessPreciseLocation(false)
      is SetVacation -> SetVacation(before.settings.vacation)
      is SetUninstallUnlocked -> SetUninstallUnlocked(false)
      else -> null
    }
  }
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
