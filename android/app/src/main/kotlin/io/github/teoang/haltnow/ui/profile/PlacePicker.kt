package io.github.teoang.haltnow.ui.profile

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.os.SystemClock
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Map
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.MyLocation
import androidx.compose.material.icons.rounded.Place
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.app.ActivityCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.google.android.gms.location.LocationServices
import io.github.teoang.haltnow.BuildConfig
import io.github.teoang.haltnow.R
import io.github.teoang.haltnow.core.LocationAccess
import io.github.teoang.haltnow.core.Permission
import io.github.teoang.haltnow.core.Place
import io.github.teoang.haltnow.core.PlaceMode
import io.github.teoang.haltnow.core.Profile
import io.github.teoang.haltnow.guard.AntiTamper
import io.github.teoang.haltnow.ui.home.MissingPermissionsCard
import io.github.teoang.haltnow.ui.home.findActivity
import io.github.teoang.haltnow.ui.home.openLocationSettings
import io.github.teoang.haltnow.ui.home.shouldOpenLocationSettings
import java.util.UUID
import kotlin.math.cos
import kotlin.math.hypot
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
import io.github.teoang.haltnow.ui.components.segmentTick
import io.github.teoang.haltnow.ui.components.StepSlider

/** What the map picker is open for: a new place, or the place at [index]. */
private data class Picking(val index: Int?)

/**
 * A profile's places (#24): where it blocks, or everywhere except where. Places can be added
 * from the ones saved in any profile ([saved]) or picked on the map, and removed one by one.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PlacesEditor(
  profile: Profile,
  saved: List<Place>,
  onChange: (Profile) -> Unit,
  status: StatusSlot = NoStatus,
  modifier: Modifier = Modifier,
  hasLocationAccess: (Context) -> LocationAccess = ::locationAccessOf,
  isPending: (field: String) -> Boolean = { false },
) {
  val context = LocalContext.current
  val places = profile.places
  // Places and their mode are one change: while it waits, all of it is grayed until it
  // applies or is canceled.
  val locked = isPending("p/${profile.id}/place")
  var picking by remember { mutableStateOf<Picking?>(null) }
  var denied by remember { mutableStateOf(false) }
  var locationAccess by remember { mutableStateOf(hasLocationAccess(context)) }
  var fgRationaleBefore by remember { mutableStateOf(false) }
  var fgRequestedAt by remember { mutableLongStateOf(0L) }
  var menu by remember { mutableStateOf(false) }
  LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
    locationAccess = hasLocationAccess(context)
    if (locationAccess == LocationAccess.ALWAYS) denied = false
  }
  // Runs once location is allowed (or asked for), like opening the map.
  var after by remember { mutableStateOf<(() -> Unit)?>(null) }
  val background = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
    AntiTamper.grantDialogDone()
    locationAccess = hasLocationAccess(context)
    if (locationAccess == LocationAccess.ALWAYS) denied = false
    after?.invoke(); after = null
  }
  val foreground = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { r ->
    AntiTamper.grantDialogDone()
    locationAccess = hasLocationAccess(context)
    if (r[Manifest.permission.ACCESS_FINE_LOCATION] == true) {
      denied = false
      askBackground(context, { p -> AntiTamper.allowGrantDialog(); background.launch(p) }) {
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
        openLocationSettings(context)
      }
    }
  }
  fun withLocation(action: () -> Unit) {
    after = action
    if (granted(context, Manifest.permission.ACCESS_FINE_LOCATION)) {
      askBackground(context, { p -> AntiTamper.allowGrantDialog(); background.launch(p) }) {
        after?.invoke(); after = null
      }
    } else {
      fgRationaleBefore = context.findActivity()?.let {
        ActivityCompat.shouldShowRequestPermissionRationale(it, Manifest.permission.ACCESS_FINE_LOCATION)
      } ?: false
      fgRequestedAt = SystemClock.elapsedRealtime()
      AntiTamper.allowGrantDialog()
      foreground.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
    }
  }
  fun set(new: List<Place>) = onChange(profile.copy(places = new))
  val reusable = saved.filter { s -> places.none { it.identity() == s.identity() } }

  val tick = segmentTick()
  Column(modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
      listOf(PlaceMode.BLOCK_HERE to R.string.place_mode_here, PlaceMode.BLOCK_EVERYWHERE_BUT_HERE to R.string.place_mode_elsewhere)
        .forEachIndexed { i, (m, text) ->
          SegmentedButton(
            selected = profile.placeMode == m,
            onClick = { if (profile.placeMode != m) tick(); onChange(profile.copy(placeMode = m)) },
            enabled = !locked,
            shape = SegmentedButtonDefaults.itemShape(i, 2),
          ) { Text(stringResource(text)) }
        }
    }
    if (places.isEmpty()) {
      Text(
        stringResource(R.string.place_none),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
    }
    places.forEachIndexed { i, place ->
      Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth()
          .clickable(enabled = !locked) { withLocation { picking = Picking(i) } }
          .alpha(if (locked) 0.38f else 1f)
          .padding(vertical = 4.dp),
      ) {
        Icon(Icons.Rounded.Place, null)
        Column(Modifier.weight(1f).padding(start = 16.dp)) {
          Text(place.label, style = MaterialTheme.typography.bodyLarge)
          Text(
            stringResource(R.string.place_radius, place.radiusMeters),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
        IconButton(onClick = { set(places.filterNot { it.identity() == place.identity() }) }, enabled = !locked) {
          Icon(Icons.Rounded.Close, stringResource(R.string.place_remove_one, place.label))
        }
      }
    }
    Box {
      OutlinedButton(
        onClick = { if (reusable.isEmpty()) withLocation { picking = Picking(null) } else menu = true },
        enabled = !locked,
      ) {
        Icon(Icons.Rounded.Add, null)
        Text(stringResource(R.string.place_add), modifier = Modifier.padding(start = 8.dp))
      }
      DropdownMenu(menu, onDismissRequest = { menu = false }) {
        reusable.forEach { p ->
          DropdownMenuItem(
            text = { Text(p.label) },
            leadingIcon = { Icon(Icons.Rounded.Place, null) },
            onClick = { menu = false; withLocation { set(places + p) } },
          )
        }
        DropdownMenuItem(
          text = { Text(stringResource(R.string.place_new)) },
          leadingIcon = { Icon(Icons.Rounded.Map, null) },
          onClick = { menu = false; withLocation { picking = Picking(null) } },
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
    status("p/${profile.id}/place")
  }

  picking?.let { pick ->
    val existing = (places + saved).distinctBy { it.identity() }
    PlacePicker(
      initial = pick.index?.let { places.getOrNull(it) },
      existing = existing,
      onDismiss = { picking = null },
      onSave = { p ->
        set(if (pick.index == null) places + p else places.mapIndexed { i, old -> if (i == pick.index) p else old })
        picking = null
      },
    )
  }
}

private fun granted(context: Context, permission: String) =
  context.checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED

private fun locationAccessOf(context: Context): LocationAccess = when {
  granted(context, Manifest.permission.ACCESS_FINE_LOCATION) &&
    granted(context, Manifest.permission.ACCESS_BACKGROUND_LOCATION) -> LocationAccess.ALWAYS
  granted(context, Manifest.permission.ACCESS_FINE_LOCATION) -> LocationAccess.WHILE_IN_USE
  else -> LocationAccess.DENIED
}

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

private const val OSM_STYLE = """
{"version":8,
 "sources":{"osm":{"type":"raster","tiles":["https://tile.openstreetmap.org/{z}/{x}/{y}.png"],"tileSize":256,"maxzoom":19,
   "attribution":"© OpenStreetMap contributors"}},
 "layers":[{"id":"bg","type":"background","paint":{"background-color":"#E8E4DC"}},
   {"id":"osm","type":"raster","source":"osm"}]}
"""

/** Roughly 800 m across on a phone: the default radius sits comfortably inside it. */
private const val PICK_ZOOM = 15.0

private var mapReady = false

/** MapLibre with OpenStreetMap tiles, identified as HaltNow as OSM's tile policy asks. */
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

@OptIn(ExperimentalMaterial3Api::class)
/** Google's recommended minimum for geofences: indoors, Wi-Fi locations are off by about 50 m. */
private const val MIN_RADIUS_M = 100

@Composable
private fun PlacePicker(initial: Place?, existing: List<Place>, onDismiss: () -> Unit, onSave: (Place) -> Unit) {
  val context = LocalContext.current
  // Before any MapView exists; it does nothing after the first time.
  initMap(context)
  val defaultName = stringResource(R.string.place_default_name)
  var center by remember { mutableStateOf(initial?.let { LatLng(it.latitude, it.longitude) }) }
  var radius by remember { mutableIntStateOf(initial?.radiusMeters?.coerceAtLeast(MIN_RADIUS_M) ?: 150) }
  var label by remember { mutableStateOf(initial?.label ?: "") }
  var radiusPx by remember { mutableFloatStateOf(0f) }
  var map by remember { mutableStateOf<MapLibreMap?>(null) }
  val geocoder = remember { androidPlaceGeocoder(context) }
  val resolvedName = label.trim().ifEmpty { defaultName }
  val duplicateName = existing.any { it.identity() != initial?.identity() && it.matchesName(resolvedName) }

  fun updateRadius() {
    val m = map ?: return
    val c = m.cameraPosition.target ?: return
    val east = LatLng(c.latitude, c.longitude + radius / (111_320.0 * cos(Math.toRadians(c.latitude))))
    val a = m.projection.toScreenLocation(c)
    val b = m.projection.toScreenLocation(east)
    radiusPx = hypot(b.x - a.x, b.y - a.y)
  }

  @SuppressLint("MissingPermission")
  fun goToMe(animate: Boolean) {
    LocationServices.getFusedLocationProviderClient(context).lastLocation.addOnSuccessListener { l ->
      if (l == null) return@addOnSuccessListener
      val target = LatLng(l.latitude, l.longitude)
      map?.let { m ->
        val update = CameraUpdateFactory.newLatLngZoom(target, PICK_ZOOM)
        if (animate) m.animateCamera(update) else m.moveCamera(update)
      }
    }
  }

  Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
    Surface(Modifier.fillMaxSize()) {
      Column(Modifier.fillMaxSize().safeDrawingPadding()) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(4.dp)) {
          IconButton(onClick = onDismiss) { Icon(Icons.Rounded.Close, stringResource(R.string.cancel)) }
          Text(stringResource(R.string.place_title), style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
        }
        PlaceSearchField(
          geocoder = geocoder,
          currentName = label,
          onPick = { lat, lng, name ->
            val target = LatLng(lat, lng)
            center = target
            label = name
            map?.animateCamera(CameraUpdateFactory.newLatLngZoom(target, PICK_ZOOM))
          },
          modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
        )
        Box(Modifier.weight(1f).fillMaxWidth().clipToBounds()) {
          MapLibreView(
            onReady = { m ->
              map = m
              m.setStyle(Style.Builder().fromJson(OSM_STYLE))
              m.uiSettings.isRotateGesturesEnabled = false
              m.uiSettings.isTiltGesturesEnabled = false
              // The logo and the "i" button would cover the OSM attribution drawn below, which is
              // the one the tile policy requires.
              m.uiSettings.isLogoEnabled = false
              m.uiSettings.isAttributionEnabled = false
              val start = center
              if (start != null) m.cameraPosition = CameraPosition.Builder().target(start).zoom(PICK_ZOOM).build()
              else {
                m.cameraPosition = CameraPosition.Builder().target(LatLng(41.9, 12.5)).zoom(5.0).build()
                goToMe(animate = false)
              }
              m.addOnCameraMoveListener { center = m.cameraPosition.target; updateRadius() }
              m.addOnCameraIdleListener { center = m.cameraPosition.target; updateRadius() }
              updateRadius()
            },
          )
          // The place is always the center of the map: the user moves the map under the pin.
          val primary = MaterialTheme.colorScheme.primary
          Canvas(Modifier.fillMaxSize()) {
            val c = Offset(size.width / 2, size.height / 2)
            if (radiusPx > 0) {
              drawCircle(primary.copy(alpha = 0.18f), radiusPx, c)
              drawCircle(primary, radiusPx, c, style = Stroke(width = 2.dp.toPx()))
            }
            drawCircle(primary, 6.dp.toPx(), c)
          }
          FilledTonalIconButton(
            onClick = { goToMe(animate = true) },
            modifier = Modifier.align(Alignment.BottomEnd).padding(16.dp),
          ) { Icon(Icons.Rounded.MyLocation, stringResource(R.string.place_my_location)) }
          Text(
            "© OpenStreetMap",
            style = MaterialTheme.typography.labelSmall,
            modifier = Modifier.align(Alignment.BottomStart).padding(8.dp),
          )
        }
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
          Text(stringResource(R.string.place_radius, radius), style = MaterialTheme.typography.labelLarge)
          StepSlider(radius, MIN_RADIUS_M..2000, step = 10) {
            radius = it
            updateRadius()
          }
          OutlinedTextField(
            value = label,
            onValueChange = { label = it.take(PLACE_NAME_MAX) },
            label = { Text(stringResource(R.string.place_name)) },
            leadingIcon = { Icon(Icons.Rounded.LocationOn, null) },
            isError = duplicateName,
            supportingText = if (duplicateName) ({ Text(stringResource(R.string.place_name_duplicate)) }) else null,
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
          )
          Button(
            onClick = {
              val c = center ?: return@Button
              onSave(Place(resolvedName, c.latitude, c.longitude, radius, id = initial?.identity() ?: UUID.randomUUID().toString()))
            },
            enabled = center != null && !duplicateName,
            modifier = Modifier.fillMaxWidth(),
          ) { Text(stringResource(R.string.save)) }
        }
      }
    }
  }
}

@Composable
private fun MapLibreView(onReady: (MapLibreMap) -> Unit) {
  val context = LocalContext.current
  val lifecycle = LocalLifecycleOwner.current.lifecycle
  // TextureView: a SurfaceView punches a hole through the dialog window to the screen behind it.
  val view = remember {
    MapView(context, MapLibreMapOptions.createFromAttributes(context).textureMode(true)).apply { onCreate(null) }
  }
  DisposableEffect(lifecycle) {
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
    view.getMapAsync(onReady)
    onDispose {
      lifecycle.removeObserver(observer)
      view.onPause()
      view.onStop()
      view.onDestroy()
    }
  }
  AndroidView({ view }, Modifier.fillMaxSize())
}
