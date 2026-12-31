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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import io.github.teoang.haltnow.R
import io.github.teoang.haltnow.ui.components.FieldShape
import io.github.teoang.haltnow.ui.components.haltFieldColors
import io.github.teoang.haltnow.ui.theme.LocalHaltColors
import kotlin.coroutines.resume
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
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

/** The address at a point, or null when there is none or the phone is offline. */
fun interface AddressFinder {
  suspend fun at(latitude: Double, longitude: Double): String?
}

private const val ADDRESS_TIMEOUT_MS = 8_000L

/** Android's Geocoder, the other way round. Null on phones without a geocoding service. */
fun androidAddressFinder(context: Context): AddressFinder? {
  if (!Geocoder.isPresent()) return null
  val geocoder = Geocoder(context)
  return AddressFinder { latitude, longitude ->
    withTimeoutOrNull(ADDRESS_TIMEOUT_MS) {
      suspendCancellableCoroutine { cont ->
        geocoder.getFromLocation(
          latitude,
          longitude,
          1,
          object : Geocoder.GeocodeListener {
            override fun onGeocode(addresses: MutableList<Address>) {
              if (cont.isActive) cont.resume(addresses.firstNotNullOfOrNull(PlaceResults::from)?.address?.ifEmpty { null })
            }

            override fun onError(errorMessage: String?) {
              if (cont.isActive) cont.resume(null)
            }
          },
        )
      }
    }
  }
}

/** Where a picked result puts the pin, and the name it leaves: an empty name takes the address. */
fun pickedPlace(result: PlaceResult, currentName: String): Triple<Double, Double, String> {
  val name = currentName.ifBlank { result.address.take(PLACE_NAME_MAX) }
  return Triple(result.latitude, result.longitude, name)
}

const val PLACE_NAME_MAX = 40

/** Google's advice for suggestions while typing: nothing before the first three or four letters. */
private const val SUGGEST_MIN_LETTERS = 3
/** One request for each pause, not for each letter. */
private const val SUGGEST_DELAY_MS = 400L

/**
 * Search field of the map. Suggests while the user types, and searches at once when the keyboard's
 * search key is pressed: only then it says that it is searching or found nothing. Shows up to
 * [PlaceResults.MAX] results, and hands the picked one to [onPick] with the name to use.
 * With [autoFocus] the keyboard opens at once. Nothing is shown without a [geocoder].
 */
@Composable
fun PlaceSearchField(
  geocoder: PlaceGeocoder?,
  currentName: String,
  onPick: (result: PlaceResult, name: String) -> Unit,
  modifier: Modifier = Modifier,
  container: Color = LocalHaltColors.current.card,
  autoFocus: Boolean = false,
) {
  if (geocoder == null) return
  val scope = rememberCoroutineScope()
  val focus = LocalFocusManager.current
  val keyboard = LocalSoftwareKeyboardController.current
  val requester = remember { FocusRequester() }
  LaunchedEffect(Unit) { if (autoFocus) requester.requestFocus() }
  var query by rememberSaveable { mutableStateOf("") }
  var results by remember { mutableStateOf<List<PlaceResult>?>(null) }
  // Whether [results] came while typing. They stay until the next ones, or the list would flicker.
  var suggested by remember { mutableStateOf(false) }
  var job by remember { mutableStateOf<Job?>(null) }
  LaunchedEffect(query) {
    val q = query.trim()
    if (q.length < SUGGEST_MIN_LETTERS) return@LaunchedEffect
    delay(SUGGEST_DELAY_MS)
    // The search key was faster.
    if (job != null || results != null && !suggested) return@LaunchedEffect
    val found = geocoder.search(q)
    if (job == null && (results == null || suggested)) {
      results = found
      suggested = true
    }
  }
  Column(modifier) {
    TextField(
      shape = FieldShape,
      colors = haltFieldColors(container),
      value = query,
      onValueChange = {
        // Moving the cursor comes here too.
        if (it != query) {
          query = it
          job?.cancel()
          job = null
          if (!suggested || it.trim().length < SUGGEST_MIN_LETTERS) results = null
        }
      },
      placeholder = { Text(stringResource(R.string.place_search)) },
      trailingIcon = { Icon(painterResource(AppIcons.Search), null) },
      singleLine = true,
      keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
      keyboardActions = KeyboardActions(onSearch = {
        val q = query.trim()
        if (q.isNotEmpty()) {
          // The results need the room the keyboard takes.
          keyboard?.hide()
          job?.cancel()
          results = null
          suggested = false
          job = scope.launch {
            results = geocoder.search(q)
            job = null
          }
        }
      }),
      modifier = Modifier.fillMaxWidth().focusRequester(requester),
    )
    val found = results
    when {
      job != null -> LinearProgressIndicator(Modifier.fillMaxWidth().padding(vertical = 12.dp, horizontal = 4.dp))
      found == null -> {}
      found.isEmpty() -> if (!suggested) Text(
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
              results = null
              query = ""
              focus.clearFocus()
              onPick(r, pickedPlace(r, currentName).third)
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
