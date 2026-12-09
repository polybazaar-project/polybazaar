// Co-authored-by: Claude Code (Claude Opus 5.5)
package com.android.polybazaar.safety.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.android.polybazaar.R
import com.android.polybazaar.auth.model.User
import com.android.polybazaar.auth.ui.AuthBackButton
import com.android.polybazaar.auth.ui.AuthTitleGroup
import com.android.polybazaar.error.ui.message
import com.android.polybazaar.profile.ui.ProfileAvatar
import com.android.polybazaar.safety.viewmodel.BlockedUser
import com.android.polybazaar.safety.viewmodel.BlockedUsersUiState
import com.android.polybazaar.ui.theme.PolyBazaarTheme
import com.android.polybazaar.ui.theme.appBody
import com.android.polybazaar.ui.theme.appCardTitle
import com.android.polybazaar.ui.theme.appNote

object BlockedUsersScreenTags {
  const val SCREEN = "blocked_users_screen"
  const val BACK_BUTTON = "blocked_users_back_button"
  const val LOADING = "blocked_users_loading"
  const val LOAD_ERROR = "blocked_users_load_error"
  const val RETRY_BUTTON = "blocked_users_retry_button"
  const val EMPTY_STATE = "blocked_users_empty_state"
  const val LIST = "blocked_users_list"

  fun row(uid: String) = "blocked_users_row_$uid"

  fun unblock(uid: String) = "blocked_users_unblock_$uid"
}

/**
 * The users the signed-in user blocked, opened from Settings, each with an Unblock button, as in
 * the Figma "Blocked users" frames (#649). While nobody is blocked it says so instead.
 *
 * @param onUnblock called with the uid of the user whose Unblock button was tapped.
 * @param onRetry called when Retry is tapped after the blocks failed to load.
 */
@Composable
fun BlockedUsersContent(
    uiState: BlockedUsersUiState,
    onBack: () -> Unit,
    onUnblock: (uid: String) -> Unit,
    onRetry: () -> Unit,
) {
  Column(
      modifier =
          Modifier.fillMaxSize()
              .background(MaterialTheme.colorScheme.background)
              .safeDrawingPadding()
              .testTag(BlockedUsersScreenTags.SCREEN)
  ) {
    Row(
        modifier = Modifier.fillMaxWidth().height(54.dp).padding(horizontal = 18.dp),
        horizontalArrangement = Arrangement.spacedBy(15.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
      AuthBackButton(
          onClick = onBack,
          modifier = Modifier.testTag(BlockedUsersScreenTags.BACK_BUTTON),
      )
      AuthTitleGroup(
          title = stringResource(R.string.settings_blocked_users),
          eyebrow = stringResource(R.string.blocked_users_eyebrow),
      )
    }
    val loadError = uiState.loadError
    when {
      uiState.isLoading ->
          Centered {
            CircularProgressIndicator(
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.testTag(BlockedUsersScreenTags.LOADING),
            )
          }
      loadError != null ->
          Centered {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
              Text(
                  text = loadError.message(),
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                  style = LocalTextStyle.current.merge(MaterialTheme.typography.appNote),
                  textAlign = TextAlign.Center,
                  modifier = Modifier.testTag(BlockedUsersScreenTags.LOAD_ERROR),
              )
              TextButton(
                  onClick = onRetry,
                  modifier = Modifier.testTag(BlockedUsersScreenTags.RETRY_BUTTON),
              ) {
                Text(
                    text = stringResource(R.string.blocked_users_retry),
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.Bold,
                )
              }
            }
          }
      uiState.users.isEmpty() -> Centered { EmptyState() }
      else -> BlockedUsersList(uiState = uiState, onUnblock = onUnblock)
    }
  }
}

@Composable
private fun Centered(content: @Composable () -> Unit) {
  Box(
      modifier = Modifier.fillMaxSize().padding(horizontal = 32.dp),
      contentAlignment = Alignment.Center,
  ) {
    content()
  }
}

@Composable
private fun EmptyState() {
  Column(
      modifier = Modifier.testTag(BlockedUsersScreenTags.EMPTY_STATE),
      horizontalAlignment = Alignment.CenterHorizontally,
  ) {
    Box(
        modifier =
            Modifier.size(64.dp)
                .background(MaterialTheme.colorScheme.primaryContainer, CircleShape),
        contentAlignment = Alignment.Center,
    ) {
      // Decorative: the title says what the screen shows.
      Icon(
          painter = painterResource(R.drawable.ic_ban),
          contentDescription = null,
          tint = MaterialTheme.colorScheme.primary,
          modifier = Modifier.size(26.dp),
      )
    }
    Spacer(modifier = Modifier.height(20.dp))
    Text(
        text = stringResource(R.string.blocked_users_empty_title),
        color = MaterialTheme.colorScheme.onSurface,
        style = LocalTextStyle.current.merge(MaterialTheme.typography.appCardTitle),
        fontWeight = FontWeight.Bold,
        textAlign = TextAlign.Center,
    )
    Spacer(modifier = Modifier.height(8.dp))
    Text(
        text = stringResource(R.string.blocked_users_empty_text),
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        style = LocalTextStyle.current.merge(MaterialTheme.typography.appNote),
        textAlign = TextAlign.Center,
    )
  }
}

// A plain scrolling column: people block few users, so the rows need no lazy list.
@Composable
private fun BlockedUsersList(uiState: BlockedUsersUiState, onUnblock: (String) -> Unit) {
  val shape = RoundedCornerShape(20.dp)
  Column(
      modifier =
          Modifier.fillMaxSize()
              .verticalScroll(rememberScrollState())
              .padding(horizontal = 18.dp, vertical = 8.dp)
              .testTag(BlockedUsersScreenTags.LIST)
  ) {
    Text(
        text = stringResource(R.string.blocked_users_intro),
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        style = LocalTextStyle.current.merge(MaterialTheme.typography.appNote),
        modifier = Modifier.padding(bottom = 12.dp),
    )
    Column(
        modifier =
            Modifier.fillMaxWidth()
                .background(MaterialTheme.colorScheme.surface, shape)
                .border(1.dp, MaterialTheme.colorScheme.outline, shape)
                .padding(horizontal = 16.dp)
    ) {
      uiState.users.forEachIndexed { index, user ->
        if (index > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outline)
        BlockedUserRow(
            user = user,
            photo = user.profile?.photoPath?.let { uiState.photos[it] },
            unblocking = user.uid in uiState.unblocking,
            onUnblock = { onUnblock(user.uid) },
        )
      }
    }
  }
}

@Composable
private fun BlockedUserRow(
    user: BlockedUser,
    photo: ByteArray?,
    unblocking: Boolean,
    onUnblock: () -> Unit,
) {
  // A profile still loading gets a neutral placeholder, not "Unknown user".
  val name =
      user.profile?.username
          ?: stringResource(
              if (user.profileMissing) R.string.blocked_users_unknown
              else R.string.blocked_users_loading_name
          )
  val unblockDescription = stringResource(R.string.blocked_users_unblock_description, name)
  Row(
      modifier =
          Modifier.fillMaxWidth()
              .heightIn(min = 68.dp)
              .padding(vertical = 12.dp)
              .testTag(BlockedUsersScreenTags.row(user.uid)),
      horizontalArrangement = Arrangement.spacedBy(12.dp),
      verticalAlignment = Alignment.CenterVertically,
  ) {
    ProfileAvatar(savedPhoto = photo, size = 44.dp, showBadge = false)
    Text(
        text = name,
        color = MaterialTheme.colorScheme.onSurface,
        style = LocalTextStyle.current.merge(MaterialTheme.typography.appBody),
        fontWeight = FontWeight.SemiBold,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.weight(1f),
    )
    OutlinedButton(
        onClick = onUnblock,
        enabled = !unblocking,
        shape = RoundedCornerShape(20.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        contentPadding = PaddingValues(horizontal = 14.dp),
        modifier =
            // Faded like the other disabled buttons.
            Modifier.alpha(if (unblocking) 0.45f else 1f)
                .heightIn(min = 36.dp)
                .semantics { contentDescription = unblockDescription }
                .testTag(BlockedUsersScreenTags.unblock(user.uid)),
    ) {
      Text(
          text = stringResource(R.string.user_menu_unblock),
          color = MaterialTheme.colorScheme.primary,
          style = LocalTextStyle.current.merge(MaterialTheme.typography.appNote),
          fontWeight = FontWeight.SemiBold,
      )
    }
  }
}

@Preview(showBackground = true, widthDp = 412, heightDp = 924)
@Composable
private fun BlockedUsersPreview() {
  PolyBazaarTheme {
    BlockedUsersContent(
        uiState =
            BlockedUsersUiState(
                isLoading = false,
                users =
                    listOf(
                        BlockedUser("lea", User("lea", "", "leamoreau")),
                        BlockedUser("tom", User("tom", "", "tbecker")),
                        BlockedUser("gone", profileMissing = true),
                    ),
            ),
        onBack = {},
        onUnblock = {},
        onRetry = {},
    )
  }
}

@Preview(showBackground = true, widthDp = 412, heightDp = 924)
@Composable
private fun BlockedUsersEmptyPreview() {
  PolyBazaarTheme {
    BlockedUsersContent(
        uiState = BlockedUsersUiState(isLoading = false),
        onBack = {},
        onUnblock = {},
        onRetry = {},
    )
  }
}
