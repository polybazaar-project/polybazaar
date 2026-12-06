// Co-authored-by: Claude Code (Claude Opus 5.5)
package com.android.polybazaar.review.viewmodel

import com.android.polybazaar.auth.model.User
import com.android.polybazaar.error.model.AppError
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
import org.junit.Assert.assertNotNull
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

  /** A review about [about] in [role], written [day] days after the epoch. */
  private fun review(
      id: String,
      role: ReviewRole,
      rating: Int,
      day: Long,
      author: String = alice.uid,
      about: String = subject.uid,
  ) =
      Review(
          bookingId = id,
          authorUid = author,
          subjectUid = about,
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

  @Test
  fun authors_showTheirNameAndPhotoOnEachRow() {
    givenReviews()

    viewModel.load(subject.uid, ReviewRole.LENDER)
    idle()

    val rows = viewModel.uiState.value.reviews
    assertEquals(listOf("Bob", "Alice", "Alice"), rows.map { it.authorName })
    assertEquals(
        listOf(bob.photoPath, alice.photoPath, alice.photoPath),
        rows.map { it.authorPhotoPath },
    )
    assertEquals(setOf("photos/alice", "photos/bob"), viewModel.uiState.value.photos.keys)
  }

  @Test
  fun authors_rowsWaitUntilTheirAuthorsAreRead() {
    givenReviews()
    val gate = CompletableDeferred<Unit>()
    profiles.gate = gate

    viewModel.load(subject.uid, ReviewRole.LENDER)
    idle()

    assertTrue(viewModel.uiState.value.isLoading)
    assertEquals(emptyList<ReviewRow>(), viewModel.uiState.value.reviews)

    gate.complete(Unit)
    idle()

    assertFalse(viewModel.uiState.value.isLoading)
    assertEquals(
        listOf("Bob", "Alice", "Alice"),
        viewModel.uiState.value.reviews.map { it.authorName },
    )
  }

  // Bob wrote a lender review and a renter review, Alice two lender reviews.
  @Test
  fun authors_areReadAndTheirPhotoDownloadedOnceAcrossBothRoles() {
    givenReviews()

    viewModel.load(subject.uid, ReviewRole.LENDER)
    idle()

    assertEquals(1, profiles.lookups[alice.uid])
    assertEquals(1, profiles.lookups[bob.uid])
    assertEquals(1, profiles.photoLoads["photos/alice"])
    assertEquals(1, profiles.photoLoads["photos/bob"])
  }

  @Test
  fun authors_withNoProfile_haveANullName() {
    reviews.visibleReviews.value =
        listOf(review("l-1", ReviewRole.LENDER, rating = 4, day = 1, author = "ghost"))

    viewModel.load(subject.uid, ReviewRole.LENDER)
    idle()

    val row = viewModel.uiState.value.reviews.single()
    assertEquals("l-1", row.review.bookingId)
    assertNull(row.authorName)
    assertNull(row.authorPhotoPath)
    assertNull(viewModel.uiState.value.error)
  }

  @Test
  fun authors_whoseReadFails_haveANullNameAndAreReadAgainOnTheNextEmission() {
    reviews.visibleReviews.value = listOf(review("l-1", ReviewRole.LENDER, rating = 4, day = 1))
    profiles.failingUids += alice.uid

    viewModel.load(subject.uid, ReviewRole.LENDER)
    idle()

    assertEquals(listOf("l-1"), shownIds())
    assertNull(viewModel.uiState.value.reviews.single().authorName)
    assertNull(viewModel.uiState.value.error)
    assertEquals(1, profiles.lookups[alice.uid])

    profiles.failingUids -= alice.uid
    reviews.visibleReviews.value +=
        review("l-2", ReviewRole.LENDER, rating = 5, day = 2, author = bob.uid)
    idle()

    assertEquals(2, profiles.lookups[alice.uid])
    assertEquals(listOf("Bob", "Alice"), viewModel.uiState.value.reviews.map { it.authorName })
  }

  @Test
  fun photos_stillDownloading_areMissingWhileTheRowsShow() {
    givenReviews()
    val photoGate = CompletableDeferred<Unit>()
    profiles.photoGate = photoGate

    viewModel.load(subject.uid, ReviewRole.LENDER)
    idle()

    assertEquals(listOf("l-new", "l-mid", "l-old"), shownIds())
    assertEquals(emptyMap<String, ByteArray>(), viewModel.uiState.value.photos)

    photoGate.complete(Unit)
    idle()

    assertEquals(setOf("photos/alice", "photos/bob"), viewModel.uiState.value.photos.keys)
  }

  @Test
  fun photos_whoseDownloadFails_stayMissingAndAreNotDownloadedAgainOnTheNextEmission() {
    givenReviews()
    profiles.failingPhotoPaths += "photos/alice"

    viewModel.load(subject.uid, ReviewRole.LENDER)
    idle()

    assertEquals(setOf("photos/bob"), viewModel.uiState.value.photos.keys)
    assertNull(viewModel.uiState.value.error)

    profiles.failingPhotoPaths -= "photos/alice"
    reviews.visibleReviews.value += review("l-newest", ReviewRole.LENDER, rating = 2, day = 9)
    idle()

    assertEquals(1, profiles.photoLoads["photos/alice"])
    assertEquals(setOf("photos/bob"), viewModel.uiState.value.photos.keys)
  }

  @Test
  fun retry_afterAPhotoFailed_downloadsItAgain() {
    givenReviews()
    profiles.failingPhotoPaths += "photos/alice"
    viewModel.load(subject.uid, ReviewRole.LENDER)
    idle()

    profiles.failingPhotoPaths -= "photos/alice"
    viewModel.retry()
    idle()

    assertEquals(2, profiles.photoLoads["photos/alice"])
    assertEquals(1, profiles.photoLoads["photos/bob"])
    assertEquals(setOf("photos/alice", "photos/bob"), viewModel.uiState.value.photos.keys)
  }

  // Offline, a profile missing from the cache reads as no profile; it must not stick once online.
  @Test
  fun retry_afterAnAuthorReadAsMissing_readsThemAgain() {
    reviews.visibleReviews.value =
        listOf(review("l-1", ReviewRole.LENDER, rating = 4, day = 1, author = "carol"))
    viewModel.load(subject.uid, ReviewRole.LENDER)
    idle()
    assertNull(viewModel.uiState.value.reviews.single().authorName)

    profiles.users += "carol" to User(uid = "carol", email = "", username = "Carol")
    viewModel.retry()
    idle()

    assertEquals("Carol", viewModel.uiState.value.reviews.single().authorName)
    assertEquals(2, profiles.lookups["carol"])
  }

  @Test
  fun retry_withALoadedRoleWhoseAuthorFailed_readsTheAuthorAgainKeepingTheRows() {
    reviews.visibleReviews.value = listOf(review("l-1", ReviewRole.LENDER, rating = 4, day = 1))
    profiles.failingUids += alice.uid
    viewModel.load(subject.uid, ReviewRole.LENDER)
    idle()
    profiles.failingUids -= alice.uid
    val gate = CompletableDeferred<Unit>()
    profiles.gate = gate

    viewModel.retry()
    idle()

    assertFalse(viewModel.uiState.value.isLoading)
    assertEquals(listOf("l-1"), shownIds())

    gate.complete(Unit)
    idle()

    assertEquals("Alice", viewModel.uiState.value.reviews.single().authorName)
    assertEquals(2, profiles.lookups[alice.uid])
  }

  @Test
  fun retry_withEveryAuthorFound_readsNoProfileAgain() {
    givenReviews()
    viewModel.load(subject.uid, ReviewRole.LENDER)
    idle()

    viewModel.retry()
    idle()

    assertEquals(1, profiles.lookups[alice.uid])
    assertEquals(1, profiles.lookups[bob.uid])
    assertEquals(listOf("l-new", "l-mid", "l-old"), shownIds())
  }

  @Test
  fun subjectName_isReadFromTheirProfile() {
    viewModel.load(subject.uid, ReviewRole.LENDER)
    idle()

    assertEquals("Sara", viewModel.uiState.value.subjectName)
    assertEquals(1, profiles.lookups[subject.uid])
  }

  @Test
  fun subjectName_withNoProfile_isNull() {
    viewModel.load("nobody", ReviewRole.LENDER)
    idle()

    assertNull(viewModel.uiState.value.subjectName)
    assertNull(viewModel.uiState.value.error)
  }

  @Test
  fun subjectName_readAsMissing_isReadAgainOnRetry() {
    viewModel.load("tom", ReviewRole.LENDER)
    idle()
    assertNull(viewModel.uiState.value.subjectName)

    profiles.users += "tom" to User(uid = "tom", email = "", username = "Tom")
    viewModel.retry()
    idle()

    assertEquals("Tom", viewModel.uiState.value.subjectName)
    assertEquals(2, profiles.lookups["tom"])
  }

  @Test
  fun subjectName_whoseReadFailed_isReadAgainOnRetry() {
    profiles.failingUids += subject.uid
    viewModel.load(subject.uid, ReviewRole.LENDER)
    idle()

    assertNull(viewModel.uiState.value.subjectName)
    assertNull(viewModel.uiState.value.error)

    profiles.failingUids -= subject.uid
    viewModel.retry()
    idle()

    assertEquals("Sara", viewModel.uiState.value.subjectName)
    assertEquals(2, profiles.lookups[subject.uid])
    // The summary had not failed, so it is not read again.
    assertEquals(listOf(subject.uid), summaries.observedUids)
  }

  // The fake fails both roles at once; "one role fails, the other works" needs a per-role knob it
  // lacks, so it isn't tested here.
  @Test
  fun loadFailure_setsTheErrorOnTheRole() {
    givenReviews()
    reviews.visibleReviewsFailure = UnknownHostException("offline")

    viewModel.load(subject.uid, ReviewRole.LENDER)
    idle()

    val state = viewModel.uiState.value
    assertEquals(AppError.NETWORK, state.error)
    assertFalse(state.isLoading)
    assertFalse(state.isRoleEmpty)
    assertFalse(state.isNoMatch)
    assertEquals(emptyList<ReviewRow>(), state.reviews)
    assertEquals(summary.asLender, state.rating)
  }

  @Test
  fun retry_afterALoadFailure_loadsTheLists() {
    givenReviews()
    reviews.visibleReviewsFailure = UnknownHostException("offline")
    viewModel.load(subject.uid, ReviewRole.LENDER)
    idle()

    reviews.visibleReviewsFailure = null
    viewModel.retry()
    idle()

    assertNull(viewModel.uiState.value.error)
    assertEquals(listOf("l-new", "l-mid", "l-old"), shownIds())
    viewModel.selectRole(ReviewRole.RENTER)
    assertEquals(listOf("r-1"), shownIds())
  }

  @Test
  fun retry_whileStillFailing_goesBackToLoadingThenFailsAgain() {
    givenReviews()
    reviews.visibleReviewsFailure = UnknownHostException("offline")
    viewModel.load(subject.uid, ReviewRole.LENDER)
    idle()

    viewModel.retry()

    assertTrue(viewModel.uiState.value.isLoading)
    assertNull(viewModel.uiState.value.error)

    idle()

    assertFalse(viewModel.uiState.value.isLoading)
    assertEquals(AppError.NETWORK, viewModel.uiState.value.error)
  }

  @Test
  fun retry_afterASummaryFailure_readsTheSummaryAgainAndKeepsTheRows() {
    givenReviews()
    summaries.observeFailure = UnknownHostException("offline")
    viewModel.load(subject.uid, ReviewRole.LENDER)
    idle()
    val rowsBefore = viewModel.uiState.value.reviews

    summaries.observeFailure = null
    viewModel.retry()
    idle()

    assertEquals(listOf(subject.uid, subject.uid), summaries.observedUids)
    assertEquals(summary.asLender, viewModel.uiState.value.rating)
    assertEquals(rowsBefore, viewModel.uiState.value.reviews)
    assertEquals(1, profiles.lookups[alice.uid])
    assertEquals(1, profiles.photoLoads["photos/alice"])
  }

  @Test
  fun retry_beforeLoad_doesNothing() {
    viewModel.retry()
    idle()

    assertEquals(ReviewsUiState(), viewModel.uiState.value)
    assertEquals(emptyList<String>(), summaries.observedUids)
    assertEquals(emptyMap<String, Int>(), profiles.lookups)
  }

  @Test
  fun load_forAnotherUser_resetsTheState() {
    givenReviews()
    viewModel.load(subject.uid, ReviewRole.LENDER)
    idle()
    viewModel.selectGrade(3)

    viewModel.load("tom", ReviewRole.RENTER)

    assertEquals(ReviewsUiState(selectedRole = ReviewRole.RENTER), viewModel.uiState.value)
  }

  @Test
  fun load_forAnotherUser_dropsALateProfileOfThePreviousOne() {
    val tom = User(uid = "tom", email = "", username = "Tom")
    profiles.users += tom.uid to tom
    givenReviews()
    reviews.visibleReviews.value +=
        review("t-1", ReviewRole.LENDER, rating = 2, day = 5, author = "carol", about = tom.uid)
    profiles.users += "carol" to User(uid = "carol", email = "", username = "Carol")
    val gate = CompletableDeferred<Unit>()
    profiles.gate = gate
    viewModel.load(subject.uid, ReviewRole.LENDER)
    idle()

    viewModel.load(tom.uid, ReviewRole.LENDER)
    gate.complete(Unit)
    idle()

    val state = viewModel.uiState.value
    assertEquals("Tom", state.subjectName)
    assertEquals(listOf("t-1"), shownIds())
    assertEquals(listOf("Carol"), state.reviews.map { it.authorName })
    assertFalse(state.isRoleEmpty)
    viewModel.selectRole(ReviewRole.RENTER)
    assertTrue(viewModel.uiState.value.isRoleEmpty)
  }

  @Test
  fun load_forAnotherUser_dropsALatePhotoOfThePreviousOne() {
    val tom = User(uid = "tom", email = "", username = "Tom")
    profiles.users += tom.uid to tom
    reviews.visibleReviews.value =
        listOf(
            review("l-1", ReviewRole.LENDER, rating = 4, day = 1),
            review(
                "t-1",
                ReviewRole.LENDER,
                rating = 2,
                day = 5,
                author = bob.uid,
                about = tom.uid,
            ),
        )
    val photoGate = CompletableDeferred<Unit>()
    profiles.photoGate = photoGate
    viewModel.load(subject.uid, ReviewRole.LENDER)
    idle()
    assertNotNull(profiles.photoLoads["photos/alice"])

    viewModel.load(tom.uid, ReviewRole.LENDER)
    photoGate.complete(Unit)
    idle()

    assertEquals(setOf("photos/bob"), viewModel.uiState.value.photos.keys)
  }

  @Test
  fun load_sameUserWithAnotherRole_onlySwitchesTheRole() {
    givenReviews()
    viewModel.load(subject.uid, ReviewRole.LENDER)
    idle()
    viewModel.selectGrade(4)

    viewModel.load(subject.uid, ReviewRole.RENTER)
    idle()

    val state = viewModel.uiState.value
    assertEquals(ReviewRole.RENTER, state.selectedRole)
    assertEquals(4, state.selectedGrade)
    assertEquals(listOf("r-1"), shownIds())
    assertEquals(listOf(subject.uid), summaries.observedUids)
    assertEquals(1, profiles.lookups[subject.uid])
    assertEquals(1, profiles.lookups[bob.uid])
  }

  @Test
  fun load_sameUserAndRoleTwice_doesNotLoadAgain() {
    givenReviews()
    viewModel.load(subject.uid, ReviewRole.LENDER)
    idle()
    viewModel.selectRole(ReviewRole.RENTER)

    viewModel.load(subject.uid, ReviewRole.LENDER)
    idle()

    assertEquals(listOf(subject.uid), summaries.observedUids)
    assertEquals(1, profiles.lookups[subject.uid])
    assertEquals(ReviewRole.RENTER, viewModel.uiState.value.selectedRole)
    assertEquals(listOf("r-1"), shownIds())
  }
}
