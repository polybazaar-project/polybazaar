// Co-authored-by: Claude Code (Claude Opus 5.5)
package com.android.polybazaar.review.model

import android.util.Log
import com.android.polybazaar.booking.model.Booking
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import java.util.concurrent.Executor

/** [ReviewRepository] backed by the Firestore `reviews` collection. */
class FirebaseReviewRepository(
    private val firestore: FirebaseFirestore = FirebaseFirestore.getInstance(),
    private val auth: FirebaseAuth = FirebaseAuth.getInstance(),
    private val logWriteFailure: (Exception) -> Unit = {
      Log.e("ReviewRepository", "Review write failed", it)
    },
) : ReviewRepository {

  override suspend fun submitReview(
      booking: Booking,
      rating: Int,
      comment: String,
      onWriteFailure: (Exception) -> Unit,
  ) {
    val authorUid = signedInUid("Sign in to review a booking")
    require(ReviewRules.canReview(booking, authorUid)) {
      "Only a party of a completed booking can review it"
    }
    require(ReviewRules.isValidRating(rating)) {
      "A rating must be from ${ReviewRules.MIN_RATING} to ${ReviewRules.MAX_RATING} stars"
    }
    require(ReviewRules.isValidComment(comment)) {
      "A comment must be at most ${ReviewRules.MAX_COMMENT_LENGTH} characters"
    }
    firestore
        .collection(REVIEWS)
        // A fixed id, so an author has at most one review per booking: the rules (#439) refuse
        // any write to an existing review, so a second one fails instead of replacing the first.
        .document(documentId(booking.id, authorUid))
        .set(
            mapOf(
                BOOKING_ID to booking.id,
                AUTHOR_UID to authorUid,
                SUBJECT_UID to ReviewRules.subjectOf(booking, authorUid),
                RATING to rating,
                COMMENT to comment.trim(),
                CREATED_AT to FieldValue.serverTimestamp(),
            )
        )
        .addOnFailureListener(Executor { it.run() }) {
          logWriteFailure(it)
          onWriteFailure(it)
        }
  }

  /** The signed-in user's uid, or an UNAUTHENTICATED failure saying [message]. */
  private fun signedInUid(message: String): String =
      auth.currentUser?.uid
          ?: throw FirebaseFirestoreException(
              message,
              FirebaseFirestoreException.Code.UNAUTHENTICATED,
          )

  internal companion object {
    const val REVIEWS = "reviews"

    // The stored field names; the security rules (#439) must use the same ones.
    const val BOOKING_ID = "bookingId"
    const val AUTHOR_UID = "authorUid"
    const val SUBJECT_UID = "subjectUid"
    const val RATING = "rating"
    const val COMMENT = "comment"
    const val CREATED_AT = "createdAt"

    /** The id of [authorUid]'s review of the booking [bookingId]. */
    internal fun documentId(bookingId: String, authorUid: String) = "${bookingId}_$authorUid"
  }
}
