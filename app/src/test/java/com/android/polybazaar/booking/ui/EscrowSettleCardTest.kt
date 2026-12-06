// Co-authored-by: Claude Code (Claude Opus 5.5)
package com.android.polybazaar.booking.ui

import android.content.Context
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.android.polybazaar.R
import com.android.polybazaar.booking.model.Booking
import com.android.polybazaar.booking.model.BookingStatus
import com.android.polybazaar.booking.model.EscrowPayment
import com.android.polybazaar.booking.model.EscrowState
import com.android.polybazaar.booking.model.PaymentMethod
import com.android.polybazaar.booking.model.settleDeadline
import com.android.polybazaar.booking.viewmodel.BookingParty
import com.android.polybazaar.booking.viewmodel.BookingUiState
import com.android.polybazaar.booking.viewmodel.EscrowAnswer
import com.android.polybazaar.booking.viewmodel.EscrowSettleUiState
import com.android.polybazaar.booking.viewmodel.PayError
import com.android.polybazaar.booking.viewmodel.ReceivedRequestsUiState
import com.android.polybazaar.booking.viewmodel.SettleStep
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class EscrowSettleCardTest {

  @get:Rule val composeTestRule = createComposeRule()

  private val context: Context = ApplicationProvider.getApplicationContext()
  private val answers = mutableListOf<EscrowAnswer>()
  private var walletOpens = 0

  private fun setCard(
      booking: Booking = FUNDED,
      party: BookingParty = BookingParty.RENTER,
      state: EscrowSettleUiState = EscrowSettleUiState(),
  ) {
    composeTestRule.setContent {
      EscrowSettleCard(booking, party, state, onAnswer = { answers += it }, { walletOpens++ })
    }
  }

  private fun answerButton(answer: EscrowAnswer) =
      composeTestRule.onNodeWithTag(EscrowSettleCardTags.answer(answer))

  @Test
  fun funded_saysWhatIsHeld_andWhatTheRenterCanDo() {
    setCard()

    composeTestRule
        .onNodeWithTag(EscrowSettleCardTags.TITLE)
        .assertTextEquals(context.getString(R.string.escrow_settle_title_funded, "25.50"))
    composeTestRule
        .onNodeWithTag(EscrowSettleCardTags.STATUS)
        .assertTextEquals(context.getString(R.string.escrow_settle_held_renter))
    answerButton(EscrowAnswer.RENTER_SATISFIED).assertExists()
    answerButton(EscrowAnswer.RENTER_REFUND).assertExists()
  }

  @Test
  fun answers_dependOnThePartyAndTheReturn() {
    val back = FUNDED.copy(returnNotified = true, lenderReturnConfirmed = true)
    val beforeHandover = FUNDED.copy(returnNotified = false)

    // Satisfied waits for the renter to bring the item back.
    assertEquals(
        listOf(EscrowAnswer.RENTER_REFUND),
        answersFor(beforeHandover, BookingParty.RENTER),
    )
    // The lender can refund at any time, also to call a booking off before the handover.
    assertEquals(
        listOf(EscrowAnswer.LENDER_REFUND),
        answersFor(beforeHandover, BookingParty.LENDER),
    )
    assertEquals(
        listOf(EscrowAnswer.LENDER_SATISFIED, EscrowAnswer.LENDER_REFUND),
        answersFor(back, BookingParty.LENDER),
    )
    // Once the renter asked for a refund, they can't ask again.
    assertEquals(
        listOf(EscrowAnswer.RENTER_SATISFIED),
        answersFor(FUNDED.copy(renterRefundRequested = true), BookingParty.RENTER),
    )
  }

  @Test
  fun anAnswerThatMovesTheMoney_isConfirmedFirst() {
    setCard()

    answerButton(EscrowAnswer.RENTER_SATISFIED).performClick()
    composeTestRule.onNodeWithTag(EscrowSettleCardTags.DIALOG).assertExists()
    composeTestRule.onNodeWithTag(EscrowSettleCardTags.DIALOG_KEEP).performClick()
    assertTrue(answers.isEmpty())

    answerButton(EscrowAnswer.RENTER_SATISFIED).performClick()
    composeTestRule.onNodeWithTag(EscrowSettleCardTags.DIALOG_CONFIRM).performClick()

    assertEquals(listOf(EscrowAnswer.RENTER_SATISFIED), answers)
    composeTestRule.onNodeWithTag(EscrowSettleCardTags.DIALOG).assertDoesNotExist()
  }

  @Test
  fun anAnswerThatMovesNothing_isSentAtOnce() {
    setCard()

    answerButton(EscrowAnswer.RENTER_REFUND).performClick()

    assertEquals(listOf(EscrowAnswer.RENTER_REFUND), answers)
    composeTestRule.onNodeWithTag(EscrowSettleCardTags.DIALOG).assertDoesNotExist()
  }

  @Test
  fun whileSending_theStepShows_andTheAnswersWait() {
    setCard(
        state = EscrowSettleUiState(FUNDED.id, EscrowAnswer.RENTER_SATISFIED, SettleStep.SENDING)
    )

    composeTestRule
        .onNodeWithTag(EscrowSettleCardTags.STATUS)
        .assertTextEquals(context.getString(R.string.escrow_settle_sending))
    composeTestRule.onNodeWithTag(EscrowSettleCardTags.PROGRESS).assertExists()
    answerButton(EscrowAnswer.RENTER_REFUND).assertIsNotEnabled()
  }

  @Test
  fun notTheSavedWallet_explainsIt_andOpensTheWallet() {
    setCard(
        state =
            EscrowSettleUiState(
                FUNDED.id,
                EscrowAnswer.RENTER_SATISFIED,
                error = PayError.WALLET_NOT_SAVED,
            )
    )

    composeTestRule
        .onNodeWithTag(EscrowSettleCardTags.ERROR)
        .assertTextEquals(context.getString(R.string.escrow_settle_error_wallet_not_saved))
    composeTestRule.onNodeWithTag(EscrowSettleCardTags.WALLET_BUTTON).performClick()
    assertEquals(1, walletOpens)
  }

  @Test
  fun disputed_saysAnAdminDecides_afterTheDeadline() {
    val disputed =
        FUNDED.copy(
            renterRefundRequested = true,
            lenderSatisfied = true,
            lenderReturnConfirmed = true,
        )
    setCard(disputed, BookingParty.LENDER)

    val deadline =
        disputed.settleDeadline.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM))
    composeTestRule
        .onNodeWithTag(EscrowSettleCardTags.STATUS)
        .assertTextEquals(context.getString(R.string.escrow_settle_disputed, deadline))
  }

  @Test
  fun released_saysWhereTheMoneyWent_withNoAnswerLeft() {
    setCard(FUNDED.copy(payment = EscrowPayment(EscrowState.RELEASED, 25.5, "0x2")))

    composeTestRule
        .onNodeWithTag(EscrowSettleCardTags.TITLE)
        .assertTextEquals(context.getString(R.string.escrow_settle_title_released, "25.50"))
    answerButton(EscrowAnswer.RENTER_SATISFIED).assertDoesNotExist()
    answerButton(EscrowAnswer.RENTER_REFUND).assertDoesNotExist()
  }

  @Test
  fun everyErrorHasAMessage_thatDoesntSayNothingWasPaid() {
    val messages = PayError.entries.map { context.getString(settleErrorRes(it)) }

    assertTrue(messages.none { it.contains("paid") })
  }

  @Test
  fun theLender_keepsAPastFundedBooking_untilItIsSettled() {
    // Returned and in the past: it would leave "Accepted", but the lender must still answer.
    val past =
        FUNDED.copy(
            days = setOf(LocalDate.now().minusDays(10)),
            handoverNotified = true,
            renterHandoverConfirmed = true,
            returnNotified = true,
            lenderReturnConfirmed = true,
        )
    val shown = mutableListOf<String>()
    composeTestRule.setContent {
      ReceivedRequestsContent(
          uiState = ReceivedRequestsUiState(hasLoaded = true),
          bookings = BookingUiState(bookings = listOf(past), reviewedBookingIds = setOf(past.id)),
          actions = ReceivedRequestsActions(settleCard = { shown += it.id }),
      )
    }
    composeTestRule.waitForIdle()

    assertEquals(listOf(past.id), shown.distinct())
  }

  private companion object {
    val FUNDED =
        Booking(
            listingId = "drill",
            renterUid = "grace",
            lenderUid = "ada",
            days = setOf(LocalDate.of(2026, 12, 10)),
            status = BookingStatus.CONFIRMED,
            id = "booking-1",
            handoverNotified = true,
            renterHandoverConfirmed = true,
            returnNotified = true,
            paymentMethod = PaymentMethod.USDC,
            agreedPrice = 25.5,
            payment = EscrowPayment(EscrowState.FUNDED, 25.5, "0x1"),
        )
  }
}
