// Co-authored-by: Claude Code (Claude Opus 5.5)
package com.android.polybazaar.review.ui

import android.content.Context
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.MutableDoubleState
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertContentDescriptionEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.LayoutDirection
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.android.polybazaar.R
import com.android.polybazaar.auth.model.User
import com.android.polybazaar.error.model.AppError
import com.android.polybazaar.profile.model.FakeProfileRepository
import com.android.polybazaar.profile.ui.ProfileComponentTags
import com.android.polybazaar.profile.ui.redPhoto
import com.android.polybazaar.review.model.FakeReviewRepository
import com.android.polybazaar.review.model.FakeTrustSummaryRepository
import com.android.polybazaar.review.model.Review
import com.android.polybazaar.review.model.ReviewRole
import com.android.polybazaar.review.model.ReviewRules
import com.android.polybazaar.review.model.RoleRating
import com.android.polybazaar.review.model.TrustSummary
import com.android.polybazaar.review.viewmodel.ReviewRow
import com.android.polybazaar.review.viewmodel.ReviewsUiState
import com.android.polybazaar.review.viewmodel.ReviewsViewModel
import com.android.polybazaar.review.viewmodel.RoleReviews
import java.time.LocalDateTime
import java.time.ZoneId
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.GraphicsMode

@RunWith(AndroidJUnit4::class)
class ReviewsScreenTest {

  @get:Rule val composeTestRule = createComposeRule()

  private val context: Context = ApplicationProvider.getApplicationContext()

  private val subject = User(uid = "subject", email = "", username = "Sara")
  private val alice =
      User(uid = "alice", email = "", username = "Alice", photoPath = "photos/alice")
  private val bob = User(uid = "bob", email = "", username = "Bob", photoPath = "photos/bob")

  /** A review about [subject] in [role], written at noon on 1 December 2026 plus [day] days. */
  private fun review(
      id: String,
      rating: Int,
      day: Long = 0,
      comment: String = "",
      author: String = alice.uid,
      role: ReviewRole = ReviewRole.LENDER,
  ) =
      Review(
          bookingId = id,
          authorUid = author,
          subjectUid = subject.uid,
          rating = rating,
          comment = comment,
          createdAt =
              LocalDateTime.of(2026, 12, 1, 12, 0)
                  .plusDays(day)
                  .atZone(ZoneId.systemDefault())
                  .toInstant(),
          subjectRole = role,
      )

  private val newest =
      ReviewRow(
          review(
              "new",
              rating = 5,
              day = 2,
              comment = "Great drill, as described.",
              author = "bob",
          ),
          authorName = "Bob",
          authorPhotoPath = "photos/bob",
      )
  private val oldest =
      ReviewRow(
          review("old", rating = 4, day = 0, comment = "Fine.", author = "alice"),
          authorName = "Alice",
          authorPhotoPath = "photos/alice",
      )

  /** A state whose lender list loaded with [rows], and the renter list with [renterRows]. */
  private fun loaded(
      rows: List<ReviewRow> = listOf(newest, oldest),
      renterRows: List<ReviewRow> = emptyList(),
      selectedRole: ReviewRole = ReviewRole.LENDER,
      selectedGrade: Int? = null,
      summary: TrustSummary? =
          TrustSummary(
              asLender = RoleRating(count = 12, average = 4.6),
              asRenter = RoleRating(count = 0, average = null),
          ),
      photos: Map<String, ByteArray> = emptyMap(),
  ) =
      ReviewsUiState(
          subjectName = subject.username,
          selectedRole = selectedRole,
          selectedGrade = selectedGrade,
          roleReviews =
              mapOf(
                  ReviewRole.LENDER to RoleReviews.Loaded(rows),
                  ReviewRole.RENTER to RoleReviews.Loaded(renterRows),
              ),
          summary = summary,
          photos = photos,
      )

  private fun setContent(
      uiState: ReviewsUiState,
      onBack: () -> Unit = {},
      onSelectRole: (ReviewRole) -> Unit = {},
      onSelectGrade: (Int?) -> Unit = {},
      onRetry: () -> Unit = {},
  ) {
    composeTestRule.setContent {
      ReviewsContent(
          uiState = uiState,
          onBack = onBack,
          onSelectRole = onSelectRole,
          onSelectGrade = onSelectGrade,
          onRetry = onRetry,
      )
    }
  }

  private fun node(tag: String) = composeTestRule.onNodeWithTag(tag, useUnmergedTree = true)

  private fun rowTag(row: ReviewRow) =
      ReviewsScreenTags.row(row.review.bookingId, row.review.authorUid)

  /** The node tagged [tag] inside the row of [row]. */
  private fun inRow(row: ReviewRow, tag: String): SemanticsNodeInteraction =
      composeTestRule.onNode(
          hasTestTag(tag) and hasAnyAncestor(hasTestTag(rowTag(row))),
          useUnmergedTree = true,
      )

  private fun gradeChips() = (5 downTo 1).map { ReviewsScreenTags.chip(it) }

  private fun string(id: Int, vararg args: Any) = context.getString(id, *args)

  private fun plural(id: Int, count: Int, vararg args: Any) =
      context.resources.getQuantityString(id, count, *args)

  // The list.

  @Test
  fun list_showsTheRowsNewestFirst() {
    setContent(loaded())

    val newTop = node(rowTag(newest)).getUnclippedBoundsInRoot().top
    val oldTop = node(rowTag(oldest)).getUnclippedBoundsInRoot().top
    assertTrue("the newest row is above the oldest", newTop < oldTop)
  }

  @Test
  fun list_showsEachRowsAuthorStarsDateAndComment() {
    setContent(loaded())

    inRow(newest, ReviewsScreenTags.ROW_AUTHOR).assertTextEquals("Bob")
    inRow(newest, ReviewsScreenTags.ROW_STARS)
        .assertContentDescriptionEquals(plural(R.plurals.review_star, 5, 5, 5))
    inRow(newest, ReviewsScreenTags.ROW_DATE)
        .assertTextEquals(formatReviewDate(newest.review.createdAt, Locale.getDefault()))
    inRow(newest, ReviewsScreenTags.ROW_COMMENT).assertTextEquals("Great drill, as described.")
    inRow(oldest, ReviewsScreenTags.ROW_AUTHOR).assertTextEquals("Alice")
    inRow(oldest, ReviewsScreenTags.ROW_STARS)
        .assertContentDescriptionEquals(plural(R.plurals.review_star, 4, 4, 5))
    inRow(oldest, ReviewsScreenTags.ROW_COMMENT).assertTextEquals("Fine.")
  }

  @Test
  fun formatReviewDate_inEnglishUk_isTheMediumDate() {
    val instant = LocalDateTime.of(2026, 12, 3, 12, 0).atZone(ZoneId.systemDefault()).toInstant()

    assertEquals("3 Dec 2026", formatReviewDate(instant, Locale.UK))
  }

  @Test
  fun starFills_fillsTheLastStarPartly() {
    val cases =
        mapOf(
            4.6 to listOf(1f, 1f, 1f, 1f, 0.6f),
            4.4 to listOf(1f, 1f, 1f, 1f, 0.4f),
            1.0 to listOf(1f, 0f, 0f, 0f, 0f),
        )
    cases.forEach { (average, expected) ->
      val fills = starFills(average)
      assertEquals(expected.size, fills.size)
      expected.zip(fills).forEach { (want, got) -> assertEquals(want, got, 0.001f) }
    }
  }

  @Test
  fun starFills_wholeValue_fillsOnlyWholeStars() {
    assertEquals(listOf(1f, 1f, 1f, 1f, 0f), starFills(4.0))
    assertEquals(listOf(1f, 1f, 1f, 1f, 1f), starFills(5.0))
    assertEquals(listOf(0f, 0f, 0f, 0f, 0f), starFills(0.0))
  }

  @Test
  fun starFills_quarterValue_fillsTheMiddleStarByAQuarter() {
    assertFills(listOf(1f, 1f, 0.25f, 0f, 0f), starFills(2.25))
  }

  @Test
  fun starFills_outOfRangeOrNaN_isClamped() {
    assertEquals(listOf(0f, 0f, 0f, 0f, 0f), starFills(-1.0))
    assertEquals(listOf(1f, 1f, 1f, 1f, 1f), starFills(7.0))
    assertEquals(listOf(0f, 0f, 0f, 0f, 0f), starFills(Double.NaN))
  }

  @Test
  fun starFills_anyValue_returnsOneFillPerStar() {
    listOf(-3.0, 0.0, 2.5, 5.0, 7.0, Double.NaN, Double.POSITIVE_INFINITY).forEach {
      assertEquals("fills for $it", ReviewRules.MAX_RATING, starFills(it).size)
    }
  }

  @Test
  fun rowStars_wholeRating_haveWholeFills() {
    val three = ReviewRow(review("three", rating = 3), "Alice", null)
    setContent(loaded(rows = listOf(three)))

    val fills = inRow(three, ReviewsScreenTags.ROW_STARS).fetchSemanticsNode().config[StarFillsKey]
    assertEquals(listOf(1f, 1f, 1f, 0f, 0f), fills)
  }

  @Test
  fun reviewWithoutComment_hasNoCommentNode() {
    val noComment = ReviewRow(review("bare", rating = 3, comment = ""), "Alice", null)
    val blankComment =
        ReviewRow(review("blank", rating = 3, day = 1, comment = "   "), "Alice", null)
    setContent(loaded(rows = listOf(blankComment, noComment)))

    inRow(noComment, ReviewsScreenTags.ROW_STARS).assertIsDisplayed()
    inRow(noComment, ReviewsScreenTags.ROW_COMMENT).assertDoesNotExist()
    inRow(blankComment, ReviewsScreenTags.ROW_COMMENT).assertDoesNotExist()
  }

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE) // The legacy graphics measure text on one line.
  fun reviewWithLongComment_showsItWhole() {
    val comment = "Very careful lender, everything was clean and on time. ".repeat(9).trim()
    assertTrue(comment.length > 490)
    val long = ReviewRow(review("long", rating = 5, comment = comment), "Alice", null)
    setContent(loaded(rows = listOf(long)))

    val commentNode = inRow(long, ReviewsScreenTags.ROW_COMMENT)
    commentNode.assertTextEquals(comment)
    val layouts = mutableListOf<TextLayoutResult>()
    commentNode
        .fetchSemanticsNode()
        .config[SemanticsActions.GetTextLayoutResult]
        .action
        ?.invoke(layouts)
    assertFalse("the comment is cut", layouts.single().hasVisualOverflow)
    assertTrue("the comment wraps", layouts.single().lineCount > 1)
  }

  @Test
  fun missingAuthorName_showsPolyBazaarUser() {
    val unknown = ReviewRow(review("anon", rating = 4), authorName = null, authorPhotoPath = null)
    setContent(loaded(rows = listOf(unknown)))

    inRow(unknown, ReviewsScreenTags.ROW_AUTHOR)
        .assertTextEquals(string(R.string.reviews_unknown_author))
  }

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE) // Decoding and drawing the photo need real bitmaps.
  fun authorPhoto_showsWhenDownloaded_andTheDefaultOtherwise() {
    // Bob's photo is downloaded, Alice's isn't yet.
    setContent(loaded(photos = mapOf("photos/bob" to redPhoto())))

    // The photo is decoded on Dispatchers.IO, which the test clock does not wait for.
    composeTestRule.waitUntil(5_000) { avatarIsRed(newest) }
    assertFalse("Alice's avatar is the default", avatarIsRed(oldest))
  }

  private fun avatarIsRed(row: ReviewRow): Boolean {
    val image = inRow(row, ProfileComponentTags.AVATAR).captureToImage()
    return image.toPixelMap()[image.width / 2, image.height / 2] == Color.Red
  }

  // The header.

  @Test
  fun header_showsTheSubjectsNameAndTheAverage() {
    setContent(loaded())

    node(ReviewsScreenTags.SUBJECT_NAME).assertTextEquals("Sara")
    node(ReviewsScreenTags.AVERAGE).assertTextEquals("4.6")
    node(ReviewsScreenTags.AVERAGE)
        .assertContentDescriptionEquals(string(R.string.reviews_average_description, "4.6"))
    node(ReviewsScreenTags.AVERAGE_COUNT)
        .assertTextEquals(plural(R.plurals.reviews_average_count, 12, 12))
  }

  @Test
  fun header_withoutSummary_hidesTheAverage() {
    setContent(loaded(summary = null))

    node(ReviewsScreenTags.AVERAGE).assertDoesNotExist()
    node(ReviewsScreenTags.AVERAGE_STARS).assertDoesNotExist()
    node(ReviewsScreenTags.AVERAGE_COUNT).assertDoesNotExist()
    node(rowTag(newest)).assertIsDisplayed()
  }

  @Test
  fun header_withACountOfZero_hidesTheAverage() {
    setContent(
        loaded(
            summary = TrustSummary(asLender = RoleRating(0, null), asRenter = RoleRating(0, null))
        )
    )

    node(ReviewsScreenTags.AVERAGE).assertDoesNotExist()
    node(ReviewsScreenTags.AVERAGE_STARS).assertDoesNotExist()
    node(ReviewsScreenTags.AVERAGE_COUNT).assertDoesNotExist()
  }

  // The average stars.

  /** Shows the lender list with a summary averaging [average], in [direction]. */
  private fun showAverage(
      average: MutableDoubleState,
      direction: LayoutDirection = LayoutDirection.Ltr,
  ) {
    composeTestRule.setContent {
      CompositionLocalProvider(LocalLayoutDirection provides direction) {
        ReviewsContent(
            uiState =
                loaded(
                    summary =
                        TrustSummary(
                            asLender = RoleRating(count = 12, average = average.doubleValue),
                            asRenter = RoleRating(count = 0, average = null),
                        )
                ),
            onBack = {},
            onSelectRole = {},
            onSelectGrade = {},
            onRetry = {},
        )
      }
    }
  }

  private fun averageFills() =
      node(ReviewsScreenTags.AVERAGE_STARS).fetchSemanticsNode().config[StarFillsKey]

  private fun assertFills(expected: List<Float>, actual: List<Float>) {
    assertEquals(expected.size, actual.size)
    expected.zip(actual).forEach { (want, got) -> assertEquals(want, got, 0.001f) }
  }

  @Test
  fun averageStars_at4Point6_fillFourStarsAndMostOfTheFifth() {
    showAverage(mutableDoubleStateOf(4.6))

    assertFills(listOf(1f, 1f, 1f, 1f, 0.6f), averageFills())
    node(ReviewsScreenTags.AVERAGE).assertTextEquals("4.6")
  }

  @Test
  fun averageStars_between4Point5And5_leaveTheFifthStarPartlyEmpty() {
    val average = mutableDoubleStateOf(4.5)
    showAverage(average)
    assertEquals(0.5f, averageFills().last(), 0.001f)

    average.doubleValue = 4.99
    composeTestRule.waitForIdle()
    assertTrue("4.99 doesn't fill the fifth star", averageFills().last() < 1f)
  }

  @Test
  fun averageStars_wholeAverage_leaveTheFifthStarEmpty() {
    showAverage(mutableDoubleStateOf(4.0))

    assertEquals(listOf(1f, 1f, 1f, 1f, 0f), averageFills())
  }

  @Test
  fun averageStars_averageChangesWhileOpen_followTheNewAverage() {
    val average = mutableDoubleStateOf(4.6)
    showAverage(average)

    average.doubleValue = 3.2
    composeTestRule.waitForIdle()

    assertFills(listOf(1f, 1f, 1f, 0.2f, 0f), averageFills())
    node(ReviewsScreenTags.AVERAGE).assertTextEquals("3.2")
  }

  @Test
  fun averageStars_haveNoContentDescription() {
    showAverage(mutableDoubleStateOf(4.6))

    node(ReviewsScreenTags.AVERAGE_STARS)
        .assert(SemanticsMatcher.keyNotDefined(SemanticsProperties.ContentDescription))
  }

  @Test
  fun averageStars_inRtl_carryTheSameFills() {
    showAverage(mutableDoubleStateOf(4.6), LayoutDirection.Rtl)

    node(ReviewsScreenTags.AVERAGE_STARS).assertIsDisplayed()
    assertFills(listOf(1f, 1f, 1f, 1f, 0.6f), averageFills())
  }

  @Test
  fun backButton_callsOnBack() {
    var backs = 0
    setContent(loaded(), onBack = { backs++ })

    node(ReviewsScreenTags.BACK_BUTTON).performClick()

    assertEquals(1, backs)
  }

  // The switch.

  @Test
  fun roleSwitch_tappingRenter_selectsTheRenterRole() {
    val picked = mutableListOf<ReviewRole>()
    setContent(loaded(), onSelectRole = { picked += it })

    node(ReviewsScreenTags.ROLE_LENDER).assertIsSelected()
    node(ReviewsScreenTags.ROLE_RENTER).assertIsNotSelected()
    node(ReviewsScreenTags.ROLE_RENTER).performClick()

    assertEquals(listOf(ReviewRole.RENTER), picked)
  }

  @Test
  fun roleSwitch_onRenter_marksTheRenterOption() {
    val renterRow = ReviewRow(review("r", rating = 4, role = ReviewRole.RENTER), "Bob", null)
    setContent(loaded(renterRows = listOf(renterRow), selectedRole = ReviewRole.RENTER))

    node(ReviewsScreenTags.ROLE_RENTER).assertIsSelected()
    node(ReviewsScreenTags.ROLE_LENDER).assertIsNotSelected()
    node(rowTag(renterRow)).assertIsDisplayed()
    node(rowTag(newest)).assertDoesNotExist()
  }

  // The filter.

  @Test
  fun gradeChips_eachTapSelectsItsGrade() {
    val picked = mutableListOf<Int?>()
    setContent(loaded(), onSelectGrade = { picked += it })

    node(ReviewsScreenTags.CHIP_ALL).performClick()
    gradeChips().forEach { node(it).performClick() }

    assertEquals(listOf(null, 5, 4, 3, 2, 1), picked)
  }

  @Test
  fun gradeChips_markTheSelectedGrade() {
    setContent(loaded(rows = listOf(oldest), selectedGrade = 4))

    node(ReviewsScreenTags.chip(4)).assertIsSelected()
    node(ReviewsScreenTags.CHIP_ALL).assertIsNotSelected()
    (gradeChips() - ReviewsScreenTags.chip(4)).forEach { node(it).assertIsNotSelected() }
  }

  @Test
  fun gradeChips_withNoGrade_markAll() {
    setContent(loaded())

    node(ReviewsScreenTags.CHIP_ALL).assertIsSelected()
    gradeChips().forEach { node(it).assertIsNotSelected() }
  }

  @Test
  fun gradeChip_readsTheNumberOfStars() {
    setContent(loaded())

    node(ReviewsScreenTags.chip(1))
        .assertContentDescriptionEquals(plural(R.plurals.reviews_filter_grade_description, 1, 1))
    node(ReviewsScreenTags.chip(5))
        .assertContentDescriptionEquals(plural(R.plurals.reviews_filter_grade_description, 5, 5))
  }

  // The other states.

  @Test
  fun roleEmpty_saysSoWithoutChips() {
    setContent(loaded(selectedRole = ReviewRole.RENTER))

    node(ReviewsScreenTags.ROLE_EMPTY).assertTextEquals(string(R.string.reviews_empty_renter))
    node(ReviewsScreenTags.CHIP_ALL).assertDoesNotExist()
    gradeChips().forEach { node(it).assertDoesNotExist() }
    node(ReviewsScreenTags.ROLE_RENTER).assertIsDisplayed()
  }

  @Test
  fun roleEmpty_asALender_saysSoForTheLenderRole() {
    setContent(loaded(rows = emptyList(), renterRows = listOf(oldest)))

    node(ReviewsScreenTags.ROLE_EMPTY).assertTextEquals(string(R.string.reviews_empty_lender))
    node(ReviewsScreenTags.CHIP_ALL).assertDoesNotExist()
  }

  @Test
  fun noMatch_saysSoAndKeepsTheChips() {
    setContent(loaded(selectedGrade = 1))

    node(ReviewsScreenTags.NO_MATCH).assertTextEquals(string(R.string.reviews_no_match, 1))
    node(ReviewsScreenTags.CHIP_ALL).assertIsDisplayed()
    node(ReviewsScreenTags.chip(1)).assertIsSelected()
    node(rowTag(newest)).assertDoesNotExist()
    node(rowTag(oldest)).assertDoesNotExist()
  }

  @Test
  fun loading_showsTheSpinnerAndTheSwitch() {
    setContent(ReviewsUiState(subjectName = subject.username))

    node(ReviewsScreenTags.LOADING_INDICATOR).assertIsDisplayed()
    node(ReviewsScreenTags.ROLE_LENDER).assertIsDisplayed()
    node(ReviewsScreenTags.ROLE_RENTER).assertIsDisplayed()
    node(ReviewsScreenTags.LIST).assertDoesNotExist()
    node(ReviewsScreenTags.CHIP_ALL).assertDoesNotExist()
  }

  @Test
  fun error_showsTheMessageAndRetryWithoutChips() {
    var retries = 0
    setContent(
        ReviewsUiState(
            roleReviews =
                mapOf(
                    ReviewRole.LENDER to RoleReviews.Failed(AppError.NETWORK),
                    ReviewRole.RENTER to RoleReviews.Loading,
                )
        ),
        onRetry = { retries++ },
    )

    node(ReviewsScreenTags.ERROR_MESSAGE).assertTextEquals(string(R.string.reviews_error))
    node(ReviewsScreenTags.CHIP_ALL).assertDoesNotExist()
    node(ReviewsScreenTags.LIST).assertDoesNotExist()
    node(ReviewsScreenTags.RETRY_BUTTON).performClick()

    assertEquals(1, retries)
  }

  // Through the ViewModel.

  private val reviews = FakeReviewRepository()
  private val summaries = FakeTrustSummaryRepository()
  private val profiles =
      FakeProfileRepository(mapOf(subject.uid to subject, alice.uid to alice, bob.uid to bob))

  /** Two lender reviews (5 and 3 stars) and one renter review (4 stars) about [subject]. */
  private fun showWithViewModel(initialRole: ReviewRole) {
    reviews.visibleReviews.value =
        listOf(
            review("l-5", rating = 5, day = 2, author = bob.uid),
            review("l-3", rating = 3, day = 1),
            review("r-4", rating = 4, day = 1, author = bob.uid, role = ReviewRole.RENTER),
        )
    summaries.summaryOf(subject.uid).value =
        TrustSummary(asLender = RoleRating(2, 4.0), asRenter = RoleRating(1, 4.0))
    val viewModel = ReviewsViewModel(reviews, summaries, profiles)
    composeTestRule.setContent {
      ReviewsScreen(
          viewModel = viewModel,
          uid = subject.uid,
          initialRole = initialRole,
          onBack = {},
      )
    }
  }

  private fun row(id: String, author: String) = node(ReviewsScreenTags.row(id, author))

  @Test
  fun viewModel_openedOnRenter_showsTheRenterReviews() {
    showWithViewModel(ReviewRole.RENTER)

    node(ReviewsScreenTags.ROLE_RENTER).assertIsSelected()
    row("r-4", bob.uid).assertIsDisplayed()
    row("l-5", bob.uid).assertDoesNotExist()
    node(ReviewsScreenTags.SUBJECT_NAME).assertTextEquals("Sara")
  }

  @Test
  fun viewModel_switchingRoleAndFiltering_changesTheRows() {
    showWithViewModel(ReviewRole.RENTER)

    node(ReviewsScreenTags.ROLE_LENDER).performClick()
    row("l-5", bob.uid).assertIsDisplayed()
    row("l-3", alice.uid).assertIsDisplayed()
    row("r-4", bob.uid).assertDoesNotExist()

    node(ReviewsScreenTags.chip(3)).performClick()
    row("l-3", alice.uid).assertIsDisplayed()
    row("l-5", bob.uid).assertDoesNotExist()

    node(ReviewsScreenTags.chip(2)).performClick()
    node(ReviewsScreenTags.NO_MATCH).assertTextEquals(string(R.string.reviews_no_match, 2))
  }

  @Test
  fun viewModel_aReviewAddedWhileOpen_appearsFirst() {
    showWithViewModel(ReviewRole.LENDER)
    row("l-5", bob.uid).assertIsDisplayed()

    reviews.visibleReviews.value += review("l-new", rating = 4, day = 5, author = alice.uid)
    composeTestRule.waitForIdle()

    val newTop = row("l-new", alice.uid).getUnclippedBoundsInRoot().top
    val previousTop = row("l-5", bob.uid).getUnclippedBoundsInRoot().top
    assertTrue("the new review is first", newTop < previousTop)
  }
}
