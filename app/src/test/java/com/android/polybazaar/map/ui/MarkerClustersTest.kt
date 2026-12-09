// Co-authored-by: Claude Code (Claude Opus 5.5)
package com.android.polybazaar.map.ui

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.android.polybazaar.R
import com.android.polybazaar.listing.model.ListingType
import com.android.polybazaar.map.model.Coordinates
import com.android.polybazaar.map.viewmodel.MapMarker
import com.google.android.gms.maps.CameraUpdate
import com.google.android.gms.maps.CameraUpdateFactory
import com.google.android.gms.maps.model.LatLng
import com.google.android.gms.maps.model.LatLngBounds
import com.google.maps.android.clustering.algo.StaticCluster
import com.google.maps.android.compose.CameraPositionState
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.ArgumentMatchers.anyInt
import org.mockito.MockedStatic
import org.mockito.Mockito.mockStatic
import org.mockito.kotlin.any
import org.mockito.kotlin.mock

@RunWith(AndroidJUnit4::class)
class MarkerClustersTest {

  @get:Rule val composeTestRule = createComposeRule()

  private val context: Context = ApplicationProvider.getApplicationContext()

  /** A listing in the EPFL grid cell, whose stored point it shares with the others there (#23). */
  private fun atEpflCell(id: String) =
      MapMarker(
          id = id,
          title = "Drill $id",
          type = ListingType.ITEM,
          coordinates = Coordinates(46.52, 6.56),
          price = "8",
      )

  private fun item(id: String) =
      ListingClusterItem(atEpflCell(id), "Drill $id, item, CHF 8 per day")

  @Test
  fun clusterItem_isWhereItsPinIsDrawn_notOnTheSharedPoint() {
    val item = item("drill")

    // Clusters must group the pins the renter sees, spread by #523.
    assertEquals(markerPosition(item.marker), item.drawnAt)
    assertNotEquals(item.marker.coordinates, item.drawnAt)
    assertEquals(item.drawnAt.latitude, item.position.latitude, 0.0)
    assertEquals(item.drawnAt.longitude, item.position.longitude, 0.0)
  }

  @Test
  fun clusterItem_readsItsLabel_toTalkBack() {
    assertEquals("Drill drill, item, CHF 8 per day", item("drill").title)
  }

  @Test
  fun clusterItems_ofTheSameListingAndLabel_areEqual() {
    // Otherwise every redraw would hand the library "new" items and it would cluster them again.
    assertEquals(item("drill"), item("drill"))
    assertNotEquals(item("drill"), item("saw"))
  }

  @Test
  fun clusterBounds_holdEveryPinOfACrowdedCell() {
    val items = (1..10).map { item("listing-$it") }

    val bounds = clusterBounds(items)

    for (pin in items.map { it.drawnAt }) {
      assertTrue(pin.latitude in bounds.southWest.latitude..bounds.northEast.latitude)
      assertTrue(pin.longitude in bounds.southWest.longitude..bounds.northEast.longitude)
    }
    // Tight: each edge is a pin, so the zoom goes as close as the pins allow.
    assertEquals(items.minOf { it.drawnAt.latitude }, bounds.southWest.latitude, 0.0)
    assertEquals(items.maxOf { it.drawnAt.latitude }, bounds.northEast.latitude, 0.0)
    assertEquals(items.minOf { it.drawnAt.longitude }, bounds.southWest.longitude, 0.0)
    assertEquals(items.maxOf { it.drawnAt.longitude }, bounds.northEast.longitude, 0.0)
  }

  @Test
  fun clusterBounds_ofPinsInAnyOrder_isTheSame() {
    val items = (1..10).map { item("listing-$it") }

    assertEquals(clusterBounds(items), clusterBounds(items.reversed()))
    assertEquals(clusterBounds(items), clusterBounds(items.shuffled(java.util.Random(531))))
  }

  @Test
  fun tappingAGroup_zoomsToItsPins_andIsHandled() {
    val items = (1..3).map { item("listing-$it") }
    val group =
        StaticCluster<ListingClusterItem>(items.first().position).apply { items.forEach(::add) }
    val zoomedTo = mutableListOf<ClusterBounds>()
    val clicks = ClusterClicks(zoomTo = { zoomedTo += it }, openListing = {})

    assertTrue(clicks.onClusterClick(group))

    assertEquals(listOf(clusterBounds(items)), zoomedTo)
  }

  @Test
  fun tappingASinglePin_previewsItsListing_andIsHandled() {
    val opened = mutableListOf<String>()
    val clicks = ClusterClicks(zoomTo = {}, openListing = { opened += it })

    assertTrue(clicks.onItemClick(item("drill")))

    assertEquals(listOf("drill"), opened)
  }

  @Test
  fun clusterBounds_ofOneListing_isItsPin() {
    val item = item("drill")

    assertEquals(ClusterBounds(item.drawnAt, item.drawnAt), clusterBounds(listOf(item)))
  }

  @Test
  fun clusterBounds_ofNoListing_isRefused() {
    assertThrows(IllegalArgumentException::class.java) { clusterBounds(emptyList()) }
  }

  @Test
  fun clusterPin_showsHowManyListingsItHolds() {
    composeTestRule.setContent { ClusterPin(size = 12) }

    composeTestRule.onNodeWithText("12").assertIsDisplayed()
  }

  @Test
  fun clusterPin_capsItsCount_soThePinKeepsItsSize() {
    composeTestRule.setContent { ClusterPin(size = MAX_SHOWN_CLUSTER_COUNT + 1) }

    composeTestRule
        .onNodeWithText(context.getString(R.string.map_cluster_count_max, MAX_SHOWN_CLUSTER_COUNT))
        .assertIsDisplayed()
  }

  /** Metres one dp covers on the map at [zoom] (Web Mercator, 256dp tiles), at [latitude]. */
  private fun metresPerDp(latitude: Double, zoom: Int): Double =
      156_543.03392 * kotlin.math.cos(Math.toRadians(latitude)) / (1 shl zoom)

  private fun metresBetween(a: Coordinates, b: Coordinates): Double {
    val x = Math.toRadians(b.longitude - a.longitude) * kotlin.math.cos(Math.toRadians(a.latitude))
    val y = Math.toRadians(b.latitude - a.latitude)
    return 6_371_000.0 * kotlin.math.sqrt(x * x + y * y)
  }

  /** How close, in dp, the nearest other pin of [items] is to each pin, at [zoom]. */
  private fun nearestNeighbourDp(items: List<ListingClusterItem>, zoom: Int): List<Double> =
      items.map { pin ->
        items
            .filter { it != pin }
            .minOf { metresBetween(pin.drawnAt, it.drawnAt) / metresPerDp(46.52, zoom) }
      }

  @Test
  fun aCrowdedCell_isGroupedWhereItsPinsOverlap_andSeparatesWhenZoomedIn() {
    // The case of #531: 10 listings in the EPFL cell, seen at the map's street zoom (15).
    val items = (1..10).map { item("listing-$it") }

    // Every pin has a neighbour within half the grouping distance, which the library always
    // groups: none is left alone under another pin.
    assertTrue(nearestNeighbourDp(items, zoom = 15).all { it < CLUSTER_DISTANCE_DP / 2 })
    // Some overlap outright (closer than a 32dp pin): without clusters, those can't be tapped.
    assertTrue(nearestNeighbourDp(items, zoom = 15).any { it < 32 })
    // Close enough, they are all apart and drawn one by one: a tapped cluster zooms in on its
    // pins, and a smaller cluster still left zooms in again when tapped.
    assertTrue(nearestNeighbourDp(items, zoom = 21).all { it >= CLUSTER_DISTANCE_DP })
  }

  @Test
  fun groupedPinsAndClusters_neverOverlap() {
    // Drawn pins are at least half the grouping distance apart (see CLUSTER_DISTANCE_DP); a
    // cluster and a pin overlap when their centres are closer than the sum of their radii. Fails if
    // a pin grows without the distance growing too.
    assertTrue(CLUSTER_DISTANCE_DP / 2 >= CLUSTER_PIN_SIZE_DP / 2 + PIN_SIZE_DP / 2)
    assertTrue(CLUSTER_DISTANCE_DP / 2 >= CLUSTER_PIN_SIZE_DP)
  }

  // CameraUpdateFactory only works once a real map is created, which unit tests can't do: it is
  // replaced here so the tests can check what the camera is asked to show.
  private fun withCameraUpdates(block: (MockedStatic<CameraUpdateFactory>) -> Unit) =
      mockStatic(CameraUpdateFactory::class.java).use { factory ->
        factory
            .`when`<CameraUpdate> { CameraUpdateFactory.newLatLngBounds(any(), anyInt()) }
            .thenReturn(mock())
        block(factory)
      }

  private val bounds = ClusterBounds(Coordinates(46.51, 6.55), Coordinates(46.53, 6.57))

  private val expectedBounds = LatLngBounds(LatLng(46.51, 6.55), LatLng(46.53, 6.57))

  @Test
  fun aClustersCameraMove_fitsItsBox_insideThePadding() = withCameraUpdates { factory ->
    bounds.cameraUpdate(padding = 48)

    factory.verify { CameraUpdateFactory.newLatLngBounds(expectedBounds, 48) }
  }

  @Test
  fun zoomingToACluster_startsMovingTheCameraToItsBox() = withCameraUpdates { factory ->
    val scope = TestScope()

    val move = scope.zoomCamera(CameraPositionState(), bounds, padding = 48)
    scope.runCurrent()

    factory.verify { CameraUpdateFactory.newLatLngBounds(expectedBounds, 48) }
    // With no map the animation waits for one: stop it so the test leaves nothing running.
    move.cancel()
  }
}
