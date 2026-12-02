// Co-authored-by: Claude Opus 5.5
// Co-authored-by: Copilot (Auto)
package com.android.polybazaar.auth.ui

import androidx.activity.OnBackPressedDispatcher
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.android.polybazaar.R
import com.android.polybazaar.auth.model.AuthRepository
import com.android.polybazaar.auth.model.User
import com.android.polybazaar.auth.viewmodel.RESEND_COOLDOWN_SECONDS
import com.android.polybazaar.auth.viewmodel.VerifyEmailUiState
import com.android.polybazaar.auth.viewmodel.VerifyEmailViewModel
import com.android.polybazaar.error.model.AppError
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class VerifyEmailScreenTest {

  @get:Rule val composeTestRule = createComposeRule()
  private val context = ApplicationProvider.getApplicationContext<android.content.Context>()

  private val email = "ada@epfl.ch"

  private fun setContent(
      uiState: VerifyEmailUiState = VerifyEmailUiState(),
      onCheckVerified: () -> Unit = {},
      onResend: () -> Unit = {},
      onUseAnotherAccount: () -> Unit = {},
  ) {
    composeTestRule.setContent {
      VerifyEmailContent(
          uiState = uiState,
          email = email,
          onCheckVerified = onCheckVerified,
          onResend = onResend,
          onUseAnotherAccount = onUseAnotherAccount,
      )
    }
  }

  @Test
  fun displaysEmailAndEnabledButtons() {
    setContent()

    composeTestRule.onNodeWithTag(VerifyEmailScreenTags.SCREEN).assertIsDisplayed()
    composeTestRule.onNodeWithTag(VerifyEmailScreenTags.EMAIL_TEXT).assertTextEquals(email)
    composeTestRule.onNodeWithTag(VerifyEmailScreenTags.CHECK_BUTTON).assertIsEnabled()
    composeTestRule
        .onNodeWithTag(VerifyEmailScreenTags.RESEND_BUTTON)
        .assertIsEnabled()
        .assert(hasText(context.getString(R.string.verify_email_resend)))
    composeTestRule.onNodeWithTag(VerifyEmailScreenTags.ERROR_MESSAGE).assertDoesNotExist()
  }

  @Test
  fun buttons_callTheirCallbacks() {
    var checks = 0
    var resends = 0
    setContent(onCheckVerified = { checks++ }, onResend = { resends++ })

    composeTestRule.onNodeWithTag(VerifyEmailScreenTags.CHECK_BUTTON).performClick()
    composeTestRule.onNodeWithTag(VerifyEmailScreenTags.RESEND_BUTTON).performClick()

    assertEquals(1, checks)
    assertEquals(1, resends)
  }

  @Test
  fun backArrowAndUseAnotherAccountLink_callOnUseAnotherAccount() {
    var exits = 0
    setContent(onUseAnotherAccount = { exits++ })

    composeTestRule.onNodeWithTag(VerifyEmailScreenTags.BACK_BUTTON).performClick()
    composeTestRule.onNodeWithTag(VerifyEmailScreenTags.USE_ANOTHER_ACCOUNT_LINK).performClick()

    assertEquals(2, exits)
  }

  @Test
  fun duringCooldown_resendIsDisabledAndShowsSecondsLeft() {
    var resent = false
    setContent(
        uiState = VerifyEmailUiState(resendCooldownSeconds = 42),
        onResend = { resent = true },
    )

    composeTestRule
        .onNodeWithTag(VerifyEmailScreenTags.RESEND_BUTTON)
        .assertIsNotEnabled()
        .assert(hasText(context.getString(R.string.verify_email_resend_cooldown, 42)))
        .performClick()

    assertFalse(resent)
    composeTestRule.onNodeWithTag(VerifyEmailScreenTags.CHECK_BUTTON).assertIsEnabled()
  }

  @Test
  fun whileLoading_bothButtonsAreDisabled() {
    setContent(uiState = VerifyEmailUiState(isLoading = true))

    composeTestRule.onNodeWithTag(VerifyEmailScreenTags.CHECK_BUTTON).assertIsNotEnabled()
    composeTestRule.onNodeWithTag(VerifyEmailScreenTags.RESEND_BUTTON).assertIsNotEnabled()
  }

  @Test
  fun onceVerified_resendIsDisabled() {
    var resent = false
    setContent(uiState = VerifyEmailUiState(isVerified = true), onResend = { resent = true })

    composeTestRule
        .onNodeWithTag(VerifyEmailScreenTags.RESEND_BUTTON)
        .assertIsNotEnabled()
        .performClick()

    assertFalse(resent)
  }

  @Test
  fun errorMessage_isDisplayedWhenPresent() {
    setContent(uiState = VerifyEmailUiState(error = AppError.NETWORK))

    composeTestRule
        .onNodeWithTag(VerifyEmailScreenTags.ERROR_MESSAGE)
        .assertIsDisplayed()
        .assertTextEquals(context.getString(R.string.error_network))
  }

  @Test
  fun notVerifiedYet_isDisplayedWhenSet() {
    setContent(uiState = VerifyEmailUiState(isNotVerifiedYet = true))

    composeTestRule
        .onNodeWithTag(VerifyEmailScreenTags.ERROR_MESSAGE)
        .assertIsDisplayed()
        .assertTextEquals(context.getString(R.string.verify_email_not_verified_yet))
  }

  @Test
  fun errorAndNotVerifiedYet_showsOnlyTheError() {
    setContent(uiState = VerifyEmailUiState(error = AppError.NETWORK, isNotVerifiedYet = true))

    composeTestRule
        .onNodeWithTag(VerifyEmailScreenTags.ERROR_MESSAGE)
        .assertTextEquals(context.getString(R.string.error_network))
    composeTestRule
        .onNodeWithText(context.getString(R.string.verify_email_not_verified_yet))
        .assertDoesNotExist()
  }

  @Test
  fun screen_failedManualCheck_showsMappedMessageNotTheExceptionText() {
    val repository =
        FakeAuthRepository(refreshUserResult = Result.failure(IllegalStateException("raw text")))
    val viewModel = VerifyEmailViewModel(repository)
    composeTestRule.setContent {
      VerifyEmailScreen(
          verifyEmailViewModel = viewModel,
          email = email,
          onVerified = {},
          onUseAnotherAccount = {},
      )
    }

    composeTestRule.onNodeWithTag(VerifyEmailScreenTags.CHECK_BUTTON).performClick()
    composeTestRule.waitForIdle()

    composeTestRule
        .onNodeWithTag(VerifyEmailScreenTags.ERROR_MESSAGE)
        .assertTextEquals(context.getString(R.string.error_unknown))
    composeTestRule.onNodeWithText("raw text").assertDoesNotExist()
  }

  @Test
  fun screen_checkingAVerifiedEmail_callsOnVerified() {
    val repository =
        FakeAuthRepository(
            refreshUserResult =
                Result.success(
                    User(uid = "user-1", email = email, username = "ada", isEmailVerified = true)
                )
        )
    val viewModel = VerifyEmailViewModel(repository)
    var verified = false
    composeTestRule.setContent {
      VerifyEmailScreen(
          verifyEmailViewModel = viewModel,
          email = email,
          onVerified = { verified = true },
          onUseAnotherAccount = {},
      )
    }

    composeTestRule.onNodeWithTag(VerifyEmailScreenTags.CHECK_BUTTON).performClick()
    composeTestRule.waitForIdle()

    assertTrue(verified)
  }

  @Test
  fun screen_checkingAnUnverifiedEmail_showsErrorAndDoesNotCallOnVerified() {
    val repository =
        FakeAuthRepository(
            refreshUserResult =
                Result.success(
                    User(uid = "user-1", email = email, username = "ada", isEmailVerified = false)
                )
        )
    val viewModel = VerifyEmailViewModel(repository)
    var verified = false
    composeTestRule.setContent {
      VerifyEmailScreen(
          verifyEmailViewModel = viewModel,
          email = email,
          onVerified = { verified = true },
          onUseAnotherAccount = {},
      )
    }

    composeTestRule.onNodeWithTag(VerifyEmailScreenTags.CHECK_BUTTON).performClick()
    composeTestRule.waitForIdle()

    assertFalse(verified)
    composeTestRule
        .onNodeWithTag(VerifyEmailScreenTags.ERROR_MESSAGE)
        .assertIsDisplayed()
        .assertTextEquals(context.getString(R.string.verify_email_not_verified_yet))
  }

  @Test
  fun screen_systemBack_callsOnUseAnotherAccount() {
    val viewModel = VerifyEmailViewModel(FakeAuthRepository())
    var exits = 0
    lateinit var backDispatcher: OnBackPressedDispatcher
    composeTestRule.setContent {
      backDispatcher = LocalOnBackPressedDispatcherOwner.current!!.onBackPressedDispatcher
      VerifyEmailScreen(
          verifyEmailViewModel = viewModel,
          email = email,
          onVerified = {},
          onUseAnotherAccount = { exits++ },
      )
    }

    composeTestRule.runOnIdle { backDispatcher.onBackPressed() }

    assertEquals(1, exits)
  }

  @Test
  fun screen_resending_sendsEmailAndStartsCooldown() {
    val repository = FakeAuthRepository()
    val viewModel = VerifyEmailViewModel(repository, initialCooldownSeconds = 0)
    composeTestRule.setContent {
      VerifyEmailScreen(
          verifyEmailViewModel = viewModel,
          email = email,
          onVerified = {},
          onUseAnotherAccount = {},
      )
    }

    composeTestRule.onNodeWithTag(VerifyEmailScreenTags.RESEND_BUTTON).performClick()
    composeTestRule.waitForIdle()

    assertEquals(1, repository.sendVerificationEmailCalls)
    composeTestRule
        .onNodeWithTag(VerifyEmailScreenTags.RESEND_BUTTON)
        .assertIsNotEnabled()
        .assert(
            hasText(
                context.getString(R.string.verify_email_resend_cooldown, RESEND_COOLDOWN_SECONDS)
            )
        )
  }

  private class FakeAuthRepository(
      private val refreshUserResult: Result<User> =
          Result.failure(IllegalStateException("Not used"))
  ) : AuthRepository {
    var sendVerificationEmailCalls = 0

    override suspend fun signIn(email: String, password: String): Result<User> =
        Result.failure(IllegalStateException("Not used"))

    override suspend fun signUp(email: String, password: String, username: String): Result<User> =
        Result.failure(IllegalStateException("Not used"))

    override suspend fun signOut() {}

    override suspend fun getCurrentUser(): User = throw IllegalStateException("Not used")

    override suspend fun sendVerificationEmail(): Result<Unit> {
      sendVerificationEmailCalls++
      return Result.success(Unit)
    }

    override suspend fun refreshUser(): Result<User> = refreshUserResult

    override suspend fun confirmPasswordReset(code: String, newPassword: String): Result<Unit> =
        Result.failure(IllegalStateException("Not used"))

    override suspend fun sendPasswordResetEmail(email: String): Result<Unit> =
        Result.failure(IllegalStateException("Not used"))
  }
}
