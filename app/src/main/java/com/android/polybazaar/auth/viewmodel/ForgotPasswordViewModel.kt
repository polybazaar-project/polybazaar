// Co-authored-by: Claude Code (Claude Opus 5.5)
package com.android.polybazaar.auth.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.android.polybazaar.auth.model.AuthRepository
import com.android.polybazaar.error.model.AppError
import com.android.polybazaar.error.model.toAppError
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * State of the forgot password screen.
 *
 * @property email the address typed by the user, as typed.
 * @property isLoading true while a reset request is in flight.
 * @property emailSent true once a reset link was requested for [email]. The screen shows the same
 *   neutral confirmation whether or not the address has an account.
 * @property error why the last request failed, or null. The screen picks the message to show.
 * @property resendCooldownSeconds seconds left before another link can be sent to [email], 0 when
 *   it can be sent now (#186).
 */
data class ForgotPasswordUiState(
    val email: String = "",
    val isLoading: Boolean = false,
    val emailSent: Boolean = false,
    val error: AppError? = null,
    val resendCooldownSeconds: Int = 0,
)

/**
 * Sends a password reset link to the email address the user enters. After a link is sent, another
 * one to the same address waits [RESEND_COOLDOWN_SECONDS], as on Verify email.
 */
class ForgotPasswordViewModel(private val authRepository: AuthRepository) : ViewModel() {

  private val _uiState = MutableStateFlow(ForgotPasswordUiState())
  val uiState: StateFlow<ForgotPasswordUiState> = _uiState.asStateFlow()

  /** The trimmed address the cooldown is for, and the job counting it down. */
  private var cooldownEmail: String? = null
  private var cooldownJob: Job? = null

  /**
   * Updates the email and clears the result of the previous request, which was for another one.
   * Another address ends the cooldown, since no link was sent to it; spaces around the same one do
   * not.
   */
  fun onEmailChange(email: String) {
    val endsCooldown = email.trim() != cooldownEmail
    if (endsCooldown) stopCooldown()
    _uiState.update {
      it.copy(
          email = email,
          emailSent = false,
          error = null,
          resendCooldownSeconds = if (endsCooldown) 0 else it.resendCooldownSeconds,
      )
    }
  }

  /**
   * Requests a reset link for the current email. Ignored while a request is already in flight, or
   * during the cooldown after a link was sent. A blank email is rejected locally with
   * [AppError.INVALID_EMAIL], without calling the repository. If the email changes before the
   * request finishes, its result is dropped: it was for another one.
   */
  fun sendResetLink() {
    if (_uiState.value.isLoading || _uiState.value.resendCooldownSeconds > 0) return
    val email = _uiState.value.email.trim()
    if (email.isBlank()) {
      _uiState.update { it.copy(error = AppError.INVALID_EMAIL) }
      return
    }
    _uiState.update { it.copy(isLoading = true, emailSent = false, error = null) }
    viewModelScope.launch {
      authRepository
          .sendPasswordResetEmail(email)
          .fold(
              onSuccess = {
                val current = _uiState.value.email.trim() == email
                _uiState.update {
                  if (current) {
                    it.copy(
                        isLoading = false,
                        emailSent = true,
                        resendCooldownSeconds = RESEND_COOLDOWN_SECONDS,
                    )
                  } else {
                    it.copy(isLoading = false)
                  }
                }
                if (current) startCooldown(email)
              },
              onFailure = { exception ->
                val error = exception.toAppError()
                _uiState.update {
                  if (it.email.trim() == email) it.copy(isLoading = false, error = error)
                  else it.copy(isLoading = false)
                }
              },
          )
    }
  }

  private fun startCooldown(email: String) {
    cooldownEmail = email
    cooldownJob = viewModelScope.launch {
      while (_uiState.value.resendCooldownSeconds > 0) {
        delay(1_000)
        _uiState.update { it.copy(resendCooldownSeconds = it.resendCooldownSeconds - 1) }
      }
      cooldownEmail = null
    }
  }

  private fun stopCooldown() {
    cooldownJob?.cancel()
    cooldownJob = null
    cooldownEmail = null
  }
}
