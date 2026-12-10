// Co-authored-by: Claude Code (Claude Opus 5.5, Claude Sonnet 5.5, Claude Fable 5.2)
// Co-authored-by: Copilot GPT-5.6 Terra
// Co-authored-by: Copilot (Auto)
package com.android.polybazaar.listing.ui

import android.Manifest
import android.app.Application
import android.content.ActivityNotFoundException
import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.activity.result.ActivityResultRegistry
import androidx.activity.result.ActivityResultRegistryOwner
import androidx.activity.result.contract.ActivityResultContract
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertContentDescriptionEquals
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertHeightIsEqualTo
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.assertTouchHeightIsEqualTo
import androidx.compose.ui.test.assertTouchWidthIsEqualTo
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import androidx.core.app.ActivityOptionsCompat
import androidx.lifecycle.SavedStateHandle
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.android.polybazaar.R
import com.android.polybazaar.booking.model.FakeBookingRepository
import com.android.polybazaar.booking.ui.AvailabilityCalendarSheetTags
import com.android.polybazaar.booking.ui.AvailabilityCalendarTags
import com.android.polybazaar.booking.ui.CalendarDayState
import com.android.polybazaar.connectivity.model.FakeConnectivityRepository
import com.android.polybazaar.connectivity.model.Fetched
import com.android.polybazaar.listing.model.FakePendingListingQueue
import com.android.polybazaar.listing.model.FilePhotoStorage
import com.android.polybazaar.listing.model.ItemListing
import com.android.polybazaar.listing.model.Listing
import com.android.polybazaar.listing.model.ListingCategory
import com.android.polybazaar.listing.model.ListingRepository
import com.android.polybazaar.listing.model.ListingRules.MAX_PHOTOS
import com.android.polybazaar.listing.model.ListingRules.MAX_PRICE
import com.android.polybazaar.listing.model.ListingRules.MAX_REFUND_VALUE
import com.android.polybazaar.listing.model.ListingRules.MAX_RENTAL_DAYS
import com.android.polybazaar.listing.model.ListingType
import com.android.polybazaar.listing.model.ObservedListing
import com.android.polybazaar.listing.model.ServiceListing
import com.android.polybazaar.listing.model.formatAmountLimit
import com.android.polybazaar.listing.viewmodel.ListingFormUiState
import com.android.polybazaar.listing.viewmodel.ListingFormViewModel
import com.android.polybazaar.map.model.Coordinates
import com.android.polybazaar.map.model.FakeLocationRepository
import com.android.polybazaar.map.model.FakePlaceNameRepository
import com.android.polybazaar.photo.PHOTO_PREVIEW_MAX_SIZE
import java.io.File
import java.net.UnknownHostException
import java.time.LocalDate
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowToast

@RunWith(AndroidJUnit4::class)
class CreateListingScreenTest {

  @get:Rule val composeTestRule = createComposeRule()

  private val context = ApplicationProvider.getApplicationContext<Context>()

  @Test
  fun photoLimitUsesSingularAndPluralForms() {
    val configuration = android.content.res.Configuration(context.resources.configuration)
    configuration.setLocale(java.util.Locale.ENGLISH)
    val resources = context.createConfigurationContext(configuration).resources
    assertEquals("Up to 1 photo", resources.getQuantityString(R.plurals.listing_photo_limit, 1, 1))
    assertEquals("Up to 2 photos", resources.getQuantityString(R.plurals.listing_photo_limit, 2, 2))
  }

  /** The form [createViewModel] made last, which [fillForm] gives a photo. */
  private var formViewModel: ListingFormViewModel? = null

  /**
   * The photo [fillForm] adds: every listing needs one. A file that does not exist, like
   * [pickedPhotos], so its thumbnail load fails cleanly.
   */
  private val formPhoto: Uri
    get() = Uri.fromFile(File(context.cacheDir, "form_photo.png"))

  /**
   * Shows the screen driven by a real [ListingFormViewModel], so typing in the form goes through
   * it. The listing it creates can be read from [repository].
   */
  private fun createViewModel(
      repository: RecordingListingRepository = RecordingListingRepository(),
      connectivity: FakeConnectivityRepository = FakeConnectivityRepository(),
      queue: FakePendingListingQueue = FakePendingListingQueue(),
      today: () -> LocalDate = LocalDate::now,
  ) =
      ListingFormViewModel(
              null,
              repository,
              createStorage(),
              SavedStateHandle(),
              FakeLocationRepository(),
              FakePlaceNameRepository(),
              connectivity,
              queue,
              FakeBookingRepository(),
              today,
          )
          .also { formViewModel = it }

  private fun setContent(
      repository: RecordingListingRepository = RecordingListingRepository(),
      registry: FakePickerRegistry = FakePickerRegistry(),
      onListingCreated: (Listing) -> Unit = {},
      today: () -> LocalDate = LocalDate::now,
  ): ListingFormViewModel {
    val viewModel = createViewModel(repository = repository, today = today)
    setContentWithRegistry(registry) {
      CreateListingScreen(listingViewModel = viewModel, onListingCreated = onListingCreated)
    }
    return viewModel
  }

  private fun node(tag: String) = composeTestRule.onNodeWithTag(tag)

  /** Fills the form's fields, and gives it [formPhoto] when it has no photo yet. */
  private fun fillForm(title: String, description: String, price: String, category: String) {
    composeTestRule.runOnIdle {
      val viewModel = checkNotNull(formViewModel) { "fillForm needs a form from createViewModel" }
      if (viewModel.uiState.value.photoCount == 0) viewModel.addPhotos(listOf(formPhoto))
    }
    node(CreateListingScreenTags.TITLE_FIELD).performTextInput(title)
    node(CreateListingScreenTags.DESCRIPTION_FIELD).performTextInput(description)
    node(CreateListingScreenTags.PRICE_FIELD).performTextInput(price)
    selectCategory(category)
  }

  private fun selectCategory(category: String) {
    node(CreateListingScreenTags.CATEGORY_FIELD).performClick()
    node(CreateListingScreenTags.categoryOption(category(category))).performClick()
  }

  private fun category(displayName: String) =
      ListingCategory.entries.single { context.getString(it.displayNameRes) == displayName }

  @Test
  fun itemIsSelectedByDefault_andShowsItemFields() {
    setContent()

    node(CreateListingScreenTags.SCREEN).assertIsDisplayed()
    node(CreateListingScreenTags.TYPE_ITEM).assertIsSelected()
    node(CreateListingScreenTags.PHOTO_PICKER).assertIsDisplayed()
    node(CreateListingScreenTags.REFUND_FIELD).assertIsDisplayed()
    composeTestRule
        .onNodeWithText(context.getString(R.string.listing_refund_label).uppercase())
        .assertExists()
    node(CreateListingScreenTags.PRICE_LABEL)
        .assertTextContains(context.getString(R.string.listing_price_per_day).uppercase())
    composeTestRule
        .onNodeWithText(context.getString(R.string.listing_item_title_placeholder))
        .assertIsDisplayed()
    node(CreateListingScreenTags.ERROR_MESSAGE).assertDoesNotExist()
  }

  @Test
  fun selectingService_keepsPhotosAndShowsHourlyPrice() {
    setContent()

    node(CreateListingScreenTags.TYPE_SERVICE).performClick()

    node(CreateListingScreenTags.TYPE_SERVICE).assertIsSelected()
    node(CreateListingScreenTags.PHOTO_PICKER).assertIsDisplayed()
    node(CreateListingScreenTags.REFUND_FIELD).assertDoesNotExist()
    node(CreateListingScreenTags.PRICE_LABEL)
        .assertTextContains(context.getString(R.string.listing_price_per_hour).uppercase())
    composeTestRule
        .onNodeWithText(context.getString(R.string.listing_service_title_placeholder))
        .assertIsDisplayed()
  }

  @Test
  fun categoryOptions_dependOnSelectedType() {
    setContent()

    node(CreateListingScreenTags.CATEGORY_FIELD).performClick()
    node(CreateListingScreenTags.categoryOption(ListingCategory.ITEM_TOOLS)).assertIsDisplayed()
    node(CreateListingScreenTags.categoryOption(ListingCategory.SERVICE_TUTORING))
        .assertDoesNotExist()

    node(CreateListingScreenTags.CATEGORY_FIELD).performClick()
    node(CreateListingScreenTags.TYPE_SERVICE).performClick()
    node(CreateListingScreenTags.CATEGORY_FIELD).performClick()

    node(CreateListingScreenTags.categoryOption(ListingCategory.SERVICE_TUTORING))
        .assertIsDisplayed()
    node(CreateListingScreenTags.categoryOption(ListingCategory.ITEM_TOOLS)).assertDoesNotExist()
  }

  @Test
  fun createButton_remainsEnabledWhileFormIsIncomplete() {
    setContent()
    val button = node(CreateListingScreenTags.CREATE_BUTTON)

    button.performScrollTo().assertIsEnabled()
    node(CreateListingScreenTags.TITLE_FIELD).performTextInput("Drill")
    node(CreateListingScreenTags.DESCRIPTION_FIELD).performTextInput("Works well")
    node(CreateListingScreenTags.PRICE_FIELD).performTextInput("5")
    button.assertIsEnabled()
    selectCategory("Tools")
    button.assertIsEnabled()
  }

  @Test
  fun submittingWithoutAPhoto_showsThePhotoError_andSavesNothing() {
    val repository = RecordingListingRepository()
    val viewModel = setContent(repository)
    // Not fillForm, which gives the form a photo.
    composeTestRule.runOnIdle {
      viewModel.updateTitle("Drill")
      viewModel.updateDescription("Works well")
      viewModel.selectCategory(ListingCategory.ITEM_TOOLS)
      viewModel.updatePrice("5")
    }
    node(CreateListingScreenTags.PHOTO_ERROR).assertDoesNotExist()

    node(CreateListingScreenTags.CREATE_BUTTON).performScrollTo().assertIsEnabled().performClick()

    node(CreateListingScreenTags.PHOTO_ERROR)
        .performScrollTo()
        .assertIsDisplayed()
        .assertTextEquals(context.getString(R.string.listing_photo_required))
    assertNull(repository.received)
  }

  @Test
  fun photoError_isNotShownOnAFreshForm_butOnceTheLastPhotoIsRemoved_untilOneIsAdded() {
    val registry = FakePickerRegistry()
    registry.results.add(pickedPhotos(1..1))
    setContent(registry = registry)
    fillForm("Drill", "Works well", "5", "Tools")
    // The user has not had the chance to add a photo yet: nothing to flag.
    node(CreateListingScreenTags.PHOTO_ERROR).assertDoesNotExist()

    node(CreateListingScreenTags.removePhoto(0)).performScrollTo().performClick()

    node(CreateListingScreenTags.PHOTO_ERROR)
        .assertIsDisplayed()
        .assertTextEquals(context.getString(R.string.listing_photo_required))

    node(CreateListingScreenTags.PHOTO_PICKER).performScrollTo().performClick()

    node(CreateListingScreenTags.PHOTO_ERROR).assertDoesNotExist()
  }

  @Test
  fun switchingType_clearsCategoryThatDoesNotApply() {
    setContent()
    fillForm("Drill", "Works well", "5", "Tools")

    node(CreateListingScreenTags.TYPE_SERVICE).performClick()

    node(CreateListingScreenTags.CATEGORY_FIELD)
        .assertTextContains(context.getString(R.string.listing_category_choose))
    node(CreateListingScreenTags.CREATE_BUTTON).assertIsEnabled()
  }

  @Test
  fun submittingItemForm_sendsItemListing() {
    val repository = RecordingListingRepository()
    setContent(repository)

    fillForm("  Bosch drill  ", "Comes with bits", "12,50", "Tools")
    node(CreateListingScreenTags.CREATE_BUTTON).performScrollTo().performClick()

    assertEquals(
        ItemListing(
            category = ListingCategory.ITEM_TOOLS,
            price = 12.5,
            title = "Bosch drill",
            description = "Comes with bits",
            images = listOf(formPhoto),
        ),
        repository.received,
    )
  }

  @Test
  fun submittingServiceForm_sendsServiceListing() {
    val repository = RecordingListingRepository()
    setContent(repository)

    node(CreateListingScreenTags.TYPE_SERVICE).performClick()
    fillForm("Math help", "Analysis I", "20", "Tutoring")
    node(CreateListingScreenTags.CREATE_BUTTON).performScrollTo().performClick()

    val sent = repository.received
    assertTrue(sent is ServiceListing)
    assertEquals(20.0, sent!!.price, 0.0)
    assertEquals(ListingCategory.SERVICE_TUTORING, sent.category)
  }

  @Test
  fun submittingInvalidForm_revealsEveryErrorWithoutSaving() {
    val repository = RecordingListingRepository()
    val viewModel = setContent(repository)
    composeTestRule.runOnIdle {
      viewModel.updateTitle("Drill")
      viewModel.updateDescription("Works well")
      viewModel.selectCategory(ListingCategory.ITEM_TOOLS)
      viewModel.updatePrice("0")
      viewModel.updateRefundValue("0")
      viewModel.setLocationPoint(Coordinates(46.1, 6.1))
    }
    rentalDaysField().performScrollTo().performTextInput("0")
    rentalDaysField().assertIsFocused()
    node(CreateListingScreenTags.PRICE_ERROR).assertDoesNotExist()
    node(CreateListingScreenTags.REFUND_ERROR).assertDoesNotExist()
    node(CreateListingScreenTags.MAX_RENTAL_DAYS_ERROR).assertDoesNotExist()
    node(ListingLocationFieldTags.NAME_ERROR).assertDoesNotExist()

    node(CreateListingScreenTags.CREATE_BUTTON).performScrollTo().assertIsEnabled().performClick()

    node(CreateListingScreenTags.PRICE_ERROR).performScrollTo().assertIsDisplayed()
    node(CreateListingScreenTags.REFUND_ERROR).performScrollTo().assertIsDisplayed()
    node(CreateListingScreenTags.MAX_RENTAL_DAYS_ERROR).performScrollTo().assertIsDisplayed()
    node(ListingLocationFieldTags.NAME_ERROR).performScrollTo().assertIsDisplayed()
    assertNull(repository.received)
  }

  @Test
  fun submittingMissingRequiredFields_showsErrorsUntilCorrected() {
    val repository = RecordingListingRepository()
    val viewModel = setContent(repository)
    node(CreateListingScreenTags.PRICE_FIELD).performTextInput("5")
    node(CreateListingScreenTags.TITLE_ERROR).assertDoesNotExist()
    node(CreateListingScreenTags.DESCRIPTION_ERROR).assertDoesNotExist()
    node(CreateListingScreenTags.CATEGORY_ERROR).assertDoesNotExist()

    node(CreateListingScreenTags.CREATE_BUTTON).performScrollTo().performClick()

    node(CreateListingScreenTags.TITLE_ERROR)
        .performScrollTo()
        .assertTextEquals(context.getString(R.string.listing_title_required))
    node(CreateListingScreenTags.DESCRIPTION_ERROR)
        .performScrollTo()
        .assertTextEquals(context.getString(R.string.listing_description_required))
    node(CreateListingScreenTags.CATEGORY_ERROR)
        .performScrollTo()
        .assertTextEquals(context.getString(R.string.listing_category_required))
    node(CreateListingScreenTags.PHOTO_ERROR).performScrollTo().assertIsDisplayed()
    assertNull(repository.received)

    composeTestRule.runOnIdle { viewModel.addPhotos(listOf(formPhoto)) }
    node(CreateListingScreenTags.PHOTO_ERROR).assertDoesNotExist()
    node(CreateListingScreenTags.TITLE_FIELD).performScrollTo().performTextInput("Drill")
    node(CreateListingScreenTags.TITLE_ERROR).assertDoesNotExist()
    node(CreateListingScreenTags.DESCRIPTION_FIELD).performScrollTo().performTextInput("Works well")
    node(CreateListingScreenTags.DESCRIPTION_ERROR).assertDoesNotExist()
    node(CreateListingScreenTags.CATEGORY_FIELD).performScrollTo()
    selectCategory("Tools")
    node(CreateListingScreenTags.CATEGORY_ERROR).assertDoesNotExist()
    node(CreateListingScreenTags.CREATE_BUTTON).performScrollTo().performClick()
    assertTrue(repository.received is ItemListing)
  }

  @Test
  @Config(qualifiers = "w360dp-h600dp")
  fun invalidSave_scrollsToFirstErrorOnEveryAttempt() {
    val repository = RecordingListingRepository()
    val viewModel = setContent(repository)
    composeTestRule.runOnIdle {
      viewModel.updatePrice("0")
      viewModel.updateRefundValue("0")
      viewModel.updateMaxRentalDays("0")
      viewModel.setLocationPoint(Coordinates(46.1, 6.1))
    }

    fun submitAndSee(tag: String) {
      node(CreateListingScreenTags.CREATE_BUTTON).performScrollTo().performClick()
      node(tag).assertIsDisplayed()
    }

    node(CreateListingScreenTags.CREATE_BUTTON).performScrollTo()
    node(CreateListingScreenTags.TITLE_FIELD).assertIsNotDisplayed()
    submitAndSee(CreateListingScreenTags.TITLE_FIELD)
    submitAndSee(CreateListingScreenTags.TITLE_FIELD)
    composeTestRule.runOnIdle { viewModel.updateTitle("Drill") }
    submitAndSee(CreateListingScreenTags.DESCRIPTION_FIELD)
    composeTestRule.runOnIdle { viewModel.updateDescription("Works well") }
    submitAndSee(CreateListingScreenTags.PRICE_FIELD)
    composeTestRule.runOnIdle { viewModel.updatePrice("5") }
    submitAndSee(CreateListingScreenTags.CATEGORY_FIELD)
    composeTestRule.runOnIdle { viewModel.selectCategory(ListingCategory.ITEM_TOOLS) }
    submitAndSee(CreateListingScreenTags.REFUND_FIELD)
    composeTestRule.runOnIdle { viewModel.updateRefundValue("10") }
    submitAndSee(CreateListingScreenTags.MAX_RENTAL_DAYS_FIELD)
    composeTestRule.runOnIdle { viewModel.updateMaxRentalDays("7") }
    submitAndSee(ListingLocationFieldTags.NAME_FIELD)
    assertNull(repository.received)
  }

  @Test
  fun priceField_showsErrorForZeroPrice() {
    setContent()
    node(CreateListingScreenTags.PRICE_ERROR).assertDoesNotExist()

    node(CreateListingScreenTags.PRICE_FIELD).performTextInput("0.00")
    node(CreateListingScreenTags.PRICE_ERROR).assertDoesNotExist()
    node(CreateListingScreenTags.TITLE_FIELD).performClick()

    node(CreateListingScreenTags.PRICE_ERROR).assertIsDisplayed()
    node(CreateListingScreenTags.PRICE_FIELD).performTextClearance()
    node(CreateListingScreenTags.PRICE_ERROR).assertDoesNotExist()
  }

  @Test
  fun priceField_showsRangeErrorAboveMaxAndBlocksSubmit() {
    setContent()
    fillForm("Drill", "Works well", "10000.01", "Tools")
    node(CreateListingScreenTags.TITLE_FIELD).performClick()

    node(CreateListingScreenTags.PRICE_ERROR)
        .assertIsDisplayed()
        .assertTextEquals(
            context.getString(
                R.string.listing_price_range_error,
                formatAmountLimit(MAX_PRICE, context.resources.configuration.locales[0]),
            )
        )
    node(CreateListingScreenTags.CREATE_BUTTON).performScrollTo().assertIsEnabled()
  }

  @Test
  fun priceField_acceptsMaxPrice() {
    val repository = RecordingListingRepository()
    setContent(repository)
    fillForm("Drill", "Works well", "10000", "Tools")
    node(CreateListingScreenTags.TITLE_FIELD).performClick()

    node(CreateListingScreenTags.PRICE_ERROR).assertDoesNotExist()
    node(CreateListingScreenTags.CREATE_BUTTON).performScrollTo().performClick()
    assertEquals(10_000.0, repository.received?.price)
  }

  @Test
  fun priceField_capsIntegerPartAtFiveDigits() {
    setContent()

    node(CreateListingScreenTags.PRICE_FIELD).performTextInput("12345")
    node(CreateListingScreenTags.PRICE_FIELD).performTextInput("6")

    node(CreateListingScreenTags.PRICE_FIELD).assertTextContains("12345")
    node(CreateListingScreenTags.PRICE_FIELD)
        .assert(
            SemanticsMatcher.expectValue(SemanticsProperties.EditableText, AnnotatedString("12345"))
        )
  }

  @Test
  fun refundField_showsRangeErrorAboveMaxAndBlocksSubmit() {
    setContent()
    fillForm("Drill", "Works well", "5", "Tools")

    node(CreateListingScreenTags.REFUND_FIELD).performScrollTo().performTextInput("100000.01")
    node(CreateListingScreenTags.TITLE_FIELD).performScrollTo().performClick()

    node(CreateListingScreenTags.REFUND_ERROR)
        .performScrollTo()
        .assertTextEquals(
            context.getString(
                R.string.listing_refund_range_error,
                formatAmountLimit(MAX_REFUND_VALUE, context.resources.configuration.locales[0]),
            )
        )
    node(CreateListingScreenTags.CREATE_BUTTON).performScrollTo().assertIsEnabled()
  }

  @Test
  fun refundField_acceptsSixDigitsUpToMax() {
    val repository = RecordingListingRepository()
    setContent(repository)
    fillForm("Drill", "Works well", "5", "Tools")

    node(CreateListingScreenTags.REFUND_FIELD).performScrollTo().performTextInput("100000")
    node(CreateListingScreenTags.REFUND_FIELD).performTextInput("0")
    node(CreateListingScreenTags.REFUND_FIELD)
        .assert(
            SemanticsMatcher.expectValue(
                SemanticsProperties.EditableText,
                AnnotatedString("100000"),
            )
        )
    node(CreateListingScreenTags.TITLE_FIELD).performScrollTo().performClick()
    node(CreateListingScreenTags.REFUND_ERROR).assertDoesNotExist()
    node(CreateListingScreenTags.CREATE_BUTTON).performScrollTo().performClick()
    assertEquals(100_000.0, (repository.received as ItemListing).refundValue, 0.0)
  }

  @Test
  fun refundHelpIcon_isShownForItemsWithItsDescription() {
    setContent()

    node(CreateListingScreenTags.REFUND_HELP_ICON)
        .performScrollTo()
        .assertIsDisplayed()
        .assertHasClickAction()
        .assertContentDescriptionEquals(
            context.getString(R.string.listing_form_refund_help_description)
        )
    node(CreateListingScreenTags.REFUND_HELP_DIALOG).assertDoesNotExist()
  }

  /** The icon keeps the label as close to its field as the others, yet stays easy to tap. */
  @Test
  fun refundHelpIcon_isSmallButKeepsAFullTouchTarget() {
    setContent()

    node(CreateListingScreenTags.REFUND_HELP_ICON)
        .performScrollTo()
        .assertHeightIsEqualTo(16.dp)
        .assertTouchHeightIsEqualTo(48.dp)
        .assertTouchWidthIsEqualTo(48.dp)
  }

  @Test
  fun refundHelpIcon_isNotShownForServices() {
    setContent()

    node(CreateListingScreenTags.TYPE_SERVICE).performClick()

    node(CreateListingScreenTags.REFUND_HELP_ICON).assertDoesNotExist()
  }

  @Test
  fun tappingRefundHelpIcon_explainsTheRefundValue() {
    setContent()

    node(CreateListingScreenTags.REFUND_HELP_ICON).performScrollTo().performClick()

    composeTestRule.onNode(isDialog()).assertIsDisplayed()
    node(CreateListingScreenTags.REFUND_HELP_DIALOG).assertIsDisplayed()
    composeTestRule
        .onNodeWithText(context.getString(R.string.listing_form_refund_help_title))
        .assertIsDisplayed()
    composeTestRule
        .onNodeWithText(context.getString(R.string.listing_form_refund_help_text))
        .assertIsDisplayed()
    node(CreateListingScreenTags.REFUND_HELP_DISMISS)
        .assertTextEquals(context.getString(R.string.listing_form_refund_help_dismiss))
  }

  @Test
  fun refundHelpDialog_gotItClosesItAndKeepsTheForm() {
    setContent()
    node(CreateListingScreenTags.REFUND_FIELD).performScrollTo().performTextInput("80")
    node(CreateListingScreenTags.REFUND_HELP_ICON).performScrollTo().performClick()

    node(CreateListingScreenTags.REFUND_HELP_DISMISS).performClick()

    node(CreateListingScreenTags.REFUND_HELP_DIALOG).assertDoesNotExist()
    composeTestRule.onNode(isDialog()).assertDoesNotExist()
    node(CreateListingScreenTags.REFUND_FIELD).assertTextContains("80")
    // The dialog can be opened again after closing it.
    node(CreateListingScreenTags.REFUND_HELP_ICON).performScrollTo().performClick()
    node(CreateListingScreenTags.REFUND_HELP_DIALOG).assertIsDisplayed()
  }

  @Test
  fun refundHelpDialog_staysOpenAcrossRecreation() {
    val viewModel = createViewModel()
    val owner =
        object : ActivityResultRegistryOwner {
          override val activityResultRegistry = FakePickerRegistry()
        }
    val restorationTester = StateRestorationTester(composeTestRule)
    restorationTester.setContent {
      CompositionLocalProvider(LocalActivityResultRegistryOwner provides owner) {
        CreateListingScreen(listingViewModel = viewModel, onListingCreated = {})
      }
    }
    node(CreateListingScreenTags.REFUND_HELP_ICON).performScrollTo().performClick()

    restorationTester.emulateSavedInstanceStateRestore()

    node(CreateListingScreenTags.REFUND_HELP_DIALOG).assertIsDisplayed()
  }

  @Test
  fun titleAndDescription_showCounters() {
    setContent()
    node(CreateListingScreenTags.TITLE_COUNTER)
        .assertTextEquals(context.getString(R.string.common_count_format, 0, 80))
    node(CreateListingScreenTags.DESCRIPTION_COUNTER)
        .assertTextEquals(context.getString(R.string.common_count_format, 0, 1000))

    node(CreateListingScreenTags.TITLE_FIELD).performTextInput("Drill")
    node(CreateListingScreenTags.DESCRIPTION_FIELD).performTextInput("a".repeat(42))

    node(CreateListingScreenTags.TITLE_COUNTER)
        .assertTextEquals(context.getString(R.string.common_count_format, 5, 80))
    node(CreateListingScreenTags.DESCRIPTION_COUNTER)
        .assertTextEquals(context.getString(R.string.common_count_format, 42, 1000))
  }

  @Test
  fun titleAndDescription_dropLeadingSpaces() {
    setContent()

    node(CreateListingScreenTags.TITLE_FIELD).performTextInput("   Drill")
    node(CreateListingScreenTags.DESCRIPTION_FIELD).performTextInput("  Works well")

    node(CreateListingScreenTags.TITLE_COUNTER)
        .assertTextEquals(context.getString(R.string.common_count_format, 5, 80))
    node(CreateListingScreenTags.DESCRIPTION_COUNTER)
        .assertTextEquals(context.getString(R.string.common_count_format, 10, 1000))
  }

  @Test
  fun titleAndDescription_truncateOverlongPaste() {
    setContent()

    node(CreateListingScreenTags.TITLE_FIELD).performTextInput("t".repeat(100))
    node(CreateListingScreenTags.DESCRIPTION_FIELD).performTextInput("d".repeat(1200))

    node(CreateListingScreenTags.TITLE_COUNTER)
        .assertTextEquals(context.getString(R.string.common_count_format, 80, 80))
    node(CreateListingScreenTags.DESCRIPTION_COUNTER)
        .assertTextEquals(context.getString(R.string.common_count_format, 1000, 1000))
    node(CreateListingScreenTags.TITLE_FIELD)
        .assert(
            SemanticsMatcher.expectValue(
                SemanticsProperties.EditableText,
                AnnotatedString("t".repeat(80)),
            )
        )
  }

  @Test
  fun priceField_rejectsNonNumericInput() {
    setContent()

    node(CreateListingScreenTags.PRICE_FIELD).performTextInput("abc")

    node(CreateListingScreenTags.PRICE_FIELD)
        .assert(SemanticsMatcher.expectValue(SemanticsProperties.EditableText, AnnotatedString("")))
  }

  @Test
  fun whileCreating_buttonAndPhotoButtonsAreDisabled() {
    setContent(RecordingListingRepository(hang = true))
    fillForm("Drill", "Works well", "5", "Tools")

    node(CreateListingScreenTags.CREATE_BUTTON).performScrollTo().performClick()

    node(CreateListingScreenTags.CREATE_BUTTON)
        .assertIsNotEnabled()
        .assertTextContains(context.getString(R.string.listing_creating))
    node(CreateListingScreenTags.photo(0)).performScrollTo().assertIsNotEnabled()
    node(CreateListingScreenTags.removePhoto(0)).performScrollTo().assertIsNotEnabled()
    node(CreateListingScreenTags.TAKE_PHOTO).performScrollTo().assertIsNotEnabled()
    node(CreateListingScreenTags.ADD_PHOTO).performScrollTo().assertIsNotEnabled()
  }

  private fun uris(count: Int) = (1..count).map { Uri.parse("content://photos/$it") }

  private fun setPhotoPicker(
      photos: List<Uri>,
      onAddPhotos: () -> Unit = {},
      onTakePhoto: () -> Unit = {},
      onRetakePhoto: (Int) -> Unit = {},
      onRemovePhoto: (Uri) -> Unit = {},
      enabled: Boolean = true,
      preview: ImageBitmap? = null,
  ) {
    composeTestRule.setContent {
      PhotoPicker(
          photos = photos,
          onAddPhotos = onAddPhotos,
          onTakePhoto = onTakePhoto,
          onRetakePhoto = onRetakePhoto,
          onRemovePhoto = onRemovePhoto,
          enabled = enabled,
          preview = { preview },
      )
    }
  }

  @Test
  fun photoPicker_whenDisabled_ignoresEveryPhotoAction() {
    var clicks = 0
    setPhotoPicker(
        photos = uris(2),
        onAddPhotos = { clicks++ },
        onTakePhoto = { clicks++ },
        onRetakePhoto = { clicks++ },
        onRemovePhoto = { clicks++ },
        enabled = false,
    )

    listOf(
            CreateListingScreenTags.photo(0),
            CreateListingScreenTags.removePhoto(0),
            CreateListingScreenTags.TAKE_PHOTO,
            CreateListingScreenTags.ADD_PHOTO,
        )
        .forEach { node(it).performScrollTo().assertIsNotEnabled().performClick() }

    assertEquals(0, clicks)
  }

  @Test
  fun photoPicker_withoutPhotos_showsAddPhotosButton() {
    var addClicks = 0
    setPhotoPicker(photos = emptyList(), onAddPhotos = { addClicks++ })

    node(CreateListingScreenTags.PHOTO_PICKER).performClick()

    assertEquals(1, addClicks)
    node(CreateListingScreenTags.photo(0)).assertDoesNotExist()
    node(CreateListingScreenTags.ADD_PHOTO).assertDoesNotExist()
  }

  @Test
  fun photoPicker_withoutPhotos_offersTheCamera() {
    var takeClicks = 0
    setPhotoPicker(photos = emptyList(), onTakePhoto = { takeClicks++ })

    node(CreateListingScreenTags.TAKE_PHOTO).performClick()

    assertEquals(1, takeClicks)
  }

  @Test
  fun photoPicker_cameraTileFollowsThumbnails() {
    var takeClicks = 0
    setPhotoPicker(photos = uris(2), onTakePhoto = { takeClicks++ })

    node(CreateListingScreenTags.TAKE_PHOTO).performScrollTo().performClick()

    assertEquals(1, takeClicks)
  }

  @Test
  fun photoPicker_tappingThumbnailRetakesThatPhoto() {
    var retaken: Int? = null
    setPhotoPicker(photos = uris(3), onRetakePhoto = { retaken = it })

    node(CreateListingScreenTags.photo(1)).performClick()

    assertEquals(1, retaken)
  }

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE) // ImageBitmap needs real bitmaps.
  fun photoPicker_showsEveryChosenPhotoAndAnAddTile() {
    var addClicks = 0
    setPhotoPicker(
        photos = uris(2),
        onAddPhotos = { addClicks++ },
        preview = ImageBitmap(width = 4, height = 4),
    )

    node(CreateListingScreenTags.PHOTO_PICKER).assertDoesNotExist()
    node(CreateListingScreenTags.photo(0)).assertIsDisplayed()
    node(CreateListingScreenTags.photo(1)).assertIsDisplayed()
    composeTestRule
        .onNodeWithContentDescription(context.getString(R.string.listing_photo_number, 2))
        .assertIsDisplayed()
    composeTestRule
        .onNodeWithText(context.getString(R.string.common_count_format, 2, MAX_PHOTOS))
        .assertIsDisplayed()
    node(CreateListingScreenTags.ADD_PHOTO).performScrollTo().performClick()
    assertEquals(1, addClicks)
  }

  @Test
  fun photoPicker_hidesAddTileOnceLimitIsReached() {
    setPhotoPicker(photos = uris(MAX_PHOTOS))

    node(CreateListingScreenTags.photo(MAX_PHOTOS - 1)).assertExists()
    node(CreateListingScreenTags.ADD_PHOTO).assertDoesNotExist()
    node(CreateListingScreenTags.TAKE_PHOTO).assertDoesNotExist()
  }

  @Test
  fun photoPicker_removeButtonReportsThatPhoto() {
    val photos = uris(3)
    var removed: Uri? = null
    setPhotoPicker(photos = photos, onRemovePhoto = { removed = it })

    node(CreateListingScreenTags.removePhoto(1)).performClick()

    assertEquals(photos[1], removed)
  }

  @Test
  fun submittingItemForm_includesRefundValue() {
    val repository = RecordingListingRepository()
    setContent(repository)

    fillForm("Drill", "Works well", "5", "Tools")
    node(CreateListingScreenTags.REFUND_FIELD).performScrollTo().performTextInput("120")
    node(CreateListingScreenTags.CREATE_BUTTON).performScrollTo().performClick()

    assertEquals(120.0, (repository.received as ItemListing).refundValue, 0.0)
  }

  @Test
  fun priceField_doesNotShowErrorWhileTypingValidPrice() {
    setContent()

    node(CreateListingScreenTags.PRICE_FIELD).performTextInput("0")
    node(CreateListingScreenTags.PRICE_ERROR).assertDoesNotExist()
    node(CreateListingScreenTags.PRICE_FIELD).performTextInput(".")
    node(CreateListingScreenTags.PRICE_ERROR).assertDoesNotExist()
    node(CreateListingScreenTags.PRICE_FIELD).performTextInput("50")
    node(CreateListingScreenTags.TITLE_FIELD).performClick()

    node(CreateListingScreenTags.PRICE_FIELD).assertTextContains("0.50")
    node(CreateListingScreenTags.PRICE_ERROR).assertDoesNotExist()
  }

  @Test
  fun refundField_showsErrorForZeroAndBlocksSubmit() {
    setContent()
    fillForm("Drill", "Works well", "5", "Tools")

    node(CreateListingScreenTags.REFUND_FIELD).performScrollTo().performTextInput("0")
    node(CreateListingScreenTags.REFUND_ERROR).assertDoesNotExist()
    node(CreateListingScreenTags.TITLE_FIELD).performScrollTo().performClick()

    node(CreateListingScreenTags.REFUND_ERROR).performScrollTo().assertIsDisplayed()
    node(CreateListingScreenTags.CREATE_BUTTON).performScrollTo().assertIsEnabled()
  }

  @Test
  fun screen_sendsListingToViewModelAndReportsCreation() {
    val repository = RecordingListingRepository()
    var created: Listing? = null
    setContent(repository, onListingCreated = { created = it })

    node(CreateListingScreenTags.TYPE_SERVICE).performClick()
    fillForm("Math help", "Analysis I", "20", "Tutoring")
    node(CreateListingScreenTags.CREATE_BUTTON).performScrollTo().performClick()
    composeTestRule.waitForIdle()

    val sent = repository.received
    assertTrue(sent is ServiceListing)
    // With the photo uploaded.
    assertEquals(
        (sent as ServiceListing).copy(
            listingId = "listing-1",
            images = emptyList(),
            imagePaths = listOf("listings/owner/listing-1/images/0"),
        ),
        created,
    )
  }

  @Test
  fun screen_showsTheNetworkTextForAnOfflineSave() {
    setContent(
        RecordingListingRepository(failure = UnknownHostException("firestore.googleapis.com"))
    )

    fillForm("Drill", "Works well", "5", "Tools")
    node(CreateListingScreenTags.CREATE_BUTTON).performScrollTo().performClick()
    composeTestRule.waitForIdle()

    node(CreateListingScreenTags.ERROR_MESSAGE)
        .performScrollTo()
        .assertTextEquals(context.getString(R.string.error_network))
  }

  @Test
  fun screen_showsTheUnknownTextAndNotTheExceptionMessage() {
    setContent(RecordingListingRepository(failure = IllegalStateException("Offline: uid-42")))

    fillForm("Drill", "Works well", "5", "Tools")
    node(CreateListingScreenTags.CREATE_BUTTON).performScrollTo().performClick()
    composeTestRule.waitForIdle()

    node(CreateListingScreenTags.ERROR_MESSAGE)
        .performScrollTo()
        .assertTextEquals(context.getString(R.string.error_unknown))
    composeTestRule.onNodeWithText("Offline", substring = true).assertDoesNotExist()
  }

  // Photo picking: these tests use a fake system picker to reach the code that handles its result,
  // which the PhotoPicker tests above cannot.

  /**
   * These are file:// URIs to files that do not exist: the screen loads a thumbnail for every
   * picked photo, and Robolectric's ContentResolver throws on content:// URIs that have no
   * provider. A missing file makes the thumbnail load fail cleanly and leaves the thumbnail empty.
   */
  private fun pickedPhotos(range: IntRange) = range.map {
    Uri.fromFile(File(context.cacheDir, "picked_$it.png"))
  }

  /**
   * Stands in for the system photo picker, camera and permission dialog. The screen launches them
   * through the [ActivityResultRegistry] it finds in composition; this one answers every launch
   * immediately with the next value of [results] (a list of URIs for the multiple picker, one URI
   * or null for the single one, a Boolean for the camera and the permission request) and records
   * each launched contract in [launched]. A [Throwable] result is thrown instead, like a failed
   * launch.
   */
  private class FakePickerRegistry : ActivityResultRegistry() {
    val results = ArrayDeque<Any?>()
    val launched = mutableListOf<ActivityResultContract<*, *>>()

    override fun <I, O> onLaunch(
        requestCode: Int,
        contract: ActivityResultContract<I, O>,
        input: I,
        options: ActivityOptionsCompat?,
    ) {
      launched += contract
      val result = results.removeFirst()
      if (result is Throwable) throw result
      dispatchResult(requestCode, result)
    }
  }

  private fun setContentWithRegistry(
      registry: FakePickerRegistry,
      content: @Composable () -> Unit,
  ) {
    val owner =
        object : ActivityResultRegistryOwner {
          override val activityResultRegistry = registry
        }
    composeTestRule.setContent {
      // rememberLauncherForActivityResult reads its registry from this composition local.
      CompositionLocalProvider(LocalActivityResultRegistryOwner provides owner, content = content)
    }
  }

  private fun setContentWithPicker(
      registry: FakePickerRegistry,
      repository: RecordingListingRepository = RecordingListingRepository(),
  ) = setContent(repository, registry)

  @Test
  fun pickedPhotos_areShownAndDuplicatesIgnored() {
    val registry = FakePickerRegistry()
    registry.results.add(pickedPhotos(1..2))
    registry.results.add(pickedPhotos(2..3))
    setContentWithPicker(registry)

    node(CreateListingScreenTags.PHOTO_PICKER).performClick()
    // The "Add" tile follows the thumbnails in a horizontally scrolling row, so it can be
    // offscreen.
    node(CreateListingScreenTags.ADD_PHOTO).performScrollTo().performClick()

    composeTestRule
        .onNodeWithText(context.getString(R.string.common_count_format, 3, MAX_PHOTOS))
        .assertIsDisplayed()
    node(CreateListingScreenTags.photo(2)).assertExists()
    node(CreateListingScreenTags.photo(3)).assertDoesNotExist()
  }

  /** The picker's own limit is not trusted, so the screen caps the photos itself. */
  @Test
  fun pickedPhotos_areCappedAtMaxPhotos() {
    val registry = FakePickerRegistry()
    registry.results.add(pickedPhotos(1..MAX_PHOTOS + 2))
    setContentWithPicker(registry)

    node(CreateListingScreenTags.PHOTO_PICKER).performClick()

    composeTestRule
        .onNodeWithText(context.getString(R.string.common_count_format, MAX_PHOTOS, MAX_PHOTOS))
        .assertIsDisplayed()
    node(CreateListingScreenTags.ADD_PHOTO).assertDoesNotExist()
  }

  /**
   * PickMultipleVisualMedia refuses a limit of 1, so with one free slot left the screen must switch
   * to the single-photo picker. Closing that picker without choosing must add nothing.
   */
  @Test
  fun lastFreeSlot_usesSinglePhotoPicker() {
    val registry = FakePickerRegistry()
    registry.results.add(pickedPhotos(1 until MAX_PHOTOS)) // Leaves exactly one free slot.
    registry.results.add(null) // The user closes the single picker without choosing.
    registry.results.add(pickedPhotos(MAX_PHOTOS..MAX_PHOTOS).single())
    setContentWithPicker(registry)

    node(CreateListingScreenTags.PHOTO_PICKER).performClick()
    node(CreateListingScreenTags.ADD_PHOTO).performScrollTo().performClick()
    composeTestRule
        .onNodeWithText(context.getString(R.string.common_count_format, MAX_PHOTOS - 1, MAX_PHOTOS))
        .assertIsDisplayed()
    node(CreateListingScreenTags.ADD_PHOTO).performScrollTo().performClick()

    assertTrue(registry.launched[0] is ActivityResultContracts.PickMultipleVisualMedia)
    assertTrue(registry.launched[1] is ActivityResultContracts.PickVisualMedia)
    assertTrue(registry.launched[2] is ActivityResultContracts.PickVisualMedia)
    composeTestRule
        .onNodeWithText(context.getString(R.string.common_count_format, MAX_PHOTOS, MAX_PHOTOS))
        .assertIsDisplayed()
  }

  @Test
  fun removingPhoto_freesItsSlot() {
    val registry = FakePickerRegistry()
    registry.results.add(pickedPhotos(1..3))
    setContentWithPicker(registry)

    node(CreateListingScreenTags.PHOTO_PICKER).performClick()
    node(CreateListingScreenTags.removePhoto(0)).performClick()

    composeTestRule
        .onNodeWithText(context.getString(R.string.common_count_format, 2, MAX_PHOTOS))
        .assertIsDisplayed()
    node(CreateListingScreenTags.photo(2)).assertDoesNotExist()
  }

  @Test
  fun submittedListing_containsPickedPhotosInOrder() {
    val registry = FakePickerRegistry()
    registry.results.add(pickedPhotos(1..3))
    val repository = RecordingListingRepository()
    setContentWithPicker(registry, repository)

    node(CreateListingScreenTags.PHOTO_PICKER).performClick()
    node(CreateListingScreenTags.removePhoto(1)).performClick()
    fillForm("Drill", "Works well", "5", "Tools")
    node(CreateListingScreenTags.CREATE_BUTTON).performScrollTo().performClick()

    assertEquals(pickedPhotos(1..3) - pickedPhotos(2..2), repository.received?.images)
  }

  // Camera: the fake registry also answers the permission request and stands in for the camera
  // app, which leaves the file it was handed empty. Tests that show a taken photo use native
  // graphics: there, decoding the empty file for its thumbnail fails cleanly instead of crashing.

  private fun grantCameraPermission() =
      shadowOf(context as Application).grantPermissions(Manifest.permission.CAMERA)

  private val photoDirectory
    get() = File(context.filesDir, "listing_photos/${FilePhotoStorage.CREATE_FORM}")

  private fun createStorage() = FilePhotoStorage(context, FilePhotoStorage.CREATE_FORM)

  /** Whether [photo] is one the screen took with the camera. */
  private fun isTakenPhoto(photo: Uri) =
      File(photo.path!!).canonicalFile.parentFile == photoDirectory.canonicalFile

  private fun takenPhotoFiles() = photoDirectory.listFiles().orEmpty().toList()

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  fun takingPhoto_withPermission_addsItToTheListing() {
    grantCameraPermission()
    val registry = FakePickerRegistry()
    registry.results.add(true) // The camera app saved a photo.
    // Never answers, so the photo is not deleted as uploaded before it is checked.
    val repository = RecordingListingRepository(hang = true)
    setContentWithPicker(registry, repository)

    node(CreateListingScreenTags.TAKE_PHOTO).performClick()
    composeTestRule
        .onNodeWithText(context.getString(R.string.common_count_format, 1, MAX_PHOTOS))
        .assertIsDisplayed()
    fillForm("Drill", "Works well", "5", "Tools")
    node(CreateListingScreenTags.CREATE_BUTTON).performScrollTo().performClick()

    assertTrue(registry.launched.single() is ActivityResultContracts.TakePicture)
    val photo = repository.received?.images?.single()
    assertTrue(photo != null && isTakenPhoto(photo) && File(photo.path!!).exists())
  }

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  fun takingPhoto_withoutPermission_asksForItFirst() {
    val registry = FakePickerRegistry()
    registry.results.add(true) // The user allows the camera.
    registry.results.add(true) // The camera app saved a photo.
    setContentWithPicker(registry)

    node(CreateListingScreenTags.TAKE_PHOTO).performClick()

    assertTrue(registry.launched[0] is ActivityResultContracts.RequestPermission)
    assertTrue(registry.launched[1] is ActivityResultContracts.TakePicture)
    composeTestRule
        .onNodeWithText(context.getString(R.string.common_count_format, 1, MAX_PHOTOS))
        .assertIsDisplayed()
  }

  @Test
  fun cancellingCamera_addsNothingAndDeletesTheUnusedFile() {
    grantCameraPermission()
    val registry = FakePickerRegistry()
    registry.results.add(false) // The user leaves the camera app without taking a photo.
    setContentWithPicker(registry)

    node(CreateListingScreenTags.TAKE_PHOTO).performClick()

    node(CreateListingScreenTags.photo(0)).assertDoesNotExist()
    assertTrue(takenPhotoFiles().isEmpty())
  }

  // Taken photos are kept in app storage, which Android never clears, so they are deleted once no
  // longer needed. FilePhotoStorageTest covers the deletion itself; these check when it happens.

  @Test
  fun openingForm_deletesPhotosOfAFormThatWasLeft() {
    val abandoned = File(photoDirectory.apply { mkdirs() }, "photo_1.jpg").apply { createNewFile() }

    setContentWithPicker(FakePickerRegistry())
    composeTestRule.waitForIdle()

    assertFalse(abandoned.exists())
  }

  @Test
  fun takingPhoto_whenFileCannotBeCreated_showsMessageAndKeepsTheForm() {
    grantCameraPermission()
    // A file where the photo directory should be, so no photo file can be created in it.
    photoDirectory.parentFile!!.mkdirs()
    photoDirectory.createNewFile()
    val registry = FakePickerRegistry()
    setContentWithPicker(registry)
    node(CreateListingScreenTags.TITLE_FIELD).performTextInput("Drill")

    node(CreateListingScreenTags.TAKE_PHOTO).performClick()

    assertEquals("Could not save the photo", ShadowToast.getTextOfLatestToast())
    assertTrue(registry.launched.isEmpty())
    node(CreateListingScreenTags.TITLE_FIELD).assertTextContains("Drill")
  }

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  fun removingTakenPhoto_deletesItsFile() {
    grantCameraPermission()
    val registry = FakePickerRegistry()
    registry.results.add(true) // The camera app saved a photo.
    setContentWithPicker(registry)

    node(CreateListingScreenTags.TAKE_PHOTO).performClick()
    assertEquals(1, takenPhotoFiles().size)
    node(CreateListingScreenTags.removePhoto(0)).performClick()

    assertTrue(takenPhotoFiles().isEmpty())
  }

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  fun retakingTakenPhoto_deletesTheOldFile() {
    grantCameraPermission()
    val registry = FakePickerRegistry()
    registry.results.add(true) // The camera app saved a photo.
    registry.results.add(true) // And saved its retake.
    setContentWithPicker(registry)

    node(CreateListingScreenTags.TAKE_PHOTO).performClick()
    val first = takenPhotoFiles().single()
    node(CreateListingScreenTags.photo(0)).performClick()

    assertFalse(first.exists())
    assertEquals(1, takenPhotoFiles().size)
  }

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  fun createdListing_deletesItsTakenPhotosAndClearsThemFromTheForm() {
    grantCameraPermission()
    val registry = FakePickerRegistry()
    registry.results.add(true) // The camera app saved a photo.
    var created: Listing? = null
    setContent(registry = registry, onListingCreated = { created = it })

    node(CreateListingScreenTags.TAKE_PHOTO).performClick()
    fillForm("Drill", "Works well", "5", "Tools")
    node(CreateListingScreenTags.CREATE_BUTTON).performScrollTo().performClick()
    composeTestRule.waitForIdle()

    assertEquals(listOf("listings/owner/listing-1/images/0"), created?.imagePaths)
    assertTrue(takenPhotoFiles().isEmpty())
    node(CreateListingScreenTags.photo(0)).assertDoesNotExist()
  }

  /** Rotating after a creation must not handle that creation again and clear the next photos. */
  @Test
  fun createdListing_isHandledOnlyOnceAcrossRecreation() {
    val registry = FakePickerRegistry()
    registry.results.add(pickedPhotos(1..2))
    val viewModel = createViewModel()
    var createdCount = 0
    val owner =
        object : ActivityResultRegistryOwner {
          override val activityResultRegistry = registry
        }
    val restorationTester = StateRestorationTester(composeTestRule)
    restorationTester.setContent {
      CompositionLocalProvider(LocalActivityResultRegistryOwner provides owner) {
        CreateListingScreen(listingViewModel = viewModel, onListingCreated = { createdCount++ })
      }
    }

    fillForm("Drill", "Works well", "5", "Tools")
    node(CreateListingScreenTags.CREATE_BUTTON).performScrollTo().performClick()
    composeTestRule.waitForIdle()
    // The user starts the next listing.
    node(CreateListingScreenTags.PHOTO_PICKER).performScrollTo().performClick()
    restorationTester.emulateSavedInstanceStateRestore()

    assertEquals(1, createdCount)
    assertNull(viewModel.uiState.value.savedListing)
    node(CreateListingScreenTags.photo(1)).assertExists()
  }

  /** Offline, saving keeps a draft: the screen reports it once and the form is not uploaded. */
  @Test
  fun isQueued_offline_isReportedOnceAndCleared() {
    val repository = RecordingListingRepository()
    val queue = FakePendingListingQueue()
    val viewModel =
        createViewModel(
            repository = repository,
            connectivity = FakeConnectivityRepository(online = false),
            queue = queue,
        )
    var queuedCount = 0
    var createdCount = 0
    setContentWithRegistry(FakePickerRegistry()) {
      CreateListingScreen(
          listingViewModel = viewModel,
          onListingCreated = { createdCount++ },
          onListingQueued = { queuedCount++ },
      )
    }

    fillForm("Drill", "Works well", "5", "Tools")
    node(CreateListingScreenTags.CREATE_BUTTON).performScrollTo().performClick()
    composeTestRule.waitForIdle()

    assertEquals(1, queuedCount)
    assertEquals(0, createdCount)
    assertNull(repository.received)
    assertFalse(viewModel.uiState.value.isQueued)
    assertEquals("Drill", queue.pending.value.single().listing.title)
  }

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  fun retakingPhoto_replacesItInPlace() {
    grantCameraPermission()
    val registry = FakePickerRegistry()
    registry.results.add(pickedPhotos(1..2))
    registry.results.add(true) // The camera app saved the new photo.
    val repository = RecordingListingRepository()
    setContentWithPicker(registry, repository)

    node(CreateListingScreenTags.PHOTO_PICKER).performClick()
    node(CreateListingScreenTags.photo(0)).performClick()
    fillForm("Drill", "Works well", "5", "Tools")
    node(CreateListingScreenTags.CREATE_BUTTON).performScrollTo().performClick()

    val images = repository.received?.images.orEmpty()
    assertEquals(2, images.size)
    assertTrue(isTakenPhoto(images[0]))
    assertEquals(pickedPhotos(2..2).single(), images[1])
  }

  @Test
  fun deniedPermission_explainsAndCancelKeepsTheForm() {
    val registry = FakePickerRegistry()
    registry.results.add(false) // The user refuses the camera.
    setContentWithPicker(registry)
    node(CreateListingScreenTags.TITLE_FIELD).performTextInput("Drill")

    node(CreateListingScreenTags.TAKE_PHOTO).performClick()
    node(CreateListingScreenTags.CAMERA_PERMISSION_DIALOG).assertIsDisplayed()
    composeTestRule
        .onNodeWithText(context.getString(R.string.camera_permission_title))
        .assertIsDisplayed()
    node(CreateListingScreenTags.CAMERA_PERMISSION_CANCEL).performClick()

    node(CreateListingScreenTags.CAMERA_PERMISSION_DIALOG).assertDoesNotExist()
    node(CreateListingScreenTags.TITLE_FIELD).assertTextContains("Drill")
    assertTrue(registry.launched.none { it is ActivityResultContracts.TakePicture })
  }

  @Test
  fun permissionDialog_openSettingsShowsTheAppSettings() {
    var dismissed = false
    composeTestRule.setContent { CameraPermissionDialog(onDismiss = { dismissed = true }) }

    node(CreateListingScreenTags.CAMERA_PERMISSION_SETTINGS).performClick()

    val intent = shadowOf(context as Application).nextStartedActivity
    assertEquals(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, intent.action)
    assertEquals("package:${context.packageName}", intent.dataString)
    assertTrue(dismissed)
  }

  @Test
  fun takingPhoto_withoutCameraApp_showsMessage() {
    grantCameraPermission()
    val registry = FakePickerRegistry()
    registry.results.add(ActivityNotFoundException())
    setContentWithPicker(registry)

    node(CreateListingScreenTags.TAKE_PHOTO).performClick()

    assertEquals("No camera app found", ShadowToast.getTextOfLatestToast())
    node(CreateListingScreenTags.photo(0)).assertDoesNotExist()
  }

  private fun writeImage(width: Int, height: Int): Uri {
    val file = File.createTempFile("photo", ".png", context.cacheDir)
    file.outputStream().use {
      Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
          .compress(Bitmap.CompressFormat.PNG, 100, it)
    }
    return Uri.fromFile(file)
  }

  // The thumbnail tests decode real images, which needs Robolectric's native graphics.

  /** Phone photos are several megapixels, so thumbnails are downscaled to save memory. */
  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  fun loadPhotoPreview_downscalesLargePhotos() = runTest {
    val preview =
        loadPhotoPreview(
            context.contentResolver,
            writeImage(2048, 1024),
            StandardTestDispatcher(testScheduler),
        )

    assertNotNull(preview)
    assertEquals(PHOTO_PREVIEW_MAX_SIZE, preview!!.width)
    assertEquals(PHOTO_PREVIEW_MAX_SIZE / 2, preview.height)
  }

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  fun loadPhotoPreview_keepsSmallPhotosAtTheirSize() = runTest {
    val preview =
        loadPhotoPreview(
            context.contentResolver,
            writeImage(100, 60),
            StandardTestDispatcher(testScheduler),
        )

    assertEquals(100, preview?.width)
    assertEquals(60, preview?.height)
  }

  /** A photo can become unreadable after being picked (deleted, or its permission revoked). */
  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  fun loadPhotoPreview_returnsNullForUnreadablePhoto() = runTest {
    val missing = Uri.fromFile(File(context.cacheDir, "does-not-exist.png"))

    assertNull(
        loadPhotoPreview(context.contentResolver, missing, StandardTestDispatcher(testScheduler))
    )
  }

  /** The other PhotoPicker tests pass a fake preview; this one covers the default loader. */
  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  fun photoPicker_showsThumbnailLoadedFromPhoto() {
    val photo = writeImage(64, 64)
    composeTestRule.setContent {
      PhotoPicker(
          photos = listOf(photo),
          onAddPhotos = {},
          onTakePhoto = {},
          onRetakePhoto = {},
          onRemovePhoto = {},
      )
    }

    // The thumbnail is decoded off the main thread, so wait for the image to appear.
    composeTestRule.waitUntil(timeoutMillis = 5_000) {
      composeTestRule
          .onAllNodes(hasContentDescription(context.getString(R.string.listing_photo_number, 1)))
          .fetchSemanticsNodes()
          .isNotEmpty()
    }
    composeTestRule
        .onNodeWithContentDescription(context.getString(R.string.listing_photo_number, 1))
        .assertIsDisplayed()
  }

  /**
   * @param failure thrown instead of saving the listing.
   * @param hang never answers, leaving the screen creating.
   */
  private class RecordingListingRepository(
      private val failure: Exception? = null,
      private val hang: Boolean = false,
  ) : ListingRepository {
    var received: Listing? = null

    override suspend fun createListing(listing: Listing): Listing {
      received = listing
      failure?.let { throw it }
      if (hang) awaitCancellation()
      // Like the real repository, returns where the photos were uploaded.
      val uploaded = listing.images.indices.map { "listings/owner/listing-1/images/$it" }
      return when (listing) {
        is ItemListing ->
            listing.copy(listingId = "listing-1", images = emptyList(), imagePaths = uploaded)
        is ServiceListing ->
            listing.copy(listingId = "listing-1", images = emptyList(), imagePaths = uploaded)
      }
    }

    override fun newListingId(): String = "listing-1"

    override suspend fun publishListing(listingId: String, listing: Listing) =
        error("Not used here")

    override suspend fun getMyListings(): Result<Fetched<List<Listing>>> =
        Result.success(Fetched(emptyList(), isFromCache = false))

    override suspend fun getListingsByOwner(ownerUid: String): Result<List<Listing>> =
        Result.success(emptyList())

    override suspend fun getAllListings(): Result<List<Listing>> = Result.success(emptyList())

    override suspend fun getListing(listingId: String): Result<Listing> = error("Not used here")

    override fun observeListing(listingId: String): Flow<ObservedListing> = error("Not used here")

    override suspend fun updateListing(listing: Listing, base: Listing?): Listing =
        error("Not used here")

    override suspend fun deleteListing(listingId: String): Result<Unit> = error("Not used here")

    override suspend fun setPaused(listingId: String, paused: Boolean): Result<Unit> =
        error("Not used here")

    override suspend fun applyQueuedEdit(base: Listing, edit: Listing): Result<Unit> =
        error("Not used here")

    override suspend fun loadListingImage(imagePath: String) = ByteArray(0)
  }

  // Availability

  private val TODAY = LocalDate.of(2026, 11, 10)

  private fun availabilityField() = node(CreateListingScreenTags.AVAILABILITY_FIELD)

  @Test
  fun availability_asksForDays_untilSomeAreChosen() {
    composeTestRule.setContent {
      CreateListingContent(
          uiState = ListingFormUiState(today = TODAY),
          actions = ListingFormActions(),
      )
    }

    availabilityField()
        .assertTextContains(context.getString(R.string.listing_form_availability_placeholder))
  }

  @Test
  fun availability_showsTheChosenDays() {
    val days =
        setOf(LocalDate.of(2026, 11, 13), LocalDate.of(2026, 11, 14), LocalDate.of(2026, 11, 28))
    composeTestRule.setContent {
      CreateListingContent(
          uiState = ListingFormUiState(today = TODAY, availableDates = days),
          actions = ListingFormActions(),
      )
    }

    availabilityField().assertTextContains("13–14, 28 Nov")
  }

  @Test
  fun availability_listsTheBookedDays_onlyWhenThereAreSome() {
    var uiState by mutableStateOf(ListingFormUiState(today = TODAY))
    composeTestRule.setContent {
      CreateListingContent(uiState = uiState, actions = ListingFormActions())
    }
    node(CreateListingScreenTags.BOOKED_DAYS).assertDoesNotExist()

    uiState =
        uiState.copy(bookedDates = setOf(LocalDate.of(2026, 11, 20), LocalDate.of(2026, 11, 21)))

    node(CreateListingScreenTags.BOOKED_DAYS)
        .performScrollTo()
        .assertTextEquals("Booked by renters: 20–21 Nov. These days cannot be offered again.")
  }

  @Test
  fun inTheCalendar_aBookedDayCannotBeChosen() {
    val booked = LocalDate.of(2026, 11, 12)
    var chosen: Set<LocalDate>? = null
    composeTestRule.setContent {
      CreateListingContent(
          uiState = ListingFormUiState(today = TODAY, bookedDates = setOf(booked)),
          actions = ListingFormActions(onAvailableDatesChange = { chosen = it }),
      )
    }

    availabilityField().performScrollTo().performClick()
    node(AvailabilityCalendarTags.day(booked)).performClick()

    assertEquals(null, chosen)
    node(AvailabilityCalendarTags.legend(CalendarDayState.BOOKED)).assertExists()
  }

  @Test
  fun tappingAvailability_opensTheCalendar_andAChosenDayReachesTheForm() {
    // Today can always be chosen, and is in the month the calendar opens on.
    val today = LocalDate.of(2026, 11, 10)
    val viewModel = setContent(today = { today })

    availabilityField().performScrollTo().performClick()
    node(AvailabilityCalendarSheetTags.TITLE)
        .assertTextEquals(context.getString(R.string.listing_form_availability_item_title))
    node(AvailabilityCalendarTags.day(today)).performClick()

    assertEquals(setOf(today), viewModel.uiState.value.availableDates)
  }

  @Test
  fun availability_isNamedForTalkBack() {
    composeTestRule.setContent {
      CreateListingContent(
          uiState = ListingFormUiState(today = TODAY),
          actions = ListingFormActions(),
      )
    }

    availabilityField()
        .assertContentDescriptionEquals("Availability: Choose the days it is available")
  }

  @Test
  fun availability_tellsTalkBackTheChosenDays() {
    val days = setOf(LocalDate.of(2026, 11, 13), LocalDate.of(2026, 11, 14))
    composeTestRule.setContent {
      CreateListingContent(
          uiState = ListingFormUiState(today = TODAY, availableDates = days),
          actions = ListingFormActions(),
      )
    }

    availabilityField().assertContentDescriptionEquals("Availability: 13–14 Nov")
  }

  @Test
  fun availability_cannotBeOpenedWhileSaving() {
    composeTestRule.setContent {
      CreateListingContent(
          uiState = ListingFormUiState(today = TODAY, isSaving = true),
          actions = ListingFormActions(),
      )
    }

    availabilityField().assertIsNotEnabled().performClick()

    node(AvailabilityCalendarSheetTags.TITLE).assertDoesNotExist()
  }

  @Test
  fun aService_isAskedWhenItCanBeOffered() {
    setContent()

    node(CreateListingScreenTags.TYPE_SERVICE).performClick()
    availabilityField().performScrollTo().performClick()

    node(AvailabilityCalendarSheetTags.TITLE)
        .assertTextEquals(context.getString(R.string.listing_form_availability_service_title))
  }

  // Max rental days (#260)

  private fun rentalDaysField() = node(CreateListingScreenTags.MAX_RENTAL_DAYS_FIELD)

  private fun setForm(
      uiState: ListingFormUiState = ListingFormUiState(today = TODAY),
      actions: ListingFormActions = ListingFormActions(),
  ) = composeTestRule.setContent { CreateListingContent(uiState = uiState, actions = actions) }

  @Test
  fun itemForm_showsTheMaxRentalDaysField_withItsLabelAndPlaceholder() {
    setForm()

    rentalDaysField().performScrollTo().assertIsDisplayed()
    composeTestRule
        .onNodeWithText(context.getString(R.string.listing_max_rental_days_label).uppercase())
        .assertExists()
    composeTestRule
        .onNodeWithText(context.getString(R.string.listing_max_rental_days_placeholder))
        .assertExists()
  }

  @Test
  fun serviceForm_hasNoMaxRentalDaysField() {
    setForm(ListingFormUiState(today = TODAY, type = ListingType.SERVICE))

    rentalDaysField().assertDoesNotExist()
  }

  @Test
  fun maxRentalDaysField_showsTheValueFromTheState() {
    setForm(ListingFormUiState(today = TODAY, maxRentalDays = "7"))

    rentalDaysField()
        .assert(
            SemanticsMatcher.expectValue(SemanticsProperties.EditableText, AnnotatedString("7"))
        )
  }

  @Test
  fun typingInMaxRentalDays_reportsTheText() {
    var typed: String? = null
    setForm(actions = ListingFormActions(onMaxRentalDaysChange = { typed = it }))

    rentalDaysField().performScrollTo().performTextInput("14")

    assertEquals("14", typed)
  }

  @Test
  fun leavingMaxRentalDays_reportsIt() {
    var left = 0
    setForm(actions = ListingFormActions(onMaxRentalDaysFieldLeft = { left++ }))

    rentalDaysField().performScrollTo().performClick()
    assertEquals(0, left)
    node(CreateListingScreenTags.TITLE_FIELD).performScrollTo().performClick()

    assertEquals(1, left)
  }

  @Test
  fun maxRentalDaysError_followsTheState_andNamesTheLimit() {
    val invalid = ListingFormUiState(today = TODAY, maxRentalDays = "0")
    var uiState by mutableStateOf(invalid.copy(maxRentalDaysTouched = true))
    composeTestRule.setContent {
      CreateListingContent(uiState = uiState, actions = ListingFormActions())
    }

    node(CreateListingScreenTags.MAX_RENTAL_DAYS_ERROR)
        .performScrollTo()
        .assertTextEquals(
            context.getString(R.string.listing_max_rental_days_error, MAX_RENTAL_DAYS)
        )

    uiState = invalid

    node(CreateListingScreenTags.MAX_RENTAL_DAYS_ERROR).assertDoesNotExist()
  }

  @Test
  fun screen_sendsTheMaxRentalDaysToTheViewModel() {
    val viewModel = setContent()

    rentalDaysField().performScrollTo().performTextInput("7")
    node(CreateListingScreenTags.TITLE_FIELD).performScrollTo().performClick()

    assertEquals("7", viewModel.uiState.value.maxRentalDays)
    assertTrue(viewModel.uiState.value.maxRentalDaysTouched)
  }
}
