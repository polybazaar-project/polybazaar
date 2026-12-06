// Co-authored-by: Claude Code (Claude Sonnet 5.5, Claude Opus 5.5)
// Co-authored-by: Copilot (Auto)
package com.android.polybazaar.auth.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.android.polybazaar.R
import com.android.polybazaar.auth.model.AuthRules
import com.android.polybazaar.auth.model.EPFL_EMAIL_DOMAIN
import com.android.polybazaar.auth.model.UsernameValidationError
import com.android.polybazaar.auth.model.isEpflEmail
import com.android.polybazaar.auth.viewmodel.AuthUiState
import com.android.polybazaar.auth.viewmodel.AuthViewModel
import com.android.polybazaar.error.ui.message
import com.android.polybazaar.ui.theme.PolyBazaarTheme
import com.android.polybazaar.ui.theme.appCaption
import com.android.polybazaar.ui.theme.appIntro

object CreateAccountScreenTags {
  const val SCREEN = "create_account_screen"
  const val BACK_BUTTON = "create_account_back_button"
  const val USERNAME_FIELD = "create_account_username_field"
  const val USERNAME_INVALID_MESSAGE = "create_account_username_invalid_message"
  const val EMAIL_FIELD = "create_account_email_field"
  const val EMAIL_TOO_LONG_MESSAGE = "create_account_email_too_long_message"
  const val EMAIL_NOT_EPFL_MESSAGE = "create_account_email_not_epfl_message"
  const val PASSWORD_FIELD = "create_account_password_field"
  const val CONFIRM_PASSWORD_FIELD = "create_account_confirm_password_field"
  const val PASSWORD_TOO_SHORT_MESSAGE = "create_account_password_too_short_message"
  const val PASSWORD_TOO_LONG_MESSAGE = "create_account_password_too_long_message"
  const val PASSWORD_MISMATCH_MESSAGE = "create_account_password_mismatch_message"
  const val ERROR_MESSAGE = "create_account_error_message"
  const val CANCEL_BUTTON = "create_account_cancel_button"
  const val CREATE_BUTTON = "create_account_create_button"
}

/**
 * Sign-up screen.
 *
 * @param onBack called when the user taps the back arrow or Cancel. Both are disabled while a
 *   sign-up is running, so its result cannot land on the sign-in screen.
 * @param onSignedIn called once the account is created and the user is signed in.
 */
@Composable
fun CreateAccountScreen(
    authViewModel: AuthViewModel,
    onBack: () -> Unit,
    onSignedIn: () -> Unit,
) {
  val uiState by authViewModel.uiState.collectAsState()

  LaunchedEffect(uiState.user) { if (uiState.user != null) onSignedIn() }

  CreateAccountContent(
      uiState = uiState,
      onCreateAccount = { username, email, password ->
        authViewModel.signUp(email, password, username)
      },
      onBack = onBack,
  )
}

@Composable
fun CreateAccountContent(
    uiState: AuthUiState,
    onCreateAccount: (username: String, email: String, password: String) -> Unit,
    onBack: () -> Unit,
) {
  var username by rememberSaveable { mutableStateOf("") }
  var email by rememberSaveable { mutableStateOf("") }
  var password by rememberSaveable { mutableStateOf("") }
  var confirmPassword by rememberSaveable { mutableStateOf("") }
  val usernameError = AuthRules.usernameValidationError(username)
  val emailLengthError = AuthRules.emailLengthError(email)
  // Skipped while the email is too long, so one field never shows two errors.
  val emailNotEpfl = email.isNotBlank() && emailLengthError == null && !isEpflEmail(email)
  val passwordLengthError = AuthRules.passwordLengthError(password)
  // Skipped while the password is too long, so the field never shows two errors.
  val passwordTooWeak =
      password.isNotEmpty() &&
          passwordLengthError == null &&
          !AuthRules.meetsPasswordRules(password)
  val passwordsMatch = password == confirmPassword
  val canSubmit =
      !uiState.isLoading &&
          username.isNotBlank() &&
          usernameError == null &&
          email.isNotBlank() &&
          !emailNotEpfl &&
          emailLengthError == null &&
          password.isNotEmpty() &&
          !passwordTooWeak &&
          passwordLengthError == null &&
          passwordsMatch

  BoxWithConstraints(
      modifier =
          Modifier.fillMaxSize()
              .background(MaterialTheme.colorScheme.background)
              .safeDrawingPadding()
              .testTag(CreateAccountScreenTags.SCREEN)
  ) {
    // At least screen-high, so the reassurance sits at the bottom on tall screens and scrolls
    // below the card on short ones (e.g. with the keyboard open) instead of covering it.
    Column(
        modifier =
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).heightIn(min = maxHeight)
    ) {
      Header(onBack = onBack, enabled = !uiState.isLoading)
      AuthCard {
        Text(
            text = stringResource(R.string.auth_registration_details),
            color = MaterialTheme.colorScheme.onSurface,
            style = LocalTextStyle.current.merge(MaterialTheme.typography.appIntro),
            fontWeight = FontWeight.SemiBold,
        )
        LabeledField(
            label = stringResource(R.string.auth_username),
            value = username,
            onValueChange = {
              username = AuthRules.limitInput(it, AuthRules.MAX_TEXT_INPUT_LENGTH)
            },
            placeholder = stringResource(R.string.auth_username_placeholder),
            tag = CreateAccountScreenTags.USERNAME_FIELD,
        )
        usernameError?.let {
          val message =
              when (it) {
                UsernameValidationError.SLASH -> stringResource(R.string.auth_username_slash)
                UsernameValidationError.RESERVED -> stringResource(R.string.auth_username_invalid)
                UsernameValidationError.TOO_SHORT ->
                    pluralStringResource(
                        R.plurals.auth_username_too_short,
                        AuthRules.MIN_USERNAME_LENGTH,
                        AuthRules.MIN_USERNAME_LENGTH,
                    )
                UsernameValidationError.TOO_LONG ->
                    pluralStringResource(
                        R.plurals.auth_username_too_long,
                        AuthRules.MAX_USERNAME_LENGTH,
                        AuthRules.MAX_USERNAME_LENGTH,
                    )
              }
          FieldError(message, CreateAccountScreenTags.USERNAME_INVALID_MESSAGE)
        }
        LabeledField(
            label = stringResource(R.string.common_email_label),
            value = email,
            onValueChange = { email = AuthRules.limitInput(it, AuthRules.MAX_TEXT_INPUT_LENGTH) },
            placeholder = stringResource(R.string.common_email_placeholder),
            tag = CreateAccountScreenTags.EMAIL_FIELD,
            keyboardType = KeyboardType.Email,
        )
        if (emailLengthError != null) {
          FieldError(
              pluralStringResource(
                  R.plurals.auth_email_too_long,
                  AuthRules.MAX_EMAIL_LENGTH,
                  AuthRules.MAX_EMAIL_LENGTH,
              ),
              CreateAccountScreenTags.EMAIL_TOO_LONG_MESSAGE,
          )
        }
        if (emailNotEpfl) {
          FieldError(
              stringResource(R.string.auth_email_epfl, EPFL_EMAIL_DOMAIN),
              CreateAccountScreenTags.EMAIL_NOT_EPFL_MESSAGE,
          )
        }
        LabeledField(
            label = stringResource(R.string.auth_password),
            value = password,
            onValueChange = {
              password = AuthRules.limitTo(it, AuthRules.MAX_PASSWORD_INPUT_LENGTH)
            },
            placeholder = stringResource(R.string.auth_create_password_placeholder),
            tag = CreateAccountScreenTags.PASSWORD_FIELD,
            keyboardType = KeyboardType.Password,
            visualTransformation = PasswordVisualTransformation(),
        )
        if (passwordTooWeak) {
          FieldError(
              pluralStringResource(
                  R.plurals.auth_password_rules,
                  AuthRules.MIN_PASSWORD_LENGTH,
                  AuthRules.MIN_PASSWORD_LENGTH,
              ),
              CreateAccountScreenTags.PASSWORD_TOO_SHORT_MESSAGE,
          )
        }
        if (passwordLengthError != null) {
          FieldError(
              pluralStringResource(
                  R.plurals.auth_password_too_long,
                  AuthRules.MAX_PASSWORD_LENGTH,
                  AuthRules.MAX_PASSWORD_LENGTH,
              ),
              CreateAccountScreenTags.PASSWORD_TOO_LONG_MESSAGE,
          )
        }
        LabeledField(
            label = stringResource(R.string.reset_password_confirm_label),
            value = confirmPassword,
            onValueChange = {
              confirmPassword = AuthRules.limitTo(it, AuthRules.MAX_PASSWORD_INPUT_LENGTH)
            },
            placeholder = stringResource(R.string.auth_repeat_password_placeholder),
            tag = CreateAccountScreenTags.CONFIRM_PASSWORD_FIELD,
            keyboardType = KeyboardType.Password,
            visualTransformation = PasswordVisualTransformation(),
        )
        if (confirmPassword.isNotEmpty() && !passwordsMatch) {
          FieldError(
              stringResource(R.string.auth_password_mismatch),
              CreateAccountScreenTags.PASSWORD_MISMATCH_MESSAGE,
          )
        }
        uiState.error?.message()?.let { FieldError(it, CreateAccountScreenTags.ERROR_MESSAGE) }
        Row(
            modifier = Modifier.fillMaxWidth().height(48.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          AuthSecondaryButton(
              text = stringResource(R.string.common_cancel),
              onClick = onBack,
              enabled = !uiState.isLoading,
              modifier =
                  Modifier.weight(1f).fillMaxSize().testTag(CreateAccountScreenTags.CANCEL_BUTTON),
          )
          AuthPrimaryButton(
              text = stringResource(R.string.auth_create_account),
              onClick = {
                onCreateAccount(AuthRules.normalizeUsername(username), email.trim(), password)
              },
              enabled = canSubmit,
              modifier =
                  Modifier.weight(1f).fillMaxSize().testTag(CreateAccountScreenTags.CREATE_BUTTON),
          )
        }
      }
      Spacer(modifier = Modifier.weight(1f))
      CommunityReassurance(
          modifier =
              Modifier.align(Alignment.CenterHorizontally)
                  .padding(start = 34.dp, end = 34.dp, top = 16.dp, bottom = 105.dp)
      )
    }
  }
}

@Composable
private fun FieldError(text: String, tag: String) {
  Text(
      text = text,
      color = MaterialTheme.colorScheme.error,
      style = LocalTextStyle.current.merge(MaterialTheme.typography.appCaption),
      modifier = Modifier.testTag(tag),
  )
}

@Composable
private fun Header(onBack: () -> Unit, enabled: Boolean) {
  Row(
      modifier = Modifier.fillMaxWidth().height(54.dp).padding(horizontal = 18.dp),
      horizontalArrangement = Arrangement.spacedBy(15.dp),
      verticalAlignment = Alignment.CenterVertically,
  ) {
    AuthBackButton(
        onClick = onBack,
        modifier = Modifier.testTag(CreateAccountScreenTags.BACK_BUTTON),
        enabled = enabled,
    )
    AuthTitleGroup(title = stringResource(R.string.auth_create_account))
  }
}

@Preview(showBackground = true, widthDp = 412, heightDp = 924)
@Composable
private fun CreateAccountContentPreview() {
  PolyBazaarTheme {
    CreateAccountContent(uiState = AuthUiState(), onCreateAccount = { _, _, _ -> }, onBack = {})
  }
}
