// Co-authored-by: Copilot (Auto)
// Co-authored-by: Claude Code (Claude Opus 5.5)
package com.android.polybazaar.booking.model

import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BookingTest {
  @Test
  fun existingBookingDefaultsAllConfirmationsToFalse() {
    val booking =
        Booking(
            "listing",
            "renter",
            "lender",
            setOf(LocalDate.of(2026, 12, 1)),
            BookingStatus.CONFIRMED,
            "id",
        )

    assertFalse(booking.handoverNotified)
    assertFalse(booking.renterHandoverConfirmed)
    assertFalse(booking.returnNotified)
    assertFalse(booking.lenderReturnConfirmed)
  }

  @Test
  fun aBookingCanBeCancelled_untilItIsCancelledHandedOverOrOver() {
    val today = LocalDate.of(2026, 11, 27)
    val booking =
        Booking(
            "listing",
            "renter",
            "lender",
            setOf(today.minusDays(1), today),
            BookingStatus.CONFIRMED,
            "id",
        )

    // Its last day is today: not over yet. A request can be cancelled too.
    assertTrue(booking.canBeCancelled(today))
    assertTrue(booking.copy(status = BookingStatus.REQUESTED).canBeCancelled(today))
    assertFalse(booking.copy(status = BookingStatus.CANCELLED).canBeCancelled(today))
    assertFalse(booking.copy(status = BookingStatus.DECLINED).canBeCancelled(today))
    assertFalse(booking.copy(handoverNotified = true).canBeCancelled(today))
    assertFalse(booking.canBeCancelled(today.plusDays(1)))
  }

  private val usdcBooking =
      Booking(
          "listing",
          "renter",
          "lender",
          setOf(LocalDate.of(2027, 1, 4), LocalDate.of(2027, 1, 8)),
          BookingStatus.CONFIRMED,
          paymentMethod = PaymentMethod.USDC,
          agreedPrice = 12.5,
      )

  @Test
  fun escrowTotal_isTheAgreedPriceForEachDay_onlyInUsdc() {
    // Two days that don't follow each other still count as two, like the request screen's total.
    assertEquals(25.0, usdcBooking.escrowTotal)
    assertNull(usdcBooking.copy(paymentMethod = PaymentMethod.CASH).escrowTotal)
    assertNull(usdcBooking.copy(agreedPrice = null).escrowTotal)
  }

  @Test
  fun aUsdcBookingAwaitsPayment_untilTheEscrowHasIt() {
    assertTrue(usdcBooking.awaitsPayment)
    assertFalse(
        usdcBooking.copy(payment = EscrowPayment(EscrowState.FUNDED, 25.0, "0x1")).awaitsPayment
    )
    assertFalse(usdcBooking.copy(paymentMethod = PaymentMethod.CASH).awaitsPayment)
  }

  @Test
  fun aFundedBooking_cannotBeCancelledUntilRefunded() {
    val today = LocalDate.of(2027, 1, 1)
    fun paid(state: EscrowState) = usdcBooking.copy(payment = EscrowPayment(state, 25.0, "0x1"))

    assertTrue(usdcBooking.canBeCancelled(today))
    assertFalse(paid(EscrowState.FUNDED).canBeCancelled(today))
    assertTrue(paid(EscrowState.REFUNDED).canBeCancelled(today))
  }

  private val funded = usdcBooking.copy(payment = EscrowPayment(EscrowState.FUNDED, 25.0, "0x1"))

  @Test
  fun onlyARefundAgainstSatisfied_isADispute() {
    val bothAnswered = funded.copy(renterRefundRequested = true, lenderSatisfied = true)

    assertTrue(bothAnswered.isDisputed)
    assertFalse(funded.copy(renterRefundRequested = true).isDisputed)
    assertFalse(funded.copy(lenderSatisfied = true).isDisputed)
    // Settled onchain meanwhile: nothing left for the admins.
    val refunded = EscrowPayment(EscrowState.REFUNDED, 25.0, "0x2")
    assertFalse(bothAnswered.copy(payment = refunded).isDisputed)
  }

  @Test
  fun settleDeadline_isThreeDaysAfterTheLastDay() {
    // usdcBooking's days are 4 and 8 Jan: the last one counts.
    assertEquals(LocalDate.of(2027, 1, 11), usdcBooking.settleDeadline)
  }

  @Test
  fun theRenterAsksForARefund_andTheLenderSaysSatisfied_onceEach_whileFunded() {
    assertTrue(funded.canRequestRefund)
    assertFalse(funded.copy(renterRefundRequested = true).canRequestRefund)
    assertFalse(usdcBooking.canRequestRefund)

    // The lender only once the item is back.
    assertFalse(funded.canConfirmSatisfied)
    val returned = funded.copy(lenderReturnConfirmed = true)
    assertTrue(returned.canConfirmSatisfied)
    assertFalse(returned.copy(lenderSatisfied = true).canConfirmSatisfied)
  }
}
