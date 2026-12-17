// Co-authored-by: Copilot (Auto)
// Co-authored-by: Claude Code (Claude Opus 5.5)
package com.android.polybazaar.booking.ui

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertHasNoClickAction
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.android.polybazaar.R
import com.android.polybazaar.booking.model.Booking
import com.android.polybazaar.booking.model.BookingStatus
import com.android.polybazaar.booking.model.ConfirmationAction
import com.android.polybazaar.booking.model.DamageClaim
import com.android.polybazaar.booking.model.EscrowPayment
import com.android.polybazaar.booking.model.EscrowState
import com.android.polybazaar.booking.model.FakeBookingRepository
import com.android.polybazaar.booking.model.PaymentMethod
import com.android.polybazaar.booking.model.formatRuns
import com.android.polybazaar.booking.model.groupIntoRuns
import com.android.polybazaar.booking.viewmodel.BookingParty
import com.android.polybazaar.booking.viewmodel.BookingUiState
import com.android.polybazaar.booking.viewmodel.BookingViewModel
import com.android.polybazaar.booking.viewmodel.ConfirmationFailure
import com.android.polybazaar.booking.viewmodel.ReceivedRequestsUiState
import com.android.polybazaar.error.model.AppError
import com.android.polybazaar.error.model.AppException
import com.android.polybazaar.listing.model.FakeListingRepository
import com.android.polybazaar.listing.model.ItemListing
import com.android.polybazaar.listing.model.ListingCategory
import com.android.polybazaar.listing.model.formatChf
import java.time.LocalDate
import kotlinx.coroutines.CompletableDeferred
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class BookingListScreensTest {

  @get:Rule val composeTestRule = createComposeRule()

  private val context: Context = ApplicationProvider.getApplicationContext()

  private fun booking(id: String, status: BookingStatus = BookingStatus.REQUESTED) =
      Booking(
          listingId = "listing",
          renterUid = "renter",
          lenderUid = "lender",
          days = setOf(LocalDate.now().plusDays(5)),
          status = status,
          id = id,
      )

  private fun show(
      state: BookingUiState,
      onBack: () -> Unit = {},
      onRetry: () -> Unit = {},
      onCancel: (String) -> Unit = {},
      asLender: Boolean = false,
      onConfirm: (String, ConfirmationAction) -> Unit = { _, _ -> },
      onDismissConfirmation: (String) -> Unit = {},
      onRateLender: (String) -> Unit = {},
      onRateRenter: (String) -> Unit = {},
  ) {
    composeTestRule.setContent {
      Bookings(
          state,
          asLender,
          onBack,
          onRetry,
          onCancel,
          onConfirm,
          onDismissConfirmation,
          onRateLender,
          onRateRenter,
      )
    }
  }

  /**
   * [state] as the renter sees it on "My bookings", or with [asLender] as the lender sees its
   * confirmed bookings in the Accepted section of their listing's booking requests.
   */
  @Composable
  private fun Bookings(
      state: BookingUiState,
      asLender: Boolean,
      onBack: () -> Unit = {},
      onRetry: () -> Unit = {},
      onCancel: (String) -> Unit = {},
      onConfirm: (String, ConfirmationAction) -> Unit = { _, _ -> },
      onDismissConfirmation: (String) -> Unit = {},
      onRateLender: (String) -> Unit = {},
      onRateRenter: (String) -> Unit = {},
  ) {
    if (asLender) {
      ReceivedRequestsContent(
          uiState = ReceivedRequestsUiState(hasLoaded = true),
          bookings = state,
          actions =
              ReceivedRequestsActions(
                  onBack = onBack,
                  onRetryBookings = onRetry,
                  onCancel = onCancel,
                  onConfirm = onConfirm,
                  onDismissConfirmation = onDismissConfirmation,
                  onRateRenter = onRateRenter,
              ),
      )
    } else {
      BookingListContent(
          title = "My bookings",
          uiState = state,
          onBack = onBack,
          onRetry = onRetry,
          onCancel = onCancel,
          onConfirm = onConfirm,
          onDismissConfirmation = onDismissConfirmation,
          onRateLender = onRateLender,
      )
    }
  }

  @Test
  fun finishedBooking_hasNoCancelButton() {
    val finished = booking("a").copy(days = setOf(LocalDate.now().minusDays(1)))
    show(BookingUiState(bookings = listOf(finished)))

    statuses().assertCountEquals(1)
    composeTestRule.onAllNodesWithTag(BookingListScreenTags.CANCEL_BUTTON).assertCountEquals(0)
  }

  @Test
  fun bookingWithNotifiedHandover_hasNoCancelButton() {
    val handedOver = booking("a", BookingStatus.CONFIRMED).copy(handoverNotified = true)
    val awaitingHandover = booking("b", BookingStatus.CONFIRMED)
    show(BookingUiState(bookings = listOf(handedOver, awaitingHandover)))

    statuses().assertCountEquals(2)
    composeTestRule.onAllNodesWithTag(BookingListScreenTags.CANCEL_BUTTON).assertCountEquals(1)
  }

  @Test
  fun aServiceBookedByTheHour_showsItsHoursADay_toBothUsers() {
    val service = booking("s", BookingStatus.CONFIRMED).copy(hoursPerDay = 3)
    val days = formatRuns(groupIntoRuns(service.days))
    val shown =
        context.resources.getQuantityString(R.plurals.booking_card_days_with_hours, 3, days, 3)
    var asLender by mutableStateOf(false)
    composeTestRule.setContent { Bookings(BookingUiState(bookings = listOf(service)), asLender) }

    // The renter on My bookings, then the lender among their accepted bookings (#692).
    composeTestRule.onNodeWithText(shown).assertIsDisplayed()
    asLender = true
    composeTestRule.onNodeWithText(shown).assertIsDisplayed()
  }

  @Test
  fun anItem_showsOnlyItsDays() {
    show(BookingUiState(bookings = listOf(booking("i"))))

    composeTestRule.onNodeWithText(formatRuns(groupIntoRuns(booking("i").days))).assertIsDisplayed()
  }

  /** A confirmed USDC booking (#557), unpaid unless [payment] is given. */
  private fun usdcBooking(payment: EscrowPayment? = null) =
      booking("a", BookingStatus.CONFIRMED)
          .copy(paymentMethod = PaymentMethod.USDC, agreedPrice = 8.0, payment = payment)

  @Test
  fun anUnpaidUsdcBooking_waitsForThePayment_withoutAHandoverButton() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    show(BookingUiState(bookings = listOf(usdcBooking())), asLender = true)

    // The rules refuse the handover until the escrow has the money, so nothing to tap.
    composeTestRule
        .onNodeWithTag(BookingListScreenTags.CONFIRMATION_STATUS)
        .assertTextEquals(context.getString(R.string.booking_wait_payment))
    composeTestRule
        .onAllNodesWithTag(BookingListScreenTags.CONFIRMATION_ACTION)
        .assertCountEquals(0)
  }

  @Test
  fun aUsdcBookingRefundedBeforeTheHandover_waitsForThePaymentAgain() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    show(
        BookingUiState(
            bookings = listOf(usdcBooking(EscrowPayment(EscrowState.REFUNDED, 8.0, "0xabc")))
        ),
        asLender = true,
    )

    // The rules refuse the handover of a refunded booking, so the button isn't offered.
    composeTestRule
        .onNodeWithTag(BookingListScreenTags.CONFIRMATION_STATUS)
        .assertTextEquals(context.getString(R.string.booking_wait_payment))
    composeTestRule
        .onAllNodesWithTag(BookingListScreenTags.CONFIRMATION_ACTION)
        .assertCountEquals(0)
  }

  @Test
  fun anUnpaidUsdcBooking_asksTheRenterToPay() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    show(BookingUiState(bookings = listOf(usdcBooking())))

    composeTestRule
        .onNodeWithTag(BookingListScreenTags.CONFIRMATION_STATUS)
        .assertTextEquals(context.getString(R.string.booking_ready_payment))
  }

  @Test
  fun aFundedUsdcBooking_isHandedOverLikeAnyOther_andCantBeCancelled() {
    val actions = mutableListOf<Pair<String, ConfirmationAction>>()
    show(
        BookingUiState(
            bookings = listOf(usdcBooking(EscrowPayment(EscrowState.FUNDED, 8.0, "0xabc")))
        ),
        asLender = true,
        onConfirm = { id, action -> actions += id to action },
    )

    composeTestRule.onNodeWithTag(BookingListScreenTags.CONFIRMATION_ACTION).performClick()
    assertEquals(listOf("a" to ConfirmationAction.NOTIFY_HANDOVER), actions)
    // The money is locked in the escrow until the lender refunds it.
    composeTestRule.onAllNodesWithTag(BookingListScreenTags.CANCEL_BUTTON).assertCountEquals(0)
  }

  @Test
  fun renterCanConfirmNotifiedHandover() {
    val handover = booking("a", BookingStatus.CONFIRMED).copy(handoverNotified = true)
    val actions = mutableListOf<Pair<String, ConfirmationAction>>()
    show(
        BookingUiState(bookings = listOf(handover)),
        onConfirm = { id, action -> actions += id to action },
    )

    composeTestRule
        .onNodeWithTag(BookingListScreenTags.CONFIRMATION_STATUS)
        .assertTextEquals(context.getString(R.string.booking_handover_notified))
    composeTestRule.onNodeWithTag(BookingListScreenTags.CONFIRMATION_ACTION).performClick()
    assertEquals(listOf("a" to ConfirmationAction.CONFIRM_HANDOVER), actions)
  }

  @Test
  fun lenderCanConfirmNotifiedReturn() {
    val returning =
        booking("a", BookingStatus.CONFIRMED)
            .copy(handoverNotified = true, renterHandoverConfirmed = true, returnNotified = true)
    val actions = mutableListOf<Pair<String, ConfirmationAction>>()
    show(
        BookingUiState(bookings = listOf(returning)),
        asLender = true,
        onConfirm = { id, action -> actions += id to action },
    )

    composeTestRule
        .onNodeWithTag(BookingListScreenTags.CONFIRMATION_STATUS)
        .assertTextEquals(context.getString(R.string.booking_return_notified))
    composeTestRule.onNodeWithTag(BookingListScreenTags.CONFIRMATION_ACTION).performClick()
    assertEquals(listOf("a" to ConfirmationAction.CONFIRM_RETURN), actions)
  }

  @Test
  fun bothPartiesSeeTheCorrectStatusAndActionAtEveryStage() {
    data class Scenario(
        val booking: Booking,
        val lender: Boolean,
        val step: Int,
        val status: String,
        val label: String? = null,
        val action: ConfirmationAction? = null,
    )

    val confirmed = booking("a", BookingStatus.CONFIRMED)
    val handover = confirmed.copy(handoverNotified = true)
    val received = handover.copy(renterHandoverConfirmed = true)
    val returning = received.copy(returnNotified = true)
    val completed = returning.copy(lenderReturnConfirmed = true)
    val scenarios =
        listOf(
            Scenario(
                confirmed,
                true,
                1,
                "Ready for handover",
                "Notify handover",
                ConfirmationAction.NOTIFY_HANDOVER,
            ),
            Scenario(confirmed, false, 1, "Waiting for handover"),
            Scenario(handover, true, 2, "Waiting for renter"),
            Scenario(
                handover,
                false,
                2,
                "Handover notified",
                "Confirm handover",
                ConfirmationAction.CONFIRM_HANDOVER,
            ),
            Scenario(received, true, 3, "Waiting for return"),
            Scenario(
                received,
                false,
                3,
                "Ready to return",
                "Notify return",
                ConfirmationAction.NOTIFY_RETURN,
            ),
            Scenario(
                returning,
                true,
                4,
                "Return notified",
                "Confirm return",
                ConfirmationAction.CONFIRM_RETURN,
            ),
            Scenario(returning, false, 4, "Waiting for lender"),
            Scenario(completed, true, 5, "Return completed"),
            Scenario(completed, false, 5, "Return completed"),
        )
    var current by mutableStateOf(scenarios.first())
    val actions = mutableListOf<Pair<String, ConfirmationAction>>()
    composeTestRule.setContent {
      Bookings(
          state = BookingUiState(bookings = listOf(current.booking)),
          asLender = current.lender,
          onConfirm = { id, action -> actions += id to action },
      )
    }

    for (scenario in scenarios) {
      composeTestRule.runOnIdle { current = scenario }
      composeTestRule
          .onNodeWithTag(BookingListScreenTags.CONFIRMATION_STATUS)
          .assertTextEquals(scenario.status)
      composeTestRule
          .onNodeWithText(context.getString(R.string.booking_step, scenario.step))
          .assertIsDisplayed()
      if (scenario.action == null) {
        composeTestRule
            .onAllNodesWithTag(BookingListScreenTags.CONFIRMATION_ACTION)
            .assertCountEquals(0)
      } else {
        composeTestRule
            .onNodeWithTag(BookingListScreenTags.CONFIRMATION_ACTION)
            .assertTextEquals(scenario.label!!)
            .performClick()
      }
    }
    assertEquals(
        listOf(
            "a" to ConfirmationAction.NOTIFY_HANDOVER,
            "a" to ConfirmationAction.CONFIRM_HANDOVER,
            "a" to ConfirmationAction.NOTIFY_RETURN,
            "a" to ConfirmationAction.CONFIRM_RETURN,
        ),
        actions,
    )
  }

  @Test
  fun pendingConfirmationDoesNotOfferAnotherActionOrClaimCompletion() {
    val returning =
        booking("a", BookingStatus.CONFIRMED)
            .copy(
                handoverNotified = true,
                renterHandoverConfirmed = true,
                returnNotified = true,
                lenderReturnConfirmed = true,
            )
    show(BookingUiState(bookings = listOf(returning), pendingBookingIds = setOf("a")))

    composeTestRule
        .onNodeWithTag(BookingListScreenTags.CONFIRMATION_STATUS)
        .assertTextEquals(context.getString(R.string.booking_pending_sync))
    composeTestRule.onNodeWithTag(BookingListScreenTags.CONFIRMATION_PENDING).assertIsDisplayed()
    composeTestRule
        .onAllNodesWithTag(BookingListScreenTags.CONFIRMATION_ACTION)
        .assertCountEquals(0)
  }

  @Test
  fun submissionIsNotDescribedAsSavedBeforeItIsQueued() {
    val handover = booking("a", BookingStatus.CONFIRMED).copy(handoverNotified = true)
    show(
        BookingUiState(
            bookings = listOf(handover),
            submittingConfirmations = mapOf("a" to ConfirmationAction.CONFIRM_HANDOVER),
        )
    )

    composeTestRule
        .onNodeWithTag(BookingListScreenTags.CONFIRMATION_STATUS)
        .assertTextEquals(context.getString(R.string.booking_saving_confirmation))
    composeTestRule
        .onAllNodesWithTag(BookingListScreenTags.CONFIRMATION_ACTION)
        .assertCountEquals(0)
  }

  @Test
  fun checkingRecoveredConfirmationShowsStatusAndHidesRetry() {
    val handover = booking("a", BookingStatus.CONFIRMED).copy(handoverNotified = true)
    show(
        BookingUiState(
            bookings = listOf(handover),
            checkingConfirmationIds = setOf("a"),
            confirmationFailures =
                mapOf(
                    "a" to
                        ConfirmationFailure(
                            ConfirmationAction.CONFIRM_HANDOVER,
                            AppError.NETWORK,
                        )
                ),
        )
    )

    composeTestRule
        .onNodeWithTag(BookingListScreenTags.CONFIRMATION_STATUS)
        .assertTextEquals(context.getString(R.string.booking_checking_confirmation))
    composeTestRule.onAllNodesWithTag(BookingListScreenTags.CONFIRMATION_RETRY).assertCountEquals(0)
    composeTestRule.onAllNodesWithTag(BookingListScreenTags.CONFIRMATION_ERROR).assertCountEquals(0)
  }

  @Test
  fun cancelledBookingShowsRecoveredFailureAndCanDismissIt() {
    val dismissed = mutableListOf<String>()
    show(
        BookingUiState(
            bookings = listOf(booking("a", BookingStatus.CANCELLED)),
            confirmationFailures =
                mapOf(
                    "a" to
                        ConfirmationFailure(
                            ConfirmationAction.CONFIRM_HANDOVER,
                            AppError.PERMISSION_DENIED,
                        )
                ),
        ),
        onDismissConfirmation = { dismissed += it },
    )

    composeTestRule.onNodeWithTag(BookingListScreenTags.CONFIRMATION_ERROR).assertIsDisplayed()
    composeTestRule.onNodeWithTag(BookingListScreenTags.CONFIRMATION_DISMISS).performClick()
    assertEquals(listOf("a"), dismissed)
    composeTestRule
        .onAllNodesWithTag(BookingListScreenTags.CONFIRMATION_ACTION)
        .assertCountEquals(0)
  }

  @Test
  fun reloadingKeepsStatusVisibleButHidesConfirmationUntilSnapshotArrives() {
    val handover = booking("a", BookingStatus.CONFIRMED).copy(handoverNotified = true)
    var loading by mutableStateOf(true)
    val actions = mutableListOf<Pair<String, ConfirmationAction>>()
    composeTestRule.setContent {
      BookingListContent(
          title = "Bookings",
          uiState = BookingUiState(bookings = listOf(handover), isLoadingBookings = loading),
          onBack = {},
          onRetry = {},
          onCancel = {},
          onConfirm = { id, action -> actions += id to action },
      )
    }

    composeTestRule
        .onNodeWithTag(BookingListScreenTags.CONFIRMATION_STATUS)
        .assertTextEquals(context.getString(R.string.booking_handover_notified))
    composeTestRule.onNodeWithText(context.getString(R.string.booking_step, 2)).assertIsDisplayed()
    composeTestRule
        .onAllNodesWithTag(BookingListScreenTags.CONFIRMATION_ACTION)
        .assertCountEquals(0)
    composeTestRule.onAllNodesWithTag(BookingListScreenTags.OBSERVATION_ERROR).assertCountEquals(0)

    composeTestRule.runOnIdle { loading = false }
    composeTestRule.onNodeWithTag(BookingListScreenTags.CONFIRMATION_ACTION).performClick()
    assertEquals(listOf("a" to ConfirmationAction.CONFIRM_HANDOVER), actions)
  }

  @Test
  fun rejectedConfirmationShowsRetryForTheSameAction() {
    val handover = booking("a", BookingStatus.CONFIRMED).copy(handoverNotified = true)
    val actions = mutableListOf<Pair<String, ConfirmationAction>>()
    show(
        BookingUiState(
            bookings = listOf(handover),
            confirmationFailures =
                mapOf(
                    "a" to
                        ConfirmationFailure(
                            ConfirmationAction.CONFIRM_HANDOVER,
                            AppError.PERMISSION_DENIED,
                        )
                ),
        ),
        onConfirm = { id, action -> actions += id to action },
    )

    composeTestRule.onNodeWithTag(BookingListScreenTags.CONFIRMATION_ERROR).assertIsDisplayed()
    composeTestRule.onNodeWithTag(BookingListScreenTags.CONFIRMATION_RETRY).performClick()
    assertEquals(listOf("a" to ConfirmationAction.CONFIRM_HANDOVER), actions)
  }

  @Test
  fun recoveredUnsavedConfirmationShowsSpecificMessageAndRetry() {
    val handover = booking("a", BookingStatus.CONFIRMED).copy(handoverNotified = true)
    val actions = mutableListOf<Pair<String, ConfirmationAction>>()
    show(
        BookingUiState(
            bookings = listOf(handover),
            confirmationFailures =
                mapOf(
                    "a" to
                        ConfirmationFailure(
                            ConfirmationAction.CONFIRM_HANDOVER,
                            AppError.CONFIRMATION_NOT_SAVED,
                        )
                ),
        ),
        onConfirm = { id, action -> actions += id to action },
    )

    composeTestRule
        .onNodeWithTag(BookingListScreenTags.CONFIRMATION_ERROR)
        .assertTextEquals(context.getString(R.string.booking_confirmation_not_saved))
    composeTestRule.onNodeWithTag(BookingListScreenTags.CONFIRMATION_RETRY).performClick()
    assertEquals(listOf("a" to ConfirmationAction.CONFIRM_HANDOVER), actions)
  }

  @Test
  fun renterScreen_namesBookingsAfterTheirListing() {
    show(
        BookingUiState(
            bookings = listOf(booking("a")),
            listingTitles = mapOf("listing" to "Bosch drill set"),
            renterNames = mapOf("renter" to "James Richard"),
        )
    )

    composeTestRule.onNodeWithTag(BookingListScreenTags.LABEL).assertTextEquals("Bosch drill set")
  }

  @Test
  fun lenderScreen_namesBookingsAfterTheirRenter() {
    show(
        BookingUiState(
            // The lender's screen lists only accepted bookings here; requests have their own cards.
            bookings = listOf(booking("a", BookingStatus.CONFIRMED)),
            listingTitles = mapOf("listing" to "Bosch drill set"),
            renterNames = mapOf("renter" to "James Richard"),
        ),
        asLender = true,
    )

    composeTestRule.onNodeWithTag(BookingListScreenTags.LABEL).assertTextEquals("James Richard")
  }

  /**
   * A renter's [bookings] on "My bookings", each tap on a card adding its listing to the result.
   */
  private fun showOpenable(
      bookings: List<Booking>,
      titles: Map<String, String> = mapOf("listing" to "Bosch drill set"),
      onCancel: (String) -> Unit = {},
  ): List<String> {
    val opened = mutableListOf<String>()
    composeTestRule.setContent {
      BookingListContent(
          title = "My bookings",
          uiState = BookingUiState(bookings = bookings, listingTitles = titles),
          onBack = {},
          onRetry = {},
          onCancel = onCancel,
          onOpenListing = { opened += it },
      )
    }
    return opened
  }

  @Test
  fun renterCard_tapped_opensItsListing() {
    val opened = showOpenable(listOf(booking("a", BookingStatus.CANCELLED)))

    composeTestRule
        .onNodeWithTag(BookingListScreenTags.LABEL, useUnmergedTree = true)
        .performClick()

    assertEquals(listOf("listing"), opened)
  }

  @Test
  fun renterCard_withoutListingTitle_cannotBeTapped() {
    // A deleted listing has no title, and its detail screen could only show an error.
    showOpenable(listOf(booking("a")), titles = emptyMap())

    composeTestRule.onNodeWithTag(BookingListScreenTags.CARD).assertHasNoClickAction()
  }

  @Test
  fun renterCard_cancelTapped_cancelsWithoutOpeningTheListing() {
    val cancelled = mutableListOf<String>()
    val opened =
        showOpenable(listOf(booking("a", BookingStatus.CONFIRMED)), onCancel = { cancelled += it })

    composeTestRule.onNodeWithTag(BookingListScreenTags.CANCEL_BUTTON).performClick()

    assertEquals(listOf("a"), cancelled)
    assertEquals(emptyList<String>(), opened)
  }

  @Test
  fun lenderCard_cannotBeTapped() {
    // The lender reaches these cards from the listing itself.
    show(
        BookingUiState(
            bookings = listOf(booking("a", BookingStatus.CONFIRMED)),
            listingTitles = mapOf("listing" to "Bosch drill set"),
        ),
        asLender = true,
    )

    composeTestRule.onNodeWithTag(ReceivedRequestsScreenTags.accepted("a")).assertHasNoClickAction()
  }

  @Test
  fun bookingWithoutKnownName_isListedWithoutLabel() {
    show(BookingUiState(bookings = listOf(booking("a"))))

    composeTestRule.onAllNodesWithTag(BookingListScreenTags.LABEL).assertCountEquals(0)
  }

  @Test
  fun retryAfterRefusedCancellation_cancelsAgainInsteadOfReloading() {
    val cancelled = mutableListOf<String>()
    var reloads = 0
    show(
        BookingUiState(
            bookings = listOf(booking("a")),
            failedCancelId = "a",
            error = AppError.PERMISSION_DENIED,
        ),
        onRetry = { reloads++ },
        onCancel = { cancelled += it },
    )

    composeTestRule.onNodeWithTag(BookingListScreenTags.RETRY_BUTTON).performClick()

    assertEquals(listOf("a"), cancelled)
    assertEquals(0, reloads)
  }

  @Test
  fun retryAfterLoadError_reloads() {
    var reloads = 0
    show(BookingUiState(observationError = AppError.NETWORK), onRetry = { reloads++ })

    composeTestRule.onNodeWithTag(BookingListScreenTags.OBSERVATION_RETRY).performClick()

    assertEquals(1, reloads)
  }

  @Test
  fun listenerAndCancellationErrorsHaveSeparateRetriesAndHideStaleConfirmation() {
    val cancelled = mutableListOf<String>()
    var reloads = 0
    val stale = booking("a", BookingStatus.CONFIRMED).copy(handoverNotified = true)
    show(
        BookingUiState(
            bookings = listOf(stale),
            observationError = AppError.NETWORK,
            error = AppError.PERMISSION_DENIED,
            failedCancelId = "a",
        ),
        onRetry = { reloads++ },
        onCancel = { cancelled += it },
    )

    composeTestRule.onNodeWithTag(BookingListScreenTags.OBSERVATION_ERROR).assertIsDisplayed()
    composeTestRule
        .onNodeWithTag(BookingListScreenTags.CONFIRMATION_STATUS)
        .assertTextEquals(context.getString(R.string.booking_updates_unavailable))
    composeTestRule
        .onAllNodesWithTag(BookingListScreenTags.CONFIRMATION_ACTION)
        .assertCountEquals(0)
    composeTestRule.onNodeWithTag(BookingListScreenTags.OBSERVATION_RETRY).performClick()
    composeTestRule.onNodeWithTag(BookingListScreenTags.RETRY_BUTTON).performClick()
    assertEquals(1, reloads)
    assertEquals(listOf("a"), cancelled)
  }

  private fun statuses() = composeTestRule.onAllNodesWithTag(BookingListScreenTags.STATUS)

  @Test
  fun cancelButton_callsOnCancelWithTheBookingId() {
    val cancelled = mutableListOf<String>()
    show(
        BookingUiState(bookings = listOf(booking("a", BookingStatus.CONFIRMED))),
        onCancel = { cancelled += it },
    )

    composeTestRule.onNodeWithTag(BookingListScreenTags.CANCEL_BUTTON).performClick()

    assertEquals(listOf("a"), cancelled)
  }

  @Test
  fun cancellingBooking_showsProgressInsteadOfTheButton() {
    show(BookingUiState(bookings = listOf(booking("a")), cancellingBookingIds = setOf("a")))

    composeTestRule.onNodeWithTag(BookingListScreenTags.CANCELLING).assertIsDisplayed()
    composeTestRule.onAllNodesWithTag(BookingListScreenTags.CANCEL_BUTTON).assertCountEquals(0)
  }

  @Test
  fun cancelledBooking_hasNoCancelButton() {
    show(BookingUiState(bookings = listOf(booking("a", BookingStatus.CANCELLED))))

    composeTestRule.onAllNodesWithTag(BookingListScreenTags.CANCEL_BUTTON).assertCountEquals(0)
    statuses().assertCountEquals(1)
  }

  @Test
  fun declinedRequest_saysDeclined_withoutCancel() {
    show(BookingUiState(bookings = listOf(booking("a", BookingStatus.DECLINED))))

    composeTestRule.onAllNodesWithTag(BookingListScreenTags.CANCEL_BUTTON).assertCountEquals(0)
    composeTestRule
        .onNodeWithTag(BookingListScreenTags.STATUS)
        .assertTextEquals(context.getString(R.string.bookings_status_declined))
  }

  @Test
  fun aWaitingRequest_offersWithdraw_notCancel() {
    show(BookingUiState(bookings = listOf(booking("a", BookingStatus.REQUESTED))))

    composeTestRule.onAllNodesWithTag(BookingListScreenTags.CANCEL_BUTTON).assertCountEquals(0)
    composeTestRule.onNodeWithTag(BookingListScreenTags.WITHDRAW_BUTTON).assertIsDisplayed()
  }

  // Its days are history: withdrawing it would tell the lender about days long gone (#400).
  @Test
  fun aWaitingRequestWhoseDaysHavePassed_offersNoWithdraw() {
    val finished = booking("a").copy(days = setOf(LocalDate.now().minusDays(2)))
    show(BookingUiState(bookings = listOf(finished)))

    composeTestRule.onAllNodesWithTag(BookingListScreenTags.WITHDRAW_BUTTON).assertCountEquals(0)
    composeTestRule.onAllNodesWithTag(BookingListScreenTags.CANCEL_BUTTON).assertCountEquals(0)
  }

  @Test
  fun aConfirmedBooking_offersCancel_notWithdraw() {
    show(BookingUiState(bookings = listOf(booking("a", BookingStatus.CONFIRMED))))

    composeTestRule.onAllNodesWithTag(BookingListScreenTags.WITHDRAW_BUTTON).assertCountEquals(0)
    composeTestRule.onNodeWithTag(BookingListScreenTags.CANCEL_BUTTON).assertIsDisplayed()
  }

  @Test
  fun withdraw_asksFirst_namingTheDays() {
    val withdrawn = mutableListOf<String>()
    val request = booking("a", BookingStatus.REQUESTED)
    composeTestRule.setContent {
      BookingListContent(
          title = "My bookings",
          uiState = BookingUiState(bookings = listOf(request)),
          onBack = {},
          onRetry = {},
          onCancel = {},
          onWithdraw = { withdrawn += it },
      )
    }

    composeTestRule.onNodeWithTag(BookingListScreenTags.WITHDRAW_BUTTON).performClick()
    val days = formatRuns(groupIntoRuns(request.days))
    composeTestRule
        .onNodeWithTag(BookingListScreenTags.WITHDRAW_DIALOG_TEXT)
        .assertTextEquals("Withdraw your request for $days? The lender will no longer see it.")
    assertEquals(emptyList<String>(), withdrawn)
    composeTestRule.onNodeWithTag(BookingListScreenTags.WITHDRAW_CONFIRM).performClick()

    composeTestRule.onNodeWithTag(BookingListScreenTags.WITHDRAW_DIALOG).assertDoesNotExist()
    assertEquals(listOf("a"), withdrawn)
  }

  @Test
  fun keepingTheRequest_withdrawsNothing() {
    val withdrawn = mutableListOf<String>()
    composeTestRule.setContent {
      BookingListContent(
          title = "My bookings",
          uiState = BookingUiState(bookings = listOf(booking("a", BookingStatus.REQUESTED))),
          onBack = {},
          onRetry = {},
          onCancel = {},
          onWithdraw = { withdrawn += it },
      )
    }

    composeTestRule.onNodeWithTag(BookingListScreenTags.WITHDRAW_BUTTON).performClick()
    composeTestRule.onNodeWithTag(BookingListScreenTags.WITHDRAW_KEEP).performClick()

    composeTestRule.onNodeWithTag(BookingListScreenTags.WITHDRAW_DIALOG).assertDoesNotExist()
    assertEquals(emptyList<String>(), withdrawn)
  }

  @Test
  fun myBookings_showTheUpcomingFirst_thenThePastMostRecentFirst() {
    val today = LocalDate.of(2026, 12, 10)
    fun listing(id: String) =
        ItemListing(
            category = ListingCategory.ITEM_TOOLS,
            price = 8.0,
            title = id,
            description = "",
            refundValue = 100.0,
            listingId = id,
            ownerUid = "lender",
        )
    fun on(listingId: String, day: Int, status: BookingStatus) =
        booking(listingId, status)
            .copy(listingId = listingId, days = setOf(LocalDate.of(2026, 12, day)))
    val repository = FakeBookingRepository()
    repository.renterBookings =
        listOf(
            on("Last week's drill", 3, BookingStatus.CONFIRMED),
            on("Declined tent", 20, BookingStatus.DECLINED),
            on("Next week's suit", 17, BookingStatus.REQUESTED),
            on("Tomorrow's bike", 11, BookingStatus.CONFIRMED),
        )
    val listings = FakeListingRepository(repository.renterBookings.map { listing(it.listingId) })
    val viewModel = BookingViewModel(repository, listingRepository = listings, today = { today })
    composeTestRule.setContent {
      RenterBookingsScreen(viewModel = viewModel, onBack = {}, onRateLender = {})
    }
    composeTestRule.waitUntil { viewModel.uiState.value.listingTitles.size == 4 }

    val labels =
        composeTestRule.onAllNodesWithTag(BookingListScreenTags.LABEL).fetchSemanticsNodes().map {
          it.config[SemanticsProperties.Text].joinToString()
        }
    assertEquals(
        listOf("Tomorrow's bike", "Next week's suit", "Declined tent", "Last week's drill"),
        labels,
    )
  }

  @Test
  fun withItsViewModel_withdrawingRemovesTheRequest_andAWithdrawalRefusedLaterBringsItBack() {
    val repository = FakeBookingRepository()
    repository.renterBookings = listOf(booking("a", BookingStatus.REQUESTED))
    val viewModel = BookingViewModel(repository)
    composeTestRule.setContent {
      RenterBookingsScreen(viewModel = viewModel, onBack = {}, onRateLender = {})
    }
    composeTestRule.waitUntil { viewModel.uiState.value.bookings.isNotEmpty() }

    composeTestRule.onNodeWithTag(BookingListScreenTags.WITHDRAW_BUTTON).performClick()
    composeTestRule.onNodeWithTag(BookingListScreenTags.WITHDRAW_CONFIRM).performClick()
    composeTestRule.waitUntil { viewModel.uiState.value.bookings.isEmpty() }
    assertEquals(listOf("a"), repository.withdrawnIds)

    composeTestRule.runOnIdle {
      repository.withdrawWriteFailure?.invoke(AppException(AppError.PERMISSION_DENIED))
    }

    composeTestRule.onNodeWithTag(BookingListScreenTags.ERROR_MESSAGE).assertIsDisplayed()
    composeTestRule.onNodeWithTag(BookingListScreenTags.WITHDRAW_BUTTON).assertIsDisplayed()
  }

  @Test
  fun loadingAndErrorStates_areShown() {
    show(BookingUiState(isLoadingBookings = true))
    composeTestRule.onNodeWithTag(BookingListScreenTags.LOADING_INDICATOR).assertIsDisplayed()
  }

  @Test
  fun loadError_showsMessageAndRetry() {
    show(BookingUiState(observationError = AppError.NETWORK))

    composeTestRule.onNodeWithTag(BookingListScreenTags.OBSERVATION_ERROR).assertIsDisplayed()
    composeTestRule.onNodeWithTag(BookingListScreenTags.OBSERVATION_RETRY).assertIsDisplayed()
  }

  @Test
  fun emptyBookings_showsEmptyMessageAndBackCallsCallback() {
    var backs = 0
    show(BookingUiState(), onBack = { backs++ })

    composeTestRule.onNodeWithTag(BookingListScreenTags.EMPTY).assertIsDisplayed()
    composeTestRule.onNodeWithTag(BookingListScreenTags.BACK_BUTTON).performClick()

    assertEquals(1, backs)
  }

  @Test
  fun offlineCancellation_isShownCancelledThenRestoredWhenServerRejectsIt() {
    val repository = FakeBookingRepository()
    repository.renterBookings = listOf(booking("a", BookingStatus.CONFIRMED))
    val viewModel = BookingViewModel(repository)
    composeTestRule.setContent {
      RenterBookingsScreen(viewModel = viewModel, onBack = {}, onRateLender = {})
    }
    composeTestRule.waitUntil { viewModel.uiState.value.bookings.isNotEmpty() }

    composeTestRule.onNodeWithTag(BookingListScreenTags.CANCEL_BUTTON).performClick()
    composeTestRule.waitUntil {
      viewModel.uiState.value.bookings[0].status == BookingStatus.CANCELLED
    }
    composeTestRule.onAllNodesWithTag(BookingListScreenTags.CANCEL_BUTTON).assertCountEquals(0)

    // The server answers after the write was queued locally.
    composeTestRule.runOnIdle {
      repository.cancelWriteFailure?.invoke(AppException(AppError.PERMISSION_DENIED))
    }

    composeTestRule.onNodeWithTag(BookingListScreenTags.ERROR_MESSAGE).assertIsDisplayed()
    composeTestRule.onNodeWithTag(BookingListScreenTags.CANCEL_BUTTON).assertIsDisplayed()
    assertEquals(BookingStatus.CONFIRMED, viewModel.uiState.value.bookings[0].status)
  }

  @Test
  fun pendingCancellation_showsProgressUntilQueued() {
    val repository = FakeBookingRepository()
    val gate = CompletableDeferred<Unit>()
    repository.renterBookings = listOf(booking("a", BookingStatus.CONFIRMED))
    val viewModel = BookingViewModel(repository)
    composeTestRule.setContent {
      RenterBookingsScreen(viewModel = viewModel, onBack = {}, onRateLender = {})
    }
    composeTestRule.waitUntil { viewModel.uiState.value.bookings.isNotEmpty() }
    repository.pendingCancel = gate

    composeTestRule.onNodeWithTag(BookingListScreenTags.CANCEL_BUTTON).performClick()
    composeTestRule.onNodeWithTag(BookingListScreenTags.CANCELLING).assertIsDisplayed()

    gate.complete(Unit)
    composeTestRule.waitUntil { viewModel.uiState.value.cancellingBookingIds.isEmpty() }
    composeTestRule.onAllNodesWithTag(BookingListScreenTags.CANCELLING).assertCountEquals(0)
  }

  private fun string(id: Int, vararg args: Any): String =
      ApplicationProvider.getApplicationContext<Context>().getString(id, *args)

  // ---- Damage reports (#32), seen by the renter ----

  @Test
  fun renter_seesTheDamageClaim_butCannotReportDamage() {
    val claimed =
        booking("a", BookingStatus.CONFIRMED)
            .copy(
                handoverNotified = true,
                renterHandoverConfirmed = true,
                returnNotified = true,
                lenderReturnConfirmed = true,
                agreedCompensation = 120.0,
                damageClaim = DamageClaim(120.0, "Scratched case"),
            )
    show(BookingUiState(bookings = listOf(claimed)))

    composeTestRule.onNodeWithTag(DamageClaimTags.SUMMARY).performScrollTo().assertIsDisplayed()
    composeTestRule
        .onNodeWithText(string(R.string.booking_damage_reported_amount, formatChf(120.0)))
        .assertExists()
    composeTestRule.onNodeWithText("Scratched case").assertExists()
    composeTestRule.onNodeWithText(string(R.string.booking_damage_payment)).assertExists()
    composeTestRule.onNodeWithTag(DamageClaimTags.REPORT_BUTTON).assertDoesNotExist()
  }

  @Test
  fun renter_cannotReportDamage_evenWhileTheReturnIsOpen() {
    val returned =
        booking("a", BookingStatus.CONFIRMED)
            .copy(
                handoverNotified = true,
                renterHandoverConfirmed = true,
                returnNotified = true,
                agreedCompensation = 120.0,
            )
    show(BookingUiState(bookings = listOf(returned)))

    // Reporting damage is the lender's, at their step of the return.
    composeTestRule.onNodeWithTag(DamageClaimTags.REPORT_BUTTON).assertDoesNotExist()
  }

  @Test
  fun everyConfirmationAction_hasItsOwnLabel() {
    // Each action, the damage report (#32) included, names its own button.
    val labels = ConfirmationAction.entries.map { it.labelRes }
    assertEquals(labels.size, labels.toSet().size)
    assertEquals(R.string.booking_report_damage, ConfirmationAction.REPORT_DAMAGE.labelRes)
  }

  // "Rate lender" and "Review sent" on the renter's completed bookings (#442).

  /** Booking [id], handed over and returned, both confirmed: its renter may rate the lender. */
  private fun completedBooking(id: String) =
      booking(id, BookingStatus.CONFIRMED)
          .copy(
              handoverNotified = true,
              renterHandoverConfirmed = true,
              returnNotified = true,
              lenderReturnConfirmed = true,
          )

  private fun rateLenderButtons() =
      composeTestRule.onAllNodesWithTag(BookingListScreenTags.RATE_LENDER)

  private fun reviewSentRows() =
      composeTestRule.onAllNodesWithTag(BookingListScreenTags.REVIEW_SENT)

  /** [bookings] listed, none of them reviewed, and that is known. */
  private fun notReviewed(vararg bookings: Booking) =
      BookingUiState(bookings = bookings.toList(), reviewedBookingIds = emptySet())

  @Test
  fun rateLender_isHiddenUntilTheReviewedBookingsAreKnown() {
    var reviewed by mutableStateOf<Set<String>?>(null)
    composeTestRule.setContent {
      Bookings(
          BookingUiState(bookings = listOf(completedBooking("a")), reviewedBookingIds = reviewed),
          asLender = false,
      )
    }
    rateLenderButtons().assertCountEquals(0)
    reviewSentRows().assertCountEquals(0)

    composeTestRule.runOnIdle { reviewed = emptySet() }
    rateLenderButtons().assertCountEquals(1)
  }

  @Test
  fun completedBookingNotReviewed_rateLenderCallsOnRateLenderWithItsId() {
    val rated = mutableListOf<String>()
    show(notReviewed(completedBooking("a")), onRateLender = { rated += it })

    composeTestRule
        .onNodeWithTag(BookingListScreenTags.RATE_LENDER)
        .assertTextEquals(context.getString(R.string.review_rate_lender))
        .performClick()

    assertEquals(listOf("a"), rated)
    reviewSentRows().assertCountEquals(0)
  }

  @Test
  fun rateLender_isAtLeast48dpTallAndClickable() {
    show(notReviewed(completedBooking("a")))

    composeTestRule
        .onNodeWithTag(BookingListScreenTags.RATE_LENDER)
        .assertHeightIsAtLeast(48.dp)
        .assertHasClickAction()
  }

  @Test
  fun completedBookingReviewed_showsReviewSentWithoutRateLender() {
    show(
        BookingUiState(
            bookings = listOf(completedBooking("a")),
            reviewedBookingIds = setOf("a"),
        )
    )

    composeTestRule.onNodeWithTag(BookingListScreenTags.REVIEW_SENT).assertIsDisplayed()
    rateLenderButtons().assertCountEquals(0)
  }

  @Test
  fun reviewSent_isReadAsOneNodeWithItsHelp() {
    show(
        BookingUiState(
            bookings = listOf(completedBooking("a")),
            reviewedBookingIds = setOf("a"),
        )
    )

    // Both texts on the tagged row itself: TalkBack reads them as one sentence.
    composeTestRule
        .onNodeWithTag(BookingListScreenTags.REVIEW_SENT)
        .assertTextEquals(
            context.getString(R.string.review_sent_title),
            context.getString(R.string.bookings_review_sent_help),
        )
  }

  @Test
  fun reviewedIdsChanging_switchesBetweenRateLenderAndReviewSent() {
    var reviewed by mutableStateOf(emptySet<String>())
    composeTestRule.setContent {
      Bookings(
          BookingUiState(bookings = listOf(completedBooking("a")), reviewedBookingIds = reviewed),
          asLender = false,
      )
    }
    rateLenderButtons().assertCountEquals(1)

    composeTestRule.runOnIdle { reviewed = setOf("a") }
    reviewSentRows().assertCountEquals(1)
    rateLenderButtons().assertCountEquals(0)

    // The server refused the review later: "Rate lender" comes back.
    composeTestRule.runOnIdle { reviewed = emptySet() }
    rateLenderButtons().assertCountEquals(1)
    reviewSentRows().assertCountEquals(0)
  }

  @Test
  fun bookingsNotCompleted_offerNeitherRateLenderNorReviewSent() {
    val confirmed = booking("confirmed", BookingStatus.CONFIRMED)
    val handover = confirmed.copy(id = "handover", handoverNotified = true)
    val received = handover.copy(id = "received", renterHandoverConfirmed = true)
    val returning = received.copy(id = "returning", returnNotified = true)
    val notCompleted =
        listOf(
            booking("requested"),
            confirmed,
            handover,
            received,
            returning,
            booking("cancelled", BookingStatus.CANCELLED),
            booking("declined", BookingStatus.DECLINED),
        )
    var current by mutableStateOf(notCompleted.first())
    composeTestRule.setContent {
      // Even listed as reviewed, which the rules forbid: only a completed booking shows the row.
      Bookings(
          BookingUiState(bookings = listOf(current), reviewedBookingIds = setOf(current.id)),
          asLender = false,
      )
    }

    // One at a time, as the lazy list only composes the cards on screen.
    for (booking in notCompleted) {
      composeTestRule.runOnIdle { current = booking }
      statuses().assertCountEquals(1)
      rateLenderButtons().assertCountEquals(0)
      reviewSentRows().assertCountEquals(0)
    }
  }

  @Test
  fun lenderCompletedBookings_neverOfferRateLender() {
    show(
        BookingUiState(
            bookings = listOf(completedBooking("a"), completedBooking("b")),
            reviewedBookingIds = setOf("b"),
        ),
        asLender = true,
    )

    composeTestRule
        .onAllNodesWithTag(BookingListScreenTags.CONFIRMATION_STATUS)
        .assertCountEquals(2)
    rateLenderButtons().assertCountEquals(0)
    reviewSentRows().assertCountEquals(1)
  }

  @Test
  fun rateLender_isHiddenWhileUpdatesAreUnavailable() {
    show(notReviewed(completedBooking("a")).copy(observationError = AppError.NETWORK))

    composeTestRule.onNodeWithTag(BookingListScreenTags.OBSERVATION_ERROR).assertIsDisplayed()
    rateLenderButtons().assertCountEquals(0)
  }

  @Test
  fun rateLender_isHiddenWhileReloading_andShownOnceLoaded() {
    var loading by mutableStateOf(true)
    composeTestRule.setContent {
      Bookings(
          notReviewed(completedBooking("a")).copy(isLoadingBookings = loading),
          asLender = false,
      )
    }
    rateLenderButtons().assertCountEquals(0)

    composeTestRule.runOnIdle { loading = false }
    rateLenderButtons().assertCountEquals(1)
  }

  // "Rate renter" and "Review sent" on the lender's completed bookings (#548).

  private fun rateRenterButtons() =
      composeTestRule.onAllNodesWithTag(BookingListScreenTags.RATE_RENTER)

  @Test
  fun lenderCompletedBookingNotReviewed_rateRenterCallsOnRateRenterWithItsId() {
    val rated = mutableListOf<String>()
    show(notReviewed(completedBooking("a")), asLender = true, onRateRenter = { rated += it })

    composeTestRule
        .onNodeWithTag(BookingListScreenTags.RATE_RENTER)
        .assertTextEquals(context.getString(R.string.review_rate_renter))
        .performClick()

    assertEquals(listOf("a"), rated)
    rateLenderButtons().assertCountEquals(0)
    reviewSentRows().assertCountEquals(0)
  }

  @Test
  fun rateRenter_isAtLeast48dpTallAndClickable() {
    show(notReviewed(completedBooking("a")), asLender = true)

    composeTestRule
        .onNodeWithTag(BookingListScreenTags.RATE_RENTER)
        .assertHeightIsAtLeast(48.dp)
        .assertHasClickAction()
  }

  @Test
  fun lenderCompletedBookingReviewed_showsReviewSentWithoutRateRenter() {
    show(
        BookingUiState(bookings = listOf(completedBooking("a")), reviewedBookingIds = setOf("a")),
        asLender = true,
    )

    // The same row as the renter's, read as one sentence.
    composeTestRule
        .onNodeWithTag(BookingListScreenTags.REVIEW_SENT)
        .assertTextEquals(
            context.getString(R.string.review_sent_title),
            context.getString(R.string.bookings_review_sent_help),
        )
    rateRenterButtons().assertCountEquals(0)
  }

  @Test
  fun lenderReviewedIdsChanging_switchesBetweenRateRenterAndReviewSent() {
    var reviewed by mutableStateOf(emptySet<String>())
    composeTestRule.setContent {
      Bookings(
          BookingUiState(bookings = listOf(completedBooking("a")), reviewedBookingIds = reviewed),
          asLender = true,
      )
    }
    rateRenterButtons().assertCountEquals(1)

    // Sent, or queued offline: Firestore's local snapshot already holds it.
    composeTestRule.runOnIdle { reviewed = setOf("a") }
    reviewSentRows().assertCountEquals(1)
    rateRenterButtons().assertCountEquals(0)

    // The server refused the review later: "Rate renter" comes back.
    composeTestRule.runOnIdle { reviewed = emptySet() }
    rateRenterButtons().assertCountEquals(1)
    reviewSentRows().assertCountEquals(0)
  }

  @Test
  fun lenderBookingCompletedWhileShown_offersRateRenter() {
    val returning = completedBooking("a").copy(lenderReturnConfirmed = false)
    var current by mutableStateOf(returning)
    composeTestRule.setContent { Bookings(notReviewed(current), asLender = true) }
    rateRenterButtons().assertCountEquals(0)

    // The lender confirms the return: the live update completes the booking.
    composeTestRule.runOnIdle { current = completedBooking("a") }
    rateRenterButtons().assertCountEquals(1)
  }

  @Test
  fun lenderReturnPendingSavingOrChecking_hidesRateRenterUntilItIsSettled() {
    val unsettled =
        listOf(
            notReviewed(completedBooking("a")).copy(pendingBookingIds = setOf("a")),
            notReviewed(completedBooking("a"))
                .copy(submittingConfirmations = mapOf("a" to ConfirmationAction.CONFIRM_RETURN)),
            notReviewed(completedBooking("a")).copy(checkingConfirmationIds = setOf("a")),
        )
    var state by mutableStateOf(unsettled[0])
    composeTestRule.setContent { Bookings(state, asLender = true) }

    for (each in unsettled) {
      composeTestRule.runOnIdle { state = each }
      // The lender's own Confirm return may still be refused, and a review with it.
      rateRenterButtons().assertCountEquals(0)
    }

    composeTestRule.runOnIdle { state = notReviewed(completedBooking("a")) }
    rateRenterButtons().assertCountEquals(1)
  }

  @Test
  fun renterBookingWithAWritePending_hidesRateLenderUntilItIsSettled() {
    var state by
        mutableStateOf(notReviewed(completedBooking("a")).copy(pendingBookingIds = setOf("a")))
    composeTestRule.setContent { Bookings(state, asLender = false) }
    // The same rule as the lender's: the renter's own write on it may still be refused.
    rateLenderButtons().assertCountEquals(0)

    composeTestRule.runOnIdle { state = notReviewed(completedBooking("a")) }
    rateLenderButtons().assertCountEquals(1)
  }

  @Test
  fun lenderBookingsNotCompleted_offerNeitherRateRenterNorReviewSent() {
    val confirmed = booking("confirmed", BookingStatus.CONFIRMED)
    val handover = confirmed.copy(id = "handover", handoverNotified = true)
    val received = handover.copy(id = "received", renterHandoverConfirmed = true)
    val returning = received.copy(id = "returning", returnNotified = true)
    // Returned, then cancelled: listed only for its failed confirmation.
    val cancelled = completedBooking("cancelled").copy(status = BookingStatus.CANCELLED)
    val notCompleted = listOf(confirmed, handover, received, returning, cancelled)
    val ids = notCompleted.mapTo(mutableSetOf()) { it.id }
    var reviewed by mutableStateOf(emptySet<String>())
    composeTestRule.setContent {
      Bookings(
          BookingUiState(
              bookings = notCompleted,
              reviewedBookingIds = reviewed,
              confirmationFailures =
                  mapOf(
                      "cancelled" to
                          ConfirmationFailure(
                              ConfirmationAction.CONFIRM_RETURN,
                              AppError.PERMISSION_DENIED,
                          )
                  ),
          ),
          asLender = true,
      )
    }

    statuses().assertCountEquals(notCompleted.size)
    rateRenterButtons().assertCountEquals(0)
    reviewSentRows().assertCountEquals(0)

    // Even listed as reviewed, which the rules forbid: only a completed booking shows the row.
    composeTestRule.runOnIdle { reviewed = ids }
    rateRenterButtons().assertCountEquals(0)
    reviewSentRows().assertCountEquals(0)
  }

  @Test
  fun rateRenter_isHiddenUntilTheReviewedBookingsAreKnown() {
    var reviewed by mutableStateOf<Set<String>?>(null)
    composeTestRule.setContent {
      Bookings(
          BookingUiState(bookings = listOf(completedBooking("a")), reviewedBookingIds = reviewed),
          asLender = true,
      )
    }
    rateRenterButtons().assertCountEquals(0)
    reviewSentRows().assertCountEquals(0)

    composeTestRule.runOnIdle { reviewed = emptySet() }
    rateRenterButtons().assertCountEquals(1)
  }

  @Test
  fun rateRenter_isHiddenWhileUpdatesAreUnavailable() {
    show(
        notReviewed(completedBooking("a")).copy(observationError = AppError.NETWORK),
        asLender = true,
    )

    composeTestRule.onNodeWithTag(BookingListScreenTags.OBSERVATION_ERROR).assertIsDisplayed()
    rateRenterButtons().assertCountEquals(0)
  }

  @Test
  fun rateRenter_isHiddenWhileReloading_andShownOnceLoaded() {
    var loading by mutableStateOf(true)
    composeTestRule.setContent {
      Bookings(
          notReviewed(completedBooking("a")).copy(isLoadingBookings = loading),
          asLender = true,
      )
    }
    rateRenterButtons().assertCountEquals(0)

    composeTestRule.runOnIdle { loading = false }
    rateRenterButtons().assertCountEquals(1)
  }

  @Test
  fun renterCompletedBooking_neverOffersRateRenter() {
    show(notReviewed(completedBooking("a")))

    rateLenderButtons().assertCountEquals(1)
    rateRenterButtons().assertCountEquals(0)
  }

  // "Rate lender" 7 days after the last day when the lender never confirmed the return (#549).

  /** Booking [id], returned by the renter on [LAST_DAY] but never confirmed by the lender. */
  private fun unreturnedBooking(id: String) =
      completedBooking(id).copy(days = setOf(LAST_DAY), lenderReturnConfirmed = false)

  /** [state] on the renter's "My bookings" on the UTC day [utcToday], also the device's day. */
  private fun showRenterOn(utcToday: LocalDate, state: BookingUiState) {
    composeTestRule.setContent { RenterBookingsOn(utcToday, state) }
  }

  @Composable
  private fun RenterBookingsOn(utcToday: LocalDate, state: BookingUiState) {
    BookingListContent(
        title = "My bookings",
        uiState = state,
        onBack = {},
        onRetry = {},
        onCancel = {},
        today = utcToday,
        utcToday = utcToday,
    )
  }

  @Test
  fun unreturnedBookingSevenDaysAfterItsLastDay_offersRateLender() {
    showRenterOn(LAST_DAY.plusDays(7), notReviewed(unreturnedBooking("a")))

    rateLenderButtons().assertCountEquals(1)
    reviewSentRows().assertCountEquals(0)
  }

  @Test
  fun unreturnedBookingSixDaysAfterItsLastDay_offersNoRateLender() {
    showRenterOn(LAST_DAY.plusDays(6), notReviewed(unreturnedBooking("a")))

    statuses().assertCountEquals(1)
    rateLenderButtons().assertCountEquals(0)
  }

  @Test
  fun unreturnedBookingAfterTheDelay_keepsItsReturnStepText() {
    showRenterOn(LAST_DAY.plusDays(7), notReviewed(unreturnedBooking("a")))

    composeTestRule
        .onNodeWithTag(BookingListScreenTags.CONFIRMATION_STATUS)
        .assertTextEquals(context.getString(R.string.booking_wait_lender))
    composeTestRule.onNodeWithText(context.getString(R.string.booking_step, 4)).assertIsDisplayed()
  }

  @Test
  fun unreturnedBookingReviewedAfterTheDelay_showsReviewSentWithoutRateLender() {
    showRenterOn(
        LAST_DAY.plusDays(7),
        BookingUiState(bookings = listOf(unreturnedBooking("a")), reviewedBookingIds = setOf("a")),
    )

    reviewSentRows().assertCountEquals(1)
    rateLenderButtons().assertCountEquals(0)
  }

  @Test
  fun utcDayReachingTheDelayWhileTheListIsOpen_showsRateLender() {
    var utcToday by mutableStateOf(LAST_DAY.plusDays(6))
    composeTestRule.setContent { RenterBookingsOn(utcToday, notReviewed(unreturnedBooking("a"))) }
    rateLenderButtons().assertCountEquals(0)

    composeTestRule.runOnIdle { utcToday = LAST_DAY.plusDays(7) }
    rateLenderButtons().assertCountEquals(1)
  }

  @Test
  fun lenderCardOfAnUnreturnedBookingAfterTheDelay_offersNeitherRateLenderNorReviewSent() {
    val utcToday = LAST_DAY.plusDays(30)
    composeTestRule.setContent {
      BookingCard(
          booking = unreturnedBooking("a"),
          uiState = notReviewed(unreturnedBooking("a")),
          party = BookingParty.LENDER,
          label = null,
          today = utcToday,
          onCancel = {},
          onConfirm = { _, _ -> },
          onDismissConfirmation = {},
          utcToday = utcToday,
      )
    }

    composeTestRule
        .onNodeWithTag(BookingListScreenTags.CONFIRMATION_STATUS)
        .assertTextEquals(context.getString(R.string.booking_return_notified))
    rateLenderButtons().assertCountEquals(0)
    reviewSentRows().assertCountEquals(0)
  }

  private companion object {
    // The last booked day of an unreturned booking, a fixed day so no test reads the clock.
    val LAST_DAY: LocalDate = LocalDate.of(2026, 11, 20)
  }
}
