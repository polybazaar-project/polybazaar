// Co-authored-by: Claude Code (Claude Opus 5.5)
package com.android.polybazaar.review.model

import com.android.polybazaar.review.model.FirebaseTrustSummaryRepository.Companion.parseRoleRating
import com.google.firebase.firestore.CollectionReference
import com.google.firebase.firestore.DocumentReference
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.EventListener
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.ListenerRegistration
import com.google.firebase.firestore.MetadataChanges
import com.google.firebase.firestore.SnapshotMetadata
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.mockito.kotlin.any
import org.mockito.kotlin.argumentCaptor
import org.mockito.kotlin.eq
import org.mockito.kotlin.mock
import org.mockito.kotlin.never
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever

@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
class FirebaseTrustSummaryRepositoryTest {
  private val firestore = mock<FirebaseFirestore>()
  private val collection = mock<CollectionReference>()
  private val document = mock<DocumentReference>()
  private val registration = mock<ListenerRegistration>()
  private val listener = argumentCaptor<EventListener<DocumentSnapshot>>()
  private val repository = FirebaseTrustSummaryRepository(firestore)

  @Before
  fun setUp() {
    whenever(firestore.collection("trustSummaries")).thenReturn(collection)
    whenever(collection.document(any())).thenReturn(document)
    whenever(document.addSnapshotListener(eq(MetadataChanges.INCLUDE), listener.capture()))
        .thenReturn(registration)
  }

  @Test
  fun observeTrustSummaryListensToTheUsersDocumentWithMetadataChanges() = runTest {
    observe()

    verify(firestore).collection("trustSummaries")
    verify(collection).document("lender")
    verify(document)
        .addSnapshotListener(eq(MetadataChanges.INCLUDE), any<EventListener<DocumentSnapshot>>())
  }

  @Test
  fun observeTrustSummaryMissingFromServerEmitsNone() = runTest {
    val emitted = observe()

    send(missing(fromCache = false))

    assertEquals(listOf(TrustSummary.NONE), emitted)
  }

  @Test
  fun observeTrustSummaryMissingFromCacheWaitsForTheServersMiss() = runTest {
    val emitted = observe()

    send(missing(fromCache = true))
    assertEquals(emptyList<TrustSummary>(), emitted)

    // Back online: the server confirms there is no summary.
    send(missing(fromCache = false))
    assertEquals(listOf(TrustSummary.NONE), emitted)
  }

  @Test
  fun observeTrustSummaryMissingFromCacheWaitsForTheServersDocument() = runTest {
    val emitted = observe()

    send(missing(fromCache = true))
    // Back online: the server has the summary the cache did not.
    send(stored(asLender = role(3L, 4.5), asRenter = role(1L, 2.0), fromCache = false))

    assertEquals(listOf(TrustSummary(RoleRating(3, 4.5), RoleRating(1, 2.0))), emitted)
  }

  @Test
  fun observeTrustSummaryEmitsADocumentFromTheCache() = runTest {
    val emitted = observe()

    send(stored(asLender = role(2L, 3.5), asRenter = role(4L, 5.0), fromCache = true))

    assertEquals(listOf(TrustSummary(RoleRating(2, 3.5), RoleRating(4, 5.0))), emitted)
  }

  @Test
  fun observeTrustSummaryReadsBothRolesWithTheAverageUnrounded() = runTest {
    val emitted = observe()

    send(stored(asLender = role(3L, 13.0 / 3), asRenter = role(7L, 4.857142857142857)))

    assertEquals(
        listOf(TrustSummary(RoleRating(3, 13.0 / 3), RoleRating(7, 4.857142857142857))),
        emitted,
    )
  }

  @Test
  fun observeTrustSummaryReadsAMissingRoleAsNone() = runTest {
    val emitted = observe()

    send(stored(asLender = role(5L, 4.2), asRenter = null))

    assertEquals(listOf(TrustSummary(RoleRating(5, 4.2), RoleRating.NONE)), emitted)
  }

  @Test
  fun observeTrustSummaryReadsAMalformedRoleAsNoneAndKeepsTheOther() = runTest {
    val emitted = observe()

    send(stored(asLender = role("three", 4.0), asRenter = role(2L, 3.0)))

    assertEquals(listOf(TrustSummary(RoleRating.NONE, RoleRating(2, 3.0))), emitted)
  }

  @Test
  fun observeTrustSummaryEmitsTheNewValuesWhenTheSummaryChanges() = runTest {
    val emitted = observe()

    send(stored(asLender = role(1L, 4.0), asRenter = null))
    // A new review about the lender became visible.
    send(stored(asLender = role(2L, 4.5), asRenter = null))

    assertEquals(
        listOf(
            TrustSummary(RoleRating(1, 4.0), RoleRating.NONE),
            TrustSummary(RoleRating(2, 4.5), RoleRating.NONE),
        ),
        emitted,
    )
  }

  @Test
  fun observeTrustSummaryEmitsTheSameSummaryFromTheCacheThenTheServerOnce() = runTest {
    val emitted = observe()

    send(stored(asLender = role(1L, 4.0), asRenter = role(2L, 3.0), fromCache = true))
    send(stored(asLender = role(1L, 4.0), asRenter = role(2L, 3.0), fromCache = false))

    assertEquals(listOf(TrustSummary(RoleRating(1, 4.0), RoleRating(2, 3.0))), emitted)
  }

  @Test
  fun observeTrustSummaryEmitsNoneWhenTheDocumentIsDeleted() = runTest {
    val emitted = observe()

    send(stored(asLender = role(1L, 4.0), asRenter = null))
    send(missing(fromCache = false))

    assertEquals(
        listOf(TrustSummary(RoleRating(1, 4.0), RoleRating.NONE), TrustSummary.NONE),
        emitted,
    )
  }

  @Test
  fun observeTrustSummaryFailsWithTheListenerError() = runTest {
    val error =
        FirebaseFirestoreException(
            "Permission denied",
            FirebaseFirestoreException.Code.PERMISSION_DENIED,
        )
    val failure = async {
      runCatching { repository.observeTrustSummary("lender").first() }.exceptionOrNull()
    }
    runCurrent()

    listener.firstValue.onEvent(null, error)

    assertSame(error, failure.await())
  }

  @Test
  fun observeTrustSummaryFailsOnANullSnapshot() = runTest {
    val failure = async {
      runCatching { repository.observeTrustSummary("lender").first() }.exceptionOrNull()
    }
    runCurrent()

    listener.firstValue.onEvent(null, null)

    assertTrue("Expected IllegalStateException", failure.await() is IllegalStateException)
  }

  @Test
  fun observeTrustSummaryRemovesTheListenerWhenCollectionStops() = runTest {
    val job = launch { repository.observeTrustSummary("lender").collect {} }
    runCurrent()
    verify(registration, never()).remove()

    job.cancel()
    runCurrent()

    verify(registration).remove()
  }

  @Test
  fun observeTrustSummaryRejectsABlankUidWithoutListening() {
    assertThrows(IllegalArgumentException::class.java) { repository.observeTrustSummary("") }
    assertThrows(IllegalArgumentException::class.java) { repository.observeTrustSummary("  ") }
    verify(firestore, never()).collection(any())
  }

  @Test
  fun observeTrustSummaryRejectsAUidWithASlashWithoutListening() {
    assertThrows(IllegalArgumentException::class.java) {
      repository.observeTrustSummary("users/lender")
    }
    verify(firestore, never()).collection(any())
  }

  @Test
  fun parseRoleRatingReadsALongCountAndADoubleAverage() {
    assertEquals(RoleRating(4, 3.75), parseRoleRating(role(4L, 3.75)))
  }

  @Test
  fun parseRoleRatingAcceptsAnIntCountAndAWholeDoubleCount() {
    assertEquals(RoleRating(2, 4.0), parseRoleRating(role(2, 4.0)))
    assertEquals(RoleRating(3, 4.0), parseRoleRating(role(3.0, 4.0)))
  }

  @Test
  fun parseRoleRatingAcceptsTheEdgesOfTheStarRange() {
    assertEquals(RoleRating(1, 1.0), parseRoleRating(role(1L, 1.0)))
    assertEquals(RoleRating(1, 5.0), parseRoleRating(role(1L, 5L)))
  }

  @Test
  fun parseRoleRatingReadsARoleThatIsNotAMapAsNone() {
    assertEquals(RoleRating.NONE, parseRoleRating("4.5"))
    assertEquals(RoleRating.NONE, parseRoleRating(null))
  }

  @Test
  fun parseRoleRatingReadsAMissingCountAsNone() {
    assertEquals(RoleRating.NONE, parseRoleRating(mapOf("average" to 4.0)))
  }

  @Test
  fun parseRoleRatingReadsAStringCountAsNone() {
    assertEquals(RoleRating.NONE, parseRoleRating(role("3", 4.0)))
  }

  @Test
  fun parseRoleRatingReadsANegativeCountAsNone() {
    assertEquals(RoleRating.NONE, parseRoleRating(role(-2L, 4.0)))
  }

  @Test
  fun parseRoleRatingReadsAFractionalCountAsNone() {
    assertEquals(RoleRating.NONE, parseRoleRating(role(2.5, 4.0)))
  }

  @Test
  fun parseRoleRatingReadsACountAboveIntMaxAsNone() {
    assertEquals(RoleRating.NONE, parseRoleRating(role(Int.MAX_VALUE + 1L, 4.0)))
  }

  @Test
  fun parseRoleRatingReadsAZeroCountWithAnAverageAsNone() {
    assertEquals(RoleRating.NONE, parseRoleRating(role(0L, 4.0)))
  }

  @Test
  fun parseRoleRatingReadsAPositiveCountWithoutAnAverageAsNone() {
    assertEquals(RoleRating.NONE, parseRoleRating(role(3L, null)))
  }

  @Test
  fun parseRoleRatingReadsAStringAverageAsNone() {
    assertEquals(RoleRating.NONE, parseRoleRating(role(3L, "4.0")))
  }

  @Test
  fun parseRoleRatingReadsAnAverageOutsideTheStarRangeAsNone() {
    assertEquals(RoleRating.NONE, parseRoleRating(role(3L, 0.99)))
    assertEquals(RoleRating.NONE, parseRoleRating(role(3L, 5.01)))
    assertEquals(RoleRating.NONE, parseRoleRating(role(3L, 7.0)))
  }

  @Test
  fun parseRoleRatingReadsANaNAverageAsNone() {
    assertEquals(RoleRating.NONE, parseRoleRating(role(3L, Double.NaN)))
  }

  /** Starts collecting the summary of `lender` for the whole test, and returns what it emits. */
  private fun TestScope.observe(): List<TrustSummary> {
    val emitted = mutableListOf<TrustSummary>()
    backgroundScope.launch { repository.observeTrustSummary("lender").toList(emitted) }
    runCurrent()
    return emitted
  }

  /** Delivers [snapshot] to the listener and lets the collector run. */
  private fun TestScope.send(snapshot: DocumentSnapshot) {
    listener.firstValue.onEvent(snapshot, null)
    runCurrent()
  }

  /** A stored role, `{ count, average }`, as Firestore gives it. */
  private fun role(count: Any?, average: Any?): Map<String, Any?> =
      mapOf("count" to count, "average" to average)

  /** A snapshot of an existing summary whose roles hold [asLender] and [asRenter]. */
  private fun stored(asLender: Any?, asRenter: Any?, fromCache: Boolean = false): DocumentSnapshot {
    val snapshot = snapshot(exists = true, fromCache = fromCache)
    whenever(snapshot.get("asLender")).thenReturn(asLender)
    whenever(snapshot.get("asRenter")).thenReturn(asRenter)
    return snapshot
  }

  /** A snapshot without document, from the cache or the server. */
  private fun missing(fromCache: Boolean): DocumentSnapshot =
      snapshot(exists = false, fromCache = fromCache)

  private fun snapshot(exists: Boolean, fromCache: Boolean): DocumentSnapshot {
    val metadata = mock<SnapshotMetadata>()
    whenever(metadata.isFromCache).thenReturn(fromCache)
    val snapshot = mock<DocumentSnapshot>()
    whenever(snapshot.exists()).thenReturn(exists)
    whenever(snapshot.metadata).thenReturn(metadata)
    return snapshot
  }
}
