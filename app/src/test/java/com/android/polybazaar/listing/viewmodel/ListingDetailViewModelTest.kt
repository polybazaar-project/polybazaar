// Co-authored-by: Claude Code (Claude Opus 5.5)
package com.android.polybazaar.listing.viewmodel

import android.net.Uri
import com.android.polybazaar.auth.model.AuthRepository
import com.android.polybazaar.auth.model.User
import com.android.polybazaar.booking.model.Booking
import com.android.polybazaar.booking.model.BookingStatus
import com.android.polybazaar.booking.model.FakeBookingRepository
import com.android.polybazaar.connectivity.model.FakeConnectivityRepository
import com.android.polybazaar.error.model.AppError
import com.android.polybazaar.listing.model.FakeListingRepository
import com.android.polybazaar.listing.model.FakePendingListingQueue
import com.android.polybazaar.listing.model.ItemListing
import com.android.polybazaar.listing.model.ListingCategory
import com.android.polybazaar.listing.model.ListingPendingDetails
import com.android.polybazaar.listing.model.PendingListingChange
import com.android.polybazaar.profile.model.ProfileRepository
import com.google.firebase.firestore.FirebaseFirestoreException
import java.io.IOException
import java.net.UnknownHostException
import java.time.LocalDate
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.runBlocking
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
class ListingDetailViewModelTest {

  private val testDispatcher = StandardTestDispatcher()

  private val lender = User(uid = "lender", email = "lender@epfl.ch", username = "Lena")
  private val photoBytes = byteArrayOf(1, 2, 3)

  private val listing =
      ItemListing(
          ListingCategory.ITEM_TOOLS,
          8.0,
          "Bosch drill set",
          "With bits",
          120.0,
          listingId = "drill",
          ownerUid = lender.uid,
      )

  private val verifiedViewer =
      User(uid = "viewer", email = "viewer@epfl.ch", username = "Vic", isEmailVerified = true)

  private val listings = FakeListingRepository(allListings = listOf(listing))
  private val profiles = FakeProfileRepository(mapOf(lender.uid to lender))
  private val auth = FakeAuthRepository(verifiedViewer)
  private val pendingQueue = FakePendingListingQueue(ownerUid = lender.uid)
  private val connectivity = FakeConnectivityRepository()

  @Before
  fun setUp() {
    Dispatchers.setMain(testDispatcher)
  }

  @After
  fun tearDown() {
    Dispatchers.resetMain()
  }

  /** Creates the ViewModel and runs its first load to the end. */
  private fun loadedViewModel(listingId: String = listing.listingId!!): ListingDetailViewModel {
    val viewModel =
        ListingDetailViewModel(listingId, listings, profiles, auth, pendingQueue, connectivity)
    testDispatcher.scheduler.advanceUntilIdle()
    return viewModel
  }

  @Test
  fun init_loadsTheListingAndItsLender() {
    val state = loadedViewModel().uiState.value

    assertEquals(listing, state.listing)
    assertEquals(lender, state.lender)
    assertFalse(state.isLoading)
    assertNull(state.error)
    assertNull(state.lenderError)
    assertEquals(listOf(lender.uid), profiles.observedUids)
  }

  @Test
  fun init_exposesEmptyPendingDetails() {
    assertEquals(ListingPendingDetails(), loadedViewModel().uiState.value.pendingDetails)
  }

  @Test
  fun loadListing_isLoadingOnlyWhileTheRepositoryAnswers() {
    val gate = CompletableDeferred<Unit>()
    listings.gate = gate

    val viewModel =
        ListingDetailViewModel("drill", listings, profiles, auth, pendingQueue, connectivity)
    testDispatcher.scheduler.runCurrent()
    assertTrue(viewModel.uiState.value.isLoading)
    assertNull(viewModel.uiState.value.listing)

    gate.complete(Unit)
    testDispatcher.scheduler.advanceUntilIdle()
    assertFalse(viewModel.uiState.value.isLoading)
    assertEquals(listing, viewModel.uiState.value.listing)
  }

  @Test
  fun verifiedViewer_onSomeoneElsesListing_canContactTheLender() {
    assertTrue(loadedViewModel().uiState.value.canContactLender)
  }

  @Test
  fun unverifiedViewer_cannotContactTheLender() {
    auth.currentUser = verifiedViewer.copy(isEmailVerified = false)

    assertFalse(loadedViewModel().uiState.value.canContactLender)
  }

  @Test
  fun owner_cannotContactThemselves() {
    auth.currentUser = lender.copy(isEmailVerified = true)

    assertFalse(loadedViewModel().uiState.value.canContactLender)
  }

  @Test
  fun owner_isTheOwner() {
    auth.currentUser = lender.copy(isEmailVerified = true)

    assertTrue(loadedViewModel().uiState.value.isOwner)
  }

  @Test
  fun someoneElse_isNotTheOwner() {
    assertFalse(loadedViewModel().uiState.value.isOwner)
  }

  @Test
  fun unknownViewer_isNotTheOwner() {
    auth.currentUser = null

    assertFalse(loadedViewModel().uiState.value.isOwner)
  }

  // The renter's own requests and bookings (#401)

  private val ownToday = LocalDate.of(2026, 11, 18)

  private fun own(id: String, day: Int, status: BookingStatus, listingId: String = "drill") =
      Booking(
          listingId = listingId,
          renterUid = verifiedViewer.uid,
          lenderUid = lender.uid,
          days = setOf(LocalDate.of(2026, 11, day)),
          status = status,
          id = id,
      )

  private fun withBookings(bookings: FakeBookingRepository): ListingDetailViewModel =
      ListingDetailViewModel(
              listing.listingId!!,
              listings,
              profiles,
              auth,
              pendingQueue,
              connectivity,
              bookings,
              ownToday,
          )
          .also { testDispatcher.scheduler.advanceUntilIdle() }

  @Test
  fun aRenter_seesTheirWaitingAndConfirmedBookingsToCome_earliestFirst() {
    val bookings =
        FakeBookingRepository().apply {
          renterBookings =
              listOf(
                  own("confirmed", 25, BookingStatus.CONFIRMED),
                  own("waiting", 20, BookingStatus.REQUESTED),
                  own("past", 10, BookingStatus.CONFIRMED),
                  own("declined", 22, BookingStatus.DECLINED),
                  own("cancelled", 23, BookingStatus.CANCELLED),
                  own("elsewhere", 21, BookingStatus.REQUESTED, listingId = "other"),
              )
        }

    val state = withBookings(bookings).uiState.value

    assertEquals(listOf("waiting", "confirmed"), state.ownBookings.map { it.id })
  }

  @Test
  fun theOwner_hasNoOwnBookingsRead() {
    auth.currentUser = lender.copy(isEmailVerified = true)
    val bookings =
        FakeBookingRepository().apply {
          renterBookings = listOf(own("waiting", 20, BookingStatus.REQUESTED))
        }

    val state = withBookings(bookings).uiState.value

    assertTrue(state.ownBookings.isEmpty())
    assertEquals(0, bookings.loadCount)
  }

  @Test
  fun ownBookingsThatCannotBeRead_leaveTheListingShown() {
    val bookings = FakeBookingRepository().apply { loadFailure = IllegalStateException("offline") }

    val state = withBookings(bookings).uiState.value

    assertEquals(listing, state.listing)
    assertNull(state.error)
    assertTrue(state.ownBookings.isEmpty())
  }

  /** The listing's detail as its owner sees it, loaded. */
  private fun ownerViewModel(): ListingDetailViewModel {
    auth.currentUser = lender.copy(isEmailVerified = true)
    return loadedViewModel()
  }

  @Test
  fun owner_pausesTheListing() {
    val viewModel = ownerViewModel()

    viewModel.setPaused(true)
    testDispatcher.scheduler.advanceUntilIdle()

    val state = viewModel.uiState.value
    assertEquals(listOf(listing.listingId!! to true), listings.pauseCalls)
    assertEquals(true, state.listing?.isPaused)
    assertFalse(state.isUpdating)
    assertNull(state.ownerActionError)
  }

  @Test
  fun owner_resumesAPausedListing() {
    listings.allListings = listOf(listing.copy(isPaused = true))
    val viewModel = ownerViewModel()

    viewModel.setPaused(false)
    testDispatcher.scheduler.advanceUntilIdle()

    assertEquals(listOf(listing.listingId!! to false), listings.pauseCalls)
    assertEquals(false, viewModel.uiState.value.listing?.isPaused)
  }

  @Test
  fun pause_isUpdatingWhileSaved_andASecondTapIsIgnored() {
    val viewModel = ownerViewModel()
    val gate = CompletableDeferred<Unit>()
    listings.gate = gate

    viewModel.setPaused(true)
    viewModel.setPaused(false)
    testDispatcher.scheduler.runCurrent()
    assertTrue(viewModel.uiState.value.isUpdating)

    gate.complete(Unit)
    testDispatcher.scheduler.advanceUntilIdle()
    assertFalse(viewModel.uiState.value.isUpdating)
    assertEquals(listOf(listing.listingId!! to true), listings.pauseCalls)
  }

  @Test
  fun failedPause_keepsTheListingActive_andSaysWhy() {
    val viewModel = ownerViewModel()
    listings.failure = UnknownHostException("firestore.googleapis.com")

    viewModel.setPaused(true)
    testDispatcher.scheduler.advanceUntilIdle()

    val state = viewModel.uiState.value
    assertEquals(false, state.listing?.isPaused)
    assertEquals(AppError.NETWORK, state.ownerActionError)
    assertFalse(state.isUpdating)
  }

  @Test
  fun pause_afterAFailure_clearsTheError() {
    val viewModel = ownerViewModel()
    listings.failure = UnknownHostException("firestore.googleapis.com")
    viewModel.setPaused(true)
    testDispatcher.scheduler.advanceUntilIdle()

    listings.failure = null
    viewModel.setPaused(true)
    testDispatcher.scheduler.advanceUntilIdle()

    assertNull(viewModel.uiState.value.ownerActionError)
    assertEquals(true, viewModel.uiState.value.listing?.isPaused)
  }

  @Test
  fun someoneElse_cannotPauseTheListing() {
    val viewModel = loadedViewModel()

    viewModel.setPaused(true)
    testDispatcher.scheduler.advanceUntilIdle()

    assertTrue(listings.pauseCalls.isEmpty())
    assertFalse(viewModel.uiState.value.isUpdating)
  }

  @Test
  fun owner_deletesTheListing_andTheScreenIsToldToLeave() {
    val viewModel = ownerViewModel()

    viewModel.deleteListing()
    testDispatcher.scheduler.advanceUntilIdle()

    val state = viewModel.uiState.value
    assertEquals(listOf(listing.listingId!!), listings.deletedListingIds)
    assertTrue(state.isDeleted)
    assertFalse(state.isUpdating)
    assertNull(state.ownerActionError)
  }

  @Test
  fun failedDelete_keepsTheListingShown_andSaysWhy() {
    val viewModel = ownerViewModel()
    listings.failure = UnknownHostException("firestore.googleapis.com")

    viewModel.deleteListing()
    testDispatcher.scheduler.advanceUntilIdle()

    val state = viewModel.uiState.value
    assertFalse(state.isDeleted)
    assertEquals(listing, state.listing)
    assertEquals(AppError.NETWORK, state.ownerActionError)
  }

  @Test
  fun someoneElse_cannotDeleteTheListing() {
    val viewModel = loadedViewModel()

    viewModel.deleteListing()
    testDispatcher.scheduler.advanceUntilIdle()

    assertTrue(listings.deletedListingIds.isEmpty())
    assertFalse(viewModel.uiState.value.isDeleted)
  }

  @Test
  fun delete_whileAPauseIsSaved_isIgnored() {
    val viewModel = ownerViewModel()
    val gate = CompletableDeferred<Unit>()
    listings.gate = gate

    viewModel.setPaused(true)
    viewModel.deleteListing()
    gate.complete(Unit)
    testDispatcher.scheduler.advanceUntilIdle()

    assertTrue(listings.deletedListingIds.isEmpty())
    assertFalse(viewModel.uiState.value.isDeleted)
  }

  @Test
  fun ownerActions_whileAReloadIsRunning_areIgnored() {
    val viewModel = ownerViewModel()
    val gate = CompletableDeferred<Unit>()
    listings.gate = gate

    viewModel.loadListing()
    testDispatcher.scheduler.runCurrent()
    viewModel.setPaused(true)
    viewModel.deleteListing()
    gate.complete(Unit)
    testDispatcher.scheduler.advanceUntilIdle()

    assertTrue(listings.pauseCalls.isEmpty())
    assertTrue(listings.deletedListingIds.isEmpty())
    assertFalse(viewModel.uiState.value.isUpdating)
  }

  @Test
  fun reload_whileAPauseIsSaved_isIgnored_soThePauseStaysShown() {
    val viewModel = ownerViewModel()
    val readsBefore = listings.getListingCalls
    val gate = CompletableDeferred<Unit>()
    listings.gate = gate

    viewModel.setPaused(true)
    viewModel.loadListing()
    gate.complete(Unit)
    testDispatcher.scheduler.advanceUntilIdle()

    assertEquals(readsBefore, listings.getListingCalls)
    assertEquals(true, viewModel.uiState.value.listing?.isPaused)
    assertFalse(viewModel.uiState.value.isLoading)
  }

  @Test
  fun onDeletedHandled_resetsTheSignal() {
    val viewModel = ownerViewModel()
    viewModel.deleteListing()
    testDispatcher.scheduler.advanceUntilIdle()

    viewModel.onDeletedHandled()

    assertFalse(viewModel.uiState.value.isDeleted)
  }

  @Test
  fun afterADelete_ownerActionsAndReloadsAreIgnored_evenOnceHandled() {
    val viewModel = ownerViewModel()
    viewModel.deleteListing()
    testDispatcher.scheduler.advanceUntilIdle()
    viewModel.onDeletedHandled()
    val readsBefore = listings.getListingCalls

    viewModel.setPaused(true)
    viewModel.deleteListing()
    viewModel.loadListing()
    testDispatcher.scheduler.advanceUntilIdle()

    val state = viewModel.uiState.value
    assertTrue(listings.pauseCalls.isEmpty())
    assertEquals(listOf(listing.listingId!!), listings.deletedListingIds)
    assertEquals(readsBefore, listings.getListingCalls)
    assertNull(state.error)
    assertNull(state.ownerActionError)
  }

  @Test
  fun offlinePause_isQueued_shownAtOnce_andReloadedOnceSynced() {
    val viewModel = ownerViewModel()
    connectivity.isOnline.value = false

    viewModel.setPaused(true)
    testDispatcher.scheduler.advanceUntilIdle()

    val change = PendingListingChange(listing.listingId!!, lender.uid, paused = true)
    assertTrue(listings.pauseCalls.isEmpty())
    assertEquals(listOf(change), pendingQueue.changes.value)
    assertEquals(true, viewModel.uiState.value.listing?.isPaused)
    assertEquals(change, viewModel.uiState.value.pendingChange)

    // Saved by the sync: the listing is read again, as Firestore now has it.
    listings.allListings = listOf(listing.copy(isPaused = true, title = "Synced"))
    val readsBefore = listings.getListingCalls
    runBlocking { pendingQueue.removeChange(change) }
    testDispatcher.scheduler.advanceUntilIdle()

    assertEquals(readsBefore + 1, listings.getListingCalls)
    assertNull(viewModel.uiState.value.pendingChange)
    assertEquals("Synced", viewModel.uiState.value.listing?.title)
  }

  @Test
  fun offlinePause_thatCannotBeKept_leavesTheListing_andSaysWhy() {
    val viewModel = ownerViewModel()
    connectivity.isOnline.value = false
    pendingQueue.failure = IOException("Disk full")

    viewModel.setPaused(true)
    testDispatcher.scheduler.advanceUntilIdle()

    assertEquals(false, viewModel.uiState.value.listing?.isPaused)
    assertEquals(AppError.UNKNOWN, viewModel.uiState.value.ownerActionError)
  }

  @Test
  fun keptPause_isShownToTheOwnerOnly() {
    runBlocking { pendingQueue.enqueueChange(listing.listingId!!, paused = true) }

    assertEquals(false, loadedViewModel().uiState.value.listing?.isPaused)
    assertEquals(true, ownerViewModel().uiState.value.listing?.isPaused)
  }

  @Test
  fun keptEdit_isShownToTheOwnerOnly_withItsKeptPhotosAndPause() {
    val photo = Uri.parse("file:///change_photo_1.jpg")
    val edit =
        listing.copy(title = "Cordless drill", imagePaths = listOf("kept"), images = listOf(photo))
    runBlocking { pendingQueue.enqueueChange("drill", paused = true, edit = edit, base = listing) }

    assertEquals(listing, loadedViewModel().uiState.value.listing)
    val shown = listing.copy(title = "Cordless drill", imagePaths = listOf("kept"), isPaused = true)
    assertEquals(shown, ownerViewModel().uiState.value.listing)
  }

  @Test
  fun onlineResumeOrDelete_behindAKeptPause_isQueuedAfterIt() {
    runBlocking { pendingQueue.enqueueChange("drill", paused = true) }
    val viewModel = ownerViewModel()

    // Written now, the sync could save the kept pause after it and undo it.
    viewModel.setPaused(false)
    testDispatcher.scheduler.advanceUntilIdle()
    assertTrue(listings.pauseCalls.isEmpty())
    assertEquals(
        listOf(PendingListingChange("drill", lender.uid, paused = false)),
        pendingQueue.changes.value,
    )
    assertEquals(false, viewModel.uiState.value.listing?.isPaused)

    viewModel.deleteListing()
    testDispatcher.scheduler.advanceUntilIdle()
    assertTrue(listings.deletedListingIds.isEmpty())
    assertEquals(
        listOf(PendingListingChange("drill", lender.uid, isDeleted = true)),
        pendingQueue.changes.value,
    )
    assertTrue(viewModel.uiState.value.isDeleted)
    // Waiting for the sync, so the screen says so even online.
    assertTrue(viewModel.uiState.value.isDeletionQueued)
  }

  @Test
  fun offlineDelete_isQueued_andTheScreenLeavesSayingSo() {
    val viewModel = ownerViewModel()
    connectivity.isOnline.value = false

    viewModel.deleteListing()
    testDispatcher.scheduler.advanceUntilIdle()

    val state = viewModel.uiState.value
    assertTrue(listings.deletedListingIds.isEmpty())
    assertEquals(
        listOf(PendingListingChange(listing.listingId!!, lender.uid, isDeleted = true)),
        pendingQueue.changes.value,
    )
    assertTrue(state.isDeleted)
    assertTrue(state.isDeletionQueued)
  }

  @Test
  fun keptDelete_blocksTheOwnerActions() {
    runBlocking { pendingQueue.enqueueChange(listing.listingId!!, delete = true) }
    val viewModel = ownerViewModel()

    viewModel.setPaused(true)
    viewModel.deleteListing()
    testDispatcher.scheduler.advanceUntilIdle()

    assertTrue(listings.pauseCalls.isEmpty())
    assertTrue(listings.deletedListingIds.isEmpty())
    assertFalse(viewModel.uiState.value.isDeleted)
    assertEquals(true, viewModel.uiState.value.pendingChange?.isDeleted)
  }

  @Test
  fun cancelledPause_isNotShownAsAnError_andAllowsTheNextAction() {
    val viewModel = ownerViewModel()
    listings.failure = CancellationException("Screen closed")

    viewModel.setPaused(true)
    testDispatcher.scheduler.advanceUntilIdle()

    assertNull(viewModel.uiState.value.ownerActionError)
    assertFalse(viewModel.uiState.value.isUpdating)

    // isUpdating was cleared in the finally, so the next tap goes through.
    listings.failure = null
    viewModel.setPaused(true)
    testDispatcher.scheduler.advanceUntilIdle()

    assertEquals(listOf(listing.listingId!! to true), listings.pauseCalls)
    assertEquals(true, viewModel.uiState.value.listing?.isPaused)
  }

  @Test
  fun unknownViewer_cannotContactTheLender_butTheListingIsShownWithoutError() {
    auth.currentUser = null

    val state = loadedViewModel().uiState.value

    assertFalse(state.canContactLender)
    assertEquals(listing, state.listing)
    assertNull(state.error)
  }

  @Test
  fun listingWithoutOwner_observesNoLender_andCannotBeContacted() {
    listings.allListings = listOf(listing.copy(ownerUid = null))

    val state = loadedViewModel().uiState.value

    assertFalse(state.canContactLender)
    assertNull(state.lender)
    assertTrue(profiles.observedUids.isEmpty())
  }

  @Test
  fun missingListing_showsNotFound() {
    val state = loadedViewModel(listingId = "deleted").uiState.value

    assertNull(state.listing)
    assertEquals(AppError.NOT_FOUND, state.error)
    assertFalse(state.isLoading)
    assertTrue(profiles.observedUids.isEmpty())
  }

  @Test
  fun offlineFailure_showsANetworkError() {
    listings.failure = UnknownHostException("firestore.googleapis.com")

    val state = loadedViewModel().uiState.value

    assertEquals(AppError.NETWORK, state.error)
    assertFalse(state.isLoading)
  }

  @Test
  fun loadListing_afterAFailure_retriesAndClearsTheError() {
    listings.failure = UnknownHostException("firestore.googleapis.com")
    val viewModel = loadedViewModel()

    listings.failure = null
    viewModel.loadListing()
    testDispatcher.scheduler.advanceUntilIdle()

    assertEquals(listing, viewModel.uiState.value.listing)
    assertNull(viewModel.uiState.value.error)
    assertEquals(2, listings.getListingCalls)
  }

  @Test
  fun failedReload_keepsTheListingShown() {
    val viewModel = loadedViewModel()

    listings.failure = UnknownHostException("firestore.googleapis.com")
    viewModel.loadListing()
    testDispatcher.scheduler.advanceUntilIdle()

    assertEquals(listing, viewModel.uiState.value.listing)
    assertEquals(AppError.NETWORK, viewModel.uiState.value.error)
  }

  @Test
  fun reload_doesNotReadAKnownViewerAgain() {
    val viewModel = loadedViewModel()

    viewModel.loadListing()
    testDispatcher.scheduler.advanceUntilIdle()

    assertEquals(1, auth.getCurrentUserCalls)
  }

  @Test
  fun reload_whenTheViewerCanNoLongerBeRead_keepsTheActionsEnabled() {
    val viewModel = loadedViewModel()

    // Offline: the listing comes from the cache but the viewer read would fail.
    auth.currentUser = null
    viewModel.loadListing()
    testDispatcher.scheduler.advanceUntilIdle()

    assertTrue(viewModel.uiState.value.canContactLender)
  }

  @Test
  fun reload_afterAFailedViewerRead_readsTheViewerAgain() {
    auth.currentUser = null
    val viewModel = loadedViewModel()
    assertFalse(viewModel.uiState.value.canContactLender)

    auth.currentUser = verifiedViewer
    viewModel.loadListing()
    testDispatcher.scheduler.advanceUntilIdle()

    assertTrue(viewModel.uiState.value.canContactLender)
    assertEquals(2, auth.getCurrentUserCalls)
  }

  @Test
  fun loadListing_whileALoadIsRunning_isIgnored() {
    val gate = CompletableDeferred<Unit>()
    listings.gate = gate
    val viewModel =
        ListingDetailViewModel("drill", listings, profiles, auth, pendingQueue, connectivity)
    testDispatcher.scheduler.runCurrent()

    viewModel.loadListing()
    testDispatcher.scheduler.runCurrent()
    gate.complete(Unit)
    testDispatcher.scheduler.advanceUntilIdle()

    assertEquals(1, listings.getListingCalls)
  }

  @Test
  fun cancelledLoad_isNotShownAsAnError_andAllowsTheNextLoad() {
    listings.failure = CancellationException("Screen closed")
    val viewModel = loadedViewModel()

    assertNull(viewModel.uiState.value.error)
    assertFalse(viewModel.uiState.value.isLoading)

    listings.failure = null
    viewModel.loadListing()
    testDispatcher.scheduler.advanceUntilIdle()
    assertEquals(listing, viewModel.uiState.value.listing)
  }

  @Test
  fun lenderWithoutAnEmail_isShown_withoutError() {
    // Another user's public profile has no email; the lender still shows. The failure itself was in
    // FirebaseProfileRepository.toUser, guarded by FirebaseProfileRepositoryTest.
    val publicLender = lender.copy(email = "", photoPath = "users/lender/profile.jpg")
    profiles.profile(lender.uid).value = publicLender
    profiles.photos["users/lender/profile.jpg"] = photoBytes

    val state = loadedViewModel().uiState.value

    assertEquals(publicLender, state.lender)
    assertTrue(photoBytes.contentEquals(state.lenderPhoto))
    assertNull(state.lenderError)
    assertNull(state.error)
    assertEquals(listing, state.listing)
  }

  @Test
  fun lenderProfileChanges_areShown() {
    val viewModel = loadedViewModel()

    val newBio = lender.copy(bio = "Engineering student, drills and tools")
    profiles.profile(lender.uid).value = newBio
    testDispatcher.scheduler.advanceUntilIdle()

    assertEquals(newBio, viewModel.uiState.value.lender)
  }

  @Test
  fun deletedLenderProfile_clearsTheLender_withoutError() {
    val viewModel = loadedViewModel()
    assertEquals(lender, viewModel.uiState.value.lender)

    // observeProfile emits null once the profile document no longer exists.
    profiles.profile(lender.uid).value = null
    testDispatcher.scheduler.advanceUntilIdle()

    val state = viewModel.uiState.value
    assertNull(state.lender)
    assertNull(state.lenderError)
    assertEquals(listing, state.listing)
  }

  @Test
  fun lenderWithAPhoto_downloadsIt() {
    profiles.profile(lender.uid).value = lender.copy(photoPath = "users/lender/profile.jpg")
    profiles.photos["users/lender/profile.jpg"] = photoBytes

    val state = loadedViewModel().uiState.value

    assertTrue(photoBytes.contentEquals(state.lenderPhoto))
    assertEquals(listOf("users/lender/profile.jpg"), profiles.loadedPhotoPaths)
  }

  @Test
  fun lenderWithoutAPhoto_downloadsNothing() {
    val state = loadedViewModel().uiState.value

    assertNull(state.lenderPhoto)
    assertTrue(profiles.loadedPhotoPaths.isEmpty())
  }

  @Test
  fun lenderPhotoFailure_keepsTheDefaultPhoto_withoutError() {
    profiles.profile(lender.uid).value = lender.copy(photoPath = "users/lender/profile.jpg")
    profiles.photoFailure = UnknownHostException("offline")

    val state = loadedViewModel().uiState.value

    assertNull(state.lenderPhoto)
    assertNull(state.lenderError)
    assertEquals("Lena", state.lender?.username)
  }

  @Test
  fun lenderProfileUpdate_withTheSamePhoto_doesNotDownloadItAgain() {
    profiles.profile(lender.uid).value = lender.copy(photoPath = "users/lender/profile.jpg")
    profiles.photos["users/lender/profile.jpg"] = photoBytes
    val viewModel = loadedViewModel()

    profiles.profile(lender.uid).value =
        lender.copy(photoPath = "users/lender/profile.jpg", bio = "New bio")
    testDispatcher.scheduler.advanceUntilIdle()

    assertEquals("New bio", viewModel.uiState.value.lender?.bio)
    assertEquals(1, profiles.loadedPhotoPaths.size)
  }

  @Test
  fun lenderRemovesTheirPhoto_goesBackToTheDefault() {
    profiles.profile(lender.uid).value = lender.copy(photoPath = "users/lender/profile.jpg")
    profiles.photos["users/lender/profile.jpg"] = photoBytes
    val viewModel = loadedViewModel()

    profiles.profile(lender.uid).value = lender.copy(photoPath = null)
    testDispatcher.scheduler.advanceUntilIdle()

    assertNull(viewModel.uiState.value.lenderPhoto)
  }

  @Test
  fun lenderFailure_showsALenderError_andKeepsTheListing() {
    profiles.failure =
        FirebaseFirestoreException("Denied", FirebaseFirestoreException.Code.PERMISSION_DENIED)

    val state = loadedViewModel().uiState.value

    assertEquals(listing, state.listing)
    assertNull(state.lender)
    assertNull(state.error)
    assertEquals(AppError.PERMISSION_DENIED, state.lenderError)
  }

  @Test
  fun reload_keepsTheRunningLenderObservation() {
    val viewModel = loadedViewModel()

    viewModel.loadListing()
    testDispatcher.scheduler.advanceUntilIdle()

    assertEquals(listOf(lender.uid), profiles.observedUids)
  }

  @Test
  fun reload_afterALenderFailure_observesTheLenderAgain() {
    profiles.failure = UnknownHostException("firestore.googleapis.com")
    val viewModel = loadedViewModel()

    profiles.failure = null
    viewModel.loadListing()
    testDispatcher.scheduler.advanceUntilIdle()

    assertEquals(lender, viewModel.uiState.value.lender)
    assertNull(viewModel.uiState.value.lenderError)
    assertEquals(2, profiles.observedUids.size)
  }

  /** The listing with two photos, stored at [photoA] and [photoB]. */
  private val photoA = "listings/lender/drill/images/0"
  private val photoB = "listings/lender/drill/images/1"
  private val withPhotos = listing.copy(imagePaths = listOf(photoA, photoB))

  @Test
  fun listingWithPhotos_downloadsEachOnce() {
    listings.allListings = listOf(withPhotos)
    listings.images[photoA] = byteArrayOf(1)
    listings.images[photoB] = byteArrayOf(2)

    val photos = loadedViewModel().uiState.value.listingPhotos

    assertEquals(setOf(photoA, photoB), photos.keys)
    assertTrue(photos.getValue(photoA).contentEquals(byteArrayOf(1)))
    assertEquals(listOf(photoA, photoB), listings.loadedImagePaths)
  }

  @Test
  fun listingWithoutPhotos_downloadsNothing() {
    assertTrue(loadedViewModel().uiState.value.listingPhotos.isEmpty())
    assertTrue(listings.loadedImagePaths.isEmpty())
  }

  @Test
  fun photosStillDownloading_doNotHoldBackTheListing() {
    listings.allListings = listOf(withPhotos)
    listings.imageGate = CompletableDeferred()

    val state = loadedViewModel().uiState.value

    assertEquals(withPhotos, state.listing)
    assertFalse(state.isLoading)
    assertTrue(state.listingPhotos.isEmpty())
  }

  @Test
  fun failedPhoto_staysMissing_withoutError() {
    listings.allListings = listOf(withPhotos)
    listings.imageFailure = UnknownHostException("firebasestorage.googleapis.com")

    val state = loadedViewModel().uiState.value

    assertTrue(state.listingPhotos.isEmpty())
    assertNull(state.error)
    assertEquals(withPhotos, state.listing)
  }

  @Test
  fun reload_afterAFailure_downloadsTheMissingPhotos() {
    listings.allListings = listOf(withPhotos)
    listings.imageFailure = UnknownHostException("firebasestorage.googleapis.com")
    val viewModel = loadedViewModel()

    listings.imageFailure = null
    viewModel.loadListing()
    testDispatcher.scheduler.advanceUntilIdle()

    assertEquals(setOf(photoA, photoB), viewModel.uiState.value.listingPhotos.keys)
  }

  @Test
  fun reload_showsAPhotoReplacedAtTheSamePath() {
    // An edit that replaces a photo can store the new one at the same path (a reused slot).
    listings.allListings = listOf(withPhotos)
    listings.images[photoA] = byteArrayOf(1)
    val viewModel = loadedViewModel()

    listings.images[photoA] = byteArrayOf(9)
    viewModel.loadListing()
    testDispatcher.scheduler.advanceUntilIdle()

    assertTrue(viewModel.uiState.value.listingPhotos.getValue(photoA).contentEquals(byteArrayOf(9)))
  }

  @Test
  fun reload_keepsThePhotoShownUntilItsNewDownloadArrives() {
    listings.allListings = listOf(withPhotos)
    listings.images[photoA] = byteArrayOf(1)
    val viewModel = loadedViewModel()

    listings.imageGate = CompletableDeferred()
    viewModel.loadListing()
    testDispatcher.scheduler.advanceUntilIdle()

    assertTrue(viewModel.uiState.value.listingPhotos.getValue(photoA).contentEquals(byteArrayOf(1)))
  }

  @Test
  fun cancelledPhotoDownload_isNotAnError_andTheNextReloadTriesAgain() {
    listings.allListings = listOf(withPhotos)
    listings.imageFailure = CancellationException("Screen closed")
    val viewModel = loadedViewModel()

    assertNull(viewModel.uiState.value.error)
    assertTrue(viewModel.uiState.value.listingPhotos.isEmpty())

    // The cancelled downloads are no longer marked as running, so a reload starts them again.
    listings.imageFailure = null
    viewModel.loadListing()
    testDispatcher.scheduler.advanceUntilIdle()

    assertEquals(setOf(photoA, photoB), viewModel.uiState.value.listingPhotos.keys)
  }

  @Test
  fun reload_whileAPhotoDownloads_doesNotDownloadItTwice() {
    listings.allListings = listOf(withPhotos)
    val gate = CompletableDeferred<Unit>()
    listings.imageGate = gate
    val viewModel = loadedViewModel()

    // The reload reads the listing while both photos are still downloading.
    viewModel.loadListing()
    gate.complete(Unit)
    testDispatcher.scheduler.advanceUntilIdle()

    assertEquals(listOf(photoA, photoB), listings.loadedImagePaths)
  }

  @Test
  fun reload_withoutAPhoto_dropsIt() {
    listings.allListings = listOf(withPhotos)
    val viewModel = loadedViewModel()

    listings.allListings = listOf(withPhotos.copy(imagePaths = listOf(photoB)))
    viewModel.loadListing()
    testDispatcher.scheduler.advanceUntilIdle()

    assertEquals(setOf(photoB), viewModel.uiState.value.listingPhotos.keys)
  }

  @Test
  fun photoArrivingAfterItWasRemoved_isNotShown() {
    listings.allListings = listOf(withPhotos)
    val gate = CompletableDeferred<Unit>()
    listings.imageGate = gate
    val viewModel = loadedViewModel()

    listings.allListings = listOf(withPhotos.copy(imagePaths = listOf(photoB)))
    viewModel.loadListing()
    testDispatcher.scheduler.advanceUntilIdle()
    gate.complete(Unit)
    testDispatcher.scheduler.advanceUntilIdle()

    assertEquals(setOf(photoB), viewModel.uiState.value.listingPhotos.keys)
  }

  /**
   * A [ProfileRepository] whose [observeProfile] emits from one [MutableStateFlow] per uid, or
   * fails with [failure] when it is set. [loadProfilePhoto] answers from [photos], or fails with
   * [photoFailure], and records each path in [loadedPhotoPaths].
   */
  private class FakeProfileRepository(initial: Map<String, User>) : ProfileRepository {
    private val flows = initial.mapValues { MutableStateFlow<User?>(it.value) }.toMutableMap()
    var failure: Exception? = null
    val observedUids = mutableListOf<String>()
    val photos = mutableMapOf<String, ByteArray>()
    var photoFailure: Exception? = null
    val loadedPhotoPaths = mutableListOf<String>()

    fun profile(uid: String): MutableStateFlow<User?> =
        flows.getOrPut(uid) { MutableStateFlow(null) }

    override fun observeProfile(uid: String): Flow<User?> {
      observedUids += uid
      val error = failure ?: return profile(uid)
      return flow { throw error }
    }

    override suspend fun uploadProfilePhoto(uid: String, photoUri: Uri): String = error("Not used")

    override suspend fun loadProfilePhoto(photoPath: String): ByteArray {
      loadedPhotoPaths += photoPath
      photoFailure?.let { throw it }
      return photos.getValue(photoPath)
    }

    override suspend fun removeProfilePhoto(uid: String) = error("Not used")

    override suspend fun updateProfile(uid: String, photoPath: String?, bio: String) =
        error("Not used")
  }

  /**
   * An [AuthRepository] whose [getCurrentUser] answers [currentUser], or throws when it is null,
   * and counts its calls in [getCurrentUserCalls].
   */
  private class FakeAuthRepository(var currentUser: User?) : AuthRepository {
    var getCurrentUserCalls = 0
      private set

    override suspend fun getCurrentUser(): User {
      getCurrentUserCalls++
      return currentUser ?: throw IllegalStateException("No user is currently logged in")
    }

    override suspend fun signIn(email: String, password: String): Result<User> = error("Not used")

    override suspend fun signUp(email: String, password: String, username: String): Result<User> =
        error("Not used")

    override suspend fun signOut() = error("Not used")

    override suspend fun sendVerificationEmail(): Result<Unit> = error("Not used")

    override suspend fun refreshUser(): Result<User> = error("Not used")

    override suspend fun sendPasswordResetEmail(email: String): Result<Unit> = error("Not used")

    override suspend fun confirmPasswordReset(code: String, newPassword: String): Result<Unit> =
        error("Not used")
  }
}
