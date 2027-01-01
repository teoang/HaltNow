package io.github.teoang.haltnow.core

import io.github.teoang.haltnow.core.sections.with
import kotlinx.serialization.Serializable

/** Canonical [Change.field] keys shared between changes and the UI. */
object FieldKeys {
  fun profile(id: String) = "p/$id"
  fun deleteProfile(id: String) = "p/$id/delete"
  fun name(id: String) = "p/$id/name"
  fun order(id: String) = "p/$id/order"
  fun enabled(id: String) = "p/$id/enabled"
  fun pause(id: String) = "p/$id/pause"
  fun otherApps(id: String) = "p/$id/other_apps"
  fun appRule(id: String, pkg: String) = "p/$id/app/$pkg"
  fun categoryRule(id: String, category: String) = "p/$id/cat/$category"
  /** An app in or out of a category's rule. */
  fun categoryApp(id: String, category: String, pkg: String) = "${categoryRule(id, category)}/$pkg"
  /** The use an app taken out of a category still takes from its limits. */
  fun categoryUse(id: String, category: String, pkg: String) = "${categoryApp(id, category, pkg)}#use"
  /** One of the two daily limits of an app or category, whose rule's field is [rule]. */
  fun limit(rule: String, amount: LimitAmount) = "$rule#${amount.name.lowercase()}"
  fun limitOption(rule: String, option: LimitOption) = "$rule#${option.name.lowercase()}"
  /** The times to choose from of an app or category that asks how long. */
  fun stay(rule: String) = "$rule#stay"
  fun screenTime(id: String) = "p/$id/screen_time"
  fun siteMode(id: String) = "p/$id/site_mode"
  fun site(id: String, domain: String) = "p/$id/site/$domain"
  fun alwaysOn(id: String) = "p/$id/always"
  fun day(id: String, day: Int) = "p/$id/day/$day"
  /** Starts the field of every time of the profile. */
  fun windows(id: String) = "p/$id/windows"
  fun window(id: String, w: TimeWindow) = "${windows(id)}/${w.startMinute}-${w.endMinute}"
  fun emoji(id: String) = "p/$id/emoji"
  fun openInstead(id: String) = "p/$id/open_instead"
  fun reason(id: String) = "p/$id/reason"
  fun checkIn(id: String) = "p/$id/check_in"
  /** Starts the field of every place of the profile, and of their mode. */
  fun place(id: String) = "p/$id/place"
  fun place(id: String, identity: String) = "${place(id)}/$identity"
  fun placeMode(id: String) = "${place(id)}_mode"
  fun renamePlace(identity: String) = "place/$identity/name"
  fun editPlace(identity: String) = "place/$identity/shape"
  fun option(id: String, option: ProfileOption) = "p/$id/option/${option.name}"
  fun dnd(id: String, key: DndKey) = "p/$id/dnd/${key.name}"
  /** Starts the field of every section of the profile. */
  fun sections(id: String) = "p/$id/section"
  fun section(id: String, section: String) = "${sections(id)}/$section"
  fun customSection(id: String, section: String) = "${sections(id)}/custom/$section"
  fun sectionException(id: String, section: String, exception: String) = "${section(id, section)}/$exception"

  fun unblock(target: String) = "unblock/$target"

  const val QUICK_BLOCK_END = "quick/end"
  const val DUMBPHONE_APPS = "quick/apps"
  fun dumbphoneApp(pkg: String) = "$DUMBPHONE_APPS/$pkg"
  const val DUMBPHONE_DURATIONS = "quick/durations"
  fun dumbphoneOption(option: ProfileOption) = "quick/option/${option.name}"
  fun dumbphoneDnd(key: DndKey) = "quick/dnd/${key.name}"
  const val BACKUP_RESTORE = "backup/restore"
  const val DELAY = "settings/delay"
  const val ONBOARDING = "settings/onboarding"
  const val PREVENT_BYPASSES = "settings/prevent_bypasses"
  const val THEME = "settings/theme"
  const val MASCOT = "settings/mascot"
  const val DAY_START = "settings/day_start"
  const val SCREEN_TIME_EXCLUDED = "settings/screen_time_excluded"
  fun screenTimeExcluded(pkg: String) = "$SCREEN_TIME_EXCLUDED/$pkg"
  fun timePill(kind: TimePill) = "settings/time_pill/${kind.name}"
  const val USED_PILL = "settings/used_pill"
  const val LESS_PRECISE_LOCATION = "settings/less_precise_location"
  const val VACATION = "settings/vacation"
  const val ANALYTICS = "settings/analytics"
  const val UPDATES_WAIT = "settings/updates_wait"
  const val UPDATE = "settings/update"
  const val UPDATE_HANDLED = "settings/update_handled"
  const val SKIP_DUMBPHONE_COUNTDOWN = "settings/skip_dumbphone_countdown"
  const val EMERGENCY_ENABLED = "settings/emergency_enabled"
  const val EMERGENCY_DURATION = "settings/emergency_duration"
  const val EMERGENCY_COOLDOWN = "settings/emergency_cooldown"
  const val EMERGENCY_ACTIVATE = "emergency/activate"
  const val CLEAR_FROM_RECENTS = "settings/clear_from_recents"
}

/**
 * A single, granular edit. Each change targets one [field]; a newer change on the same field
 * replaces the change still waiting on it.
 */
@Serializable
sealed interface Change {
  /** Granular field key, e.g. `p/<id>/app/<package>`. */
  val field: String

  /** Whether applying this change to [state] would weaken protection. */
  fun loosens(state: AppState, now: Long): Boolean

  fun apply(state: AppState): AppState

  /**
   * When this change edits what [waiting] would lead to, the one that replaces it, from what is
   * in force now. Null when they have nothing to do with each other.
   */
  fun replacing(waiting: Change): Change? = null

  /** The changes this one is made of, when parts of it must wait on their own. */
  fun split(state: AppState): List<Change> = listOf(this)

  /** Whether [waiting] is dropped when this change is submitted. */
  fun cancels(waiting: Change): Boolean = waiting.field == field
}

/** A change to one profile. */
sealed interface ProfileChange : Change {
  val profileId: String

  /**
   * Whether the editor shows it as done while it waits, so that the next edit starts from there: a
   * limit or a time. A switch stays as it really is until then.
   */
  val shownWhileWaiting: Boolean
}

/** The profile this change belongs to, if any. */
val Change.profileId: String? get() = (this as? ProfileChange)?.profileId

internal inline fun AppState.updateProfile(id: String, f: (Profile) -> Profile): AppState =
  copy(profiles = profiles.map { if (it.id == id) f(it) else it })

internal inline fun AppState.updateSettings(f: (Settings) -> Settings): AppState =
  copy(settings = f(settings))

internal inline fun AppState.updatePending(f: (Change) -> Change): AppState =
  copy(pending = pending.map { it.copy(change = f(it.change)) })
