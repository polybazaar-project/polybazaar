// Co-authored-by: Claude Code (Claude Opus 5.5)
package com.android.polybazaar.listing.viewmodel

import android.net.Uri
import com.android.polybazaar.connectivity.model.FakeConnectivityRepository
import com.android.polybazaar.listing.model.FakeListingRepository
import com.android.polybazaar.listing.model.FakePendingListingQueue
import com.android.polybazaar.listing.model.ItemListing
import com.android.polybazaar.listing.model.Listing
import com.android.polybazaar.listing.model.ListingCategory
import com.android.polybazaar.listing.model.ListingRepository
import com.android.polybazaar.listing.model.ServiceListing
import com.android.polybazaar.listing.model.withPaused
import com.google.firebase.firestore.FirebaseFirestoreException
import java.io.IOException
import java.time.LocalDate
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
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
import org.mockito.kotlin.mock

@OptIn(ExperimentalCoroutinesApi::class)
class ListingOutboxSyncViewModelTest {

  private val testDispatcher = StandardTestDispatcher()

  private val today = LocalDate.of(2026, 11, 22)
  private val ada = "uid-ada"
  private val bob = "uid-bob"

  private val queue = FakePendingListingQueue(ownerUid = ada)
  private val fake = FakeListingRepository(ownerUid = ada)
  private val listings = RecordingListingRepository(fake)
  private val connectivity = FakeConnectivityRepository(online = true)

  private fun drill(title: String = "Bosch drill set", dates: Set<LocalDate> = emptySet()) =
      ItemListing(
          ListingCategory.ITEM_TOOLS,
          8.0,
          title,
          "With bits",
          120.0,
          availableDates = dates,
          imagePaths = PHOTO_PATHS,
      )

  private val tutoring =
      ServiceListing(
          ListingCategory.SERVICE_TUTORING,
          25.0,
          "Math tutoring",
          "One-hour session",
          imagePaths = PHOTO_PATHS,
      )

  @Before
  fun setUp() {
    Dispatchers.setMain(testDispatcher)
  }

  @After
  fun tearDown() {
    Dispatchers.resetMain()
  }

  private val timeoutMillis = 1_000L

  private fun publisher(uid: String? = ada) =
      ListingOutboxSyncViewModel(queue, listings, connectivity, { today }, timeoutMillis).also {
        it.setSignedInUser(uid)
      }

  private fun pendingIds() = queue.pending.value.map { it.id }

  private fun attemptedIds() = listings.attempts.map { it.first }

  @Test
  fun appStartingOnlineWithAUser_publishesTheDrafts_removesThem_andTellsHowMany() = runTest {
    queue.enqueue("d1", drill())
    queue.enqueue("d2", tutoring)

    val viewModel = publisher()
    advanceUntilIdle()

    assertEquals(listOf("d1", "d2"), fake.publishedListingIds)
    assertEquals(listOf("d1", "d2"), fake.allListings.map { it.listingId })
    assertEquals(listOf("Bosch drill set", "Math tutoring"), fake.allListings.map { it.title })
    assertTrue(queue.pending.value.isEmpty())
    assertEquals(ListingSyncNotice(published = 2, failed = 0), viewModel.notice.value)
  }

  @Test
  fun offline_publishesNothing_untilTheConnectionReturns() = runTest {
    connectivity.isOnline.value = false
    queue.enqueue("d1", drill())

    val viewModel = publisher()
    advanceUntilIdle()

    assertTrue(listings.attempts.isEmpty())
    assertEquals(listOf("d1"), pendingIds())
    assertNull(viewModel.notice.value)

    connectivity.isOnline.value = true
    advanceUntilIdle()

    assertEquals(listOf("d1"), fake.publishedListingIds)
    assertTrue(queue.pending.value.isEmpty())
    assertEquals(ListingSyncNotice(1, 0), viewModel.notice.value)
  }

  @Test
  fun withoutASignedInUser_publishesNothing_untilOneSignsIn() = runTest {
    queue.enqueue("d1", drill())

    val viewModel = publisher(uid = null)
    advanceUntilIdle()

    assertTrue(listings.attempts.isEmpty())
    assertEquals(listOf("d1"), pendingIds())
    assertNull(viewModel.notice.value)

    viewModel.setSignedInUser(ada)
    advanceUntilIdle()

    assertEquals(listOf("d1"), fake.publishedListingIds)
    assertEquals(ListingSyncNotice(1, 0), viewModel.notice.value)
  }

  @Test
  fun onlyTheSignedInUsersDrafts_arePublished_andTheOthersStayOnTheDevice() = runTest {
    queue.enqueue("ada-1", drill())
    queue.ownerUid = bob
    queue.enqueue("bob-1", tutoring)

    val viewModel = publisher(uid = ada)
    advanceUntilIdle()

    assertEquals(listOf("ada-1"), attemptedIds())
    assertEquals(listOf("bob-1"), pendingIds())
    assertEquals(ListingSyncNotice(1, 0), viewModel.notice.value)

    // Bob signs in on the same device: only then are his drafts published.
    viewModel.clearNotice()
    viewModel.setSignedInUser(bob)
    advanceUntilIdle()

    assertEquals(listOf("ada-1", "bob-1"), attemptedIds())
    assertTrue(queue.pending.value.isEmpty())
    assertEquals(ListingSyncNotice(1, 0), viewModel.notice.value)
  }

  @Test
  fun withOnlyOtherAccountsDrafts_triesNothing_andTellsNothing() = runTest {
    queue.ownerUid = bob
    queue.enqueue("bob-1", tutoring)

    val viewModel = publisher(uid = ada)
    advanceUntilIdle()

    assertTrue(listings.attempts.isEmpty())
    assertEquals(listOf("bob-1"), pendingIds())
    assertNull(viewModel.notice.value)
  }

  @Test
  fun failure_keepsTheDraft_andTellsHowManyFailed() = runTest {
    queue.enqueue("d1", drill())
    queue.enqueue("d2", tutoring)
    fake.failure = IOException("Network down")

    val viewModel = publisher()
    advanceUntilIdle()

    assertEquals(listOf("d1", "d2"), attemptedIds())
    assertEquals(listOf("d1", "d2"), pendingIds())
    assertTrue(fake.allListings.isEmpty())
    assertEquals(ListingSyncNotice(published = 0, failed = 2), viewModel.notice.value)
  }

  @Test
  fun mixedOutcomes_removeOnlyThePublishedDrafts_andCountBoth() = runTest {
    queue.enqueue("d1", drill("First drill"))
    queue.enqueue("d2", drill("Second drill"))
    queue.enqueue("d3", tutoring)
    listings.failingIds += "d2"

    val viewModel = publisher()
    advanceUntilIdle()

    assertEquals(listOf("d1", "d2", "d3"), attemptedIds())
    assertEquals(listOf("d2"), pendingIds())
    assertEquals(listOf("d1", "d3"), fake.publishedListingIds)
    assertEquals(ListingSyncNotice(published = 2, failed = 1), viewModel.notice.value)
  }

  @Test
  fun failedDraft_isNotTriedAgainWhileStillOnline_evenWhenTheDraftsChange() = runTest {
    queue.enqueue("d1", drill())
    listings.failingIds += "d1"
    val viewModel = publisher()
    advanceUntilIdle()
    viewModel.clearNotice()

    // Another draft saved while online: only it is tried, the failed one is not retried in a loop.
    queue.enqueue("d2", tutoring)
    advanceUntilIdle()

    assertEquals(listOf("d1", "d2"), attemptedIds())
    assertEquals(listOf("d1"), pendingIds())
    assertEquals(ListingSyncNotice(published = 1, failed = 0), viewModel.notice.value)

    // The same user signing in again changes nothing either.
    viewModel.clearNotice()
    viewModel.setSignedInUser(ada)
    advanceUntilIdle()

    assertEquals(listOf("d1", "d2"), attemptedIds())
    assertNull(viewModel.notice.value)
  }

  @Test
  fun failedDraft_isTriedAgainWhenTheConnectionReturns() = runTest {
    queue.enqueue("d1", drill())
    listings.failingIds += "d1"
    val viewModel = publisher()
    advanceUntilIdle()
    assertEquals(ListingSyncNotice(0, 1), viewModel.notice.value)

    listings.failingIds.clear()
    connectivity.isOnline.value = false
    advanceUntilIdle()
    assertEquals(listOf("d1"), attemptedIds())

    connectivity.isOnline.value = true
    advanceUntilIdle()

    assertEquals(listOf("d1", "d1"), attemptedIds())
    assertEquals(listOf("d1"), fake.publishedListingIds)
    assertTrue(queue.pending.value.isEmpty())
    assertEquals(ListingSyncNotice(1, 0), viewModel.notice.value)
  }

  @Test
  fun failedDraft_isTriedAgainOnTheNextSignIn() = runTest {
    queue.enqueue("d1", drill())
    listings.failingIds += "d1"
    val viewModel = publisher()
    advanceUntilIdle()

    listings.failingIds.clear()
    viewModel.setSignedInUser(null)
    advanceUntilIdle()
    assertEquals(listOf("d1"), attemptedIds())

    viewModel.setSignedInUser(ada)
    advanceUntilIdle()

    assertEquals(listOf("d1", "d1"), attemptedIds())
    assertTrue(queue.pending.value.isEmpty())
    assertEquals(ListingSyncNotice(1, 0), viewModel.notice.value)
  }

  @Test
  fun failedDraft_isTriedAgainOnTheNextAppStart() = runTest {
    queue.enqueue("d1", drill())
    listings.failingIds += "d1"
    publisher()
    advanceUntilIdle()

    listings.failingIds.clear()
    val restarted = publisher()
    advanceUntilIdle()

    assertTrue(queue.pending.value.isEmpty())
    assertEquals(listOf("d1"), fake.publishedListingIds)
    assertEquals(ListingSyncNotice(1, 0), restarted.notice.value)
  }

  @Test
  fun draftSavedWhileOnline_isPublished() = runTest {
    val viewModel = publisher()
    advanceUntilIdle()
    assertNull(viewModel.notice.value)

    queue.enqueue("d1", drill())
    advanceUntilIdle()

    assertEquals(listOf("d1"), fake.publishedListingIds)
    assertTrue(queue.pending.value.isEmpty())
    assertEquals(ListingSyncNotice(1, 0), viewModel.notice.value)
  }

  @Test
  fun removingThePublishedDrafts_startsNoOtherPass_andTellsOnce() = runTest {
    queue.enqueue("d1", drill())
    val viewModel = publisher()
    val notices = mutableListOf<ListingSyncNotice?>()
    backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
      viewModel.notice.toList(notices)
    }

    // Removing d1 makes the queue emit again, without any draft left to try.
    advanceUntilIdle()

    assertEquals(listOf("d1"), attemptedIds())
    assertEquals(listOf(null, ListingSyncNotice(1, 0)), notices)
  }

  @Test
  fun draftSavedDuringAPass_isPublishedOnceAfterIt_andNoDraftIsPublishedTwice() = runTest {
    queue.enqueue("d1", drill())
    val gate = CompletableDeferred<Unit>()
    fake.gate = gate
    val viewModel = publisher()
    runCurrent()
    assertEquals(listOf("d1"), attemptedIds())

    queue.enqueue("d2", tutoring)
    runCurrent()
    // The second draft waits for the pass in progress.
    assertEquals(listOf("d1"), attemptedIds())

    gate.complete(Unit)
    advanceUntilIdle()

    assertEquals(listOf("d1", "d2"), attemptedIds())
    assertEquals(listOf("d1", "d2"), fake.publishedListingIds)
    assertEquals(listOf("d1", "d2"), fake.allListings.map { it.listingId })
    assertTrue(queue.pending.value.isEmpty())
    assertEquals(ListingSyncNotice(1, 0), viewModel.notice.value)
  }

  @Test
  fun draftAlreadyPublishedUnderItsId_isNotPublishedAgain_andLeavesTheDevice() = runTest {
    // Published earlier, but the device never got the answer.
    fake.allListings = listOf(drill().saved("d1", emptyList(), ada, isPaused = false))
    queue.enqueue("d1", drill())

    val viewModel = publisher()
    advanceUntilIdle()

    assertEquals(listOf("d1"), fake.allListings.map { it.listingId })
    assertTrue(queue.pending.value.isEmpty())
    assertEquals(ListingSyncNotice(1, 0), viewModel.notice.value)
  }

  @Test
  fun goingOfflineDuringAPass_cancelsIt_keepsTheDraft_andRetriesWhenBackOnline() = runTest {
    queue.enqueue("d1", drill())
    val gate = CompletableDeferred<Unit>()
    fake.gate = gate
    val viewModel = publisher()
    runCurrent()

    connectivity.isOnline.value = false
    runCurrent()
    gate.complete(Unit)
    advanceUntilIdle()

    assertTrue(fake.publishedListingIds.isEmpty())
    assertEquals(listOf("d1"), pendingIds())
    assertNull(viewModel.notice.value)

    connectivity.isOnline.value = true
    advanceUntilIdle()

    assertEquals(listOf("d1"), fake.publishedListingIds)
    assertTrue(queue.pending.value.isEmpty())
    assertEquals(ListingSyncNotice(1, 0), viewModel.notice.value)
  }

  @Test
  fun signingOutDuringAPass_cancelsIt_andKeepsTheDraft() = runTest {
    queue.enqueue("d1", drill())
    val gate = CompletableDeferred<Unit>()
    fake.gate = gate
    val viewModel = publisher()
    runCurrent()

    viewModel.setSignedInUser(null)
    runCurrent()
    gate.complete(Unit)
    advanceUntilIdle()

    assertTrue(fake.publishedListingIds.isEmpty())
    assertEquals(listOf("d1"), pendingIds())
    assertNull(viewModel.notice.value)
  }

  @Test
  fun draftNeverAnswered_isKeptAfterTheTimeout_andCountedAsFailed() = runTest {
    queue.enqueue("d1", drill())
    queue.enqueue("d2", tutoring)
    listings.hangingIds += "d1"

    val viewModel = publisher()
    runCurrent()
    advanceTimeBy(timeoutMillis - 1)
    runCurrent()
    // Still waiting for d1: nothing told yet.
    assertEquals(listOf("d1"), attemptedIds())
    assertNull(viewModel.notice.value)

    advanceTimeBy(1)
    runCurrent()

    assertEquals(listOf("d1", "d2"), attemptedIds())
    assertEquals(listOf("d1"), pendingIds())
    assertEquals(listOf("d2"), fake.publishedListingIds)
    assertEquals(ListingSyncNotice(published = 1, failed = 1), viewModel.notice.value)
  }

  @Test
  fun timedOutDraft_isTriedAgainWhenTheConnectionReturns() = runTest {
    queue.enqueue("d1", drill())
    listings.hangingIds += "d1"
    val viewModel = publisher()
    advanceUntilIdle()
    assertEquals(ListingSyncNotice(0, 1), viewModel.notice.value)

    listings.hangingIds.clear()
    connectivity.isOnline.value = false
    advanceUntilIdle()
    connectivity.isOnline.value = true
    advanceUntilIdle()

    assertEquals(listOf("d1", "d1"), attemptedIds())
    assertTrue(queue.pending.value.isEmpty())
    assertEquals(ListingSyncNotice(1, 0), viewModel.notice.value)
  }

  @Test
  fun pastAvailableDays_areLeftOutOfThePublishedListing() = runTest {
    val yesterday = today.minusDays(1)
    val later = today.plusDays(3)
    queue.enqueue("d1", drill(dates = setOf(yesterday, today, later)))
    queue.enqueue(
        "d2",
        tutoring.copy(availableDates = setOf(yesterday, later)),
    )

    publisher()
    advanceUntilIdle()

    assertEquals(
        listOf(setOf(today, later), setOf(later)),
        listings.attempts.map { it.second.availableDates },
    )
    assertEquals(
        listOf(ItemListing::class, ServiceListing::class),
        listings.attempts.map { it.second::class },
    )
  }

  @Test
  fun clearNotice_forgetsTheLastOutcome() = runTest {
    queue.enqueue("d1", drill())
    val viewModel = publisher()
    advanceUntilIdle()
    assertEquals(ListingSyncNotice(1, 0), viewModel.notice.value)

    viewModel.clearNotice()

    assertNull(viewModel.notice.value)
  }

  @Test
  fun changes_areSavedKeptOrDropped_once_andTold() = runTest {
    queue.enqueueChange("paused", paused = true)
    queue.enqueueChange("resumed", paused = false)
    queue.enqueueChange("deleted", delete = true)
    queue.enqueueChange("unchanged")
    queue.enqueueChange("gone", paused = true)
    queue.enqueueChange("failing", paused = true)
    queue.enqueueChange("hanging", delete = true)
    queue.ownerUid = bob
    queue.enqueueChange("bobs", paused = true)
    listings.changeFailures["gone"] =
        FirebaseFirestoreException("Gone", FirebaseFirestoreException.Code.NOT_FOUND)
    listings.changeFailures["failing"] = IOException("Unavailable")
    listings.hangingIds += "hanging"

    val viewModel = publisher()
    advanceUntilIdle()

    // "unchanged" has nothing to save, and "gone" was deleted elsewhere.
    assertEquals(listOf("paused" to true, "resumed" to false), fake.pauseCalls)
    assertEquals(listOf("deleted"), fake.deletedListingIds)
    assertEquals(listOf("failing", "hanging", "bobs"), queue.changes.value.map { it.listingId })
    val notice = ListingSyncNotice(0, 0, changesSaved = 4, changesFailed = 2, changesDropped = 1)
    assertEquals(notice, viewModel.notice.value)

    // Kept changes are not tried again in the same session, only once back online.
    val tried = listings.changeAttempts.toList()
    queue.ownerUid = ada
    queue.enqueueChange("later", paused = true)
    // A kept change merged with a later one is a new change, tried at once.
    queue.enqueueChange("failing", delete = true)
    advanceUntilIdle()
    assertEquals(tried + "later" + "failing", listings.changeAttempts)

    listings.changeFailures.clear()
    listings.hangingIds.clear()
    connectivity.isOnline.value = false
    advanceUntilIdle()
    connectivity.isOnline.value = true
    advanceUntilIdle()

    assertEquals(listOf("bobs"), queue.changes.value.map { it.listingId })
    assertEquals(listOf("deleted", "hanging", "failing"), fake.deletedListingIds)
    assertEquals(ListingSyncNotice(0, 0, changesSaved = 2), viewModel.notice.value)
  }

  @Test
  fun changeReplacedWhileItIsSaved_isSavedAfterIt_inOrder() = runTest {
    queue.enqueueChange("drill", paused = true)
    val gate = CompletableDeferred<Unit>()
    fake.gate = gate
    val viewModel = publisher()
    runCurrent()
    assertEquals(listOf("drill"), listings.changeAttempts)

    // The owner resumes while the pause is being saved: the detail screen queues the resume.
    queue.enqueueChange("drill", paused = false)
    gate.complete(Unit)
    advanceUntilIdle()

    assertEquals(listOf("drill" to true, "drill" to false), fake.pauseCalls)
    assertTrue(queue.changes.value.isEmpty())
    assertEquals(ListingSyncNotice(0, 0, changesSaved = 1), viewModel.notice.value)
  }

  @Test
  fun edits_areSavedBeforeTheirPause_orDroppedWhenTheirListingChangedOrWentAway() = runTest {
    val stored = listOf("edited", "changed", "failing").map { drill().copy(listingId = it) }
    fake.allListings = stored
    fun edit(id: String) = drill("Cordless drill").copy(listingId = id)
    queue.enqueueChange("edited", paused = true, edit = edit("edited"), base = stored[0])
    queue.enqueueChange("changed", edit = edit("changed"), base = stored[1].copy(price = 9.0))
    queue.enqueueChange("gone", edit = edit("gone"), base = drill().copy(listingId = "gone"))
    queue.enqueueChange("failing", edit = edit("failing"), base = stored[2])
    queue.enqueueChange("deleted", edit = edit("deleted"), base = drill())
    queue.enqueueChange("deleted", delete = true)
    listings.changeFailures["failing"] = IOException("Unavailable")

    val viewModel = publisher()
    advanceUntilIdle()

    // Paused after the edit, which would otherwise have resumed it.
    val saved = edit("edited").withPaused(true)
    assertEquals(listOf(saved, stored[1], stored[2]), fake.allListings)
    assertEquals(listOf("deleted"), fake.deletedListingIds)
    assertEquals(listOf("failing"), queue.changes.value.map { it.listingId })
    // Saved, failed, dropped as deleted and dropped as changed elsewhere.
    assertEquals(ListingSyncNotice(0, 0, 2, 1, 1, 1), viewModel.notice.value)
  }

  @Test
  fun draftWithoutAPhoto_isRemovedWithoutPublishing_andTold() = runTest {
    queue.enqueue("d1", drill())
    queue.enqueue("bare", tutoring.copy(imagePaths = emptyList()))

    val viewModel = publisher()
    advanceUntilIdle()

    assertEquals(listOf("d1"), attemptedIds())
    assertEquals(listOf("d1"), fake.publishedListingIds)
    assertTrue(queue.pending.value.isEmpty())
    assertEquals(ListingSyncNotice(1, 0, draftsWithoutPhoto = 1), viewModel.notice.value)
  }

  @Test
  fun editWithoutAPhoto_isDropped_butItsPauseIsSaved_andTold() = runTest {
    val stored = listOf("paused", "bare", "failing").map { drill().copy(listingId = it) }
    fake.allListings = stored
    fun bareEdit(id: String) =
        drill("Cordless drill").copy(listingId = id, imagePaths = emptyList())
    queue.enqueueChange("paused", paused = true, edit = bareEdit("paused"), base = stored[0])
    queue.enqueueChange("bare", edit = bareEdit("bare"), base = stored[1])
    queue.enqueueChange("failing", paused = true, edit = bareEdit("failing"), base = stored[2])
    listings.changeFailures["failing"] = IOException("Unavailable")

    val viewModel = publisher()
    advanceUntilIdle()

    // No edit reached the repository: only the two pauses were tried.
    assertEquals(listOf("paused", "failing"), listings.changeAttempts)
    assertEquals(listOf(stored[0].withPaused(true), stored[1], stored[2]), fake.allListings)
    // A pause that failed keeps its change, to be tried again.
    assertEquals(listOf("failing"), queue.changes.value.map { it.listingId })
    val notice = ListingSyncNotice(0, 0, changesFailed = 1, editsWithoutPhoto = 2)
    assertEquals(notice, viewModel.notice.value)
  }

  private companion object {
    // Every listing needs a photo, so the drafts and edits have one stored.
    val PHOTO_PATHS = listOf("listings/uid-ada/l1/images/0")
  }

  // ---- A draft refused for good (#714) ----

  /** A drill with [count] photos kept on the device, as a draft created offline has. */
  private fun drillWithPhotos(count: Int) =
      drill().copy(images = List(count) { mock<Uri>() }, imagePaths = emptyList())

  @Test
  fun aDraftTheRulesRefuse_isMarkedRefused_itsPhotosDeleted_andTheOthersStillPublished() = runTest {
    queue.enqueue("d1", drillWithPhotos(2))
    queue.enqueue("d2", tutoring)
    fake.refusedPublishIds += "d1"

    val viewModel = publisher()
    advanceUntilIdle()

    assertEquals(listOf("d1"), pendingIds())
    assertTrue(queue.pending.value.single().isRefused)
    assertEquals(listOf("d1" to 2), fake.deletedDraftPhotos)
    assertEquals(listOf("d2"), fake.publishedListingIds)
    assertEquals(
        ListingSyncNotice(published = 1, failed = 0, draftsRefused = 1),
        viewModel.notice.value,
    )
  }

  @Test
  fun aDraftTheAppsOwnChecksRefuse_isRefusedToo() = runTest {
    queue.enqueue("d1", drillWithPhotos(1))
    listings.publishErrors["d1"] =
        IllegalArgumentException("Enter a price between CHF 0 and 10,000")

    val viewModel = publisher()
    advanceUntilIdle()

    assertTrue(queue.pending.value.single().isRefused)
    assertEquals(listOf("d1" to 1), fake.deletedDraftPhotos)
    assertEquals(ListingSyncNotice(0, 0, draftsRefused = 1), viewModel.notice.value)
  }

  @Test
  fun aRefusedDraft_isNeverTriedAgain_onReconnecting_signingInAgain_orRestarting() = runTest {
    queue.enqueue("d1", drillWithPhotos(1))
    fake.refusedPublishIds += "d1"
    val viewModel = publisher()
    advanceUntilIdle()
    viewModel.clearNotice()

    connectivity.isOnline.value = false
    advanceUntilIdle()
    connectivity.isOnline.value = true
    advanceUntilIdle()
    viewModel.setSignedInUser(null)
    advanceUntilIdle()
    viewModel.setSignedInUser(ada)
    advanceUntilIdle()
    // The app starting again, with the draft read back from the device.
    val restarted = publisher()
    advanceUntilIdle()

    assertEquals(listOf("d1"), attemptedIds())
    assertEquals(listOf("d1"), pendingIds())
    assertNull(viewModel.notice.value)
    assertNull(restarted.notice.value)
  }

  @Test
  fun aDraftRefusedBecauseTheUserSignedOut_isNotRefused() = runTest {
    queue.enqueue("d1", drillWithPhotos(1))
    // What the repository answers when the user signed out during the publish (#738).
    listings.publishErrors["d1"] =
        FirebaseFirestoreException(
            "Signed out during the request",
            FirebaseFirestoreException.Code.UNAUTHENTICATED,
        )
    val viewModel = publisher()
    advanceUntilIdle()

    assertFalse(queue.pending.value.single().isRefused)
    assertTrue(fake.deletedDraftPhotos.isEmpty())
    assertEquals(ListingSyncNotice(0, 1), viewModel.notice.value)
  }

  @Test
  fun aDraftThatFailsForAnotherReason_isNotRefused_andIsTriedAgainOnReconnecting() = runTest {
    queue.enqueue("d1", drillWithPhotos(1))
    listings.publishErrors["d1"] =
        FirebaseFirestoreException("Unavailable", FirebaseFirestoreException.Code.UNAVAILABLE)
    val viewModel = publisher()
    advanceUntilIdle()

    assertFalse(queue.pending.value.single().isRefused)
    assertTrue(fake.deletedDraftPhotos.isEmpty())
    assertEquals(ListingSyncNotice(0, 1), viewModel.notice.value)

    listings.publishErrors.clear()
    connectivity.isOnline.value = false
    advanceUntilIdle()
    connectivity.isOnline.value = true
    advanceUntilIdle()

    assertEquals(listOf("d1", "d1"), attemptedIds())
    assertTrue(queue.pending.value.isEmpty())
  }

  /**
   * Records every [publishListing] attempt, failing those whose id is in [failingIds], never
   * answering those whose id is in [hangingIds], and otherwise answering as [fake] does. Records
   * the ids of [setPaused], [deleteListing] and [applyQueuedEdit] in [changeAttempts] too, failing
   * with [changeFailures] or never answering the same way.
   */
  private class RecordingListingRepository(private val fake: FakeListingRepository) :
      ListingRepository by fake {
    val attempts = mutableListOf<Pair<String, Listing>>()
    val failingIds = mutableSetOf<String>()
    /** The error publishing each of these ids fails with. */
    val publishErrors = mutableMapOf<String, Exception>()
    val hangingIds = mutableSetOf<String>()
    val changeAttempts = mutableListOf<String>()
    val changeFailures = mutableMapOf<String, Exception>()

    override suspend fun publishListing(listingId: String, listing: Listing) {
      attempts += listingId to listing
      if (listingId in failingIds) throw IOException("Could not publish $listingId")
      publishErrors[listingId]?.let { throw it }
      if (listingId in hangingIds) awaitCancellation()
      fake.publishListing(listingId, listing)
    }

    override suspend fun setPaused(listingId: String, paused: Boolean) =
        answer(listingId) ?: fake.setPaused(listingId, paused)

    override suspend fun deleteListing(listingId: String) =
        answer(listingId) ?: fake.deleteListing(listingId)

    override suspend fun applyQueuedEdit(base: Listing, edit: Listing) =
        answer(edit.listingId!!) ?: fake.applyQueuedEdit(base, edit)

    private suspend fun answer(listingId: String): Result<Unit>? {
      changeAttempts += listingId
      if (listingId in hangingIds) awaitCancellation()
      return changeFailures[listingId]?.let { Result.failure(it) }
    }
  }
}
