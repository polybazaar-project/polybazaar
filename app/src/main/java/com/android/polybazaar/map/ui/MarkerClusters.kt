// Co-authored-by: Claude Code (Claude Opus 5.5)
package com.android.polybazaar.map.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.android.polybazaar.R
import com.android.polybazaar.map.model.Coordinates
import com.android.polybazaar.map.viewmodel.MapMarker
import com.android.polybazaar.ui.theme.appCaption
import com.google.android.gms.maps.CameraUpdate
import com.google.android.gms.maps.CameraUpdateFactory
import com.google.android.gms.maps.model.LatLng
import com.google.android.gms.maps.model.LatLngBounds
import com.google.maps.android.clustering.Cluster
import com.google.maps.android.clustering.ClusterItem
import com.google.maps.android.compose.CameraPositionState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * The grouping distance given to the clustering library, in dp (#531). The library takes a pin that
 * isn't grouped yet, groups with it every pin within half this distance on each axis, and draws the
 * group where that first pin is. So two pins or clusters drawn are always at least half of it
 * apart. A cluster ([CLUSTER_PIN_SIZE_DP]) and a pin ([PIN_SIZE_DP]) overlap when closer than 36dp:
 * 80dp (40dp apart at least) is the smallest round value that leaves no overlap. 40dp still left a
 * "2" cluster on a "5" on the emulator. The library's default, 100dp, would group pins easy to tap
 * apart.
 */
internal const val CLUSTER_DISTANCE_DP = 80

/**
 * Fewest markers drawn as a cluster. The library's default is 4, but #523 already leaves 2 to 4
 * overlapping in a crowded cell (Mamel0uk's count in the review of #526): 2 groups any overlap.
 */
internal const val MIN_CLUSTER_SIZE = 2

/** Width of a cluster's pin, in dp: a little larger than a listing's, for two-digit counts. */
internal const val CLUSTER_PIN_SIZE_DP = 40

/** Space kept around the listings a tapped cluster zooms to, so no pin sits on the screen edge. */
internal const val CLUSTER_ZOOM_PADDING_DP = 64

/** Largest count a cluster shows in full; more reads "99+" so the pin keeps its size. */
internal const val MAX_SHOWN_CLUSTER_COUNT = 99

/**
 * A listing's marker as the clustering library sees it: drawn where [markerPosition] puts it, so
 * clusters group the pins the renter actually sees, with [label] read by TalkBack. A data class, so
 * a recomposition with the same listings doesn't make the library cluster them again.
 */
internal data class ListingClusterItem(val marker: MapMarker, val label: String) : ClusterItem {
  /** Where the pin is drawn, not the stored grid point it shares with its cell (#523). */
  val drawnAt: Coordinates = markerPosition(marker)

  override val position: LatLng = LatLng(drawnAt.latitude, drawnAt.longitude)

  override val title: String = label

  override val snippet: String? = null

  override val zIndex: Float? = null
}

/** The south-west and north-east corners of the smallest box around some points. */
internal data class ClusterBounds(val southWest: Coordinates, val northEast: Coordinates)

/**
 * Where a tapped cluster zooms to (#531): the box around its pins as drawn. Once the camera fits
 * it, the pins are far enough apart on screen that the library draws them one by one again.
 *
 * @throws IllegalArgumentException for no items, which a cluster never has.
 */
internal fun clusterBounds(items: Collection<ListingClusterItem>): ClusterBounds {
  require(items.isNotEmpty()) { "A cluster has at least one listing" }
  val points = items.map { it.drawnAt }
  return ClusterBounds(
      southWest = Coordinates(points.minOf { it.latitude }, points.minOf { it.longitude }),
      northEast = Coordinates(points.maxOf { it.latitude }, points.maxOf { it.longitude }),
  )
}

/** The camera move that shows every pin of [this], [padding] pixels inside the map's edges. */
internal fun ClusterBounds.cameraUpdate(padding: Int): CameraUpdate =
    CameraUpdateFactory.newLatLngBounds(
        LatLngBounds(
            LatLng(southWest.latitude, southWest.longitude),
            LatLng(northEast.latitude, northEast.longitude),
        ),
        padding,
    )

/**
 * Starts moving [cameraState] to show [bounds], [padding] pixels inside the map's edges. Launched
 * in this scope because the library's tap listener isn't a coroutine, and animating suspends until
 * the camera arrives.
 */
internal fun CoroutineScope.zoomCamera(
    cameraState: CameraPositionState,
    bounds: ClusterBounds,
    padding: Int,
): Job = launch { cameraState.animate(bounds.cameraUpdate(padding)) }

/**
 * What tapping a pin on the map does, apart from the map itself so it can be tested without it.
 * Both answers are true: the tap is handled here, so Google Maps doesn't also open its info bubble
 * or recentre on the pin.
 *
 * @param zoomTo moves the camera to show the given pins, closer than now.
 * @param openListing previews the listing with this id.
 */
internal class ClusterClicks(
    private val zoomTo: (ClusterBounds) -> Unit,
    private val openListing: (String) -> Unit,
) {
  /** A group: zooms to its pins, which splits it once they no longer overlap. */
  fun onClusterClick(cluster: Cluster<ListingClusterItem>): Boolean {
    zoomTo(clusterBounds(cluster.items))
    return true
  }

  /** A single pin: previews its listing, as before clustering. */
  fun onItemClick(item: ListingClusterItem): Boolean {
    openListing(item.marker.id)
    return true
  }
}

/** The count a cluster shows: "12", or "99+" past [MAX_SHOWN_CLUSTER_COUNT]. */
@Composable
internal fun clusterCountText(size: Int): String =
    if (size > MAX_SHOWN_CLUSTER_COUNT) {
      stringResource(R.string.map_cluster_count_max, MAX_SHOWN_CLUSTER_COUNT)
    } else {
      size.toString()
    }

/**
 * A cluster's pin: the listing pin's colours, a little larger, with how many listings it holds
 * instead of an icon.
 */
@Composable
internal fun ClusterPin(size: Int, modifier: Modifier = Modifier) {
  Box(
      modifier =
          modifier
              .size(CLUSTER_PIN_SIZE_DP.dp)
              .background(MaterialTheme.colorScheme.primary, CircleShape)
              .border(2.dp, MaterialTheme.colorScheme.surface, CircleShape),
      contentAlignment = Alignment.Center,
  ) {
    Text(
        text = clusterCountText(size),
        color = MaterialTheme.colorScheme.onPrimary,
        style = LocalTextStyle.current.merge(MaterialTheme.typography.appCaption),
        fontWeight = FontWeight.Bold,
    )
  }
}
