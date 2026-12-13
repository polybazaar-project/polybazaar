// Portions of this code were generated with the help of Claude Code.
// Co-authored-by: Claude Code (Claude Opus 5.5)
// Co-authored-by: Copilot (Auto)
package com.android.polybazaar.profile.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import com.android.polybazaar.R
import com.android.polybazaar.auth.model.User
import com.android.polybazaar.auth.ui.AuthRoundIconButton
import com.android.polybazaar.auth.ui.AuthTitleGroup
import com.android.polybazaar.error.model.AppError
import com.android.polybazaar.error.ui.message
import com.android.polybazaar.ui.theme.appBody
import com.android.polybazaar.ui.theme.appCaption
import com.android.polybazaar.ui.theme.appProfileName

object ProfileScreenTags {
  const val SCREEN = "profile_screen"
  const val SETTINGS_BUTTON = "profile_settings_button"
  const val LOADING_INDICATOR = "profile_loading_indicator"
  const val NAME = "profile_name"
  const val BIO = "profile_bio"
  const val ERROR_MESSAGE = "profile_error_message"
  const val EDIT_PROFILE_BUTTON = "profile_edit_profile_button"
  const val MY_BOOKINGS_BUTTON = "profile_my_bookings_button"
  const val WAITING_TO_SYNC = "profile_waiting_to_sync"
}

/**
 * The fixed parts (header, identity card, "My bookings" and "Edit profile") take about 380 dp; the
 * rest leaves the Toolbox room to show a few rows.
 */
private val MinPageHeight = 640.dp

/**
 * Profile screen of the signed-in user.
 *
 * @param profile the profile to show, or null while it loads or if it could not be loaded.
 * @param photo the encoded bytes of the saved profile photo, or null to show the default photo.
 * @param isLoading whether the profile is loading.
 * @param error the error to show, if any.
 * @param isWaitingToSync whether the bio and photo shown are an edit saved offline, not sent yet.
 * @param onEditProfile called when the user taps "Edit profile".
 * @param onOpenSettings called when the user taps the settings button.
 * @param onOpenBookings called when the user taps "My bookings".
 * @param toolbox the user's Toolbox, shown under the identity card in a bounded height.
 */
@Composable
fun ProfileContent(
    profile: User?,
    isLoading: Boolean,
    error: AppError?,
    onEditProfile: () -> Unit,
    onOpenSettings: () -> Unit,
    photo: ByteArray? = null,
    isWaitingToSync: Boolean = false,
    onOpenBookings: () -> Unit = {},
    toolbox: @Composable () -> Unit = {},
) {
  BoxWithConstraints(
      modifier =
          Modifier.fillMaxSize()
              .background(MaterialTheme.colorScheme.background)
              .safeDrawingPadding()
              .testTag(ProfileScreenTags.SCREEN)
  ) {
    // Exactly screen-high when the page fits, so it stays fixed and only the Toolbox scrolls. On a
    // shorter window, such as in landscape, the page scrolls so "Edit profile" stays reachable.
    Column(
        modifier =
            Modifier.fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .height(maxOf(maxHeight, MinPageHeight))
                .padding(start = 18.dp, end = 18.dp, bottom = 14.dp)
    ) {
      Header(onOpenSettings = onOpenSettings)
      Spacer(modifier = Modifier.height(10.dp))
      IdentityCard(
          profile = profile,
          photo = photo,
          isLoading = isLoading,
          error = error,
          isWaitingToSync = isWaitingToSync,
      )
      Spacer(modifier = Modifier.height(24.dp))
      // Takes the height the other cards leave, and its content scrolls inside that height.
      Box(modifier = Modifier.fillMaxWidth().weight(1f)) { toolbox() }
      TextButton(
          onClick = onOpenBookings,
          modifier = Modifier.fillMaxWidth().testTag(ProfileScreenTags.MY_BOOKINGS_BUTTON),
      ) {
        Text(
            text = stringResource(R.string.renter_bookings_title),
            color = MaterialTheme.colorScheme.primary,
            fontWeight = FontWeight.Bold,
        )
      }
      EditProfileButton(onClick = onEditProfile, enabled = profile != null)
    }
  }
}

@Composable
private fun Header(onOpenSettings: () -> Unit) {
  Row(
      modifier = Modifier.fillMaxWidth().heightIn(min = 54.dp),
      horizontalArrangement = Arrangement.SpaceBetween,
      verticalAlignment = Alignment.CenterVertically,
  ) {
    AuthTitleGroup(title = stringResource(R.string.profile_title))
    AuthRoundIconButton(
        iconRes = R.drawable.ic_settings,
        contentDescription = stringResource(R.string.settings_title),
        onClick = onOpenSettings,
        modifier = Modifier.testTag(ProfileScreenTags.SETTINGS_BUTTON),
    )
  }
}

/** The avatar, name and bio, or a loading indicator or an error while there is no profile. */
@Composable
private fun IdentityCard(
    profile: User?,
    photo: ByteArray?,
    isLoading: Boolean,
    error: AppError?,
    isWaitingToSync: Boolean,
) {
  val shape = RoundedCornerShape(20.dp)
  Column(
      modifier =
          Modifier.fillMaxWidth()
              .shadow(
                  elevation = 4.dp,
                  shape = shape,
                  ambientColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.04f),
                  spotColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.04f),
              )
              .background(MaterialTheme.colorScheme.surface, shape)
              .padding(16.dp),
      verticalArrangement = Arrangement.spacedBy(12.dp),
  ) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
      ProfileAvatar(savedPhoto = photo)
      if (isLoading && profile == null) {
        CircularProgressIndicator(
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(24.dp).testTag(ProfileScreenTags.LOADING_INDICATOR),
        )
      } else {
        Text(
            text = profile?.username.orEmpty(),
            color = MaterialTheme.colorScheme.onSurface,
            style = LocalTextStyle.current.merge(MaterialTheme.typography.appProfileName),
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.testTag(ProfileScreenTags.NAME),
        )
      }
    }
    profile
        ?.bio
        ?.takeIf { it.isNotBlank() }
        ?.let { bio ->
          Text(
              text = bio,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
              style = LocalTextStyle.current.merge(MaterialTheme.typography.appCaption),
              lineHeight = 1.35.em,
              maxLines = 2,
              overflow = TextOverflow.Ellipsis,
              modifier = Modifier.testTag(ProfileScreenTags.BIO),
          )
        }
    if (isWaitingToSync) {
      Text(
          text = stringResource(R.string.profile_waiting_to_sync),
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          style = LocalTextStyle.current.merge(MaterialTheme.typography.appCaption),
          modifier = Modifier.testTag(ProfileScreenTags.WAITING_TO_SYNC),
      )
    }
    error?.let {
      Text(
          text = it.message(),
          color = MaterialTheme.colorScheme.error,
          style = LocalTextStyle.current.merge(MaterialTheme.typography.appCaption),
          modifier = Modifier.testTag(ProfileScreenTags.ERROR_MESSAGE),
      )
    }
  }
}

@Composable
private fun EditProfileButton(onClick: () -> Unit, enabled: Boolean) {
  Button(
      onClick = onClick,
      enabled = enabled,
      modifier =
          Modifier.fillMaxWidth().height(82.dp).testTag(ProfileScreenTags.EDIT_PROFILE_BUTTON),
      shape = RoundedCornerShape(20.dp),
      colors =
          ButtonDefaults.buttonColors(
              containerColor = MaterialTheme.colorScheme.primary,
              contentColor = Color.White,
              disabledContainerColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.5f),
              disabledContentColor = Color.White,
          ),
  ) {
    Icon(
        painter = painterResource(R.drawable.ic_user_round_pen),
        contentDescription = null,
        tint = Color.Unspecified,
        modifier = Modifier.size(19.dp),
    )
    Spacer(modifier = Modifier.size(8.dp))
    Text(
        text = stringResource(R.string.profile_edit),
        style = LocalTextStyle.current.merge(MaterialTheme.typography.appBody),
        fontWeight = FontWeight.SemiBold,
    )
  }
}

@Preview(showBackground = true, widthDp = 412, heightDp = 844)
@Composable
private fun ProfileContentPreview() {
  ProfileContent(
      profile =
          User(
              uid = "preview",
              email = "james.richard@epfl.ch",
              username = "James Richard",
              bio = "Weekend maker, careful borrower, and always happy to share tools.",
          ),
      isLoading = false,
      error = null,
      onEditProfile = {},
      onOpenSettings = {},
  )
}
