package io.github.teoang.haltnow.data

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.location.LocationRequest as SystemLocationRequest
import android.os.Looper
import com.google.android.gms.location.LocationCallback
import com.google.android.gms.location.LocationRequest
import com.google.android.gms.location.LocationResult
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import io.github.teoang.haltnow.core.AppState
import io.github.teoang.haltnow.core.Fix
import io.github.teoang.haltnow.core.Geo
import io.github.teoang.haltnow.core.PlaceStatus

/**
 * Where the phone is relative to each profile's place (SPEC §0-1).
 *
 * Location comes from Google Play services (fused, the most precise). "Use a less precise
 * location function" switches to Android's own fused provider, without Google. Updates are
 * requested only while some profile that is on has a place.
 *
 * No permission, location off or a stale fix: the status is unknown, and unknown blocks.
 */
class PlaceTracker(private val context: Context) {

  @Volatile private var fix: Fix? = null
  private var running: Source? = null

  private enum class Source { GOOGLE, SYSTEM }

  fun status(): Map<String, PlaceStatus> {
    val state = (context.applicationContext as? io.github.teoang.haltnow.HaltNowApp)?.repository?.state?.value ?: return emptyMap()
    val known = if (hasPermission() && locationOn()) fix else null
    return Geo.statuses(state, known, System.currentTimeMillis())
  }

  fun hasForegroundPermission() =
    context.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED

  /** Place blocks must work with the screen off and HaltNow in the background. */
  fun hasPermission() = hasForegroundPermission() &&
    context.checkSelfPermission(Manifest.permission.ACCESS_BACKGROUND_LOCATION) == PackageManager.PERMISSION_GRANTED

  private fun locationOn() = context.getSystemService(LocationManager::class.java).isLocationEnabled

  /** Starts, switches or stops updates to match the rules. Call it when the state changes. */
  fun sync(state: AppState) {
    val wanted = when {
      !hasPermission() || state.profiles.none { it.enabled && it.places.isNotEmpty() } -> null
      state.settings.lessPreciseLocation -> Source.SYSTEM
      else -> Source.GOOGLE
    }
    if (wanted == running) return
    stop()
    when (wanted) {
      Source.GOOGLE -> startGoogle()
      Source.SYSTEM -> startSystem()
      null -> {}
    }
    running = wanted
  }

  fun stop() {
    when (running) {
      Source.GOOGLE -> LocationServices.getFusedLocationProviderClient(context).removeLocationUpdates(googleCallback)
      Source.SYSTEM -> context.getSystemService(LocationManager::class.java).removeUpdates(systemListener)
      null -> {}
    }
    running = null
  }

  private val googleCallback = object : LocationCallback() {
    override fun onLocationResult(result: LocationResult) {
      result.lastLocation?.let(::onLocation)
    }
  }

  private val systemListener = LocationListener { onLocation(it) }

  private fun onLocation(l: Location) {
    fix = Fix(l.latitude, l.longitude, l.time.takeIf { it > 0 } ?: System.currentTimeMillis())
  }

  @SuppressLint("MissingPermission")
  private fun startGoogle() {
    val client = LocationServices.getFusedLocationProviderClient(context)
    val request = LocationRequest.Builder(Priority.PRIORITY_BALANCED_POWER_ACCURACY, INTERVAL_MS)
      .setMinUpdateIntervalMillis(MIN_INTERVAL_MS)
      .build()
    runCatching {
      client.lastLocation.addOnSuccessListener { it?.let(::onLocation) }
      client.requestLocationUpdates(request, googleCallback, Looper.getMainLooper())
    }
  }

  @SuppressLint("MissingPermission")
  private fun startSystem() {
    val lm = context.getSystemService(LocationManager::class.java)
    val request = SystemLocationRequest.Builder(INTERVAL_MS)
      .setQuality(SystemLocationRequest.QUALITY_BALANCED_POWER_ACCURACY)
      .setMinUpdateIntervalMillis(MIN_INTERVAL_MS)
      .build()
    runCatching {
      lm.getLastKnownLocation(LocationManager.FUSED_PROVIDER)?.let(::onLocation)
      lm.requestLocationUpdates(LocationManager.FUSED_PROVIDER, request, context.mainExecutor, systemListener)
    }
  }

  companion object {
    private const val INTERVAL_MS = 60_000L
    private const val MIN_INTERVAL_MS = 20_000L
  }
}
