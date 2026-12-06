// Co-authored-by: Claude Code (Claude Opus 5.5)
package com.android.polybazaar.review.model

import com.android.polybazaar.booking.model.Booking
import com.android.polybazaar.booking.model.BookingStatus
import java.time.Duration
import java.time.Instant
import java.time.LocalDate

/** Review rules shared by the review screen and the repository; match firestore.rules. */
object ReviewRules {
  const val MIN_RATING = 1
  const val MAX_RATING = 5
  const val MAX_COMMENT_LENGTH = 500

  /** Whether [rating] is a whole number of stars from [MIN_RATING] to [MAX_RATING]. */
  fun isValidRating(rating: Int): Boolean = rating in MIN_RATING..MAX_RATING

  /**
   * The length [MAX_COMMENT_LENGTH] applies to: the trimmed comment, as saved, in UTF-16 units.
   *
   * UTF-16 units on purpose, as [String.length] counts them and as the security rules' `size()`
   * does, so an emoji counts as 2. Counting code points would let the app accept comments the rules
   * refuse.
   */
  fun countedLength(comment: String): Int = comment.trim().length

  /** Whether [comment] fits in [MAX_COMMENT_LENGTH]; an empty comment is fine, it is optional. */
  fun isValidComment(comment: String): Boolean = countedLength(comment) <= MAX_COMMENT_LENGTH

  /**
   * Whether [booking] is completed: confirmed, and the lender confirmed the item came back, the
   * last step of the handover and return. A cancelled booking is never completed.
   */
  fun isCompleted(booking: Booking): Boolean =
      booking.status == BookingStatus.CONFIRMED && booking.lenderReturnConfirmed

  /**
   * The uid of the party [authorUid] reviews in [booking]: the lender for the renter, the renter
   * for the lender, or null when [authorUid] is neither.
   */
  fun subjectOf(booking: Booking, authorUid: String): String? =
      when (authorUid) {
        booking.renterUid -> booking.lenderUid
        booking.lenderUid -> booking.renterUid
        else -> null
      }

  /**
   * Days after the last booked day from which the renter may review a booking whose return the
   * lender never confirmed (#549). Same delay as `isReturnOverdueForRenter` in firestore.rules.
   */
  const val REVIEW_WITHOUT_RETURN_AFTER_DAYS = 7L

  /**
   * Whether [booking] is confirmed, its return not confirmed, and [today] is at least
   * [REVIEW_WITHOUT_RETURN_AFTER_DAYS] after its last booked day (last day 10 Dec: from 17 Dec,
   * included), whatever its handover steps. A cancelled or declined booking never is.
   *
   * It lets the renter review a lender who never confirms the return, which would otherwise block
   * their review forever (#549). [today] is the UTC day, the one firestore.rules gets from
   * `request.time`, so the app never offers a review the server refuses; it is passed in so the
   * rule never reads the clock. Same rule as `isReturnOverdueForRenter` in firestore.rules.
   */
  fun isReturnOverdue(booking: Booking, today: LocalDate): Boolean {
    val lastDay = booking.days.maxOrNull() ?: return false
    return booking.status == BookingStatus.CONFIRMED &&
        !booking.lenderReturnConfirmed &&
        !today.isBefore(lastDay.plusDays(REVIEW_WITHOUT_RETURN_AFTER_DAYS))
  }

  /**
   * Whether [uid] may review [booking] on [today]: either party once the booking is completed, or
   * its renter only once the return is overdue ([isReturnOverdue]). The lender still needs the
   * return confirmation. [uid] always reviews the other party ([subjectOf]).
   *
   * [today] is the UTC day (`LocalDate.now(ZoneOffset.UTC)`), passed in so the rule never reads the
   * clock. "Once per booking" is not checked here: the repository's fixed review id and the
   * security rules make a second review of the same booking by the same author impossible.
   */
  fun canReview(booking: Booking, uid: String, today: LocalDate): Boolean =
      subjectOf(booking, uid) != null &&
          (isCompleted(booking) || (uid == booking.renterUid && isReturnOverdue(booking, today)))

  /** How long a review stays hidden when the other party has not reviewed back. */
  val VISIBLE_AFTER: Duration = Duration.ofDays(7)

  /**
   * Whether [review] can be shown at [now]: once the other party of the booking has submitted a
   * review too ([counterpartSubmitted]), or once [VISIBLE_AFTER] has passed since
   * [Review.createdAt], exactly 7 days included. A [now] before [Review.createdAt] (clock skew)
   * counts as not yet passed.
   *
   * The author always sees their own review; showing it to them is the caller's job, not this
   * function's. [now] is passed in so the rule never reads the system clock.
   */
  fun isVisible(review: Review, counterpartSubmitted: Boolean, now: Instant): Boolean =
      counterpartSubmitted || !now.isBefore(review.createdAt + VISIBLE_AFTER)
}
