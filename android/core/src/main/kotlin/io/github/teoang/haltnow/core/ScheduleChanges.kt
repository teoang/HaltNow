package io.github.teoang.haltnow.core

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
@SerialName("always_on")
data class SetAlwaysOn(override val profileId: String, val alwaysOn: Boolean) : ProfileChange {
  override val shownWhileWaiting get() = true
  override val field get() = FieldKeys.alwaysOn(profileId)
  override fun loosens(state: AppState, now: Long) =
    !alwaysOn && state.profile(profileId)?.alwaysOn == true
  override fun apply(state: AppState) = state.updateProfile(profileId) { it.copy(alwaysOn = alwaysOn) }
}

@Serializable
@SerialName("day")
data class SetDay(override val profileId: String, val day: Int, val included: Boolean) : ProfileChange {
  override val shownWhileWaiting get() = true
  override val field get() = FieldKeys.day(profileId, day)
  override fun loosens(state: AppState, now: Long): Boolean {
    val p = state.profile(profileId) ?: return false
    return !p.alwaysOn && !included && day in p.days
  }
  override fun apply(state: AppState) = state.updateProfile(profileId) {
    it.copy(days = if (included) it.days + day else it.days - day)
  }
}

/**
 * Adds a time of day a profile blocks ([from] = null), removes one ([to] = null) or changes one
 * into another. Loosens when any minute of the week it blocked on its days isn't blocked any
 * more, whatever the lengths: moving 09:00-18:00 to 18:30-18:00 leaves the mornings of the first
 * day uncovered, so it waits. Each time waits on its own.
 */
@Serializable
@SerialName("window")
data class SetWindow(override val profileId: String, val from: TimeWindow?, val to: TimeWindow?) : ProfileChange {
  override val shownWhileWaiting get() = true
  override val field get() = FieldKeys.window(profileId, from ?: to ?: TimeWindow(0, 0))
  override fun loosens(state: AppState, now: Long): Boolean {
    val p = state.profile(profileId) ?: return false
    return !p.alwaysOn && Schedule.coversLess(p, p.copy(windows = p.windows.edited()))
  }
  override fun apply(state: AppState) = state.updateProfile(profileId) { it.copy(windows = it.windows.edited()) }

  private fun List<TimeWindow>.edited(): List<TimeWindow> {
    if (from == to) return this
    val i = if (from == null) -1 else indexOf(from)
    val rest = if (i < 0) this else filterIndexed { j, _ -> j != i }
    val new = if (to == null || to in rest) rest else rest.toMutableList().apply { add(if (i < 0) size else i, to) }
    // A profile always has a time.
    return new.ifEmpty { this }
  }

  override fun replacing(waiting: Change): Change? {
    if (waiting !is SetWindow || waiting.profileId != profileId) return null
    return when {
      waiting.to != null && from == waiting.to -> copy(from = waiting.from)
      // The time being changed or removed is added back (or another window is edited into it): it stays, and the other edit takes its target.
      to != null && to == waiting.from -> copy(to = waiting.to)
      else -> null
    }
  }
}

/**
 * All the times at once: how versions up to 0.2.16 saved a waiting change. Only read from disk,
 * where [withSplitLists] turns it into one [SetWindow] for each time.
 */
@Serializable
@SerialName("windows")
data class SetWindows(override val profileId: String, val windows: List<TimeWindow>) : ProfileChange {
  override val shownWhileWaiting get() = true
  override val field get() = FieldKeys.windows(profileId)
  override fun loosens(state: AppState, now: Long) = true
  override fun apply(state: AppState) =
    if (windows.isEmpty()) state else state.updateProfile(profileId) { it.copy(windows = windows) }
}

/** Length of a schedule window in minutes, 1..1440 (start == end means a full day). */
fun windowLength(startMinute: Int, endMinute: Int): Int {
  val len = Math.floorMod(endMinute - startMinute, MINUTES_PER_DAY)
  return if (len == 0) MINUTES_PER_DAY else len
}
