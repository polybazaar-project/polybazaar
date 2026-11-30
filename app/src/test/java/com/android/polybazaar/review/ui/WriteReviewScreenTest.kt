// Co-authored-by: Claude Code (Claude Opus 5.5)
package com.android.polybazaar.review.ui

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.android.polybazaar.R
import com.android.polybazaar.booking.model.Booking
import com.android.polybazaar.booking.model.BookingStatus
import com.android.polybazaar.error.model.AppError
import com.android.polybazaar.review.viewmodel.WriteReviewUiState
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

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
      reviewingLender: Boolean = true,
      onBack: () -> Unit = {},
      onRetry: () -> Unit = {},
  ) {
    composeTestRule.setContent {
      WriteReviewContent(
          state = state,
          reviewingLender = reviewingLender,
          onBack = onBack,
          onRetry = onRetry,
      )
    }
  }

  private fun node(tag: String) = composeTestRule.onNodeWithTag(tag)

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
    setContent(WriteReviewUiState(error = AppError.NETWORK), onRetry = { retries++ })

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
}
