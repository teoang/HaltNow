package io.github.teoang.haltnow.data

import android.Manifest
import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.location.LocationRequest as SystemLocationRequest
import android.os.PowerManager
import android.os.SystemClock
import android.util.Log
import com.google.android.gms.location.CurrentLocationRequest
import com.google.android.gms.location.Geofence
import com.google.android.gms.location.GeofencingEvent
import com.google.android.gms.location.GeofencingRequest
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import io.github.teoang.haltnow.HaltNowApp
import io.github.teoang.haltnow.core.AppState
import io.github.teoang.haltnow.core.Fix
import io.github.teoang.haltnow.core.Geo
import io.github.teoang.haltnow.core.Place
import io.github.teoang.haltnow.core.PlaceStates
import io.github.teoang.haltnow.core.PlaceStatus
import io.github.teoang.haltnow.guard.NotificationGuard
import java.time.ZoneId
import java.util.concurrent.ConcurrentHashMap

/**
 * Where the phone is relative to each profile's places (SPEC §0-1).
 *
 * With Google Play services, each place of an active (enabled, non-empty, in-schedule,
 * non-vacation) profile is a geofence (#56): entering or leaving it updates that place right away,
 * with a single initial location check on registration so outside places don't stay unknown, and
 * no polling in between.
 *
 * "Use a less precise location function" works without Google: Android's own fused provider,
 * asked every 3 minutes while a profile with places is in its window (paused with the screen off
 * unless an active profile with places uses DND, hidden notifications, or pause playback).
 *
 * No permission, location off, geofences not available or no report yet: the status is
 * unknown, and unknown blocks.
 */
class PlaceTracker(private val context: Context) {

  // Without Google: the last fix.
  @Volatile private var fix: Fix? = null

  // With Google: inside or outside each watched circle, by geofence id.
  private val inside = ConcurrentHashMap<String, Boolean>()
  @Volatile private var watched: Set<String> = emptySet()
  private var lastRegister = 0L

  @Volatile private var running: Source? = null
  private var systemFallback = false

  internal val isTracking: Boolean get() = running != null
  internal val isSystemFallbackActive: Boolean get() = systemFallback
  internal var currentLocationRequests: Int = 0
    private set

  private enum class Source { GOOGLE, SYSTEM }

  fun status(): Map<String, PlaceStatus> {
    val state = (context.applicationContext as? HaltNowApp)?.repository?.state?.value ?: return emptyMap()
    val available = hasPermission() && locationOn()
    val now = System.currentTimeMillis()
    return when (running) {
      Source.GOOGLE -> PlaceStates.statuses(
        state,
        inside = if (available) inside else emptyMap(),
        watched = if (available) watched else emptySet(),
        fallbackFix = if (available) fix else null,
        now = now,
      )
      else -> Geo.statuses(state, if (available) fix else null, now)
    }
  }

  fun hasForegroundPermission() =
    context.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED

  /** Place blocks must work with the screen off and HaltNow in the background. */
  fun hasPermission() = hasForegroundPermission() &&
    context.checkSelfPermission(Manifest.permission.ACCESS_BACKGROUND_LOCATION) == PackageManager.PERMISSION_GRANTED

  private fun locationOn() = context.getSystemService(LocationManager::class.java).isLocationEnabled

  private fun isScreenOn() = context.getSystemService(PowerManager::class.java)?.isInteractive ?: true

  /** Starts, switches or stops tracking to match the rules, schedule and screen state. */
  fun sync(
    state: AppState,
    now: Long = System.currentTimeMillis(),
    zone: ZoneId = ZoneId.systemDefault(),
    screenOn: Boolean = isScreenOn(),
  ) {
    val useSystem = state.settings.lessPreciseLocation
    val places = PlaceStates.wanted(state, now, zone, screenOn = screenOn, onlyScreenOffEffects = useSystem)
    val wanted = when {
      !hasPermission() || places.isEmpty() -> null
      useSystem -> Source.SYSTEM
      else -> Source.GOOGLE
    }
    if (wanted != running) {
      stop()
      if (wanted == Source.SYSTEM) startSystem()
      running = wanted
    }
    if (running == Source.GOOGLE) {
      val needsFallbackNow = screenOn ||
        PlaceStates.wanted(state, now, zone, screenOn = false, onlyScreenOffEffects = true).isNotEmpty()
      if (systemFallback && !needsFallbackNow) {
        stopSystemFallback()
        lastRegister = 0L
      }
      syncGeofences(places, needsFallbackNow)
    }
  }

  fun stop() {
    val prev = running
    running = null
    when (prev) {
      Source.GOOGLE -> {
        runCatching { LocationServices.getGeofencingClient(context).removeGeofences(geofenceIntent(context)) }
        stopSystemFallback()
        watched = emptySet()
        inside.clear()
      }
      Source.SYSTEM -> stopSystemUpdates()
      null -> {}
    }
    fix = null
    lastRegister = 0L
  }

  // ---- Google: geofences ----

  /**
   * Registers the circles to watch when they change, and again when location comes back on
   * (Android drops geofences when it's turned off). A failed registration is retried a minute
   * later; meanwhile the places are unknown (or served by the system fallback).
   */
  @SuppressLint("MissingPermission")
  private fun syncGeofences(places: Map<String, Place>, allowFallback: Boolean) {
    if (!locationOn()) {
      watched = emptySet()
      inside.clear()
      fix = null
      stopSystemFallback()
      return
    }
    if (places.keys == watched) return
    val now = SystemClock.elapsedRealtime()
    if (now - lastRegister < REGISTER_RETRY_MS && lastRegister != 0L) return
    lastRegister = now
    val client = LocationServices.getGeofencingClient(context)
    val fences = places.map { (id, p) ->
      Geofence.Builder()
        .setRequestId(id)
        .setCircularRegion(p.latitude, p.longitude, p.radiusMeters.toFloat())
        .setExpirationDuration(Geofence.NEVER_EXPIRE)
        .setTransitionTypes(Geofence.GEOFENCE_TRANSITION_ENTER or Geofence.GEOFENCE_TRANSITION_EXIT)
        .build()
    }
    val request = GeofencingRequest.Builder()
      .setInitialTrigger(GeofencingRequest.INITIAL_TRIGGER_ENTER)
      .addGeofences(fences)
      .build()
    runCatching {
      client.removeGeofences(geofenceIntent(context)).addOnCompleteListener {
        if (running != Source.GOOGLE) return@addOnCompleteListener
        client.addGeofences(request, geofenceIntent(context))
          .addOnSuccessListener {
            if (running != Source.GOOGLE) return@addOnSuccessListener
            Log.d(TAG, "Geofences registered: ${places.size}")
            stopSystemFallback()
            watched = places.keys
            inside.keys.retainAll(places.keys)
            lastRegister = 0L
            // Places the phone is outside of get no initial report: a location fills them in.
            currentLocation()
          }
          .addOnFailureListener {
            if (running != Source.GOOGLE) return@addOnFailureListener
            Log.w(TAG, "Geofences not available", it)
            onGeofenceRegistrationFailed(allowFallback)
          }
      }
    }
  }

  /**
   * Falls back to periodic system updates while continuing to retry geofence registration.
   * Only requests an extra initial location on the first transition into fallback (and only if
   * no fix is known yet) so retries don't double-poll alongside the system fallback.
   */
  internal fun onGeofenceRegistrationFailed(allowFallback: Boolean) {
    if (!allowFallback) {
      stopSystemFallback()
      return
    }
    val started = startSystemFallback()
    if (started && fix == null) currentLocation()
  }

  /** A geofence report: the circles entered or left. */
  internal fun onTransition(ids: List<String>, entered: Boolean) {
    Log.d(TAG, "Geofence ${if (entered) "entered" else "left"}: ${ids.size}")
    ids.forEach { inside[it] = entered }
    changed()
  }

  /** Geofences failed (location turned off, for example): unknown until registered again. */
  internal fun onGeofenceError() {
    watched = emptySet()
    inside.clear()
    lastRegister = 0L
    changed()
  }

  @SuppressLint("MissingPermission")
  private fun currentLocation() {
    if (running != Source.GOOGLE || !hasPermission() || !locationOn()) return
    currentLocationRequests++
    val request = CurrentLocationRequest.Builder()
      .setPriority(Priority.PRIORITY_BALANCED_POWER_ACCURACY)
      .setDurationMillis(10_000)
      .build()
    val client = LocationServices.getFusedLocationProviderClient(context)
    fun use(l: Location) {
      if (running != Source.GOOGLE) return
      val repo = (context.applicationContext as? HaltNowApp)?.repository ?: return
      val now = repo.now()
      val fresh = Fix(l.latitude, l.longitude, l.time.takeIf { it > 0 } ?: now)
      fix = fresh
      inside.putAll(PlaceStates.fromFix(PlaceStates.wanted(repo.state.value, now, ZoneId.systemDefault()).values, fresh))
      changed()
    }
    runCatching {
      client.getCurrentLocation(request, null).addOnSuccessListener { l ->
        if (running != Source.GOOGLE) return@addOnSuccessListener
        Log.d(TAG, "Current location: ${if (l == null) "none" else "found"}")
        if (l != null) return@addOnSuccessListener use(l)
        // None without GPS (no network location, for example): ask once with GPS.
        val precise = CurrentLocationRequest.Builder().setPriority(Priority.PRIORITY_HIGH_ACCURACY).build()
        client.getCurrentLocation(precise, null).addOnSuccessListener { p ->
          Log.d(TAG, "Precise location: ${if (p == null) "none" else "found"}")
          p?.let(::use)
        }
      }
    }
  }

  /** Do Not Disturb, hidden notifications and paused playback follow the new status now. */
  private fun changed() {
    runCatching { NotificationGuard.running?.apply() }
  }

  // ---- Without Google ----

  private val systemListener = LocationListener { onLocation(it) }

  internal fun onLocation(l: Location) {
    fix = Fix(l.latitude, l.longitude, l.time.takeIf { it > 0 } ?: System.currentTimeMillis())
    changed()
  }

  private fun startSystemFallback(): Boolean {
    if (systemFallback || running != Source.GOOGLE) return false
    systemFallback = true
    startSystem()
    return true
  }

  private fun stopSystemFallback() {
    if (!systemFallback) return
    systemFallback = false
    stopSystemUpdates()
  }

  private fun stopSystemUpdates() {
    runCatching { context.getSystemService(LocationManager::class.java).removeUpdates(systemListener) }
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
    private const val TAG = "HaltNow"
    private const val INTERVAL_MS = 3 * 60_000L
    private const val MIN_INTERVAL_MS = 60_000L
    private const val REGISTER_RETRY_MS = 60_000L

    // Mutable: Play services adds the transition details to it.
    private fun geofenceIntent(context: Context): PendingIntent = PendingIntent.getBroadcast(
      context,
      0,
      Intent(context, GeofenceReceiver::class.java),
      PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE,
    )
  }
}

/** Geofence entries and exits from Google Play services (#56). */
class GeofenceReceiver : BroadcastReceiver() {
  override fun onReceive(context: Context, intent: Intent) {
    val places = (context.applicationContext as HaltNowApp).places
    val event = GeofencingEvent.fromIntent(intent) ?: return
    if (event.hasError()) return places.onGeofenceError()
    val ids = event.triggeringGeofences?.map { it.requestId } ?: return
    when (event.geofenceTransition) {
      Geofence.GEOFENCE_TRANSITION_ENTER -> places.onTransition(ids, entered = true)
      Geofence.GEOFENCE_TRANSITION_EXIT -> places.onTransition(ids, entered = false)
    }
  }
}
