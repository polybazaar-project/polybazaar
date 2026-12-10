// Co-authored-by: Claude Code (Claude Opus 5.5)
package com.android.polybazaar.map

import android.Manifest
import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.android.polybazaar.listing.model.ListingType
import com.android.polybazaar.map.model.Campus
import com.android.polybazaar.map.model.Coordinates
import com.android.polybazaar.map.ui.GoogleListingsMap
import com.android.polybazaar.map.ui.ListingsMap
import com.android.polybazaar.map.ui.MapActions
import com.android.polybazaar.map.viewmodel.MapCentre
import com.android.polybazaar.map.viewmodel.MapMarker
import com.android.polybazaar.map.viewmodel.MapUiState
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Runs the Google map on a real device (the CI emulator has Google Play services), which unit tests
 * can't: an item and a skill marker around the renter, with Google's my-location layer on, then a
 * campus marker and the overview, which turn it off, and the area circle around a selected listing
 * (#23), and a crowded cell drawn as clusters (#531). It waits for the map to be created
 * (onMapReady) rather than loaded: tiles need a key that accepts this build, which debug builds
 * don't have, so onMapLoaded might never fire.
 *
 * The approximate location is granted before each test, since the my-location layer is only turned
 * on with it, and it is the only path that could throw a SecurityException. The grant is left in
 * place: revoking a permission from inside the test would kill the process that runs it, and no
 * other instrumented test needs the location refused.
 */
@RunWith(AndroidJUnit4::class)
class ListingsMapTest {

  @get:Rule val composeTestRule = createComposeRule()

  @Before
  fun grantApproximateLocation() {
    InstrumentationRegistry.getInstrumentation()
        .uiAutomation
        .grantRuntimePermission(
            ApplicationProvider.getApplicationContext<Context>().packageName,
            Manifest.permission.ACCESS_COARSE_LOCATION,
        )
  }

  private val markers =
      listOf(
          MapMarker(
              "drill",
              "Bosch drill set",
              ListingType.ITEM,
              Coordinates(46.519, 6.567),
              "CHF 8",
          ),
          MapMarker(
              "maths",
              "Analysis tutoring",
              ListingType.SERVICE,
              Coordinates(46.522, 6.579),
              "CHF 25",
          ),
      )

  @Test
  fun mapWithMarkers_isCreated_aroundTheRenter_onACampus_andWhileChoosing() {
    var state: MapUiState by
        mutableStateOf(
            MapUiState(centre = MapCentre.Located(Coordinates(46.52, 6.57)), markers = markers)
        )
    var ready = false
    composeTestRule.setContent {
      ListingsMap(
          centre = state.centre,
          markers = state.markers,
          selected = state.selectedMarker,
          onMapReady = { ready = true },
      )
    }

    // The map exists, with its markers and Google's my-location layer on: no crash so far.
    composeTestRule.waitUntil(MAP_READY_MILLIS) { ready }

    // Selecting a listing draws its area circle (#23); closing the preview removes it.
    composeTestRule.runOnIdle { state = state.copy(selectedMarkerId = "drill") }
    composeTestRule.waitForIdle()
    composeTestRule.runOnIdle { state = state.copy(selectedMarkerId = null) }
    composeTestRule.waitForIdle()

    // Moving to a campus marker, then to the overview, turns the my-location layer off without
    // crashing.
    composeTestRule.runOnIdle { state = state.copy(centre = MapCentre.OnCampus(Campus.EPFL)) }
    composeTestRule.waitForIdle()
    composeTestRule.runOnIdle { state = state.copy(centre = MapCentre.NeedsChoice()) }
    composeTestRule.waitForIdle()
    assertTrue(ready)
  }

  @Test
  fun googleListingsMap_withASelectedListing_drawsWithoutCrashing() {
    // The slot the Map tab uses, which passes the selected listing to the map for its area circle.
    composeTestRule.setContent {
      GoogleListingsMap(
          MapUiState(
              centre = MapCentre.OnCampus(Campus.EPFL),
              markers = markers,
              selectedMarkerId = "drill",
          ),
          MapActions(),
      )
    }

    composeTestRule.waitForIdle()
  }

  @Test
  fun crowdedCell_isClustered_andReclusteredAsTheListingsChange() {
    // The case of #531: 10 listings sharing the EPFL cell's point, seen from the campus.
    val crowded =
        (1..10).map {
          MapMarker("listing-$it", "Listing $it", ListingType.ITEM, Coordinates(46.52, 6.56), "8")
        }
    var shown: List<MapMarker> by mutableStateOf(crowded)
    var ready = false
    composeTestRule.setContent {
      ListingsMap(
          centre = MapCentre.OnCampus(Campus.EPFL),
          markers = shown,
          onMapReady = { ready = true },
      )
    }

    // The clustering library draws its pins on the real map without crashing.
    composeTestRule.waitUntil(MAP_READY_MILLIS) { ready }
    composeTestRule.waitForIdle()

    // A reload that leaves one listing, then none, gives the library new items to cluster.
    composeTestRule.runOnIdle { shown = crowded.take(1) }
    composeTestRule.waitForIdle()
    composeTestRule.runOnIdle { shown = emptyList() }
    composeTestRule.waitForIdle()
    assertTrue(ready)
  }

  private companion object {
    /** Generous for a cold emulator; the map is usually created within a second or two. */
    const val MAP_READY_MILLIS = 20_000L
  }
}
