// Co-authored-by: Claude Code (Claude Opus 5.5, Claude Sonnet 5.5, Claude Fable 5.2)
// Co-authored-by: Copilot (Auto)
package com.android.polybazaar.listing.ui

import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.android.polybazaar.R
import com.android.polybazaar.auth.ui.AuthCard
import com.android.polybazaar.auth.ui.AuthPrimaryButton
import com.android.polybazaar.booking.model.formatRuns
import com.android.polybazaar.booking.model.groupIntoRuns
import com.android.polybazaar.booking.ui.AvailabilityCalendarSheet
import com.android.polybazaar.booking.ui.CalendarDayState
import com.android.polybazaar.error.ui.message
import com.android.polybazaar.listing.model.Listing
import com.android.polybazaar.listing.model.ListingCategory
import com.android.polybazaar.listing.model.ListingRules.MAX_DESCRIPTION_LENGTH
import com.android.polybazaar.listing.model.ListingRules.MAX_PRICE
import com.android.polybazaar.listing.model.ListingRules.MAX_REFUND_VALUE
import com.android.polybazaar.listing.model.ListingRules.MAX_RENTAL_DAYS
import com.android.polybazaar.listing.model.ListingRules.MAX_TITLE_LENGTH
import com.android.polybazaar.listing.model.ListingType
import com.android.polybazaar.listing.model.formatAmountLimit
import com.android.polybazaar.listing.viewmodel.ListingFormUiState
import com.android.polybazaar.listing.viewmodel.ListingFormViewModel
import com.android.polybazaar.map.model.Coordinates
import com.android.polybazaar.ui.theme.LargeFontScale
import com.android.polybazaar.ui.theme.appBody
import com.android.polybazaar.ui.theme.appCaption
import com.android.polybazaar.ui.theme.appCardTitle
import com.android.polybazaar.ui.theme.appFine
import com.android.polybazaar.ui.theme.appHeading
import com.android.polybazaar.ui.theme.appNote
import java.time.LocalDate
import kotlinx.coroutines.Dispatchers

object CreateListingScreenTags {
  const val SCREEN = "create_listing_screen"
  const val TYPE_SERVICE = "create_listing_type_service"
  const val TYPE_ITEM = "create_listing_type_item"
  const val PHOTO_PICKER = "create_listing_photo_picker"
  const val ADD_PHOTO = "create_listing_add_photo"
  const val TAKE_PHOTO = "create_listing_take_photo"
  const val PHOTO_ERROR = "create_listing_photo_error"
  const val CAMERA_PERMISSION_DIALOG = "create_listing_camera_permission_dialog"
  const val CAMERA_PERMISSION_CANCEL = "create_listing_camera_permission_cancel"
  const val CAMERA_PERMISSION_SETTINGS = "create_listing_camera_permission_settings"

  fun photo(index: Int) = "create_listing_photo_$index"

  fun removePhoto(index: Int) = "create_listing_remove_photo_$index"

  /** A saved photo of an edited listing, by its index among the saved photos. */
  fun storedPhoto(index: Int) = "create_listing_stored_photo_$index"

  fun removeStoredPhoto(index: Int) = "create_listing_remove_stored_photo_$index"

  const val TITLE_FIELD = "create_listing_title_field"
  const val TITLE_ERROR = "create_listing_title_error"
  const val TITLE_COUNTER = "create_listing_title_counter"
  const val DESCRIPTION_FIELD = "create_listing_description_field"
  const val DESCRIPTION_ERROR = "create_listing_description_error"
  const val DESCRIPTION_COUNTER = "create_listing_description_counter"
  const val PRICE_LABEL = "create_listing_price_label"
  const val PRICE_FIELD = "create_listing_price_field"
  const val PRICE_ERROR = "create_listing_price_error"
  const val PRICE_HINT = "create_listing_price_hint"
  const val REFUND_FIELD = "create_listing_refund_field"
  const val REFUND_ERROR = "create_listing_refund_error"
  const val REFUND_HELP_ICON = "create_listing_refund_help_icon"
  const val REFUND_HELP_DIALOG = "create_listing_refund_help_dialog"
  const val REFUND_HELP_DISMISS = "create_listing_refund_help_dismiss"
  const val MAX_RENTAL_DAYS_FIELD = "create_listing_max_rental_days_field"
  const val MAX_RENTAL_DAYS_ERROR = "create_listing_max_rental_days_error"
  const val CATEGORY_FIELD = "create_listing_category_field"
  const val CATEGORY_ERROR = "create_listing_category_error"
  const val AVAILABILITY_FIELD = "create_listing_availability_field"
  const val BOOKED_DAYS = "create_listing_booked_days"
  const val ERROR_MESSAGE = "create_listing_error_message"
  const val CREATE_BUTTON = "create_listing_create_button"

  fun categoryOption(category: ListingCategory) = "create_listing_category_option_${category.id}"
}

/** Form texts that differ between items and services. */
private data class ListingFormTexts(
    val titlePlaceholder: String,
    val descriptionPlaceholder: String,
    val priceLabel: String,
)

@Composable
private fun formTextsFor(type: ListingType): ListingFormTexts =
    when (type) {
      ListingType.ITEM ->
          ListingFormTexts(
              titlePlaceholder = stringResource(R.string.listing_item_title_placeholder),
              descriptionPlaceholder =
                  stringResource(R.string.listing_item_description_placeholder),
              priceLabel = stringResource(R.string.listing_price_per_day),
          )
      ListingType.SERVICE ->
          ListingFormTexts(
              titlePlaceholder = stringResource(R.string.listing_service_title_placeholder),
              descriptionPlaceholder =
                  stringResource(R.string.listing_service_description_placeholder),
              priceLabel = stringResource(R.string.listing_price_per_hour),
          )
    }

/** What the user can do in the listing form, on the "Create listing" and "Edit listing" screens. */
class ListingFormActions(
    val onTypeSelected: (ListingType) -> Unit = {},
    val onTitleChange: (String) -> Unit = {},
    val onDescriptionChange: (String) -> Unit = {},
    val onPriceChange: (String) -> Unit = {},
    val onPriceFieldLeft: () -> Unit = {},
    val onRefundValueChange: (String) -> Unit = {},
    val onRefundFieldLeft: () -> Unit = {},
    val onMaxRentalDaysChange: (String) -> Unit = {},
    /** The max rental days field lost focus: a value out of range is flagged from then on. */
    val onMaxRentalDaysFieldLeft: () -> Unit = {},
    val onCategorySelected: (ListingCategory) -> Unit = {},
    /** Replaces the days the listing is offered on. */
    val onAvailableDatesChange: (Set<LocalDate>) -> Unit = {},
    val onPhotosPicked: (List<Uri>) -> Unit = {},
    val onPhotoRemoved: (Uri) -> Unit = {},
    /** Removes a saved photo of the edited listing, given its Storage path. */
    val onStoredPhotoRemoved: (String) -> Unit = {},
    /** Asks for the saved photo at this Storage path to be downloaded, for its thumbnail. */
    val onStoredPhotoShown: (String) -> Unit = {},
    /** Returns the URI the camera app writes the photo to, or null when none can be created. */
    val startTakingPhoto: (retakeIndex: Int?) -> Uri? = { null },
    val finishTakingPhoto: (saved: Boolean) -> Unit = {},
    /** Sets the location to the point confirmed on the map. */
    val onConfirmLocation: (Coordinates) -> Unit = {},
    val onLocationNameChange: (String) -> Unit = {},
    /** The location's name field lost focus: a missing name is flagged from then on. */
    val onLocationNameFieldLeft: () -> Unit = {},
    val onClearLocation: () -> Unit = {},
    /** Asks for the lender's position, for the map picker to open there. */
    val onLocateLender: () -> Unit = {},
    val onSave: () -> Unit = {},
)

/** The form actions wired to [viewModel]. */
internal fun listingFormActions(viewModel: ListingFormViewModel) =
    ListingFormActions(
        onTypeSelected = viewModel::selectType,
        onTitleChange = viewModel::updateTitle,
        onDescriptionChange = viewModel::updateDescription,
        onPriceChange = viewModel::updatePrice,
        onPriceFieldLeft = viewModel::leavePriceField,
        onRefundValueChange = viewModel::updateRefundValue,
        onRefundFieldLeft = viewModel::leaveRefundField,
        onMaxRentalDaysChange = viewModel::updateMaxRentalDays,
        onMaxRentalDaysFieldLeft = viewModel::leaveMaxRentalDaysField,
        onCategorySelected = viewModel::selectCategory,
        onAvailableDatesChange = viewModel::updateAvailableDates,
        onPhotosPicked = viewModel::addPhotos,
        onPhotoRemoved = viewModel::removePhoto,
        onStoredPhotoRemoved = viewModel::removeStoredPhoto,
        onStoredPhotoShown = viewModel::loadStoredPhoto,
        startTakingPhoto = viewModel::startTakingPhoto,
        finishTakingPhoto = viewModel::finishTakingPhoto,
        onConfirmLocation = viewModel::setLocationPoint,
        onLocationNameChange = viewModel::updateLocationName,
        onLocationNameFieldLeft = viewModel::leaveLocationNameField,
        onClearLocation = viewModel::clearLocation,
        onLocateLender = viewModel::locateLender,
        onSave = viewModel::save,
    )

/**
 * "Create listing" screen.
 *
 * @param onListingCreated called once the listing has been saved.
 * @param onListingQueued called once the listing, created offline, has been kept as a draft.
 */
@Composable
fun CreateListingScreen(
    listingViewModel: ListingFormViewModel,
    onListingCreated: (Listing) -> Unit = {},
    onListingQueued: () -> Unit = {},
) {
  // Collected without dispatching, so each keystroke reaches the text fields before the next
  // one: a field that lags behind its input can jump its cursor or drop characters.
  val uiState by listingViewModel.uiState.collectAsState(context = Dispatchers.Main.immediate)
  val actions = remember(listingViewModel) { listingFormActions(listingViewModel) }
  // Each reads the ViewModel again: whoever else watches it may have handled the outcome already.
  LaunchedEffect(uiState.savedListing) {
    listingViewModel.uiState.value.savedListing?.let { createdListing ->
      onListingCreated(createdListing)
      // Handled, so recreating the screen (on rotation, say) must not handle it again.
      listingViewModel.clearSavedListing()
    }
  }
  LaunchedEffect(uiState.isQueued) {
    if (listingViewModel.uiState.value.isQueued) {
      onListingQueued()
      listingViewModel.clearQueued()
    }
  }

  CreateListingContent(uiState = uiState, actions = actions)
}

/**
 * "Create listing" form, drawn from [uiState]. The fields shown depend on the selected
 * [ListingType]: items get a daily price and a refund value, services an hourly price.
 *
 * @param actions called when the user edits the form, adds photos or creates the listing.
 * @param locationMap the location picker's map, replaced in tests.
 */
@Composable
fun CreateListingContent(
    uiState: ListingFormUiState,
    actions: ListingFormActions,
    locationMap: ListingLocationMap = DefaultListingLocationMap,
) {
  val errorScroll = rememberListingErrorScroll(uiState, actions.onSave)
  Column(
      modifier =
          Modifier.fillMaxSize()
              .background(MaterialTheme.colorScheme.background)
              .safeDrawingPadding()
              .verticalScroll(rememberScrollState())
              .testTag(CreateListingScreenTags.SCREEN)
  ) {
    CreateListingHeader()
    ListingTypeSelector(selected = uiState.type, onSelect = actions.onTypeSelected)
    AuthCard {
      ListingPhotosField(
          photos = uiState.photos,
          actions = actions,
          // The repository is still reading these photos, so none may be removed or replaced.
          enabled = !uiState.isSaving,
          showError = uiState.showPhotoError,
      )
      ListingDetailsFields(
          uiState = uiState,
          actions = actions,
          errorScroll = errorScroll,
          locationMap = locationMap,
      )
    }
    CreateListingFooter(uiState = uiState, onCreate = errorScroll::save)
  }
}

@Composable
private fun CreateListingHeader() {
  Column(
      modifier = Modifier.padding(horizontal = 18.dp, vertical = 10.dp),
      verticalArrangement = Arrangement.spacedBy(2.dp),
  ) {
    Text(
        text = stringResource(R.string.listing_create_eyebrow),
        color = MaterialTheme.colorScheme.primary,
        style = LocalTextStyle.current.merge(MaterialTheme.typography.appFine),
        fontWeight = FontWeight.SemiBold,
    )
    Text(
        text = stringResource(R.string.nav_create_listing),
        color = MaterialTheme.colorScheme.onSurface,
        style = LocalTextStyle.current.merge(MaterialTheme.typography.appHeading),
        fontWeight = FontWeight.Bold,
    )
  }
}

/**
 * "What would you like to offer?" with a choice between a service and an item.
 *
 * @param enabled false when the type is locked, as for a saved listing: the other type is then
 *   faded and cannot be selected.
 */
@Composable
internal fun ListingTypeSelector(
    selected: ListingType,
    onSelect: (ListingType) -> Unit,
    enabled: Boolean = true,
    label: String = stringResource(R.string.listing_offer_question),
) {
  Text(
      text = label,
      color = MaterialTheme.colorScheme.onSurface,
      style = LocalTextStyle.current.merge(MaterialTheme.typography.appBody),
      fontWeight = FontWeight.SemiBold,
      modifier = Modifier.padding(horizontal = 18.dp, vertical = 6.dp),
  )
  val service: @Composable (Modifier) -> Unit = { modifier ->
    TypeOption(
        title = stringResource(R.string.listing_offer_service),
        subtitle = stringResource(R.string.listing_offer_service_help),
        icon = R.drawable.ic_service,
        selected = selected == ListingType.SERVICE,
        enabled = enabled,
        onClick = { onSelect(ListingType.SERVICE) },
        tag = CreateListingScreenTags.TYPE_SERVICE,
        modifier = modifier,
    )
  }
  val item: @Composable (Modifier) -> Unit = { modifier ->
    TypeOption(
        title = stringResource(R.string.listing_offer_item),
        subtitle = stringResource(R.string.listing_offer_item_help),
        icon = R.drawable.ic_item,
        selected = selected == ListingType.ITEM,
        enabled = enabled,
        onClick = { onSelect(ListingType.ITEM) },
        tag = CreateListingScreenTags.TYPE_ITEM,
        modifier = modifier,
    )
  }
  // With large text, side by side cards are too narrow: their subtitles wrap word by word.
  if (LocalDensity.current.fontScale >= LargeFontScale) {
    Column(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      service(Modifier.fillMaxWidth())
      item(Modifier.fillMaxWidth())
    }
  } else {
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      service(Modifier.weight(1f))
      item(Modifier.weight(1f))
    }
  }
}

/**
 * Title, description, price, category, for items the refund value and the max rental days, the
 * available days and the location.
 *
 * @param priceHint shown under the price, such as when a price change only applies to new bookings.
 */
@Composable
internal fun ListingDetailsFields(
    uiState: ListingFormUiState,
    actions: ListingFormActions,
    errorScroll: ListingErrorScroll,
    priceHint: String? = null,
    locationMap: ListingLocationMap = DefaultListingLocationMap,
) {
  val texts = formTextsFor(uiState.type)
  FormField(
      label = stringResource(R.string.listing_title_label),
      modifier = with(errorScroll) { Modifier.scrollToError(InvalidListingField.TITLE) },
      counter =
          stringResource(
              R.string.common_count_format,
              uiState.title.length,
              MAX_TITLE_LENGTH,
          ),
      counterTag = CreateListingScreenTags.TITLE_COUNTER,
  ) {
    FormTextField(
        value = uiState.title,
        onValueChange = actions.onTitleChange,
        placeholder = texts.titlePlaceholder,
        tag = CreateListingScreenTags.TITLE_FIELD,
    )
  }
  if (uiState.showTitleError) {
    FieldError(
        text = stringResource(R.string.listing_title_required),
        tag = CreateListingScreenTags.TITLE_ERROR,
    )
  }
  FormField(
      label = stringResource(R.string.listing_description_label),
      modifier = with(errorScroll) { Modifier.scrollToError(InvalidListingField.DESCRIPTION) },
      counter =
          stringResource(
              R.string.common_count_format,
              uiState.description.length,
              MAX_DESCRIPTION_LENGTH,
          ),
      counterTag = CreateListingScreenTags.DESCRIPTION_COUNTER,
  ) {
    FormTextField(
        value = uiState.description,
        onValueChange = actions.onDescriptionChange,
        placeholder = texts.descriptionPlaceholder,
        tag = CreateListingScreenTags.DESCRIPTION_FIELD,
        singleLine = false,
        minHeight = 72.dp,
    )
  }
  if (uiState.showDescriptionError) {
    FieldError(
        text = stringResource(R.string.listing_description_required),
        tag = CreateListingScreenTags.DESCRIPTION_ERROR,
    )
  }
  PriceAndCategoryRow(
      uiState = uiState,
      actions = actions,
      priceLabel = texts.priceLabel,
      errorScroll = errorScroll,
  )
  if (!uiState.showPriceError && priceHint != null) {
    Text(
        text = priceHint,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        style = LocalTextStyle.current.merge(MaterialTheme.typography.appCaption),
        modifier = Modifier.testTag(CreateListingScreenTags.PRICE_HINT),
    )
  }
  if (uiState.type == ListingType.ITEM) {
    RefundValueField(
        value = uiState.refundValue,
        onValueChange = actions.onRefundValueChange,
        showError = uiState.showRefundError,
        onFocusLost = actions.onRefundFieldLeft,
        modifier = with(errorScroll) { Modifier.scrollToError(InvalidListingField.REFUND) },
    )
    MaxRentalDaysField(
        value = uiState.maxRentalDays,
        onValueChange = actions.onMaxRentalDaysChange,
        showError = uiState.showRentalDaysError,
        onFocusLost = actions.onMaxRentalDaysFieldLeft,
        modifier = with(errorScroll) { Modifier.scrollToError(InvalidListingField.RENTAL_DAYS) },
    )
  }
  AvailabilityField(
      type = uiState.type,
      availableDates = uiState.availableDates,
      bookedDates = uiState.bookedDates,
      today = uiState.today,
      onChange = actions.onAvailableDatesChange,
      // Not while saving: an edit form then shows the listing as saved, and would lose the change.
      enabled = uiState.canEdit && !uiState.isSaving,
  )
  ListingLocationField(
      uiState = uiState,
      actions = actions,
      map = locationMap,
      modifier = with(errorScroll) { Modifier.scrollToError(InvalidListingField.LOCATION) },
  )
}

/**
 * The days the listing is offered on, written as "13–16, 28–29 Nov". Tapping the field opens the
 * calendar to choose them. Optional: without any day, the listing cannot be requested yet. The days
 * renters booked ([bookedDates]) are listed under it, and marked in the calendar where they cannot
 * be chosen (#399).
 */
@Composable
private fun AvailabilityField(
    type: ListingType,
    availableDates: Set<LocalDate>,
    bookedDates: Set<LocalDate>,
    today: LocalDate,
    onChange: (Set<LocalDate>) -> Unit,
    enabled: Boolean,
) {
  var isChoosing by rememberSaveable { mutableStateOf(false) }
  val shape = RoundedCornerShape(14.dp)
  val label = stringResource(R.string.listing_form_availability_label)
  val days =
      formatRuns(groupIntoRuns(availableDates)).ifEmpty {
        stringResource(R.string.listing_form_availability_placeholder)
      }
  val description = stringResource(R.string.listing_form_availability_description, label, days)
  FormField(label = label) {
    Row(
        modifier =
            Modifier.fillMaxWidth()
                .heightIn(min = FormFieldMinHeight)
                // Faded while it cannot be opened, as the type selector is.
                .alpha(if (enabled) 1f else 0.45f)
                .background(MaterialTheme.colorScheme.background, shape)
                .border(1.dp, MaterialTheme.colorScheme.outline, shape)
                .clickable(enabled = enabled, role = Role.Button) { isChoosing = true }
                // TalkBack reads "Availability" before the days: the label above is not part of
                // the button. The days are in the description too, since a description is read
                // instead of the text inside the button.
                .semantics { contentDescription = description }
                .padding(horizontal = 12.dp, vertical = 12.dp)
                .testTag(CreateListingScreenTags.AVAILABILITY_FIELD),
        verticalAlignment = Alignment.CenterVertically,
    ) {
      Text(
          text = days,
          color =
              if (availableDates.isEmpty()) MaterialTheme.colorScheme.onSurfaceVariant
              else MaterialTheme.colorScheme.onSurface,
          style = formFieldTextStyle,
          // Days scattered over many months make a long text; the calendar shows them all.
          maxLines = 2,
          overflow = TextOverflow.Ellipsis,
          modifier = Modifier.weight(1f),
      )
      Icon(
          painter = painterResource(R.drawable.ic_calendar),
          contentDescription = null,
          tint = MaterialTheme.colorScheme.onSurfaceVariant,
          modifier = Modifier.size(16.dp),
      )
    }
    if (bookedDates.isNotEmpty()) {
      Text(
          text =
              stringResource(
                  R.string.listing_form_booked_days,
                  formatRuns(groupIntoRuns(bookedDates)),
              ),
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          style = LocalTextStyle.current.merge(MaterialTheme.typography.appCaption),
          lineHeight = 17.sp,
          modifier = Modifier.testTag(CreateListingScreenTags.BOOKED_DAYS),
      )
    }
  }
  if (isChoosing) {
    AvailabilityCalendarSheet(
        title =
            stringResource(
                if (type == ListingType.ITEM) R.string.listing_form_availability_item_title
                else R.string.listing_form_availability_service_title
            ),
        selection = availableDates,
        today = today,
        onSelectionChange = onChange,
        onDismiss = { isChoosing = false },
        marks = bookedDates.associateWith { CalendarDayState.BOOKED },
    )
  }
}

/**
 * The price and the category side by side, each with its error under it (#710), so an error never
 * sits under the other field.
 */
@Composable
private fun PriceAndCategoryRow(
    uiState: ListingFormUiState,
    actions: ListingFormActions,
    priceLabel: String,
    errorScroll: ListingErrorScroll,
) {
  Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
    FormField(
        label = priceLabel,
        labelTag = CreateListingScreenTags.PRICE_LABEL,
        modifier =
            with(errorScroll) { Modifier.scrollToError(InvalidListingField.PRICE) }.weight(1f),
    ) {
      FormTextField(
          value = uiState.price,
          onValueChange = actions.onPriceChange,
          placeholder = stringResource(R.string.listing_price_placeholder),
          tag = CreateListingScreenTags.PRICE_FIELD,
          keyboardType = KeyboardType.Decimal,
          prefix = stringResource(R.string.listing_currency),
          onFocusLost = actions.onPriceFieldLeft,
      )
      if (uiState.showPriceError) {
        FieldError(
            text =
                stringResource(
                    R.string.listing_price_range_error,
                    formatAmountLimit(MAX_PRICE, LocalConfiguration.current.locales[0]),
                ),
            tag = CreateListingScreenTags.PRICE_ERROR,
        )
      }
    }
    FormField(
        label = stringResource(R.string.listing_category_label),
        modifier =
            with(errorScroll) { Modifier.scrollToError(InvalidListingField.CATEGORY) }.weight(1f),
    ) {
      CategoryDropdown(
          selected = uiState.category,
          options = uiState.categories,
          onSelect = actions.onCategorySelected,
      )
      if (uiState.showCategoryError) {
        FieldError(
            text = stringResource(R.string.listing_category_required),
            tag = CreateListingScreenTags.CATEGORY_ERROR,
        )
      }
    }
  }
}

/** The creation error, if any, the "Create listing" button and the closing tagline. */
@Composable
private fun ColumnScope.CreateListingFooter(uiState: ListingFormUiState, onCreate: () -> Unit) {
  uiState.saveError?.let {
    Text(
        text = it.message(),
        color = MaterialTheme.colorScheme.error,
        style = LocalTextStyle.current.merge(MaterialTheme.typography.appCaption),
        modifier =
            Modifier.padding(horizontal = 18.dp).testTag(CreateListingScreenTags.ERROR_MESSAGE),
    )
  }
  AuthPrimaryButton(
      text =
          stringResource(
              if (uiState.isSaving) R.string.listing_creating else R.string.listing_create_button
          ),
      onClick = onCreate,
      enabled = uiState.canAttemptSave,
      modifier =
          Modifier.fillMaxWidth()
              .padding(horizontal = 18.dp, vertical = 10.dp)
              .height(48.dp)
              .testTag(CreateListingScreenTags.CREATE_BUTTON),
  )
  Text(
      text = stringResource(R.string.listing_create_tagline),
      color = MaterialTheme.colorScheme.onSurfaceVariant,
      style = LocalTextStyle.current.merge(MaterialTheme.typography.appCaption),
      modifier = Modifier.align(Alignment.CenterHorizontally).padding(bottom = 16.dp),
  )
}

/** The item-only "Refund value" field, followed by its error when [showError] is set. */
@Composable
private fun RefundValueField(
    value: String,
    onValueChange: (String) -> Unit,
    showError: Boolean,
    onFocusLost: () -> Unit,
    modifier: Modifier = Modifier,
) {
  // Saved, so the explanation stays open when the screen rotates.
  var showHelp by rememberSaveable { mutableStateOf(false) }
  FormField(
      label = stringResource(R.string.listing_refund_label),
      modifier = modifier,
      labelAction = {
        // As small as the label, so the field sits as close to it as the others do. Compose still
        // widens a small clickable's touch area to the minimum 48dp.
        Icon(
            painter = painterResource(R.drawable.ic_help_circle),
            contentDescription = stringResource(R.string.listing_form_refund_help_description),
            tint = MaterialTheme.colorScheme.primary,
            modifier =
                Modifier.padding(start = 4.dp)
                    .size(16.dp)
                    .clip(CircleShape)
                    .clickable(role = Role.Button) { showHelp = true }
                    .testTag(CreateListingScreenTags.REFUND_HELP_ICON),
        )
      },
  ) {
    FormTextField(
        value = value,
        onValueChange = onValueChange,
        placeholder = stringResource(R.string.listing_refund_placeholder),
        tag = CreateListingScreenTags.REFUND_FIELD,
        keyboardType = KeyboardType.Decimal,
        prefix = stringResource(R.string.listing_currency),
        onFocusLost = onFocusLost,
    )
  }
  if (showError) {
    FieldError(
        text =
            stringResource(
                R.string.listing_refund_range_error,
                formatAmountLimit(MAX_REFUND_VALUE, LocalConfiguration.current.locales[0]),
            ),
        tag = CreateListingScreenTags.REFUND_ERROR,
    )
  }
  if (showHelp) RefundValueHelpDialog(onDismiss = { showHelp = false })
}

/**
 * The item-only "Max rental days" field, followed by its error when [showError] is set. Left empty,
 * the item has no limit.
 */
@Composable
private fun MaxRentalDaysField(
    value: String,
    onValueChange: (String) -> Unit,
    showError: Boolean,
    onFocusLost: () -> Unit,
    modifier: Modifier = Modifier,
) {
  FormField(label = stringResource(R.string.listing_max_rental_days_label), modifier = modifier) {
    FormTextField(
        value = value,
        onValueChange = onValueChange,
        placeholder = stringResource(R.string.listing_max_rental_days_placeholder),
        tag = CreateListingScreenTags.MAX_RENTAL_DAYS_FIELD,
        keyboardType = KeyboardType.Number,
        onFocusLost = onFocusLost,
    )
  }
  if (showError) {
    FieldError(
        text = stringResource(R.string.listing_max_rental_days_error, MAX_RENTAL_DAYS),
        tag = CreateListingScreenTags.MAX_RENTAL_DAYS_ERROR,
    )
  }
}

/** Explains what the refund value is; closed with "Got it" or by tapping outside. */
@Composable
private fun RefundValueHelpDialog(onDismiss: () -> Unit) {
  AlertDialog(
      onDismissRequest = onDismiss,
      containerColor = MaterialTheme.colorScheme.surface,
      shape = RoundedCornerShape(20.dp),
      modifier = Modifier.testTag(CreateListingScreenTags.REFUND_HELP_DIALOG),
      title = {
        Text(
            text = stringResource(R.string.listing_form_refund_help_title),
            color = MaterialTheme.colorScheme.onSurface,
            style = LocalTextStyle.current.merge(MaterialTheme.typography.appCardTitle),
            fontWeight = FontWeight.Bold,
        )
      },
      text = {
        Text(
            text = stringResource(R.string.listing_form_refund_help_text),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = LocalTextStyle.current.merge(MaterialTheme.typography.appNote),
            lineHeight = 18.sp,
        )
      },
      confirmButton = {
        TextButton(
            onClick = onDismiss,
            modifier = Modifier.testTag(CreateListingScreenTags.REFUND_HELP_DISMISS),
        ) {
          Text(
              text = stringResource(R.string.listing_form_refund_help_dismiss),
              color = MaterialTheme.colorScheme.primary,
              style = LocalTextStyle.current.merge(MaterialTheme.typography.appBody),
              fontWeight = FontWeight.SemiBold,
          )
        }
      },
  )
}

@Composable
private fun TypeOption(
    title: String,
    subtitle: String,
    icon: Int,
    selected: Boolean,
    onClick: () -> Unit,
    tag: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
  val shape = RoundedCornerShape(16.dp)
  Row(
      modifier =
          modifier
              // A locked type keeps the selected option readable and fades the other.
              .alpha(if (enabled || selected) 1f else 0.45f)
              .background(
                  if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)
                  else MaterialTheme.colorScheme.surface,
                  shape,
              )
              .border(
                  if (selected) 1.5.dp else 1.dp,
                  if (selected) MaterialTheme.colorScheme.primary
                  else MaterialTheme.colorScheme.outline,
                  shape,
              )
              .semantics { this.selected = selected }
              .clickable(enabled = enabled, role = Role.RadioButton, onClick = onClick)
              .padding(12.dp)
              .testTag(tag),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(8.dp),
  ) {
    Icon(
        painter = painterResource(icon),
        contentDescription = null,
        tint =
            if (selected) MaterialTheme.colorScheme.primary
            else MaterialTheme.colorScheme.onSurface,
        modifier = Modifier.size(20.dp),
    )
    Column(modifier = Modifier.weight(1f)) {
      Text(
          text = title,
          color =
              if (selected) MaterialTheme.colorScheme.primary
              else MaterialTheme.colorScheme.onSurface,
          style = LocalTextStyle.current.merge(MaterialTheme.typography.appBody),
          fontWeight = FontWeight.SemiBold,
      )
      Text(
          text = subtitle,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          style = LocalTextStyle.current.merge(MaterialTheme.typography.appFine),
      )
    }
    if (selected) {
      Icon(
          painter = painterResource(R.drawable.ic_check_circle),
          contentDescription = null,
          tint = MaterialTheme.colorScheme.primary,
          modifier = Modifier.size(18.dp),
      )
    }
  }
}

@Preview(showBackground = true, widthDp = 412, heightDp = 924)
@Composable
private fun CreateListingContentPreview() {
  CreateListingContent(
      uiState = ListingFormUiState(today = LocalDate.now()),
      actions = ListingFormActions(),
  )
}
