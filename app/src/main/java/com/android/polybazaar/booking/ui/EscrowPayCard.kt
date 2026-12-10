// Co-authored-by: Claude Code (Claude Opus 5.5)
package com.android.polybazaar.booking.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.android.polybazaar.R
import com.android.polybazaar.auth.ui.AuthCard
import com.android.polybazaar.auth.ui.AuthPrimaryButton
import com.android.polybazaar.booking.model.Booking
import com.android.polybazaar.booking.model.escrowTotal
import com.android.polybazaar.booking.viewmodel.EscrowPaymentUiState
import com.android.polybazaar.booking.viewmodel.PayError
import com.android.polybazaar.booking.viewmodel.PayStep
import com.android.polybazaar.ui.theme.appBody
import com.android.polybazaar.ui.theme.appCardTitle
import java.util.Locale

/** Test tags of [EscrowPayCard]. */
object EscrowPayCardTags {
  const val CARD = "escrow_pay_card"
  const val STATUS = "escrow_pay_status"
  const val PROGRESS = "escrow_pay_progress"
  const val ERROR = "escrow_pay_error"
  const val PAY_BUTTON = "escrow_pay_button"
  const val WALLET_BUTTON = "escrow_pay_wallet_button"
}

/**
 * Lets the renter pay a confirmed USDC [booking] into the escrow (#559). [state] is the payment
 * running on this screen: it only shows here when it is about this booking.
 *
 * Idle, the card offers Pay ([onPay]). While paying, it says which step waits for the renter in
 * their wallet app, and Pay is disabled. After an error it says what happened and offers Retry, or
 * "Open wallet" ([onOpenWallet]) when the fix is there: connecting the wallet saved on the profile.
 * Leaving the screen is always possible: a deposit sent meanwhile is found on the next Pay.
 */
@Composable
fun EscrowPayCard(
    booking: Booking,
    state: EscrowPaymentUiState,
    onPay: () -> Unit,
    onOpenWallet: () -> Unit,
) {
  val mine = state.bookingId == booking.id
  val step = if (mine) state.step else PayStep.IDLE
  val error = state.error.takeIf { mine }
  Box(modifier = Modifier.fillMaxWidth().testTag(EscrowPayCardTags.CARD)) {
    AuthCard {
      Text(
          text = stringResource(R.string.escrow_pay_title, usdc(booking.escrowTotal ?: 0.0)),
          color = MaterialTheme.colorScheme.onSurface,
          style = LocalTextStyle.current.merge(MaterialTheme.typography.appCardTitle),
          fontWeight = FontWeight.SemiBold,
      )
      // A live region, so TalkBack reads each step while the renter switches to their wallet.
      Row(
          horizontalArrangement = Arrangement.spacedBy(8.dp),
          verticalAlignment = Alignment.CenterVertically,
      ) {
        if (state.isBusy && mine) {
          CircularProgressIndicator(
              modifier = Modifier.size(16.dp).testTag(EscrowPayCardTags.PROGRESS),
              strokeWidth = 2.dp,
          )
        }
        Text(
            text = stringResource(stepRes(step)),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = LocalTextStyle.current.merge(MaterialTheme.typography.appBody),
            modifier =
                Modifier.testTag(EscrowPayCardTags.STATUS).semantics {
                  liveRegion = LiveRegionMode.Polite
                },
        )
      }
      error?.let {
        Text(
            text = stringResource(errorRes(it)),
            color = MaterialTheme.colorScheme.error,
            style = LocalTextStyle.current.merge(MaterialTheme.typography.appBody),
            modifier = Modifier.testTag(EscrowPayCardTags.ERROR),
        )
      }
      // Once paid there is nothing left to press: the card stays only until syncEscrow's write
      // marks the booking paid, and then My bookings hides it.
      if (step != PayStep.PAID) {
        PayCardButton(
            error = error,
            busy = state.isBusy,
            onPay = onPay,
            onOpenWallet = onOpenWallet,
        )
      }
    }
  }
}

/**
 * Pay, Retry after an error, or "Open wallet" when the error is fixed there. Disabled while any
 * payment runs on the screen: the escrow takes one at a time from this wallet.
 */
@Composable
private fun PayCardButton(
    error: PayError?,
    busy: Boolean,
    onPay: () -> Unit,
    onOpenWallet: () -> Unit,
) {
  if (error == PayError.NO_WALLET || error == PayError.WALLET_NOT_SAVED) {
    AuthPrimaryButton(
        text = stringResource(R.string.escrow_pay_open_wallet),
        onClick = onOpenWallet,
        enabled = true,
        modifier = Modifier.fillMaxWidth().testTag(EscrowPayCardTags.WALLET_BUTTON),
    )
    return
  }
  AuthPrimaryButton(
      text =
          stringResource(
              if (error == null) R.string.escrow_pay_button else R.string.booking_request_retry
          ),
      onClick = onPay,
      enabled = !busy,
      modifier = Modifier.fillMaxWidth().testTag(EscrowPayCardTags.PAY_BUTTON),
  )
}

/** The price with two decimals, like the request screen's total; 1 CHF = 1 USDC (#554). */
private fun usdc(amount: Double): String = String.format(Locale.ROOT, "%.2f", amount)

/** What the card says at [step]; the two wallet steps count "1 of 2", "2 of 2". */
internal fun stepRes(step: PayStep): Int =
    when (step) {
      PayStep.IDLE -> R.string.escrow_pay_idle
      PayStep.CHECKING -> R.string.escrow_pay_checking
      PayStep.APPROVING -> R.string.escrow_pay_approving
      PayStep.DEPOSITING -> R.string.escrow_pay_depositing
      PayStep.CONFIRMING -> R.string.escrow_pay_confirming
      PayStep.PAID -> R.string.escrow_pay_paid
    }

/** The message for each [PayError], saying what happened and what to do. */
internal fun errorRes(error: PayError): Int =
    when (error) {
      PayError.OFFLINE -> R.string.escrow_pay_error_offline
      PayError.NO_WALLET -> R.string.escrow_pay_error_no_wallet
      PayError.WALLET_NOT_SAVED -> R.string.escrow_pay_error_wallet_not_saved
      PayError.LENDER_NO_WALLET -> R.string.escrow_pay_error_lender_no_wallet
      PayError.REFUSED -> R.string.escrow_pay_error_refused
      PayError.WALLET_FAILED -> R.string.escrow_pay_error_wallet_failed
      PayError.TIMED_OUT -> R.string.escrow_pay_error_timed_out
      PayError.APPROVAL_NOT_CONFIRMED -> R.string.escrow_pay_error_approval_not_confirmed
      PayError.NOT_CONFIRMED -> R.string.escrow_pay_error_not_confirmed
      PayError.FAILED -> R.string.escrow_pay_error_failed
    }
