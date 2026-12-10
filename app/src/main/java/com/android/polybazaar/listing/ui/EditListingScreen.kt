// Co-authored-by: Claude Code (Claude Opus 5.5, Claude Fable 5.2)
// Co-authored-by: Copilot (Auto)
package com.android.polybazaar.listing.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.android.polybazaar.R
import com.android.polybazaar.auth.ui.AuthBackButton
import com.android.polybazaar.auth.ui.AuthCard
import com.android.polybazaar.auth.ui.AuthPrimaryButton
import com.android.polybazaar.auth.ui.AuthSecondaryButton
import com.android.polybazaar.auth.ui.AuthTitleGroup
import com.android.polybazaar.error.ui.message
import com.android.polybazaar.listing.model.Listing
import com.android.polybazaar.listing.model.ListingRules
import com.android.polybazaar.listing.model.ListingType
import com.android.polybazaar.listing.viewmodel.ListingFormUiState
import com.android.polybazaar.listing.viewmodel.ListingFormViewModel
import com.android.polybazaar.ui.theme.appBody
import com.android.polybazaar.ui.theme.appCaption
import com.android.polybazaar.ui.theme.appCardTitle
import com.android.polybazaar.ui.theme.appNote
import java.time.LocalDate
import kotlinx.coroutines.Dispatchers

/**
 * Tags of the parts only the "Edit listing" screen has. The form fields keep their
 * [CreateListingScreenTags], since both screens share them.
 */
object EditListingScreenTags {
  const val SCREEN = "edit_listing_screen"
  const val BACK_BUTTON = "edit_listing_back_button"
  const val LOADING_INDICATOR = "edit_listing_loading_indicator"
  const val LOAD_ERROR = "edit_listing_load_error"
  const val RETRY_BUTTON = "edit_listing_retry_button"
  const val TYPE_LOCKED = "edit_listing_type_locked"
  const val ERROR_MESSAGE = "edit_listing_error_message"
  const val CANCEL_BUTTON = "edit_listing_cancel_button"
  const val SAVE_BUTTON = "edit_listing_save_button"
  const val SYNC_BADGE = "edit_listing_sync_badge"
  const val DECLINE_DIALOG = "edit_listing_decline_dialog"
  const val DECLINE_TEXT = "edit_listing_decline_text"
  const val DECLINE_CONFIRM = "edit_listing_decline_confirm"
  const val DECLINE_DISMISS = "edit_listing_decline_dismiss"
}

/**
 * "Edit listing" screen: the listing form filled with a saved listing.
 *
 * @param listingViewModel built with the id of the listing to edit.
 * @param onBack called when the user leaves without saving, with the back button or Cancel. Not
 *   while saving: leaving cancels the save, which can leave the listing pointing at deleted photos.
 * @param onListingSaved called once the changes have been saved.
 * @param onListingQueued called once the changes, made offline, have been kept to save later.
 * @param onDeclinesFailed called just before [onListingSaved] when the changes were saved but some
 *   waiting requests for days no longer offered could not be declined (#402).
 */
@Composable
fun EditListingScreen(
    listingViewModel: ListingFormViewModel,
    onBack: () -> Unit = {},
    onListingSaved: (Listing) -> Unit = {},
    onListingQueued: () -> Unit = {},
    onDeclinesFailed: () -> Unit = {},
) {
  // Collected without dispatching for the same reason as on the Create screen: a text field that
  // lags behind its input can jump its cursor or drop characters.
  val uiState by listingViewModel.uiState.collectAsState(context = Dispatchers.Main.immediate)
  val storedPhotoBytes by listingViewModel.storedPhotoBytes.collectAsState()
  val actions = remember(listingViewModel) { listingFormActions(listingViewModel) }
  LaunchedEffect(uiState.savedListing) {
    uiState.savedListing?.let { savedListing ->
      if (uiState.declinesFailed) onDeclinesFailed()
      onListingSaved(savedListing)
      // Handled, so recreating the screen (on rotation, say) must not handle it again.
      listingViewModel.clearSavedListing()
    }
  }
  LaunchedEffect(uiState.isQueued) {
    if (uiState.isQueued) {
      onListingQueued()
      listingViewModel.clearQueued()
    }
  }
  // Leaving clears the ViewModel and cancels the save. If Firestore already has the update, the
  // repository still deletes the photos it just uploaded, so the system back waits for the save.
  BackHandler(enabled = uiState.isSaving) {}

  EditListingContent(
      uiState = uiState,
      actions = actions,
      onBack = onBack,
      onRetry = listingViewModel::loadListing,
      storedPhotoBytes = storedPhotoBytes,
      onConfirmDecline = listingViewModel::confirmDecline,
      onDismissDecline = listingViewModel::dismissDecline,
  )
}

/**
 * The "Edit listing" form, drawn from [uiState]. While the listing loads it shows a spinner, and if
 * the load fails the error with Retry, since there is nothing to edit yet. The type of a saved
 * listing cannot change, so its selector is locked.
 *
 * @param onRetry loads the listing again after a failure.
 * @param storedPhotoBytes the saved photos downloaded so far, by Storage path, for their
 *   thumbnails.
 * @param locationMap the location picker's map, replaced in tests.
 * @param onConfirmDecline saves the edit and declines the requests
 *   [ListingFormUiState.requestsToDecline] counts.
 * @param onDismissDecline closes that dialog without saving.
 */
@Composable
fun EditListingContent(
    uiState: ListingFormUiState,
    actions: ListingFormActions,
    onBack: () -> Unit,
    onRetry: () -> Unit,
    storedPhotoBytes: Map<String, ByteArray> = emptyMap(),
    locationMap: ListingLocationMap = DefaultListingLocationMap,
    onConfirmDecline: () -> Unit = {},
    onDismissDecline: () -> Unit = {},
) {
  val errorScroll = rememberListingErrorScroll(uiState, actions.onSave)
  if (uiState.requestsToDecline > 0) {
    DeclineRequestsDialog(
        count = uiState.requestsToDecline,
        onConfirm = onConfirmDecline,
        onDismiss = onDismissDecline,
    )
  }
  Column(
      modifier =
          Modifier.fillMaxSize()
              .background(MaterialTheme.colorScheme.background)
              .safeDrawingPadding()
              .verticalScroll(rememberScrollState())
              .testTag(EditListingScreenTags.SCREEN)
  ) {
    // Like the system back, which EditListingScreen blocks while saving.
    EditListingHeader(onBack = onBack, enabled = !uiState.isSaving)
    val loadError = uiState.loadError
    when {
      uiState.isLoading -> LoadingIndicator()
      loadError != null -> LoadError(text = loadError.message(), onRetry = onRetry)
      else -> {
        // The form shows the edit made offline, until it is saved.
        if (uiState.isEditQueued) {
          ListingStatusBadge(
              Modifier.padding(horizontal = 18.dp).testTag(EditListingScreenTags.SYNC_BADGE),
              text = R.string.listing_detail_waiting_to_sync,
          )
        }
        ListingTypeSelector(
            selected = uiState.type,
            onSelect = actions.onTypeSelected,
            enabled = uiState.canChangeType,
            label = stringResource(R.string.edit_listing_type_label),
        )
        Text(
            text = stringResource(R.string.edit_listing_type_locked),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = LocalTextStyle.current.merge(MaterialTheme.typography.appCaption),
            modifier =
                Modifier.padding(horizontal = 18.dp, vertical = 6.dp)
                    .testTag(EditListingScreenTags.TYPE_LOCKED),
        )
        AuthCard {
          ListingPhotosField(
              photos = uiState.photos,
              actions = actions,
              // The repository is still reading these photos, so none may be removed or replaced.
              enabled = !uiState.isSaving,
              showError = uiState.showPhotoError,
              storedPhotos = uiState.storedPhotos,
              storedPhotoBytes = storedPhotoBytes,
          )
          ListingDetailsFields(
              uiState = uiState,
              actions = actions,
              errorScroll = errorScroll,
              priceHint = stringResource(R.string.edit_listing_price_hint),
              locationMap = locationMap,
          )
        }
        EditListingFooter(uiState = uiState, onCancel = onBack, onSave = errorScroll::save)
      }
    }
  }
}

/** The back button with the "EDIT / Listing" title, like the "Edit profile" screen. */
@Composable
private fun EditListingHeader(onBack: () -> Unit, enabled: Boolean) {
  Row(
      modifier = Modifier.fillMaxWidth().height(54.dp).padding(horizontal = 18.dp),
      horizontalArrangement = Arrangement.spacedBy(15.dp),
      verticalAlignment = Alignment.CenterVertically,
  ) {
    AuthBackButton(
        onClick = onBack,
        enabled = enabled,
        modifier = Modifier.testTag(EditListingScreenTags.BACK_BUTTON),
    )
    AuthTitleGroup(
        title = stringResource(R.string.edit_listing_title),
        eyebrow = stringResource(R.string.edit_listing_eyebrow),
    )
  }
}

/** The save error, if any, then "Cancel" and "Save changes" side by side. */
@Composable
private fun EditListingFooter(
    uiState: ListingFormUiState,
    onCancel: () -> Unit,
    onSave: () -> Unit,
) {
  uiState.saveError?.let {
    Text(
        text = it.message(),
        color = MaterialTheme.colorScheme.error,
        style = LocalTextStyle.current.merge(MaterialTheme.typography.appCaption),
        modifier =
            Modifier.padding(horizontal = 18.dp).testTag(EditListingScreenTags.ERROR_MESSAGE),
    )
  }
  Row(
      modifier =
          Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 10.dp).height(48.dp),
      horizontalArrangement = Arrangement.spacedBy(8.dp),
  ) {
    AuthSecondaryButton(
        text = stringResource(R.string.common_cancel),
        onClick = onCancel,
        // Leaving during the save would cancel it, see EditListingScreen.
        enabled = !uiState.isSaving,
        modifier = Modifier.weight(1f).fillMaxSize().testTag(EditListingScreenTags.CANCEL_BUTTON),
    )
    AuthPrimaryButton(
        text =
            stringResource(
                if (uiState.isSaving) R.string.edit_listing_saving else R.string.edit_listing_save
            ),
        onClick = onSave,
        enabled = uiState.canAttemptSave,
        modifier = Modifier.weight(1f).fillMaxSize().testTag(EditListingScreenTags.SAVE_BUTTON),
    )
  }
}

/**
 * Asks the lender to confirm saving, which declines [count] waiting requests asking for days they
 * no longer offer (#402). Dismissing saves nothing.
 */
@Composable
private fun DeclineRequestsDialog(count: Int, onConfirm: () -> Unit, onDismiss: () -> Unit) {
  AlertDialog(
      onDismissRequest = onDismiss,
      containerColor = MaterialTheme.colorScheme.surface,
      shape = RoundedCornerShape(20.dp),
      modifier = Modifier.testTag(EditListingScreenTags.DECLINE_DIALOG),
      title = {
        Text(
            text = stringResource(R.string.edit_listing_decline_title),
            color = MaterialTheme.colorScheme.onSurface,
            style = LocalTextStyle.current.merge(MaterialTheme.typography.appCardTitle),
            fontWeight = FontWeight.Bold,
        )
      },
      text = {
        Text(
            text = pluralStringResource(R.plurals.edit_listing_decline_text, count, count),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = LocalTextStyle.current.merge(MaterialTheme.typography.appNote),
            lineHeight = 18.sp,
            modifier = Modifier.testTag(EditListingScreenTags.DECLINE_TEXT),
        )
      },
      confirmButton = {
        TextButton(
            onClick = onConfirm,
            modifier = Modifier.testTag(EditListingScreenTags.DECLINE_CONFIRM),
        ) {
          Text(
              text = stringResource(R.string.edit_listing_decline_confirm),
              color = MaterialTheme.colorScheme.error,
              style = LocalTextStyle.current.merge(MaterialTheme.typography.appBody),
              fontWeight = FontWeight.SemiBold,
          )
        }
      },
      dismissButton = {
        TextButton(
            onClick = onDismiss,
            modifier = Modifier.testTag(EditListingScreenTags.DECLINE_DISMISS),
        ) {
          Text(
              text = stringResource(R.string.common_cancel),
              color = MaterialTheme.colorScheme.onSurfaceVariant,
              style = LocalTextStyle.current.merge(MaterialTheme.typography.appBody),
              fontWeight = FontWeight.SemiBold,
          )
        }
      },
  )
}

@Composable
private fun LoadingIndicator() {
  Box(
      modifier = Modifier.fillMaxWidth().padding(vertical = 24.dp),
      contentAlignment = Alignment.Center,
  ) {
    CircularProgressIndicator(
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.size(32.dp).testTag(EditListingScreenTags.LOADING_INDICATOR),
    )
  }
}

/** Why the listing could not be loaded, with Retry, like on the listing detail screen. */
@Composable
private fun LoadError(text: String, onRetry: () -> Unit) {
  Row(
      modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 8.dp),
      verticalAlignment = Alignment.CenterVertically,
  ) {
    Text(
        text = text,
        color = MaterialTheme.colorScheme.error,
        style = LocalTextStyle.current.merge(MaterialTheme.typography.appBody),
        modifier = Modifier.weight(1f).testTag(EditListingScreenTags.LOAD_ERROR),
    )
    TextButton(onClick = onRetry, modifier = Modifier.testTag(EditListingScreenTags.RETRY_BUTTON)) {
      Text(
          text = stringResource(R.string.edit_listing_retry),
          color = MaterialTheme.colorScheme.primary,
          fontWeight = FontWeight.Bold,
      )
    }
  }
}

@Preview(showBackground = true, widthDp = 412, heightDp = 924)
@Composable
private fun EditListingContentPreview() {
  EditListingContent(
      uiState =
          ListingFormUiState(
              today = LocalDate.now(),
              listingId = "preview",
              title = "Bosch drill set",
              description = "Cordless drill with two batteries and a set of bits.",
              price = "12",
              refundValue = "150",
              category = ListingRules.categoriesFor(ListingType.ITEM).first(),
          ),
      actions = ListingFormActions(),
      onBack = {},
      onRetry = {},
  )
}
