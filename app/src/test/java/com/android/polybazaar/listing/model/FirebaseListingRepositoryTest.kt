// Co-authored-by: Copilot GPT-5.6 Terra
// Co-authored-by: Claude Code (Claude Opus 5.5, Claude Sonnet 5.5, Claude Fable 5.2)
// Co-authored-by: Copilot Claude Sonnet 5.5
package com.android.polybazaar.listing.model

import android.net.Uri
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.android.polybazaar.error.model.AppError
import com.android.polybazaar.error.model.toAppError
import com.android.polybazaar.photo.PhotoCompressor
import com.google.android.gms.tasks.TaskCompletionSource
import com.google.android.gms.tasks.Tasks
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.firestore.CollectionReference
import com.google.firebase.firestore.DocumentReference
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.EventListener
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.ListenerRegistration
import com.google.firebase.firestore.MetadataChanges
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.QuerySnapshot
import com.google.firebase.firestore.SnapshotMetadata
import com.google.firebase.firestore.Source
import com.google.firebase.firestore.Transaction
import com.google.firebase.storage.FirebaseStorage
import com.google.firebase.storage.StorageReference
import com.google.firebase.storage.UploadTask
import java.time.LocalDate
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.any
import org.mockito.kotlin.argumentCaptor
import org.mockito.kotlin.eq
import org.mockito.kotlin.inOrder
import org.mockito.kotlin.mock
import org.mockito.kotlin.never
import org.mockito.kotlin.times
import org.mockito.kotlin.verify
import org.mockito.kotlin.verifyNoInteractions
import org.mockito.kotlin.whenever

// Robolectric, so that Uri.parse builds the photos to upload.
@RunWith(AndroidJUnit4::class)
@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
class FirebaseListingRepositoryTest {

  private lateinit var firestore: FirebaseFirestore
  private lateinit var storage: FirebaseStorage
  private lateinit var auth: FirebaseAuth
  private lateinit var listings: CollectionReference
  // The listing at listingId, which get, update and delete use.
  private lateinit var document: DocumentReference
  // A new document, which only createListing uses: a separate mock, so a test fails if an update
  // writes to a new document instead of the existing one.
  private lateinit var newDocument: DocumentReference
  private lateinit var storageRoot: StorageReference
  private lateinit var imageReference: StorageReference
  private lateinit var repository: FirebaseListingRepository

  private val uid = "user-123"
  private val listingId = "listing-456"
  private val photoBytes = byteArrayOf(1, 2, 3)
  private val compressedPhotos = mutableListOf<Uri>()

  /** A valid stored ITEM without a rental duration. */
  private val itemFields =
      mapOf(
          "ownerUid" to uid,
          "type" to "ITEM",
          "category" to "item_tools",
          "price" to 8.0,
          "title" to "Bosch drill set",
          "description" to "With bits",
          "refundValue" to 120.0,
      )

  /** [itemFields] with a stored photo, as every listing needs one. */
  private val storedItemFields =
      itemFields + ("imagePaths" to listOf("listings/$uid/$listingId/images/0"))

  @Before
  fun setUp() {
    firestore = mock()
    storage = mock()
    auth = mock()
    listings = mock()
    document = mock()
    newDocument = mock()
    storageRoot = mock()
    imageReference = mock()

    val user = mock<FirebaseUser>()
    whenever(user.uid).thenReturn(uid)
    whenever(auth.currentUser).thenReturn(user)
    whenever(firestore.collection("listings")).thenReturn(listings)
    whenever(listings.document()).thenReturn(newDocument)
    whenever(listings.document(listingId)).thenReturn(document)
    whenever(newDocument.id).thenReturn(listingId)
    whenever(document.id).thenReturn(listingId)
    whenever(storage.reference).thenReturn(storageRoot)
    whenever(storageRoot.child("listings/$uid/$listingId/images/0")).thenReturn(imageReference)

    compressedPhotos.clear()
    val compressor = PhotoCompressor { photo ->
      compressedPhotos += photo
      photoBytes
    }
    repository = FirebaseListingRepository(compressor, firestore, storage, auth)
  }

  @Test
  fun newListingId_isAnIdGeneratedForANewListingsDocument_withoutWriting() {
    assertEquals(listingId, repository.newListingId())

    verify(listings).document()
    verify(newDocument, never()).set(any<Map<String, Any>>())
  }

  @Test
  fun createListing_uploadsImagesAndStoresItemData() = runTest {
    val imageUri = Uri.parse("content://images/0")
    val uploadTask = mock<UploadTask>()
    val uploadSnapshot = mock<UploadTask.TaskSnapshot>()
    val listing =
        ItemListing(
            category = ListingCategory.ITEM_ELECTRONICS,
            price = 100.0,
            title = "Calculator",
            description = "Graphing calculator",
            images = listOf(imageUri),
        )

    whenever(imageReference.putBytes(eq(photoBytes), any())).thenReturn(uploadTask)
    whenever(uploadTask.isComplete).thenReturn(true)
    whenever(uploadTask.isSuccessful).thenReturn(true)
    whenever(uploadTask.result).thenReturn(uploadSnapshot)
    whenever(newDocument.set(any<Map<String, Any>>())).thenReturn(Tasks.forResult(null))

    val result = repository.createListing(listing)

    assertEquals(listingId, result.listingId)
    assertEquals(listOf("listings/$uid/$listingId/images/0"), result.imagePaths)
    assertEquals(uid, result.ownerUid)
    // The photos on the phone are uploaded, and may be deleted now.
    assertEquals(emptyList<Uri>(), result.images)
    verify(imageReference).putBytes(eq(photoBytes), any())
    // A download URL would let anyone holding it read the photo without signing in.
    verify(imageReference, never()).downloadUrl
    assertEquals(listOf(imageUri), compressedPhotos)
    verify(newDocument)
        .set(
            eq(
                mapOf(
                    "ownerUid" to uid,
                    "category" to "item_electronics",
                    "price" to 100.0,
                    "type" to "ITEM",
                    "title" to "Calculator",
                    "description" to "Graphing calculator",
                    "imagePaths" to listOf("listings/$uid/$listingId/images/0"),
                    "paused" to false,
                    "refundValue" to 100.0,
                )
            )
        )
  }

  @Test
  fun createListing_whenDocumentSetFails_deletesUploadedImagesAndRethrowsFailure() = runTest {
    val firstImageUri = Uri.parse("content://images/0")
    val secondImageUri = Uri.parse("content://images/1")
    val firstImageReference = mock<StorageReference>()
    val secondImageReference = mock<StorageReference>()
    val uploadTask = mock<UploadTask>()
    val uploadSnapshot = mock<UploadTask.TaskSnapshot>()
    val documentSetFailure = IllegalStateException("Firestore unavailable")
    val listing =
        ServiceListing(
            category = ListingCategory.SERVICE_TUTORING,
            price = 25.0,
            title = "Math tutoring",
            description = "One-hour session",
            images = listOf(firstImageUri, secondImageUri),
        )

    whenever(storageRoot.child("listings/$uid/$listingId/images/0")).thenReturn(firstImageReference)
    whenever(storageRoot.child("listings/$uid/$listingId/images/1"))
        .thenReturn(secondImageReference)
    whenever(uploadTask.isComplete).thenReturn(true)
    whenever(uploadTask.isSuccessful).thenReturn(true)
    whenever(uploadTask.result).thenReturn(uploadSnapshot)
    whenever(firstImageReference.putBytes(eq(photoBytes), any())).thenReturn(uploadTask)
    whenever(secondImageReference.putBytes(eq(photoBytes), any())).thenReturn(uploadTask)
    whenever(firstImageReference.delete()).thenReturn(Tasks.forResult(null))
    whenever(secondImageReference.delete()).thenReturn(Tasks.forResult(null))
    whenever(
            newDocument.set(
                eq(
                    mapOf(
                        "ownerUid" to uid,
                        "category" to "service_tutoring",
                        "price" to 25.0,
                        "type" to "SERVICE",
                        "title" to "Math tutoring",
                        "description" to "One-hour session",
                        "imagePaths" to
                            listOf(
                                "listings/$uid/$listingId/images/0",
                                "listings/$uid/$listingId/images/1",
                            ),
                        "paused" to false,
                    )
                )
            )
        )
        .thenReturn(Tasks.forException(documentSetFailure))

    val failure = runCatching { repository.createListing(listing) }.exceptionOrNull()

    assertSame(documentSetFailure, failure)
    verify(firstImageReference).delete()
    verify(secondImageReference).delete()
  }

  @Test
  fun createListing_whenSecondUploadFails_deletesFirstImageAndRethrowsFailure() = runTest {
    val firstImageUri = Uri.parse("content://images/0")
    val secondImageUri = Uri.parse("content://images/1")
    val firstImageReference = mock<StorageReference>()
    val secondImageReference = mock<StorageReference>()
    val successfulUploadTask = mock<UploadTask>()
    val failedUploadTask = mock<UploadTask>()
    val uploadSnapshot = mock<UploadTask.TaskSnapshot>()
    val uploadFailure = IllegalStateException("Storage unavailable")
    val listing =
        ServiceListing(
            category = ListingCategory.SERVICE_TUTORING,
            price = 25.0,
            title = "Math tutoring",
            description = "One-hour session",
            images = listOf(firstImageUri, secondImageUri),
        )

    whenever(storageRoot.child("listings/$uid/$listingId/images/0")).thenReturn(firstImageReference)
    whenever(storageRoot.child("listings/$uid/$listingId/images/1"))
        .thenReturn(secondImageReference)
    whenever(successfulUploadTask.isComplete).thenReturn(true)
    whenever(successfulUploadTask.isSuccessful).thenReturn(true)
    whenever(successfulUploadTask.result).thenReturn(uploadSnapshot)
    whenever(failedUploadTask.isComplete).thenReturn(true)
    whenever(failedUploadTask.isSuccessful).thenReturn(false)
    whenever(failedUploadTask.exception).thenReturn(uploadFailure)
    whenever(firstImageReference.putBytes(eq(photoBytes), any())).thenReturn(successfulUploadTask)
    whenever(secondImageReference.putBytes(eq(photoBytes), any())).thenReturn(failedUploadTask)
    whenever(firstImageReference.delete()).thenReturn(Tasks.forResult(null))

    val failure = runCatching { repository.createListing(listing) }.exceptionOrNull()

    assertSame(uploadFailure, failure)
    verify(firstImageReference).delete()
    verify(secondImageReference, never()).delete()
  }

  @Test
  fun createListing_whenCleanupFails_addsCleanupFailureAsSuppressed() = runTest {
    val imageUri = Uri.parse("content://images/0")
    val uploadTask = mock<UploadTask>()
    val uploadSnapshot = mock<UploadTask.TaskSnapshot>()
    val documentSetFailure = IllegalStateException("Firestore unavailable")
    val deleteFailure = IllegalStateException("Storage cleanup unavailable")
    val listing =
        ServiceListing(
            category = ListingCategory.SERVICE_TUTORING,
            price = 25.0,
            title = "Math tutoring",
            description = "One-hour session",
            images = listOf(imageUri),
        )

    whenever(uploadTask.isComplete).thenReturn(true)
    whenever(uploadTask.isSuccessful).thenReturn(true)
    whenever(uploadTask.result).thenReturn(uploadSnapshot)
    whenever(imageReference.putBytes(eq(photoBytes), any())).thenReturn(uploadTask)
    whenever(imageReference.delete()).thenReturn(Tasks.forException(deleteFailure))
    whenever(newDocument.set(any<Map<String, Any>>()))
        .thenReturn(Tasks.forException(documentSetFailure))

    val failure = runCatching { repository.createListing(listing) }.exceptionOrNull()

    assertSame(documentSetFailure, failure)
    assertEquals(listOf(deleteFailure), failure?.suppressed?.toList())
  }

  @Test
  fun createListing_overLimit_failsWithoutTouchingFirebase() = runTest {
    // A photo is needed for the compressor to have something to compress.
    val photos = listOf(Uri.parse("content://images/0"))
    val overLimit =
        listOf(
            ServiceListing(
                ListingCategory.SERVICE_TUTORING,
                25.0,
                "t".repeat(81),
                "One-hour session",
                images = photos,
            ) to "Title must be at most 80 characters",
            ServiceListing(
                ListingCategory.SERVICE_TUTORING,
                25.0,
                "Math tutoring",
                "d".repeat(1001),
                images = photos,
            ) to "Description must be at most 1000 characters",
            ServiceListing(
                ListingCategory.SERVICE_TUTORING,
                10_000.01,
                "Math tutoring",
                "One-hour session",
                images = photos,
            ) to "Enter a price between CHF 0 and CHF 10,000",
            ItemListing(
                ListingCategory.ITEM_TOOLS,
                5.0,
                "Drill",
                "Works well",
                refundValue = 100_000.01,
                images = photos,
            ) to "Enter a refund value between CHF 0 and CHF 100,000",
        )

    overLimit.forEach { (listing, message) ->
      val failure = runCatching { repository.createListing(listing) }.exceptionOrNull()

      assertTrue(failure is IllegalArgumentException)
      assertEquals(message, failure?.message)
    }
    verifyNoInteractions(firestore, storage)
    assertTrue(compressedPhotos.isEmpty())
  }

  @Test
  fun createListing_withoutAPhoto_failsBeforeUploadingOrWriting() = runTest {
    val withoutPhoto =
        listOf(
            ServiceListing(ListingCategory.SERVICE_TUTORING, 25.0, "Math tutoring", "One hour"),
            ItemListing(ListingCategory.ITEM_TOOLS, 8.0, "Bosch drill set", "With bits"),
        )

    withoutPhoto.forEach { listing ->
      val failure = runCatching { repository.createListing(listing) }.exceptionOrNull()

      assertTrue(failure is IllegalArgumentException)
      assertEquals(ListingRules.PHOTO_REQUIRED_MESSAGE, failure?.message)
    }
    verifyNoInteractions(firestore, storage)
  }

  @Test
  fun createListing_atLimits_succeeds() = runTest {
    val listing =
        ItemListing(
            category = ListingCategory.ITEM_TOOLS,
            price = 10_000.0,
            title = "t".repeat(80),
            description = "d".repeat(1000),
            refundValue = 100_000.0,
            images = listOf(photo),
        )
    givenImageSlots()
    whenever(newDocument.set(any<Map<String, Any>>())).thenReturn(Tasks.forResult(null))

    val created = repository.createListing(listing)

    assertEquals(listingId, created.listingId)
  }

  @Test
  fun createListing_storesTrimmedTitleAndDescription() = runTest {
    val listing =
        ServiceListing(
            category = ListingCategory.SERVICE_TUTORING,
            price = 25.0,
            title = "  " + "t".repeat(80),
            description = "  Padded description \n",
            images = listOf(photo),
        )
    givenImageSlots()
    whenever(newDocument.set(any<Map<String, Any>>())).thenReturn(Tasks.forResult(null))

    repository.createListing(listing)

    val stored = argumentCaptor<Map<String, Any>>()
    verify(newDocument).set(stored.capture())
    assertEquals("t".repeat(80), stored.firstValue["title"])
    assertEquals("Padded description", stored.firstValue["description"])
  }

  @Test
  fun createListing_returnsTheListingOwnedByTheSignedInUser() = runTest {
    whenever(newDocument.set(any<Map<String, Any>>())).thenReturn(Tasks.forResult(null))
    givenImageSlots()
    val service =
        ServiceListing(
            ListingCategory.SERVICE_TUTORING,
            25.0,
            "Math tutoring",
            "One-hour session",
            images = listOf(photo),
        )
    val item =
        ItemListing(
            ListingCategory.ITEM_TOOLS,
            8.0,
            "Bosch drill set",
            "With bits",
            images = listOf(photo),
        )

    val createdService = repository.createListing(service)
    val createdItem = repository.createListing(item)

    // The photo on the phone is now stored.
    assertEquals(
        service.copy(
            listingId = listingId,
            ownerUid = uid,
            images = emptyList(),
            imagePaths = listOf(path(0)),
        ),
        createdService,
    )
    assertEquals(
        item.copy(
            listingId = listingId,
            ownerUid = uid,
            images = emptyList(),
            imagePaths = listOf(path(0)),
        ),
        createdItem,
    )
  }

  @Test
  fun createListing_storesTheRentalDurationOnlyWhenSet() = runTest {
    whenever(newDocument.set(any<Map<String, Any>>())).thenReturn(Tasks.forResult(null))
    givenImageSlots()
    val drill =
        ItemListing(ListingCategory.ITEM_TOOLS, 8.0, "Drill", "With bits", images = listOf(photo))

    repository.createListing(drill.copy(maxRentalDays = 14))
    repository.createListing(drill)

    val stored = argumentCaptor<Map<String, Any>>()
    verify(newDocument, times(2)).set(stored.capture())
    assertEquals(14, stored.firstValue["maxRentalDays"])
    // No limit: the key is left out, like on a listing written before the field existed.
    assertFalse(stored.secondValue.containsKey("maxRentalDays"))
  }

  @Test
  fun createListing_storesTheAvailableDaysInOrder_onlyWhenThereAreSome() = runTest {
    whenever(newDocument.set(any<Map<String, Any>>())).thenReturn(Tasks.forResult(null))
    givenImageSlots()
    val drill =
        ItemListing(ListingCategory.ITEM_TOOLS, 8.0, "Drill", "With bits", images = listOf(photo))
    val days = setOf(LocalDate.of(2026, 11, 14), LocalDate.of(2026, 11, 13))

    repository.createListing(drill.copy(availableDates = days))
    repository.createListing(drill)

    val stored = argumentCaptor<Map<String, Any>>()
    verify(newDocument, times(2)).set(stored.capture())
    assertEquals(
        listOf(LocalDate.of(2026, 11, 13).toEpochDay(), LocalDate.of(2026, 11, 14).toEpochDay()),
        stored.firstValue["availableDates"],
    )
    // No day: the key is left out, like on a listing written before the field existed.
    assertFalse(stored.secondValue.containsKey("availableDates"))
  }

  @Test
  fun updateListing_removingEveryAvailableDay_deletesThemFromTheDocument() = runTest {
    givenStoredListing(storedItemFields + ("availableDates" to listOf(20770L)))
    whenever(document.update(any<Map<String, Any>>())).thenReturn(Tasks.forResult(null))
    val withoutDays =
        ItemListing(
            ListingCategory.ITEM_TOOLS,
            8.0,
            "Bosch drill set",
            "With bits",
            refundValue = 120.0,
            imagePaths = listOf(path(0)),
            listingId = listingId,
        )

    repository.updateListing(withoutDays)
    repository.updateListing(withoutDays.copy(availableDates = setOf(LocalDate.ofEpochDay(20771))))

    val written = argumentCaptor<Map<String, Any>>()
    verify(document, times(2)).update(written.capture())
    assertEquals(FieldValue.delete(), written.firstValue["availableDates"])
    assertEquals(listOf(20771L), written.secondValue["availableDates"])
  }

  @Test
  fun updateListing_neverOffersABookedDay_andKeepsTheBookedDaysAsStored() = runTest {
    // The 20771st day was booked after the form was opened, which still offers it.
    givenStoredListing(
        storedItemFields +
            ("availableDates" to listOf(20770L)) +
            ("bookedDates" to listOf(20771L)) +
            ("bookingId" to "b1")
    )
    whenever(document.update(any<Map<String, Any>>())).thenReturn(Tasks.forResult(null))
    val staleForm =
        ItemListing(
            ListingCategory.ITEM_TOOLS,
            8.0,
            "Bosch drill set",
            "With bits",
            refundValue = 120.0,
            imagePaths = listOf(path(0)),
            listingId = listingId,
            availableDates = setOf(LocalDate.ofEpochDay(20770), LocalDate.ofEpochDay(20771)),
        )

    val saved = repository.updateListing(staleForm)

    val written = argumentCaptor<Map<String, Any>>()
    verify(document).update(written.capture())
    assertEquals(listOf(20770L), written.firstValue["availableDates"])
    // The edit leaves the booked days and the booking to the booking flow (#399).
    assertFalse(written.firstValue.containsKey("bookedDates"))
    assertFalse(written.firstValue.containsKey("bookingId"))
    assertEquals(setOf(LocalDate.ofEpochDay(20770)), saved.availableDates)
    assertEquals(setOf(LocalDate.ofEpochDay(20771)), saved.bookedDates)
  }

  @Test
  fun updateListing_keepsTheDaysOfferedSinceTheFormLoaded_andDropsThoseTheOwnerRemoved() = runTest {
    // The form loaded the listing offering 20770 and 20771, with 20772 booked. A cancel then gave
    // 20772 back; the owner removed 20771 and added 20773.
    givenStoredListing(storedItemFields + ("availableDates" to listOf(20770L, 20771L, 20772L)))
    whenever(document.update(any<Map<String, Any>>())).thenReturn(Tasks.forResult(null))
    fun drill(vararg days: Long) =
        ItemListing(
            ListingCategory.ITEM_TOOLS,
            8.0,
            "Bosch drill set",
            "With bits",
            refundValue = 120.0,
            imagePaths = listOf(path(0)),
            listingId = listingId,
            availableDates = days.mapTo(mutableSetOf()) { LocalDate.ofEpochDay(it) },
        )
    val loaded = drill(20770, 20771).copy(bookedDates = setOf(LocalDate.ofEpochDay(20772)))

    val saved = repository.updateListing(drill(20770, 20773), base = loaded)

    val written = argumentCaptor<Map<String, Any>>()
    verify(document).update(written.capture())
    assertEquals(listOf(20770L, 20772L, 20773L), written.firstValue["availableDates"])
    assertEquals(
        setOf(20770L, 20772L, 20773L).mapTo(mutableSetOf()) { LocalDate.ofEpochDay(it) },
        saved.availableDates,
    )
  }

  @Test
  fun getAllListings_readsTheBookedDays_absentOnOlderListings() = runTest {
    givenAllListings(
        listingDocument("booked", itemFields + ("bookedDates" to listOf(20771L))),
        listingDocument("older", itemFields),
    )

    val result = repository.getAllListings().getOrThrow()

    assertEquals(
        listOf("booked" to setOf(LocalDate.ofEpochDay(20771)), "older" to emptySet()),
        result.map { it.listingId to it.bookedDates },
    )
  }

  @Test
  fun createListing_writesNoBookedDays() = runTest {
    whenever(newDocument.set(any<Map<String, Any>>())).thenReturn(Tasks.forResult(null))
    val drill =
        ItemListing(
            ListingCategory.ITEM_TOOLS,
            8.0,
            "Drill",
            "With bits",
            images = listOf(photo),
            availableDates = setOf(LocalDate.ofEpochDay(20770)),
            // Ignored: a new listing has no booking yet.
            bookedDates = setOf(LocalDate.ofEpochDay(20771)),
        )

    givenImageSlots()
    repository.createListing(drill)

    val created = argumentCaptor<Map<String, Any>>()
    verify(newDocument).set(created.capture())
    assertFalse(created.firstValue.containsKey("bookedDates"))
    assertFalse(created.firstValue.containsKey("bookingId"))
  }

  @Test
  fun getAllListings_readsTheAvailableDays_andLeavesOutWhatIsNotADay() = runTest {
    givenAllListings(
        // Firestore returns whole numbers as Long.
        listingDocument("days", itemFields + ("availableDates" to listOf(20770L, 20771))),
        // Written before the field existed.
        listingDocument("absent", itemFields),
        // The rules cannot check each entry, so the app skips what is not a whole number.
        listingDocument("mixed", itemFields + ("availableDates" to listOf(20770L, "x", 1.5))),
        listingDocument("not-a-list", itemFields + ("availableDates" to "tomorrow")),
    )

    val result = repository.getAllListings().getOrThrow()

    assertEquals(
        listOf(
            "days" to setOf(LocalDate.ofEpochDay(20770), LocalDate.ofEpochDay(20771)),
            "absent" to emptySet(),
            "mixed" to setOf(LocalDate.ofEpochDay(20770)),
            "not-a-list" to emptySet(),
        ),
        result.map { it.listingId to it.availableDates },
    )
  }

  @Test
  fun createListing_storesTheApproximateLocationAsATrimmedMap_onlyWhenThereIsOne() = runTest {
    whenever(newDocument.set(any<Map<String, Any>>())).thenReturn(Tasks.forResult(null))
    givenImageSlots()
    val drill =
        ItemListing(ListingCategory.ITEM_TOOLS, 8.0, "Drill", "With bits", images = listOf(photo))

    repository.createListing(
        drill.copy(location = ListingLocation(46.5191, 6.5668, "  Rolex Learning Center "))
    )
    repository.createListing(drill)

    val stored = argumentCaptor<Map<String, Any>>()
    verify(newDocument, times(2)).set(stored.capture())
    // Snapped to the 0.005° grid (#23, #666): the exact point the lender picked is never stored.
    assertEquals(
        mapOf("latitude" to 46.52, "longitude" to 6.565, "name" to "Rolex Learning Center"),
        stored.firstValue["location"],
    )
    // No location: the key is left out, like on a listing written before the field existed.
    assertFalse(stored.secondValue.containsKey("location"))
  }

  @Test
  fun createListing_thenGetListing_roundTripsTheLocation() = runTest {
    whenever(newDocument.set(any<Map<String, Any>>())).thenReturn(Tasks.forResult(null))
    val location = ListingLocation(-33.8568, 151.2153, "Opera House")
    val service =
        ServiceListing(
            ListingCategory.SERVICE_TUTORING,
            25.0,
            "Math tutoring",
            "One-hour session",
            images = listOf(photo),
            location = location,
        )
    givenImageSlots()

    repository.createListing(service)
    val stored = argumentCaptor<Map<String, Any>>()
    verify(newDocument).set(stored.capture())
    givenStoredListing(stored.firstValue)

    val loaded = repository.getListing(listingId).getOrThrow()

    assertEquals(ListingLocation(-33.855, 151.215, "Opera House"), loaded.location)
    assertEquals(
        service.copy(
            listingId = listingId,
            ownerUid = uid,
            images = emptyList(),
            imagePaths = listOf(path(0)),
            location = location.approximate(),
        ),
        loaded,
    )
  }

  @Test
  fun createListing_withAnInvalidLocation_failsWithoutTouchingFirebase() = runTest {
    val drill =
        ItemListing(
            ListingCategory.ITEM_TOOLS,
            8.0,
            "Drill",
            "With bits",
            images = listOf(photo),
            location = ListingLocation(91.0, 6.5, "EPFL"),
        )

    val failure = runCatching { repository.createListing(drill) }.exceptionOrNull()

    assertTrue(failure is IllegalArgumentException)
    assertEquals(ListingRules.LOCATION_MESSAGE, failure?.message)
    verifyNoInteractions(firestore)
  }

  @Test
  fun getAllListings_readsTheLocation_andReadsAMalformedOneAsNone() = runTest {
    fun located(location: Any) = itemFields + ("location" to location)
    givenAllListings(
        listingDocument(
            "doubles",
            located(mapOf("latitude" to 46.52, "longitude" to 6.56, "name" to "EPFL")),
        ),
        // Firestore returns a whole number as a Long.
        listingDocument(
            "whole",
            located(mapOf("latitude" to 46L, "longitude" to -6L, "name" to "Somewhere")),
        ),
        // Written before the field existed.
        listingDocument("absent", itemFields),
        listingDocument("not-a-map", located("EPFL")),
        listingDocument(
            "text-latitude",
            located(mapOf("latitude" to "46", "longitude" to 6.56, "name" to "EPFL")),
        ),
        listingDocument(
            "no-longitude",
            located(mapOf("latitude" to 46.52, "name" to "EPFL")),
        ),
        listingDocument(
            "no-name",
            located(mapOf("latitude" to 46.52, "longitude" to 6.56)),
        ),
        listingDocument(
            "number-name",
            located(mapOf("latitude" to 46.52, "longitude" to 6.56, "name" to 42)),
        ),
    )

    val result = repository.getAllListings().getOrThrow()

    // Every listing still loads: a malformed location only hides the location.
    assertEquals(
        listOf(
            "doubles" to ListingLocation(46.52, 6.56, "EPFL"),
            "whole" to ListingLocation(46.0, -6.0, "Somewhere"),
            "absent" to null,
            "not-a-map" to null,
            "text-latitude" to null,
            "no-longitude" to null,
            "no-name" to null,
            "number-name" to null,
        ),
        result.map { it.listingId to it.location },
    )
  }

  @Test
  fun getListing_readsTheLocationOfAService_withItsNameTrimmed() = runTest {
    // The rules accept a name with spaces around it, though the app never writes one.
    givenStoredListing(
        storedService() +
            ("location" to mapOf("latitude" to 46.52, "longitude" to 6.56, "name" to "  EPFL  "))
    )

    val loaded = repository.getListing(listingId).getOrThrow()

    assertEquals(ListingLocation(46.52, 6.56, "EPFL"), loaded.location)
  }

  @Test
  fun getListing_snapsAnExactLocationSavedBeforeTheGrid() = runTest {
    // Saved before #23 with the exact point: it is still shown only as the approximate one.
    givenStoredListing(
        storedService() +
            ("location" to
                mapOf("latitude" to 46.5191, "longitude" to 6.5668, "name" to "Rolex Learning"))
    )

    val loaded = repository.getListing(listingId).getOrThrow()

    assertEquals(ListingLocation(46.52, 6.565, "Rolex Learning"), loaded.location)
  }

  // Well-formed but invalid: the edit form would keep it and every save would then be refused.
  @Test
  fun getAllListings_readsAnInvalidLocationAsNone_andStillLoadsTheListing() = runTest {
    fun located(latitude: Double, longitude: Double, name: String) =
        itemFields +
            ("location" to mapOf("latitude" to latitude, "longitude" to longitude, "name" to name))
    givenAllListings(
        listingDocument("latitude-too-high", located(120.0, 6.57, "EPFL")),
        listingDocument("latitude-too-low", located(-90.5, 6.57, "EPFL")),
        listingDocument("longitude-too-high", located(46.52, 180.5, "EPFL")),
        listingDocument("longitude-too-low", located(46.52, -200.0, "EPFL")),
        listingDocument("nan-latitude", located(Double.NaN, 6.57, "EPFL")),
        listingDocument("nan-longitude", located(46.52, Double.NaN, "EPFL")),
        listingDocument("blank-name", located(46.52, 6.57, "   ")),
        listingDocument("long-name", located(46.52, 6.57, "a".repeat(81))),
        // The limits themselves are valid, and the name counts once trimmed.
        listingDocument("on-the-limits", located(-90.0, 180.0, "  ${"a".repeat(80)}  ")),
    )

    val result = repository.getAllListings().getOrThrow()

    assertEquals(
        listOf(
            "latitude-too-high" to null,
            "latitude-too-low" to null,
            "longitude-too-high" to null,
            "longitude-too-low" to null,
            "nan-latitude" to null,
            "nan-longitude" to null,
            "blank-name" to null,
            "long-name" to null,
            "on-the-limits" to ListingLocation(-90.0, 180.0, "a".repeat(80)),
        ),
        result.map { it.listingId to it.location },
    )
  }

  @Test
  fun updateListing_ofAListingWithAnInvalidStoredLocation_deletesTheLocation() = runTest {
    givenStoredListing(
        storedService(listOf(path(0))) +
            ("location" to mapOf("latitude" to 120.0, "longitude" to 6.57, "name" to "EPFL"))
    )
    whenever(document.update(any<Map<String, Any>>())).thenReturn(Tasks.forResult(null))

    val loaded = repository.getListing(listingId).getOrThrow()
    val saved = repository.updateListing(loaded)

    assertEquals(null, loaded.location)
    val written = argumentCaptor<Map<String, Any>>()
    verify(document).update(written.capture())
    assertEquals(FieldValue.delete(), written.firstValue["location"])
    assertEquals(null, saved.location)
  }

  // update() keeps the fields it is not given, so a removed location must be deleted explicitly.
  @Test
  fun updateListing_keepsTheLocation_andDeletesItWhenTheListingHasNone() = runTest {
    givenStoredListing(
        storedService(listOf(path(0))) +
            ("location" to mapOf("latitude" to 46.52, "longitude" to 6.56, "name" to "EPFL"))
    )
    whenever(document.update(any<Map<String, Any>>())).thenReturn(Tasks.forResult(null))
    // The point the lender moved the pin to: stored, and returned, snapped to the grid.
    val location = ListingLocation(46.5191, 6.5668, "EPFL")

    val kept = repository.updateListing(editedService(listOf(path(0))).copy(location = location))
    val removed = repository.updateListing(editedService(listOf(path(0))))

    val written = argumentCaptor<Map<String, Any>>()
    verify(document, times(2)).update(written.capture())
    assertEquals(
        mapOf("latitude" to 46.52, "longitude" to 6.565, "name" to "EPFL"),
        written.firstValue["location"],
    )
    assertEquals(FieldValue.delete(), written.secondValue["location"])
    assertEquals(location.approximate(), kept.location)
    assertEquals(null, removed.location)
  }

  @Test
  fun updateListing_ofAListingOnTheEarlierGrid_writesItsPointBackUnchanged() = runTest {
    // Saved on the 0.02° grid before #666: editing the listing keeps the same point.
    givenStoredListing(
        storedService(listOf(path(0))) +
            ("location" to mapOf("latitude" to 46.54, "longitude" to 6.58, "name" to "Renens"))
    )
    whenever(document.update(any<Map<String, Any>>())).thenReturn(Tasks.forResult(null))
    val loaded = repository.getListing(listingId).getOrThrow()

    val saved =
        repository.updateListing(editedService(listOf(path(0))).copy(location = loaded.location))

    val written = argumentCaptor<Map<String, Any>>()
    verify(document).update(written.capture())
    assertEquals(
        mapOf("latitude" to 46.54, "longitude" to 6.58, "name" to "Renens"),
        written.firstValue["location"],
    )
    assertEquals(ListingLocation(46.54, 6.58, "Renens"), saved.location)
  }

  @Test
  fun createListing_withoutAuthenticatedUser_throwsError() = runTest {
    whenever(auth.currentUser).thenReturn(null)

    val failure = runCatching {
      repository.createListing(
          ServiceListing(
              category = ListingCategory.SERVICE_TUTORING,
              price = 25.0,
              title = "Math tutoring",
              description = "One-hour session",
          )
      )
    }
        .exceptionOrNull()

    assertEquals(AppError.UNAUTHENTICATED, failure?.toAppError())
    verifyNoInteractions(firestore, storage)
  }

  @Test
  fun loadListingImage_downloadsTheImageAtItsPath() = runTest {
    val imagePath = "listings/$uid/$listingId/images/0"
    whenever(storageRoot.child(imagePath)).thenReturn(imageReference)
    whenever(imageReference.getBytes(any())).thenReturn(Tasks.forResult(photoBytes))

    val result = repository.loadListingImage(imagePath)

    assertSame(photoBytes, result)
    // Allows the largest photo the Storage rules accept.
    verify(imageReference).getBytes(10L * 1024 * 1024)
  }

  @Test
  fun getMyListings_queriesOwnListingsAndRebuildsItemsAndServices() = runTest {
    givenMyListings(
        listingDocument(
            "item-1",
            mapOf(
                "ownerUid" to uid,
                "type" to "ITEM",
                "category" to "item_tools",
                "price" to 8.5,
                "title" to "Bosch drill set",
                "description" to "With bits",
                "imagePaths" to listOf("listings/$uid/item-1/images/0"),
                "refundValue" to 120.0,
            ),
        ),
        // Firestore returns whole numbers as Long, so the price must still be read.
        listingDocument(
            "service-1",
            mapOf(
                "ownerUid" to uid,
                "type" to "SERVICE",
                "category" to "service_tutoring",
                "price" to 25L,
                "title" to "Math tutoring",
                "description" to "One-hour session",
                "imagePaths" to emptyList<String>(),
            ),
        ),
    )

    val result = repository.getMyListings().getOrThrow().value

    assertEquals(
        listOf(
            ItemListing(
                category = ListingCategory.ITEM_TOOLS,
                price = 8.5,
                title = "Bosch drill set",
                description = "With bits",
                refundValue = 120.0,
                imagePaths = listOf("listings/$uid/item-1/images/0"),
                listingId = "item-1",
                ownerUid = uid,
            ),
            ServiceListing(
                category = ListingCategory.SERVICE_TUTORING,
                price = 25.0,
                title = "Math tutoring",
                description = "One-hour session",
                listingId = "service-1",
                ownerUid = uid,
            ),
        ),
        result,
    )
    verify(listings).whereEqualTo("ownerUid", uid)
  }

  @Test
  fun getMyListings_withNoListings_returnsAnEmptyList() = runTest {
    givenMyListings()

    assertEquals(emptyList<Listing>(), repository.getMyListings().getOrThrow().value)
  }

  @Test
  fun getMyListings_fromTheServer_reportsThatTheyDidNotComeFromTheCache() = runTest {
    givenMyListings(listingDocument("service-1", myService()), fromCache = false)

    val fetched = repository.getMyListings().getOrThrow()

    assertFalse(fetched.isFromCache)
    assertEquals(listOf("service-1"), fetched.value.map { it.listingId })
  }

  @Test
  fun getMyListings_fromTheCache_reportsIt_withTheCachedListings() = runTest {
    givenMyListings(listingDocument("service-1", myService()), fromCache = true)

    val fetched = repository.getMyListings().getOrThrow()

    assertTrue(fetched.isFromCache)
    assertEquals(listOf("service-1"), fetched.value.map { it.listingId })
  }

  @Test
  fun getListingsByOwner_queriesTheGivenOwnersListings() = runTest {
    val lenderUid = "lender-uid"
    val document =
        listingDocument(
            "service-9",
            mapOf(
                "ownerUid" to lenderUid,
                "type" to "SERVICE",
                "category" to "service_tutoring",
                "price" to 30L,
                "title" to "Piano lessons",
                "description" to "Beginners welcome",
                "imagePaths" to emptyList<String>(),
            ),
        )
    val query = mock<Query>()
    whenever(listings.whereEqualTo("ownerUid", lenderUid)).thenReturn(query)
    // Built first: it stubs its own mocks, which must not happen inside another stubbing.
    val snapshot = querySnapshot(listOf(document))
    whenever(query.get()).thenReturn(Tasks.forResult(snapshot))

    val result = repository.getListingsByOwner(lenderUid).getOrThrow()

    assertEquals(
        listOf(
            ServiceListing(
                category = ListingCategory.SERVICE_TUTORING,
                price = 30.0,
                title = "Piano lessons",
                description = "Beginners welcome",
                listingId = "service-9",
                ownerUid = lenderUid,
            ),
        ),
        result,
    )
    verify(listings).whereEqualTo("ownerUid", lenderUid)
  }

  @Test
  fun getMyListings_skipsMalformedDocumentsAndKeepsTheOthers() = runTest {
    val valid =
        mapOf(
            "ownerUid" to uid,
            "type" to "SERVICE",
            "category" to "service_tutoring",
            "price" to 25.0,
            "title" to "Math tutoring",
            "description" to "One-hour session",
        )
    givenMyListings(
        listingDocument("missing-title", valid - "title"),
        listingDocument("unknown-type", valid + ("type" to "RENTAL")),
        listingDocument("price-as-text", valid + ("price" to "25")),
        listingDocument("unknown-category", valid + ("category" to "Tutoring")),
        listingDocument("item-without-refund", valid + ("type" to "ITEM")),
        listingDocument("valid", valid),
    )

    val result = repository.getMyListings().getOrThrow().value

    assertEquals(listOf("valid"), result.map { it.listingId })
  }

  @Test
  fun getMyListings_withoutAuthenticatedUser_failsAsUnauthenticatedWithoutQuerying() = runTest {
    whenever(auth.currentUser).thenReturn(null)

    val failure = repository.getMyListings().exceptionOrNull()

    assertEquals(AppError.UNAUTHENTICATED, failure?.toAppError())
    verify(listings, never()).whereEqualTo(any<String>(), any())
  }

  @Test
  fun getMyListings_whenTheQueryFails_returnsTheFailure() = runTest {
    // What Firestore raises offline when the listings are not in the local cache.
    val unavailable =
        FirebaseFirestoreException("offline", FirebaseFirestoreException.Code.UNAVAILABLE)
    givenQueryResult(Tasks.forException(unavailable))

    val failure = repository.getMyListings().exceptionOrNull()

    assertSame(unavailable, failure)
    assertEquals(AppError.NETWORK, failure?.toAppError())
  }

  @Test
  fun getMyListings_whenCancelled_rethrowsInsteadOfReturningAFailure() = runTest {
    givenQueryResult(Tasks.forCanceled())

    val thrown = runCatching { repository.getMyListings() }.exceptionOrNull()

    assertTrue(thrown is CancellationException)
  }

  @Test
  fun getAllListings_readsActiveListingsAndRebuildsItemsAndServices() = runTest {
    givenAllListings(
        listingDocument(
            "item-1",
            mapOf(
                "ownerUid" to "someone-else",
                "type" to "ITEM",
                "category" to "item_tools",
                "price" to 8.5,
                "title" to "Bosch drill set",
                "description" to "With bits",
                "imagePaths" to listOf("listings/someone-else/item-1/images/0"),
                "refundValue" to 120.0,
            ),
        ),
        listingDocument(
            "service-1",
            mapOf(
                "ownerUid" to uid,
                "type" to "SERVICE",
                "category" to "service_tutoring",
                "price" to 25.0,
                "title" to "Math tutoring",
                "description" to "One-hour session",
            ),
        ),
    )

    val result = repository.getAllListings().getOrThrow()

    assertEquals(
        listOf(
            ItemListing(
                category = ListingCategory.ITEM_TOOLS,
                price = 8.5,
                title = "Bosch drill set",
                description = "With bits",
                refundValue = 120.0,
                imagePaths = listOf("listings/someone-else/item-1/images/0"),
                listingId = "item-1",
                ownerUid = "someone-else",
            ),
            ServiceListing(
                category = ListingCategory.SERVICE_TUTORING,
                price = 25.0,
                title = "Math tutoring",
                description = "One-hour session",
                listingId = "service-1",
                ownerUid = uid,
            ),
        ),
        result,
    )
    // Every user's active listings, not only the signed-in user's.
    verify(listings).whereEqualTo("paused", false)
    verify(listings, never()).whereEqualTo(eq("ownerUid"), any())
  }

  @Test
  fun getAllListings_readsAWholeNumberPriceStoredAsLong() = runTest {
    // Firestore returns whole numbers as Long, for the price and the refund value.
    givenAllListings(
        listingDocument(
            "item-1",
            mapOf(
                "ownerUid" to uid,
                "type" to "ITEM",
                "category" to "item_tools",
                "price" to 8L,
                "title" to "Bosch drill set",
                "description" to "With bits",
                "refundValue" to 120L,
            ),
        )
    )

    val result = repository.getAllListings().getOrThrow()

    assertEquals(
        listOf(
            ItemListing(
                ListingCategory.ITEM_TOOLS,
                8.0,
                "Bosch drill set",
                "With bits",
                120.0,
                listingId = "item-1",
                ownerUid = uid,
            )
        ),
        result,
    )
  }

  @Test
  fun getAllListings_readsTheRentalDuration() = runTest {
    givenAllListings(
        // Firestore returns whole numbers as Long.
        listingDocument("as-long", itemFields + ("maxRentalDays" to 14L)),
        listingDocument("as-int", itemFields + ("maxRentalDays" to 180)),
        // Written before the field existed, or without a limit.
        listingDocument("absent", itemFields),
    )

    val result = repository.getAllListings().getOrThrow()

    assertEquals(
        listOf(
            "as-long" to 14,
            "as-int" to 180,
            "absent" to null,
        ),
        result.map { it.listingId to (it as ItemListing).maxRentalDays },
    )
  }

  @Test
  fun getAllListings_skipsItemsWhoseRentalDurationIsNotAWholeNumber() = runTest {
    givenAllListings(
        listingDocument("as-text", itemFields + ("maxRentalDays" to "7")),
        listingDocument("fraction", itemFields + ("maxRentalDays" to 1.5)),
        // The rules only accept an int, so even a whole Double is malformed.
        listingDocument("whole-double", itemFields + ("maxRentalDays" to 7.0)),
        listingDocument("valid", itemFields + ("maxRentalDays" to 7L)),
    )

    val result = repository.getAllListings().getOrThrow()

    assertEquals(listOf("valid"), result.map { it.listingId })
  }

  @Test
  fun getAllListings_withNoListings_returnsAnEmptyList() = runTest {
    givenAllListings()

    assertEquals(emptyList<Listing>(), repository.getAllListings().getOrThrow())
  }

  @Test
  fun getAllListings_skipsMalformedDocumentsAndKeepsTheOthers() = runTest {
    val valid =
        mapOf(
            "ownerUid" to uid,
            "type" to "SERVICE",
            "category" to "service_tutoring",
            "price" to 25.0,
            "title" to "Math tutoring",
            "description" to "One-hour session",
        )
    givenAllListings(
        listingDocument("missing-category", valid - "category"),
        listingDocument("missing-description", valid - "description"),
        listingDocument("missing-price", valid - "price"),
        listingDocument("unknown-type", valid + ("type" to "RENTAL")),
        listingDocument("unknown-category", valid + ("category" to "Tutoring")),
        listingDocument("item-without-refund", valid + ("type" to "ITEM")),
        // The rules require a string owner on every listing.
        listingDocument("missing-owner", valid - "ownerUid"),
        listingDocument("owner-as-number", valid + ("ownerUid" to 123L)),
        // Browse only queries listings that store whether they are paused.
        listingDocument("missing-paused", valid, storesPaused = false),
        listingDocument("paused-as-text", valid + ("paused" to "false")),
        listingDocument("valid", valid),
    )

    val result = repository.getAllListings().getOrThrow()

    assertEquals(listOf("valid"), result.map { it.listingId })
  }

  @Test
  fun getAllListings_whenTheRulesRefuseTheRead_returnsTheFailure() = runTest {
    // What the rules answer to a reader whose email is not verified.
    val denied =
        FirebaseFirestoreException("denied", FirebaseFirestoreException.Code.PERMISSION_DENIED)
    givenActiveListingsResult(Tasks.forException(denied))

    val failure = repository.getAllListings().exceptionOrNull()

    assertSame(denied, failure)
    assertEquals(AppError.PERMISSION_DENIED, failure?.toAppError())
  }

  @Test
  fun getAllListings_whenCancelled_rethrowsInsteadOfReturningAFailure() = runTest {
    givenActiveListingsResult(Tasks.forCanceled())

    val thrown = runCatching { repository.getAllListings() }.exceptionOrNull()

    assertTrue(thrown is CancellationException)
  }

  @Test
  fun getListing_rebuildsAServiceWithItsOwner() = runTest {
    givenStoredListing(storedService(listOf(path(0))))

    val result = repository.getListing(listingId).getOrThrow()

    assertEquals(
        ServiceListing(
            category = ListingCategory.SERVICE_TUTORING,
            price = 25.0,
            title = "Math tutoring",
            description = "One-hour session",
            imagePaths = listOf(path(0)),
            listingId = listingId,
            ownerUid = uid,
        ),
        result,
    )
    verify(firestore).collection("listings")
    verify(listings).document(listingId)
    verify(document).get()
  }

  @Test
  fun getListing_rebuildsSomeoneElsesItem() = runTest {
    givenStoredListing(
        mapOf(
            "ownerUid" to "someone-else",
            "type" to "ITEM",
            "category" to "item_tools",
            "price" to 8.5,
            "title" to "Bosch drill set",
            "description" to "With bits",
            "imagePaths" to listOf("listings/someone-else/$listingId/images/0"),
            "refundValue" to 120.0,
            "maxRentalDays" to 14L,
        )
    )

    val result = repository.getListing(listingId).getOrThrow()

    assertEquals(
        ItemListing(
            category = ListingCategory.ITEM_TOOLS,
            price = 8.5,
            title = "Bosch drill set",
            description = "With bits",
            refundValue = 120.0,
            maxRentalDays = 14,
            imagePaths = listOf("listings/someone-else/$listingId/images/0"),
            listingId = listingId,
            ownerUid = "someone-else",
        ),
        result,
    )
  }

  @Test
  fun getListing_whenMissingOrMalformed_failsAsNotFound() = runTest {
    givenStoredListing(null)
    val missing = repository.getListing(listingId).exceptionOrNull()
    assertEquals(
        FirebaseFirestoreException.Code.NOT_FOUND,
        (missing as? FirebaseFirestoreException)?.code,
    )
    assertEquals(AppError.NOT_FOUND, missing?.toAppError())

    givenStoredListing(storedService() - "title")
    assertEquals(
        AppError.NOT_FOUND,
        repository.getListing(listingId).exceptionOrNull()?.toAppError(),
    )

    // The rules require an owner on every listing, so one without it is malformed.
    givenStoredListing(storedService() - "ownerUid")
    assertEquals(
        AppError.NOT_FOUND,
        repository.getListing(listingId).exceptionOrNull()?.toAppError(),
    )
  }

  @Test
  fun getListing_whenFirestoreFails_returnsTheFailure() = runTest {
    listOf(
            FirebaseFirestoreException.Code.PERMISSION_DENIED to AppError.PERMISSION_DENIED,
            // What Firestore raises offline when the listing is not in the local cache.
            FirebaseFirestoreException.Code.UNAVAILABLE to AppError.NETWORK,
        )
        .forEach { (code, expected) ->
          val exception = FirebaseFirestoreException(code.name, code)
          whenever(document.get()).thenReturn(Tasks.forException(exception))

          val failure = repository.getListing(listingId).exceptionOrNull()

          assertSame(exception, failure)
          assertEquals(expected, failure?.toAppError())
        }
  }

  @Test
  fun getListing_whenCancelled_rethrowsInsteadOfReturningAFailure() = runTest {
    whenever(document.get()).thenReturn(Tasks.forCanceled())

    val thrown = runCatching { repository.getListing(listingId) }.exceptionOrNull()

    assertTrue(thrown is CancellationException)
  }

  @Test
  fun observeListing_emitsTheListingOnEachChange_andRemovesTheListener() = runTest {
    val listener = captureListingListener()

    val observed = async { repository.observeListing(listingId).take(2).toList() }
    runCurrent()
    listener().onEvent(storedSnapshot(storedService()), null)
    listener().onEvent(storedSnapshot(storedService() + ("paused" to true)), null)

    val service =
        ServiceListing(
            category = ListingCategory.SERVICE_TUTORING,
            price = 25.0,
            title = "Math tutoring",
            description = "One-hour session",
            listingId = listingId,
            ownerUid = uid,
        )
    assertEquals(
        listOf(
            ObservedListing.Found(service),
            ObservedListing.Found(service.copy(isPaused = true)),
        ),
        observed.await(),
    )
    verify(listings).document(listingId)
    verify(document).addSnapshotListener(eq(MetadataChanges.INCLUDE), any())
    verify(registration).remove()
  }

  @Test
  fun observeListing_emitsTheSameListingOnce_whenOnlyTheMetadataChanges() = runTest {
    val listener = captureListingListener()

    val emitted = mutableListOf<ObservedListing>()
    val collection = launch { repository.observeListing(listingId).toList(emitted) }
    runCurrent()
    listener().onEvent(storedSnapshot(storedService(), fromCache = true), null)
    listener().onEvent(storedSnapshot(storedService()), null)
    listener().onEvent(storedSnapshot(null, fromCache = true), null)
    listener().onEvent(storedSnapshot(null, fromCache = true), null)
    runCurrent()

    val service =
        ServiceListing(
            category = ListingCategory.SERVICE_TUTORING,
            price = 25.0,
            title = "Math tutoring",
            description = "One-hour session",
            listingId = listingId,
            ownerUid = uid,
        )
    assertEquals(listOf(ObservedListing.Found(service), ObservedListing.NotCached), emitted)
    collection.cancel()
  }

  @Test
  fun observeListing_reportsAMissingOrMalformedListingAsMissing() = runTest {
    val listener = captureListingListener()

    val observed = async { repository.observeListing(listingId).take(3).toList() }
    runCurrent()
    listener().onEvent(storedSnapshot(null), null)
    // In between, so the two answers are not merged as one.
    listener().onEvent(storedSnapshot(storedService()), null)
    listener().onEvent(storedSnapshot(storedService() - "title"), null)

    val (deleted, found, malformed) = observed.await()
    assertEquals(ObservedListing.Missing, deleted)
    assertTrue(found is ObservedListing.Found)
    assertEquals(ObservedListing.Missing, malformed)
  }

  @Test
  fun observeListing_reportsAnUncachedListingAsNotCached_andKeepsListeningForTheServer() = runTest {
    val listener = captureListingListener()

    val emitted = mutableListOf<ObservedListing>()
    val collection = launch { repository.observeListing(listingId).toList(emitted) }
    runCurrent()

    listener().onEvent(storedSnapshot(null, fromCache = true), null)
    runCurrent()
    assertEquals(listOf(ObservedListing.NotCached), emitted)
    verify(registration, never()).remove()

    listener().onEvent(storedSnapshot(null), null)
    runCurrent()
    assertEquals(listOf(ObservedListing.NotCached, ObservedListing.Missing), emitted)
    collection.cancel()
    runCurrent()
    verify(registration).remove()
  }

  @Test
  fun observeListing_failsWithTheListenersError() = runTest {
    val listener = captureListingListener()
    val error =
        FirebaseFirestoreException(
            "denied",
            FirebaseFirestoreException.Code.PERMISSION_DENIED,
        )

    val observed = observeListingFailure()
    runCurrent()
    listener().onEvent(null, error)

    assertSame(error, observed.await())
    verify(registration).remove()
  }

  @Test
  fun observeListing_failsWithoutASnapshotOrAnError() = runTest {
    val listener = captureListingListener()

    val observed = observeListingFailure()
    runCurrent()
    listener().onEvent(null, null)

    assertTrue(observed.await() is IllegalStateException)
  }

  @Test
  fun updateListing_keepingEveryPhoto_savesTheFieldsWithoutTouchingStorage() = runTest {
    givenStoredListing(storedService(listOf(path(0), path(1))))
    givenImageSlots()
    whenever(document.update(any<Map<String, Any>>())).thenReturn(Tasks.forResult(null))

    val saved = repository.updateListing(editedService(listOf(path(0), path(1))))

    assertEquals(listOf(path(0), path(1)), saved.imagePaths)
    assertEquals(uid, saved.ownerUid)
    verify(document)
        .update(
            eq(
                mapOf(
                    "ownerUid" to uid,
                    "category" to "service_tutoring",
                    "price" to 30.0,
                    "type" to "SERVICE",
                    "title" to "Math tutoring",
                    "description" to "Two-hour session",
                    "imagePaths" to listOf(path(0), path(1)),
                    // No day is offered, so any stored before are removed.
                    "availableDates" to FieldValue.delete(),
                    // No location either, so any stored before is removed.
                    "location" to FieldValue.delete(),
                )
            )
        )
    verify(document, never()).set(any<Map<String, Any>>())
    (0..4).forEach { index ->
      verify(imageAt(index), never()).putBytes(any(), any())
      verify(imageAt(index), never()).delete()
    }
  }

  @Test
  fun updateListing_removingAPhoto_deletesItOnlyAfterTheListingIsSaved() = runTest {
    givenStoredListing(storedService(listOf(path(0), path(1))))
    givenImageSlots()
    whenever(document.update(any<Map<String, Any>>())).thenReturn(Tasks.forResult(null))

    val saved = repository.updateListing(editedService(listOf(path(0))))

    assertEquals(listOf(path(0)), saved.imagePaths)
    inOrder(document, imageAt(1)) {
      verify(document).update(any<Map<String, Any>>())
      verify(imageAt(1)).delete()
    }
    verify(imageAt(0), never()).delete()
  }

  @Test
  fun updateListing_newPhoto_takesAnUnusedSlotBeforeARemovedOne() = runTest {
    // images/1 is removed, but images/2 was never used, so the new photo goes there.
    givenStoredListing(storedService(listOf(path(0), path(1))))
    givenImageSlots()
    whenever(document.update(any<Map<String, Any>>())).thenReturn(Tasks.forResult(null))
    val photo = Uri.parse("content://images/new")

    val saved = repository.updateListing(editedService(listOf(path(0)), listOf(photo)))

    assertEquals(listOf(path(0), path(2)), saved.imagePaths)
    assertEquals(emptyList<Uri>(), saved.images)
    assertEquals(listOf(photo), compressedPhotos)
    verify(imageAt(2)).putBytes(eq(photoBytes), any())
    verify(imageAt(0), never()).putBytes(any(), any())
    verify(imageAt(1)).delete()
  }

  @Test
  fun updateListing_whenEverySlotIsUsed_newPhotoReplacesTheRemovedOne() = runTest {
    givenStoredListing(storedService((0..4).map(::path)))
    givenImageSlots()
    whenever(document.update(any<Map<String, Any>>())).thenReturn(Tasks.forResult(null))

    val saved =
        repository.updateListing(
            editedService((0..3).map(::path), listOf(Uri.parse("content://images/new")))
        )

    assertEquals((0..4).map(::path), saved.imagePaths)
    verify(imageAt(4)).putBytes(eq(photoBytes), any())
    // It now holds the new photo, which the listing points to.
    verify(imageAt(4), never()).delete()
  }

  @Test
  fun updateListing_whenTheWriteFails_deletesNewUploadsButKeepsWhatTheOldListingShows() = runTest {
    // images/3 is removed; the two new photos go to images/4 (unused) and images/3 (reused).
    givenStoredListing(storedService((0..3).map(::path)))
    givenImageSlots()
    val writeFailure = IllegalStateException("Firestore unavailable")
    whenever(document.update(any<Map<String, Any>>())).thenReturn(Tasks.forException(writeFailure))
    val photos = listOf(Uri.parse("content://images/a"), Uri.parse("content://images/b"))

    val failure = runCatching {
      repository.updateListing(editedService((0..2).map(::path), photos))
    }
        .exceptionOrNull()

    assertSame(writeFailure, failure)
    verify(imageAt(4)).putBytes(any(), any())
    verify(imageAt(3)).putBytes(any(), any())
    verify(imageAt(4)).delete()
    // The listing still saved points to images/3, so it must not disappear.
    (0..3).forEach { verify(imageAt(it), never()).delete() }
  }

  @Test
  fun deleteDraftPhotos_deletesEachPhotoARefusedDraftMayHaveUploaded() = runTest {
    givenImageSlots()

    repository.deleteDraftPhotos(listingId, 2)

    verify(imageAt(0)).delete()
    verify(imageAt(1)).delete()
    (2..4).forEach { verify(imageAt(it), never()).delete() }
  }

  @Test
  fun deleteDraftPhotos_goesOnPastAPhotoThatIsMissingOrCannotBeDeleted() = runTest {
    givenImageSlots()
    whenever(imageAt(0).delete()).thenReturn(Tasks.forException(IllegalStateException("missing")))

    repository.deleteDraftPhotos(listingId, 2)

    verify(imageAt(1)).delete()
  }

  @Test
  fun deleteDraftPhotos_signedOut_deletesNothing() = runTest {
    givenImageSlots()
    whenever(auth.currentUser).thenReturn(null)

    repository.deleteDraftPhotos(listingId, 2)

    (0..4).forEach { verify(imageAt(it), never()).delete() }
  }

  @Test
  fun updateListing_whenARemovedPhotoCannotBeDeleted_stillReturnsTheSavedListing() = runTest {
    givenStoredListing(storedService(listOf(path(0), path(1))))
    givenImageSlots()
    whenever(imageAt(1).delete()).thenReturn(Tasks.forException(IllegalStateException("offline")))
    whenever(document.update(any<Map<String, Any>>())).thenReturn(Tasks.forResult(null))

    val saved = repository.updateListing(editedService(listOf(path(0))))

    assertEquals(listOf(path(0)), saved.imagePaths)
  }

  @Test
  fun updateListing_refusesBeforeUploadingWhenTheUpdateCannotSucceed() = runTest {
    givenImageSlots()
    val photo = listOf(Uri.parse("content://images/new"))
    val ownPhotosOnly = "Only the listing's own photos can be kept, each once"
    // Each case with the message it must fail with, so it is refused for the right reason.
    val cases =
        listOf(
            // Someone else's listing: the rules would refuse it.
            Triple(
                storedService(listOf(path(0))) + ("ownerUid" to "someone-else"),
                editedService(listOf(path(0)), photo),
                "Only the owner can edit a listing",
            ),
            // The rules forbid changing the type.
            Triple(
                storedService(listOf(path(0))) + ("type" to "ITEM") + ("refundValue" to 50.0),
                editedService(listOf(path(0)), photo),
                "A listing's type cannot change",
            ),
            // A photo the listing does not have.
            Triple(
                storedService(listOf(path(0))),
                editedService(listOf(path(3)), photo),
                ownPhotosOnly,
            ),
            // The same photo twice.
            Triple(
                storedService(listOf(path(0))),
                editedService(listOf(path(0), path(0)), photo),
                ownPhotosOnly,
            ),
            // The listing no longer exists.
            Triple(null, editedService(emptyList(), photo), "Listing $listingId not found"),
        )

    cases.forEach { (stored, edited, expectedMessage) ->
      givenStoredListing(stored)

      val failure = runCatching { repository.updateListing(edited) }.exceptionOrNull()

      assertEquals("$stored", expectedMessage, failure?.message)
    }
    verify(document, never()).update(any<Map<String, Any>>())
    assertTrue(compressedPhotos.isEmpty())
  }

  @Test
  fun updateListing_ofSomeoneElsesListing_failsAsPermissionDenied() = runTest {
    givenStoredListing(storedService(listOf(path(0))) + ("ownerUid" to "someone-else"))

    val failure = runCatching { repository.updateListing(editedService(listOf(path(0)))) }

    assertEquals(AppError.PERMISSION_DENIED, failure.exceptionOrNull()?.toAppError())
  }

  @Test
  fun updateListing_withoutAnIdOrOverThePhotoLimit_failsWithoutTouchingFirebase() = runTest {
    val tooManyPhotos = List(3) { Uri.parse("content://images/$it") }

    val withoutId = runCatching {
      repository.updateListing(editedService(emptyList()).copy(listingId = null))
    }
    val overLimit = runCatching {
      repository.updateListing(editedService(listOf(path(0), path(1), path(2)), tooManyPhotos))
    }

    assertTrue(withoutId.exceptionOrNull() is IllegalArgumentException)
    assertEquals("A listing can have at most 5 photos", overLimit.exceptionOrNull()?.message)
    verifyNoInteractions(firestore, storage)
  }

  // The last photo cannot be removed, and an old listing without one gets one to be edited.
  @Test
  fun updateListing_withoutAPhoto_failsBeforeReadingUploadingOrWriting() = runTest {
    val failure = runCatching { repository.updateListing(editedService(emptyList())) }

    assertTrue(failure.exceptionOrNull() is IllegalArgumentException)
    assertEquals(ListingRules.PHOTO_REQUIRED_MESSAGE, failure.exceptionOrNull()?.message)
    verifyNoInteractions(firestore, storage)
  }

  @Test
  fun updateListing_withoutAuthenticatedUser_throwsError() = runTest {
    whenever(auth.currentUser).thenReturn(null)

    val failure = runCatching { repository.updateListing(editedService(listOf(path(0)))) }

    assertEquals(AppError.UNAUTHENTICATED, failure.exceptionOrNull()?.toAppError())
    verifyNoInteractions(firestore, storage)
  }

  @Test
  fun deleteListing_deletesTheDocumentThenItsPhotos() = runTest {
    givenStoredListing(storedService(listOf(path(0), path(1))))
    givenImageSlots()
    whenever(document.delete()).thenReturn(Tasks.forResult(null))

    val result = repository.deleteListing(listingId)

    assertTrue(result.isSuccess)
    inOrder(document, imageAt(0), imageAt(1)) {
      verify(document).delete()
      verify(imageAt(0)).delete()
      verify(imageAt(1)).delete()
    }
  }

  @Test
  fun deleteListing_whenAPhotoCannotBeDeleted_stillSucceeds() = runTest {
    givenStoredListing(storedService(listOf(path(0))))
    givenImageSlots()
    whenever(document.delete()).thenReturn(Tasks.forResult(null))
    whenever(imageAt(0).delete()).thenReturn(Tasks.forException(IllegalStateException("offline")))

    assertTrue(repository.deleteListing(listingId).isSuccess)
  }

  @Test
  fun deleteListing_ofAListingAlreadyDeleted_succeedsWithoutDeleting() = runTest {
    givenStoredListing(null)

    assertTrue(repository.deleteListing(listingId).isSuccess)
    verify(document, never()).delete()
  }

  @Test
  fun deleteListing_whenTheRulesRefuse_keepsThePhotosAndReturnsTheFailure() = runTest {
    givenStoredListing(storedService(listOf(path(0))))
    givenImageSlots()
    val denied =
        FirebaseFirestoreException("denied", FirebaseFirestoreException.Code.PERMISSION_DENIED)
    whenever(document.delete()).thenReturn(Tasks.forException(denied))

    val failure = repository.deleteListing(listingId).exceptionOrNull()

    assertSame(denied, failure)
    verify(imageAt(0), never()).delete()
  }

  @Test
  fun deleteListing_withoutAuthenticatedUser_failsAsUnauthenticated() = runTest {
    whenever(auth.currentUser).thenReturn(null)

    val failure = repository.deleteListing(listingId).exceptionOrNull()

    assertEquals(AppError.UNAUTHENTICATED, failure?.toAppError())
    verifyNoInteractions(firestore)
  }

  @Test
  fun deleteListing_whenCancelled_rethrowsInsteadOfReturningAFailure() = runTest {
    whenever(document.get()).thenReturn(Tasks.forCanceled())

    val thrown = runCatching { repository.deleteListing(listingId) }.exceptionOrNull()

    assertTrue(thrown is CancellationException)
  }

  @Test
  fun createListing_storesTheListingAsActive() = runTest {
    whenever(newDocument.set(any<Map<String, Any>>())).thenReturn(Tasks.forResult(null))
    val pausedDraft =
        ServiceListing(
            ListingCategory.SERVICE_TUTORING,
            25.0,
            "Math tutoring",
            "One-hour session",
            images = listOf(photo),
            isPaused = true,
        )
    givenImageSlots()

    val created = repository.createListing(pausedDraft)

    // Only setPaused pauses a listing, so a new one is always active.
    val stored = argumentCaptor<Map<String, Any>>()
    verify(newDocument).set(stored.capture())
    assertEquals(false, stored.firstValue["paused"])
    assertFalse(created.isPaused)
  }

  @Test
  fun getListing_readsWhetherTheListingIsPaused() = runTest {
    givenStoredListing(storedService() + ("paused" to true))

    assertTrue(repository.getListing(listingId).getOrThrow().isPaused)
  }

  // The owner may pause the listing on another device while editing it: the edit must not undo it.
  @Test
  fun updateListing_neverWritesThePauseState() = runTest {
    givenStoredListing(storedService(listOf(path(0))) + ("paused" to true))
    whenever(document.update(any<Map<String, Any>>())).thenReturn(Tasks.forResult(null))

    // The edit form does not know about pausing, so it sends the default, false.
    val saved = repository.updateListing(editedService(listOf(path(0))))

    val written = argumentCaptor<Map<String, Any>>()
    verify(document).update(written.capture())
    assertFalse(written.firstValue.containsKey("paused"))
    verify(document, never()).set(any<Map<String, Any>>())
    assertTrue(saved.isPaused)
  }

  // update() keeps the fields it is not given, so a removed limit must be deleted explicitly.
  @Test
  fun updateListing_removingTheRentalLimit_deletesItFromTheDocument() = runTest {
    givenStoredListing(storedItemFields + ("maxRentalDays" to 7L))
    whenever(document.update(any<Map<String, Any>>())).thenReturn(Tasks.forResult(null))
    val withoutLimit =
        ItemListing(
            ListingCategory.ITEM_TOOLS,
            8.0,
            "Bosch drill set",
            "With bits",
            refundValue = 120.0,
            imagePaths = listOf(path(0)),
            listingId = listingId,
        )

    repository.updateListing(withoutLimit)
    repository.updateListing(withoutLimit.copy(maxRentalDays = 14))

    val written = argumentCaptor<Map<String, Any>>()
    verify(document, times(2)).update(written.capture())
    assertEquals(FieldValue.delete(), written.firstValue["maxRentalDays"])
    assertEquals(14, written.secondValue["maxRentalDays"])
  }

  @Test
  fun updateListing_ofAListingDeletedMeanwhile_failsWithoutRecreatingIt() = runTest {
    givenStoredListing(storedService(listOf(path(0))))
    val missing = FirebaseFirestoreException("missing", FirebaseFirestoreException.Code.NOT_FOUND)
    whenever(document.update(any<Map<String, Any>>())).thenReturn(Tasks.forException(missing))

    val failure = runCatching { repository.updateListing(editedService(listOf(path(0)))) }

    assertSame(missing, failure.exceptionOrNull())
    verify(document, never()).set(any<Map<String, Any>>())
  }

  @Test
  fun setPaused_updatesOnlyThePauseState() = runTest {
    whenever(document.update("paused", true)).thenReturn(Tasks.forResult(null))
    whenever(document.update("paused", false)).thenReturn(Tasks.forResult(null))

    assertTrue(repository.setPaused(listingId, paused = true).isSuccess)
    assertTrue(repository.setPaused(listingId, paused = false).isSuccess)

    verify(document).update("paused", true)
    verify(document).update("paused", false)
    verify(document, never()).set(any<Map<String, Any>>())
    verify(document, never()).update(any<Map<String, Any>>())
  }

  @Test
  fun setPaused_whenTheRulesRefuseOrTheListingIsMissing_returnsTheFailure() = runTest {
    // What the rules answer to anyone but the owner, and update() to a missing document.
    val denied =
        FirebaseFirestoreException("denied", FirebaseFirestoreException.Code.PERMISSION_DENIED)
    val missing = FirebaseFirestoreException("missing", FirebaseFirestoreException.Code.NOT_FOUND)
    whenever(document.update("paused", true)).thenReturn(Tasks.forException(denied))
    whenever(document.update("paused", false)).thenReturn(Tasks.forException(missing))

    assertSame(denied, repository.setPaused(listingId, paused = true).exceptionOrNull())
    assertEquals(
        AppError.NOT_FOUND,
        repository.setPaused(listingId, paused = false).exceptionOrNull()?.toAppError(),
    )
  }

  @Test
  fun setPaused_withoutAuthenticatedUser_failsAsUnauthenticated() = runTest {
    whenever(auth.currentUser).thenReturn(null)

    val failure = repository.setPaused(listingId, paused = true).exceptionOrNull()

    assertEquals(AppError.UNAUTHENTICATED, failure?.toAppError())
    verifyNoInteractions(firestore)
  }

  @Test
  fun setPaused_whenCancelled_rethrowsInsteadOfReturningAFailure() = runTest {
    whenever(document.update("paused", true)).thenReturn(Tasks.forCanceled())

    val thrown = runCatching { repository.setPaused(listingId, paused = true) }.exceptionOrNull()

    assertTrue(thrown is CancellationException)
  }

  @Test
  fun publishListing_ofANewId_uploadsThePhotosThenSavesTheListingActiveUnderThatId() = runTest {
    givenServerListing(null)
    givenImageSlots()
    val photos =
        listOf(
            Uri.parse("file:///drafts/d1/photo_0.jpg"),
            Uri.parse("file:///drafts/d1/photo_1.jpg"),
        )
    whenever(document.set(any<Map<String, Any>>())).thenReturn(Tasks.forResult(null))
    val draft =
        ServiceListing(
            category = ListingCategory.SERVICE_TUTORING,
            price = 25.0,
            title = "Math tutoring",
            description = "One-hour session",
            images = photos,
        )

    repository.publishListing(listingId, draft)

    assertEquals(photos, compressedPhotos)
    // Checked against the server: the cache may not know of an earlier publish.
    verify(document).get(Source.SERVER)
    verify(document, never()).get()
    verify(listings, never()).document()
    inOrder(imageAt(0), imageAt(1), document) {
      verify(imageAt(0)).putBytes(eq(photoBytes), any())
      verify(imageAt(1)).putBytes(eq(photoBytes), any())
      verify(document)
          .set(
              eq(
                  mapOf(
                      "ownerUid" to uid,
                      "category" to "service_tutoring",
                      "price" to 25.0,
                      "type" to "SERVICE",
                      "title" to "Math tutoring",
                      "description" to "One-hour session",
                      "imagePaths" to listOf(path(0), path(1)),
                      "paused" to false,
                  )
              )
          )
    }
  }

  @Test
  fun publishListing_storesOnlyTheApproximateLocation() = runTest {
    givenServerListing(null)
    givenImageSlots()
    whenever(document.set(any<Map<String, Any>>())).thenReturn(Tasks.forResult(null))
    // A draft saved offline keeps the exact point on the device; publishing snaps it to the 0.005°
    // grid (#23, #666).
    val draft =
        ServiceListing(
            category = ListingCategory.SERVICE_TUTORING,
            price = 25.0,
            title = "Math tutoring",
            description = "One-hour session",
            images = listOf(Uri.parse("file:///drafts/d1/photo_0.jpg")),
            location = ListingLocation(46.5191, 6.5668, "Rolex Learning Center"),
        )

    repository.publishListing(listingId, draft)

    val stored = argumentCaptor<Map<String, Any>>()
    verify(document).set(stored.capture())
    assertEquals(
        mapOf("latitude" to 46.52, "longitude" to 6.565, "name" to "Rolex Learning Center"),
        stored.firstValue["location"],
    )
  }

  @Test
  fun publishListing_whenTheWriteFails_keepsTheUploadedPhotosAndRethrows() = runTest {
    givenServerListing(null)
    givenImageSlots()
    val writeFailure = IllegalStateException("Firestore unavailable")
    whenever(document.set(any<Map<String, Any>>())).thenReturn(Tasks.forException(writeFailure))
    val draft =
        ServiceListing(
            category = ListingCategory.SERVICE_TUTORING,
            price = 25.0,
            title = "Math tutoring",
            description = "One-hour session",
            images = listOf(Uri.parse("file:///drafts/d1/photo_0.jpg")),
        )

    val failure = runCatching { repository.publishListing(listingId, draft) }.exceptionOrNull()

    assertSame(writeFailure, failure)
    // The write may still reach the server later, pointing to the photo.
    verify(imageAt(0), never()).delete()
  }

  @Test
  fun publishListing_ofAnIdAlreadyPublishedByTheUser_succeedsWithoutUploadingOrWriting() = runTest {
    givenServerListing(storedService(listOf(path(0))))
    val draft =
        ServiceListing(
            category = ListingCategory.SERVICE_TUTORING,
            price = 25.0,
            title = "Math tutoring",
            description = "One-hour session",
            images = listOf(Uri.parse("file:///drafts/d1/photo_0.jpg")),
        )

    assertEquals(Unit, repository.publishListing(listingId, draft))
    verify(document, never()).set(any<Map<String, Any>>())
    verifyNoInteractions(storage)
    assertTrue(compressedPhotos.isEmpty())
  }

  @Test
  fun publishListing_ofAnIdTakenByAnotherUser_failsAsPermissionDeniedWithoutWriting() = runTest {
    givenServerListing(storedService() + ("ownerUid" to "someone-else"))

    val failure = runCatching {
      repository.publishListing(listingId, editedService(emptyList(), listOf(photo)))
    }
        .exceptionOrNull()

    assertEquals(
        FirebaseFirestoreException.Code.PERMISSION_DENIED,
        (failure as? FirebaseFirestoreException)?.code,
    )
    assertEquals(AppError.PERMISSION_DENIED, failure?.toAppError())
    verify(document, never()).set(any<Map<String, Any>>())
    verifyNoInteractions(storage)
  }

  @Test
  fun publishListing_whenTheServerCannotBeReached_failsWithoutUploading() = runTest {
    val unavailable =
        FirebaseFirestoreException("Offline", FirebaseFirestoreException.Code.UNAVAILABLE)
    whenever(firestore.waitForPendingWrites()).thenReturn(Tasks.forResult(null))
    whenever(document.get(Source.SERVER)).thenReturn(Tasks.forException(unavailable))

    val failure = runCatching {
      repository.publishListing(listingId, editedService(emptyList(), listOf(photo)))
    }
        .exceptionOrNull()

    assertSame(unavailable, failure)
    verify(document, never()).set(any<Map<String, Any>>())
    verifyNoInteractions(storage)
  }

  @Test
  fun publishListing_refusedAfterTheUserSignedOut_failsAsUnauthenticated() = runTest {
    val denied =
        FirebaseFirestoreException("Denied", FirebaseFirestoreException.Code.PERMISSION_DENIED)
    whenever(firestore.waitForPendingWrites()).thenReturn(Tasks.forResult(null))
    // Firebase signed out while the read was on its way: the rules refuse it.
    whenever(document.get(Source.SERVER)).thenAnswer {
      whenever(auth.currentUser).thenReturn(null)
      Tasks.forException<DocumentSnapshot>(denied)
    }

    val failure = runCatching {
      repository.publishListing(listingId, editedService(emptyList(), listOf(photo)))
    }
        .exceptionOrNull()

    assertEquals(AppError.UNAUTHENTICATED, failure?.toAppError())
    assertSame(denied, failure?.cause)
  }

  @Test
  fun publishListing_refusedAfterSwitchingAccounts_failsAsUnauthenticated() = runTest {
    givenServerListing(null)
    givenImageSlots()
    val other = mock<FirebaseUser>()
    whenever(other.uid).thenReturn("someone-else")
    val denied =
        FirebaseFirestoreException("Denied", FirebaseFirestoreException.Code.PERMISSION_DENIED)
    whenever(document.set(any<Map<String, Any>>())).thenAnswer {
      whenever(auth.currentUser).thenReturn(other)
      Tasks.forException<Void>(denied)
    }

    val failure = runCatching {
      repository.publishListing(listingId, editedService(emptyList(), listOf(photo)))
    }
        .exceptionOrNull()

    assertEquals(AppError.UNAUTHENTICATED, failure?.toAppError())
  }

  @Test
  fun publishListing_refusedWhileStillSignedIn_staysPermissionDenied() = runTest {
    val denied =
        FirebaseFirestoreException("Denied", FirebaseFirestoreException.Code.PERMISSION_DENIED)
    whenever(firestore.waitForPendingWrites()).thenReturn(Tasks.forResult(null))
    whenever(document.get(Source.SERVER)).thenReturn(Tasks.forException(denied))

    val failure = runCatching {
      repository.publishListing(listingId, editedService(emptyList(), listOf(photo)))
    }
        .exceptionOrNull()

    assertSame(denied, failure)
  }

  @Test
  fun publishListing_withoutAuthenticatedUser_failsWithoutTouchingFirebase() = runTest {
    whenever(auth.currentUser).thenReturn(null)

    val failure = runCatching {
      repository.publishListing(listingId, editedService(emptyList(), listOf(photo)))
    }
        .exceptionOrNull()

    assertEquals(AppError.UNAUTHENTICATED, failure?.toAppError())
    verifyNoInteractions(firestore, storage)
  }

  @Test
  fun publishListing_ofAnInvalidListing_failsWithoutTouchingFirebase() = runTest {
    val invalid =
        ServiceListing(
            ListingCategory.SERVICE_TUTORING,
            25.0,
            "t".repeat(81),
            "One-hour session",
        )

    val failure = runCatching { repository.publishListing(listingId, invalid) }.exceptionOrNull()

    assertTrue(failure is IllegalArgumentException)
    assertEquals("Title must be at most 80 characters", failure?.message)
    verifyNoInteractions(firestore, storage)
  }

  @Test
  fun publishListing_ofADraftWithoutAPhoto_failsWithoutTouchingFirebase() = runTest {
    val failure = runCatching {
      repository.publishListing(listingId, editedService(emptyList()))
    }
        .exceptionOrNull()

    assertTrue(failure is IllegalArgumentException)
    assertEquals(ListingRules.PHOTO_REQUIRED_MESSAGE, failure?.message)
    verifyNoInteractions(firestore, storage)
  }

  @Test
  fun publishListing_cancelledDuringTheWrite_keepsTheUploadedPhotos() = runTest {
    givenServerListing(null)
    givenImageSlots()
    // A write that never answers, like one the connection cuts short.
    val write = TaskCompletionSource<Void>()
    whenever(document.set(any<Map<String, Any>>())).thenReturn(write.task)
    val draft =
        ServiceListing(
            category = ListingCategory.SERVICE_TUTORING,
            price = 25.0,
            title = "Math tutoring",
            description = "One-hour session",
            images =
                listOf(
                    Uri.parse("file:///drafts/d1/photo_0.jpg"),
                    Uri.parse("file:///drafts/d1/photo_1.jpg"),
                ),
        )

    val job = launch { repository.publishListing(listingId, draft) }
    runCurrent()
    verify(imageAt(0)).putBytes(eq(photoBytes), any())
    verify(imageAt(1)).putBytes(eq(photoBytes), any())
    verify(document).set(any<Map<String, Any>>())

    job.cancel()
    job.join()

    assertTrue(job.isCancelled)
    // The queued write may still reach the server later, pointing to these photos.
    verify(imageAt(0), never()).delete()
    verify(imageAt(1), never()).delete()
  }

  @Test
  fun publishListing_readsTheServerOnlyOnceThePendingWritesAreDone() = runTest {
    givenServerListing(null)
    givenImageSlots()
    val pendingWrites = TaskCompletionSource<Void>()
    whenever(firestore.waitForPendingWrites()).thenReturn(pendingWrites.task)
    whenever(document.set(any<Map<String, Any>>())).thenReturn(Tasks.forResult(null))

    val job = launch {
      repository.publishListing(listingId, editedService(emptyList(), listOf(photo)))
    }
    runCurrent()
    // An earlier publish's write is still on its way: the server would not know of it yet.
    verify(document, never()).get(any<Source>())
    verify(document, never()).set(any<Map<String, Any>>())

    pendingWrites.setResult(null)
    job.join()

    inOrder(firestore, document) {
      verify(firestore).waitForPendingWrites()
      verify(document).get(Source.SERVER)
      verify(document).set(any<Map<String, Any>>())
    }
  }

  @Test
  fun publishListing_whenThePendingWritesFail_neitherReadsNorUploads() = runTest {
    givenServerListing(null)
    givenImageSlots()
    val failure = FirebaseFirestoreException("Offline", FirebaseFirestoreException.Code.UNAVAILABLE)
    whenever(firestore.waitForPendingWrites()).thenReturn(Tasks.forException(failure))
    val draft =
        ServiceListing(
            category = ListingCategory.SERVICE_TUTORING,
            price = 25.0,
            title = "Math tutoring",
            description = "One-hour session",
            images = listOf(Uri.parse("file:///drafts/d1/photo_0.jpg")),
        )

    val thrown = runCatching { repository.publishListing(listingId, draft) }.exceptionOrNull()

    assertSame(failure, thrown)
    verify(document, never()).get(any<Source>())
    verify(document, never()).set(any<Map<String, Any>>())
    verify(imageAt(0), never()).putBytes(any(), any())
    assertTrue(compressedPhotos.isEmpty())
  }

  private fun baseService(imagePaths: List<String> = emptyList()) =
      editedService(imagePaths).copy(price = 25.0, description = "One-hour session")

  @Test
  fun applyQueuedEdit_ofAListingStillAsItsBase_savesTheEdit_whateverItsPauseState() = runTest {
    givenServerListing(storedService(listOf(path(0))) + ("paused" to true))
    val transaction = givenTransactionReads(storedService(listOf(path(0))) + ("paused" to true))

    val result =
        repository.applyQueuedEdit(baseService(listOf(path(0))), editedService(listOf(path(0))))

    assertTrue(result.isSuccess)
    val written = argumentCaptor<Map<String, Any>>()
    inOrder(firestore, document, transaction) {
      verify(firestore).waitForPendingWrites()
      verify(document).get(Source.SERVER)
      // Checked again in the transaction that writes it.
      verify(transaction).get(document)
      verify(transaction).update(eq(document), written.capture())
    }
    assertEquals("Two-hour session", written.firstValue["description"])
    verify(document, never()).update(any<Map<String, Any>>())
  }

  @Test
  fun applyQueuedEdit_ofAListingChangedBetweenItsCheckAndItsWrite_failsWithoutWriting() = runTest {
    givenServerListing(storedService(listOf(path(0))))
    givenImageSlots()
    // Another device edits the listing after the check, before the write.
    val transaction =
        givenTransactionReads(storedService(listOf(path(0))) + ("title" to "Physics tutoring"))
    val edit = editedService(listOf(path(0)), listOf(Uri.parse("content://images/0")))

    val result = repository.applyQueuedEdit(baseService(listOf(path(0))), edit)

    assertEquals(AppError.CHANGED_ELSEWHERE, result.exceptionOrNull()?.toAppError())
    verify(transaction, never()).update(any<DocumentReference>(), any<Map<String, Any>>())
    verify(document, never()).update(any<Map<String, Any>>())
    // The photo uploaded for the edit is not left behind.
    verify(imageAt(1)).delete()
  }

  @Test
  fun applyQueuedEdit_thatChangedNothing_succeedsWithoutWriting() = runTest {
    givenServerListing(storedService(listOf(path(0))))
    val unchanged = baseService(listOf(path(0)))

    assertTrue(repository.applyQueuedEdit(unchanged, unchanged).isSuccess)
    verify(firestore, never()).runTransaction(any<Transaction.Function<Any>>())
    verify(document, never()).update(any<Map<String, Any>>())
  }

  @Test
  fun applyQueuedEdit_alreadySavedBefore_succeedsWithoutWritingAgain() = runTest {
    // The new photo took the next slot when the edit was saved.
    givenServerListing(
        storedService(listOf(path(0), path(1))) +
            ("price" to 30.0) +
            ("description" to "Two-hour session")
    )
    val edit = editedService(listOf(path(0)), listOf(Uri.parse("content://images/0")))

    assertTrue(repository.applyQueuedEdit(baseService(listOf(path(0))), edit).isSuccess)
    verify(document, never()).update(any<Map<String, Any>>())
  }

  @Test
  fun applyQueuedEdit_ofAListingChangedOrDeletedElsewhere_failsWithoutWriting() = runTest {
    suspend fun error() =
        repository
            .applyQueuedEdit(baseService(listOf(path(0))), editedService(listOf(path(0))))
            .exceptionOrNull()
            ?.toAppError()

    givenServerListing(storedService(listOf(path(0))) + ("title" to "Physics tutoring"))
    assertEquals(AppError.CHANGED_ELSEWHERE, error())
    givenServerListing(null)
    assertEquals(AppError.NOT_FOUND, error())
    whenever(auth.currentUser).thenReturn(null)
    assertEquals(AppError.UNAUTHENTICATED, error())
    verify(document, never()).update(any<Map<String, Any>>())
  }

  @Test
  fun applyQueuedEdit_withoutAPhoto_failsWithoutTouchingFirebase() = runTest {
    val result =
        repository.applyQueuedEdit(baseService(listOf(path(0))), editedService(emptyList()))

    assertTrue(result.exceptionOrNull() is IllegalArgumentException)
    assertEquals(ListingRules.PHOTO_REQUIRED_MESSAGE, result.exceptionOrNull()?.message)
    verifyNoInteractions(firestore, storage)
  }

  /** Makes the server hold [fields] at [document], or nothing when null, with no write pending. */
  private fun givenServerListing(fields: Map<String, Any>?) {
    val snapshot = listingDocument(listingId, fields.orEmpty())
    whenever(snapshot.exists()).thenReturn(fields != null)
    whenever(firestore.waitForPendingWrites()).thenReturn(Tasks.forResult(null))
    whenever(document.get(Source.SERVER)).thenReturn(Tasks.forResult(snapshot))
  }

  /**
   * Makes a transaction read [fields] at [document], or nothing when null, and returns it; its
   * writes succeed.
   */
  private fun givenTransactionReads(fields: Map<String, Any>?): Transaction {
    val snapshot = listingDocument(listingId, fields.orEmpty())
    whenever(snapshot.exists()).thenReturn(fields != null)
    val transaction = mock<Transaction>()
    whenever(transaction.get(document)).thenReturn(snapshot)
    whenever(firestore.runTransaction(any<Transaction.Function<Any>>())).thenAnswer {
      Tasks.forResult(it.getArgument<Transaction.Function<Any>>(0).apply(transaction))
    }
    return transaction
  }

  private fun path(index: Int) = "listings/$uid/$listingId/images/$index"

  /** A photo on the phone: every listing needs one, so each new listing here has it. */
  private val photo = Uri.parse("content://images/0")

  private val imageReferences = mutableMapOf<Int, StorageReference>()

  /** The Storage reference of slot [index], whose uploads and deletes succeed unless restubbed. */
  private fun imageAt(index: Int): StorageReference =
      imageReferences.getOrPut(index) {
        val reference = mock<StorageReference>()
        val uploadTask = mock<UploadTask>()
        whenever(uploadTask.isComplete).thenReturn(true)
        whenever(uploadTask.isSuccessful).thenReturn(true)
        whenever(uploadTask.result).thenReturn(mock<UploadTask.TaskSnapshot>())
        whenever(reference.putBytes(any(), any())).thenReturn(uploadTask)
        whenever(reference.delete()).thenReturn(Tasks.forResult(null))
        whenever(storageRoot.child(path(index))).thenReturn(reference)
        reference
      }

  private fun givenImageSlots() = (0..4).forEach { imageAt(it) }

  /** Makes [document] hold [fields], or not exist when null. See [listingDocument] for "paused". */
  private fun givenStoredListing(fields: Map<String, Any>?) {
    val snapshot = listingDocument(listingId, fields.orEmpty())
    whenever(snapshot.exists()).thenReturn(fields != null)
    whenever(listings.document(listingId)).thenReturn(document)
    whenever(document.get()).thenReturn(Tasks.forResult(snapshot))
  }

  private val registration = mock<ListenerRegistration>()

  /**
   * Captures the snapshot listener on [document], registered with metadata changes; call the result
   * once it is registered.
   */
  private fun captureListingListener(): () -> EventListener<DocumentSnapshot> {
    val captor = argumentCaptor<EventListener<DocumentSnapshot>>()
    whenever(document.addSnapshotListener(eq(MetadataChanges.INCLUDE), captor.capture()))
        .thenReturn(registration)
    return { captor.firstValue }
  }

  /**
   * A snapshot of [document] holding [fields], or of a missing one when null, from the server
   * unless [fromCache].
   */
  private fun storedSnapshot(
      fields: Map<String, Any>?,
      fromCache: Boolean = false,
  ): DocumentSnapshot =
      listingDocument(listingId, fields.orEmpty()).also {
        whenever(it.exists()).thenReturn(fields != null)
        val metadata = mock<SnapshotMetadata>()
        whenever(metadata.isFromCache).thenReturn(fromCache)
        whenever(it.metadata).thenReturn(metadata)
      }

  private fun TestScope.observeListingFailure() = async {
    runCatching { repository.observeListing(listingId).first() }.exceptionOrNull()
  }

  private fun storedService(imagePaths: List<String> = emptyList()): Map<String, Any> =
      mapOf(
          "ownerUid" to uid,
          "type" to "SERVICE",
          "category" to "service_tutoring",
          "price" to 25.0,
          "title" to "Math tutoring",
          "description" to "One-hour session",
          "imagePaths" to imagePaths,
      )

  private fun editedService(imagePaths: List<String>, images: List<Uri> = emptyList()) =
      ServiceListing(
          category = ListingCategory.SERVICE_TUTORING,
          price = 30.0,
          title = "Math tutoring",
          description = "Two-hour session",
          images = images,
          imagePaths = imagePaths,
          listingId = listingId,
      )

  private fun givenAllListings(vararg documents: DocumentSnapshot) {
    val snapshot = mock<QuerySnapshot>()
    whenever(snapshot.documents).thenReturn(documents.toList())
    givenActiveListingsResult(Tasks.forResult(snapshot))
  }

  /** What Browse's query for the listings that are not paused answers. */
  private fun givenActiveListingsResult(result: com.google.android.gms.tasks.Task<QuerySnapshot>) {
    val query = mock<Query>()
    whenever(listings.whereEqualTo("paused", false)).thenReturn(query)
    whenever(query.get()).thenReturn(result)
  }

  /** The signed-in user's listings as [documents], from the server unless [fromCache]. */
  private fun givenMyListings(vararg documents: DocumentSnapshot, fromCache: Boolean = false) {
    givenQueryResult(Tasks.forResult(querySnapshot(documents.toList(), fromCache)))
  }

  private fun querySnapshot(
      documents: List<DocumentSnapshot>,
      fromCache: Boolean = false,
  ): QuerySnapshot {
    val snapshot = mock<QuerySnapshot>()
    whenever(snapshot.documents).thenReturn(documents)
    val metadata = mock<SnapshotMetadata>()
    whenever(metadata.isFromCache).thenReturn(fromCache)
    whenever(snapshot.metadata).thenReturn(metadata)
    return snapshot
  }

  private fun givenQueryResult(result: com.google.android.gms.tasks.Task<QuerySnapshot>) {
    val query = mock<Query>()
    whenever(listings.whereEqualTo("ownerUid", uid)).thenReturn(query)
    whenever(query.get()).thenReturn(result)
  }

  /** The fields of a service listing owned by the signed-in user. */
  private fun myService(): Map<String, Any> =
      mapOf(
          "ownerUid" to uid,
          "type" to "SERVICE",
          "category" to "service_tutoring",
          "price" to 25.0,
          "title" to "Math tutoring",
          "description" to "One-hour session",
      )

  /**
   * A stored listing with [fields]. Every listing the rules accept stores "paused", so it is added
   * as false when [fields] leave it out, unless [storesPaused] is false.
   */
  private fun listingDocument(
      id: String,
      fields: Map<String, Any>,
      storesPaused: Boolean = true,
  ): DocumentSnapshot {
    val stored =
        when {
          !storesPaused -> fields - "paused"
          "paused" in fields -> fields
          else -> fields + ("paused" to false)
        }
    val document = mock<DocumentSnapshot>()
    whenever(document.id).thenReturn(id)
    whenever(document.get(any<String>())).thenAnswer { stored[it.getArgument<String>(0)] }
    return document
  }
}
