// Co-authored-by: Claude Code (Claude Opus 5.5)
package com.android.polybazaar.review.viewmodel

import com.android.polybazaar.auth.model.AuthRepository
import com.android.polybazaar.auth.model.NoSessionException
import com.android.polybazaar.auth.model.User
import com.android.polybazaar.booking.model.Booking
import com.android.polybazaar.booking.model.BookingStatus
import com.android.polybazaar.booking.model.FakeBookingRepository
import com.android.polybazaar.error.model.AppError
import com.android.polybazaar.listing.model.FakeListingRepository
import com.android.polybazaar.listing.model.ItemListing
import com.android.polybazaar.listing.model.ListingCategory
import com.android.polybazaar.profile.model.FakeProfileRepository
import com.android.polybazaar.review.model.FakeReviewRepository
import java.net.UnknownHostException
import java.time.LocalDate
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.mockito.kotlin.doAnswer
import org.mockito.kotlin.doReturn
import org.mockito.kotlin.mock

@OptIn(ExperimentalCoroutinesApi::class)
class WriteReviewViewModelTest {

  private val testDispatcher = StandardTestDispatcher()

  private val renter =
      User(uid = "renter", email = "renter@epfl.ch", username = "Rita", photoPath = "photos/rita")
  private val lender =
      User(uid = "lender", email = "lender@epfl.ch", username = "Leo", photoPath = "photos/leo")
  private val stranger = User(uid = "stranger", email = "stranger@epfl.ch", username = "Sam")

  private val drill =
      ItemListing(
          category = ListingCategory.ITEM_TOOLS,
          price = 8.0,
          title = "Bosch drill set",
          description = "With bits",
          refundValue = 120.0,
          maxRentalDays = 3,
          listingId = "drill",
          ownerUid = "lender",
      )

  private lateinit var reviews: FakeReviewRepository
  private lateinit var bookings: FakeBookingRepository
  private lateinit var profiles: FakeProfileRepository
  private lateinit var listings: FakeListingRepository

  @Before
  fun setUp() {
    Dispatchers.setMain(testDispatcher)
    reviews = FakeReviewRepository()
    bookings = FakeBookingRepository()
    profiles = FakeProfileRepository(mapOf(renter.uid to renter, lender.uid to lender))
    listings = FakeListingRepository(allListings = listOf(drill))
  }

  @After
  fun tearDown() {
    Dispatchers.resetMain()
  }

  /** Signed in as [user], or signed out when it is null, as the real repository reports it. */
  private fun signedInAs(user: User?): AuthRepository = mock {
    // doAnswer, as Mockito refuses doThrow with a checked exception the interface does not declare.
    if (user == null) onBlocking { getCurrentUser() } doAnswer { throw NoSessionException() }
    else onBlocking { getCurrentUser() } doReturn user
  }

  /** A booking of [drill] by [renter] whose return the lender confirmed, so it can be reviewed. */
  private fun completedBooking(
      id: String = "b1",
      renterUid: String = renter.uid,
      lenderUid: String = lender.uid,
  ) =
      Booking(
          listingId = drill.listingId!!,
          renterUid = renterUid,
          lenderUid = lenderUid,
          days = setOf(LocalDate.of(2026, 11, 20)),
          status = BookingStatus.CONFIRMED,
          id = id,
          handoverNotified = true,
          renterHandoverConfirmed = true,
          returnNotified = true,
          lenderReturnConfirmed = true,
      )

  /** Creates the ViewModel for [bookingId] signed in as [viewer], without running anything. */
  private fun newViewModel(bookingId: String = "b1", viewer: User? = renter) =
      WriteReviewViewModel(
          bookingId,
          reviews,
          bookings,
          signedInAs(viewer),
          profiles,
          listings,
      )

  /** Creates the ViewModel and runs its first load to the end. */
  private fun viewModel(bookingId: String = "b1", viewer: User? = renter): WriteReviewViewModel {
    val viewModel = newViewModel(bookingId, viewer)
    testDispatcher.scheduler.advanceUntilIdle()
    return viewModel
  }

  // Loading the booking

  @Test
  fun loading_findsTheBookingAmongTheRentersBookings() {
    val booking = completedBooking()
    bookings.renterBookings = listOf(completedBooking(id = "other"), booking)

    val state = viewModel().uiState.value

    assertEquals(booking, state.booking)
    assertFalse(state.isNotReviewable)
    assertFalse(state.isLoading)
    assertNull(state.error)
    assertEquals(0, bookings.lenderLoadCount)
  }

  @Test
  fun loading_findsTheBookingAmongTheLendersBookings_whenNotARentersOne() {
    val booking = completedBooking()
    bookings.renterBookings = listOf(completedBooking(id = "other"))
    bookings.lenderBookings = listOf(booking)

    val state = viewModel(viewer = lender).uiState.value

    assertEquals(booking, state.booking)
    assertFalse(state.isNotReviewable)
    assertNull(state.error)
  }

  @Test
  fun loading_aBookingInNeitherList_isNotFound() {
    bookings.renterBookings = listOf(completedBooking(id = "other"))

    val state = viewModel().uiState.value

    assertEquals(AppError.NOT_FOUND, state.error)
    assertNull(state.booking)
    assertFalse(state.isLoading)
    assertFalse(state.canSend)
  }

  @Test
  fun loading_signedOut_isUnauthenticated_withoutReadingBookings() {
    bookings.renterBookings = listOf(completedBooking())

    val state = viewModel(viewer = null).uiState.value

    assertEquals(AppError.UNAUTHENTICATED, state.error)
    assertNull(state.booking)
    assertEquals(0, bookings.loadCount)
  }

  @Test
  fun isLoading_whileTheBookingsAreBeingRead() {
    bookings.renterBookings = listOf(completedBooking())
    bookings.pendingLoad = CompletableDeferred()
    val viewModel = viewModel()

    assertTrue(viewModel.uiState.value.isLoading)
    assertNull(viewModel.uiState.value.booking)

    bookings.pendingLoad?.complete(Unit)
    testDispatcher.scheduler.advanceUntilIdle()
    assertFalse(viewModel.uiState.value.isLoading)
    assertEquals(completedBooking(), viewModel.uiState.value.booking)
  }

  @Test
  fun aFailedLoad_showsTheError_andLoadAgainFindsTheBooking() {
    bookings.renterBookings = listOf(completedBooking())
    bookings.loadFailure = UnknownHostException()
    val viewModel = viewModel()
    assertEquals(AppError.NETWORK, viewModel.uiState.value.error)
    assertNull(viewModel.uiState.value.booking)

    bookings.loadFailure = null
    viewModel.load()
    testDispatcher.scheduler.advanceUntilIdle()

    assertNull(viewModel.uiState.value.error)
    assertEquals(completedBooking(), viewModel.uiState.value.booking)
  }

  @Test
  fun aFailedLoadAgain_keepsTheBookingAlreadyShown() {
    bookings.renterBookings = listOf(completedBooking())
    val viewModel = viewModel()

    bookings.loadFailure = UnknownHostException()
    viewModel.load()
    testDispatcher.scheduler.advanceUntilIdle()

    assertEquals(AppError.NETWORK, viewModel.uiState.value.error)
    assertEquals(completedBooking(), viewModel.uiState.value.booking)
  }

  @Test
  fun load_whileLoading_isIgnored() {
    bookings.renterBookings = listOf(completedBooking())
    bookings.pendingLoad = CompletableDeferred()
    val viewModel = viewModel()

    viewModel.load()
    bookings.pendingLoad?.complete(Unit)
    testDispatcher.scheduler.advanceUntilIdle()

    assertEquals(1, bookings.loadCount)
    assertEquals(completedBooking(), viewModel.uiState.value.booking)
  }

  @Test
  fun aRequestedBooking_isNotReviewable() {
    val booking = completedBooking().copy(status = BookingStatus.REQUESTED)
    bookings.renterBookings = listOf(booking)

    val state = viewModel().uiState.value

    assertEquals(booking, state.booking)
    assertTrue(state.isNotReviewable)
    assertNull(state.error)
  }

  @Test
  fun aCancelledBooking_isNotReviewable() {
    bookings.renterBookings = listOf(completedBooking().copy(status = BookingStatus.CANCELLED))

    assertTrue(viewModel().uiState.value.isNotReviewable)
  }

  @Test
  fun aConfirmedBookingNotYetReturned_isNotReviewable() {
    bookings.renterBookings = listOf(completedBooking().copy(lenderReturnConfirmed = false))

    assertTrue(viewModel().uiState.value.isNotReviewable)
  }

  @Test
  fun aBookingIAmNotAPartyOf_isNotReviewable() {
    // The repository should not return it, but the ViewModel must not trust that.
    bookings.renterBookings = listOf(completedBooking())

    val state = viewModel(viewer = stranger).uiState.value

    assertTrue(state.isNotReviewable)
    assertNull(state.error)
  }

  // Already reviewed

  @Test
  fun alreadyReviewed_whenTheBookingIsInTheReviewedSetAtStart() {
    bookings.renterBookings = listOf(completedBooking())
    reviews.reviewedBookingIds.value = setOf("b1")

    assertTrue(viewModel().uiState.value.alreadyReviewed)
  }

  @Test
  fun alreadyReviewed_followsTheReviewedSetLive() {
    bookings.renterBookings = listOf(completedBooking())
    reviews.reviewedBookingIds.value = setOf("other")
    val viewModel = viewModel()
    assertFalse(viewModel.uiState.value.alreadyReviewed)

    reviews.reviewedBookingIds.value = setOf("other", "b1")
    testDispatcher.scheduler.advanceUntilIdle()
    assertTrue(viewModel.uiState.value.alreadyReviewed)

    reviews.reviewedBookingIds.value = setOf("other")
    testDispatcher.scheduler.advanceUntilIdle()
    assertFalse(viewModel.uiState.value.alreadyReviewed)
  }

  @Test
  fun aFailingReviewedSet_isIgnored() {
    bookings.renterBookings = listOf(completedBooking())
    reviews.observeFailure = UnknownHostException()

    val state = viewModel().uiState.value

    assertFalse(state.alreadyReviewed)
    assertNull(state.error)
    assertEquals(completedBooking(), state.booking)
  }

  // Who and what is reviewed

  @Test
  fun asTheRenter_theHeaderShowsTheLender_andTheListing() {
    bookings.renterBookings = listOf(completedBooking())

    val state = viewModel().uiState.value

    assertEquals("Leo", state.subjectName)
    assertNotNull(state.subjectPhoto)
    assertEquals("Bosch drill set", state.listingTitle)
    assertEquals(mapOf(lender.uid to 1), profiles.lookups)
    assertEquals(mapOf("photos/leo" to 1), profiles.photoLoads)
  }

  @Test
  fun asTheLender_theHeaderShowsTheRenter() {
    bookings.lenderBookings = listOf(completedBooking())

    val state = viewModel(viewer = lender).uiState.value

    assertEquals("Rita", state.subjectName)
    assertNotNull(state.subjectPhoto)
    assertEquals("Bosch drill set", state.listingTitle)
    assertEquals(mapOf(renter.uid to 1), profiles.lookups)
    assertEquals(mapOf("photos/rita" to 1), profiles.photoLoads)
  }

  @Test
  fun aSubjectWithoutPhoto_loadsNoPhoto() {
    profiles.users = mapOf(lender.uid to lender.copy(photoPath = null))
    bookings.renterBookings = listOf(completedBooking())

    val state = viewModel().uiState.value

    assertEquals("Leo", state.subjectName)
    assertNull(state.subjectPhoto)
    assertTrue(profiles.photoLoads.isEmpty())
  }

  @Test
  fun aFailingProfile_leavesNameAndPhotoEmpty_withoutError_andSendingStillPossible() {
    profiles.failingUids += lender.uid
    bookings.renterBookings = listOf(completedBooking())
    val viewModel = viewModel()

    viewModel.setRating(4)

    val state = viewModel.uiState.value
    assertNull(state.subjectName)
    assertNull(state.subjectPhoto)
    assertTrue(profiles.photoLoads.isEmpty())
    assertEquals("Bosch drill set", state.listingTitle)
    assertNull(state.error)
    assertTrue(state.canSend)
  }

  @Test
  fun aFailingPhoto_leavesOnlyThePhotoEmpty_withoutError() {
    profiles.failingPhotoPaths += "photos/leo"
    bookings.renterBookings = listOf(completedBooking())

    val state = viewModel().uiState.value

    assertEquals("Leo", state.subjectName)
    assertNull(state.subjectPhoto)
    assertNull(state.error)
  }

  @Test
  fun aMissingListing_leavesTheTitleEmpty_withoutError_andSendingStillPossible() {
    listings.allListings = emptyList()
    bookings.renterBookings = listOf(completedBooking())
    val viewModel = viewModel()

    viewModel.setRating(4)

    val state = viewModel.uiState.value
    assertNull(state.listingTitle)
    assertEquals("Leo", state.subjectName)
    assertNull(state.error)
    assertTrue(state.canSend)
  }

  @Test
  fun aBookingThatCannotBeReviewed_loadsNoHeader() {
    bookings.renterBookings = listOf(completedBooking().copy(status = BookingStatus.CANCELLED))

    val state = viewModel().uiState.value

    assertNull(state.subjectName)
    assertNull(state.listingTitle)
    assertTrue(profiles.lookups.isEmpty())
    assertEquals(0, listings.getListingCalls)
  }

  @Test
  fun loadingAgain_doesNotLoadTheHeaderTwice() {
    bookings.renterBookings = listOf(completedBooking())
    bookings.loadFailure = UnknownHostException()
    val viewModel = viewModel()
    assertTrue(profiles.lookups.isEmpty())

    bookings.loadFailure = null
    viewModel.load()
    testDispatcher.scheduler.advanceUntilIdle()
    viewModel.load()
    testDispatcher.scheduler.advanceUntilIdle()

    assertEquals("Leo", viewModel.uiState.value.subjectName)
    assertEquals(mapOf(lender.uid to 1), profiles.lookups)
    assertEquals(mapOf("photos/leo" to 1), profiles.photoLoads)
    assertEquals(1, listings.getListingCalls)
  }

  // Rating and comment

  /** The ViewModel with a completed booking of the renter loaded. */
  private fun reviewableViewModel(): WriteReviewViewModel {
    bookings.renterBookings = listOf(completedBooking())
    return viewModel()
  }

  @Test
  fun setRating_outsideOneToFive_isIgnored() {
    val viewModel = reviewableViewModel()

    viewModel.setRating(0)
    viewModel.setRating(6)
    viewModel.setRating(-1)

    assertEquals(0, viewModel.uiState.value.rating)
  }

  @Test
  fun setRating_acceptsOneAndFive_andReplacesTheRating() {
    val viewModel = reviewableViewModel()

    viewModel.setRating(1)
    assertEquals(1, viewModel.uiState.value.rating)

    viewModel.setRating(5)
    assertEquals(5, viewModel.uiState.value.rating)
  }

  @Test
  fun setRating_outsideOneToFive_keepsTheRatingChosen() {
    val viewModel = reviewableViewModel()
    viewModel.setRating(3)

    viewModel.setRating(6)

    assertEquals(3, viewModel.uiState.value.rating)
  }

  @Test
  fun setComment_keepsTheTextAsTyped_withSpacesAndOverTheLimit() {
    val viewModel = reviewableViewModel()
    val typed = "  Great drill \n" + "a".repeat(600)

    viewModel.setComment(typed)

    assertEquals(typed, viewModel.uiState.value.comment)
  }

  @Test
  fun commentLength_countsTheTrimmedComment() {
    val viewModel = reviewableViewModel()

    viewModel.setComment("  Great drill \n")

    assertEquals(11, viewModel.uiState.value.commentLength)
  }

  @Test
  fun aCommentOf500_isNotTooLong_evenWithSpacesAround() {
    val viewModel = reviewableViewModel()

    viewModel.setComment("  " + "a".repeat(500) + "  ")

    assertEquals(500, viewModel.uiState.value.commentLength)
    assertFalse(viewModel.uiState.value.isCommentTooLong)
  }

  @Test
  fun aCommentOf501_isTooLong_andDisablesSend() {
    val viewModel = reviewableViewModel()
    viewModel.setRating(4)

    viewModel.setComment("a".repeat(501))

    assertEquals(501, viewModel.uiState.value.commentLength)
    assertTrue(viewModel.uiState.value.isCommentTooLong)
    assertFalse(viewModel.uiState.value.canSend)
  }

  @Test
  fun canSend_withARatingAndAnEmptyComment() {
    val viewModel = reviewableViewModel()

    viewModel.setRating(4)

    assertEquals("", viewModel.uiState.value.comment)
    assertTrue(viewModel.uiState.value.canSend)
  }

  @Test
  fun canSend_isFalse_withoutARating() {
    val viewModel = reviewableViewModel()

    viewModel.setComment("Great drill")

    assertFalse(viewModel.uiState.value.canSend)
  }

  @Test
  fun canSend_isFalse_whileTheBookingIsLoading() {
    bookings.renterBookings = listOf(completedBooking())
    bookings.pendingLoad = CompletableDeferred()
    val viewModel = viewModel()

    viewModel.setRating(4)

    assertNull(viewModel.uiState.value.booking)
    assertFalse(viewModel.uiState.value.canSend)
  }

  @Test
  fun canSend_isFalse_whenTheBookingIsNotReviewable() {
    bookings.renterBookings = listOf(completedBooking().copy(lenderReturnConfirmed = false))
    val viewModel = viewModel()

    viewModel.setRating(4)

    assertTrue(viewModel.uiState.value.isNotReviewable)
    assertFalse(viewModel.uiState.value.canSend)
  }

  @Test
  fun canSend_isFalse_whenAlreadyReviewed() {
    reviews.reviewedBookingIds.value = setOf("b1")
    val viewModel = reviewableViewModel()

    viewModel.setRating(4)

    assertTrue(viewModel.uiState.value.alreadyReviewed)
    assertFalse(viewModel.uiState.value.canSend)
  }
}
