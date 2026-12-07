// Co-authored-by: Claude Code (Claude Opus 5.5)
package com.android.polybazaar.safety.model

import com.google.android.gms.tasks.TaskCompletionSource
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
import com.google.firebase.firestore.QuerySnapshot
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.mockito.kotlin.any
import org.mockito.kotlin.argumentCaptor
import org.mockito.kotlin.mock
import org.mockito.kotlin.never
import org.mockito.kotlin.times
import org.mockito.kotlin.verify
import org.mockito.kotlin.verifyNoInteractions
import org.mockito.kotlin.whenever

@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
class FirebaseSafetyRepositoryTest {
  private val firestore = mock<FirebaseFirestore>()
  private val auth = mock<FirebaseAuth>()
  private val users = mock<CollectionReference>()
  private val me = mock<DocumentReference>()
  private val blocked = mock<CollectionReference>()
  private val block = mock<DocumentReference>()
  private val reports = mock<CollectionReference>()
  private val report = mock<DocumentReference>()
  private val registration = mock<ListenerRegistration>()
  private val listener = argumentCaptor<EventListener<QuerySnapshot>>()
  // Never completed unless a test does it: the server has not confirmed the write yet.
  private val write = TaskCompletionSource<Void>()
  private val repository = FirebaseSafetyRepository(firestore, auth)

  @Before
  fun setUp() {
    signIn("me")
    whenever(firestore.collection("users")).thenReturn(users)
    whenever(users.document("me")).thenReturn(me)
    whenever(me.collection("blocked")).thenReturn(blocked)
    whenever(blocked.document(any())).thenReturn(block)
    whenever(block.set(any<Map<String, Any>>())).thenReturn(write.task)
    whenever(block.delete()).thenReturn(write.task)
    whenever(blocked.addSnapshotListener(listener.capture())).thenReturn(registration)
    whenever(firestore.collection("reports")).thenReturn(reports)
    whenever(reports.document()).thenReturn(report)
    whenever(report.set(any<Map<String, Any>>())).thenReturn(write.task)
  }

  // Blocking

  @Test
  fun blockStoresTheBlockUnderTheBlockedUid() = runTest {
    repository.block("bob")

    verify(blocked).document("bob")
    assertEquals(mapOf("blockedAt" to FieldValue.serverTimestamp()), stored(block))
  }

  @Test
  fun blockReturnsWhileServerConfirmationIsPending() = runTest {
    withTimeout(1_000) { repository.block("bob") }

    assertFalse(write.task.isComplete)
  }

  @Test
  fun blockRejectsTheSignedInUserAndBadIdsWithoutWriting() = runTest {
    for (uid in listOf("me", "", "  ", "bob/1")) {
      val failure = runCatching { repository.block(uid) }.exceptionOrNull()
      assertTrue("'$uid'", failure is IllegalArgumentException)
    }
    verifyNoInteractions(firestore)
  }

  @Test
  fun unblockDeletesTheBlock() = runTest {
    repository.unblock("bob")

    verify(blocked).document("bob")
    verify(block).delete()
  }

  @Test
  fun unblockRejectsBadIdsWithoutWriting() = runTest {
    for (uid in listOf("", "  ", "bob/1")) {
      val failure = runCatching { repository.unblock(uid) }.exceptionOrNull()
      assertTrue("'$uid'", failure is IllegalArgumentException)
    }
    verifyNoInteractions(firestore)
  }

  // Reporting

  @Test
  fun reportStoresTheReporterReasonTimeAndOpenStatus() = runTest {
    repository.report(Report(reportedUid = "bob", reason = ReportReason.SPAM))

    assertEquals(
        mapOf(
            "reporterUid" to "me",
            "reportedUid" to "bob",
            "reason" to "SPAM",
            "createdAt" to FieldValue.serverTimestamp(),
            "status" to "OPEN",
        ),
        stored(report),
    )
  }

  @Test
  fun reportStoresTrimmedDetailsAndLeavesBlankOnesOut() = runTest {
    repository.report(Report("bob", ReportReason.OTHER, details = "  Asked for my password \n"))
    repository.report(Report("bob", ReportReason.SCAM, details = "   "))

    val sent = argumentCaptor<Map<String, Any>>()
    verify(report, times(2)).set(sent.capture())
    assertEquals("Asked for my password", sent.firstValue["details"])
    assertFalse("details" in sent.secondValue)
  }

  @Test
  fun reportStoresTheConversationOrTheListingItIsAbout() = runTest {
    repository.report(Report("bob", ReportReason.HARASSMENT, context = conversation("l1_bob")))
    repository.report(Report("bob", ReportReason.SCAM, context = ReportContext.Listing("l1")))

    val sent = argumentCaptor<Map<String, Any>>()
    verify(report, times(2)).set(sent.capture())
    assertEquals("l1_bob", sent.firstValue["conversationId"])
    assertFalse("listingId" in sent.firstValue)
    assertEquals("l1", sent.secondValue["listingId"])
    assertFalse("conversationId" in sent.secondValue)
  }

  @Test
  fun reportRejectsInvalidReportsWithoutWriting() = runTest {
    val invalid =
        listOf(
            Report("me", ReportReason.SPAM),
            Report("", ReportReason.SPAM),
            Report("bob/1", ReportReason.SPAM),
            Report("bob", ReportReason.OTHER),
            Report("bob", ReportReason.SPAM, details = "x".repeat(1001)),
            Report("bob", ReportReason.SPAM, context = conversation(" ")),
            Report("bob", ReportReason.SPAM, context = ReportContext.Listing("a/b")),
        )
    for (bad in invalid) {
      val failure = runCatching { repository.report(bad) }.exceptionOrNull()
      assertTrue("$bad", failure is IllegalArgumentException)
    }
    verifyNoInteractions(firestore)
  }

  // Write failures

  @Test
  fun laterWriteFailureIsLoggedAndReportedOnce() = runTest {
    val logged = mutableListOf<Exception>()
    val repository = FirebaseSafetyRepository(firestore, auth, logWriteFailure = { logged += it })
    val reported = mutableListOf<Exception>()

    repository.block("bob") { reported += it }
    val failure = IllegalStateException("Block rejected")
    write.setException(failure)

    assertSame(failure, logged.single())
    assertSame(failure, reported.single())
  }

  @Test
  fun confirmedWriteIsNeitherLoggedNorReported() = runTest {
    val logged = mutableListOf<Exception>()
    val repository = FirebaseSafetyRepository(firestore, auth, logWriteFailure = { logged += it })
    val reported = mutableListOf<Exception>()

    repository.report(Report("bob", ReportReason.SPAM)) { reported += it }
    write.setResult(null)

    assertTrue(logged.isEmpty())
    assertTrue(reported.isEmpty())
  }

  @Test
  fun everyCallRejectsASignedOutUserWithoutTouchingFirestore() = runTest {
    whenever(auth.currentUser).thenReturn(null)

    val failures =
        listOf(
            runCatching { repository.block("bob") }.exceptionOrNull(),
            runCatching { repository.unblock("bob") }.exceptionOrNull(),
            runCatching { repository.report(Report("bob", ReportReason.SPAM)) }.exceptionOrNull(),
            runCatching { repository.observeBlocked().first() }.exceptionOrNull(),
        )

    failures.forEach {
      assertEquals(
          FirebaseFirestoreException.Code.UNAUTHENTICATED,
          (it as FirebaseFirestoreException).code,
      )
    }
    verifyNoInteractions(firestore)
  }

  // Observing

  @Test
  fun observeBlockedEmitsTheBlockedUidsAsTheyChange() = runTest {
    val emitted = async { repository.observeBlocked().take(2).toList() }
    runCurrent()

    listener.firstValue.onEvent(snapshotOf("bob", "eve"), null)
    runCurrent()
    listener.firstValue.onEvent(snapshotOf("eve"), null)

    assertEquals(listOf(setOf("bob", "eve"), setOf("eve")), emitted.await())
    verify(me).collection("blocked")
  }

  @Test
  fun observeBlockedEmitsAnEmptySetWhenNobodyIsBlocked() = runTest {
    val emitted = async { repository.observeBlocked().first() }
    runCurrent()

    listener.firstValue.onEvent(snapshotOf(), null)

    assertEquals(emptySet<String>(), emitted.await())
  }

  @Test
  fun observeBlockedFailsWithTheListenerError() = runTest {
    val error =
        FirebaseFirestoreException("Denied", FirebaseFirestoreException.Code.PERMISSION_DENIED)
    val failure = async { runCatching { repository.observeBlocked().first() }.exceptionOrNull() }
    runCurrent()

    listener.firstValue.onEvent(null, error)

    assertSame(error, failure.await())
    verify(registration).remove()
  }

  @Test
  fun observeBlockedFailsOnANullSnapshot() = runTest {
    val failure = async { runCatching { repository.observeBlocked().first() }.exceptionOrNull() }
    runCurrent()

    listener.firstValue.onEvent(null, null)

    assertTrue(failure.await() is IllegalStateException)
  }

  @Test
  fun observeBlockedRemovesTheListenerWhenCollectionStops() = runTest {
    val job = launch { repository.observeBlocked().collect {} }
    runCurrent()
    verify(registration, never()).remove()

    job.cancel()
    runCurrent()

    verify(registration).remove()
  }

  private fun signIn(uid: String) {
    val user = mock<FirebaseUser>()
    whenever(user.uid).thenReturn(uid)
    whenever(auth.currentUser).thenReturn(user)
  }

  private fun conversation(id: String) = ReportContext.Conversation(id)

  private fun stored(document: DocumentReference): Map<*, *> {
    val data = argumentCaptor<Any>()
    verify(document).set(data.capture())
    return data.firstValue as Map<*, *>
  }

  private fun snapshotOf(vararg uids: String): QuerySnapshot {
    val documents = uids.map { uid ->
      mock<DocumentSnapshot>().also { whenever(it.id).thenReturn(uid) }
    }
    return mock<QuerySnapshot>().also { whenever(it.documents).thenReturn(documents) }
  }
}
