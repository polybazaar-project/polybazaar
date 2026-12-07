// Co-authored-by: Claude Code (Claude Opus 5.5)
// Co-authored-by: Copilot (Auto)
package com.android.polybazaar.listing.ui

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.android.polybazaar.R
import com.android.polybazaar.auth.model.User
import com.android.polybazaar.auth.ui.AuthBackButton
import com.android.polybazaar.auth.ui.AuthPrimaryButton
import com.android.polybazaar.booking.model.Booking
import com.android.polybazaar.booking.model.BookingStatus
import com.android.polybazaar.booking.model.formatRuns
import com.android.polybazaar.booking.model.groupIntoRuns
import com.android.polybazaar.error.ui.message
import com.android.polybazaar.listing.model.ItemListing
import com.android.polybazaar.listing.model.Listing
import com.android.polybazaar.listing.model.ListingCategory
import com.android.polybazaar.listing.model.ListingPendingDetails
import com.android.polybazaar.listing.model.formatChf
import com.android.polybazaar.listing.viewmodel.ListingDetailUiState
import com.android.polybazaar.listing.viewmodel.ListingDetailViewModel
import com.android.polybazaar.profile.ui.ProfileAvatar
import com.android.polybazaar.ui.theme.appBody
import com.android.polybazaar.ui.theme.appCaption
import com.android.polybazaar.ui.theme.appFine
import com.android.polybazaar.ui.theme.appHeading
import com.android.polybazaar.ui.theme.appNote
import com.android.polybazaar.ui.theme.appNoteMultiline
import com.android.polybazaar.ui.theme.listingPhotoPlaceholder

object ListingDetailScreenTags {
  const val SCREEN = "listing_detail_screen"
  const val BACK_BUTTON = "listing_detail_back_button"
  const val LOADING_INDICATOR = "listing_detail_loading_indicator"
  const val ERROR_MESSAGE = "listing_detail_error_message"
  const val RETRY_BUTTON = "listing_detail_retry_button"
  const val CATEGORY = "listing_detail_category"
  const val CONDITION = "listing_detail_condition"
  const val TITLE = "listing_detail_title"
  const val LOCATION = "listing_detail_location"
  const val DESCRIPTION = "listing_detail_description"
  const val TERMS = "listing_detail_terms"
  const val LENDER = "listing_detail_lender"
  const val LENDER_NAME = "listing_detail_lender_name"
  const val LENDER_ERROR = "listing_detail_lender_error"
  const val LENDER_RETRY_BUTTON = "listing_detail_lender_retry_button"
  const val MESSAGE_BUTTON = "listing_detail_message_button"
  const val PRICE = "listing_detail_price"
  const val DEPOSIT = "listing_detail_deposit"
  const val CHOOSE_DATES_BUTTON = "listing_detail_choose_dates_button"
  const val BOOKING_NOTE = "listing_detail_booking_note"
  const val OWN_BOOKINGS = "listing_detail_own_bookings"
  const val EDIT_BUTTON = "listing_detail_edit_button"
  const val BOOKING_REQUESTS_BUTTON = "listing_detail_booking_requests_button"
  const val OWNER_MENU_BUTTON = "listing_detail_owner_menu_button"
  const val PAUSE_ITEM = "listing_detail_pause_item"
  const val RESUME_ITEM = "listing_detail_resume_item"
  const val DELETE_ITEM = "listing_detail_delete_item"
  const val DELETE_DIALOG = "listing_detail_delete_dialog"
  const val DELETE_CONFIRM = "listing_detail_delete_confirm"
  const val DELETE_CANCEL = "listing_detail_delete_cancel"
  const val PHOTOS = "listing_detail_photos"
  const val PHOTO = "listing_detail_photo"
  const val PHOTO_COUNTER = "listing_detail_photo_counter"
  const val FULL_SCREEN_PHOTOS = "listing_detail_full_screen_photos"
  const val FULL_SCREEN_CLOSE = "listing_detail_full_screen_close"
  const val PAUSED_BADGE = "listing_detail_paused_badge"
  const val PAUSED_NOTICE = "listing_detail_paused_notice"
  const val SYNC_BADGE = "listing_detail_sync_badge"
  const val OWNER_ACTION_ERROR = "listing_detail_owner_action_error"
}

/**
 * Where the listing detail leads; every action does nothing by default. Retry, pause and delete are
 * not here: they stay inside the screen, so [ListingDetailScreen] wires them to the ViewModel.
 *
 * @property onEdit opens the "Edit listing" screen for the listing with this id (owner only).
 * @property onOpenRequests opens the booking requests on the listing with this id (owner only).
 * @property onDeleted leaves the screen once the owner deleted the listing.
 */
class ListingDetailActions(
    val onBack: () -> Unit = {},
    val onOpenLender: (String) -> Unit = {},
    val onMessageLender: () -> Unit = {},
    val onChooseDates: () -> Unit = {},
    val onEdit: (String) -> Unit = {},
    val onOpenRequests: (String) -> Unit = {},
    val onDeleted: () -> Unit = {},
    /** Opens the renter's "My bookings", from the line listing their requests here (#401). */
    val onOpenMyBookings: () -> Unit = {},
)

/** What the screen shows, decided by [listingDetailBody]. */
internal enum class ListingDetailBody {
  LOADING,
  ERROR,
  DETAIL,
}

/**
 * Picks the screen body for [state]. A listing already shown stays shown even if a reload failed,
 * so going offline does not hide it. Before the first load has even started there is nothing to
 * show yet, which counts as loading.
 */
internal fun listingDetailBody(state: ListingDetailUiState): ListingDetailBody =
    when {
      state.listing != null -> ListingDetailBody.DETAIL
      state.error != null -> ListingDetailBody.ERROR
      else -> ListingDetailBody.LOADING
    }

/** Whether the owner may edit, pause, resume or delete: not while saving, nor once deleted. */
private val ListingDetailUiState.ownerActionsEnabled: Boolean
  get() = !isUpdating && pendingChange?.isDeleted != true

/** Side margin of the page, the x of the content in the Figma frame "Rental listing detail". */
private val PageMargin = 18.dp

/**
 * Listing detail screen: shows what [viewModel] loaded. [ListingDetailViewModel] loads the listing
 * itself when it is created, so the screen only adds Retry and the owner's pause and delete, and
 * leaves through [ListingDetailActions.onDeleted] once the listing is deleted.
 */
@Composable
fun ListingDetailScreen(viewModel: ListingDetailViewModel, actions: ListingDetailActions) {
  val uiState by viewModel.uiState.collectAsState()
  // Keyed on the flag, so it runs once per delete; onDeletedHandled() resets it, so coming back to
  // this screen (if it is still in the back stack) does not leave again.
  LaunchedEffect(uiState.isDeleted) {
    if (uiState.isDeleted) {
      actions.onDeleted()
      viewModel.onDeletedHandled()
    }
  }
  ListingDetailContent(
      uiState = uiState,
      actions = actions,
      onRetry = viewModel::loadListing,
      onSetPaused = viewModel::setPaused,
      onDelete = viewModel::deleteListing,
  )
}

/**
 * A listing as a renter sees it (Figma "Rental listing detail", #22): photo area, overview,
 * description, terms, lender, and the price with "Choose dates" pinned at the bottom.
 *
 * "Message lender" and "Choose dates" are enabled only when [ListingDetailUiState.canContactLender]
 * is true, so unknown viewers see them disabled. The owner sees "Edit listing" and a ⋮ menu to
 * pause, resume or delete the listing instead (Figma "Rental listing detail — Owner …").
 *
 * @param onRetry called when the user taps Retry after the listing failed to load.
 * @param onSetPaused called when the owner pauses (true) or resumes (false) the listing.
 * @param onDelete called once the owner confirmed the delete.
 */
@Composable
fun ListingDetailContent(
    uiState: ListingDetailUiState,
    actions: ListingDetailActions,
    onRetry: () -> Unit = {},
    onSetPaused: (Boolean) -> Unit = {},
    onDelete: () -> Unit = {},
) {
  Column(
      modifier =
          Modifier.fillMaxSize()
              .background(MaterialTheme.colorScheme.background)
              .safeDrawingPadding()
              .testTag(ListingDetailScreenTags.SCREEN)
  ) {
    val listing = uiState.listing
    when (listingDetailBody(uiState)) {
      ListingDetailBody.LOADING -> {
        BackButton(onBack = actions.onBack)
        LoadingIndicator()
      }
      ListingDetailBody.ERROR -> {
        BackButton(onBack = actions.onBack)
        LoadError(text = uiState.error?.message().orEmpty(), onRetry = onRetry)
      }
      ListingDetailBody.DETAIL ->
          // Only DETAIL has a listing; the check gives the smart cast.
          if (listing != null) {
            ListingDetail(listing, uiState, actions, onRetry, OwnerCalls(onSetPaused, onDelete))
          }
    }
  }
}

/** The owner's pause and delete, wired to the ViewModel by [ListingDetailScreen]. */
private class OwnerCalls(val onSetPaused: (Boolean) -> Unit, val onDelete: () -> Unit)

/** The scrolling details, with the booking bar kept at the bottom as in the Figma. */
@Composable
private fun ColumnScope.ListingDetail(
    listing: Listing,
    uiState: ListingDetailUiState,
    actions: ListingDetailActions,
    onRetry: () -> Unit,
    ownerCalls: OwnerCalls,
) {
  // Saveable, so the confirmation is still open after a rotation.
  var confirmingDelete by rememberSaveable { mutableStateOf(false) }
  // weight(1f): the details take the height the booking bar leaves, and scroll inside it.
  Column(modifier = Modifier.weight(1f).verticalScroll(rememberScrollState())) {
    PhotoArea(listing = listing, photos = uiState.listingPhotos, onBack = actions.onBack) {
      if (uiState.isOwner) {
        OwnerMenu(
            isPaused = listing.isPaused,
            enabled = uiState.ownerActionsEnabled,
            onSetPaused = ownerCalls.onSetPaused,
            onDeleteRequest = { confirmingDelete = true },
            // 19dp in and 11dp down, where the Figma puts the ⋮ button.
            modifier = Modifier.align(Alignment.TopEnd).padding(end = 19.dp, top = 11.dp),
        )
      }
    }
    Column(
        modifier = Modifier.padding(horizontal = PageMargin, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
      Overview(listing, uiState.pendingDetails)
      // The owner's change made offline, until it is saved.
      if (uiState.isOwner && uiState.pendingChange != null) {
        ListingStatusBadge(
            Modifier.testTag(ListingDetailScreenTags.SYNC_BADGE),
            text =
                if (uiState.pendingChange.isDeleted) R.string.listing_detail_deletion_waiting
                else R.string.listing_detail_waiting_to_sync,
        )
      }
      if (listing.isPaused) PausedNotice(text = pausedNoticeText(uiState.isOwner))
      DescriptionSection(listing, uiState.pendingDetails)
      TermsSection(listing, uiState.pendingDetails)
      LenderSection(listing, uiState, actions, onRetry)
    }
  }
  BookingBar(listing = listing, uiState = uiState, actions = actions)
  if (confirmingDelete) {
    DeleteListingDialog(
        onConfirm = {
          confirmingDelete = false
          ownerCalls.onDelete()
        },
        onDismiss = { confirmingDelete = false },
    )
  }
}

/** The paused notice's text: how to resume it for the owner, why it can't be booked for others. */
@Composable
private fun pausedNoticeText(isOwner: Boolean): String =
    stringResource(
        if (isOwner) R.string.listing_detail_owner_paused_text
        else R.string.listing_detail_renter_paused_text
    )

/** The back button, where the Figma "Listing navigation" row puts it (20dp in, 6dp down). */
@Composable
private fun BackButton(onBack: () -> Unit) {
  AuthBackButton(
      onClick = onBack,
      modifier =
          Modifier.padding(start = 20.dp, top = 6.dp).testTag(ListingDetailScreenTags.BACK_BUTTON),
  )
}

/**
 * The 190dp photo area of the Figma: the listing's photos (or the placeholder), with the back
 * button and the owner's menu drawn over them.
 */
@Composable
private fun PhotoArea(
    listing: Listing,
    photos: Map<String, ByteArray>,
    onBack: () -> Unit,
    ownerMenu: @Composable BoxScope.() -> Unit,
) {
  Box(
      modifier =
          Modifier.fillMaxWidth()
              .height(190.dp)
              .background(MaterialTheme.colorScheme.listingPhotoPlaceholder)
  ) {
    // First, so the buttons are drawn over the photos and stay tappable.
    ListingPhotos(imagePaths = listing.imagePaths, photos = photos)
    BackButton(onBack = onBack)
    ownerMenu()
  }
}

/**
 * Category, the "Paused" and condition badges, title and location. The condition badge and the
 * location show once known.
 */
@Composable
private fun Overview(listing: Listing, pending: ListingPendingDetails) {
  Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
      Text(
          text = stringResource(listing.category.displayNameRes).uppercase(),
          color = MaterialTheme.colorScheme.primary,
          style = LocalTextStyle.current.merge(MaterialTheme.typography.appFine),
          fontWeight = FontWeight.SemiBold,
          letterSpacing = 0.6.sp,
          modifier = Modifier.testTag(ListingDetailScreenTags.CATEGORY),
      )
      Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        if (listing.isPaused) {
          ListingStatusBadge(Modifier.testTag(ListingDetailScreenTags.PAUSED_BADGE))
        }
        pending.condition?.let { ConditionBadge(it) }
      }
    }
    Text(
        text = listing.title,
        color = MaterialTheme.colorScheme.onSurface,
        style = LocalTextStyle.current.merge(MaterialTheme.typography.appHeading),
        lineHeight = 27.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = (-0.4).sp,
        modifier = Modifier.testTag(ListingDetailScreenTags.TITLE),
    )
    // Left out while unknown: the pickup line already says the location is to be confirmed.
    listing.location?.let {
      // The point is only stored as an area (#23), so the line says so.
      SecondaryText(
          text = stringResource(R.string.listing_detail_location_approximate, it.name),
          style = LocalTextStyle.current.merge(MaterialTheme.typography.appNote),
          modifier = Modifier.testTag(ListingDetailScreenTags.LOCATION),
      )
    }
  }
}

/** The Figma "Listing badge": the item's condition in a pill on the right of the category. */
@Composable
private fun ConditionBadge(condition: String) {
  Text(
      text = condition.uppercase(),
      color = MaterialTheme.colorScheme.primary,
      style = LocalTextStyle.current.merge(MaterialTheme.typography.appFine),
      fontWeight = FontWeight.SemiBold,
      modifier =
          Modifier.background(MaterialTheme.colorScheme.primaryContainer, CircleShape)
              .padding(horizontal = 10.dp, vertical = 7.dp)
              .testTag(ListingDetailScreenTags.CONDITION),
  )
}

/** The description, then the specs and included items once known. */
@Composable
private fun DescriptionSection(listing: Listing, pending: ListingPendingDetails) {
  Section(title = stringResource(R.string.listing_detail_description_title)) {
    Text(
        text = listing.description,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        style = LocalTextStyle.current.merge(MaterialTheme.typography.appNote),
        lineHeight = 18.sp,
        modifier = Modifier.testTag(ListingDetailScreenTags.DESCRIPTION),
    )
    if (pending.specs.isNotEmpty()) SecondaryText(pending.specs.joinToString("  ·  "))
    if (pending.includedItems.isNotEmpty()) {
      SecondaryText(
          stringResource(R.string.listing_detail_included, pending.includedItems.joinToString())
      )
    }
  }
}

/**
 * Pickup, returns, cancellation and damage terms, and the longest rental. Only items are returned
 * or have a deposit, so services show pickup and cancellation only. Terms not known yet show the
 * Figma's "to be confirmed" text.
 */
@Composable
private fun TermsSection(listing: Listing, pending: ListingPendingDetails) {
  val item = listing as? ItemListing
  val title =
      if (item != null) R.string.listing_detail_item_terms_title
      else R.string.listing_detail_service_terms_title
  Section(title = stringResource(title)) {
    // One Text per line with no gap, as in the Figma's four-line "Condition description".
    Column(modifier = Modifier.testTag(ListingDetailScreenTags.TERMS)) {
      SecondaryText(
          stringResource(
              R.string.listing_detail_pickup,
              pending.pickupTerms ?: stringResource(R.string.listing_detail_pickup_pending),
          )
      )
      if (item != null) {
        SecondaryText(
            stringResource(
                R.string.listing_detail_returns,
                pending.returnTerms ?: stringResource(R.string.listing_detail_returns_pending),
            )
        )
      }
      SecondaryText(
          stringResource(
              R.string.listing_detail_cancellation,
              pending.cancellationPolicy
                  ?: stringResource(R.string.listing_detail_cancellation_pending),
          )
      )
      if (item != null) ItemTerms(item)
    }
  }
}

/** The terms only items have: the damage compensation and, if set, the longest rental. */
@Composable
private fun ItemTerms(item: ItemListing) {
  SecondaryText(stringResource(R.string.listing_detail_damage, formatChf(item.refundValue)))
  // Null means the lender set no limit, so there is nothing to say.
  item.maxRentalDays?.let { days ->
    SecondaryText(pluralStringResource(R.plurals.listing_detail_max_days, days, days))
  }
}

/**
 * The lender's name and bio, and "Message lender". The owner sees "(you)" after their name and no
 * "Message lender": they would be messaging themselves.
 *
 * @param onRetry reloads the listing, which also restarts a lender observation that failed.
 */
@Composable
private fun LenderSection(
    listing: Listing,
    uiState: ListingDetailUiState,
    actions: ListingDetailActions,
    onRetry: () -> Unit,
) {
  Section(title = stringResource(R.string.listing_detail_lender_title)) {
    val lender = uiState.lender
    val lenderError = uiState.lenderError
    val ownerUid = listing.ownerUid
    when {
      // A lender already shown stays shown if its stream fails later, like the listing itself.
      lender != null && ownerUid != null ->
          LenderSummary(
              lender = lender,
              isOwner = uiState.isOwner,
              photo = uiState.lenderPhoto,
              onClick = { actions.onOpenLender(ownerUid) },
          )
      // The listing stays usable without its lender, so only this section says what failed.
      lenderError != null ->
          Row(verticalAlignment = Alignment.CenterVertically) {
            SecondaryText(
                text = lenderError.message(),
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.weight(1f).testTag(ListingDetailScreenTags.LENDER_ERROR),
            )
            RetryButton(onRetry = onRetry, tag = ListingDetailScreenTags.LENDER_RETRY_BUTTON)
          }
    }
    // Null and no error: still loading, or the owner has no profile. Nothing to show in both cases.
    if (!uiState.isOwner) {
      MessageLenderButton(enabled = uiState.canContactLender, onClick = actions.onMessageLender)
    }
  }
}

/**
 * The lender's photo, then their name with the "Verified" mark and their bio. The whole row opens
 * the lender's profile, so the touch target is at least 48dp without adding space between lines.
 *
 * @param isOwner whether the viewer is this lender, who sees "(you)" after their name.
 * @param photo the encoded profile photo, or null for the default one.
 */
@Composable
private fun LenderSummary(lender: User, isOwner: Boolean, photo: ByteArray?, onClick: () -> Unit) {
  Row(
      modifier =
          Modifier.fillMaxWidth()
              .heightIn(min = 48.dp)
              // Role.Button and the label let TalkBack announce "Open lender profile".
              .clickable(
                  role = Role.Button,
                  onClickLabel = stringResource(R.string.listing_detail_open_lender),
                  onClick = onClick,
              )
              .testTag(ListingDetailScreenTags.LENDER),
      horizontalArrangement = Arrangement.spacedBy(12.dp),
      verticalAlignment = Alignment.CenterVertically,
  ) {
    // 40dp and no badge: small enough to sit next to two lines, and "Verified" is already written.
    ProfileAvatar(savedPhoto = photo, size = 40.dp, showBadge = false)
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
      // Every listing owner had a verified EPFL email when creating it (see Listing.ownerUid).
      Text(
          text =
              stringResource(
                  if (isOwner) R.string.listing_detail_owner_name
                  else R.string.listing_detail_lender_name,
                  lender.username,
              ),
          color = MaterialTheme.colorScheme.onSurface,
          style = LocalTextStyle.current.merge(MaterialTheme.typography.appBody),
          lineHeight = 19.sp,
          fontWeight = FontWeight.SemiBold,
          modifier = Modifier.testTag(ListingDetailScreenTags.LENDER_NAME),
      )
      lender.bio.takeIf { it.isNotBlank() }?.let { SecondaryText(it) }
    }
  }
}

@Composable
private fun MessageLenderButton(enabled: Boolean, onClick: () -> Unit) {
  OutlinedButton(
      onClick = onClick,
      enabled = enabled,
      modifier = Modifier.fillMaxWidth().testTag(ListingDetailScreenTags.MESSAGE_BUTTON),
      shape = RoundedCornerShape(10.dp),
      border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
      // Faded when disabled, with the same 50% as AuthPrimaryButton, so both actions match.
      colors =
          ButtonDefaults.outlinedButtonColors(
              containerColor = MaterialTheme.colorScheme.surface,
              contentColor = MaterialTheme.colorScheme.primary,
              disabledContainerColor = MaterialTheme.colorScheme.surface,
              disabledContentColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.5f),
          ),
  ) {
    // Decorative: the text says what the button does. The icon and the text take the button's
    // content colour, so they fade together when it is disabled.
    Icon(
        painter = painterResource(R.drawable.ic_message_circle),
        contentDescription = null,
        modifier = Modifier.size(17.dp),
    )
    Text(
        text = stringResource(R.string.listing_detail_message_lender),
        style = LocalTextStyle.current.merge(MaterialTheme.typography.appNote),
        fontWeight = FontWeight.SemiBold,
        modifier = Modifier.padding(start = 8.dp),
    )
  }
}

/**
 * Price per day, the deposit for items, and the main action, kept under the scrolling details:
 * "Choose dates" for a renter, "Edit listing" for the owner, with why a pause or delete failed.
 */
@Composable
private fun BookingBar(
    listing: Listing,
    uiState: ListingDetailUiState,
    actions: ListingDetailActions,
) {
  HorizontalDivider(color = MaterialTheme.colorScheme.outline)
  Column(
      modifier =
          Modifier.fillMaxWidth()
              .background(MaterialTheme.colorScheme.surface)
              .padding(start = PageMargin, end = PageMargin, top = 14.dp, bottom = 9.dp),
      verticalArrangement = Arrangement.spacedBy(10.dp),
  ) {
    // Saved listings always have an id. Still shown while paused: requests made before the pause
    // can still be accepted.
    val ownedListingId = listing.listingId
    if (uiState.isOwner && ownedListingId != null) {
      BookingRequestsButton(onClick = { actions.onOpenRequests(ownedListingId) })
    }
    if (!uiState.isOwner && uiState.ownBookings.isNotEmpty()) {
      OwnBookingsLine(bookings = uiState.ownBookings, onClick = actions.onOpenMyBookings)
    }
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
      // weight(1f): the price gives way on a narrow screen, so the button keeps its 166dp.
      PriceBlock(listing = listing, modifier = Modifier.weight(1f))
      if (uiState.isOwner) {
        // Saved listings always have an id; Edit stays disabled otherwise.
        val listingId = listing.listingId
        BarButton(
            text = stringResource(R.string.listing_detail_edit),
            icon = R.drawable.ic_pencil,
            enabled = uiState.ownerActionsEnabled && listingId != null,
            tag = ListingDetailScreenTags.EDIT_BUTTON,
            onClick = { listingId?.let(actions.onEdit) },
        )
      } else {
        BarButton(
            text = stringResource(R.string.listing_detail_choose_dates),
            icon = R.drawable.ic_arrow_right,
            enabled = uiState.canContactLender,
            tag = ListingDetailScreenTags.CHOOSE_DATES_BUTTON,
            onClick = actions.onChooseDates,
        )
      }
    }
    uiState.ownerActionError?.let {
      SecondaryText(
          text = it.message(),
          color = MaterialTheme.colorScheme.error,
          modifier = Modifier.testTag(ListingDetailScreenTags.OWNER_ACTION_ERROR),
      )
    }
    Text(
        text = stringResource(bookingNote(uiState.isOwner, listing.isPaused)),
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        style = LocalTextStyle.current.merge(MaterialTheme.typography.appFine),
        textAlign = TextAlign.Center,
        modifier = Modifier.fillMaxWidth().testTag(ListingDetailScreenTags.BOOKING_NOTE),
    )
  }
}

/**
 * The renter's own requests and bookings on this listing, such as "Your requests: 20–21 Nov
 * (waiting) · 25 Nov (confirmed)" (#401). Tapping it opens "My bookings".
 */
@Composable
private fun OwnBookingsLine(bookings: List<Booking>, onClick: () -> Unit) {
  val waiting = stringResource(R.string.listing_detail_own_booking_waiting)
  val confirmed = stringResource(R.string.listing_detail_own_booking_confirmed)
  val parts =
      bookings.joinToString(" · ") {
        val days = formatRuns(groupIntoRuns(it.days))
        "$days (${if (it.status == BookingStatus.CONFIRMED) confirmed else waiting})"
      }
  Text(
      text = stringResource(R.string.listing_detail_own_bookings, parts),
      color = MaterialTheme.colorScheme.primary,
      style = LocalTextStyle.current.merge(MaterialTheme.typography.appNoteMultiline),
      fontWeight = FontWeight.SemiBold,
      modifier =
          Modifier.fillMaxWidth()
              .clickable(role = Role.Button, onClick = onClick)
              .testTag(ListingDetailScreenTags.OWN_BOOKINGS),
  )
}

/**
 * The line under the booking bar's button: who can see the listing for its owner, the price
 * reassurance for a renter.
 */
@StringRes
internal fun bookingNote(isOwner: Boolean, isPaused: Boolean): Int =
    when {
      !isOwner -> R.string.listing_detail_reassurance
      isPaused -> R.string.listing_detail_owner_paused_reassurance
      else -> R.string.listing_detail_owner_reassurance
    }

/** The 166dp x 48dp accent button of the booking bar (the Figma "Choose dates button"). */
@Composable
private fun BarButton(
    text: String,
    @DrawableRes icon: Int,
    enabled: Boolean,
    tag: String,
    onClick: () -> Unit,
) {
  AuthPrimaryButton(
      text = text,
      onClick = onClick,
      enabled = enabled,
      trailingIcon = icon,
      modifier = Modifier.width(166.dp).height(48.dp).testTag(tag),
  )
}

@Composable
private fun PriceBlock(listing: Listing, modifier: Modifier = Modifier) {
  Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
    // One Text with two styles, so "/ day" sits on the price's baseline as in the Figma.
    Text(
        text =
            buildAnnotatedString {
              withStyle(
                  SpanStyle(
                      fontSize = MaterialTheme.typography.appHeading.fontSize,
                      fontWeight = FontWeight.Bold,
                  )
              ) {
                append(formatChf(listing.price))
              }
              withStyle(
                  SpanStyle(
                      fontSize = MaterialTheme.typography.appCaption.fontSize,
                      color = MaterialTheme.colorScheme.onSurfaceVariant,
                  )
              ) {
                append(" ")
                append(stringResource(R.string.browse_price_per_day))
              }
            },
        color = MaterialTheme.colorScheme.onSurface,
        letterSpacing = (-0.6).sp,
        modifier = Modifier.testTag(ListingDetailScreenTags.PRICE),
    )
    if (listing is ItemListing) {
      Text(
          text = stringResource(R.string.listing_detail_deposit, formatChf(listing.refundValue)),
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          style = LocalTextStyle.current.merge(MaterialTheme.typography.appFine),
          modifier = Modifier.testTag(ListingDetailScreenTags.DEPOSIT),
      )
    }
  }
}

/** A section of the details: an uppercase heading, then its lines 6dp apart. */
@Composable
private fun Section(title: String, content: @Composable ColumnScope.() -> Unit) {
  Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
    Text(
        text = title,
        color = MaterialTheme.colorScheme.onSurface,
        style = LocalTextStyle.current.merge(MaterialTheme.typography.appBody),
        lineHeight = 19.sp,
        fontWeight = FontWeight.SemiBold,
    )
    content()
  }
}

/** A line of body text, 12sp and grey unless [fontSize] or [color] say otherwise. */
@Composable
private fun SecondaryText(
    text: String,
    modifier: Modifier = Modifier,
    color: Color = MaterialTheme.colorScheme.onSurfaceVariant,
    style: TextStyle = MaterialTheme.typography.appCaption,
) {
  Text(
      text = text,
      color = color,
      style = LocalTextStyle.current.merge(style.copy(lineHeight = 17.sp)),
      modifier = modifier,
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
        modifier = Modifier.size(32.dp).testTag(ListingDetailScreenTags.LOADING_INDICATOR),
    )
  }
}

/** Why the listing could not be loaded, with Retry. */
@Composable
private fun LoadError(text: String, onRetry: () -> Unit) {
  Row(
      modifier = Modifier.fillMaxWidth().padding(horizontal = PageMargin, vertical = 8.dp),
      verticalAlignment = Alignment.CenterVertically,
  ) {
    Text(
        text = text,
        color = MaterialTheme.colorScheme.error,
        style = LocalTextStyle.current.merge(MaterialTheme.typography.appBody),
        modifier = Modifier.weight(1f).testTag(ListingDetailScreenTags.ERROR_MESSAGE),
    )
    RetryButton(onRetry = onRetry, tag = ListingDetailScreenTags.RETRY_BUTTON)
  }
}

/** "Retry" as a text button (48dp touch target), for the listing and the lender errors. */
@Composable
private fun RetryButton(onRetry: () -> Unit, tag: String) {
  TextButton(onClick = onRetry, modifier = Modifier.testTag(tag)) {
    Text(
        text = stringResource(R.string.listing_detail_retry),
        color = MaterialTheme.colorScheme.primary,
        fontWeight = FontWeight.Bold,
    )
  }
}

/** A rented item with its lender, for the IDE preview. Internal so a test can render it too. */
@Preview(showBackground = true, widthDp = 412, heightDp = 917)
@Composable
internal fun ListingDetailContentPreview() {
  ListingDetailContent(
      uiState =
          ListingDetailUiState(
              listing =
                  ItemListing(
                      category = ListingCategory.ITEM_TOOLS,
                      price = 8.0,
                      title = "Bosch drill set",
                      description = "Cordless drill with two batteries and a set of bits.",
                      refundValue = 120.0,
                      maxRentalDays = 7,
                      listingId = "preview",
                      ownerUid = "lender",
                  ),
              lender =
                  User(
                      uid = "lender",
                      email = "",
                      username = "James Richard",
                      bio = "Weekend maker, careful borrower, and always happy to share tools.",
                  ),
              canContactLender = true,
          ),
      actions = ListingDetailActions(),
  )
}
