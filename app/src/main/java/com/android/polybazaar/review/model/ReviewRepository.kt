// Co-authored-by: Claude Code (Claude Opus 5.5)
package com.android.polybazaar.review.model

import com.android.polybazaar.booking.model.Booking
import kotlinx.coroutines.flow.Flow

/** Stores the reviews written after a completed booking, by either of its parties. */
interface ReviewRepository {
  /**
   * Queues the signed-in user's review of the other party of [booking] without waiting for server
   * confirmation; offline, the write stays queued until the connection returns. Works for either
   * party: the renter reviews the lender, the lender reviews the renter. If the server later
   * rejects it, for example a second review of the same booking refused by the rules, the failure
   * reaches [onWriteFailure].
   *
   * @param rating the number of stars, from [ReviewRules.MIN_RATING] to [ReviewRules.MAX_RATING].
   * @param comment optional; saved trimmed, at most [ReviewRules.MAX_COMMENT_LENGTH] long.
   * @param onWriteFailure receives a write failure that arrives after local queuing.
   * @throws IllegalArgumentException when the signed-in user can't review [booking] (not completed,
   *   or not one of its parties), [booking]'s id is blank or contains `/`, or the rating or comment
   *   is invalid.
   * @throws com.google.firebase.firestore.FirebaseFirestoreException UNAUTHENTICATED when nobody is
   *   signed in.
   */
  suspend fun submitReview(
      booking: Booking,
      rating: Int,
      comment: String,
      onWriteFailure: (Exception) -> Unit = {},
  )

  /**
   * Observes the ids of the bookings the signed-in user has reviewed, including reviews still
   * queued offline. A review the server rejects disappears from the set in a later emission.
   *
   * The flow fails when nobody is signed in or Firestore refuses the query.
   */
  fun observeReviewedBookingIds(): Flow<Set<String>>

  /**
   * Observes the reviews about [uid] as [role] that others may see, newest first, and emits again
   * when one is added or becomes visible.
   *
   * An empty result from the device's cache is held back until the server answers, so a list never
   * loaded doesn't read as "no reviews" offline; cached reviews are emitted. Bad documents are left
   * out. The flow fails when Firestore refuses the query, for example when nobody verified is
   * signed in.
   */
  fun observeVisibleReviewsAbout(uid: String, role: ReviewRole): Flow<List<Review>>
}
