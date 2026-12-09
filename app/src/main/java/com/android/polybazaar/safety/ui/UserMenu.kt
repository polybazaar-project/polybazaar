// Co-authored-by: Claude Code (Claude Opus 5.5)
package com.android.polybazaar.safety.ui

import androidx.annotation.DrawableRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.android.polybazaar.R
import com.android.polybazaar.auth.ui.AuthRoundIconButton
import com.android.polybazaar.error.model.AppError
import com.android.polybazaar.error.ui.message
import com.android.polybazaar.safety.viewmodel.BlockConfirmation
import com.android.polybazaar.safety.viewmodel.BlockUserUiState
import com.android.polybazaar.safety.viewmodel.BlockUserViewModel
import com.android.polybazaar.ui.theme.appBody
import com.android.polybazaar.ui.theme.appCardTitle
import com.android.polybazaar.ui.theme.appNote
import com.android.polybazaar.ui.theme.appNoteMultiline

object UserMenuTags {
  const val BUTTON = "user_menu_button"
  const val BLOCK = "user_menu_block"
  const val UNBLOCK = "user_menu_unblock"
  const val REPORT = "user_menu_report"
  const val BLOCK_DIALOG = "block_dialog"
  const val BLOCK_DIALOG_BOOKING_WARNING = "block_dialog_booking_warning"
  const val BLOCK_CONFIRM = "block_dialog_confirm"
  const val BLOCK_CANCEL = "block_dialog_cancel"
  const val ERROR_DIALOG = "block_error_dialog"
  const val ERROR_OK = "block_error_ok"
}

/**
 * Another user's ⋮ button and its menu, with the dialogs it opens: Block, which asks to confirm
 * first, or Unblock, as [state] says. Until whether they are blocked is known, the menu has neither
 * item, and the button is disabled; if finding out failed, the button calls [onRetry] instead.
 * Report follows, when [onReport] is given (#648).
 *
 * @param username the other user's name for the dialog, or null while their profile loads.
 */
@Composable
fun UserMenu(
    state: BlockUserUiState,
    username: String?,
    onBlock: () -> Unit,
    onConfirmBlock: () -> Unit,
    onDismissBlock: () -> Unit,
    onUnblock: () -> Unit,
    onDismissError: () -> Unit,
    modifier: Modifier = Modifier,
    onRetry: () -> Unit = {},
    onReport: (() -> Unit)? = null,
) {
  // Whether the menu is open is the screen's own state: the ViewModel only hears the choice.
  var expanded by remember { mutableStateOf(false) }
  val isBlocked = state.isBlocked
  Box(modifier = modifier) {
    AuthRoundIconButton(
        iconRes = R.drawable.ic_more_vertical,
        contentDescription = stringResource(R.string.user_menu),
        onClick = { if (state.loadFailed) onRetry() else expanded = true },
        enabled = (isBlocked != null || state.loadFailed) && !state.isWorking,
        modifier = Modifier.testTag(UserMenuTags.BUTTON),
    )
    DropdownMenu(
        expanded = expanded && isBlocked != null,
        onDismissRequest = { expanded = false },
        shape = RoundedCornerShape(14.dp),
        containerColor = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
    ) {
      // One item that flips, so the menu never offers what is already the case.
      if (isBlocked == true) {
        MenuItem(
            text = stringResource(R.string.user_menu_unblock),
            icon = R.drawable.ic_user_check,
            color = MaterialTheme.colorScheme.onSurface,
            tag = UserMenuTags.UNBLOCK,
            onClick = {
              expanded = false
              onUnblock()
            },
        )
      } else {
        MenuItem(
            text = stringResource(R.string.user_menu_block),
            icon = R.drawable.ic_ban,
            color = MaterialTheme.colorScheme.error,
            tag = UserMenuTags.BLOCK,
            onClick = {
              expanded = false
              onBlock()
            },
        )
      }
      onReport?.let { report ->
        MenuItem(
            text = stringResource(R.string.user_menu_report),
            icon = R.drawable.ic_flag,
            color = MaterialTheme.colorScheme.onSurface,
            tag = UserMenuTags.REPORT,
            onClick = {
              expanded = false
              report()
            },
        )
      }
    }
  }
  state.confirmingBlock?.let { confirmation ->
    BlockDialog(
        confirmation = confirmation,
        username = username ?: stringResource(R.string.block_dialog_someone),
        onConfirm = onConfirmBlock,
        onDismiss = onDismissBlock,
    )
  }
  state.error?.let { ErrorDialog(error = it, onDismiss = onDismissError) }
}

/** A 48dp menu row with [icon] before the text, both in [color]. */
@Composable
private fun MenuItem(
    text: String,
    @DrawableRes icon: Int,
    color: Color,
    tag: String,
    onClick: () -> Unit,
) {
  DropdownMenuItem(
      text = {
        Text(
            text = text,
            color = color,
            style = LocalTextStyle.current.merge(MaterialTheme.typography.appBody),
            fontWeight = FontWeight.SemiBold,
        )
      },
      // Decorative: the text says what the item does.
      leadingIcon = {
        Icon(
            painter = painterResource(icon),
            contentDescription = null,
            tint = color,
            modifier = Modifier.size(17.dp),
        )
      },
      onClick = onClick,
      modifier = Modifier.testTag(tag),
  )
}

/**
 * Asks to confirm blocking [username], saying what it does, and warning when a confirmed booking
 * with them is under way, as in the Figma "Block / Confirm dialog" frames (#649).
 */
@Composable
internal fun BlockDialog(
    confirmation: BlockConfirmation,
    username: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
  AlertDialog(
      onDismissRequest = onDismiss,
      containerColor = MaterialTheme.colorScheme.surface,
      shape = RoundedCornerShape(20.dp),
      modifier = Modifier.testTag(UserMenuTags.BLOCK_DIALOG),
      title = { DialogTitle(stringResource(R.string.block_dialog_title, username)) },
      text = {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
          DialogText(stringResource(R.string.block_dialog_text))
          if (confirmation.hasConfirmedBooking) BookingWarning(username)
        }
      },
      confirmButton = {
        TextButton(onClick = onConfirm, modifier = Modifier.testTag(UserMenuTags.BLOCK_CONFIRM)) {
          ButtonText(stringResource(R.string.block_dialog_confirm), MaterialTheme.colorScheme.error)
        }
      },
      dismissButton = {
        TextButton(onClick = onDismiss, modifier = Modifier.testTag(UserMenuTags.BLOCK_CANCEL)) {
          ButtonText(
              stringResource(R.string.block_dialog_cancel),
              MaterialTheme.colorScheme.primary,
          )
        }
      },
  )
}

/** The warning that blocking stops the messages a confirmed booking still needs. */
@Composable
private fun BookingWarning(username: String) {
  val shape = RoundedCornerShape(12.dp)
  Column(
      modifier =
          Modifier.fillMaxWidth()
              .background(MaterialTheme.colorScheme.errorContainer, shape)
              .padding(12.dp)
              .testTag(UserMenuTags.BLOCK_DIALOG_BOOKING_WARNING),
      verticalArrangement = Arrangement.spacedBy(4.dp),
  ) {
    Text(
        text = stringResource(R.string.block_dialog_booking_title, username),
        color = MaterialTheme.colorScheme.onErrorContainer,
        style = LocalTextStyle.current.merge(MaterialTheme.typography.appNote),
        fontWeight = FontWeight.SemiBold,
    )
    Text(
        text = stringResource(R.string.block_dialog_booking_text),
        color = MaterialTheme.colorScheme.onErrorContainer,
        style = LocalTextStyle.current.merge(MaterialTheme.typography.appNoteMultiline),
    )
  }
}

/** Why a block or unblock failed, until the user closes it. */
@Composable
private fun ErrorDialog(error: AppError, onDismiss: () -> Unit) {
  AlertDialog(
      onDismissRequest = onDismiss,
      containerColor = MaterialTheme.colorScheme.surface,
      shape = RoundedCornerShape(20.dp),
      modifier = Modifier.testTag(UserMenuTags.ERROR_DIALOG),
      text = { DialogText(error.message()) },
      confirmButton = {
        TextButton(onClick = onDismiss, modifier = Modifier.testTag(UserMenuTags.ERROR_OK)) {
          ButtonText(stringResource(android.R.string.ok), MaterialTheme.colorScheme.primary)
        }
      },
  )
}

@Composable
private fun DialogTitle(text: String) {
  Text(
      text = text,
      color = MaterialTheme.colorScheme.onSurface,
      style = LocalTextStyle.current.merge(MaterialTheme.typography.appCardTitle),
      fontWeight = FontWeight.Bold,
  )
}

@Composable
private fun DialogText(text: String) {
  Text(
      text = text,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
      style = LocalTextStyle.current.merge(MaterialTheme.typography.appNoteMultiline),
  )
}

@Composable
private fun ButtonText(text: String, color: Color) {
  Text(
      text = text,
      color = color,
      style = LocalTextStyle.current.merge(MaterialTheme.typography.appBody),
      fontWeight = FontWeight.SemiBold,
  )
}

/**
 * [UserMenu] for the user [viewModel] blocks and unblocks, named [username], with Report when
 * [onReport] is given.
 */
@Composable
fun BlockUserMenu(
    viewModel: BlockUserViewModel,
    username: String?,
    modifier: Modifier = Modifier,
    onReport: (() -> Unit)? = null,
) {
  val state by viewModel.uiState.collectAsState()
  UserMenu(
      state = state,
      username = username,
      onBlock = viewModel::requestBlock,
      onConfirmBlock = viewModel::confirmBlock,
      onDismissBlock = viewModel::dismissBlock,
      onUnblock = viewModel::unblock,
      onDismissError = viewModel::dismissError,
      modifier = modifier,
      onRetry = viewModel::retryLoad,
      onReport = onReport,
  )
}
