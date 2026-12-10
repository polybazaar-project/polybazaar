// Co-authored-by: Copilot GPT-5.6 Terra
// Co-authored-by: Claude Code (Claude Opus 5.5, Claude Fable 5.2)
// Co-authored-by: Copilot (Auto)
package com.android.polybazaar.listing.viewmodel

import android.net.Uri
import android.os.Parcel
import androidx.core.os.bundleOf
import androidx.lifecycle.SavedStateHandle
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.android.polybazaar.booking.model.Booking
import com.android.polybazaar.booking.model.BookingStatus
import com.android.polybazaar.booking.model.FakeBookingRepository
import com.android.polybazaar.connectivity.model.FakeConnectivityRepository
import com.android.polybazaar.connectivity.model.Fetched
import com.android.polybazaar.error.model.AppError
import com.android.polybazaar.error.model.AppException
import com.android.polybazaar.listing.model.FakePendingListingQueue
import com.android.polybazaar.listing.model.ItemListing
import com.android.polybazaar.listing.model.Listing
import com.android.polybazaar.listing.model.ListingCategory
import com.android.polybazaar.listing.model.ListingLocation
import com.android.polybazaar.listing.model.ListingRepository
import com.android.polybazaar.listing.model.ListingRules.MAX_DESCRIPTION_LENGTH
import com.android.polybazaar.listing.model.ListingRules.MAX_LOCATION_NAME_LENGTH
import com.android.polybazaar.listing.model.ListingRules.MAX_PHOTOS
import com.android.polybazaar.listing.model.ListingRules.MAX_TITLE_LENGTH
import com.android.polybazaar.listing.model.ListingType
import com.android.polybazaar.listing.model.ObservedListing
import com.android.polybazaar.listing.model.PhotoStorage
import com.android.polybazaar.listing.model.ServiceListing
import com.android.polybazaar.listing.model.TakenPhoto
import com.android.polybazaar.map.model.Campus
import com.android.polybazaar.map.model.Coordinates
import com.android.polybazaar.map.model.FakeLocationRepository
import com.android.polybazaar.map.model.FakePlaceNameRepository
import com.google.firebase.firestore.FirebaseFirestoreException
import java.io.IOException
import java.net.UnknownHostException
import java.time.LocalDate
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(AndroidJUnit4::class)
class ListingFormViewModelTest {

  private val testDispatcher = StandardTestDispatcher()
  private lateinit var repository: FakeListingRepository
  private lateinit var photoStorage: FakePhotoStorage
  private lateinit var savedStateHandle: SavedStateHandle
  private val locationRepository = FakeLocationRepository()
  private val placeNameRepository = FakePlaceNameRepository()
  private val connectivity = FakeConnectivityRepository()
  private val pendingQueue = FakePendingListingQueue()
  private val bookings = FakeBookingRepository()
  private lateinit var viewModel: ListingFormViewModel

  private val listing =
      ServiceListing(
          category = ListingCategory.SERVICE_TUTORING,
          price = 25.0,
          title = "Math tutoring",
          description = "One-hour session",
          // Every listing needs a photo: fillForm adds this one.
          images = uris(1),
      )

  @Before
  fun setUp() {
    Dispatchers.setMain(testDispatcher)
    repository = FakeListingRepository()
    photoStorage = FakePhotoStorage()
    savedStateHandle = SavedStateHandle()
    viewModel = newForm(null) { today }
  }

  /** A form on this test's fakes, editing [listingId] or creating a listing when it is null. */
  private fun newForm(
      listingId: String?,
      handle: SavedStateHandle = savedStateHandle,
      today: () -> LocalDate = LocalDate::now,
  ) =
      ListingFormViewModel(
          listingId,
          repository,
          photoStorage,
          handle,
          locationRepository,
          placeNameRepository,
          connectivity,
          pendingQueue,
          bookings,
          today,
      )

  @After
  fun tearDown() {
    Dispatchers.resetMain()
  }

  /** Fills the form so that it describes [listing]. */
  private fun fillForm() {
    viewModel.selectType(ListingType.SERVICE)
    viewModel.updateTitle("Math tutoring")
    viewModel.updateDescription("One-hour session")
    viewModel.updatePrice("25")
    viewModel.selectCategory(ListingCategory.SERVICE_TUTORING)
    viewModel.addPhotos(uris(1))
  }

  private fun uris(count: Int) = (1..count).map { Uri.parse("content://photos/$it") }

  /** Writes [handle] to a parcel and reads it back, as Android does when it kills the app. */
  private fun afterAppKilled(handle: SavedStateHandle): SavedStateHandle {
    val bundle = bundleOf(*handle.keys().map { it to handle.get<Any?>(it) }.toTypedArray())
    val parcel = Parcel.obtain()
    try {
      bundle.writeToParcel(parcel, 0)
      parcel.setDataPosition(0)
      val restored = parcel.readBundle(javaClass.classLoader)!!
      @Suppress("DEPRECATION")
      return SavedStateHandle(restored.keySet().associateWith { restored.get(it) })
    } finally {
      parcel.recycle()
    }
  }

  @Test
  fun initialState_isAnEmptyItemForm() {
    // A fresh ViewModel must not be creating, hold a listing or show an error.
    assertEquals(ListingFormUiState(today = today), viewModel.uiState.value)
    assertNull(viewModel.uiState.value.listing)
    assertFalse(viewModel.uiState.value.canSave)
  }

  @Test
  fun filledForm_describesTheListing() {
    fillForm()

    assertEquals(listing, viewModel.uiState.value.listing)
    assertTrue(viewModel.uiState.value.canSave)
  }

  @Test
  fun selectType_dropsCategoriesThatDoNotApply() {
    viewModel.selectCategory(ListingCategory.ITEM_OTHER)
    viewModel.selectType(ListingType.SERVICE)
    assertNull(viewModel.uiState.value.category)

    viewModel.selectCategory(ListingCategory.SERVICE_TUTORING)
    viewModel.selectType(ListingType.ITEM)
    assertNull(viewModel.uiState.value.category)
  }

  @Test
  fun updatePrice_ignoresInputThatIsNotAnAmount() {
    viewModel.updatePrice("12,5")
    viewModel.updatePrice("12,5a")
    viewModel.updateRefundValue("1.2.3")

    assertEquals("12,5", viewModel.uiState.value.price)
    assertEquals("", viewModel.uiState.value.refundValue)
  }

  @Test
  fun amountErrors_onlyShowOnceTheFieldIsLeft() {
    viewModel.updatePrice("0")
    viewModel.updateRefundValue("0")
    assertFalse(viewModel.uiState.value.showPriceError)
    assertFalse(viewModel.uiState.value.showRefundError)

    viewModel.leavePriceField()
    viewModel.leaveRefundField()
    assertTrue(viewModel.uiState.value.showPriceError)
    assertTrue(viewModel.uiState.value.showRefundError)

    // Services have no refund value, so its error is not shown.
    viewModel.selectType(ListingType.SERVICE)
    assertFalse(viewModel.uiState.value.showRefundError)
  }

  @Test
  fun invalidSave_revealsAllErrorsAndRestoresThemWithoutSaving() = runTest {
    viewModel.updateTitle("Drill")
    viewModel.updateDescription("Works well")
    viewModel.selectCategory(ListingCategory.ITEM_TOOLS)
    viewModel.updatePrice("0")
    viewModel.updateRefundValue("0")
    viewModel.updateMaxRentalDays("0")
    viewModel.setLocationPoint(Coordinates(46.1, 6.1))
    val before = viewModel.uiState.value
    assertFalse(before.showPriceError)
    assertFalse(before.showRefundError)
    assertFalse(before.showRentalDaysError)
    assertFalse(before.showLocationNameError)

    viewModel.save()
    testDispatcher.scheduler.advanceUntilIdle()

    val state = viewModel.uiState.value
    assertTrue(state.showPriceError)
    assertTrue(state.showRefundError)
    assertTrue(state.showRentalDaysError)
    assertTrue(state.showLocationNameError)
    assertTrue(state.showPhotoError)
    assertNull(repository.createdListing)
    assertFalse(state.isSaving)
    assertFalse(state.isQueued)

    val restored = newForm(null, afterAppKilled(savedStateHandle)) { today }
    assertTrue(restored.uiState.value.showPriceError)
    assertTrue(restored.uiState.value.showRefundError)
    assertTrue(restored.uiState.value.showRentalDaysError)
    assertTrue(restored.uiState.value.showLocationNameError)
    assertTrue(restored.uiState.value.showPhotoError)
    restored.addPhotos(uris(1))
    restored.updatePrice("5")
    restored.updateRefundValue("10")
    restored.updateMaxRentalDays("7")
    restored.updateLocationName("Flat")
    restored.save()
    testDispatcher.scheduler.advanceUntilIdle()
    assertTrue(repository.createdListing is ItemListing)
  }

  @Test
  fun invalidSave_showsMissingPriceButNotOptionalItemFieldsForService() {
    viewModel.selectType(ListingType.SERVICE)
    viewModel.updateRefundValue("0")
    viewModel.updateMaxRentalDays("0")
    assertFalse(viewModel.uiState.value.showPriceError)

    viewModel.save()

    assertTrue(viewModel.uiState.value.showPriceError)
    assertFalse(viewModel.uiState.value.showRefundError)
    assertFalse(viewModel.uiState.value.showRentalDaysError)
  }

  @Test
  fun invalidSave_showsMissingRequiredFieldsUntilCorrected() = runTest {
    viewModel.updatePrice("5")
    val before = viewModel.uiState.value
    assertFalse(before.showTitleError)
    assertFalse(before.showDescriptionError)
    assertFalse(before.showCategoryError)

    viewModel.save()
    testDispatcher.scheduler.advanceUntilIdle()

    val restored = newForm(null, afterAppKilled(savedStateHandle)) { today }
    assertTrue(restored.uiState.value.showTitleError)
    assertTrue(restored.uiState.value.showDescriptionError)
    assertTrue(restored.uiState.value.showCategoryError)
    assertNull(repository.createdListing)

    restored.updateTitle("Drill")
    restored.updateDescription("Works well")
    restored.selectCategory(ListingCategory.SERVICE_TUTORING)
    assertFalse(restored.uiState.value.showTitleError)
    assertFalse(restored.uiState.value.showDescriptionError)
    assertTrue(restored.uiState.value.showCategoryError)

    restored.selectCategory(ListingCategory.ITEM_TOOLS)
    assertFalse(restored.uiState.value.showCategoryError)
    assertTrue(restored.uiState.value.showPhotoError)
    restored.addPhotos(uris(1))
    assertFalse(restored.uiState.value.showPhotoError)
    restored.save()
    testDispatcher.scheduler.advanceUntilIdle()
    assertTrue(repository.createdListing is ItemListing)
  }

  @Test
  fun amountErrors_areNotShownForEmptyOrValidAmounts() {
    viewModel.leavePriceField()
    assertFalse(viewModel.uiState.value.showPriceError)

    viewModel.updatePrice("12,50")
    assertFalse(viewModel.uiState.value.showPriceError)
  }

  @Test
  fun amountErrors_showAboveTheirMaximum() {
    viewModel.leavePriceField()
    viewModel.leaveRefundField()

    viewModel.updatePrice("10000")
    viewModel.updateRefundValue("100000")
    assertFalse(viewModel.uiState.value.showPriceError)
    assertFalse(viewModel.uiState.value.showRefundError)

    viewModel.updatePrice("10000.01")
    viewModel.updateRefundValue("100000.01")
    assertTrue(viewModel.uiState.value.showPriceError)
    assertTrue(viewModel.uiState.value.showRefundError)
  }

  @Test
  fun updateAmounts_capTheIntegerDigits() {
    viewModel.updatePrice("12345")
    viewModel.updatePrice("123456")
    viewModel.updateRefundValue("123456")
    viewModel.updateRefundValue("1234567")

    assertEquals("12345", viewModel.uiState.value.price)
    assertEquals("123456", viewModel.uiState.value.refundValue)
  }

  @Test
  fun updateTitleAndDescription_dropLeadingSpacesAndCapTheLength() {
    viewModel.updateTitle("  Drill")
    assertEquals("Drill", viewModel.uiState.value.title)

    viewModel.updateTitle("t".repeat(100))
    viewModel.updateDescription("d".repeat(1200))

    assertEquals("t".repeat(MAX_TITLE_LENGTH), viewModel.uiState.value.title)
    assertEquals("d".repeat(MAX_DESCRIPTION_LENGTH), viewModel.uiState.value.description)
  }

  @Test
  fun addPhotos_skipsDuplicatesAndCapsAtMaxPhotos() {
    viewModel.addPhotos(uris(2))
    viewModel.addPhotos(uris(MAX_PHOTOS + 2))

    assertEquals(uris(MAX_PHOTOS), viewModel.uiState.value.photos)
  }

  @Test
  fun removePhoto_removesItAndDeletesItsFile() {
    val photos = uris(3)
    viewModel.addPhotos(photos)

    viewModel.removePhoto(photos[1])

    assertEquals(listOf(photos[0], photos[2]), viewModel.uiState.value.photos)
    assertEquals(listOf(photos[1]), photoStorage.deleted)
  }

  @Test
  fun takingPhoto_addsItOnceTheCameraAppSavedIt() {
    val cameraUri = viewModel.startTakingPhoto(retakeIndex = null)

    assertEquals(photoStorage.taken[0].cameraUri, cameraUri)
    assertTrue(viewModel.uiState.value.photos.isEmpty())

    viewModel.finishTakingPhoto(saved = true)

    assertEquals(listOf(photoStorage.taken[0].uri), viewModel.uiState.value.photos)
  }

  @Test
  fun takingPhoto_cancelledDeletesTheEmptyFile() {
    viewModel.startTakingPhoto(retakeIndex = null)

    viewModel.finishTakingPhoto(saved = false)

    assertTrue(viewModel.uiState.value.photos.isEmpty())
    assertEquals(listOf(photoStorage.taken[0].uri), photoStorage.deleted)
  }

  @Test
  fun takingPhoto_returnsNullWhenNoPhotoCanBeCreated() {
    photoStorage.full = true

    assertNull(viewModel.startTakingPhoto(retakeIndex = null))
    // Nothing is pending, so a late camera result changes nothing.
    viewModel.finishTakingPhoto(saved = true)
    assertTrue(viewModel.uiState.value.photos.isEmpty())
  }

  @Test
  fun retakingPhoto_replacesItInPlaceAndDeletesTheOldOne() {
    val photos = uris(3)
    viewModel.addPhotos(photos)

    viewModel.startTakingPhoto(retakeIndex = 1)
    viewModel.finishTakingPhoto(saved = true)

    val taken = photoStorage.taken[0].uri
    assertEquals(listOf(photos[0], taken, photos[2]), viewModel.uiState.value.photos)
    assertEquals(listOf(photos[1]), photoStorage.deleted)
  }

  @Test
  fun retakingPhoto_removedInTheMeantimeAddsItInstead() {
    viewModel.addPhotos(uris(1))

    viewModel.startTakingPhoto(retakeIndex = 7)
    viewModel.finishTakingPhoto(saved = true)

    assertEquals(uris(1) + photoStorage.taken[0].uri, viewModel.uiState.value.photos)
  }

  /** Android can kill the app while the camera app is in front; the form must come back. */
  @Test
  fun form_andPendingPhotoSurviveTheAppBeingKilled() {
    fillForm()
    viewModel.addPhotos(uris(1))
    viewModel.startTakingPhoto(retakeIndex = null)

    val restored = newForm(null, afterAppKilled(savedStateHandle))
    restored.finishTakingPhoto(saved = true)

    assertEquals(
        listing.copy(images = uris(1) + photoStorage.taken[0].uri),
        restored.uiState.value.listing,
    )
  }

  @Test
  fun opening_deletesPhotosOfAFormThatWasLeftButKeepsTheRestoredOnes() {
    // A fresh form keeps nothing.
    assertEquals(listOf(emptyList<Uri>()), photoStorage.keptOnCleanup)

    viewModel.addPhotos(uris(1))
    viewModel.startTakingPhoto(retakeIndex = null)
    newForm(null)

    assertEquals(uris(1) + photoStorage.taken[0].uri, photoStorage.keptOnCleanup.last())
  }

  @Test
  fun create_doesNothingWhileTheFormIsIncomplete() = runTest {
    viewModel.save()
    testDispatcher.scheduler.advanceUntilIdle()

    assertNull(repository.createdListing)
    assertFalse(viewModel.uiState.value.isSaving)
    assertTrue(viewModel.uiState.value.showPriceError)
    assertFalse(viewModel.uiState.value.showRefundError)
    assertFalse(viewModel.uiState.value.showRentalDaysError)
    assertFalse(viewModel.uiState.value.showLocationNameError)
  }

  @Test
  fun create_delegatesListingAndExposesCreatedListing() = runTest {
    val createdListing = listing.copy(listingId = "listing-1")
    repository.result = createdListing
    fillForm()

    viewModel.save()
    testDispatcher.scheduler.advanceUntilIdle()

    // The listing is passed to the repository and the returned listing is exposed in the state.
    assertEquals(listing, repository.createdListing)
    assertEquals(createdListing, viewModel.uiState.value.savedListing)
    assertFalse(viewModel.uiState.value.isSaving)
    assertNull(viewModel.uiState.value.saveError)
  }

  @Test
  fun create_deletesUploadedPhotosAndClearsTheForm() = runTest {
    repository.result = listing
    fillForm()
    viewModel.addPhotos(uris(2))

    viewModel.save()
    testDispatcher.scheduler.advanceUntilIdle()

    assertEquals(uris(2), photoStorage.deleted)
    // Coming back to the form must not offer to create the same listing again.
    assertEquals(ListingFormUiState(today = today, savedListing = listing), viewModel.uiState.value)
    assertFalse(viewModel.uiState.value.canSave)
  }

  @Test
  fun photos_cannotBeAddedWhileSaving() = runTest {
    repository.pendingResult = CompletableDeferred()
    fillForm()
    viewModel.save()
    testDispatcher.scheduler.runCurrent()

    // They would be cleared with the form once the listing is saved, without being uploaded.
    viewModel.addPhotos(uris(2))
    assertNull(viewModel.startTakingPhoto(retakeIndex = null))

    // Only the photo being uploaded.
    assertEquals(uris(1), viewModel.uiState.value.photos)
    assertTrue(photoStorage.taken.isEmpty())
  }

  @Test
  fun create_retakeFinishingDuringTheUploadKeepsThePhotoBeingUploaded() = runTest {
    repository.pendingResult = CompletableDeferred()
    fillForm()
    viewModel.addPhotos(uris(1))
    viewModel.startTakingPhoto(retakeIndex = 0)

    viewModel.save()
    testDispatcher.scheduler.runCurrent()
    viewModel.finishTakingPhoto(saved = true)

    assertEquals(uris(1), viewModel.uiState.value.photos)
    assertEquals(listOf(photoStorage.taken[0].uri), photoStorage.deleted)
  }

  @Test
  fun create_photoFinishingAfterTheUploadStaysOutOfTheNewForm() = runTest {
    repository.result = listing
    fillForm()
    viewModel.startTakingPhoto(retakeIndex = null)

    viewModel.save()
    testDispatcher.scheduler.advanceUntilIdle()
    viewModel.finishTakingPhoto(saved = true)

    assertTrue(viewModel.uiState.value.photos.isEmpty())
    // The photo taken late, and the uploaded one.
    assertEquals(setOf(photoStorage.taken[0].uri) + uris(1), photoStorage.deleted.toSet())
  }

  @Test
  fun takingPhoto_twiceBeforeTheCameraOpensDeletesTheFirstFile() {
    viewModel.startTakingPhoto(retakeIndex = null)
    viewModel.startTakingPhoto(retakeIndex = null)
    viewModel.finishTakingPhoto(saved = true)

    assertEquals(listOf(photoStorage.taken[0].uri), photoStorage.deleted)
    assertEquals(listOf(photoStorage.taken[1].uri), viewModel.uiState.value.photos)
  }

  @Test
  fun retakingPhoto_removedFromAFullFormDeletesTheNewPhoto() {
    viewModel.addPhotos(uris(MAX_PHOTOS))

    viewModel.startTakingPhoto(retakeIndex = MAX_PHOTOS + 2)
    viewModel.finishTakingPhoto(saved = true)

    assertEquals(uris(MAX_PHOTOS), viewModel.uiState.value.photos)
    assertEquals(listOf(photoStorage.taken[0].uri), photoStorage.deleted)
  }

  @Test
  fun create_showsCreatingWhileRepositoryRequestIsPending() = runTest {
    val gate = CompletableDeferred<Listing>()
    repository.pendingResult = gate
    fillForm()
    viewModel.addPhotos(uris(1))

    viewModel.save()
    testDispatcher.scheduler.runCurrent()

    // While the repository has not answered, the state is "creating" with no result or error.
    assertTrue(viewModel.uiState.value.isSaving)
    assertFalse(viewModel.uiState.value.canSave)
    assertNull(viewModel.uiState.value.savedListing)
    assertNull(viewModel.uiState.value.saveError)
    // The repository is reading the photos, so none can be removed.
    viewModel.removePhoto(uris(1).single())
    assertEquals(uris(1), viewModel.uiState.value.photos)
    assertTrue(photoStorage.deleted.isEmpty())

    gate.complete(listing)
    testDispatcher.scheduler.advanceUntilIdle()
  }

  @Test
  fun create_offlineFailureIsNetworkAndKeepsThePhotos() = runTest {
    repository.failure =
        FirebaseFirestoreException("offline", FirebaseFirestoreException.Code.UNAVAILABLE)
    fillForm()
    viewModel.addPhotos(uris(1))

    viewModel.save()
    testDispatcher.scheduler.advanceUntilIdle()

    // A repository failure stops the creation and exposes the matching AppError.
    assertFalse(viewModel.uiState.value.isSaving)
    assertNull(viewModel.uiState.value.savedListing)
    assertEquals(AppError.NETWORK, viewModel.uiState.value.saveError)
    assertEquals(uris(1), viewModel.uiState.value.photos)
    assertTrue(photoStorage.deleted.isEmpty())
  }

  @Test
  fun create_unrecognisedFailureIsUnknown() = runTest {
    repository.failure = IllegalStateException("Storage unavailable")
    fillForm()

    viewModel.save()
    testDispatcher.scheduler.advanceUntilIdle()

    assertEquals(AppError.UNKNOWN, viewModel.uiState.value.saveError)
  }

  @Test
  fun create_unknownHostFailureIsNetwork() = runTest {
    repository.failure = UnknownHostException("firestore.googleapis.com")
    fillForm()

    viewModel.save()
    testDispatcher.scheduler.advanceUntilIdle()

    assertEquals(AppError.NETWORK, viewModel.uiState.value.saveError)
  }

  @Test
  fun create_saveErrorIsNotRestoredAfterTheAppIsKilled() = runTest {
    repository.failure = UnknownHostException("offline")
    fillForm()
    viewModel.save()
    testDispatcher.scheduler.advanceUntilIdle()
    assertEquals(AppError.NETWORK, viewModel.uiState.value.saveError)

    val restored = newForm(null, afterAppKilled(savedStateHandle))

    // The form comes back, the error of a save that no longer runs does not.
    assertEquals("Math tutoring", restored.uiState.value.title)
    assertNull(restored.uiState.value.saveError)
    assertFalse(restored.uiState.value.isSaving)
  }

  @Test
  fun create_cancellationAfterAFailureResetsSavingAndLeavesNoError() = runTest {
    repository.failure = UnknownHostException("offline")
    fillForm()
    viewModel.save()
    testDispatcher.scheduler.advanceUntilIdle()
    repository.failure = CancellationException()

    viewModel.save()
    testDispatcher.scheduler.advanceUntilIdle()

    assertFalse(viewModel.uiState.value.isSaving)
    assertNull(viewModel.uiState.value.saveError)
  }

  @Test
  fun create_failureStaysUnseenUntilAcknowledged_andTheNextSaveClearsIt() = runTest {
    repository.failure = UnknownHostException("offline")
    fillForm()

    viewModel.save()
    testDispatcher.scheduler.advanceUntilIdle()
    assertTrue(viewModel.uiState.value.isSaveErrorUnseen)
    viewModel.acknowledgeSaveError()

    // Told, but still shown on the form.
    assertFalse(viewModel.uiState.value.isSaveErrorUnseen)
    assertEquals(AppError.NETWORK, viewModel.uiState.value.saveError)
    viewModel.save()
    testDispatcher.scheduler.advanceUntilIdle()
    assertTrue(viewModel.uiState.value.isSaveErrorUnseen)
    repository.failure = null
    repository.result = listing
    viewModel.save()
    testDispatcher.scheduler.advanceUntilIdle()
    assertFalse(viewModel.uiState.value.isSaveErrorUnseen)
    assertNull(viewModel.uiState.value.saveError)
  }

  @Test
  fun discard_whileSaving_stopsTheSaveAndEmptiesTheForm() = runTest {
    val gate = CompletableDeferred<Listing>()
    repository.pendingResult = gate
    fillForm()
    viewModel.addPhotos(uris(1))
    viewModel.save()
    testDispatcher.scheduler.runCurrent()

    viewModel.discard()
    gate.complete(listing)
    testDispatcher.scheduler.advanceUntilIdle()

    val state = viewModel.uiState.value
    assertNull(state.savedListing)
    assertFalse(state.isSaving)
    assertEquals("", state.title)
    assertTrue(state.photos.isEmpty())
    assertEquals(emptyList<Uri>(), photoStorage.keptOnCleanup.last())
    assertEquals("", newForm(null).uiState.value.title)
  }

  @Test
  fun discard_ofAnEditForm_fails() {
    val editForm = newForm("listing-1")

    val failure = runCatching { editForm.discard() }.exceptionOrNull()

    assertTrue(failure is IllegalStateException)
  }

  @Test
  fun create_retryAfterFailureClearsErrorAndExposesNewListing() = runTest {
    repository.failure = IllegalStateException("Storage unavailable")
    fillForm()
    viewModel.save()
    testDispatcher.scheduler.advanceUntilIdle()

    val createdListing = listing.copy(listingId = "listing-1")
    val gate = CompletableDeferred<Listing>()
    repository.failure = null
    repository.pendingResult = gate
    viewModel.save()
    testDispatcher.scheduler.runCurrent()

    // A retry must immediately discard the prior failure while its request is pending.
    assertTrue(viewModel.uiState.value.isSaving)
    assertNull(viewModel.uiState.value.savedListing)
    assertNull(viewModel.uiState.value.saveError)

    gate.complete(createdListing)
    testDispatcher.scheduler.advanceUntilIdle()

    assertFalse(viewModel.uiState.value.isSaving)
    assertEquals(createdListing, viewModel.uiState.value.savedListing)
    assertNull(viewModel.uiState.value.saveError)
  }

  @Test
  fun create_cancellationDoesNotExposeErrorOrLeaveCreationInProgress() = runTest {
    repository.failure = CancellationException()
    fillForm()

    viewModel.save()
    testDispatcher.scheduler.advanceUntilIdle()

    // Cancellation is control flow, so it must not be rendered as a creation failure.
    assertFalse(viewModel.uiState.value.isSaving)
    assertNull(viewModel.uiState.value.savedListing)
    assertNull(viewModel.uiState.value.saveError)
  }

  @Test
  fun create_ignoresSecondRequestWhileCreating() = runTest {
    val gate = CompletableDeferred<Listing>()
    repository.pendingResult = gate
    fillForm()

    viewModel.save()
    viewModel.updateTitle("Physics tutoring")
    viewModel.save()
    testDispatcher.scheduler.runCurrent()

    // Only the first request reaches the repository while it is still in progress.
    assertEquals(listing, repository.createdListing)
    assertEquals(1, repository.calls)

    gate.complete(listing)
    testDispatcher.scheduler.advanceUntilIdle()
  }

  @Test
  fun create_sendsTheRefundValueOfItems() = runTest {
    repository.result = listing
    viewModel.updateTitle("Drill")
    viewModel.updateDescription("Works well")
    viewModel.updatePrice("5")
    viewModel.updateRefundValue("120")
    viewModel.selectCategory(ListingCategory.ITEM_TOOLS)
    viewModel.addPhotos(uris(1))

    viewModel.save()
    testDispatcher.scheduler.advanceUntilIdle()

    assertEquals(120.0, (repository.createdListing as ItemListing).refundValue, 0.0)
  }

  @Test
  fun clearSavedListing_removesConsumedCreationResult() = runTest {
    val createdListing = listing.copy(listingId = "listing-1")
    repository.result = createdListing
    fillForm()
    viewModel.save()
    testDispatcher.scheduler.advanceUntilIdle()

    // Prevent navigating again when the screen's ViewModel outlives the first navigation.
    viewModel.clearSavedListing()

    assertNull(viewModel.uiState.value.savedListing)
    assertFalse(viewModel.uiState.value.isSaving)
    assertNull(viewModel.uiState.value.saveError)
  }

  // Edit mode

  private val storedPaths = listOf("listings/u/l1/images/0", "listings/u/l1/images/1")

  private val storedItem =
      ItemListing(
          category = ListingCategory.ITEM_TOOLS,
          price = 12.5,
          title = "Drill",
          description = "Works well",
          refundValue = 80.0,
          maxRentalDays = 7,
          imagePaths = storedPaths,
          listingId = "l1",
          ownerUid = "owner",
      )

  /** An edit form for [stored], with the given saved state, after its load has finished. */
  private fun editForm(
      handle: SavedStateHandle = savedStateHandle,
      stored: Listing = storedItem,
  ): ListingFormViewModel {
    repository.storedListing = stored
    // The same fixed day as the other forms: with the real date, available days chosen in these
    // tests end up in the past and are dropped.
    val editViewModel = newForm("l1", handle) { today }
    testDispatcher.scheduler.advanceUntilIdle()
    return editViewModel
  }

  @Test
  fun create_neverLoadsAListing() = runTest {
    viewModel.loadListing()
    testDispatcher.scheduler.advanceUntilIdle()

    assertEquals(0, repository.getListingCalls)
    assertFalse(viewModel.uiState.value.isEditing)
    assertTrue(viewModel.uiState.value.canChangeType)
  }

  @Test
  fun edit_showsLoadingUntilTheListingArrives() = runTest {
    repository.storedListing = storedItem
    repository.pendingLoad = CompletableDeferred()
    val editViewModel = newForm("l1")
    testDispatcher.scheduler.runCurrent()

    assertTrue(editViewModel.uiState.value.isLoading)
    assertFalse(editViewModel.uiState.value.canSave)

    repository.pendingLoad!!.complete(Unit)
    testDispatcher.scheduler.advanceUntilIdle()

    assertFalse(editViewModel.uiState.value.isLoading)
    assertTrue(editViewModel.uiState.value.canSave)
  }

  // The loaded listing replaces the whole form, so nothing the user does before it arrives sticks.
  @Test
  fun edit_formCannotBeChangedWhileLoading() = runTest {
    repository.storedListing = storedItem
    repository.pendingLoad = CompletableDeferred()
    val editViewModel = newForm("l1")
    testDispatcher.scheduler.runCurrent()

    assertFalse(editViewModel.uiState.value.canEdit)
    editViewModel.updateTitle("Cordless drill")
    editViewModel.updatePrice("9")
    editViewModel.selectCategory(ListingCategory.ITEM_ELECTRONICS)
    editViewModel.addPhotos(uris(1))
    assertNull(editViewModel.startTakingPhoto(retakeIndex = null))
    assertTrue(photoStorage.taken.isEmpty())
    assertEquals("", editViewModel.uiState.value.title)
    assertTrue(editViewModel.uiState.value.photos.isEmpty())

    repository.pendingLoad!!.complete(Unit)
    testDispatcher.scheduler.advanceUntilIdle()
    editViewModel.updateTitle("Cordless drill")

    assertTrue(editViewModel.uiState.value.canEdit)
    assertEquals("Cordless drill", editViewModel.uiState.value.title)
    assertEquals("12.5", editViewModel.uiState.value.price)
    assertEquals(ListingCategory.ITEM_TOOLS, editViewModel.uiState.value.category)
  }

  @Test
  fun edit_formCannotBeChangedAfterALoadFailure() = runTest {
    repository.storedListing = storedItem
    repository.loadFailure = UnknownHostException("offline")
    val editViewModel = newForm("l1")
    testDispatcher.scheduler.advanceUntilIdle()

    assertFalse(editViewModel.uiState.value.canEdit)
    editViewModel.updateTitle("Cordless drill")
    editViewModel.addPhotos(uris(1))
    assertEquals("", editViewModel.uiState.value.title)
    assertTrue(editViewModel.uiState.value.photos.isEmpty())

    repository.loadFailure = null
    editViewModel.loadListing()
    testDispatcher.scheduler.advanceUntilIdle()

    assertTrue(editViewModel.uiState.value.canEdit)
    assertEquals("Drill", editViewModel.uiState.value.title)
  }

  // A camera photo restored with the saved state is deleted rather than kept on disk unused.
  @Test
  fun edit_photoFinishingBeforeTheListingLoadedIsDeleted() = runTest {
    val photo = Uri.parse("file:///photos/taken_0.jpg")
    savedStateHandle["pendingPhoto"] = photo
    repository.storedListing = storedItem
    repository.pendingLoad = CompletableDeferred()
    val editViewModel = newForm("l1")
    testDispatcher.scheduler.runCurrent()

    editViewModel.finishTakingPhoto(saved = true)

    assertTrue(editViewModel.uiState.value.photos.isEmpty())
    assertEquals(listOf(photo), photoStorage.deleted)
  }

  // Saving an unchanged form must send back what was stored, minus the owner the repository sets.
  @Test
  fun edit_loadsTheListingIntoTheFormWithoutLosingFields() = runTest {
    val state = editForm().uiState.value

    assertTrue(state.isEditing)
    assertEquals("l1", state.listingId)
    assertEquals("12.5", state.price)
    assertEquals("80", state.refundValue)
    assertEquals(storedPaths, state.storedPhotos)
    assertEquals("7", state.maxRentalDays)
    assertTrue(state.photos.isEmpty())
    assertEquals(storedItem.copy(ownerUid = null), state.listing)
  }

  @Test
  fun edit_loadFailureIsShownAndRetryLoadsTheListing() = runTest {
    repository.storedListing = storedItem
    repository.loadFailure =
        FirebaseFirestoreException("missing", FirebaseFirestoreException.Code.NOT_FOUND)
    val editViewModel = newForm("l1")
    testDispatcher.scheduler.advanceUntilIdle()

    assertEquals(AppError.NOT_FOUND, editViewModel.uiState.value.loadError)
    assertFalse(editViewModel.uiState.value.canSave)

    repository.loadFailure = null
    editViewModel.loadListing()
    testDispatcher.scheduler.advanceUntilIdle()

    assertNull(editViewModel.uiState.value.loadError)
    assertEquals("Drill", editViewModel.uiState.value.title)
  }

  @Test
  fun edit_loadingAgainDoesNotOverwriteTheUsersChanges() = runTest {
    val editViewModel = editForm()
    editViewModel.updateTitle("Cordless drill")

    editViewModel.loadListing()
    testDispatcher.scheduler.advanceUntilIdle()

    assertEquals(1, repository.getListingCalls)
    assertEquals("Cordless drill", editViewModel.uiState.value.title)
  }

  @Test
  fun edit_changesSurviveTheAppBeingKilledWithoutReloading() = runTest {
    editForm().updateTitle("Cordless drill")

    val restored = editForm(afterAppKilled(savedStateHandle))

    assertEquals(1, repository.getListingCalls)
    assertEquals("Cordless drill", restored.uiState.value.title)
    assertEquals(storedPaths, restored.uiState.value.storedPhotos)
    assertEquals("7", restored.uiState.value.maxRentalDays)
  }

  /**
   * [storedItem] offered on the 3rd and 4th day from [today] and booked on the 1st and 2nd, and on
   * the day before today. A function: [today] is declared further down, so a property would read it
   * before it is set.
   */
  private fun bookedItem() =
      storedItem.copy(
          availableDates = setOf(today.plusDays(3), today.plusDays(4)),
          bookedDates = setOf(today.minusDays(1), today.plusDays(1), today.plusDays(2)),
      )

  /** An edit form for [bookedItem], after its load has finished. */
  private fun bookedEditForm(handle: SavedStateHandle = savedStateHandle): ListingFormViewModel {
    repository.storedListing = bookedItem()
    return newForm("l1", handle) { today }.also { testDispatcher.scheduler.advanceUntilIdle() }
  }

  @Test
  fun edit_showsTheBookedDaysToCome_apartFromTheOfferedOnes() = runTest {
    val state = bookedEditForm().uiState.value

    assertEquals(setOf(today.plusDays(1), today.plusDays(2)), state.bookedDates)
    assertEquals(setOf(today.plusDays(3), today.plusDays(4)), state.availableDates)
  }

  @Test
  fun edit_aBookedDayCannotBeOffered() = runTest {
    val form = bookedEditForm()

    form.updateAvailableDates(setOf(today.plusDays(1), today.plusDays(3), today.plusDays(5)))

    assertEquals(setOf(today.plusDays(3), today.plusDays(5)), form.uiState.value.availableDates)
  }

  @Test
  fun edit_theBookedDaysSurviveTheAppBeingKilled() = runTest {
    bookedEditForm()

    val restored = bookedEditForm(afterAppKilled(savedStateHandle))

    assertEquals(setOf(today.plusDays(1), today.plusDays(2)), restored.uiState.value.bookedDates)
  }

  // The security rules refuse a type change, so the form does not offer it.
  @Test
  fun edit_cannotChangeTheType() = runTest {
    val editViewModel = editForm()

    editViewModel.selectType(ListingType.SERVICE)

    assertFalse(editViewModel.uiState.value.canChangeType)
    assertEquals(ListingType.ITEM, editViewModel.uiState.value.type)
    assertEquals(ListingCategory.ITEM_TOOLS, editViewModel.uiState.value.category)
  }

  @Test
  fun edit_photoLimitCountsTheStoredPhotos() = runTest {
    val editViewModel = editForm()

    editViewModel.addPhotos(uris(MAX_PHOTOS))
    assertEquals(uris(MAX_PHOTOS - storedPaths.size), editViewModel.uiState.value.photos)

    // The form is full, so a photo taken now is deleted rather than added.
    editViewModel.startTakingPhoto(retakeIndex = null)
    editViewModel.finishTakingPhoto(saved = true)
    assertEquals(MAX_PHOTOS, editViewModel.uiState.value.photoCount)
    assertEquals(listOf(photoStorage.taken[0].uri), photoStorage.deleted)
  }

  @Test
  fun edit_saveSendsTheKeptAndNewPhotosAndShowsTheSavedListing() = runTest {
    val editViewModel = editForm()
    editViewModel.removeStoredPhoto(storedPaths[0])
    editViewModel.addPhotos(uris(1))
    editViewModel.updatePrice("15")
    val saved =
        storedItem.copy(price = 15.0, imagePaths = listOf(storedPaths[1], "listings/u/l1/images/0"))
    repository.result = saved

    editViewModel.save()
    testDispatcher.scheduler.advanceUntilIdle()

    val sent = repository.updatedListings.single() as ItemListing
    assertNull(repository.createdListing)
    assertEquals("l1", sent.listingId)
    assertEquals(listOf(storedPaths[1]), sent.imagePaths)
    assertEquals(uris(1), sent.images)
    assertEquals(15.0, sent.price, 0.0)
    assertEquals(7, sent.maxRentalDays)
    // The uploaded photo is now a stored one, so saving again does not upload it twice.
    val state = editViewModel.uiState.value
    assertEquals(saved, state.savedListing)
    assertEquals(saved.imagePaths, state.storedPhotos)
    assertTrue(state.photos.isEmpty())
    assertTrue(state.isEditing)
    assertEquals(uris(1), photoStorage.deleted)
  }

  @Test
  fun edit_savedOnline_isSentWithTheListingAsLoaded_thenWithTheListingAsSaved() = runTest {
    // The repository keeps the days offered since the base, for example given back by a cancel.
    val editViewModel = editForm()
    val saved = storedItem.copy(price = 15.0)
    repository.result = saved
    editViewModel.updatePrice("15")

    editViewModel.save()
    testDispatcher.scheduler.advanceUntilIdle()
    editViewModel.updatePrice("16")
    editViewModel.save()
    testDispatcher.scheduler.advanceUntilIdle()

    assertEquals(listOf(storedItem, saved), repository.updateBases)
  }

  @Test
  fun edit_storedPhotosCannotBeRemovedWhileSaving() = runTest {
    val editViewModel = editForm()
    repository.pendingResult = CompletableDeferred()

    editViewModel.save()
    testDispatcher.scheduler.runCurrent()
    editViewModel.removeStoredPhoto(storedPaths[0])

    assertEquals(storedPaths, editViewModel.uiState.value.storedPhotos)
    assertEquals(storedPaths, repository.updatedListings.single().imagePaths)
  }

  @Test
  fun edit_saveFailureKeepsTheChangesAndMapsTheError() = runTest {
    val editViewModel = editForm()
    editViewModel.updateTitle("Cordless drill")
    repository.failure =
        FirebaseFirestoreException("denied", FirebaseFirestoreException.Code.PERMISSION_DENIED)

    editViewModel.save()
    testDispatcher.scheduler.advanceUntilIdle()

    assertEquals(AppError.PERMISSION_DENIED, editViewModel.uiState.value.saveError)
    assertNull(editViewModel.uiState.value.loadError)
    assertEquals("Cordless drill", editViewModel.uiState.value.title)
    assertFalse(editViewModel.uiState.value.isSaving)
  }

  @Test
  fun edit_unrecognisedSaveFailureIsUnknown() = runTest {
    val editViewModel = editForm()
    repository.failure = IllegalArgumentException("Listing l1 is invalid")

    editViewModel.save()
    testDispatcher.scheduler.advanceUntilIdle()

    assertEquals(AppError.UNKNOWN, editViewModel.uiState.value.saveError)
  }

  @Test
  fun edit_loadFailureSetsLoadErrorNotSaveError() = runTest {
    repository.storedListing = storedItem
    repository.loadFailure = UnknownHostException("offline")
    val editViewModel = newForm("l1")
    testDispatcher.scheduler.advanceUntilIdle()

    assertEquals(AppError.NETWORK, editViewModel.uiState.value.loadError)
    assertNull(editViewModel.uiState.value.saveError)
  }

  // Listings saved before the photo limit existed may hold more photos than a form allows.
  @Test
  fun edit_listingAboveThePhotoLimitAcceptsNoNewPhotos() = runTest {
    val paths = (0..MAX_PHOTOS).map { "listings/u/l1/old/$it" }
    repository.storedListing = storedItem.copy(imagePaths = paths)
    val editViewModel = newForm("l1")
    testDispatcher.scheduler.advanceUntilIdle()

    editViewModel.addPhotos(uris(1))
    editViewModel.startTakingPhoto(retakeIndex = null)
    editViewModel.finishTakingPhoto(saved = true)

    assertTrue(editViewModel.uiState.value.photos.isEmpty())
    assertEquals(listOf(photoStorage.taken[0].uri), photoStorage.deleted)
  }

  @Test
  fun edit_cancelledLoadShowsNoErrorAndCanBeRetried() = runTest {
    repository.storedListing = storedItem
    repository.loadFailure = CancellationException()
    val editViewModel = newForm("l1")
    testDispatcher.scheduler.advanceUntilIdle()

    // Cancellation means the screen closed, so it is not an error, and the load is not stuck.
    assertNull(editViewModel.uiState.value.loadError)
    assertFalse(editViewModel.uiState.value.isLoading)

    repository.loadFailure = null
    editViewModel.loadListing()
    testDispatcher.scheduler.advanceUntilIdle()

    assertEquals("Drill", editViewModel.uiState.value.title)
  }

  @Test
  fun edit_loadIsIgnoredWhileOneIsRunning() = runTest {
    repository.storedListing = storedItem
    repository.pendingLoad = CompletableDeferred()
    val editViewModel = newForm("l1")
    testDispatcher.scheduler.runCurrent()

    editViewModel.loadListing()
    testDispatcher.scheduler.runCurrent()
    repository.pendingLoad!!.complete(Unit)
    testDispatcher.scheduler.advanceUntilIdle()

    assertEquals(1, repository.getListingCalls)
  }

  @Test
  fun edit_serviceListingLoadsWithoutARefundValue() = runTest {
    val service = listing.copy(imagePaths = storedPaths, listingId = "l1", ownerUid = "owner")
    repository.storedListing = service
    val editViewModel = newForm("l1")
    testDispatcher.scheduler.advanceUntilIdle()

    assertEquals("", editViewModel.uiState.value.refundValue)
    assertEquals("", editViewModel.uiState.value.maxRentalDays)
    assertEquals(service.copy(ownerUid = null), editViewModel.uiState.value.listing)
  }

  @Test
  fun loadStoredPhoto_publishesTheDownloadedBytes() {
    repository.images = mapOf("listings/l1/0.jpg" to byteArrayOf(1, 2, 3))

    viewModel.loadStoredPhoto("listings/l1/0.jpg")
    testDispatcher.scheduler.advanceUntilIdle()

    assertArrayEquals(
        byteArrayOf(1, 2, 3),
        viewModel.storedPhotoBytes.value["listings/l1/0.jpg"],
    )
  }

  @Test
  fun loadStoredPhoto_downloadsEachPhotoOnce() {
    repository.images = mapOf("listings/l1/0.jpg" to byteArrayOf(1))

    // Asked twice before the download ends, as when a thumbnail recomposes, then once after it.
    viewModel.loadStoredPhoto("listings/l1/0.jpg")
    viewModel.loadStoredPhoto("listings/l1/0.jpg")
    testDispatcher.scheduler.advanceUntilIdle()
    viewModel.loadStoredPhoto("listings/l1/0.jpg")
    testDispatcher.scheduler.advanceUntilIdle()

    assertEquals(1, repository.imageLoads)
  }

  @Test
  fun loadStoredPhoto_failure_leavesNoBytesAndAllowsARetry() {
    repository.imageFailure = IOException("Offline")
    viewModel.loadStoredPhoto("listings/l1/0.jpg")
    testDispatcher.scheduler.advanceUntilIdle()

    assertTrue(viewModel.storedPhotoBytes.value.isEmpty())

    repository.imageFailure = null
    repository.images = mapOf("listings/l1/0.jpg" to byteArrayOf(4))
    viewModel.loadStoredPhoto("listings/l1/0.jpg")
    testDispatcher.scheduler.advanceUntilIdle()

    assertArrayEquals(byteArrayOf(4), viewModel.storedPhotoBytes.value["listings/l1/0.jpg"])
  }

  private class FakeListingRepository : ListingRepository {
    var createdListing: Listing? = null
    var calls = 0
    var result: Listing? = null
    var failure: Exception? = null
    var pendingResult: CompletableDeferred<Listing>? = null

    override suspend fun createListing(listing: Listing): Listing {
      createdListing = listing
      calls++
      failure?.let { throw it }
      return pendingResult?.await() ?: requireNotNull(result) { "Set a result before creating" }
    }

    override fun newListingId(): String = "listing-1"

    override suspend fun publishListing(listingId: String, listing: Listing) =
        error("Not used here")

    override suspend fun getMyListings(): Result<Fetched<List<Listing>>> =
        Result.success(Fetched(emptyList(), isFromCache = false))

    override suspend fun getListingsByOwner(ownerUid: String): Result<List<Listing>> =
        Result.success(emptyList())

    override suspend fun getAllListings(): Result<List<Listing>> = Result.success(emptyList())

    /** What [getListing] answers, for the edit form. */
    var storedListing: Listing? = null
    var loadFailure: Exception? = null
    var pendingLoad: CompletableDeferred<Unit>? = null
    var getListingCalls = 0
    val updatedListings = mutableListOf<Listing>()
    val updateBases = mutableListOf<Listing?>()

    override suspend fun getListing(listingId: String): Result<Listing> {
      getListingCalls++
      pendingLoad?.await()
      loadFailure?.let {
        return Result.failure(it)
      }
      return Result.success(requireNotNull(storedListing) { "Set a stored listing to edit" })
    }

    override fun observeListing(listingId: String): Flow<ObservedListing> = error("Not used here")

    override suspend fun updateListing(listing: Listing, base: Listing?): Listing {
      updatedListings += listing
      updateBases += base
      calls++
      failure?.let { throw it }
      return pendingResult?.await() ?: requireNotNull(result) { "Set a result before saving" }
    }

    override suspend fun deleteListing(listingId: String): Result<Unit> = error("Not used here")

    override suspend fun setPaused(listingId: String, paused: Boolean): Result<Unit> =
        error("Not used here")

    override suspend fun applyQueuedEdit(base: Listing, edit: Listing): Result<Unit> =
        error("Not used here")

    /** The bytes of each image path [loadListingImage] answers; any other path fails. */
    var images: Map<String, ByteArray> = emptyMap()
    var imageFailure: Exception? = null

    var imageLoads = 0

    override suspend fun loadListingImage(imagePath: String): ByteArray {
      imageLoads++
      imageFailure?.let { throw it }
      return images[imagePath] ?: throw IllegalStateException("No image at $imagePath")
    }
  }

  private class FakePhotoStorage : PhotoStorage {
    /** Set to make [newPhoto] fail, as when storage is full. */
    var full = false
    val taken = mutableListOf<TakenPhoto>()
    val deleted = mutableListOf<Uri>()
    val keptOnCleanup = mutableListOf<List<Uri>>()

    override fun newPhoto(): TakenPhoto? {
      if (full) return null
      val index = taken.size
      return TakenPhoto(
              uri = Uri.parse("file:///photos/taken_$index.jpg"),
              cameraUri = Uri.parse("content://camera/taken_$index.jpg"),
          )
          .also(taken::add)
    }

    override fun delete(photo: Uri) {
      deleted += photo
    }

    override fun deleteAllExcept(keep: List<Uri>) {
      keptOnCleanup += keep
    }
  }

  // Available days

  private val today = LocalDate.of(2026, 11, 10)
  private val chosenDays = setOf(LocalDate.of(2026, 11, 13), LocalDate.of(2026, 11, 28))

  @Test
  fun updateAvailableDates_putsThemInTheListing() = runTest {
    fillForm()

    viewModel.updateAvailableDates(chosenDays)

    assertEquals(chosenDays, viewModel.uiState.value.availableDates)
    assertEquals(chosenDays, viewModel.uiState.value.listing?.availableDates)
  }

  @Test
  fun aListingWithoutAvailableDays_canStillBeSaved() = runTest {
    fillForm()

    assertTrue(viewModel.uiState.value.canSave)
    assertEquals(emptySet<LocalDate>(), viewModel.uiState.value.listing?.availableDates)
  }

  @Test
  fun availableDates_surviveTheAppBeingKilled() = runTest {
    viewModel.updateAvailableDates(chosenDays)

    val restored = newForm(null, afterAppKilled(savedStateHandle)) { today }

    assertEquals(chosenDays, restored.uiState.value.availableDates)
  }

  @Test
  fun save_afterTheDayChanged_leavesOutTheDaysNowPast() = runTest {
    var now = today
    val form = newForm(null, SavedStateHandle()) { now }
    viewModel = form
    fillForm()
    form.updateAvailableDates(chosenDays)

    now = LocalDate.of(2026, 11, 20)
    form.save()
    testDispatcher.scheduler.advanceUntilIdle()

    assertEquals(setOf(LocalDate.of(2026, 11, 28)), repository.createdListing?.availableDates)
  }

  @Test
  fun availableDates_restoredOnALaterDay_leaveOutTheDaysNowPast() = runTest {
    viewModel.updateAvailableDates(chosenDays)
    val laterDay = LocalDate.of(2026, 11, 20)

    val restored = newForm(null, afterAppKilled(savedStateHandle)) { laterDay }

    assertEquals(setOf(LocalDate.of(2026, 11, 28)), restored.uiState.value.availableDates)
    assertEquals(laterDay, restored.uiState.value.today)
  }

  @Test
  fun edit_showsTheStoredAvailableDays_withoutThePastOnes() = runTest {
    repository.storedListing =
        storedItem.copy(availableDates = chosenDays + LocalDate.of(2026, 11, 9) + today)
    val editViewModel = newForm("l1") { today }
    testDispatcher.scheduler.advanceUntilIdle()

    assertEquals(chosenDays + today, editViewModel.uiState.value.availableDates)
  }

  @Test
  fun edit_savesTheChangedAvailableDays() = runTest {
    val editViewModel = editForm()

    editViewModel.updateAvailableDates(chosenDays)
    editViewModel.save()
    testDispatcher.scheduler.advanceUntilIdle()

    assertEquals(chosenDays, repository.updatedListings.single().availableDates)
  }

  // Declining the waiting requests for days no longer offered (#402)

  private fun day(fromToday: Long): LocalDate = today.plusDays(fromToday)

  private fun request(
      id: String,
      vararg days: LocalDate,
      status: BookingStatus = BookingStatus.REQUESTED,
  ) =
      Booking(
          listingId = "l1",
          renterUid = "renter-$id",
          lenderUid = "owner",
          days = days.toSet(),
          status = status,
          id = id,
      )

  /**
   * An edit form for [storedItem] offered on the 2nd, 3rd and 4th day from [today], after its load,
   * whose save returns it offered on [savedDays].
   */
  private fun offeredEditForm(
      savedDays: Set<LocalDate> = setOf(day(2), day(4)),
  ): ListingFormViewModel {
    repository.storedListing = storedItem.copy(availableDates = setOf(day(2), day(3), day(4)))
    repository.result = storedItem.copy(availableDates = savedDays)
    return newForm("l1") { today }.also { testDispatcher.scheduler.advanceUntilIdle() }
  }

  /** [offeredEditForm] with the 3rd day unticked and Save tapped. */
  private fun saveWithoutTheThirdDay(form: ListingFormViewModel = offeredEditForm()) = form.also {
    it.updateAvailableDates(setOf(day(2), day(4)))
    it.save()
    testDispatcher.scheduler.advanceUntilIdle()
  }

  @Test
  fun edit_removingADayAWaitingRequestAsksFor_asksBeforeSaving() = runTest {
    bookings.listingBookings = listOf(request("a", day(2), day(3)), request("b", day(4)))

    val state = saveWithoutTheThirdDay().uiState.value

    assertEquals(1, state.requestsToDecline)
    assertFalse(state.isSaving)
    assertTrue(repository.updatedListings.isEmpty())
    assertTrue(bookings.declinedIds.isEmpty())
  }

  @Test
  fun edit_confirming_savesThenDeclinesTheRequestsForDaysNoLongerOffered() = runTest {
    bookings.listingBookings = listOf(request("a", day(2), day(3)), request("b", day(4)))
    val form = saveWithoutTheThirdDay()

    form.confirmDecline()
    testDispatcher.scheduler.advanceUntilIdle()

    assertEquals(setOf(day(2), day(4)), repository.updatedListings.single().availableDates)
    assertEquals(listOf("a"), bookings.declinedIds)
    assertEquals(0, form.uiState.value.requestsToDecline)
    assertEquals(setOf(day(2), day(4)), form.uiState.value.savedListing?.availableDates)
    assertFalse(form.uiState.value.declinesFailed)
  }

  @Test
  fun edit_dismissing_savesAndDeclinesNothing() = runTest {
    bookings.listingBookings = listOf(request("a", day(3)))
    val form = saveWithoutTheThirdDay()

    form.dismissDecline()
    testDispatcher.scheduler.advanceUntilIdle()

    assertEquals(0, form.uiState.value.requestsToDecline)
    assertTrue(repository.updatedListings.isEmpty())
    assertTrue(bookings.declinedIds.isEmpty())
    // The form keeps the change, to save again or undo.
    assertEquals(setOf(day(2), day(4)), form.uiState.value.availableDates)
  }

  @Test
  fun edit_aSaveThatFails_declinesNothing() = runTest {
    bookings.listingBookings = listOf(request("a", day(3)))
    val form = saveWithoutTheThirdDay()
    repository.failure = UnknownHostException()

    form.confirmDecline()
    testDispatcher.scheduler.advanceUntilIdle()

    assertTrue(bookings.declinedIds.isEmpty())
    assertEquals(AppError.NETWORK, form.uiState.value.saveError)
  }

  @Test
  fun edit_noRequestAffected_savesWithoutAsking() = runTest {
    bookings.listingBookings =
        listOf(
            request("kept", day(4)),
            request("answered", day(3), status = BookingStatus.DECLINED),
            request("cancelled", day(3), status = BookingStatus.CANCELLED),
            // Over, so history: the rules refuse to decline it.
            request("finished", day(-2), day(-1)),
        )

    val form = saveWithoutTheThirdDay()

    assertEquals(0, form.uiState.value.requestsToDecline)
    assertEquals(1, repository.updatedListings.size)
    assertTrue(bookings.declinedIds.isEmpty())
  }

  // Saving leaves out the days now past, which is no choice of the lender to stop offering them.
  @Test
  fun edit_aRequestsPastDays_doNotCountAsRemoved() = runTest {
    bookings.listingBookings = listOf(request("a", day(-1), day(2)))
    val form = offeredEditForm(savedDays = setOf(day(2), day(3), day(4)))

    form.updateTitle("Cordless drill")
    form.save()
    testDispatcher.scheduler.advanceUntilIdle()

    assertEquals(0, form.uiState.value.requestsToDecline)
    assertEquals(1, repository.updatedListings.size)
    assertTrue(bookings.declinedIds.isEmpty())
  }

  @Test
  fun edit_aRequestSentDuringTheSave_isDeclinedToo() = runTest {
    val saved = CompletableDeferred<Listing>()
    repository.pendingResult = saved
    val form = saveWithoutTheThirdDay()
    // Sent after the check, while the day was still offered.
    bookings.listingBookings = listOf(request("late", day(3)))

    saved.complete(storedItem.copy(availableDates = setOf(day(2), day(4))))
    testDispatcher.scheduler.advanceUntilIdle()

    assertEquals(listOf("late"), bookings.declinedIds)
    assertTrue(form.uiState.value.savedListing != null)
  }

  // A day given back since the form loaded, by a cancelled booking, stays offered (#399).
  @Test
  fun edit_aRequestForADayTheSavedListingStillOffers_staysWaiting() = runTest {
    bookings.listingBookings = listOf(request("a", day(3)))
    val form = saveWithoutTheThirdDay(offeredEditForm(savedDays = setOf(day(2), day(3), day(4))))

    form.confirmDecline()
    testDispatcher.scheduler.advanceUntilIdle()

    assertTrue(bookings.declinedIds.isEmpty())
  }

  @Test
  fun edit_requestsThatCannotBeRead_failTheSave() = runTest {
    bookings.loadFailure = UnknownHostException()

    val form = saveWithoutTheThirdDay()

    assertEquals(AppError.NETWORK, form.uiState.value.saveError)
    assertTrue(repository.updatedListings.isEmpty())
  }

  @Test
  fun edit_aDeclineThatFails_stillSavesTheListing() = runTest {
    bookings.listingBookings = listOf(request("a", day(3)))
    bookings.declineFailure = UnknownHostException()
    val form = saveWithoutTheThirdDay()

    form.confirmDecline()
    testDispatcher.scheduler.advanceUntilIdle()

    assertEquals(1, repository.updatedListings.size)
    assertTrue(form.uiState.value.savedListing != null)
    assertNull(form.uiState.value.saveError)
    assertTrue(form.uiState.value.declinesFailed)
  }

  @Test
  fun edit_requestsThatCannotBeReadAfterTheSave_stillSaveTheListingAndSaySo() = runTest {
    bookings.listingBookings = listOf(request("a", day(3)))
    val saved = CompletableDeferred<Listing>()
    repository.pendingResult = saved
    val form = saveWithoutTheThirdDay()
    form.confirmDecline()
    testDispatcher.scheduler.advanceUntilIdle()
    // Read fine before the save, then the connection drops.
    bookings.loadFailure = UnknownHostException()

    saved.complete(storedItem.copy(availableDates = setOf(day(2), day(4))))
    testDispatcher.scheduler.advanceUntilIdle()

    assertTrue(form.uiState.value.savedListing != null)
    assertNull(form.uiState.value.saveError)
    assertTrue(form.uiState.value.declinesFailed)
    assertTrue(bookings.declinedIds.isEmpty())
  }

  @Test
  fun clearSavedListing_forgetsThatDeclinesFailed() = runTest {
    bookings.listingBookings = listOf(request("a", day(3)))
    bookings.declineFailure = UnknownHostException()
    val form = saveWithoutTheThirdDay()
    form.confirmDecline()
    testDispatcher.scheduler.advanceUntilIdle()

    form.clearSavedListing()

    assertFalse(form.uiState.value.declinesFailed)
  }

  @Test
  fun edit_anotherSave_forgetsThatDeclinesFailed() = runTest {
    bookings.listingBookings = listOf(request("a", day(3)))
    bookings.declineFailure = UnknownHostException()
    val form = saveWithoutTheThirdDay()
    form.confirmDecline()
    testDispatcher.scheduler.advanceUntilIdle()
    bookings.declineFailure = null

    form.save()
    testDispatcher.scheduler.advanceUntilIdle()
    form.confirmDecline()
    testDispatcher.scheduler.advanceUntilIdle()

    assertFalse(form.uiState.value.declinesFailed)
    assertEquals(BookingStatus.DECLINED, bookings.listingBookings.single().status)
  }

  @Test
  fun edit_offline_neitherReadsNorDeclinesRequests() = runTest {
    bookings.listingBookings = listOf(request("a", day(3)))
    val form = offeredEditForm()
    connectivity.isOnline.value = false
    testDispatcher.scheduler.advanceUntilIdle()

    saveWithoutTheThirdDay(form)

    assertEquals(0, form.uiState.value.requestsToDecline)
    assertEquals(0, bookings.loadCount)
    assertTrue(bookings.declinedIds.isEmpty())
    assertTrue(form.uiState.value.isQueued)
  }

  @Test
  fun create_neverReadsRequests() = runTest {
    fillForm()
    repository.result = listing

    viewModel.save()
    testDispatcher.scheduler.advanceUntilIdle()

    assertEquals(0, bookings.loadCount)
  }

  @Test
  fun confirmDecline_withoutAHeldSave_doesNothing() = runTest {
    val form = offeredEditForm()

    form.confirmDecline()
    testDispatcher.scheduler.advanceUntilIdle()

    assertTrue(repository.updatedListings.isEmpty())
  }

  // Location

  private val storedLocation = ListingLocation(46.5191, 6.5668, "Rolex Learning Center")

  @Test
  fun create_newListingHasNoLocation() = runTest {
    fillForm()
    viewModel.save()
    testDispatcher.scheduler.advanceUntilIdle()

    assertNull(viewModel.uiState.value.location)
    assertNull(repository.createdListing?.location)
  }

  @Test
  fun edit_loadsTheStoredLocationIntoTheForm() = runTest {
    repository.storedListing = storedItem.copy(location = storedLocation)
    val editViewModel = newForm("l1") { today }
    testDispatcher.scheduler.advanceUntilIdle()

    assertEquals(storedLocation, editViewModel.uiState.value.location)
    assertEquals(storedLocation, editViewModel.uiState.value.listing?.location)
  }

  // Unless the lender changes it, saving an edit must send the stored location back.
  @Test
  fun edit_saveKeepsTheStoredLocation() = runTest {
    repository.storedListing = storedItem.copy(location = storedLocation)
    val editViewModel = newForm("l1") { today }
    testDispatcher.scheduler.advanceUntilIdle()
    repository.result = storedItem.copy(price = 15.0, location = storedLocation)

    editViewModel.updatePrice("15")
    editViewModel.save()
    testDispatcher.scheduler.advanceUntilIdle()

    assertEquals(storedLocation, repository.updatedListings.single().location)
  }

  @Test
  fun edit_ofAListingWithoutLocation_savesNone() = runTest {
    val editViewModel = editForm()
    repository.result = storedItem

    editViewModel.save()
    testDispatcher.scheduler.advanceUntilIdle()

    assertNull(repository.updatedListings.single().location)
  }

  @Test
  fun location_survivesTheAppBeingKilled() = runTest {
    repository.storedListing = storedItem.copy(location = storedLocation)
    newForm("l1") { today }
    testDispatcher.scheduler.advanceUntilIdle()

    assertEquals(storedLocation.latitude, savedStateHandle.get<Double>("locationLatitude"))
    assertEquals(storedLocation.longitude, savedStateHandle.get<Double>("locationLongitude"))
    assertEquals(storedLocation.name, savedStateHandle.get<String>("locationName"))

    val restored = editForm(afterAppKilled(savedStateHandle))

    // Restored rather than reloaded, and still sent back on save.
    assertEquals(1, repository.getListingCalls)
    assertEquals(storedLocation, restored.uiState.value.location)
    assertEquals(storedLocation, restored.uiState.value.listing?.location)

    // editForm stored a listing without location, so only the restored one can be sent back.
    repository.result = storedItem.copy(location = storedLocation)
    restored.save()
    testDispatcher.scheduler.advanceUntilIdle()

    assertEquals(storedLocation, repository.updatedListings.single().location)
  }

  @Test
  fun location_partlySavedIsRestoredAsNone() {
    val handles =
        listOf(
            SavedStateHandle(mapOf("locationLongitude" to 6.5, "locationName" to "EPFL")),
            SavedStateHandle(mapOf("locationLatitude" to 46.5, "locationName" to "EPFL")),
            SavedStateHandle(mapOf("locationLatitude" to 46.5, "locationLongitude" to 6.5)),
        )

    handles.forEach { handle ->
      val restored = newForm(null, handle) { today }
      assertNull(restored.uiState.value.location)
    }
  }

  // Location picked on the map

  private val epfl = Campus.EPFL.centre
  private val lausanne = Coordinates(46.5167, 6.6291)
  private val ouchy = Coordinates(46.5065, 6.6265)

  private fun uiLocation() = viewModel.uiState.value.location

  @Test
  fun locateLender_opensThePickerWhereTheLenderIs() = runTest {
    locationRepository.location = lausanne

    viewModel.locateLender()
    testDispatcher.scheduler.advanceUntilIdle()

    assertEquals(1, locationRepository.calls)
    assertEquals(lausanne, viewModel.uiState.value.suggestedPoint)
    assertNull(uiLocation())
  }

  @Test
  fun locateLender_failureLeavesTheFormUnchangedWithoutError() = runTest {
    locationRepository.failure = IllegalStateException("No location")
    val before = viewModel.uiState.value

    viewModel.locateLender()
    testDispatcher.scheduler.advanceUntilIdle()

    assertEquals(1, locationRepository.calls)
    assertEquals(before, viewModel.uiState.value)
    assertEquals(epfl, viewModel.uiState.value.suggestedPoint)
  }

  @Test
  fun locateLender_isSkippedWhenALocationIsSet() = runTest {
    locationRepository.location = lausanne
    viewModel.setLocationPoint(ouchy)

    viewModel.locateLender()
    testDispatcher.scheduler.advanceUntilIdle()

    assertEquals(0, locationRepository.calls)
    assertEquals(ouchy, viewModel.uiState.value.suggestedPoint)
  }

  @Test
  fun locateLender_answeringAfterALocationWasChosen_keepsTheChosenPoint() = runTest {
    locationRepository.location = lausanne

    viewModel.locateLender()
    viewModel.setLocationPoint(ouchy)
    testDispatcher.scheduler.advanceUntilIdle()

    assertEquals(1, locationRepository.calls)
    assertEquals(ouchy, viewModel.uiState.value.suggestedPoint)
  }

  @Test
  fun setLocationPoint_onACampus_isNamedAfterIt() {
    val unil = Campus.UNIL.centre

    viewModel.setLocationPoint(unil)

    assertEquals(ListingLocation(unil.latitude, unil.longitude, "UNIL campus"), uiLocation())
    assertEquals(unil, viewModel.uiState.value.suggestedPoint)
    assertFalse(viewModel.uiState.value.showLocationNameError)
  }

  @Test
  fun setLocationPoint_offCampus_isLeftUnnamedAndBlocksSaving() {
    fillForm()

    viewModel.setLocationPoint(lausanne)

    assertEquals(ListingLocation(lausanne.latitude, lausanne.longitude, ""), uiLocation())
    assertNull(viewModel.uiState.value.listing)
    assertFalse(viewModel.uiState.value.canSave)
  }

  @Test
  fun locationNameError_showsOnlyOnceTheNameFieldIsLeft() {
    fillForm()
    viewModel.setLocationPoint(lausanne)
    // The lender has not had a chance to type a name yet.
    assertFalse(viewModel.uiState.value.showLocationNameError)

    viewModel.leaveLocationNameField()
    assertTrue(viewModel.uiState.value.showLocationNameError)

    viewModel.updateLocationName("Flat")
    assertFalse(viewModel.uiState.value.showLocationNameError)
    assertTrue(viewModel.uiState.value.canSave)
  }

  @Test
  fun setLocationPoint_offCampus_keepsTheNameTypedForThePreviousPoint() {
    viewModel.setLocationPoint(lausanne)
    viewModel.updateLocationName("Flat")

    viewModel.setLocationPoint(ouchy)
    assertEquals(ListingLocation(ouchy.latitude, ouchy.longitude, "Flat"), uiLocation())

    // A campus point names itself, replacing the typed name.
    viewModel.setLocationPoint(epfl)
    assertEquals("EPFL campus", uiLocation()?.name)
  }

  @Test
  fun setLocationPoint_movedOffACampus_dropsTheCampusName() {
    fillForm()
    viewModel.setLocationPoint(epfl)

    viewModel.setLocationPoint(lausanne)

    assertEquals(ListingLocation(lausanne.latitude, lausanne.longitude, ""), uiLocation())
    assertFalse(viewModel.uiState.value.canSave)
  }

  // Town suggested off campus (#395)

  private fun locationName() = uiLocation()?.name

  private fun nameSuggested() = viewModel.uiState.value.locationNameSuggested

  @Test
  fun setLocationPoint_offCampus_suggestsTheTownOnceFound() = runTest {
    placeNameRepository.town = "Lausanne"

    viewModel.setLocationPoint(lausanne)
    assertEquals("", locationName())
    assertFalse(nameSuggested())

    testDispatcher.scheduler.advanceUntilIdle()
    assertEquals(ListingLocation(lausanne.latitude, lausanne.longitude, "Lausanne"), uiLocation())
    assertTrue(nameSuggested())
    assertEquals(1, placeNameRepository.calls)

    // The suggestion stays editable, and is then the lender's own name.
    viewModel.updateLocationName("Lausanne gare")
    assertEquals("Lausanne gare", locationName())
    assertFalse(nameSuggested())
  }

  @Test
  fun setLocationPoint_onACampus_isSuggestedWithoutALookup() = runTest {
    placeNameRepository.town = "Ecublens"

    viewModel.setLocationPoint(epfl)
    testDispatcher.scheduler.advanceUntilIdle()

    assertEquals("EPFL campus", locationName())
    assertTrue(nameSuggested())
    assertEquals(0, placeNameRepository.calls)
  }

  @Test
  fun setLocationPoint_offCampus_keepsATypedNameWithoutALookup() = runTest {
    placeNameRepository.town = "Lausanne"
    viewModel.setLocationPoint(lausanne)
    viewModel.updateLocationName("Flat")

    viewModel.setLocationPoint(ouchy)
    testDispatcher.scheduler.advanceUntilIdle()

    assertEquals(ListingLocation(ouchy.latitude, ouchy.longitude, "Flat"), uiLocation())
    assertFalse(nameSuggested())
    // The lookup for the first point was cancelled by the typing, before it was asked.
    assertEquals(0, placeNameRepository.calls)
  }

  @Test
  fun setLocationPoint_movedOffACampus_replacesTheCampusNameWithTheTown() = runTest {
    placeNameRepository.town = "Lausanne"
    viewModel.setLocationPoint(epfl)

    viewModel.setLocationPoint(lausanne)
    testDispatcher.scheduler.advanceUntilIdle()

    assertEquals("Lausanne", locationName())
    assertTrue(nameSuggested())
  }

  @Test
  fun setLocationPoint_movedFromASuggestedTown_suggestsTheNewTown() = runTest {
    placeNameRepository.town = "Lausanne"
    viewModel.setLocationPoint(lausanne)
    testDispatcher.scheduler.advanceUntilIdle()

    placeNameRepository.town = "Pully"
    viewModel.setLocationPoint(ouchy)
    assertEquals("", locationName())

    testDispatcher.scheduler.advanceUntilIdle()
    assertEquals(ListingLocation(ouchy.latitude, ouchy.longitude, "Pully"), uiLocation())
    assertEquals(2, placeNameRepository.calls)
  }

  @Test
  fun townFoundAfterTheLenderTyped_isNotApplied() = runTest {
    placeNameRepository.town = "Lausanne"
    placeNameRepository.gate = CompletableDeferred()
    viewModel.setLocationPoint(lausanne)
    testDispatcher.scheduler.runCurrent()
    assertEquals(1, placeNameRepository.calls)

    viewModel.updateLocationName("Flat")
    placeNameRepository.gate!!.complete(Unit)
    testDispatcher.scheduler.advanceUntilIdle()

    assertEquals("Flat", locationName())
    assertFalse(nameSuggested())
  }

  @Test
  fun townFoundAfterThePinMoved_isNotApplied() = runTest {
    val gate = CompletableDeferred<Unit>()
    placeNameRepository.gate = gate
    placeNameRepository.town = "Lausanne"
    viewModel.setLocationPoint(lausanne)
    testDispatcher.scheduler.runCurrent()

    viewModel.setLocationPoint(ouchy)
    testDispatcher.scheduler.runCurrent()
    placeNameRepository.town = "Pully"
    gate.complete(Unit)
    testDispatcher.scheduler.advanceUntilIdle()

    // Only the latest point's town names it.
    assertEquals(ListingLocation(ouchy.latitude, ouchy.longitude, "Pully"), uiLocation())
    assertEquals(2, placeNameRepository.calls)
  }

  @Test
  fun clearLocation_dropsTheTownBeingLookedUp() = runTest {
    placeNameRepository.town = "Lausanne"
    placeNameRepository.gate = CompletableDeferred()
    viewModel.setLocationPoint(lausanne)
    testDispatcher.scheduler.runCurrent()

    viewModel.clearLocation()
    placeNameRepository.gate!!.complete(Unit)
    testDispatcher.scheduler.advanceUntilIdle()

    assertNull(uiLocation())
    assertFalse(nameSuggested())
  }

  @Test
  fun townNotFound_leavesTheNameBlankWithoutError_andTheFormStillSaves() = runTest {
    placeNameRepository.town = null
    repository.result = listing
    fillForm()

    viewModel.setLocationPoint(lausanne)
    testDispatcher.scheduler.advanceUntilIdle()

    assertEquals(1, placeNameRepository.calls)
    assertEquals("", locationName())
    assertFalse(nameSuggested())
    assertNull(viewModel.uiState.value.saveError)
    assertFalse(viewModel.uiState.value.showLocationNameError)

    viewModel.updateLocationName("Flat")
    viewModel.save()
    testDispatcher.scheduler.advanceUntilIdle()
    assertEquals("Flat", repository.createdListing?.location?.name)
  }

  @Test
  fun suggestedName_survivesTheAppBeingKilled() = runTest {
    placeNameRepository.town = "Lausanne"
    viewModel.setLocationPoint(lausanne)
    testDispatcher.scheduler.advanceUntilIdle()

    val restored = newForm(null, afterAppKilled(savedStateHandle)) { today }
    assertEquals("Lausanne", restored.uiState.value.location?.name)
    assertTrue(restored.uiState.value.locationNameSuggested)

    // Still a suggestion, so moving the pin replaces it rather than keeping it as typed.
    placeNameRepository.town = "Pully"
    restored.setLocationPoint(ouchy)
    testDispatcher.scheduler.advanceUntilIdle()
    assertEquals("Pully", restored.uiState.value.location?.name)
  }

  @Test
  fun edit_listingOnACampusMovedOffIt_getsTheTown() = runTest {
    repository.storedListing =
        storedItem.copy(location = ListingLocation(epfl.latitude, epfl.longitude, "EPFL campus"))
    val editViewModel = newForm("l1") { today }
    testDispatcher.scheduler.advanceUntilIdle()
    placeNameRepository.town = "Lausanne"

    editViewModel.setLocationPoint(lausanne)
    testDispatcher.scheduler.advanceUntilIdle()

    assertEquals("Lausanne", editViewModel.uiState.value.location?.name)
    assertTrue(editViewModel.uiState.value.locationNameSuggested)
  }

  @Test
  fun locateLender_asksOnceAtATime() = runTest {
    locationRepository.location = lausanne

    viewModel.locateLender()
    viewModel.locateLender()
    testDispatcher.scheduler.advanceUntilIdle()
    assertEquals(1, locationRepository.calls)

    // Once the first request is over, the lender can be located again.
    viewModel.locateLender()
    testDispatcher.scheduler.advanceUntilIdle()
    assertEquals(2, locationRepository.calls)
  }

  @Test
  fun locateLender_whileTheEditedListingLoads_asksNothing() = runTest {
    locationRepository.location = lausanne
    repository.storedListing = storedItem.copy(location = storedLocation)
    repository.pendingLoad = CompletableDeferred()
    val editViewModel = newForm("l1")
    testDispatcher.scheduler.runCurrent()

    editViewModel.locateLender()
    repository.pendingLoad!!.complete(Unit)
    testDispatcher.scheduler.advanceUntilIdle()

    assertEquals(0, locationRepository.calls)
    assertEquals(
        Coordinates(storedLocation.latitude, storedLocation.longitude),
        editViewModel.uiState.value.suggestedPoint,
    )
  }

  @Test
  fun updateLocationName_dropsLeadingSpacesAndCapsTheLength() {
    viewModel.setLocationPoint(lausanne)

    viewModel.updateLocationName("  Flat ")
    assertEquals("Flat ", uiLocation()?.name)

    viewModel.updateLocationName("a".repeat(MAX_LOCATION_NAME_LENGTH + 5))
    assertEquals("a".repeat(MAX_LOCATION_NAME_LENGTH), uiLocation()?.name)
  }

  @Test
  fun updateLocationName_withoutALocation_changesNothing() {
    viewModel.updateLocationName("Flat")

    assertEquals(ListingFormUiState(today = today), viewModel.uiState.value)
  }

  @Test
  fun clearLocation_removesItAndTheNameError() {
    fillForm()
    viewModel.setLocationPoint(lausanne)
    viewModel.leaveLocationNameField()

    viewModel.clearLocation()

    assertNull(uiLocation())
    assertFalse(viewModel.uiState.value.showLocationNameError)
    assertTrue(viewModel.uiState.value.canSave)

    // A point picked again starts without the error, until its name field is left.
    viewModel.setLocationPoint(ouchy)
    assertFalse(viewModel.uiState.value.showLocationNameError)
  }

  @Test
  fun create_savesTheLocationWithItsNameTrimmed() = runTest {
    repository.result = listing
    fillForm()
    viewModel.setLocationPoint(lausanne)
    viewModel.updateLocationName("Flat  ")

    viewModel.save()
    testDispatcher.scheduler.advanceUntilIdle()

    assertEquals(
        ListingLocation(lausanne.latitude, lausanne.longitude, "Flat"),
        repository.createdListing?.location,
    )
  }

  @Test
  fun locationChanges_areIgnoredWhileTheEditedListingLoads() = runTest {
    repository.storedListing = storedItem.copy(location = storedLocation)
    repository.pendingLoad = CompletableDeferred()
    val editViewModel = newForm("l1")
    testDispatcher.scheduler.runCurrent()

    editViewModel.setLocationPoint(lausanne)
    editViewModel.updateLocationName("Flat")
    editViewModel.clearLocation()
    assertNull(editViewModel.uiState.value.location)
    assertEquals(epfl, editViewModel.uiState.value.suggestedPoint)

    repository.pendingLoad!!.complete(Unit)
    testDispatcher.scheduler.advanceUntilIdle()
    assertEquals(storedLocation, editViewModel.uiState.value.location)
  }

  @Test
  fun edit_opensThePickerOnTheStoredLocation_orEpflWithoutOne() = runTest {
    repository.storedListing = storedItem.copy(location = ListingLocation(46.5, 6.6, "Flat"))
    val withLocation = newForm("l1", SavedStateHandle())
    testDispatcher.scheduler.advanceUntilIdle()

    assertEquals(Coordinates(46.5, 6.6), withLocation.uiState.value.suggestedPoint)
    assertEquals(epfl, editForm().uiState.value.suggestedPoint)
  }

  @Test
  fun edit_savesTheChangedLocation() = runTest {
    repository.storedListing = storedItem.copy(location = storedLocation)
    val editViewModel = newForm("l1") { today }
    testDispatcher.scheduler.advanceUntilIdle()
    repository.result = storedItem

    editViewModel.setLocationPoint(Campus.UNIL.centre)
    editViewModel.save()
    testDispatcher.scheduler.advanceUntilIdle()

    assertEquals("UNIL campus", repository.updatedListings.single().location?.name)
  }

  @Test
  fun suggestedPointAndUnnamedLocation_surviveTheAppBeingKilled() = runTest {
    fun restored() = newForm(null, afterAppKilled(savedStateHandle)) { today }.uiState.value
    locationRepository.location = lausanne
    viewModel.locateLender()
    testDispatcher.scheduler.advanceUntilIdle()

    assertEquals(lausanne, restored().suggestedPoint)

    // A name still being typed, even blank, comes back as it was.
    viewModel.setLocationPoint(ouchy)
    viewModel.updateLocationName(" ")
    viewModel.leaveLocationNameField()
    val form = restored()
    assertEquals(ouchy, form.suggestedPoint)
    assertEquals(ListingLocation(ouchy.latitude, ouchy.longitude, ""), form.location)
    assertTrue(form.showLocationNameError)
  }

  @Test
  fun suggestedPoint_partlySavedIsRestoredAsEpfl() {
    listOf("suggestedLatitude", "suggestedLongitude").forEach { key ->
      val handle = SavedStateHandle(mapOf(key to 46.5))
      val restored = newForm(null, handle) { today }
      assertEquals(epfl, restored.uiState.value.suggestedPoint)
    }
  }

  @Test
  fun isOnline_followsTheConnectivityRepository() = runTest {
    connectivity.isOnline.value = false
    val form = newForm(null, SavedStateHandle())
    assertFalse(form.uiState.value.isOnline)

    connectivity.isOnline.value = true
    testDispatcher.scheduler.advanceUntilIdle()
    assertTrue(form.uiState.value.isOnline)
  }

  @Test
  fun isOnline_isKeptWhenTheEditedListingLoads() = runTest {
    repository.storedListing = storedItem
    repository.pendingLoad = CompletableDeferred()
    val form = newForm("l1")
    testDispatcher.scheduler.advanceUntilIdle()
    connectivity.isOnline.value = false
    testDispatcher.scheduler.advanceUntilIdle()

    repository.pendingLoad!!.complete(Unit)
    testDispatcher.scheduler.advanceUntilIdle()

    assertEquals(storedItem.title, form.uiState.value.title)
    assertFalse(form.uiState.value.isOnline)
  }

  @Test
  fun isOnline_isKeptWhenTheFormResetsAfterSaving() = runTest {
    // Created offline, a listing is queued instead: the connection drops during the upload.
    repository.pendingResult = CompletableDeferred()
    fillForm()

    viewModel.save()
    testDispatcher.scheduler.advanceUntilIdle()
    connectivity.isOnline.value = false
    testDispatcher.scheduler.advanceUntilIdle()
    repository.pendingResult!!.complete(listing)
    testDispatcher.scheduler.advanceUntilIdle()

    assertEquals(listing, viewModel.uiState.value.savedListing)
    assertFalse(viewModel.uiState.value.isOnline)
  }

  // Offline creation (#409)

  /** Fills the form with [listing] and two photos, offline, then saves it. */
  private fun saveOffline() {
    connectivity.isOnline.value = false
    testDispatcher.scheduler.advanceUntilIdle()
    fillForm()
    viewModel.addPhotos(uris(2))
    viewModel.save()
    testDispatcher.scheduler.advanceUntilIdle()
  }

  @Test
  fun create_offline_queuesTheListingUnderANewIdInsteadOfUploading() = runTest {
    saveOffline()

    val draft = pendingQueue.pending.value.single()
    assertEquals("listing-1", draft.id)
    assertEquals(listing.copy(images = uris(2)), draft.listing)
    assertEquals(0, repository.calls)
    assertNull(repository.createdListing)
  }

  @Test
  fun create_offline_resetsTheFormDeletesThePhotosAndReportsItQueued() = runTest {
    saveOffline()

    assertEquals(uris(2), photoStorage.deleted)
    assertEquals(
        ListingFormUiState(
            today = today,
            isQueued = true,
            isOnline = false,
        ),
        viewModel.uiState.value,
    )
    assertNull(viewModel.uiState.value.savedListing)
  }

  @Test
  fun clearQueued_clearsTheEventAndKeepsTheDraft() = runTest {
    saveOffline()

    viewModel.clearQueued()

    assertFalse(viewModel.uiState.value.isQueued)
    assertEquals(1, pendingQueue.pending.value.size)
  }

  @Test
  fun create_offline_failedQueueKeepsTheFormAndPhotosAndShowsTheError() = runTest {
    pendingQueue.failure = AppException(AppError.UNAUTHENTICATED)

    saveOffline()

    val state = viewModel.uiState.value
    assertEquals(AppError.UNAUTHENTICATED, state.saveError)
    assertFalse(state.isSaving)
    assertFalse(state.isQueued)
    assertEquals("Math tutoring", state.title)
    assertEquals(uris(2), state.photos)
    assertTrue(photoStorage.deleted.isEmpty())
    assertTrue(pendingQueue.pending.value.isEmpty())
  }

  @Test
  fun create_online_isUploadedAndNotQueued() = runTest {
    repository.result = listing

    fillForm()
    viewModel.save()
    testDispatcher.scheduler.advanceUntilIdle()

    assertEquals(listing, repository.createdListing)
    assertTrue(pendingQueue.pending.value.isEmpty())
    assertFalse(viewModel.uiState.value.isQueued)
  }

  @Test
  fun edit_offline_isQueuedAgainstTheLoadedListingInsteadOfSaved() = runTest {
    val editViewModel = editForm()
    connectivity.isOnline.value = false
    testDispatcher.scheduler.advanceUntilIdle()
    editViewModel.updatePrice("15")

    editViewModel.save()
    testDispatcher.scheduler.advanceUntilIdle()

    assertTrue(repository.updatedListings.isEmpty())
    val change = pendingQueue.changes.value.single()
    assertEquals(15.0, change.edit!!.price, 0.0)
    assertEquals(storedItem, change.base)
    assertTrue(editViewModel.uiState.value.isQueued)
  }

  private suspend fun queueEdit(title: String, paused: Boolean? = null) =
      pendingQueue.enqueueChange(
          "l1",
          paused,
          edit = storedItem.copy(title = title),
          base = storedItem,
      )

  @Test
  fun edit_opensFromTheOwnersQueuedEdit_andSavingOfflineQueuesTheNewVersion() = runTest {
    queueEdit("Queued drill")
    connectivity.isOnline.value = false
    val editViewModel = editForm()
    assertEquals("Queued drill", editViewModel.uiState.value.title)
    assertTrue(editViewModel.uiState.value.isEditQueued)

    editViewModel.updateTitle("Final drill")
    editViewModel.addPhotos(uris(1))
    editViewModel.save()
    testDispatcher.scheduler.advanceUntilIdle()

    val change = pendingQueue.changes.value.single()
    // The form leaves the owner out, as for an edit saved online.
    assertEquals(
        storedItem.copy(title = "Final drill", images = uris(1), ownerUid = null),
        change.edit,
    )
    assertEquals(storedItem, change.base)
    assertEquals(uris(1), photoStorage.deleted)
    assertEquals("Final drill", editViewModel.uiState.value.title)
  }

  @Test
  fun edit_fromAQueuedEdit_takesTheBookedDaysFromTheListingRead() = runTest {
    // The queue keeps the edit without booked days, and one of its offered days was booked since.
    pendingQueue.enqueueChange(
        "l1",
        null,
        edit =
            storedItem.copy(
                title = "Queued drill",
                availableDates = setOf(today.plusDays(1), today.plusDays(3)),
            ),
        base = storedItem,
    )

    val state = bookedEditForm().uiState.value

    assertEquals("Queued drill", state.title)
    assertEquals(setOf(today.plusDays(1), today.plusDays(2)), state.bookedDates)
    assertEquals(setOf(today.plusDays(3)), state.availableDates)
  }

  @Test
  fun edit_ignoresAnotherAccountsQueuedEdit() = runTest {
    pendingQueue.ownerUid = "someone-else"
    queueEdit("Queued drill")

    val state = editForm().uiState.value

    assertEquals(storedItem.title, state.title)
    assertFalse(state.isEditQueued)
  }

  @Test
  fun edit_savedOnline_behindAQueuedChange_isQueuedAfterIt_keepingItsPause() = runTest {
    queueEdit("Queued", paused = true)
    val editViewModel = editForm()
    editViewModel.updateTitle("Final drill")

    editViewModel.save()
    testDispatcher.scheduler.advanceUntilIdle()

    // Written now, the sync could save the queued edit after it and undo it.
    assertTrue(repository.updatedListings.isEmpty())
    val change = pendingQueue.changes.value.single()
    assertEquals("Final drill", change.edit?.title)
    assertEquals(storedItem, change.base)
    assertEquals(true, change.paused)
    assertTrue(editViewModel.uiState.value.isQueued)
  }

  @Test
  fun edit_savedOnline_behindAQueuedPause_isQueuedWithIt() = runTest {
    pendingQueue.enqueueChange("l1", paused = true)
    val editViewModel = editForm()
    editViewModel.updateTitle("Final drill")

    editViewModel.save()
    testDispatcher.scheduler.advanceUntilIdle()

    assertTrue(repository.updatedListings.isEmpty())
    val change = pendingQueue.changes.value.single()
    assertEquals("Final drill", change.edit?.title)
    assertEquals(storedItem, change.base)
    assertEquals(true, change.paused)
  }

  // Max rental days (#260)

  /** Fills the form with a complete item, leaving its max rental days to each test. */
  private fun fillItemForm() {
    viewModel.updateTitle("Drill")
    viewModel.updateDescription("Works well")
    viewModel.updatePrice("5")
    viewModel.selectCategory(ListingCategory.ITEM_TOOLS)
    viewModel.addPhotos(uris(1))
  }

  private fun builtMaxRentalDays() = (viewModel.uiState.value.listing as ItemListing).maxRentalDays

  @Test
  fun updateMaxRentalDays_putsTheTypedDaysInTheListing() {
    fillItemForm()

    viewModel.updateMaxRentalDays("14")

    assertEquals("14", viewModel.uiState.value.maxRentalDays)
    assertEquals(14, builtMaxRentalDays())
  }

  @Test
  fun updateMaxRentalDays_ignoresLettersAndAFourthDigit() {
    viewModel.updateMaxRentalDays("14")
    viewModel.updateMaxRentalDays("14a")
    viewModel.updateMaxRentalDays("1400")

    assertEquals("14", viewModel.uiState.value.maxRentalDays)
  }

  @Test
  fun maxRentalDaysError_onlyShowsOnceTheFieldIsLeft_andBlocksSaving() {
    fillItemForm()
    listOf("0", "250").forEach { days ->
      viewModel.updateMaxRentalDays(days)
      assertFalse(days, viewModel.uiState.value.showRentalDaysError)
      assertFalse(days, viewModel.uiState.value.canSave)
    }

    viewModel.leaveMaxRentalDaysField()

    assertTrue(viewModel.uiState.value.showRentalDaysError)
    assertNull(viewModel.uiState.value.listing)
    assertFalse(viewModel.uiState.value.canSave)
  }

  @Test
  fun maxRentalDaysError_clearsOnceTheValueIsFixed() {
    fillItemForm()
    viewModel.updateMaxRentalDays("0")
    viewModel.leaveMaxRentalDaysField()

    viewModel.updateMaxRentalDays("30")

    assertFalse(viewModel.uiState.value.showRentalDaysError)
    assertTrue(viewModel.uiState.value.canSave)
    assertEquals(30, builtMaxRentalDays())
  }

  @Test
  fun emptyMaxRentalDays_meansNoLimit_andShowsNoError() {
    fillItemForm()

    viewModel.leaveMaxRentalDaysField()

    assertFalse(viewModel.uiState.value.showRentalDaysError)
    assertTrue(viewModel.uiState.value.canSave)
    assertNull(builtMaxRentalDays())
  }

  @Test
  fun service_ignoresTheMaxRentalDaysAndNeverShowsItsError() {
    viewModel.updateMaxRentalDays("0")
    viewModel.leaveMaxRentalDaysField()
    fillForm()

    assertFalse(viewModel.uiState.value.showRentalDaysError)
    assertEquals(listing, viewModel.uiState.value.listing)
  }

  // Like the refund value, the typed days and the touched flag are kept while on a service.
  @Test
  fun switchingBackToItem_bringsBackTheMaxRentalDaysAndItsError() {
    fillItemForm()
    viewModel.updateMaxRentalDays("0")
    viewModel.leaveMaxRentalDaysField()

    viewModel.selectType(ListingType.SERVICE)
    viewModel.selectType(ListingType.ITEM)

    assertEquals("0", viewModel.uiState.value.maxRentalDays)
    assertTrue(viewModel.uiState.value.showRentalDaysError)
  }

  @Test
  fun create_sendsTheMaxRentalDaysOfItems() = runTest {
    repository.result = storedItem
    fillItemForm()
    viewModel.updateMaxRentalDays("7")

    viewModel.save()
    testDispatcher.scheduler.advanceUntilIdle()

    assertEquals(7, (repository.createdListing as ItemListing).maxRentalDays)
  }

  @Test
  fun create_offline_theQueuedDraftKeepsTheMaxRentalDays() = runTest {
    connectivity.isOnline.value = false
    testDispatcher.scheduler.advanceUntilIdle()
    fillItemForm()
    viewModel.updateMaxRentalDays("7")

    viewModel.save()
    testDispatcher.scheduler.advanceUntilIdle()

    assertEquals(7, (pendingQueue.pending.value.single().listing as ItemListing).maxRentalDays)
  }

  @Test
  fun edit_clearingTheMaxRentalDays_savesNoLimit() = runTest {
    val editViewModel = editForm()
    repository.result = storedItem.copy(maxRentalDays = null)

    editViewModel.updateMaxRentalDays("")
    editViewModel.save()
    testDispatcher.scheduler.advanceUntilIdle()

    assertNull((repository.updatedListings.single() as ItemListing).maxRentalDays)
  }

  @Test
  fun edit_changingTheMaxRentalDays_savesTheNewLimit() = runTest {
    val editViewModel = editForm()
    repository.result = storedItem.copy(maxRentalDays = 10)

    editViewModel.updateMaxRentalDays("10")
    editViewModel.save()
    testDispatcher.scheduler.advanceUntilIdle()

    assertEquals(10, (repository.updatedListings.single() as ItemListing).maxRentalDays)
  }

  @Test
  fun edit_opensFromAQueuedEdit_withItsMaxRentalDays() = runTest {
    pendingQueue.enqueueChange(
        "l1",
        paused = null,
        edit = storedItem.copy(maxRentalDays = 21),
        base = storedItem,
    )

    val editViewModel = editForm()

    assertEquals("21", editViewModel.uiState.value.maxRentalDays)
  }

  @Test
  fun edit_maxRentalDaysTypedBeforeTheLoad_isReplacedByTheLoadedListing() = runTest {
    repository.storedListing = storedItem
    repository.pendingLoad = CompletableDeferred()
    val editViewModel = newForm("l1")
    testDispatcher.scheduler.runCurrent()

    editViewModel.updateMaxRentalDays("30")
    editViewModel.leaveMaxRentalDaysField()
    repository.pendingLoad!!.complete(Unit)
    testDispatcher.scheduler.advanceUntilIdle()

    assertEquals("7", editViewModel.uiState.value.maxRentalDays)
    assertFalse(editViewModel.uiState.value.maxRentalDaysTouched)
  }

  @Test
  fun maxRentalDaysAndItsError_surviveTheAppBeingKilled() {
    viewModel.updateMaxRentalDays("250")
    viewModel.leaveMaxRentalDaysField()

    val restored = newForm(null, afterAppKilled(savedStateHandle)) { today }.uiState.value

    assertEquals("250", restored.maxRentalDays)
    assertTrue(restored.maxRentalDaysTouched)
    assertTrue(restored.showRentalDaysError)
  }

  // Every listing needs a photo (#675)

  @Test
  fun aFormWithoutAPhoto_cannotBeSaved_untilOneIsAdded_andAFreshFormDoesNotFlagIt() {
    viewModel.selectType(ListingType.SERVICE)
    viewModel.updateTitle("Math tutoring")
    viewModel.updateDescription("One-hour session")
    viewModel.updatePrice("25")
    viewModel.selectCategory(ListingCategory.SERVICE_TUTORING)

    assertNull(viewModel.uiState.value.listing)
    assertFalse(viewModel.uiState.value.canSave)
    // The user has not had the chance to add one yet.
    assertFalse(viewModel.uiState.value.showPhotoError)

    viewModel.addPhotos(uris(1))

    assertEquals(listing, viewModel.uiState.value.listing)
    assertTrue(viewModel.uiState.value.canSave)
    assertFalse(viewModel.uiState.value.showPhotoError)
  }

  @Test
  fun savingAFormThatNeverHadAPhoto_flagsTheMissingPhoto_andSavesNothing() = runTest {
    viewModel.selectType(ListingType.SERVICE)
    viewModel.updateTitle("Math tutoring")
    viewModel.updateDescription("One-hour session")
    viewModel.updatePrice("25")
    viewModel.selectCategory(ListingCategory.SERVICE_TUTORING)

    viewModel.save()
    testDispatcher.scheduler.advanceUntilIdle()

    assertTrue(viewModel.uiState.value.showPhotoError)
    assertNull(repository.createdListing)
    assertTrue(pendingQueue.pending.value.isEmpty())
  }

  @Test
  fun create_withoutAPhoto_savesNothing() = runTest {
    fillForm()
    viewModel.removePhoto(uris(1).single())

    viewModel.save()
    testDispatcher.scheduler.advanceUntilIdle()

    assertNull(repository.createdListing)
    assertTrue(pendingQueue.pending.value.isEmpty())
  }

  @Test
  fun removingTheLastNewPhoto_flagsTheMissingPhoto_untilOneIsAddedAgain() {
    fillForm()
    viewModel.addPhotos(uris(2))

    viewModel.removePhoto(uris(2)[1])
    assertTrue(viewModel.uiState.value.photosTouched)
    // One photo is left, so there is nothing to flag.
    assertFalse(viewModel.uiState.value.showPhotoError)

    viewModel.removePhoto(uris(1).single())
    assertTrue(viewModel.uiState.value.showPhotoError)
    assertFalse(viewModel.uiState.value.canSave)

    viewModel.addPhotos(uris(1))
    assertFalse(viewModel.uiState.value.showPhotoError)
    assertTrue(viewModel.uiState.value.canSave)
  }

  @Test
  fun removingAPhotoWhileSaving_isIgnored_andFlagsNothing() = runTest {
    repository.pendingResult = CompletableDeferred()
    fillForm()
    viewModel.save()
    testDispatcher.scheduler.runCurrent()

    viewModel.removePhoto(uris(1).single())

    assertFalse(viewModel.uiState.value.photosTouched)
    assertFalse(viewModel.uiState.value.showPhotoError)
  }

  @Test
  fun editingAStoredListingWithoutAPhoto_flagsItRightAway_andCannotBeSavedUntilOneIsAdded() =
      runTest {
        val editViewModel = editForm(stored = storedItem.copy(imagePaths = emptyList()))

        assertTrue(editViewModel.uiState.value.showPhotoError)
        assertFalse(editViewModel.uiState.value.canSave)
        editViewModel.save()
        testDispatcher.scheduler.advanceUntilIdle()
        assertTrue(repository.updatedListings.isEmpty())

        editViewModel.addPhotos(uris(1))
        assertFalse(editViewModel.uiState.value.showPhotoError)
        assertTrue(editViewModel.uiState.value.canSave)
        repository.result = storedItem
        editViewModel.save()
        testDispatcher.scheduler.advanceUntilIdle()
        assertEquals(uris(1), repository.updatedListings.single().images)
      }

  @Test
  fun editingAStoredListingWithPhotos_flagsNothing() {
    val editViewModel = editForm()

    assertFalse(editViewModel.uiState.value.showPhotoError)
    assertTrue(editViewModel.uiState.value.canSave)
  }

  @Test
  fun removingTheLastStoredPhoto_flagsTheMissingPhoto_andBlocksSaving() {
    val editViewModel = editForm(stored = storedItem.copy(imagePaths = listOf(storedPaths[0])))
    assertFalse(editViewModel.uiState.value.showPhotoError)

    editViewModel.removeStoredPhoto(storedPaths[0])

    assertTrue(editViewModel.uiState.value.photosTouched)
    assertTrue(editViewModel.uiState.value.showPhotoError)
    assertFalse(editViewModel.uiState.value.canSave)
  }

  @Test
  fun removedPhotoFlag_survivesTheAppBeingKilled() {
    fillForm()
    viewModel.removePhoto(uris(1).single())

    val restored = newForm(null, afterAppKilled(savedStateHandle))

    assertTrue(restored.uiState.value.photosTouched)
    assertTrue(restored.uiState.value.showPhotoError)
  }

  @Test
  fun aRestoredFormWhosePhotosWereNeverRemoved_flagsNothing() {
    viewModel.updateTitle("Math tutoring")

    val restored = newForm(null, afterAppKilled(savedStateHandle))

    assertFalse(restored.uiState.value.photosTouched)
    assertFalse(restored.uiState.value.showPhotoError)
  }
}
