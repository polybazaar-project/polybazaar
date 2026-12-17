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

    // Its last day is today: not over yet. A request is withdrawn or declined instead (#400).
    assertTrue(booking.canBeCancelled(today))
    assertFalse(booking.copy(status = BookingStatus.REQUESTED).canBeCancelled(today))
    assertFalse(booking.copy(status = BookingStatus.CANCELLED).canBeCancelled(today))
    assertFalse(booking.copy(status = BookingStatus.DECLINED).canBeCancelled(today))
    assertFalse(booking.copy(handoverNotified = true).canBeCancelled(today))
    assertFalse(booking.canBeCancelled(today.plusDays(1)))
  }

  @Test
  fun canBeWithdrawn_onlyARequestNotOverYet() {
    val today = LocalDate.of(2026, 11, 27)
    val request =
        Booking(
            "listing",
            "renter",
            "lender",
            setOf(today.minusDays(1), today),
            BookingStatus.REQUESTED,
            "id",
        )

    // Its last day is today: not over yet (#400).
    assertTrue(request.canBeWithdrawn(today))
    assertFalse(request.canBeWithdrawn(today.plusDays(1)))
    assertFalse(request.copy(status = BookingStatus.CONFIRMED).canBeWithdrawn(today))
    assertFalse(request.copy(status = BookingStatus.DECLINED).canBeWithdrawn(today))
    assertFalse(request.copy(status = BookingStatus.CANCELLED).canBeWithdrawn(today))
  }

  // ---- Damage reports (#32) ----

  /** An item handed over and brought back, waiting for the lender to close the return. */
  private val returned =
      Booking(
          "listing",
          "renter",
          "lender",
          setOf(LocalDate.of(2026, 12, 1)),
          BookingStatus.CONFIRMED,
          "id",
          handoverNotified = true,
          renterHandoverConfirmed = true,
          returnNotified = true,
          agreedCompensation = 120.0,
      )

  @Test
  fun damage_canBeReportedOnlyOnceTheItemIsBack_andBeforeTheReturnIsClosed() {
    assertTrue(returned.canReportDamage())
    assertFalse(returned.copy(returnNotified = false).canReportDamage())
    assertFalse(returned.copy(lenderReturnConfirmed = true).canReportDamage())
    assertFalse(returned.copy(status = BookingStatus.CANCELLED).canReportDamage())
    assertFalse(returned.copy(damageClaim = DamageClaim(120.0, "Dent")).canReportDamage())
  }

  @Test
  fun damage_cannotBeReported_withoutAnAgreedCompensation() {
    // A service, or an item booked before #32: it can only be confirmed.
    assertFalse(returned.copy(agreedCompensation = null).canReportDamage())
  }

  @Test
  fun aDamageNote_needsTextAndAtMost500Characters() {
    assertTrue(DamageClaimRules.isValidNote("Scratched case"))
    assertTrue(DamageClaimRules.isValidNote("a".repeat(500)))
    // Trimmed first, like the repository stores it.
    assertTrue(DamageClaimRules.isValidNote("  " + "a".repeat(500) + "  "))
    assertFalse(DamageClaimRules.isValidNote("   "))
    assertFalse(DamageClaimRules.isValidNote("a".repeat(501)))
  }

  @Test
  fun aDamageReport_isRecordedOnceTheClaimIsThere() {
    assertFalse(ConfirmationAction.REPORT_DAMAGE.isRecorded(returned))
    assertTrue(
        ConfirmationAction.REPORT_DAMAGE.isRecorded(
            returned.copy(damageClaim = DamageClaim(120.0, "Dent"), lenderReturnConfirmed = true)
        )
    )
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
  fun aServiceBookedByTheHour_isPaidForEveryHourOfEveryDay() {
    // usdcBooking's two days at 12.5, 3 hours each (#692).
    val service = usdcBooking.copy(hoursPerDay = 3)

    assertEquals(6, service.billedUnits)
    assertEquals(75.0, service.escrowTotal)
    // An item, or a service booked before #692: one unit per day.
    assertEquals(2, usdcBooking.billedUnits)
  }

  @Test
  fun aUsdcBookingAwaitsPayment_untilTheEscrowHasIt() {
    fun paid(state: EscrowState) = usdcBooking.copy(payment = EscrowPayment(state, 25.0, "0x1"))

    assertTrue(usdcBooking.awaitsPayment)
    assertFalse(paid(EscrowState.FUNDED).awaitsPayment)
    // Released early: the lender already has the money.
    assertFalse(paid(EscrowState.RELEASED).awaitsPayment)
    // Refunded: the money is back with the renter, as the rules see it too.
    assertTrue(paid(EscrowState.REFUNDED).awaitsPayment)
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

  @Test
  fun theEscrowAnswers_needAConfirmedBooking_likeTheRules() {
    val returned = funded.copy(lenderReturnConfirmed = true)
    for (status in listOf(BookingStatus.REQUESTED, BookingStatus.CANCELLED)) {
      assertFalse(funded.copy(status = status).canRequestRefund)
      assertFalse(returned.copy(status = status).canConfirmSatisfied)
    }
  }
}
