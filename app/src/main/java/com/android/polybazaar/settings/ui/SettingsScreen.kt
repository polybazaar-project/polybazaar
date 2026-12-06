// Co-authored-by: Claude Code (Claude Opus 5.5)
// Co-authored-by: Copilot (Auto)
package com.android.polybazaar.settings.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.android.polybazaar.R
import com.android.polybazaar.auth.ui.AuthBackButton
import com.android.polybazaar.auth.ui.AuthCard
import com.android.polybazaar.auth.ui.AuthColors
import com.android.polybazaar.auth.ui.AuthTitleGroup

object SettingsScreenTags {
  const val SCREEN = "settings_screen"
  const val BACK_BUTTON = "settings_back_button"
  const val WALLET_BUTTON = "settings_wallet_button"
  const val SIGN_OUT_BUTTON = "settings_sign_out_button"
  const val SIGN_OUT_DIALOG = "settings_sign_out_dialog"
  const val SIGN_OUT_CONFIRM = "settings_sign_out_confirm"
  const val SIGN_OUT_CANCEL = "settings_sign_out_cancel"
}

/**
 * Settings of the signed-in user, opened from the profile: their USDC wallet, and signing out after
 * confirming.
 *
 * @param onBack called when the user taps the back arrow.
 * @param onOpenWallet opens the USDC wallet screen (#558).
 * @param onSignOut called once the user has confirmed they want to sign out.
 * @param signingOut whether a sign-out is running. Offline it takes a few seconds, so the row says
 *   so and cannot be tapped again meanwhile.
 */
@Composable
fun SettingsContent(
    onBack: () -> Unit,
    onOpenWallet: () -> Unit,
    onSignOut: () -> Unit,
    signingOut: Boolean = false,
) {
  var confirmingSignOut by rememberSaveable { mutableStateOf(false) }

  Column(
      modifier =
          Modifier.fillMaxSize()
              .background(AuthColors.Background)
              .safeDrawingPadding()
              .verticalScroll(rememberScrollState())
              .testTag(SettingsScreenTags.SCREEN)
  ) {
    Row(
        modifier = Modifier.fillMaxWidth().height(54.dp).padding(horizontal = 18.dp),
        horizontalArrangement = Arrangement.spacedBy(15.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
      AuthBackButton(onClick = onBack, modifier = Modifier.testTag(SettingsScreenTags.BACK_BUTTON))
      AuthTitleGroup(title = stringResource(R.string.settings_title))
    }
    Spacer(modifier = Modifier.height(7.dp))
    AuthCard {
      Text(
          text = stringResource(R.string.settings_payments),
          color = AuthColors.TextPrimary,
          fontSize = 15.sp,
          fontWeight = FontWeight.SemiBold,
      )
      SettingsRow(
          text = stringResource(R.string.settings_wallet),
          onClick = onOpenWallet,
          enabled = true,
          tag = SettingsScreenTags.WALLET_BUTTON,
          color = AuthColors.TextPrimary,
      )
    }
    AuthCard {
      Text(
          text = stringResource(R.string.settings_account),
          color = AuthColors.TextPrimary,
          fontSize = 15.sp,
          fontWeight = FontWeight.SemiBold,
      )
      SettingsRow(
          text =
              stringResource(
                  if (signingOut) R.string.settings_signing_out else R.string.settings_sign_out
              ),
          onClick = { confirmingSignOut = true },
          enabled = !signingOut,
          tag = SettingsScreenTags.SIGN_OUT_BUTTON,
          color = AuthColors.Danger,
      )
    }
  }

  if (confirmingSignOut) {
    SignOutDialog(
        onConfirm = {
          confirmingSignOut = false
          onSignOut()
        },
        onDismiss = { confirmingSignOut = false },
    )
  }
}

/** A full-width row of the settings list; [color] is the danger color for signing out. */
@Composable
private fun SettingsRow(
    text: String,
    onClick: () -> Unit,
    enabled: Boolean,
    tag: String,
    color: Color,
) {
  Row(
      modifier =
          Modifier.fillMaxWidth()
              .heightIn(min = 48.dp)
              .clip(RoundedCornerShape(12.dp))
              .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
              .testTag(tag),
      verticalAlignment = Alignment.CenterVertically,
  ) {
    Text(
        text = text,
        color = color,
        fontSize = 14.sp,
        fontWeight = FontWeight.SemiBold,
    )
  }
}

@Composable
private fun SignOutDialog(onConfirm: () -> Unit, onDismiss: () -> Unit) {
  AlertDialog(
      onDismissRequest = onDismiss,
      modifier = Modifier.testTag(SettingsScreenTags.SIGN_OUT_DIALOG),
      containerColor = AuthColors.CardBackground,
      title = {
        Text(
            text = stringResource(R.string.settings_sign_out_title),
            color = AuthColors.TextPrimary,
        )
      },
      text = {
        Text(
            text = stringResource(R.string.settings_sign_out_message),
            color = AuthColors.TextSecondary,
        )
      },
      confirmButton = {
        TextButton(
            onClick = onConfirm,
            modifier = Modifier.testTag(SettingsScreenTags.SIGN_OUT_CONFIRM),
        ) {
          Text(text = stringResource(R.string.settings_sign_out), color = AuthColors.Danger)
        }
      },
      dismissButton = {
        TextButton(
            onClick = onDismiss,
            modifier = Modifier.testTag(SettingsScreenTags.SIGN_OUT_CANCEL),
        ) {
          Text(
              text = stringResource(R.string.common_cancel),
              color = AuthColors.TextSecondary,
          )
        }
      },
  )
}

@Preview(showBackground = true, widthDp = 412, heightDp = 924)
@Composable
private fun SettingsContentPreview() {
  SettingsContent(onBack = {}, onOpenWallet = {}, onSignOut = {})
}
