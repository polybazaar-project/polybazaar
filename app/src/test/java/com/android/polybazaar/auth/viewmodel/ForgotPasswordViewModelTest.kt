// Co-authored-by: Claude Code (Claude Opus 5.5)
package com.android.polybazaar.auth.viewmodel

import com.android.polybazaar.auth.model.FakeAuthRepository
import com.android.polybazaar.error.model.AppError
import com.android.polybazaar.error.model.AppException
import com.google.firebase.FirebaseNetworkException
import com.google.firebase.FirebaseTooManyRequestsException
import com.google.firebase.auth.FirebaseAuthInvalidCredentialsException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ForgotPasswordViewModelTest {

  private val testDispatcher = StandardTestDispatcher()
  private lateinit var repository: FakeAuthRepository
  private lateinit var viewModel: ForgotPasswordViewModel

  @Before
  fun setUp() {
    Dispatchers.setMain(testDispatcher)
    repository = FakeAuthRepository()
    viewModel = ForgotPasswordViewModel(repository)
  }

  @After
  fun tearDown() {
    Dispatchers.resetMain()
  }

  @Test
  fun initialState_isEmptyAndIdle() {
    assertEquals(ForgotPasswordUiState(), viewModel.uiState.value)
    assertEquals("", viewModel.uiState.value.email)
    assertFalse(viewModel.uiState.value.isLoading)
    assertFalse(viewModel.uiState.value.emailSent)
    assertNull(viewModel.uiState.value.error)
  }

  @Test
  fun onEmailChange_storesEmailAsTyped() {
    viewModel.onEmailChange("  user@example.com ")

    assertEquals("  user@example.com ", viewModel.uiState.value.email)
    assertTrue(repository.resetEmails.isEmpty())
  }

  @Test
  fun sendResetLink_sendsTrimmedEmailAndMarksEmailSent() = runTest {
    viewModel.onEmailChange("  user@example.com\n")

    viewModel.sendResetLink()
    testDispatcher.scheduler.advanceUntilIdle()

    assertEquals(listOf("user@example.com"), repository.resetEmails)
    assertEquals(
        ForgotPasswordUiState(email = "  user@example.com\n", emailSent = true),
        viewModel.uiState.value,
    )
  }

  @Test
  fun sendResetLink_showsLoadingWhileRequestIsPending() = runTest {
    val gate = CompletableDeferred<Result<Unit>>()
    repository.resetEmailGate = gate
    viewModel.onEmailChange("user@example.com")

    viewModel.sendResetLink()
    testDispatcher.scheduler.runCurrent()

    assertTrue(viewModel.uiState.value.isLoading)
    assertFalse(viewModel.uiState.value.emailSent)
    assertNull(viewModel.uiState.value.error)

    gate.complete(Result.success(Unit))
    testDispatcher.scheduler.advanceUntilIdle()

    assertFalse(viewModel.uiState.value.isLoading)
    assertTrue(viewModel.uiState.value.emailSent)
  }

  @Test
  fun sendResetLink_isIgnoredWhileARequestIsInFlight() = runTest {
    val gate = CompletableDeferred<Result<Unit>>()
    repository.resetEmailGate = gate
    viewModel.onEmailChange("user@example.com")

    viewModel.sendResetLink()
    testDispatcher.scheduler.runCurrent()
    viewModel.sendResetLink()
    viewModel.sendResetLink()
    testDispatcher.scheduler.runCurrent()
    gate.complete(Result.success(Unit))
    testDispatcher.scheduler.advanceUntilIdle()

    assertEquals(listOf("user@example.com"), repository.resetEmails)
    assertTrue(viewModel.uiState.value.emailSent)
  }

  @Test
  fun sendResetLink_canBeSentAgainAfterTheFirstRequestCompletes() = runTest {
    viewModel.onEmailChange("user@example.com")
    viewModel.sendResetLink()
    testDispatcher.scheduler.advanceUntilIdle()

    viewModel.sendResetLink()
    testDispatcher.scheduler.advanceUntilIdle()

    assertEquals(listOf("user@example.com", "user@example.com"), repository.resetEmails)
    assertTrue(viewModel.uiState.value.emailSent)
    assertFalse(viewModel.uiState.value.isLoading)
  }

  @Test
  fun sendResetLink_exposesTheAppErrorOfEachFailure() = runTest {
    val expected =
        mapOf(
            AppException(AppError.INVALID_EMAIL) to AppError.INVALID_EMAIL,
            FirebaseAuthInvalidCredentialsException("ERROR_INVALID_EMAIL", "Bad") to
                AppError.INVALID_EMAIL,
            FirebaseNetworkException("Offline") to AppError.NETWORK,
            FirebaseTooManyRequestsException("Blocked") to AppError.TOO_MANY_REQUESTS,
            IllegalStateException("Firebase exploded") to AppError.UNKNOWN,
        )
    viewModel.onEmailChange("user@example.com")

    for ((exception, error) in expected) {
      repository.resetEmailResult = Result.failure(exception)

      viewModel.sendResetLink()
      testDispatcher.scheduler.advanceUntilIdle()

      assertEquals(
          "exception $exception",
          ForgotPasswordUiState(email = "user@example.com", error = error),
          viewModel.uiState.value,
      )
    }
  }

  @Test
  fun sendResetLink_withBlankEmail_setsInvalidEmailWithoutCallingRepository() = runTest {
    for (input in listOf("", "   ", "\n\t")) {
      viewModel.onEmailChange(input)

      viewModel.sendResetLink()
      testDispatcher.scheduler.advanceUntilIdle()

      assertTrue("input \"$input\"", repository.resetEmails.isEmpty())
      assertEquals("input \"$input\"", AppError.INVALID_EMAIL, viewModel.uiState.value.error)
      assertFalse("input \"$input\"", viewModel.uiState.value.isLoading)
      assertFalse("input \"$input\"", viewModel.uiState.value.emailSent)
    }
  }

  @Test
  fun sendResetLink_afterBlankEmailError_sendsOnceEmailIsValid() = runTest {
    viewModel.onEmailChange("   ")
    viewModel.sendResetLink()
    testDispatcher.scheduler.advanceUntilIdle()
    assertEquals(AppError.INVALID_EMAIL, viewModel.uiState.value.error)

    viewModel.onEmailChange("user@example.com")
    viewModel.sendResetLink()
    testDispatcher.scheduler.advanceUntilIdle()

    assertEquals(listOf("user@example.com"), repository.resetEmails)
    assertNull(viewModel.uiState.value.error)
    assertTrue(viewModel.uiState.value.emailSent)
  }

  @Test
  fun sendResetLink_afterFailure_clearsPreviousErrorWhenItSucceeds() = runTest {
    repository.resetEmailResult = Result.failure(AppException(AppError.NETWORK))
    viewModel.onEmailChange("user@example.com")
    viewModel.sendResetLink()
    testDispatcher.scheduler.advanceUntilIdle()
    assertEquals(AppError.NETWORK, viewModel.uiState.value.error)

    repository.resetEmailResult = Result.success(Unit)
    viewModel.sendResetLink()
    testDispatcher.scheduler.advanceUntilIdle()

    assertNull(viewModel.uiState.value.error)
    assertTrue(viewModel.uiState.value.emailSent)
  }

  @Test
  fun sendResetLink_clearsPreviousErrorWhileNewRequestIsPending() = runTest {
    repository.resetEmailResult = Result.failure(AppException(AppError.TOO_MANY_REQUESTS))
    viewModel.onEmailChange("user@example.com")
    viewModel.sendResetLink()
    testDispatcher.scheduler.advanceUntilIdle()
    val gate = CompletableDeferred<Result<Unit>>()
    repository.resetEmailGate = gate

    viewModel.sendResetLink()
    testDispatcher.scheduler.runCurrent()

    assertNull(viewModel.uiState.value.error)
    assertTrue(viewModel.uiState.value.isLoading)
    gate.complete(Result.success(Unit))
    testDispatcher.scheduler.advanceUntilIdle()
  }

  @Test
  fun onEmailChange_afterSuccess_clearsEmailSent() = runTest {
    viewModel.onEmailChange("user@example.com")
    viewModel.sendResetLink()
    testDispatcher.scheduler.advanceUntilIdle()

    viewModel.onEmailChange("other@example.com")

    assertEquals(ForgotPasswordUiState(email = "other@example.com"), viewModel.uiState.value)
  }

  @Test
  fun onEmailChange_afterFailure_clearsError() = runTest {
    repository.resetEmailResult = Result.failure(AppException(AppError.INVALID_EMAIL))
    viewModel.onEmailChange("not-an-email")
    viewModel.sendResetLink()
    testDispatcher.scheduler.advanceUntilIdle()

    viewModel.onEmailChange("user@example.com")

    assertEquals(ForgotPasswordUiState(email = "user@example.com"), viewModel.uiState.value)
  }

  @Test
  fun sendResetLink_successForPreviousEmail_isIgnoredAfterEmailChanges() = runTest {
    val gate = CompletableDeferred<Result<Unit>>()
    repository.resetEmailGate = gate
    viewModel.onEmailChange("a@example.com")

    viewModel.sendResetLink()
    testDispatcher.scheduler.runCurrent()
    viewModel.onEmailChange("b@example.com")
    gate.complete(Result.success(Unit))
    testDispatcher.scheduler.advanceUntilIdle()

    assertEquals(ForgotPasswordUiState(email = "b@example.com"), viewModel.uiState.value)
  }

  @Test
  fun sendResetLink_failureForPreviousEmail_isIgnoredAfterEmailChanges() = runTest {
    val gate = CompletableDeferred<Result<Unit>>()
    repository.resetEmailGate = gate
    viewModel.onEmailChange("a@example.com")

    viewModel.sendResetLink()
    testDispatcher.scheduler.runCurrent()
    viewModel.onEmailChange("b@example.com")
    gate.complete(Result.failure(AppException(AppError.INVALID_EMAIL)))
    testDispatcher.scheduler.advanceUntilIdle()

    assertEquals(ForgotPasswordUiState(email = "b@example.com"), viewModel.uiState.value)
  }

  @Test
  fun sendResetLink_success_startsTheCooldown_thatCountsDownToZero() = runTest {
    viewModel.onEmailChange("user@example.com")

    viewModel.sendResetLink()
    testDispatcher.scheduler.runCurrent()

    assertEquals(RESEND_COOLDOWN_SECONDS, viewModel.uiState.value.resendCooldownSeconds)
    testDispatcher.scheduler.advanceTimeBy(18_000L)
    testDispatcher.scheduler.runCurrent()
    assertEquals(RESEND_COOLDOWN_SECONDS - 18, viewModel.uiState.value.resendCooldownSeconds)
    testDispatcher.scheduler.advanceUntilIdle()
    assertEquals(0, viewModel.uiState.value.resendCooldownSeconds)
  }

  @Test
  fun sendResetLink_duringTheCooldown_sendsNothing_untilItEnds() = runTest {
    viewModel.onEmailChange("user@example.com")
    viewModel.sendResetLink()
    testDispatcher.scheduler.runCurrent()
    testDispatcher.scheduler.advanceTimeBy((RESEND_COOLDOWN_SECONDS - 1) * 1_000L)
    testDispatcher.scheduler.runCurrent()

    viewModel.sendResetLink()
    testDispatcher.scheduler.runCurrent()
    assertEquals(listOf("user@example.com"), repository.resetEmails)

    testDispatcher.scheduler.advanceTimeBy(1_000L)
    testDispatcher.scheduler.runCurrent()
    viewModel.sendResetLink()
    testDispatcher.scheduler.runCurrent()
    assertEquals(listOf("user@example.com", "user@example.com"), repository.resetEmails)
  }

  @Test
  fun sendResetLink_failure_startsNoCooldown() = runTest {
    repository.resetEmailResult = Result.failure(AppException(AppError.NETWORK))
    viewModel.onEmailChange("user@example.com")

    viewModel.sendResetLink()
    testDispatcher.scheduler.runCurrent()

    assertEquals(0, viewModel.uiState.value.resendCooldownSeconds)
  }

  @Test
  fun onEmailChange_toAnotherAddress_endsTheCooldown_soALinkCanGoThere() = runTest {
    viewModel.onEmailChange("typo@example.com")
    viewModel.sendResetLink()
    testDispatcher.scheduler.runCurrent()

    viewModel.onEmailChange("user@example.com")
    assertEquals(0, viewModel.uiState.value.resendCooldownSeconds)
    viewModel.sendResetLink()
    testDispatcher.scheduler.runCurrent()

    assertEquals(listOf("typo@example.com", "user@example.com"), repository.resetEmails)
    assertEquals(RESEND_COOLDOWN_SECONDS, viewModel.uiState.value.resendCooldownSeconds)
    // Each address counts its own seconds: one second takes one off the new one.
    testDispatcher.scheduler.advanceTimeBy(1_000L)
    testDispatcher.scheduler.runCurrent()
    assertEquals(RESEND_COOLDOWN_SECONDS - 1, viewModel.uiState.value.resendCooldownSeconds)
  }

  @Test
  fun onEmailChange_deletingACharacterAndTypingItBack_keepsTheCooldown() = runTest {
    viewModel.onEmailChange("user@example.com")
    viewModel.sendResetLink()
    testDispatcher.scheduler.runCurrent()

    viewModel.onEmailChange("user@example.co")
    assertEquals(0, viewModel.uiState.value.resendCooldownSeconds)
    viewModel.onEmailChange("user@example.com")
    viewModel.sendResetLink()
    testDispatcher.scheduler.runCurrent()

    assertEquals(RESEND_COOLDOWN_SECONDS, viewModel.uiState.value.resendCooldownSeconds)
    assertEquals(listOf("user@example.com"), repository.resetEmails)
  }

  @Test
  fun onEmailChange_backToAnAddress_showsItsCooldown_thatKeptCountingMeanwhile() = runTest {
    viewModel.onEmailChange("a@example.com")
    viewModel.sendResetLink()
    testDispatcher.scheduler.runCurrent()

    viewModel.onEmailChange("b@example.com")
    viewModel.sendResetLink()
    testDispatcher.scheduler.runCurrent()
    testDispatcher.scheduler.advanceTimeBy(20_000L)
    testDispatcher.scheduler.runCurrent()

    viewModel.onEmailChange("a@example.com")
    assertEquals(RESEND_COOLDOWN_SECONDS - 20, viewModel.uiState.value.resendCooldownSeconds)
    viewModel.sendResetLink()
    testDispatcher.scheduler.runCurrent()
    assertEquals(listOf("a@example.com", "b@example.com"), repository.resetEmails)

    testDispatcher.scheduler.advanceTimeBy((RESEND_COOLDOWN_SECONDS - 20) * 1_000L)
    testDispatcher.scheduler.runCurrent()
    assertEquals(0, viewModel.uiState.value.resendCooldownSeconds)
    viewModel.sendResetLink()
    testDispatcher.scheduler.runCurrent()
    assertEquals(
        listOf("a@example.com", "b@example.com", "a@example.com"),
        repository.resetEmails,
    )
  }

  @Test
  fun onEmailChange_onlySpacesAroundTheSameAddress_keepsTheCooldown() = runTest {
    viewModel.onEmailChange("user@example.com")
    viewModel.sendResetLink()
    testDispatcher.scheduler.runCurrent()

    viewModel.onEmailChange(" user@example.com ")
    viewModel.sendResetLink()
    testDispatcher.scheduler.runCurrent()

    assertEquals(RESEND_COOLDOWN_SECONDS, viewModel.uiState.value.resendCooldownSeconds)
    assertEquals(listOf("user@example.com"), repository.resetEmails)
  }

  @Test
  fun sendResetLink_successForPreviousEmail_startsNoCooldownForTheNewOne() = runTest {
    val gate = CompletableDeferred<Result<Unit>>()
    repository.resetEmailGate = gate
    viewModel.onEmailChange("a@example.com")
    viewModel.sendResetLink()
    testDispatcher.scheduler.runCurrent()

    viewModel.onEmailChange("b@example.com")
    gate.complete(Result.success(Unit))
    testDispatcher.scheduler.runCurrent()

    assertEquals(0, viewModel.uiState.value.resendCooldownSeconds)
  }
}
