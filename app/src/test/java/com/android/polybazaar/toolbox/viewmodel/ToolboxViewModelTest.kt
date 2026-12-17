// Co-authored-by: Claude Code (Claude Opus 5.5)
// Co-authored-by: Copilot GPT-5.6 Terra
package com.android.polybazaar.toolbox.viewmodel

import androidx.lifecycle.ViewModelStore
import com.android.polybazaar.booking.model.Booking
import com.android.polybazaar.booking.model.FakeBookingRepository
import com.android.polybazaar.error.model.AppError
import com.android.polybazaar.listing.model.FakeListingRepository
import com.android.polybazaar.listing.model.ItemListing
import com.android.polybazaar.listing.model.Listing
import com.android.polybazaar.listing.model.ListingCategory
import com.android.polybazaar.listing.model.ListingType
import com.android.polybazaar.listing.model.PendingListing
import com.android.polybazaar.listing.model.PendingListingChange
import com.android.polybazaar.listing.model.ServiceListing
import com.android.polybazaar.listing.model.withPaused
import com.android.polybazaar.toolbox.model.FakeToolboxSyncLog
import com.android.polybazaar.toolbox.model.ToolboxListingStatus
import java.net.UnknownHostException
import java.time.Instant
import java.time.LocalDate
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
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
class ToolboxViewModelTest {

  private val myListings =
      listOf(
          ItemListing(
              ListingCategory.ITEM_TOOLS,
              8.0,
              "Bosch drill set",
              "With bits",
              120.0,
              listingId = "drill",
          ),
          ServiceListing(
              ListingCategory.SERVICE_TUTORING,
              25.0,
              "Math tutoring",
              "One hour",
              listingId = "math",
          ),
      )

  private val repository = FakeListingRepository(myListings = myListings)
  private val bookings = FakeBookingRepository()
  private val uid = "owner-uid"
  private val syncLog = FakeToolboxSyncLog()

  private val today = LocalDate.of(2026, 11, 19)
  private val drillToday = Booking("drill", "renter", "lender", setOf(today))

  @Before
  fun setUp() {
    // init loads the listings on Dispatchers.Main; run it before each test's assertions.
    Dispatchers.setMain(UnconfinedTestDispatcher())
  }

  @After
  fun tearDown() {
    Dispatchers.resetMain()
  }

  @Test
  fun init_loadsMyListings() {
    val viewModel = ToolboxViewModel(repository, bookings, uid, syncLog)

    val state = viewModel.uiState.value
    assertEquals(myListings, state.listings)
    assertFalse(state.isLoading)
    assertNull(state.error)
    assertEquals(1, repository.getMyListingsCalls)
    // Browse's query is not used for the Toolbox.
    assertEquals(0, repository.getAllListingsCalls)
  }

  @Test
  fun init_withNoListings_showsAnEmptyToolboxWithoutError() {
    repository.myListings = emptyList()

    val viewModel = ToolboxViewModel(repository, bookings, uid, syncLog)

    assertEquals(emptyList<Listing>(), viewModel.uiState.value.listings)
    assertNull(viewModel.uiState.value.error)
  }

  @Test
  fun loadListings_isLoadingOnlyWhileTheRepositoryAnswers() {
    val gate = CompletableDeferred<Unit>()
    repository.gate = gate

    val viewModel = ToolboxViewModel(repository, bookings, uid, syncLog)
    assertTrue(viewModel.uiState.value.isLoading)
    assertEquals(emptyList<Listing>(), viewModel.uiState.value.listings)

    gate.complete(Unit)
    assertFalse(viewModel.uiState.value.isLoading)
    assertEquals(myListings, viewModel.uiState.value.listings)
  }

  @Test
  fun loadListings_whileALoadIsRunning_isIgnored() {
    val gate = CompletableDeferred<Unit>()
    repository.gate = gate
    val viewModel = ToolboxViewModel(repository, bookings, uid, syncLog)

    viewModel.loadListings()
    viewModel.loadListings()

    assertEquals(1, repository.getMyListingsCalls)
    gate.complete(Unit)
    assertEquals(myListings, viewModel.uiState.value.listings)
  }

  @Test
  fun loadListings_onFailure_setsTheErrorAndStopsLoading() {
    repository.failure = UnknownHostException("offline")

    val viewModel = ToolboxViewModel(repository, bookings, uid, syncLog)

    val state = viewModel.uiState.value
    assertFalse(state.isLoading)
    assertEquals(AppError.NETWORK, state.error)
    assertEquals(emptyList<Listing>(), state.listings)
  }

  @Test
  fun loadListings_onFailure_keepsTheListingsAlreadyShown() {
    val viewModel = ToolboxViewModel(repository, bookings, uid, syncLog)
    repository.failure = UnknownHostException("offline")

    viewModel.loadListings()

    assertEquals(AppError.NETWORK, viewModel.uiState.value.error)
    assertEquals(myListings, viewModel.uiState.value.listings)
  }

  @Test
  fun loadListings_retryAfterFailure_clearsTheErrorAndShowsTheListings() {
    repository.failure = UnknownHostException("offline")
    val viewModel = ToolboxViewModel(repository, bookings, uid, syncLog)
    assertEquals(AppError.NETWORK, viewModel.uiState.value.error)

    val gate = CompletableDeferred<Unit>()
    repository.gate = gate
    repository.failure = null
    viewModel.loadListings()
    // The old error goes away as soon as the retry starts.
    assertNull(viewModel.uiState.value.error)
    assertTrue(viewModel.uiState.value.isLoading)

    gate.complete(Unit)
    assertNull(viewModel.uiState.value.error)
    assertEquals(myListings, viewModel.uiState.value.listings)
    assertEquals(2, repository.getMyListingsCalls)
  }

  @Test
  fun loadListings_afterANewListing_showsIt() {
    val viewModel = ToolboxViewModel(repository, bookings, uid, syncLog)
    val newListing = ItemListing(ListingCategory.ITEM_BOOKS, 3.0, "Novel", "", listingId = "novel")
    repository.myListings = myListings + newListing

    viewModel.loadListings()

    assertEquals(myListings + newListing, viewModel.uiState.value.listings)
  }

  @Test
  fun loadListings_whenCancelled_reportsNoErrorAndAllowsTheNextLoad() {
    repository.failure = CancellationException("left the screen")
    val viewModel = ToolboxViewModel(repository, bookings, uid, syncLog)
    assertNull(viewModel.uiState.value.error)
    assertFalse(viewModel.uiState.value.isLoading)

    repository.failure = null
    viewModel.loadListings()

    assertEquals(myListings, viewModel.uiState.value.listings)
    assertEquals(2, repository.getMyListingsCalls)
  }

  @Test
  fun init_selectsNoTypeAndShowsAllListings() {
    val viewModel = ToolboxViewModel(repository, bookings, uid, syncLog)

    assertNull(viewModel.uiState.value.selectedType)
    assertEquals(myListings, viewModel.uiState.value.filteredListings)
  }

  @Test
  fun selectType_item_showsOnlyItems() {
    val viewModel = ToolboxViewModel(repository, bookings, uid, syncLog)

    viewModel.selectType(ListingType.ITEM)

    assertEquals(ListingType.ITEM, viewModel.uiState.value.selectedType)
    assertEquals(listOf(myListings[0]), viewModel.uiState.value.filteredListings)
    // The filter does not drop the other listings from the state.
    assertEquals(myListings, viewModel.uiState.value.listings)
  }

  @Test
  fun selectType_service_showsOnlyServices() {
    val viewModel = ToolboxViewModel(repository, bookings, uid, syncLog)

    viewModel.selectType(ListingType.SERVICE)

    assertEquals(ListingType.SERVICE, viewModel.uiState.value.selectedType)
    assertEquals(listOf(myListings[1]), viewModel.uiState.value.filteredListings)
  }

  @Test
  fun selectType_null_showsAllListings() {
    val viewModel = ToolboxViewModel(repository, bookings, uid, syncLog)
    viewModel.selectType(ListingType.ITEM)

    viewModel.selectType(null)

    assertNull(viewModel.uiState.value.selectedType)
    assertEquals(myListings, viewModel.uiState.value.filteredListings)
  }

  @Test
  fun selectType_theSelectedTypeAgain_keepsIt() {
    val viewModel = ToolboxViewModel(repository, bookings, uid, syncLog)
    viewModel.selectType(ListingType.ITEM)

    viewModel.selectType(ListingType.ITEM)

    assertEquals(ListingType.ITEM, viewModel.uiState.value.selectedType)
    assertEquals(listOf(myListings[0]), viewModel.uiState.value.filteredListings)
  }

  @Test
  fun selectType_theOtherType_switchesDirectly() {
    val viewModel = ToolboxViewModel(repository, bookings, uid, syncLog)
    viewModel.selectType(ListingType.ITEM)

    viewModel.selectType(ListingType.SERVICE)

    assertEquals(ListingType.SERVICE, viewModel.uiState.value.selectedType)
    assertEquals(listOf(myListings[1]), viewModel.uiState.value.filteredListings)
  }

  @Test
  fun selectType_withNoListingOfThatType_filtersToAnEmptyList() {
    repository.myListings = listOf(myListings[0])
    val viewModel = ToolboxViewModel(repository, bookings, uid, syncLog)

    viewModel.selectType(ListingType.SERVICE)

    assertEquals(emptyList<Listing>(), viewModel.uiState.value.filteredListings)
    assertEquals(listOf(myListings[0]), viewModel.uiState.value.listings)
  }

  @Test
  fun loadListings_afterANewListing_keepsTheFilter() {
    val viewModel = ToolboxViewModel(repository, bookings, uid, syncLog)
    viewModel.selectType(ListingType.ITEM)
    val newItem = ItemListing(ListingCategory.ITEM_BOOKS, 3.0, "Novel", "", listingId = "novel")
    val newService =
        ServiceListing(ListingCategory.SERVICE_TUTORING, 20.0, "Physics", "", listingId = "phys")
    repository.myListings = myListings + newItem + newService

    viewModel.loadListings()

    assertEquals(ListingType.ITEM, viewModel.uiState.value.selectedType)
    assertEquals(listOf(myListings[0], newItem), viewModel.uiState.value.filteredListings)
  }

  @Test
  fun loadListings_retryAfterFailure_keepsTheFilter() {
    val viewModel = ToolboxViewModel(repository, bookings, uid, syncLog)
    viewModel.selectType(ListingType.SERVICE)
    repository.failure = UnknownHostException("offline")
    viewModel.loadListings()
    assertEquals(ListingType.SERVICE, viewModel.uiState.value.selectedType)

    repository.failure = null
    viewModel.loadListings()

    assertNull(viewModel.uiState.value.error)
    assertEquals(ListingType.SERVICE, viewModel.uiState.value.selectedType)
    assertEquals(listOf(myListings[1]), viewModel.uiState.value.filteredListings)
  }

  @Test
  fun init_loadsTheLenderBookings_soEachListingHasItsStatus() {
    bookings.lenderBookings = listOf(drillToday)

    val state = ToolboxViewModel(repository, bookings, uid, syncLog).uiState.value

    assertEquals(1, bookings.lenderLoadCount)
    assertEquals(ToolboxListingStatus.BookedToday, state.statusOf(myListings[0], today))
    assertEquals(ToolboxListingStatus.Available, state.statusOf(myListings[1], today))
  }

  @Test
  fun loadListings_staysLoadingUntilTheBookingsArrive() {
    val gate = CompletableDeferred<Unit>()
    bookings.pendingLenderLoad = gate
    bookings.lenderBookings = listOf(drillToday)

    val viewModel = ToolboxViewModel(repository, bookings, uid, syncLog)
    assertTrue(viewModel.uiState.value.isLoading)
    // The listings already show; their status is unknown until the bookings arrive.
    assertEquals(myListings, viewModel.uiState.value.listings)
    assertNull(viewModel.uiState.value.statusOf(myListings[0], today))

    gate.complete(Unit)
    assertFalse(viewModel.uiState.value.isLoading)
    assertEquals(
        ToolboxListingStatus.BookedToday,
        viewModel.uiState.value.statusOf(myListings[0], today),
    )
  }

  @Test
  fun bookingsFailing_showsTheListingsWithoutStatusAndNoError() {
    bookings.lenderLoadFailure = UnknownHostException("offline")
    val paused = (myListings[0] as ItemListing).copy(isPaused = true)
    repository.myListings = listOf(paused, myListings[1])

    val state = ToolboxViewModel(repository, bookings, uid, syncLog).uiState.value

    assertNull(state.error)
    assertEquals(listOf(paused, myListings[1]), state.listings)
    // Paused needs no bookings; Available would be a guess.
    assertEquals(ToolboxListingStatus.Paused, state.statusOf(paused, today))
    assertNull(state.statusOf(myListings[1], today))
  }

  @Test
  fun bookingsFailingOnAReload_dropsTheStatusesAlreadyShown() {
    bookings.lenderBookings = listOf(drillToday)
    val viewModel = ToolboxViewModel(repository, bookings, uid, syncLog)
    assertEquals(
        ToolboxListingStatus.BookedToday,
        viewModel.uiState.value.statusOf(myListings[0], today),
    )
    // Cancelled meanwhile, but the reload fails: Booked today would now be wrong.
    bookings.lenderBookings = emptyList()
    bookings.lenderLoadFailure = UnknownHostException("offline")

    viewModel.loadListings()

    val state = viewModel.uiState.value
    assertNull(state.bookings)
    assertNull(state.statusOf(myListings[0], today))
    assertNull(state.statusOf(myListings[1], today))
    // The listings stay, with no error: only their status is unknown.
    assertEquals(myListings, state.listings)
    assertNull(state.error)
  }

  @Test
  fun bookingsLoadingAgainAfterAFailedReload_showTheStatusesAgain() {
    bookings.lenderLoadFailure = UnknownHostException("offline")
    val viewModel = ToolboxViewModel(repository, bookings, uid, syncLog)
    bookings.lenderLoadFailure = null
    bookings.lenderBookings = listOf(drillToday)

    viewModel.loadListings()

    assertEquals(
        ToolboxListingStatus.BookedToday,
        viewModel.uiState.value.statusOf(myListings[0], today),
    )
  }

  @Test
  fun loadListings_reloadsTheBookings_soABookingForTodayShows() {
    val viewModel = ToolboxViewModel(repository, bookings, uid, syncLog)
    assertEquals(
        ToolboxListingStatus.Available,
        viewModel.uiState.value.statusOf(myListings[0], today),
    )
    bookings.lenderBookings = listOf(drillToday)

    viewModel.loadListings()

    assertEquals(2, bookings.lenderLoadCount)
    assertEquals(
        ToolboxListingStatus.BookedToday,
        viewModel.uiState.value.statusOf(myListings[0], today),
    )
  }

  private val pendingChanges = MutableStateFlow<List<PendingListingChange>>(emptyList())

  private fun pausedDrill() = PendingListingChange("drill", uid, paused = true)

  @Test
  fun keptPause_isShownOnItsListing_andAKeptDeleteHidesItsListing() {
    pendingChanges.value =
        listOf(pausedDrill(), PendingListingChange("math", uid, isDeleted = true))

    val state = ToolboxViewModel(repository, bookings, uid, syncLog, pendingChanges).uiState.value

    assertEquals(listOf(true), state.listings.map { it.isPaused })
    assertEquals(ToolboxListingStatus.Paused, state.statusOf(state.listings[0], today))
    // The deleted listing is gone, so it is not waiting to sync either.
    assertEquals(setOf("drill"), state.waitingToSync)
  }

  private val pendingDrafts = MutableStateFlow<List<PendingListing>>(emptyList())
  private val novel = ItemListing(ListingCategory.ITEM_BOOKS, 3.0, "Novel", "")
  private val myDraft = PendingListing("draft", uid, novel)
  private val shownDraft = novel.saved("draft", emptyList(), uid, false)

  private fun draftViewModel() =
      ToolboxViewModel(repository, bookings, uid, syncLog, pendingChanges, pendingDrafts)

  @Test
  fun myDrafts_showFirstWaitingToSync_andOtherUsersDraftsAndChangesNever() {
    bookings.lenderBookings = listOf(drillToday)
    pendingDrafts.value = listOf(myDraft, PendingListing("theirs", "other", novel))
    pendingChanges.value =
        listOf(pausedDrill(), PendingListingChange("math", "other", isDeleted = true))
    val viewModel = draftViewModel()

    val state = viewModel.uiState.value
    assertEquals(listOf(shownDraft, myListings[0].withPaused(true), myListings[1]), state.listings)
    assertEquals(setOf("draft"), state.draftIds)
    assertEquals(setOf("draft", "drill"), state.waitingToSync)
    // Bookings are loaded, but a draft is not published: it has no status.
    assertNull(state.statusOf(shownDraft, today))
    assertEquals(ToolboxListingStatus.Available, state.statusOf(myListings[1], today))
    // The type filters count it.
    viewModel.selectType(ListingType.ITEM)
    assertEquals(
        listOf(shownDraft, myListings[0].withPaused(true)),
        viewModel.uiState.value.filteredListings,
    )
  }

  @Test
  fun myDraft_showsEvenWhenTheListingsNeverSynced() {
    repository.myListingsFromCache = true
    pendingDrafts.value = listOf(myDraft)

    val state = draftViewModel().uiState.value

    assertTrue(state.neverSynced)
    assertEquals(listOf(shownDraft), state.listings)
  }

  @Test
  fun publishedDraft_showsOnceUntilItLeavesTheQueue_thenAsLoaded() {
    val published = novel.copy(listingId = "draft", ownerUid = uid, description = "From server")
    repository.myListings = myListings + published
    pendingDrafts.value = listOf(myDraft)
    val viewModel = draftViewModel()
    assertEquals(listOf(shownDraft) + myListings, viewModel.uiState.value.listings)

    pendingDrafts.value = emptyList()

    val state = viewModel.uiState.value
    assertEquals(2, repository.getMyListingsCalls)
    assertEquals(myListings + published, state.listings)
    assertEquals(emptySet<String>(), state.draftIds)
    assertEquals(emptySet<String>(), state.waitingToSync)
  }

  // ---- A draft refused for good (#714) ----

  private val refusedDraft = myDraft.copy(isRefused = true)

  /** The drafts [removeDraft] was asked to delete, in order. */
  private val removedDrafts = mutableListOf<String>()

  /** A Toolbox whose removeDraft takes the draft out of [pendingDrafts], as the queue does. */
  private fun refusedDraftViewModel() =
      ToolboxViewModel(
          repository,
          bookings,
          uid,
          syncLog,
          pendingChanges,
          pendingDrafts,
          removeDraft = { id ->
            removedDrafts += id
            pendingDrafts.value = pendingDrafts.value.filterNot { it.id == id }
          },
      )

  @Test
  fun aRefusedDraft_isListedAsRefused_notAsWaitingToSync() {
    val waiting = PendingListing("waiting", uid, novel)
    pendingDrafts.value = listOf(refusedDraft, waiting)

    val state = refusedDraftViewModel().uiState.value

    assertEquals(
        listOf(shownDraft, novel.saved("waiting", emptyList(), uid, false)) + myListings,
        state.listings,
    )
    assertEquals(setOf("draft", "waiting"), state.draftIds)
    assertEquals(setOf("draft"), state.refusedDraftIds)
    assertEquals(setOf("waiting"), state.waitingToSync)
    assertNull(state.statusOf(shownDraft, today))
  }

  @Test
  fun aDraftRefusedWhileShown_stopsWaitingToSync() {
    pendingDrafts.value = listOf(myDraft)
    val viewModel = refusedDraftViewModel()
    assertEquals(setOf("draft"), viewModel.uiState.value.waitingToSync)

    pendingDrafts.value = listOf(refusedDraft)

    val state = viewModel.uiState.value
    assertEquals(setOf("draft"), state.refusedDraftIds)
    assertEquals(emptySet<String>(), state.waitingToSync)
    assertEquals(listOf(shownDraft) + myListings, state.listings)
  }

  @Test
  fun deletingARefusedDraft_removesIt_withoutShowingItAsPublished() {
    pendingDrafts.value = listOf(refusedDraft)
    val viewModel = refusedDraftViewModel()
    val loads = repository.getMyListingsCalls

    viewModel.deleteRefusedDraft("draft")

    val state = viewModel.uiState.value
    assertEquals(listOf("draft"), removedDrafts)
    assertEquals(myListings, state.listings)
    assertEquals(emptySet<String>(), state.draftIds)
    assertEquals(emptySet<String>(), state.refusedDraftIds)
    // Not published: nothing new to read from the server.
    assertEquals(loads, repository.getMyListingsCalls)
  }

  @Test
  fun deleteRefusedDraft_neverDeletesADraftStillWaitingToSync() {
    pendingDrafts.value = listOf(myDraft)
    val viewModel = refusedDraftViewModel()

    viewModel.deleteRefusedDraft("draft")

    assertTrue(removedDrafts.isEmpty())
    assertEquals(listOf(shownDraft) + myListings, viewModel.uiState.value.listings)
  }

  @Test
  fun aRefusedDraftThatCannotBeDeleted_staysListed() {
    pendingDrafts.value = listOf(refusedDraft)
    val viewModel =
        ToolboxViewModel(
            repository,
            bookings,
            uid,
            syncLog,
            pendingChanges,
            pendingDrafts,
            removeDraft = { throw java.io.IOException("Disk full") },
        )

    viewModel.deleteRefusedDraft("draft")

    assertEquals(setOf("draft"), viewModel.uiState.value.refusedDraftIds)
    assertEquals(listOf(shownDraft) + myListings, viewModel.uiState.value.listings)
  }

  @Test
  fun draftSavedDuringALoad_readsTheListingsAgainOnceAfterIt() {
    val gate = CompletableDeferred<Unit>()
    repository.gate = gate
    pendingDrafts.value = listOf(myDraft)
    val viewModel = draftViewModel()

    pendingDrafts.value = emptyList()
    assertEquals(1, repository.getMyListingsCalls)
    val published = novel.copy(listingId = "draft", ownerUid = uid)
    repository.myListings = myListings + published
    gate.complete(Unit)

    assertEquals(2, repository.getMyListingsCalls)
    assertEquals(myListings + published, viewModel.uiState.value.listings)
  }

  @Test
  fun draftAndDeleteSavedDuringALoad_thenAFailedReload_keepTheLoadedListings() {
    val firstLoad = CompletableDeferred<Unit>()
    repository.gate = firstLoad
    pendingDrafts.value = listOf(myDraft)
    pendingChanges.value = listOf(PendingListingChange("math", uid, isDeleted = true))
    val viewModel = draftViewModel()

    // Both saved while the first load waits, which read before: it has the deleted listing only.
    pendingDrafts.value = emptyList()
    pendingChanges.value = emptyList()
    val reload = CompletableDeferred<Unit>()
    repository.gate = reload
    firstLoad.complete(Unit)
    repository.failure = UnknownHostException()
    reload.complete(Unit)

    val state = viewModel.uiState.value
    assertEquals(2, repository.getMyListingsCalls)
    assertEquals(AppError.NETWORK, state.error)
    // The draft as shown, then the listings the first load read, without the deleted one.
    assertEquals(listOf(shownDraft, myListings[0]), state.listings)
  }

  @Test
  fun savedDelete_staysHidden_whileTheReloadRuns() {
    pendingChanges.value = listOf(PendingListingChange("math", uid, isDeleted = true))
    val viewModel = draftViewModel()
    val gate = CompletableDeferred<Unit>()
    repository.gate = gate
    // Saved by the sync, which then removes it from the queue.
    repository.myListings = listOf(myListings[0])

    pendingChanges.value = emptyList()

    assertEquals(listOf(myListings[0]), viewModel.uiState.value.listings)
    gate.complete(Unit)
    assertEquals(2, repository.getMyListingsCalls)
    assertEquals(listOf(myListings[0]), viewModel.uiState.value.listings)
  }

  @Test
  fun publishedDraft_staysShownWithoutTheMark_whileTheReloadRuns() {
    pendingDrafts.value = listOf(myDraft)
    val viewModel = draftViewModel()
    val gate = CompletableDeferred<Unit>()
    repository.gate = gate
    // Published by the sync, which then removes it from the queue.
    val published = novel.copy(listingId = "draft", ownerUid = uid, description = "From server")
    repository.myListings = myListings + published

    pendingDrafts.value = emptyList()

    val state = viewModel.uiState.value
    assertEquals(listOf(shownDraft) + myListings, state.listings)
    assertEquals(emptySet<String>(), state.waitingToSync)
    assertEquals(emptySet<String>(), state.draftIds)
    gate.complete(Unit)
    assertEquals(myListings + published, viewModel.uiState.value.listings)
  }

  @Test
  fun keptEdit_isShownOnItsListing_withItsPause() {
    val stored = (myListings[0] as ItemListing).copy(ownerUid = uid, imagePaths = listOf("a"))
    repository.myListings = listOf(stored, myListings[1])
    val edit = stored.copy(title = "Cordless drill", ownerUid = null)
    pendingChanges.value =
        listOf(PendingListingChange("drill", uid, paused = true, edit = edit, base = stored))

    val shown =
        ToolboxViewModel(repository, bookings, uid, syncLog, pendingChanges).uiState.value.listings

    assertEquals(
        listOf(stored.copy(title = "Cordless drill", isPaused = true), myListings[1]),
        shown,
    )
  }

  @Test
  fun pauseKeptAfterTheLoad_isShownAtOnce_withoutReading() {
    val viewModel = ToolboxViewModel(repository, bookings, uid, syncLog, pendingChanges)

    pendingChanges.value = listOf(pausedDrill())

    assertEquals(true, viewModel.uiState.value.listings[0].isPaused)
    assertEquals(1, repository.getMyListingsCalls)
  }

  @Test
  fun savedPause_readsTheListingsAgain() {
    pendingChanges.value = listOf(pausedDrill())
    val viewModel = ToolboxViewModel(repository, bookings, uid, syncLog, pendingChanges)

    // Saved by the sync: Firestore now has it paused, the listings read earlier do not.
    repository.myListings = listOf(myListings[0].withPaused(true), myListings[1])
    pendingChanges.value = emptyList()

    assertEquals(2, repository.getMyListingsCalls)
    assertEquals(true, viewModel.uiState.value.listings[0].isPaused)
  }

  @Test
  fun pauseSavedDuringALoad_readsTheListingsAgainAfterIt() {
    val gate = CompletableDeferred<Unit>()
    repository.gate = gate
    pendingChanges.value = listOf(pausedDrill())
    val viewModel = ToolboxViewModel(repository, bookings, uid, syncLog, pendingChanges)

    pendingChanges.value = emptyList()
    assertEquals(1, repository.getMyListingsCalls)

    repository.myListings = listOf(myListings[0].withPaused(true), myListings[1])
    gate.complete(Unit)

    assertEquals(2, repository.getMyListingsCalls)
    assertEquals(true, viewModel.uiState.value.listings[0].isPaused)
  }

  private val lastSync = Instant.parse("2026-11-18T09:15:00Z")
  private val serverTime = Instant.parse("2026-11-19T14:32:00Z")

  private fun viewModelAt(
      now: Instant = serverTime,
      changes: MutableStateFlow<List<PendingListingChange>> = pendingChanges,
  ) = ToolboxViewModel(repository, bookings, uid, syncLog, changes, now = { now })

  @Test
  fun serverLoad_recordsItsTime_andIsNotOutOfDate() {
    syncLog.syncs[uid] = lastSync

    val state = viewModelAt().uiState.value

    assertEquals(serverTime, syncLog.syncs[uid])
    assertEquals(serverTime, state.lastSyncedAt)
    assertFalse(state.isFromCache)
    assertFalse(state.neverSynced)
    assertFalse(state.showsLastUpdated)
    assertEquals(myListings, state.listings)
  }

  @Test
  fun cacheLoad_afterAServerLoad_showsTheCachedListingsWithTheirTime() {
    syncLog.syncs[uid] = lastSync
    repository.myListingsFromCache = true
    bookings.lenderBookings = listOf(drillToday)

    val state = viewModelAt().uiState.value

    assertEquals(myListings, state.listings)
    assertTrue(state.isFromCache)
    assertFalse(state.neverSynced)
    assertEquals(lastSync, state.lastSyncedAt)
    assertTrue(state.showsLastUpdated)
    // The badges still show, from the bookings read offline.
    assertEquals(ToolboxListingStatus.BookedToday, state.statusOf(myListings[0], today))
    // A cache load is not a sync: the recorded time stays.
    assertEquals(lastSync, syncLog.syncs[uid])
  }

  @Test
  fun cacheLoad_neverSynced_showsNoListingsAndSaysSo() {
    repository.myListingsFromCache = true

    val state = viewModelAt().uiState.value

    // The cache may hold only some of them, so none are shown.
    assertEquals(emptyList<Listing>(), state.listings)
    assertTrue(state.neverSynced)
    assertTrue(state.isFromCache)
    assertNull(state.lastSyncedAt)
    assertNull(state.error)
    assertFalse(state.showsLastUpdated)
    assertTrue(syncLog.syncs.isEmpty())
  }

  @Test
  fun cacheLoad_usesOnlyTheSignedInUsersSync() {
    syncLog.syncs["someone-else"] = lastSync
    repository.myListingsFromCache = true

    val state = viewModelAt().uiState.value

    assertTrue(state.neverSynced)
    assertEquals(emptyList<Listing>(), state.listings)
  }

  @Test
  fun failedReload_keepsTheListingsAndTheLastSync_withTheError() {
    val viewModel = viewModelAt()
    repository.failure = UnknownHostException("offline")

    viewModel.loadListings()

    val state = viewModel.uiState.value
    assertEquals(AppError.NETWORK, state.error)
    assertEquals(myListings, state.listings)
    assertEquals(serverTime, state.lastSyncedAt)
    assertTrue(state.showsLastUpdated)
  }

  @Test
  fun failedFirstLoad_showsTheLoggedTimeWithTheError() {
    syncLog.syncs[uid] = lastSync
    repository.failure = UnknownHostException("offline")

    val state = viewModelAt().uiState.value

    assertEquals(AppError.NETWORK, state.error)
    assertEquals(lastSync, state.lastSyncedAt)
    assertTrue(state.showsLastUpdated)
    assertEquals(lastSync, syncLog.syncs[uid])
  }

  @Test
  fun lastSync_isKnownBeforeTheFirstLoadEnds() {
    syncLog.syncs[uid] = lastSync
    val gate = CompletableDeferred<Unit>()
    repository.gate = gate

    val viewModel = viewModelAt()

    assertTrue(viewModel.uiState.value.isLoading)
    assertEquals(lastSync, viewModel.uiState.value.lastSyncedAt)
    gate.complete(Unit)
    assertEquals(serverTime, viewModel.uiState.value.lastSyncedAt)
  }

  @Test
  fun serverLoad_afterANeverSyncedCacheLoad_showsTheListings() {
    repository.myListingsFromCache = true
    val viewModel = viewModelAt()
    assertTrue(viewModel.uiState.value.neverSynced)

    repository.myListingsFromCache = false
    viewModel.loadListings()

    val state = viewModel.uiState.value
    assertFalse(state.neverSynced)
    assertFalse(state.isFromCache)
    assertEquals(myListings, state.listings)
    assertEquals(serverTime, state.lastSyncedAt)
    assertEquals(serverTime, syncLog.syncs[uid])
  }

  @Test
  fun cacheLoad_afterAServerLoadInThisSession_showsTheTimeOfThatLoad() {
    val viewModel = viewModelAt()
    repository.myListingsFromCache = true

    viewModel.loadListings()

    val state = viewModel.uiState.value
    assertEquals(myListings, state.listings)
    assertEquals(serverTime, state.lastSyncedAt)
    assertTrue(state.showsLastUpdated)
  }

  @Test
  fun pendingPause_isShownOnTheCachedListings() {
    syncLog.syncs[uid] = lastSync
    repository.myListingsFromCache = true
    pendingChanges.value = listOf(pausedDrill())

    val state = viewModelAt().uiState.value

    assertEquals(listOf(true, false), state.listings.map { it.isPaused })
    assertEquals(ToolboxListingStatus.Paused, state.statusOf(state.listings[0], today))
    assertTrue(state.showsLastUpdated)
  }

  @Test
  fun pendingPause_onANeverSyncedCache_showsNoListing() {
    repository.myListingsFromCache = true
    pendingChanges.value = listOf(pausedDrill())

    val state = viewModelAt().uiState.value

    assertEquals(emptyList<Listing>(), state.listings)
    assertTrue(state.neverSynced)
  }

  @Test
  fun showsLastUpdated_onlyWithATimeAndAPossiblyOutdatedLoad() {
    assertFalse(ToolboxUiState().showsLastUpdated)
    assertFalse(ToolboxUiState(isFromCache = true).showsLastUpdated)
    assertFalse(ToolboxUiState(error = AppError.NETWORK).showsLastUpdated)
    assertFalse(ToolboxUiState(lastSyncedAt = lastSync).showsLastUpdated)
    assertTrue(ToolboxUiState(lastSyncedAt = lastSync, isFromCache = true).showsLastUpdated)
    assertTrue(ToolboxUiState(lastSyncedAt = lastSync, error = AppError.NETWORK).showsLastUpdated)
  }

  // ---- Reload when back online (#690) ----

  private val isOnline = MutableStateFlow(true)

  private fun toolbox() =
      ToolboxViewModel(
          repository,
          bookings,
          uid,
          syncLog,
          pendingChanges,
          pendingDrafts,
          now = { serverTime },
          isOnline = isOnline,
      )

  /** Follows the connection as the Profile destination does while it is shown, until cancelled. */
  private fun TestScope.whileShown(viewModel: ToolboxViewModel) =
      backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
        viewModel.reloadWhenBackOnline()
      }

  private val lamp = ItemListing(ListingCategory.ITEM_OTHER, 4.0, "Lamp", "", listingId = "lamp")

  @Test
  fun backOnline_showsTheListingsChangedWhileTheResumeReloadAnsweredFromTheCache() = runTest {
    syncLog.syncs[uid] = lastSync
    // Back to the Toolbox offline: the load answers with what the cache still has.
    isOnline.value = false
    repository.myListingsFromCache = true
    val viewModel = toolbox()
    whileShown(viewModel)
    assertEquals(myListings, viewModel.uiState.value.listings)
    assertTrue(viewModel.uiState.value.isFromCache)
    // Meanwhile on the server, from another device: the tutoring deleted, a lamp published.
    repository.myListings = listOf(myListings[0], lamp)
    repository.myListingsFromCache = false

    isOnline.value = true

    val state = viewModel.uiState.value
    assertEquals(2, repository.getMyListingsCalls)
    assertEquals(listOf(myListings[0], lamp), state.listings)
    assertFalse(state.isFromCache)
    assertEquals(serverTime, state.lastSyncedAt)
    assertEquals(serverTime, syncLog.syncs[uid])
    assertFalse(state.isLoading)
    assertNull(state.error)
  }

  @Test
  fun goingOffline_doesNotReload_andKeepsTheListingsShown() = runTest {
    val viewModel = toolbox()
    whileShown(viewModel)

    isOnline.value = false

    assertEquals(1, repository.getMyListingsCalls)
    assertEquals(myListings, viewModel.uiState.value.listings)
    assertNull(viewModel.uiState.value.error)
    assertFalse(viewModel.uiState.value.isLoading)
  }

  @Test
  fun backOnlineDuringALoad_runsOneMoreLoadAfterIt_whoseAnswerIsShown() = runTest {
    isOnline.value = false
    val gate = CompletableDeferred<Unit>()
    repository.gate = gate
    val viewModel = toolbox()
    whileShown(viewModel)
    // Changed after the running load read it: only the queued load sees it.
    repository.myListings = myListings + lamp

    isOnline.value = true
    assertEquals(1, repository.getMyListingsCalls)
    assertTrue(viewModel.uiState.value.isLoading)

    gate.complete(Unit)

    assertEquals(2, repository.getMyListingsCalls)
    assertEquals(myListings + lamp, viewModel.uiState.value.listings)
    assertFalse(viewModel.uiState.value.isLoading)
  }

  @Test
  fun severalReconnectsDuringALoad_queueASingleLoad_andTheNextReconnectReloadsAgain() = runTest {
    isOnline.value = false
    val gate = CompletableDeferred<Unit>()
    repository.gate = gate
    val viewModel = toolbox()
    whileShown(viewModel)

    repeat(3) {
      isOnline.value = true
      isOnline.value = false
    }
    gate.complete(Unit)
    assertEquals(2, repository.getMyListingsCalls)

    isOnline.value = true
    assertEquals(3, repository.getMyListingsCalls)
  }

  @Test
  fun loadListings_duringALoad_isStillIgnored_notQueuedLikeAReconnect() = runTest {
    val gate = CompletableDeferred<Unit>()
    repository.gate = gate
    val viewModel = toolbox()
    whileShown(viewModel)

    // The reload on resume, then Retry.
    viewModel.loadListings()
    viewModel.loadListings()
    gate.complete(Unit)

    assertEquals(1, repository.getMyListingsCalls)
    assertFalse(viewModel.uiState.value.isLoading)
  }

  @Test
  fun backOnline_whenTheReloadFails_keepsTheListingsAndTheLastSync_withTheError() = runTest {
    isOnline.value = false
    val viewModel = toolbox()
    whileShown(viewModel)
    // The server still can't be reached.
    repository.failure = UnknownHostException("offline")

    isOnline.value = true

    val state = viewModel.uiState.value
    assertEquals(2, repository.getMyListingsCalls)
    assertEquals(AppError.NETWORK, state.error)
    assertEquals(myListings, state.listings)
    assertEquals(serverTime, state.lastSyncedAt)
    assertFalse(state.isLoading)
  }

  @Test
  fun backOnline_onceTheToolboxIsNoLongerShown_doesNotReload() = runTest {
    val viewModel = toolbox()
    val shown = whileShown(viewModel)

    shown.cancel()
    isOnline.value = false
    isOnline.value = true

    assertEquals(1, repository.getMyListingsCalls)
  }

  @Test
  fun backOnlineAndADraftPublishedDuringALoad_readTheListingsOnceMore_keepingTheDraftShown() =
      runTest {
        isOnline.value = false
        pendingDrafts.value = listOf(myDraft)
        val firstLoad = CompletableDeferred<Unit>()
        repository.gate = firstLoad
        val viewModel = toolbox()
        whileShown(viewModel)

        // Both while the first load waits, which read before the draft was published.
        pendingDrafts.value = emptyList()
        isOnline.value = true
        val published = novel.copy(listingId = "draft", ownerUid = uid)
        repository.myListings = myListings + published
        val reload = CompletableDeferred<Unit>()
        repository.gate = reload
        firstLoad.complete(Unit)

        // The first load's answer does not drop the published draft.
        assertEquals(listOf(shownDraft) + myListings, viewModel.uiState.value.listings)
        assertTrue(viewModel.uiState.value.isLoading)

        reload.complete(Unit)

        assertEquals(2, repository.getMyListingsCalls)
        assertEquals(myListings + published, viewModel.uiState.value.listings)
        assertFalse(viewModel.uiState.value.isLoading)
      }

  @Test
  fun reloadWhenBackOnline_reloadsThenReturns_whenTheOnlineStateEnds() = runTest {
    val viewModel =
        ToolboxViewModel(repository, bookings, uid, syncLog, isOnline = flowOf(false, true))

    // Returns, instead of waiting for a change, once the flow has no more values.
    viewModel.reloadWhenBackOnline()

    assertEquals(2, repository.getMyListingsCalls)
    assertFalse(viewModel.uiState.value.isLoading)
  }

  @Test
  fun aLoadQueuedByAReconnect_doesNotRunOnceTheViewModelIsCleared() = runTest {
    isOnline.value = false
    val gate = CompletableDeferred<Unit>()
    repository.gate = gate
    val viewModel = toolbox()
    val store = ViewModelStore()
    store.put("toolbox", viewModel)
    whileShown(viewModel)
    isOnline.value = true

    store.clear()
    gate.complete(Unit)

    assertEquals(1, repository.getMyListingsCalls)
    assertFalse(viewModel.uiState.value.isLoading)
  }
}
