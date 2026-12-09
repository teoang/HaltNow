package io.github.teoang.haltnow.core

import java.time.Instant
import java.time.ZoneId
import java.time.ZonedDateTime
import kotlinx.serialization.Serializable

/** Today's usage counted for one profile. Only use while the profile is blocking counts. */
@Serializable
data class ProfileUsage(
  /** ISO date of the "day" (shifted by the start of the day). */
  val day: String,
  val msByApp: Map<String, Long> = emptyMap(),
  val opensByApp: Map<String, Int> = emptyMap(),
  val totalMs: Long = 0,
)

@Serializable
data class UsageLedger(val byProfile: Map<String, ProfileUsage> = emptyMap()) {
  fun usage(profileId: String, day: String): ProfileUsage =
    byProfile[profileId]?.takeIf { it.day == day } ?: ProfileUsage(day)
}

/** Where the phone is relative to a profile's place. */
enum class PlaceStatus { INSIDE, OUTSIDE, UNKNOWN }

/** Everything outside [AppState] that decisions depend on. */
data class Conditions(
  val now: Long,
  val zone: ZoneId,
  val usage: UsageLedger = UsageLedger(),
  /** Per profile id. Missing = unknown. Unknown (location off, no permission) blocks. */
  val places: Map<String, PlaceStatus> = emptyMap(),
) {
  val time: ZonedDateTime get() = ZonedDateTime.ofInstant(Instant.ofEpochMilli(now), zone)
}

object UsageCounter {

  /**
   * Adds [durationMs] of foreground use of [packageName], ending at [conditions].now, to every
   * profile that is active. Long spans should be recorded in small slices (the caller ticks).
   */
  fun addTime(
    state: AppState,
    ledger: UsageLedger,
    packageName: String,
    durationMs: Long,
    conditions: Conditions,
  ): UsageLedger = update(state, ledger, conditions) { u ->
    u.copy(
      msByApp = u.msByApp + (packageName to (u.msByApp[packageName] ?: 0L) + durationMs),
      totalMs = u.totalMs + durationMs,
    )
  }

  fun addOpen(state: AppState, ledger: UsageLedger, packageName: String, conditions: Conditions): UsageLedger =
    update(state, ledger, conditions) { u ->
      u.copy(opensByApp = u.opensByApp + (packageName to (u.opensByApp[packageName] ?: 0) + 1))
    }

  private inline fun update(
    state: AppState,
    ledger: UsageLedger,
    conditions: Conditions,
    f: (ProfileUsage) -> ProfileUsage,
  ): UsageLedger {
    val day = Schedule.dayKey(conditions.time, state.settings.dayStartMinute).toString()
    var map = ledger.byProfile
    for (p in state.profiles) {
      if (p.limits.isEmpty() || !BlockEngine.isActive(p, state, conditions)) continue
      map = map + (p.id to f(ledger.usage(p.id, day)))
    }
    return UsageLedger(map)
  }
}
