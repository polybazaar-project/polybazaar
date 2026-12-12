// Co-authored-by: Claude Code (Claude Opus 5.5)
package com.android.polybazaar.review.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsPropertyKey
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import com.android.polybazaar.R
import com.android.polybazaar.auth.ui.AuthBackButton
import com.android.polybazaar.profile.ui.ProfileAvatar
import com.android.polybazaar.review.model.ReviewRole
import com.android.polybazaar.review.model.ReviewRules
import com.android.polybazaar.review.viewmodel.ReviewRow
import com.android.polybazaar.review.viewmodel.ReviewsUiState
import com.android.polybazaar.review.viewmodel.ReviewsViewModel
import com.android.polybazaar.ui.theme.appAverage
import com.android.polybazaar.ui.theme.appBody
import com.android.polybazaar.ui.theme.appCaption
import com.android.polybazaar.ui.theme.appHeading
import com.android.polybazaar.ui.theme.appIntro
import com.android.polybazaar.ui.theme.appNote
import com.android.polybazaar.ui.theme.appRegular
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale
import kotlin.math.roundToInt

object ReviewsScreenTags {
  const val SCREEN = "reviews_screen"
  const val BACK_BUTTON = "reviews_back_button"
  const val SUBJECT_NAME = "reviews_subject_name"
  const val ROLE_LENDER = "reviews_role_lender"
  const val ROLE_RENTER = "reviews_role_renter"
  const val AVERAGE = "reviews_average"
  const val AVERAGE_COUNT = "reviews_average_count"
  const val CHIP_ALL = "reviews_chip_all"
  const val LOADING_INDICATOR = "reviews_loading_indicator"
  const val ERROR_MESSAGE = "reviews_error_message"
  const val RETRY_BUTTON = "reviews_retry_button"
  const val ROLE_EMPTY = "reviews_role_empty"
  const val NO_MATCH = "reviews_no_match"
  const val LIST = "reviews_list"
  // Inside each row; tests find them under the row's tag, with the unmerged tree.
  const val ROW_AUTHOR = "reviews_row_author"
  const val ROW_STARS = "reviews_row_stars"
  const val ROW_DATE = "reviews_row_date"
  const val ROW_COMMENT = "reviews_row_comment"

  /** Tag of the chip keeping only the reviews with [grade] stars. */
  fun chip(grade: Int) = "reviews_chip_$grade"

  /** Tag of the row of the review [authorUid] wrote for the booking [bookingId]. */
  fun row(bookingId: String, authorUid: String) = "reviews_row_${bookingId}_$authorUid"
}

/** What the screen shows under the switch, decided by [reviewsBody]. */
internal enum class ReviewsBody {
  LOADING,
  ERROR,
  ROLE_EMPTY,
  LIST,
}

/** Picks the body for [state], from the flags [ReviewsUiState] already derives. */
internal fun reviewsBody(state: ReviewsUiState): ReviewsBody =
    when {
      state.isLoading -> ReviewsBody.LOADING
      state.error != null -> ReviewsBody.ERROR
      state.isRoleEmpty -> ReviewsBody.ROLE_EMPTY
      else -> ReviewsBody.LIST
    }

/** Side margin of the page, as in the Figma Reviews frames. */
private val PageMargin = 18.dp

/** Minimum touch target of the switch, the chips and the retry button. */
private val MinTouchTarget = 48.dp

/** Size of the stars under the big average, and in a review row. */
private val AverageStarSize = 24.dp
private val RowStarSize = 14.dp

/** Diameter of the author's photo in a review row. */
private val RowAvatarSize = 40.dp

/**
 * The reviews about the user [uid]: loads them into [viewModel], starting on [initialRole], and
 * shows them. Loading again with the same [uid] and [initialRole] does nothing, so returning to the
 * screen or rotating it keeps the role and grade picked.
 *
 * @param onBack called when the user taps the back button.
 */
@Composable
fun ReviewsScreen(
    viewModel: ReviewsViewModel,
    uid: String,
    initialRole: ReviewRole,
    onBack: () -> Unit,
) {
  LaunchedEffect(uid, initialRole) { viewModel.load(uid, initialRole) }
  val uiState by viewModel.uiState.collectAsState()
  ReviewsContent(
      uiState = uiState,
      onBack = onBack,
      onSelectRole = viewModel::selectRole,
      onSelectGrade = viewModel::selectGrade,
      onRetry = viewModel::retry,
  )
}

/**
 * The Reviews screen for [uiState]: the header with the reviewed user's name, the lender/renter
 * switch, then the average, the grade chips and one row per review, or the loading, error or empty
 * state. Rows can't be tapped.
 *
 * @param onBack called when the user taps the back button.
 * @param onSelectRole called with the role the user picks in the switch.
 * @param onSelectGrade called with the grade of the chip the user taps, null for All.
 * @param onRetry called when the user taps "Try again" after an error.
 */
@Composable
fun ReviewsContent(
    uiState: ReviewsUiState,
    onBack: () -> Unit,
    onSelectRole: (ReviewRole) -> Unit,
    onSelectGrade: (Int?) -> Unit,
    onRetry: () -> Unit,
) {
  Column(
      modifier =
          Modifier.fillMaxSize()
              .background(MaterialTheme.colorScheme.background)
              .safeDrawingPadding()
              .testTag(ReviewsScreenTags.SCREEN)
  ) {
    ReviewsHeader(subjectName = uiState.subjectName, onBack = onBack)
    RoleSwitch(selectedRole = uiState.selectedRole, onSelectRole = onSelectRole)
    Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
      when (reviewsBody(uiState)) {
        ReviewsBody.LOADING -> LoadingIndicator()
        ReviewsBody.ERROR -> ErrorMessage(onRetry = onRetry)
        ReviewsBody.ROLE_EMPTY ->
            StatusMessage(
                text = stringResource(roleEmptyText(uiState.selectedRole)),
                tag = ReviewsScreenTags.ROLE_EMPTY,
            )
        ReviewsBody.LIST -> ReviewList(uiState = uiState, onSelectGrade = onSelectGrade)
      }
    }
  }
}

private fun roleEmptyText(role: ReviewRole): Int =
    when (role) {
      ReviewRole.LENDER -> R.string.reviews_empty_lender
      ReviewRole.RENTER -> R.string.reviews_empty_renter
    }

/** The back button, then "Reviews" with the reviewed user's name under it once known. */
@Composable
private fun ReviewsHeader(subjectName: String?, onBack: () -> Unit) {
  Row(
      modifier = Modifier.fillMaxWidth().padding(horizontal = PageMargin, vertical = 12.dp),
      horizontalArrangement = Arrangement.spacedBy(12.dp),
      verticalAlignment = Alignment.CenterVertically,
  ) {
    AuthBackButton(onClick = onBack, modifier = Modifier.testTag(ReviewsScreenTags.BACK_BUTTON))
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
      Text(
          text = stringResource(R.string.reviews_title),
          color = MaterialTheme.colorScheme.onSurface,
          style = LocalTextStyle.current.merge(MaterialTheme.typography.appHeading),
          fontWeight = FontWeight.Bold,
      )
      subjectName?.let {
        Text(
            text = it,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = LocalTextStyle.current.merge(MaterialTheme.typography.appNote),
            modifier = Modifier.testTag(ReviewsScreenTags.SUBJECT_NAME),
        )
      }
    }
  }
}

/** The two-option switch between the reviews as a lender and as a renter. */
@Composable
private fun RoleSwitch(selectedRole: ReviewRole, onSelectRole: (ReviewRole) -> Unit) {
  val shape = RoundedCornerShape(50)
  Row(
      modifier =
          Modifier.fillMaxWidth()
              .padding(horizontal = PageMargin, vertical = 8.dp)
              .clip(shape)
              .background(MaterialTheme.colorScheme.surface)
              .border(1.dp, MaterialTheme.colorScheme.outline, shape)
              .selectableGroup()
  ) {
    RoleOption(
        text = stringResource(R.string.reviews_as_lender),
        selected = selectedRole == ReviewRole.LENDER,
        onClick = { onSelectRole(ReviewRole.LENDER) },
        tag = ReviewsScreenTags.ROLE_LENDER,
    )
    RoleOption(
        text = stringResource(R.string.reviews_as_renter),
        selected = selectedRole == ReviewRole.RENTER,
        onClick = { onSelectRole(ReviewRole.RENTER) },
        tag = ReviewsScreenTags.ROLE_RENTER,
    )
  }
}

/** One half of [RoleSwitch], filled while [selected]. */
@Composable
private fun RowScope.RoleOption(
    text: String,
    selected: Boolean,
    onClick: () -> Unit,
    tag: String,
) {
  Box(
      modifier =
          Modifier.weight(1f)
              .heightIn(min = MinTouchTarget)
              .clip(RoundedCornerShape(50))
              .background(
                  if (selected) MaterialTheme.colorScheme.secondaryContainer
                  else MaterialTheme.colorScheme.surface
              )
              .selectable(selected = selected, role = Role.Tab, onClick = onClick)
              .testTag(tag),
      contentAlignment = Alignment.Center,
  ) {
    Text(
        text = text,
        color = MaterialTheme.colorScheme.onSurface,
        style = LocalTextStyle.current.merge(MaterialTheme.typography.appIntro),
        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
        textAlign = TextAlign.Center,
        modifier = Modifier.padding(horizontal = 8.dp, vertical = 12.dp),
    )
  }
}

/**
 * The average, the grade chips, then the rows, or "No N-star reviews" when none has the chosen
 * grade. The average is left out while the summary is missing (loading, offline or failed).
 */
@Composable
private fun ReviewList(uiState: ReviewsUiState, onSelectGrade: (Int?) -> Unit) {
  val rating = uiState.rating
  val average = rating?.average?.takeIf { rating.count > 0 }
  LazyColumn(
      modifier = Modifier.fillMaxSize().testTag(ReviewsScreenTags.LIST),
      contentPadding = PaddingValues(bottom = 16.dp),
      verticalArrangement = Arrangement.spacedBy(12.dp),
  ) {
    if (average != null) item { AverageBlock(average = average, count = rating.count) }
    item { GradeChips(selectedGrade = uiState.selectedGrade, onSelectGrade = onSelectGrade) }
    reviewItems(uiState)
  }
}

private fun LazyListScope.reviewItems(uiState: ReviewsUiState) {
  val grade = uiState.selectedGrade
  if (uiState.isNoMatch && grade != null) {
    item {
      StatusMessage(
          text = stringResource(R.string.reviews_no_match, grade),
          tag = ReviewsScreenTags.NO_MATCH,
          modifier = Modifier.fillParentMaxHeight(0.6f),
      )
    }
    return
  }
  items(uiState.reviews, key = { "${it.review.bookingId}_${it.review.authorUid}" }) { row ->
    ReviewRowItem(row = row, photo = row.authorPhotoPath?.let { uiState.photos[it] })
  }
}

/** The big average with one decimal, its stars and "Average of N reviews", centred. */
@Composable
private fun AverageBlock(average: Double, count: Int) {
  val locale = LocalConfiguration.current.locales[0]
  val value = String.format(locale, "%.1f", average)
  val description = stringResource(R.string.reviews_average_description, value)
  Column(
      modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
      horizontalAlignment = Alignment.CenterHorizontally,
      verticalArrangement = Arrangement.spacedBy(4.dp),
  ) {
    Text(
        text = value,
        color = MaterialTheme.colorScheme.onSurface,
        style = LocalTextStyle.current.merge(MaterialTheme.typography.appAverage),
        fontWeight = FontWeight.Bold,
        modifier =
            Modifier.testTag(ReviewsScreenTags.AVERAGE).semantics {
              contentDescription = description
            },
    )
    Stars(
        fills = starFills(averageStars(average).toDouble()),
        size = AverageStarSize,
        description = null,
    )
    Text(
        text = pluralStringResource(R.plurals.reviews_average_count, count, count),
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        style = LocalTextStyle.current.merge(MaterialTheme.typography.appNote),
        modifier = Modifier.testTag(ReviewsScreenTags.AVERAGE_COUNT),
    )
  }
}

/** The chips "All", "5★" … "1★"; scroll sideways when the screen is too narrow for all six. */
@Composable
private fun GradeChips(selectedGrade: Int?, onSelectGrade: (Int?) -> Unit) {
  Row(
      modifier =
          Modifier.fillMaxWidth()
              .horizontalScroll(rememberScrollState())
              .padding(horizontal = PageMargin)
              .selectableGroup(),
      horizontalArrangement = Arrangement.spacedBy(8.dp),
  ) {
    GradeChip(
        text = stringResource(R.string.reviews_filter_all),
        description = null,
        selected = selectedGrade == null,
        onClick = { onSelectGrade(null) },
        tag = ReviewsScreenTags.CHIP_ALL,
    )
    for (grade in ReviewRules.MAX_RATING downTo ReviewRules.MIN_RATING) {
      GradeChip(
          text = stringResource(R.string.reviews_filter_grade, grade),
          description =
              pluralStringResource(R.plurals.reviews_filter_grade_description, grade, grade),
          selected = selectedGrade == grade,
          onClick = { onSelectGrade(grade) },
          tag = ReviewsScreenTags.chip(grade),
      )
    }
  }
}

/** One grade chip, outlined in the accent while [selected]; TalkBack reads [description] if set. */
@Composable
private fun GradeChip(
    text: String,
    description: String?,
    selected: Boolean,
    onClick: () -> Unit,
    tag: String,
) {
  val shape = RoundedCornerShape(50)
  Box(
      modifier =
          Modifier.heightIn(min = MinTouchTarget)
              .widthIn(min = 56.dp)
              .clip(shape)
              .background(
                  if (selected) MaterialTheme.colorScheme.secondaryContainer
                  else MaterialTheme.colorScheme.surface
              )
              .border(
                  1.dp,
                  if (selected) MaterialTheme.colorScheme.primary
                  else MaterialTheme.colorScheme.outline,
                  shape,
              )
              .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
              .testTag(tag)
              .then(
                  if (description != null) Modifier.semantics { contentDescription = description }
                  else Modifier
              ),
      contentAlignment = Alignment.Center,
  ) {
    Text(
        text = text,
        color = MaterialTheme.colorScheme.onSurface,
        style = LocalTextStyle.current.merge(MaterialTheme.typography.appBody),
        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
        modifier = Modifier.padding(horizontal = 16.dp),
    )
  }
}

/**
 * One review: the author's photo and name (or "PolyBazaar user"), the stars and the date, then the
 * comment in full when there is one. TalkBack reads the row as one item.
 */
@Composable
private fun ReviewRowItem(row: ReviewRow, photo: ByteArray?) {
  val review = row.review
  val shape = RoundedCornerShape(14.dp)
  Column(
      modifier =
          Modifier.fillMaxWidth()
              .padding(horizontal = PageMargin)
              .background(MaterialTheme.colorScheme.surface, shape)
              .border(1.dp, MaterialTheme.colorScheme.outline, shape)
              .padding(12.dp)
              .semantics(mergeDescendants = true) {}
              .testTag(ReviewsScreenTags.row(review.bookingId, review.authorUid)),
      verticalArrangement = Arrangement.spacedBy(10.dp),
  ) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
      ProfileAvatar(savedPhoto = photo, size = RowAvatarSize, showBadge = false)
      Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        AuthorName(name = row.authorName)
        Row(verticalAlignment = Alignment.CenterVertically) {
          Stars(
              fills = starFills(review.rating.toDouble()),
              size = RowStarSize,
              description =
                  pluralStringResource(
                      R.plurals.review_star,
                      review.rating,
                      review.rating,
                      ReviewRules.MAX_RATING,
                  ),
              modifier = Modifier.weight(1f).testTag(ReviewsScreenTags.ROW_STARS),
          )
          Text(
              text = formatReviewDate(review.createdAt, LocalConfiguration.current.locales[0]),
              color = MaterialTheme.colorScheme.onSurfaceVariant,
              style = LocalTextStyle.current.merge(MaterialTheme.typography.appCaption),
              modifier = Modifier.testTag(ReviewsScreenTags.ROW_DATE),
          )
        }
      }
    }
    // No comment, no node: the row ends under the stars, without an empty line.
    review.comment
        .takeIf { it.isNotBlank() }
        ?.let { comment ->
          Text(
              text = comment,
              color = MaterialTheme.colorScheme.onSurface,
              style = LocalTextStyle.current.merge(MaterialTheme.typography.appBody),
              lineHeight = 1.4.em,
              modifier = Modifier.testTag(ReviewsScreenTags.ROW_COMMENT),
          )
        }
  }
}

/** The author's name, or "PolyBazaar user" in the secondary colour while it is unknown. */
@Composable
private fun AuthorName(name: String?) {
  Text(
      text = name ?: stringResource(R.string.reviews_unknown_author),
      color =
          if (name != null) MaterialTheme.colorScheme.onSurface
          else MaterialTheme.colorScheme.onSurfaceVariant,
      style = LocalTextStyle.current.merge(MaterialTheme.typography.appRegular),
      fontWeight = FontWeight.SemiBold,
      modifier = Modifier.testTag(ReviewsScreenTags.ROW_AUTHOR),
  )
}

/**
 * Five stars, each filled by its value in [fills] (0 to 1, from the start edge) in the accent over
 * the outline colour. TalkBack reads [description] for the whole group, or nothing when it is null;
 * the fills are also set as [StarFillsKey] for tests.
 */
@Composable
private fun Stars(
    fills: List<Float>,
    size: Dp,
    description: String?,
    modifier: Modifier = Modifier,
) {
  Row(
      modifier =
          modifier.clearAndSetSemantics {
            description?.let { contentDescription = it }
            this[StarFillsKey] = fills
          },
      horizontalArrangement = Arrangement.spacedBy(2.dp),
  ) {
    fills.forEach { fill -> StarIcon(fill = fill, size = size) }
  }
}

/**
 * One star of [size]: the outline-coloured star, with the accent star on top clipped to [fill] of
 * its width from the start edge (the right in RTL). A full star draws only the accent one, an empty
 * star only the outline one.
 */
@Composable
private fun StarIcon(fill: Float, size: Dp) {
  Box(modifier = Modifier.size(size)) {
    if (fill < 1f) {
      Icon(
          painter = painterResource(R.drawable.ic_star),
          contentDescription = null,
          tint = MaterialTheme.colorScheme.outline,
          modifier = Modifier.size(size),
      )
    }
    if (fill > 0f) {
      Icon(
          painter = painterResource(R.drawable.ic_star),
          contentDescription = null,
          tint = MaterialTheme.colorScheme.primary,
          modifier =
              Modifier.size(size).drawWithContent {
                val width = this.size.width * fill
                val left =
                    if (layoutDirection == LayoutDirection.Rtl) this.size.width - width else 0f
                clipRect(left = left, right = left + width) { this@drawWithContent.drawContent() }
              },
      )
    }
  }
}

/**
 * The fill of each of the [ReviewRules.MAX_RATING] stars for [value]: star `i` (from 0) gets
 * `value - i` clamped to 0..1, so 4.6 gives 1, 1, 1, 1, 0.6 and a whole rating gives only 1s and
 * 0s. Out-of-range values are clamped and NaN gives all 0s.
 */
internal fun starFills(value: Double): List<Float> =
    List(ReviewRules.MAX_RATING) { index ->
      if (value.isNaN()) 0f else (value - index).coerceIn(0.0, 1.0).toFloat()
    }

/** Test-only semantics: the fills [Stars] draws, start to end. TalkBack doesn't read it. */
internal val StarFillsKey = SemanticsPropertyKey<List<Float>>("StarFills")

/** The whole stars filled under [average]: the nearest whole number, so 4.6 fills five. */
internal fun averageStars(average: Double): Int = average.roundToInt()

/** [instant] as a medium date in the device's time zone, "3 Dec 2026" in English (UK). */
internal fun formatReviewDate(instant: Instant, locale: Locale): String =
    DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM)
        .withLocale(locale)
        .format(instant.atZone(ZoneId.systemDefault()))

@Composable
private fun LoadingIndicator() {
  Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
    CircularProgressIndicator(
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.testTag(ReviewsScreenTags.LOADING_INDICATOR),
    )
  }
}

/** The generic error line and "Try again", centred; the error's cause isn't shown. */
@Composable
private fun ErrorMessage(onRetry: () -> Unit) {
  Column(
      modifier = Modifier.fillMaxSize().padding(horizontal = PageMargin),
      horizontalAlignment = Alignment.CenterHorizontally,
      verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterVertically),
  ) {
    Text(
        text = stringResource(R.string.reviews_error),
        color = MaterialTheme.colorScheme.error,
        style = LocalTextStyle.current.merge(MaterialTheme.typography.appBody),
        textAlign = TextAlign.Center,
        modifier = Modifier.testTag(ReviewsScreenTags.ERROR_MESSAGE),
    )
    TextButton(
        onClick = onRetry,
        modifier = Modifier.heightIn(min = MinTouchTarget).testTag(ReviewsScreenTags.RETRY_BUTTON),
    ) {
      Text(
          text = stringResource(R.string.reviews_retry),
          color = MaterialTheme.colorScheme.primary,
          style = LocalTextStyle.current.merge(MaterialTheme.typography.appBody),
          fontWeight = FontWeight.SemiBold,
      )
    }
  }
}

/** A centred line in the secondary colour: "No ratings yet as a …" or "No N-star reviews". */
@Composable
private fun StatusMessage(text: String, tag: String, modifier: Modifier = Modifier) {
  Box(
      modifier = modifier.fillMaxWidth().padding(horizontal = PageMargin),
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
