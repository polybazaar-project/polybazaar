// Co-authored-by: Claude Code (Claude Opus 5.5)
package com.android.polybazaar.map.viewmodel

import com.android.polybazaar.error.model.AppError
import com.android.polybazaar.listing.model.FakeListingRepository
import com.android.polybazaar.listing.model.ItemListing
import com.android.polybazaar.listing.model.ListingCategory
import com.android.polybazaar.listing.model.ListingLocation
import com.android.polybazaar.map.model.Campus
import java.net.UnknownHostException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class MapViewModelTest {

  private val testDispatcher = StandardTestDispatcher()
  private val listings = FakeListingRepository()

  @Before
  fun setUp() {
    Dispatchers.setMain(testDispatcher)
  }

  @After
  fun tearDown() {
    Dispatchers.resetMain()
  }

  /** Where the renter is, as the shared location ViewModel would say. */
  private val centre = MutableStateFlow<MapCentre>(MapCentre.Undecided)

  private fun viewModel() = MapViewModel(listings, "renter", centre)

  @Test
  fun centre_followsWhereTheRenterIs() {
    val viewModel = viewModel()
    assertEquals(MapCentre.Undecided, viewModel.uiState.value.centre)

    centre.value = MapCentre.OnCampus(Campus.UNIL)
    testDispatcher.scheduler.advanceUntilIdle()

    assertEquals(MapCentre.OnCampus(Campus.UNIL), viewModel.uiState.value.centre)
  }

  // ---- Listings shown as markers (#341) ----

  private val rolex = ListingLocation(46.5185, 6.5683, "Rolex Learning Center")

  private fun item(id: String, ownerUid: String, location: ListingLocation? = rolex) =
      ItemListing(
          category = ListingCategory.ITEM_TOOLS,
          price = 8.0,
          title = "Item $id",
          description = "Description",
          listingId = id,
          ownerUid = ownerUid,
          location = location,
      )

  private fun loadedViewModel(): MapViewModel {
    val viewModel = viewModel()
    testDispatcher.scheduler.advanceUntilIdle()
    return viewModel
  }

  @Test
  fun init_showsOtherUsersListingsWithALocation_asMarkers() {
    listings.allListings =
        listOf(
            item("drill", ownerUid = "lender"),
            item("mine", ownerUid = "renter"),
            item("nowhere", ownerUid = "lender", location = null),
            item("paused", ownerUid = "lender").copy(isPaused = true),
        )

    val state = loadedViewModel().uiState.value

    assertEquals(listOf("drill"), state.markers.map { it.id })
    assertFalse(state.isLoading)
    assertNull(state.error)
  }

  @Test
  fun loadListings_isLoadingOnlyWhileTheRepositoryAnswers() {
    val gate = CompletableDeferred<Unit>()
    listings.gate = gate

    val viewModel = viewModel()
    testDispatcher.scheduler.runCurrent()
    assertTrue(viewModel.uiState.value.isLoading)

    gate.complete(Unit)
    testDispatcher.scheduler.advanceUntilIdle()
    assertFalse(viewModel.uiState.value.isLoading)
  }

  @Test
  fun failedLoad_saysWhy_andRetryClearsIt() {
    listings.failure = UnknownHostException("firestore.googleapis.com")
    val viewModel = loadedViewModel()
    assertEquals(AppError.NETWORK, viewModel.uiState.value.error)

    listings.failure = null
    listings.allListings = listOf(item("drill", ownerUid = "lender"))
    viewModel.loadListings()
    testDispatcher.scheduler.advanceUntilIdle()

    assertNull(viewModel.uiState.value.error)
    assertEquals(listOf("drill"), viewModel.uiState.value.markers.map { it.id })
  }

  @Test
  fun failedReload_keepsTheMarkersShown() {
    listings.allListings = listOf(item("drill", ownerUid = "lender"))
    val viewModel = loadedViewModel()

    listings.failure = UnknownHostException("firestore.googleapis.com")
    viewModel.loadListings()
    testDispatcher.scheduler.advanceUntilIdle()

    assertEquals(listOf("drill"), viewModel.uiState.value.markers.map { it.id })
    assertEquals(AppError.NETWORK, viewModel.uiState.value.error)
  }

  @Test
  fun failedReload_keepsThePreview() {
    listings.allListings = listOf(item("drill", ownerUid = "lender"))
    val viewModel = loadedViewModel()
    viewModel.selectMarker("drill")

    // Offline: the reload fails, but the listing is still on the map, so its preview stays.
    listings.failure = UnknownHostException("firestore.googleapis.com")
    viewModel.loadListings()
    testDispatcher.scheduler.advanceUntilIdle()

    assertEquals("drill", viewModel.uiState.value.selectedMarker?.id)
    assertEquals(AppError.NETWORK, viewModel.uiState.value.error)
  }

  @Test
  fun loadListings_whileALoadIsRunning_isIgnored() {
    listings.gate = CompletableDeferred()
    val viewModel = viewModel()
    testDispatcher.scheduler.runCurrent()

    viewModel.loadListings()
    listings.gate?.complete(Unit)
    testDispatcher.scheduler.advanceUntilIdle()

    assertEquals(1, listings.getAllListingsCalls)
  }

  @Test
  fun cancelledLoad_isNotAnError_andAllowsTheNextLoad() {
    listings.failure = CancellationException("Map closed")
    val viewModel = loadedViewModel()

    assertNull(viewModel.uiState.value.error)
    assertFalse(viewModel.uiState.value.isLoading)

    // The guard against overlapping loads was released, so the next one really runs.
    listings.failure = null
    viewModel.loadListings()
    testDispatcher.scheduler.advanceUntilIdle()
    assertEquals(2, listings.getAllListingsCalls)
  }

  // ---- Marker preview (#342) ----

  @Test
  fun selectMarker_previewsThatListing() {
    listings.allListings =
        listOf(item("drill", ownerUid = "lender"), item("tent", ownerUid = "lender"))
    val viewModel = loadedViewModel()

    viewModel.selectMarker("tent")

    assertEquals("tent", viewModel.uiState.value.selectedMarker?.id)
  }

  @Test
  fun selectMarker_withAnIdTheMapDoesNotShow_isIgnored() {
    listings.allListings = listOf(item("drill", ownerUid = "lender"))
    val viewModel = loadedViewModel()

    viewModel.selectMarker("mine")

    assertNull(viewModel.uiState.value.selectedMarkerId)
  }

  @Test
  fun clearSelection_closesThePreview() {
    listings.allListings = listOf(item("drill", ownerUid = "lender"))
    val viewModel = loadedViewModel()
    viewModel.selectMarker("drill")

    viewModel.clearSelection()

    assertNull(viewModel.uiState.value.selectedMarker)
  }

  @Test
  fun reload_withoutTheSelectedListing_closesThePreview_forGood() {
    listings.allListings = listOf(item("drill", ownerUid = "lender"))
    val viewModel = loadedViewModel()
    viewModel.selectMarker("drill")

    // Paused or deleted meanwhile.
    listings.allListings = emptyList()
    viewModel.loadListings()
    testDispatcher.scheduler.advanceUntilIdle()
    assertNull(viewModel.uiState.value.selectedMarkerId)

    // Back later: the preview doesn't reopen by itself.
    listings.allListings = listOf(item("drill", ownerUid = "lender"))
    viewModel.loadListings()
    testDispatcher.scheduler.advanceUntilIdle()
    assertNull(viewModel.uiState.value.selectedMarker)
  }

  @Test
  fun reload_keepingTheSelectedListing_keepsThePreview() {
    listings.allListings = listOf(item("drill", ownerUid = "lender"))
    val viewModel = loadedViewModel()
    viewModel.selectMarker("drill")

    viewModel.loadListings()
    testDispatcher.scheduler.advanceUntilIdle()

    assertEquals("drill", viewModel.uiState.value.selectedMarker?.id)
  }

  // ---- Blocked users' listings (#37) ----

  @Test
  fun listingsOfUsersIBlocked_areLeftOut_andComeBackOnceUnblocked() {
    listings.allListings = listOf(item("drill", "lender"), item("hammer", "blocked"))
    val blocked = MutableStateFlow(setOf("blocked"))
    val viewModel = MapViewModel(listings, "renter", centre, blocked)
    testDispatcher.scheduler.advanceUntilIdle()

    assertEquals(listOf("drill"), viewModel.uiState.value.markers.map { it.id })

    blocked.value = emptySet()
    testDispatcher.scheduler.advanceUntilIdle()

    assertEquals(listOf("drill", "hammer"), viewModel.uiState.value.markers.map { it.id })
  }

  @Test
  fun blockingTheOwnerOfThePreviewedListing_closesThePreview() {
    listings.allListings = listOf(item("drill", "lender"))
    val blocked = MutableStateFlow(emptySet<String>())
    val viewModel = MapViewModel(listings, "renter", centre, blocked)
    testDispatcher.scheduler.advanceUntilIdle()
    viewModel.selectMarker("drill")

    blocked.value = setOf("lender")
    testDispatcher.scheduler.advanceUntilIdle()

    assertNull(viewModel.uiState.value.selectedMarker)
  }
}
