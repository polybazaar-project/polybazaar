// Co-authored-by: Copilot (Auto)
// Co-authored-by: Claude Code (Claude Opus 5.5)
package com.android.polybazaar.map.ui

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import com.android.polybazaar.R
import com.android.polybazaar.map.model.Coordinates
import com.android.polybazaar.map.viewmodel.MapCentre
import com.android.polybazaar.map.viewmodel.MapMarker
import com.google.android.gms.maps.CameraUpdateFactory
import com.google.android.gms.maps.model.CameraPosition
import com.google.android.gms.maps.model.LatLng
import com.google.android.gms.maps.model.LatLngBounds
import com.google.maps.android.clustering.view.DefaultClusterRenderer
import com.google.maps.android.compose.CameraPositionState
import com.google.maps.android.compose.Circle
import com.google.maps.android.compose.GoogleMap
import com.google.maps.android.compose.GoogleMapComposable
import com.google.maps.android.compose.MapEffect
import com.google.maps.android.compose.MapProperties
import com.google.maps.android.compose.MapUiSettings
import com.google.maps.android.compose.MapsComposeExperimentalApi
import com.google.maps.android.compose.MarkerComposable
import com.google.maps.android.compose.clustering.Clustering
import com.google.maps.android.compose.clustering.rememberClusterManager
import com.google.maps.android.compose.clustering.rememberClusterRenderer
import com.google.maps.android.compose.rememberCameraPositionState
import com.google.maps.android.compose.rememberUpdatedMarkerState
import kotlinx.coroutines.launch

/**
 * Around the selected listing (#23): its point is snapped to the nearest corner of a 0.02° grid, so
 * the lender's spot can be anywhere in a 2.2 km × 1.5 km cell around it, up to half the cell's
 * diagonal away: about 1,351 m around Lausanne. 1,400 m covers that whole cell with a small margin.
 */
internal const val LISTING_AREA_RADIUS_METRES = 1_400.0

private fun Coordinates.toLatLng() = LatLng(latitude, longitude)

/**
 * The Google map itself: camera from [cameraFor], one marker per listing with its item or skill
 * icon, grouped where they overlap (#531), and Google's location layer for the renter (#665) or
 * their campus marker. [onMapReady] is called once the map is created (tests wait for it). Kept to
 * drawing only, since Google Maps can't run in unit tests: every decision is in the tested
 * functions of MapScreen.kt and MapLocationLayer.kt.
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
    ListingMarkers(markers = markers, cameraState = cameraState, actions = actions)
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

/**
 * The listings' markers, grouped when they overlap (#531): pins within half [CLUSTER_DISTANCE_DP]
 * of each other on screen become one pin with their count. Tapping it zooms to its listings until
 * they separate; tapping a single pin previews its listing, as before. The library clusters again
 * each time the camera stops, so zooming in or out splits or merges them.
 */
@OptIn(MapsComposeExperimentalApi::class)
@Composable
@GoogleMapComposable
private fun ListingMarkers(
    markers: List<MapMarker>,
    cameraState: CameraPositionState,
    actions: MapActions,
) {
  val labels = markers.map { markerLabel(it) }
  // Remembered on the listings and their labels: a new list on every redraw would make the library
  // cluster everything again, and the pins flicker.
  val items =
      remember(markers, labels) { markers.zip(labels) { m, label -> ListingClusterItem(m, label) } }
  val scope = rememberCoroutineScope()
  val zoomPadding = with(LocalDensity.current) { CLUSTER_ZOOM_PADDING_DP.dp.roundToPx() }
  val clicks =
      ClusterClicks(
          zoomTo = { bounds ->
            scope.launch { cameraState.animate(bounds.cameraUpdate(zoomPadding)) }
          },
          openListing = actions.onMarkerClick,
      )
  val clusterManager = rememberClusterManager<ListingClusterItem>()
  val renderer =
      rememberClusterRenderer(
          clusterContent = { cluster -> ClusterPin(size = cluster.size) },
          clusterItemContent = { item -> MarkerPin(icon = markerIcon(item.marker.type)) },
          clusterManager = clusterManager,
      )
  SideEffect {
    val manager = clusterManager ?: return@SideEffect
    manager.algorithm.maxDistanceBetweenClusteredItems = CLUSTER_DISTANCE_DP
    // The library builds the renderer once the map exists; until then there is nothing to set.
    if (renderer != null && manager.renderer != renderer) {
      (renderer as? DefaultClusterRenderer<ListingClusterItem>)?.minClusterSize = MIN_CLUSTER_SIZE
      manager.renderer = renderer
    }
    manager.setOnClusterClickListener(clicks::onClusterClick)
    manager.setOnClusterItemClickListener(clicks::onItemClick)
  }
  clusterManager?.let { Clustering(items = items, clusterManager = it) }
}

// The camera move that shows every pin of [this], [padding] pixels inside the map's edges.
private fun ClusterBounds.cameraUpdate(padding: Int) =
    CameraUpdateFactory.newLatLngBounds(
        LatLngBounds(southWest.toLatLng(), northEast.toLatLng()),
        padding,
    )
