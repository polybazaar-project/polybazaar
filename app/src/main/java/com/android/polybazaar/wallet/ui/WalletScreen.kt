// Co-authored-by: Claude Code (Claude Opus 5.5)
package com.android.polybazaar.wallet.ui

import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.android.polybazaar.R
import com.android.polybazaar.auth.ui.AuthBackButton
import com.android.polybazaar.auth.ui.AuthCard
import com.android.polybazaar.auth.ui.AuthPrimaryButton
import com.android.polybazaar.auth.ui.AuthSecondaryButton
import com.android.polybazaar.auth.ui.AuthTitleGroup
import com.android.polybazaar.error.ui.message
import com.android.polybazaar.ui.theme.appBody
import com.android.polybazaar.ui.theme.appIntro
import com.android.polybazaar.ui.theme.appNote
import com.android.polybazaar.wallet.viewmodel.WalletUiState

object WalletScreenTags {
  const val SCREEN = "wallet_screen"
  const val BACK_BUTTON = "wallet_back_button"
  const val ADDRESS = "wallet_address"
  const val STATUS = "wallet_status"
  const val CONNECT_BUTTON = "wallet_connect_button"
  const val REMOVE_BUTTON = "wallet_remove_button"
  const val OFFLINE = "wallet_offline"
  const val ERROR = "wallet_error"
  const val RETRY_BUTTON = "wallet_retry_button"
  const val DISMISS_BUTTON = "wallet_dismiss_button"
}

/**
 * What the user can do on the wallet screen.
 *
 * @property onBack leaves the screen; it works during a save too.
 * @property onRetry saves the connected wallet again after a failed save.
 * @property onRemove removes the wallet from the profile and ends the session.
 * @property onDismissError hides the error.
 */
data class WalletActions(
    val onBack: () -> Unit = {},
    val onRetry: () -> Unit = {},
    val onRemove: () -> Unit = {},
    val onDismissError: () -> Unit = {},
)

/**
 * The user's USDC wallet (#558), opened from Settings: connect their own wallet app through
 * WalletConnect, see the wallet saved on their profile, and disconnect or remove it.
 *
 * @param state the ViewModel's state.
 * @param isOnline whether the device is online; connecting needs the WalletConnect relay.
 * @param actions what the buttons do.
 * @param connectSheet the sheet that lists the wallet apps, shown on "Connect a wallet".
 */
@Composable
fun WalletContent(
    state: WalletUiState,
    isOnline: Boolean,
    actions: WalletActions,
    connectSheet: @Composable (onClose: () -> Unit) -> Unit,
) {
  var showingSheet by rememberSaveable { mutableStateOf(false) }
  // The sheet has done its job once a wallet is connected: the user comes back from their wallet
  // app to this screen, not to the list of wallets.
  LaunchedEffect(state.connectedAddress) {
    if (state.connectedAddress != null) showingSheet = false
  }

  Column(
      modifier =
          Modifier.fillMaxSize()
              .background(MaterialTheme.colorScheme.background)
              .safeDrawingPadding()
              // Scrolls so the buttons stay reachable on a small phone or in landscape.
              .verticalScroll(rememberScrollState())
              .testTag(WalletScreenTags.SCREEN)
  ) {
    // Same header as Settings, the screen it opens from.
    Row(
        modifier = Modifier.fillMaxWidth().height(54.dp).padding(horizontal = 18.dp),
        horizontalArrangement = Arrangement.spacedBy(15.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
      AuthBackButton(
          onClick = actions.onBack,
          modifier = Modifier.testTag(WalletScreenTags.BACK_BUTTON),
      )
      AuthTitleGroup(title = stringResource(R.string.wallet_title))
    }
    Spacer(modifier = Modifier.height(7.dp))
    AuthCard {
      Text(
          text = stringResource(R.string.wallet_intro),
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          style = LocalTextStyle.current.merge(MaterialTheme.typography.appBody),
      )
      WalletAddress(state)
      state.error?.let { error ->
        WalletError(
            message =
                if (state.isLocked) stringResource(R.string.wallet_locked) else error.message(),
            canRetry = state.canRetry,
            actions = actions,
        )
      }
      WalletButtons(
          state = state,
          isOnline = isOnline,
          onConnect = { showingSheet = true },
          onRemove = actions.onRemove,
      )
    }
  }

  if (showingSheet) connectSheet { showingSheet = false }
}

/** The wallet on the profile, or the connected one before it is saved, and what state it is in. */
@Composable
private fun WalletAddress(state: WalletUiState) {
  val address = state.savedAddress ?: state.connectedAddress
  Text(
      text = address ?: stringResource(R.string.wallet_none),
      color = MaterialTheme.colorScheme.onSurface,
      style = LocalTextStyle.current.merge(MaterialTheme.typography.appIntro),
      fontWeight = FontWeight.SemiBold,
      modifier = Modifier.testTag(WalletScreenTags.ADDRESS),
  )
  if (address != null || state.isSaving) {
    Text(
        text = stringResource(statusRes(state)),
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        style = LocalTextStyle.current.merge(MaterialTheme.typography.appNote),
        modifier = Modifier.testTag(WalletScreenTags.STATUS),
    )
  }
}

@Composable
private fun WalletError(message: String, canRetry: Boolean, actions: WalletActions) {
  Column(modifier = Modifier.testTag(WalletScreenTags.ERROR)) {
    Text(
        text = message,
        color = MaterialTheme.colorScheme.error,
        style = LocalTextStyle.current.merge(MaterialTheme.typography.appNote),
    )
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
      if (canRetry) {
        TextButton(
            onClick = actions.onRetry,
            modifier = Modifier.testTag(WalletScreenTags.RETRY_BUTTON),
        ) {
          Text(
              text = stringResource(R.string.wallet_retry),
              color = MaterialTheme.colorScheme.primary,
          )
        }
      }
      TextButton(
          onClick = actions.onDismissError,
          modifier = Modifier.testTag(WalletScreenTags.DISMISS_BUTTON),
      ) {
        Text(
            text = stringResource(R.string.wallet_dismiss),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
    }
  }
}

/**
 * "Connect a wallet" while none is connected, and "Disconnect" or "Remove" once there is one. Both
 * wait for a running save, so a second change can't overtake it.
 */
@Composable
private fun WalletButtons(
    state: WalletUiState,
    isOnline: Boolean,
    onConnect: () -> Unit,
    onRemove: () -> Unit,
) {
  if (state.connectedAddress == null) {
    if (!isOnline) {
      Text(
          text = stringResource(R.string.wallet_offline),
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          style = LocalTextStyle.current.merge(MaterialTheme.typography.appNote),
          modifier = Modifier.testTag(WalletScreenTags.OFFLINE),
      )
    }
    AuthPrimaryButton(
        text = stringResource(R.string.wallet_connect_button),
        onClick = onConnect,
        enabled = isOnline && !state.isSaving,
        modifier = Modifier.testTag(WalletScreenTags.CONNECT_BUTTON),
    )
  }
  if (state.connectedAddress != null || state.savedAddress != null) {
    AuthSecondaryButton(
        text =
            stringResource(
                // Without a session there is nothing to disconnect, only the saved address.
                if (state.connectedAddress != null) R.string.wallet_disconnect_button
                else R.string.wallet_remove_button
            ),
        onClick = onRemove,
        enabled = !state.isSaving,
        modifier = Modifier.testTag(WalletScreenTags.REMOVE_BUTTON),
    )
  }
}

/** The line under the address: saving, saved and connected, saved only, or connected only. */
@StringRes
internal fun statusRes(state: WalletUiState): Int {
  val saved = state.savedAddress
  val connected = state.connectedAddress
  return when {
    state.isSaving -> R.string.wallet_status_saving
    saved == null -> R.string.wallet_status_not_saved
    // Case is only a checksum: the same wallet may come back in another case (WalletViewModel).
    connected != null && connected.equals(saved, ignoreCase = true) ->
        R.string.wallet_status_connected
    else -> R.string.wallet_status_saved_only
  }
}

@Preview(showBackground = true, widthDp = 412, heightDp = 924)
@Composable
private fun WalletContentPreview() {
  WalletContent(
      state = WalletUiState(savedAddress = "0xB4Fa236625AbF3b98DFe087963593827D16Ec7E7"),
      isOnline = true,
      actions = WalletActions(),
      connectSheet = {},
  )
}
