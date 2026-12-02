// Co-authored-by: Claude Code (Claude Opus 5.5)
package com.android.polybazaar.review.ui

import android.content.Context
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertContentDescriptionEquals
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.assertTouchHeightIsEqualTo
import androidx.compose.ui.test.assertTouchWidthIsEqualTo
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasParent
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.android.polybazaar.R
import com.android.polybazaar.auth.model.AuthRepository
import com.android.polybazaar.auth.model.User
import com.android.polybazaar.booking.model.Booking
import com.android.polybazaar.booking.model.BookingStatus
import com.android.polybazaar.booking.model.FakeBookingRepository
import com.android.polybazaar.error.model.AppError
import com.android.polybazaar.listing.model.FakeListingRepository
import com.android.polybazaar.listing.model.ItemListing
import com.android.polybazaar.listing.model.ListingCategory
import com.android.polybazaar.profile.model.FakeProfileRepository
import com.android.polybazaar.review.model.FakeReviewRepository
import com.android.polybazaar.review.model.ReviewRules
import com.android.polybazaar.review.viewmodel.WriteReviewUiState
import com.android.polybazaar.review.viewmodel.WriteReviewViewModel
import java.time.LocalDate
import kotlinx.coroutines.CompletableDeferred
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.doReturn
import org.mockito.kotlin.mock

@RunWith(AndroidJUnit4::class)
class WriteReviewScreenTest {

  @get:Rule val composeTestRule = createComposeRule()

  private val context: Context = ApplicationProvider.getApplicationContext()

  /** A completed booking of the drill on 1 and 4 Nov, which the renter may review. */
  private val booking =
      Booking(
          listingId = "drill",
          renterUid = "renter",
          lenderUid = "lender",
          days = setOf(LocalDate.of(2026, 11, 1), LocalDate.of(2026, 11, 4)),
          status = BookingStatus.CONFIRMED,
          id = "b1",
          lenderReturnConfirmed = true,
      )

  /** The booking loaded with its header, nothing chosen yet. */
  private val loaded =
      WriteReviewUiState(
          booking = booking,
          subjectName = "James Richard",
          listingTitle = "Bosch drill set",
      )

  private fun setContent(
      state: WriteReviewUiState,
      reviewingLender: Boolean? = true,
      onBack: () -> Unit = {},
      onRetry: () -> Unit = {},
      onRatingChange: (Int) -> Unit = {},
      onCommentChange: (String) -> Unit = {},
      onSend: () -> Unit = {},
  ) {
    composeTestRule.setContent {
      WriteReviewContent(
          state = state.copy(reviewingLender = reviewingLender),
          onBack = onBack,
          onRetry = onRetry,
          onRatingChange = onRatingChange,
          onCommentChange = onCommentChange,
          onSend = onSend,
      )
    }
  }

  private fun node(tag: String) = composeTestRule.onNodeWithTag(tag)

  private fun star(value: Int) = node(WriteReviewScreenTags.star(value))

  /** Asserts that none of the form is shown, only what stands in its place. */
  private fun assertNoForm() {
    node(WriteReviewScreenTags.RATING_LABEL).assertDoesNotExist()
    node(WriteReviewScreenTags.COMMENT_FIELD).assertDoesNotExist()
    node(WriteReviewScreenTags.SEND_BUTTON).assertDoesNotExist()
  }

  // The header and the booking card

  @Test
  fun withAName_theTitleRatesThem() {
    setContent(loaded)

    node(WriteReviewScreenTags.TITLE)
        .assertTextEquals(context.getString(R.string.review_title, "James Richard"))
    node(WriteReviewScreenTags.SUBJECT_NAME).assertTextEquals("James Richard")
  }

  @Test
  fun withoutAName_theTitleNamesTheRole_andTheNameLineIsAbsent() {
    setContent(loaded.copy(subjectName = null), reviewingLender = false)

    node(WriteReviewScreenTags.TITLE)
        .assertTextEquals(context.getString(R.string.review_rate_renter))
    node(WriteReviewScreenTags.SUBJECT_NAME).assertDoesNotExist()
  }

  @Test
  fun reviewingTheLender_showsRateLender() {
    setContent(loaded, reviewingLender = true)

    node(WriteReviewScreenTags.ROLE)
        .assertTextEquals(context.getString(R.string.review_rate_lender))
  }

  @Test
  fun reviewingTheRenter_showsRateRenter() {
    setContent(loaded, reviewingLender = false)

    node(WriteReviewScreenTags.ROLE)
        .assertTextEquals(context.getString(R.string.review_rate_renter))
  }

  @Test
  fun withoutAName_reviewingTheLender_theTitleSaysRateLender() {
    setContent(loaded.copy(subjectName = null), reviewingLender = true)

    node(WriteReviewScreenTags.TITLE)
        .assertTextEquals(context.getString(R.string.review_rate_lender))
  }

  @Test
  fun withAName_reviewingTheRenter_theTitleRatesThem() {
    setContent(loaded, reviewingLender = false)

    node(WriteReviewScreenTags.TITLE)
        .assertTextEquals(context.getString(R.string.review_title, "James Richard"))
  }

  @Test
  fun whileTheSideIsUnknown_thereIsNoTitle_onlyTheBackButton() {
    setContent(WriteReviewUiState(isLoading = true), reviewingLender = null)

    node(WriteReviewScreenTags.TITLE).assertDoesNotExist()
    node(WriteReviewScreenTags.BACK_BUTTON).assertIsDisplayed()
    composeTestRule
        .onAllNodesWithText(context.getString(R.string.review_rate_lender))
        .assertCountEquals(0)
    composeTestRule
        .onAllNodesWithText(context.getString(R.string.review_rate_renter))
        .assertCountEquals(0)
  }

  @Test
  fun withoutASide_theCardHasNoRoleLine() {
    setContent(loaded, reviewingLender = null)

    node(WriteReviewScreenTags.ROLE).assertDoesNotExist()
    node(WriteReviewScreenTags.LISTING_TITLE).assertIsDisplayed()
  }

  @Test
  fun theCard_showsTheListingTitle_andTheBookedDays() {
    setContent(loaded)

    node(WriteReviewScreenTags.LISTING_TITLE).assertTextEquals("Bosch drill set")
    node(WriteReviewScreenTags.DAYS)
        .assertTextEquals(context.getString(R.string.review_booking_days, "1, 4 Nov"))
  }

  @Test
  fun withoutAListingTitle_theTitleLineIsAbsent_andTheDaysStay() {
    setContent(loaded.copy(listingTitle = null))

    node(WriteReviewScreenTags.LISTING_TITLE).assertDoesNotExist()
    node(WriteReviewScreenTags.DAYS).assertIsDisplayed()
  }

  @Test
  fun back_leavesTheScreen() {
    var backs = 0
    setContent(loaded, onBack = { backs++ })

    node(WriteReviewScreenTags.BACK_BUTTON).performClick()

    assertEquals(1, backs)
  }

  // What stands in place of the form

  @Test
  fun whileLoading_showsTheIndicator_andNoForm() {
    setContent(WriteReviewUiState(isLoading = true))

    node(WriteReviewScreenTags.LOADING_INDICATOR).assertIsDisplayed()
    node(WriteReviewScreenTags.BACK_BUTTON).assertIsDisplayed()
    node(WriteReviewScreenTags.LOAD_ERROR).assertDoesNotExist()
    assertNoForm()
  }

  @Test
  fun aLoadError_isShown_withRetry() {
    var retries = 0
    setContent(WriteReviewUiState(loadError = AppError.NETWORK), onRetry = { retries++ })

    node(WriteReviewScreenTags.LOAD_ERROR)
        .assertTextEquals(context.getString(R.string.error_network))
    node(WriteReviewScreenTags.LOADING_INDICATOR).assertDoesNotExist()
    assertNoForm()
    node(WriteReviewScreenTags.RETRY_BUTTON).performClick()
    assertEquals(1, retries)
  }

  @Test
  fun aBookingThatCannotBeReviewed_saysSo() {
    setContent(loaded.copy(isNotReviewable = true))

    node(WriteReviewScreenTags.NOT_REVIEWABLE)
        .assertTextEquals(context.getString(R.string.review_not_reviewable))
    node(WriteReviewScreenTags.BACK_BUTTON).assertIsDisplayed()
    assertNoForm()
  }

  @Test
  fun aBookingAlreadyReviewed_saysSo() {
    setContent(loaded.copy(alreadyReviewed = true))

    node(WriteReviewScreenTags.ALREADY_REVIEWED)
        .assertTextEquals(context.getString(R.string.review_already_reviewed))
    node(WriteReviewScreenTags.BACK_BUTTON).assertIsDisplayed()
    assertNoForm()
  }

  @Test
  fun aReviewJustSent_showsTheSentState_notAlreadyReviewed() {
    setContent(loaded.copy(rating = 5, alreadyReviewed = true, isSent = true))

    node(WriteReviewScreenTags.ALREADY_REVIEWED).assertDoesNotExist()
    node(WriteReviewScreenTags.SENT_CARD).assertIsDisplayed()
  }

  // The stars

  @Test
  fun tappingAStar_choosesThatRating() {
    val ratings = mutableListOf<Int>()
    setContent(loaded, onRatingChange = { ratings += it })

    star(4).performClick()

    assertEquals(listOf(4), ratings)
  }

  @Test
  fun withFourStars_onlyTheFourthIsSelected_andTheWordIsVeryGood() {
    setContent(loaded.copy(rating = 4))

    star(4).assertIsSelected()
    listOf(1, 2, 3, 5).forEach { star(it).assertIsNotSelected() }
    node(WriteReviewScreenTags.RATING_LABEL)
        .assertTextEquals(context.getString(R.string.review_rating_very_good))
  }

  @Test
  fun withoutARating_noStarIsSelected_andItAsksToTap() {
    setContent(loaded)

    (1..5).forEach { star(it).assertIsNotSelected() }
    node(WriteReviewScreenTags.RATING_LABEL)
        .assertTextEquals(context.getString(R.string.review_rating_none))
  }

  // The comment

  @Test
  fun typing_changesTheComment() {
    val comments = mutableListOf<String>()
    setContent(loaded, onCommentChange = { comments += it })

    node(WriteReviewScreenTags.COMMENT_FIELD).performTextInput("Great drill")

    assertEquals(listOf("Great drill"), comments)
  }

  @Test
  fun theCounter_countsTheTrimmedComment() {
    setContent(loaded.copy(comment = "  " + "a".repeat(126) + "\n "))

    node(WriteReviewScreenTags.COMMENT_COUNTER)
        .assertTextEquals(
            context.getString(R.string.review_comment_counter, 126, ReviewRules.MAX_COMMENT_LENGTH)
        )
  }

  @Test
  fun aCommentOverTheLimit_saysSo_andCannotBeSent() {
    setContent(loaded.copy(rating = 4, comment = "a".repeat(ReviewRules.MAX_COMMENT_LENGTH + 1)))

    node(WriteReviewScreenTags.COMMENT_COUNTER)
        .assertTextEquals(
            context.getString(R.string.review_comment_counter, 501, ReviewRules.MAX_COMMENT_LENGTH)
        )
    node(WriteReviewScreenTags.COMMENT_TOO_LONG)
        .assertTextEquals(
            context.resources.getQuantityString(
                R.plurals.review_comment_too_long,
                ReviewRules.MAX_COMMENT_LENGTH,
                ReviewRules.MAX_COMMENT_LENGTH,
            )
        )
    node(WriteReviewScreenTags.SEND_BUTTON).assertIsNotEnabled()
  }

  @Test
  fun aCommentAtTheLimit_canBeSent() {
    setContent(loaded.copy(rating = 4, comment = "a".repeat(ReviewRules.MAX_COMMENT_LENGTH)))

    node(WriteReviewScreenTags.COMMENT_TOO_LONG).assertDoesNotExist()
    node(WriteReviewScreenTags.SEND_BUTTON).assertIsEnabled()
  }

  // Send

  @Test
  fun withoutARating_sendIsDisabled() {
    setContent(loaded.copy(comment = "Great drill"))

    node(WriteReviewScreenTags.SEND_BUTTON)
        .assertTextEquals(context.getString(R.string.review_send))
        .assertIsNotEnabled()
  }

  @Test
  fun withARating_sendSendsOnce() {
    var sends = 0
    setContent(loaded.copy(rating = 4), onSend = { sends++ })

    node(WriteReviewScreenTags.SEND_BUTTON).assertIsEnabled().performClick()

    assertEquals(1, sends)
  }

  @Test
  fun theFooter_saysWhenTheReviewIsShown_andThatItIsFinal() {
    setContent(loaded)

    node(WriteReviewScreenTags.VISIBILITY)
        .assertTextEquals(context.getString(R.string.review_visibility))
    node(WriteReviewScreenTags.ONCE_PER_BOOKING)
        .assertTextEquals(context.getString(R.string.review_once_per_booking))
  }

  // Sending, a failed send, and sent

  @Test
  fun whileSending_theButtonSpins_andTheInputsAreDisabled() {
    setContent(loaded.copy(rating = 4, comment = "Great drill", isSending = true))

    node(WriteReviewScreenTags.SEND_BUTTON)
        .assertTextEquals(context.getString(R.string.review_sending))
        .assertIsNotEnabled()
    node(WriteReviewScreenTags.SENDING_INDICATOR).assertExists()
    (1..5).forEach { star(it).assertIsNotEnabled() }
    node(WriteReviewScreenTags.COMMENT_FIELD).assertIsNotEnabled()
  }

  @Test
  fun aLoadError_withTheBookingShown_isNotShownAsAFailedSend() {
    setContent(loaded.copy(rating = 4, loadError = AppError.NETWORK))

    node(WriteReviewScreenTags.SEND_ERROR).assertDoesNotExist()
    node(WriteReviewScreenTags.SEND_BUTTON)
        .assertTextEquals(context.getString(R.string.review_send))
  }

  @Test
  fun aFailedSend_saysSo_keepsTheComment_andTryAgainSendsAgain() {
    var sends = 0
    setContent(
        loaded.copy(rating = 4, comment = "Great drill", sendError = AppError.NETWORK),
        onSend = { sends++ },
    )

    node(WriteReviewScreenTags.SEND_ERROR)
        .assertTextEquals(
            context.getString(R.string.review_send_error, context.getString(R.string.error_network))
        )
    node(WriteReviewScreenTags.COMMENT_FIELD).assertTextContains("Great drill")
    star(4).assertIsSelected()
    node(WriteReviewScreenTags.SEND_BUTTON)
        .assertTextEquals(context.getString(R.string.review_try_again))
        .performClick()
    assertEquals(1, sends)
  }

  @Test
  fun aRefusedSend_saysWhy_insteadOfAskingToTryAgain() {
    setContent(loaded.copy(rating = 4, sendError = AppError.PERMISSION_DENIED))

    node(WriteReviewScreenTags.SEND_ERROR)
        .assertTextEquals(
            context.getString(
                R.string.review_send_error,
                context.getString(R.string.error_permission_denied),
            )
        )
  }

  @Test
  fun onceSent_showsTheConfirmation_withoutAButton_andTheStarsAreLocked() {
    setContent(loaded.copy(rating = 4, comment = "Great drill", isSent = true))

    node(WriteReviewScreenTags.SENT_CARD)
        .assert(hasAnyDescendant(hasText(context.getString(R.string.review_sent_title))))
        .assert(hasAnyDescendant(hasText(context.getString(R.string.review_sent_message))))
    node(WriteReviewScreenTags.SEND_BUTTON).assertDoesNotExist()
    node(WriteReviewScreenTags.VISIBILITY).assertDoesNotExist()
    node(WriteReviewScreenTags.ONCE_PER_BOOKING)
        .assertTextEquals(context.getString(R.string.review_sent_once_per_booking))
    node(WriteReviewScreenTags.COMMENT_FIELD).assertTextContains("Great drill")
    (1..5).forEach { star(it).assertIsNotEnabled() }
  }

  @Test
  fun onceSent_withoutAName_theSnackbarNamesTheOtherPerson() {
    setContent(loaded.copy(subjectName = null, rating = 4, isSent = true))

    composeTestRule
        .onAllNodesWithText(context.getString(R.string.review_sent_snackbar_unnamed))
        .assertCountEquals(1)
  }

  // Through the real ViewModel

  private val renter = User(uid = "renter", email = "renter@epfl.ch", username = "Rita")
  private val lender = User(uid = "lender", email = "lender@epfl.ch", username = "Leo")

  @Test
  fun sendingAReview_submitsItOnce_andAnnouncesItOnce_alsoAfterARotation() {
    val reviews = FakeReviewRepository()
    val bookings = FakeBookingRepository().apply { renterBookings = listOf(booking) }
    val auth: AuthRepository = mock { onBlocking { getCurrentUser() } doReturn renter }
    val drill =
        ItemListing(
            category = ListingCategory.ITEM_TOOLS,
            price = 8.0,
            title = "Bosch drill set",
            description = "With bits",
            refundValue = 120.0,
            maxRentalDays = 3,
            listingId = "drill",
            ownerUid = "lender",
        )
    val viewModel =
        WriteReviewViewModel(
            bookingId = booking.id,
            reviewRepository = reviews,
            bookingRepository = bookings,
            authRepository = auth,
            profileRepository = FakeProfileRepository(mapOf(lender.uid to lender)),
            listingRepository = FakeListingRepository(allListings = listOf(drill)),
        )
    val restoration = StateRestorationTester(composeTestRule)
    restoration.setContent { WriteReviewScreen(viewModel = viewModel, onBack = {}) }
    val announcement = context.getString(R.string.review_sent_snackbar, "Leo")

    star(5).performClick()
    node(WriteReviewScreenTags.COMMENT_FIELD).performTextInput("Great drill")
    node(WriteReviewScreenTags.SEND_BUTTON).performClick()
    composeTestRule.waitForIdle()

    assertEquals(
        listOf(FakeReviewRepository.Submitted(booking, 5, "Great drill")),
        reviews.submitted,
    )
    composeTestRule.onAllNodesWithText(announcement).assertCountEquals(1)
    node(WriteReviewScreenTags.SENT_CARD).assertExists()

    restoration.emulateSavedInstanceStateRestore()

    node(WriteReviewScreenTags.SENT_CARD).assertExists()
    composeTestRule.onAllNodesWithText(announcement).assertCountEquals(0)
  }

  @Test
  fun asTheLender_saysRateRenter_thenRatesTheRenterByName() {
    val profiles =
        FakeProfileRepository(mapOf(renter.uid to renter)).apply { gate = CompletableDeferred() }
    val viewModel =
        WriteReviewViewModel(
            bookingId = booking.id,
            reviewRepository = FakeReviewRepository(),
            bookingRepository = FakeBookingRepository().apply { lenderBookings = listOf(booking) },
            authRepository = mock { onBlocking { getCurrentUser() } doReturn lender },
            profileRepository = profiles,
            listingRepository = FakeListingRepository(),
        )
    composeTestRule.setContent { WriteReviewScreen(viewModel = viewModel, onBack = {}) }

    node(WriteReviewScreenTags.TITLE)
        .assertTextEquals(context.getString(R.string.review_rate_renter))
    node(WriteReviewScreenTags.ROLE)
        .assertTextEquals(context.getString(R.string.review_rate_renter))

    profiles.gate?.complete(Unit)
    composeTestRule.waitForIdle()

    node(WriteReviewScreenTags.TITLE)
        .assertTextEquals(context.getString(R.string.review_title, "Rita"))
  }

  // Previews

  @Test
  fun emptyPreview_ratesJamesByName() {
    composeTestRule.setContent { WriteReviewEmptyPreview() }

    node(WriteReviewScreenTags.TITLE)
        .assertTextEquals(context.getString(R.string.review_title, "James Richard"))
  }

  @Test
  fun filledPreview_enablesSendReview() {
    composeTestRule.setContent { WriteReviewFilledPreview() }

    node(WriteReviewScreenTags.SEND_BUTTON).assertIsEnabled()
  }

  @Test
  fun tooLongPreview_disablesSendReview() {
    composeTestRule.setContent { WriteReviewTooLongPreview() }

    node(WriteReviewScreenTags.COMMENT_TOO_LONG).assertExists()
    node(WriteReviewScreenTags.SEND_BUTTON).assertIsNotEnabled()
  }

  @Test
  fun sendingPreview_showsTheSpinner() {
    composeTestRule.setContent { WriteReviewSendingPreview() }

    node(WriteReviewScreenTags.SENDING_INDICATOR).assertExists()
  }

  @Test
  fun errorPreview_showsTheSendError() {
    composeTestRule.setContent { WriteReviewErrorPreview() }

    node(WriteReviewScreenTags.SEND_ERROR).assertExists()
  }

  @Test
  fun sentPreview_showsTheSentCard_andNoButton() {
    composeTestRule.setContent { WriteReviewSentPreview() }

    node(WriteReviewScreenTags.SENT_CARD).assertExists()
    node(WriteReviewScreenTags.SEND_BUTTON).assertDoesNotExist()
  }

  @Test
  fun lenderPreview_saysRateRenter() {
    composeTestRule.setContent { WriteReviewLenderPreview() }

    node(WriteReviewScreenTags.TITLE)
        .assertTextEquals(context.getString(R.string.review_rate_renter))
  }

  // TalkBack

  @Test
  fun eachStar_isReadAsItsValueOutOfFive_asAChoiceInOneGroup() {
    setContent(loaded)

    for (value in ReviewRules.MIN_RATING..ReviewRules.MAX_RATING) {
      star(value)
          .assertContentDescriptionEquals(
              context.resources.getQuantityString(
                  R.plurals.review_star,
                  ReviewRules.MAX_RATING,
                  value,
                  ReviewRules.MAX_RATING,
              )
          )
          .assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.RadioButton))
          .assert(hasParent(SemanticsMatcher.keyIsDefined(SemanticsProperties.SelectableGroup)))
    }
  }

  @Test
  fun eachStar_isA48dpTouchTarget() {
    setContent(loaded)

    for (value in ReviewRules.MIN_RATING..ReviewRules.MAX_RATING) {
      star(value).assertTouchWidthIsEqualTo(48.dp).assertTouchHeightIsEqualTo(48.dp)
    }
  }

  @Test
  fun theSendButton_isAtLeast48dpHigh() {
    setContent(loaded.copy(rating = 4))

    node(WriteReviewScreenTags.SEND_BUTTON).assertHeightIsAtLeast(48.dp)
  }
}
