// Co-authored-by: Claude Code (Claude Opus 5.5)
package com.android.polybazaar.booking.ui

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.android.polybazaar.R
import com.android.polybazaar.booking.model.Booking
import com.android.polybazaar.booking.model.BookingStatus
import com.android.polybazaar.booking.model.EscrowPayment
import com.android.polybazaar.booking.model.EscrowState
import com.android.polybazaar.booking.model.PaymentMethod
import com.android.polybazaar.booking.viewmodel.BookingUiState
import com.android.polybazaar.booking.viewmodel.EscrowPaymentUiState
import com.android.polybazaar.booking.viewmodel.PayError
import com.android.polybazaar.booking.viewmodel.PayStep
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class EscrowPayCardTest {

  @get:Rule val composeTestRule = createComposeRule()

  private val context: Context = ApplicationProvider.getApplicationContext()
  private var pays = 0
  private var walletOpens = 0

  private fun setCard(state: EscrowPaymentUiState, booking: Booking = BOOKING) {
    composeTestRule.setContent {
      EscrowPayCard(
          booking = booking,
          state = state,
          onPay = { pays++ },
          onOpenWallet = { walletOpens++ },
      )
    }
  }

  private fun status() = composeTestRule.onNodeWithTag(EscrowPayCardTags.STATUS)

  @Test
  fun idle_showsThePrice_andPays() {
    setCard(EscrowPaymentUiState())

    // 25.50 per day for one day, with two decimals.
    composeTestRule
        .onNodeWithText(context.getString(R.string.escrow_pay_title, "25.50"))
        .assertExists()
    status().assertTextEquals(context.getString(R.string.escrow_pay_idle))
    composeTestRule.onNodeWithTag(EscrowPayCardTags.PAY_BUTTON).assertIsEnabled().performClick()
    assertEquals(1, pays)
    composeTestRule.onNodeWithTag(EscrowPayCardTags.PROGRESS).assertDoesNotExist()
  }

  @Test
  fun eachWalletStep_saysWhatToDo_withPayDisabled() {
    var step by mutableStateOf(PayStep.APPROVING)
    composeTestRule.setContent {
      EscrowPayCard(BOOKING, EscrowPaymentUiState(BOOKING.id, step), onPay = { pays++ }, {})
    }

    for ((current, text) in
        listOf(
            PayStep.APPROVING to R.string.escrow_pay_approving,
            PayStep.DEPOSITING to R.string.escrow_pay_depositing,
            PayStep.CONFIRMING to R.string.escrow_pay_confirming,
        )) {
      step = current
      status().assertTextEquals(context.getString(text))
      composeTestRule.onNodeWithTag(EscrowPayCardTags.PROGRESS).assertExists()
      composeTestRule.onNodeWithTag(EscrowPayCardTags.PAY_BUTTON).assertIsNotEnabled()
    }
  }

  @Test
  fun aRefusal_saysSo_andRetryPaysAgain() {
    setCard(EscrowPaymentUiState(BOOKING.id, error = PayError.REFUSED))

    composeTestRule
        .onNodeWithTag(EscrowPayCardTags.ERROR)
        .assertTextEquals(context.getString(R.string.escrow_pay_error_refused))
    composeTestRule
        .onNodeWithTag(EscrowPayCardTags.PAY_BUTTON)
        .assertTextEquals(context.getString(R.string.booking_request_retry))
        .performClick()
    assertEquals(1, pays)
  }

  @Test
  fun paid_saysSo_withoutAPayButton() {
    setCard(EscrowPaymentUiState(BOOKING.id, PayStep.PAID))

    status().assertTextEquals(context.getString(R.string.escrow_pay_paid))
    composeTestRule.onNodeWithTag(EscrowPayCardTags.PAY_BUTTON).assertDoesNotExist()
    composeTestRule.onNodeWithTag(EscrowPayCardTags.WALLET_BUTTON).assertDoesNotExist()
  }

  @Test
  fun noWallet_opensTheWalletInsteadOfPaying() {
    setCard(EscrowPaymentUiState(BOOKING.id, error = PayError.NO_WALLET))

    composeTestRule.onNodeWithTag(EscrowPayCardTags.WALLET_BUTTON).performClick()

    assertEquals(1, walletOpens)
    composeTestRule.onNodeWithTag(EscrowPayCardTags.PAY_BUTTON).assertDoesNotExist()
  }

  @Test
  fun notTheSavedWallet_explainsIt_andOpensTheWallet() {
    setCard(EscrowPaymentUiState(BOOKING.id, error = PayError.WALLET_NOT_SAVED))

    composeTestRule
        .onNodeWithTag(EscrowPayCardTags.ERROR)
        .assertTextEquals(context.getString(R.string.escrow_pay_error_wallet_not_saved))
    composeTestRule.onNodeWithTag(EscrowPayCardTags.WALLET_BUTTON).performClick()
    assertEquals(1, walletOpens)
    assertEquals(0, pays)
  }

  @Test
  fun anotherBookingsPayment_isntShownHere_butStillBlocksPay() {
    setCard(EscrowPaymentUiState("other", PayStep.DEPOSITING, error = null))

    status().assertTextEquals(context.getString(R.string.escrow_pay_idle))
    composeTestRule.onNodeWithTag(EscrowPayCardTags.PROGRESS).assertDoesNotExist()
    composeTestRule.onNodeWithTag(EscrowPayCardTags.PAY_BUTTON).assertIsNotEnabled()
  }

  @Test
  fun everyStepAndError_hasItsOwnText() {
    val steps = PayStep.entries.map(::stepRes)
    val errors = PayError.entries.map(::errorRes)

    assertEquals(steps.size, steps.toSet().size)
    assertEquals(errors.size, errors.toSet().size)
  }

  @Test
  fun theList_showsTheCard_onlyUnderAConfirmedUsdcBookingNotPaidYet() {
    val cash = BOOKING.copy(id = "cash", paymentMethod = PaymentMethod.CASH)
    val request = BOOKING.copy(id = "request", status = BookingStatus.REQUESTED)
    val funded =
        BOOKING.copy(id = "funded", payment = EscrowPayment(EscrowState.FUNDED, 25.5, "0x1"))
    // Refunded by the lender: the escrow never takes a second deposit for it.
    val refunded =
        BOOKING.copy(id = "refunded", payment = EscrowPayment(EscrowState.REFUNDED, 25.5, "0x2"))
    // Its days are over: never paid, and no longer paid.
    val past = BOOKING.copy(id = "past", days = setOf(DAY.minusDays(3)))
    val shown = mutableListOf<String>()
    composeTestRule.setContent {
      BookingListContent(
          title = "Bookings",
          uiState =
              BookingUiState(bookings = listOf(BOOKING, cash, request, funded, refunded, past)),
          onBack = {},
          onRetry = {},
          onCancel = {},
          // Local time is already the day after DAY, but not in UTC yet: the wallet lock
          // (FirebaseWalletRepository.awaitsDeposit) counts in UTC, so the card still shows.
          today = DAY.plusDays(1),
          utcToday = DAY,
          payCard = { shown += it.id },
      )
    }
    composeTestRule.waitForIdle()

    assertEquals(listOf(BOOKING.id), shown.distinct())
  }

  private companion object {
    val DAY: LocalDate = LocalDate.of(2026, 12, 10)
    val BOOKING =
        Booking(
            listingId = "drill",
            renterUid = "grace",
            lenderUid = "ada",
            days = setOf(DAY),
            status = BookingStatus.CONFIRMED,
            id = "booking-1",
            paymentMethod = PaymentMethod.USDC,
            agreedPrice = 25.5,
        )
  }
}
