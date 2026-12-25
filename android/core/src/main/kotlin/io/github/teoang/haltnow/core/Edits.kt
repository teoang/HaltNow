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
   * referencing that place updates its name (#79). Moving or resizing a place already in [old] or
   * [savedPlaces] emits [EditPlace], which does the same for its center and radius.
   */
  fun changes(old: Profile?, new: Profile, savedPlaces: List<Place> = emptyList()): List<Change> {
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
      // Other apps first: rules removed below are then judged against what other apps get.
      if (old.otherApps != new.otherApps) add(SetOtherApps(id, new.otherApps))
      // Then categories, so an app's own rule removed below is judged against its category.
      for (cat in (old.categoryRules.keys + new.categoryRules.keys).sorted()) {
        if (old.categoryRules[cat] != new.categoryRules[cat]) add(SetCategoryRule(id, cat, new.categoryRules[cat]))
      }
      for (pkg in (old.appRules.keys + new.appRules.keys).sorted()) {
        if (old.appRules[pkg] != new.appRules[pkg]) add(SetAppRule(id, pkg, new.appRules[pkg]))
      }
      if (old.screenTimeMinutes != new.screenTimeMinutes) add(SetScreenTime(id, new.screenTimeMinutes))
      if (old.siteMode != new.siteMode) add(SetSiteMode(id, new.siteMode))
      (new.sites - old.sites).sorted().forEach { add(SetSite(id, it, true)) }
      (old.sites - new.sites).sorted().forEach { add(SetSite(id, it, false)) }
      if (old.alwaysOn != new.alwaysOn) add(SetAlwaysOn(id, new.alwaysOn))
      (new.days - old.days).sorted().forEach { add(SetDay(id, it, true)) }
      (old.days - new.days).sorted().forEach { add(SetDay(id, it, false)) }
      if (old.windows != new.windows) add(SetWindows(id, new.windows))
      val renames = mutableListOf<RenamePlace>()
      for (p in new.places) {
        val prev = known(p)
        if (prev != null && prev.label != p.label) renames += RenamePlace(p.identity(), p.label)
      }
      addAll(renames)
      // Emit SetPlaces when membership or mode changed (not when places are only renamed or edited).
      val oldNormalized = old.places.map { p ->
        val renamed = renames.firstOrNull { it.placeIdentity == p.identity() }?.label ?: p.label
        p.copy(label = renamed, id = p.identity())
      }
      val newNormalized = places.map { it.copy(id = it.identity()) }
      if (oldNormalized != newNormalized || old.placeMode != new.placeMode) add(SetPlaces(id, places, new.placeMode))
      // After SetPlaces, which carries the places as they were.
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
  ProfileOption.BLOCK_YOUTUBE_SUBSCRIPTIONS -> blockYouTubeSubscriptions
  ProfileOption.BLOCK_REELS -> blockReels
  ProfileOption.BLOCK_WHATSAPP_UPDATES -> blockWhatsAppUpdates
  ProfileOption.BLOCK_WHATSAPP_COMMUNITIES -> blockWhatsAppCommunities
}

fun ProfileOptions.with(o: ProfileOption, on: Boolean): ProfileOptions = when (o) {
  ProfileOption.BLOCK_NEW_APPS -> copy(blockNewApps = on)
  ProfileOption.HIDE_NOTIFICATIONS -> copy(hideNotifications = on)
  // Its settings go with it: turned back on, it starts from Android's defaults (#64).
  ProfileOption.DO_NOT_DISTURB -> copy(doNotDisturb = on, dndSettings = if (on) dndSettings else emptyMap())
  ProfileOption.PAUSE_PLAYBACK -> copy(pausePlayback = on)
  ProfileOption.BLOCK_SHORTS -> copy(blockShorts = on)
  ProfileOption.BLOCK_YOUTUBE_SUBSCRIPTIONS -> copy(blockYouTubeSubscriptions = on)
  ProfileOption.BLOCK_REELS -> copy(blockReels = on)
  ProfileOption.BLOCK_WHATSAPP_UPDATES -> copy(blockWhatsAppUpdates = on)
  ProfileOption.BLOCK_WHATSAPP_COMMUNITIES -> copy(blockWhatsAppCommunities = on)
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
  val mascot: Mascot = Mascot.BLOB,
  val dayStartMinute: Int = Settings().dayStartMinute,
  val lessPreciseLocation: Boolean = false,
  val vacation: Pause? = null,
  val analytics: Boolean = false,
  val updatesWaitForDelay: Boolean = false,
  val skipDumbphoneCountdown: Boolean = false,
  val dumbphone: DumbphoneSettings = DumbphoneSettings(),
  val emergencyModeEnabled: Boolean = false,
  val emergencyDurationSeconds: Int = EMERGENCY_DEFAULT_SECONDS,
  val emergencyCooldownHours: Int = EMERGENCY_DEFAULT_COOLDOWN_HOURS,
) {
  /** More different places than [MAX_PLACES]: it can't be restored. */
  val hasTooManyPlaces: Boolean
    get() = profiles.flatMap { it.places }.distinctBy { it.identity() }.size > MAX_PLACES

  companion object {
    fun of(state: AppState): Backup {
      val s = state.settings
      return Backup(
        version = 2,
        profiles = state.profiles,
        delaySeconds = s.delaySeconds,
        preventBypasses = s.preventBypasses,
        theme = s.theme,
        mascot = s.mascot,
        dayStartMinute = s.dayStartMinute,
        lessPreciseLocation = s.lessPreciseLocation,
        vacation = s.vacation,
        analytics = s.analytics,
        updatesWaitForDelay = s.updatesWaitForDelay,
        skipDumbphoneCountdown = s.skipDumbphoneCountdown,
        dumbphone = s.dumbphone,
        emergencyModeEnabled = s.emergencyModeEnabled,
        emergencyDurationSeconds = s.emergencyDurationSeconds,
        emergencyCooldownHours = s.emergencyCooldownHours,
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
      if (backup.analytics != s.analytics) add(SetAnalytics(backup.analytics))
    }

    /**
     * Sanitizes any restored state (manual backup restore and Android Auto Backup / device
     * transfer): keeps all profiles and settings 1:1, turns every profile off (clearing
     * per-profile pauses), forces Time Delay to 0 and Strict mode off, and clears
     * transient old-device state.
     */
    fun sanitizeRestored(state: AppState): AppState = state.copy(
      profiles = state.profiles.map { it.copy(enabled = false, pause = null) },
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
      return backup.profiles.all { p ->
        p.days.all { it in 1..7 } &&
          p.windows.isNotEmpty() &&
          p.windows.all { it.startMinute in 0 until MINUTES_PER_DAY && it.endMinute in 0 until MINUTES_PER_DAY } &&
          (p.screenTimeMinutes == null || p.screenTimeMinutes >= 0) &&
          p.places.all { it.latitude in -90.0..90.0 && it.longitude in -180.0..180.0 && it.radiusMeters > 0 } &&
          p.appRules.values.all { (it.minutes == null || it.minutes >= 0) && (it.opens == null || it.opens >= 0) } &&
          p.categoryRules.values.all { (it.rule.minutes == null || it.rule.minutes >= 0) && (it.rule.opens == null || it.rule.opens >= 0) }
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
  fun isNoOp(state: AppState): Boolean = Backup.restoreChanges(state, backup).isEmpty()
}
