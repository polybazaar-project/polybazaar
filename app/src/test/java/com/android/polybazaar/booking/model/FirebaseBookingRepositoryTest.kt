// Co-authored-by: Copilot (Auto)
// Co-authored-by: Copilot (GPT-5.6 Terra)
// Co-authored-by: Claude Code (Claude Opus 5.5)
package com.android.polybazaar.booking.model

import com.android.polybazaar.error.model.AppError
import com.android.polybazaar.error.model.AppException
import com.google.android.gms.tasks.TaskCompletionSource
import com.google.android.gms.tasks.Tasks
import com.google.firebase.Timestamp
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
import com.google.firebase.firestore.Transaction
import com.google.firebase.firestore.WriteBatch
import java.time.Instant
import java.time.LocalDate
import java.util.Date
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.mockito.kotlin.any
import org.mockito.kotlin.argumentCaptor
import org.mockito.kotlin.eq
import org.mockito.kotlin.inOrder
import org.mockito.kotlin.mock
import org.mockito.kotlin.never
import org.mockito.kotlin.times
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever

@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
class FirebaseBookingRepositoryTest {
  private val firestore = mock<FirebaseFirestore>()
  private val auth = mock<FirebaseAuth>()
  private val collection = mock<CollectionReference>()
  private val document = mock<DocumentReference>()
  private val listingQuery = mock<Query>()
  private val lenderQuery = mock<Query>()
  private val renterQuery = mock<Query>()
  private val allLenderQuery = mock<Query>()
  private val snapshot = mock<QuerySnapshot>()
  private val stored = mock<DocumentSnapshot>()
  private val journal = FakeConfirmationJournal()
  // A fixed day before every booking these tests store, so none of them is ever finished.
  private val repository =
      FirebaseBookingRepository(
          firestore,
          auth,
          journal = journal,
          today = { LocalDate.of(2026, 11, 1) },
      )
  private val booking =
      Booking(
          listingId = "listing",
          renterUid = "caller-renter",
          lenderUid = "lender",
          // Separate days, given out of order, across two years.
          days = setOf(LocalDate.of(2027, 1, 2), LocalDate.of(2026, 12, 31)),
      )

  @Before
  fun setUp() {
    val user = mock<FirebaseUser>()
    whenever(user.uid).thenReturn("renter")
    whenever(auth.currentUser).thenReturn(user)
    whenever(firestore.collection("bookings")).thenReturn(collection)
    whenever(collection.document()).thenReturn(document)
    whenever(collection.whereEqualTo("listingId", "listing")).thenReturn(listingQuery)
    whenever(listingQuery.whereEqualTo("lenderUid", "lender")).thenReturn(lenderQuery)
    whenever(collection.whereEqualTo("renterUid", "renter")).thenReturn(renterQuery)
    whenever(collection.whereEqualTo("lenderUid", "renter")).thenReturn(allLenderQuery)
    whenever(collection.document("booking-id")).thenReturn(document)
    whenever(snapshot.metadata).thenReturn(mock<SnapshotMetadata>())
  }

  @Test
  fun requestBookingUsesAuthenticatedRenterUidAndStoresEpochDays() = runTest {
    whenever(document.set(any<Map<String, Any>>())).thenReturn(Tasks.forResult(null))

    repository.requestBooking(booking)

    verify(document)
        .set(
            eq(
                mapOf(
                    "listingId" to "listing",
                    "renterUid" to "renter",
                    "lenderUid" to "lender",
                    // Earliest first, as the rules check the first day against today.
                    "days" to
                        listOf(
                            LocalDate.of(2026, 12, 31).toEpochDay(),
                            LocalDate.of(2027, 1, 2).toEpochDay(),
                        ),
                    "status" to "REQUESTED",
                    // Cash by default, written so each booking says how it is paid (#557).
                    "paymentMethod" to "CASH",
                )
            )
        )
  }

  @Test
  fun requestBooking_ofAnItem_storesTheAgreedCompensation() = runTest {
    whenever(document.set(any<Map<String, Any>>())).thenReturn(Tasks.forResult(null))

    repository.requestBooking(booking.copy(agreedCompensation = 120.0))

    val stored = argumentCaptor<Map<String, Any>>()
    verify(document).set(stored.capture())
    // Kept on the booking, so a damage claim uses what the renter agreed to (#32). A service's
    // booking has none, and leaves the key out, as the test above shows.
    assertEquals(120.0, stored.firstValue["agreedCompensation"])
  }

  @Test
  fun getBookings_readsTheAgreedCompensation_wholeAmountsIncluded() = runTest {
    val stored = mock<DocumentSnapshot>()
    val lender = mock<FirebaseUser>()
    whenever(lender.uid).thenReturn("lender")
    whenever(auth.currentUser).thenReturn(lender)
    whenever(lenderQuery.get()).thenReturn(Tasks.forResult(snapshot))
    whenever(snapshot.documents).thenReturn(listOf(stored))
    whenever(stored.getString("listingId")).thenReturn(booking.listingId)
    whenever(stored.getString("renterUid")).thenReturn(booking.renterUid)
    whenever(stored.getString("lenderUid")).thenReturn(booking.lenderUid)
    whenever(stored.get("days")).thenReturn(booking.days.map { it.toEpochDay() })
    whenever(stored.getString("status")).thenReturn("REQUESTED")
    whenever(stored.id).thenReturn("booking-id")
    // Firestore returns a whole number such as 120 as a Long.
    whenever(stored.get("agreedCompensation")).thenReturn(120L)

    assertEquals(120.0, repository.getBookingsForListing("listing").single().agreedCompensation)
  }

  @Test
  fun requestBooking_inUsdc_storesTheMethodAndTheAgreedPrice() = runTest {
    whenever(document.set(any<Map<String, Any>>())).thenReturn(Tasks.forResult(null))

    repository.requestBooking(booking.copy(paymentMethod = PaymentMethod.USDC, agreedPrice = 12.5))

    val stored = argumentCaptor<Map<String, Any>>()
    verify(document).set(stored.capture())
    // The rules check the price against the listing; the escrow's mirror is never sent (#557).
    assertEquals("USDC", stored.firstValue["paymentMethod"])
    assertEquals(12.5, stored.firstValue["agreedPrice"])
    assertFalse(stored.firstValue.containsKey("payment"))
  }

  @Test
  fun requestBooking_ofAService_storesTheHoursPerDay_andAnItemNone() = runTest {
    whenever(document.set(any<Map<String, Any>>())).thenReturn(Tasks.forResult(null))

    repository.requestBooking(booking.copy(hoursPerDay = 3))
    repository.requestBooking(booking)

    val stored = argumentCaptor<Map<String, Any>>()
    verify(document, times(2)).set(stored.capture())
    // The rules check it is a service, from 1 to 12 (#692).
    assertEquals(3, stored.firstValue["hoursPerDay"])
    assertFalse(stored.secondValue.containsKey("hoursPerDay"))
  }

  @Test
  fun getBookings_readsTheHoursPerDay_andNoneBeforeTheyExisted() = runTest {
    // Whole numbers come back as Longs.
    assertEquals(3, readStoredBooking(mapOf("hoursPerDay" to 3L)).hoursPerDay)
    assertNull(readStoredBooking(emptyMap()).hoursPerDay)
  }

  /** A stored booking read as the lender, with [fields] added to the required ones. */
  private suspend fun readStoredBooking(fields: Map<String, Any?>): Booking {
    val stored = mock<DocumentSnapshot>()
    val lender = mock<FirebaseUser>()
    whenever(lender.uid).thenReturn("lender")
    whenever(auth.currentUser).thenReturn(lender)
    whenever(lenderQuery.get()).thenReturn(Tasks.forResult(snapshot))
    whenever(snapshot.documents).thenReturn(listOf(stored))
    whenever(stored.getString("listingId")).thenReturn(booking.listingId)
    whenever(stored.getString("renterUid")).thenReturn(booking.renterUid)
    whenever(stored.getString("lenderUid")).thenReturn(booking.lenderUid)
    whenever(stored.get("days")).thenReturn(booking.days.map { it.toEpochDay() })
    whenever(stored.getString("status")).thenReturn("CONFIRMED")
    whenever(stored.id).thenReturn("booking-id")
    fields.forEach { (key, value) ->
      whenever(stored.contains(key)).thenReturn(true)
      whenever(stored.get(key)).thenReturn(value)
      if (value is String) whenever(stored.getString(key)).thenReturn(value)
    }
    return repository.getBookingsForListing("listing").single()
  }

  @Test
  fun getBookings_withoutAPaymentMethod_isCash() = runTest {
    // Every booking made before #557.
    val read = readStoredBooking(emptyMap())

    assertEquals(PaymentMethod.CASH, read.paymentMethod)
    assertNull(read.agreedPrice)
    assertNull(read.payment)
  }

  @Test
  fun getBookings_readsTheEscrowMirror() = runTest {
    val read =
        readStoredBooking(
            mapOf(
                "paymentMethod" to "USDC",
                // Whole amounts come back as Longs.
                "agreedPrice" to 15L,
                "payment" to mapOf("state" to "FUNDED", "amount" to 45L, "txHash" to "0xabc"),
            )
        )

    assertEquals(PaymentMethod.USDC, read.paymentMethod)
    assertEquals(15.0, read.agreedPrice)
    assertEquals(EscrowPayment(EscrowState.FUNDED, 45.0, "0xabc"), read.payment)
  }

  @Test
  fun theEscrowAnswers_areQueuedAsOneFieldEach() = runTest {
    val renter = mock<FirebaseUser>()
    whenever(renter.uid).thenReturn("renter")
    whenever(auth.currentUser).thenReturn(renter)
    whenever(document.update(any<String>(), any())).thenReturn(Tasks.forResult(null))

    repository.requestRefund("booking-id")
    repository.confirmSatisfied("booking-id")

    // One field each, as the rules require (#560); neither moves money.
    verify(document).update("renterRefundRequested", true)
    verify(document).update("lenderSatisfied", true)
  }

  @Test
  fun theEscrowAnswers_rejectASignedOutUser_withoutWriting() = runTest {
    whenever(auth.currentUser).thenReturn(null)

    for (answer in
        listOf<suspend () -> Unit>(
            { repository.requestRefund("booking-id") },
            { repository.confirmSatisfied("booking-id") },
        )) {
      val failure = runCatching { answer() }.exceptionOrNull()
      assertEquals(
          FirebaseFirestoreException.Code.UNAUTHENTICATED,
          (failure as FirebaseFirestoreException).code,
      )
    }
    verify(document, never()).update(any<String>(), any())
  }

  @Test
  fun theEscrowAnswers_reportALaterRejectedWrite() = runTest {
    val renter = mock<FirebaseUser>()
    whenever(renter.uid).thenReturn("renter")
    whenever(auth.currentUser).thenReturn(renter)
    val refundWrite = TaskCompletionSource<Void>()
    val satisfiedWrite = TaskCompletionSource<Void>()
    whenever(document.update("renterRefundRequested", true)).thenReturn(refundWrite.task)
    whenever(document.update("lenderSatisfied", true)).thenReturn(satisfiedWrite.task)
    val reported = mutableListOf<Exception>()

    repository.requestRefund("booking-id") { reported += it }
    repository.confirmSatisfied("booking-id") { reported += it }
    // Queued offline, then refused by the rules once synced (the escrow was settled meanwhile).
    val refused =
        FirebaseFirestoreException("refused", FirebaseFirestoreException.Code.PERMISSION_DENIED)
    refundWrite.setException(refused)
    satisfiedWrite.setException(refused)

    assertEquals(listOf<Exception>(refused, refused), reported)
  }

  @Test
  fun getBookings_readsTheEscrowAnswers() = runTest {
    val read = readStoredBooking(mapOf("renterRefundRequested" to true, "lenderSatisfied" to true))

    assertTrue(read.renterRefundRequested)
    assertTrue(read.lenderSatisfied)
  }

  @Test
  fun getBookings_withAnUnreadableMirror_showsItUnpaidInsteadOfFailing() = runTest {
    val unknownState = mapOf("state" to "LOST", "amount" to 45.0, "txHash" to "0xabc")
    val noAmount = mapOf("state" to "FUNDED", "txHash" to "0xabc")

    for (payment in listOf(unknownState, noAmount, "FUNDED")) {
      assertNull(readStoredBooking(mapOf("paymentMethod" to "USDC", "payment" to payment)).payment)
    }
  }

  @Test
  fun getBookings_aFundedMirrorWithoutAHash_isStillPaid() = runTest {
    // syncEscrow stores txHash null when a refresh found the escrow funded (escrowSync.js).
    val noHash = mapOf("state" to "FUNDED", "amount" to 45L, "txHash" to null)

    val read = readStoredBooking(mapOf("paymentMethod" to "USDC", "payment" to noHash))

    assertEquals(EscrowPayment(EscrowState.FUNDED, 45.0, null), read.payment)
  }

  @Test
  fun requestBookingReturnsWhileServerConfirmationIsPending() = runTest {
    val pendingWrite = TaskCompletionSource<Void>()
    whenever(document.set(any<Map<String, Any>>())).thenReturn(pendingWrite.task)

    withTimeout(1_000) { repository.requestBooking(booking) }

    assertTrue(!pendingWrite.task.isComplete)
    verify(document).set(any<Map<String, Any>>())
  }

  @Test
  fun requestBookingReportsLaterWriteFailures() = runTest {
    val pendingWrite = TaskCompletionSource<Void>()
    whenever(document.set(any<Map<String, Any>>())).thenReturn(pendingWrite.task)
    var reportedFailure: Exception? = null
    val repository =
        FirebaseBookingRepository(firestore, auth, journal = journal) { reportedFailure = it }
    var reportedToCaller: Exception? = null

    repository.requestBooking(booking) { reportedToCaller = it }
    val failure = IllegalStateException("Write rejected")
    pendingWrite.setException(failure)

    assertSame(failure, reportedFailure)
    assertSame(failure, reportedToCaller)
  }

  @Test
  fun requestBookingRejectsNoDaysAndANonRequestedStatus() = runTest {
    val noDays = booking.copy(days = emptySet())
    val confirmed = booking.copy(status = BookingStatus.CONFIRMED)

    assertTrue(
        runCatching { repository.requestBooking(noDays) }.exceptionOrNull()
            is IllegalArgumentException
    )
    assertTrue(
        runCatching { repository.requestBooking(confirmed) }.exceptionOrNull()
            is IllegalArgumentException
    )
    verify(collection, never()).document()
  }

  @Test
  fun getBookingsQueriesLenderAndDecodesStoredFields() = runTest {
    val lender = mock<FirebaseUser>()
    whenever(lender.uid).thenReturn("lender")
    whenever(auth.currentUser).thenReturn(lender)
    whenever(lenderQuery.get()).thenReturn(Tasks.forResult(snapshot))
    whenever(snapshot.documents).thenReturn(listOf(stored))
    whenever(stored.getString("listingId")).thenReturn(booking.listingId)
    whenever(stored.getString("renterUid")).thenReturn(booking.renterUid)
    whenever(stored.getString("lenderUid")).thenReturn(booking.lenderUid)
    whenever(stored.get("days")).thenReturn(booking.days.map { it.toEpochDay() })
    whenever(stored.getString("status")).thenReturn("CANCELLED")
    whenever(stored.id).thenReturn("booking-id")

    assertEquals(
        listOf(booking.copy(id = "booking-id", status = BookingStatus.CANCELLED)),
        repository.getBookingsForListing("listing"),
    )
    verify(listingQuery).whereEqualTo("lenderUid", "lender")
  }

  @Test
  fun getBookingsDecodesConfirmationsAndRejectsInvalidValues() = runTest {
    val lender = mock<FirebaseUser>()
    whenever(lender.uid).thenReturn("lender")
    whenever(auth.currentUser).thenReturn(lender)
    whenever(lenderQuery.get()).thenReturn(Tasks.forResult(snapshot))
    whenever(snapshot.documents).thenReturn(listOf(stored))
    whenever(stored.getString("listingId")).thenReturn(booking.listingId)
    whenever(stored.getString("renterUid")).thenReturn(booking.renterUid)
    whenever(stored.getString("lenderUid")).thenReturn(booking.lenderUid)
    whenever(stored.get("days")).thenReturn(booking.days.map { it.toEpochDay() })
    whenever(stored.getString("status")).thenReturn("CONFIRMED")
    whenever(stored.id).thenReturn("booking-id")
    val fields =
        listOf(
            "lenderHandoverConfirmed",
            "renterHandoverConfirmed",
            "renterReturnConfirmed",
            "lenderReturnConfirmed",
        )
    fields.forEach {
      whenever(stored.contains(it)).thenReturn(true)
      whenever(stored.get(it)).thenReturn(true)
    }

    assertEquals(
        booking.copy(
            status = BookingStatus.CONFIRMED,
            id = "booking-id",
            handoverNotified = true,
            renterHandoverConfirmed = true,
            returnNotified = true,
            lenderReturnConfirmed = true,
        ),
        repository.getBookingsForListing("listing").single(),
    )
    whenever(stored.get("renterReturnConfirmed")).thenReturn("true")
    assertTrue(
        runCatching { repository.getBookingsForListing("listing") }.exceptionOrNull()
            is IllegalStateException
    )
  }

  @Test
  fun observeBookingsEmitsPendingAndAcknowledgedChangesAndRemovesListener() = runTest {
    val registration = mock<ListenerRegistration>()
    val metadata = mock<SnapshotMetadata>()
    val listener = argumentCaptor<EventListener<QuerySnapshot>>()
    whenever(renterQuery.addSnapshotListener(eq(MetadataChanges.INCLUDE), listener.capture()))
        .thenReturn(registration)
    whenever(snapshot.documents).thenReturn(listOf(stored))
    whenever(stored.id).thenReturn("booking-id")
    whenever(stored.metadata).thenReturn(metadata)
    whenever(stored.getString("listingId")).thenReturn(booking.listingId)
    whenever(stored.getString("renterUid")).thenReturn(booking.renterUid)
    whenever(stored.getString("lenderUid")).thenReturn(booking.lenderUid)
    whenever(stored.getString("status")).thenReturn("CONFIRMED")
    whenever(stored.get("days")).thenReturn(booking.days.map { it.toEpochDay() })
    val results = mutableListOf<ObservedBookings>()
    val job = launch { repository.observeBookingsForRenter().take(2).toList(results) }
    runCurrent()

    whenever(metadata.hasPendingWrites()).thenReturn(true)
    listener.firstValue.onEvent(snapshot, null)
    runCurrent()
    whenever(metadata.hasPendingWrites()).thenReturn(false)
    listener.firstValue.onEvent(snapshot, null)
    job.join()

    assertEquals(setOf("booking-id"), results[0].pendingIds)
    assertEquals(emptySet<String>(), results[1].pendingIds)
    assertEquals(BookingStatus.CONFIRMED, results[1].bookings.single().status)
    verify(registration).remove()
  }

  @Test
  fun observeListingBookingsUsesSignedInLenderAndRemovesListener() = runTest {
    val lender = mock<FirebaseUser>()
    whenever(lender.uid).thenReturn("lender")
    whenever(auth.currentUser).thenReturn(lender)
    val registration = mock<ListenerRegistration>()
    val listener = argumentCaptor<EventListener<QuerySnapshot>>()
    whenever(lenderQuery.addSnapshotListener(eq(MetadataChanges.INCLUDE), listener.capture()))
        .thenReturn(registration)
    whenever(snapshot.documents).thenReturn(emptyList())

    val result = async { repository.observeBookingsForListing("listing").first() }
    runCurrent()
    listener.firstValue.onEvent(snapshot, null)

    assertEquals(ObservedBookings(emptyList()), result.await())
    verify(listingQuery).whereEqualTo("lenderUid", "lender")
    verify(registration).remove()
  }

  @Test
  fun observeBookingsPropagatesListenerErrorsAndMalformedSnapshots() = runTest {
    val listenerError =
        FirebaseFirestoreException(
            "Permission denied",
            FirebaseFirestoreException.Code.PERMISSION_DENIED,
        )
    val malformed = mock<QuerySnapshot>()
    whenever(malformed.documents).thenReturn(listOf(stored))
    val events = listOf(null to listenerError, null to null, malformed to null)

    for ((value, error) in events) {
      val query = mock<Query>()
      val registration = mock<ListenerRegistration>()
      val listener = argumentCaptor<EventListener<QuerySnapshot>>()
      whenever(collection.whereEqualTo("renterUid", "renter")).thenReturn(query)
      whenever(query.addSnapshotListener(eq(MetadataChanges.INCLUDE), listener.capture()))
          .thenReturn(registration)
      val result = async {
        runCatching { repository.observeBookingsForRenter().first() }.exceptionOrNull()
      }
      runCurrent()
      listener.firstValue.onEvent(value, error)
      val failure = result.await()

      if (error != null) assertSame(error, failure)
      else assertTrue(failure is IllegalStateException)
      verify(registration).remove()
    }
  }

  @Test
  fun observeBookingsRejectsSignedOutUser() = runTest {
    whenever(auth.currentUser).thenReturn(null)

    val failure = runCatching { repository.observeBookingsForRenter().first() }.exceptionOrNull()
    assertTrue(failure is FirebaseFirestoreException)
    assertEquals(
        FirebaseFirestoreException.Code.UNAUTHENTICATED,
        (failure as FirebaseFirestoreException).code,
    )
    verify(collection, never()).whereEqualTo("renterUid", "renter")
  }

  @Test
  fun restoredAttemptWaitsForServerAndReconcilesPendingAndAcknowledgedWrites() = runTest {
    val attempt =
        ConfirmationAttempt("renter", "booking-id", ConfirmationAction.CONFIRM_HANDOVER, "token")
    journal.put(attempt)
    journal.finish(attempt.token)
    val documentMetadata = mock<SnapshotMetadata>()
    val queryMetadata = mock<SnapshotMetadata>()
    val listener = argumentCaptor<EventListener<QuerySnapshot>>()
    whenever(renterQuery.addSnapshotListener(eq(MetadataChanges.INCLUDE), listener.capture()))
        .thenReturn(mock<ListenerRegistration>())
    whenever(snapshot.metadata).thenReturn(queryMetadata)
    whenever(snapshot.documents).thenReturn(listOf(stored))
    whenever(stored.id).thenReturn("booking-id")
    whenever(stored.metadata).thenReturn(documentMetadata)
    whenever(stored.getString("listingId")).thenReturn(booking.listingId)
    whenever(stored.getString("renterUid")).thenReturn(booking.renterUid)
    whenever(stored.getString("lenderUid")).thenReturn(booking.lenderUid)
    whenever(stored.getString("status")).thenReturn("CONFIRMED")
    whenever(stored.get("days")).thenReturn(booking.days.map { it.toEpochDay() })

    suspend fun nextSnapshot(): ObservedBookings {
      val result = async { repository.observeBookingsForRenter().first() }
      runCurrent()
      listener.lastValue.onEvent(snapshot, null)
      return result.await()
    }

    whenever(queryMetadata.isFromCache).thenReturn(true)
    val cached = nextSnapshot()
    assertEquals(setOf("booking-id"), cached.checkingConfirmationIds)
    assertTrue(cached.confirmationFailures.isEmpty())

    whenever(queryMetadata.isFromCache).thenReturn(false)
    whenever(documentMetadata.hasPendingWrites()).thenReturn(true)
    val pending = nextSnapshot()
    assertEquals(setOf("booking-id"), pending.pendingIds)
    assertEquals(listOf(attempt), journal.attempts.value)

    whenever(documentMetadata.hasPendingWrites()).thenReturn(false)
    whenever(stored.contains("renterHandoverConfirmed")).thenReturn(true)
    whenever(stored.get("renterHandoverConfirmed")).thenReturn(true)
    val acknowledged = nextSnapshot()
    assertTrue(acknowledged.confirmationFailures.isEmpty())
    assertTrue(acknowledged.checkingConfirmationIds.isEmpty())
    assertTrue(journal.attempts.value.isEmpty())
  }

  @Test
  fun restoredAttemptWithoutPendingWriteOrServerConfirmationIsReported() = runTest {
    val attempt =
        ConfirmationAttempt("renter", "booking-id", ConfirmationAction.CONFIRM_HANDOVER, "token")
    val other = attempt.copy(uid = "other", token = "other-token")
    journal.put(attempt)
    journal.finish(attempt.token)
    journal.put(other)
    journal.finish(other.token)
    val listener = argumentCaptor<EventListener<QuerySnapshot>>()
    whenever(renterQuery.addSnapshotListener(eq(MetadataChanges.INCLUDE), listener.capture()))
        .thenReturn(mock<ListenerRegistration>())
    whenever(snapshot.documents).thenReturn(listOf(stored))
    whenever(stored.id).thenReturn("booking-id")
    whenever(stored.metadata).thenReturn(mock<SnapshotMetadata>())
    whenever(stored.getString("listingId")).thenReturn(booking.listingId)
    whenever(stored.getString("renterUid")).thenReturn(booking.renterUid)
    whenever(stored.getString("lenderUid")).thenReturn(booking.lenderUid)
    whenever(stored.getString("status")).thenReturn("CONFIRMED")
    whenever(stored.get("days")).thenReturn(booking.days.map { it.toEpochDay() })

    val result = async { repository.observeBookingsForRenter().first() }
    runCurrent()
    listener.firstValue.onEvent(snapshot, null)

    assertEquals(
        RecoveredConfirmationFailure(
            ConfirmationAction.CONFIRM_HANDOVER,
            AppError.CONFIRMATION_NOT_SAVED,
        ),
        result.await().confirmationFailures["booking-id"],
    )
    assertEquals(other, journal.attempts.value.first { it.uid == "other" })
    repository.dismissConfirmationFailure("booking-id")
    assertEquals(listOf(other), journal.attempts.value)
  }

  @Test
  fun failureIsStoredBeforeCallbackCanDismissIt() = runTest {
    val entered = CompletableDeferred<Unit>()
    val release = CompletableDeferred<Unit>()
    val gated =
        object : ConfirmationJournal by journal {
          override suspend fun fail(token: String, error: AppError) {
            entered.complete(Unit)
            release.await()
            journal.fail(token, error)
          }
        }
    val write = TaskCompletionSource<Void>()
    whenever(document.update(any<String>(), eq(true))).thenReturn(write.task)
    val failure =
        FirebaseFirestoreException("refused", FirebaseFirestoreException.Code.PERMISSION_DENIED)
    val callback = CompletableDeferred<Exception>()
    val repository = FirebaseBookingRepository(firestore, auth, journal = gated) {}
    repository.confirmHandover("booking-id") { callback.complete(it) }
    write.setException(failure)

    withContext(Dispatchers.IO) { withTimeout(5_000) { entered.await() } }
    assertFalse(callback.isCompleted)
    release.complete(Unit)
    assertSame(failure, withContext(Dispatchers.IO) { withTimeout(5_000) { callback.await() } })
    assertEquals(AppError.PERMISSION_DENIED, journal.attempts.value.single().error)
    repository.dismissConfirmationFailure("booking-id")
    assertTrue(journal.attempts.value.isEmpty())
  }

  @Test
  fun persistedFailureIsNotObservedBeforeCallbackAndCannotReappearAfterDismissal() = runTest {
    val persisted = CompletableDeferred<Unit>()
    val release = CompletableDeferred<Unit>()
    val gated =
        object : ConfirmationJournal by journal {
          override suspend fun fail(token: String, error: AppError) {
            journal.fail(token, error)
            persisted.complete(Unit)
            release.await()
          }
        }
    val write = TaskCompletionSource<Void>()
    whenever(document.update(any<String>(), eq(true))).thenReturn(write.task)
    val listener = argumentCaptor<EventListener<QuerySnapshot>>()
    whenever(renterQuery.addSnapshotListener(eq(MetadataChanges.INCLUDE), listener.capture()))
        .thenReturn(mock<ListenerRegistration>())
    whenever(snapshot.documents).thenReturn(listOf(stored))
    whenever(stored.id).thenReturn("booking-id")
    whenever(stored.metadata).thenReturn(mock<SnapshotMetadata>())
    whenever(stored.getString("listingId")).thenReturn(booking.listingId)
    whenever(stored.getString("renterUid")).thenReturn(booking.renterUid)
    whenever(stored.getString("lenderUid")).thenReturn(booking.lenderUid)
    whenever(stored.getString("status")).thenReturn("CONFIRMED")
    whenever(stored.get("days")).thenReturn(booking.days.map { it.toEpochDay() })
    val callback = CompletableDeferred<Exception>()
    val repository = FirebaseBookingRepository(firestore, auth, journal = gated) {}
    repository.confirmHandover("booking-id") { callback.complete(it) }
    val updates = mutableListOf<ObservedBookings>()
    val observation = launch { repository.observeBookingsForRenter().collect { updates += it } }
    runCurrent()
    listener.firstValue.onEvent(snapshot, null)
    runCurrent()
    assertTrue(updates.isNotEmpty())

    val failure =
        FirebaseFirestoreException("refused", FirebaseFirestoreException.Code.PERMISSION_DENIED)
    write.setException(failure)
    withContext(Dispatchers.IO) { withTimeout(5_000) { persisted.await() } }
    runCurrent()
    assertFalse(callback.isCompleted)
    assertTrue(updates.all { it.confirmationFailures.isEmpty() })
    assertEquals(setOf("booking-id"), updates.last().checkingConfirmationIds)
    release.complete(Unit)
    withContext(Dispatchers.IO) { withTimeout(5_000) { callback.await() } }
    repository.dismissConfirmationFailure("booking-id")
    runCurrent()
    assertTrue(journal.attempts.value.isEmpty())
    assertTrue(updates.last().confirmationFailures.isEmpty())
    observation.cancel()
  }

  @Test
  fun synchronousConfirmationWriteFailureIsPersistedFinishedAndRethrown() = runTest {
    val failure =
        IllegalStateException(
            "Could not queue confirmation",
            AppException(AppError.PERMISSION_DENIED),
        )
    whenever(document.update("renterHandoverConfirmed", true)).thenThrow(failure)
    val finished = mutableListOf<String>()
    val recordingJournal =
        object : ConfirmationJournal by journal {
          override fun finish(token: String) {
            finished += token
            journal.finish(token)
          }
        }
    val repository = FirebaseBookingRepository(firestore, auth, journal = recordingJournal)
    var callbackCalled = false

    val thrown =
        try {
          repository.confirmHandover("booking-id") { callbackCalled = true }
          null
        } catch (exception: Exception) {
          exception
        }

    val attempt = journal.attempts.value.single()
    assertSame(failure, thrown)
    assertEquals("booking-id", attempt.bookingId)
    assertEquals(ConfirmationAction.CONFIRM_HANDOVER, attempt.action)
    assertEquals(AppError.PERMISSION_DENIED, attempt.error)
    assertEquals(listOf(attempt.token), finished)
    assertTrue(journal.activeTokens.value.isEmpty())
    assertFalse(callbackCalled)
  }

  @Test
  fun confirmationOperationsQueueTheirOwnFieldsAndReportWriteFailures() = runTest {
    val pending = TaskCompletionSource<Void>()
    whenever(document.update(any<String>(), eq(true))).thenReturn(pending.task)
    var logged: Exception? = null
    val reported = CompletableDeferred<Exception>()
    val repository = FirebaseBookingRepository(firestore, auth, journal = journal) { logged = it }

    withTimeout(1_000) {
      repository.notifyHandover("booking-id") { reported.complete(it) }
      repository.confirmHandover("booking-id")
      repository.notifyReturn("booking-id")
      repository.confirmReturn("booking-id")
    }
    verify(document).update("lenderHandoverConfirmed", true)
    verify(document).update("renterHandoverConfirmed", true)
    verify(document).update("renterReturnConfirmed", true)
    verify(document).update("lenderReturnConfirmed", true)
    assertFalse(pending.task.isComplete)
    val failure =
        FirebaseFirestoreException(
            "Write rejected",
            FirebaseFirestoreException.Code.PERMISSION_DENIED,
        )
    pending.setException(failure)
    assertSame(failure, logged)
    assertSame(failure, withContext(Dispatchers.IO) { withTimeout(5_000) { reported.await() } })
  }

  // ---- Damage reports (#32) ----

  /** An item brought back to "lender", the signed-in user, waiting for the return to be closed. */
  private fun returnedToLender(): Booking {
    val lender = mock<FirebaseUser>()
    whenever(lender.uid).thenReturn("lender")
    whenever(auth.currentUser).thenReturn(lender)
    return booking.copy(
        id = "booking-id",
        status = BookingStatus.CONFIRMED,
        handoverNotified = true,
        renterHandoverConfirmed = true,
        returnNotified = true,
        agreedCompensation = 120.0,
    )
  }

  @Test
  fun reportDamage_writesTheClaimAndClosesTheReturnTogether() = runTest {
    val pending = TaskCompletionSource<Void>()
    whenever(document.update(any<Map<String, Any>>())).thenReturn(pending.task)

    withTimeout(1_000) { repository.reportDamage(returnedToLender(), "  Scratched case \n") }

    val written = argumentCaptor<Map<String, Any>>()
    verify(document).update(written.capture())
    assertEquals(
        mapOf(
            "damageClaim" to
                mapOf(
                    "amount" to 120.0,
                    "note" to "Scratched case",
                    "reportedAt" to FieldValue.serverTimestamp(),
                ),
            "lenderReturnConfirmed" to true,
        ),
        written.firstValue,
    )
    // Queued like the other confirmations, so offline it is kept and retried.
    assertEquals(
        ConfirmationAction.REPORT_DAMAGE,
        journal.attempts.value.single().action,
    )
    assertFalse(pending.task.isComplete)
  }

  @Test
  fun reportDamage_refusesAnEmptyNote_andABookingThatCantBeClaimed() = runTest {
    val returned = returnedToLender()

    assertTrue(
        runCatching { repository.reportDamage(returned, "   ") }.exceptionOrNull()
            is IllegalArgumentException
    )
    assertTrue(
        runCatching { repository.reportDamage(returned.copy(agreedCompensation = null), "Dent") }
            .exceptionOrNull() is IllegalArgumentException
    )
    assertTrue(
        runCatching { repository.reportDamage(returned.copy(returnNotified = false), "Dent") }
            .exceptionOrNull() is IllegalArgumentException
    )
    verify(document, never()).update(any<Map<String, Any>>())
  }

  @Test
  fun getBookings_readsTheDamageClaim_withItsServerTime() = runTest {
    val stored = mock<DocumentSnapshot>()
    val lender = mock<FirebaseUser>()
    whenever(lender.uid).thenReturn("lender")
    whenever(auth.currentUser).thenReturn(lender)
    whenever(lenderQuery.get()).thenReturn(Tasks.forResult(snapshot))
    whenever(snapshot.documents).thenReturn(listOf(stored))
    whenever(stored.getString("listingId")).thenReturn(booking.listingId)
    whenever(stored.getString("renterUid")).thenReturn(booking.renterUid)
    whenever(stored.getString("lenderUid")).thenReturn(booking.lenderUid)
    whenever(stored.get("days")).thenReturn(booking.days.map { it.toEpochDay() })
    whenever(stored.getString("status")).thenReturn("CONFIRMED")
    whenever(stored.id).thenReturn("booking-id")
    val reportedAt = Instant.parse("2026-12-01T10:00:00Z")
    whenever(stored.get("damageClaim"))
        .thenReturn(
            mapOf(
                "amount" to 120L,
                "note" to "Scratched case",
                "reportedAt" to Timestamp(Date.from(reportedAt)),
            )
        )

    assertEquals(
        DamageClaim(120.0, "Scratched case", reportedAt),
        repository.getBookingsForListing("listing").single().damageClaim,
    )
    // Only on this device so far: the server hasn't set the time yet.
    whenever(stored.get("damageClaim"))
        .thenReturn(mapOf("amount" to 120.0, "note" to "Dent", "reportedAt" to null))
    assertEquals(
        DamageClaim(120.0, "Dent", null),
        repository.getBookingsForListing("listing").single().damageClaim,
    )
  }

  @Test
  fun getBookings_rejectsAMalformedDamageClaim() = runTest {
    val stored = mock<DocumentSnapshot>()
    val lender = mock<FirebaseUser>()
    whenever(lender.uid).thenReturn("lender")
    whenever(auth.currentUser).thenReturn(lender)
    whenever(lenderQuery.get()).thenReturn(Tasks.forResult(snapshot))
    whenever(snapshot.documents).thenReturn(listOf(stored))
    whenever(stored.getString("listingId")).thenReturn(booking.listingId)
    whenever(stored.getString("renterUid")).thenReturn(booking.renterUid)
    whenever(stored.getString("lenderUid")).thenReturn(booking.lenderUid)
    whenever(stored.get("days")).thenReturn(booking.days.map { it.toEpochDay() })
    whenever(stored.getString("status")).thenReturn("CONFIRMED")
    whenever(stored.id).thenReturn("booking-id")

    // Like the other fields: a claim that isn't what the app writes is an error, not a guess.
    for (claim in listOf(mapOf("note" to "Dent"), mapOf("amount" to 120.0))) {
      whenever(stored.get("damageClaim")).thenReturn(claim)
      assertTrue(
          runCatching { repository.getBookingsForListing("listing") }.exceptionOrNull()
              is IllegalStateException
      )
    }
  }

  @Test
  fun reportDamage_thatTheServerRefuses_isKeptAsAFailure_withTheDefaultCallback() = runTest {
    val refused = TaskCompletionSource<Void>()
    whenever(document.update(any<Map<String, Any>>())).thenReturn(refused.task)

    // No callback passed: the default one must still let the failure be recorded.
    withTimeout(1_000) { repository.reportDamage(returnedToLender(), "Scratched case") }
    refused.setException(
        FirebaseFirestoreException("Refused", FirebaseFirestoreException.Code.PERMISSION_DENIED)
    )

    withContext(Dispatchers.IO) {
      withTimeout(5_000) { while (journal.attempts.value.singleOrNull()?.error == null) delay(10) }
    }
    assertEquals(AppError.PERMISSION_DENIED, journal.attempts.value.single().error)
    // Kept trimmed with the failure, so the report can be sent again after a restart.
    assertEquals("Scratched case", journal.attempts.value.single().note)
  }

  @Test
  fun confirmationRejectsSignedOutUser() = runTest {
    whenever(auth.currentUser).thenReturn(null)

    val failure = runCatching { repository.notifyHandover("booking-id") }.exceptionOrNull()
    assertTrue(failure is FirebaseFirestoreException)
    assertEquals(
        FirebaseFirestoreException.Code.UNAUTHENTICATED,
        (failure as FirebaseFirestoreException).code,
    )
    verify(document, never()).update(any<String>(), any())
  }

  @Test
  fun getBookingsPropagatesMalformedBookingDocuments() = runTest {
    val lender = mock<FirebaseUser>()
    whenever(lender.uid).thenReturn("lender")
    whenever(auth.currentUser).thenReturn(lender)
    whenever(lenderQuery.get()).thenReturn(Tasks.forResult(snapshot))
    whenever(snapshot.documents).thenReturn(listOf(stored))
    assertTrue(
        runCatching { repository.getBookingsForListing("listing") }.exceptionOrNull()
            is IllegalStateException
    )
  }

  @Test
  fun getBookingsRejectsABookingWithoutDaysOrWithAnInvalidDay() = runTest {
    val lender = mock<FirebaseUser>()
    whenever(lender.uid).thenReturn("lender")
    whenever(auth.currentUser).thenReturn(lender)
    whenever(lenderQuery.get()).thenReturn(Tasks.forResult(snapshot))
    whenever(snapshot.documents).thenReturn(listOf(stored))
    whenever(stored.getString("listingId")).thenReturn(booking.listingId)
    whenever(stored.getString("renterUid")).thenReturn(booking.renterUid)
    whenever(stored.getString("lenderUid")).thenReturn(booking.lenderUid)
    whenever(stored.getString("status")).thenReturn("REQUESTED")

    // A booking written with the first and last day of earlier versions has no days.
    whenever(stored.get("days")).thenReturn(null)
    assertTrue(
        runCatching { repository.getBookingsForListing("listing") }.exceptionOrNull()
            is IllegalStateException
    )
    whenever(stored.get("days")).thenReturn(emptyList<Long>())
    assertTrue(
        runCatching { repository.getBookingsForListing("listing") }.exceptionOrNull()
            is IllegalStateException
    )
    whenever(stored.get("days")).thenReturn(listOf("20000"))
    assertTrue(
        runCatching { repository.getBookingsForListing("listing") }.exceptionOrNull()
            is IllegalStateException
    )
    // Out of LocalDate's range: ofEpochDay throws DateTimeException, rethrown as above.
    whenever(stored.get("days")).thenReturn(listOf(Long.MAX_VALUE))
    assertTrue(
        runCatching { repository.getBookingsForListing("listing") }.exceptionOrNull()
            is IllegalStateException
    )
  }

  @Test
  fun getBookingsRejectsSignedOutUser() = runTest {
    whenever(auth.currentUser).thenReturn(null)
    val error = runCatching { repository.getBookingsForListing("listing") }.exceptionOrNull()
    assertTrue(error is FirebaseFirestoreException)
    assertEquals(
        FirebaseFirestoreException.Code.UNAUTHENTICATED,
        (error as FirebaseFirestoreException).code,
    )
  }

  @Test
  fun getBookingsForRenterQueriesAuthenticatedRenterAndDecodesBookings() = runTest {
    whenever(renterQuery.get()).thenReturn(Tasks.forResult(snapshot))
    whenever(snapshot.documents).thenReturn(listOf(stored))
    whenever(stored.getString("listingId")).thenReturn(booking.listingId)
    whenever(stored.getString("renterUid")).thenReturn("renter")
    whenever(stored.getString("lenderUid")).thenReturn(booking.lenderUid)
    whenever(stored.get("days")).thenReturn(booking.days.map { it.toEpochDay() })
    whenever(stored.getString("status")).thenReturn("REQUESTED")
    whenever(stored.id).thenReturn("booking-id")

    assertEquals(
        listOf(booking.copy(renterUid = "renter", id = "booking-id")),
        repository.getBookingsForRenter(),
    )
    verify(collection).whereEqualTo("renterUid", "renter")
  }

  @Test
  fun getRenterBookingsForListing_queriesTheSignedInRentersBookingsOnThatListing() = runTest {
    val onListing = mock<Query>()
    whenever(renterQuery.whereEqualTo("listingId", "listing")).thenReturn(onListing)
    whenever(onListing.get()).thenReturn(Tasks.forResult(snapshot))
    whenever(snapshot.documents).thenReturn(listOf(stored))
    whenever(stored.id).thenReturn("b1")
    whenever(stored.getString("listingId")).thenReturn("listing")
    whenever(stored.getString("renterUid")).thenReturn("renter")
    whenever(stored.getString("lenderUid")).thenReturn("lender")
    whenever(stored.get("days")).thenReturn(listOf(LocalDate.of(2026, 12, 31).toEpochDay()))
    whenever(stored.getString("status")).thenReturn("REQUESTED")

    val bookings = repository.getRenterBookingsForListing("listing")

    assertEquals(listOf("b1"), bookings.map { it.id })
    assertEquals(setOf(LocalDate.of(2026, 12, 31)), bookings.single().days)
  }

  @Test
  fun getBookingsForLenderQueriesTheSignedInLenderAndDecodesBookings() = runTest {
    whenever(allLenderQuery.get()).thenReturn(Tasks.forResult(snapshot))
    whenever(snapshot.documents).thenReturn(listOf(stored))
    whenever(stored.getString("listingId")).thenReturn(booking.listingId)
    whenever(stored.getString("renterUid")).thenReturn(booking.renterUid)
    whenever(stored.getString("lenderUid")).thenReturn("renter")
    whenever(stored.get("days")).thenReturn(booking.days.map { it.toEpochDay() })
    whenever(stored.getString("status")).thenReturn("CANCELLED")
    whenever(stored.id).thenReturn("booking-id")

    assertEquals(
        listOf(
            booking.copy(lenderUid = "renter", status = BookingStatus.CANCELLED, id = "booking-id")
        ),
        repository.getBookingsForLender(),
    )
    verify(collection).whereEqualTo("lenderUid", "renter")
  }

  @Test
  fun getBookingsForLenderRejectsSignedOutUser() = runTest {
    whenever(auth.currentUser).thenReturn(null)

    val error = runCatching { repository.getBookingsForLender() }.exceptionOrNull()

    assertTrue(error is FirebaseFirestoreException)
    assertEquals(
        FirebaseFirestoreException.Code.UNAUTHENTICATED,
        (error as FirebaseFirestoreException).code,
    )
  }

  @Test
  fun getBookingsForRenterRejectsSignedOutUser() = runTest {
    whenever(auth.currentUser).thenReturn(null)

    val error = runCatching { repository.getBookingsForRenter() }.exceptionOrNull()

    assertTrue(error is FirebaseFirestoreException)
    assertEquals(
        FirebaseFirestoreException.Code.UNAUTHENTICATED,
        (error as FirebaseFirestoreException).code,
    )
  }

  /** A waiting request, stored as "booking-id": cancelling it gives no day back. */
  private val waiting = booking.copy(id = "booking-id")

  @Test
  fun cancelBookingOfAConfirmedBooking_givesItsDaysBackToTheListing_inTheSameQueuedWrite() =
      runTest {
        val batch = mock<WriteBatch>()
        whenever(firestore.batch()).thenReturn(batch)
        whenever(batch.update(any<DocumentReference>(), any<String>(), any())).thenReturn(batch)
        whenever(batch.update(any<DocumentReference>(), any<Map<String, Any>>())).thenReturn(batch)
        val pendingWrite = TaskCompletionSource<Void>()
        whenever(batch.commit()).thenReturn(pendingWrite.task)
        val listings = mock<CollectionReference>()
        val listing = mock<DocumentReference>()
        whenever(firestore.collection("listings")).thenReturn(listings)
        whenever(listings.document("listing")).thenReturn(listing)
        var reported: Exception? = null

        withTimeout(1_000) {
          repository.cancelBooking(waiting.copy(status = BookingStatus.CONFIRMED)) { reported = it }
        }

        verify(batch).update(document, "status", "CANCELLED")
        val moved = argumentCaptor<Map<String, Any>>()
        verify(batch).update(eq(listing), moved.capture())
        assertEquals("booking-id", moved.firstValue["bookingId"])
        val days =
            listOf(LocalDate.of(2026, 12, 31).toEpochDay(), LocalDate.of(2027, 1, 2).toEpochDay())
        assertEquals(days, fieldValueElements(moved.firstValue.getValue("availableDates")).sorted())
        assertEquals(days, fieldValueElements(moved.firstValue.getValue("bookedDates")).sorted())
        // Queued, not awaited: it also works offline. A later refusal still reaches the caller.
        assertTrue(!pendingWrite.task.isComplete)
        val refused = IllegalStateException("refused")
        pendingWrite.setException(refused)
        assertSame(refused, reported)
      }

  @Test
  fun cancelBookingOfAConfirmedBooking_onADeletedListing_cancelsItWithoutGivingDaysBack() =
      runTest {
        // The listing is gone, so its update fails the whole batch.
        cancelConfirmedRefusedWith(FirebaseFirestoreException.Code.NOT_FOUND)
      }

  @Test
  fun cancelBookingOfAConfirmedBooking_refusedByTheRules_triesTheStatusAlone() = runTest {
    // For example a listing recreated under the same id by someone else, or a booking the other
    // party cancelled first: the rules then let the status alone change.
    cancelConfirmedRefusedWith(FirebaseFirestoreException.Code.PERMISSION_DENIED)
  }

  /**
   * Cancels a confirmed booking whose batch the server refuses with [code], and checks that the
   * status alone is then queued, and that only its own refusal reaches the caller.
   */
  private suspend fun cancelConfirmedRefusedWith(code: FirebaseFirestoreException.Code) {
    val batch = mock<WriteBatch>()
    whenever(firestore.batch()).thenReturn(batch)
    whenever(batch.update(any<DocumentReference>(), any<String>(), any())).thenReturn(batch)
    whenever(batch.update(any<DocumentReference>(), any<Map<String, Any>>())).thenReturn(batch)
    val batchWrite = TaskCompletionSource<Void>()
    whenever(batch.commit()).thenReturn(batchWrite.task)
    val statusWrite = TaskCompletionSource<Void>()
    whenever(document.update("status", "CANCELLED")).thenReturn(statusWrite.task)
    val listings = mock<CollectionReference>()
    whenever(firestore.collection("listings")).thenReturn(listings)
    whenever(listings.document("listing")).thenReturn(mock<DocumentReference>())
    var reported: Exception? = null

    repository.cancelBooking(waiting.copy(status = BookingStatus.CONFIRMED)) { reported = it }
    verify(document, never()).update("status", "CANCELLED")
    batchWrite.setException(FirebaseFirestoreException("refused", code))

    verify(document).update("status", "CANCELLED")
    assertNull(reported)
    val refused = IllegalStateException("refused")
    statusWrite.setException(refused)
    assertSame(refused, reported)
  }

  /** The epoch days an arrayUnion or arrayRemove holds; the SDK keeps them package-private. */
  private fun fieldValueElements(value: Any): List<Long> =
      value.javaClass
          .getDeclaredMethod("getElements")
          .apply { isAccessible = true }
          .invoke(value)
          .let { it as List<*> }
          .map { it as Long }

  @Test
  fun cancelBookingQueuesOfflineWriteWithoutWaitingForServer() = runTest {
    val pendingWrite = TaskCompletionSource<Void>()
    whenever(document.update("status", "CANCELLED")).thenReturn(pendingWrite.task)

    withTimeout(1_000) { repository.cancelBooking(waiting) }

    assertTrue(!pendingWrite.task.isComplete)
    verify(document).update("status", "CANCELLED")
  }

  @Test
  fun cancelBookingReportsLaterRejectedWrite() = runTest {
    val pendingWrite = TaskCompletionSource<Void>()
    whenever(document.update("status", "CANCELLED")).thenReturn(pendingWrite.task)
    var reportedFailure: Exception? = null
    val repository =
        FirebaseBookingRepository(firestore, auth, journal = journal) { reportedFailure = it }
    var reportedToCaller: Exception? = null

    repository.cancelBooking(waiting, onWriteFailure = { reportedToCaller = it })
    val failure = IllegalStateException("Write rejected")
    pendingWrite.setException(failure)

    assertSame(failure, reportedFailure)
    assertSame(failure, reportedToCaller)
  }

  @Test
  fun cancelBookingLogsRejectedWriteWhenCallerPassesNoCallback() = runTest {
    val pendingWrite = TaskCompletionSource<Void>()
    whenever(document.update("status", "CANCELLED")).thenReturn(pendingWrite.task)
    var logged: Exception? = null
    val repository = FirebaseBookingRepository(firestore, auth, journal = journal) { logged = it }

    repository.cancelBooking(waiting)
    val failure = IllegalStateException("Write rejected")
    pendingWrite.setException(failure)

    assertSame(failure, logged)
  }

  @Test
  fun cancelBookingRejectsSignedOutUser() = runTest {
    whenever(auth.currentUser).thenReturn(null)

    val error = runCatching { repository.cancelBooking(waiting) }.exceptionOrNull()

    assertTrue(error is FirebaseFirestoreException)
    assertEquals(
        FirebaseFirestoreException.Code.UNAUTHENTICATED,
        (error as FirebaseFirestoreException).code,
    )
    verify(document, never()).update(any<String>(), any())
  }

  /** A stored booking of the lender on "listing", as the query returns it. */
  private fun storedBooking(id: String, days: List<Int>, status: BookingStatus): DocumentSnapshot {
    val document = mock<DocumentSnapshot>()
    whenever(document.id).thenReturn(id)
    whenever(document.getString("listingId")).thenReturn("listing")
    whenever(document.getString("renterUid")).thenReturn("renter-$id")
    whenever(document.getString("lenderUid")).thenReturn("lender")
    whenever(document.get("days")).thenReturn(days.map { LocalDate.of(2026, 12, it).toEpochDay() })
    whenever(document.getString("status")).thenReturn(status.name)
    whenever(document.exists()).thenReturn(true)
    return document
  }

  /**
   * The signed-in lender, their bookings on "listing", and a transaction that runs at once. Read in
   * the transaction, each booking is as the query returned it unless [readAgain] says otherwise.
   */
  private fun givenLenderWith(
      vararg documents: DocumentSnapshot,
      readAgain: Map<String, DocumentSnapshot> = emptyMap(),
  ): Transaction {
    val lender = mock<FirebaseUser>()
    whenever(lender.uid).thenReturn("lender")
    whenever(auth.currentUser).thenReturn(lender)
    whenever(lenderQuery.get()).thenReturn(Tasks.forResult(snapshot))
    whenever(snapshot.documents).thenReturn(documents.toList())
    val transaction = mock<Transaction>()
    documents.forEach { stored ->
      // Read before stubbing: Mockito refuses a call to a mock while another stubbing is open.
      val id = stored.id
      val readInTransaction = readAgain[id] ?: stored
      val reference = mock<DocumentReference>()
      whenever(collection.document(id)).thenReturn(reference)
      whenever(transaction.get(reference)).thenReturn(readInTransaction)
    }
    whenever(firestore.runTransaction(any<Transaction.Function<Any?>>())).thenAnswer {
      Tasks.forResult(it.getArgument<Transaction.Function<Any?>>(0).apply(transaction))
    }
    return transaction
  }

  /** The reference [givenLenderWith] gave the booking [id]. */
  private fun bookingDocument(id: String): DocumentReference = collection.document(id)

  @Test
  fun acceptBookingConfirmsIt_takesItsDaysOff_andDeclinesTheRequestsSharingADay() = runTest {
    val transaction =
        givenLenderWith(
            storedBooking("accepted", listOf(1, 2), BookingStatus.REQUESTED),
            storedBooking("overlapping", listOf(2, 3), BookingStatus.REQUESTED),
            storedBooking("elsewhere", listOf(5), BookingStatus.REQUESTED),
            storedBooking("answered", listOf(1), BookingStatus.CANCELLED),
        )
    val listings = mock<CollectionReference>()
    val listing = mock<DocumentReference>()
    whenever(firestore.collection("listings")).thenReturn(listings)
    whenever(listings.document("listing")).thenReturn(listing)
    val accepted =
        Booking(
            listingId = "listing",
            renterUid = "renter-accepted",
            lenderUid = "lender",
            days = setOf(LocalDate.of(2026, 12, 2), LocalDate.of(2026, 12, 1)),
            id = "accepted",
        )

    repository.acceptBooking(accepted)

    val moved = argumentCaptor<Map<String, Any>>()
    inOrder(transaction) {
      // Every read before the first write, as a transaction requires.
      verify(transaction).get(bookingDocument("overlapping"))
      verify(transaction).update(bookingDocument("accepted"), "status", "CONFIRMED")
      verify(transaction).update(bookingDocument("overlapping"), "status", "DECLINED")
      verify(transaction).update(eq(listing), moved.capture())
    }
    // The days move from the offered ones to the booked ones, and the listing names the booking.
    // FieldValue has no equals: its elements are read instead, the stored epoch days.
    val days =
        listOf(LocalDate.of(2026, 12, 1).toEpochDay(), LocalDate.of(2026, 12, 2).toEpochDay())
    assertEquals(days, fieldValueElements(moved.firstValue.getValue("availableDates")).sorted())
    assertEquals(days, fieldValueElements(moved.firstValue.getValue("bookedDates")).sorted())
    assertEquals("accepted", moved.firstValue["bookingId"])
    verify(transaction, never()).update(eq(bookingDocument("elsewhere")), any<String>(), any())
    verify(transaction, never()).update(eq(bookingDocument("answered")), any<String>(), any())
  }

  @Test
  fun acceptBookingLeavesARequestCancelledSinceItWasRead() = runTest {
    // The query still saw "overlapping" waiting; its renter cancelled it before the transaction.
    val transaction =
        givenLenderWith(
            storedBooking("accepted", listOf(1, 2), BookingStatus.REQUESTED),
            storedBooking("overlapping", listOf(2, 3), BookingStatus.REQUESTED),
            readAgain =
                mapOf(
                    "overlapping" to
                        storedBooking("overlapping", listOf(2, 3), BookingStatus.CANCELLED)
                ),
        )
    whenever(firestore.collection("listings")).thenReturn(mock())
    val accepted =
        Booking(
            "listing",
            "renter-accepted",
            "lender",
            setOf(LocalDate.of(2026, 12, 1)),
            id = "accepted",
        )

    repository.acceptBooking(accepted)

    verify(transaction).update(bookingDocument("accepted"), "status", "CONFIRMED")
    verify(transaction, never()).update(eq(bookingDocument("overlapping")), any<String>(), any())
  }

  @Test
  fun acceptBookingOfARequestWithdrawnMeanwhile_failsSayingSo_withoutWriting() = runTest {
    val withdrawn = storedBooking("accepted", listOf(1), BookingStatus.REQUESTED)
    val transaction =
        givenLenderWith(
            storedBooking("accepted", listOf(1), BookingStatus.REQUESTED),
            readAgain = mapOf("accepted" to withdrawn),
        )
    whenever(withdrawn.exists()).thenReturn(false)
    whenever(firestore.collection("listings")).thenReturn(mock())
    val accepted =
        Booking(
            "listing",
            "renter-accepted",
            "lender",
            setOf(LocalDate.of(2026, 12, 1)),
            id = "accepted",
        )

    val error = runCatching { repository.acceptBooking(accepted) }.exceptionOrNull()

    assertTrue(error is BookingWithdrawnException)
    verify(transaction, never()).update(any<DocumentReference>(), any<String>(), any())
  }

  @Test
  fun acceptBookingSkipsAnOverlappingRequestWithdrawnMeanwhile() = runTest {
    val gone = storedBooking("overlapping", listOf(1), BookingStatus.REQUESTED)
    val transaction =
        givenLenderWith(
            storedBooking("accepted", listOf(1), BookingStatus.REQUESTED),
            storedBooking("overlapping", listOf(1), BookingStatus.REQUESTED),
            readAgain = mapOf("overlapping" to gone),
        )
    // A deleted document reads as missing, without fields.
    whenever(gone.exists()).thenReturn(false)
    whenever(gone.getString("status")).thenReturn(null)
    whenever(firestore.collection("listings")).thenReturn(mock())
    val accepted =
        Booking(
            "listing",
            "renter-accepted",
            "lender",
            setOf(LocalDate.of(2026, 12, 1)),
            id = "accepted",
        )

    repository.acceptBooking(accepted)

    verify(transaction).update(bookingDocument("accepted"), "status", "CONFIRMED")
    verify(transaction, never()).update(eq(bookingDocument("overlapping")), any<String>(), any())
  }

  @Test
  fun withdrawBookingQueuesTheDelete_andReportsALaterRefusal() = runTest {
    val pendingDelete = TaskCompletionSource<Void>()
    whenever(document.delete()).thenReturn(pendingDelete.task)
    var reported: Exception? = null

    withTimeout(1_000) { repository.withdrawBooking("booking-id") { reported = it } }

    assertTrue(!pendingDelete.task.isComplete)
    val refused = IllegalStateException("refused")
    pendingDelete.setException(refused)
    assertSame(refused, reported)
  }

  @Test
  fun withdrawBookingRejectsSignedOutUser() = runTest {
    whenever(auth.currentUser).thenReturn(null)

    val error = runCatching { repository.withdrawBooking("booking-id") }.exceptionOrNull()

    assertEquals(
        FirebaseFirestoreException.Code.UNAUTHENTICATED,
        (error as FirebaseFirestoreException).code,
    )
    verify(document, never()).delete()
  }

  @Test
  fun acceptBookingLeavesFinishedRequestsSharingADayAsTheyAre() = runTest {
    val transaction =
        givenLenderWith(
            storedBooking("accepted", listOf(2, 3), BookingStatus.REQUESTED),
            storedBooking("finished", listOf(1, 2), BookingStatus.REQUESTED),
            storedBooking("current", listOf(3), BookingStatus.REQUESTED),
        )
    whenever(firestore.collection("listings")).thenReturn(mock())
    val repository =
        FirebaseBookingRepository(
            firestore,
            auth,
            journal = journal,
            today = { LocalDate.of(2026, 12, 3) },
        )
    val accepted =
        Booking(
            listingId = "listing",
            renterUid = "renter-accepted",
            lenderUid = "lender",
            days = setOf(LocalDate.of(2026, 12, 2), LocalDate.of(2026, 12, 3)),
            id = "accepted",
        )

    repository.acceptBooking(accepted)

    // Every day of "finished" is before today; "current" ends today, so it is still declined.
    verify(transaction).update(bookingDocument("current"), "status", "DECLINED")
    verify(transaction, never()).update(eq(bookingDocument("finished")), any<String>(), any())
  }

  @Test
  fun acceptBookingFailsWhenTheWriteIsRefused() = runTest {
    givenLenderWith(storedBooking("accepted", listOf(1), BookingStatus.REQUESTED))
    whenever(firestore.collection("listings")).thenReturn(mock())
    val refused =
        FirebaseFirestoreException("refused", FirebaseFirestoreException.Code.PERMISSION_DENIED)
    whenever(firestore.runTransaction(any<Transaction.Function<Any?>>()))
        .thenReturn(Tasks.forException(refused))
    val accepted =
        Booking(
            "listing",
            "renter-accepted",
            "lender",
            setOf(LocalDate.of(2026, 12, 1)),
            id = "accepted",
        )

    assertSame(refused, runCatching { repository.acceptBooking(accepted) }.exceptionOrNull())
  }

  @Test
  fun acceptBookingNeedsASignedInUser_andAStoredRequest() = runTest {
    val request = booking.copy(id = "b1")
    whenever(auth.currentUser).thenReturn(null)
    val signedOut = runCatching { repository.acceptBooking(request) }.exceptionOrNull()
    assertEquals(
        FirebaseFirestoreException.Code.UNAUTHENTICATED,
        (signedOut as FirebaseFirestoreException).code,
    )

    val lender = mock<FirebaseUser>()
    whenever(lender.uid).thenReturn("lender")
    whenever(auth.currentUser).thenReturn(lender)
    assertTrue(
        runCatching { repository.acceptBooking(booking) }.exceptionOrNull()
            is IllegalArgumentException
    )
    assertTrue(
        runCatching { repository.acceptBooking(request.copy(status = BookingStatus.CONFIRMED)) }
            .exceptionOrNull() is IllegalArgumentException
    )
    verify(firestore, never()).runTransaction(any<Transaction.Function<Any?>>())
  }

  @Test
  fun declineBookingQueuesTheStatusWithoutWaitingForTheServer() = runTest {
    val pendingWrite = TaskCompletionSource<Void>()
    whenever(document.update("status", "DECLINED")).thenReturn(pendingWrite.task)

    withTimeout(1_000) { repository.declineBooking("booking-id") }

    assertTrue(!pendingWrite.task.isComplete)
    verify(document).update("status", "DECLINED")
  }

  @Test
  fun declineBookingReportsALaterRejectedWrite() = runTest {
    val pendingWrite = TaskCompletionSource<Void>()
    whenever(document.update("status", "DECLINED")).thenReturn(pendingWrite.task)
    var logged: Exception? = null
    val repository = FirebaseBookingRepository(firestore, auth, journal = journal) { logged = it }
    var reported: Exception? = null

    repository.declineBooking("booking-id") { reported = it }
    val failure = IllegalStateException("Write rejected")
    pendingWrite.setException(failure)

    assertSame(failure, logged)
    assertSame(failure, reported)
  }

  @Test
  fun declineBookingRejectsSignedOutUser() = runTest {
    whenever(auth.currentUser).thenReturn(null)

    val error = runCatching { repository.declineBooking("booking-id") }.exceptionOrNull()

    assertEquals(
        FirebaseFirestoreException.Code.UNAUTHENTICATED,
        (error as FirebaseFirestoreException).code,
    )
    verify(document, never()).update(any<String>(), any())
  }

  @Test
  fun overlapsIsTrueOnlyWhenTheBookingsShareADay() {
    val other = booking.copy(days = setOf(LocalDate.of(2027, 1, 2), LocalDate.of(2027, 1, 5)))
    assertTrue(booking.overlaps(other))
    assertFalse(booking.overlaps(other.copy(days = setOf(LocalDate.of(2027, 1, 1)))))
  }
}
