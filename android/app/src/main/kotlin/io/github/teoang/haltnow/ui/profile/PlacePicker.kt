package io.github.teoang.haltnow.ui.profile

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.PointF
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.location.LocationRequest as SystemLocationRequest
import android.os.Looper
import android.os.SystemClock
import android.view.MotionEvent
import android.view.ViewConfiguration
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.movableContentOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSerializable
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.pointer.pointerInput
import io.github.teoang.haltnow.core.UsersOwn
import io.github.teoang.haltnow.diagnostics.Shown
import io.github.teoang.haltnow.ui.components.EyeButton
import io.github.teoang.haltnow.ui.components.NameText
import io.github.teoang.haltnow.ui.components.hiddenColor
import kotlinx.serialization.Serializable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.max
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.app.ActivityCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.google.android.gms.location.LocationCallback
import com.google.android.gms.location.LocationRequest
import com.google.android.gms.location.LocationResult
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import io.github.teoang.haltnow.BuildConfig
import io.github.teoang.haltnow.HaltNowApp
import io.github.teoang.haltnow.R
import io.github.teoang.haltnow.core.FieldKeys
import io.github.teoang.haltnow.core.LocationAccess
import io.github.teoang.haltnow.core.MAX_PLACES
import io.github.teoang.haltnow.core.Permission
import io.github.teoang.haltnow.core.Place
import io.github.teoang.haltnow.core.PlaceMode
import io.github.teoang.haltnow.core.Profile
import io.github.teoang.haltnow.guard.PermissionCheck
import io.github.teoang.haltnow.guard.PermissionIntents
import io.github.teoang.haltnow.ui.components.AddRow
import io.github.teoang.haltnow.ui.components.BigButton
import io.github.teoang.haltnow.ui.components.FieldShape
import io.github.teoang.haltnow.ui.components.Format
import io.github.teoang.haltnow.ui.components.Group
import io.github.teoang.haltnow.ui.components.HaltSheet
import io.github.teoang.haltnow.ui.components.LeadIcon
import io.github.teoang.haltnow.ui.components.Segments
import io.github.teoang.haltnow.ui.components.SettingRow
import io.github.teoang.haltnow.ui.components.SquareIconButton
import io.github.teoang.haltnow.ui.components.StepSlider
import io.github.teoang.haltnow.ui.components.ThemedDialogBars
import io.github.teoang.haltnow.ui.components.groupShape
import io.github.teoang.haltnow.ui.components.haltFieldColors
import io.github.teoang.haltnow.ui.components.isSideways
import io.github.teoang.haltnow.ui.components.segmentTick
import io.github.teoang.haltnow.ui.components.typingSideways
import io.github.teoang.haltnow.ui.home.MissingPermissionsCard
import io.github.teoang.haltnow.ui.home.findActivity
import io.github.teoang.haltnow.ui.home.shouldOpenLocationSettings
import io.github.teoang.haltnow.ui.theme.LocalHaltColors
import java.util.UUID
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.log2
import kotlin.math.max
import kotlin.math.min
import okhttp3.OkHttpClient
import org.maplibre.android.MapLibre
import org.maplibre.android.camera.CameraPosition
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.MapLibreMapOptions
import org.maplibre.android.maps.MapView
import org.maplibre.android.maps.Style
import org.maplibre.android.module.http.HttpRequestUtil
import io.github.teoang.haltnow.ui.components.AppIcons
import androidx.compose.ui.res.painterResource

/** What the map picker is open for: a new place, or the place at [index]. */
@Serializable
private data class Picking(val index: Int?)

private val LatLngSaver = Saver<LatLng?, DoubleArray>(
  save = { if (it == null) DoubleArray(0) else doubleArrayOf(it.latitude, it.longitude) },
  restore = { if (it.size < 2) null else LatLng(it[0], it[1]) },
)

/**
 * A profile's places (#24): where it blocks, or everywhere except where. Places can be added
 * from the ones saved in any profile ([saved]) or picked on the map, and removed one by one.
 * Without [canAddNew] only the saved ones can be added. [waiting] are the fields of the profile
 * with a change waiting: each place and the mode have their own.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PlacesEditor(
  profile: Profile,
  saved: List<Place>,
  onChange: (Profile) -> Unit,
  status: StatusSlot = NoStatus,
  modifier: Modifier = Modifier,
  hasLocationAccess: (Context) -> LocationAccess = PermissionCheck::location,
  lessPreciseLocation: Boolean = false,
  canAddNew: Boolean = true,
  waiting: List<String> = emptyList(),
) {
  val context = LocalContext.current
  val places = profile.places
  var picking by rememberSerializable { mutableStateOf<Picking?>(null) }
  var denied by rememberSaveable { mutableStateOf(false) }
  var locationAccess by remember { mutableStateOf(hasLocationAccess(context)) }
  var fgRationaleBefore by remember { mutableStateOf(false) }
  var fgRequestedAt by remember { mutableLongStateOf(0L) }
  var adding by rememberSaveable { mutableStateOf(false) }
  LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
    locationAccess = hasLocationAccess(context)
    if (locationAccess == LocationAccess.ALWAYS) denied = false
  }
  // Runs once location is allowed (or asked for), like opening the map.
  var after by remember { mutableStateOf<(() -> Unit)?>(null) }
  val background = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
    locationAccess = hasLocationAccess(context)
    if (locationAccess == LocationAccess.ALWAYS) denied = false
    after?.invoke(); after = null
  }
  val foreground = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { r ->
    locationAccess = hasLocationAccess(context)
    if (r[Manifest.permission.ACCESS_FINE_LOCATION] == true) {
      denied = false
      askBackground(context, background::launch) {
        after?.invoke(); after = null
      }
    } else {
      denied = true
      after = null
      val activity = context.findActivity()
      val rationaleAfter = activity?.let {
        ActivityCompat.shouldShowRequestPermissionRationale(it, Manifest.permission.ACCESS_FINE_LOCATION)
      } ?: false
      val elapsed = SystemClock.elapsedRealtime() - fgRequestedAt
      if (shouldOpenLocationSettings(Manifest.permission.ACCESS_FINE_LOCATION, false, fgRationaleBefore, rationaleAfter, elapsed)) {
        PermissionIntents.openLocationSettings(context)
      }
    }
  }
  fun withLocation(action: () -> Unit) {
    after = action
    if (granted(context, Manifest.permission.ACCESS_FINE_LOCATION)) {
      askBackground(context, background::launch) {
        after?.invoke(); after = null
      }
    } else {
      fgRationaleBefore = context.findActivity()?.let {
        ActivityCompat.shouldShowRequestPermissionRationale(it, Manifest.permission.ACCESS_FINE_LOCATION)
      } ?: false
      fgRequestedAt = SystemClock.elapsedRealtime()
      foreground.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
    }
  }
  fun set(new: List<Place>) = onChange(profile.copy(places = new))
  val reusable = saved.filter { s -> places.none { it.identity() == s.identity() } }

  val tick = segmentTick()
  Column(modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
    // The places and the row that adds one, as one group.
    val rows = places.size.coerceAtLeast(1) + 1
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
      if (places.isEmpty()) {
        SettingRow(
          stringResource(R.string.place_anywhere),
          Modifier.clip(groupShape(0, rows)).background(LocalHaltColors.current.card),
          subtitle = stringResource(R.string.place_none),
          icon = AppIcons.Public,
        )
      }
      places.forEachIndexed { i, place ->
        val editField = FieldKeys.editPlace(place.identity())
        Column(Modifier.clip(groupShape(i, rows)).background(LocalHaltColors.current.card)) {
          Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth()
              .clickable { withLocation { picking = Picking(i) } }
              .heightIn(min = 64.dp)
              .padding(start = 14.dp, end = 6.dp, top = 8.dp, bottom = 8.dp),
          ) {
            Row(
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(14.dp),
              modifier = Modifier.weight(1f).padding(end = 14.dp),
            ) {
              LeadIcon(AppIcons.Place, tone = LocalHaltColors.current.icons.other)
              Column {
                NameText(Shown.place(place), style = MaterialTheme.typography.titleMedium)
                Text(
                  stringResource(R.string.place_radius, place.radiusMeters),
                  style = MaterialTheme.typography.bodySmall,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
              }
            }
            // Removing it is this profile's own change, also while an edit of the place waits.
            IconButton(
              onClick = { set(places.filterNot { it.identity() == place.identity() }) },
            ) {
              Icon(painterResource(AppIcons.Close), stringResource(R.string.place_remove_one, Shown.plain(Shown.place(place))))
            }
          }
          Column(Modifier.padding(horizontal = 14.dp)) { status(editField) }
        }
      }
      AddRow(
        stringResource(R.string.place_add),
        Modifier.clip(groupShape(rows - 1, rows)).background(LocalHaltColors.current.card),
        enabled = canAddNew || reusable.isNotEmpty(),
      ) {
        if (reusable.isEmpty()) withLocation { picking = Picking(null) } else adding = true
      }
    }
    if (!canAddNew && reusable.isEmpty()) PlacesFull(Modifier.padding(horizontal = 6.dp))
    // Only with a place: without one there is nothing to choose, it blocks anywhere.
    if (places.isNotEmpty()) {
      val here = profile.placeMode == PlaceMode.BLOCK_HERE
      Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
          stringResource(R.string.place_when_there),
          style = MaterialTheme.typography.titleSmall,
          color = MaterialTheme.colorScheme.primary,
          modifier = Modifier.padding(start = 6.dp, end = 6.dp, top = 8.dp).semantics { heading() },
        )
        Segments(
          labels = listOf(stringResource(R.string.place_mode_block), stringResource(R.string.place_mode_allow)),
          selected = if (here) 0 else 1,
          onSelect = { i ->
            val mode = if (i == 0) PlaceMode.BLOCK_HERE else PlaceMode.BLOCK_EVERYWHERE_BUT_HERE
            if (profile.placeMode != mode) tick()
            onChange(profile.copy(placeMode = mode))
          },
        )
        // What the two together do, elsewhere too.
        Text(
          stringResource(if (here) R.string.place_result_here else R.string.place_result_elsewhere, Format.list(context, places.map(Shown::place))),
          style = MaterialTheme.typography.bodyMedium,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          modifier = Modifier.padding(horizontal = 6.dp),
        )
      }
    }
    if (denied || (places.isNotEmpty() && locationAccess != LocationAccess.ALWAYS)) {
      MissingPermissionsCard(
        missing = listOf(Permission.LOCATION),
        onFixed = {
          locationAccess = hasLocationAccess(context)
          if (locationAccess == LocationAccess.ALWAYS) denied = false
        },
      )
    }
    // Together at the end: a place waiting to be removed has no row any more.
    waiting.filter { it.startsWith(FieldKeys.place(profile.id)) }.forEach { key(it) { status(it) } }
  }

  if (adding) {
    HaltSheet(title = stringResource(R.string.place_add), onDismiss = { adding = false }, contentPadding = 0.dp) {
      Group {
        reusable.forEach { p ->
          SettingRow(
            Shown.place(p),
            subtitle = stringResource(R.string.place_radius, p.radiusMeters),
            icon = AppIcons.Place,
            iconTone = LocalHaltColors.current.icons.other,
            onClick = { adding = false; withLocation { set(places + p) } },
            chevron = false,
          )
        }
        AddRow(stringResource(R.string.place_new), icon = AppIcons.Map, enabled = canAddNew) {
          adding = false
          withLocation { picking = Picking(null) }
        }
      }
      if (!canAddNew) PlacesFull(Modifier.padding(start = 22.dp, end = 22.dp, top = 12.dp))
    }
  }
  picking?.let { pick ->
    val existing = (places + saved).distinctBy { it.identity() }
    PlacePicker(
      initial = pick.index?.let { places.getOrNull(it) },
      existing = existing,
      lessPreciseLocation = lessPreciseLocation,
      onDismiss = { picking = null },
      onSave = { p ->
        set(if (pick.index == null) places + p else places.mapIndexed { i, old -> if (i == pick.index) p else old })
        picking = null
      },
    )
  }
}

/** Why no new place can be added. */
@Composable
private fun PlacesFull(modifier: Modifier = Modifier) = Text(
  stringResource(R.string.place_limit, MAX_PLACES),
  style = MaterialTheme.typography.bodyMedium,
  color = MaterialTheme.colorScheme.onSurfaceVariant,
  modifier = modifier,
)

private fun granted(context: Context, permission: String) =
  context.checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED

/**
 * Background location opens a system page ("Allow all the time"). Anti-tampering doesn't guard
 * location pages while the permission is missing, so no exception is needed.
 */
private fun askBackground(context: Context, launch: (String) -> Unit, done: () -> Unit) {
  if (granted(context, Manifest.permission.ACCESS_BACKGROUND_LOCATION)) {
    done()
    return
  }
  launch(Manifest.permission.ACCESS_BACKGROUND_LOCATION)
}

/** OpenFreeMap vector styles (OpenStreetMap data, free, no API key). */
private const val OPENFREEMAP_LIGHT_STYLE = "https://tiles.openfreemap.org/styles/liberty"
private const val OPENFREEMAP_DARK_STYLE = "https://tiles.openfreemap.org/styles/dark"

/** Esri World Imagery with street and place labels overlaid (note ArcGIS's /{z}/{y}/{x} order). */
private const val SATELLITE_STYLE = """
{"version":8,
 "sources":{
   "imagery":{"type":"raster","tiles":["https://server.arcgisonline.com/ArcGIS/rest/services/World_Imagery/MapServer/tile/{z}/{y}/{x}"],"tileSize":256,"maxzoom":18},
   "roads":{"type":"raster","tiles":["https://services.arcgisonline.com/ArcGIS/rest/services/Reference/World_Transportation/MapServer/tile/{z}/{y}/{x}"],"tileSize":256,"maxzoom":18},
   "labels":{"type":"raster","tiles":["https://services.arcgisonline.com/ArcGIS/rest/services/Reference/World_Boundaries_and_Places/MapServer/tile/{z}/{y}/{x}"],"tileSize":256,"maxzoom":18}},
 "layers":[
   {"id":"bg","type":"background","paint":{"background-color":"#1A2228"}},
   {"id":"imagery","type":"raster","source":"imagery"},
   {"id":"roads","type":"raster","source":"roads"},
   {"id":"labels","type":"raster","source":"labels"}]}
"""

/** World width at zoom 0 in logical dp (512 dp) divided into Earth's circumference (40,075,017 m). */
private const val METERS_PER_DP_Z0 = 78_271.51696
private const val MIN_PICK_ZOOM = 11.0
private const val MAX_PICK_ZOOM = 18.0
private const val DEFAULT_VIEWPORT_DP = 380f
/** Circle diameter fills ~80% of the smaller map dimension so streets and the full radius stay clear. */
private const val TARGET_CIRCLE_FILL = 0.80

private const val LIVE_LOCATION_INTERVAL_MS = 2_000L
private const val LIVE_LOCATION_MIN_INTERVAL_MS = 1_000L
private val USER_DOT_BLUE = Color(0xFF1A73E8)

/** Computes a map zoom that frames a place of [radiusMeters] comfortably inside [viewportDp]. */
internal fun zoomForRadius(
  latitude: Double,
  radiusMeters: Int,
  viewportDp: Float = DEFAULT_VIEWPORT_DP,
): Double {
  val cosLat = cos(Math.toRadians(latitude)).coerceAtLeast(0.01)
  val dp = viewportDp.coerceAtLeast(100f).toDouble()
  val visibleMeters = (radiusMeters.coerceAtLeast(1) * 2.0) / TARGET_CIRCLE_FILL
  val metersPerDp = visibleMeters / dp
  return log2((METERS_PER_DP_Z0 * cosLat) / metersPerDp).coerceIn(MIN_PICK_ZOOM, MAX_PICK_ZOOM)
}

internal fun metersToLongitudeDelta(latitude: Double, meters: Double): Double =
  meters / (111_320.0 * cos(Math.toRadians(latitude)).coerceAtLeast(0.01))

/** Whether a screen tap/touch hits the place circle (with a minimum touch radius when zoomed out). */
internal fun isPointInCircle(
  x: Float,
  y: Float,
  centerX: Float,
  centerY: Float,
  radiusPx: Float,
  minHitRadiusPx: Float,
): Boolean = hypot(x - centerX, y - centerY) <= max(radiusPx, minHitRadiusPx)

/** Tap inside the circle to unlock editing; tap outside to lock it again. */
internal fun nextEditingStateOnTap(currentlyEditing: Boolean, tappedInside: Boolean): Boolean =
  tappedInside

internal data class UserLocation(
  val latitude: Double,
  val longitude: Double,
  val accuracyMeters: Float,
)

private data class MapOverlay(
  val placeCenter: Offset? = null,
  val placeRadiusPx: Float = 0f,
  val userDot: Offset? = null,
  val userAccuracyPx: Float = 0f,
)

private var mapReady = false

/** MapLibre with OpenFreeMap / Esri tiles, identified as HaltNow via User-Agent. */
private fun initMap(context: Context) {
  if (mapReady) return
  MapLibre.getInstance(context.applicationContext)
  HttpRequestUtil.setOkHttpClient(
    OkHttpClient.Builder()
      .addInterceptor { chain ->
        chain.proceed(
          chain.request().newBuilder()
            .header("User-Agent", "HaltNow/${BuildConfig.VERSION_NAME} (+https://github.com/${BuildConfig.GITHUB_REPO})")
            .build(),
        )
      }
      .build(),
  )
  mapReady = true
}

/** Google's recommended minimum for geofences: indoors, Wi-Fi locations are off by about 50 m. */
private const val MIN_RADIUS_M = 100

/**
 * Live phone location using the same provider HaltNow uses for place checks: Google Play services'
 * fused provider by default, or Android's [LocationManager.FUSED_PROVIDER] when
 * [lessPreciseLocation] is enabled. Stops automatically when the dialog pauses or closes.
 */
@SuppressLint("MissingPermission")
@Composable
private fun rememberLiveLocation(lessPreciseLocation: Boolean): State<UserLocation?> {
  val context = LocalContext.current
  val lifecycle = LocalLifecycleOwner.current.lifecycle
  val location = remember {
    mutableStateOf(
      if (lessPreciseLocation) {
        (context.applicationContext as? HaltNowApp)?.places?.lastFix()?.let {
          UserLocation(it.latitude, it.longitude, 0f)
        }
      } else {
        null
      },
    )
  }

  DisposableEffect(lifecycle, lessPreciseLocation) {
    val hasPerm = granted(context, Manifest.permission.ACCESS_FINE_LOCATION) ||
      granted(context, Manifest.permission.ACCESS_COARSE_LOCATION)
    if (!hasPerm) return@DisposableEffect onDispose {}

    var started = false
    var latestTimeMs = Long.MIN_VALUE

    fun accept(l: Location, onlyIfNewer: Boolean = false) {
      val t = l.time.takeIf { it > 0 } ?: System.currentTimeMillis()
      if (onlyIfNewer && location.value != null && t <= latestTimeMs) return
      latestTimeMs = max(latestTimeMs, t)
      location.value = UserLocation(l.latitude, l.longitude, if (l.hasAccuracy()) l.accuracy else 0f)
    }

    val systemListener = LocationListener { accept(it) }
    val gmsCallback = object : LocationCallback() {
      override fun onLocationResult(result: LocationResult) {
        result.lastLocation?.let { accept(it) }
      }
    }

    fun start() {
      if (started) return
      started = true
      if (lessPreciseLocation) {
        val lm = context.getSystemService(LocationManager::class.java)
        val req = SystemLocationRequest.Builder(LIVE_LOCATION_INTERVAL_MS)
          .setQuality(SystemLocationRequest.QUALITY_HIGH_ACCURACY)
          .setMinUpdateIntervalMillis(LIVE_LOCATION_MIN_INTERVAL_MS)
          .build()
        runCatching {
          lm.getLastKnownLocation(LocationManager.FUSED_PROVIDER)?.let { accept(it, onlyIfNewer = true) }
          lm.requestLocationUpdates(LocationManager.FUSED_PROVIDER, req, context.mainExecutor, systemListener)
        }
      } else {
        val client = LocationServices.getFusedLocationProviderClient(context)
        val req = LocationRequest.Builder(Priority.PRIORITY_HIGH_ACCURACY, LIVE_LOCATION_INTERVAL_MS)
          .setMinUpdateIntervalMillis(LIVE_LOCATION_MIN_INTERVAL_MS)
          .build()
        runCatching {
          client.lastLocation.addOnSuccessListener { it?.let { l -> accept(l, onlyIfNewer = true) } }
          client.requestLocationUpdates(req, gmsCallback, Looper.getMainLooper())
        }
      }
    }

    fun stop() {
      if (!started) return
      started = false
      if (lessPreciseLocation) {
        runCatching { context.getSystemService(LocationManager::class.java).removeUpdates(systemListener) }
      } else {
        runCatching { LocationServices.getFusedLocationProviderClient(context).removeLocationUpdates(gmsCallback) }
      }
    }

    val observer = LifecycleEventObserver { _, event ->
      when (event) {
        Lifecycle.Event.ON_START -> start()
        Lifecycle.Event.ON_STOP -> stop()
        else -> {}
      }
    }
    lifecycle.addObserver(observer)
    if (lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) start()

    onDispose {
      lifecycle.removeObserver(observer)
      stop()
    }
  }
  return location
}

/** Over the map in Diagnostic mode: streets tell where a place is. It takes the touches too. */
@Composable
private fun MapHidden(onShow: () -> Unit) {
  Surface(
    color = hiddenColor,
    modifier = Modifier.fillMaxSize().pointerInput(Unit) { detectTapGestures { } },
  ) {
    Row(horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
      Text(stringResource(R.string.shown_map), style = MaterialTheme.typography.titleMedium)
      EyeButton(isShown = false, { onShow() })
    }
  }
}

// The map and the name need the real ones: while they are hidden the map is covered.
@OptIn(ExperimentalMaterial3Api::class, UsersOwn::class)
@Composable
private fun PlacePicker(
  initial: Place?,
  existing: List<Place>,
  lessPreciseLocation: Boolean,
  onDismiss: () -> Unit,
  onSave: (Place) -> Unit,
) {
  val context = LocalContext.current
  val density = LocalDensity.current
  val tick = segmentTick()
  // Before any MapView exists; it does nothing after the first time.
  initMap(context)
  val defaultName = stringResource(R.string.place_default_name)
  // Only here on the screen: where a place is never goes in the log.
  var isMapShown by rememberSaveable { mutableStateOf(!Shown.isOn) }
  var isNameShown by rememberSaveable { mutableStateOf(!Shown.isOn || initial != null && Shown.isShown(Shown.of(initial))) }
  val nameShown = isNameShown || !Shown.isOn
  val mapShown = isMapShown || !Shown.isOn
  var center by rememberSaveable(stateSaver = LatLngSaver) { mutableStateOf(initial?.let { LatLng(it.latitude, it.longitude) }) }
  var radius by rememberSaveable { mutableIntStateOf(initial?.radiusMeters?.coerceAtLeast(MIN_RADIUS_M) ?: 150) }
  var label by rememberSaveable { mutableStateOf(initial?.label ?: "") }
  var editing by rememberSaveable { mutableStateOf(false) }
  var satellite by rememberSaveable { mutableStateOf(true) }
  var map by remember { mutableStateOf<MapLibreMap?>(null) }
  var mapSizePx by remember { mutableStateOf(IntSize.Zero) }
  var overlay by remember { mutableStateOf(MapOverlay()) }
  val userLocation by rememberLiveLocation(lessPreciseLocation)
  val geocoder = remember { androidPlaceGeocoder(context) }
  val resolvedName = label.trim().ifEmpty { defaultName }
  val duplicateName = existing.any { it.identity() != initial?.identity() && it.matchesName(resolvedName) }
  val minHitRadiusPx = with(density) { 40.dp.toPx() }

  fun viewportDp(): Float {
    val minPx = min(mapSizePx.width, mapSizePx.height)
    return if (minPx > 0) with(density) { minPx.toDp().value } else DEFAULT_VIEWPORT_DP
  }

  fun metersToPx(m: MapLibreMap, at: LatLng, meters: Double): Float {
    if (meters <= 0.0) return 0f
    val east = LatLng(at.latitude, at.longitude + metersToLongitudeDelta(at.latitude, meters))
    val a = m.projection.toScreenLocation(at)
    val b = m.projection.toScreenLocation(east)
    return hypot(b.x - a.x, b.y - a.y)
  }

  fun reproject() {
    val m = map ?: return
    val c = center
    val placePt = c?.let { m.projection.toScreenLocation(it) }
    val placeR = if (c != null) metersToPx(m, c, radius.toDouble()) else 0f
    val live = userLocation
    val u = live?.let { LatLng(it.latitude, it.longitude) }
    val userPt = u?.let { m.projection.toScreenLocation(it) }
    val userAccR = if (live != null && u != null && live.accuracyMeters > 0f) {
      metersToPx(m, u, live.accuracyMeters.toDouble())
    } else {
      0f
    }
    overlay = MapOverlay(
      placeCenter = placePt?.let { Offset(it.x, it.y) },
      placeRadiusPx = placeR,
      userDot = userPt?.let { Offset(it.x, it.y) },
      userAccuracyPx = userAccR,
    )
  }

  // Re-project whenever coordinates, radius, live location, or viewport size changes.
  LaunchedEffect(map, center, radius, userLocation, mapSizePx) {
    reproject()
  }

  val darkTheme = MaterialTheme.colorScheme.background.luminance() < 0.5f

  // Switch between OpenFreeMap vector styles (light/dark) and satellite imagery without moving the camera.
  LaunchedEffect(map, satellite, darkTheme) {
    val m = map ?: return@LaunchedEffect
    val style = if (satellite) {
      Style.Builder().fromJson(SATELLITE_STYLE)
    } else {
      Style.Builder().fromUri(if (darkTheme) OPENFREEMAP_DARK_STYLE else OPENFREEMAP_LIGHT_STYLE)
    }
    m.setStyle(style)
  }

  // For a new place, center on the user's location as soon as the first fix arrives.
  LaunchedEffect(map, userLocation) {
    val m = map ?: return@LaunchedEffect
    val u = userLocation ?: return@LaunchedEffect
    if (center == null) {
      val target = LatLng(u.latitude, u.longitude)
      center = target
      m.moveCamera(CameraUpdateFactory.newLatLngZoom(target, zoomForRadius(target.latitude, radius, viewportDp())))
    }
  }

  @SuppressLint("MissingPermission")
  fun goToMe(animate: Boolean) {
    fun moveTo(lat: Double, lng: Double) {
      val target = LatLng(lat, lng)
      if (center == null) center = target
      map?.let { m ->
        val zoom = max(m.cameraPosition.zoom, zoomForRadius(target.latitude, radius, viewportDp()))
        val update = CameraUpdateFactory.newLatLngZoom(target, zoom)
        if (animate) m.animateCamera(update) else m.moveCamera(update)
      }
    }
    val live = userLocation
    if (live != null) {
      moveTo(live.latitude, live.longitude)
      return
    }
    if (lessPreciseLocation) {
      runCatching {
        context.getSystemService(LocationManager::class.java)
          .getLastKnownLocation(LocationManager.FUSED_PROVIDER)
          ?.let { moveTo(it.latitude, it.longitude) }
      }
    } else {
      runCatching {
        LocationServices.getFusedLocationProviderClient(context).lastLocation.addOnSuccessListener { l ->
          if (l != null) moveTo(l.latitude, l.longitude)
        }
      }
    }
  }

  Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
    ThemedDialogBars()
    val header = @Composable {
      Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        modifier = Modifier.padding(top = 8.dp, bottom = 4.dp),
      ) {
        SquareIconButton(AppIcons.Close, stringResource(R.string.cancel), onDismiss)
        Text(stringResource(R.string.place_title), style = MaterialTheme.typography.headlineSmall, modifier = Modifier.weight(1f))
      }
    }
    val search = @Composable {
      if (mapShown) PlaceSearchField(
        geocoder = geocoder,
        currentName = label,
        onPick = { lat, lng, name ->
          val target = LatLng(lat, lng)
          center = target
          label = name
          editing = false
          map?.animateCamera(CameraUpdateFactory.newLatLngZoom(target, zoomForRadius(target.latitude, radius, viewportDp())))
        },
        modifier = if (isSideways()) Modifier else Modifier.padding(top = 6.dp, bottom = 10.dp),
      )
    }
    // [edges] keeps the buttons on the map clear of the camera and the system bars.
    val mapArea = @Composable { modifier: Modifier, edges: Modifier ->
      Box(
        modifier
          .clipToBounds()
          .onSizeChanged { mapSizePx = it },
      ) {
        MapLibreView(
          editing = editing,
          circleCenter = overlay.placeCenter,
          circleRadiusPx = overlay.placeRadiusPx,
          minHitRadiusPx = minHitRadiusPx,
          onReady = { m ->
            map = m
            m.uiSettings.isRotateGesturesEnabled = false
            m.uiSettings.isTiltGesturesEnabled = false
            // The logo and the "i" button would cover the attribution drawn below.
            m.uiSettings.isLogoEnabled = false
            m.uiSettings.isAttributionEnabled = false
            val start = center
            if (start != null) {
              m.cameraPosition = CameraPosition.Builder()
                .target(start)
                .zoom(zoomForRadius(start.latitude, radius, viewportDp()))
                .build()
            } else {
              m.cameraPosition = CameraPosition.Builder().target(LatLng(41.9, 12.5)).zoom(5.0).build()
              goToMe(animate = false)
            }
            m.addOnCameraMoveListener { reproject() }
            m.addOnCameraIdleListener { reproject() }
            reproject()
          },
          onDragCircle = { newCenter ->
            center = newCenter
            reproject()
          },
          onTapMap = { tapped ->
            val m = map ?: return@MapLibreView
            val c = overlay.placeCenter
            if (c == null) {
              center = tapped
              tick()
              return@MapLibreView
            }
            val pt = m.projection.toScreenLocation(tapped)
            val inside = isPointInCircle(pt.x, pt.y, c.x, c.y, overlay.placeRadiusPx, minHitRadiusPx)
            val next = nextEditingStateOnTap(editing, inside)
            if (next != editing) {
              editing = next
              tick()
            }
          },
        )
        // Place circle anchored to its coordinates on the map, plus the live user location dot.
        val primary = MaterialTheme.colorScheme.primary
        Canvas(Modifier.fillMaxSize()) {
          overlay.placeCenter?.let { c ->
            val r = overlay.placeRadiusPx
            if (r > 0f) {
              drawCircle(primary.copy(alpha = if (editing) 0.24f else 0.16f), r, c)
              val dash = if (editing) {
                PathEffect.dashPathEffect(floatArrayOf(10.dp.toPx(), 6.dp.toPx()))
              } else {
                null
              }
              // Light halo underneath keeps the circle readable over dark satellite tiles.
              drawCircle(
                Color.White.copy(alpha = if (editing) 0.85f else 0.65f),
                r,
                c,
                style = Stroke(width = (if (editing) 4.5.dp else 3.5.dp).toPx(), pathEffect = dash),
              )
              drawCircle(
                primary,
                r,
                c,
                style = Stroke(width = (if (editing) 2.5.dp else 2.dp).toPx(), pathEffect = dash),
              )
            }
            if (editing) {
              drawCircle(Color.Black.copy(alpha = 0.22f), 12.dp.toPx(), c)
              drawCircle(Color.White, 10.5.dp.toPx(), c)
              drawCircle(primary, 7.5.dp.toPx(), c)
              drawCircle(Color.White, 2.5.dp.toPx(), c)
            } else {
              drawCircle(Color.White, 7.dp.toPx(), c)
              drawCircle(primary, 5.dp.toPx(), c)
            }
          }
          overlay.userDot?.let { u ->
            if (overlay.userAccuracyPx > 8.dp.toPx()) {
              drawCircle(USER_DOT_BLUE.copy(alpha = 0.14f), overlay.userAccuracyPx, u)
              drawCircle(USER_DOT_BLUE.copy(alpha = 0.35f), overlay.userAccuracyPx, u, style = Stroke(width = 1.dp.toPx()))
            }
            drawCircle(Color.Black.copy(alpha = 0.25f), 9.5.dp.toPx(), u)
            drawCircle(Color.White, 8.5.dp.toPx(), u)
            drawCircle(USER_DOT_BLUE, 6.dp.toPx(), u)
          }
        }
        if (center != null) {
          Surface(
            shape = CircleShape,
            color = if (editing) {
              MaterialTheme.colorScheme.primaryContainer
            } else {
              MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.90f)
            },
            contentColor = if (editing) {
              MaterialTheme.colorScheme.onPrimaryContainer
            } else {
              MaterialTheme.colorScheme.onSurface
            },
            shadowElevation = 2.dp,
            modifier = Modifier
              .align(Alignment.TopCenter)
              .then(edges)
              .padding(top = 12.dp)
              .then(
                if (editing) Modifier.clickable { editing = false; tick() } else Modifier,
              ),
          ) {
            Row(
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(6.dp),
              modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            ) {
              Text(
                stringResource(if (editing) R.string.place_drag_to_move else R.string.place_tap_to_move),
                style = MaterialTheme.typography.labelMedium,
              )
              if (editing) {
                Icon(painterResource(AppIcons.Check), stringResource(R.string.done), modifier = Modifier.size(16.dp))
              }
            }
          }
        }
        Column(
          verticalArrangement = Arrangement.spacedBy(8.dp),
          modifier = Modifier.align(Alignment.BottomEnd).then(edges).padding(16.dp),
        ) {
          if (Shown.isOn) {
            FilledTonalIconButton(onClick = { isMapShown = false }, shape = FieldShape, modifier = Modifier.size(48.dp)) {
              Icon(painterResource(AppIcons.VisibilityOff), stringResource(R.string.diagnostic_hide_name))
            }
          }
          FilledTonalIconButton(onClick = { tick(); satellite = !satellite }, shape = FieldShape, modifier = Modifier.size(48.dp)) {
            Icon(
              painterResource(if (satellite) AppIcons.Map else AppIcons.SatelliteAlt),
              stringResource(if (satellite) R.string.place_map_standard else R.string.place_map_satellite),
            )
          }
          FilledTonalIconButton(onClick = { goToMe(animate = true) }, shape = FieldShape, modifier = Modifier.size(48.dp)) {
            Icon(painterResource(AppIcons.MyLocation), stringResource(R.string.place_my_location))
          }
        }
        Surface(
          color = MaterialTheme.colorScheme.surface.copy(alpha = 0.78f),
          shape = RoundedCornerShape(4.dp),
          modifier = Modifier.align(Alignment.BottomStart).then(edges).padding(8.dp),
        ) {
          Text(
            if (satellite) "© Esri" else "© OpenFreeMap · © OpenStreetMap",
            style = MaterialTheme.typography.labelSmall,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
          )
        }
        if (!mapShown) MapHidden { isMapShown = true }
      }
    }
    val radiusField = @Composable {
      Text(stringResource(R.string.place_radius, radius), style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(horizontal = 6.dp))
      StepSlider(radius, MIN_RADIUS_M..2000, step = 10) {
        radius = it
      }
    }
    val nameField = @Composable {
      TextField(
        shape = FieldShape,
        colors = haltFieldColors(),
        value = label,
        onValueChange = { label = it.take(PLACE_NAME_MAX) },
        label = { Text(stringResource(R.string.place_name)) },
        leadingIcon = { Icon(painterResource(AppIcons.LocationOn), null) },
        isError = duplicateName,
        supportingText = if (duplicateName) ({ Text(stringResource(R.string.place_name_duplicate)) }) else null,
        singleLine = true,
        visualTransformation = Shown.typed(nameShown),
        keyboardOptions = Shown.keyboard(KeyboardOptions.Default, nameShown),
        trailingIcon = if (Shown.isOn) ({ EyeButton(isNameShown, { isNameShown = it }) }) else null,
        modifier = Modifier.fillMaxWidth(),
      )
    }
    val save = @Composable {
      BigButton(
        stringResource(R.string.save),
        {
          center?.let { c ->
            val place = Place(resolvedName, c.latitude, c.longitude, radius, id = initial?.identity() ?: UUID.randomUUID().toString())
            if (Shown.isOn) Shown.show(Shown.of(place), isNameShown)
            onSave(place)
          }
        },
        enabled = center != null && !duplicateName,
      )
    }
    // Turning the phone moves these two instead of making new ones: the map keeps its zoom, the search its text.
    val latestMapArea by rememberUpdatedState(mapArea)
    val latestSearch by rememberUpdatedState(search)
    val movingMap = remember { movableContentOf { modifier: Modifier, edges: Modifier -> latestMapArea(modifier, edges) } }
    val movingSearch = remember { movableContentOf { latestSearch() } }
    Surface(Modifier.fillMaxSize()) {
      if (isSideways()) {
        // Below each other they leave no room for the map: it goes beside them.
        val bars = WindowInsets.systemBars.union(WindowInsets.displayCutout)
        Row(Modifier.fillMaxSize()) {
          movingMap(
            Modifier.weight(1.2f).fillMaxHeight(),
            Modifier.windowInsetsPadding(bars.only(WindowInsetsSides.Left + WindowInsetsSides.Vertical)),
          )
          Column(
            Modifier.weight(1f).fillMaxHeight()
              .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Right + WindowInsetsSides.Bottom))
              .padding(start = 20.dp, end = 20.dp, bottom = 12.dp),
          ) {
            // The title goes level with the clock, or the radius doesn't fit. Close can't: taps there go to the status bar.
            val statusBar = WindowInsets.systemBars.asPaddingValues().calculateTopPadding()
            Box(Modifier.height(max(statusBar, 40.dp)), contentAlignment = Alignment.CenterStart) {
              Text(stringResource(R.string.place_title), style = MaterialTheme.typography.headlineSmall)
            }
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
              Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SquareIconButton(AppIcons.Close, stringResource(R.string.cancel), onDismiss, Modifier.padding(top = 4.dp))
                Box(Modifier.weight(1f)) { movingSearch() }
              }
              nameField()
              radiusField()
            }
            if (!typingSideways()) {
              Spacer(Modifier.height(8.dp))
              save()
            }
          }
        }
      } else {
        Column(Modifier.fillMaxSize().safeDrawingPadding()) {
          Column(Modifier.padding(horizontal = 16.dp)) {
            header()
            movingSearch()
          }
          movingMap(Modifier.weight(1f).fillMaxWidth(), Modifier)
          Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            radiusField()
            nameField()
            save()
          }
        }
      }
    }
  }
}

@SuppressLint("ClickableViewAccessibility")
@Composable
private fun MapLibreView(
  editing: Boolean,
  circleCenter: Offset?,
  circleRadiusPx: Float,
  minHitRadiusPx: Float,
  onReady: (MapLibreMap) -> Unit,
  onDragCircle: (LatLng) -> Unit,
  onTapMap: (LatLng) -> Unit,
) {
  val context = LocalContext.current
  val lifecycle = LocalLifecycleOwner.current.lifecycle
  val latestEditing by rememberUpdatedState(editing)
  val latestCircleCenter by rememberUpdatedState(circleCenter)
  val latestCircleRadiusPx by rememberUpdatedState(circleRadiusPx)
  val latestOnDragCircle by rememberUpdatedState(onDragCircle)
  val latestOnTapMap by rememberUpdatedState(onTapMap)
  var mapRef by remember { mutableStateOf<MapLibreMap?>(null) }

  // TextureView: a SurfaceView punches a hole through the dialog window to the screen behind it.
  val view = remember {
    MapView(context, MapLibreMapOptions.createFromAttributes(context).textureMode(true)).apply { onCreate(null) }
  }
  DisposableEffect(lifecycle) {
    val dragSlop = ViewConfiguration.get(context).scaledTouchSlop * 0.5f
    var downInside = false
    var draggingCircle = false
    var sendingCancel = false
    var downX = 0f
    var downY = 0f
    var grabOffsetX = 0f
    var grabOffsetY = 0f

    view.setOnTouchListener { v, event ->
      if (sendingCancel) return@setOnTouchListener false
      val m = mapRef ?: return@setOnTouchListener false
      when (event.actionMasked) {
        MotionEvent.ACTION_DOWN -> {
          draggingCircle = false
          val c = latestCircleCenter
          if (latestEditing && c != null && isPointInCircle(event.x, event.y, c.x, c.y, latestCircleRadiusPx, minHitRadiusPx)) {
            downInside = true
            downX = event.x
            downY = event.y
            grabOffsetX = event.x - c.x
            grabOffsetY = event.y - c.y
          } else {
            downInside = false
          }
          false
        }
        MotionEvent.ACTION_POINTER_DOWN -> {
          // Multi-touch (pinch to zoom) always goes to the map.
          if (!draggingCircle) downInside = false
          false
        }
        MotionEvent.ACTION_MOVE -> {
          if (!downInside || event.pointerCount > 1) return@setOnTouchListener draggingCircle
          if (!draggingCircle && hypot(event.x - downX, event.y - downY) > dragSlop) {
            draggingCircle = true
            latestCircleCenter?.let { c ->
              grabOffsetX = downX - c.x
              grabOffsetY = downY - c.y
            }
            val cancel = MotionEvent.obtain(event).apply { action = MotionEvent.ACTION_CANCEL }
            sendingCancel = true
            try {
              v.onTouchEvent(cancel)
            } finally {
              sendingCancel = false
              cancel.recycle()
            }
          }
          if (draggingCircle) {
            val maxW = v.width.toFloat().coerceAtLeast(1f)
            val maxH = v.height.toFloat().coerceAtLeast(1f)
            val targetX = (event.x - grabOffsetX).coerceIn(0f, maxW)
            val targetY = (event.y - grabOffsetY).coerceIn(0f, maxH)
            latestOnDragCircle(m.projection.fromScreenLocation(PointF(targetX, targetY)))
            true
          } else {
            false
          }
        }
        MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
          val wasDragging = draggingCircle
          downInside = false
          draggingCircle = false
          wasDragging
        }
        else -> false
      }
    }

    val observer = LifecycleEventObserver { _, e ->
      when (e) {
        Lifecycle.Event.ON_START -> view.onStart()
        Lifecycle.Event.ON_RESUME -> view.onResume()
        Lifecycle.Event.ON_PAUSE -> view.onPause()
        Lifecycle.Event.ON_STOP -> view.onStop()
        else -> {}
      }
    }
    lifecycle.addObserver(observer)
    view.getMapAsync { m ->
      mapRef = m
      m.addOnMapClickListener { latLng ->
        latestOnTapMap(latLng)
        true
      }
      onReady(m)
    }
    onDispose {
      view.setOnTouchListener(null)
      lifecycle.removeObserver(observer)
      view.onPause()
      view.onStop()
      view.onDestroy()
    }
  }
  AndroidView({ view }, Modifier.fillMaxSize())
}
