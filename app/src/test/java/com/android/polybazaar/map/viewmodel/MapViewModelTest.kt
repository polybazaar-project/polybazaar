// Co-authored-by: Claude Code (Claude Opus 5.5)
package com.android.polybazaar.map.viewmodel

import androidx.lifecycle.ViewModelStore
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
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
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

  // ---- Reload when back online (#690) ----

  private val isOnline = MutableStateFlow(true)

  /** A map whose first load has answered, following [isOnline]. */
  private fun TestScope.loadedMap(): MapViewModel {
    val viewModel = MapViewModel(listings, "renter", centre, isOnline = isOnline)
    advanceUntilIdle()
    return viewModel
  }

  /** Follows the connection as the Map destination does while it is shown, until cancelled. */
  private fun TestScope.whileShown(viewModel: MapViewModel) =
      backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
        viewModel.reloadWhenBackOnline()
      }

  private fun MapViewModel.markerIds() = uiState.value.markers.map { it.id }

  @Test
  fun backOnline_showsTheListingsChangedWhileTheResumeReloadAnsweredFromTheCache() = runTest {
    val tent = item("tent", ownerUid = "lender")
    listings.allListings = listOf(item("drill", ownerUid = "lender"), tent, item("saw", "lender"))
    isOnline.value = false
    val viewModel = loadedMap()
    whileShown(viewModel)

    // Back to the map offline: the resume reload answers with what the cache still has.
    viewModel.loadListings()
    advanceUntilIdle()
    assertEquals(listOf("drill", "tent", "saw"), viewModel.markerIds())
    // Meanwhile on the server: the tent paused, the saw deleted, a lamp published.
    listings.allListings =
        listOf(
            item("drill", ownerUid = "lender"),
            tent.copy(isPaused = true),
            item("lamp", "lender"),
        )

    isOnline.value = true
    advanceUntilIdle()

    assertEquals(3, listings.getAllListingsCalls)
    assertEquals(listOf("drill", "lamp"), viewModel.markerIds())
    assertFalse(viewModel.uiState.value.isLoading)
    assertNull(viewModel.uiState.value.error)
  }

  @Test
  fun goingOffline_doesNotReload_andKeepsTheMarkersShown() = runTest {
    listings.allListings = listOf(item("drill", ownerUid = "lender"))
    val viewModel = loadedMap()
    whileShown(viewModel)

    isOnline.value = false
    advanceUntilIdle()

    assertEquals(1, listings.getAllListingsCalls)
    assertEquals(listOf("drill"), viewModel.markerIds())
    assertNull(viewModel.uiState.value.error)
  }

  @Test
  fun backOnlineDuringALoad_runsOneMoreLoadAfterIt_whoseAnswerIsShown() = runTest {
    listings.allListings = listOf(item("drill", ownerUid = "lender"))
    isOnline.value = false
    val viewModel = loadedMap()
    whileShown(viewModel)
    val gate = CompletableDeferred<Unit>()
    listings.gate = gate
    viewModel.loadListings()
    runCurrent()
    // Changed after the running load read it: only the queued load sees it.
    listings.allListings = listOf(item("drill", ownerUid = "lender"), item("lamp", "lender"))

    isOnline.value = true
    runCurrent()
    assertEquals(2, listings.getAllListingsCalls)
    assertTrue(viewModel.uiState.value.isLoading)

    gate.complete(Unit)
    advanceUntilIdle()

    assertEquals(3, listings.getAllListingsCalls)
    assertEquals(listOf("drill", "lamp"), viewModel.markerIds())
    assertFalse(viewModel.uiState.value.isLoading)
  }

  @Test
  fun severalReconnectsDuringALoad_queueASingleLoad_andTheNextReconnectReloadsAgain() = runTest {
    isOnline.value = false
    val viewModel = loadedMap()
    whileShown(viewModel)
    val gate = CompletableDeferred<Unit>()
    listings.gate = gate
    viewModel.loadListings()
    runCurrent()

    repeat(3) {
      isOnline.value = true
      isOnline.value = false
    }
    gate.complete(Unit)
    advanceUntilIdle()
    assertEquals(3, listings.getAllListingsCalls)

    isOnline.value = true
    advanceUntilIdle()
    assertEquals(4, listings.getAllListingsCalls)
  }

  @Test
  fun backOnline_whenTheReloadFails_keepsTheMarkersAndShowsTheError() = runTest {
    listings.allListings = listOf(item("drill", ownerUid = "lender"))
    isOnline.value = false
    val viewModel = loadedMap()
    whileShown(viewModel)
    // The server still can't be reached.
    listings.failure = UnknownHostException("firestore.googleapis.com")

    isOnline.value = true
    advanceUntilIdle()

    assertEquals(2, listings.getAllListingsCalls)
    assertEquals(AppError.NETWORK, viewModel.uiState.value.error)
    assertEquals(listOf("drill"), viewModel.markerIds())
    assertFalse(viewModel.uiState.value.isLoading)
  }

  @Test
  fun backOnline_onceTheMapIsNoLongerShown_doesNotReload() = runTest {
    val viewModel = loadedMap()
    val shown = whileShown(viewModel)

    shown.cancel()
    isOnline.value = false
    isOnline.value = true
    advanceUntilIdle()

    assertEquals(1, listings.getAllListingsCalls)
  }

  @Test
  fun backOnline_withoutTheSelectedListing_closesThePreview() = runTest {
    listings.allListings = listOf(item("drill", ownerUid = "lender"), item("tent", "lender"))
    isOnline.value = false
    val viewModel = loadedMap()
    whileShown(viewModel)
    viewModel.selectMarker("tent")
    assertEquals("tent", viewModel.uiState.value.selectedMarker?.id)

    // Paused while the renter was offline.
    listings.allListings = listOf(item("drill", ownerUid = "lender"))
    isOnline.value = true
    advanceUntilIdle()

    assertEquals(listOf("drill"), viewModel.markerIds())
    assertNull(viewModel.uiState.value.selectedMarker)
  }

  @Test
  fun aLoadQueuedByAReconnect_doesNotRunOnceTheViewModelIsCleared() = runTest {
    isOnline.value = false
    val viewModel = loadedMap()
    val store = ViewModelStore()
    store.put("map", viewModel)
    whileShown(viewModel)
    val gate = CompletableDeferred<Unit>()
    listings.gate = gate
    viewModel.loadListings()
    runCurrent()
    isOnline.value = true

    store.clear()
    gate.complete(Unit)
    advanceUntilIdle()

    assertEquals(2, listings.getAllListingsCalls)
    assertFalse(viewModel.uiState.value.isLoading)
  }

  // ---- The preview's photo ----

  private fun withPhoto(id: String) =
      item(id, ownerUid = "lender").copy(imagePaths = listOf("listings/$id/0"))

  @Test
  fun selectMarker_downloadsItsPhoto_forThePreview() {
    listings.allListings = listOf(withPhoto("drill"))
    listings.images["listings/drill/0"] = byteArrayOf(1, 2)
    val viewModel = loadedViewModel()
    // Nothing is downloaded before a marker is tapped.
    assertTrue(listings.loadedImagePaths.isEmpty())

    viewModel.selectMarker("drill")
    testDispatcher.scheduler.advanceUntilIdle()

    assertTrue(byteArrayOf(1, 2).contentEquals(viewModel.uiState.value.selectedPhoto))
  }

  @Test
  fun selectMarker_again_doesNotDownloadThePhotoTwice() {
    listings.allListings = listOf(withPhoto("drill"), withPhoto("tent"))
    val viewModel = loadedViewModel()

    viewModel.selectMarker("drill")
    testDispatcher.scheduler.advanceUntilIdle()
    viewModel.selectMarker("tent")
    testDispatcher.scheduler.advanceUntilIdle()
    viewModel.clearSelection()
    viewModel.selectMarker("drill")
    testDispatcher.scheduler.advanceUntilIdle()

    assertEquals(listOf("listings/drill/0", "listings/tent/0"), listings.loadedImagePaths)
    assertTrue(viewModel.uiState.value.selectedPhoto != null)
  }

  @Test
  fun selectMarker_twiceWhileDownloading_downloadsOnce() {
    listings.allListings = listOf(withPhoto("drill"))
    val viewModel = loadedViewModel()
    val gate = CompletableDeferred<Unit>()
    listings.imageGate = gate

    viewModel.selectMarker("drill")
    testDispatcher.scheduler.runCurrent()
    viewModel.selectMarker("drill")
    gate.complete(Unit)
    testDispatcher.scheduler.advanceUntilIdle()

    assertEquals(listOf("listings/drill/0"), listings.loadedImagePaths)
  }

  @Test
  fun listingWithoutAPhoto_downloadsNothing() {
    listings.allListings = listOf(item("drill", ownerUid = "lender"))
    val viewModel = loadedViewModel()

    viewModel.selectMarker("drill")
    testDispatcher.scheduler.advanceUntilIdle()

    assertTrue(listings.loadedImagePaths.isEmpty())
    assertNull(viewModel.uiState.value.selectedPhoto)
  }

  @Test
  fun failedPhotoDownload_isNoError_andTheNextTapTriesAgain() {
    listings.allListings = listOf(withPhoto("drill"))
    val viewModel = loadedViewModel()
    listings.imageFailure = UnknownHostException("firebasestorage.googleapis.com")

    viewModel.selectMarker("drill")
    testDispatcher.scheduler.advanceUntilIdle()
    assertNull(viewModel.uiState.value.selectedPhoto)
    assertNull(viewModel.uiState.value.error)

    listings.imageFailure = null
    viewModel.selectMarker("drill")
    testDispatcher.scheduler.advanceUntilIdle()

    assertEquals(2, listings.loadedImagePaths.size)
    assertTrue(viewModel.uiState.value.selectedPhoto != null)
  }

  @Test
  fun selectedPhoto_isTheSelectedListings_notThePreviousOnes() {
    listings.allListings = listOf(withPhoto("drill"), withPhoto("tent"))
    listings.images["listings/drill/0"] = byteArrayOf(1)
    val viewModel = loadedViewModel()
    viewModel.selectMarker("drill")
    testDispatcher.scheduler.advanceUntilIdle()
    val gate = CompletableDeferred<Unit>()
    listings.imageGate = gate

    viewModel.selectMarker("tent")
    testDispatcher.scheduler.runCurrent()

    // The tent's photo is still downloading: the placeholder shows, not the drill's photo.
    assertNull(viewModel.uiState.value.selectedPhoto)
    gate.complete(Unit)
  }

  @Test
  fun afterAReload_theNextTapDownloadsThePhotoAgain_showingTheOldOneMeanwhile() {
    listings.allListings = listOf(withPhoto("drill"))
    listings.images["listings/drill/0"] = byteArrayOf(1)
    val viewModel = loadedViewModel()
    viewModel.selectMarker("drill")
    testDispatcher.scheduler.advanceUntilIdle()

    // The owner put a new photo at the same path; the tab coming back reloads the listings.
    listings.images["listings/drill/0"] = byteArrayOf(2)
    viewModel.loadListings()
    testDispatcher.scheduler.advanceUntilIdle()
    val gate = CompletableDeferred<Unit>()
    listings.imageGate = gate
    viewModel.selectMarker("drill")
    testDispatcher.scheduler.runCurrent()
    assertTrue(byteArrayOf(1).contentEquals(viewModel.uiState.value.selectedPhoto))

    gate.complete(Unit)
    testDispatcher.scheduler.advanceUntilIdle()

    assertTrue(byteArrayOf(2).contentEquals(viewModel.uiState.value.selectedPhoto))
    assertEquals(2, listings.loadedImagePaths.size)
  }

  @Test
  fun downloadStartedBeforeAReload_isShown_butTheNextTapDownloadsAgain() {
    listings.allListings = listOf(withPhoto("drill"))
    listings.images["listings/drill/0"] = byteArrayOf(1)
    val viewModel = loadedViewModel()
    val gate = CompletableDeferred<Unit>()
    listings.imageGate = gate
    viewModel.selectMarker("drill")
    testDispatcher.scheduler.runCurrent()

    // A reload finishes while the photo downloads, so the download may hold the replaced photo.
    viewModel.loadListings()
    testDispatcher.scheduler.advanceUntilIdle()
    gate.complete(Unit)
    testDispatcher.scheduler.advanceUntilIdle()
    assertTrue(byteArrayOf(1).contentEquals(viewModel.uiState.value.selectedPhoto))

    listings.imageGate = null
    listings.images["listings/drill/0"] = byteArrayOf(2)
    viewModel.selectMarker("drill")
    testDispatcher.scheduler.advanceUntilIdle()

    assertTrue(byteArrayOf(2).contentEquals(viewModel.uiState.value.selectedPhoto))
    assertEquals(2, listings.loadedImagePaths.size)
  }

  @Test
  fun reload_dropsThePhotosOfListingsNoLongerOnTheMap() {
    listings.allListings = listOf(withPhoto("drill"), withPhoto("tent"))
    val viewModel = loadedViewModel()
    viewModel.selectMarker("drill")
    testDispatcher.scheduler.advanceUntilIdle()
    viewModel.selectMarker("tent")
    testDispatcher.scheduler.advanceUntilIdle()

    listings.allListings = listOf(withPhoto("tent"))
    viewModel.loadListings()
    testDispatcher.scheduler.advanceUntilIdle()

    assertEquals(setOf("listings/tent/0"), viewModel.uiState.value.photos.keys)
  }

  @Test
  fun photoArrivingAfterItsListingLeftTheMap_isDropped() {
    listings.allListings = listOf(withPhoto("drill"))
    val viewModel = loadedViewModel()
    val gate = CompletableDeferred<Unit>()
    listings.imageGate = gate
    viewModel.selectMarker("drill")
    testDispatcher.scheduler.runCurrent()

    listings.allListings = emptyList()
    viewModel.loadListings()
    testDispatcher.scheduler.advanceUntilIdle()
    gate.complete(Unit)
    testDispatcher.scheduler.advanceUntilIdle()

    assertTrue(viewModel.uiState.value.photos.isEmpty())
  }

  @Test
  fun unblockingTheOwner_thenTapping_downloadsThePhotoAgain() {
    listings.allListings = listOf(withPhoto("drill"))
    listings.images["listings/drill/0"] = byteArrayOf(1)
    val blocked = MutableStateFlow(emptySet<String>())
    val viewModel = MapViewModel(listings, "renter", centre, blocked)
    testDispatcher.scheduler.advanceUntilIdle()
    viewModel.selectMarker("drill")
    testDispatcher.scheduler.advanceUntilIdle()

    // Blocking hides the listing and drops its photo; unblocking shows it again, with no reload.
    blocked.value = setOf("lender")
    testDispatcher.scheduler.advanceUntilIdle()
    blocked.value = emptySet()
    testDispatcher.scheduler.advanceUntilIdle()
    viewModel.selectMarker("drill")
    testDispatcher.scheduler.advanceUntilIdle()

    assertTrue(byteArrayOf(1).contentEquals(viewModel.uiState.value.selectedPhoto))
    assertEquals(2, listings.loadedImagePaths.size)
  }

  @Test
  fun photoDroppedWhileDownloading_isDownloadedOnTheNextTap() {
    listings.allListings = listOf(withPhoto("drill"))
    listings.images["listings/drill/0"] = byteArrayOf(1)
    val blocked = MutableStateFlow(emptySet<String>())
    val viewModel = MapViewModel(listings, "renter", centre, blocked)
    testDispatcher.scheduler.advanceUntilIdle()
    val gate = CompletableDeferred<Unit>()
    listings.imageGate = gate
    viewModel.selectMarker("drill")
    testDispatcher.scheduler.runCurrent()

    // The owner is blocked while the photo downloads, so it arrives with no marker and is dropped.
    blocked.value = setOf("lender")
    testDispatcher.scheduler.advanceUntilIdle()
    gate.complete(Unit)
    testDispatcher.scheduler.advanceUntilIdle()
    listings.imageGate = null
    blocked.value = emptySet()
    testDispatcher.scheduler.advanceUntilIdle()
    viewModel.selectMarker("drill")
    testDispatcher.scheduler.advanceUntilIdle()

    assertTrue(byteArrayOf(1).contentEquals(viewModel.uiState.value.selectedPhoto))
  }
}
