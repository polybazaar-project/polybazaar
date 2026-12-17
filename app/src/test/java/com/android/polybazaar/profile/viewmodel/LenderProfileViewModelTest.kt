// Co-authored-by: GitHub Copilot CLI (Claude Haiku 5.5)
// Co-authored-by: Claude Code (Claude Opus 5.5)
package com.android.polybazaar.profile.viewmodel

import com.android.polybazaar.auth.model.User
import com.android.polybazaar.browse.viewmodel.BrowseListing
import com.android.polybazaar.error.model.AppError
import com.android.polybazaar.error.model.AppException
import com.android.polybazaar.listing.model.FakeListingRepository
import com.android.polybazaar.listing.model.ItemListing
import com.android.polybazaar.listing.model.Listing
import com.android.polybazaar.listing.model.ListingCategory
import com.android.polybazaar.listing.model.ListingRepository
import com.android.polybazaar.profile.model.FakeProfileRepository
import com.android.polybazaar.review.model.FakeTrustSummaryRepository
import com.android.polybazaar.review.model.RoleRating
import com.android.polybazaar.review.model.TrustSummary
import java.net.UnknownHostException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class LenderProfileViewModelTest {

  private val testDispatcher = StandardTestDispatcher()
  private lateinit var profiles: FakeProfileRepository
  private lateinit var listings: FakeListingRepository
  private lateinit var trustSummaries: FakeTrustSummaryRepository
  private lateinit var viewModel: LenderProfileViewModel

  private val lender = User(uid = "lender-1", email = "", username = "Lender", bio = "Tools")
  private val otherLender = User(uid = "lender-2", email = "", username = "Other")

  private val rated =
      TrustSummary(
          asLender = RoleRating(count = 12, average = 4.6),
          asRenter = RoleRating(count = 3, average = 4.8),
      )

  @Before
  fun setUp() {
    Dispatchers.setMain(testDispatcher)
    profiles =
        FakeProfileRepository(
            mapOf(lender.uid to lender, otherLender.uid to otherLender),
            strictPhotos = true,
        )
    listings =
        FakeListingRepository(
            allListings =
                listOf(
                    ItemListing(
                        ListingCategory.ITEM_TOOLS,
                        8.0,
                        "Bosch drill set",
                        "",
                        listingId = "drill",
                        ownerUid = lender.uid,
                    ),
                    ItemListing(
                        ListingCategory.ITEM_ELECTRONICS,
                        12.0,
                        "Mini projector",
                        "",
                        listingId = "projector",
                        ownerUid = otherLender.uid,
                    ),
                )
        )
    trustSummaries = FakeTrustSummaryRepository()
    viewModel = LenderProfileViewModel(profiles, listings, trustSummaries)
  }

  @After
  fun tearDown() {
    Dispatchers.resetMain()
  }

  @Test
  fun loadLender_showsProfileAndOnlyTheirListings() {
    viewModel.loadLender(lender.uid)
    testDispatcher.scheduler.advanceUntilIdle()

    val state = viewModel.uiState.value
    assertEquals(lender, state.profile)
    assertEquals(
        listOf(
            BrowseListing(
                id = "drill",
                title = "Bosch drill set",
                category = ListingCategory.ITEM_TOOLS,
                price = 8.0,
            )
        ),
        state.listings,
    )
    assertEquals(false, state.isLoading)
    assertNull(state.profileError)
    assertNull(state.listingsError)
  }

  // The owner still sees a paused listing in their Toolbox, but other users do not.
  @Test
  fun loadLender_hidesTheirPausedListings() {
    listings.allListings +=
        ItemListing(
            ListingCategory.ITEM_SPORTS,
            5.0,
            "Tent",
            "",
            listingId = "tent",
            ownerUid = lender.uid,
            isPaused = true,
        )

    viewModel.loadLender(lender.uid)
    testDispatcher.scheduler.advanceUntilIdle()

    assertEquals(listOf("drill"), viewModel.uiState.value.listings.map { it.id })
  }

  @Test
  fun loadLender_forAnotherLender_dropsThePreviousOne() {
    viewModel.loadLender(lender.uid)
    testDispatcher.scheduler.advanceUntilIdle()

    viewModel.loadLender(otherLender.uid)
    testDispatcher.scheduler.advanceUntilIdle()

    val state = viewModel.uiState.value
    assertEquals(otherLender, state.profile)
    assertEquals(listOf("projector"), state.listings.map { it.id })
  }

  @Test
  fun loadLender_listingsFinishBeforeProfile_staysLoadingUntilProfileArrives() {
    val profileArrives = CompletableDeferred<Unit>()
    profiles.gate = profileArrives
    viewModel.loadLender(lender.uid)
    testDispatcher.scheduler.advanceUntilIdle()

    // Listings are in, but the profile has not arrived: this must not look like a missing user.
    val waiting = viewModel.uiState.value
    assertTrue(waiting.isLoading)
    assertNull(waiting.profile)
    assertNull(waiting.profileError)
    assertEquals(listOf("drill"), waiting.listings.map { it.id })

    profileArrives.complete(Unit)
    testDispatcher.scheduler.advanceUntilIdle()

    val state = viewModel.uiState.value
    assertFalse(state.isLoading)
    assertEquals(lender, state.profile)
  }

  @Test
  fun loadLender_cancelledDelayedRequest_doesNotClearLoadingForTheNewLender() {
    val firstListings = CompletableDeferred<Unit>()
    val secondListings = CompletableDeferred<Unit>()
    listings.gate = firstListings
    viewModel.loadLender(lender.uid)
    testDispatcher.scheduler.advanceUntilIdle()

    listings.gate = secondListings
    viewModel.loadLender(otherLender.uid)
    testDispatcher.scheduler.advanceUntilIdle()

    // The first request was cancelled while it waited; it must not end the new request's loading.
    assertEquals(otherLender, viewModel.uiState.value.profile)
    assertTrue(viewModel.uiState.value.isLoading)

    secondListings.complete(Unit)
    testDispatcher.scheduler.advanceUntilIdle()

    val state = viewModel.uiState.value
    assertEquals(false, state.isLoading)
    assertEquals(listOf("projector"), state.listings.map { it.id })
  }

  @Test
  fun loadLender_whenListingsFail_setsErrorAndKeepsProfile() {
    listings.failure = UnknownHostException("offline")

    viewModel.loadLender(lender.uid)
    testDispatcher.scheduler.advanceUntilIdle()

    val state = viewModel.uiState.value
    assertEquals(lender, state.profile)
    assertTrue(state.listings.isEmpty())
    assertTrue(state.listingsError is AppError)
    assertEquals(false, state.isLoading)
  }

  @Test
  fun loadLender_whenProfileFails_setsError() {
    profiles.failingUids += lender.uid

    viewModel.loadLender(lender.uid)
    testDispatcher.scheduler.advanceUntilIdle()

    assertNull(viewModel.uiState.value.profile)
    assertTrue(viewModel.uiState.value.profileError is AppError)
    // The listings answered fine: their part of the state has no error.
    assertNull(viewModel.uiState.value.listingsError)
    assertEquals(listOf("drill"), viewModel.uiState.value.listings.map { it.id })
  }

  // Offline, a summary missing from the cache may never arrive: the profile must not wait for it.
  @Test
  fun loadLender_summaryNotYetArrived_showsProfileWhileRatingsLoad() {
    trustSummaries.pendingFirstValue = CompletableDeferred()

    viewModel.loadLender(lender.uid)
    testDispatcher.scheduler.advanceUntilIdle()

    val state = viewModel.uiState.value
    assertFalse(state.trustSummaryLoaded)
    assertNull(state.trustSummary)
    assertNull(state.trustSummaryError)
    assertEquals(lender, state.profile)
    assertEquals(listOf("drill"), state.listings.map { it.id })
    assertFalse(state.isLoading)
  }

  @Test
  fun loadLender_nobodyRatedThem_loadsAnEmptySummary() {
    viewModel.loadLender(lender.uid)
    testDispatcher.scheduler.advanceUntilIdle()

    val state = viewModel.uiState.value
    assertTrue(state.trustSummaryLoaded)
    assertEquals(TrustSummary.NONE, state.trustSummary)
    assertEquals(0, state.trustSummary?.asLender?.count)
    assertEquals(0, state.trustSummary?.asRenter?.count)
    assertNull(state.trustSummaryError)
  }

  @Test
  fun loadLender_ratedInBothRoles_showsBothAverages() {
    trustSummaries.summaryOf(lender.uid).value = rated

    viewModel.loadLender(lender.uid)
    testDispatcher.scheduler.advanceUntilIdle()

    val state = viewModel.uiState.value
    assertTrue(state.trustSummaryLoaded)
    assertEquals(rated, state.trustSummary)
  }

  @Test
  fun loadLender_summaryChangesWhileOpen_followsIt() {
    trustSummaries.summaryOf(lender.uid).value = rated
    viewModel.loadLender(lender.uid)
    testDispatcher.scheduler.advanceUntilIdle()

    val newReview = rated.copy(asLender = RoleRating(count = 13, average = 4.5))
    trustSummaries.summaryOf(lender.uid).value = newReview
    testDispatcher.scheduler.advanceUntilIdle()

    assertEquals(newReview, viewModel.uiState.value.trustSummary)
  }

  @Test
  fun loadLender_whenSummaryFails_hidesOnlyTheRatings() {
    trustSummaries.observeFailure = AppException(AppError.PERMISSION_DENIED)

    viewModel.loadLender(lender.uid)
    testDispatcher.scheduler.advanceUntilIdle()

    val state = viewModel.uiState.value
    assertEquals(AppError.PERMISSION_DENIED, state.trustSummaryError)
    assertTrue(state.trustSummaryLoaded)
    assertNull(state.trustSummary)
    assertNull(state.profileError)
    assertNull(state.listingsError)
    assertEquals(lender, state.profile)
    assertEquals(listOf("drill"), state.listings.map { it.id })
    assertFalse(state.isLoading)
  }

  @Test
  fun loadLender_whenProfileFails_stillLoadsTheSummary() {
    profiles.failingUids += lender.uid
    trustSummaries.summaryOf(lender.uid).value = rated

    viewModel.loadLender(lender.uid)
    testDispatcher.scheduler.advanceUntilIdle()

    val state = viewModel.uiState.value
    assertEquals(AppError.NETWORK, state.profileError)
    assertEquals(rated, state.trustSummary)
    assertTrue(state.trustSummaryLoaded)
    assertNull(state.trustSummaryError)
  }

  @Test
  fun loadLender_forAnotherLender_followsOnlyTheirSummary() {
    trustSummaries.summaryOf(lender.uid).value = rated
    val otherRated =
        TrustSummary(asLender = RoleRating(count = 1, average = 3.0), asRenter = RoleRating.NONE)
    trustSummaries.summaryOf(otherLender.uid).value = otherRated
    viewModel.loadLender(lender.uid)
    testDispatcher.scheduler.advanceUntilIdle()

    viewModel.loadLender(otherLender.uid)
    testDispatcher.scheduler.advanceUntilIdle()
    // A late change for the first lender must not replace the second one's ratings.
    trustSummaries.summaryOf(lender.uid).value = TrustSummary.NONE
    testDispatcher.scheduler.advanceUntilIdle()

    assertEquals(otherRated, viewModel.uiState.value.trustSummary)
    assertEquals(listOf(lender.uid, otherLender.uid), trustSummaries.observedUids)
  }

  @Test
  fun loadLender_forAnotherLender_dropsThePreviousRatingsAtOnce() {
    trustSummaries.summaryOf(lender.uid).value = rated
    viewModel.loadLender(lender.uid)
    testDispatcher.scheduler.advanceUntilIdle()

    trustSummaries.pendingFirstValue = CompletableDeferred()
    viewModel.loadLender(otherLender.uid)
    testDispatcher.scheduler.advanceUntilIdle()

    // The second lender has not answered yet: the first one's ratings must not flash under them.
    val state = viewModel.uiState.value
    assertNull(state.trustSummary)
    assertFalse(state.trustSummaryLoaded)
  }

  @Test
  fun loadLender_asksForTheLoadedUsersSummary() {
    viewModel.loadLender(lender.uid)
    testDispatcher.scheduler.advanceUntilIdle()

    assertEquals(listOf(lender.uid), trustSummaries.observedUids)
  }

  // --- Profile and listings errors kept apart (#245) ---

  /**
   * Makes [lender]'s profile stream emit them, then fail offline once the test completes the
   * returned deferred, like a Firestore listener ended after its first snapshot.
   */
  private fun profileFailsLater(): CompletableDeferred<Unit> {
    val failNow = CompletableDeferred<Unit>()
    profiles.observations = {
      flow {
        emit(lender)
        failNow.await()
        throw UnknownHostException("offline")
      }
    }
    return failNow
  }

  @Test
  fun loadLender_profileFailsAfterListingsLoaded_keepsTheProfileAndTheListings() {
    listings.allListings = listingsWithPhotos(lender.uid, "drill" to listOf("listings/drill/0"))
    val drillPhoto = byteArrayOf(7)
    listings.images["listings/drill/0"] = drillPhoto
    val failNow = profileFailsLater()
    viewModel.loadLender(lender.uid)
    testDispatcher.scheduler.advanceUntilIdle()
    assertEquals(listOf("drill"), viewModel.uiState.value.listings.map { it.id })

    failNow.complete(Unit)
    testDispatcher.scheduler.advanceUntilIdle()

    val state = viewModel.uiState.value
    assertEquals(lender, state.profile)
    assertEquals(listOf("drill"), state.listings.map { it.id })
    assertSame(drillPhoto, state.photos["listings/drill/0"])
    assertNull(state.listingsError)
    assertEquals(AppError.NETWORK, state.profileError)
    assertFalse(state.isLoading)
  }

  @Test
  fun loadLender_profileFailsAfterItsFirstValueWhileListingsLoad_showsTheListingsOnceRead() {
    val listingsArrive = CompletableDeferred<Unit>()
    listings.gate = listingsArrive
    profileFailsLater().complete(Unit)
    viewModel.loadLender(lender.uid)
    testDispatcher.scheduler.advanceUntilIdle()

    // The profile already failed, but the listings have not answered yet.
    val waiting = viewModel.uiState.value
    assertEquals(lender, waiting.profile)
    assertEquals(AppError.NETWORK, waiting.profileError)
    assertTrue(waiting.isLoading)

    listingsArrive.complete(Unit)
    testDispatcher.scheduler.advanceUntilIdle()

    val state = viewModel.uiState.value
    assertEquals(listOf("drill"), state.listings.map { it.id })
    assertNull(state.listingsError)
    assertEquals(lender, state.profile)
    assertFalse(state.isLoading)
  }

  @Test
  fun loadLender_whenListingsFail_theProfileKeepsUpdatingWithNoProfileError() {
    listings.failure = UnknownHostException("offline")
    viewModel.loadLender(lender.uid)
    testDispatcher.scheduler.advanceUntilIdle()

    profiles.users += lender.uid to lender.copy(bio = "New bio")
    testDispatcher.scheduler.advanceUntilIdle()

    val state = viewModel.uiState.value
    assertEquals("New bio", state.profile?.bio)
    assertEquals(AppError.NETWORK, state.listingsError)
    assertNull(state.profileError)
  }

  @Test
  fun loadLender_whenProfileAndListingsBothFail_setsBothErrors() {
    profiles.failingUids += lender.uid
    listings.failure = AppException(AppError.PERMISSION_DENIED)

    viewModel.loadLender(lender.uid)
    testDispatcher.scheduler.advanceUntilIdle()

    val state = viewModel.uiState.value
    assertNull(state.profile)
    assertEquals(AppError.NETWORK, state.profileError)
    assertEquals(AppError.PERMISSION_DENIED, state.listingsError)
    assertFalse(state.isLoading)
  }

  @Test
  fun loadLender_sameLenderAfterALateProfileFailure_loadsAgain() {
    profileFailsLater().complete(Unit)
    viewModel.loadLender(lender.uid)
    testDispatcher.scheduler.advanceUntilIdle()
    assertEquals(AppError.NETWORK, viewModel.uiState.value.profileError)

    profiles.observations = null
    viewModel.loadLender(lender.uid)
    testDispatcher.scheduler.advanceUntilIdle()

    val state = viewModel.uiState.value
    assertEquals(2, profiles.lookups[lender.uid])
    assertEquals(lender, state.profile)
    assertNull(state.profileError)
    assertNull(state.listingsError)
    assertEquals(listOf("drill"), state.listings.map { it.id })
  }

  @Test
  fun loadLender_anotherLenderAfterBothFailed_startsWithNoError() {
    profiles.failingUids += lender.uid
    listings.failure = UnknownHostException("offline")
    viewModel.loadLender(lender.uid)
    testDispatcher.scheduler.advanceUntilIdle()

    listings.failure = null
    viewModel.loadLender(otherLender.uid)
    testDispatcher.scheduler.advanceUntilIdle()

    val state = viewModel.uiState.value
    assertEquals(otherLender, state.profile)
    assertEquals(listOf("projector"), state.listings.map { it.id })
    assertNull(state.profileError)
    assertNull(state.listingsError)
  }

  // --- Photos (#239) ---

  private val lenderPhotoPath = "profile_photos/${lender.uid}"
  private val lenderPhoto = byteArrayOf(1, 2, 3)

  /** Gives [lender] a profile photo at [lenderPhotoPath] holding [lenderPhoto]. */
  private fun giveTheLenderAPhoto() {
    profiles.users += lender.uid to lender.copy(photoPath = lenderPhotoPath)
    profiles.photos[lenderPhotoPath] = lenderPhoto
  }

  /** A tool listing of [owner] per item, titled and identified by its id, with its photo paths. */
  private fun listingsWithPhotos(owner: String, vararg items: Pair<String, List<String>>) =
      items.map { (id, paths) ->
        ItemListing(
            ListingCategory.ITEM_TOOLS,
            8.0,
            id,
            "",
            listingId = id,
            ownerUid = owner,
            imagePaths = paths,
        )
      }

  @Test
  fun loadLender_withAProfilePhoto_showsIt() {
    giveTheLenderAPhoto()

    viewModel.loadLender(lender.uid)
    testDispatcher.scheduler.advanceUntilIdle()

    assertSame(lenderPhoto, viewModel.uiState.value.photo)
    assertEquals(listOf(lenderPhotoPath), profiles.loadedPhotoPaths)
  }

  @Test
  fun loadLender_withoutAProfilePhoto_downloadsNothingAndKeepsTheDefault() {
    viewModel.loadLender(lender.uid)
    testDispatcher.scheduler.advanceUntilIdle()

    assertNull(viewModel.uiState.value.photo)
    assertTrue(profiles.loadedPhotoPaths.isEmpty())
  }

  @Test
  fun loadLender_whenTheProfilePhotoFails_keepsTheDefaultWithNoError() {
    giveTheLenderAPhoto()
    profiles.photoFailure = UnknownHostException("offline")

    viewModel.loadLender(lender.uid)
    testDispatcher.scheduler.advanceUntilIdle()

    val state = viewModel.uiState.value
    assertNull(state.photo)
    assertNull(state.profileError)
    assertEquals(lender.uid, state.profile?.uid)
    assertEquals(listOf("drill"), state.listings.map { it.id })
    assertFalse(state.isLoading)
  }

  @Test
  fun profilePhotoChangedWhileOpen_downloadsTheNewOne() {
    giveTheLenderAPhoto()
    viewModel.loadLender(lender.uid)
    testDispatcher.scheduler.advanceUntilIdle()

    val newPath = "profile_photos/${lender.uid}-2"
    val newPhoto = byteArrayOf(4, 5)
    profiles.photos[newPath] = newPhoto
    profiles.users += lender.uid to lender.copy(photoPath = newPath)
    testDispatcher.scheduler.advanceUntilIdle()

    assertSame(newPhoto, viewModel.uiState.value.photo)
    assertEquals(listOf(lenderPhotoPath, newPath), profiles.loadedPhotoPaths)
  }

  @Test
  fun profileChangedWhileOpen_withTheSamePhoto_doesNotDownloadItAgain() {
    giveTheLenderAPhoto()
    viewModel.loadLender(lender.uid)
    testDispatcher.scheduler.advanceUntilIdle()

    profiles.users += lender.uid to lender.copy(photoPath = lenderPhotoPath, bio = "New bio")
    testDispatcher.scheduler.advanceUntilIdle()

    val state = viewModel.uiState.value
    assertEquals("New bio", state.profile?.bio)
    assertSame(lenderPhoto, state.photo)
    assertEquals(listOf(lenderPhotoPath), profiles.loadedPhotoPaths)
  }

  @Test
  fun profilePhotoRemovedWhileOpen_showsTheDefaultAgain() {
    giveTheLenderAPhoto()
    viewModel.loadLender(lender.uid)
    testDispatcher.scheduler.advanceUntilIdle()
    assertNotNull(viewModel.uiState.value.photo)

    profiles.users += lender.uid to lender.copy(photoPath = null)
    testDispatcher.scheduler.advanceUntilIdle()

    assertNull(viewModel.uiState.value.photo)
    assertEquals(listOf(lenderPhotoPath), profiles.loadedPhotoPaths)
  }

  @Test
  fun profilePhotoChangedDuringItsDownload_showsOnlyTheNewOne() {
    giveTheLenderAPhoto()
    val firstDownload = CompletableDeferred<Unit>()
    profiles.photoGates[lenderPhotoPath] = firstDownload
    viewModel.loadLender(lender.uid)
    testDispatcher.scheduler.advanceUntilIdle()

    val newPath = "profile_photos/${lender.uid}-2"
    val newPhoto = byteArrayOf(4, 5)
    profiles.photos[newPath] = newPhoto
    profiles.users += lender.uid to lender.copy(photoPath = newPath)
    testDispatcher.scheduler.advanceUntilIdle()
    // The old download, cancelled while it waited, must not overwrite the new photo.
    firstDownload.complete(Unit)
    testDispatcher.scheduler.advanceUntilIdle()

    assertSame(newPhoto, viewModel.uiState.value.photo)
  }

  @Test
  fun profilePhotoChangedWhileOpen_dropsTheOldOneWhileTheNewOneDownloads() {
    giveTheLenderAPhoto()
    viewModel.loadLender(lender.uid)
    testDispatcher.scheduler.advanceUntilIdle()

    val newPath = "profile_photos/${lender.uid}-2"
    val newPhoto = byteArrayOf(4, 5)
    profiles.photos[newPath] = newPhoto
    val download = CompletableDeferred<Unit>()
    profiles.photoGates[newPath] = download
    profiles.users += lender.uid to lender.copy(photoPath = newPath)
    testDispatcher.scheduler.advanceUntilIdle()

    assertNull(viewModel.uiState.value.photo)
    download.complete(Unit)
    testDispatcher.scheduler.advanceUntilIdle()
    assertSame(newPhoto, viewModel.uiState.value.photo)
  }

  @Test
  fun profilePhotoChangedWhileOpen_whenTheNewOneFails_showsTheDefaultNotTheOldOne() {
    giveTheLenderAPhoto()
    viewModel.loadLender(lender.uid)
    testDispatcher.scheduler.advanceUntilIdle()
    assertSame(lenderPhoto, viewModel.uiState.value.photo)

    profiles.photoFailure = UnknownHostException("offline")
    profiles.users += lender.uid to lender.copy(photoPath = "profile_photos/${lender.uid}-2")
    testDispatcher.scheduler.advanceUntilIdle()

    val state = viewModel.uiState.value
    assertNull(state.photo)
    assertNull(state.profileError)
  }

  @Test
  fun loadLender_forAnotherLender_dropsThePreviousProfilePhoto() {
    giveTheLenderAPhoto()
    viewModel.loadLender(lender.uid)
    testDispatcher.scheduler.advanceUntilIdle()
    assertSame(lenderPhoto, viewModel.uiState.value.photo)

    viewModel.loadLender(otherLender.uid)
    testDispatcher.scheduler.advanceUntilIdle()

    assertEquals(otherLender, viewModel.uiState.value.profile)
    assertNull(viewModel.uiState.value.photo)
  }

  @Test
  fun loadLender_forAnotherLender_whileThePreviousPhotoDownloads_neverShowsIt() {
    giveTheLenderAPhoto()
    val download = CompletableDeferred<Unit>()
    profiles.photoGates[lenderPhotoPath] = download
    viewModel.loadLender(lender.uid)
    testDispatcher.scheduler.advanceUntilIdle()

    viewModel.loadLender(otherLender.uid)
    testDispatcher.scheduler.advanceUntilIdle()
    download.complete(Unit)
    testDispatcher.scheduler.advanceUntilIdle()

    val state = viewModel.uiState.value
    assertEquals(otherLender, state.profile)
    assertNull(state.photo)
    assertNull(state.profileError)
  }

  @Test
  fun loadLender_downloadsTheFirstPhotoOfEachShownListing() {
    val drillPhoto = byteArrayOf(7)
    val sawPhoto = byteArrayOf(8)
    listings.allListings =
        listingsWithPhotos(
            lender.uid,
            "drill" to listOf("listings/drill/0", "listings/drill/1"),
            "saw" to listOf("listings/saw/0"),
            "tape" to emptyList(),
        )
    listings.images["listings/drill/0"] = drillPhoto
    listings.images["listings/saw/0"] = sawPhoto

    viewModel.loadLender(lender.uid)
    testDispatcher.scheduler.advanceUntilIdle()

    val state = viewModel.uiState.value
    assertEquals(listOf("drill", "saw", "tape"), state.listings.map { it.id })
    assertEquals(setOf("listings/drill/0", "listings/saw/0"), state.photos.keys)
    assertSame(drillPhoto, state.photos["listings/drill/0"])
    assertSame(sawPhoto, state.photos["listings/saw/0"])
    assertEquals(
        listOf("listings/drill/0", "listings/saw/0"),
        listings.loadedImagePaths.sorted(),
    )
  }

  @Test
  fun loadLender_doesNotDownloadThePhotoOfAPausedListing_norOneSharedPathTwice() {
    listings.allListings =
        listingsWithPhotos(
            lender.uid,
            "drill" to listOf("listings/shared/0"),
            "saw" to listOf("listings/shared/0"),
        ) +
            ItemListing(
                ListingCategory.ITEM_SPORTS,
                5.0,
                "Tent",
                "",
                listingId = "tent",
                ownerUid = lender.uid,
                isPaused = true,
                imagePaths = listOf("listings/tent/0"),
            )

    viewModel.loadLender(lender.uid)
    testDispatcher.scheduler.advanceUntilIdle()

    assertEquals(listOf("listings/shared/0"), listings.loadedImagePaths)
    assertEquals(setOf("listings/shared/0"), viewModel.uiState.value.photos.keys)
  }

  @Test
  fun loadLender_whenListingPhotosFail_keepsThePlaceholdersWithNoError() {
    listings.allListings = listingsWithPhotos(lender.uid, "drill" to listOf("listings/drill/0"))
    listings.imageFailure = UnknownHostException("offline")

    viewModel.loadLender(lender.uid)
    testDispatcher.scheduler.advanceUntilIdle()

    val state = viewModel.uiState.value
    assertTrue(state.photos.isEmpty())
    assertNull(state.listingsError)
    assertEquals(listOf("drill"), state.listings.map { it.id })
    assertEquals(lender, state.profile)
    assertFalse(state.isLoading)
  }

  @Test
  fun loadLender_forAnotherLender_whileListingPhotosDownload_neverShowsThem() {
    listings.allListings =
        listingsWithPhotos(lender.uid, "drill" to listOf("listings/drill/0")) +
            listingsWithPhotos(otherLender.uid, "projector" to listOf("listings/projector/0"))
    listings.images["listings/drill/0"] = byteArrayOf(7)
    listings.images["listings/projector/0"] = byteArrayOf(9)
    val downloads = CompletableDeferred<Unit>()
    listings.imageGate = downloads
    viewModel.loadLender(lender.uid)
    testDispatcher.scheduler.advanceUntilIdle()

    viewModel.loadLender(otherLender.uid)
    testDispatcher.scheduler.advanceUntilIdle()
    downloads.complete(Unit)
    testDispatcher.scheduler.advanceUntilIdle()

    val state = viewModel.uiState.value
    assertEquals(listOf("projector"), state.listings.map { it.id })
    assertEquals(setOf("listings/projector/0"), state.photos.keys)
  }

  // --- Coming back to the same lender (#240) ---
  // The screen calls loadLender every time it comes back into view (back from a listing, or after
  // a rotation).

  @Test
  fun loadLender_sameLenderAlreadyLoaded_keepsTheStateWhileTheListingsAreReadAgain() {
    giveTheLenderAPhoto()
    listings.allListings = listingsWithPhotos(lender.uid, "drill" to listOf("listings/drill/0"))
    listings.images["listings/drill/0"] = byteArrayOf(7)
    trustSummaries.summaryOf(lender.uid).value = rated
    viewModel.loadLender(lender.uid)
    testDispatcher.scheduler.advanceUntilIdle()
    val loaded = viewModel.uiState.value

    // The listings are read again in the background (held here), but nothing else is, and the
    // state stays the same meanwhile.
    listings.gate = CompletableDeferred()
    viewModel.loadLender(lender.uid)
    testDispatcher.scheduler.advanceUntilIdle()

    val state = viewModel.uiState.value
    assertSame(loaded, state)
    assertFalse(state.isLoading)
    assertEquals(lender.uid, state.profile?.uid)
    assertSame(lenderPhoto, state.photo)
    assertEquals(listOf("drill"), state.listings.map { it.id })
    assertEquals(setOf("listings/drill/0"), state.photos.keys)
    assertEquals(rated, state.trustSummary)
    assertEquals(mapOf(lender.uid to 1), profiles.lookups)
    assertEquals(listOf(lender.uid), trustSummaries.observedUids)
    assertEquals(listOf(lenderPhotoPath), profiles.loadedPhotoPaths)
    assertEquals(listOf("listings/drill/0"), listings.loadedImagePaths)
  }

  @Test
  fun loadLender_sameLenderStillLoading_keepsTheLoadGoing() {
    val profileArrives = CompletableDeferred<Unit>()
    profiles.gate = profileArrives
    viewModel.loadLender(lender.uid)
    testDispatcher.scheduler.advanceUntilIdle()

    viewModel.loadLender(lender.uid)
    testDispatcher.scheduler.advanceUntilIdle()

    // Not restarted: the listings already read are still there, and the profile is read once.
    val waiting = viewModel.uiState.value
    assertTrue(waiting.isLoading)
    assertEquals(listOf("drill"), waiting.listings.map { it.id })
    assertEquals(1, profiles.lookups[lender.uid])

    profileArrives.complete(Unit)
    testDispatcher.scheduler.advanceUntilIdle()

    val state = viewModel.uiState.value
    assertFalse(state.isLoading)
    assertEquals(lender, state.profile)
    assertNull(state.profileError)
    assertEquals(1, profiles.lookups[lender.uid])
    assertEquals(listOf(lender.uid), trustSummaries.observedUids)
  }

  @Test
  fun loadLender_sameLenderAgain_stillFollowsTheirProfileAndRatings() {
    viewModel.loadLender(lender.uid)
    testDispatcher.scheduler.advanceUntilIdle()
    viewModel.loadLender(lender.uid)
    testDispatcher.scheduler.advanceUntilIdle()

    // Edited while the user was on one of their listings.
    profiles.users += lender.uid to lender.copy(bio = "New bio")
    trustSummaries.summaryOf(lender.uid).value = rated
    testDispatcher.scheduler.advanceUntilIdle()

    val state = viewModel.uiState.value
    assertEquals("New bio", state.profile?.bio)
    assertEquals(rated, state.trustSummary)
    assertEquals(1, profiles.lookups[lender.uid])
  }

  // A failed photo is not an error, but coming back downloads it again (#730).
  @Test
  fun loadLender_sameLenderAfterTheProfilePhotoFailed_retriesIt() {
    giveTheLenderAPhoto()
    profiles.failingPhotoPaths += lenderPhotoPath
    viewModel.loadLender(lender.uid)
    testDispatcher.scheduler.advanceUntilIdle()

    // Back online: coming back downloads the photo again, without reading the profile again.
    profiles.failingPhotoPaths.clear()
    listings.gate = CompletableDeferred()
    viewModel.loadLender(lender.uid)
    testDispatcher.scheduler.advanceUntilIdle()

    val state = viewModel.uiState.value
    assertSame(lenderPhoto, state.photo)
    assertNull(state.profileError)
    assertEquals(lender.uid, state.profile?.uid)
    assertEquals(2, profiles.photoLoads[lenderPhotoPath])
    assertEquals(1, profiles.lookups[lender.uid])
    assertEquals(listOf(lender.uid), trustSummaries.observedUids)
    // A new read of the listings would still wait at the gate.
    assertFalse(state.isLoading)
    assertEquals(listOf("drill"), state.listings.map { it.id })
  }

  private val drillPhotoPath = "listings/drill/0"
  private val sawPhotoPath = "listings/saw/0"
  private val drillPhoto = byteArrayOf(7)
  private val sawPhoto = byteArrayOf(8)

  /** Gives [lender] two listings, "drill" and "saw", each with a photo the fake can download. */
  private fun giveTheLenderListingPhotos() {
    listings.allListings =
        listingsWithPhotos(
            lender.uid,
            "drill" to listOf(drillPhotoPath),
            "saw" to listOf(sawPhotoPath),
        )
    listings.images[drillPhotoPath] = drillPhoto
    listings.images[sawPhotoPath] = sawPhoto
  }

  @Test
  fun loadLender_sameLenderAfterTheListingPhotosFailed_retriesThem() {
    giveTheLenderListingPhotos()
    listings.imageFailure = UnknownHostException("offline")
    viewModel.loadLender(lender.uid)
    testDispatcher.scheduler.advanceUntilIdle()
    assertTrue(viewModel.uiState.value.photos.isEmpty())

    // Back online: the photos are retried once the listings are read again, with no loading state.
    listings.imageFailure = null
    val reread = CompletableDeferred<Unit>()
    listings.gate = reread
    viewModel.loadLender(lender.uid)
    testDispatcher.scheduler.advanceUntilIdle()
    assertFalse(viewModel.uiState.value.isLoading)
    reread.complete(Unit)
    testDispatcher.scheduler.advanceUntilIdle()

    val state = viewModel.uiState.value
    assertEquals(setOf(drillPhotoPath, sawPhotoPath), state.photos.keys)
    assertSame(drillPhoto, state.photos[drillPhotoPath])
    assertSame(sawPhoto, state.photos[sawPhotoPath])
    assertEquals(
        listOf(drillPhotoPath, drillPhotoPath, sawPhotoPath, sawPhotoPath),
        listings.loadedImagePaths.sorted(),
    )
    assertFalse(state.isLoading)
    assertNull(state.listingsError)
    assertEquals(listOf("drill", "saw"), state.listings.map { it.id })
    assertEquals(1, profiles.lookups[lender.uid])
    assertEquals(listOf(lender.uid), trustSummaries.observedUids)
  }

  @Test
  fun loadLender_sameLenderAfterOnlyTheListingPhotosFailed_retriesOnlyThem() {
    giveTheLenderAPhoto()
    giveTheLenderListingPhotos()
    listings.imageFailure = UnknownHostException("offline")
    viewModel.loadLender(lender.uid)
    testDispatcher.scheduler.advanceUntilIdle()
    assertSame(lenderPhoto, viewModel.uiState.value.photo)

    listings.imageFailure = null
    viewModel.loadLender(lender.uid)
    testDispatcher.scheduler.advanceUntilIdle()

    val state = viewModel.uiState.value
    assertSame(lenderPhoto, state.photo)
    assertEquals(setOf(drillPhotoPath, sawPhotoPath), state.photos.keys)
    assertEquals(1, profiles.photoLoads[lenderPhotoPath])
  }

  @Test
  fun loadLender_sameLenderAfterOnlyTheProfilePhotoFailed_retriesOnlyIt() {
    giveTheLenderAPhoto()
    giveTheLenderListingPhotos()
    profiles.failingPhotoPaths += lenderPhotoPath
    viewModel.loadLender(lender.uid)
    testDispatcher.scheduler.advanceUntilIdle()
    assertEquals(setOf(drillPhotoPath, sawPhotoPath), viewModel.uiState.value.photos.keys)

    profiles.failingPhotoPaths.clear()
    viewModel.loadLender(lender.uid)
    testDispatcher.scheduler.advanceUntilIdle()

    val state = viewModel.uiState.value
    assertSame(lenderPhoto, state.photo)
    assertEquals(setOf(drillPhotoPath, sawPhotoPath), state.photos.keys)
    assertEquals(listOf(drillPhotoPath, sawPhotoPath), listings.loadedImagePaths.sorted())
  }

  @Test
  fun loadLender_sameLenderStillOffline_changesNothingAndRetriesNextTime() {
    giveTheLenderAPhoto()
    giveTheLenderListingPhotos()
    profiles.failingPhotoPaths += lenderPhotoPath
    listings.imageFailure = UnknownHostException("offline")
    viewModel.loadLender(lender.uid)
    testDispatcher.scheduler.advanceUntilIdle()
    val offline = viewModel.uiState.value

    viewModel.loadLender(lender.uid)
    testDispatcher.scheduler.advanceUntilIdle()

    // Tried again, but the screen shows the same: no error, no loading, the placeholders.
    val state = viewModel.uiState.value
    assertEquals(offline, state)
    assertNull(state.profileError)
    assertNull(state.listingsError)
    assertFalse(state.isLoading)
    assertNull(state.photo)
    assertTrue(state.photos.isEmpty())
    assertEquals(2, profiles.photoLoads[lenderPhotoPath])
    assertEquals(
        listOf(drillPhotoPath, drillPhotoPath, sawPhotoPath, sawPhotoPath),
        listings.loadedImagePaths.sorted(),
    )

    // Still failed, so the next return tries again.
    profiles.failingPhotoPaths.clear()
    listings.imageFailure = null
    viewModel.loadLender(lender.uid)
    testDispatcher.scheduler.advanceUntilIdle()

    val online = viewModel.uiState.value
    assertSame(lenderPhoto, online.photo)
    assertEquals(setOf(drillPhotoPath, sawPhotoPath), online.photos.keys)
    assertEquals(3, profiles.photoLoads[lenderPhotoPath])
    assertEquals(3, listings.loadedImagePaths.count { it == drillPhotoPath })
    assertEquals(3, listings.loadedImagePaths.count { it == sawPhotoPath })
  }

  @Test
  fun loadLender_sameLenderTwiceWhileARetryRuns_retriesEachPhotoOnce() {
    giveTheLenderAPhoto()
    giveTheLenderListingPhotos()
    profiles.failingPhotoPaths += lenderPhotoPath
    listings.imageFailure = UnknownHostException("offline")
    viewModel.loadLender(lender.uid)
    testDispatcher.scheduler.advanceUntilIdle()

    profiles.failingPhotoPaths.clear()
    listings.imageFailure = null
    val retries = CompletableDeferred<Unit>()
    profiles.photoGates[lenderPhotoPath] = retries
    listings.imageGate = retries
    viewModel.loadLender(lender.uid)
    testDispatcher.scheduler.advanceUntilIdle()
    // Back again (a rotation, say) while the retries still wait.
    viewModel.loadLender(lender.uid)
    testDispatcher.scheduler.advanceUntilIdle()
    retries.complete(Unit)
    testDispatcher.scheduler.advanceUntilIdle()

    val state = viewModel.uiState.value
    assertSame(lenderPhoto, state.photo)
    assertEquals(setOf(drillPhotoPath, sawPhotoPath), state.photos.keys)
    assertEquals(2, profiles.photoLoads[lenderPhotoPath])
    assertEquals(
        listOf(drillPhotoPath, drillPhotoPath, sawPhotoPath, sawPhotoPath),
        listings.loadedImagePaths.sorted(),
    )
  }

  @Test
  fun loadLender_sameLenderWhileThePhotosStillDownload_doesNotRestartThem() {
    giveTheLenderAPhoto()
    giveTheLenderListingPhotos()
    val downloads = CompletableDeferred<Unit>()
    profiles.photoGates[lenderPhotoPath] = downloads
    listings.imageGate = downloads
    viewModel.loadLender(lender.uid)
    testDispatcher.scheduler.advanceUntilIdle()

    viewModel.loadLender(lender.uid)
    testDispatcher.scheduler.advanceUntilIdle()
    assertNull(viewModel.uiState.value.photo)
    downloads.complete(Unit)
    testDispatcher.scheduler.advanceUntilIdle()

    val state = viewModel.uiState.value
    assertSame(lenderPhoto, state.photo)
    assertEquals(setOf(drillPhotoPath, sawPhotoPath), state.photos.keys)
    assertEquals(1, profiles.photoLoads[lenderPhotoPath])
    assertEquals(listOf(drillPhotoPath, sawPhotoPath), listings.loadedImagePaths.sorted())
  }

  @Test
  fun loadLender_anotherLenderWhileARetryRuns_neverShowsTheFirstOnesPhotos() {
    giveTheLenderAPhoto()
    giveTheLenderListingPhotos()
    listings.allListings +=
        listingsWithPhotos(otherLender.uid, "projector" to listOf("listings/projector/0"))
    listings.images["listings/projector/0"] = byteArrayOf(9)
    profiles.failingPhotoPaths += lenderPhotoPath
    listings.imageFailure = UnknownHostException("offline")
    viewModel.loadLender(lender.uid)
    testDispatcher.scheduler.advanceUntilIdle()

    profiles.failingPhotoPaths.clear()
    listings.imageFailure = null
    val retries = CompletableDeferred<Unit>()
    profiles.photoGates[lenderPhotoPath] = retries
    listings.imageGate = retries
    viewModel.loadLender(lender.uid)
    testDispatcher.scheduler.advanceUntilIdle()
    viewModel.loadLender(otherLender.uid)
    testDispatcher.scheduler.advanceUntilIdle()
    retries.complete(Unit)
    testDispatcher.scheduler.advanceUntilIdle()

    val other = viewModel.uiState.value
    assertEquals(otherLender, other.profile)
    assertNull(other.photo)
    assertEquals(listOf("projector"), other.listings.map { it.id })
    assertEquals(setOf("listings/projector/0"), other.photos.keys)

    // Back to the first lender: one fresh download of their photo, not one more for the retry.
    viewModel.loadLender(lender.uid)
    testDispatcher.scheduler.advanceUntilIdle()

    assertSame(lenderPhoto, viewModel.uiState.value.photo)
    assertEquals(3, profiles.photoLoads[lenderPhotoPath])
  }

  @Test
  fun loadLender_sameLenderAfterTheProfilePhotoChangedWhileAway_retriesOnlyTheNewOne() {
    giveTheLenderAPhoto()
    val newPath = "profile_photos/${lender.uid}-2"
    val newPhoto = byteArrayOf(4, 5)
    profiles.photos[newPath] = newPhoto
    profiles.failingPhotoPaths += setOf(lenderPhotoPath, newPath)
    viewModel.loadLender(lender.uid)
    testDispatcher.scheduler.advanceUntilIdle()

    // The lender changed their photo while the user was on a listing, still offline.
    profiles.users += lender.uid to lender.copy(photoPath = newPath)
    testDispatcher.scheduler.advanceUntilIdle()
    profiles.failingPhotoPaths.clear()
    viewModel.loadLender(lender.uid)
    testDispatcher.scheduler.advanceUntilIdle()

    assertSame(newPhoto, viewModel.uiState.value.photo)
    assertEquals(1, profiles.photoLoads[lenderPhotoPath])
    assertEquals(2, profiles.photoLoads[newPath])
  }

  @Test
  fun loadLender_sameLenderAfterAnError_downloadsThePhotosOnceInTheReload() {
    giveTheLenderAPhoto()
    giveTheLenderListingPhotos()
    profiles.failingPhotoPaths += lenderPhotoPath
    listings.imageFailure = UnknownHostException("offline")
    trustSummaries.observeFailure = UnknownHostException("offline")
    viewModel.loadLender(lender.uid)
    testDispatcher.scheduler.advanceUntilIdle()

    profiles.failingPhotoPaths.clear()
    listings.imageFailure = null
    trustSummaries.observeFailure = null
    viewModel.loadLender(lender.uid)
    testDispatcher.scheduler.advanceUntilIdle()
    // Everything arrived in the reload, so coming back again downloads nothing.
    viewModel.loadLender(lender.uid)
    testDispatcher.scheduler.advanceUntilIdle()

    val state = viewModel.uiState.value
    assertNull(state.trustSummaryError)
    assertSame(lenderPhoto, state.photo)
    assertEquals(setOf(drillPhotoPath, sawPhotoPath), state.photos.keys)
    assertEquals(2, profiles.lookups[lender.uid])
    assertEquals(2, profiles.photoLoads[lenderPhotoPath])
    assertEquals(
        listOf(drillPhotoPath, drillPhotoPath, sawPhotoPath, sawPhotoPath),
        listings.loadedImagePaths.sorted(),
    )
  }

  // --- Reading the listings again on return (#731) ---
  // The profile and ratings are followed live, but the listings are read once, so coming back
  // reads them again to show one published, paused or deleted meanwhile.

  private val ladderPhotoPath = "listings/ladder/0"
  private val ladderPhoto = byteArrayOf(10)

  /** A listing "ladder" of [lender] with a photo the fake can download, not stored yet. */
  private fun ladderListing(): Listing {
    listings.images[ladderPhotoPath] = ladderPhoto
    return listingsWithPhotos(lender.uid, "ladder" to listOf(ladderPhotoPath)).single()
  }

  /** Counts the reads of [getListingsByOwner], which the shared fake does not. */
  private class CountingListingRepository(private val listings: FakeListingRepository) :
      ListingRepository by listings {
    val ownerReads = mutableListOf<String>()

    override suspend fun getListingsByOwner(ownerUid: String): Result<List<Listing>> {
      ownerReads += ownerUid
      return listings.getListingsByOwner(ownerUid)
    }
  }

  /** Builds [viewModel] on a [CountingListingRepository] around [listings], and returns it. */
  private fun countListingReads(): CountingListingRepository =
      CountingListingRepository(listings).also {
        viewModel = LenderProfileViewModel(profiles, it, trustSummaries)
      }

  @Test
  fun loadLender_sameLenderAfterAListingWasAdded_showsItAndKeepsTheOtherPhotos() {
    giveTheLenderListingPhotos()
    viewModel.loadLender(lender.uid)
    testDispatcher.scheduler.advanceUntilIdle()

    // Published while the user was on one of their listings.
    listings.allListings += ladderListing()
    val reread = CompletableDeferred<Unit>()
    listings.gate = reread
    viewModel.loadLender(lender.uid)
    testDispatcher.scheduler.advanceUntilIdle()

    // While the read runs: no loading state, the listings and photos already shown stay.
    val reading = viewModel.uiState.value
    assertFalse(reading.isLoading)
    assertEquals(listOf("drill", "saw"), reading.listings.map { it.id })
    assertEquals(setOf(drillPhotoPath, sawPhotoPath), reading.photos.keys)

    reread.complete(Unit)
    testDispatcher.scheduler.advanceUntilIdle()

    val state = viewModel.uiState.value
    assertFalse(state.isLoading)
    assertNull(state.listingsError)
    assertEquals(listOf("drill", "saw", "ladder"), state.listings.map { it.id })
    assertSame(drillPhoto, state.photos[drillPhotoPath])
    assertSame(sawPhoto, state.photos[sawPhotoPath])
    assertSame(ladderPhoto, state.photos[ladderPhotoPath])
    assertEquals(setOf(drillPhotoPath, sawPhotoPath, ladderPhotoPath), state.photos.keys)
    // Only the new photo is downloaded; the others are not downloaded again.
    assertEquals(
        listOf(drillPhotoPath, ladderPhotoPath, sawPhotoPath),
        listings.loadedImagePaths.sorted(),
    )
  }

  @Test
  fun loadLender_sameLenderAfterListingsWereDeletedOrPaused_hidesThemAndTheirPhotos() {
    giveTheLenderListingPhotos()
    listings.allListings += ladderListing()
    viewModel.loadLender(lender.uid)
    testDispatcher.scheduler.advanceUntilIdle()
    assertEquals(listOf("drill", "saw", "ladder"), viewModel.uiState.value.listings.map { it.id })

    // While the user was away, the lender deleted the drill and paused the saw.
    listings.allListings =
        listings.allListings
            .filterNot { it.listingId == "drill" }
            .map { if (it.listingId == "saw") (it as ItemListing).copy(isPaused = true) else it }
    viewModel.loadLender(lender.uid)
    testDispatcher.scheduler.advanceUntilIdle()

    val state = viewModel.uiState.value
    assertEquals(listOf("ladder"), state.listings.map { it.id })
    assertEquals(setOf(ladderPhotoPath), state.photos.keys)
    assertSame(ladderPhoto, state.photos[ladderPhotoPath])
    assertFalse(state.isLoading)
    assertNull(state.listingsError)
  }

  @Test
  fun loadLender_sameLenderOffline_keepsTheListingsAndShowsTheChangeOnceBackOnline() {
    giveTheLenderListingPhotos()
    viewModel.loadLender(lender.uid)
    testDispatcher.scheduler.advanceUntilIdle()
    val loaded = viewModel.uiState.value

    // Published while the user was away, then the read fails (offline, nothing in the cache).
    listings.allListings += ladderListing()
    listings.failure = UnknownHostException("offline")
    viewModel.loadLender(lender.uid)
    testDispatcher.scheduler.advanceUntilIdle()

    // A failed re-read changes nothing: no error, no loading, no empty list.
    val offline = viewModel.uiState.value
    assertEquals(loaded, offline)
    assertNull(offline.listingsError)
    assertFalse(offline.isLoading)
    assertEquals(listOf("drill", "saw"), offline.listings.map { it.id })
    assertEquals(setOf(drillPhotoPath, sawPhotoPath), offline.photos.keys)

    // Back online: the next return shows the new listing.
    listings.failure = null
    viewModel.loadLender(lender.uid)
    testDispatcher.scheduler.advanceUntilIdle()

    val online = viewModel.uiState.value
    assertEquals(listOf("drill", "saw", "ladder"), online.listings.map { it.id })
    assertEquals(setOf(drillPhotoPath, sawPhotoPath, ladderPhotoPath), online.photos.keys)
    assertNull(online.listingsError)
    assertFalse(online.isLoading)
  }

  @Test
  fun loadLender_sameLenderNothingChanged_keepsTheStateAndDownloadsNothing() {
    val reads = countListingReads()
    giveTheLenderListingPhotos()
    viewModel.loadLender(lender.uid)
    testDispatcher.scheduler.advanceUntilIdle()
    val loaded = viewModel.uiState.value

    viewModel.loadLender(lender.uid)
    testDispatcher.scheduler.advanceUntilIdle()

    // Read again, but the same listings: the same state, and no photo downloaded again.
    assertEquals(listOf(lender.uid, lender.uid), reads.ownerReads)
    assertEquals(loaded, viewModel.uiState.value)
    assertEquals(listOf(drillPhotoPath, sawPhotoPath), listings.loadedImagePaths.sorted())
  }

  @Test
  fun loadLender_sameLenderTwiceWhileAReReadRuns_readsTheListingsOnce() {
    val reads = countListingReads()
    viewModel.loadLender(lender.uid)
    testDispatcher.scheduler.advanceUntilIdle()

    listings.allListings += ladderListing()
    val reread = CompletableDeferred<Unit>()
    listings.gate = reread
    viewModel.loadLender(lender.uid)
    testDispatcher.scheduler.advanceUntilIdle()
    // Back again (a rotation, say) while the re-read still waits.
    viewModel.loadLender(lender.uid)
    testDispatcher.scheduler.advanceUntilIdle()
    reread.complete(Unit)
    testDispatcher.scheduler.advanceUntilIdle()

    assertEquals(listOf(lender.uid, lender.uid), reads.ownerReads)
    assertEquals(listOf("drill", "ladder"), viewModel.uiState.value.listings.map { it.id })
    assertEquals(listOf(ladderPhotoPath), listings.loadedImagePaths)
  }

  @Test
  fun loadLender_sameLenderWhileTheFirstReadRuns_doesNotReadAgain() {
    val reads = countListingReads()
    val firstRead = CompletableDeferred<Unit>()
    listings.gate = firstRead
    viewModel.loadLender(lender.uid)
    testDispatcher.scheduler.advanceUntilIdle()

    viewModel.loadLender(lender.uid)
    testDispatcher.scheduler.advanceUntilIdle()
    assertTrue(viewModel.uiState.value.isLoading)

    // The first read keeps going and its answer shows; no second read was started.
    firstRead.complete(Unit)
    testDispatcher.scheduler.advanceUntilIdle()

    val state = viewModel.uiState.value
    assertEquals(listOf(lender.uid), reads.ownerReads)
    assertFalse(state.isLoading)
    assertNull(state.listingsError)
    assertEquals(listOf("drill"), state.listings.map { it.id })
  }

  @Test
  fun loadLender_sameLenderAfterAListingWasEdited_showsItWithItsNewPhoto() {
    giveTheLenderListingPhotos()
    viewModel.loadLender(lender.uid)
    testDispatcher.scheduler.advanceUntilIdle()

    // The lender renamed the drill and put a new first photo while the user was away.
    val newDrillPath = "listings/drill/1"
    val newDrillPhoto = byteArrayOf(11)
    listings.images[newDrillPath] = newDrillPhoto
    listings.allListings =
        listings.allListings.map {
          if (it.listingId == "drill") {
            (it as ItemListing).copy(title = "Cordless drill", imagePaths = listOf(newDrillPath))
          } else {
            it
          }
        }
    viewModel.loadLender(lender.uid)
    testDispatcher.scheduler.advanceUntilIdle()

    val state = viewModel.uiState.value
    assertEquals(listOf("Cordless drill", "saw"), state.listings.map { it.title })
    assertEquals(setOf(newDrillPath, sawPhotoPath), state.photos.keys)
    assertSame(newDrillPhoto, state.photos[newDrillPath])
    assertEquals(
        listOf(drillPhotoPath, newDrillPath, sawPhotoPath),
        listings.loadedImagePaths.sorted(),
    )
  }

  @Test
  fun loadLender_sameLenderWhileThePhotosStillDownload_neitherRestartsNorKeepsRemovedOnes() {
    giveTheLenderListingPhotos()
    val downloads = CompletableDeferred<Unit>()
    listings.imageGate = downloads
    viewModel.loadLender(lender.uid)
    testDispatcher.scheduler.advanceUntilIdle()

    // The saw was deleted while the user was away; both photos still download.
    listings.allListings = listings.allListings.filterNot { it.listingId == "saw" }
    viewModel.loadLender(lender.uid)
    testDispatcher.scheduler.advanceUntilIdle()
    assertEquals(listOf("drill"), viewModel.uiState.value.listings.map { it.id })
    downloads.complete(Unit)
    testDispatcher.scheduler.advanceUntilIdle()

    // The saw's late photo does not come back, and neither photo was downloaded twice.
    val state = viewModel.uiState.value
    assertEquals(setOf(drillPhotoPath), state.photos.keys)
    assertSame(drillPhoto, state.photos[drillPhotoPath])
    assertEquals(listOf(drillPhotoPath, sawPhotoPath), listings.loadedImagePaths.sorted())
  }

  @Test
  fun loadLender_sameLenderAfterAListingWithAFailedPhotoWasRemoved_stopsRetryingIt() {
    giveTheLenderListingPhotos()
    listings.imageFailure = UnknownHostException("offline")
    viewModel.loadLender(lender.uid)
    testDispatcher.scheduler.advanceUntilIdle()

    // The saw was deleted while the user was away. Coming back still offline drops it first, so
    // only the drill's photo is retried (and fails again).
    listings.allListings = listings.allListings.filterNot { it.listingId == "saw" }
    viewModel.loadLender(lender.uid)
    testDispatcher.scheduler.advanceUntilIdle()
    assertEquals(listOf("drill"), viewModel.uiState.value.listings.map { it.id })

    // Back online: only the drill's photo is retried.
    listings.imageFailure = null
    viewModel.loadLender(lender.uid)
    testDispatcher.scheduler.advanceUntilIdle()

    val state = viewModel.uiState.value
    assertEquals(setOf(drillPhotoPath), state.photos.keys)
    assertEquals(3, listings.loadedImagePaths.count { it == drillPhotoPath })
    assertEquals(1, listings.loadedImagePaths.count { it == sawPhotoPath })
  }

  @Test
  fun loadLender_sameLenderWhenTheReReadFails_stillRetriesTheFailedPhotos() {
    giveTheLenderListingPhotos()
    listings.imageFailure = UnknownHostException("offline")
    viewModel.loadLender(lender.uid)
    testDispatcher.scheduler.advanceUntilIdle()

    listings.imageFailure = null
    listings.failure = UnknownHostException("offline")
    viewModel.loadLender(lender.uid)
    testDispatcher.scheduler.advanceUntilIdle()

    val state = viewModel.uiState.value
    assertEquals(setOf(drillPhotoPath, sawPhotoPath), state.photos.keys)
    assertNull(state.listingsError)
  }

  @Test
  fun loadLender_sameLenderWhenAListingComesBackDuringItsDownload_downloadsItsPhotoOnce() {
    giveTheLenderListingPhotos()
    val downloads = CompletableDeferred<Unit>()
    listings.imageGate = downloads
    viewModel.loadLender(lender.uid)
    testDispatcher.scheduler.advanceUntilIdle()

    // The saw was paused, then resumed, over two returns; its first download still waits.
    val all = listings.allListings
    listings.allListings = all.filterNot { it.listingId == "saw" }
    viewModel.loadLender(lender.uid)
    testDispatcher.scheduler.advanceUntilIdle()
    assertEquals(listOf("drill"), viewModel.uiState.value.listings.map { it.id })
    listings.allListings = all
    viewModel.loadLender(lender.uid)
    testDispatcher.scheduler.advanceUntilIdle()
    downloads.complete(Unit)
    testDispatcher.scheduler.advanceUntilIdle()

    val state = viewModel.uiState.value
    assertEquals(setOf(drillPhotoPath, sawPhotoPath), state.photos.keys)
    assertEquals(listOf(drillPhotoPath, sawPhotoPath), listings.loadedImagePaths.sorted())
  }

  @Test
  fun loadLender_sameLenderWhenTheReReadIsCancelled_stopsThere() {
    giveTheLenderListingPhotos()
    listings.imageFailure = UnknownHostException("offline")
    viewModel.loadLender(lender.uid)
    testDispatcher.scheduler.advanceUntilIdle()
    val loaded = viewModel.uiState.value

    // A cancellation is not a failed read: the coroutine ends, so no photo is retried.
    listings.imageFailure = null
    listings.failure = CancellationException("cancelled")
    viewModel.loadLender(lender.uid)
    testDispatcher.scheduler.advanceUntilIdle()

    assertEquals(loaded, viewModel.uiState.value)
    assertEquals(listOf(drillPhotoPath, sawPhotoPath), listings.loadedImagePaths.sorted())
  }

  @Test
  fun loadLender_sameLenderAfterARemovedListingsPhotoFailedLate_neverRetriesIt() {
    giveTheLenderListingPhotos()
    val downloads = CompletableDeferred<Unit>()
    listings.imageGate = downloads
    listings.imageFailure = UnknownHostException("offline")
    viewModel.loadLender(lender.uid)
    testDispatcher.scheduler.advanceUntilIdle()

    // The saw is gone by the time its download fails.
    listings.allListings = listings.allListings.filterNot { it.listingId == "saw" }
    viewModel.loadLender(lender.uid)
    testDispatcher.scheduler.advanceUntilIdle()
    downloads.complete(Unit)
    testDispatcher.scheduler.advanceUntilIdle()

    // Back online: only the drill's photo, which failed while shown, is retried.
    listings.imageFailure = null
    viewModel.loadLender(lender.uid)
    testDispatcher.scheduler.advanceUntilIdle()

    val state = viewModel.uiState.value
    assertEquals(setOf(drillPhotoPath), state.photos.keys)
    assertEquals(
        listOf(drillPhotoPath, drillPhotoPath, sawPhotoPath),
        listings.loadedImagePaths.sorted(),
    )
  }

  @Test
  fun loadLender_anotherLenderWhileAReReadRuns_neverShowsTheFirstOnesListings() {
    giveTheLenderListingPhotos()
    listings.allListings +=
        listingsWithPhotos(otherLender.uid, "projector" to listOf("listings/projector/0"))
    listings.images["listings/projector/0"] = byteArrayOf(9)
    viewModel.loadLender(lender.uid)
    testDispatcher.scheduler.advanceUntilIdle()

    listings.allListings += ladderListing()
    val reads = CompletableDeferred<Unit>()
    listings.gate = reads
    viewModel.loadLender(lender.uid)
    testDispatcher.scheduler.advanceUntilIdle()
    // The re-read for the first lender and the read for the other one both wait.
    viewModel.loadLender(otherLender.uid)
    testDispatcher.scheduler.advanceUntilIdle()
    reads.complete(Unit)
    testDispatcher.scheduler.advanceUntilIdle()

    val state = viewModel.uiState.value
    assertEquals(otherLender, state.profile)
    assertEquals(listOf("projector"), state.listings.map { it.id })
    assertEquals(setOf("listings/projector/0"), state.photos.keys)
    assertFalse(ladderPhotoPath in listings.loadedImagePaths)
  }

  @Test
  fun loadLender_backToTheFirstLenderWhileTheirPhotosDownload_downloadsThemAgain() {
    giveTheLenderListingPhotos()
    val downloads = CompletableDeferred<Unit>()
    listings.imageGate = downloads
    viewModel.loadLender(lender.uid)
    testDispatcher.scheduler.advanceUntilIdle()

    // Opening another lender cancels the downloads, so they no longer count as running.
    viewModel.loadLender(otherLender.uid)
    testDispatcher.scheduler.advanceUntilIdle()
    viewModel.loadLender(lender.uid)
    testDispatcher.scheduler.advanceUntilIdle()
    downloads.complete(Unit)
    testDispatcher.scheduler.advanceUntilIdle()

    val state = viewModel.uiState.value
    assertEquals(setOf(drillPhotoPath, sawPhotoPath), state.photos.keys)
    assertSame(drillPhoto, state.photos[drillPhotoPath])
    assertSame(sawPhoto, state.photos[sawPhotoPath])
  }

  @Test
  fun loadLender_sameLenderAfterTheRatingsFailed_reloadsWithoutAReReadOnTop() {
    val reads = countListingReads()
    trustSummaries.observeFailure = UnknownHostException("offline")
    viewModel.loadLender(lender.uid)
    testDispatcher.scheduler.advanceUntilIdle()

    trustSummaries.observeFailure = null
    viewModel.loadLender(lender.uid)
    testDispatcher.scheduler.advanceUntilIdle()

    // The full reload reads the listings once, with no re-read on top.
    assertEquals(listOf(lender.uid, lender.uid), reads.ownerReads)
    assertNull(viewModel.uiState.value.trustSummaryError)

    // With the state kept again, the next return reads them again in the background.
    viewModel.loadLender(lender.uid)
    testDispatcher.scheduler.advanceUntilIdle()

    assertEquals(listOf(lender.uid, lender.uid, lender.uid), reads.ownerReads)
  }

  // After an error, coming back works as a retry.

  @Test
  fun loadLender_sameLenderAfterTheProfileFailed_loadsAgain() {
    profiles.failingUids += lender.uid
    viewModel.loadLender(lender.uid)
    testDispatcher.scheduler.advanceUntilIdle()
    assertEquals(AppError.NETWORK, viewModel.uiState.value.profileError)

    profiles.failingUids.clear()
    viewModel.loadLender(lender.uid)
    testDispatcher.scheduler.advanceUntilIdle()

    val state = viewModel.uiState.value
    assertEquals(2, profiles.lookups[lender.uid])
    assertEquals(lender, state.profile)
    assertNull(state.profileError)
    assertFalse(state.isLoading)
  }

  @Test
  fun loadLender_sameLenderAfterTheListingsFailed_loadsAgain() {
    listings.failure = UnknownHostException("offline")
    viewModel.loadLender(lender.uid)
    testDispatcher.scheduler.advanceUntilIdle()
    assertEquals(AppError.NETWORK, viewModel.uiState.value.listingsError)

    listings.failure = null
    viewModel.loadLender(lender.uid)
    testDispatcher.scheduler.advanceUntilIdle()

    val state = viewModel.uiState.value
    assertEquals(listOf("drill"), state.listings.map { it.id })
    assertNull(state.listingsError)
    assertEquals(lender, state.profile)
    assertFalse(state.isLoading)
    // The profile stream was still running; the whole load starts again.
    assertEquals(2, profiles.lookups[lender.uid])
  }

  @Test
  fun loadLender_sameLenderAfterTheRatingsFailed_loadsAgain() {
    trustSummaries.summaryOf(lender.uid).value = rated
    trustSummaries.observeFailure = AppException(AppError.PERMISSION_DENIED)
    viewModel.loadLender(lender.uid)
    testDispatcher.scheduler.advanceUntilIdle()
    assertEquals(AppError.PERMISSION_DENIED, viewModel.uiState.value.trustSummaryError)

    trustSummaries.observeFailure = null
    viewModel.loadLender(lender.uid)
    testDispatcher.scheduler.advanceUntilIdle()

    val state = viewModel.uiState.value
    assertEquals(listOf(lender.uid, lender.uid), trustSummaries.observedUids)
    assertEquals(rated, state.trustSummary)
    assertNull(state.trustSummaryError)
    assertEquals(lender, state.profile)
  }

  @Test
  fun loadLender_backToTheFirstLenderAfterAnother_loadsThemAgain() {
    trustSummaries.summaryOf(lender.uid).value = rated
    viewModel.loadLender(lender.uid)
    testDispatcher.scheduler.advanceUntilIdle()
    viewModel.loadLender(otherLender.uid)
    testDispatcher.scheduler.advanceUntilIdle()

    viewModel.loadLender(lender.uid)
    testDispatcher.scheduler.advanceUntilIdle()

    val state = viewModel.uiState.value
    assertEquals(2, profiles.lookups[lender.uid])
    assertEquals(lender, state.profile)
    assertEquals(listOf("drill"), state.listings.map { it.id })
    assertEquals(rated, state.trustSummary)
    assertEquals(listOf(lender.uid, otherLender.uid, lender.uid), trustSummaries.observedUids)
  }
}
