// Co-authored-by: Claude Code (Claude Opus 5.5)
package com.android.polybazaar.booking.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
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
import com.android.polybazaar.booking.model.EscrowState
import com.android.polybazaar.booking.model.canBeCancelled
import com.android.polybazaar.booking.model.canConfirmSatisfied
import com.android.polybazaar.booking.model.canRequestRefund
import com.android.polybazaar.booking.model.isDisputed
import com.android.polybazaar.booking.model.settleDeadline
import com.android.polybazaar.booking.viewmodel.BookingParty
import com.android.polybazaar.booking.viewmodel.EscrowAnswer
import com.android.polybazaar.booking.viewmodel.EscrowSettleUiState
import com.android.polybazaar.booking.viewmodel.PayError
import com.android.polybazaar.booking.viewmodel.SettleStep
import com.android.polybazaar.ui.theme.appBody
import com.android.polybazaar.ui.theme.appCardTitle
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale

/** Test tags of [EscrowSettleCard]. */
object EscrowSettleCardTags {
  const val CARD = "escrow_settle_card"
  const val TITLE = "escrow_settle_title"
  const val STATUS = "escrow_settle_status"
  const val PROGRESS = "escrow_settle_progress"
  const val ERROR = "escrow_settle_error"
  const val WALLET_BUTTON = "escrow_settle_wallet_button"
  const val DIALOG = "escrow_settle_dialog"
  const val DIALOG_CONFIRM = "escrow_settle_dialog_confirm"
  const val DIALOG_KEEP = "escrow_settle_dialog_keep"
  const val CANCEL_HINT = "escrow_settle_cancel_hint"

  /** The button of one answer. */
  fun answer(answer: EscrowAnswer) = "escrow_settle_answer_${answer.name.lowercase()}"
}

/**
 * The escrow of a paid USDC [booking] (#560), as [party] sees it: how much it holds or where the
 * money went, and while funded the answers [party] can give now. An answer that moves the money
 * asks for confirmation first: it can't be undone. [state] is the answer running on this screen; it
 * only shows here when it is about this booking. "Open my wallet" ([onOpenWallet]) appears when the
 * fix for an error is there.
 */
@Composable
fun EscrowSettleCard(
    booking: Booking,
    party: BookingParty,
    state: EscrowSettleUiState,
    onAnswer: (EscrowAnswer) -> Unit,
    onOpenWallet: () -> Unit,
) {
  val payment = booking.payment ?: return
  val mine = state.bookingId == booking.id
  // The answer waiting for the user to confirm it. Saveable, so the dialog survives a rotation.
  var confirming by rememberSaveable { mutableStateOf<EscrowAnswer?>(null) }
  Box(modifier = Modifier.fillMaxWidth().testTag(EscrowSettleCardTags.CARD)) {
    AuthCard {
      Text(
          text = stringResource(titleRes(payment.state), usdc(payment.amount)),
          color = MaterialTheme.colorScheme.onSurface,
          style = LocalTextStyle.current.merge(MaterialTheme.typography.appCardTitle),
          fontWeight = FontWeight.SemiBold,
          modifier = Modifier.testTag(EscrowSettleCardTags.TITLE),
      )
      if (isRefundedBeforeHandover(booking)) {
        // Nothing moves a refunded booking forward: the renter can't pay twice and the lender
        // can't hand over without a payment, so its days stay held until someone cancels it.
        Text(
            text =
                stringResource(
                    if (party == BookingParty.LENDER) R.string.escrow_settle_cancel_hint_lender
                    else R.string.escrow_settle_cancel_hint_renter
                ),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = LocalTextStyle.current.merge(MaterialTheme.typography.appBody),
            modifier = Modifier.testTag(EscrowSettleCardTags.CANCEL_HINT),
        )
      }
      if (payment.state == EscrowState.FUNDED) {
        SettleStatus(booking, party, if (mine) state.step else SettleStep.IDLE)
        state.error?.takeIf { mine }?.let { SettleError(it, onOpenWallet) }
        answersFor(booking, party).forEach { answer ->
          AnswerButton(
              answer = answer,
              enabled = !state.isBusy,
              onClick = { if (answer.isOnchain) confirming = answer else onAnswer(answer) },
          )
        }
      }
    }
  }
  confirming?.let { answer ->
    ConfirmMoneyDialog(
        answer = answer,
        amount = usdc(payment.amount),
        onConfirm = {
          confirming = null
          onAnswer(answer)
        },
        onDismiss = { confirming = null },
    )
  }
}

/** What happens now: a running answer's step, else where the two users' answers stand. */
@Composable
private fun SettleStatus(booking: Booking, party: BookingParty, step: SettleStep) {
  val busy = step != SettleStep.IDLE && step != SettleStep.DONE
  val text =
      if (busy) stringResource(stepRes(step))
      else statusText(booking, lender = party == BookingParty.LENDER)
  Row(
      horizontalArrangement = Arrangement.spacedBy(8.dp),
      verticalAlignment = Alignment.CenterVertically,
  ) {
    if (busy) {
      CircularProgressIndicator(
          modifier = Modifier.size(16.dp).testTag(EscrowSettleCardTags.PROGRESS),
          strokeWidth = 2.dp,
      )
    }
    // A live region, so TalkBack reads each step while the user switches to their wallet.
    Text(
        text = text,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        style = LocalTextStyle.current.merge(MaterialTheme.typography.appBody),
        modifier =
            Modifier.testTag(EscrowSettleCardTags.STATUS).semantics {
              liveRegion = LiveRegionMode.Polite
            },
    )
  }
}

/** Where the answers stand, as [lender] or the renter reads it. */
@Composable
private fun statusText(booking: Booking, lender: Boolean): String =
    when {
      // They disagree: the admins decide after the deadline (#561).
      booking.isDisputed ->
          stringResource(
              R.string.escrow_settle_disputed,
              booking.settleDeadline.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM)),
          )
      booking.renterRefundRequested ->
          stringResource(
              if (lender) R.string.escrow_settle_refund_asked_lender
              else R.string.escrow_settle_refund_asked_renter
          )
      booking.lenderSatisfied ->
          stringResource(
              if (lender) R.string.escrow_settle_satisfied_lender
              else R.string.escrow_settle_satisfied_renter
          )
      else ->
          stringResource(
              if (lender) R.string.escrow_settle_held_lender else R.string.escrow_settle_held_renter
          )
    }

/** The error, and "Open my wallet" when connecting the saved wallet fixes it. */
@Composable
private fun SettleError(error: PayError, onOpenWallet: () -> Unit) {
  Text(
      text = stringResource(settleErrorRes(error)),
      color = MaterialTheme.colorScheme.error,
      style = LocalTextStyle.current.merge(MaterialTheme.typography.appBody),
      modifier = Modifier.testTag(EscrowSettleCardTags.ERROR),
  )
  if (error == PayError.NO_WALLET || error == PayError.WALLET_NOT_SAVED) {
    AuthPrimaryButton(
        text = stringResource(R.string.escrow_pay_open_wallet),
        onClick = onOpenWallet,
        enabled = true,
        modifier = Modifier.fillMaxWidth().testTag(EscrowSettleCardTags.WALLET_BUTTON),
    )
  }
}

/**
 * One answer: a filled button for those that move the money, a text button for the others. After an
 * error, tapping it again is the retry.
 */
@Composable
private fun AnswerButton(answer: EscrowAnswer, enabled: Boolean, onClick: () -> Unit) {
  val modifier = Modifier.fillMaxWidth().testTag(EscrowSettleCardTags.answer(answer))
  if (answer.isOnchain) {
    AuthPrimaryButton(
        text = stringResource(answerLabelRes(answer)),
        onClick = onClick,
        enabled = enabled,
        modifier = modifier,
    )
  } else {
    // TextButton: a 48dp touch target, read by TalkBack as a button.
    TextButton(onClick = onClick, enabled = enabled, modifier = modifier) {
      Text(
          text = stringResource(answerLabelRes(answer)),
          color = MaterialTheme.colorScheme.primary,
          fontWeight = FontWeight.SemiBold,
      )
    }
  }
}

/** Asks before an answer that moves [amount] USDC: once sent, it can't be undone. */
@Composable
private fun ConfirmMoneyDialog(
    answer: EscrowAnswer,
    amount: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
  val pay = answer == EscrowAnswer.RENTER_SATISFIED
  AlertDialog(
      onDismissRequest = onDismiss,
      containerColor = MaterialTheme.colorScheme.surface,
      shape = RoundedCornerShape(20.dp),
      modifier = Modifier.testTag(EscrowSettleCardTags.DIALOG),
      title = {
        Text(
            text =
                stringResource(
                    if (pay) R.string.escrow_settle_release_title
                    else R.string.escrow_settle_refund_title,
                    amount,
                ),
            color = MaterialTheme.colorScheme.onSurface,
            style = LocalTextStyle.current.merge(MaterialTheme.typography.appCardTitle),
            fontWeight = FontWeight.Bold,
        )
      },
      text = {
        Text(
            text = stringResource(R.string.escrow_settle_dialog_text),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = LocalTextStyle.current.merge(MaterialTheme.typography.appBody),
        )
      },
      confirmButton = {
        TextButton(
            onClick = onConfirm,
            modifier = Modifier.testTag(EscrowSettleCardTags.DIALOG_CONFIRM),
        ) {
          Text(
              text = stringResource(answerLabelRes(answer)),
              color = MaterialTheme.colorScheme.primary,
              fontWeight = FontWeight.SemiBold,
          )
        }
      },
      dismissButton = {
        TextButton(
            onClick = onDismiss,
            modifier = Modifier.testTag(EscrowSettleCardTags.DIALOG_KEEP),
        ) {
          Text(
              text = stringResource(R.string.escrow_settle_dialog_keep),
              color = MaterialTheme.colorScheme.onSurfaceVariant,
              fontWeight = FontWeight.SemiBold,
          )
        }
      },
  )
}

/**
 * The answers [party] can give on a funded [booking] now. The renter is satisfied once they said
 * the item is back; the lender can refund at any time, also to call a booking off before the
 * handover, since the rules refuse to cancel while the escrow holds the money (#557).
 */
internal fun answersFor(booking: Booking, party: BookingParty): List<EscrowAnswer> =
    if (party == BookingParty.RENTER) {
      listOfNotNull(
          EscrowAnswer.RENTER_SATISFIED.takeIf { booking.returnNotified },
          EscrowAnswer.RENTER_REFUND.takeIf { booking.canRequestRefund },
      )
    } else {
      listOfNotNull(
          EscrowAnswer.LENDER_SATISFIED.takeIf { booking.canConfirmSatisfied },
          EscrowAnswer.LENDER_REFUND,
      )
    }

private fun titleRes(state: EscrowState): Int =
    when (state) {
      EscrowState.FUNDED -> R.string.escrow_settle_title_funded
      EscrowState.RELEASED -> R.string.escrow_settle_title_released
      EscrowState.REFUNDED -> R.string.escrow_settle_title_refunded
    }

private fun stepRes(step: SettleStep): Int =
    when (step) {
      SettleStep.SENDING -> R.string.escrow_settle_sending
      SettleStep.CONFIRMING -> R.string.escrow_settle_confirming
      else -> R.string.escrow_pay_checking
    }

private fun answerLabelRes(answer: EscrowAnswer): Int =
    when (answer) {
      EscrowAnswer.RENTER_SATISFIED -> R.string.escrow_settle_renter_satisfied
      EscrowAnswer.LENDER_REFUND -> R.string.escrow_settle_lender_refund
      EscrowAnswer.RENTER_REFUND -> R.string.escrow_settle_renter_refund
      EscrowAnswer.LENDER_SATISFIED -> R.string.escrow_settle_lender_satisfied
    }

/**
 * The message for each error while settling. Offline and no wallet say the same as when paying; the
 * others say the money didn't move rather than that nothing was paid.
 */
internal fun settleErrorRes(error: PayError): Int =
    when (error) {
      PayError.OFFLINE -> R.string.escrow_pay_error_offline
      PayError.NO_WALLET -> R.string.escrow_pay_error_no_wallet
      PayError.WALLET_NOT_SAVED -> R.string.escrow_settle_error_wallet_not_saved
      PayError.REFUSED -> R.string.escrow_settle_error_refused
      PayError.WALLET_FAILED -> R.string.escrow_settle_error_wallet_failed
      PayError.TIMED_OUT -> R.string.escrow_settle_error_timed_out
      PayError.NOT_CONFIRMED -> R.string.escrow_settle_error_not_confirmed
      // A lender without a wallet and an approve not mined only stop a payment (settling sends no
      // approve); anything else here is a refusal.
      PayError.LENDER_NO_WALLET,
      PayError.APPROVAL_NOT_CONFIRMED,
      PayError.FAILED -> R.string.escrow_settle_error_failed
    }

/**
 * Whether the lender refunded [booking] before handing the item over, and it can still be cancelled
 * on [today] ([canBeCancelled]): nothing else can move it forward.
 */
internal fun isRefundedBeforeHandover(
    booking: Booking,
    today: LocalDate = LocalDate.now(),
): Boolean = booking.payment?.state == EscrowState.REFUNDED && booking.canBeCancelled(today)

/** The amount with two decimals; 1 CHF = 1 USDC (#554). */
private fun usdc(amount: Double): String = String.format(Locale.ROOT, "%.2f", amount)
