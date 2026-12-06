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
 */
data class WalletUiState(
    val savedAddress: String? = null,
    val connectedAddress: String? = null,
    val isSaving: Boolean = false,
    val error: AppError? = null,
    val isLocked: Boolean = false,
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

  init {
    viewModelScope.launch {
      try {
        profileRepository.observeProfile(uid).collect { user ->
          _uiState.update { it.copy(savedAddress = user?.walletAddress) }
        }
      } catch (e: Exception) {
        if (e is CancellationException) throw e
        // The screen still works from the connection; the address just shows as not saved.
        _uiState.update { it.copy(savedAddress = null) }
      }
    }
    viewModelScope.launch {
      connection.address.collect { address ->
        _uiState.update { it.copy(connectedAddress = address) }
        if (address != null) saveIfNew(address)
      }
    }
  }

  /** Saves the connected wallet again after a failed save. */
  fun retry() {
    _uiState.value.connectedAddress?.let { save(it) }
  }

  /**
   * Removes the wallet from the profile, then ends the WalletConnect session if there is one. If
   * the removal is refused (a funded booking, offline), the wallet stays connected so the user can
   * try again.
   */
  fun disconnect() {
    if (_uiState.value.isSaving) return
    viewModelScope.launch {
      val removed = _uiState.value.savedAddress == null || change(null)
      // A wallet saved on another device, or before the app restarted, has no session here: there
      // is nothing to end, and AppKit would answer with an error the user can't act on.
      if (!removed || _uiState.value.connectedAddress == null) return@launch
      connection.disconnect().onFailure { failure ->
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
    viewModelScope.launch { change(address) }
  }

  /** Saves [address] (null removes it) and returns whether it worked, showing why when not. */
  private suspend fun change(address: String?): Boolean {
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
    return result.isSuccess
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
