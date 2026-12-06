// Co-authored-by: Claude Code (Claude Opus 5.5)
package com.android.polybazaar.review.viewmodel

import com.android.polybazaar.auth.model.User
import com.android.polybazaar.profile.model.FakeProfileRepository
import com.android.polybazaar.review.model.FakeReviewRepository
import com.android.polybazaar.review.model.FakeTrustSummaryRepository
import com.android.polybazaar.review.model.Review
import com.android.polybazaar.review.model.ReviewRole
import com.android.polybazaar.review.model.RoleRating
import com.android.polybazaar.review.model.TrustSummary
import java.net.UnknownHostException
import java.time.Instant
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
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
class ReviewsViewModelTest {

  private val testDispatcher = StandardTestDispatcher()
  private lateinit var reviews: FakeReviewRepository
  private lateinit var summaries: FakeTrustSummaryRepository
  private lateinit var profiles: FakeProfileRepository
  private lateinit var viewModel: ReviewsViewModel

  private val subject = User(uid = "subject", email = "", username = "Sara")
  private val alice =
      User(uid = "alice", email = "", username = "Alice", photoPath = "photos/alice")
  private val bob = User(uid = "bob", email = "", username = "Bob", photoPath = "photos/bob")

  private val summary =
      TrustSummary(
          asLender = RoleRating(count = 3, average = 4.0),
          asRenter = RoleRating(count = 1, average = 5.0),
      )

  @Before
  fun setUp() {
    Dispatchers.setMain(testDispatcher)
    reviews = FakeReviewRepository()
    summaries = FakeTrustSummaryRepository()
    profiles =
        FakeProfileRepository(mapOf(subject.uid to subject, alice.uid to alice, bob.uid to bob))
    summaries.summaryOf(subject.uid).value = summary
    viewModel = ReviewsViewModel(reviews, summaries, profiles)
  }

  @After
  fun tearDown() {
    Dispatchers.resetMain()
  }

  /** A review about [subject] in [role], written [day] days after the epoch. */
  private fun review(
      id: String,
      role: ReviewRole,
      rating: Int,
      day: Long,
      author: String = alice.uid,
  ) =
      Review(
          bookingId = id,
          authorUid = author,
          subjectUid = subject.uid,
          rating = rating,
          createdAt = Instant.ofEpochSecond(day * 86_400),
          subjectRole = role,
      )

  private fun idle() = testDispatcher.scheduler.advanceUntilIdle()

  private fun shownIds() = viewModel.uiState.value.reviews.map { it.review.bookingId }

  /** Three lender reviews (5, 3 and 3 stars, newest first) and one renter review (4 stars). */
  private fun givenReviews() {
    reviews.visibleReviews.value =
        listOf(
            review("l-old", ReviewRole.LENDER, rating = 3, day = 1),
            review("l-new", ReviewRole.LENDER, rating = 5, day = 3, author = bob.uid),
            review("l-mid", ReviewRole.LENDER, rating = 3, day = 2),
            review("r-1", ReviewRole.RENTER, rating = 4, day = 2, author = bob.uid),
        )
  }

  @Test
  fun load_beforeTheListsAnswer_isLoading() {
    givenReviews()

    viewModel.load(subject.uid, ReviewRole.LENDER)

    val state = viewModel.uiState.value
    assertTrue(state.isLoading)
    assertNull(state.error)
    assertEquals(emptyList<ReviewRow>(), state.reviews)
    assertFalse(state.isRoleEmpty)
    assertFalse(state.isNoMatch)
    assertNull(state.rating)
  }

  @Test
  fun load_showsTheRowsOfTheInitialRole() {
    givenReviews()

    viewModel.load(subject.uid, ReviewRole.LENDER)
    idle()

    val state = viewModel.uiState.value
    assertEquals(ReviewRole.LENDER, state.selectedRole)
    assertNull(state.selectedGrade)
    assertFalse(state.isLoading)
    assertNull(state.error)
    assertEquals(listOf("l-new", "l-mid", "l-old"), shownIds())
  }

  @Test
  fun load_onRenter_startsOnTheRenterReviews() {
    givenReviews()

    viewModel.load(subject.uid, ReviewRole.RENTER)
    idle()

    assertEquals(ReviewRole.RENTER, viewModel.uiState.value.selectedRole)
    assertEquals(listOf("r-1"), shownIds())
    assertEquals(summary.asRenter, viewModel.uiState.value.rating)
  }

  // The repository gives the order; the screen must keep it whatever order they were written in.
  @Test
  fun load_showsTheNewestReviewFirst() {
    givenReviews()

    viewModel.load(subject.uid, ReviewRole.LENDER)
    idle()

    val dates = viewModel.uiState.value.reviews.map { it.review.createdAt }
    assertEquals(dates.sortedDescending(), dates)
    assertEquals("l-new", shownIds().first())
  }

  @Test
  fun load_withNoReviewInTheRole_isRoleEmpty() {
    reviews.visibleReviews.value = listOf(review("r-1", ReviewRole.RENTER, rating = 4, day = 1))

    viewModel.load(subject.uid, ReviewRole.LENDER)
    idle()

    val state = viewModel.uiState.value
    assertTrue(state.isRoleEmpty)
    assertFalse(state.isNoMatch)
    assertFalse(state.isLoading)
    assertNull(state.error)
    assertEquals(emptyList<ReviewRow>(), state.reviews)
  }

  @Test
  fun load_whileTheSummaryIsPending_showsTheListWithoutTheAverage() {
    givenReviews()
    val pending = CompletableDeferred<Unit>()
    summaries.pendingFirstValue = pending

    viewModel.load(subject.uid, ReviewRole.LENDER)
    idle()

    assertEquals(listOf("l-new", "l-mid", "l-old"), shownIds())
    assertNull(viewModel.uiState.value.rating)

    pending.complete(Unit)
    idle()

    assertEquals(summary.asLender, viewModel.uiState.value.rating)
  }

  @Test
  fun selectRole_showsTheOtherRoleWithoutANewQuery() {
    givenReviews()
    viewModel.load(subject.uid, ReviewRole.LENDER)
    idle()
    val lookupsBefore = profiles.lookups.toMap()

    viewModel.selectRole(ReviewRole.RENTER)
    idle()

    val state = viewModel.uiState.value
    assertEquals(ReviewRole.RENTER, state.selectedRole)
    assertEquals(listOf("r-1"), shownIds())
    assertEquals(listOf(subject.uid), summaries.observedUids)
    assertEquals(lookupsBefore, profiles.lookups)
  }

  @Test
  fun selectRole_keepsTheSelectedGrade() {
    givenReviews()
    viewModel.load(subject.uid, ReviewRole.LENDER)
    idle()
    viewModel.selectGrade(3)

    viewModel.selectRole(ReviewRole.RENTER)

    val state = viewModel.uiState.value
    assertEquals(3, state.selectedGrade)
    assertEquals(emptyList<ReviewRow>(), state.reviews)
    assertTrue(state.isNoMatch)
  }

  @Test
  fun selectGrade_keepsOnlyTheReviewsWithThatGrade() {
    reviews.visibleReviews.value =
        (1..5).map { grade ->
          review("g$grade", ReviewRole.LENDER, rating = grade, day = 10L - grade)
        } + review("g5-old", ReviewRole.LENDER, rating = 5, day = 1)
    viewModel.load(subject.uid, ReviewRole.LENDER)
    idle()

    for (grade in 1..4) {
      viewModel.selectGrade(grade)
      assertEquals(grade, viewModel.uiState.value.selectedGrade)
      assertEquals(listOf("g$grade"), shownIds())
    }
    viewModel.selectGrade(5)
    assertEquals(listOf("g5", "g5-old"), shownIds())
    assertFalse(viewModel.uiState.value.isNoMatch)
  }

  @Test
  fun selectGrade_withNoMatchingReview_isNoMatch() {
    givenReviews()
    viewModel.load(subject.uid, ReviewRole.LENDER)
    idle()

    viewModel.selectGrade(1)

    val state = viewModel.uiState.value
    assertTrue(state.isNoMatch)
    assertFalse(state.isRoleEmpty)
    assertFalse(state.isLoading)
    assertEquals(emptyList<ReviewRow>(), state.reviews)
  }

  @Test
  fun selectGrade_null_showsEveryReviewAgain() {
    givenReviews()
    viewModel.load(subject.uid, ReviewRole.LENDER)
    idle()
    viewModel.selectGrade(1)

    viewModel.selectGrade(null)

    assertNull(viewModel.uiState.value.selectedGrade)
    assertFalse(viewModel.uiState.value.isNoMatch)
    assertEquals(listOf("l-new", "l-mid", "l-old"), shownIds())
  }

  @Test
  fun selectGrade_outsideOneToFive_isIgnored() {
    givenReviews()
    viewModel.load(subject.uid, ReviewRole.LENDER)
    idle()
    viewModel.selectGrade(3)
    val before = viewModel.uiState.value

    viewModel.selectGrade(0)
    viewModel.selectGrade(6)

    assertEquals(before, viewModel.uiState.value)
    assertEquals(listOf("l-mid", "l-old"), shownIds())
  }

  @Test
  fun newReview_whileOpen_showsFirstWithTheFilterAppliedInBothRoles() {
    givenReviews()
    profiles.users += "carol" to User(uid = "carol", email = "", username = "Carol")
    viewModel.load(subject.uid, ReviewRole.LENDER)
    idle()
    viewModel.selectGrade(3)

    reviews.visibleReviews.value +=
        listOf(
            review("l-newest", ReviewRole.LENDER, rating = 3, day = 9, author = "carol"),
            review("l-five", ReviewRole.LENDER, rating = 5, day = 8, author = "carol"),
            review("r-new", ReviewRole.RENTER, rating = 3, day = 9, author = "carol"),
        )
    idle()

    assertEquals(listOf("l-newest", "l-mid", "l-old"), shownIds())
    assertEquals("Carol", viewModel.uiState.value.reviews.first().authorName)
    viewModel.selectRole(ReviewRole.RENTER)
    assertEquals(listOf("r-new"), shownIds())
    assertEquals(1, profiles.lookups["carol"])
    assertEquals(1, profiles.lookups[alice.uid])
  }

  @Test
  fun header_showsTheRatingOfTheSelectedRole() {
    givenReviews()
    viewModel.load(subject.uid, ReviewRole.LENDER)
    idle()

    assertEquals(summary.asLender, viewModel.uiState.value.rating)
    viewModel.selectRole(ReviewRole.RENTER)
    assertEquals(summary.asRenter, viewModel.uiState.value.rating)
  }

  @Test
  fun header_followsTheSummaryWhileOpen() {
    givenReviews()
    viewModel.load(subject.uid, ReviewRole.LENDER)
    idle()

    val updated = summary.copy(asLender = RoleRating(count = 4, average = 4.25))
    summaries.summaryOf(subject.uid).value = updated
    idle()

    assertEquals(updated.asLender, viewModel.uiState.value.rating)
  }

  @Test
  fun header_whenTheSummaryFails_hidesOnlyTheAverage() {
    givenReviews()
    summaries.observeFailure = UnknownHostException("offline")

    viewModel.load(subject.uid, ReviewRole.LENDER)
    idle()

    val state = viewModel.uiState.value
    assertNull(state.summary)
    assertNull(state.rating)
    assertNull(state.error)
    assertEquals(listOf("l-new", "l-mid", "l-old"), shownIds())
  }
}
