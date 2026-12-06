// Co-authored-by: Claude Code (Claude Opus 5.5)
// Co-authored-by: Copilot (Auto)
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.android.polybazaar.R
import com.android.polybazaar.auth.ui.AuthBackButton
import com.android.polybazaar.auth.ui.AuthPrimaryButton
import com.android.polybazaar.booking.model.Booking
import com.android.polybazaar.booking.model.BookingStatus
import com.android.polybazaar.booking.model.formatRuns
import com.android.polybazaar.booking.model.groupIntoRuns
import com.android.polybazaar.error.model.AppError
import com.android.polybazaar.error.ui.message
import com.android.polybazaar.photo.rememberPhoto
import com.android.polybazaar.review.model.ReviewRules
import com.android.polybazaar.review.viewmodel.WriteReviewUiState
import com.android.polybazaar.review.viewmodel.WriteReviewViewModel
import com.android.polybazaar.ui.theme.PolyBazaarTheme
import com.android.polybazaar.ui.theme.appBody
import com.android.polybazaar.ui.theme.appCaption
import com.android.polybazaar.ui.theme.appFine
import com.android.polybazaar.ui.theme.appHeading
import com.android.polybazaar.ui.theme.appIntro
import com.android.polybazaar.ui.theme.appNoteMultiline
import com.android.polybazaar.ui.theme.appRegular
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
  const val RATING_LABEL = "write_review_rating_label"
  const val COMMENT_FIELD = "write_review_comment_field"
  const val COMMENT_COUNTER = "write_review_comment_counter"
  const val COMMENT_TOO_LONG = "write_review_comment_too_long"
  const val VISIBILITY = "write_review_visibility"
  const val ONCE_PER_BOOKING = "write_review_once_per_booking"
  const val SEND_BUTTON = "write_review_send_button"
  const val SENDING_INDICATOR = "write_review_sending_indicator"
  const val SEND_ERROR = "write_review_send_error"
  const val SENT_CARD = "write_review_sent_card"
  const val SENT_SNACKBAR = "write_review_sent_snackbar"

  /** The star giving [value] stars, from [ReviewRules.MIN_RATING] to [ReviewRules.MAX_RATING]. */
  fun star(value: Int): String = "write_review_star_$value"
}

/**
 * The screen where one party of a completed booking rates and reviews the other (#38, #39). It says
 * "Rate lender" or "Rate renter" as [WriteReviewUiState.reviewingLender] says.
 *
 * @param onBack leaves the screen.
 */
@Composable
fun WriteReviewScreen(
    viewModel: WriteReviewViewModel,
    onBack: () -> Unit,
) {
  val state by viewModel.uiState.collectAsState()
  WriteReviewContent(
      state = state,
      onBack = onBack,
      onRetry = viewModel::load,
      onRatingChange = viewModel::setRating,
      onCommentChange = viewModel::setComment,
      onSend = viewModel::send,
  )
}

/** Side margin of the page, as in the Figma frames. */
private val PageMargin = 18.dp

/**
 * The review screen for [state]: a spinner or an error with Retry until the booking is loaded, a
 * message when it can't or no longer needs to be reviewed, otherwise the person and booking
 * reviewed, the stars, the comment and "Send review".
 */
@Composable
fun WriteReviewContent(
    state: WriteReviewUiState,
    onBack: () -> Unit = {},
    onRetry: () -> Unit = {},
    onRatingChange: (Int) -> Unit = {},
    onCommentChange: (String) -> Unit = {},
    onSend: () -> Unit = {},
) {
  val snackbarHostState = remember { SnackbarHostState() }
  SentSnackbar(state.isSent, state.subjectName, snackbarHostState)
  Box(
      modifier =
          Modifier.fillMaxSize()
              .background(MaterialTheme.colorScheme.background)
              .safeDrawingPadding()
              .testTag(WriteReviewScreenTags.SCREEN)
  ) {
    Body(state, onBack, onRetry, onRatingChange, onCommentChange, onSend)
    SnackbarHost(
        hostState = snackbarHostState,
        modifier =
            Modifier.align(Alignment.BottomCenter)
                .padding(horizontal = PageMargin, vertical = 12.dp),
    ) {
      Snackbar(
          snackbarData = it,
          shape = RoundedCornerShape(14.dp),
          containerColor = MaterialTheme.colorScheme.inverseSurface,
          contentColor = MaterialTheme.colorScheme.inverseOnSurface,
          modifier = Modifier.testTag(WriteReviewScreenTags.SENT_SNACKBAR),
      )
    }
  }
}

/**
 * Shows once, when the review turns sent, that the other person sees it later. Not again for the
 * same send when the screen is recreated (rotation); again if a rejected review is sent anew.
 */
@Composable
private fun SentSnackbar(isSent: Boolean, subjectName: String?, hostState: SnackbarHostState) {
  var announced by rememberSaveable { mutableStateOf(false) }
  val message =
      subjectName?.let { stringResource(R.string.review_sent_snackbar, it) }
          ?: stringResource(R.string.review_sent_snackbar_unnamed)
  LaunchedEffect(isSent) {
    if (!isSent) {
      announced = false
    } else if (!announced) {
      announced = true
      hostState.showSnackbar(message)
    }
  }
}

/** The header, then the form or what stands in its place. */
@Composable
private fun Body(
    state: WriteReviewUiState,
    onBack: () -> Unit,
    onRetry: () -> Unit,
    onRatingChange: (Int) -> Unit,
    onCommentChange: (String) -> Unit,
    onSend: () -> Unit,
) {
  Column(modifier = Modifier.fillMaxSize()) {
    Header(state.subjectName, state.reviewingLender, onBack)
    val error = state.loadError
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
      else ->
          ReviewForm(
              state = state,
              booking = state.booking,
              onRatingChange = onRatingChange,
              onCommentChange = onCommentChange,
              onSend = onSend,
          )
    }
  }
}

/** "Rate lender" or "Rate renter", as [reviewingLender] says. */
@Composable
private fun roleText(reviewingLender: Boolean): String =
    stringResource(
        if (reviewingLender) R.string.review_rate_lender else R.string.review_rate_renter
    )

/**
 * The back arrow and "Rate James", or "Rate lender" / "Rate renter" while the name is unknown.
 * While the side is unknown too (loading), only the back arrow: no role word that could turn out
 * wrong.
 */
@Composable
private fun Header(subjectName: String?, reviewingLender: Boolean?, onBack: () -> Unit) {
  Row(
      modifier = Modifier.fillMaxWidth().height(70.dp).padding(horizontal = PageMargin),
      horizontalArrangement = Arrangement.spacedBy(12.dp),
      verticalAlignment = Alignment.CenterVertically,
  ) {
    AuthBackButton(
        onClick = onBack,
        modifier = Modifier.testTag(WriteReviewScreenTags.BACK_BUTTON),
    )
    val title =
        subjectName?.let { stringResource(R.string.review_title, it) }
            ?: reviewingLender?.let { roleText(it) }
    // No Text at all without a title, so TalkBack reads only the back button. The row's fixed
    // height keeps the layout still when the title arrives.
    title?.let {
      Text(
          text = it,
          color = MaterialTheme.colorScheme.onSurface,
          style = LocalTextStyle.current.merge(MaterialTheme.typography.appHeading),
          lineHeight = 31.sp,
          fontWeight = FontWeight.Bold,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
          modifier = Modifier.weight(1f).testTag(WriteReviewScreenTags.TITLE),
      )
    }
  }
}

/**
 * The form to review [booking]. The card, stars and comment scroll; the footer with "Send review"
 * stays at the bottom, above the keyboard while the comment is typed.
 */
@Composable
private fun ReviewForm(
    state: WriteReviewUiState,
    booking: Booking,
    onRatingChange: (Int) -> Unit,
    onCommentChange: (String) -> Unit,
    onSend: () -> Unit,
) {
  Column(modifier = Modifier.fillMaxSize()) {
    Column(
        modifier =
            Modifier.weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(start = PageMargin, end = PageMargin, top = 10.dp, bottom = 12.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
      BookingCard(state, booking)
      RatingSection(
          rating = state.rating,
          isSent = state.isSent,
          enabled = !state.isSending && !state.isSent,
          onRatingChange = onRatingChange,
      )
      CommentSection(state = state, onCommentChange = onCommentChange)
      if (state.isSent) SentCard()
    }
    Footer(state = state, onSend = onSend)
  }
}

/** "Review sent" with a check, once the review is sent. */
@Composable
private fun SentCard() {
  Row(
      modifier =
          Modifier.fillMaxWidth()
              .background(MaterialTheme.colorScheme.primaryContainer, RoundedCornerShape(16.dp))
              .padding(14.dp)
              .testTag(WriteReviewScreenTags.SENT_CARD),
      horizontalArrangement = Arrangement.spacedBy(12.dp),
      verticalAlignment = Alignment.CenterVertically,
  ) {
    Icon(
        painter = painterResource(R.drawable.ic_check_circle),
        contentDescription = null,
        tint = MaterialTheme.colorScheme.primary,
        modifier = Modifier.size(24.dp),
    )
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
      Text(
          text = stringResource(R.string.review_sent_title),
          color = MaterialTheme.colorScheme.onSurface,
          style = LocalTextStyle.current.merge(MaterialTheme.typography.appIntro),
          lineHeight = 21.sp,
          fontWeight = FontWeight.SemiBold,
      )
      Text(
          text = stringResource(R.string.review_sent_message),
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          style = LocalTextStyle.current.merge(MaterialTheme.typography.appCaption),
          lineHeight = 17.sp,
      )
    }
  }
}

/** The word for each number of stars, from 1 to [ReviewRules.MAX_RATING]. */
private val RatingWords =
    listOf(
        R.string.review_rating_poor,
        R.string.review_rating_fair,
        R.string.review_rating_good,
        R.string.review_rating_very_good,
        R.string.review_rating_excellent,
    )

/**
 * "Your rating *", the five stars, and the word for [rating] or "Tap to rate". Once [isSent], the
 * label loses its "*", as nothing is left to fill in.
 */
@Composable
private fun RatingSection(
    rating: Int,
    isSent: Boolean,
    enabled: Boolean,
    onRatingChange: (Int) -> Unit,
) {
  Column(
      modifier = Modifier.fillMaxWidth(),
      verticalArrangement = Arrangement.spacedBy(4.dp),
  ) {
    SectionLabel(
        stringResource(
            if (isSent) R.string.review_rating_label_sent else R.string.review_rating_label
        )
    )
    // One group of choices, so TalkBack reads "4 of 5" and only the chosen star as selected.
    Row(
        modifier = Modifier.fillMaxWidth().selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
    ) {
      for (value in ReviewRules.MIN_RATING..ReviewRules.MAX_RATING) {
        Star(
            value = value,
            filled = value <= rating,
            selected = value == rating,
            enabled = enabled,
            onClick = { onRatingChange(value) },
        )
      }
    }
    val word = RatingWords.getOrNull(rating - 1)
    Text(
        text = stringResource(word ?: R.string.review_rating_none),
        color =
            if (word != null) MaterialTheme.colorScheme.primary
            else MaterialTheme.colorScheme.onSurfaceVariant,
        style = LocalTextStyle.current.merge(MaterialTheme.typography.appBody),
        lineHeight = 20.sp,
        fontWeight = if (word != null) FontWeight.SemiBold else FontWeight.Normal,
        textAlign = TextAlign.Center,
        modifier = Modifier.fillMaxWidth().testTag(WriteReviewScreenTags.RATING_LABEL),
    )
  }
}

/**
 * The star giving [value] stars: a 48dp touch target, filled up to the rating and [selected] only
 * when it is the rating, so TalkBack reads "4 out of 5 stars, selected" for that star alone.
 */
@Composable
private fun Star(
    value: Int,
    filled: Boolean,
    selected: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
) {
  val description =
      pluralStringResource(
          R.plurals.review_star,
          ReviewRules.MAX_RATING,
          value,
          ReviewRules.MAX_RATING,
      )
  Box(
      modifier =
          Modifier.size(48.dp)
              .selectable(
                  selected = selected,
                  enabled = enabled,
                  role = Role.RadioButton,
                  onClick = onClick,
              )
              .semantics { contentDescription = description }
              .testTag(WriteReviewScreenTags.star(value)),
      contentAlignment = Alignment.Center,
  ) {
    Icon(
        painter = painterResource(R.drawable.ic_star),
        contentDescription = null,
        tint = if (filled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
        modifier = Modifier.size(32.dp),
    )
  }
}

/**
 * "Comment (optional)", the multi-line field, the counter under it, and the limit in red when the
 * comment is too long. The field is disabled while sending and read-only once sent.
 */
@Composable
private fun CommentSection(state: WriteReviewUiState, onCommentChange: (String) -> Unit) {
  val label = stringResource(R.string.review_comment_label)
  val shape = RoundedCornerShape(14.dp)
  val textStyle = LocalTextStyle.current.merge(MaterialTheme.typography.appNoteMultiline)
  Column(
      modifier = Modifier.fillMaxWidth(),
      verticalArrangement = Arrangement.spacedBy(6.dp),
  ) {
    SectionLabel(label)
    BasicTextField(
        value = state.comment,
        onValueChange = onCommentChange,
        enabled = !state.isSending,
        readOnly = state.isSent,
        textStyle = textStyle.copy(color = MaterialTheme.colorScheme.onSurface),
        cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
        modifier =
            Modifier.fillMaxWidth()
                // TalkBack reads the label: the text above is not part of the field.
                .semantics { contentDescription = label }
                .testTag(WriteReviewScreenTags.COMMENT_FIELD),
        decorationBox = { innerTextField ->
          Box(
              modifier =
                  Modifier.fillMaxWidth()
                      .heightIn(min = 144.dp)
                      .background(MaterialTheme.colorScheme.surface, shape)
                      .border(1.dp, MaterialTheme.colorScheme.outline, shape)
                      .padding(14.dp)
          ) {
            if (state.comment.isEmpty()) {
              Text(
                  text = stringResource(R.string.review_comment_placeholder),
                  style = textStyle.copy(color = MaterialTheme.colorScheme.onSurfaceVariant),
              )
            }
            innerTextField()
          }
        },
    )
    val color =
        if (state.isCommentTooLong) MaterialTheme.colorScheme.error
        else MaterialTheme.colorScheme.onSurfaceVariant
    Text(
        text =
            stringResource(
                R.string.review_comment_counter,
                state.commentLength,
                ReviewRules.MAX_COMMENT_LENGTH,
            ),
        color = color,
        style = LocalTextStyle.current.merge(MaterialTheme.typography.appFine),
        lineHeight = 15.sp,
        textAlign = TextAlign.End,
        modifier = Modifier.fillMaxWidth().testTag(WriteReviewScreenTags.COMMENT_COUNTER),
    )
    if (state.isCommentTooLong) {
      Text(
          text =
              pluralStringResource(
                  R.plurals.review_comment_too_long,
                  ReviewRules.MAX_COMMENT_LENGTH,
                  ReviewRules.MAX_COMMENT_LENGTH,
              ),
          color = MaterialTheme.colorScheme.error,
          style = LocalTextStyle.current.merge(MaterialTheme.typography.appCaption),
          lineHeight = 17.sp,
          modifier = Modifier.testTag(WriteReviewScreenTags.COMMENT_TOO_LONG),
      )
    }
  }
}

/** A 13sp semi-bold label above a part of the form. */
@Composable
private fun SectionLabel(text: String) {
  Text(
      text = text,
      color = MaterialTheme.colorScheme.onSurface,
      style = LocalTextStyle.current.merge(MaterialTheme.typography.appNoteMultiline),
      lineHeight = 18.sp,
      fontWeight = FontWeight.SemiBold,
  )
}

/**
 * Why sending failed if it did, when the review is shown and that it can't be edited, then "Send
 * review" ("Sending…" while sending, "Try again" after a failure). Once sent, only that it can't be
 * edited.
 */
@Composable
private fun Footer(state: WriteReviewUiState, onSend: () -> Unit) {
  Column(
      modifier =
          Modifier.fillMaxWidth()
              .padding(start = PageMargin, end = PageMargin, top = 12.dp, bottom = 24.dp),
      verticalArrangement = Arrangement.spacedBy(12.dp),
  ) {
    if (state.isSent) {
      SecondaryLine(
          text = stringResource(R.string.review_sent_once_per_booking),
          tag = WriteReviewScreenTags.ONCE_PER_BOOKING,
      )
      return@Column
    }
    val sendError = state.sendError
    val sendFailed = sendError != null
    if (sendError != null) {
      // Why it failed, so a refusal that retrying can't fix doesn't read as "try again".
      Text(
          text = stringResource(R.string.review_send_error, sendError.message()),
          color = MaterialTheme.colorScheme.error,
          style = LocalTextStyle.current.merge(MaterialTheme.typography.appNoteMultiline),
          lineHeight = 18.sp,
          modifier = Modifier.testTag(WriteReviewScreenTags.SEND_ERROR),
      )
    }
    SecondaryLine(
        text = stringResource(R.string.review_visibility),
        tag = WriteReviewScreenTags.VISIBILITY,
    )
    SecondaryLine(
        text = stringResource(R.string.review_once_per_booking),
        tag = WriteReviewScreenTags.ONCE_PER_BOOKING,
    )
    val buttonModifier =
        Modifier.fillMaxWidth().height(52.dp).testTag(WriteReviewScreenTags.SEND_BUTTON)
    if (state.isSending) {
      SendingButton(buttonModifier)
    } else {
      AuthPrimaryButton(
          text =
              stringResource(if (sendFailed) R.string.review_try_again else R.string.review_send),
          onClick = onSend,
          enabled = state.canSend,
          modifier = buttonModifier,
      )
    }
  }
}

/** The disabled "Send review" button while sending: a small spinner and "Sending…". */
@Composable
private fun SendingButton(modifier: Modifier) {
  // The colours of a disabled AuthPrimaryButton, which only takes a text.
  Button(
      onClick = {},
      enabled = false,
      modifier = modifier,
      shape = RoundedCornerShape(20.dp),
      colors =
          ButtonDefaults.buttonColors(
              disabledContainerColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.5f),
              disabledContentColor = MaterialTheme.colorScheme.onPrimary,
          ),
  ) {
    CircularProgressIndicator(
        color = MaterialTheme.colorScheme.onPrimary,
        strokeWidth = 2.dp,
        modifier = Modifier.size(16.dp).testTag(WriteReviewScreenTags.SENDING_INDICATOR),
    )
    Text(
        text = stringResource(R.string.review_sending),
        style = LocalTextStyle.current.merge(MaterialTheme.typography.appBody),
        fontWeight = FontWeight.SemiBold,
        modifier = Modifier.padding(start = 10.dp),
    )
  }
}

/**
 * Who is reviewed and for which booking. The photo and the thumbnail have fixed sizes, so the card
 * keeps its height while the name and title arrive, or if they never do.
 */
@Composable
private fun BookingCard(state: WriteReviewUiState, booking: Booking) {
  val shape = RoundedCornerShape(20.dp)
  Column(
      modifier =
          Modifier.fillMaxWidth()
              .background(MaterialTheme.colorScheme.surface, shape)
              .border(1.dp, MaterialTheme.colorScheme.outline, shape)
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
              color = MaterialTheme.colorScheme.onSurface,
              style = LocalTextStyle.current.merge(MaterialTheme.typography.appRegular),
              lineHeight = 22.sp,
              fontWeight = FontWeight.Bold,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
              modifier = Modifier.testTag(WriteReviewScreenTags.SUBJECT_NAME),
          )
        }
        // The form, and so this card, only shows for a booking the user may review, so one of its
        // parties: the side is known. Without it the line is left out rather than guessed.
        state.reviewingLender?.let {
          SecondaryLine(
              text = roleText(it),
              tag = WriteReviewScreenTags.ROLE,
              fontWeight = FontWeight.Medium,
          )
        }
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
                  .background(
                      MaterialTheme.colorScheme.primaryContainer,
                      RoundedCornerShape(10.dp),
                  ),
          contentAlignment = Alignment.Center,
      ) {
        Icon(
            painter = painterResource(R.drawable.ic_image),
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(20.dp),
        )
      }
      Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        state.listingTitle?.let {
          Text(
              text = it,
              color = MaterialTheme.colorScheme.onSurface,
              style = LocalTextStyle.current.merge(MaterialTheme.typography.appBody),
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
      color = MaterialTheme.colorScheme.onSurfaceVariant,
      style = LocalTextStyle.current.merge(MaterialTheme.typography.appCaption),
      lineHeight = 17.sp,
      fontWeight = fontWeight,
      modifier = Modifier.testTag(tag),
  )
}

@Composable
private fun LoadingIndicator() {
  Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
    CircularProgressIndicator(
        color = MaterialTheme.colorScheme.primary,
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
        color = MaterialTheme.colorScheme.error,
        style = LocalTextStyle.current.merge(MaterialTheme.typography.appBody),
        textAlign = TextAlign.Center,
        modifier = Modifier.testTag(WriteReviewScreenTags.LOAD_ERROR),
    )
    TextButton(onClick = onRetry, modifier = Modifier.testTag(WriteReviewScreenTags.RETRY_BUTTON)) {
      Text(
          text = stringResource(R.string.review_retry),
          color = MaterialTheme.colorScheme.primary,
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
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        style = LocalTextStyle.current.merge(MaterialTheme.typography.appBody),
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
internal fun WriteReviewEmptyPreview() {
  PolyBazaarTheme {
    WriteReviewContent(
        state =
            WriteReviewUiState(
                booking = PreviewBooking,
                reviewingLender = true,
                subjectName = "James Richard",
                listingTitle = "Bosch drill set",
            )
    )
  }
}

/** The comment of the Figma frames, 126 characters long. */
private const val PreviewComment =
    "James was friendly and easy to reach. The drill worked well, and pickup and return were " +
        "smooth. Really good rental experience."

/** The loaded booking, the same with four stars and a comment. */
private val PreviewFilled =
    WriteReviewUiState(
        booking = PreviewBooking,
        reviewingLender = true,
        subjectName = "James Richard",
        listingTitle = "Bosch drill set",
        rating = 4,
        comment = PreviewComment,
    )

/** Four stars and a comment: "Send review" is enabled. */
@Preview(showBackground = true, widthDp = 412, heightDp = 917)
@Composable
internal fun WriteReviewFilledPreview() {
  PolyBazaarTheme { WriteReviewContent(state = PreviewFilled) }
}

/** A comment of 512 characters: the counter and the limit in red, "Send review" disabled. */
@Preview(showBackground = true, widthDp = 412, heightDp = 917)
@Composable
internal fun WriteReviewTooLongPreview() {
  PolyBazaarTheme {
    WriteReviewContent(state = PreviewFilled.copy(comment = PreviewComment.repeat(5).take(512)))
  }
}

/** While sending: the inputs disabled, the button with a spinner. */
@Preview(showBackground = true, widthDp = 412, heightDp = 917)
@Composable
internal fun WriteReviewSendingPreview() {
  PolyBazaarTheme { WriteReviewContent(state = PreviewFilled.copy(isSending = true)) }
}

/** After a failed send: the reason in red and "Try again". */
@Preview(showBackground = true, widthDp = 412, heightDp = 917)
@Composable
internal fun WriteReviewErrorPreview() {
  PolyBazaarTheme { WriteReviewContent(state = PreviewFilled.copy(sendError = AppError.NETWORK)) }
}

/** Once sent: read-only, the confirmation card, no button. */
@Preview(showBackground = true, widthDp = 412, heightDp = 917)
@Composable
internal fun WriteReviewSentPreview() {
  PolyBazaarTheme { WriteReviewContent(state = PreviewFilled.copy(isSent = true)) }
}

/** The lender reviewing the renter, whose name is not loaded yet: "Rate renter". */
@Preview(showBackground = true, widthDp = 412, heightDp = 917)
@Composable
internal fun WriteReviewLenderPreview() {
  PolyBazaarTheme {
    WriteReviewContent(
        state =
            WriteReviewUiState(
                booking = PreviewBooking,
                reviewingLender = false,
                listingTitle = "Bosch drill set",
            )
    )
  }
}
