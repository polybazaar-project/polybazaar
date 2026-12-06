// Co-authored-by: Claude Code (Claude Opus 5.5)
package com.android.polybazaar.review.model

import android.util.Log
import com.android.polybazaar.booking.model.Booking
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.MetadataChanges
import com.google.firebase.firestore.Query
import java.time.LocalDate
import java.time.ZoneOffset
import java.util.concurrent.Executor
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow

/** [ReviewRepository] backed by the Firestore `reviews` collection. */
class FirebaseReviewRepository(
    private val firestore: FirebaseFirestore = FirebaseFirestore.getInstance(),
    private val auth: FirebaseAuth = FirebaseAuth.getInstance(),
    private val logWriteFailure: (Exception) -> Unit = {
      Log.e("ReviewRepository", "Review write failed", it)
    },
    // The UTC day, the one the security rules get from request.time (ReviewRules.canReview).
    private val today: () -> LocalDate = { LocalDate.now(ZoneOffset.UTC) },
) : ReviewRepository {

  override suspend fun submitReview(
      booking: Booking,
      rating: Int,
      comment: String,
      onWriteFailure: (Exception) -> Unit,
  ) {
    val authorUid = signedInUid("Sign in to review a booking")
    // The booking id becomes part of the document id: a blank one (a booking not read from
    // Firestore) would share one document for every such review, and a `/` would make it a path.
    require(booking.id.isNotBlank() && '/' !in booking.id) {
      "A review needs the id of a stored booking"
    }
    require(ReviewRules.canReview(booking, authorUid, today())) {
      "Only a party of a completed booking, or its renter 7 days after the last day, can review it"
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

  override fun observeReviewedBookingIds(): Flow<Set<String>> = callbackFlow {
    val authorUid = signedInUid("Sign in to see your reviews")
    // No MetadataChanges.INCLUDE: a review queued offline already fires a snapshot, and only the
    // booking ids matter here, not whether the server has confirmed them yet.
    val registration =
        firestore.collection(REVIEWS).whereEqualTo(AUTHOR_UID, authorUid).addSnapshotListener {
            snapshot,
            error ->
          when {
            error != null -> close(error)
            snapshot == null -> close(IllegalStateException("Review snapshot was null"))
            // A review without a string booking id is bad data: skip it rather than fail the
            // flow. `as? String`, not getString, which throws when the field has another type.
            else ->
                trySend(
                    snapshot.documents.mapNotNullTo(mutableSetOf()) {
                      it.get(BOOKING_ID) as? String
                    }
                )
          }
        }
    awaitClose { registration.remove() }
  }

  override fun observeVisibleReviewsAbout(uid: String, role: ReviewRole): Flow<List<Review>> =
      callbackFlow {
        // Exactly the fields and order of the composite index on reviews (#613). The query itself
        // leaves out the hidden reviews and the other role; the rules only allow it with
        // visible == true.
        val query =
            firestore
                .collection(REVIEWS)
                .whereEqualTo(SUBJECT_UID, uid)
                .whereEqualTo(SUBJECT_ROLE, role.name)
                .whereEqualTo(VISIBLE, true)
                .orderBy(CREATED_AT, Query.Direction.DESCENDING)
        // MetadataChanges.INCLUDE, so the server's answer arrives as a new snapshot even when it
        // matches an empty result from the cache.
        val registration =
            query.addSnapshotListener(MetadataChanges.INCLUDE) { snapshot, error ->
              when {
                error != null -> close(error)
                snapshot == null -> close(IllegalStateException("Review snapshot was null"))
                // An empty cache may only mean the reviews were never loaded: wait for the server
                // rather than show "no reviews". A non-empty cached list is shown.
                snapshot.metadata.isFromCache && snapshot.isEmpty -> Unit
                else -> trySend(snapshot.documents.mapNotNull(::toReview))
              }
            }
        awaitClose { registration.remove() }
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

    // Written by the Cloud Functions (#611), never by the app.
    const val SUBJECT_ROLE = "subjectRole"
    const val VISIBLE = "visible"

    /** The id of [authorUid]'s review of the booking [bookingId]. */
    internal fun documentId(bookingId: String, authorUid: String) = "${bookingId}_$authorUid"

    /**
     * The review stored in [document], or null when the document is bad data: a missing or
     * non-string booking id, author or subject, a rating that isn't a whole number from
     * [ReviewRules.MIN_RATING] to [ReviewRules.MAX_RATING], or a `createdAt` that isn't a
     * timestamp. A missing or non-string comment reads as empty, and an unknown or missing role as
     * null. Fields are read with `as?`, not getString or getLong, which throw on another type.
     */
    internal fun toReview(document: DocumentSnapshot): Review? {
      val bookingId = document.get(BOOKING_ID) as? String ?: return null
      val authorUid = document.get(AUTHOR_UID) as? String ?: return null
      val subjectUid = document.get(SUBJECT_UID) as? String ?: return null
      // Firestore reads a whole number as a Long; a Double such as 4.5 is bad data.
      val rating =
          (document.get(RATING) as? Long)
              ?.takeIf { it in ReviewRules.MIN_RATING..ReviewRules.MAX_RATING }
              ?.toInt() ?: return null
      val createdAt = (document.get(CREATED_AT) as? Timestamp)?.toInstant() ?: return null
      val role = document.get(SUBJECT_ROLE) as? String
      return Review(
          bookingId = bookingId,
          authorUid = authorUid,
          subjectUid = subjectUid,
          rating = rating,
          comment = document.get(COMMENT) as? String ?: "",
          createdAt = createdAt,
          subjectRole = ReviewRole.entries.firstOrNull { it.name == role },
      )
    }
  }
}
