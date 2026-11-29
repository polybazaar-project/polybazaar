// Co-authored-by: Claude Code (Claude Opus 5.5)
package com.android.polybazaar.review.model

import com.android.polybazaar.booking.model.Booking
import com.android.polybazaar.booking.model.BookingStatus
import com.google.android.gms.tasks.TaskCompletionSource
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.firestore.CollectionReference
import com.google.firebase.firestore.DocumentReference
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import java.time.LocalDate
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
import org.mockito.kotlin.verify
import org.mockito.kotlin.verifyNoInteractions
import org.mockito.kotlin.whenever

class FirebaseReviewRepositoryTest {
  private val firestore = mock<FirebaseFirestore>()
  private val auth = mock<FirebaseAuth>()
  private val collection = mock<CollectionReference>()
  private val document = mock<DocumentReference>()
  // Never completed unless a test does it: the server has not confirmed the write yet.
  private val write = TaskCompletionSource<Void>()
  private val repository = FirebaseReviewRepository(firestore, auth)

  /** A booking the renter and the lender can both review: confirmed and returned. */
  private val completed =
      Booking(
          listingId = "listing",
          renterUid = "renter",
          lenderUid = "lender",
          days = setOf(LocalDate.of(2026, 11, 20)),
          status = BookingStatus.CONFIRMED,
          id = "booking",
          lenderReturnConfirmed = true,
      )

  @Before
  fun setUp() {
    signIn("renter")
    whenever(firestore.collection("reviews")).thenReturn(collection)
    whenever(collection.document(any())).thenReturn(document)
    whenever(document.set(any<Map<String, Any>>())).thenReturn(write.task)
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
  fun submitReviewRejectsRatingsOutsideOneToFive() = runTest {
    assertRefusedBeforeWriting(completed, rating = 0)
    assertRefusedBeforeWriting(completed, rating = 6)
  }

  @Test
  fun submitReviewRejectsACommentOverTheLimitOnceTrimmed() = runTest {
    assertRefusedBeforeWriting(completed, comment = "  " + "a".repeat(501) + "  ")
  }

  @Test
  fun laterWriteFailureIsLoggedAndReportedOnce() = runTest {
    val logged = mutableListOf<Exception>()
    val reported = mutableListOf<Exception>()
    val repository = FirebaseReviewRepository(firestore, auth) { logged += it }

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
    val repository = FirebaseReviewRepository(firestore, auth) { logged += it }

    repository.submitReview(completed, rating = 4, comment = "") { reported += it }
    write.setResult(null)

    assertTrue(logged.isEmpty())
    assertTrue(reported.isEmpty())
  }

  private fun signIn(uid: String) {
    val user = mock<FirebaseUser>()
    whenever(user.uid).thenReturn(uid)
    whenever(auth.currentUser).thenReturn(user)
  }

  /** Asserts [submitReview] throws [IllegalArgumentException] before touching Firestore. */
  private suspend fun assertRefusedBeforeWriting(
      booking: Booking,
      rating: Int = 4,
      comment: String = "",
  ) {
    val failure = runCatching {
      repository.submitReview(booking, rating, comment)
    }.exceptionOrNull()

    assertTrue(
        "Expected IllegalArgumentException, got $failure",
        failure is IllegalArgumentException,
    )
    verifyNoInteractions(firestore)
  }

  /** The map passed to the review document's single `set`. */
  private fun storedReview(): Map<*, *> {
    val data = argumentCaptor<Any>()
    verify(document).set(data.capture())
    return data.firstValue as Map<*, *>
  }
}
