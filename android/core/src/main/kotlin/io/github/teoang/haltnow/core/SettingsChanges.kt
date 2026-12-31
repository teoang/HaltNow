package io.github.teoang.haltnow.core

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
@SerialName("delay")
data class SetDelay(val seconds: Long) : Change {
  override val field get() = FieldKeys.DELAY
  private val capped get() = seconds.coerceIn(0, TimeDelay.MAX_SECONDS)
  override fun loosens(state: AppState, now: Long) =
    state.settings.onboardingDone && capped < state.settings.delaySeconds
  override fun apply(state: AppState) = state.updateSettings { it.copy(delaySeconds = capped) }
}

@Serializable
@SerialName("onboarding_done")
data object FinishOnboarding : Change {
  override val field get() = FieldKeys.ONBOARDING
  override fun loosens(state: AppState, now: Long) = false
  override fun apply(state: AppState) = state.updateSettings { it.copy(onboardingDone = true) }
}

@Serializable
@SerialName("prevent_bypasses")
data class SetPreventBypasses(val on: Boolean) : Change {
  override val field get() = FieldKeys.PREVENT_BYPASSES
  override fun loosens(state: AppState, now: Long) = !on && state.settings.preventBypasses
  override fun apply(state: AppState) = state.updateSettings {
    it.copy(preventBypasses = on)
  }
}

@Serializable
@SerialName("theme")
data class SetTheme(val theme: ThemeMode) : Change {
  override val field get() = FieldKeys.THEME
  override fun loosens(state: AppState, now: Long) = false
  override fun apply(state: AppState) = state.updateSettings { it.copy(theme = theme) }
}

@Serializable
@SerialName("mascot")
data class SetMascot(val mascot: Mascot) : Change {
  override val field get() = FieldKeys.MASCOT
  override fun loosens(state: AppState, now: Long) = false
  override fun apply(state: AppState) = state.updateSettings { it.copy(mascot = mascot) }
}

/** Keeping the time left pill on screen is stricter (immediate); turning it off waits for Time Delay. */
@Serializable
@SerialName("time_pill")
data class SetTimePill(val kind: TimePill, val on: Boolean) : Change {
  override val field get() = FieldKeys.timePill(kind)
  override fun loosens(state: AppState, now: Long) = !on && kind in state.settings.persistentPill
  override fun apply(state: AppState) =
    state.updateSettings { s -> s.copy(persistentPill = if (on) s.persistentPill + kind else s.persistentPill - kind) }
}

/** Like [SetTimePill]: turning the time used pill on is immediate, turning it off waits. */
@Serializable
@SerialName("used_pill")
data class SetUsedPill(val on: Boolean) : Change {
  override val field get() = FieldKeys.USED_PILL
  override fun loosens(state: AppState, now: Long) = !on && state.settings.usedPill
  override fun apply(state: AppState) = state.updateSettings { it.copy(usedPill = on) }
}

/** Moving the start of the day either way can reset today's counters, so any change waits. */
@Serializable
@SerialName("day_start")
data class SetDayStart(val minute: Int) : Change {
  override val field get() = FieldKeys.DAY_START
  override fun loosens(state: AppState, now: Long) = minute != state.settings.dayStartMinute
  override fun apply(state: AppState) = state.updateSettings { it.copy(dayStartMinute = minute) }
}

/**
 * Excludes [packageName] from Statistics and daily Screen time limits (and from being blocked when
 * Screen time runs out). Excluding always waits for the Time Delay so stats and limits cannot be
 * hidden on impulse; counting an app again is always immediate.
 */
@Serializable
@SerialName("screen_time_excluded")
data class SetScreenTimeExcluded(val packageName: String, val excluded: Boolean) : Change {
  override val field get() = FieldKeys.screenTimeExcluded(packageName)
  override fun loosens(state: AppState, now: Long): Boolean =
    excluded && packageName !in state.settings.excludedFromScreenTime
  override fun apply(state: AppState) = state.updateSettings { s ->
    s.copy(
      excludedFromScreenTime = if (excluded) s.excludedFromScreenTime + packageName else s.excludedFromScreenTime - packageName,
    )
  }
}

@Serializable
@SerialName("less_precise_location")
data class SetLessPreciseLocation(val on: Boolean) : Change {
  override val field get() = FieldKeys.LESS_PRECISE_LOCATION
  override fun loosens(state: AppState, now: Long) = on && !state.settings.lessPreciseLocation
  override fun apply(state: AppState) = state.updateSettings { it.copy(lessPreciseLocation = on) }
}

/**
 * Schedules, changes or cancels ([vacation] = null) Vacation Mode. A new vacation, a later
 * end or an earlier start loosen. Ending early or shortening is immediate.
 */
@Serializable
@SerialName("vacation")
data class SetVacation(val vacation: Pause?) : Change {
  override val field get() = FieldKeys.VACATION
  override fun loosens(state: AppState, now: Long) = Pause.loosens(state.settings.vacation, vacation, now)
  override fun apply(state: AppState) = state.updateSettings { it.copy(vacation = vacation) }
}

/**
 * Unblocks one [UnblockTarget] between two times, or blocks it again ([pause] = null): the same
 * rules as pausing a profile ([Pause.loosens]).
 */
@Serializable
@SerialName("unblock")
data class SetUnblock(val target: String, val pause: Pause?) : Change {
  override val field get() = FieldKeys.unblock(target)
  override fun loosens(state: AppState, now: Long) = Pause.loosens(state.unblocked[target], pause, now)
  override fun apply(state: AppState) =
    state.copy(unblocked = if (pause == null) state.unblocked - target else state.unblocked + (target to pause))
}

/** "Help improve HaltNow" doesn't touch protection: always immediate. */
@Serializable
@SerialName("analytics")
data class SetAnalytics(val on: Boolean) : Change {
  override val field get() = FieldKeys.ANALYTICS
  override fun loosens(state: AppState, now: Long) = false
  override fun apply(state: AppState) = state.updateSettings { it.copy(analytics = on) }
}

/** "Updates wait for the Time Delay" (#5). Turning it on tightens; turning it off waits. */
@Serializable
@SerialName("updates_wait")
data class SetUpdatesWait(val on: Boolean) : Change {
  override val field get() = FieldKeys.UPDATES_WAIT
  override fun loosens(state: AppState, now: Long) = !on && state.settings.updatesWaitForDelay
  override fun apply(state: AppState) = state.updateSettings { it.copy(updatesWaitForDelay = on) }
}

/**
 * The user tapped Update while updates wait for the Time Delay (#5). Once it applies, the app
 * installs the latest version available at that moment, without asking again.
 */
@Serializable
@SerialName("approve_update")
data object ApproveUpdate : Change {
  override val field get() = FieldKeys.UPDATE
  override fun loosens(state: AppState, now: Long) = state.settings.updatesWaitForDelay
  override fun apply(state: AppState) = state.updateSettings { it.copy(updateApproved = true) }
}

/** The approved update was handed to the installer, or there was nothing newer to install. */
@Serializable
@SerialName("update_handled")
data object UpdateHandled : Change {
  override val field get() = FieldKeys.UPDATE_HANDLED
  override fun loosens(state: AppState, now: Long) = false
  override fun apply(state: AppState) = state.updateSettings { it.copy(updateApproved = false) }
}

/**
 * Advanced: disables the 5-second pre-start countdown for Dumbphone mode (#75).
 * Never subject to the Time Delay in either direction.
 */
@Serializable
@SerialName("skip_dumbphone_countdown")
data class SetSkipDumbphoneCountdown(val skip: Boolean) : Change {
  override val field get() = FieldKeys.SKIP_DUMBPHONE_COUNTDOWN
  override fun loosens(state: AppState, now: Long) = false
  override fun apply(state: AppState) = state.updateSettings { it.copy(skipDumbphoneCountdown = skip) }
}

/** Advanced: enables or disables Emergency Mode (#77). Enabling waits for the Time Delay. */
@Serializable
@SerialName("emergency_enabled")
data class SetEmergencyModeEnabled(val enabled: Boolean) : Change {
  override val field get() = FieldKeys.EMERGENCY_ENABLED
  override fun loosens(state: AppState, now: Long) = enabled && !state.settings.emergencyModeEnabled
  override fun apply(state: AppState) = state.updateSettings { it.copy(emergencyModeEnabled = enabled) }
}

/** Advanced: Emergency Mode duration in seconds (1..60, default 30, #77). Longer loosens. */
@Serializable
@SerialName("emergency_duration")
data class SetEmergencyDuration(val seconds: Int) : Change {
  override val field get() = FieldKeys.EMERGENCY_DURATION
  private val capped get() = seconds.coerceIn(EMERGENCY_MIN_SECONDS, EMERGENCY_MAX_SECONDS)
  override fun loosens(state: AppState, now: Long) = capped > state.settings.emergencyDurationSeconds
  override fun apply(state: AppState) = state.updateSettings { it.copy(emergencyDurationSeconds = capped) }
}

/** Advanced: Emergency Mode cooldown in whole hours (1..24, default 12, #77). Shorter loosens. */
@Serializable
@SerialName("emergency_cooldown")
data class SetEmergencyCooldown(val hours: Int) : Change {
  override val field get() = FieldKeys.EMERGENCY_COOLDOWN
  private val capped get() = hours.coerceIn(EMERGENCY_MIN_COOLDOWN_HOURS, EMERGENCY_MAX_COOLDOWN_HOURS)
  override fun loosens(state: AppState, now: Long) = capped < state.settings.emergencyCooldownHours
  override fun apply(state: AppState) = state.updateSettings { it.copy(emergencyCooldownHours = capped) }
}

/** Removes blocked apps from Recents when opened. Turning it on tightens; turning it off waits. */
@Serializable
@SerialName("clear_from_recents")
data class SetClearFromRecents(val on: Boolean) : Change {
  override val field get() = FieldKeys.CLEAR_FROM_RECENTS
  override fun loosens(state: AppState, now: Long) = !on && state.settings.clearFromRecents
  override fun apply(state: AppState) = state.updateSettings { it.copy(clearFromRecents = on) }
}

/** Activates Emergency Mode at [startedAt], starting both the suspension and its cooldown (#77). */
@Serializable
@SerialName("emergency_activate")
data class ActivateEmergencyMode(val startedAt: Long) : Change {
  override val field get() = FieldKeys.EMERGENCY_ACTIVATE
  override fun loosens(state: AppState, now: Long) = false
  override fun apply(state: AppState): AppState {
    if (!state.canActivateEmergency(startedAt)) return state
    val s = state.settings
    return state.copy(
      emergency = EmergencySession(
        startedAt = startedAt,
        endsAt = startedAt + s.emergencyDurationSeconds * SECOND_MS,
        cooldownEndsAt = startedAt + s.emergencyCooldownHours * HOUR_MS,
      ),
    )
  }
}
