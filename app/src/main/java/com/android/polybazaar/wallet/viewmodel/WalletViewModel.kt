// Co-authored-by: Claude Code (Claude Opus 5.5)
package com.android.polybazaar.wallet.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.android.polybazaar.error.model.AppError
import com.android.polybazaar.error.model.attempt
import com.android.polybazaar.error.model.toAppError
import com.android.polybazaar.profile.model.ProfileRepository
import com.android.polybazaar.wallet.model.WalletConnection
import com.android.polybazaar.wallet.model.WalletLockedException
import com.android.polybazaar.wallet.model.WalletRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout

/**
 * What the wallet screen shows.
 *
 * @property savedAddress the wallet on the user's profile, the one the escrow pays and checks.
 * @property connectedAddress the wallet connected through WalletConnect right now, or null.
 * @property isSaving a save or a removal is running.
 * @property error why the last save or removal failed, or null.
 * @property isLocked the last change was refused because a booking still has USDC in the escrow.
 * @property canRetry [WalletViewModel.retry] would repeat what failed: the save, the removal or
 *   ending the session. False when locked, which retrying can't change.
 */
data class WalletUiState(
    val savedAddress: String? = null,
    val connectedAddress: String? = null,
    val isSaving: Boolean = false,
    val error: AppError? = null,
    val isLocked: Boolean = false,
    val canRetry: Boolean = false,
)

/**
 * Connects the user's own wallet for USDC payments (#558): the wallet they connect becomes the one
 * on their profile, and disconnecting removes it.
 *
 * Saving is automatic: connecting a wallet is the user saying "use this one". A save that fails
 * keeps the old address on the profile and offers [retry].
 */
class WalletViewModel(
    private val uid: String,
    profileRepository: ProfileRepository,
    private val walletRepository: WalletRepository,
    private val connection: WalletConnection,
) : ViewModel() {

  private val _uiState = MutableStateFlow(WalletUiState())
  val uiState: StateFlow<WalletUiState> = _uiState.asStateFlow()

  // Whether the profile answered once. AppKit's session outlives the screen, so on a second open
  // the connected wallet is known before Firestore answers: saving then would rewrite the saved
  // wallet, and be refused while it is locked (see the review of #574).
  private val profileLoaded = MutableStateFlow(false)

  // What [retry] repeats: the save or the removal that failed, not always a save.
  private var failedAction: (() -> Unit)? = null

  init {
    viewModelScope.launch {
      try {
        profileRepository.observeProfile(uid).collect { user ->
          _uiState.update { it.copy(savedAddress = user?.walletAddress) }
          profileLoaded.value = true
        }
      } catch (e: Exception) {
        if (e is CancellationException) throw e
        // The screen still works from the connection; the address just shows as not saved.
        _uiState.update { it.copy(savedAddress = null) }
        profileLoaded.value = true
      }
    }
    viewModelScope.launch {
      connection.address.collect { address ->
        _uiState.update { it.copy(connectedAddress = address) }
        if (address != null) {
          // Compare with the saved wallet only once it is known.
          profileLoaded.first { it }
          saveIfNew(address)
        }
      }
    }
  }

  /** Repeats the save or the removal that failed. */
  fun retry() {
    failedAction?.invoke()
  }

  /**
   * Removes the wallet from the profile, then ends the WalletConnect session if there is one. If
   * the removal is refused (a funded booking, offline), the wallet stays connected so the user can
   * try again. A connected wallet that isn't the saved one only disconnects: the saved one stays on
   * the profile.
   */
  fun disconnect() {
    val state = _uiState.value
    if (state.isSaving) return
    // Removing is for the wallet the user disconnects, or the saved one when none is connected
    // (#636's "Remove"). Another one connected (its save failed) must not take the saved one along.
    val removesSaved =
        state.savedAddress != null &&
            (state.connectedAddress == null ||
                state.savedAddress.equals(state.connectedAddress, ignoreCase = true))
    viewModelScope.launch {
      val removed = !removesSaved || change(null) { disconnect() }
      // A wallet saved on another device, or before the app restarted, has no session here: there
      // is nothing to end, and AppKit would answer with an error the user can't act on.
      if (!removed || _uiState.value.connectedAddress == null) return@launch
      connection
          .disconnect()
          // Retry ends the session again. The wallet is already off the profile, so the second
          // disconnect() skips the removal (removesSaved is false) and doesn't repeat an older
          // save.
          .onSuccess { setFailedAction(null) }
          .onFailure { failure ->
            setFailedAction { disconnect() }
            _uiState.update { it.copy(error = failure.toAppError()) }
          }
    }
  }

  /** Hides the last error. */
  fun dismissError() {
    _uiState.update { it.copy(error = null, isLocked = false) }
  }

  // Compared ignoring case: the same address may come back checksummed from another wallet.
  private fun saveIfNew(address: String) {
    if (!address.equals(_uiState.value.savedAddress, ignoreCase = true)) save(address)
  }

  private fun save(address: String) {
    if (_uiState.value.isSaving) return
    viewModelScope.launch { change(address) { save(address) } }
  }

  /**
   * Saves [address] (null removes it) and returns whether it worked, showing why when not. [retry]
   * then runs [again].
   */
  private suspend fun change(address: String?, again: () -> Unit): Boolean {
    _uiState.update { it.copy(isSaving = true, error = null, isLocked = false) }
    // A write Firestore queues offline would never answer: give up and say so instead.
    val result = attempt {
      withTimeout(SAVE_TIMEOUT_MS) { walletRepository.saveWalletAddress(uid, address) }
    }
        .mapCatching { it.getOrThrow() }
    _uiState.update { state ->
      val failure = result.exceptionOrNull()
      state.copy(
          isSaving = false,
          // The profile listener will confirm it too; set now so the screen doesn't flicker.
          savedAddress = if (failure == null) address else state.savedAddress,
          error = failure?.let(::errorOf),
          isLocked = failure is WalletLockedException,
      )
    }
    setFailedAction(if (result.isSuccess) null else again)
    return result.isSuccess
  }

  /**
   * Keeps what [retry] repeats, and tells the screen whether there is one, so it shows Retry
   * exactly when retrying does something (review of #636: the screen used to guess it from the
   * addresses).
   */
  private fun setFailedAction(action: (() -> Unit)?) {
    failedAction = action
    _uiState.update { it.copy(canRetry = action != null && !it.isLocked) }
  }

  private companion object {
    // Long enough for a slow network, short enough not to leave "Saving…" on screen.
    const val SAVE_TIMEOUT_MS = 15_000L

    fun errorOf(failure: Throwable): AppError =
        when (failure) {
          is WalletLockedException -> AppError.PERMISSION_DENIED
          is TimeoutCancellationException -> AppError.NETWORK
          else -> failure.toAppError()
        }
  }
}
