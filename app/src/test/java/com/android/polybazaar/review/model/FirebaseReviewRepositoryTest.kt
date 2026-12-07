// Co-authored-by: Claude Code (Claude Opus 5.5)
package com.android.polybazaar.review.model

import com.android.polybazaar.booking.model.Booking
import com.android.polybazaar.booking.model.BookingStatus
import com.google.android.gms.tasks.TaskCompletionSource
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.firestore.CollectionReference
import com.google.firebase.firestore.DocumentReference
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.EventListener
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.ListenerRegistration
import com.google.firebase.firestore.MetadataChanges
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.QuerySnapshot
import com.google.firebase.firestore.SnapshotMetadata
import java.time.Instant
import java.time.LocalDate
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.mockito.kotlin.any
import org.mockito.kotlin.argumentCaptor
import org.mockito.kotlin.eq
import org.mockito.kotlin.mock
import org.mockito.kotlin.never
import org.mockito.kotlin.verify
import org.mockito.kotlin.verifyNoInteractions
import org.mockito.kotlin.whenever

@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
class FirebaseReviewRepositoryTest {
  private val firestore = mock<FirebaseFirestore>()
  private val auth = mock<FirebaseAuth>()
  private val collection = mock<CollectionReference>()
  private val document = mock<DocumentReference>()
  private val myReviews = mock<Query>()
  private val registration = mock<ListenerRegistration>()
  private val listener = argumentCaptor<EventListener<QuerySnapshot>>()
  // The query of observeVisibleReviewsAbout, one mock per step of the chain.
  private val aboutSubject = mock<Query>()
  private val inRole = mock<Query>()
  private val visible = mock<Query>()
  private val newestFirst = mock<Query>()
  private val visibleListener = argumentCaptor<EventListener<QuerySnapshot>>()
  // Never completed unless a test does it: the server has not confirmed the write yet.
  private val write = TaskCompletionSource<Void>()
  // The day after the booking's: its return is not overdue yet (ReviewRules.isReturnOverdue).
  private val today = LocalDate.of(2026, 11, 21)
  private val repository = FirebaseReviewRepository(firestore, auth, today = { today })

  /** A booking the renter and the lender can both review: confirmed and returned. */
  private val completed =
      Booking(
          listingId = "listing",
          renterUid = "renter",
          lenderUid = "lender",
          days = setOf(LAST_DAY),
          status = BookingStatus.CONFIRMED,
          id = "booking",
          lenderReturnConfirmed = true,
      )

  /** The same booking, whose lender never confirmed the return. */
  private val unreturned = completed.copy(lenderReturnConfirmed = false)

  @Before
  fun setUp() {
    signIn("renter")
    whenever(firestore.collection("reviews")).thenReturn(collection)
    whenever(collection.document(any())).thenReturn(document)
    whenever(document.set(any<Map<String, Any>>())).thenReturn(write.task)
    whenever(collection.whereEqualTo("authorUid", "renter")).thenReturn(myReviews)
    whenever(myReviews.addSnapshotListener(listener.capture())).thenReturn(registration)
    whenever(collection.whereEqualTo("subjectUid", "lender")).thenReturn(aboutSubject)
    whenever(aboutSubject.whereEqualTo(eq("subjectRole"), any())).thenReturn(inRole)
    whenever(inRole.whereEqualTo("visible", true)).thenReturn(visible)
    whenever(visible.orderBy("createdAt", Query.Direction.DESCENDING)).thenReturn(newestFirst)
    whenever(
            newestFirst.addSnapshotListener(eq(MetadataChanges.INCLUDE), visibleListener.capture())
        )
        .thenReturn(registration)
  }

  @Test
  fun renterReviewIsStoredUnderItsIdAboutTheLender() = runTest {
    repository.submitReview(completed, rating = 4, comment = "Great bike")

    verify(collection).document("booking_renter")
    assertEquals(
        mapOf(
            "bookingId" to "booking",
            "authorUid" to "renter",
            "subjectUid" to "lender",
            "rating" to 4,
            "comment" to "Great bike",
            "createdAt" to FieldValue.serverTimestamp(),
        ),
        storedReview(),
    )
  }

  @Test
  fun lenderReviewIsStoredUnderItsIdAboutTheRenter() = runTest {
    signIn("lender")

    repository.submitReview(completed, rating = 5, comment = "Took good care of it")

    verify(collection).document("booking_lender")
    assertEquals("lender", storedReview()["authorUid"])
    assertEquals("renter", storedReview()["subjectUid"])
  }

  @Test
  fun commentIsStoredTrimmed() = runTest {
    repository.submitReview(completed, rating = 4, comment = "  Great bike \n")

    assertEquals("Great bike", storedReview()["comment"])
  }

  @Test
  fun blankCommentIsStoredEmpty() = runTest {
    repository.submitReview(completed, rating = 3, comment = "   ")

    assertEquals("", storedReview()["comment"])
  }

  @Test
  fun submitReviewReturnsWhileServerConfirmationIsPending() = runTest {
    withTimeout(1_000) { repository.submitReview(completed, rating = 4, comment = "") }

    assertFalse(write.task.isComplete)
    verify(document).set(any<Map<String, Any>>())
  }

  @Test
  fun submitReviewRejectsSignedOutUserWithoutWriting() = runTest {
    whenever(auth.currentUser).thenReturn(null)

    val failure = runCatching { repository.submitReview(completed, 4, "") }.exceptionOrNull()

    assertEquals(
        FirebaseFirestoreException.Code.UNAUTHENTICATED,
        (failure as FirebaseFirestoreException).code,
    )
    verifyNoInteractions(firestore)
  }

  @Test
  fun submitReviewRejectsABookingNotReturnedYet() = runTest {
    assertRefusedBeforeWriting(completed.copy(lenderReturnConfirmed = false))
  }

  @Test
  fun submitReviewRejectsACancelledBookingEvenWithTheReturnConfirmed() = runTest {
    assertRefusedBeforeWriting(completed.copy(status = BookingStatus.CANCELLED))
  }

  @Test
  fun submitReviewRejectsAUserWhoIsNotAParty() = runTest {
    signIn("stranger")

    assertRefusedBeforeWriting(completed)
  }

  @Test
  fun submitReviewRejectsABookingWithoutAnId() = runTest {
    assertRefusedBeforeWriting(completed.copy(id = ""))
    assertRefusedBeforeWriting(completed.copy(id = "  "))
  }

  @Test
  fun submitReviewRejectsABookingIdWithASlash() = runTest {
    assertRefusedBeforeWriting(completed.copy(id = "booking/1"))
  }

  @Test
  fun submitReviewRejectsRatingsOutsideOneToFive() = runTest {
    assertRefusedBeforeWriting(completed, rating = 0)
    assertRefusedBeforeWriting(completed, rating = 6)
  }

  @Test
  fun submitReviewRejectsACommentOverTheLimitOnceTrimmed() = runTest {
    assertRefusedBeforeWriting(completed, comment = "  " + "a".repeat(501) + "  ")
  }

  @Test
  fun renterReviewSevenDaysAfterTheLastDayWithoutTheReturnIsStored() = runTest {
    repositoryOn(LAST_DAY.plusDays(7)).submitReview(unreturned, rating = 2, comment = "")

    verify(collection).document("booking_renter")
    assertEquals("lender", storedReview()["subjectUid"])
  }

  @Test
  fun submitReviewRejectsTheRenterSixDaysAfterTheLastDayWithoutTheReturn() = runTest {
    val failure =
        assertRefusedBeforeWriting(unreturned, repository = repositoryOn(LAST_DAY.plusDays(6)))

    assertEquals(
        "Only a party of a completed booking, or its renter 7 days after the last day, can review it",
        failure?.message,
    )
  }

  @Test
  fun submitReviewRejectsTheLenderAfterTheDelayWithoutTheReturn() = runTest {
    signIn("lender")

    assertRefusedBeforeWriting(unreturned, repository = repositoryOn(LAST_DAY.plusDays(30)))
  }

  @Test
  fun laterWriteFailureIsLoggedAndReportedOnce() = runTest {
    val logged = mutableListOf<Exception>()
    val reported = mutableListOf<Exception>()
    val repository = FirebaseReviewRepository(firestore, auth, logWriteFailure = { logged += it })

    repository.submitReview(completed, rating = 4, comment = "") { reported += it }
    val failure = IllegalStateException("Review rejected")
    write.setException(failure)

    assertSame(failure, logged.single())
    assertSame(failure, reported.single())
  }

  @Test
  fun confirmedWriteIsNeitherLoggedNorReported() = runTest {
    val logged = mutableListOf<Exception>()
    val reported = mutableListOf<Exception>()
    val repository = FirebaseReviewRepository(firestore, auth, logWriteFailure = { logged += it })

    repository.submitReview(completed, rating = 4, comment = "") { reported += it }
    write.setResult(null)

    assertTrue(logged.isEmpty())
    assertTrue(reported.isEmpty())
  }

  @Test
  fun observeReviewedBookingIdsListensToTheSignedInAuthorsReviews() = runTest {
    val job = launch { repository.observeReviewedBookingIds().collect {} }
    runCurrent()

    verify(firestore).collection("reviews")
    verify(collection).whereEqualTo("authorUid", "renter")
    verify(myReviews).addSnapshotListener(any<EventListener<QuerySnapshot>>())
    job.cancel()
  }

  @Test
  fun observeReviewedBookingIdsDropsAReviewTheServerRejected() = runTest {
    val emitted = async { repository.observeReviewedBookingIds().take(2).toList() }
    runCurrent()

    listener.firstValue.onEvent(snapshotOf(review("booking"), review("other")), null)
    runCurrent()
    // The rejected write of "other" is dropped from the local cache, so the next snapshot lacks it.
    listener.firstValue.onEvent(snapshotOf(review("booking")), null)

    assertEquals(listOf(setOf("booking", "other"), setOf("booking")), emitted.await())
  }

  @Test
  fun observeReviewedBookingIdsSkipsReviewsWithoutAStringBookingId() = runTest {
    val emitted = async { repository.observeReviewedBookingIds().first() }
    runCurrent()

    listener.firstValue.onEvent(snapshotOf(review("booking"), review(null), review(42L)), null)

    assertEquals(setOf("booking"), emitted.await())
  }

  @Test
  fun observeReviewedBookingIdsFailsWithTheListenerError() = runTest {
    val error =
        FirebaseFirestoreException(
            "Permission denied",
            FirebaseFirestoreException.Code.PERMISSION_DENIED,
        )
    val failure = async {
      runCatching { repository.observeReviewedBookingIds().first() }.exceptionOrNull()
    }
    runCurrent()

    listener.firstValue.onEvent(null, error)

    assertSame(error, failure.await())
  }

  @Test
  fun observeReviewedBookingIdsFailsOnANullSnapshot() = runTest {
    val failure = async {
      runCatching { repository.observeReviewedBookingIds().first() }.exceptionOrNull()
    }
    runCurrent()

    listener.firstValue.onEvent(null, null)

    assertTrue(failure.await() is IllegalStateException)
  }

  @Test
  fun observeReviewedBookingIdsRemovesTheListenerWhenCollectionStops() = runTest {
    val job = launch { repository.observeReviewedBookingIds().collect {} }
    runCurrent()
    verify(registration, never()).remove()

    job.cancel()
    runCurrent()

    verify(registration).remove()
  }

  @Test
  fun observeReviewedBookingIdsRejectsSignedOutUser() = runTest {
    whenever(auth.currentUser).thenReturn(null)

    val failure = runCatching { repository.observeReviewedBookingIds().first() }.exceptionOrNull()

    assertEquals(
        FirebaseFirestoreException.Code.UNAUTHENTICATED,
        (failure as FirebaseFirestoreException).code,
    )
    verifyNoInteractions(firestore)
  }

  @Test
  fun observeVisibleReviewsAboutQueriesTheVisibleReviewsAboutTheUserAsLenderNewestFirst() =
      runTest {
        backgroundScope.launch {
          repository.observeVisibleReviewsAbout("lender", ReviewRole.LENDER).collect {}
        }
        runCurrent()

        verify(firestore).collection("reviews")
        verify(collection).whereEqualTo("subjectUid", "lender")
        verify(aboutSubject).whereEqualTo("subjectRole", "LENDER")
        verify(inRole).whereEqualTo("visible", true)
        verify(visible).orderBy("createdAt", Query.Direction.DESCENDING)
        verify(newestFirst).addSnapshotListener(eq(MetadataChanges.INCLUDE), any())
        verify(newestFirst, never()).limit(any())
      }

  @Test
  fun observeVisibleReviewsAboutQueriesTheRenterRoleWhenAskedForIt() = runTest {
    backgroundScope.launch {
      repository.observeVisibleReviewsAbout("lender", ReviewRole.RENTER).collect {}
    }
    runCurrent()

    verify(aboutSubject).whereEqualTo("subjectRole", "RENTER")
    verify(aboutSubject, never()).whereEqualTo("subjectRole", "LENDER")
  }

  @Test
  fun observeVisibleReviewsAboutEmitsAnEmptyListFromTheServer() = runTest {
    val emitted = collectVisibleReviews()

    visibleListener.firstValue.onEvent(visibleSnapshotOf(), null)
    runCurrent()

    assertEquals(listOf(emptyList<Review>()), emitted)
  }

  @Test
  fun observeVisibleReviewsAboutHoldsBackAnEmptyCacheResultUntilTheServerAnswers() = runTest {
    val emitted = collectVisibleReviews()

    visibleListener.firstValue.onEvent(visibleSnapshotOf(fromCache = true), null)
    runCurrent()
    assertTrue(emitted.isEmpty())

    // The server's answer is shown even when it is empty too: then there really are no reviews.
    visibleListener.firstValue.onEvent(visibleSnapshotOf(), null)
    runCurrent()

    assertEquals(listOf(emptyList<Review>()), emitted)
  }

  @Test
  fun observeVisibleReviewsAboutEmitsANonEmptyCacheResult() = runTest {
    val emitted = collectVisibleReviews()

    visibleListener.firstValue.onEvent(
        visibleSnapshotOf(reviewDocument(bookingId = "cached"), fromCache = true),
        null,
    )
    runCurrent()

    assertEquals(listOf(listOf(expectedReview(bookingId = "cached"))), emitted)
  }

  @Test
  fun observeVisibleReviewsAboutEmitsEveryReviewInTheQuerysOrderWithEveryField() = runTest {
    val emitted = collectVisibleReviews()

    visibleListener.firstValue.onEvent(
        visibleSnapshotOf(
            reviewDocument(bookingId = "newer", authorUid = "ana", rating = 5L, createdAt = 2_000),
            reviewDocument(bookingId = "older", authorUid = "bob", rating = 2L, createdAt = 1_000),
        ),
        null,
    )
    runCurrent()

    assertEquals(
        listOf(
            listOf(
                Review(
                    bookingId = "newer",
                    authorUid = "ana",
                    subjectUid = "lender",
                    rating = 5,
                    comment = "Great bike",
                    createdAt = Instant.ofEpochSecond(2_000),
                    subjectRole = ReviewRole.LENDER,
                ),
                expectedReview(
                    bookingId = "older",
                    authorUid = "bob",
                    rating = 2,
                    createdAt = 1_000,
                ),
            )
        ),
        emitted,
    )
  }

  @Test
  fun observeVisibleReviewsAboutEmitsTheNewListWhenAReviewBecomesVisible() = runTest {
    val emitted = collectVisibleReviews()

    visibleListener.firstValue.onEvent(
        visibleSnapshotOf(reviewDocument("older", createdAt = 1_000)),
        null,
    )
    runCurrent()
    // A counter-review or the 7-day job makes a newer review visible: the query puts it first.
    visibleListener.firstValue.onEvent(
        visibleSnapshotOf(
            reviewDocument("newer", createdAt = 2_000),
            reviewDocument("older", createdAt = 1_000),
        ),
        null,
    )
    runCurrent()

    assertEquals(
        listOf(
            listOf(expectedReview("older", createdAt = 1_000)),
            listOf(
                expectedReview("newer", createdAt = 2_000),
                expectedReview("older", createdAt = 1_000),
            ),
        ),
        emitted,
    )
  }

  @Test
  fun observeVisibleReviewsAboutSkipsBadDocumentsAndListsTheOthers() = runTest {
    val emitted = collectVisibleReviews()

    visibleListener.firstValue.onEvent(
        visibleSnapshotOf(
            reviewDocument("first"),
            reviewDocument("no author", authorUid = null),
            reviewDocument("half star", rating = 4.5),
            reviewDocument("second"),
        ),
        null,
    )
    runCurrent()

    assertEquals(listOf(listOf(expectedReview("first"), expectedReview("second"))), emitted)
  }

  @Test
  fun observeVisibleReviewsAboutFailsWithTheListenerError() = runTest {
    val error =
        FirebaseFirestoreException(
            "Permission denied",
            FirebaseFirestoreException.Code.PERMISSION_DENIED,
        )
    val failure = async {
      runCatching { repository.observeVisibleReviewsAbout("lender", ReviewRole.LENDER).first() }
          .exceptionOrNull()
    }
    runCurrent()

    visibleListener.firstValue.onEvent(null, error)

    assertSame(error, failure.await())
  }

  @Test
  fun observeVisibleReviewsAboutFailsOnANullSnapshot() = runTest {
    val failure = async {
      runCatching { repository.observeVisibleReviewsAbout("lender", ReviewRole.LENDER).first() }
          .exceptionOrNull()
    }
    runCurrent()

    visibleListener.firstValue.onEvent(null, null)

    assertTrue(failure.await() is IllegalStateException)
  }

  @Test
  fun observeVisibleReviewsAboutRemovesTheListenerWhenCollectionStops() = runTest {
    val job = launch {
      repository.observeVisibleReviewsAbout("lender", ReviewRole.LENDER).collect {}
    }
    runCurrent()
    verify(registration, never()).remove()

    job.cancel()
    runCurrent()

    verify(registration).remove()
  }

  @Test
  fun toReviewReadsRatingsOneAndFive() {
    assertEquals(1, FirebaseReviewRepository.toReview(reviewDocument(rating = 1L))?.rating)
    assertEquals(5, FirebaseReviewRepository.toReview(reviewDocument(rating = 5L))?.rating)
  }

  @Test
  fun toReviewReadsAMissingOrNonStringCommentAsEmpty() {
    assertEquals("", FirebaseReviewRepository.toReview(reviewDocument(comment = null))?.comment)
    assertEquals("", FirebaseReviewRepository.toReview(reviewDocument(comment = 42L))?.comment)
  }

  @Test
  fun toReviewReadsTheRenterRole() {
    assertEquals(
        ReviewRole.RENTER,
        FirebaseReviewRepository.toReview(reviewDocument(subjectRole = "RENTER"))?.subjectRole,
    )
  }

  @Test
  fun toReviewReadsAnUnknownOrMissingRoleAsNull() {
    // Only the query filters on the role, so the review is still listed.
    for (role in listOf(null, "lender", "OWNER", 1L)) {
      val read = FirebaseReviewRepository.toReview(reviewDocument(subjectRole = role))
      assertEquals("role $role", expectedReview(subjectRole = null), read)
    }
  }

  @Test
  fun toReviewSkipsAReviewWithoutAStringBookingId() {
    assertSkipped(reviewDocument(bookingId = null))
    assertSkipped(reviewDocument(bookingId = 42L))
  }

  @Test
  fun toReviewSkipsAReviewWithoutAStringAuthor() {
    assertSkipped(reviewDocument(authorUid = null))
    assertSkipped(reviewDocument(authorUid = 42L))
  }

  @Test
  fun toReviewSkipsAReviewWithoutAStringSubject() {
    assertSkipped(reviewDocument(subjectUid = null))
    assertSkipped(reviewDocument(subjectUid = 42L))
  }

  @Test
  fun toReviewSkipsARatingOutsideOneToFive() {
    assertSkipped(reviewDocument(rating = 0L))
    assertSkipped(reviewDocument(rating = 6L))
  }

  @Test
  fun toReviewSkipsARatingThatIsNotAWholeNumber() {
    assertSkipped(reviewDocument(rating = null))
    assertSkipped(reviewDocument(rating = "4"))
    assertSkipped(reviewDocument(rating = 4.5))
    // Firestore reads a stored whole number as a Long, so a Double is never a valid rating.
    assertSkipped(reviewDocument(rating = 4.0))
  }

  @Test
  fun toReviewSkipsAReviewWithoutATimestamp() {
    assertSkipped(reviewDocument(createdAt = null))
    assertSkipped(reviewDocument(createdAt = "2026-11-21T10:00:00Z"))
  }

  private fun signIn(uid: String) {
    val user = mock<FirebaseUser>()
    whenever(user.uid).thenReturn(uid)
    whenever(auth.currentUser).thenReturn(user)
  }

  /** A repository whose UTC day is [day]. */
  private fun repositoryOn(day: LocalDate) =
      FirebaseReviewRepository(firestore, auth, today = { day })

  /**
   * Asserts [submitReview] throws [IllegalArgumentException] before touching Firestore, and returns
   * it.
   */
  private suspend fun assertRefusedBeforeWriting(
      booking: Booking,
      rating: Int = 4,
      comment: String = "",
      repository: FirebaseReviewRepository = this.repository,
  ): Throwable? {
    val failure = runCatching {
      repository.submitReview(booking, rating, comment)
    }
        .exceptionOrNull()

    assertTrue(
        "Expected IllegalArgumentException, got $failure",
        failure is IllegalArgumentException,
    )
    verifyNoInteractions(firestore)
    return failure
  }

  /** The map passed to the review document's single `set`. */
  private fun storedReview(): Map<*, *> {
    val data = argumentCaptor<Any>()
    verify(document).set(data.capture())
    return data.firstValue as Map<*, *>
  }

  /** A stored review whose `bookingId` field holds [bookingId]: null when missing. */
  private fun review(bookingId: Any?): DocumentSnapshot {
    val document = mock<DocumentSnapshot>()
    whenever(document.get("bookingId")).thenReturn(bookingId)
    return document
  }

  private fun snapshotOf(vararg reviews: DocumentSnapshot): QuerySnapshot {
    val snapshot = mock<QuerySnapshot>()
    whenever(snapshot.documents).thenReturn(reviews.toList())
    return snapshot
  }

  /** Collects the visible reviews about "lender" as a lender in the background. */
  private fun kotlinx.coroutines.test.TestScope.collectVisibleReviews(): List<List<Review>> {
    val emitted = mutableListOf<List<Review>>()
    backgroundScope.launch {
      repository.observeVisibleReviewsAbout("lender", ReviewRole.LENDER).toList(emitted)
    }
    runCurrent()
    return emitted
  }

  /**
   * A review document about "lender" as a lender, whose fields hold the given values: null when
   * missing. [createdAt] is in epoch seconds when it is an [Int].
   */
  private fun reviewDocument(
      bookingId: Any? = "booking",
      authorUid: Any? = "renter",
      subjectUid: Any? = "lender",
      rating: Any? = 4L,
      comment: Any? = "Great bike",
      createdAt: Any? = 1_000,
      subjectRole: Any? = "LENDER",
  ): DocumentSnapshot {
    val fields =
        mapOf(
            "bookingId" to bookingId,
            "authorUid" to authorUid,
            "subjectUid" to subjectUid,
            "rating" to rating,
            "comment" to comment,
            "createdAt" to if (createdAt is Int) Timestamp(createdAt.toLong(), 0) else createdAt,
            "subjectRole" to subjectRole,
        )
    val document = mock<DocumentSnapshot>()
    whenever(document.get(any<String>())).thenAnswer { fields[it.getArgument<String>(0)] }
    return document
  }

  /** The [Review] [reviewDocument] holds when given the same values. */
  private fun expectedReview(
      bookingId: String = "booking",
      authorUid: String = "renter",
      rating: Int = 4,
      createdAt: Long = 1_000,
      subjectRole: ReviewRole? = ReviewRole.LENDER,
  ) =
      Review(
          bookingId = bookingId,
          authorUid = authorUid,
          subjectUid = "lender",
          rating = rating,
          comment = "Great bike",
          createdAt = Instant.ofEpochSecond(createdAt),
          subjectRole = subjectRole,
      )

  /** A result of the visible reviews query holding [reviews], from the cache when [fromCache]. */
  private fun visibleSnapshotOf(
      vararg reviews: DocumentSnapshot,
      fromCache: Boolean = false,
  ): QuerySnapshot {
    val metadata = mock<SnapshotMetadata>()
    whenever(metadata.isFromCache).thenReturn(fromCache)
    val snapshot = snapshotOf(*reviews)
    whenever(snapshot.metadata).thenReturn(metadata)
    whenever(snapshot.isEmpty).thenReturn(reviews.isEmpty())
    return snapshot
  }

  private fun assertSkipped(document: DocumentSnapshot) {
    assertNull(FirebaseReviewRepository.toReview(document))
  }

  private companion object {
    // The only booked day of the bookings here.
    val LAST_DAY: LocalDate = LocalDate.of(2026, 11, 20)
  }
}
