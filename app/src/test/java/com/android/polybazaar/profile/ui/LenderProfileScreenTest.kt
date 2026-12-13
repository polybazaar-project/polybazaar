// Co-authored-by: Claude Code (Claude Opus 5.5)
package com.android.polybazaar.profile.ui

import android.content.Context
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertContentDescriptionEquals
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertHasNoClickAction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.android.polybazaar.R
import com.android.polybazaar.auth.model.User
import com.android.polybazaar.browse.ui.BrowseScreenTags
import com.android.polybazaar.browse.viewmodel.BrowseListing
import com.android.polybazaar.error.model.AppError
import com.android.polybazaar.listing.model.FakeListingRepository
import com.android.polybazaar.listing.model.ItemListing
import com.android.polybazaar.listing.model.ListingCategory
import com.android.polybazaar.profile.model.FakeProfileRepository
import com.android.polybazaar.profile.viewmodel.LenderProfileUiState
import com.android.polybazaar.profile.viewmodel.LenderProfileViewModel
import com.android.polybazaar.review.model.FakeTrustSummaryRepository
import com.android.polybazaar.review.model.ReviewRole
import com.android.polybazaar.review.model.RoleRating
import com.android.polybazaar.review.model.TrustSummary
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(AndroidJUnit4::class)
class LenderProfileScreenTest {

  @get:Rule val composeTestRule = createComposeRule()

  private val context: Context = ApplicationProvider.getApplicationContext()

  private val lender =
      User(
          uid = "lender-1",
          email = "james.richard@epfl.ch",
          username = "james",
          bio = "Weekend maker",
      )
  private val drill =
      BrowseListing(
          id = "drill",
          title = "Bosch drill set",
          category = ListingCategory.ITEM_TOOLS,
          price = 8.0,
      )

  /** Rated 4.6 as a lender by 5 renters, and 4.8 as a renter by 3 lenders. */
  private val ratedInBothRoles =
      TrustSummary(
          asLender = RoleRating(count = 5, average = 4.6),
          asRenter = RoleRating(count = 3, average = 4.8),
      )

  /**
   * A state where the profile and the listings have answered, and by default the ratings too, with
   * [trustSummary].
   */
  private fun loaded(
      profile: User? = lender,
      listings: List<BrowseListing> = listOf(drill),
      profileError: AppError? = null,
      listingsError: AppError? = null,
      trustSummary: TrustSummary? = TrustSummary.NONE,
      trustSummaryError: AppError? = null,
  ) =
      LenderProfileUiState(
          profile = profile,
          listings = listings,
          profileLoaded = true,
          listingsLoaded = true,
          profileError = profileError,
          listingsError = listingsError,
          trustSummary = trustSummary,
          trustSummaryError = trustSummaryError,
      )

  private fun setContent(
      uiState: LenderProfileUiState,
      onBack: () -> Unit = {},
      onOpenListing: (String) -> Unit = {},
      onOpenReviews: (String, ReviewRole) -> Unit = { _, _ -> },
  ) {
    composeTestRule.setContent {
      LenderProfileContent(
          uiState = uiState,
          onBack = onBack,
          onOpenListing = onOpenListing,
          onOpenReviews = onOpenReviews,
      )
    }
  }

  private fun node(tag: String) = composeTestRule.onNodeWithTag(tag, useUnmergedTree = true)

  /**
   * Checks the TalkBack label of the rating row [tag]: the row hides its own texts behind it, so
   * the label is the only place its value can be read.
   */
  private fun assertRatingRow(tag: String, label: Int, value: String) {
    node(tag)
        .assertContentDescriptionEquals(
            context.getString(R.string.lender_profile_open_reviews, context.getString(label), value)
        )
  }

  private fun assertLenderRating(value: String) =
      assertRatingRow(
          LenderProfileScreenTags.RATING_LENDER,
          R.string.lender_profile_as_lender,
          value,
      )

  private fun assertRenterRating(value: String) =
      assertRatingRow(
          LenderProfileScreenTags.RATING_RENTER,
          R.string.lender_profile_as_renter,
          value,
      )

  private val noRatings: String
    get() = context.getString(R.string.lender_profile_no_ratings)

  private val ratingLoading: String
    get() = context.getString(R.string.lender_profile_rating_loading)

  /** The rating rows, which the tests below tap. */
  private val ratingTags =
      listOf(LenderProfileScreenTags.RATING_LENDER, LenderProfileScreenTags.RATING_RENTER)

  @Test
  fun noRatings_bothRowsSayNoRatingsYet() {
    setContent(loaded(trustSummary = TrustSummary.NONE))

    assertLenderRating(noRatings)
    assertRenterRating(noRatings)
  }

  @Test
  fun ratedInOneRoleOnly_showsItsAverageAndNoRatingsYetForTheOther() {
    setContent(
        loaded(
            trustSummary =
                TrustSummary(
                    asLender = RoleRating(count = 2, average = 4.6),
                    asRenter = RoleRating.NONE,
                )
        )
    )

    assertLenderRating("4.6")
    assertRenterRating(noRatings)
  }

  @Test
  fun ratedInBothRoles_showsBothAverages() {
    setContent(loaded(trustSummary = ratedInBothRoles))

    assertLenderRating("4.6")
    assertRenterRating("4.8")
  }

  @Test
  fun averages_areShownWithOneDecimal() {
    setContent(
        loaded(
            trustSummary =
                TrustSummary(
                    asLender = RoleRating(count = 3, average = 14.0 / 3),
                    asRenter = RoleRating(count = 1, average = 5.0),
                )
        )
    )

    assertLenderRating("4.7")
    assertRenterRating("5.0")
  }

  @Test
  @Config(qualifiers = "+fr")
  fun averages_useTheDecimalSeparatorOfTheScreensLocale() {
    setContent(loaded(trustSummary = ratedInBothRoles))

    assertLenderRating("4,6")
  }

  @Test
  fun anAverageWithoutAnyReview_saysNoRatingsYet() {
    // The functions never write it, but a count of 0 wins over a leftover average.
    setContent(
        loaded(
            trustSummary =
                TrustSummary(
                    asLender = RoleRating(count = 0, average = 4.0),
                    asRenter = RoleRating(count = 2, average = null),
                )
        )
    )

    assertLenderRating(noRatings)
    assertRenterRating(noRatings)
  }

  @Test
  fun tappingEachRow_opensTheReviewsOfTheProfileInThatRole() {
    val opened = mutableListOf<Pair<String, ReviewRole>>()
    setContent(
        loaded(trustSummary = ratedInBothRoles),
        onOpenReviews = { uid, role -> opened += uid to role },
    )

    node(LenderProfileScreenTags.RATING_LENDER).performClick()
    node(LenderProfileScreenTags.RATING_RENTER).performClick()

    assertEquals(listOf(lender.uid to ReviewRole.LENDER, lender.uid to ReviewRole.RENTER), opened)
  }

  @Test
  fun noRatingsYet_isStillTappable() {
    val opened = mutableListOf<Pair<String, ReviewRole>>()
    setContent(
        loaded(trustSummary = TrustSummary.NONE),
        onOpenReviews = { uid, role -> opened += uid to role },
    )

    node(LenderProfileScreenTags.RATING_RENTER).performClick()

    assertEquals(listOf(lender.uid to ReviewRole.RENTER), opened)
  }

  @Test
  fun ratingsLoading_showDashesThatCannotBeTapped() {
    val opened = mutableListOf<Pair<String, ReviewRole>>()
    setContent(
        loaded(trustSummary = null),
        onOpenReviews = { uid, role -> opened += uid to role },
    )

    assertLenderRating(ratingLoading)
    assertRenterRating(ratingLoading)
    ratingTags.forEach {
      node(it).assertIsNotEnabled()
      node(it).performClick()
    }
    assertEquals(emptyList<Pair<String, ReviewRole>>(), opened)
  }

  @Test
  fun averagesArriving_keepTheRowsHeight() {
    var uiState by mutableStateOf(loaded(trustSummary = null))
    composeTestRule.setContent {
      LenderProfileContent(uiState = uiState, onBack = {}, onOpenListing = {})
    }
    val loadingHeight =
        node(LenderProfileScreenTags.RATING_LENDER).getUnclippedBoundsInRoot().height

    uiState = loaded(trustSummary = ratedInBothRoles)
    composeTestRule.waitForIdle()

    assertLenderRating("4.6")
    assertEquals(
        loadingHeight,
        node(LenderProfileScreenTags.RATING_LENDER).getUnclippedBoundsInRoot().height,
    )
    // At least the 48dp touch target.
    assertTrue(loadingHeight >= 48.dp)
  }

  @Test
  fun ratingsFailed_showOneLineInsteadOfTheRows_andKeepTheProfile() {
    setContent(loaded(trustSummary = null, trustSummaryError = AppError.NETWORK))

    node(LenderProfileScreenTags.RATINGS_ERROR)
        .assertTextEquals(context.getString(R.string.lender_profile_ratings_error))
        .assertHasNoClickAction()
    ratingTags.forEach { node(it).assertDoesNotExist() }
    node(LenderProfileScreenTags.NAME).assertTextEquals("james")
    node(LenderProfileScreenTags.listing("drill")).assertExists()
  }

  @Test
  fun ratingRows_showNoReviewCount() {
    setContent(
        loaded(
            trustSummary =
                TrustSummary(
                    asLender = RoleRating(count = 37, average = 4.6),
                    asRenter = RoleRating(count = 21, average = 4.8),
                )
        )
    )

    // The labels hold only the role and the average, so neither count is read out either.
    assertLenderRating("4.6")
    assertRenterRating("4.8")
    listOf("37", "21").forEach {
      composeTestRule
          .onAllNodes(hasText(it, substring = true), useUnmergedTree = true)
          .assertCountEquals(0)
      composeTestRule
          .onAllNodes(hasContentDescription(it, substring = true), useUnmergedTree = true)
          .assertCountEquals(0)
    }
  }

  @Test
  fun ratingRows_areButtonsWithAClickAction() {
    setContent(loaded(trustSummary = ratedInBothRoles))

    ratingTags.forEach {
      node(it)
          .assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button))
          .assertHasClickAction()
          .assertIsEnabled()
    }
  }

  @Test
  fun menu_showsInTheHeader() {
    composeTestRule.setContent {
      LenderProfileContent(
          uiState = loaded(),
          onBack = {},
          onOpenListing = {},
          menu = { Text("menu", Modifier.testTag("menu")) },
      )
    }

    node("menu").assertIsDisplayed()
  }

  @Test
  fun loading_showsOnlyTheIndicator() {
    setContent(LenderProfileUiState(profileLoaded = true))

    node(LenderProfileScreenTags.LOADING_INDICATOR).assertIsDisplayed()
    node(LenderProfileScreenTags.NAME).assertDoesNotExist()
    node(LenderProfileScreenTags.NOT_FOUND).assertDoesNotExist()
  }

  @Test
  fun profileShown_withNameBioAndVerified_butNotTheEmail() {
    setContent(loaded())

    node(LenderProfileScreenTags.NAME).assertTextEquals("james")
    node(LenderProfileScreenTags.BIO).assertTextEquals("Weekend maker")
    node(LenderProfileScreenTags.VERIFIED)
        .assertTextEquals(context.getString(R.string.lender_profile_verified))
    node(ProfileComponentTags.AVATAR).assertIsDisplayed()
    composeTestRule.onNodeWithText(lender.email, substring = true).assertDoesNotExist()
    node(LenderProfileScreenTags.LOADING_INDICATOR).assertDoesNotExist()
  }

  @Test
  fun blankBio_isNotShown() {
    setContent(loaded(profile = lender.copy(bio = " ")))

    node(LenderProfileScreenTags.BIO).assertDoesNotExist()
  }

  @Test
  fun listings_areShownAndOpenTheTappedOne() {
    val opened = mutableListOf<String>()
    val projector = drill.copy(id = "projector", title = "Mini projector")
    setContent(loaded(listings = listOf(drill, projector)), onOpenListing = { opened += it })

    composeTestRule
        .onNodeWithTag(LenderProfileScreenTags.SCREEN)
        .performScrollToNode(hasTestTag(LenderProfileScreenTags.listing("projector")))
    node(LenderProfileScreenTags.listing("projector")).performClick()

    composeTestRule.onNodeWithText("Bosch drill set").assertExists()
    assertEquals(listOf("projector"), opened)
    node(LenderProfileScreenTags.NO_LISTINGS).assertDoesNotExist()
  }

  @Test
  fun noListings_showsTheEmptyText() {
    setContent(loaded(listings = emptyList()))

    node(LenderProfileScreenTags.NO_LISTINGS)
        .assertTextEquals(context.getString(R.string.lender_profile_no_listings))
  }

  @Test
  fun copy_fitsAnyUser_withListings() {
    setContent(loaded())

    // The card must be composed, or the scan below would skip it.
    node(LenderProfileScreenTags.listing("drill")).assertExists()
    assertCopyFitsAnyUser()
  }

  @Test
  fun copy_fitsAnyUser_withoutListings() {
    setContent(loaded(listings = emptyList()))

    assertCopyFitsAnyUser()
    node(LenderProfileScreenTags.NO_LISTINGS).assertTextEquals("No listings yet.")
  }

  /**
   * Literal text, so wording or a TalkBack label that names the person a lender again fails here.
   * The rating rows are left out: "As a lender" names one of the person's two roles, next to "As a
   * renter".
   */
  private fun assertCopyFitsAnyUser() {
    composeTestRule.onNodeWithText("STUDENT").assertIsDisplayed()
    composeTestRule.onNodeWithText("Profile").assertIsDisplayed()
    val ratingRow =
        hasTestTag(LenderProfileScreenTags.RATING_LENDER) or
            hasTestTag(LenderProfileScreenTags.RATING_RENTER)
    val outsideRatings = !(ratingRow or hasAnyAncestor(ratingRow))
    composeTestRule
        .onAllNodes(
            hasText("lender", substring = true, ignoreCase = true) and outsideRatings,
            useUnmergedTree = true,
        )
        .assertCountEquals(0)
    composeTestRule
        .onAllNodes(
            hasContentDescription("lender", substring = true, ignoreCase = true) and outsideRatings,
            useUnmergedTree = true,
        )
        .assertCountEquals(0)
  }

  @Test
  fun listingsFailed_showsTheErrorInsteadOfTheEmptyText() {
    setContent(loaded(listings = emptyList(), listingsError = AppError.NETWORK))

    node(LenderProfileScreenTags.NAME).assertTextEquals("james")
    node(LenderProfileScreenTags.ERROR_MESSAGE)
        .assertTextEquals(context.getString(R.string.error_network))
    node(LenderProfileScreenTags.NO_LISTINGS).assertDoesNotExist()
  }

  @Test
  fun profileFailed_showsTheErrorAndNotNotFound() {
    setContent(loaded(profile = null, listings = emptyList(), profileError = AppError.NETWORK))

    node(LenderProfileScreenTags.ERROR_MESSAGE)
        .assertTextEquals(context.getString(R.string.error_network))
    node(LenderProfileScreenTags.NOT_FOUND).assertDoesNotExist()
    node(LenderProfileScreenTags.NAME).assertDoesNotExist()
  }

  // A profile stream that failed after its first value keeps the last profile on screen (#245).
  @Test
  fun profileFailedAfterItArrived_showsTheProfileAndTheListings_withNoError() {
    setContent(loaded(profileError = AppError.NETWORK))

    node(LenderProfileScreenTags.NAME).assertTextEquals("james")
    node(LenderProfileScreenTags.listing("drill")).assertExists()
    node(LenderProfileScreenTags.ERROR_MESSAGE).assertDoesNotExist()
    node(LenderProfileScreenTags.NO_LISTINGS).assertDoesNotExist()
  }

  @Test
  fun profileFailedAfterItArrived_withNoListings_showsTheEmptyText() {
    setContent(loaded(listings = emptyList(), profileError = AppError.NETWORK))

    node(LenderProfileScreenTags.NAME).assertTextEquals("james")
    node(LenderProfileScreenTags.NO_LISTINGS)
        .assertTextEquals(context.getString(R.string.lender_profile_no_listings))
    node(LenderProfileScreenTags.ERROR_MESSAGE).assertDoesNotExist()
  }

  // The profile answered that it does not exist; only the listings failed.
  @Test
  fun missingProfile_withOnlyAListingsError_showsNotFound() {
    setContent(loaded(profile = null, listings = emptyList(), listingsError = AppError.NETWORK))

    node(LenderProfileScreenTags.NOT_FOUND)
        .assertTextEquals(context.getString(R.string.lender_profile_not_found))
    node(LenderProfileScreenTags.ERROR_MESSAGE).assertDoesNotExist()
  }

  @Test
  fun missingProfile_showsNotFound() {
    setContent(loaded(profile = null, listings = emptyList()))

    node(LenderProfileScreenTags.NOT_FOUND)
        .assertTextEquals(context.getString(R.string.lender_profile_not_found))
    node(LenderProfileScreenTags.ERROR_MESSAGE).assertDoesNotExist()
  }

  @Test
  fun preview_showsTheSampleLenderAndListing() {
    composeTestRule.setContent { LenderProfileContentPreview() }

    composeTestRule.onNodeWithText("James Richard").assertIsDisplayed()
    composeTestRule.onNodeWithText("Bosch drill set").assertIsDisplayed()
  }

  @Test
  fun backButton_callsOnBack() {
    var backs = 0
    setContent(loaded(), onBack = { backs++ })

    node(LenderProfileScreenTags.BACK_BUTTON).performClick()

    assertEquals(1, backs)
  }

  @Test
  fun screen_loadsTheLenderOfTheGivenUid_andReloadsWhenItChanges() {
    val other = User(uid = "lender-2", email = "", username = "anna")
    val listings =
        FakeListingRepository(
            allListings =
                listOf(
                    ItemListing(
                        ListingCategory.ITEM_TOOLS,
                        8.0,
                        "Bosch drill set",
                        "",
                        listingId = "drill",
                        ownerUid = lender.uid,
                    ),
                    ItemListing(
                        ListingCategory.ITEM_ELECTRONICS,
                        12.0,
                        "Mini projector",
                        "",
                        listingId = "projector",
                        ownerUid = other.uid,
                    ),
                )
        )
    val viewModel =
        LenderProfileViewModel(
            FakeProfileRepository(listOf(lender, other).associateBy { it.uid }),
            listings,
            FakeTrustSummaryRepository(),
        )
    var uid by mutableStateOf(lender.uid)
    composeTestRule.setContent {
      LenderProfileScreen(viewModel = viewModel, lenderUid = uid, onBack = {}, onOpenListing = {})
    }

    node(LenderProfileScreenTags.NAME).assertTextEquals("james")
    node(LenderProfileScreenTags.listing("drill")).assertExists()

    uid = other.uid
    composeTestRule.waitForIdle()

    node(LenderProfileScreenTags.NAME).assertTextEquals("anna")
    node(LenderProfileScreenTags.listing("projector")).assertExists()
    node(LenderProfileScreenTags.listing("drill")).assertDoesNotExist()
  }

  @Test
  fun screen_showsTheAveragesAsTheyChange_andForwardsATap() {
    val trustSummaries = FakeTrustSummaryRepository()
    trustSummaries.summaryOf(lender.uid).value = ratedInBothRoles
    val viewModel =
        LenderProfileViewModel(
            FakeProfileRepository(listOf(lender).associateBy { it.uid }),
            FakeListingRepository(allListings = emptyList()),
            trustSummaries,
        )
    val opened = mutableListOf<Pair<String, ReviewRole>>()
    composeTestRule.setContent {
      LenderProfileScreen(
          viewModel = viewModel,
          lenderUid = lender.uid,
          onBack = {},
          onOpenListing = {},
          onOpenReviews = { uid, role -> opened += uid to role },
      )
    }

    assertLenderRating("4.6")

    // A new review is counted while the profile is open.
    trustSummaries.summaryOf(lender.uid).value =
        ratedInBothRoles.copy(asLender = RoleRating(count = 6, average = 4.5))
    composeTestRule.waitForIdle()
    node(LenderProfileScreenTags.RATING_LENDER).performClick()

    assertLenderRating("4.5")
    assertRenterRating("4.8")
    assertEquals(listOf(lender.uid to ReviewRole.LENDER), opened)
  }

  // --- Photos (#239) ---

  /** The listing card photo inside the card of [listingId], in the unmerged tree. */
  private fun listingPhoto(listingId: String) =
      hasTestTag(BrowseScreenTags.LISTING_PHOTO) and
          hasAnyAncestor(hasTestTag(LenderProfileScreenTags.listing(listingId)))

  /** Waits for the card of [listingId] to show its photo, decoded off the main thread. */
  private fun waitForListingPhoto(listingId: String) {
    composeTestRule.waitUntil(5_000) {
      composeTestRule
          .onAllNodes(listingPhoto(listingId), useUnmergedTree = true)
          .fetchSemanticsNodes()
          .isNotEmpty()
    }
  }

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE) // Decoding and drawing the photo need real bitmaps.
  fun profilePhoto_isDrawnInTheAvatar() {
    setContent(loaded().copy(photo = redPhoto()))

    composeTestRule.waitForAvatar(isRed = true)
  }

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  fun noProfilePhoto_showsTheDefaultPhoto() {
    setContent(loaded())

    composeTestRule.waitForAvatar(isRed = false)
    node(ProfileComponentTags.AVATAR).assertIsDisplayed()
  }

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  fun listingCards_showTheirDownloadedPhoto_andThePlaceholderOtherwise() {
    val withPhoto = drill.copy(photoPath = "listings/drill/0")
    val notDownloaded =
        drill.copy(id = "projector", title = "Mini projector", photoPath = "listings/projector/0")
    val withoutPhoto = drill.copy(id = "tent", title = "Tent", photoPath = null)
    setContent(
        loaded(listings = listOf(withPhoto, notDownloaded, withoutPhoto))
            .copy(photos = mapOf("listings/drill/0" to redPhoto()))
    )

    waitForListingPhoto("drill")
    composeTestRule.onNode(listingPhoto("drill"), useUnmergedTree = true).assertIsDisplayed()
    listOf("projector", "tent").forEach {
      composeTestRule
          .onNodeWithTag(LenderProfileScreenTags.SCREEN)
          .performScrollToNode(hasTestTag(LenderProfileScreenTags.listing(it)))
      composeTestRule.onAllNodes(listingPhoto(it), useUnmergedTree = true).assertCountEquals(0)
    }
  }

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  fun screen_downloadsAndShowsTheProfileAndListingPhotos() {
    val photoPath = "profile_photos/${lender.uid}"
    val listings =
        FakeListingRepository(
            allListings =
                listOf(
                    ItemListing(
                        ListingCategory.ITEM_TOOLS,
                        8.0,
                        "Bosch drill set",
                        "",
                        listingId = "drill",
                        ownerUid = lender.uid,
                        imagePaths = listOf("listings/drill/0"),
                    )
                )
        )
    listings.images["listings/drill/0"] = redPhoto()
    val viewModel =
        LenderProfileViewModel(
            FakeProfileRepository(listOf(lender.copy(photoPath = photoPath)).associateBy { it.uid })
                .apply { photos[photoPath] = redPhoto() },
            listings,
            FakeTrustSummaryRepository(),
        )
    composeTestRule.setContent {
      LenderProfileScreen(
          viewModel = viewModel,
          lenderUid = lender.uid,
          onBack = {},
          onOpenListing = {},
      )
    }

    composeTestRule.waitForAvatar(isRed = true)
    waitForListingPhoto("drill")
    composeTestRule.onNode(listingPhoto("drill"), useUnmergedTree = true).assertIsDisplayed()
  }
}
