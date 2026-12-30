package io.github.teoang.haltnow.core

import io.github.teoang.haltnow.core.sections.SectionRule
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
   * referencing that place updates its name (#79). Moving or resizing a place already in [old] or
   * [savedPlaces] emits [EditPlace], which does the same for its center and radius.
   *
   * [old] is what the editor shows, waiting changes included: they and what is in force are in [state].
   */
  fun changes(old: Profile?, new: Profile, savedPlaces: List<Place> = emptyList(), state: AppState? = null): List<Change> {
    val savedById = savedPlaces.associateBy { it.identity() }
    val oldById = old?.places.orEmpty().associateBy { it.identity() }
    fun known(p: Place) = oldById[p.identity()] ?: savedById[p.identity()]
    // Known places keep their center and radius here: those change only through [EditPlace].
    val places = new.places.map { p -> known(p)?.let(p::shapedLike) ?: p }
    val placeEdits = new.places.filter { p -> known(p)?.sameShape(p) == false }
      .map { EditPlace(it.identity(), it.latitude, it.longitude, it.radiusMeters) }
    if (old == null) {
      return buildList {
        add(CreateProfile(new.copy(enabled = false, places = places)))
        for (p in new.places) {
          val existing = savedById[p.identity()]
          if (existing != null && existing.label != p.label) add(RenamePlace(p.identity(), p.label))
        }
        addAll(placeEdits)
        if (new.enabled) add(SetEnabled(new.id, true))
      }
    }
    val id = new.id
    return buildList {
      if (old.name != new.name) add(RenameProfile(id, new.name))
      if (old.emoji != new.emoji) add(SetEmoji(id, new.emoji))
      // The apps let through come before a block on all the others, or they would be blocked too
      // until their own rule stops waiting.
      val blocksOthers = old.otherApps != new.otherApps && new.otherApps == AppAccess.BLOCKED
      if (blocksOthers) {
        for ((cat, r) in new.categoryRules.toSortedMap()) {
          if (r.rule.access == AppRule.Access.ALLOWED && old.categoryRules[cat] != r) add(SetCategoryRule(id, cat, r))
        }
        for ((pkg, r) in new.appRules.toSortedMap()) {
          if (r.access == AppRule.Access.ALLOWED && old.appRules[pkg] != r) add(SetAppRule(id, pkg, r))
        }
      }
      // Other apps next: rules removed below are then judged against what other apps get.
      if (old.otherApps != new.otherApps) add(SetOtherApps(id, new.otherApps))
      // The exceptions to a block on all apps go with it.
      val left = if (old.otherApps == AppAccess.BLOCKED && new.otherApps == AppAccess.ALLOWED) old.allowingOthers() else old
      // An app that loses its own limit and its category's in one edit is blocked: at once, not
      // after each of the two has waited on its own.
      state?.profile(id)?.let { p -> addAll(limitsLeft(p, old, new).map { SetAppRule(id, it, AppRule.BLOCKED) }) }
      // Then categories, so an app's own rule removed below is judged against its category.
      for (cat in (old.categoryRules.keys + new.categoryRules.keys).sorted()) {
        val r = new.categoryRules[cat]
        if (r == old.categoryRules[cat] || r == left.categoryRules[cat]) continue
        if (!blocksOthers || r?.rule?.access != AppRule.Access.ALLOWED) add(SetCategoryRule(id, cat, r))
      }
      for (pkg in (old.appRules.keys + new.appRules.keys).sorted()) {
        val r = new.appRules[pkg]
        // One that its category blocks from now on doesn't go on its own: it would stay allowed.
        if (r == old.appRules[pkg] || r == left.appRules[pkg] && new.ruleFor(pkg).access == AppRule.Access.ALLOWED) continue
        if (!blocksOthers || r?.access != AppRule.Access.ALLOWED) add(SetAppRule(id, pkg, r))
      }
      if (state != null) addAll(exceptionsBlocked(state, old, new))
      if (old.screenTimeMinutes != new.screenTimeMinutes) add(SetScreenTime(id, new.screenTimeMinutes))
      if (old.siteMode != new.siteMode) add(SetSiteMode(id, new.siteMode, new.sites))
      else addAll(sites(id, old.sites, new.sites))
      if (old.alwaysOn != new.alwaysOn) add(SetAlwaysOn(id, new.alwaysOn))
      (new.days - old.days).sorted().forEach { add(SetDay(id, it, true)) }
      (old.days - new.days).sorted().forEach { add(SetDay(id, it, false)) }
      addAll(windows(id, old.windows, new.windows))
      val renames = mutableListOf<RenamePlace>()
      for (p in new.places) {
        val prev = known(p)
        if (prev != null && prev.label != p.label) renames += RenamePlace(p.identity(), p.label)
      }
      addAll(renames)
      addAll(places(id, old.places, places, old.placeMode, new.placeMode))
      // After the places, which are added as they were.
      addAll(placeEdits)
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
      addAll(sections(id, old.sections, new.sections))
      if (old.enabled != new.enabled) add(SetEnabled(id, new.enabled))
    }
  }

  private fun sections(id: String, old: Map<String, SectionRule>, new: Map<String, SectionRule>): List<Change> = buildList {
    for (section in (old.keys + new.keys).sorted()) {
      val was = old[section]
      val now = new[section]
      if ((was == null) != (now == null)) add(SetSection(id, section, now != null))
      // Turned off, its exceptions go with it.
      if (now == null) continue
      val before = was?.exceptions.orEmpty()
      for (e in (now.exceptions - before).sorted()) add(SetSectionException(id, section, e, true))
      for (e in (before - now.exceptions).sorted()) add(SetSectionException(id, section, e, false))
    }
  }

  /** The apps with their own limit and their category's, [inForce] and in [old], that [new] blocks having neither. */
  private fun limitsLeft(inForce: Profile, old: Profile, new: Profile): List<String> {
    fun Profile.hasBoth(pkg: String) = appRules[pkg]?.access == AppRule.Access.LIMITED && countsToward(pkg) != null
    return (old.appRules.keys - new.appRules.keys).sorted()
      .filter { inForce.hasBoth(it) && old.hasBoth(it) && new.ruleFor(it).access == AppRule.Access.BLOCKED }
  }

  /**
   * The exceptions, in force or waiting, that [old] doesn't show any more, as the block they are
   * out of waits to go, and that [new] blocks. Without this they would stay allowed.
   */
  private fun exceptionsBlocked(state: AppState, old: Profile, new: Profile): List<Change> = buildList {
    val inForce = state.profile(new.id) ?: return@buildList
    val waiting = state.pendingFor(new.id).map { it.change }
    val allowedCategories = inForce.categoryRules.filterValues { it.rule.access == AppRule.Access.ALLOWED }.keys +
      waiting.filterIsInstance<SetCategoryRule>().filter { it.rule?.rule?.access == AppRule.Access.ALLOWED }.map { it.category }
    val allowedApps = inForce.appRules.filterValues { it.access == AppRule.Access.ALLOWED }.keys +
      waiting.filterIsInstance<SetAppRule>().filter { it.rule?.access == AppRule.Access.ALLOWED }.map { it.packageName }
    if (old.otherApps == AppAccess.ALLOWED && new.otherApps == AppAccess.BLOCKED) {
      (allowedCategories - old.categoryRules.keys - new.categoryRules.keys).sorted().forEach { add(SetCategoryRule(new.id, it, null)) }
    }
    for (pkg in (allowedApps - old.appRules.keys - new.appRules.keys).sorted()) {
      val asked = old.ruleFor(pkg).access == AppRule.Access.ALLOWED && new.ruleFor(pkg).access != AppRule.Access.ALLOWED
      if (asked) add(SetAppRule(new.id, pkg, null))
    }
  }

  internal fun sites(id: String, old: Set<String>, new: Set<String>): List<SetSite> =
    (new - old).sorted().map { SetSite(id, it, true) } + (old - new).sorted().map { SetSite(id, it, false) }

  /** One change for each time: as many added as removed are the same ones, edited. */
  internal fun windows(id: String, old: List<TimeWindow>, new: List<TimeWindow>): List<SetWindow> {
    val removed = new.fold(old) { left, w -> left - w }
    val added = (new - old.toSet()).distinct()
    if (added.size == removed.size) return removed.zip(added) { from, to -> SetWindow(id, from, to) }
    // Added first: a profile always has a time.
    return added.map { SetWindow(id, null, it) } + removed.map { SetWindow(id, it, null) }
  }

  /** One change for each place added or removed. A new mode takes the places with it. */
  internal fun places(id: String, old: List<Place>, new: List<Place>, oldMode: PlaceMode, newMode: PlaceMode): List<Change> {
    fun List<Place>.without(other: List<Place>) = filter { p -> other.none { it.identity() == p.identity() } }
    return buildList {
      if (oldMode != newMode) {
        if (old.isNotEmpty()) return listOf(SetPlaceMode(id, newMode, new))
        add(SetPlaceMode(id, newMode))
      }
      new.without(old).forEach { add(SetPlace(id, it, on = true)) }
      old.without(new).forEach { add(SetPlace(id, it, on = false)) }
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
  // Its settings go with it: turned back on, it starts from Android's defaults (#64).
  ProfileOption.DO_NOT_DISTURB -> copy(doNotDisturb = on, dndSettings = if (on) dndSettings else emptyMap())
  ProfileOption.PAUSE_PLAYBACK -> copy(pausePlayback = on)
}

/**
 * A 1:1 backup of profiles and settings (including Vacation Mode and advanced options).
 * Restoring — whether from a manual backup file or Android Auto Backup — always turns every
 * profile off (clearing per-profile pauses), forces Time Delay to 0 and Strict mode
 * off, and drops transient state so the user can review and finish configuring right away.
 */
@Serializable
data class Backup(
  val version: Int = 2,
  val profiles: List<Profile>,
  val delaySeconds: Long = Settings().delaySeconds,
  val preventBypasses: Boolean = false,
  val theme: ThemeMode = ThemeMode.SYSTEM,
  val mascot: Mascot = Mascot.HAL,
  val dayStartMinute: Int = Settings().dayStartMinute,
  val excludedFromScreenTime: Set<String> = emptySet(),
  val persistentPill: Set<TimePill> = emptySet(),
  val usedPill: Boolean = false,
  val lessPreciseLocation: Boolean = false,
  val vacation: Pause? = null,
  val analytics: Boolean = false,
  val updatesWaitForDelay: Boolean = false,
  val skipDumbphoneCountdown: Boolean = false,
  val dumbphone: DumbphoneSettings = DumbphoneSettings(),
  val emergencyModeEnabled: Boolean = false,
  val emergencyDurationSeconds: Int = EMERGENCY_DEFAULT_SECONDS,
  val emergencyCooldownHours: Int = EMERGENCY_DEFAULT_COOLDOWN_HOURS,
  val clearFromRecents: Boolean = false,
  val stats: StatsLog? = null,
) {
  /** More different places than [MAX_PLACES]: it can't be restored. */
  val hasTooManyPlaces: Boolean
    get() = profiles.flatMap { it.places }.distinctBy { it.identity() }.size > MAX_PLACES

  companion object {
    fun of(state: AppState, stats: StatsLog? = null): Backup {
      val s = state.settings
      return Backup(
        version = 2,
        profiles = state.profiles,
        delaySeconds = s.delaySeconds,
        preventBypasses = s.preventBypasses,
        theme = s.theme,
        mascot = s.mascot,
        dayStartMinute = s.dayStartMinute,
        excludedFromScreenTime = s.excludedFromScreenTime,
        persistentPill = s.persistentPill,
        usedPill = s.usedPill,
        lessPreciseLocation = s.lessPreciseLocation,
        vacation = s.vacation,
        analytics = s.analytics,
        updatesWaitForDelay = s.updatesWaitForDelay,
        skipDumbphoneCountdown = s.skipDumbphoneCountdown,
        dumbphone = s.dumbphone,
        emergencyModeEnabled = s.emergencyModeEnabled,
        emergencyDurationSeconds = s.emergencyDurationSeconds,
        emergencyCooldownHours = s.emergencyCooldownHours,
        clearFromRecents = s.clearFromRecents,
        stats = stats,
      )
    }

    /**
     * Changes that turn [state] into the restored backup: all profiles start off (unpaused),
     * Time Delay is forced to 0, and Strict mode is forced off.
     */
    fun restoreChanges(state: AppState, backup: Backup): List<Change> = buildList {
      val current = state.profiles.associateBy { it.id }
      for (p in backup.profiles) {
        val restored = p.copy(enabled = false, pause = null)
        addAll(ProfileDiff.changes(current[p.id], restored))
        if (current[p.id]?.pause != null) add(SetPause(p.id, null))
      }
      val kept = backup.profiles.map { it.id }.toSet()
      for (p in state.profiles) if (p.id !in kept) add(DeleteProfile(p.id))
      for (target in state.unblocked.keys) add(SetUnblock(target, null))
      val s = state.settings
      if (s.delaySeconds != 0L) add(SetDelay(0L))
      if (s.preventBypasses) add(SetPreventBypasses(false))
      if (backup.vacation != s.vacation) add(SetVacation(backup.vacation))
      if (backup.theme != s.theme) add(SetTheme(backup.theme))
      if (backup.mascot != s.mascot) add(SetMascot(backup.mascot))
      if (backup.dayStartMinute != s.dayStartMinute) add(SetDayStart(backup.dayStartMinute))
      for (pkg in backup.excludedFromScreenTime - s.excludedFromScreenTime) add(SetScreenTimeExcluded(pkg, true))
      for (pkg in s.excludedFromScreenTime - backup.excludedFromScreenTime) add(SetScreenTimeExcluded(pkg, false))
      for (kind in TimePill.entries) {
        val want = kind in backup.persistentPill
        if (want != (kind in s.persistentPill)) add(SetTimePill(kind, want))
      }
      if (backup.usedPill != s.usedPill) add(SetUsedPill(backup.usedPill))
      if (backup.lessPreciseLocation != s.lessPreciseLocation) add(SetLessPreciseLocation(backup.lessPreciseLocation))
      if (backup.updatesWaitForDelay != s.updatesWaitForDelay) add(SetUpdatesWait(backup.updatesWaitForDelay))
      if (backup.skipDumbphoneCountdown != s.skipDumbphoneCountdown) add(SetSkipDumbphoneCountdown(backup.skipDumbphoneCountdown))
      val d = s.dumbphone
      val bd = backup.dumbphone
      if (bd.allowedApps != d.allowedApps) add(SetDumbphoneAllowedApps(bd.allowedApps))
      if (bd.durations != d.durations) add(SetDumbphoneDurations(bd.durations))
      for (o in DUMBPHONE_OPTIONS) {
        if (bd.get(o) != d.get(o)) add(SetDumbphoneOption(o, bd.get(o)))
      }
      if (bd.doNotDisturb) {
        val afterDnd = if (!d.doNotDisturb) d.with(ProfileOption.DO_NOT_DISTURB, true) else d
        for (k in DndKey.entries) {
          if (bd.dnd(k) != afterDnd.dnd(k)) add(SetDumbphoneDnd(k, bd.dnd(k)))
        }
      }
      if (backup.emergencyModeEnabled != s.emergencyModeEnabled) add(SetEmergencyModeEnabled(backup.emergencyModeEnabled))
      if (backup.emergencyDurationSeconds != s.emergencyDurationSeconds) add(SetEmergencyDuration(backup.emergencyDurationSeconds))
      if (backup.emergencyCooldownHours != s.emergencyCooldownHours) add(SetEmergencyCooldown(backup.emergencyCooldownHours))
      if (backup.clearFromRecents != s.clearFromRecents) add(SetClearFromRecents(backup.clearFromRecents))
      if (backup.analytics != s.analytics) add(SetAnalytics(backup.analytics))
    }

    /**
     * Sanitizes any restored state (manual backup restore and Android Auto Backup / device
     * transfer): keeps all profiles and settings 1:1, turns every profile off (clearing
     * per-profile pauses), forces Time Delay to 0 and Strict mode off, and clears
     * transient old-device state.
     */
    fun sanitizeRestored(state: AppState): AppState = state.copy(
      profiles = state.profiles.map { p ->
        p.copy(
          enabled = false,
          pause = null,
          categoryRules = p.categoryRules.mapValues { (_, c) -> if (c.stillCounted.isEmpty()) c else c.copy(stillCounted = emptySet()) },
        )
      },
      settings = state.settings.copy(
        delaySeconds = 0L,
        preventBypasses = false,
        updateApproved = false,
      ),
      quickBlock = null,
      emergency = null,
      unblocked = emptyMap(),
      pending = emptyList(),
    )

    /** Sanity-checks bounds and invariants of a decoded manual backup before accepting it. */
    fun isValid(backup: Backup): Boolean {
      if (backup.delaySeconds < 0L) return false
      if (backup.dayStartMinute !in 0 until MINUTES_PER_DAY) return false
      if (backup.emergencyDurationSeconds !in EMERGENCY_MIN_SECONDS..EMERGENCY_MAX_SECONDS) return false
      if (backup.emergencyCooldownHours !in EMERGENCY_MIN_COOLDOWN_HOURS..EMERGENCY_MAX_COOLDOWN_HOURS) return false
      if (backup.dumbphone.durations.size != DUMBPHONE_DEFAULT_DURATIONS.size ||
        backup.dumbphone.durations.any { it !in DUMBPHONE_MIN_MINUTES..DUMBPHONE_MAX_MINUTES }
      ) return false
      if (backup.profiles.any { it.id.isBlank() }) return false
      if (backup.profiles.map { it.id }.distinct().size != backup.profiles.size) return false
      if (backup.stats != null && backup.stats.days.values.any { d ->
          d.screenMs < 0 || d.unlocks < 0 ||
            d.screenByHour.size != 24 || d.unlocksByHour.size != 24 || d.blockedByHour.size != 24
        }
      ) return false
      return backup.profiles.all { p ->
        p.days.all { it in 1..7 } &&
          p.windows.isNotEmpty() &&
          p.windows.all { it.startMinute in 0 until MINUTES_PER_DAY && it.endMinute in 0 until MINUTES_PER_DAY } &&
          (p.screenTimeMinutes == null || p.screenTimeMinutes >= 0) &&
          p.places.all { it.latitude in -90.0..90.0 && it.longitude in -180.0..180.0 && it.radiusMeters > 0 } &&
          (p.appRules.values + p.categoryRules.values.map { it.rule }).all { r ->
            (r.minutes ?: 0) >= 0 && (r.opens ?: 0) >= 0 &&
              (r.pauseSeconds ?: MIN_PAUSE_SECONDS) in MIN_PAUSE_SECONDS..MAX_PAUSE_SECONDS && (r.breakMinutes ?: 1) in 1..Openings.UNTIL_TOMORROW &&
              r.stayMinutes.size == DEFAULT_STAY_MINUTES.size && r.stayMinutes == r.stayMinutes.distinct().sorted() &&
              r.stayMinutes.all { it in 1..MAX_STAY_MINUTES } && (r.fixedStayMinutes ?: 1) in 1..MAX_STAY_MINUTES
          }
      }
    }
  }
}

/**
 * Restores a backup as one change. It waits for the Time Delay in force when the delay is > 0.
 * When it applies the backup wins: profiles and settings become the backup's (with all profiles
 * off, Time Delay 0 and Strict mode off), overwriting anything changed meanwhile, and every
 * change still waiting is dropped. A new restore replaces the one waiting (same [field]).
 */
@Serializable
@SerialName("restore_backup")
data class RestoreBackup(val backup: Backup) : Change {
  override val field get() = FieldKeys.BACKUP_RESTORE
  override fun loosens(state: AppState, now: Long) = true

  override fun apply(state: AppState): AppState =
    Backup.sanitizeRestored(
      Backup.restoreChanges(state, backup)
        .fold(state) { s, c -> c.apply(s) }
        .copy(profiles = backup.profiles),
    )

  /** Whether restoring would change nothing. */
  fun isNoOp(state: AppState): Boolean =
    Backup.restoreChanges(state, backup).isEmpty() && backup.stats?.days.isNullOrEmpty()
}
