package io.github.teoang.haltnow.ui.profile

import android.content.Context
import android.location.Address
import android.location.Geocoder
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import io.github.teoang.haltnow.R
import io.github.teoang.haltnow.ui.components.FieldShape
import io.github.teoang.haltnow.ui.components.haltFieldColors
import kotlin.coroutines.resume
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import io.github.teoang.haltnow.ui.components.AppIcons
import androidx.compose.ui.res.painterResource

/** A place found by name or address (#13). */
data class PlaceResult(val title: String, val address: String, val latitude: Double, val longitude: Double)

/** Finds places by name or address. Empty when offline or nothing matches. */
fun interface PlaceGeocoder {
  suspend fun search(query: String): List<PlaceResult>
}

object PlaceResults {
  const val MAX = 5

  /** A geocoder result as shown in the list; null without coordinates. */
  fun from(a: Address): PlaceResult? {
    if (!a.hasLatitude() || !a.hasLongitude()) return null
    val line = (0..a.maxAddressLineIndex).mapNotNull { a.getAddressLine(it)?.trim()?.takeIf(String::isNotEmpty) }.firstOrNull()
    val address = line ?: listOfNotNull(a.thoroughfare, a.locality, a.countryName).joinToString(", ")
    // A feature name that is only the house number says nothing: fall back to the address.
    val title = a.featureName?.trim()?.takeIf { it.isNotEmpty() && it != a.subThoroughfare } ?: address
    if (title.isEmpty()) return null
    return PlaceResult(title, address, a.latitude, a.longitude)
  }
}

/** Android's Geocoder: free, no API key. Null on phones without a geocoding service. */
fun androidPlaceGeocoder(context: Context): PlaceGeocoder? {
  if (!Geocoder.isPresent()) return null
  val geocoder = Geocoder(context)
  return PlaceGeocoder { query ->
    suspendCancellableCoroutine { cont ->
      geocoder.getFromLocationName(
        query,
        PlaceResults.MAX,
        object : Geocoder.GeocodeListener {
          override fun onGeocode(addresses: MutableList<Address>) {
            if (cont.isActive) cont.resume(addresses.mapNotNull(PlaceResults::from).take(PlaceResults.MAX))
          }

          override fun onError(errorMessage: String?) {
            if (cont.isActive) cont.resume(emptyList())
          }
        },
      )
    }
  }
}

/** Where a picked result puts the pin, and the name it leaves: an empty name takes the address. */
fun pickedPlace(result: PlaceResult, currentName: String): Triple<Double, Double, String> {
  val name = currentName.ifBlank { result.address.take(PLACE_NAME_MAX) }
  return Triple(result.latitude, result.longitude, name)
}

const val PLACE_NAME_MAX = 40

/**
 * Search field above the map. Searches when the keyboard's search key is pressed, shows up to
 * [PlaceResults.MAX] results, and hands the picked one to [onPick] with the name to use.
 * Nothing is shown without a [geocoder].
 */
@Composable
fun PlaceSearchField(
  geocoder: PlaceGeocoder?,
  currentName: String,
  onPick: (latitude: Double, longitude: Double, name: String) -> Unit,
  modifier: Modifier = Modifier,
) {
  if (geocoder == null) return
  val scope = rememberCoroutineScope()
  val focus = LocalFocusManager.current
  var query by rememberSaveable { mutableStateOf("") }
  var results by remember { mutableStateOf<List<PlaceResult>?>(null) }
  var job by remember { mutableStateOf<Job?>(null) }
  Column(modifier) {
    TextField(
      shape = FieldShape,
      colors = haltFieldColors(),
      value = query,
      onValueChange = { query = it; results = null; job?.cancel(); job = null },
      placeholder = { Text(stringResource(R.string.place_search)) },
      leadingIcon = { Icon(painterResource(AppIcons.Search), null) },
      singleLine = true,
      keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
      keyboardActions = KeyboardActions(onSearch = {
        val q = query.trim()
        if (q.isNotEmpty()) {
          job?.cancel()
          results = null
          job = scope.launch {
            results = geocoder.search(q)
            job = null
          }
        }
      }),
      modifier = Modifier.fillMaxWidth(),
    )
    val found = results
    when {
      job != null -> LinearProgressIndicator(Modifier.fillMaxWidth().padding(vertical = 12.dp, horizontal = 4.dp))
      found == null -> {}
      found.isEmpty() -> Text(
        stringResource(R.string.place_search_none),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(vertical = 12.dp, horizontal = 4.dp),
      )
      else -> found.forEach { r ->
        Column(
          Modifier
            .fillMaxWidth()
            .clickable {
              val (lat, lng, name) = pickedPlace(r, currentName)
              onPick(lat, lng, name)
              results = null
              focus.clearFocus()
            }
            .padding(vertical = 10.dp, horizontal = 4.dp),
        ) {
          Text(r.title, style = MaterialTheme.typography.titleMedium)
          if (r.address != r.title) {
            Text(r.address, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
          }
        }
      }
    }
  }
}
