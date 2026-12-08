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
    assertEquals(ReportUiState(outcome = ReportOutcome.SENT_AND_BLOCKED), viewModel.uiState.value)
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
