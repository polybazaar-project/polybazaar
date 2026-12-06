// Co-authored-by: Claude Code (Claude Opus 5.5)
package com.android.polybazaar.review.model

import java.time.Instant

/**
 * A rating and an optional comment one party of a completed booking leaves about the other.
 *
 * The same model serves both directions: a renter reviewing the lender and a lender reviewing the
 * renter. The class does not validate its values, so a document read from Firestore never crashes
 * the app; [ReviewRules] holds the rules a review must follow before it is written.
 *
 * @property bookingId ID of the booking the review is about.
 * @property authorUid uid of the party who wrote the review, the renter or the lender of the
 *   booking.
 * @property subjectUid uid of the party being reviewed, the other party of the booking.
 * @property rating the number of stars, from 1 to 5.
 * @property comment the optional text, empty when the author wrote none.
 * @property createdAt when the author submitted the review.
 * @property subjectRole who the subject was in that booking, its lender or its renter; null for a
 *   review written before the Cloud Functions tagged reviews (#611) that the backfill didn't tag.
 */
data class Review(
    val bookingId: String,
    val authorUid: String,
    val subjectUid: String,
    val rating: Int,
    val comment: String = "",
    val createdAt: Instant,
    val subjectRole: ReviewRole? = null,
)
