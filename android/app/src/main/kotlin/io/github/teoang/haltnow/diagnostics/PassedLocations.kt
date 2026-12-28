package io.github.teoang.haltnow.diagnostics

import android.annotation.SuppressLint
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.SystemClock
import io.github.teoang.haltnow.HaltNowApp
import io.github.teoang.haltnow.core.Reading

/**
 * While recording, writes every location the phone finds, also for other apps, next to what HaltNow
 * believes: it shows a place entered or left too late, or never. Only distances, see
 * [io.github.teoang.haltnow.core.DiagnosticText.location].
 *
 * It only listens and never asks for a location: that would turn on GPS and give HaltNow better ones
 * than without Diagnostic mode.
 */
internal class PassedLocations(private val app: HaltNowApp) {

  private val thread = background("PassedLocations")
  private val manager = app.getSystemService(LocationManager::class.java)
  private var last: Reading? = null
  private var isOn = false

  private val listener = LocationListener(::write)

  /** Again and again: the first place or the permission can come later. */
  @SuppressLint("MissingPermission")
  fun sync() {
    val on = app.places.hasPermission() && app.repository.state.value.profiles.any { it.places.isNotEmpty() }
    if (on == isOn) return
    isOn = on
    runCatching {
      if (on) manager.requestLocationUpdates(LocationManager.PASSIVE_PROVIDER, 0L, 0f, thread, listener) else manager.removeUpdates(listener)
    }
  }

  fun stop() {
    runCatching { manager.removeUpdates(listener) }
    thread.shutdownNow()
  }

  private fun write(l: Location) {
    if (l.isMock) return DiagnosticLog.detail("location") { "made up by another app" }
    val r = Reading(l.latitude, l.longitude, if (l.hasAccuracy() && l.accuracy > 0) l.accuracy.toDouble() else Double.POSITIVE_INFINITY, l.elapsedRealtimeMillis)
    val before = last
    last = r
    DiagnosticLog.detail("location") {
      val speed = if (l.hasSpeed()) ", ${(l.speed * 3.6f).toInt()} km/h" else ""
      "passed by, from ${l.provider}$speed, ${app.places.inLog(r, before)}"
    }
  }
}
