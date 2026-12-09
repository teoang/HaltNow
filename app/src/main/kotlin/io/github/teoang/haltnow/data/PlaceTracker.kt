package io.github.teoang.haltnow.data

import android.content.Context
import io.github.teoang.haltnow.core.PlaceStatus

/**
 * Where the phone is relative to each profile's place. Profiles missing from [status] count as
 * unknown, and unknown blocks (SPEC §1: location off switches place blocks on).
 */
class PlaceTracker(private val context: Context) {
  fun status(): Map<String, PlaceStatus> = emptyMap()
}
