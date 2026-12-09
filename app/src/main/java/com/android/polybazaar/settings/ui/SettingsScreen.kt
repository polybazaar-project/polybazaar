// Co-authored-by: Claude Code (Claude Opus 5.5)
// Co-authored-by: Copilot (Auto)
// Co-authored-by: Copilot (Auto)
package com.android.polybazaar.settings.ui

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.widget.Toast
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
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.android.polybazaar.R
import com.android.polybazaar.auth.ui.AuthBackButton
import com.android.polybazaar.auth.ui.AuthCard
import com.android.polybazaar.auth.ui.AuthTitleGroup
import com.android.polybazaar.ui.theme.PolyBazaarTheme
import com.android.polybazaar.ui.theme.appBody
import com.android.polybazaar.ui.theme.appIntro

object SettingsScreenTags {
  const val SCREEN = "settings_screen"
  const val BACK_BUTTON = "settings_back_button"
  const val WALLET_BUTTON = "settings_wallet_button"
  const val NOTIFICATIONS_ROW = "settings_notifications_row"
  const val BLOCKED_USERS_ROW = "settings_blocked_users_row"
  const val BLOCKED_USERS_COUNT = "settings_blocked_users_count"
  const val SIGN_OUT_BUTTON = "settings_sign_out_button"
  const val SIGN_OUT_DIALOG = "settings_sign_out_dialog"
  const val SIGN_OUT_CONFIRM = "settings_sign_out_confirm"
  const val SIGN_OUT_CANCEL = "settings_sign_out_cancel"
}

/**
 * Settings of the signed-in user, opened from the profile. It lets them open their USDC wallet,
 * open the system's notification settings for the app, the in-app way back for someone who declined
 * the permission prompt or turned notifications off, see who they blocked, and sign out after
 * confirming.
 *
 * @param onBack called when the user taps the back arrow.
 * @param onOpenWallet opens the USDC wallet screen (#558).
 * @param onSignOut called once the user has confirmed they want to sign out.
 * @param signingOut whether a sign-out is running. Offline it takes a few seconds, so the row says
 *   so and cannot be tapped again meanwhile.
 * @param onOpenBlockedUsers called when the user taps "Blocked users".
 * @param blockedCount how many users they blocked, shown next to "Blocked users", or null while
 *   unknown.
 */
@Composable
fun SettingsContent(
    onBack: () -> Unit,
    onOpenWallet: () -> Unit,
    onSignOut: () -> Unit,
    signingOut: Boolean = false,
    onOpenBlockedUsers: () -> Unit = {},
    blockedCount: Int? = null,
) {
  val context = LocalContext.current
  var confirmingSignOut by rememberSaveable { mutableStateOf(false) }

  Column(
      modifier =
          Modifier.fillMaxSize()
              .background(MaterialTheme.colorScheme.background)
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
      SettingsSectionTitle(text = stringResource(R.string.settings_payments))
      SettingsRow(
          text = stringResource(R.string.settings_wallet),
          onClick = onOpenWallet,
          tag = SettingsScreenTags.WALLET_BUTTON,
      )
    }
    Spacer(modifier = Modifier.height(7.dp))
    AuthCard {
      SettingsSectionTitle(text = stringResource(R.string.settings_notifications))
      SettingsRow(
          text = stringResource(R.string.settings_notifications_open),
          onClick = { context.openNotificationSettings() },
          tag = SettingsScreenTags.NOTIFICATIONS_ROW,
      )
    }
    Spacer(modifier = Modifier.height(7.dp))
    AuthCard {
      SettingsSectionTitle(text = stringResource(R.string.settings_privacy))
      SettingsRow(
          text = stringResource(R.string.settings_blocked_users),
          onClick = onOpenBlockedUsers,
          tag = SettingsScreenTags.BLOCKED_USERS_ROW,
      ) {
        blockedCount?.let { count ->
          Text(
              text = count.toString(),
              color = MaterialTheme.colorScheme.onSurfaceVariant,
              style = LocalTextStyle.current.merge(MaterialTheme.typography.appBody),
              modifier = Modifier.testTag(SettingsScreenTags.BLOCKED_USERS_COUNT),
          )
        }
      }
    }
    Spacer(modifier = Modifier.height(7.dp))
    AuthCard {
      SettingsSectionTitle(text = stringResource(R.string.settings_account))
      SettingsRow(
          text =
              stringResource(
                  if (signingOut) R.string.settings_signing_out else R.string.settings_sign_out
              ),
          onClick = { confirmingSignOut = true },
          enabled = !signingOut,
          color = MaterialTheme.colorScheme.error,
          tag = SettingsScreenTags.SIGN_OUT_BUTTON,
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

private fun Context.openNotificationSettings() {
  try {
    startActivity(
        Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
            .putExtra(Settings.EXTRA_APP_PACKAGE, packageName)
    )
  } catch (_: ActivityNotFoundException) {
    // Some managed or stripped-down Android builds have no per-app notification screen.
    try {
      startActivity(
          Intent(
              Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
              Uri.fromParts("package", packageName, null),
          )
      )
    } catch (_: ActivityNotFoundException) {
      Toast.makeText(this, R.string.settings_notifications_unavailable, Toast.LENGTH_SHORT).show()
    }
  }
}

@Composable
private fun SettingsSectionTitle(text: String) {
  Text(
      text = text,
      modifier = Modifier.semantics { heading() },
      color = MaterialTheme.colorScheme.onSurface,
      style = LocalTextStyle.current.merge(MaterialTheme.typography.appIntro),
      fontWeight = FontWeight.SemiBold,
  )
}

@Composable
private fun SettingsRow(
    text: String,
    onClick: () -> Unit,
    tag: String,
    enabled: Boolean = true,
    color: Color = MaterialTheme.colorScheme.onSurface,
    trailing: @Composable () -> Unit = {},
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
        style = LocalTextStyle.current.merge(MaterialTheme.typography.appBody),
        fontWeight = FontWeight.SemiBold,
        modifier = Modifier.weight(1f),
    )
    trailing()
  }
}

@Composable
private fun SignOutDialog(onConfirm: () -> Unit, onDismiss: () -> Unit) {
  AlertDialog(
      onDismissRequest = onDismiss,
      modifier = Modifier.testTag(SettingsScreenTags.SIGN_OUT_DIALOG),
      containerColor = MaterialTheme.colorScheme.surface,
      title = {
        Text(
            text = stringResource(R.string.settings_sign_out_title),
            color = MaterialTheme.colorScheme.onSurface,
        )
      },
      text = {
        Text(
            text = stringResource(R.string.settings_sign_out_message),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      },
      confirmButton = {
        TextButton(
            onClick = onConfirm,
            modifier = Modifier.testTag(SettingsScreenTags.SIGN_OUT_CONFIRM),
        ) {
          Text(
              text = stringResource(R.string.settings_sign_out),
              color = MaterialTheme.colorScheme.error,
          )
        }
      },
      dismissButton = {
        TextButton(
            onClick = onDismiss,
            modifier = Modifier.testTag(SettingsScreenTags.SIGN_OUT_CANCEL),
        ) {
          Text(
              text = stringResource(R.string.common_cancel),
              color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
      },
  )
}

@Preview(showBackground = true, widthDp = 412, heightDp = 924)
@Composable
private fun SettingsContentPreview() {
  PolyBazaarTheme { SettingsContent(onBack = {}, onOpenWallet = {}, onSignOut = {}) }
}
