package io.github.teoang.haltnow.data

import android.Manifest
import android.location.Location
import android.location.LocationManager
import android.os.SystemClock
import androidx.test.core.app.ApplicationProvider
import io.github.teoang.haltnow.HaltNowApp
import io.github.teoang.haltnow.core.AppState
import io.github.teoang.haltnow.core.Place
import io.github.teoang.haltnow.core.PlaceStates
import io.github.teoang.haltnow.core.PlaceStatus
import io.github.teoang.haltnow.core.Profile
import io.github.teoang.haltnow.core.ProfileOptions
import io.github.teoang.haltnow.core.Settings
import java.time.Duration
import java.time.LocalDateTime
import java.time.ZoneId
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.ShadowSystemClock

@RunWith(RobolectricTestRunner::class)
class PlaceTrackerTest {

  private lateinit var app: HaltNowApp
  private lateinit var tracker: PlaceTracker
  private val rome = ZoneId.of("Europe/Rome")
  private val office = Place("Office", 45.46420, 9.18998, radiusMeters = 200)

  private fun at(iso: String): Long =
    LocalDateTime.parse(iso).atZone(rome).toInstant().toEpochMilli()

  private fun scheduledState(
    lessPrecise: Boolean,
    apps: Set<String> = setOf("com.instagram.android"),
    options: ProfileOptions = ProfileOptions(),
  ) = AppState(
    settings = Settings(lessPreciseLocation = lessPrecise),
    profiles = listOf(
      Profile(
        id = "office",
        name = "Office",
        enabled = true,
        appRules = apps.associateWith { io.github.teoang.haltnow.core.AppRule.BLOCKED },
        days = (1..5).toSet(),
        windows = listOf(io.github.teoang.haltnow.core.TimeWindow(10 * 60, 13 * 60)),
        places = listOf(office),
        options = options,
      ),
    ),
  )

  @Before
  fun setUp() {
    app = ApplicationProvider.getApplicationContext()
    shadowOf(app).grantPermissions(
      Manifest.permission.ACCESS_FINE_LOCATION,
      Manifest.permission.ACCESS_BACKGROUND_LOCATION,
    )
    shadowOf(app.getSystemService(LocationManager::class.java)).setLocationEnabled(true)
    tracker = PlaceTracker(app)
  }

  @After
  fun tearDown() {
    tracker.stop()
  }

  @Test
  fun `system location tracking runs inside the profile window and stops outside it`() {
    val lm = shadowOf(app.getSystemService(LocationManager::class.java))
    val state = scheduledState(lessPrecise = true)

    // Monday 09:00: before 10:00-13:00 window.
    tracker.sync(state, at("2026-03-02T09:00"), rome, screenOn = true)
    assertFalse(tracker.isTracking)
    assertTrue(lm.locationUpdateListeners.isEmpty())

    // Monday 11:00: inside window.
    tracker.sync(state, at("2026-03-02T11:00"), rome, screenOn = true)
    assertTrue(tracker.isTracking)
    assertFalse(lm.locationUpdateListeners.isEmpty())

    // Monday 14:00: after window ends, updates must stop.
    tracker.sync(state, at("2026-03-02T14:00"), rome, screenOn = true)
    assertFalse(tracker.isTracking)
    assertTrue(lm.locationUpdateListeners.isEmpty())
  }

  @Test
  fun `google location tracking starts inside the profile window and stops outside it`() {
    val state = scheduledState(lessPrecise = false)

    // Monday 14:00: outside 10:00-13:00 window.
    tracker.sync(state, at("2026-03-02T14:00"), rome, screenOn = true)
    assertFalse(tracker.isTracking)

    // Monday 11:00: inside window.
    tracker.sync(state, at("2026-03-02T11:00"), rome, screenOn = true)
    assertTrue(tracker.isTracking)

    // Monday 13:00: exact end of window stops tracking.
    tracker.sync(state, at("2026-03-02T13:00"), rome, screenOn = true)
    assertFalse(tracker.isTracking)
  }

  @Test
  fun `empty profile does not track until a rule is added`() {
    val empty = scheduledState(lessPrecise = true, apps = emptySet())
    val t = at("2026-03-02T11:00")
    tracker.sync(empty, t, rome, screenOn = true)
    assertFalse(tracker.isTracking)

    val withApp = scheduledState(lessPrecise = true, apps = setOf("com.instagram.android"))
    tracker.sync(withApp, t, rome, screenOn = true)
    assertTrue(tracker.isTracking)
  }

  @Test
  fun `system polling pauses with screen off unless a profile has screen-off effects`() {
    val lm = shadowOf(app.getSystemService(LocationManager::class.java))
    val t = at("2026-03-02T11:00")

    val appsOnly = scheduledState(lessPrecise = true)
    tracker.sync(appsOnly, t, rome, screenOn = true)
    assertTrue(tracker.isTracking)
    assertFalse(lm.locationUpdateListeners.isEmpty())

    tracker.sync(appsOnly, t, rome, screenOn = false)
    assertFalse(tracker.isTracking)
    assertTrue(lm.locationUpdateListeners.isEmpty())

    tracker.sync(appsOnly, t, rome, screenOn = true)
    assertTrue(tracker.isTracking)
    assertFalse(lm.locationUpdateListeners.isEmpty())

    // With DND enabled, polling stays active even with the screen off.
    val withDnd = scheduledState(lessPrecise = true, options = ProfileOptions(doNotDisturb = true))
    tracker.sync(withDnd, t, rome, screenOn = false)
    assertTrue(tracker.isTracking)
    assertFalse(lm.locationUpdateListeners.isEmpty())
  }

  private val monday = at("2026-03-02T11:00")
  private val officeId = PlaceStates.key(office)
  private val here = scheduledState(lessPrecise = false)

  /** A location this many meters north of the office. */
  private fun location(meters: Double, accuracy: Float) = Location("test").apply {
    latitude = office.latitude + meters / 111_195.0
    longitude = office.longitude
    this.accuracy = accuracy
    time = monday
    elapsedRealtimeNanos = SystemClock.elapsedRealtimeNanos()
  }

  private fun sync(screenOn: Boolean = true, t: PlaceTracker = tracker) = t.sync(here, monday, rome, screenOn)

  private fun pass(minutes: Long) = ShadowSystemClock.advanceBy(Duration.ofMinutes(minutes))

  /** Runs out the current check without a single location. */
  private fun checkFindsNothing() {
    ShadowSystemClock.advanceBy(Duration.ofSeconds(31))
    sync()
    assertFalse(tracker.isChecking)
  }

  private fun seconds(n: Long) = ShadowSystemClock.advanceBy(Duration.ofSeconds(n))

  private fun gpsFinds(meters: Double) = tracker.onCheckLocation(location(meters, 10f))

  private fun leave(meters: Double = 2_000.0) {
    tracker.onTransition(listOf(officeId), entered = false, location(meters, 10f))
    assertEquals(false, tracker.isInside(officeId))
    assertFalse(tracker.isChecking)
  }

  private fun startInside() {
    sync()
    tracker.onTransition(listOf(officeId), entered = true, location(20.0, 15f))
    assertEquals(true, tracker.isInside(officeId))
    assertFalse(tracker.isChecking)
  }

  @Test
  fun `a geofence exit from a rough location keeps the phone inside and checks with GPS`() {
    startInside()
    val before = tracker.checksStarted
    tracker.onTransition(listOf(officeId), entered = false, location(600.0, 800f))
    assertEquals(true, tracker.isInside(officeId))
    assertTrue(tracker.isChecking)
    assertEquals(before + 1, tracker.checksStarted)

    // GPS finds the phone well outside: now it's a real exit, and nothing is left to check.
    gpsFinds(600.0)
    assertEquals(false, tracker.isInside(officeId))
    assertFalse(tracker.isChecking)
    pass(1)
    sync()
    assertEquals(before + 1, tracker.checksStarted)
  }

  @Test
  fun `inside, nothing is asked however long the screen is on`() {
    startInside()
    val checks = tracker.checksStarted
    tracker.onMoved()
    repeat(30) {
      pass(1)
      sync()
    }
    assertEquals(0, tracker.asksMade)
    assertEquals(checks, tracker.checksStarted)
  }

  @Test
  fun `outside, a location is asked at screen on and every 2 minutes, only if maybe near`() {
    startInside()
    leave(10_000.0)
    sync()
    pass(7)
    sync()
    assertEquals(0, tracker.asksMade)
    // 10 km at 20 m/s: by now the phone could be back.
    pass(1)
    sync()
    assertEquals(1, tracker.asksMade)
    pass(1)
    sync()
    assertEquals(1, tracker.asksMade)
    pass(1)
    sync()
    assertEquals(2, tracker.asksMade)
    sync(screenOn = false)
    pass(5)
    sync(screenOn = false)
    assertEquals(2, tracker.asksMade)
    sync()
    assertEquals(3, tracker.asksMade)
  }

  @Test
  fun `an entry Google never reports is found by the location asked for`() {
    startInside()
    leave()
    tracker.onAsked(location(60.0, 100f))
    assertEquals(true, tracker.isInside(officeId))
  }

  @Test
  fun `back home with only rough locations, or none, the phone is no longer outside`() {
    // Cell towers only, or airplane mode: it used to stay outside for hours, with apps open.
    tracker.hasMotionSensor = true
    for (asked in listOf({ location(600.0, 800f) }, { null }, { location(5_000.0, 5f).apply { isMock = true } })) {
      startInside()
      leave(1_000.0)
      // Still where it was surely outside: nothing to look for.
      tracker.onAsked(asked())
      assertFalse(tracker.isChecking)
      tracker.onMoved()
      tracker.onAsked(asked())
      assertTrue(tracker.isChecking)
      assertEquals(false, tracker.isInside(officeId))
      checkFindsNothing()
      assertNull(tracker.isInside(officeId))
      assertNull(PlaceTracker(app).isInside(officeId))
      // Then GPS tries again, and one clear location is enough.
      pass(1)
      sync()
      assertTrue(tracker.isChecking)
      gpsFinds(2_000.0)
      assertEquals(false, tracker.isInside(officeId))
    }
  }

  @Test
  fun `GPS that finds the phone away keeps it outside`() {
    startInside()
    leave()
    tracker.onMoved()
    tracker.onAsked(location(600.0, 800f))
    tracker.onCheckLocation(location(600.0, 500f))
    assertTrue(tracker.isChecking)
    gpsFinds(600.0)
    assertFalse(tracker.isChecking)
    assertEquals(false, tracker.isInside(officeId))
  }

  @Test
  fun `after a restart with only rough locations the phone doesn't stay outside`() {
    startInside()
    leave()
    tracker.stop()
    tracker = PlaceTracker(app)
    sync()
    checkFindsNothing()
    assertEquals(false, tracker.isInside(officeId))
    tracker.onAsked(location(600.0, 800f))
    checkFindsNothing()
    assertNull(tracker.isInside(officeId))
  }

  @Test
  fun `turning Location Accuracy off or on forgets where the phone was`() {
    startInside()
    leave()
    tracker.onSettings(false)
    assertEquals(null, tracker.isInside(officeId))
    sync()
    gpsFinds(2_000.0)
    // Known again from GPS, but it could be old by the time the setting is back on.
    tracker.onSettings(true)
    assertEquals(null, tracker.isInside(officeId))
  }

  @Test
  fun `an entry from an old location is checked with GPS`() {
    // After a restart Google said "entered" from where the phone was minutes before.
    startInside()
    leave()
    val old = location(20.0, 5f)
    pass(5)
    tracker.onTransition(listOf(officeId), entered = true, old)
    assertEquals(true, tracker.isInside(officeId))
    assertTrue(tracker.isChecking)
    gpsFinds(2_000.0)
    assertEquals(false, tracker.isInside(officeId))
  }

  @Test
  fun `without Google a silence turns GPS on for 30 seconds, only if the phone has moved`() {
    val lm = shadowOf(app.getSystemService(LocationManager::class.java))
    fun interval() = lm.getLocationRequests(LocationManager.FUSED_PROVIDER).single().intervalMillis
    tracker.hasMotionSensor = true
    systemStatus()
    tracker.onLocation(location(20.0, 15f))
    pass(30)
    systemStatus()
    assertEquals(180_000L, interval())
    tracker.onMoved()
    systemStatus()
    assertEquals(10_000L, interval())
    seconds(30)
    systemStatus()
    assertEquals(180_000L, interval())
  }

  @Test
  fun `locations made up by another app are ignored`() {
    startInside()
    val fake = { location(5_000.0, 5f).apply { isMock = true } }
    tracker.onTransition(listOf(officeId), entered = false, fake())
    repeat(3) {
      tracker.onCheckLocation(fake())
      pass(3)
    }
    assertEquals(true, tracker.isInside(officeId))
  }

  @Test
  fun `without any location checks repeat less and less often and the state stays`() {
    startInside()
    tracker.onTransition(listOf(officeId), entered = false)
    val first = tracker.checksStarted
    checkFindsNothing()
    sync()
    assertEquals(first, tracker.checksStarted)
    pass(1)
    sync()
    assertEquals(first + 1, tracker.checksStarted)
    checkFindsNothing()
    pass(1)
    sync()
    assertEquals(first + 1, tracker.checksStarted)
    // Due, but nothing needs it with the screen off.
    pass(1)
    sync(screenOn = false)
    assertEquals(first + 1, tracker.checksStarted)
    sync()
    assertEquals(first + 2, tracker.checksStarted)
    assertEquals(true, tracker.isInside(officeId))
  }

  @Test
  fun `checks go on while Google wrongly believes the phone left, so the real exit is not missed`() {
    startInside()
    tracker.onTransition(listOf(officeId), entered = false, location(600.0, 800f))
    tracker.onCheckLocation(location(20.0, 15f))
    assertEquals(true, tracker.isInside(officeId))
    assertFalse(tracker.isChecking)
    pass(1)
    sync()
    assertTrue(tracker.isChecking)
    gpsFinds(600.0)
    assertEquals(false, tracker.isInside(officeId))
  }

  @Test
  fun `an exit is checked at once even if an older doubt is waiting for its next check`() {
    sync()
    repeat(4) {
      checkFindsNothing()
      pass(10)
      sync()
    }
    checkFindsNothing()
    assertFalse(tracker.isChecking)
    tracker.onTransition(listOf(officeId), entered = false, location(600.0, 800f))
    assertTrue(tracker.isChecking)
  }

  @Test
  fun `the last state survives a restart and a geofence error`() {
    startInside()
    tracker.onGeofenceError()
    assertEquals(true, tracker.isInside(officeId))
    tracker.stop()

    tracker = PlaceTracker(app)
    sync()
    assertEquals(true, tracker.isInside(officeId))
    assertTrue(tracker.isChecking)
  }

  @Test
  fun `turning location off forgets the last state, on disk too`() {
    val lm = shadowOf(app.getSystemService(LocationManager::class.java))
    startInside()
    lm.setLocationEnabled(false)
    sync()
    assertNull(tracker.isInside(officeId))
    lm.setLocationEnabled(true)
    sync()
    assertNull(tracker.isInside(officeId))
    assertNull(PlaceTracker(app).isInside(officeId))
  }

  @Test
  fun `an old location decides nothing`() {
    startInside()
    val old = location(5_000.0, 10f)
    pass(5)
    tracker.onTransition(listOf(officeId), entered = false, old)
    assertEquals(true, tracker.isInside(officeId))
    assertTrue(tracker.isChecking)
  }

  @Test
  fun `repeated geofence failures share one check and rough fallback locations start none`() {
    sync()
    assertEquals(1, tracker.checksStarted)
    tracker.onGeofenceRegistrationFailed(allowFallback = true)
    tracker.onGeofenceRegistrationFailed(allowFallback = true)
    assertTrue(tracker.isSystemFallbackActive)
    assertEquals(1, tracker.checksStarted)

    // Fallback locations are checked too: this one proves the phone is inside.
    tracker.onLocation(location(20.0, 15f))
    assertEquals(true, tracker.isInside(officeId))
    checkFindsNothing()
    tracker.onLocation(location(600.0, 800f))
    pass(4)
    sync()
    assertEquals(true, tracker.isInside(officeId))
    assertEquals(1, tracker.checksStarted)

    // Turning screen off pauses the system fallback when no profile acts with screen off.
    sync(screenOn = false)
    assertFalse(tracker.isSystemFallbackActive)
  }

  // ---- Privacy-preserving location ----

  /** Without Google, a sync and what the rules then see. */
  private fun systemStatus(screenOn: Boolean = true): PlaceStatus? {
    val state = scheduledState(lessPrecise = true)
    app.repository.replace(state)
    tracker.sync(state, monday, rome, screenOn)
    return tracker.status()["office"]
  }

  @Test
  fun `without Google a rough location or none at all doesn't take the phone out`() {
    assertEquals(PlaceStatus.UNKNOWN, systemStatus())
    tracker.onLocation(location(20.0, 15f))
    assertEquals(PlaceStatus.INSIDE, systemStatus())

    // Shutters closed: only a cell 600 m away, then nothing for an hour.
    tracker.onLocation(location(600.0, 800f))
    assertEquals(PlaceStatus.INSIDE, systemStatus())
    pass(60)
    assertEquals(PlaceStatus.INSIDE, systemStatus())
    // The periodic updates are enough: no GPS checks through Google.
    assertEquals(0, tracker.checksStarted)

    tracker.onLocation(location(600.0, 10f))
    assertEquals(PlaceStatus.OUTSIDE, systemStatus())
    tracker.onLocation(location(20.0, 15f))
    assertEquals(PlaceStatus.INSIDE, systemStatus())
  }

  @Test
  fun `without Google locations come more often near the place`() {
    val lm = shadowOf(app.getSystemService(LocationManager::class.java))
    fun interval() = lm.getLocationRequests(LocationManager.FUSED_PROVIDER).single().intervalMillis
    systemStatus()
    tracker.onLocation(location(20.0, 15f))
    assertEquals(180_000L, interval())
    tracker.onLocation(location(450.0, 40f))
    assertEquals(PlaceStatus.OUTSIDE, systemStatus())
    assertEquals(60_000L, interval())
    tracker.onLocation(location(20_000.0, 100f))
    assertEquals(180_000L, interval())
  }

  @Test
  fun `without Google too, only rough locations or none end being outside`() {
    val lm = shadowOf(app.getSystemService(LocationManager::class.java))
    fun interval() = lm.getLocationRequests(LocationManager.FUSED_PROVIDER).single().intervalMillis
    tracker.hasMotionSensor = true
    fun leave() {
      systemStatus()
      tracker.onLocation(location(450.0, 10f))
      assertEquals(PlaceStatus.OUTSIDE, systemStatus())
      tracker.onMoved()
    }
    leave()
    tracker.onLocation(location(600.0, 800f))
    assertEquals(10_000L, interval())
    seconds(10)
    tracker.onLocation(location(600.0, 800f))
    assertEquals(PlaceStatus.OUTSIDE, systemStatus())
    seconds(20)
    tracker.onLocation(location(600.0, 800f))
    assertEquals(PlaceStatus.UNKNOWN, systemStatus())
    assertEquals(60_000L, interval())

    leave()
    pass(3)
    assertEquals(PlaceStatus.OUTSIDE, systemStatus())
    assertEquals(10_000L, interval())
    seconds(30)
    assertEquals(PlaceStatus.UNKNOWN, systemStatus())
  }

  @Test
  fun `without Google the state survives a screen-off pause but not location off`() {
    systemStatus()
    tracker.onLocation(location(20.0, 15f))
    // Paused, nothing watches the phone: unknown, which blocks.
    assertEquals(PlaceStatus.UNKNOWN, systemStatus(screenOn = false))
    assertEquals(PlaceStatus.INSIDE, systemStatus())

    val lm = shadowOf(app.getSystemService(LocationManager::class.java))
    lm.setLocationEnabled(false)
    assertEquals(PlaceStatus.UNKNOWN, systemStatus())
    lm.setLocationEnabled(true)
    assertEquals(PlaceStatus.UNKNOWN, systemStatus())
    tracker.onLocation(location(20.0, 15f))
    assertEquals(PlaceStatus.INSIDE, systemStatus())
  }
}
