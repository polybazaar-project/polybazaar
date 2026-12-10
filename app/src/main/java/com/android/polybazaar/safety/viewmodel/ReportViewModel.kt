// Co-authored-by: Claude Code (Claude Opus 5.5)
package com.android.polybazaar.safety.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.android.polybazaar.error.model.AppError
import com.android.polybazaar.error.model.attempt
import com.android.polybazaar.error.model.toAppError
import com.android.polybazaar.safety.model.Report
import com.android.polybazaar.safety.model.ReportContext
import com.android.polybazaar.safety.model.ReportReason
import com.android.polybazaar.safety.model.ReportRules
import com.android.polybazaar.safety.model.SafetyRepository
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** What happened to a report once sent, for the screen to say once. */
enum class ReportOutcome {
  /** Sent, without blocking the user. */
  SENT,

  /** Sent, and the user blocked as asked. */
  SENT_AND_BLOCKED,

  /** Sent, but blocking the user as asked failed: they can be blocked from the menu. */
  SENT_BLOCK_FAILED,
}

/**
 * State of the report dialog (#648).
 *
 * @property isOpen whether the dialog shows.
 * @property reason the reason chosen, or null until one is.
 * @property details what happened, as typed; kept until the report is sent and after a failure.
 * @property alsoBlock whether to block the user once the report is sent; ticked by default.
 * @property alreadyBlocked whether the user is blocked already: the dialog then doesn't offer
 *   [alsoBlock], and sending doesn't block them again.
 * @property isSending true while the report, and the block after it, are being saved.
 * @property error why the report could not be sent; the dialog shows it with the text kept.
 * @property outcome what happened to the report just sent, until the screen has said it
 *   ([ReportViewModel.outcomeShown]).
 */
data class ReportUiState(
    val isOpen: Boolean = false,
    val reason: ReportReason? = null,
    val details: String = "",
    val alsoBlock: Boolean = true,
    val alreadyBlocked: Boolean = false,
    val isSending: Boolean = false,
    val error: AppError? = null,
    val outcome: ReportOutcome? = null,
    /**
     * The send in flight, so a refusal can tell whether it is about this report or an earlier one.
     */
    internal val sendingId: Long? = null,
    /** An earlier report refused while this one was sending, shown once it is sent. */
    internal val refusedMeanwhile: RefusedReport? = null,
) {
  /** Whether [details] are required: [ReportReason.OTHER] needs them ([ReportRules]). */
  val detailsRequired: Boolean
    get() = reason?.let(ReportRules::needsDetails) == true

  /** The details' length as [ReportRules] counts it, for the counter under the field. */
  val detailsLength: Int
    get() = ReportRules.countedLength(details)

  /** Whether the details are too long, or missing while [detailsRequired]. */
  val detailsInvalid: Boolean
    get() = reason != null && !ReportRules.isValid(reason, details)

  /** Whether Send can be tapped: a reason is chosen, the details are valid, nothing is sending. */
  val canSend: Boolean
    get() = reason != null && !detailsInvalid && !isSending
}

/**
 * A report the server refused after it was queued, with what the dialog showed when it was sent.
 */
data class RefusedReport(
    val reason: ReportReason,
    val details: String,
    val alsoBlock: Boolean,
    val error: AppError,
)

/** [this] with the dialog open again on [refused], to fix and send again. */
private fun ReportUiState.reopenedWith(refused: RefusedReport) =
    copy(
        isOpen = true,
        isSending = false,
        sendingId = null,
        reason = refused.reason,
        details = refused.details,
        alsoBlock = refused.alsoBlock,
        error = refused.error,
        refusedMeanwhile = null,
    )

/**
 * Reports [reportedUid] to the moderators, from the ⋮ menu on their profile or in a conversation,
 * and blocks them too unless the user unticks it.
 *
 * The report and the block are separate writes: the report is sent first, and if the block fails it
 * stays sent and the user is told ([ReportOutcome.SENT_BLOCK_FAILED]). Both are queued like the
 * rest of the app's writes, so they work offline. A report the server refuses later reopens the
 * dialog with the text sent and why. A user already blocked isn't offered to block again.
 *
 * @param context where the report is made from, such as the conversation, kept with the report.
 */
class ReportViewModel(
    private val reportedUid: String,
    private val context: ReportContext?,
    private val safetyRepository: SafetyRepository,
) : ViewModel() {

  private val _uiState = MutableStateFlow(ReportUiState())
  val uiState: StateFlow<ReportUiState> = _uiState.asStateFlow()

  // Each send's id, for a late refusal to find whether its report is still the one sending.
  private val sendIds = AtomicLong()

  init {
    viewModelScope.launch {
      // If the blocks can't be read, Also block stays offered: blocking again is harmless.
      attempt {
        safetyRepository.observeBlocked().collect { blocked ->
          _uiState.update { it.copy(alreadyBlocked = reportedUid in blocked) }
        }
      }
    }
  }

  /** Opens the dialog, with what was typed before a failure or a Cancel still there. */
  fun open() {
    _uiState.update { it.copy(isOpen = true) }
  }

  /**
   * Closes the dialog, keeping what was typed. Ignored while sending. An earlier report refused
   * while a later one failed to send opens instead.
   */
  fun close() {
    _uiState.update {
      when {
        it.isSending -> it
        it.refusedMeanwhile != null -> it.reopenedWith(it.refusedMeanwhile)
        else -> it.copy(isOpen = false, error = null)
      }
    }
  }

  fun selectReason(reason: ReportReason) {
    _uiState.update { if (it.isSending) it else it.copy(reason = reason) }
  }

  fun updateDetails(details: String) {
    _uiState.update { if (it.isSending) it else it.copy(details = details) }
  }

  fun setAlsoBlock(alsoBlock: Boolean) {
    _uiState.update { if (it.isSending) it else it.copy(alsoBlock = alsoBlock) }
  }

  /**
   * Sends the report, then blocks the user if [ReportUiState.alsoBlock]. Ignored until
   * [ReportUiState.canSend]. Once sent, the dialog closes and is emptied for a next report.
   */
  fun send() {
    val state = _uiState.value
    val reason = state.reason
    if (!state.canSend || reason == null) return
    val report = Report(reportedUid, reason, state.details, context)
    val sendId = sendIds.incrementAndGet()
    _uiState.update { it.copy(isSending = true, sendingId = sendId, error = null) }
    viewModelScope.launch {
      // Set by a refusal that arrives before report() returns, which then must not go on.
      val refused = AtomicBoolean(false)
      val sent = attempt {
        safetyRepository.report(report) { exception ->
          refused.set(true)
          onReportRefused(
              sendId,
              RefusedReport(reason, report.details, state.alsoBlock, exception.toAppError()),
          )
        }
      }
      sent.onFailure { exception ->
        _uiState.update {
          it.copy(isSending = false, sendingId = null, error = exception.toAppError())
        }
        return@launch
      }
      if (refused.get()) return@launch
      val outcome =
          if (!state.alsoBlock || state.alreadyBlocked) ReportOutcome.SENT
          else {
            attempt { safetyRepository.block(reportedUid, onWriteFailure = ::onBlockRefused) }
                .fold({ ReportOutcome.SENT_AND_BLOCKED }, { ReportOutcome.SENT_BLOCK_FAILED })
          }
      _uiState.update { current ->
        val done = ReportUiState(alreadyBlocked = current.alreadyBlocked, outcome = outcome)
        // An earlier report refused meanwhile opens now, with this one's outcome said too.
        current.refusedMeanwhile?.let(done::reopenedWith) ?: done
      }
    }
  }

  /** Tells that the screen has said [ReportUiState.outcome]. */
  fun outcomeShown() {
    _uiState.update { it.copy(outcome = null) }
  }

  /**
   * The server refused the report sent as [sendId], on any thread. The dialog opens again with what
   * was sent, replacing a draft closed without sending. While another report is sending, this one
   * waits for it to finish, so the form being sent isn't changed. While the dialog is open on
   * another draft, only the error shows, so what is being typed isn't lost.
   */
  private fun onReportRefused(sendId: Long, refused: RefusedReport) {
    _uiState.update {
      when {
        it.isSending && it.sendingId != sendId -> it.copy(refusedMeanwhile = refused)
        it.isOpen && !it.isSending -> it.copy(error = refused.error)
        else -> it.reopenedWith(refused)
      }
    }
  }

  /** The server refused the block after it was queued: the report itself was sent. */
  private fun onBlockRefused(exception: Exception) {
    // Logs an unrecognised failure: the outcome says enough to the user.
    exception.toAppError()
    _uiState.update { it.copy(outcome = ReportOutcome.SENT_BLOCK_FAILED) }
  }
}
