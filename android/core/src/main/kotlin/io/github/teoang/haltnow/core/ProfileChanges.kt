package io.github.teoang.haltnow.core

import io.github.teoang.haltnow.core.sections.with
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
@SerialName("create_profile")
data class CreateProfile(val profile: Profile) : ProfileChange {
  override val shownWhileWaiting get() = true
  override val field get() = FieldKeys.profile(profile.id)
  override val profileId get() = profile.id
  override fun loosens(state: AppState, now: Long) = false

  /** New profiles always start off and require a non-blank name. */
  override fun apply(state: AppState): AppState {
    val clean = profile.name.trim()
    if (clean.isEmpty() || state.profile(profile.id) != null) return state
    return state.copy(profiles = state.profiles + profile.copy(name = clean, enabled = false, pause = null))
  }
}

@Serializable
@SerialName("delete_profile")
data class DeleteProfile(override val profileId: String) : ProfileChange {
  override val shownWhileWaiting get() = false
  override val field get() = FieldKeys.deleteProfile(profileId)
  override fun loosens(state: AppState, now: Long) = state.profile(profileId)?.enabled == true
  override fun apply(state: AppState) = state.copy(
    profiles = state.profiles.filterNot { it.id == profileId },
    pending = state.pending.filterNot { it.change.profileId == profileId && it.change !is DeleteProfile },
  )
}

@Serializable
@SerialName("rename")
data class RenameProfile(override val profileId: String, @property:UsersOwn val name: String) : ProfileChange {
  override val shownWhileWaiting get() = true
  override val field get() = FieldKeys.name(profileId)
  override fun loosens(state: AppState, now: Long) = false
  override fun apply(state: AppState): AppState {
    val clean = name.trim()
    if (clean.isEmpty()) return state
    return state.updateProfile(profileId) { it.copy(name = clean) }
  }
}

/** Moves a profile to [index] in the list (#61). Order never weakens protection: immediate. */
@Serializable
@SerialName("move_profile")
data class MoveProfile(override val profileId: String, val index: Int) : ProfileChange {
  override val shownWhileWaiting get() = true
  override val field get() = FieldKeys.order(profileId)
  override fun loosens(state: AppState, now: Long) = false
  override fun apply(state: AppState): AppState {
    val p = state.profile(profileId) ?: return state
    val rest = state.profiles.filterNot { it.id == profileId }
    val at = index.coerceIn(0, rest.size)
    return state.copy(profiles = rest.subList(0, at) + p + rest.subList(at, rest.size))
  }
}

/** The profile's emoji. Never weakens protection: immediate. */
@Serializable
@SerialName("emoji")
data class SetEmoji(override val profileId: String, @property:UsersOwn val emoji: String?) : ProfileChange {
  override val shownWhileWaiting get() = true
  override val field get() = FieldKeys.emoji(profileId)
  override fun loosens(state: AppState, now: Long) = false
  override fun apply(state: AppState) = state.updateProfile(profileId) { it.copy(emoji = emoji) }
}

/** The apps of `Open instead`. They never unblock anything: immediate. */
@Serializable
@SerialName("open_instead")
data class SetOpenInstead(override val profileId: String, val apps: List<String>) : ProfileChange {
  override val shownWhileWaiting get() = true
  override val field get() = FieldKeys.openInstead(profileId)
  override fun loosens(state: AppState, now: Long) = false
  override fun apply(state: AppState) =
    state.updateProfile(profileId) { it.copy(openInstead = apps.distinct().take(MAX_OPEN_INSTEAD)) }
}

/**
 * `Your reason`, null or blank for none. Writing the first one is immediate. Changing or removing it
 * loosens: it isn't to be taken away in the moment it is needed.
 */
@Serializable
@SerialName("reason")
data class SetReason(override val profileId: String, @property:UsersOwn val reason: String?) : ProfileChange {
  override val shownWhileWaiting get() = false
  override val field get() = FieldKeys.reason(profileId)
  override fun loosens(state: AppState, now: Long): Boolean {
    val current = state.profile(profileId)?.reason ?: return false
    return YourReason.clean(reason) != current
  }
  override fun apply(state: AppState) = state.updateProfile(profileId) { it.copy(reason = YourReason.clean(reason)) }
}

/** `Check in`, null for off. Turning it on or asking sooner is immediate; turning it off or asking later loosens. */
@Serializable
@SerialName("check_in")
data class SetCheckIn(override val profileId: String, val minutes: Int?) : ProfileChange {
  override val shownWhileWaiting get() = false
  override val field get() = FieldKeys.checkIn(profileId)
  override fun loosens(state: AppState, now: Long): Boolean {
    val current = state.profile(profileId)?.checkInMinutes ?: return false
    return minutes == null || minutes > current
  }
  override fun apply(state: AppState) =
    state.updateProfile(profileId) { it.copy(checkInMinutes = minutes?.coerceIn(MIN_CHECK_IN_MINUTES, MAX_CHECK_IN_MINUTES)) }
}

@Serializable
@SerialName("enabled")
data class SetEnabled(override val profileId: String, val enabled: Boolean) : ProfileChange {
  override val shownWhileWaiting get() = false
  override val field get() = FieldKeys.enabled(profileId)
  override fun loosens(state: AppState, now: Long) =
    !enabled && state.profile(profileId)?.enabled == true
  // Turned off, its Pause goes: turned back on, it blocks right away.
  override fun apply(state: AppState) =
    state.updateProfile(profileId) { it.copy(enabled = enabled, pause = if (enabled) it.pause else null) }
}

/**
 * Pauses one profile between two times, or cancels its pause ([pause] = null): the same rules
 * as Vacation Mode ([Pause.loosens]).
 */
@Serializable
@SerialName("pause")
data class SetPause(override val profileId: String, val pause: Pause?) : ProfileChange {
  override val shownWhileWaiting get() = true
  override val field get() = FieldKeys.pause(profileId)
  override fun loosens(state: AppState, now: Long) = Pause.loosens(state.profile(profileId)?.pause, pause, now)
  override fun apply(state: AppState) = state.updateProfile(profileId) { it.copy(pause = pause) }
}

/** The options a profile can turn on: `Do Not Disturb` on its own page, the others on Apps. */
@Serializable
enum class ProfileOption {
  BLOCK_NEW_APPS,
  PAUSE_PLAYBACK,
  HIDE_NOTIFICATIONS,
  DO_NOT_DISTURB,
}

@Serializable
@SerialName("option")
data class SetOption(override val profileId: String, val option: ProfileOption, val on: Boolean) : ProfileChange {
  override val shownWhileWaiting get() = false
  override val field get() = FieldKeys.option(profileId, option)
  override fun loosens(state: AppState, now: Long): Boolean =
    !on && state.profile(profileId)?.options?.get(option) == true
  override fun apply(state: AppState) = state.updateProfile(profileId) { it.copy(options = it.options.with(option, on)) }
}

/** One setting of a profile's Do Not Disturb mode (#64). Loosens when it lets more through. */
@Serializable
@SerialName("dnd")
data class SetDnd(override val profileId: String, val key: DndKey, val value: Int) : ProfileChange {
  override val shownWhileWaiting get() = false
  override val field get() = FieldKeys.dnd(profileId, key)
  override fun loosens(state: AppState, now: Long): Boolean {
    val o = state.profile(profileId)?.options ?: return false
    return key.strictness(value) < key.strictness(o.dnd(key))
  }
  // Ignored once Do Not Disturb is off: its settings went with it.
  override fun apply(state: AppState) = state.updateProfile(profileId) { p ->
    if (p.options.doNotDisturb) p.copy(options = p.options.withDnd(key, value)) else p
  }
}
