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
import io.github.teoang.haltnow.core.Fix
import io.github.teoang.haltnow.core.Geo
import io.github.teoang.haltnow.core.Place
import io.github.teoang.haltnow.core.PlaceCheck
import io.github.teoang.haltnow.core.PlaceKnowledge
import io.github.teoang.haltnow.core.PlaceStates
import io.github.teoang.haltnow.core.PlaceStatus
import io.github.teoang.haltnow.core.Reading
import io.github.teoang.haltnow.guard.ProtectionService
import java.time.ZoneId
import java.util.concurrent.ConcurrentHashMap

/**
 * Where the phone is relative to each profile's places.
 *
 * With Google Play services, each place of an active (enabled, non-empty, in-schedule,
 * non-vacation) profile is a geofence (#56). Google's reports only wake HaltNow up: [PlaceCheck]
 * decides, and has the whole algorithm in pseudocode. GPS is used for a few seconds, and only
 * while there is a doubt. With the screen on, a location from Wi-Fi and mobile networks every few
 * minutes catches the crossings Google misses. The last inside or outside of each place is saved,
 * so a restart or a geofence error doesn't lose it.
 *
 * "Use a less precise location function" works without Google: Android's own fused provider,
 * asked every 3 minutes while a profile with places is in its window (paused with the screen off
 * unless an active profile with places uses DND, hidden notifications, or pause playback).
 * [PlaceCheck] decides on each of those locations too, with no checks in between.
 *
 * No permission, location off, location settings Google says geofences can't work with (Google
 * Location Accuracy off, for one) or nothing known yet: the status is unknown, and unknown blocks.
 */
class PlaceTracker(private val context: Context) {

  // The last fix, a starting point for the place picker.
  @Volatile private var fix: Fix? = null

  // What is known about each circle, by geofence id. Inside or outside is also saved.
  private val saved = context.createDeviceProtectedStorageContext().getSharedPreferences("places", Context.MODE_PRIVATE)
  private val known = ConcurrentHashMap<String, PlaceKnowledge>().apply {
    saved.all.forEach { (id, inside) -> if (inside is Boolean) put(id, PlaceKnowledge(inside)) }
  }

  // The circles to track now, those Google is watching, and its last report on each.
  private var tracked: Map<String, Place> = emptyMap()
  private var watched: Set<String> = emptySet()
  private val reports = mutableMapOf<String, Boolean>()

  // Circles in doubt, and the checks made for them. Main thread only, like all of the above.
  private val doubts = mutableSetOf<String>()
  private var checksDone = 0
  private var nextCheckAt = 0L
  private var checkEndsAt = 0L
  private var lastRegister = 0L

  @Volatile private var running: Source? = null
  private var systemFallback = false

  // Whether the phone may have moved since a location last proved where it is. Android's
  // motion sensor tells, using almost no battery; without one the phone always may have.
  private val sensors = context.getSystemService(SensorManager::class.java)
  private val motionSensor = sensors?.getDefaultSensor(Sensor.TYPE_SIGNIFICANT_MOTION)
  internal var hasMotionSensor = motionSensor != null
  private var moved = true

  // Locations from Wi-Fi and mobile networks with the screen on, and when one last said anything.
  // [ambientEvery] and [systemEvery] are the intervals asked for, 0 when off.
  private var ambientEvery = 0L
  private var systemEvery = 0L
  private var systemFastUntil = 0L
  private var lastHeard = 0L
  private var last: Reading? = null

  internal val isTracking: Boolean get() = running != null
  internal val isSystemFallbackActive: Boolean get() = systemFallback
  internal val isChecking: Boolean get() = checkEndsAt != 0L
  internal var checksStarted: Int = 0
    private set
  internal fun lastFix(): Fix? = fix
  internal fun isInside(id: String): Boolean? = known[id]?.inside

  /** Whether the phone's location settings let geofences work, as Google's settings check says. */
  @Volatile var settingsOk = true
    private set
  private var lastSettingsCheck = 0L

  private enum class Source { GOOGLE, SYSTEM }

  fun status(): Map<String, PlaceStatus> {
    val state = (context.applicationContext as? HaltNowApp)?.repository?.state?.value ?: return emptyMap()
    val available = hasPermission() && locationOn() && (running != Source.GOOGLE || settingsOk)
    // Not tracking, nothing keeps what is known up to date.
    val counts = running != null && available
    return PlaceStates.statuses(
      state,
      inside = if (counts) known.mapNotNull { (id, k) -> k.inside?.let { id to it } }.toMap() else emptyMap(),
    )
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
    // Off, the phone can move unseen: what was known no longer counts.
    if (!hasPermission() || !locationOn()) forget()
    prune(state)
    val useSystem = state.settings.lessPreciseLocation
    val places = PlaceStates.wanted(state, now, zone, screenOn = screenOn, onlyScreenOffEffects = useSystem)
    val wanted = when {
      !hasPermission() || places.isEmpty() -> null
      useSystem -> Source.SYSTEM
      else -> Source.GOOGLE
    }
    if (wanted != running) {
      stop()
      running = wanted
      if (wanted == Source.SYSTEM) {
        tracked = places
        startSystem()
      }
    } else if (wanted == Source.SYSTEM && locationOn()) {
      tracked = places
    }
    ProtectionService.trackPlaces(wanted != null)
    if (!useSystem && hasPermission() && state.profiles.any { it.places.isNotEmpty() }) checkSettings()
    wakeSystem()
    if (running == Source.GOOGLE) {
      val needsFallbackNow = screenOn ||
        PlaceStates.wanted(state, now, zone, screenOn = false, onlyScreenOffEffects = true).isNotEmpty()
      if (systemFallback && !needsFallbackNow) {
        stopSystemFallback()
        lastRegister = 0L
      }
      syncGeofences(places, needsFallbackNow)
      track(places)
      syncAmbient(screenOn && locationOn())
      checkIfDue(needsFallbackNow)
    }
    // Location turned off, permission removed: no location arrives to say so.
    changed()
  }

  fun stop() {
    val prev = running
    running = null
    when (prev) {
      Source.GOOGLE -> {
        runCatching { LocationServices.getGeofencingClient(context).removeGeofences(geofenceIntent(context)) }
        stopSystemFallback()
        syncAmbient(false)
        watched = emptySet()
        reports.clear()
        doubts.clear()
        endCheck()
        cancelAlarm()
      }
      Source.SYSTEM -> stopSystemUpdates()
      null -> {}
    }
    fix = null
    last = null
    tracked = emptyMap()
    lastRegister = 0L
    motionSensor?.let { sensors?.cancelTriggerSensor(motion, it) }
    moved = true
    ProtectionService.trackPlaces(false)
  }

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
    Log.d(TAG, "Location settings ${if (ok) "fine" else "not enough"} for geofences")
    settingsOk = ok
    // As with location off: turning it off while out and coming back must not leave apps open.
    forget()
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
      stopSystemFallback()
      return
    }
    if (places.keys == watched) return
    val now = SystemClock.elapsedRealtime()
    if (now - lastRegister < REGISTER_RETRY_MS && lastRegister != 0L) return
    lastRegister = now
    reports.clear()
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
      // Google reports at once, place by place, whether the phone starts inside or outside.
      .setInitialTrigger(GeofencingRequest.INITIAL_TRIGGER_ENTER or GeofencingRequest.INITIAL_TRIGGER_EXIT)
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
            lastRegister = 0L
          }
          .addOnFailureListener {
            if (running != Source.GOOGLE) return@addOnFailureListener
            Log.w(TAG, "Geofences not available", it)
            onGeofenceRegistrationFailed(allowFallback)
          }
      }
    }
  }

  /** Falls back to periodic system updates while continuing to retry geofence registration. */
  internal fun onGeofenceRegistrationFailed(allowFallback: Boolean) {
    if (!allowFallback) {
      stopSystemFallback()
      return
    }
    startSystemFallback()
  }

  /** A geofence report: the circles entered or left, and the location that caused it. */
  internal fun onTransition(ids: List<String>, entered: Boolean, location: Location? = null) {
    Log.d(TAG, "Geofence ${if (entered) "entered" else "left"}: ${ids.size}")
    if (location?.isMock == true) return
    val reading = location?.let(::reading)
    if (reading != null) lastHeard = SystemClock.elapsedRealtime()
    val places = allPlaces()
    ids.forEach { id ->
      val place = places[id] ?: return@forEach
      // News from Google: an old doubt about this place doesn't make it wait.
      if (reports.put(id, entered) != entered) doubts.remove(id)
      val before = known[id] ?: PlaceKnowledge()
      val after = when {
        entered -> PlaceCheck.entered(place, before, reading)
        before.inside == false -> before.copy(proven = true)
        reading != null -> check(place, before, reading)
        else -> before.copy(proven = false)
      }
      learn(id, after)
    }
    if (doubts.isNotEmpty()) startCheckOrWait() else if (isChecking) finishCheck()
    changed()
  }

  /** Geofences failed: they are registered again, and meanwhile what was known is checked. */
  internal fun onGeofenceError() {
    watched = emptySet()
    lastRegister = 0L
    reports.clear()
    doubt(tracked.keys)
    changed()
  }

  // ---- With Google: checks ----

  private fun allPlaces(): Map<String, Place> {
    val state = (context.applicationContext as? HaltNowApp)?.repository?.state?.value
    return state?.profiles.orEmpty().flatMap { it.places }.associateBy(PlaceStates::key) + tracked
  }

  /** Starts from what is saved for the places not tracked until now, and checks it. */
  private fun track(places: Map<String, Place>) {
    if (!locationOn()) return
    val added = places.keys - tracked.keys
    tracked = places
    doubts.retainAll(places.keys)
    doubt(added)
  }

  /** Saves what is now known, and keeps checking while it's not proven or Google disagrees. */
  private fun learn(id: String, now: PlaceKnowledge, mayDoubt: Boolean = true) {
    val before = known.put(id, now)
    if (now.proven) watchMotion()
    if (now.inside != null && now.inside != before?.inside) saved.edit().putBoolean(id, now.inside!!).apply()
    val agreed = reports[id].let { it == null || it == now.inside }
    if (now.proven && agreed) doubts.remove(id) else if (mayDoubt) doubt(setOf(id))
  }

  /** Places the user removed aren't kept. */
  private fun prune(state: AppState) {
    if (known.isEmpty()) return
    val gone = known.keys - state.profiles.flatMap { it.places }.map(PlaceStates::key).toSet()
    if (gone.isEmpty()) return
    val edit = saved.edit()
    gone.forEach { known.remove(it); edit.remove(it) }
    edit.apply()
  }

  private fun forget() {
    if (known.isEmpty() && tracked.isEmpty()) return
    known.clear()
    saved.edit().clear().apply()
    tracked = emptyMap()
    reports.clear()
    doubts.clear()
    endCheck()
    cancelAlarm()
  }

  /** The first check is due right away; a place already in doubt keeps its waits. */
  private fun doubt(ids: Set<String>) {
    if (!doubts.addAll(ids)) return
    checksDone = 0
    nextCheckAt = 0L
  }

  /** After a location or a report that left a doubt. An older doubt keeps its waits. */
  private fun startCheckOrWait() {
    if (running != Source.GOOGLE || isChecking) return
    val now = SystemClock.elapsedRealtime()
    val confirm = confirmAt()
    when {
      confirm != null && confirm - now <= CHECK_MS -> startCheck()
      // Still, the location is likely wrong, and GPS would say the same: wait for the next one.
      nextCheckAt == 0L && (confirm == null || moved) -> startCheck()
      nextCheckAt == 0L -> planNextCheck()
      nextCheckAt <= now -> if (isWorthChecking()) startCheck()
      // Only ever sooner: locations that keep coming must not put the check off.
      confirm != null && confirm < nextCheckAt -> planNextCheck()
    }
  }

  /** When one more location can settle a doubt. */
  private fun confirmAt(): Long? = doubts.mapNotNull { known[it]?.confirmAt }.minOrNull()

  /** [needed]: the screen is on, or a profile acts with it off. */
  private fun checkIfDue(needed: Boolean) {
    val now = SystemClock.elapsedRealtime()
    // No network to tell where the phone is (airplane mode), and it isn't where it was.
    if (needed && ambientEvery != 0L && moved && doubts.isEmpty() && now - lastHeard > 2 * ambientEvery) doubt(tracked.keys)
    if (isChecking) {
      if (now >= checkEndsAt) finishCheck()
    } else if (doubts.isNotEmpty() && now >= nextCheckAt && (nextCheckAt == 0L || needed && isWorthChecking())) {
      startCheck()
    }
  }

  /** Again and again, GPS has nothing new to say about a phone still where it was inside. */
  private fun isWorthChecking() = moved || confirmAt() != null || doubts.any { known[it]?.inside != true }

  /**
   * A few readings at high accuracy, until they settle every doubt or time runs out. One reading
   * isn't enough: the first is often a rough one, before GPS finds the phone.
   */
  @SuppressLint("MissingPermission")
  private fun startCheck() {
    if (running != Source.GOOGLE || !hasPermission() || !locationOn()) return
    checksStarted++
    checkEndsAt = SystemClock.elapsedRealtime() + CHECK_MS
    setAlarm(checkEndsAt)
    val request = LocationRequest.Builder(Priority.PRIORITY_HIGH_ACCURACY, CHECK_INTERVAL_MS)
      .setDurationMillis(CHECK_MS)
      .build()
    runCatching {
      LocationServices.getFusedLocationProviderClient(context)
        .requestLocationUpdates(request, checkCallback, Looper.getMainLooper())
    }.onFailure { Log.w(TAG, "Location check not started", it) }
  }

  private val checkCallback = object : LocationCallback() {
    override fun onLocationResult(result: LocationResult) {
      if (isChecking) result.lastLocation?.let(::onCheckLocation)
    }
  }

  internal fun onCheckLocation(l: Location) {
    if (running != Source.GOOGLE) return
    val reading = reading(l) ?: return
    fix = fixOf(l)
    lastHeard = SystemClock.elapsedRealtime()
    val ids = doubts.toList()
    ids.forEach { id -> tracked[id]?.let { learn(id, check(it, known[id] ?: PlaceKnowledge(), reading)) } }
    if (isChecking && ids.all { known[it]?.proven == true }) finishCheck()
    changed()
  }

  private fun endCheck() {
    if (!isChecking) return
    checkEndsAt = 0L
    runCatching { LocationServices.getFusedLocationProviderClient(context).removeLocationUpdates(checkCallback) }
  }

  private fun finishCheck() {
    endCheck()
    checksDone++
    planNextCheck()
  }

  private fun planNextCheck() {
    if (doubts.isEmpty()) return cancelAlarm()
    val now = SystemClock.elapsedRealtime()
    val retry = now + PlaceCheck.retryDelayMs(checksDone)
    val confirm = confirmAt()
    nextCheckAt = if (confirm != null && confirm > now) confirm else retry
    setAlarm(nextCheckAt)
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

  private fun cancelAlarm() {
    runCatching { context.getSystemService(AlarmManager::class.java).cancel(alarm) }
  }

  // ---- With Google: crossings it misses ----

  private val ambientCallback = object : LocationCallback() {
    override fun onLocationResult(result: LocationResult) {
      result.lastLocation?.let(::onAmbient)
    }
  }

  /** How often to look for crossings. An entry seen late leaves apps open: near a place, sooner. */
  private fun interval(): Long {
    val r = last
    val near = tracked.any { (id, p) ->
      known[id]?.inside == false && (r == null ||
        Geo.distanceMeters(p.latitude, p.longitude, r.latitude, r.longitude) - p.radiusMeters - r.accuracyMeters < NEAR_METERS)
    }
    return if (near) NEAR_INTERVAL_MS else INTERVAL_MS
  }

  /** Wi-Fi and mobile networks only: no GPS, almost no battery next to the screen. */
  @SuppressLint("MissingPermission")
  private fun syncAmbient(on: Boolean) {
    val every = if (on) interval() else 0L
    if (every == ambientEvery) return
    if (ambientEvery == 0L) lastHeard = SystemClock.elapsedRealtime()
    ambientEvery = every
    val client = LocationServices.getFusedLocationProviderClient(context)
    runCatching {
      if (!on) client.removeLocationUpdates(ambientCallback)
      else {
        val request = LocationRequest.Builder(Priority.PRIORITY_BALANCED_POWER_ACCURACY, every)
          .setMinUpdateIntervalMillis(AMBIENT_MIN_MS)
          .setMaxUpdateAgeMillis(AMBIENT_MIN_MS)
          .build()
        client.requestLocationUpdates(request, ambientCallback, Looper.getMainLooper())
      }
    }.onFailure { Log.w(TAG, "Network locations not available", it) }
  }

  /** Counts only if it says something new: a rough one is no reason to turn GPS on. */
  internal fun onAmbient(l: Location) {
    if (running != Source.GOOGLE || isChecking) return
    val reading = reading(l) ?: return
    lastHeard = SystemClock.elapsedRealtime()
    for ((id, place) in tracked) {
      val before = known[id] ?: PlaceKnowledge()
      val after = check(place, before, reading)
      if (after.proven || after.doubtSince != null || after.inside != before.inside) learn(id, after)
    }
    if (doubts.isNotEmpty()) startCheckOrWait()
    if (ambientEvery != 0L) syncAmbient(true)
    changed()
  }

  // ---- Motion ----

  private val motion = object : TriggerEventListener() {
    override fun onTrigger(event: TriggerEvent?) = onMoved()
  }

  /** From now on the phone hasn't moved, until the sensor says so (once). */
  private fun watchMotion() {
    if (!moved || !hasMotionSensor) return
    moved = motionSensor?.let { sensors?.requestTriggerSensor(motion, it) } == false
  }

  internal fun onMoved() {
    moved = true
  }

  private fun check(place: Place, known: PlaceKnowledge, reading: Reading) =
    PlaceCheck.check(place, known, reading, still = !moved)

  /** Null when it's too old to tell where the phone is now, or made up by another app. */
  private fun reading(l: Location): Reading? {
    if (l.isMock) return null
    val time = l.elapsedRealtimeMillis
    if (SystemClock.elapsedRealtime() - time > PlaceCheck.MAX_READING_AGE_MS) return null
    val accuracy = if (l.hasAccuracy() && l.accuracy > 0) l.accuracy.toDouble() else Double.POSITIVE_INFINITY
    return Reading(l.latitude, l.longitude, accuracy, time).also { last = it }
  }

  private fun fixOf(l: Location) =
    Fix(l.latitude, l.longitude, l.time.takeIf { it > 0 } ?: System.currentTimeMillis())

  /** What is blocked follows the new status now. */
  private fun changed() {
    (context.applicationContext as? HaltNowApp)?.blocking?.refresh()
  }

  // ---- Without Google ----

  private val systemListener = LocationListener { onLocation(it) }

  internal fun onLocation(l: Location) {
    fix = fixOf(l)
    // Without geofences every location is checked, since nothing reports the crossings.
    reading(l)?.let { r ->
      lastHeard = SystemClock.elapsedRealtime()
      // The next update comes anyway: a rough one is no reason to turn GPS on.
      tracked.forEach { (id, place) ->
        learn(id, check(place, known[id] ?: PlaceKnowledge(), r), mayDoubt = false)
      }
      val soon = SystemClock.elapsedRealtime() + PlaceCheck.CONFIRM_MS
      val confirming = tracked.keys.any { id -> known[id]?.confirmAt?.let { it <= soon } == true }
      val every = if (confirming) FAST_INTERVAL_MS else interval()
      if (confirming) systemFastUntil = soon + CHECK_MS
      if (every != systemEvery) startSystem(every)
    }
    changed()
  }

  /** Updates can stop coming. If the phone has moved meanwhile, a short burst turns GPS on. */
  private fun wakeSystem() {
    if (systemEvery == 0L) return
    val now = SystemClock.elapsedRealtime()
    if (systemEvery == FAST_INTERVAL_MS) {
      if (now < systemFastUntil) return
      lastHeard = now
      startSystem(interval())
    } else if (moved && now - lastHeard > 2 * systemEvery) {
      systemFastUntil = now + CHECK_MS
      startSystem(FAST_INTERVAL_MS)
    }
  }

  private fun startSystemFallback() {
    if (systemFallback || running != Source.GOOGLE) return
    systemFallback = true
    startSystem()
  }

  private fun stopSystemFallback() {
    if (!systemFallback) return
    systemFallback = false
    stopSystemUpdates()
  }

  private fun stopSystemUpdates() {
    systemEvery = 0L
    runCatching { context.getSystemService(LocationManager::class.java).removeUpdates(systemListener) }
  }

  /** Periodic system updates, high accuracy so small places are still told apart. */
  @SuppressLint("MissingPermission")
  private fun startSystem(every: Long = INTERVAL_MS) {
    val starting = systemEvery == 0L
    if (starting) lastHeard = SystemClock.elapsedRealtime()
    systemEvery = every
    val lm = context.getSystemService(LocationManager::class.java)
    val request = SystemLocationRequest.Builder(every)
      .setQuality(SystemLocationRequest.QUALITY_HIGH_ACCURACY)
      .setMinUpdateIntervalMillis(minOf(every, NEAR_INTERVAL_MS))
      .build()
    runCatching {
      lm.requestLocationUpdates(LocationManager.FUSED_PROVIDER, request, context.mainExecutor, systemListener)
      // Last, since it can change how often the updates come.
      if (starting) lm.getLastKnownLocation(LocationManager.FUSED_PROVIDER)?.let(::onLocation)
    }
  }

  companion object {
    private const val TAG = "HaltNow"
    private const val INTERVAL_MS = 3 * 60_000L
    private const val NEAR_INTERVAL_MS = 60_000L
    private const val NEAR_METERS = 3_000
    private const val FAST_INTERVAL_MS = 10_000L
    private const val AMBIENT_MIN_MS = 30_000L
    private const val REGISTER_RETRY_MS = 60_000L
    private const val SETTINGS_CHECK_MS = 30_000L
    private const val CHECK_MS = 30_000L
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
    if (event.hasError()) return places.onGeofenceError()
    val ids = event.triggeringGeofences?.map { it.requestId } ?: return
    when (event.geofenceTransition) {
      Geofence.GEOFENCE_TRANSITION_ENTER -> places.onTransition(ids, entered = true, event.triggeringLocation)
      Geofence.GEOFENCE_TRANSITION_EXIT -> places.onTransition(ids, entered = false, event.triggeringLocation)
    }
  }
}
