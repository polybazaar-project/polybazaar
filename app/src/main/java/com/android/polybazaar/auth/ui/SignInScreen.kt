// Co-authored-by: Claude Code (Claude Opus 5.5)
// Co-authored-by: Copilot (Auto)
package com.android.polybazaar.auth.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.android.polybazaar.R
import com.android.polybazaar.auth.viewmodel.AuthUiState
import com.android.polybazaar.auth.viewmodel.AuthViewModel
import com.android.polybazaar.error.ui.message
import com.android.polybazaar.ui.theme.PolyBazaarTheme
import com.android.polybazaar.ui.theme.appCaption
import com.android.polybazaar.ui.theme.appIntro

object SignInScreenTags {
  const val SCREEN = "sign_in_screen"
  const val EMAIL_FIELD = "sign_in_email_field"
  const val PASSWORD_FIELD = "sign_in_password_field"
  const val FORGOT_PASSWORD_LINK = "sign_in_forgot_password_link"
  const val ERROR_MESSAGE = "sign_in_error_message"
  const val SIGN_IN_BUTTON = "sign_in_sign_in_button"
  const val CREATE_ACCOUNT_LINK = "sign_in_create_account_link"
}

/**
 * Sign-in screen.
 *
 * @param onCreateAccount called when the user taps "Create account". Disabled while a sign-in is
 *   running, so its result cannot land on the create account screen.
 * @param onForgotPassword called when the user taps "Forgot password?".
 * @param onSignedIn called once the user is signed in.
 */
@Composable
fun SignInScreen(
    authViewModel: AuthViewModel,
    onCreateAccount: () -> Unit,
    onForgotPassword: () -> Unit,
    onSignedIn: () -> Unit,
) {
  val uiState by authViewModel.uiState.collectAsState()

  LaunchedEffect(uiState.user) { if (uiState.user != null) onSignedIn() }

  SignInContent(
      uiState = uiState,
      onSignIn = { email, password -> authViewModel.signIn(email, password) },
      onCreateAccount = onCreateAccount,
      onForgotPassword = onForgotPassword,
  )
}

@Composable
fun SignInContent(
    uiState: AuthUiState,
    onSignIn: (email: String, password: String) -> Unit,
    onCreateAccount: () -> Unit,
    onForgotPassword: () -> Unit,
) {
  var email by rememberSaveable { mutableStateOf("") }
  var password by rememberSaveable { mutableStateOf("") }
  val canSubmit = !uiState.isLoading && email.isNotBlank() && password.isNotEmpty()

  BoxWithConstraints(
      modifier =
          Modifier.fillMaxSize()
              .background(MaterialTheme.colorScheme.background)
              .windowInsetsPadding(WindowInsets.systemBars.union(WindowInsets.displayCutout))
              .testTag(SignInScreenTags.SCREEN)
  ) {
    // At least screen-high, so the reassurance sits at the bottom on tall screens and scrolls
    // below the card on short ones instead of covering it. The height ignores the keyboard, so
    // the reassurance stays put under it; only the scroll viewport shrinks for the keyboard.
    Column(
        modifier =
            Modifier.fillMaxWidth()
                .imePadding()
                .verticalScroll(rememberScrollState())
                .heightIn(min = maxHeight)
    ) {
      Row(
          modifier = Modifier.fillMaxWidth().height(54.dp).padding(horizontal = 18.dp),
          verticalAlignment = Alignment.CenterVertically,
      ) {
        AuthTitleGroup(title = stringResource(R.string.auth_sign_in))
      }
      AuthCard {
        Text(
            text = stringResource(R.string.auth_sign_in_details),
            color = MaterialTheme.colorScheme.onSurface,
            style = LocalTextStyle.current.merge(MaterialTheme.typography.appIntro),
            fontWeight = FontWeight.SemiBold,
        )
        LabeledField(
            label = stringResource(R.string.common_email_label),
            value = email,
            onValueChange = { email = it },
            placeholder = stringResource(R.string.common_email_placeholder),
            tag = SignInScreenTags.EMAIL_FIELD,
            keyboardType = KeyboardType.Email,
        )
        LabeledField(
            label = stringResource(R.string.auth_password),
            value = password,
            onValueChange = { password = it },
            placeholder = stringResource(R.string.auth_password_placeholder),
            tag = SignInScreenTags.PASSWORD_FIELD,
            keyboardType = KeyboardType.Password,
            visualTransformation = PasswordVisualTransformation(),
        )
        Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterEnd) {
          AuthLinkButton(
              text = stringResource(R.string.auth_forgot_password),
              onClick = onForgotPassword,
              tag = SignInScreenTags.FORGOT_PASSWORD_LINK,
          )
        }
        uiState.error?.message()?.let {
          Text(
              text = it,
              color = MaterialTheme.colorScheme.error,
              style = LocalTextStyle.current.merge(MaterialTheme.typography.appCaption),
              modifier = Modifier.testTag(SignInScreenTags.ERROR_MESSAGE),
          )
        }
        AuthPrimaryButton(
            text = stringResource(R.string.auth_sign_in),
            onClick = { onSignIn(email.trim(), password) },
            enabled = canSubmit,
            modifier =
                Modifier.fillMaxWidth().height(48.dp).testTag(SignInScreenTags.SIGN_IN_BUTTON),
        )
        Row(
            modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterHorizontally),
            verticalAlignment = Alignment.CenterVertically,
        ) {
          Text(
              text = stringResource(R.string.auth_new_here),
              color = MaterialTheme.colorScheme.onSurfaceVariant,
              style = LocalTextStyle.current.merge(MaterialTheme.typography.appCaption),
          )
          AuthLinkButton(
              text = stringResource(R.string.auth_create_account),
              onClick = onCreateAccount,
              tag = SignInScreenTags.CREATE_ACCOUNT_LINK,
              enabled = !uiState.isLoading,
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

@Preview(showBackground = true, widthDp = 412, heightDp = 924)
@Composable
private fun SignInContentPreview() {
  PolyBazaarTheme {
    SignInContent(
        uiState = AuthUiState(),
        onSignIn = { _, _ -> },
        onCreateAccount = {},
        onForgotPassword = {},
    )
  }
}
