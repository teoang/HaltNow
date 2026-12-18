package io.github.teoang.haltnow.data

import android.Manifest
import android.location.Location
import android.location.LocationManager
import androidx.test.core.app.ApplicationProvider
import io.github.teoang.haltnow.HaltNowApp
import io.github.teoang.haltnow.core.AppState
import io.github.teoang.haltnow.core.Place
import io.github.teoang.haltnow.core.Profile
import io.github.teoang.haltnow.core.ProfileOptions
import io.github.teoang.haltnow.core.Settings
import java.time.LocalDateTime
import java.time.ZoneId
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf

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

  @Test
  fun `repeated geofence failures do not re-trigger currentLocation once system fallback is active`() {
    val state = scheduledState(lessPrecise = false)
    val t = at("2026-03-02T11:00")
    tracker.sync(state, t, rome, screenOn = true)
    assertTrue(tracker.isTracking)

    // First failure activates system fallback and asks for one initial location since fix is null.
    tracker.onGeofenceRegistrationFailed(allowFallback = true)
    assertTrue(tracker.isSystemFallbackActive)
    assertEquals(1, tracker.currentLocationRequests)

    // Subsequent retry failures keep system fallback running without double-polling currentLocation.
    tracker.onGeofenceRegistrationFailed(allowFallback = true)
    tracker.onGeofenceRegistrationFailed(allowFallback = true)
    assertTrue(tracker.isSystemFallbackActive)
    assertEquals(1, tracker.currentLocationRequests)

    // Turning screen off pauses the system fallback when no profile acts with screen off.
    tracker.sync(state, t, rome, screenOn = false)
    assertFalse(tracker.isSystemFallbackActive)

    // Once a fix is already known, entering fallback again doesn't need an extra currentLocation call.
    tracker.onLocation(
      Location("test").apply {
        latitude = 45.46420
        longitude = 9.18998
        time = t
      },
    )
    tracker.onGeofenceRegistrationFailed(allowFallback = true)
    assertTrue(tracker.isSystemFallbackActive)
    assertEquals(1, tracker.currentLocationRequests)
  }
}
