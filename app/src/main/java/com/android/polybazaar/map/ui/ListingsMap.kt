// Co-authored-by: Copilot (Auto)
// Co-authored-by: Claude Code (Claude Opus 5.5)
package com.android.polybazaar.map.ui

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.key
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import com.android.polybazaar.R
import com.android.polybazaar.map.model.Coordinates
import com.android.polybazaar.map.viewmodel.MapCentre
import com.android.polybazaar.map.viewmodel.MapMarker
import com.google.android.gms.maps.model.CameraPosition
import com.google.android.gms.maps.model.LatLng
import com.google.maps.android.compose.Circle
import com.google.maps.android.compose.GoogleMap
import com.google.maps.android.compose.MapEffect
import com.google.maps.android.compose.MapProperties
import com.google.maps.android.compose.MapUiSettings
import com.google.maps.android.compose.MapsComposeExperimentalApi
import com.google.maps.android.compose.MarkerComposable
import com.google.maps.android.compose.rememberCameraPositionState
import com.google.maps.android.compose.rememberUpdatedMarkerState

/**
 * Around the selected listing (#23, #666): its point is snapped to the nearest corner of a 0.005°
 * grid, so the lender's spot can be anywhere in a 560 m × 380 m cell around it, up to half the
 * cell's diagonal away: about 338 m around Lausanne. 350 m covers that whole cell with a small
 * margin.
 */
internal const val LISTING_AREA_RADIUS_METRES = 350.0

private fun Coordinates.toLatLng() = LatLng(latitude, longitude)

/**
 * The Google map itself: camera from [cameraFor], one marker per listing with its item or skill
 * icon, and Google's location layer for the renter (#665) or their campus marker. [onMapReady] is
 * called once the map is created (tests wait for it). Kept to drawing only, since Google Maps can't
 * run in unit tests: every decision is in the tested functions of MapScreen.kt and
 * MapLocationLayer.kt.
 */
@OptIn(MapsComposeExperimentalApi::class)
@Composable
internal fun ListingsMap(
    centre: MapCentre,
    markers: List<MapMarker>,
    actions: MapActions = MapActions(),
    selected: MapMarker? = null,
    onMapReady: () -> Unit = {},
) {
  val camera = cameraFor(centre)
  val cameraState = rememberCameraPositionState {
    position = CameraPosition.fromLatLngZoom(camera.target.toLatLng(), camera.zoom)
  }
  // Moves when the centre changes, for example once the location is read or a campus is picked.
  // Setting the position rather than animating: CameraUpdateFactory needs the map to be
  // initialised first, which isn't guaranteed this early on a slow device.
  LaunchedEffect(camera) {
    cameraState.position = CameraPosition.fromLatLngZoom(camera.target.toLatLng(), camera.zoom)
  }
  val accent = MaterialTheme.colorScheme.primary
  val showMe = showsRenterLocation(centre, hasLocationPermission(LocalContext.current))
  GoogleMap(
      modifier = Modifier.fillMaxSize(),
      cameraPositionState = cameraState,
      // Google's dot with the real accuracy of the renter's location, not a fixed circle (#665).
      properties = MapProperties(isMyLocationEnabled = showMe),
      // The bottom bar already covers the bottom edge: keep the zoom controls and the toolbar out
      // of its way. The recentre button stays, top right, where nothing is drawn once located.
      uiSettings =
          MapUiSettings(
              zoomControlsEnabled = false,
              mapToolbarEnabled = false,
              myLocationButtonEnabled = showMe,
          ),
      // A tap outside the markers closes the preview.
      onMapClick = { actions.onMapClick() },
  ) {
    // Once the map exists, whether or not its tiles can load: lets the instrumented test wait for
    // the map instead of sleeping.
    MapEffect(Unit) { onMapReady() }
    markers.forEach { marker ->
      // Keyed by listing, not by its place in the list: after a reload that drops or reorders
      // listings, each marker keeps its own state instead of taking its neighbour's, and a listing
      // its owner moved follows its new position (rememberUpdatedMarkerState).
      key(marker.id) {
        MarkerComposable(
            keys = arrayOf<Any>(marker.id, marker.type),
            // Spread around the stored point, which other listings in the cell share (#523).
            state = rememberUpdatedMarkerState(position = markerPosition(marker).toLatLng()),
            title = markerLabel(marker),
            // true: handled here, so Google Maps doesn't open its own info bubble or recentre.
            onClick = {
              actions.onMarkerClick(marker.id)
              true
            },
        ) {
          MarkerPin(icon = markerIcon(marker.type))
        }
      }
    }
    // Shows the previewed listing as the area it is, not a point.
    selected?.let {
      Circle(
          center = it.coordinates.toLatLng(),
          radius = LISTING_AREA_RADIUS_METRES,
          fillColor = accent.copy(alpha = 0.10f),
          strokeColor = accent.copy(alpha = 0.35f),
          strokeWidth = 2f,
      )
    }
    if (centre is MapCentre.OnCampus) {
      key(centre.campus) {
        MarkerComposable(
            keys = arrayOf<Any>(centre.campus),
            state = rememberUpdatedMarkerState(position = centre.campus.centre.toLatLng()),
            title = centre.campus.name,
        ) {
          MarkerPin(icon = R.drawable.ic_campus)
        }
      }
    }
  }
}
