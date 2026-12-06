// Co-authored-by: Claude Code (Claude Opus 5.5)
package com.android.polybazaar.review.model

/**
 * The part the reviewed party played in the booking a [Review] is about.
 *
 * The names are the strings stored in a review's `subjectRole` field, written by the Cloud
 * Functions (`functions/src/review.js`): renaming a value breaks reading the stored reviews.
 */
enum class ReviewRole {
  /** The reviewed party lent the item: a renter wrote the review. */
  LENDER,
  /** The reviewed party rented the item: the lender wrote the review. */
  RENTER,
}
