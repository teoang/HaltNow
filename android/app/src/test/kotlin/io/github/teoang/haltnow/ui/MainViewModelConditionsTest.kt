package io.github.teoang.haltnow.ui

import android.Manifest
import android.location.Location
import android.location.LocationManager
import android.os.SystemClock
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.test.core.app.ApplicationProvider
import io.github.teoang.haltnow.HaltNowApp
import io.github.teoang.haltnow.core.AppRule
import io.github.teoang.haltnow.core.AppState
import io.github.teoang.haltnow.core.BlockEngine
import io.github.teoang.haltnow.core.Place
import io.github.teoang.haltnow.core.PlaceMode
import io.github.teoang.haltnow.core.PlaceStatus
import io.github.teoang.haltnow.core.Profile
import io.github.teoang.haltnow.core.Settings
import java.time.Duration
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.ShadowSystemClock

@RunWith(RobolectricTestRunner::class)
class MainViewModelConditionsTest {

  @Test
  fun `conditions include current place status so home does not show outside place profiles as blocking`() {
    val app = ApplicationProvider.getApplicationContext<HaltNowApp>()
    shadowOf(app).grantPermissions(
      Manifest.permission.ACCESS_FINE_LOCATION,
      Manifest.permission.ACCESS_BACKGROUND_LOCATION,
    )
    shadowOf(app.getSystemService(LocationManager::class.java)).setLocationEnabled(true)

    val office = Place("Office", 45.46420, 9.18998, radiusMeters = 200)
    val profile = Profile(
      id = "p-place",
      name = "Office",
      enabled = true,
      alwaysOn = true,
      places = listOf(office),
      placeMode = PlaceMode.BLOCK_HERE,
      appRules = mapOf("com.instagram.android" to AppRule.BLOCKED),
    )
    app.repository.replace(AppState(settings = Settings(lessPreciseLocation = true), profiles = listOf(profile)))
    app.places.sync(app.repository.state.value, screenOn = true)
    fun away() = app.places.onLocation(
      Location("test").apply {
        latitude = 41.9028
        longitude = 12.4964
        accuracy = 20f
        time = System.currentTimeMillis()
        elapsedRealtimeNanos = SystemClock.elapsedRealtimeNanos()
      },
    )
    away()
    ShadowSystemClock.advanceBy(Duration.ofSeconds(20))
    away()

    val store = ViewModelStore()
    try {
      val vm = ViewModelProvider(
        store,
        ViewModelProvider.AndroidViewModelFactory.getInstance(app),
      )[MainViewModel::class.java]
      val conditions = vm.conditions()
      assertEquals(PlaceStatus.OUTSIDE, conditions.places[profile.id])
      assertEquals(
        BlockEngine.Status.ON_OUTSIDE_AREA,
        BlockEngine.status(profile, app.repository.state.value, conditions),
      )
    } finally {
      store.clear()
      app.places.stop()
    }
  }
}
