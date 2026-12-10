// Co-authored-by: Copilot GPT-5.6 Terra
// Co-authored-by: Claude Code (Claude Opus 5.5, Claude Fable 5.2)
// Co-authored-by: Copilot (Auto)
package com.android.polybazaar.listing.viewmodel

import android.net.Uri
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.android.polybazaar.auth.model.AuthRules
import com.android.polybazaar.booking.model.Booking
import com.android.polybazaar.booking.model.BookingRepository
import com.android.polybazaar.booking.model.BookingStatus
import com.android.polybazaar.booking.model.upcomingDays
import com.android.polybazaar.connectivity.model.ConnectivityRepository
import com.android.polybazaar.error.model.AppError
import com.android.polybazaar.error.model.toAppError
import com.android.polybazaar.listing.model.ItemListing
import com.android.polybazaar.listing.model.Listing
import com.android.polybazaar.listing.model.ListingCategory
import com.android.polybazaar.listing.model.ListingFormInput
import com.android.polybazaar.listing.model.ListingLocation
import com.android.polybazaar.listing.model.ListingLocations
import com.android.polybazaar.listing.model.ListingRepository
import com.android.polybazaar.listing.model.ListingRules.MAX_DESCRIPTION_LENGTH
import com.android.polybazaar.listing.model.ListingRules.MAX_LOCATION_NAME_LENGTH
import com.android.polybazaar.listing.model.ListingRules.MAX_PHOTOS
import com.android.polybazaar.listing.model.ListingRules.MAX_PRICE
import com.android.polybazaar.listing.model.ListingRules.MAX_REFUND_VALUE
import com.android.polybazaar.listing.model.ListingRules.MAX_TITLE_LENGTH
import com.android.polybazaar.listing.model.ListingRules.buildListing
import com.android.polybazaar.listing.model.ListingRules.categoriesFor
import com.android.polybazaar.listing.model.ListingRules.formatAmountInput
import com.android.polybazaar.listing.model.ListingRules.isValidPriceInput
import com.android.polybazaar.listing.model.ListingRules.isValidRefundInput
import com.android.polybazaar.listing.model.ListingRules.isValidRentalDaysInput
import com.android.polybazaar.listing.model.ListingRules.parsePrice
import com.android.polybazaar.listing.model.ListingRules.parseRentalDays
import com.android.polybazaar.listing.model.ListingType
import com.android.polybazaar.listing.model.PendingListingChange
import com.android.polybazaar.listing.model.PendingListingQueue
import com.android.polybazaar.listing.model.PhotoStorage
import com.android.polybazaar.listing.model.withDates
import com.android.polybazaar.map.model.Campus
import com.android.polybazaar.map.model.Coordinates
import com.android.polybazaar.map.model.LocationRepository
import com.android.polybazaar.map.model.PlaceNameRepository
import java.time.LocalDate
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * State of the listing form, used both to create a listing and to edit one.
 *
 * @property listingId the listing being edited, or null when creating one.
 * @property price the price as typed, so that "12," stays on screen while the user types "12,50".
 * @property priceTouched whether the user has left the price field.
 * @property saveAttempted whether an invalid form has been submitted, revealing its field errors.
 * @property storedPhotos when editing, the Storage paths of the saved photos the user keeps. They
 *   come before [photos] in the listing, which is the order the repository stores them in.
 * @property photos photos on this device, to upload when the form is saved.
 * @property photosTouched whether the user has removed a photo, like [priceTouched]: a create form
 *   left without a photo is only flagged after that.
 * @property maxRentalDays the item's longest rental, in days, as typed; empty means no limit.
 * @property maxRentalDaysTouched whether the user has left the max rental days field, like
 *   [refundTouched]: a value out of range is flagged after that or an invalid save attempt.
 * @property location where the listing is offered, picked on the map, or null for none.
 * @property locationNameTouched whether the user has left the location's name field, like
 *   [priceTouched]: a missing name is flagged after that or an invalid save attempt.
 * @property locationNameSuggested whether the location's name was suggested for its point (a
 *   campus, or the place found off campus) rather than typed by the lender, so that moving the
 *   point suggests a new one instead of keeping it.
 * @property suggestedPoint where the map picker opens: the chosen location, else the lender's
 *   position once found, else EPFL.
 * @property availableDates the days the owner offers the listing on, chosen in the calendar.
 * @property bookedDates the edited listing's days to come that renters booked (#399). Shown in the
 *   calendar, they can never be offered: [availableDates] never holds one. The form never saves
 *   them, only the booking flow changes them.
 * @property today the day earlier days cannot be offered from, for the calendar to use as well.
 *   Always given, so that building a state never reads the clock.
 * @property isLoading true while the edited listing is being loaded into the form.
 * @property loadError why the edited listing could not be loaded, or null. The form cannot be saved
 *   until a Retry succeeds.
 * @property savedListing the saved listing, until the screen has handled it.
 * @property isQueued true once the listing created offline is kept as a draft to publish later, or
 *   the edit kept to save later (offline, or behind a change still queued), until the screen has
 *   handled it.
 * @property isEditQueued whether the edited listing has an edit made offline and not saved yet,
 *   which the form then shows instead of the listing as stored.
 * @property saveError why the last save failed, or null.
 * @property isSaveErrorUnseen true once a save fails, until the app has told the user, see
 *   [acknowledgeSaveError]: they may have left the create form while it was saving.
 * @property requestsToDecline when above 0, the save is on hold until the lender confirms that this
 *   many waiting requests, which ask for days they no longer offer, will be declined (#402).
 * @property declinesFailed whether the edit in [savedListing] was saved but some of those requests
 *   could not be read or declined, so they still wait; the next edit saved online tries again.
 * @property isOnline whether the device is online, which choosing a location on the map needs.
 *   Followed live, never saved with the form.
 */
data class ListingFormUiState(
    val today: LocalDate,
    val listingId: String? = null,
    val type: ListingType = ListingType.ITEM,
    val title: String = "",
    val description: String = "",
    val price: String = "",
    val refundValue: String = "",
    val priceTouched: Boolean = false,
    val refundTouched: Boolean = false,
    val saveAttempted: Boolean = false,
    val category: ListingCategory? = null,
    val storedPhotos: List<String> = emptyList(),
    val photos: List<Uri> = emptyList(),
    val photosTouched: Boolean = false,
    val maxRentalDays: String = "",
    val maxRentalDaysTouched: Boolean = false,
    val location: ListingLocation? = null,
    val locationNameTouched: Boolean = false,
    val locationNameSuggested: Boolean = false,
    val suggestedPoint: Coordinates = Campus.EPFL.centre,
    val availableDates: Set<LocalDate> = emptySet(),
    val bookedDates: Set<LocalDate> = emptySet(),
    val isLoading: Boolean = false,
    val loadError: AppError? = null,
    val savedListing: Listing? = null,
    val isQueued: Boolean = false,
    val isEditQueued: Boolean = false,
    val isSaving: Boolean = false,
    val saveError: AppError? = null,
    val isSaveErrorUnseen: Boolean = false,
    val requestsToDecline: Int = 0,
    val declinesFailed: Boolean = false,
    val isOnline: Boolean = true,
) {
  /** Whether this form edits a saved listing rather than creating one. */
  val isEditing: Boolean
    get() = listingId != null

  /** A saved listing keeps its type: the security rules refuse to change it. */
  val canChangeType: Boolean
    get() = !isEditing

  /** The listing the form describes, or null while it is incomplete or invalid. */
  val listing: Listing?
    get() =
        buildListing(
            ListingFormInput(
                type = type,
                title = title,
                description = description,
                price = price,
                category = category,
                photos = photos,
                refundValue = refundValue,
                imagePaths = storedPhotos,
                listingId = listingId,
                maxRentalDays = maxRentalDays,
                availableDates = availableDates,
                location = location,
            )
        )

  /** Photos kept and photos added together, which [MAX_PHOTOS] limits. */
  val photoCount: Int
    get() = storedPhotos.size + photos.size

  /**
   * Whether the user can change the form. Not while the edited listing is loading, or after it
   * failed to load: the loaded listing replaces the whole form, so earlier changes would be lost.
   */
  val canEdit: Boolean
    get() = !isLoading && loadError == null

  val canSave: Boolean
    get() = listing != null && canAttemptSave

  val canAttemptSave: Boolean
    get() = !isSaving && canEdit

  val categories: List<ListingCategory>
    get() = categoriesFor(type)

  val showTitleError: Boolean
    get() = saveAttempted && title.isBlank()

  val showDescriptionError: Boolean
    get() = saveAttempted && description.isBlank()

  val showCategoryError: Boolean
    get() = saveAttempted && category?.type != type

  val showPriceError: Boolean
    get() =
        showAmountError(priceTouched || saveAttempted, price) || (saveAttempted && price.isEmpty())

  val showRefundError: Boolean
    get() =
        type == ListingType.ITEM &&
            showAmountError(refundTouched || saveAttempted, refundValue, MAX_REFUND_VALUE)

  /** Like [showRefundError]: an item's max rental days out of range. */
  val showRentalDaysError: Boolean
    get() =
        type == ListingType.ITEM &&
            (maxRentalDaysTouched || saveAttempted) &&
            maxRentalDays.isNotEmpty() &&
            parseRentalDays(maxRentalDays) == null

  /**
   * A chosen location needs a name: until it has one, the form cannot be saved. Like the price, the
   * missing name is flagged once the user has left its field or attempted an invalid save.
   */
  val showLocationNameError: Boolean
    get() = (locationNameTouched || saveAttempted) && location != null && location.name.isBlank()

  /**
   * A listing needs at least one photo: until it has one, the form cannot be saved. Flagged once
   * the user has removed a photo or tried to save, and right away on an edit, since an old listing
   * may have none.
   */
  val showPhotoError: Boolean
    get() = photoCount == 0 && (isEditing || photosTouched || saveAttempted)
}

/** Whether to flag [input] as an invalid amount: only once the user has left a non-empty field. */
private fun showAmountError(touched: Boolean, input: String, max: Double = MAX_PRICE): Boolean =
    touched && input.isNotEmpty() && parsePrice(input, max) == null

/**
 * The form filled with the saved [listing], ready to edit. Its available and booked days before
 * [today] are left out: they can no longer be offered, and the calendar could not show them.
 */
private fun formFor(listing: Listing, today: LocalDate) =
    ListingFormUiState(
        listingId = listing.listingId,
        type = listing.type,
        title = listing.title,
        description = listing.description,
        price = formatAmountInput(listing.price),
        refundValue = (listing as? ItemListing)?.refundValue?.let(::formatAmountInput) ?: "",
        category = listing.category,
        storedPhotos = listing.imagePaths,
        photos = listing.images,
        maxRentalDays = (listing as? ItemListing)?.maxRentalDays?.toString() ?: "",
        location = listing.location,
        suggestedPoint =
            listing.location?.let { Coordinates(it.latitude, it.longitude) } ?: Campus.EPFL.centre,
        availableDates = upcomingDays(listing.availableDates - listing.bookedDates, today),
        bookedDates = upcomingDays(listing.bookedDates, today),
        today = today,
    )

/**
 * Whether this booking is a request still waiting for an answer that asks for a day to come that is
 * not among [offered]: the lender stopped offering it, so the request can never be accepted (#402).
 * Only days to come count, so a finished request, which the rules refuse to decline, never does.
 */
private fun Booking.waitsForDayNotIn(offered: Set<LocalDate>, today: LocalDate): Boolean =
    status == BookingStatus.REQUESTED && upcomingDays(days, today).any { it !in offered }

/**
 * Holds the listing form and saves it through [listingRepository]: creates a listing when
 * [listingId] is null, otherwise loads that listing and saves the changes to it.
 *
 * @param listingId the listing to edit, or null to create one.
 * @param photoStorage keeps the photos taken with the camera until they are uploaded. Give the
 *   create and edit forms different storages: opening a form deletes the photos its storage holds
 *   for other forms.
 * @param savedStateHandle keeps the form when Android kills the app, which can happen while the
 *   camera app is in front. Pass `createSavedStateHandle()` from the factory: a handle made by hand
 *   is not saved by Android.
 * @param locationRepository finds the lender, to open the map picker where they are.
 * @param placeNameRepository names the neighbourhood and town of a point picked off campus, to
 *   suggest it as the location's name.
 * @param connectivityRepository tells whether the device is online, see
 *   [ListingFormUiState.isOnline].
 * @param pendingListingQueue keeps a listing created offline, or an edit made offline, for later.
 * @param bookingRepository reads the edited listing's waiting requests, and declines those asking
 *   for days no longer offered once the edit is saved, see [save].
 * @param today the current day, to leave past available days out of an edited listing.
 */
class ListingFormViewModel(
    private val listingId: String?,
    private val listingRepository: ListingRepository,
    private val photoStorage: PhotoStorage,
    private val savedStateHandle: SavedStateHandle,
    private val locationRepository: LocationRepository,
    private val placeNameRepository: PlaceNameRepository,
    connectivityRepository: ConnectivityRepository,
    private val pendingListingQueue: PendingListingQueue,
    private val bookingRepository: BookingRepository,
    private val today: () -> LocalDate = LocalDate::now,
) : ViewModel() {

  private val _uiState =
      MutableStateFlow(
          savedStateHandle
              .restoreForm(listingId, today())
              .copy(
                  isOnline = connectivityRepository.isOnline.value,
                  isEditQueued = queuedChange()?.edit != null,
              )
      )
  val uiState: StateFlow<ListingFormUiState> = _uiState.asStateFlow()

  /**
   * The downloaded saved photos, by Storage path, for their thumbnails. Kept apart from [uiState]:
   * they are not part of the form, and are too large to save when Android kills the app.
   */
  private val _storedPhotoBytes = MutableStateFlow<Map<String, ByteArray>>(emptyMap())
  val storedPhotoBytes: StateFlow<Map<String, ByteArray>> = _storedPhotoBytes.asStateFlow()

  /** The saved photos being downloaded, so that each is downloaded once at a time. */
  private val photosDownloading = mutableSetOf<String>()

  /** The edited listing as loaded, which an edit made offline starts from, or null until then. */
  private var loadedListing: Listing? = null

  /** The running request for the lender's position, see [locateLender]. */
  private var locateJob: Job? = null

  /** The running request for the name of the picked point's town, see [setLocationPoint]. */
  private var geocodeJob: Job? = null

  /** The running save, see [save]. */
  private var saveJob: Job? = null

  /** The photo the camera app is taking, until it closes. */
  private var pendingPhoto: Uri?
    get() = savedStateHandle[PENDING_PHOTO]
    set(value) {
      savedStateHandle[PENDING_PHOTO] = value
    }

  /**
   * When retaking a photo, the index in [ListingFormUiState.photos] that [pendingPhoto] replaces.
   */
  private var retakeIndex: Int?
    get() = savedStateHandle[RETAKE_INDEX]
    set(value) {
      savedStateHandle[RETAKE_INDEX] = value
    }

  init {
    // Photos of a form the user left are never published, so they are deleted when a form opens.
    // Kept: the photos of this form if it was restored, and the one the camera app is taking.
    photoStorage.deleteAllExcept(_uiState.value.photos + listOfNotNull(pendingPhoto))
    // A restored edit form holds the user's changes, which loading the listing would overwrite.
    if (listingId != null && savedStateHandle.get<Boolean>(LOADED) != true) loadListing()
    viewModelScope.launch {
      connectivityRepository.isOnline.collect { online ->
        _uiState.update { it.copy(isOnline = online) }
      }
    }
  }

  /**
   * Loads the edited listing into the form, for example again after a failure (Retry). Ignored when
   * creating, while a load is running, and once the listing is loaded: loading again would
   * overwrite the user's changes.
   */
  fun loadListing() {
    val id = listingId ?: return
    if (_uiState.value.isLoading || savedStateHandle.get<Boolean>(LOADED) == true) return
    _uiState.update { it.copy(isLoading = true, loadError = null) }
    viewModelScope.launch {
      try {
        listingRepository
            .getListing(id)
            .onSuccess { listing ->
              savedStateHandle[LOADED] = true
              loadedListing = listing
              // The owner's edit made offline, until it is saved, is what they edit again.
              val queuedEdit = queuedChange()?.takeIf { it.ownerUid == listing.ownerUid }?.edit
              // Its booked days come from the listing just read: only bookings change them, and
              // the queue does not keep them (#399).
              val edited = queuedEdit?.let { it.withDates(it.availableDates, listing.bookedDates) }
              updateState {
                formFor(edited ?: listing, today())
                    .copy(
                        isLoading = true,
                        isOnline = it.isOnline,
                        isEditQueued = queuedEdit != null,
                    )
              }
            }
            .onFailure { exception ->
              // Cancellation means the screen was closed: it is not an error to show.
              if (exception is CancellationException) throw exception
              _uiState.update { it.copy(loadError = exception.toAppError()) }
            }
      } finally {
        // Also on cancellation, otherwise the guard above would block every later load.
        _uiState.update { it.copy(isLoading = false) }
      }
    }
  }

  /**
   * Categories differ between items and services, so one that no longer applies is dropped. Ignored
   * when editing, see [ListingFormUiState.canChangeType].
   */
  fun selectType(type: ListingType) {
    if (!_uiState.value.canChangeType) return
    changeForm {
      it.copy(
          type = type,
          category = it.category?.takeIf { category -> category in categoriesFor(type) },
      )
    }
  }

  fun updateTitle(title: String) = changeForm {
    it.copy(title = AuthRules.limitInput(title, MAX_TITLE_LENGTH))
  }

  fun updateDescription(description: String) = changeForm {
    it.copy(description = AuthRules.limitInput(description, MAX_DESCRIPTION_LENGTH))
  }

  /** Ignores input that is not an amount, so the field never shows letters. */
  fun updatePrice(price: String) {
    if (isValidPriceInput(price)) changeForm { it.copy(price = price) }
  }

  fun updateRefundValue(refundValue: String) {
    if (isValidRefundInput(refundValue)) changeForm { it.copy(refundValue = refundValue) }
  }

  fun leavePriceField() = changeForm { it.copy(priceTouched = true) }

  fun leaveRefundField() = changeForm { it.copy(refundTouched = true) }

  /** Ignores input that is not up to three digits, so the field never shows letters. */
  fun updateMaxRentalDays(maxRentalDays: String) {
    if (isValidRentalDaysInput(maxRentalDays)) changeForm { it.copy(maxRentalDays = maxRentalDays) }
  }

  fun leaveMaxRentalDaysField() = changeForm { it.copy(maxRentalDaysTouched = true) }

  fun selectCategory(category: ListingCategory) = changeForm { it.copy(category = category) }

  /** Replaces the days the listing is offered on with those chosen in the calendar. */
  fun updateAvailableDates(days: Set<LocalDate>) = changeForm {
    // A booked day cannot be offered again (#399); the calendar does not let it be chosen either.
    it.copy(availableDates = days - it.bookedDates)
  }

  /**
   * Opens the map picker where the lender is, when the form has no location yet. If their position
   * cannot be read, the picker stays on its suggested point and no error is shown.
   */
  fun locateLender() {
    val state = _uiState.value
    // While the edited listing loads, its location would overwrite the result anyway; and one
    // request at a time, so repeated calls don't stack Play Services requests.
    if (state.location != null || !state.canEdit || locateJob?.isActive == true) return
    locateJob = viewModelScope.launch {
      locationRepository.currentLocation().onSuccess { point ->
        // A location chosen meanwhile is where the picker should open instead.
        updateState { if (it.location == null) it.copy(suggestedPoint = point) else it }
      }
    }
  }

  /**
   * Sets the location to [point] picked on the map. A point on a campus is named after it.
   * Otherwise the name the lender typed for the previous point is kept; a suggested or campus name
   * is not, as it would mislabel the new point. The name is then left blank and the place [point]
   * is in is suggested once found. If it cannot be found, for example offline, the name stays blank
   * for the lender to fill and no error is shown.
   */
  fun setLocationPoint(point: Coordinates) {
    if (!_uiState.value.canEdit) return
    // A town found for an earlier point would name this one wrongly.
    geocodeJob?.cancel()
    val campusName = ListingLocations.campusNameFor(point)
    val previous = _uiState.value.location?.name ?: ""
    val keepTyped =
        previous.isNotBlank() &&
            !_uiState.value.locationNameSuggested &&
            !ListingLocations.isCampusName(previous)
    val name = campusName ?: previous.takeIf { keepTyped } ?: ""
    updateState {
      it.copy(
          location = ListingLocation(point.latitude, point.longitude, name),
          locationNameSuggested = campusName != null,
          suggestedPoint = point,
      )
    }
    if (campusName == null && !keepTyped) suggestTownName(point)
  }

  /** Names the location after the place [point] is in, unless it moved or was named meanwhile. */
  private fun suggestTownName(point: Coordinates) {
    geocodeJob = viewModelScope.launch {
      placeNameRepository.townName(point).onSuccess { town ->
        // Only for the same point, still unnamed: the lender may have moved it meanwhile.
        updateState { state ->
          val location = state.location
          val unnamedSamePoint =
              location != null &&
                  Coordinates(location.latitude, location.longitude) == point &&
                  location.name.isBlank()
          if (unnamedSamePoint) {
            state.copy(location = location.copy(name = town), locationNameSuggested = true)
          } else state
        }
      }
    }
  }

  /**
   * Ignored while no location is set: the name belongs to a point on the map. A town still being
   * looked up is no longer suggested: the lender's name comes first.
   */
  fun updateLocationName(name: String) {
    geocodeJob?.cancel()
    changeForm {
      it.copy(
          location = it.location?.copy(name = AuthRules.limitInput(name, MAX_LOCATION_NAME_LENGTH)),
          locationNameSuggested = false,
      )
    }
  }

  fun leaveLocationNameField() = changeForm { it.copy(locationNameTouched = true) }

  /**
   * Removes the location, so the listing is saved without one. A location picked again later starts
   * without a name error.
   */
  fun clearLocation() {
    geocodeJob?.cancel()
    changeForm {
      it.copy(location = null, locationNameTouched = false, locationNameSuggested = false)
    }
  }

  /**
   * Adds photos picked in the gallery, skipping duplicates and those beyond [MAX_PHOTOS], kept
   * stored photos included.
   */
  fun addPhotos(picked: List<Uri>) {
    // The photos being uploaded are cleared once saved, so a photo added meanwhile would be lost.
    if (_uiState.value.isSaving) return
    changeForm {
      val added = picked.distinct().filterNot { photo -> photo in it.photos }
      it.copy(photos = it.photos + added.take((MAX_PHOTOS - it.photoCount).coerceAtLeast(0)))
    }
  }

  fun removePhoto(photo: Uri) {
    // The repository is still reading the photos, so none may be deleted.
    if (_uiState.value.isSaving || !_uiState.value.canEdit) return
    updateState { it.copy(photos = it.photos - photo, photosTouched = true) }
    photoStorage.delete(photo)
  }

  /**
   * Removes a saved photo from the listing. The repository deletes it from Storage only once the
   * changes are saved, so leaving the form without saving keeps it.
   */
  fun removeStoredPhoto(path: String) {
    if (_uiState.value.isSaving) return
    changeForm { it.copy(storedPhotos = it.storedPhotos - path, photosTouched = true) }
  }

  /**
   * Prepares a photo for the camera app to take, replacing the photo at [retakeIndex] in
   * [ListingFormUiState.photos] if given. Call [finishTakingPhoto] once the camera app closes.
   *
   * @return the URI the camera app writes the photo to, or null when no photo can be taken.
   */
  fun startTakingPhoto(retakeIndex: Int?): Uri? {
    // Like gallery photos, a photo taken during the upload or before the load would be lost.
    if (_uiState.value.isSaving || !_uiState.value.canEdit) return null
    // A second tap before the camera app opened replaces the first photo, which stays empty.
    pendingPhoto?.let(photoStorage::delete)
    val photo = photoStorage.newPhoto() ?: return null
    pendingPhoto = photo.uri
    this.retakeIndex = retakeIndex
    return photo.cameraUri
  }

  /** Adds the photo the camera app took, or deletes its empty file if [saved] is false. */
  fun finishTakingPhoto(saved: Boolean) {
    val photo = pendingPhoto ?: return
    val index = retakeIndex
    pendingPhoto = null
    retakeIndex = null
    // The form only accepts a photo once the edited listing is in it.
    if (!saved || !_uiState.value.canEdit) {
      photoStorage.delete(photo)
      return
    }
    val state = _uiState.value
    val before = state.photos
    val after = withTakenPhoto(before, photo, index, MAX_PHOTOS - state.storedPhotos.size)
    updateState { it.copy(photos = after) }
    // Deletes the retaken photo, or the new one if the form was already full.
    (before + photo - after.toSet()).forEach(photoStorage::delete)
  }

  /**
   * Creates the listing, or saves the changes to the edited one. Offline, a new listing is kept as
   * a draft instead, and an edit kept to save later, as is an online edit while a change to the
   * listing is still queued, see [ListingFormUiState.isQueued].
   *
   * Saved online, an edit first reads the listing's waiting requests. If some ask for a day to come
   * that the form no longer offers, the save waits for [confirmDecline] or [dismissDecline], see
   * [ListingFormUiState.requestsToDecline]. Once the edit is saved, the waiting requests asking for
   * a day the saved listing does not offer are declined, read again so that one sent meanwhile is
   * declined too (#402). If some cannot be read or declined then, the listing stays saved and
   * [ListingFormUiState.declinesFailed] says so. Offline, no request is read or declined.
   */
  fun save() = startSave(declineConfirmed = false)

  /** Saves the edit held by [ListingFormUiState.requestsToDecline], declining those requests. */
  fun confirmDecline() {
    if (_uiState.value.requestsToDecline == 0) return
    updateState { it.copy(requestsToDecline = 0) }
    startSave(declineConfirmed = true)
  }

  /**
   * Drops the save held by [ListingFormUiState.requestsToDecline]: nothing is saved or declined.
   */
  fun dismissDecline() = updateState { it.copy(requestsToDecline = 0) }

  /** See [save]. [declineConfirmed] skips asking whether to decline the requests. */
  private fun startSave(declineConfirmed: Boolean) {
    if (!_uiState.value.canAttemptSave) return
    if (!_uiState.value.canSave) {
      updateState { it.copy(saveAttempted = true) }
      return
    }
    // The form may have been open since an earlier day: the days now past are not saved.
    val now = today()
    updateState { it.copy(availableDates = upcomingDays(it.availableDates, now), today = now) }
    val state = _uiState.value
    val listing = state.listing ?: return

    // Submitting ends a photo still being taken: it is not part of this listing, and a retake must
    // not delete a photo the repository is reading.
    pendingPhoto?.let(photoStorage::delete)
    pendingPhoto = null
    retakeIndex = null

    updateState {
      it.copy(
          savedListing = null,
          isQueued = false,
          isSaving = true,
          saveError = null,
          isSaveErrorUnseen = false,
          requestsToDecline = 0,
          declinesFailed = false,
      )
    }
    saveJob = viewModelScope.launch {
      try {
        finishSave(state, listing, now, declineConfirmed)
      } catch (exception: Exception) {
        if (exception is CancellationException) {
          updateState { it.copy(isSaving = false) }
          throw exception
        }
        updateState {
          it.copy(isSaving = false, saveError = exception.toAppError(), isSaveErrorUnseen = true)
        }
      }
    }
  }

  /**
   * Keeps [listing], built from [state] on [now], for the sync, holds it for the lender to confirm
   * the declines, or saves it now, see [save]. Failures reach the caller.
   */
  private suspend fun finishSave(
      state: ListingFormUiState,
      listing: Listing,
      now: LocalDate,
      declineConfirmed: Boolean,
  ) {
    // Also online while a change to the edited listing is still queued: written now, the sync
    // could save that change after this edit and undo it. Queued, both are saved in order.
    if (!state.isOnline || queuedChange() != null) {
      keepForSync(state, listing)
      return
    }
    if (state.isEditing && !declineConfirmed && heldForDeclines(state, now)) return
    val savedListing = saveOnline(state, listing)
    // After the save, so a save that fails declines nothing: the renters must not hear
    // "declined" for days that are still offered.
    val declined = !state.isEditing || declineRequestsNotOffered(savedListing.availableDates, now)
    // Uploaded, so the camera photos are no longer needed on the phone.
    listing.images.forEach(photoStorage::delete)
    // A fresh form, so coming back to it cannot create the same listing twice. An edit form
    // shows the listing as saved, its new photos now stored ones.
    updateState {
      val form =
          if (state.isEditing) formFor(savedListing, today())
          else ListingFormUiState(today = today())
      form.copy(savedListing = savedListing, declinesFailed = !declined, isOnline = it.isOnline)
    }
  }

  /**
   * Holds the save when waiting requests ask for a day to come that [state] no longer offers, for
   * the lender to confirm their decline, see [ListingFormUiState.requestsToDecline].
   *
   * @return whether the save is held.
   */
  private suspend fun heldForDeclines(state: ListingFormUiState, now: LocalDate): Boolean {
    val toDecline = waitingRequestsNotOffered(state.availableDates, now).size
    if (toDecline > 0) updateState { it.copy(isSaving = false, requestsToDecline = toDecline) }
    return toDecline > 0
  }

  /**
   * Creates [listing], or saves the edit with the listing as loaded as its base, which keeps the
   * days offered since, for example given back by a cancelled booking (#399). The saved edit is the
   * base of the next save from this form.
   */
  private suspend fun saveOnline(state: ListingFormUiState, listing: Listing): Listing =
      if (!state.isEditing) listingRepository.createListing(listing)
      else
          listingRepository.updateListing(listing, base = loadedListing).also { loadedListing = it }

  /** The edited listing's waiting requests that ask for a day to come not among [offered]. */
  private suspend fun waitingRequestsNotOffered(
      offered: Set<LocalDate>,
      today: LocalDate,
  ): List<Booking> {
    val id = listingId ?: return emptyList()
    return bookingRepository.getBookingsForListing(id).filter {
      it.waitsForDayNotIn(offered, today)
    }
  }

  /**
   * Declines the edited listing's waiting requests that ask for a day to come not among [offered],
   * the days of the listing as saved. If they cannot be read or declined, they stay waiting as
   * before: the listing is saved all the same, and its next edit saved online asks again. A decline
   * the server refuses later is not reported: its request was answered or withdrawn meanwhile, so
   * it no longer waits.
   *
   * @return whether every one of them was declined.
   */
  private suspend fun declineRequestsNotOffered(
      offered: Set<LocalDate>,
      today: LocalDate,
  ): Boolean =
      try {
        waitingRequestsNotOffered(offered, today).forEach {
          bookingRepository.declineBooking(it.id)
        }
        true
      } catch (exception: Exception) {
        if (exception is CancellationException) throw exception
        false
      }

  fun clearSavedListing() = updateState { it.copy(savedListing = null, declinesFailed = false) }

  fun clearQueued() = updateState { it.copy(isQueued = false) }

  /** Records that the user has been told about [ListingFormUiState.saveError]. */
  fun acknowledgeSaveError() = updateState { it.copy(isSaveErrorUnseen = false) }

  /**
   * Stops a running save and empties the create form, deleting its camera photos, for example when
   * its user signs out: the next user must neither inherit the form nor hear how the save ended. A
   * write Firestore has already queued may still reach the server.
   */
  fun discard() {
    // Emptied, an edit form would turn into a create form.
    check(listingId == null) { "Only a create form is discarded" }
    listOfNotNull(saveJob, locateJob, geocodeJob).forEach(Job::cancel)
    pendingPhoto = null
    retakeIndex = null
    photoStorage.deleteAllExcept(emptyList())
    updateState { ListingFormUiState(today = today(), isOnline = it.isOnline) }
  }

  /** Keeps [listing] on the device for the sync: a new one as a draft, an edit to save later. */
  private suspend fun keepForSync(state: ListingFormUiState, listing: Listing) {
    if (listingId != null) {
      // The edit is checked against the listing as loaded, unless an earlier edit kept it.
      val base = loadedListing ?: listingRepository.getListing(listingId).getOrThrow()
      pendingListingQueue.enqueueChange(listingId, edit = listing, base = base)
    } else pendingListingQueue.enqueue(listingRepository.newListingId(), listing)
    // Copied with the draft or the edit, so the camera photos are no longer needed here.
    listing.images.forEach(photoStorage::delete)
    updateState {
      val form = if (state.isEditing) it else ListingFormUiState(today = today())
      form.copy(isQueued = true, isSaving = false, isOnline = it.isOnline)
    }
  }

  /** The change made offline to the edited listing and not saved yet, or null when creating. */
  private fun queuedChange(): PendingListingChange? = listingId?.let { id ->
    pendingListingQueue.changes.value.find { it.listingId == id }
  }

  /**
   * Downloads the saved photo at [path], one of [ListingFormUiState.storedPhotos], into
   * [storedPhotoBytes] to show its thumbnail. A photo already downloaded or downloading is not
   * downloaded again. If the download fails the thumbnail stays empty, the photo is still kept
   * unless the user removes it, and a later call tries again.
   */
  fun loadStoredPhoto(path: String) {
    if (path in _storedPhotoBytes.value || !photosDownloading.add(path)) return
    viewModelScope.launch {
      try {
        val bytes = listingRepository.loadListingImage(path)
        _storedPhotoBytes.update { it + (path to bytes) }
      } catch (exception: Exception) {
        // Cancellation means the screen was closed: it is not an error to show.
        if (exception is CancellationException) throw exception
      } finally {
        photosDownloading.remove(path)
      }
    }
  }

  /** A change the user makes to the form, ignored while they cannot edit it. */
  private fun changeForm(transform: (ListingFormUiState) -> ListingFormUiState) {
    if (_uiState.value.canEdit) updateState(transform)
  }

  private fun updateState(transform: (ListingFormUiState) -> ListingFormUiState) {
    _uiState.update(transform)
    savedStateHandle.saveForm(_uiState.value)
  }

  private companion object {
    const val TYPE = "type"
    const val TITLE = "title"
    const val DESCRIPTION = "description"
    const val PRICE = "price"
    const val REFUND_VALUE = "refundValue"
    const val PRICE_TOUCHED = "priceTouched"
    const val REFUND_TOUCHED = "refundTouched"
    const val SAVE_ATTEMPTED = "saveAttempted"
    const val CATEGORY = "category"
    const val STORED_PHOTOS = "storedPhotos"
    const val PHOTOS = "photos"
    const val PHOTOS_TOUCHED = "photosTouched"
    // A new key for the text: the old "maxRentalDays" held a number.
    const val MAX_RENTAL_DAYS = "maxRentalDaysInput"
    const val MAX_RENTAL_DAYS_TOUCHED = "maxRentalDaysTouched"
    const val AVAILABLE_DATES = "availableDates"
    const val BOOKED_DATES = "bookedDates"
    const val LOCATION_LATITUDE = "locationLatitude"
    const val LOCATION_LONGITUDE = "locationLongitude"
    const val LOCATION_NAME = "locationName"
    const val LOCATION_NAME_TOUCHED = "locationNameTouched"
    const val LOCATION_NAME_SUGGESTED = "locationNameSuggested"
    const val SUGGESTED_LATITUDE = "suggestedLatitude"
    const val SUGGESTED_LONGITUDE = "suggestedLongitude"
    const val PENDING_PHOTO = "pendingPhoto"
    const val RETAKE_INDEX = "retakeIndex"

    /** Whether the edited listing was loaded into the form, so the saved form holds it. */
    const val LOADED = "loaded"

    /**
     * Only the form is saved: a load or a save in progress does not survive the app being killed.
     */
    fun SavedStateHandle.saveForm(state: ListingFormUiState) {
      set(TYPE, state.type.name)
      set(TITLE, state.title)
      set(DESCRIPTION, state.description)
      set(PRICE, state.price)
      set(REFUND_VALUE, state.refundValue)
      set(PRICE_TOUCHED, state.priceTouched)
      set(REFUND_TOUCHED, state.refundTouched)
      set(SAVE_ATTEMPTED, state.saveAttempted)
      set(CATEGORY, state.category?.id)
      set(STORED_PHOTOS, ArrayList(state.storedPhotos))
      set(PHOTOS, ArrayList(state.photos))
      set(PHOTOS_TOUCHED, state.photosTouched)
      set(MAX_RENTAL_DAYS, state.maxRentalDays)
      set(MAX_RENTAL_DAYS_TOUCHED, state.maxRentalDaysTouched)
      set(LOCATION_LATITUDE, state.location?.latitude)
      set(LOCATION_LONGITUDE, state.location?.longitude)
      set(LOCATION_NAME, state.location?.name)
      set(LOCATION_NAME_TOUCHED, state.locationNameTouched)
      set(LOCATION_NAME_SUGGESTED, state.locationNameSuggested)
      set(SUGGESTED_LATITUDE, state.suggestedPoint.latitude)
      set(SUGGESTED_LONGITUDE, state.suggestedPoint.longitude)
      // As days since 1970: a LongArray survives the app being killed, a set of dates might not.
      set(AVAILABLE_DATES, state.availableDates.map { it.toEpochDay() }.toLongArray())
      set(BOOKED_DATES, state.bookedDates.map { it.toEpochDay() }.toLongArray())
    }

    /** The saved location, or null when the form had none. */
    fun SavedStateHandle.restoreLocation(): ListingLocation? {
      val latitude = get<Double>(LOCATION_LATITUDE) ?: return null
      val longitude = get<Double>(LOCATION_LONGITUDE) ?: return null
      val name = get<String>(LOCATION_NAME) ?: return null
      return ListingLocation(latitude, longitude, name)
    }

    /** The saved suggested point, or EPFL when the form had none. */
    fun SavedStateHandle.restoreSuggestedPoint(): Coordinates {
      val latitude = get<Double>(SUGGESTED_LATITUDE) ?: return Campus.EPFL.centre
      val longitude = get<Double>(SUGGESTED_LONGITUDE) ?: return Campus.EPFL.centre
      return Coordinates(latitude, longitude)
    }

    /**
     * The form as it was saved. Its available days before [today] are left out: a form restored on
     * a later day could otherwise save a day that is already over.
     */
    fun SavedStateHandle.restoreForm(listingId: String?, today: LocalDate) =
        ListingFormUiState(
            listingId = listingId,
            type = get<String>(TYPE)?.let(ListingType::valueOf) ?: ListingType.ITEM,
            title = get(TITLE) ?: "",
            description = get(DESCRIPTION) ?: "",
            price = get(PRICE) ?: "",
            refundValue = get(REFUND_VALUE) ?: "",
            priceTouched = get(PRICE_TOUCHED) ?: false,
            refundTouched = get(REFUND_TOUCHED) ?: false,
            saveAttempted = get(SAVE_ATTEMPTED) ?: false,
            category = get<String>(CATEGORY)?.let(ListingCategory::fromId),
            storedPhotos = get<List<String>>(STORED_PHOTOS).orEmpty(),
            photos = get<List<Uri>>(PHOTOS).orEmpty(),
            photosTouched = get(PHOTOS_TOUCHED) ?: false,
            maxRentalDays = get(MAX_RENTAL_DAYS) ?: "",
            maxRentalDaysTouched = get(MAX_RENTAL_DAYS_TOUCHED) ?: false,
            location = restoreLocation(),
            locationNameTouched = get(LOCATION_NAME_TOUCHED) ?: false,
            locationNameSuggested = get(LOCATION_NAME_SUGGESTED) ?: false,
            suggestedPoint = restoreSuggestedPoint(),
            availableDates =
                upcomingDays(
                    get<LongArray>(AVAILABLE_DATES)?.map(LocalDate::ofEpochDay)?.toSet().orEmpty(),
                    today,
                ),
            bookedDates =
                upcomingDays(
                    get<LongArray>(BOOKED_DATES)?.map(LocalDate::ofEpochDay)?.toSet().orEmpty(),
                    today,
                ),
            today = today,
        )
  }
}

/**
 * Adds a camera [photo], or swaps it in for the photo at [retakeIndex] when retaking one. At most
 * [limit] photos are kept.
 */
private fun withTakenPhoto(
    photos: List<Uri>,
    photo: Uri,
    retakeIndex: Int?,
    limit: Int,
): List<Uri> =
    if (retakeIndex != null && retakeIndex in photos.indices) {
      photos.toMutableList().apply { set(retakeIndex, photo) }
    } else {
      (photos + photo).take(limit.coerceAtLeast(0))
    }
