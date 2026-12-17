// Co-authored-by: Claude Code (Claude Opus 5.5)
// Co-authored-by: Copilot (Auto)
package com.android.polybazaar.toolbox.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.android.polybazaar.R
import com.android.polybazaar.error.ui.message
import com.android.polybazaar.listing.model.ItemListing
import com.android.polybazaar.listing.model.Listing
import com.android.polybazaar.listing.model.ListingCategory
import com.android.polybazaar.listing.model.ListingType
import com.android.polybazaar.listing.model.ServiceListing
import com.android.polybazaar.listing.model.formatChf
import com.android.polybazaar.listing.ui.ListingStatusBadge
import com.android.polybazaar.listing.ui.priceUnit
import com.android.polybazaar.toolbox.model.ToolboxListingStatus
import com.android.polybazaar.toolbox.viewmodel.ToolboxUiState
import com.android.polybazaar.toolbox.viewmodel.ToolboxViewModel
import com.android.polybazaar.ui.theme.appBody
import com.android.polybazaar.ui.theme.appCardTitle
import com.android.polybazaar.ui.theme.appFine
import com.android.polybazaar.ui.theme.appIntro
import com.android.polybazaar.ui.theme.appNote
import com.android.polybazaar.ui.theme.appPrice
import com.android.polybazaar.ui.theme.availableBackground
import com.android.polybazaar.ui.theme.availableText
import java.time.LocalDate
import java.time.ZoneId

object ToolboxCardTags {
  const val LISTINGS = "toolbox_listings"
  const val LISTING_ROW = "toolbox_listing_row"
  const val LOADING_INDICATOR = "toolbox_loading_indicator"
  const val ERROR = "toolbox_error"
  const val RETRY_BUTTON = "toolbox_retry_button"
  const val EMPTY = "toolbox_empty"
  const val FILTER_ALL = "toolbox_filter_all"
  const val FILTER_ITEMS = "toolbox_filter_items"
  const val FILTER_SERVICES = "toolbox_filter_services"
  const val FILTER_EMPTY = "toolbox_filter_empty"
  const val PAUSED_BADGE = "toolbox_paused_badge"
  /** The status of an unpaused listing: available or booked today. */
  const val STATUS_BADGE = "toolbox_status_badge"
  /** When the listings last loaded from the server, shown while they may be out of date. */
  const val LAST_UPDATED = "toolbox_last_updated"
  /** Shown, above any draft, when the listings never loaded from the server on this device. */
  const val NEVER_SYNCED = "toolbox_never_synced"
  /** Reloads the Toolbox from the never-synced state, once the user is back online. */
  const val NEVER_SYNCED_RETRY_BUTTON = "toolbox_never_synced_retry_button"
  /** Under a listing created or changed offline and not saved yet. */
  const val WAITING_TO_SYNC = "toolbox_waiting_to_sync"
  /** Under a draft created offline that was refused when published (#714). */
  const val REFUSED = "toolbox_refused"
  /** Asks to delete a refused draft, opened by tapping its row. */
  const val REFUSED_DIALOG = "toolbox_refused_dialog"
  const val REFUSED_DELETE_BUTTON = "toolbox_refused_delete_button"
  const val REFUSED_CANCEL_BUTTON = "toolbox_refused_cancel_button"
}

/** @param onOpenListing called with a listing's id when the user taps its row. */
@Composable
fun ToolboxCard(viewModel: ToolboxViewModel, onOpenListing: (String) -> Unit = {}) {
  val uiState by viewModel.uiState.collectAsState()
  ToolboxContent(
      uiState = uiState,
      onRetry = viewModel::loadListings,
      onTypeSelected = viewModel::selectType,
      onOpenListing = onOpenListing,
      onDeleteRefusedDraft = viewModel::deleteRefusedDraft,
  )
}

/**
 * The "My Toolbox" card of the profile, listing the user's own listings. The buttons under the
 * title show all of them (All, selected by default) or only items or services; [onTypeSelected]
 * gets the chosen type, or null for All.
 *
 * Fills the height it is given: the title stays in place and the rows scroll inside the card, so it
 * needs a bounded height.
 *
 * Each row shows its listing's status on [today]: paused, booked today or available. A row whose
 * status needs bookings that could not be loaded shows none, and so does a draft created offline,
 * which cannot be opened until it is published. A row not saved yet says it is waiting to sync. A
 * draft refused when published says so instead (#714); tapping it asks to delete it.
 *
 * Under the title, when the listings may be out of date, it says when they last loaded from the
 * server, as a time in [zone], with its date unless that is [today].
 *
 * @param onOpenListing called with a listing's id when the user taps its row.
 * @param onDeleteRefusedDraft called with a refused draft's id once the user confirms deleting it.
 */
@Composable
fun ToolboxContent(
    uiState: ToolboxUiState,
    onRetry: () -> Unit,
    onTypeSelected: (ListingType?) -> Unit,
    modifier: Modifier = Modifier,
    onOpenListing: (String) -> Unit = {},
    today: LocalDate = LocalDate.now(),
    zone: ZoneId = ZoneId.systemDefault(),
    onDeleteRefusedDraft: (String) -> Unit = {},
) {
  // Saveable, so the question survives a rotation.
  var refusedToDelete by rememberSaveable { mutableStateOf<String?>(null) }
  refusedToDelete?.let { id ->
    DeleteRefusedDraftDialog(
        onConfirm = {
          refusedToDelete = null
          onDeleteRefusedDraft(id)
        },
        onDismiss = { refusedToDelete = null },
    )
  }
  val shape = RoundedCornerShape(20.dp)
  Column(
      modifier =
          modifier
              .fillMaxSize()
              .background(MaterialTheme.colorScheme.surface, shape)
              .border(1.dp, MaterialTheme.colorScheme.outline, shape)
              .padding(16.dp),
      verticalArrangement = Arrangement.spacedBy(12.dp),
  ) {
    // A tighter group than the rest of the card, so the header takes less of the profile.
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
      Text(
          text = stringResource(R.string.toolbox_title),
          color = MaterialTheme.colorScheme.onSurface,
          style = LocalTextStyle.current.merge(MaterialTheme.typography.appCardTitle),
          fontWeight = FontWeight.Bold,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
      )
      val lastSyncedAt = uiState.lastSyncedAt
      if (uiState.showsLastUpdated && lastSyncedAt != null) {
        // From the configuration, so the date follows a change of locale.
        val locale = LocalConfiguration.current.locales[0]
        Text(
            text = lastUpdated(lastSyncedAt, today, zone, locale).label(),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = LocalTextStyle.current.merge(MaterialTheme.typography.appNote),
            modifier = Modifier.testTag(ToolboxCardTags.LAST_UPDATED),
        )
      }
      // The filters get their own line, so the title keeps its full width on narrow phones.
      if (uiState.listings.isNotEmpty()) {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
          TypeFilterButton(
              text = stringResource(R.string.toolbox_filter_all),
              isSelected = uiState.selectedType == null,
              onClick = { onTypeSelected(null) },
              modifier = Modifier.testTag(ToolboxCardTags.FILTER_ALL),
          )
          TypeFilterButton(
              text = stringResource(R.string.toolbox_filter_items),
              isSelected = uiState.selectedType == ListingType.ITEM,
              onClick = { onTypeSelected(ListingType.ITEM) },
              modifier = Modifier.testTag(ToolboxCardTags.FILTER_ITEMS),
          )
          TypeFilterButton(
              text = stringResource(R.string.toolbox_filter_services),
              isSelected = uiState.selectedType == ListingType.SERVICE,
              onClick = { onTypeSelected(ListingType.SERVICE) },
              modifier = Modifier.testTag(ToolboxCardTags.FILTER_SERVICES),
          )
        }
      }
    }
    uiState.error?.let { error ->
      Row(
          modifier = Modifier.fillMaxWidth().testTag(ToolboxCardTags.ERROR),
          verticalAlignment = Alignment.CenterVertically,
      ) {
        Text(
            text = error.message(),
            color = MaterialTheme.colorScheme.error,
            style = LocalTextStyle.current.merge(MaterialTheme.typography.appBody),
            modifier = Modifier.weight(1f),
        )
        TextButton(onClick = onRetry, modifier = Modifier.testTag(ToolboxCardTags.RETRY_BUTTON)) {
          Text(
              text = stringResource(R.string.browse_retry),
              color = MaterialTheme.colorScheme.primary,
              fontWeight = FontWeight.Bold,
          )
        }
      }
    }
    // Once listings are shown, a reload keeps them on screen instead of a spinner. Drafts created
    // offline do not count: shown from the device, they say nothing of the listings loaded.
    val onlyDrafts = uiState.listings.all { it.listingId in uiState.draftIds }
    when {
      uiState.isLoading && onlyDrafts ->
          Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator(
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(32.dp).testTag(ToolboxCardTags.LOADING_INDICATOR),
            )
          }
      // Above any draft, so the user does not take the drafts for all their listings.
      uiState.neverSynced ->
          // With an error shown, its own Retry is already there.
          NeverSyncedMessage(onRetry = onRetry.takeIf { uiState.error == null })
      uiState.listings.isEmpty() && uiState.error == null ->
          Text(
              text = stringResource(R.string.toolbox_empty),
              color = MaterialTheme.colorScheme.onSurfaceVariant,
              style = LocalTextStyle.current.merge(MaterialTheme.typography.appIntro),
              modifier = Modifier.testTag(ToolboxCardTags.EMPTY),
          )
    }
    val filteredListings = uiState.filteredListings
    if (filteredListings.isNotEmpty()) {
      LazyColumn(
          modifier = Modifier.fillMaxWidth().weight(1f).testTag(ToolboxCardTags.LISTINGS),
          verticalArrangement = Arrangement.spacedBy(12.dp),
      ) {
        items(filteredListings) { listing ->
          // A listing loaded from the repository always has its id.
          val id = listing.listingId
          val isRefused = id in uiState.refusedDraftIds
          // A draft opens nothing until it is published; a refused one asks to delete it (#714).
          val onClick: (() -> Unit)? =
              when {
                id == null -> null
                isRefused -> ({ refusedToDelete = id })
                id in uiState.draftIds -> null
                else -> ({ onOpenListing(id) })
              }
          ToolboxListingRow(
              listing = listing,
              status = uiState.statusOf(listing, today),
              isWaitingToSync = id in uiState.waitingToSync,
              isRefused = isRefused,
              onClick = onClick,
          )
        }
      }
    } else if (uiState.listings.isNotEmpty()) {
      // Only reached with a filter selected: the user has listings, none of that type.
      Text(
          text =
              stringResource(
                  when (uiState.selectedType) {
                    ListingType.SERVICE -> R.string.toolbox_empty_services
                    else -> R.string.toolbox_empty_items
                  }
              ),
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          style = LocalTextStyle.current.merge(MaterialTheme.typography.appIntro),
          modifier = Modifier.testTag(ToolboxCardTags.FILTER_EMPTY),
      )
    }
  }
}

/**
 * Says the Toolbox needs one load online before it can show offline. Nothing reloads by itself when
 * the connection returns, so [onRetry], when not null, adds a Retry button.
 */
@Composable
private fun NeverSyncedMessage(onRetry: (() -> Unit)?) {
  Column {
    Text(
        text = stringResource(R.string.toolbox_never_synced),
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        style = LocalTextStyle.current.merge(MaterialTheme.typography.appIntro),
        modifier = Modifier.testTag(ToolboxCardTags.NEVER_SYNCED),
    )
    onRetry?.let {
      TextButton(
          onClick = it,
          modifier = Modifier.testTag(ToolboxCardTags.NEVER_SYNCED_RETRY_BUTTON),
      ) {
        Text(
            text = stringResource(R.string.browse_retry),
            color = MaterialTheme.colorScheme.primary,
            fontWeight = FontWeight.Bold,
        )
      }
    }
  }
}

/**
 * A pill that filters the listings by type, styled like the Browse category selector but more
 * compact, so the Toolbox header stays short.
 */
@Composable
private fun TypeFilterButton(
    text: String,
    isSelected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
  val shape = RoundedCornerShape(24.dp)
  Text(
      text = text,
      color =
          if (isSelected) MaterialTheme.colorScheme.primary
          else MaterialTheme.colorScheme.onSurfaceVariant,
      style = LocalTextStyle.current.merge(MaterialTheme.typography.appBody),
      fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
      modifier =
          modifier
              .semantics { selected = isSelected }
              .clip(shape)
              .background(
                  if (isSelected) MaterialTheme.colorScheme.secondaryContainer
                  else MaterialTheme.colorScheme.surface
              )
              .border(
                  1.dp,
                  if (isSelected) MaterialTheme.colorScheme.primary
                  else MaterialTheme.colorScheme.outline,
                  shape,
              )
              .clickable(onClick = onClick)
              .padding(horizontal = 16.dp, vertical = 6.dp),
  )
}

/** Asks whether to delete a draft refused when published (#714). */
@Composable
private fun DeleteRefusedDraftDialog(onConfirm: () -> Unit, onDismiss: () -> Unit) {
  AlertDialog(
      onDismissRequest = onDismiss,
      modifier = Modifier.testTag(ToolboxCardTags.REFUSED_DIALOG),
      containerColor = MaterialTheme.colorScheme.surface,
      title = {
        Text(
            text = stringResource(R.string.toolbox_refused_dialog_title),
            color = MaterialTheme.colorScheme.onSurface,
        )
      },
      text = {
        Text(
            text = stringResource(R.string.toolbox_refused_dialog_text),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      },
      confirmButton = {
        TextButton(
            onClick = onConfirm,
            modifier = Modifier.testTag(ToolboxCardTags.REFUSED_DELETE_BUTTON),
        ) {
          Text(
              text = stringResource(R.string.toolbox_refused_delete),
              color = MaterialTheme.colorScheme.error,
          )
        }
      },
      dismissButton = {
        TextButton(
            onClick = onDismiss,
            modifier = Modifier.testTag(ToolboxCardTags.REFUSED_CANCEL_BUTTON),
        ) {
          Text(
              text = stringResource(R.string.common_cancel),
              color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
      },
  )
}

/**
 * @param status what the badge after the title says, or null for no badge.
 * @param isWaitingToSync whether to say the listing is not saved yet.
 * @param isRefused whether it is a draft refused when published; tapping it then asks to delete it.
 * @param onClick called when the user taps the row, or null for a row that cannot be tapped.
 */
@Composable
private fun ToolboxListingRow(
    listing: Listing,
    status: ToolboxListingStatus?,
    isWaitingToSync: Boolean,
    isRefused: Boolean,
    onClick: (() -> Unit)?,
) {
  val shape = RoundedCornerShape(18.dp)
  val openLabel =
      stringResource(if (isRefused) R.string.toolbox_refused_action else R.string.open_listing)
  // Clipped first, so the ripple follows the row's rounded corners.
  val clickModifier =
      // Merged, so TalkBack reads a row that cannot be tapped as one item, like the others.
      if (onClick == null) Modifier.semantics(mergeDescendants = true) {}
      else
          Modifier.clip(shape)
              // Role.Button and the label let TalkBack announce the row as "Open listing".
              .clickable(role = Role.Button, onClickLabel = openLabel, onClick = onClick)
  Column(
      modifier =
          Modifier.fillMaxWidth()
              .then(clickModifier)
              .background(MaterialTheme.colorScheme.background, shape)
              .border(1.dp, MaterialTheme.colorScheme.outline, shape)
              .padding(horizontal = 14.dp, vertical = 12.dp)
              .testTag(ToolboxCardTags.LISTING_ROW),
      verticalArrangement = Arrangement.spacedBy(4.dp),
  ) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      Text(
          text = listing.title,
          color = MaterialTheme.colorScheme.onSurface,
          style = LocalTextStyle.current.merge(MaterialTheme.typography.appPrice),
          fontWeight = FontWeight.Bold,
          maxLines = 2,
          overflow = TextOverflow.Ellipsis,
          // Not filling: the badge follows a short title, and a long one wraps, then is cut, before
          // the badge.
          modifier = Modifier.weight(1f, fill = false),
      )
      status?.let { StatusBadge(it) }
    }
    Row {
      Text(
          text = "${stringResource(listing.category.displayNameRes)} · ",
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          style = LocalTextStyle.current.merge(MaterialTheme.typography.appIntro),
      )
      Text(
          text = formatChf(listing.price),
          color = MaterialTheme.colorScheme.primary,
          style = LocalTextStyle.current.merge(MaterialTheme.typography.appIntro),
          fontWeight = FontWeight.Bold,
      )
      Spacer(modifier = Modifier.width(4.dp))
      Text(
          text = priceUnit(listing.category.type),
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          style = LocalTextStyle.current.merge(MaterialTheme.typography.appIntro),
      )
    }
    if (isWaitingToSync) {
      Text(
          text = stringResource(R.string.toolbox_waiting_to_sync),
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          style = LocalTextStyle.current.merge(MaterialTheme.typography.appNote),
          modifier = Modifier.testTag(ToolboxCardTags.WAITING_TO_SYNC),
      )
    }
    if (isRefused) {
      Text(
          text = stringResource(R.string.toolbox_refused),
          color = MaterialTheme.colorScheme.error,
          style = LocalTextStyle.current.merge(MaterialTheme.typography.appNote),
          modifier = Modifier.testTag(ToolboxCardTags.REFUSED),
      )
    }
  }
}

/**
 * The badge after a row's title. Paused uses the listing detail's badge: paused listings are hidden
 * from everyone else, so the owner needs to spot them. No vertical padding, so every row is as tall
 * as one without a badge.
 */
@Composable
private fun StatusBadge(status: ToolboxListingStatus) {
  when (status) {
    ToolboxListingStatus.Paused ->
        ListingStatusBadge(Modifier.testTag(ToolboxCardTags.PAUSED_BADGE), verticalPadding = 0.dp)
    ToolboxListingStatus.Available ->
        StatusPill(
            text = stringResource(R.string.toolbox_status_available),
            textColor = MaterialTheme.colorScheme.availableText,
            background = MaterialTheme.colorScheme.availableBackground,
        )
    ToolboxListingStatus.BookedToday ->
        StatusPill(
            text = stringResource(R.string.toolbox_status_booked_today),
            textColor = MaterialTheme.colorScheme.surface,
            background = MaterialTheme.colorScheme.primary,
        )
  }
}

/** A pill shaped like [ListingStatusBadge], in the colours of its status. */
@Composable
private fun StatusPill(text: String, textColor: Color, background: Color) {
  Text(
      text = text.uppercase(),
      color = textColor,
      style = LocalTextStyle.current.merge(MaterialTheme.typography.appFine),
      fontWeight = FontWeight.SemiBold,
      maxLines = 1,
      modifier =
          Modifier.testTag(ToolboxCardTags.STATUS_BADGE)
              .background(background, CircleShape)
              .padding(horizontal = 10.dp),
  )
}

@Preview(showBackground = true, widthDp = 412, heightDp = 320)
@Composable
internal fun ToolboxContentPreview() {
  ToolboxContent(
      uiState =
          ToolboxUiState(
              listings =
                  listOf(
                      ItemListing(
                          ListingCategory.ITEM_TOOLS,
                          8.0,
                          "Bosch drill set",
                          "",
                          listingId = "drill",
                          isPaused = true,
                      ),
                      ServiceListing(
                          ListingCategory.SERVICE_TUTORING,
                          25.0,
                          "Math tutoring",
                          "",
                          listingId = "math",
                      ),
                  ),
              bookings = emptyList(),
          ),
      onRetry = {},
      onTypeSelected = {},
  )
}
