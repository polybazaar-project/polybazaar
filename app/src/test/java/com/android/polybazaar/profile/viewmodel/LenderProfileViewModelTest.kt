// Co-authored-by: GitHub Copilot CLI (Claude Haiku 5.5)
// Co-authored-by: Claude Code (Claude Opus 5.5)
package com.android.polybazaar.profile.viewmodel

import android.net.Uri
import com.android.polybazaar.auth.model.User
import com.android.polybazaar.browse.viewmodel.BrowseListing
import com.android.polybazaar.error.model.AppError
import com.android.polybazaar.error.model.AppException
import com.android.polybazaar.listing.model.FakeListingRepository
import com.android.polybazaar.listing.model.ItemListing
import com.android.polybazaar.listing.model.ListingCategory
import com.android.polybazaar.profile.model.ProfileRepository
import com.android.polybazaar.review.model.FakeTrustSummaryRepository
import com.android.polybazaar.review.model.RoleRating
import com.android.polybazaar.review.model.TrustSummary
import java.net.UnknownHostException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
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
    profiles = FakeProfileRepository(mapOf(lender.uid to lender, otherLender.uid to otherLender))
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
    assertNull(state.error)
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
    assertNull(waiting.error)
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
    assertTrue(state.error is AppError)
    assertEquals(false, state.isLoading)
  }

  @Test
  fun loadLender_whenProfileFails_setsError() {
    profiles.failingUids += lender.uid

    viewModel.loadLender(lender.uid)
    testDispatcher.scheduler.advanceUntilIdle()

    assertNull(viewModel.uiState.value.profile)
    assertTrue(viewModel.uiState.value.error is AppError)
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
    assertNull(state.error)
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
    assertEquals(AppError.NETWORK, state.error)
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

  private class FakeProfileRepository(private val users: Map<String, User>) : ProfileRepository {
    val failingUids = mutableSetOf<String>()
    var gate: CompletableDeferred<Unit>? = null

    override fun observeProfile(uid: String): Flow<User?> =
        if (uid in failingUids) {
          flow { throw UnknownHostException("offline") }
        } else {
          flow {
            gate?.await()
            emit(users[uid])
          }
        }

    override suspend fun uploadProfilePhoto(uid: String, photoUri: Uri) = ""

    override suspend fun loadProfilePhoto(photoPath: String) = ByteArray(0)

    override suspend fun removeProfilePhoto(uid: String) = Unit

    override suspend fun updateProfile(uid: String, photoPath: String?, bio: String) = Unit
  }
}
