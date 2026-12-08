// Co-authored-by: Claude Code (Claude Opus 5.5)
package com.android.polybazaar.safety.viewmodel

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.android.polybazaar.booking.model.Booking
import com.android.polybazaar.booking.model.BookingRepository
import com.android.polybazaar.booking.model.BookingStatus
import com.android.polybazaar.error.model.AppError
import com.android.polybazaar.error.model.attempt
import com.android.polybazaar.error.model.toAppError
import com.android.polybazaar.safety.model.SafetyRepository
import java.time.LocalDate
import java.time.ZoneOffset
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * State of the Block or Unblock item for one other user.
 *
 * @property isBlocked whether the signed-in user blocked them, or null until known; the menu offers
 *   neither Block nor Unblock until then.
 * @property loadFailed whether finding out failed: the ⋮ button then tries again instead of opening
 *   the menu.
 * @property confirmingBlock the open confirmation dialog, or null when none is open.
 * @property isWorking true from the confirmation until the block and its booking changes are
 *   queued, so a second tap does nothing.
 * @property error why the user's last block or unblock failed, to show once.
 */
data class BlockUserUiState(
    val isBlocked: Boolean? = null,
    val loadFailed: Boolean = false,
    val confirmingBlock: BlockConfirmation? = null,
    val isWorking: Boolean = false,
    val error: AppError? = null,
)

/**
 * The confirmation asked before blocking.
 *
 * @property hasConfirmedBooking whether the two have a confirmed booking still under way: blocking
 *   stops their messages, so the dialog warns that they can't arrange the handover or return.
 */
data class BlockConfirmation(val hasConfirmedBooking: Boolean)

/**
 * Blocks and unblocks [otherUid] for the signed-in user, from the ⋮ menu of their profile or of a
 * conversation with them.
 *
 * A block works both ways and stops new requests, so once they are blocked, their requests still
 * waiting on my listings are declined and mine still waiting on theirs withdrawn. Confirmed
 * bookings carry on. This runs whenever the screen finds them blocked, not only right after
 * blocking, so requests left open because the bookings couldn't be read are closed the next time it
 * opens. Like the block itself, those changes are queued without waiting for the server.
 *
 * @param today the UTC day, the one the security rules get from `request.time`: a request whose
 *   days are all past can't be declined or withdrawn, so it is left alone.
 */
class BlockUserViewModel(
    private val otherUid: String,
    private val safetyRepository: SafetyRepository,
    private val bookingRepository: BookingRepository,
    private val today: () -> LocalDate = { LocalDate.now(ZoneOffset.UTC) },
) : ViewModel() {

  private val _uiState = MutableStateFlow(BlockUserUiState())
  val uiState: StateFlow<BlockUserUiState> = _uiState.asStateFlow()

  // Whether the waiting requests were closed since this screen found them blocked.
  private var requestsClosed = false

  init {
    observeBlocked()
  }

  /** Tries again to find out whether they are blocked, after [BlockUserUiState.loadFailed]. */
  fun retryLoad() {
    if (!_uiState.value.loadFailed) return
    _uiState.update { it.copy(loadFailed = false) }
    observeBlocked()
  }

  private fun observeBlocked() {
    viewModelScope.launch {
      try {
        safetyRepository.observeBlocked().collect { blocked ->
          val isBlocked = otherUid in blocked
          _uiState.update { it.copy(isBlocked = isBlocked) }
          if (!isBlocked) requestsClosed = false
          else if (!requestsClosed) {
            requestsClosed = true
            closeWaitingRequests()
          }
        }
      } catch (exception: Exception) {
        if (exception is CancellationException) throw exception
        // Unknown, so the menu offers neither item rather than the wrong one. Not an error dialog:
        // the user didn't do anything yet.
        _uiState.update { it.copy(isBlocked = null, loadFailed = true) }
      }
    }
  }

  /**
   * Opens the confirmation, warning about a confirmed booking under way when there is one. If the
   * bookings can't be read, the dialog opens without the warning rather than not at all.
   */
  fun requestBlock() {
    val state = _uiState.value
    if (state.isBlocked != false || state.confirmingBlock != null || state.isWorking) return
    viewModelScope.launch {
      val hasConfirmedBooking = attempt {
        bookingsWithOther().any(::isUnderWay)
      }
          .getOrDefault(false)
      _uiState.update { it.copy(confirmingBlock = BlockConfirmation(hasConfirmedBooking)) }
    }
  }

  fun dismissBlock() {
    _uiState.update { it.copy(confirmingBlock = null) }
  }

  /**
   * Blocks [otherUid]. A block refused now or by the server later shows as
   * [BlockUserUiState.error]. The waiting requests are closed once the block shows in
   * [SafetyRepository.observeBlocked].
   */
  fun confirmBlock() {
    if (_uiState.value.confirmingBlock == null || _uiState.value.isWorking) return
    _uiState.update { it.copy(confirmingBlock = null, isWorking = true) }
    viewModelScope.launch {
      attempt { safetyRepository.block(otherUid, onWriteFailure = ::onWriteFailure) }
          .onFailure { failure -> _uiState.update { it.copy(error = failure.toAppError()) } }
      _uiState.update { it.copy(isWorking = false) }
    }
  }

  fun unblock() {
    if (_uiState.value.isBlocked != true || _uiState.value.isWorking) return
    viewModelScope.launch {
      attempt {
        safetyRepository.unblock(otherUid, onWriteFailure = ::onWriteFailure)
      }
          .onFailure { failure -> _uiState.update { it.copy(error = failure.toAppError()) } }
    }
  }

  fun dismissError() {
    _uiState.update { it.copy(error = null) }
  }

  /**
   * Declines their waiting requests on my listings and withdraws mine on theirs. A failure isn't
   * shown: the block itself went through, and the next time this screen finds them blocked it tries
   * again.
   */
  private fun closeWaitingRequests() {
    viewModelScope.launch {
      attempt {
        bookingsWithOther().filter(::canStillBeAnswered).forEach { booking ->
          if (booking.renterUid == otherUid) bookingRepository.declineBooking(booking.id)
          else bookingRepository.withdrawBooking(booking.id)
        }
      }
          .onFailure { Log.w(TAG, "Couldn't close the requests waiting with a blocked user", it) }
    }
  }

  /** My bookings with [otherUid]: their requests on my listings, and mine on theirs. */
  private suspend fun bookingsWithOther(): List<Booking> =
      bookingRepository.getBookingsForLender().filter { it.renterUid == otherUid } +
          bookingRepository.getBookingsForRenter().filter { it.lenderUid == otherUid }

  /** Confirmed and not finished: the lender hasn't confirmed the return yet. */
  private fun isUnderWay(booking: Booking): Boolean =
      booking.status == BookingStatus.CONFIRMED && !booking.lenderReturnConfirmed

  /** Waiting, and with a day still to come: the rules refuse answering one whose days are past. */
  private fun canStillBeAnswered(booking: Booking): Boolean {
    val lastDay = booking.days.maxOrNull() ?: return false
    return booking.status == BookingStatus.REQUESTED && !lastDay.isBefore(today())
  }

  private companion object {
    const val TAG = "BlockUserViewModel"
  }

  // A Firestore background thread may call this: update is thread-safe.
  private fun onWriteFailure(exception: Exception) {
    _uiState.update { it.copy(error = exception.toAppError()) }
  }
}
