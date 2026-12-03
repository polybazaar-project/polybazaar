// Co-authored-by: Claude Code (Claude Opus 5.5)
package com.android.polybazaar.review.model

import com.android.polybazaar.booking.model.Booking
import com.android.polybazaar.booking.model.BookingStatus
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ReviewRulesTest {

  @Test
  fun isValidRating_acceptsOneAndFive() {
    assertTrue(ReviewRules.isValidRating(ReviewRules.MIN_RATING))
    assertTrue(ReviewRules.isValidRating(ReviewRules.MAX_RATING))
  }

  @Test
  fun isValidRating_refusesZeroSixAndNegative() {
    assertFalse(ReviewRules.isValidRating(0))
    assertFalse(ReviewRules.isValidRating(6))
    assertFalse(ReviewRules.isValidRating(-1))
  }

  @Test
  fun countedLength_ignoresWhitespaceAtBothEnds() {
    assertEquals(5, ReviewRules.countedLength("  \n great \t "))
  }

  @Test
  fun countedLength_countsUtf16Units() {
    assertEquals(2, ReviewRules.countedLength("😀"))
  }

  @Test
  fun isValidComment_acceptsEmptyAndWhitespaceOnly() {
    assertEquals(0, ReviewRules.countedLength("   "))
    assertTrue(ReviewRules.isValidComment(""))
    assertTrue(ReviewRules.isValidComment("   "))
  }

  @Test
  fun isValidComment_appliesTheLimitToTheCountedLength() {
    val max = "a".repeat(ReviewRules.MAX_COMMENT_LENGTH)

    assertTrue(ReviewRules.isValidComment(max))
    assertTrue(ReviewRules.isValidComment("  $max  "))
    assertFalse(ReviewRules.isValidComment(max + "a"))
  }

  @Test
  fun isValidComment_countsAnEmojiAsTwo() {
    val oneUnderMax = "a".repeat(ReviewRules.MAX_COMMENT_LENGTH - 1)

    assertFalse(ReviewRules.isValidComment(oneUnderMax + "😀"))
  }

  @Test
  fun isValidComment_acceptsAnEmojiThatEndsExactlyAtTheLimit() {
    val twoUnderMax = "a".repeat(ReviewRules.MAX_COMMENT_LENGTH - 2)

    assertTrue(ReviewRules.isValidComment(twoUnderMax + "😀"))
  }

  @Test
  fun isCompleted_confirmedAndReturnConfirmed_isTrue() {
    assertTrue(ReviewRules.isCompleted(completedBooking))
  }

  @Test
  fun isCompleted_confirmedWithoutReturnConfirmed_isFalse() {
    assertFalse(ReviewRules.isCompleted(booking(BookingStatus.CONFIRMED, returnConfirmed = false)))
  }

  @Test
  fun isCompleted_requestedOrCancelledWithTheFlag_isFalse() {
    assertFalse(ReviewRules.isCompleted(booking(BookingStatus.REQUESTED, returnConfirmed = true)))
    assertFalse(ReviewRules.isCompleted(booking(BookingStatus.CANCELLED, returnConfirmed = true)))
  }

  @Test
  fun subjectOf_renter_isTheLender() {
    assertEquals(LENDER, ReviewRules.subjectOf(completedBooking, RENTER))
  }

  @Test
  fun subjectOf_lender_isTheRenter() {
    assertEquals(RENTER, ReviewRules.subjectOf(completedBooking, LENDER))
  }

  @Test
  fun subjectOf_stranger_isNull() {
    assertNull(ReviewRules.subjectOf(completedBooking, STRANGER))
  }

  @Test
  fun canReview_partiesOfACompletedBooking_isTrue() {
    assertTrue(ReviewRules.canReview(completedBooking, RENTER, TODAY))
    assertTrue(ReviewRules.canReview(completedBooking, LENDER, TODAY))
  }

  @Test
  fun canReview_stranger_isFalse() {
    assertFalse(ReviewRules.canReview(completedBooking, STRANGER, TODAY))
  }

  @Test
  fun canReview_partiesOfABookingNotCompleted_isFalse() {
    val notCompleted = booking(BookingStatus.CONFIRMED, returnConfirmed = false)

    assertFalse(ReviewRules.canReview(notCompleted, RENTER, TODAY))
    assertFalse(ReviewRules.canReview(notCompleted, LENDER, TODAY))
  }

  @Test
  fun canReview_renterSixDaysAfterTheLastDayWithoutReturn_isFalse() {
    assertFalse(ReviewRules.canReview(unreturned(), RENTER, LAST_DAY.plusDays(6)))
  }

  @Test
  fun canReview_renterExactlySevenDaysAfterTheLastDayWithoutReturn_isTrue() {
    assertTrue(ReviewRules.canReview(unreturned(), RENTER, LAST_DAY.plusDays(7)))
  }

  @Test
  fun canReview_renterEightDaysAfterTheLastDayWithoutReturn_isTrue() {
    assertTrue(ReviewRules.canReview(unreturned(), RENTER, LAST_DAY.plusDays(8)))
  }

  @Test
  fun canReview_renterAfterTheDelayWithEveryOtherStepDone_isTrue() {
    val returnNotified =
        unreturned()
            .copy(handoverNotified = true, renterHandoverConfirmed = true, returnNotified = true)

    assertTrue(ReviewRules.canReview(returnNotified, RENTER, LAST_DAY.plusDays(7)))
  }

  @Test
  fun canReview_lenderThirtyDaysAfterTheLastDayWithoutReturn_isFalse() {
    assertFalse(ReviewRules.canReview(unreturned(), LENDER, LAST_DAY.plusDays(30)))
  }

  @Test
  fun canReview_strangerThirtyDaysAfterTheLastDayWithoutReturn_isFalse() {
    assertFalse(ReviewRules.canReview(unreturned(), STRANGER, LAST_DAY.plusDays(30)))
  }

  @Test
  fun canReview_renterOfACancelledBookingThirtyDaysAfter_isFalse() {
    val cancelled = unreturned(BookingStatus.CANCELLED)

    assertFalse(ReviewRules.canReview(cancelled, RENTER, LAST_DAY.plusDays(30)))
  }

  @Test
  fun canReview_renterOfADeclinedBookingThirtyDaysAfter_isFalse() {
    val declined = unreturned(BookingStatus.DECLINED)

    assertFalse(ReviewRules.canReview(declined, RENTER, LAST_DAY.plusDays(30)))
  }

  @Test
  fun canReview_partiesOfACompletedBookingThirtyDaysAfter_isTrue() {
    assertTrue(ReviewRules.canReview(completedBooking, RENTER, LAST_DAY.plusDays(30)))
    assertTrue(ReviewRules.canReview(completedBooking, LENDER, LAST_DAY.plusDays(30)))
  }

  @Test
  fun canReview_nonContiguousDays_countsFromTheLastDay() {
    val spread = unreturned(days = setOf(LAST_DAY.minusDays(30), LAST_DAY))

    assertFalse(ReviewRules.canReview(spread, RENTER, LAST_DAY.plusDays(6)))
  }

  @Test
  fun isReturnOverdue_returnConfirmed_isFalse() {
    assertFalse(ReviewRules.isReturnOverdue(completedBooking, LAST_DAY.plusDays(30)))
  }

  @Test
  fun isReturnOverdue_noDays_isFalse() {
    assertFalse(ReviewRules.isReturnOverdue(unreturned(days = emptySet()), LAST_DAY.plusDays(30)))
  }

  @Test
  fun isVisible_counterpartSubmitted_isVisibleRightAfterCreation() {
    assertTrue(ReviewRules.isVisible(review, counterpartSubmitted = true, now = CREATED_AT))
  }

  @Test
  fun isVisible_notSubmitted_oneMillisecondBeforeSevenDays_isHidden() {
    val now = CREATED_AT + ReviewRules.VISIBLE_AFTER - Duration.ofMillis(1)

    assertFalse(ReviewRules.isVisible(review, counterpartSubmitted = false, now = now))
  }

  @Test
  fun isVisible_notSubmitted_exactlySevenDays_isVisible() {
    val now = CREATED_AT + Duration.ofDays(7)

    assertTrue(ReviewRules.isVisible(review, counterpartSubmitted = false, now = now))
  }

  @Test
  fun isVisible_notSubmitted_afterSevenDays_isVisible() {
    val now = CREATED_AT + Duration.ofDays(30)

    assertTrue(ReviewRules.isVisible(review, counterpartSubmitted = false, now = now))
  }

  @Test
  fun isVisible_nowBeforeCreation_notSubmitted_isHidden() {
    val now = CREATED_AT - Duration.ofMinutes(5)

    assertFalse(ReviewRules.isVisible(review, counterpartSubmitted = false, now = now))
  }

  @Test
  fun isVisible_nowBeforeCreation_counterpartSubmitted_isVisible() {
    val now = CREATED_AT - Duration.ofMinutes(5)

    assertTrue(ReviewRules.isVisible(review, counterpartSubmitted = true, now = now))
  }

  private companion object {
    val CREATED_AT: Instant = Instant.parse("2026-11-10T12:00:00Z")

    // The only booked day of the bookings below, unless a test passes others.
    val LAST_DAY: LocalDate = LocalDate.of(2026, 11, 2)

    // The day after the booking: well before its return is overdue.
    val TODAY: LocalDate = LocalDate.of(2026, 11, 3)

    const val RENTER = "renter"
    const val LENDER = "lender"
    const val STRANGER = "stranger"

    val completedBooking = booking(BookingStatus.CONFIRMED, returnConfirmed = true)

    fun booking(
        status: BookingStatus,
        returnConfirmed: Boolean,
        days: Set<LocalDate> = setOf(LAST_DAY),
    ) =
        Booking(
            listingId = "listing",
            renterUid = RENTER,
            lenderUid = LENDER,
            days = days,
            status = status,
            lenderReturnConfirmed = returnConfirmed,
        )

    // A booking whose lender never confirmed the return.
    fun unreturned(
        status: BookingStatus = BookingStatus.CONFIRMED,
        days: Set<LocalDate> = setOf(LAST_DAY),
    ) = booking(status, returnConfirmed = false, days = days)

    val review = review(createdAt = CREATED_AT)

    fun review(createdAt: Instant) =
        Review(
            bookingId = "booking",
            authorUid = RENTER,
            subjectUid = LENDER,
            rating = 4,
            createdAt = createdAt,
        )
  }
}
