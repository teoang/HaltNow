package io.github.teoang.haltnow.core

import io.github.teoang.haltnow.core.sections.with
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * Adds ([on]) or removes one of a profile's places (#24). No places blocks everywhere
 * (tightens). Otherwise it loosens when the area where the profile blocks gets smaller: with
 * [PlaceMode.BLOCK_HERE] a place removed, with [PlaceMode.BLOCK_EVERYWHERE_BUT_HERE] one added.
 * Each place waits on its own. Its center and radius change with [EditPlace]. While their mode
 * waits ([SetPlaceMode]), it changes the places that wait with it.
 */
@Serializable
@SerialName("place")
data class SetPlace(override val profileId: String, val place: Place, val on: Boolean) : ProfileChange {
  override val shownWhileWaiting get() = true
  override val field get() = FieldKeys.place(profileId, place.identity())
  override fun loosens(state: AppState, now: Long): Boolean {
    val p = state.profile(profileId) ?: return false
    val waiting = state.waitingPlaceMode(profileId)
    val old = waiting?.places ?: p.places
    val new = old.edited()
    if (new.isEmpty()) return false
    if (old.isEmpty()) return true // restricting to places blocks less
    return placesLoosen(old, new, waiting?.mode ?: p.placeMode)
  }
  override fun apply(state: AppState): AppState {
    val waiting = state.waitingPlaceMode(profileId) ?: return state.updateProfile(profileId) { it.copy(places = it.places.edited()) }
    val edited = waiting.places.orEmpty().edited()
    val saved = state.profile(profileId)
    if (edited.isEmpty() && saved != null && saved.placeMode == waiting.mode && saved.places.isEmpty()) {
      return state.copy(pending = state.pending.filterNot { it.change == waiting })
    }
    return state.updatePending { if (it == waiting) waiting.copy(places = edited) else it }
  }

  private fun List<Place>.edited() = when {
    !on -> filterNot { it.identity() == place.identity() }
    any { it.identity() == place.identity() } -> this
    else -> this + place
  }
}

/**
 * Whether a profile blocks in its places or everywhere else (#24), with the places themselves
 * ([places], null keeps them). Without places it changes nothing. The other way round, it blocks at
 * once where it didn't, and stops where it did after the delay ([split]): everywhere meanwhile.
 */
@Serializable
@SerialName("place_mode")
data class SetPlaceMode(override val profileId: String, val mode: PlaceMode, val places: List<Place>? = null) : ProfileChange {
  override val shownWhileWaiting get() = true
  override val field get() = FieldKeys.placeMode(profileId)
  override fun loosens(state: AppState, now: Long): Boolean {
    val p = state.profile(profileId) ?: return false
    val new = places ?: p.places
    return when {
      new.isEmpty() -> false
      p.places.isEmpty() || p.placeMode != mode -> true
      else -> placesLoosen(p.places, new, mode)
    }
  }
  override fun apply(state: AppState) = state.updateProfile(profileId) { it.copy(placeMode = mode, places = places ?: it.places) }

  // It holds all the places, the ones that were waiting included.
  override fun cancels(waiting: Change) =
    waiting.field == field || places != null && waiting is SetPlace && waiting.profileId == profileId

  override fun split(state: AppState): List<Change> {
    val p = state.profile(profileId)
    if (p == null || places.isNullOrEmpty()) return listOf(this)
    // Back to the mode in force, while the other one was waiting.
    if (p.placeMode == mode && p.places.isNotEmpty()) {
      return listOf(copy(places = p.places)) + ProfileDiff.places(profileId, p.places, places, mode, mode)
    }
    return listOf(copy(places = emptyList()), this)
  }
}

private fun AppState.waitingPlaceMode(profileId: String): SetPlaceMode? =
  pending.firstNotNullOfOrNull { p -> (p.change as? SetPlaceMode)?.takeIf { it.profileId == profileId && it.places != null } }

/**
 * All the places and their mode at once: how versions up to 0.2.16 saved a waiting change. Only
 * read from disk, where [withSplitLists] turns it into [SetPlace] and [SetPlaceMode].
 */
@Serializable
@SerialName("places")
data class SetPlaces(
  override val profileId: String,
  val places: List<Place>,
  val mode: PlaceMode = PlaceMode.BLOCK_HERE,
) : ProfileChange {
  override val shownWhileWaiting get() = true
  override val field get() = FieldKeys.place(profileId)
  override fun loosens(state: AppState, now: Long) = true
  override fun apply(state: AppState) = state.updateProfile(profileId) { it.copy(places = places, placeMode = mode) }
}

/**
 * Renames a shared place across every profile (and pending place edit) that references it (#79).
 * Renaming never weakens protection, so it is always immediate. Duplicate names across distinct
 * places are rejected.
 */
@Serializable
@SerialName("rename_place")
data class RenamePlace(val placeIdentity: String, @property:UsersOwn val label: String) : Change {
  override val field get() = FieldKeys.renamePlace(placeIdentity)
  override fun loosens(state: AppState, now: Long) = false
  override fun apply(state: AppState): AppState {
    val trimmed = label.trim()
    if (trimmed.isEmpty() || state.isPlaceNameTaken(trimmed, excludeIdentity = placeIdentity)) return state
    fun Place.renamed() = if (identity() == placeIdentity) copy(label = trimmed) else this
    return state.copy(
      profiles = state.profiles.map { p ->
        if (p.places.any { it.identity() == placeIdentity }) p.copy(places = p.places.map { it.renamed() }) else p
      },
      pending = state.pending.map { pc ->
        val ch = pc.change
        when (ch) {
          is SetPlace -> pc.copy(change = ch.copy(place = ch.place.renamed()))
          is SetPlaceMode -> pc.copy(change = ch.copy(places = ch.places?.map { it.renamed() }))
          else -> pc
        }
      },
    )
  }
}

private fun Place.coveredBy(places: List<Place>) = places.any { it.sameCenter(this) && it.radiusMeters >= radiusMeters }

/** Whether going from [old] to [new] places, both in [mode], blocks in less space. */
private fun placesLoosen(old: List<Place>, new: List<Place>, mode: PlaceMode): Boolean = when (mode) {
  PlaceMode.BLOCK_HERE -> old.any { !it.coveredBy(new) }
  PlaceMode.BLOCK_EVERYWHERE_BUT_HERE -> new.any { !it.coveredBy(old) }
}

/**
 * Moves or resizes a shared place in every profile (and pending place edit) that uses it. It is
 * one change: if it loosens a single profile that is on, all of it waits.
 */
@Serializable
@SerialName("edit_place")
data class EditPlace(
  val placeIdentity: String,
  val latitude: Double,
  val longitude: Double,
  val radiusMeters: Int,
) : Change {
  override val field get() = FieldKeys.editPlace(placeIdentity)

  // The id is written down: a legacy place is identified by the coordinates being changed.
  private fun List<Place>.edited() = map {
    if (it.identity() != placeIdentity) it
    else it.copy(latitude = latitude, longitude = longitude, radiusMeters = radiusMeters, id = placeIdentity)
  }

  // The places and the mode still waiting count too: they must not become looser than what has been waiting.
  override fun loosens(state: AppState, now: Long): Boolean = state.profiles.any { p ->
    val waiting = state.pendingFor(p.id).map { it.change }
    val mode = state.waitingPlaceMode(p.id)
    val places = p.places + mode?.places.orEmpty() + waiting.filterIsInstance<SetPlace>().filter { it.on }.map { it.place }
    val modes = if (mode != null) listOf(mode.mode) else waiting.filterIsInstance<SetPlaceMode>().map { it.mode } + p.placeMode
    p.enabled && modes.any { placesLoosen(places, places.edited(), it) }
  }

  override fun apply(state: AppState) = state.copy(
    profiles = state.profiles.map { it.copy(places = it.places.edited()) },
    pending = state.pending.map { p ->
      val ch = p.change
      when (ch) {
        is SetPlace -> p.copy(change = ch.copy(place = listOf(ch.place).edited().single()))
        is SetPlaceMode -> p.copy(change = ch.copy(places = ch.places?.edited()))
        else -> p
      }
    },
  )
}
