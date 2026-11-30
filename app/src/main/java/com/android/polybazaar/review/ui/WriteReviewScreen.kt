// Co-authored-by: Claude Code (Claude Opus 5.5)
package com.android.polybazaar.review.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.android.polybazaar.R
import com.android.polybazaar.auth.ui.AuthBackButton
import com.android.polybazaar.auth.ui.AuthColors
import com.android.polybazaar.booking.model.Booking
import com.android.polybazaar.booking.model.BookingStatus
import com.android.polybazaar.booking.model.formatRuns
import com.android.polybazaar.booking.model.groupIntoRuns
import com.android.polybazaar.error.ui.message
import com.android.polybazaar.photo.rememberPhoto
import com.android.polybazaar.review.viewmodel.WriteReviewUiState
import com.android.polybazaar.review.viewmodel.WriteReviewViewModel
import java.time.LocalDate

object WriteReviewScreenTags {
  const val SCREEN = "write_review_screen"
  const val BACK_BUTTON = "write_review_back_button"
  const val TITLE = "write_review_title"
  const val SUBJECT_PHOTO = "write_review_subject_photo"
  const val SUBJECT_NAME = "write_review_subject_name"
  const val ROLE = "write_review_role"
  const val LISTING_TITLE = "write_review_listing_title"
  const val DAYS = "write_review_days"
  const val LOADING_INDICATOR = "write_review_loading_indicator"
  const val LOAD_ERROR = "write_review_load_error"
  const val RETRY_BUTTON = "write_review_retry_button"
  const val NOT_REVIEWABLE = "write_review_not_reviewable"
  const val ALREADY_REVIEWED = "write_review_already_reviewed"
}

/**
 * The screen where one party of a completed booking rates and reviews the other (#38, #39).
 *
 * @param reviewingLender whether the party reviewed is the lender (the renter reviews), or the
 *   renter (the lender reviews). Only changes the labels: [viewModel] always reviews the other
 *   party.
 * @param onBack leaves the screen.
 */
@Composable
fun WriteReviewScreen(
    viewModel: WriteReviewViewModel,
    reviewingLender: Boolean,
    onBack: () -> Unit,
) {
  val state by viewModel.uiState.collectAsState()
  WriteReviewContent(
      state = state,
      reviewingLender = reviewingLender,
      onBack = onBack,
      onRetry = viewModel::load,
  )
}

/** Side margin of the page, as in the Figma frames. */
private val PageMargin = 18.dp

/**
 * The review screen for [state]: a spinner or an error with Retry until the booking is loaded, a
 * message when it can't or no longer needs to be reviewed, otherwise the person and booking
 * reviewed.
 */
@Composable
fun WriteReviewContent(
    state: WriteReviewUiState,
    reviewingLender: Boolean,
    onBack: () -> Unit = {},
    onRetry: () -> Unit = {},
) {
  Column(
      modifier =
          Modifier.fillMaxSize()
              .background(AuthColors.Background)
              .safeDrawingPadding()
              .testTag(WriteReviewScreenTags.SCREEN)
  ) {
    Header(state.subjectName, reviewingLender, onBack)
    val error = state.error
    when {
      state.booking == null && error != null -> LoadError(text = error.message(), onRetry = onRetry)
      state.booking == null -> LoadingIndicator()
      state.isNotReviewable ->
          CenteredMessage(
              text = stringResource(R.string.review_not_reviewable),
              tag = WriteReviewScreenTags.NOT_REVIEWABLE,
          )
      // My own review just sent also counts as reviewed: it keeps showing as sent.
      state.alreadyReviewed && !state.isSent ->
          CenteredMessage(
              text = stringResource(R.string.review_already_reviewed),
              tag = WriteReviewScreenTags.ALREADY_REVIEWED,
          )
      else -> ReviewForm(state, state.booking, reviewingLender)
    }
  }
}

/** "Rate lender" or "Rate renter", as [reviewingLender] says. */
@Composable
private fun roleText(reviewingLender: Boolean): String =
    stringResource(
        if (reviewingLender) R.string.review_rate_lender else R.string.review_rate_renter
    )

/** The back arrow and "Rate James", or "Rate lender" while the name is unknown. */
@Composable
private fun Header(subjectName: String?, reviewingLender: Boolean, onBack: () -> Unit) {
  Row(
      modifier = Modifier.fillMaxWidth().height(70.dp).padding(horizontal = PageMargin),
      horizontalArrangement = Arrangement.spacedBy(12.dp),
      verticalAlignment = Alignment.CenterVertically,
  ) {
    AuthBackButton(
        onClick = onBack,
        modifier = Modifier.testTag(WriteReviewScreenTags.BACK_BUTTON),
    )
    Text(
        text =
            subjectName?.let { stringResource(R.string.review_title, it) }
                ?: roleText(reviewingLender),
        color = AuthColors.TextPrimary,
        fontSize = 22.sp,
        lineHeight = 31.sp,
        fontWeight = FontWeight.Bold,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.weight(1f).testTag(WriteReviewScreenTags.TITLE),
    )
  }
}

/** The form to review [booking]. */
@Composable
private fun ReviewForm(state: WriteReviewUiState, booking: Booking, reviewingLender: Boolean) {
  Column(
      modifier =
          Modifier.fillMaxSize()
              .verticalScroll(rememberScrollState())
              .padding(start = PageMargin, end = PageMargin, top = 10.dp, bottom = 12.dp),
      verticalArrangement = Arrangement.spacedBy(20.dp),
  ) {
    BookingCard(state, booking, reviewingLender)
  }
}

/**
 * Who is reviewed and for which booking. The photo and the thumbnail have fixed sizes, so the card
 * keeps its height while the name and title arrive, or if they never do.
 */
@Composable
private fun BookingCard(state: WriteReviewUiState, booking: Booking, reviewingLender: Boolean) {
  val shape = RoundedCornerShape(20.dp)
  Column(
      modifier =
          Modifier.fillMaxWidth()
              .background(AuthColors.CardBackground, shape)
              .border(1.dp, AuthColors.Outline, shape)
              .padding(14.dp),
      verticalArrangement = Arrangement.spacedBy(14.dp),
  ) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
      val photo = rememberPhoto(state.subjectPhoto)
      // Decorative: the name is next to it.
      Image(
          painter =
              photo?.let { BitmapPainter(it) } ?: painterResource(R.drawable.default_profile_photo),
          contentDescription = null,
          contentScale = ContentScale.Crop,
          modifier =
              Modifier.size(48.dp).clip(CircleShape).testTag(WriteReviewScreenTags.SUBJECT_PHOTO),
      )
      Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        state.subjectName?.let {
          Text(
              text = it,
              color = AuthColors.TextPrimary,
              fontSize = 16.sp,
              lineHeight = 22.sp,
              fontWeight = FontWeight.Bold,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
              modifier = Modifier.testTag(WriteReviewScreenTags.SUBJECT_NAME),
          )
        }
        SecondaryLine(
            text = roleText(reviewingLender),
            tag = WriteReviewScreenTags.ROLE,
            fontWeight = FontWeight.Medium,
        )
      }
    }
    Row(
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
      // A placeholder: the listing's photo is not loaded on this screen.
      Box(
          modifier =
              Modifier.size(40.dp)
                  .background(AuthColors.AccentContainer, RoundedCornerShape(10.dp)),
          contentAlignment = Alignment.Center,
      ) {
        Icon(
            painter = painterResource(R.drawable.ic_image),
            contentDescription = null,
            tint = AuthColors.TextSecondary,
            modifier = Modifier.size(20.dp),
        )
      }
      Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        state.listingTitle?.let {
          Text(
              text = it,
              color = AuthColors.TextPrimary,
              fontSize = 14.sp,
              lineHeight = 20.sp,
              fontWeight = FontWeight.SemiBold,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
              modifier = Modifier.testTag(WriteReviewScreenTags.LISTING_TITLE),
          )
        }
        SecondaryLine(
            text =
                stringResource(
                    R.string.review_booking_days,
                    formatRuns(groupIntoRuns(booking.days)),
                ),
            tag = WriteReviewScreenTags.DAYS,
        )
      }
    }
  }
}

/** A 12sp grey line of text. */
@Composable
private fun SecondaryLine(
    text: String,
    tag: String,
    fontWeight: FontWeight = FontWeight.Normal,
) {
  Text(
      text = text,
      color = AuthColors.TextSecondary,
      fontSize = 12.sp,
      lineHeight = 17.sp,
      fontWeight = fontWeight,
      modifier = Modifier.testTag(tag),
  )
}

@Composable
private fun LoadingIndicator() {
  Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
    CircularProgressIndicator(
        color = AuthColors.Accent,
        modifier = Modifier.size(32.dp).testTag(WriteReviewScreenTags.LOADING_INDICATOR),
    )
  }
}

/** Why the booking could not be loaded, with Retry under it. */
@Composable
private fun LoadError(text: String, onRetry: () -> Unit) {
  Column(
      modifier = Modifier.fillMaxSize().padding(horizontal = PageMargin),
      verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterVertically),
      horizontalAlignment = Alignment.CenterHorizontally,
  ) {
    Text(
        text = text,
        color = AuthColors.Danger,
        fontSize = 14.sp,
        textAlign = TextAlign.Center,
        modifier = Modifier.testTag(WriteReviewScreenTags.LOAD_ERROR),
    )
    TextButton(onClick = onRetry, modifier = Modifier.testTag(WriteReviewScreenTags.RETRY_BUTTON)) {
      Text(
          text = stringResource(R.string.review_retry),
          color = AuthColors.Accent,
          fontWeight = FontWeight.Bold,
      )
    }
  }
}

/** A message in the middle of the screen, in place of the form. */
@Composable
private fun CenteredMessage(text: String, tag: String) {
  Box(
      modifier = Modifier.fillMaxSize().padding(horizontal = PageMargin),
      contentAlignment = Alignment.Center,
  ) {
    Text(
        text = text,
        color = AuthColors.TextSecondary,
        fontSize = 14.sp,
        textAlign = TextAlign.Center,
        modifier = Modifier.testTag(tag),
    )
  }
}

/** A completed booking of a drill on 28 Nov, for the IDE previews. */
private val PreviewBooking =
    Booking(
        listingId = "listing",
        renterUid = "renter",
        lenderUid = "lender",
        days = setOf(LocalDate.of(2026, 11, 28)),
        status = BookingStatus.CONFIRMED,
        id = "booking",
        lenderReturnConfirmed = true,
    )

/** The loaded booking, nothing chosen yet. */
@Preview(showBackground = true, widthDp = 412, heightDp = 917)
@Composable
private fun WriteReviewEmptyPreview() {
  WriteReviewContent(
      state =
          WriteReviewUiState(
              booking = PreviewBooking,
              subjectName = "James Richard",
              listingTitle = "Bosch drill set",
          ),
      reviewingLender = true,
  )
}
