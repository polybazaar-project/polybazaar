// Co-authored-by: Claude Code (Claude Opus 5.5)
package com.android.polybazaar.safety.viewmodel

import com.android.polybazaar.error.model.AppError
import com.android.polybazaar.safety.model.FakeSafetyRepository
import com.android.polybazaar.safety.model.Report
import com.android.polybazaar.safety.model.ReportContext
import com.android.polybazaar.safety.model.ReportReason
import com.android.polybazaar.safety.model.ReportRules
import com.android.polybazaar.safety.model.SafetyRepository
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ReportViewModelTest {
  private val testDispatcher = StandardTestDispatcher()
  private val safety = FakeSafetyRepository()
  private val inConversation = ReportContext.Conversation("drill_renter")

  @Before
  fun setUp() {
    Dispatchers.setMain(testDispatcher)
  }

  @After
  fun tearDown() {
    Dispatchers.resetMain()
  }

  private fun advance() = testDispatcher.scheduler.advanceUntilIdle()

  private fun viewModel(
      repository: SafetyRepository = safety,
      context: ReportContext? = null,
  ) = ReportViewModel(BOB, context, repository).apply { open() }

  private fun unavailable() =
      FirebaseFirestoreException("offline", FirebaseFirestoreException.Code.UNAVAILABLE)

  /** [safety], except that blocking fails at once with [error]. */
  private fun blockFailing(error: Exception) =
      object : SafetyRepository by safety {
        override suspend fun block(uid: String, onWriteFailure: (Exception) -> Unit) = throw error
      }

  // The form

  @Test
  fun theDialogStartsClosedWithAlsoBlockTicked() {
    val viewModel = ReportViewModel(BOB, null, safety)

    val state = viewModel.uiState.value
    assertFalse(state.isOpen)
    assertTrue(state.alsoBlock)
    assertNull(state.reason)
    assertFalse(state.canSend)
  }

  @Test
  fun aReasonIsNeededToSend() {
    val viewModel = viewModel()
    viewModel.updateDetails("He kept messaging me")
    assertFalse(viewModel.uiState.value.canSend)

    viewModel.selectReason(ReportReason.HARASSMENT)

    assertTrue(viewModel.uiState.value.canSend)
  }

  @Test
  fun otherNeedsDetails() {
    val viewModel = viewModel()
    viewModel.selectReason(ReportReason.OTHER)

    assertTrue(viewModel.uiState.value.detailsRequired)
    assertTrue(viewModel.uiState.value.detailsInvalid)
    assertFalse(viewModel.uiState.value.canSend)

    viewModel.updateDetails("   ")
    assertFalse(viewModel.uiState.value.canSend)

    viewModel.updateDetails("Asked for a deposit outside the app")
    assertTrue(viewModel.uiState.value.canSend)
  }

  @Test
  fun detailsOverTheLimitCantBeSent() {
    val viewModel = viewModel()
    viewModel.selectReason(ReportReason.SPAM)

    viewModel.updateDetails("a".repeat(ReportRules.MAX_DETAILS_LENGTH + 1))

    assertTrue(viewModel.uiState.value.detailsInvalid)
    assertFalse(viewModel.uiState.value.canSend)
  }

  @Test
  fun closingKeepsWhatWasTyped() {
    val viewModel = viewModel()
    viewModel.selectReason(ReportReason.SCAM)
    viewModel.updateDetails("Fake listing")

    viewModel.close()
    viewModel.open()

    assertEquals(ReportReason.SCAM, viewModel.uiState.value.reason)
    assertEquals("Fake listing", viewModel.uiState.value.details)
  }

  // Sending

  @Test
  fun sentAndBlocked() {
    val viewModel = viewModel(context = inConversation)
    viewModel.selectReason(ReportReason.SCAM)
    viewModel.updateDetails("Fake listing")

    viewModel.send()
    assertTrue(viewModel.uiState.value.isSending)
    advance()

    assertEquals(
        listOf(Report(BOB, ReportReason.SCAM, "Fake listing", inConversation)),
        safety.reports,
    )
    assertEquals(setOf(BOB), safety.blocked.value)
    // Closed and emptied for a next report.
    assertEquals(
        ReportUiState(alreadyBlocked = true, outcome = ReportOutcome.SENT_AND_BLOCKED),
        viewModel.uiState.value,
    )
  }

  @Test
  fun sentWithoutBlocking() {
    val viewModel = viewModel()
    viewModel.selectReason(ReportReason.SPAM)
    viewModel.setAlsoBlock(false)

    viewModel.send()
    advance()

    assertEquals(1, safety.reports.size)
    assertEquals(emptySet<String>(), safety.blocked.value)
    assertEquals(ReportOutcome.SENT, viewModel.uiState.value.outcome)
  }

  @Test
  fun aFailedBlockLeavesTheReportSent() {
    val viewModel = viewModel(blockFailing(unavailable()))
    viewModel.selectReason(ReportReason.HARASSMENT)

    viewModel.send()
    advance()

    assertEquals(1, safety.reports.size)
    assertEquals(ReportOutcome.SENT_BLOCK_FAILED, viewModel.uiState.value.outcome)
    assertFalse(viewModel.uiState.value.isOpen)
  }

  @Test
  fun aBlockRefusedLaterIsTold() {
    val viewModel = viewModel()
    viewModel.selectReason(ReportReason.HARASSMENT)
    viewModel.send()
    advance()
    viewModel.outcomeShown()

    safety.writeFailure!!(unavailable())

    assertEquals(ReportOutcome.SENT_BLOCK_FAILED, viewModel.uiState.value.outcome)
  }

  @Test
  fun aFailedReportKeepsTheTextAndSaysWhy() {
    safety.writeError = unavailable()
    val viewModel = viewModel()
    viewModel.selectReason(ReportReason.OTHER)
    viewModel.updateDetails("Rude messages")

    viewModel.send()
    advance()

    val state = viewModel.uiState.value
    assertEquals(AppError.NETWORK, state.error)
    assertTrue(state.isOpen)
    assertFalse(state.isSending)
    assertEquals(ReportReason.OTHER, state.reason)
    assertEquals("Rude messages", state.details)
    assertNull(state.outcome)
    // Nothing is blocked when the report failed.
    assertEquals(emptySet<String>(), safety.blocked.value)
  }

  @Test
  fun aReportRefusedLaterReopensTheDialogWithTheTextSent() {
    val viewModel = viewModel()
    viewModel.selectReason(ReportReason.SCAM)
    viewModel.updateDetails("Fake listing")
    viewModel.setAlsoBlock(false)
    viewModel.send()
    advance()
    viewModel.outcomeShown()
    val refusal = safety.writeFailure!!

    refusal(FirebaseFirestoreException("no", FirebaseFirestoreException.Code.PERMISSION_DENIED))

    val state = viewModel.uiState.value
    assertTrue(state.isOpen)
    assertEquals(AppError.PERMISSION_DENIED, state.error)
    assertEquals(ReportReason.SCAM, state.reason)
    assertEquals("Fake listing", state.details)
    assertFalse(state.alsoBlock)
  }

  @Test
  fun aReportRefusedBeforeItReturnsIsNotTakenAsSent() {
    val refusing =
        object : SafetyRepository by safety {
          override suspend fun report(report: Report, onWriteFailure: (Exception) -> Unit) {
            onWriteFailure(unavailable())
          }
        }
    val viewModel = viewModel(refusing)
    viewModel.selectReason(ReportReason.SPAM)

    viewModel.send()
    advance()

    val state = viewModel.uiState.value
    assertEquals(AppError.NETWORK, state.error)
    assertTrue(state.isOpen)
    assertNull(state.outcome)
    assertEquals(emptySet<String>(), safety.blocked.value)
  }

  @Test
  fun whileSendingTheFormCantChangeOrBeSentAgain() {
    val gate = CompletableDeferred<Unit>()
    val slow =
        object : SafetyRepository by safety {
          override suspend fun report(report: Report, onWriteFailure: (Exception) -> Unit) {
            gate.await()
            safety.report(report, onWriteFailure)
          }
        }
    val viewModel = viewModel(slow)
    viewModel.selectReason(ReportReason.SPAM)
    viewModel.send()
    advance()

    viewModel.selectReason(ReportReason.SCAM)
    viewModel.updateDetails("changed")
    viewModel.setAlsoBlock(false)
    viewModel.close()
    viewModel.send()
    val state = viewModel.uiState.value
    assertEquals(ReportReason.SPAM, state.reason)
    assertEquals("", state.details)
    assertTrue(state.alsoBlock)
    assertTrue(state.isOpen)
    assertFalse(state.canSend)

    gate.complete(Unit)
    advance()

    assertEquals(1, safety.reports.size)
  }

  @Test
  fun someoneAlreadyBlocked_isntBlockedAgain() {
    safety.blocked.value = setOf(BOB)
    var blocks = 0
    val counting =
        object : SafetyRepository by safety {
          override suspend fun block(uid: String, onWriteFailure: (Exception) -> Unit) {
            blocks++
            safety.block(uid, onWriteFailure)
          }
        }
    val viewModel = viewModel(counting)
    advance()
    assertTrue(viewModel.uiState.value.alreadyBlocked)

    viewModel.selectReason(ReportReason.HARASSMENT)
    viewModel.send()
    advance()

    assertEquals(0, blocks)
    assertEquals(1, safety.reports.size)
    assertEquals(ReportOutcome.SENT, viewModel.uiState.value.outcome)
    assertTrue(viewModel.uiState.value.alreadyBlocked)
  }

  @Test
  fun aReportRefusedWhileAnotherIsSending_opensOnceThatOneIsSent() {
    var gate: CompletableDeferred<Unit>? = null
    val slow =
        object : SafetyRepository by safety {
          override suspend fun report(report: Report, onWriteFailure: (Exception) -> Unit) {
            gate?.await()
            safety.report(report, onWriteFailure)
          }
        }
    val viewModel = viewModel(slow)
    // A is queued offline.
    viewModel.selectReason(ReportReason.SCAM)
    viewModel.updateDetails("Report A")
    viewModel.setAlsoBlock(false)
    viewModel.send()
    advance()
    viewModel.outcomeShown()
    val refuseA = safety.writeFailure!!
    // B is sending when the server refuses A.
    gate = CompletableDeferred()
    viewModel.open()
    viewModel.selectReason(ReportReason.SPAM)
    viewModel.updateDetails("Report B")
    viewModel.send()
    advance()

    refuseA(FirebaseFirestoreException("no", FirebaseFirestoreException.Code.PERMISSION_DENIED))

    // B's form is left alone while it sends.
    val sending = viewModel.uiState.value
    assertTrue(sending.isSending)
    assertFalse(sending.canSend)
    assertEquals("Report B", sending.details)
    assertNull(sending.error)

    gate!!.complete(Unit)
    advance()

    // B is sent, then A opens with its text and why.
    val state = viewModel.uiState.value
    assertEquals(listOf("Report A", "Report B"), safety.reports.map { it.details })
    assertEquals(ReportOutcome.SENT_AND_BLOCKED, state.outcome)
    assertTrue(state.isOpen)
    assertFalse(state.isSending)
    assertEquals(ReportReason.SCAM, state.reason)
    assertEquals("Report A", state.details)
    assertFalse(state.alsoBlock)
    assertEquals(AppError.PERMISSION_DENIED, state.error)
  }

  @Test
  fun aReportRefusedWhileAnotherFailsToSend_opensWhenThatOneIsClosed() {
    var refuseA: ((Exception) -> Unit)? = null
    // B fails at once, and the server refuses A while B is in flight.
    val failingB =
        object : SafetyRepository by safety {
          override suspend fun report(report: Report, onWriteFailure: (Exception) -> Unit) {
            val refuse = refuseA ?: return safety.report(report, onWriteFailure)
            refuse(
                FirebaseFirestoreException("no", FirebaseFirestoreException.Code.PERMISSION_DENIED)
            )
            throw unavailable()
          }
        }
    val viewModel = viewModel(failingB)
    viewModel.selectReason(ReportReason.SCAM)
    viewModel.updateDetails("Report A")
    // Not blocking, so the last write kept is A's report.
    viewModel.setAlsoBlock(false)
    viewModel.send()
    advance()
    viewModel.outcomeShown()
    refuseA = safety.writeFailure!!
    viewModel.open()
    viewModel.selectReason(ReportReason.SPAM)
    viewModel.updateDetails("Report B")

    viewModel.send()
    advance()

    // B's failure shows first, with its text.
    assertEquals("Report B", viewModel.uiState.value.details)
    assertEquals(AppError.NETWORK, viewModel.uiState.value.error)

    viewModel.close()

    val state = viewModel.uiState.value
    assertTrue(state.isOpen)
    assertEquals("Report A", state.details)
    assertEquals(AppError.PERMISSION_DENIED, state.error)

    // Closing again closes it.
    viewModel.close()
    assertFalse(viewModel.uiState.value.isOpen)
  }

  @Test
  fun outcomeShownClearsIt() {
    val viewModel = viewModel()
    viewModel.selectReason(ReportReason.SPAM)
    viewModel.send()
    advance()

    viewModel.outcomeShown()

    assertNull(viewModel.uiState.value.outcome)
  }

  private companion object {
    const val BOB = "bob"
  }
}
