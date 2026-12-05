// Co-authored-by: Claude Code (Claude Opus 5.5)
package com.android.polybazaar.review.model

import com.android.polybazaar.booking.model.Booking
import com.android.polybazaar.booking.model.BookingStatus
import com.google.android.gms.tasks.TaskCompletionSource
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
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.QuerySnapshot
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
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.mockito.kotlin.any
import org.mockito.kotlin.argumentCaptor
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

  private companion object {
    // The only booked day of the bookings here.
    val LAST_DAY: LocalDate = LocalDate.of(2026, 11, 20)
  }
}
