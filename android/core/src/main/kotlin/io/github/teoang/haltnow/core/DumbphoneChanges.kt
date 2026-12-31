package io.github.teoang.haltnow.core

import io.github.teoang.haltnow.core.sections.with
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * Starts, extends or shortens Dumbphone mode. Stopping early is a change to an end
 * time in the past. [allowed] = null keeps the current allowlist.
 */
@Serializable
@SerialName("quick_end")
data class SetQuickBlockEnd(val endsAt: Long, val allowed: Set<String>? = null) : Change {
  override val field get() = FieldKeys.QUICK_BLOCK_END
  override fun loosens(state: AppState, now: Long): Boolean {
    val current = state.activeQuickBlock(now) ?: return false
    return endsAt < current.endsAt
  }
  override fun apply(state: AppState) = state.copy(
    quickBlock = QuickBlock(endsAt, allowed ?: state.quickBlock?.allowed ?: emptySet()),
  )
}

/**
 * Allows one app during Dumbphone mode or blocks it again, also in the session that runs. Loosens
 * only while one runs. [defaults] are the apps allowed until some were chosen.
 */
@Serializable
@SerialName("quick_app")
data class SetDumbphoneApp(val packageName: String, val allowed: Boolean, val defaults: Set<String>) : Change {
  override val field get() = FieldKeys.dumbphoneApp(packageName)
  override fun loosens(state: AppState, now: Long): Boolean {
    val active = state.activeQuickBlock(now) ?: return false
    return allowed && packageName !in active.allowed
  }
  override fun apply(state: AppState): AppState {
    fun Set<String>.edited() = if (allowed) this + packageName else this - packageName
    return state.updateSettings { s ->
      s.copy(dumbphone = s.dumbphone.copy(allowedApps = (s.dumbphone.allowedApps ?: defaults).edited()))
    }.let { it.copy(quickBlock = it.quickBlock?.copy(allowed = it.quickBlock.allowed.edited())) }
  }
}

/**
 * Sets which apps stay available during Dumbphone mode (in addition to always-allowed system apps).
 * While Dumbphone mode is active, adding an app not already allowed loosens and waits for the Time
 * Delay; removing apps tightens and applies immediately (including to the active session).
 */
@Serializable
@SerialName("quick_apps")
data class SetDumbphoneAllowedApps(val allowed: Set<String>?) : Change {
  override val field get() = FieldKeys.DUMBPHONE_APPS
  override fun loosens(state: AppState, now: Long): Boolean {
    val active = state.activeQuickBlock(now) ?: return false
    return allowed == null || allowed.any { it !in active.allowed }
  }
  override fun apply(state: AppState): AppState {
    val updated = state.updateSettings { it.copy(dumbphone = it.dumbphone.copy(allowedApps = allowed)) }
    return if (allowed != null && updated.quickBlock != null) {
      updated.copy(quickBlock = updated.quickBlock.copy(allowed = allowed))
    } else {
      updated
    }
  }
}

/** Sets the 4 quick-start durations (in minutes) shown on the Dumbphone mode card. */
@Serializable
@SerialName("quick_durations")
data class SetDumbphoneDurations(val durations: List<Int>) : Change {
  override val field get() = FieldKeys.DUMBPHONE_DURATIONS
  override fun loosens(state: AppState, now: Long) = false
  override fun apply(state: AppState): AppState {
    if (durations.size != DUMBPHONE_DEFAULT_DURATIONS.size) return state
    val clean = durations.map { it.coerceIn(DUMBPHONE_MIN_MINUTES, DUMBPHONE_MAX_MINUTES) }
    return state.updateSettings { it.copy(dumbphone = it.dumbphone.copy(durations = clean)) }
  }
}

/** Sets one of Dumbphone mode's runtime options (hide notifications, DND, pause playback). */
@Serializable
@SerialName("quick_option")
data class SetDumbphoneOption(val option: ProfileOption, val on: Boolean) : Change {
  override val field get() = FieldKeys.dumbphoneOption(option)
  override fun loosens(state: AppState, now: Long): Boolean {
    if (state.activeQuickBlock(now) == null) return false
    return !on && state.settings.dumbphone.get(option)
  }
  override fun apply(state: AppState) = state.updateSettings {
    it.copy(dumbphone = it.dumbphone.with(option, on))
  }
}

/** One setting of Dumbphone mode's Do Not Disturb mode. Loosens while active when it lets more through. */
@Serializable
@SerialName("quick_dnd")
data class SetDumbphoneDnd(val key: DndKey, val value: Int) : Change {
  override val field get() = FieldKeys.dumbphoneDnd(key)
  override fun loosens(state: AppState, now: Long): Boolean {
    if (state.activeQuickBlock(now) == null) return false
    return key.strictness(value) < key.strictness(state.settings.dumbphone.dnd(key))
  }
  override fun apply(state: AppState) = state.updateSettings { s ->
    if (s.dumbphone.doNotDisturb) s.copy(dumbphone = s.dumbphone.withDnd(key, value)) else s
  }
}
