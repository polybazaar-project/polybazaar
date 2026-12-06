// Co-authored-by: Claude Code (Claude Opus 5.5)
package com.android.polybazaar.review.model

import com.android.polybazaar.booking.model.Booking
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map

/**
 * A [ReviewRepository] in memory, for tests.
 *
 * [submitReview] records each call in [submitted] and keeps its `onWriteFailure` in [writeFailure],
 * so a test can fire the server's late rejection. It then throws [submitFailure] when set, waits
 * for [pendingSubmit] when set, and adds the booking id to [reviewedBookingIds], like a write
 * queued locally. Firing [writeFailure] does not remove the id: the test does it, as Firestore
 * drops the rejected review in a later snapshot.
 *
 * [observeReviewedBookingIds] fails with [observeFailure] when set, otherwise follows
 * [reviewedBookingIds].
 *
 * [observeVisibleReviewsAbout] fails with [visibleReviewsFailure] when set, otherwise follows
 * [visibleReviews], keeping the reviews about the given user in the given role, newest first.
 */
class FakeReviewRepository : ReviewRepository {
  /** One call to [submitReview]. */
  data class Submitted(val booking: Booking, val rating: Int, val comment: String)

  /** The calls to [submitReview], in order. */
  val submitted = mutableListOf<Submitted>()

  /** How many times [submitReview] was called. */
  val submitCount: Int
    get() = submitted.size

  /** Thrown by [submitReview] at once, like an invalid review or a signed-out user. */
  var submitFailure: Exception? = null

  /** The `onWriteFailure` of the last [submitReview] call, to fire a late rejection. */
  var writeFailure: ((Exception) -> Unit)? = null

  /** When set, [submitReview] waits for it before returning, to look at a send in progress. */
  var pendingSubmit: CompletableDeferred<Unit>? = null

  /** The ids of the bookings the signed-in user has reviewed, as [observeReviewedBookingIds]. */
  val reviewedBookingIds = MutableStateFlow<Set<String>>(emptySet())

  /** When set, [observeReviewedBookingIds] fails with it instead of emitting. */
  var observeFailure: Exception? = null

  /**
   * The reviews others may see, about anyone, in any order; [observeVisibleReviewsAbout] filters
   * and sorts them.
   */
  val visibleReviews = MutableStateFlow<List<Review>>(emptyList())

  /** When set, [observeVisibleReviewsAbout] fails with it instead of emitting. */
  var visibleReviewsFailure: Exception? = null

  override suspend fun submitReview(
      booking: Booking,
      rating: Int,
      comment: String,
      onWriteFailure: (Exception) -> Unit,
  ) {
    submitted += Submitted(booking, rating, comment)
    writeFailure = onWriteFailure
    submitFailure?.let { throw it }
    pendingSubmit?.await()
    reviewedBookingIds.value += booking.id
  }

  override fun observeReviewedBookingIds(): Flow<Set<String>> = flow {
    observeFailure?.let { throw it }
    emitAll(reviewedBookingIds)
  }

  override fun observeVisibleReviewsAbout(uid: String, role: ReviewRole): Flow<List<Review>> =
      flow {
        visibleReviewsFailure?.let { throw it }
        emitAll(
            visibleReviews.map { reviews ->
              reviews
                  .filter { it.subjectUid == uid && it.subjectRole == role }
                  .sortedByDescending { it.createdAt }
            }
        )
      }
}
