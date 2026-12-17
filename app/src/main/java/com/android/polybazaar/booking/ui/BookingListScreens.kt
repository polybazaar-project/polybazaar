// Co-authored-by: Copilot (Auto)
// Co-authored-by: Claude Code (Claude Opus 5.5)
package com.android.polybazaar.booking.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.android.polybazaar.R
import com.android.polybazaar.auth.ui.AuthBackButton
import com.android.polybazaar.booking.model.Booking
import com.android.polybazaar.booking.model.BookingStatus
import com.android.polybazaar.booking.model.ConfirmationAction
import com.android.polybazaar.booking.model.awaitsPayment
import com.android.polybazaar.booking.model.canBeCancelled
import com.android.polybazaar.booking.model.canBeWithdrawn
import com.android.polybazaar.booking.model.canReportDamage
import com.android.polybazaar.booking.model.formatRuns
import com.android.polybazaar.booking.model.groupIntoRuns
import com.android.polybazaar.booking.model.isEnded
import com.android.polybazaar.booking.viewmodel.BookingParty
import com.android.polybazaar.booking.viewmodel.BookingUiState
import com.android.polybazaar.booking.viewmodel.BookingViewModel
import com.android.polybazaar.booking.viewmodel.ConfirmationFailure
import com.android.polybazaar.booking.viewmodel.ConfirmationStage
import com.android.polybazaar.booking.viewmodel.confirmationAction
import com.android.polybazaar.booking.viewmodel.confirmationStage
import com.android.polybazaar.error.ui.message
import com.android.polybazaar.review.model.ReviewRules
import com.android.polybazaar.ui.theme.appBody
import com.android.polybazaar.ui.theme.appCaption
import com.android.polybazaar.ui.theme.appCardTitle
import com.android.polybazaar.ui.theme.appDisplay
import com.android.polybazaar.ui.theme.appFine
import com.android.polybazaar.ui.theme.appIntro
import com.android.polybazaar.ui.theme.appNote
import com.android.polybazaar.ui.theme.appRegular
import java.time.LocalDate
import java.time.ZoneOffset

object BookingListScreenTags {
  const val SCREEN = "booking_list_screen"
  const val BACK_BUTTON = "booking_list_back_button"
  const val LOADING_INDICATOR = "booking_list_loading_indicator"
  const val ERROR_MESSAGE = "booking_list_error_message"
  const val RETRY_BUTTON = "booking_list_retry_button"
  const val OBSERVATION_ERROR = "booking_list_observation_error"
  const val OBSERVATION_RETRY = "booking_list_observation_retry"
  const val EMPTY = "booking_list_empty"
  const val STATUS = "booking_list_status"
  const val CANCEL_BUTTON = "booking_list_cancel_button"
  const val CANCELLING = "booking_list_cancelling"
  const val LABEL = "booking_list_label"
  const val CARD = "booking_list_card"
  const val CONFIRMATION_STATUS = "booking_confirmation_status"
  const val CONFIRMATION_ACTION = "booking_confirmation_action"
  const val CONFIRMATION_PENDING = "booking_confirmation_pending"
  const val CONFIRMATION_ERROR = "booking_confirmation_error"
  const val CONFIRMATION_RETRY = "booking_confirmation_retry"
  const val CONFIRMATION_DISMISS = "booking_confirmation_dismiss"
  const val RATE_LENDER = "booking_list_rate_lender"
  const val RATE_RENTER = "booking_list_rate_renter"
  const val REVIEW_SENT = "booking_list_review_sent"
  const val WITHDRAW_BUTTON = "booking_list_withdraw_button"
  const val WITHDRAW_DIALOG = "booking_list_withdraw_dialog"
  const val WITHDRAW_DIALOG_TEXT = "booking_list_withdraw_dialog_text"
  const val WITHDRAW_CONFIRM = "booking_list_withdraw_confirm"
  const val WITHDRAW_KEEP = "booking_list_withdraw_keep"
}

/**
 * The renter's own bookings, loaded by [viewModel]. A waiting request can be withdrawn, and a
 * confirmed booking cancelled while still to come. A completed booking not reviewed yet offers
 * "Rate lender", which calls [onRateLender] with its id. A confirmed USDC booking not paid yet
 * shows [payCard] under it (#559), and a paid one [settleCard] (#560). Tapping a booking calls
 * [onOpenListing] with its listing's id.
 */
@Composable
fun RenterBookingsScreen(
    viewModel: BookingViewModel,
    onBack: () -> Unit,
    onRateLender: (String) -> Unit,
    payCard: @Composable (Booking) -> Unit = {},
    settleCard: @Composable (Booking) -> Unit = {},
    onOpenListing: ((String) -> Unit)? = null,
) {
  val uiState by viewModel.uiState.collectAsState()
  DisposableEffect(viewModel) {
    viewModel.observeRenterBookings()
    onDispose { viewModel.stopObservingBookings() }
  }
  BookingListContent(
      title = stringResource(R.string.renter_bookings_title),
      uiState = uiState,
      onBack = onBack,
      onRetry = viewModel::observeRenterBookings,
      onCancel = viewModel::cancelBooking,
      onConfirm = viewModel::confirmBooking,
      onDismissConfirmation = viewModel::dismissConfirmationFailure,
      onRateLender = onRateLender,
      onWithdraw = viewModel::withdrawBooking,
      payCard = payCard,
      settleCard = settleCard,
      onOpenListing = onOpenListing,
  )
}

/**
 * Loading, error with Retry, empty and list states of the renter's bookings, each named after its
 * listing. A cancelled booking stays listed as cancelled; a booking whose cancellation is being
 * queued shows "Cancelling…". An error from a cancellation the server rejected shows above the
 * list, which keeps the restored booking; its Retry cancels that booking again instead of
 * reloading. A booking whose days are all before [today] is history and cannot be cancelled. A
 * booking the renter may review on [utcToday] ([ReviewRules.canReview]: completed, or its return
 * overdue) shows "Rate lender" ([onRateLender]), or "Review sent" once reviewed. A waiting request
 * is withdrawn instead of cancelled (#400): after confirmation, [onWithdraw] deletes it. A
 * confirmed booking waiting for its USDC shows [payCard] under it (#559), and once paid into the
 * escrow, [settleCard] (#560). A booking whose listing has a title opens it with [onOpenListing];
 * one without, such as a booking on a deleted listing, cannot be tapped.
 */
@Composable
fun BookingListContent(
    title: String,
    uiState: BookingUiState,
    onBack: () -> Unit,
    onRetry: () -> Unit,
    onCancel: (String) -> Unit,
    today: LocalDate = LocalDate.now(),
    onConfirm: (String, ConfirmationAction) -> Unit = { _, _ -> },
    onDismissConfirmation: (String) -> Unit = {},
    onRateLender: (String) -> Unit = {},
    utcToday: LocalDate = LocalDate.now(ZoneOffset.UTC),
    onWithdraw: (String) -> Unit = {},
    payCard: @Composable (Booking) -> Unit = {},
    settleCard: @Composable (Booking) -> Unit = {},
    onOpenListing: ((String) -> Unit)? = null,
) {
  // The request waiting for the renter to confirm its withdrawal. Saveable, so the dialog survives
  // a rotation.
  var withdrawingId by rememberSaveable { mutableStateOf<String?>(null) }
  Column(
      modifier =
          Modifier.fillMaxSize()
              .background(MaterialTheme.colorScheme.background)
              .safeDrawingPadding()
              .testTag(BookingListScreenTags.SCREEN)
  ) {
    AuthBackButton(
        onClick = onBack,
        modifier =
            Modifier.padding(start = 20.dp, top = 6.dp).testTag(BookingListScreenTags.BACK_BUTTON),
    )
    Text(
        text = title,
        color = MaterialTheme.colorScheme.onSurface,
        style = LocalTextStyle.current.merge(MaterialTheme.typography.appDisplay),
        fontWeight = FontWeight.Bold,
        modifier = Modifier.padding(horizontal = 18.dp, vertical = 12.dp),
    )
    val error = uiState.error
    BookingErrors(
        uiState = uiState,
        onRetry = onRetry,
        onCancel = onCancel,
        modifier = Modifier.padding(horizontal = 18.dp, vertical = 8.dp),
    )
    when {
      uiState.isLoadingBookings && uiState.bookings.isEmpty() ->
          Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
            CircularProgressIndicator(
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(32.dp).testTag(BookingListScreenTags.LOADING_INDICATOR),
            )
          }
      uiState.bookings.isEmpty() && error == null && uiState.observationError == null ->
          Text(
              text = stringResource(R.string.bookings_empty),
              color = MaterialTheme.colorScheme.onSurfaceVariant,
              style = LocalTextStyle.current.merge(MaterialTheme.typography.appBody),
              modifier = Modifier.padding(horizontal = 18.dp).testTag(BookingListScreenTags.EMPTY),
          )
      else ->
          LazyColumn(
              modifier = Modifier.fillMaxSize(),
              contentPadding = androidx.compose.foundation.layout.PaddingValues(18.dp),
              verticalArrangement = Arrangement.spacedBy(12.dp),
          ) {
            items(uiState.bookings, key = { it.id }) { booking ->
              // One column per item, so the Pay card sits 8dp under its booking and scrolls with
              // it.
              Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                val label = uiState.listingTitles[booking.listingId]
                BookingCard(
                    booking = booking,
                    uiState = uiState,
                    party = BookingParty.RENTER,
                    label = label,
                    today = today,
                    onCancel = onCancel,
                    onConfirm = onConfirm,
                    onDismissConfirmation = onDismissConfirmation,
                    onReview = onRateLender,
                    utcToday = utcToday,
                    onWithdraw = { withdrawingId = it },
                    modifier = Modifier.testTag(BookingListScreenTags.CARD),
                    onOpen =
                        if (label != null && onOpenListing != null) {
                          { onOpenListing(booking.listingId) }
                        } else null,
                )
                // Only once confirmed, only before any deposit (RentalEscrow.deposit refuses a
                // settled booking), and only with a day still to come: a past booking no longer
                // locks the wallets (FirebaseWalletRepository.awaitsDeposit), so it isn't paid.
                // In UTC, as awaitsDeposit counts, so the card and the wallet lock end together.
                if (
                    booking.status == BookingStatus.CONFIRMED &&
                        booking.payment == null &&
                        booking.awaitsPayment &&
                        booking.days.any { !it.isBefore(utcToday) }
                ) {
                  payCard(booking)
                }
                // Paid, then released or refunded: where the money is, and the answers (#560).
                if (booking.payment != null) settleCard(booking)
              }
            }
          }
    }
  }
  // Looked up again on every change: the request may have left the list, or been answered.
  val toWithdraw =
      uiState.bookings.find { it.id == withdrawingId && it.status == BookingStatus.REQUESTED }
  if (toWithdraw != null) {
    WithdrawDialog(
        days = formatRuns(groupIntoRuns(toWithdraw.days)),
        onConfirm = {
          withdrawingId = null
          onWithdraw(toWithdraw.id)
        },
        onDismiss = { withdrawingId = null },
    )
  }
}

/** Asks the renter to confirm withdrawing their request for [days], which deletes it. */
@Composable
private fun WithdrawDialog(days: String, onConfirm: () -> Unit, onDismiss: () -> Unit) {
  AlertDialog(
      onDismissRequest = onDismiss,
      containerColor = MaterialTheme.colorScheme.surface,
      shape = RoundedCornerShape(20.dp),
      modifier = Modifier.testTag(BookingListScreenTags.WITHDRAW_DIALOG),
      title = {
        Text(
            text = stringResource(R.string.bookings_withdraw_title),
            color = MaterialTheme.colorScheme.onSurface,
            style = LocalTextStyle.current.merge(MaterialTheme.typography.appCardTitle),
            fontWeight = FontWeight.Bold,
        )
      },
      text = {
        Text(
            text = stringResource(R.string.bookings_withdraw_text, days),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = LocalTextStyle.current.merge(MaterialTheme.typography.appNote),
            lineHeight = 18.sp,
            modifier = Modifier.testTag(BookingListScreenTags.WITHDRAW_DIALOG_TEXT),
        )
      },
      confirmButton = {
        TextButton(
            onClick = onConfirm,
            modifier = Modifier.testTag(BookingListScreenTags.WITHDRAW_CONFIRM),
        ) {
          Text(
              text = stringResource(R.string.bookings_withdraw),
              color = MaterialTheme.colorScheme.error,
              fontWeight = FontWeight.SemiBold,
          )
        }
      },
      dismissButton = {
        TextButton(
            onClick = onDismiss,
            modifier = Modifier.testTag(BookingListScreenTags.WITHDRAW_KEEP),
        ) {
          Text(
              text = stringResource(R.string.bookings_withdraw_keep),
              color = MaterialTheme.colorScheme.onSurfaceVariant,
              fontWeight = FontWeight.SemiBold,
          )
        }
      },
  )
}

/**
 * The errors of [uiState], each with its Retry: live updates that stopped (Retry calls [onRetry]),
 * and a failed read or cancellation (Retry cancels the booking again, or else calls [onRetry]). The
 * second Retry is disabled unless [retryEnabled].
 */
@Composable
internal fun BookingErrors(
    uiState: BookingUiState,
    onRetry: () -> Unit,
    onCancel: (String) -> Unit,
    modifier: Modifier = Modifier,
    retryEnabled: Boolean = true,
) {
  uiState.observationError?.let { observationError ->
    ErrorRow(
        text = stringResource(R.string.booking_observation_failed, observationError.message()),
        textTag = BookingListScreenTags.OBSERVATION_ERROR,
        retryTag = BookingListScreenTags.OBSERVATION_RETRY,
        retryEnabled = !uiState.isLoadingBookings,
        onRetry = onRetry,
        modifier = modifier,
    )
  }
  uiState.error?.let { error ->
    ErrorRow(
        text = error.message(),
        textTag = BookingListScreenTags.ERROR_MESSAGE,
        retryTag = BookingListScreenTags.RETRY_BUTTON,
        retryEnabled = retryEnabled,
        onRetry = { uiState.failedCancelId?.let(onCancel) ?: onRetry() },
        modifier = modifier,
    )
  }
}

@Composable
private fun ErrorRow(
    text: String,
    textTag: String,
    retryTag: String,
    retryEnabled: Boolean,
    onRetry: () -> Unit,
    modifier: Modifier,
) {
  Row(modifier = modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
    Text(
        text = text,
        color = MaterialTheme.colorScheme.error,
        style = LocalTextStyle.current.merge(MaterialTheme.typography.appBody),
        modifier = Modifier.weight(1f).testTag(textTag),
    )
    TextButton(onClick = onRetry, enabled = retryEnabled, modifier = Modifier.testTag(retryTag)) {
      Text(
          text = stringResource(R.string.booking_request_retry),
          color = MaterialTheme.colorScheme.primary,
          fontWeight = FontWeight.Bold,
      )
    }
  }
}

/**
 * [booking] as [party] sees it in [uiState]: its [label], days and status, Cancel while it is still
 * active (not cancelled, not handed over, not over by [today]), and for a confirmed booking the
 * handover and return step with the action that is [party]'s turn. A confirmation recovered as
 * failed after the app closed can be dismissed with [onDismissConfirmation]. Cancel is disabled
 * unless [cancelEnabled]. A booking [party] may review on [utcToday] ([ReviewRules.canReview], the
 * UTC day) offers "Rate lender" to the renter and "Rate renter" to the lender ([onReview] with its
 * id) once [BookingUiState.reviewedBookingIds] is known and does not hold it, and "Review sent"
 * once it does. A waiting request not over by [today] offers Withdraw to the renter ([onWithdraw]
 * with its id). With [onOpen], tapping the card outside its buttons calls it.
 */
@Composable
internal fun BookingCard(
    booking: Booking,
    uiState: BookingUiState,
    party: BookingParty,
    label: String?,
    today: LocalDate,
    onCancel: (String) -> Unit,
    onConfirm: (String, ConfirmationAction) -> Unit,
    onDismissConfirmation: (String) -> Unit,
    modifier: Modifier = Modifier,
    cancelEnabled: Boolean = true,
    onReportDamage: (String, String) -> Unit = { _, _ -> },
    onReview: (String) -> Unit = {},
    // Read at each recomposition: when the day changes while the list is open, the row follows at
    // the next one (the bookings update live), so no timer is needed.
    utcToday: LocalDate = LocalDate.now(ZoneOffset.UTC),
    onWithdraw: (String) -> Unit = {},
    onOpen: (() -> Unit)? = null,
) {
  BookingRow(
      booking = booking,
      label = label,
      isCancelling = booking.id in uiState.cancellingBookingIds,
      party = party,
      pending = booking.id in uiState.pendingBookingIds,
      submitting = booking.id in uiState.submittingConfirmations,
      checking = booking.id in uiState.checkingConfirmationIds,
      observationUnavailable = uiState.observationError != null,
      isLoadingBookings = uiState.isLoadingBookings,
      failure = uiState.confirmationFailures[booking.id],
      canCancel = booking.canBeCancelled(today),
      cancelEnabled = cancelEnabled,
      onCancel = { onCancel(booking.id) },
      canWithdraw = party == BookingParty.RENTER && booking.canBeWithdrawn(today),
      onWithdraw = { onWithdraw(booking.id) },
      onConfirm = { action -> onConfirm(booking.id, action) },
      onDismissConfirmation = { onDismissConfirmation(booking.id) },
      damageNote = uiState.damageNotes[booking.id],
      onReportDamage = { note -> onReportDamage(booking.id, note) },
      reviewed = uiState.reviewedBookingIds?.let { booking.id in it },
      canReview =
          ReviewRules.canReview(
              booking,
              if (party == BookingParty.LENDER) booking.lenderUid else booking.renterUid,
              utcToday,
          ),
      onReview = { onReview(booking.id) },
      onOpen = onOpen,
      modifier = modifier,
  )
}

@Composable
private fun BookingRow(
    booking: Booking,
    label: String?,
    isCancelling: Boolean,
    party: BookingParty,
    pending: Boolean,
    submitting: Boolean,
    checking: Boolean,
    observationUnavailable: Boolean,
    isLoadingBookings: Boolean,
    failure: ConfirmationFailure?,
    canCancel: Boolean,
    cancelEnabled: Boolean,
    onCancel: () -> Unit,
    canWithdraw: Boolean,
    onWithdraw: () -> Unit,
    onConfirm: (ConfirmationAction) -> Unit,
    onDismissConfirmation: () -> Unit,
    damageNote: String?,
    onReportDamage: (String) -> Unit,
    reviewed: Boolean?,
    canReview: Boolean,
    onReview: () -> Unit,
    onOpen: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
  val shape = RoundedCornerShape(20.dp)
  val openLabel = stringResource(R.string.open_listing)
  Column(
      modifier =
          modifier
              .fillMaxWidth()
              .then(
                  // Clipped first, so the ripple follows the rounded corners.
                  if (onOpen == null) Modifier
                  else
                      Modifier.clip(shape)
                          .clickable(role = Role.Button, onClickLabel = openLabel, onClick = onOpen)
              )
              .background(MaterialTheme.colorScheme.surface, shape)
              .border(1.dp, MaterialTheme.colorScheme.outline, shape)
              .padding(14.dp),
  ) {
    Row(verticalAlignment = Alignment.CenterVertically) {
      Column(modifier = Modifier.weight(1f)) {
        if (label != null) {
          Text(
              text = label,
              color = MaterialTheme.colorScheme.onSurface,
              fontWeight = FontWeight.Bold,
              style = LocalTextStyle.current.merge(MaterialTheme.typography.appIntro),
              modifier = Modifier.testTag(BookingListScreenTags.LABEL),
          )
        }
        Text(
            text = bookedTime(booking),
            color = MaterialTheme.colorScheme.onSurface,
            fontWeight = if (label == null) FontWeight.Bold else FontWeight.Normal,
            style =
                LocalTextStyle.current.merge(
                    if (label == null) MaterialTheme.typography.appIntro
                    else MaterialTheme.typography.appNote
                ),
        )
        Text(
            text = stringResource(booking.status.labelRes),
            color =
                if (booking.status.isEnded) MaterialTheme.colorScheme.error
                else MaterialTheme.colorScheme.onSurfaceVariant,
            style = LocalTextStyle.current.merge(MaterialTheme.typography.appNote),
            modifier = Modifier.testTag(BookingListScreenTags.STATUS),
        )
      }
      when {
        isCancelling ->
            Text(
                text = stringResource(R.string.bookings_cancelling),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = LocalTextStyle.current.merge(MaterialTheme.typography.appNote),
                modifier = Modifier.testTag(BookingListScreenTags.CANCELLING),
            )
        canCancel ->
            TextButton(
                onClick = onCancel,
                enabled = cancelEnabled,
                modifier = Modifier.testTag(BookingListScreenTags.CANCEL_BUTTON),
            ) {
              Text(
                  text = stringResource(R.string.bookings_cancel),
                  color =
                      if (cancelEnabled) MaterialTheme.colorScheme.error
                      else MaterialTheme.colorScheme.onSurfaceVariant,
                  fontWeight = FontWeight.Bold,
              )
            }
        canWithdraw ->
            TextButton(
                onClick = onWithdraw,
                modifier = Modifier.testTag(BookingListScreenTags.WITHDRAW_BUTTON),
            ) {
              Text(
                  text = stringResource(R.string.bookings_withdraw),
                  color = MaterialTheme.colorScheme.error,
                  fontWeight = FontWeight.Bold,
              )
            }
      }
    }
    if (booking.status == BookingStatus.CONFIRMED) {
      ConfirmationContent(
          booking,
          party,
          pending,
          submitting,
          checking,
          observationUnavailable,
          isLoadingBookings,
          failure,
          onConfirm,
          damageNote,
          onReportDamage,
          reviewed,
          canReview,
          onReview,
      )
    } else if (failure != null) {
      Text(
          text = failure.error.message(),
          color = MaterialTheme.colorScheme.error,
          modifier = Modifier.testTag(BookingListScreenTags.CONFIRMATION_ERROR),
      )
      TextButton(
          onClick = onDismissConfirmation,
          modifier = Modifier.testTag(BookingListScreenTags.CONFIRMATION_DISMISS),
      ) {
        Text(stringResource(R.string.booking_confirmation_dismiss))
      }
    }
  }
}

@Composable
private fun ConfirmationContent(
    booking: Booking,
    party: BookingParty,
    pending: Boolean,
    submitting: Boolean,
    checking: Boolean,
    observationUnavailable: Boolean,
    isLoadingBookings: Boolean,
    failure: ConfirmationFailure?,
    onConfirm: (ConfirmationAction) -> Unit,
    damageNote: String?,
    onReportDamage: (String) -> Unit,
    reviewed: Boolean?,
    canReview: Boolean,
    onReview: () -> Unit,
) {
  val lender = party == BookingParty.LENDER
  val stage = booking.confirmationStage
  // A USDC booking waits for the renter's deposit before the handover can start (#557).
  val awaitingPayment = stage == ConfirmationStage.HANDOVER && booking.awaitsPayment
  val status = if (awaitingPayment) awaitingPaymentStatus(lender) else stage.statusRes(lender)
  val help = if (awaitingPayment) awaitingPaymentHelp(lender) else stage.helpRes(lender)
  val action = booking.confirmationAction(party)
  HorizontalDivider(
      modifier = Modifier.padding(vertical = 14.dp),
      color = MaterialTheme.colorScheme.outline,
  )
  Row(verticalAlignment = Alignment.CenterVertically) {
    Text(
        text = stringResource(R.string.booking_handover_return),
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        fontWeight = FontWeight.Bold,
        style = LocalTextStyle.current.merge(MaterialTheme.typography.appFine),
        modifier = Modifier.weight(1f),
    )
    if (!observationUnavailable) {
      Text(
          stringResource(R.string.booking_step, stage.step),
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          style = LocalTextStyle.current.merge(MaterialTheme.typography.appFine),
      )
    }
  }
  Text(
      text =
          stringResource(
              when {
                observationUnavailable -> R.string.booking_updates_unavailable
                pending -> R.string.booking_pending_sync
                submitting -> R.string.booking_saving_confirmation
                checking -> R.string.booking_checking_confirmation
                else -> status
              }
          ),
      color = MaterialTheme.colorScheme.onSurface,
      fontWeight = FontWeight.Bold,
      style = LocalTextStyle.current.merge(MaterialTheme.typography.appRegular),
      modifier = Modifier.padding(top = 8.dp).testTag(BookingListScreenTags.CONFIRMATION_STATUS),
  )
  Text(
      text =
          stringResource(
              when {
                observationUnavailable -> R.string.booking_updates_unavailable_help
                pending -> R.string.booking_pending_sync_help
                submitting -> R.string.booking_saving_confirmation_help
                checking -> R.string.booking_checking_confirmation_help
                else -> help
              }
          ),
      color = MaterialTheme.colorScheme.onSurfaceVariant,
      style = LocalTextStyle.current.merge(MaterialTheme.typography.appNote),
      modifier =
          Modifier.padding(top = 4.dp)
              .then(
                  if (pending) Modifier.testTag(BookingListScreenTags.CONFIRMATION_PENDING)
                  else Modifier
              ),
  )
  // Next to "Confirm return": the lender can close the return by reporting damage instead (#32).
  val amount = booking.agreedCompensation
  val canReport =
      lender &&
          booking.canReportDamage() &&
          !observationUnavailable &&
          !isLoadingBookings &&
          !pending &&
          !submitting &&
          !checking
  // A refused damage report shows its error next to "Report damage again": above "Confirm return"
  // it would read as a failed return confirmation. Without that button it stays here.
  val errorAtReport =
      canReport && amount != null && failure?.action == ConfirmationAction.REPORT_DAMAGE
  if (
      failure != null &&
          !errorAtReport &&
          !observationUnavailable &&
          !pending &&
          !submitting &&
          !checking
  ) {
    Text(
        text = failure.error.message(),
        color = MaterialTheme.colorScheme.error,
        style = LocalTextStyle.current.merge(MaterialTheme.typography.appNote),
        modifier = Modifier.padding(top = 8.dp).testTag(BookingListScreenTags.CONFIRMATION_ERROR),
    )
  }
  if (
      action != null &&
          !observationUnavailable &&
          !isLoadingBookings &&
          !pending &&
          !submitting &&
          !checking
  ) {
    val label = action.labelRes
    Button(
        onClick = { onConfirm(action) },
        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
        modifier =
            Modifier.fillMaxWidth()
                .padding(top = 12.dp)
                .testTag(
                    if (failure?.action == action) BookingListScreenTags.CONFIRMATION_RETRY
                    else BookingListScreenTags.CONFIRMATION_ACTION
                ),
    ) {
      Text(stringResource(if (failure?.action == action) R.string.booking_request_retry else label))
    }
  }
  if (canReport && amount != null) {
    ReportDamageButton(
        bookingId = booking.id,
        amount = amount,
        retry = failure?.action == ConfirmationAction.REPORT_DAMAGE,
        lastNote = damageNote,
        onSend = onReportDamage,
        error = failure?.error?.takeIf { errorAtReport },
    )
  }
  // Both parties see the claim once it is there.
  booking.damageClaim?.let { DamageClaimSummary(it) }
  if (canReview) {
    ReviewEntry(
        party = party,
        reviewed = reviewed,
        // As the step buttons: a return still pending, saving or being checked may yet be refused,
        // and the review with it.
        showRate =
            !observationUnavailable && !isLoadingBookings && !pending && !submitting && !checking,
        onReview = onReview,
    )
  }
}

/**
 * Under a booking the user may review: "Review sent" once [reviewed], "Rate lender" for the renter
 * or "Rate renter" for the lender, as [party] (calling [onReview]), when known not to be and while
 * [showRate], and nothing while [reviewed] is unknown (null).
 */
@Composable
private fun ReviewEntry(
    party: BookingParty,
    reviewed: Boolean?,
    showRate: Boolean,
    onReview: () -> Unit,
) {
  if (reviewed == true) {
    // Merged, so TalkBack reads "Review sent" and its help as one sentence.
    Row(
        modifier =
            Modifier.fillMaxWidth()
                .padding(top = 12.dp)
                .semantics(mergeDescendants = true) {}
                .testTag(BookingListScreenTags.REVIEW_SENT),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
      Icon(
          painter = painterResource(R.drawable.ic_check_circle),
          contentDescription = null,
          tint = MaterialTheme.colorScheme.primary,
          modifier = Modifier.size(20.dp),
      )
      Column {
        Text(
            text = stringResource(R.string.review_sent_title),
            color = MaterialTheme.colorScheme.onSurface,
            fontWeight = FontWeight.SemiBold,
            style = LocalTextStyle.current.merge(MaterialTheme.typography.appBody),
        )
        Text(
            text = stringResource(R.string.bookings_review_sent_help),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = LocalTextStyle.current.merge(MaterialTheme.typography.appCaption),
        )
      }
    }
  } else if (reviewed == false && showRate) {
    val lender = party == BookingParty.LENDER
    Button(
        onClick = onReview,
        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
        modifier =
            Modifier.fillMaxWidth()
                .padding(top = 12.dp)
                .heightIn(min = 48.dp)
                .testTag(
                    if (lender) BookingListScreenTags.RATE_RENTER
                    else BookingListScreenTags.RATE_LENDER
                ),
    ) {
      Text(stringResource(if (lender) R.string.review_rate_renter else R.string.review_rate_lender))
    }
  }
}

/** What the handover and return step says to the lender, or else the renter, at this stage. */
private fun ConfirmationStage.statusRes(lender: Boolean): Int =
    when (this) {
      ConfirmationStage.HANDOVER ->
          if (lender) R.string.booking_ready_handover else R.string.booking_wait_handover
      ConfirmationStage.HANDOVER_CONFIRMATION ->
          if (lender) R.string.booking_wait_renter else R.string.booking_handover_notified
      ConfirmationStage.RETURN ->
          if (lender) R.string.booking_wait_return else R.string.booking_ready_return
      ConfirmationStage.RETURN_CONFIRMATION ->
          if (lender) R.string.booking_return_notified else R.string.booking_wait_lender
      ConfirmationStage.COMPLETED -> R.string.booking_return_completed
    }

/** The line under [statusRes]: what the lender, or else the renter, does or waits for. */
private fun ConfirmationStage.helpRes(lender: Boolean): Int =
    when (this) {
      ConfirmationStage.HANDOVER ->
          if (lender) R.string.booking_handover_lender_help
          else R.string.booking_handover_renter_wait_help
      ConfirmationStage.HANDOVER_CONFIRMATION ->
          if (lender) R.string.booking_handover_lender_wait_help
          else R.string.booking_handover_renter_help
      ConfirmationStage.RETURN ->
          if (lender) R.string.booking_return_lender_wait_help
          else R.string.booking_return_renter_help
      ConfirmationStage.RETURN_CONFIRMATION ->
          if (lender) R.string.booking_return_lender_help
          else R.string.booking_return_renter_wait_help
      ConfirmationStage.COMPLETED -> R.string.booking_completed_help
    }

/** A USDC booking not paid into the escrow yet: the renter pays, the lender waits. */
private fun awaitingPaymentStatus(lender: Boolean): Int =
    if (lender) R.string.booking_wait_payment else R.string.booking_ready_payment

private fun awaitingPaymentHelp(lender: Boolean): Int =
    if (lender) R.string.booking_payment_lender_wait_help else R.string.booking_payment_renter_help

/** The button label of each confirmation action. */
internal val ConfirmationAction.labelRes: Int
  get() =
      when (this) {
        ConfirmationAction.NOTIFY_HANDOVER -> R.string.booking_notify_handover
        ConfirmationAction.CONFIRM_HANDOVER -> R.string.booking_confirm_handover
        ConfirmationAction.NOTIFY_RETURN -> R.string.booking_notify_return
        ConfirmationAction.CONFIRM_RETURN -> R.string.booking_confirm_return
        ConfirmationAction.REPORT_DAMAGE -> R.string.booking_report_damage
      }

private val BookingStatus.labelRes: Int
  get() =
      when (this) {
        BookingStatus.REQUESTED -> R.string.bookings_status_requested
        BookingStatus.CONFIRMED -> R.string.bookings_status_confirmed
        BookingStatus.CANCELLED -> R.string.bookings_status_cancelled
        BookingStatus.DECLINED -> R.string.bookings_status_declined
      }

/** Three bookings, one being cancelled, for the IDE preview. */
@Preview(showBackground = true, widthDp = 412, heightDp = 917)
@Composable
private fun BookingListContentPreview() {
  fun day(d: Int) = LocalDate.of(2026, 11, d)
  val bookings =
      listOf(
          Booking("l", "renter", "lender", setOf(day(13), day(14), day(15)), id = "a"),
          Booking("l", "renter", "lender", setOf(day(28)), BookingStatus.CONFIRMED, id = "b"),
          Booking("l", "renter", "lender", setOf(day(2)), BookingStatus.CANCELLED, id = "c"),
      )
  BookingListContent(
      title = "My bookings",
      uiState = BookingUiState(bookings = bookings, cancellingBookingIds = setOf("a")),
      onBack = {},
      onRetry = {},
      onCancel = {},
  )
}

/**
 * The days of [booking], and for a service booked by the hour how many hours a day (#692), so the
 * lender sees what they accept: "13–14 Nov · 3 hours a day".
 */
@Composable
internal fun bookedTime(booking: Booking): String {
  val days = formatRuns(groupIntoRuns(booking.days))
  val hours = booking.hoursPerDay ?: return days
  return pluralStringResource(R.plurals.booking_card_days_with_hours, hours, days, hours)
}
