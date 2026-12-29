package io.github.teoang.haltnow.data

import android.Manifest
import android.annotation.SuppressLint
import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.hardware.Sensor
import android.hardware.SensorManager
import android.hardware.TriggerEvent
import android.hardware.TriggerEventListener
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.location.LocationRequest as SystemLocationRequest
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.util.Log
import com.google.android.gms.common.api.ApiException
import com.google.android.gms.location.CurrentLocationRequest
import com.google.android.gms.location.Geofence
import com.google.android.gms.location.GeofencingEvent
import com.google.android.gms.location.GeofencingRequest
import com.google.android.gms.location.LocationCallback
import com.google.android.gms.location.LocationRequest
import com.google.android.gms.location.LocationResult
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.LocationSettingsRequest
import com.google.android.gms.location.LocationSettingsStatusCodes
import com.google.android.gms.location.Priority
import io.github.teoang.haltnow.HaltNowApp
import io.github.teoang.haltnow.core.AppState
import io.github.teoang.haltnow.core.DiagnosticText
import io.github.teoang.haltnow.core.Fix
import io.github.teoang.haltnow.core.Place
import io.github.teoang.haltnow.core.PlaceCheck
import io.github.teoang.haltnow.core.PlaceEffect
import io.github.teoang.haltnow.core.PlaceKnowledge
import io.github.teoang.haltnow.core.PlaceSource
import io.github.teoang.haltnow.core.PlaceStates
import io.github.teoang.haltnow.core.PlaceStatus
import io.github.teoang.haltnow.core.PlaceStep
import io.github.teoang.haltnow.core.PlaceWatch
import io.github.teoang.haltnow.core.Reading
import io.github.teoang.haltnow.core.UsersOwn
import io.github.teoang.haltnow.diagnostics.DiagnosticLog
import io.github.teoang.haltnow.guard.ProtectionService
import java.time.ZoneId

/**
 * Where the phone is relative to each profile's places.
 *
 * With Google Play services, each place of an active (enabled, non-empty, in-schedule,
 * non-vacation) profile is a geofence (#56). Google's reports only wake HaltNow up: [PlaceWatch]
 * decides, and [PlaceCheck] has the whole algorithm in pseudocode. GPS is used for a few seconds, and only
 * while there is a doubt. Outside but maybe near a place, with the screen on, locations from Wi-Fi
 * and mobile networks catch the entries Google misses. The last inside or outside of each place is
 * saved, so a restart or a geofence error doesn't lose it.
 *
 * "Use a less precise location function" works without Google: Android's own fused provider,
 * asked every 3 minutes while a profile with places is in its window (paused with the screen off
 * unless an active profile with places uses DND, hidden notifications, or pause playback).
 * [PlaceWatch] decides on each of those locations too.
 *
 * No permission, location off, location settings Google says geofences can't work with (Google
 * Location Accuracy off, for one) or nothing known yet: the status is unknown, and unknown blocks.
 */
class PlaceTracker(private val context: Context) {

  // The last fix, a starting point for the place picker.
  @Volatile private var fix: Fix? = null

  // Where the phone is and what comes next. Changed on the main thread only, read from any. Inside or
  // outside of each circle, by geofence id, is also saved.
  private val saved = context.createDeviceProtectedStorageContext().getSharedPreferences("places", Context.MODE_PRIVATE)
  private val sensors = context.getSystemService(SensorManager::class.java)
  private val motionSensor = sensors?.getDefaultSensor(Sensor.TYPE_SIGNIFICANT_MOTION)
  @Volatile private var watch = PlaceWatch(
    known = saved.all.mapNotNull { (id, inside) -> (inside as? Boolean)?.let { id to PlaceKnowledge(it) } }.toMap(),
    hasMotionSensor = motionSensor != null,
  )

  // The circles Google is watching.
  private var watched: Set<String> = emptySet()
  private var lastRegister = 0L

  internal val isTracking: Boolean get() = watch.source != null
  internal val isSystemFallbackActive: Boolean get() = watch.isFallback
  internal val isChecking: Boolean get() = watch.isChecking
  internal var hasMotionSensor: Boolean
    get() = watch.hasMotionSensor
    set(value) { watch = watch.copy(hasMotionSensor = value) }
  internal var checksStarted: Int = 0
    private set
  internal var asksMade: Int = 0
    private set
  internal fun lastFix(): Fix? = fix
  @OptIn(UsersOwn::class)
  internal fun isInside(id: String): Boolean? = watch.known[id]?.inside

  /** Whether the phone's location settings let geofences work, as Google's settings check says. */
  @Volatile var settingsOk = true
    private set
  private var lastSettingsCheck = 0L

  fun status(): Map<String, PlaceStatus> {
    val state = (context.applicationContext as? HaltNowApp)?.repository?.state?.value ?: return emptyMap()
    val now = watch
    val available = hasPermission() && locationOn() && (now.source != PlaceSource.GOOGLE || settingsOk)
    // Not tracking, nothing keeps what is known up to date.
    val counts = now.source != null && available
    @OptIn(UsersOwn::class)
    val inside = if (counts) now.known.mapNotNull { (id, k) -> k.inside?.let { id to it } }.toMap() else emptyMap()
    return PlaceStates.statuses(state, inside)
  }

  fun hasForegroundPermission() =
    context.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED

  /** Place blocks must work with the screen off and HaltNow in the background. */
  fun hasPermission() = hasForegroundPermission() &&
    context.checkSelfPermission(Manifest.permission.ACCESS_BACKGROUND_LOCATION) == PackageManager.PERMISSION_GRANTED

  private fun locationOn() = context.getSystemService(LocationManager::class.java).isLocationEnabled

  private fun canLocate() = hasPermission() && locationOn()

  private fun isScreenOn() = context.getSystemService(PowerManager::class.java)?.isInteractive ?: true

  /** Starts, switches or stops tracking to match the rules, schedule and screen state. */
  fun sync(
    state: AppState,
    now: Long = System.currentTimeMillis(),
    zone: ZoneId = ZoneId.systemDefault(),
    screenOn: Boolean = isScreenOn(),
  ) {
    // Off, the phone can move unseen: what was known no longer counts.
    if (!canLocate()) go(watch.forget())
    go(watch.prune(circles(state).keys))
    val useSystem = state.settings.lessPreciseLocation
    val places = PlaceStates.wanted(state, now, zone, screenOn = screenOn, onlyScreenOffEffects = useSystem)
    val wanted = when {
      !hasPermission() || places.isEmpty() -> null
      useSystem -> PlaceSource.SYSTEM
      else -> PlaceSource.GOOGLE
    }
    if (wanted != watch.source) {
      DiagnosticLog.log("place") { "tracking ${wanted ?: "off"}, permission ${hasPermission()}, location on ${locationOn()}, places ${places.size}" }
      stop()
      go(watch.start(wanted, places, elapsed()))
    } else if (wanted == PlaceSource.SYSTEM && locationOn()) {
      go(watch.follow(places))
    }
    ProtectionService.trackPlaces(wanted != null)
    if (!useSystem && hasPermission() && state.profiles.any { it.places.isNotEmpty() }) checkSettings()
    go(watch.wake(elapsed()))
    if (watch.source == PlaceSource.GOOGLE) {
      val needed = screenOn ||
        PlaceStates.wanted(state, now, zone, screenOn = false, onlyScreenOffEffects = true).isNotEmpty()
      if (watch.isFallback && !needed) {
        go(watch.stopFallback())
        lastRegister = 0L
      }
      syncGeofences(places, allowFallback = needed)
      if (locationOn()) go(watch.track(places))
      go(watch.checkIfDue(needed, elapsed(), canLocate()))
      go(watch.askIfNear(screenOn, locationOn(), elapsed()))
    }
    // Location turned off, permission removed: no location arrives to say so.
    changed()
  }

  fun stop() {
    if (watch.source == PlaceSource.GOOGLE) {
      runCatching { LocationServices.getGeofencingClient(context).removeGeofences(geofenceIntent(context)) }
      watched = emptySet()
    }
    go(watch.stop())
    fix = null
    lastRegister = 0L
    motionSensor?.let { sensors?.cancelTriggerSensor(motion, it) }
    ProtectionService.trackPlaces(false)
  }

  private fun elapsed() = SystemClock.elapsedRealtime()

  private fun circles(state: AppState?) = state?.profiles.orEmpty().flatMap { it.places }.associateBy(PlaceStates::key)

  private fun go(step: PlaceStep) {
    watch = step.state
    step.effects.forEach(::run)
  }

  @OptIn(UsersOwn::class)
  private fun run(e: PlaceEffect) {
    when (e) {
      is PlaceEffect.Learned -> {
        DiagnosticLog.log("place") { "${nameInLog(e.id)}: ${nameInLog(e.before?.inside)} to ${nameInLog(e.now.inside)}${if (e.now.proven) "" else ", not sure"}" }
        e.now.inside?.takeIf { it != e.before?.inside }?.let { saved.edit().putBoolean(e.id, it).apply() }
      }
      is PlaceEffect.Lost -> {
        Log.d(TAG, "No longer sure to be outside: ${e.ids.size}")
        DiagnosticLog.log("place") { "no longer sure to be outside: ${e.ids.map(::nameInLog)}" }
        unsave(e.ids)
      }
      is PlaceEffect.Removed -> unsave(e.ids)
      PlaceEffect.AllForgotten -> {
        DiagnosticLog.log("place") { "all forgotten" }
        saved.edit().clear().apply()
      }
      is PlaceEffect.StartCheck -> startCheck(e.until)
      is PlaceEffect.EndCheck -> {
        e.inDoubt?.let { ids -> DiagnosticLog.log("place") { "check ends, still in doubt: ${ids.map(::nameInLog)}" } }
        runCatching { LocationServices.getFusedLocationProviderClient(context).removeLocationUpdates(checkCallback) }
      }
      is PlaceEffect.SetAlarm -> setAlarm(e.at)
      PlaceEffect.CancelAlarm -> runCatching { context.getSystemService(AlarmManager::class.java).cancel(alarm) }
      PlaceEffect.Ask -> ask()
      PlaceEffect.WatchMotion -> motionSensor?.let { if (sensors?.requestTriggerSensor(motion, it) != true) go(watch.moved()) }
      is PlaceEffect.Listen -> listen(e.every, e.starting)
      PlaceEffect.StopListening ->
        runCatching { context.getSystemService(LocationManager::class.java).removeUpdates(systemListener) }
    }
  }

  private fun unsave(ids: Set<String>) = saved.edit().apply { ids.forEach(::remove) }.apply()

  // ---- Google: geofences ----

  /** Asks Google whether the location settings let geofences work, at most once in a while unless [force]. */
  fun checkSettings(force: Boolean = false) {
    val now = SystemClock.elapsedRealtime()
    if (!force && lastSettingsCheck != 0L && now - lastSettingsCheck < SETTINGS_CHECK_MS) return
    lastSettingsCheck = now
    runCatching {
      LocationServices.getSettingsClient(context).checkLocationSettings(settingsRequest())
        .addOnSuccessListener { onSettings(true) }
        .addOnFailureListener { e ->
          // Other failures say nothing about the settings: geofences report their own errors.
          val code = (e as? ApiException)?.statusCode
          if (code == LocationSettingsStatusCodes.RESOLUTION_REQUIRED || code == LocationSettingsStatusCodes.SETTINGS_CHANGE_UNAVAILABLE) {
            onSettings(false)
          }
        }
    }
  }

  internal fun onSettings(ok: Boolean) {
    if (ok == settingsOk) return
    DiagnosticLog.log("place") { "location settings ${if (ok) "fine" else "not enough"} for geofences" }
    Log.d(TAG, "Location settings ${if (ok) "fine" else "not enough"} for geofences")
    settingsOk = ok
    // As with location off: turning it off while out and coming back must not leave apps open.
    go(watch.forget())
    watched = emptySet()
    lastRegister = 0L
    changed()
  }

  /**
   * Registers the circles to watch when they change, and again when location comes back on
   * (Android drops geofences when it's turned off). A failed registration is retried a minute
   * later; meanwhile the system fallback gives the locations to check.
   */
  @SuppressLint("MissingPermission")
  private fun syncGeofences(places: Map<String, Place>, allowFallback: Boolean) {
    if (!locationOn()) {
      watched = emptySet()
      fix = null
      go(watch.stopFallback())
      return
    }
    if (places.keys == watched) return
    val now = SystemClock.elapsedRealtime()
    if (now - lastRegister < REGISTER_RETRY_MS && lastRegister != 0L) return
    lastRegister = now
    go(watch.registering())
    val client = LocationServices.getGeofencingClient(context)
    @OptIn(UsersOwn::class)
    val fences = places.map { (id, p) ->
      Geofence.Builder()
        .setRequestId(id)
        .setCircularRegion(p.latitude, p.longitude, p.radiusMeters.toFloat())
        .setExpirationDuration(Geofence.NEVER_EXPIRE)
        .setTransitionTypes(Geofence.GEOFENCE_TRANSITION_ENTER or Geofence.GEOFENCE_TRANSITION_EXIT)
        .build()
    }
    val request = GeofencingRequest.Builder()
      // Google reports at once, place by place, whether the phone starts inside or outside.
      .setInitialTrigger(GeofencingRequest.INITIAL_TRIGGER_ENTER or GeofencingRequest.INITIAL_TRIGGER_EXIT)
      .addGeofences(fences)
      .build()
    runCatching {
      client.removeGeofences(geofenceIntent(context)).addOnCompleteListener {
        if (watch.source != PlaceSource.GOOGLE) return@addOnCompleteListener
        client.addGeofences(request, geofenceIntent(context))
          .addOnSuccessListener {
            if (watch.source != PlaceSource.GOOGLE) return@addOnSuccessListener
            Log.d(TAG, "Geofences registered: ${places.size}")
            DiagnosticLog.log("place") { "geofences registered: ${places.size}" }
            go(watch.stopFallback())
            watched = places.keys
            lastRegister = 0L
          }
          .addOnFailureListener {
            if (watch.source != PlaceSource.GOOGLE) return@addOnFailureListener
            Log.w(TAG, "Geofences not available", it)
            DiagnosticLog.log("place") { "geofences not available, code ${(it as? ApiException)?.statusCode ?: it.javaClass.simpleName}" }
            onGeofenceRegistrationFailed(allowFallback)
          }
      }
    }
  }

  /** Falls back to periodic system updates while continuing to retry geofence registration. */
  internal fun onGeofenceRegistrationFailed(allowFallback: Boolean) {
    if (!allowFallback) return go(watch.stopFallback())
    if (!watch.isFallback) DiagnosticLog.log("place") { "without geofences: asks Android for locations" }
    go(watch.startFallback(elapsed()))
  }

  /** A geofence report: the circles entered or left, and the location that caused it. */
  internal fun onTransition(ids: List<String>, entered: Boolean, location: Location? = null) {
    Log.d(TAG, "Geofence ${if (entered) "entered" else "left"}: ${ids.size}")
    DiagnosticLog.log("place") { "geofence ${if (entered) "entered" else "left"}: ${ids.map(::nameInLog)}" }
    if (location?.isMock == true) return DiagnosticLog.warn { "geofence report with a made up location, not counted" }
    val reading = location?.let(::reading)
    val all = circles((context.applicationContext as? HaltNowApp)?.repository?.state?.value)
    go(watch.reported(ids, entered, reading, all, elapsed(), canLocate()))
    changed()
  }

  /** Geofences failed: they are registered again, and meanwhile what was known is checked. */
  internal fun onGeofenceError(code: Int = 0) {
    DiagnosticLog.log("place") { "geofences stopped, code $code" }
    watched = emptySet()
    lastRegister = 0L
    go(watch.geofencesStopped())
    changed()
  }

  // ---- With Google: checks ----

  @SuppressLint("MissingPermission")
  private fun startCheck(until: Long) {
    checksStarted++
    DiagnosticLog.log("place") { "check starts" }
    setAlarm(until)
    val request = LocationRequest.Builder(Priority.PRIORITY_HIGH_ACCURACY, CHECK_INTERVAL_MS)
      .setDurationMillis(PlaceWatch.CHECK_MS)
      .build()
    runCatching {
      LocationServices.getFusedLocationProviderClient(context)
        .requestLocationUpdates(request, checkCallback, Looper.getMainLooper())
    }.onFailure {
      Log.w(TAG, "Location check not started", it)
      DiagnosticLog.error("location check", it)
    }
  }

  private val checkCallback = object : LocationCallback() {
    override fun onLocationResult(result: LocationResult) {
      if (isChecking) result.lastLocation?.let(::onCheckLocation)
    }
  }

  internal fun onCheckLocation(l: Location) {
    if (watch.source != PlaceSource.GOOGLE) return
    val reading = reading(l) ?: return
    fix = fixOf(l)
    go(watch.checked(reading, elapsed()))
    changed()
  }

  private val alarm = AlarmManager.OnAlarmListener {
    (context.applicationContext as? HaltNowApp)?.repository?.let { sync(it.state.value, it.now()) }
  }

  // Checks must end and repeat with the screen off too, when nothing else calls sync.
  private fun setAlarm(at: Long) {
    runCatching {
      context.getSystemService(AlarmManager::class.java)
        .setExact(AlarmManager.ELAPSED_REALTIME_WAKEUP, at, TAG, alarm, Handler(Looper.getMainLooper()))
    }.onFailure { Log.w(TAG, "Location check alarm not set", it) }
  }

  // ---- With Google: entries it misses ----

  @SuppressLint("MissingPermission")
  private fun ask() {
    asksMade++
    DiagnosticLog.detail("place") { "asks for a network location, as it may be near a place" }
    // No GPS, almost no battery next to the screen.
    val request = CurrentLocationRequest.Builder()
      .setPriority(Priority.PRIORITY_BALANCED_POWER_ACCURACY)
      .setMaxUpdateAgeMillis(ASK_MAX_AGE_MS)
      .setDurationMillis(ASK_WAIT_MS)
      .build()
    runCatching {
      LocationServices.getFusedLocationProviderClient(context).getCurrentLocation(request, null)
        .addOnSuccessListener(::onAsked)
        .addOnFailureListener { onAsked(null) }
    }.onFailure { Log.w(TAG, "Network location not available", it) }
  }

  /** The location asked for, or null if none came. */
  internal fun onAsked(l: Location?) {
    if (watch.source != PlaceSource.GOOGLE || watch.isChecking) return
    if (l == null) DiagnosticLog.log("place") { "no location came" }
    go(watch.asked(l?.let(::reading), elapsed(), canLocate()))
    changed()
  }

  // ---- Motion ----

  private val motion = object : TriggerEventListener() {
    override fun onTrigger(event: TriggerEvent?) = onMoved()
  }

  internal fun onMoved() {
    DiagnosticLog.detail("place") { "the phone moved" }
    go(watch.moved())
  }

  /** Null when it's too old to tell where the phone is now, or made up by another app. */
  private fun reading(l: Location): Reading? {
    if (l.isMock) {
      DiagnosticLog.warn { "a made up location, not counted" }
      return null
    }
    val time = l.elapsedRealtimeMillis
    val age = SystemClock.elapsedRealtime() - time
    if (age > PlaceCheck.MAX_READING_AGE_MS) {
      DiagnosticLog.log("place") { "location from ${l.provider} not counted, ${age / 1_000} s old" }
      return null
    }
    val accuracy = if (l.hasAccuracy() && l.accuracy > 0) l.accuracy.toDouble() else Double.POSITIVE_INFINITY
    // How good it is, never where.
    DiagnosticLog.log("place") { "location from ${l.provider}, within $accuracy m" }
    @OptIn(UsersOwn::class)
    val before = watch.last
    return Reading(l.latitude, l.longitude, accuracy, time).also { r -> DiagnosticLog.detail("place") { inLog(r, before) } }
  }

  private fun fixOf(l: Location) =
    Fix(l.latitude, l.longitude, l.time.takeIf { it > 0 } ?: System.currentTimeMillis())

  /** For the Diagnostic log: [r] against every place, and what is known about them. Any thread. */
  internal fun inLog(r: Reading, before: Reading?): String? = (context.applicationContext as? HaltNowApp)?.repository?.state?.value?.let {
    DiagnosticText.location(it, r, before, SystemClock.elapsedRealtime(), ::isInside)
  }

  /** How it is following places now. Any thread. */
  @OptIn(UsersOwn::class)
  internal fun inLog(): String = watch.let { w ->
    "${w.source ?: "off"}, settings fine for geofences $settingsOk, without geofences ${w.isFallback}, motion sensor ${w.hasMotionSensor}, moved ${w.hasMoved}, " +
      w.known.entries.joinToString { (id, k) -> "${nameInLog(id)} ${nameInLog(k.inside)}${if (k.proven) "" else " not sure"}" }.ifEmpty { "nothing known" }
  }

  /** In the Diagnostic log a place is only a number. */
  private fun nameInLog(id: String): String =
    DiagnosticText.place(id)

  private fun nameInLog(inside: Boolean?) = DiagnosticText.side(inside)

  /** What is blocked follows the new status now. */
  private fun changed() {
    (context.applicationContext as? HaltNowApp)?.blocking?.refresh()
  }

  // ---- Without Google ----

  private val systemListener = LocationListener { onLocation(it) }

  internal fun onLocation(l: Location) {
    fix = fixOf(l)
    reading(l)?.let { go(watch.located(it, elapsed())) }
    changed()
  }

  /** Periodic system updates, high accuracy so small places are still told apart. */
  @SuppressLint("MissingPermission")
  private fun listen(every: Long, starting: Boolean) {
    DiagnosticLog.detail("place") { "a location every ${every / 1_000} s" }
    val lm = context.getSystemService(LocationManager::class.java)
    val request = SystemLocationRequest.Builder(every)
      .setQuality(SystemLocationRequest.QUALITY_HIGH_ACCURACY)
      .setMinUpdateIntervalMillis(minOf(every, PlaceWatch.NEAR_INTERVAL_MS))
      .build()
    runCatching {
      lm.requestLocationUpdates(LocationManager.FUSED_PROVIDER, request, context.mainExecutor, systemListener)
      // Last, since it can change how often the updates come.
      if (starting) lm.getLastKnownLocation(LocationManager.FUSED_PROVIDER)?.let(::onLocation)
    }
  }

  companion object {
    private const val TAG = "HaltNow"
    private const val ASK_WAIT_MS = 10_000L
    private const val ASK_MAX_AGE_MS = 30_000L
    private const val REGISTER_RETRY_MS = 60_000L
    private const val SETTINGS_CHECK_MS = 30_000L
    private const val CHECK_INTERVAL_MS = 2_000L

    /** What geofences need: mostly network location (Wi-Fi and mobile networks). */
    fun settingsRequest(): LocationSettingsRequest = LocationSettingsRequest.Builder()
      .addLocationRequest(LocationRequest.Builder(Priority.PRIORITY_BALANCED_POWER_ACCURACY, 60_000L).build())
      .build()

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
    if (event.hasError()) return places.onGeofenceError(event.errorCode)
    val ids = event.triggeringGeofences?.map { it.requestId } ?: return
    when (event.geofenceTransition) {
      Geofence.GEOFENCE_TRANSITION_ENTER -> places.onTransition(ids, entered = true, event.triggeringLocation)
      Geofence.GEOFENCE_TRANSITION_EXIT -> places.onTransition(ids, entered = false, event.triggeringLocation)
    }
  }
}
