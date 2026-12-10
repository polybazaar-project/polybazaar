// Co-authored-by: Claude Code (Claude Opus 5.5)
// Co-authored-by: Copilot (Auto)
package com.android.polybazaar.chat.ui

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.DrawableRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.net.toUri
import androidx.lifecycle.compose.LifecycleStartEffect
import com.android.polybazaar.R
import com.android.polybazaar.auth.model.User
import com.android.polybazaar.auth.ui.AuthBackButton
import com.android.polybazaar.auth.ui.AuthPrimaryButton
import com.android.polybazaar.chat.model.ChatMessage
import com.android.polybazaar.chat.model.ChatRules
import com.android.polybazaar.chat.model.Conversation
import com.android.polybazaar.chat.model.QueuedPhoto
import com.android.polybazaar.chat.viewmodel.ConversationListingStatus
import com.android.polybazaar.chat.viewmodel.ConversationUiState
import com.android.polybazaar.chat.viewmodel.ConversationViewModel
import com.android.polybazaar.chat.viewmodel.PendingPhoto
import com.android.polybazaar.chat.viewmodel.PendingPhotoStatus
import com.android.polybazaar.error.model.AppError
import com.android.polybazaar.error.ui.message
import com.android.polybazaar.listing.model.ItemListing
import com.android.polybazaar.listing.model.ListingCategory
import com.android.polybazaar.listing.model.ListingLocation
import com.android.polybazaar.listing.model.ServiceListing
import com.android.polybazaar.listing.model.formatChf
import com.android.polybazaar.listing.ui.CameraPermissionDialog
import com.android.polybazaar.listing.ui.loadPhotoPreview
import com.android.polybazaar.listing.ui.priceUnit
import com.android.polybazaar.listing.ui.rememberPhotoCamera
import com.android.polybazaar.photo.decodePhotoPreview
import com.android.polybazaar.photo.rememberPhoto
import com.android.polybazaar.ui.components.ScrollingStateColumn
import com.android.polybazaar.ui.preserveFocusOnTap
import com.android.polybazaar.ui.theme.appBody
import com.android.polybazaar.ui.theme.appCaption
import com.android.polybazaar.ui.theme.appFine
import com.android.polybazaar.ui.theme.appNote
import com.android.polybazaar.ui.theme.appRegular
import com.android.polybazaar.ui.theme.deletedBadgeBackground
import com.android.polybazaar.ui.theme.deletedBadgeText
import com.android.polybazaar.ui.theme.pausedBadgeText
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

object ConversationScreenTags {
  const val SCREEN = "conversation_screen"
  const val BACK_BUTTON = "conversation_back_button"
  const val LISTING_TITLE = "conversation_listing_title"
  const val OTHER_USER = "conversation_other_user"
  const val OTHER_USERNAME = "conversation_other_username"
  const val OTHER_ROLE = "conversation_other_role"
  const val OTHER_AVATAR = "conversation_other_avatar"
  const val LISTING_SUMMARY = "conversation_listing_summary"
  const val LISTING_STATUS_PILL = "conversation_listing_status_pill"
  const val NOTICE_ICON = "conversation_notice_icon"
  const val LOAD_ERROR_ICON = "conversation_load_error_icon"
  const val EMPTY_ICON = "conversation_empty_icon"
  const val EMPTY_TAGLINE = "conversation_empty_tagline"
  const val PAUSED_NOTICE = "conversation_paused_notice"
  const val DELETED_NOTICE = "conversation_deleted_notice"
  const val BLOCKED_NOTICE = "conversation_blocked_notice"
  const val CANT_MESSAGE_NOTICE = "conversation_cant_message_notice"
  const val UNBLOCK_BUTTON = "conversation_unblock_button"
  const val UNBLOCK_ERROR = "conversation_unblock_error"
  const val LOADING_INDICATOR = "conversation_loading_indicator"
  const val ERROR_MESSAGE = "conversation_error_message"
  const val RETRY_BUTTON = "conversation_retry_button"
  const val EMPTY_STATE = "conversation_empty_state"
  const val MESSAGE_LIST = "conversation_message_list"
  const val MESSAGE_FIELD = "conversation_message_field"
  const val SEND_BUTTON = "conversation_send_button"
  const val SEND_ERROR = "conversation_send_error"
  const val LENGTH_COUNTER = "conversation_length_counter"
  const val PHOTO_BUTTON = "conversation_photo_button"
  const val PHOTO_MENU = "conversation_photo_menu"
  const val TAKE_PHOTO = "conversation_take_photo"
  const val CHOOSE_PHOTO = "conversation_choose_photo"
  const val ATTACHED_PHOTO = "conversation_attached_photo"
  const val REMOVE_ATTACHED_PHOTO = "conversation_remove_attached_photo"
  const val NEW_MESSAGE_HINT = "conversation_new_message_hint"

  /** Tag of the bubble of the signed-in user's message with [id]. */
  fun myMessage(id: String) = "conversation_my_message_$id"

  /** Tag of the bubble of the other participant's message with [id]. */
  fun theirMessage(id: String) = "conversation_their_message_$id"

  /** Tag of the divider above the messages sent on [date]. */
  fun dayDivider(date: LocalDate) = "conversation_day_divider_$date"

  /** Tag of the photo of the message with [id], or of its placeholder while it loads. */
  fun messagePhoto(id: String) = "conversation_message_photo_$id"

  /** Tag of the placeholder of the message with [id] whose photo failed to load; tap to retry. */
  fun photoLoadError(id: String) = "conversation_photo_load_error_$id"

  /** Tag of the bubble of the photo being sent, or that failed, with message ID [id]. */
  fun pendingPhoto(id: String) = "conversation_pending_photo_$id"

  /** Tag of Retry on the failed photo with message ID [id]. */
  fun retryPhoto(id: String) = "conversation_retry_photo_$id"

  /** Tag of Remove on the failed photo with message ID [id]. */
  fun discardPhoto(id: String) = "conversation_discard_photo_$id"

  /** Tag of the bubble of the photo with message ID [id] kept to be sent once back online. */
  fun queuedPhoto(id: String) = "conversation_queued_photo_$id"

  /** Tag of Retry on the failed queued photo with message ID [id]. */
  fun retryQueuedPhoto(id: String) = "conversation_retry_queued_photo_$id"

  /** Tag of Remove on the queued photo with message ID [id]. */
  fun removeQueuedPhoto(id: String) = "conversation_remove_queued_photo_$id"
}

/** What the screen shows between the header and the composer, decided by [conversationBody]. */
internal enum class ConversationBody {
  LOADING,
  ERROR,
  EMPTY,
  MESSAGES,
}

/**
 * Picks the body for [state]. The spinner is only for while nothing is shown yet: messages already
 * shown stay up, with the composer open, when a load fails and while Retry reloads the part that
 * failed, so going offline or retrying never takes away the conversation being read. A load error
 * shows even while the rest is still loading, so Retry is offered at once.
 */
internal fun conversationBody(state: ConversationUiState): ConversationBody =
    when {
      state.messages.isNotEmpty() -> ConversationBody.MESSAGES
      state.loadError != null -> ConversationBody.ERROR
      state.isLoading -> ConversationBody.LOADING
      else -> ConversationBody.EMPTY
    }

/** How the message list answers a change in what it shows, decided by [messageListChange]. */
internal enum class MessageListChange {
  /** Scroll to the bottom: on opening, and for the user's own message or photo. */
  FOLLOW,
  /** A message from the other participant came after the newest one. */
  THEIRS_ARRIVED,
  /** Nothing arrived, so the list stays where it is. */
  NONE,
}

/**
 * Classifies the change from [previousNewestId] and [previousPendingIds] to the shown [messages],
 * oldest first, and the [pendingIds] of the photos being sent. A message arrived only when it comes
 * after the previous newest one, which a deletion's new newest does not. A photo's message that was
 * pending did not arrive either: it takes the place of its pending bubble.
 *
 * @param firstLoad true until the list has shown anything.
 */
internal fun messageListChange(
    messages: List<ChatMessage>,
    pendingIds: List<String>,
    myUid: String,
    previousNewestId: String?,
    previousPendingIds: List<String>,
    firstLoad: Boolean,
): MessageListChange {
  if (firstLoad) return MessageListChange.FOLLOW
  val sentId = pendingIds.lastOrNull()
  if (sentId != null && sentId !in previousPendingIds) return MessageListChange.FOLLOW
  val newest = messages.lastOrNull() ?: return MessageListChange.NONE
  val arrived =
      newest.id != previousNewestId &&
          (previousNewestId == null || messages.any { it.id == previousNewestId }) &&
          newest.id !in previousPendingIds
  return when {
    !arrived -> MessageListChange.NONE
    newest.senderUid == myUid -> MessageListChange.FOLLOW
    else -> MessageListChange.THEIRS_ARRIVED
  }
}

/** Side margin of the page, the same as on the listing detail. */
private val PageMargin = 18.dp

/**
 * The spacing of the body's empty and error states, which a [ScrollingStateColumn] keeps centred
 * when they fit and scrolls when they don't (#698).
 */
private val StateArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterVertically)

/** Widest a bubble gets, so a long message wraps instead of spanning the screen. */
private val MaxBubbleWidth = 300.dp

/**
 * Height of a photo in its bubble, the same while it loads, so the list does not jump when it
 * arrives.
 */
private val BubblePhotoHeight = 200.dp

/** Longest side, in pixels, a message photo is decoded at: sharp across a bubble. */
private const val BUBBLE_PHOTO_MAX_SIZE = 1024

/** Download errors a retry can't fix: the photo is gone, or the rules refuse it. */
private val PermanentPhotoErrors = setOf(AppError.NOT_FOUND, AppError.PERMISSION_DENIED)

private val TimeFormat = DateTimeFormatter.ofPattern("HH:mm")

/**
 * Conversation screen: shows what [viewModel] loads, and passes it what the user types and taps.
 *
 * @param onBack called when the user taps the back button.
 * @param onOpenProfile called with the other participant's uid when the user taps them.
 * @param onOpenListing called with the listing's ID when the user taps its card.
 * @param menu the ⋮ menu at the end of the header, given the other participant once their profile
 *   has loaded.
 */
@Composable
fun ConversationScreen(
    viewModel: ConversationViewModel,
    onBack: () -> Unit,
    onOpenProfile: (String) -> Unit,
    onOpenListing: (String) -> Unit,
    menu: @Composable (otherUser: User?) -> Unit = {},
) {
  // Collected without dispatching, as on the listing forms: a text field that lags behind its input
  // can jump its cursor or drop characters.
  val uiState by viewModel.uiState.collectAsState(context = Dispatchers.Main.immediate)
  // Messages are marked read only while the screen is started, not while the app is in the
  // background with the conversation open.
  LifecycleStartEffect(viewModel) {
    viewModel.setVisible(true)
    onStopOrDispose { viewModel.setVisible(false) }
  }
  val galleryPicker =
      rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) viewModel.attachPhoto(uri)
      }
  // The ViewModel keeps the photo file in its saved state, so it survives the activity being
  // recreated meanwhile, and Android killing the app while the camera app is in front.
  val camera =
      rememberPhotoCamera(
          startTakingPhoto = { _ -> viewModel.startTakingPhoto() },
          finishTakingPhoto = viewModel::finishTakingPhoto,
      )
  ConversationContent(
      uiState = uiState,
      onBack = onBack,
      onOpenProfile = onOpenProfile,
      onOpenListing = onOpenListing,
      onDraftChange = viewModel::onDraftChange,
      onSend = viewModel::send,
      onRetry = viewModel::retry,
      onDismissSendError = viewModel::dismissSendError,
      onTakePhoto = camera::takePhoto,
      onChoosePhoto = {
        galleryPicker.launch(
            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
        )
      },
      onRemoveAttachedPhoto = viewModel::removeAttachedPhoto,
      onLoadPhoto = viewModel::loadPhoto,
      onRetryPhoto = viewModel::retryPhoto,
      onDiscardPhoto = viewModel::discardPhoto,
      onRetryQueuedPhoto = viewModel::retryQueuedPhoto,
      onRemoveQueuedPhoto = viewModel::removeQueuedPhoto,
      onUnblock = viewModel::unblock,
      menu = { menu(uiState.otherUser) },
  )
  if (camera.showPermissionExplanation) {
    CameraPermissionDialog(onDismiss = camera::dismissPermissionExplanation)
  }
}

/**
 * One conversation about a listing: a header with the other participant, a card with the listing, a
 * notice while the listing is paused or deleted, the messages, and the composer at the bottom.
 *
 * The composer stays open in every body, so the user can write while the conversation loads, and
 * closes for good when the listing is deleted. Send is enabled when it is open and
 * [ConversationUiState.canSend] is true.
 *
 * @param onOpenProfile called with the other participant's uid when the user taps the header, once
 *   their profile has loaded.
 * @param onOpenListing called with the listing's ID when the user taps its card, unless the listing
 *   is deleted.
 * @param onDraftChange called with the new text when the user edits the draft.
 * @param onSend called when the user taps Send.
 * @param onRetry called when the user taps Retry after a load failed.
 * @param onDismissSendError called before [onDraftChange] when the user edits the draft while a
 *   send error shows.
 * @param onTakePhoto called when the user picks "Take photo" in the photo menu.
 * @param onChoosePhoto called when the user picks "Choose from gallery" in the photo menu.
 * @param onRemoveAttachedPhoto called when the user taps ✕ on the attached photo.
 * @param onLoadPhoto called with a message's imagePath when its bubble shows and the photo is
 *   neither pending, downloaded nor failed, when a pending photo is marked uploaded, and when the
 *   user taps a photo that failed to load.
 * @param onRetryPhoto called with the message ID of a failed photo when the user taps Retry.
 * @param onDiscardPhoto called with the message ID of a failed photo when the user taps Remove.
 * @param onRetryQueuedPhoto called with the message ID of a queued photo that failed when the user
 *   taps Retry.
 * @param onRemoveQueuedPhoto called with the message ID of a queued photo, waiting for a connection
 *   or failed, when the user taps Remove.
 * @param zone time zone of the message times and days.
 * @param now the current time, which the day dividers count "Today" and "Yesterday" from.
 * @param onUnblock called when the user taps Unblock on the notice shown while they blocked the
 *   other participant.
 * @param menu the ⋮ menu at the end of the header, such as Block (#645).
 */
@Composable
fun ConversationContent(
    uiState: ConversationUiState,
    onBack: () -> Unit = {},
    onOpenProfile: (String) -> Unit = {},
    onOpenListing: (String) -> Unit = {},
    onDraftChange: (String) -> Unit = {},
    onSend: () -> Unit = {},
    onRetry: () -> Unit = {},
    onDismissSendError: () -> Unit = {},
    onTakePhoto: () -> Unit = {},
    onChoosePhoto: () -> Unit = {},
    onRemoveAttachedPhoto: () -> Unit = {},
    onLoadPhoto: (String) -> Unit = {},
    onRetryPhoto: (String) -> Unit = {},
    onDiscardPhoto: (String) -> Unit = {},
    onRetryQueuedPhoto: (String) -> Unit = {},
    onRemoveQueuedPhoto: (String) -> Unit = {},
    zone: ZoneId = ZoneId.systemDefault(),
    now: Instant = Instant.now(),
    onUnblock: () -> Unit = {},
    menu: @Composable () -> Unit = {},
) {
  val body = conversationBody(uiState)
  val deleted = uiState.listingStatus == ConversationListingStatus.DELETED
  // Open while loading and after a load error too, so the user can write while waiting;
  // canSend decides when Send works.
  val composerOpen = !deleted
  val placeholder =
      when {
        deleted -> R.string.conversation_placeholder_closed
        uiState.attachedPhoto != null -> R.string.conversation_placeholder_caption
        else -> R.string.conversation_placeholder
      }
  Column(
      modifier =
          Modifier.fillMaxSize()
              .background(MaterialTheme.colorScheme.background)
              .safeDrawingPadding()
              .testTag(ConversationScreenTags.SCREEN)
  ) {
    Header(
        otherUser = uiState.otherUser,
        otherUserPhoto = rememberPhoto(uiState.otherUserPhoto),
        isRenter = uiState.isRenter,
        onBack = onBack,
        onOpenProfile = onOpenProfile,
        menu = menu,
    )
    val listingPhoto = rememberPhoto(uiState.listingPhoto)
    // A deleted listing is kept in the state, but its detail no longer exists.
    val openListing =
        uiState.listing
            ?.listingId
            ?.takeIf { !deleted }
            ?.let { listingId -> { onOpenListing(listingId) } }
    // The title stored in the conversation is enough: it still says which listing this is about
    // when the listing itself can't be read, offline or after an error.
    if (uiState.listingStatus != null || uiState.listingTitle != null) {
      ListingSummary(
          uiState = uiState,
          status = uiState.listingStatus,
          photo = listingPhoto,
          onOpen = openListing,
      )
    }
    HorizontalDivider(color = MaterialTheme.colorScheme.outline)
    uiState.listingStatus?.let { ListingNotice(it, uiState.firstMessageBlockedByPause) }
    // Above the body, so a retry that fails again (ERROR, LOADING, ERROR) keeps Retry where the
    // user scrolled to in a short window.
    val loadErrorScroll = rememberScrollState()
    Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
      when (body) {
        ConversationBody.LOADING -> LoadingIndicator()
        ConversationBody.ERROR ->
            LoadError(
                text = uiState.loadError?.message().orEmpty(),
                onRetry = onRetry,
                scrollState = loadErrorScroll,
            )
        ConversationBody.EMPTY ->
            EmptyState(
                otherUser = uiState.otherUser,
                listingTitle = uiState.listingTitle,
                listingStatus = uiState.listingStatus,
                isItem = uiState.listing is ItemListing,
            )
        ConversationBody.MESSAGES ->
            MessageList(
                uiState = uiState,
                zone = zone,
                today = now.atZone(zone).toLocalDate(),
                onRetry = onRetry,
                photoActions =
                    PhotoActions(
                        onLoadPhoto,
                        onRetryPhoto,
                        onDiscardPhoto,
                        onRetryQueuedPhoto,
                        onRemoveQueuedPhoto,
                    ),
            )
      }
    }
    // While either user blocked the other, the composer gives way to a notice saying why (#37).
    if (uiState.isBlocked) {
      BlockedNotice(uiState = uiState, onUnblock = onUnblock)
      return@Column
    }
    Composer(
        draft = uiState.draft,
        open = composerOpen,
        canSend = uiState.canSend,
        placeholder = stringResource(placeholder),
        sendError = uiState.sendError,
        onDraftChange = { text ->
          if (uiState.sendError != null) onDismissSendError()
          onDraftChange(text)
        },
        onSend = onSend,
        photo =
            ComposerPhoto(
                attached = uiState.attachedPhoto,
                canAttach = uiState.canAttachPhoto,
                onTake = onTakePhoto,
                onChoose = onChoosePhoto,
                onRemove = onRemoveAttachedPhoto,
            ),
    )
  }
}

/**
 * Back, the other participant's username with their role under it, then their photo, then [menu].
 * Everything between Back and the menu is one button that opens their profile, once it has loaded.
 * Without the profile (still loading, unreadable or missing), only the role shows.
 */
@Composable
private fun Header(
    otherUser: User?,
    otherUserPhoto: ImageBitmap?,
    isRenter: Boolean,
    onBack: () -> Unit,
    onOpenProfile: (String) -> Unit,
    menu: @Composable () -> Unit,
) {
  val openProfileLabel = stringResource(R.string.conversation_open_profile)
  Row(
      modifier = Modifier.fillMaxWidth().padding(horizontal = PageMargin),
      horizontalArrangement = Arrangement.spacedBy(12.dp),
      verticalAlignment = Alignment.CenterVertically,
  ) {
    AuthBackButton(
        onClick = onBack,
        modifier = Modifier.testTag(ConversationScreenTags.BACK_BUTTON),
    )
    Row(
        modifier =
            Modifier.weight(1f)
                .then(
                    if (otherUser == null) Modifier
                    else
                        Modifier.clickable(
                            role = Role.Button,
                            onClickLabel = openProfileLabel,
                            onClick = { onOpenProfile(otherUser.uid) },
                        )
                )
                // Inside the button, so the header's height is all touch target.
                .padding(vertical = 8.dp)
                .testTag(ConversationScreenTags.OTHER_USER),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
      HeaderTitles(otherUser = otherUser, isRenter = isRenter)
      // Decorative: the username next to it says who it is.
      Image(
          painter =
              otherUserPhoto?.let { BitmapPainter(it) }
                  ?: painterResource(R.drawable.default_profile_photo),
          contentDescription = null,
          contentScale = ContentScale.Crop,
          modifier =
              Modifier.size(38.dp).clip(CircleShape).testTag(ConversationScreenTags.OTHER_AVATAR),
      )
    }
    menu()
  }
}

/**
 * The other participant's username once known, with their role in this conversation under it. The
 * role is known from the start, so the header is never blank.
 */
@Composable
private fun RowScope.HeaderTitles(otherUser: User?, isRenter: Boolean) {
  Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
    otherUser?.let {
      Text(
          text = it.username,
          color = MaterialTheme.colorScheme.onSurface,
          style = LocalTextStyle.current.merge(MaterialTheme.typography.appRegular),
          fontWeight = FontWeight.Bold,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
          modifier = Modifier.testTag(ConversationScreenTags.OTHER_USERNAME),
      )
    }
    Text(
        text =
            stringResource(
                if (isRenter) R.string.conversation_role_lender
                else R.string.conversation_role_renter
            ),
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        style = LocalTextStyle.current.merge(MaterialTheme.typography.appCaption),
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.testTag(ConversationScreenTags.OTHER_ROLE),
    )
  }
}

/**
 * The listing the conversation is about: its photo, its title, its price and place, and whether it
 * is a rental or a service, paused or deleted. Without the listing, as when it was deleted before
 * the screen opened, only the title stored in the conversation and the status show, and the status
 * only once it is known.
 *
 * @param onOpen called when the user taps the card, which is a button only when this is not null.
 */
@Composable
private fun ListingSummary(
    uiState: ConversationUiState,
    status: ConversationListingStatus?,
    photo: ImageBitmap?,
    onOpen: (() -> Unit)?,
) {
  val openLabel = stringResource(R.string.open_listing)
  val listing = uiState.listing
  val unit = listing?.let { priceUnit(it.category.type) }
  // "/ day" for an item, "/ hour" for a service (#292).
  val details = listing?.let {
    listOfNotNull("${formatChf(it.price)} $unit", it.location?.name).joinToString(" · ")
  }
  val shape = RoundedCornerShape(14.dp)
  Row(
      modifier =
          Modifier.fillMaxWidth()
              .padding(start = PageMargin, end = PageMargin, top = 4.dp, bottom = 12.dp)
              .background(MaterialTheme.colorScheme.surface, shape)
              .border(1.dp, MaterialTheme.colorScheme.outline, shape)
              // After the border, so it keeps the ripple inside the rounded corners without
              // cutting the border's edge.
              .clip(shape)
              .then(
                  if (onOpen == null) Modifier
                  else
                      Modifier.clickable(
                          role = Role.Button,
                          onClickLabel = openLabel,
                          onClick = onOpen,
                      )
              )
              .padding(10.dp)
              // One TalkBack item for the whole card.
              .semantics(mergeDescendants = true) {}
              .testTag(ConversationScreenTags.LISTING_SUMMARY),
      horizontalArrangement = Arrangement.spacedBy(10.dp),
      verticalAlignment = Alignment.CenterVertically,
  ) {
    ListingPhoto(photo = photo, size = 46.dp)
    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
      uiState.listingTitle?.let {
        Text(
            text = it,
            color = MaterialTheme.colorScheme.onSurface,
            style = LocalTextStyle.current.merge(MaterialTheme.typography.appBody),
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.testTag(ConversationScreenTags.LISTING_TITLE),
        )
      }
      details?.let {
        Text(
            text = it,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = LocalTextStyle.current.merge(MaterialTheme.typography.appCaption),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
      }
    }
    status?.let { StatusPill(status = it, isService = listing is ServiceListing) }
  }
}

/** Rental or Service while the listing is active, else Paused or Deleted. */
@Composable
private fun StatusPill(status: ConversationListingStatus, isService: Boolean) {
  val (text, background, color) =
      when (status) {
        ConversationListingStatus.ACTIVE ->
            PillStyle(
                stringResource(
                    if (isService) R.string.conversation_status_service
                    else R.string.conversation_status_rental
                ),
                MaterialTheme.colorScheme.primaryContainer,
                MaterialTheme.colorScheme.primary,
            )
        ConversationListingStatus.PAUSED ->
            PillStyle(
                stringResource(R.string.conversation_status_paused),
                MaterialTheme.colorScheme.primaryContainer,
                MaterialTheme.colorScheme.pausedBadgeText,
            )
        ConversationListingStatus.DELETED ->
            PillStyle(
                stringResource(R.string.conversation_status_deleted),
                MaterialTheme.colorScheme.deletedBadgeBackground,
                MaterialTheme.colorScheme.deletedBadgeText,
            )
      }
  Text(
      text = text,
      color = color,
      style = LocalTextStyle.current.merge(MaterialTheme.typography.appFine),
      fontWeight = FontWeight.SemiBold,
      modifier =
          Modifier.background(background, RoundedCornerShape(12.dp))
              .padding(horizontal = 9.dp, vertical = 5.dp)
              .testTag(ConversationScreenTags.LISTING_STATUS_PILL),
  )
}

/** The text and colors of the listing's status pill. */
private data class PillStyle(val text: String, val background: Color, val color: Color)

/**
 * What happened to the listing, while it is paused or deleted. [firstMessageBlockedByPause] adds
 * why Send stays off on a paused listing without a conversation.
 */
@Composable
private fun ListingNotice(status: ConversationListingStatus, firstMessageBlockedByPause: Boolean) {
  when (status) {
    ConversationListingStatus.ACTIVE -> Unit
    // The body is only for a first message, the one the rules refuse: an existing conversation
    // can still send.
    ConversationListingStatus.PAUSED ->
        Notice(
            title = stringResource(R.string.conversation_paused_title),
            body =
                if (firstMessageBlockedByPause) {
                  stringResource(R.string.conversation_paused_first_message_body)
                } else null,
            tag = ConversationScreenTags.PAUSED_NOTICE,
            icon = R.drawable.ic_pause_circle,
            iconTint = MaterialTheme.colorScheme.primary,
            background = MaterialTheme.colorScheme.primaryContainer,
        )
    ConversationListingStatus.DELETED ->
        Notice(
            title = stringResource(R.string.conversation_deleted_title),
            body = stringResource(R.string.conversation_deleted_body),
            tag = ConversationScreenTags.DELETED_NOTICE,
            icon = R.drawable.ic_archive,
            iconTint = MaterialTheme.colorScheme.deletedBadgeText,
            background = MaterialTheme.colorScheme.deletedBadgeBackground,
        )
  }
}

@Composable
private fun Notice(
    title: String,
    body: String?,
    tag: String,
    @DrawableRes icon: Int,
    iconTint: Color,
    background: Color,
) {
  val shape = RoundedCornerShape(14.dp)
  Row(
      modifier =
          Modifier.fillMaxWidth()
              .padding(start = PageMargin, end = PageMargin, top = 10.dp)
              .background(background, shape)
              .padding(12.dp)
              // One TalkBack announcement for the title and its explanation.
              .semantics(mergeDescendants = true) {}
              .testTag(tag),
      horizontalArrangement = Arrangement.spacedBy(10.dp),
  ) {
    // Decorative: the title says what happened to the listing.
    Icon(
        painter = painterResource(icon),
        contentDescription = null,
        tint = iconTint,
        modifier = Modifier.size(18.dp).testTag(ConversationScreenTags.NOTICE_ICON),
    )
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
      Text(
          text = title,
          color = MaterialTheme.colorScheme.onSurface,
          style = LocalTextStyle.current.merge(MaterialTheme.typography.appNote),
          fontWeight = FontWeight.SemiBold,
      )
      body?.let {
        Text(
            text = it,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = LocalTextStyle.current.merge(MaterialTheme.typography.appCaption),
            lineHeight = 17.sp,
        )
      }
    }
  }
}

/** A decorative [icon] in a tinted circle, above the text of an empty or failed conversation. */
@Composable
private fun CircledIcon(@DrawableRes icon: Int, modifier: Modifier = Modifier) {
  Box(
      modifier =
          modifier.size(64.dp).background(MaterialTheme.colorScheme.primaryContainer, CircleShape),
      contentAlignment = Alignment.Center,
  ) {
    Icon(
        painter = painterResource(icon),
        contentDescription = null,
        tint = MaterialTheme.colorScheme.primary,
        modifier = Modifier.size(28.dp),
    )
  }
}

@Composable
private fun LoadingIndicator() {
  Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
    CircularProgressIndicator(
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.size(32.dp).testTag(ConversationScreenTags.LOADING_INDICATOR),
    )
  }
}

/**
 * Why no message could be loaded, with Retry. It scrolls in a short window (#698), from
 * [scrollState], which outlives a retry so Retry stays where the user scrolled to.
 */
@Composable
private fun LoadError(text: String, onRetry: () -> Unit, scrollState: ScrollState) {
  ScrollingStateColumn(
      modifier = Modifier.fillMaxSize(),
      contentModifier = Modifier.padding(horizontal = PageMargin),
      scrollState = scrollState,
      verticalArrangement = StateArrangement,
  ) {
    // Decorative: the title under it says what failed.
    CircledIcon(
        icon = R.drawable.ic_wifi_off,
        modifier = Modifier.testTag(ConversationScreenTags.LOAD_ERROR_ICON),
    )
    Text(
        text = stringResource(R.string.conversation_load_error_title),
        color = MaterialTheme.colorScheme.onSurface,
        style = LocalTextStyle.current.merge(MaterialTheme.typography.appRegular),
        fontWeight = FontWeight.SemiBold,
        textAlign = TextAlign.Center,
    )
    Text(
        text = text,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        style = LocalTextStyle.current.merge(MaterialTheme.typography.appNote),
        textAlign = TextAlign.Center,
        modifier = Modifier.testTag(ConversationScreenTags.ERROR_MESSAGE),
    )
    AuthPrimaryButton(
        text = stringResource(R.string.conversation_retry),
        onClick = onRetry,
        enabled = true,
        leadingIcon = R.drawable.ic_rotate_cw,
        modifier = Modifier.padding(top = 8.dp).testTag(ConversationScreenTags.RETRY_BUTTON),
    )
  }
}

/**
 * A conversation without messages. Only an active listing invites a first message, with the listing
 * to ask about when its title is known: the rules refuse a first message about a paused or deleted
 * listing. It scrolls in a short window (#698). A listing whose type isn't known yet gets a
 * service's wording, since meeting fits an item too while collecting does not fit a service.
 */
@Composable
private fun EmptyState(
    otherUser: User?,
    listingTitle: String?,
    listingStatus: ConversationListingStatus?,
    isItem: Boolean,
) {
  val invites = listingStatus == null || listingStatus == ConversationListingStatus.ACTIVE
  ScrollingStateColumn(
      modifier = Modifier.fillMaxSize(),
      contentModifier =
          Modifier.padding(horizontal = PageMargin).testTag(ConversationScreenTags.EMPTY_STATE),
      verticalArrangement = StateArrangement,
  ) {
    // Decorative: the text under it says what the empty conversation is for.
    CircledIcon(
        icon = R.drawable.ic_message_circle,
        modifier = Modifier.testTag(ConversationScreenTags.EMPTY_ICON),
    )
    if (invites) {
      Text(
          text =
              otherUser?.let { stringResource(R.string.conversation_empty_title, it.username) }
                  ?: stringResource(R.string.conversation_empty_title_unknown),
          color = MaterialTheme.colorScheme.onSurface,
          style = LocalTextStyle.current.merge(MaterialTheme.typography.appRegular),
          fontWeight = FontWeight.SemiBold,
          textAlign = TextAlign.Center,
      )
    }
    Text(
        text =
            listingTitle
                ?.takeIf { invites }
                ?.let {
                  stringResource(
                      if (isItem) R.string.conversation_empty_body_item
                      else R.string.conversation_empty_body,
                      it,
                  )
                } ?: stringResource(R.string.conversation_empty_body_no_title),
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        style = LocalTextStyle.current.merge(MaterialTheme.typography.appNote),
        lineHeight = 18.sp,
        textAlign = TextAlign.Center,
    )
    if (invites) {
      Text(
          text = stringResource(R.string.conversation_empty_tagline),
          color = MaterialTheme.colorScheme.primary,
          style = LocalTextStyle.current.merge(MaterialTheme.typography.appCaption),
          textAlign = TextAlign.Center,
          modifier = Modifier.padding(top = 8.dp).testTag(ConversationScreenTags.EMPTY_TAGLINE),
      )
    }
  }
}

/** What the user can do with the photos in the conversation. */
private class PhotoActions(
    val load: (path: String) -> Unit,
    val retry: (messageId: String) -> Unit,
    val discard: (messageId: String) -> Unit,
    val retryQueued: (messageId: String) -> Unit,
    val removeQueued: (messageId: String) -> Unit,
)

/** Key of [pending]'s item, prefixed: once sent, a photo's message arrives with the same ID. */
private fun pendingPhotoKey(pending: PendingPhoto) = "pending_${pending.messageId}"

/** Key of [queued]'s item, prefixed like [pendingPhotoKey]. */
private fun queuedPhotoKey(queued: QueuedPhoto) = "queued_${queued.messageId}"

/**
 * The messages, oldest at the top, under the day they were sent on, then the photos being sent,
 * then those waiting for a connection, with the load error and Retry above them when a reload
 * failed, and a hint over the bottom that counts the other participant's messages that arrived
 * below the view.
 */
@Composable
private fun MessageList(
    uiState: ConversationUiState,
    zone: ZoneId,
    today: LocalDate,
    onRetry: () -> Unit,
    photoActions: PhotoActions,
) {
  val messages = uiState.shownMessages
  val pendingPhotos = uiState.pendingPhotos
  val queuedPhotos = uiState.queuedPhotos
  val items = remember(messages, zone) { conversationItems(messages, zone).asReversed() }
  val newest = messages.lastOrNull()
  val pendingIds = pendingPhotos.map { it.messageId }
  // Item 0, at the bottom of the reversed list: a day's divider sits above its messages.
  val bottomKey =
      queuedPhotos.lastOrNull()?.let(::queuedPhotoKey)
          ?: pendingPhotos.lastOrNull()?.let(::pendingPhotoKey)
          ?: newest?.id
  val listState = rememberLazyListState()
  val scope = rememberCoroutineScope()
  // Decoded above the list: a bubble that scrolls out of view and back shows its photo at once.
  val decodedPhotos = rememberDecodedPhotos(uiState.messagePhotos)
  // What the list showed at the last change, and the other participant's messages that arrived
  // below the view since the user last saw the newest one.
  // Saved across recreation, as the list's position is. The ids are an immutable list, replaced at
  // each change: listSaver stores it as a list Android can save, and gives it back as a List.
  var previousNewestId by rememberSaveable { mutableStateOf<String?>(null) }
  var previousPendingIds by
      rememberSaveable(stateSaver = listSaver(save = { it }, restore = { it })) {
        mutableStateOf(emptyList<String>())
      }
  var previousBottomKey by rememberSaveable { mutableStateOf<String?>(null) }
  var unseenIds by
      rememberSaveable(stateSaver = listSaver(save = { it }, restore = { it })) {
        mutableStateOf(emptyList<String>())
      }
  // Counted among the shown messages, so the count drops when the sender deletes one of them.
  val unseenCount =
      remember(unseenIds, messages) {
        val shownIds = messages.mapTo(HashSet()) { it.id }
        unseenIds.count { it in shownIds }
      }
  // The list keeps its place by key, so an arrival lands below the view unless this follows it.
  // One from the other participant is followed only when the previous bottom item's bottom edge is
  // on screen: then the user is reading the end of the conversation. Looked up by key, that item is
  // found whether or not the new one is laid out yet.
  // requestScrollToItem takes no scroll lock, so a finger on the list cannot cancel the follow.
  LaunchedEffect(newest?.id, pendingIds) {
    val change =
        messageListChange(
            messages = messages,
            pendingIds = pendingIds,
            myUid = uiState.myUid,
            previousNewestId = previousNewestId,
            previousPendingIds = previousPendingIds,
            firstLoad = previousBottomKey == null,
        )
    val previousBottom = previousBottomKey
    val previousNewest = previousNewestId
    previousNewestId = newest?.id
    previousPendingIds = pendingIds
    previousBottomKey = bottomKey
    when (change) {
      MessageListChange.FOLLOW -> listState.requestScrollToItem(0)
      MessageListChange.THEIRS_ARRIVED -> {
        val layout = listState.layoutInfo
        val atTheEnd =
            layout.visibleItemsInfo.any {
              it.key == previousBottom && it.offset >= layout.viewportStartOffset
            }
        if (atTheEnd) {
          listState.requestScrollToItem(0)
        } else {
          // Several can arrive in one change, all after the previous newest, which THEIRS_ARRIVED
          // guarantees is still shown.
          unseenIds =
              unseenIds +
                  messages
                      .takeLastWhile { it.id != previousNewest }
                      .filter { it.senderUid != uiState.myUid }
                      .map { it.id }
        }
      }
      MessageListChange.NONE -> Unit
    }
  }
  // The hint goes once the newest message, or a photo being sent under it, is in view; a tap whose
  // scroll is cut short leaves it up. Looked up by key, which holds whether or not the new message
  // is laid out yet.
  val endKeys by
      rememberUpdatedState(
          setOfNotNull(newest?.id) +
              pendingPhotos.map(::pendingPhotoKey) +
              queuedPhotos.map(::queuedPhotoKey)
      )
  LaunchedEffect(listState) {
    snapshotFlow {
      if (unseenIds.isEmpty()) return@snapshotFlow false
      val layout = listState.layoutInfo
      layout.visibleItemsInfo.any {
        it.key in endKeys &&
            it.offset + it.size > layout.viewportStartOffset &&
            it.offset < layout.viewportEndOffset
      }
    }
        .collect { seen -> if (seen) unseenIds = emptyList() }
  }
  Column(modifier = Modifier.fillMaxSize()) {
    uiState.loadError?.let { LoadErrorRow(text = it.message(), onRetry = onRetry) }
    Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
      // Laid out from the bottom, newest first, so the newest message stays in view, footer
      // included, however long it is and whatever shrinks the list.
      LazyColumn(
          state = listState,
          modifier = Modifier.fillMaxSize().testTag(ConversationScreenTags.MESSAGE_LIST),
          contentPadding = PaddingValues(horizontal = PageMargin, vertical = 12.dp),
          reverseLayout = true,
          verticalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        items(queuedPhotos.asReversed(), key = ::queuedPhotoKey) { queued ->
          QueuedPhotoBubble(
              queued = queued,
              onRetry = { photoActions.retryQueued(queued.messageId) },
              onRemove = { photoActions.removeQueued(queued.messageId) },
          )
        }
        items(pendingPhotos.asReversed(), key = ::pendingPhotoKey) { pending ->
          PendingPhotoBubble(
              pending = pending,
              onRetry = { photoActions.retry(pending.messageId) },
              onDiscard = { photoActions.discard(pending.messageId) },
          )
        }
        items(
            items,
            key = { item ->
              when (item) {
                is ConversationItem.Message -> item.message.id
                // Firestore document ids cannot contain "/", so a day never shares a message's key.
                is ConversationItem.DayDivider -> "day/${item.date}"
              }
            },
        ) { item ->
          when (item) {
            is ConversationItem.Message -> {
              val message = item.message
              MessageBubble(
                  message = message,
                  isMine = message.senderUid == uiState.myUid,
                  otherUsername = uiState.otherUser?.username,
                  zone = zone,
                  photo =
                      message.imagePath?.let { path ->
                        MessagePhoto(
                            downloaded = path in uiState.messagePhotos,
                            decoded = decodedPhotos[path] ?: DecodedPhoto.Loading,
                            loadError = uiState.photoLoadErrors[path],
                            pending = message.photoPending,
                            load = { photoActions.load(path) },
                        )
                      },
              )
            }
            is ConversationItem.DayDivider -> DayDivider(date = item.date, today = today)
          }
        }
      }
      if (unseenCount > 0) {
        NewMessageHint(
            count = unseenCount,
            onClick = { scope.launch { listState.animateScrollToItem(0) } },
            modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 12.dp),
        )
      }
    }
  }
}

/** The day the messages under it were sent on: "Today", "Yesterday" or the date. */
@Composable
private fun DayDivider(date: LocalDate, today: LocalDate) {
  Text(
      text = conversationDay(date, today).label(),
      color = MaterialTheme.colorScheme.onSurfaceVariant,
      style = LocalTextStyle.current.merge(MaterialTheme.typography.appCaption),
      textAlign = TextAlign.Center,
      modifier =
          Modifier.fillMaxWidth()
              .padding(vertical = 4.dp)
              .semantics { heading() }
              .testTag(ConversationScreenTags.dayDivider(date)),
  )
}

/** Says how many messages arrived below the view; tapping it scrolls down to the bottom. */
@Composable
private fun NewMessageHint(count: Int, onClick: () -> Unit, modifier: Modifier = Modifier) {
  OutlinedButton(
      onClick = onClick,
      modifier =
          modifier
              // Announced when it appears: TalkBack's focus is on the older message being read.
              .semantics { liveRegion = LiveRegionMode.Polite }
              .testTag(ConversationScreenTags.NEW_MESSAGE_HINT),
      shape = RoundedCornerShape(20.dp),
      border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
      colors =
          ButtonDefaults.outlinedButtonColors(containerColor = MaterialTheme.colorScheme.surface),
  ) {
    Text(
        text = pluralStringResource(R.plurals.conversation_new_messages, count, count),
        color = MaterialTheme.colorScheme.primary,
        style = LocalTextStyle.current.merge(MaterialTheme.typography.appBody),
        fontWeight = FontWeight.SemiBold,
    )
  }
}

/** A reload error above messages that stay shown, with Retry as a text button. */
@Composable
private fun LoadErrorRow(text: String, onRetry: () -> Unit) {
  Row(
      modifier = Modifier.fillMaxWidth().padding(start = PageMargin, end = 8.dp, top = 4.dp),
      verticalAlignment = Alignment.CenterVertically,
  ) {
    Text(
        text = text,
        color = MaterialTheme.colorScheme.error,
        style = LocalTextStyle.current.merge(MaterialTheme.typography.appNote),
        modifier =
            Modifier.weight(1f)
                // Announced when it appears: TalkBack's focus is elsewhere, on a message or the
                // composer.
                .semantics { liveRegion = LiveRegionMode.Polite }
                .testTag(ConversationScreenTags.ERROR_MESSAGE),
    )
    TextButton(
        onClick = onRetry,
        modifier = Modifier.testTag(ConversationScreenTags.RETRY_BUTTON),
    ) {
      Text(
          text = stringResource(R.string.conversation_retry),
          color = MaterialTheme.colorScheme.primary,
          fontWeight = FontWeight.Bold,
      )
    }
  }
}

/**
 * The photo of a message: [downloaded] once its bytes arrived, [decoded] from them above the list
 * ([DecodedPhoto.Loading] until then); [loadError] why the download failed; [pending] while its
 * sender is still uploading it, so it can't be downloaded yet. [load] asks for it.
 */
private class MessagePhoto(
    val downloaded: Boolean,
    val decoded: DecodedPhoto,
    val loadError: AppError?,
    val pending: Boolean,
    val load: () -> Unit,
)

/**
 * One message: the user's own at the end of the row, the other participant's at the start. A photo
 * message shows its photo, then its caption if any. The footer says who sent it and when, or only
 * when while the other participant's profile is unknown. While the user's own message hasn't
 * reached the server yet, as when it was sent offline, the footer says it is sending instead.
 */
@Composable
private fun MessageBubble(
    message: ChatMessage,
    isMine: Boolean,
    otherUsername: String?,
    zone: ZoneId,
    photo: MessagePhoto?,
) {
  val time = message.sentAt.atZone(zone).format(TimeFormat)
  val footer =
      when {
        isMine && message.sending -> stringResource(R.string.conversation_message_sending)
        isMine -> stringResource(R.string.conversation_my_message_footer, time)
        otherUsername != null ->
            stringResource(R.string.conversation_their_message_footer, otherUsername, time)
        else -> time
      }
  Bubble(
      isMine = isMine,
      tag =
          if (isMine) ConversationScreenTags.myMessage(message.id)
          else ConversationScreenTags.theirMessage(message.id),
      // A photo bubble takes its full width at once, so it does not grow when the photo arrives.
      fixedWidth = photo != null,
  ) {
    photo?.let { BubblePhoto(messageId = message.id, photo = it) }
    // A photo alone has no text.
    if (message.text.isNotEmpty()) {
      Text(
          text = message.text,
          color = MaterialTheme.colorScheme.onSurface,
          style = LocalTextStyle.current.merge(MaterialTheme.typography.appBody),
          lineHeight = 19.sp,
      )
    }
    BubbleFooter(text = footer)
  }
}

/**
 * A message bubble: the user's own at the end of the row, the other participant's at the start. One
 * TalkBack item: its photo, its text, then who sent it and when.
 *
 * @param fixedWidth whether the bubble is always [MaxBubbleWidth] wide, as for a photo, rather than
 *   as wide as its text.
 */
@Composable
private fun Bubble(
    isMine: Boolean,
    tag: String,
    fixedWidth: Boolean,
    content: @Composable ColumnScope.() -> Unit,
) {
  val shape = RoundedCornerShape(16.dp)
  Box(
      modifier = Modifier.fillMaxWidth(),
      contentAlignment = if (isMine) Alignment.CenterEnd else Alignment.CenterStart,
  ) {
    Column(
        modifier =
            (if (fixedWidth) Modifier.width(MaxBubbleWidth)
                else Modifier.widthIn(max = MaxBubbleWidth))
                .semantics(mergeDescendants = true) {}
                .testTag(tag)
                .background(
                    if (isMine) MaterialTheme.colorScheme.primaryContainer
                    else MaterialTheme.colorScheme.surface,
                    shape,
                )
                // Mine get a border in their own fill colour, so both kinds keep the same size.
                .border(
                    1.dp,
                    if (isMine) MaterialTheme.colorScheme.primaryContainer
                    else MaterialTheme.colorScheme.outline,
                    shape,
                )
                .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
      content()
    }
  }
}

@Composable
private fun ColumnScope.BubbleFooter(text: String) {
  Text(
      text = text,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
      style = LocalTextStyle.current.merge(MaterialTheme.typography.appFine),
      modifier = Modifier.align(Alignment.End),
  )
}

/**
 * [photos] decoded off the main thread, by path: each one once, and again only if its bytes change.
 * A photo still decoding is absent.
 */
@Composable
private fun rememberDecodedPhotos(photos: Map<String, ByteArray>): Map<String, DecodedPhoto> {
  val decoded = remember { mutableStateMapOf<String, DecodedPhoto>() }
  photos.forEach { (path, bytes) ->
    // One effect per photo: a photo that finishes downloading starts its own decode, without
    // restarting the ones already running.
    key(path) {
      LaunchedEffect(bytes) {
        decoded[path] =
            decodePhotoPreview(bytes, maxSize = BUBBLE_PHOTO_MAX_SIZE)?.let {
              DecodedPhoto.Shown(it)
            } ?: DecodedPhoto.Failed
      }
    }
  }
  return decoded
}

/** A message photo after it is decoded, or why it is not shown. */
private sealed interface DecodedPhoto {
  data object Loading : DecodedPhoto

  data object Failed : DecodedPhoto

  class Shown(val bitmap: ImageBitmap) : DecodedPhoto
}

/**
 * The photo of a message, asked for when the bubble first shows, or once its sender has uploaded
 * it: a placeholder of the same size while it uploads, downloads and decodes, and one that says it
 * could not be loaded, offering to try again when that may help.
 */
@Composable
private fun BubblePhoto(messageId: String, photo: MessagePhoto) {
  // Not asked again on its own after a failure: only when the user taps to retry.
  LaunchedEffect(messageId, photo.pending) {
    if (!photo.pending && !photo.downloaded && photo.loadError == null) photo.load()
  }
  val description = stringResource(R.string.conversation_photo)
  // Not the same as the photo's, so TalkBack users can tell it is not there yet.
  val loadingDescription = stringResource(R.string.conversation_photo_loading)
  val shape = RoundedCornerShape(10.dp)
  val current = photo.decoded
  val loadError = photo.loadError
  val downloadFailed = loadError != null && current !is DecodedPhoto.Shown
  // One tag per state: of two test tags on a node, only the first counts.
  val tag =
      if (downloadFailed) ConversationScreenTags.photoLoadError(messageId)
      else ConversationScreenTags.messagePhoto(messageId)
  val modifier = Modifier.fillMaxWidth().height(BubblePhotoHeight).clip(shape).testTag(tag)
  when {
    current is DecodedPhoto.Shown ->
        Image(
            bitmap = current.bitmap,
            contentDescription = description,
            contentScale = ContentScale.Crop,
            modifier = modifier,
        )
    // Undecodable bytes, or a photo missing or refused, would fail again: only another failed
    // download offers to retry.
    loadError != null || current is DecodedPhoto.Failed ->
        PhotoLoadError(
            onRetry = photo.load.takeIf { loadError != null && loadError !in PermanentPhotoErrors },
            modifier = modifier,
        )
    else ->
        Box(
            modifier =
                modifier.background(MaterialTheme.colorScheme.outline).semantics {
                  contentDescription = loadingDescription
                },
            contentAlignment = Alignment.Center,
        ) {
          CircularProgressIndicator(
              color = MaterialTheme.colorScheme.onSurfaceVariant,
              strokeWidth = 2.dp,
              modifier = Modifier.size(20.dp),
          )
        }
  }
}

/** A photo that could not be loaded, with "tap to retry" when [onRetry] is given. */
@Composable
private fun PhotoLoadError(onRetry: (() -> Unit)?, modifier: Modifier) {
  Column(
      modifier =
          modifier
              .background(MaterialTheme.colorScheme.outline)
              .then(
                  if (onRetry != null)
                      Modifier.clickable(
                          role = Role.Button,
                          onClickLabel = stringResource(R.string.conversation_retry),
                          onClick = onRetry,
                      )
                  else Modifier
              )
              .padding(12.dp),
      horizontalAlignment = Alignment.CenterHorizontally,
      verticalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterVertically),
  ) {
    // Decorative: the text under it says what happened.
    Icon(
        painter = painterResource(R.drawable.ic_image),
        contentDescription = null,
        tint = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.size(20.dp),
    )
    Text(
        text =
            stringResource(
                if (onRetry != null) R.string.conversation_photo_load_failed_retry
                else R.string.conversation_photo_load_failed
            ),
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        style = LocalTextStyle.current.merge(MaterialTheme.typography.appFine),
        textAlign = TextAlign.Center,
    )
  }
}

/**
 * A photo the user sent that is not in the conversation yet, as their own bubble: faded with a
 * spinner while it uploads; faded with why it failed, Retry and Remove once it failed.
 */
@Composable
private fun PendingPhotoBubble(pending: PendingPhoto, onRetry: () -> Unit, onDiscard: () -> Unit) {
  val uploading = pending.status == PendingPhotoStatus.UPLOADING
  FadedPhotoBubble(
      tag = ConversationScreenTags.pendingPhoto(pending.messageId),
      photo = pending.photo,
      caption = pending.caption,
      sending = uploading,
  ) {
    if (uploading) {
      BubbleFooter(text = stringResource(R.string.conversation_photo_sending))
    } else {
      NotSent(pending.error)
      RetryAndRemove(
          onRetry = onRetry,
          retryTag = ConversationScreenTags.retryPhoto(pending.messageId),
          onRemove = onDiscard,
          removeTag = ConversationScreenTags.discardPhoto(pending.messageId),
      )
    }
  }
}

/**
 * A photo the user sent offline, kept on the device to be sent once back online, as their own
 * bubble like [PendingPhotoBubble]: waiting for a connection with Remove; with a spinner while it
 * is sent; or with why it failed, Retry and Remove.
 */
@Composable
private fun QueuedPhotoBubble(queued: QueuedPhoto, onRetry: () -> Unit, onRemove: () -> Unit) {
  FadedPhotoBubble(
      tag = ConversationScreenTags.queuedPhoto(queued.messageId),
      photo = queued.photo,
      caption = queued.caption,
      sending = queued.sending,
  ) {
    when {
      queued.sending -> BubbleFooter(text = stringResource(R.string.conversation_photo_sending))
      queued.error != null -> {
        NotSent(queued.error)
        RetryAndRemove(
            onRetry = onRetry,
            retryTag = ConversationScreenTags.retryQueuedPhoto(queued.messageId),
            onRemove = onRemove,
            removeTag = ConversationScreenTags.removeQueuedPhoto(queued.messageId),
        )
      }
      else -> {
        Text(
            text = stringResource(R.string.conversation_photo_waiting),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = LocalTextStyle.current.merge(MaterialTheme.typography.appCaption),
            // Announced when it starts waiting: TalkBack's focus is elsewhere, on Send say.
            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
        )
        RemovePhotoButton(
            onClick = onRemove,
            tag = ConversationScreenTags.removeQueuedPhoto(queued.messageId),
        )
      }
    }
  }
}

/**
 * My bubble with [photo], read from the device and faded as it is not in the conversation yet, with
 * a spinner over it while [sending], then its [caption] and [status].
 */
@Composable
private fun FadedPhotoBubble(
    tag: String,
    photo: Uri,
    caption: String?,
    sending: Boolean,
    status: @Composable ColumnScope.() -> Unit,
) {
  val description = stringResource(R.string.conversation_photo)
  Bubble(isMine = true, tag = tag, fixedWidth = true) {
    Box(contentAlignment = Alignment.Center) {
      // The placeholder shows when the photo on the device can no longer be read.
      PhotoOrPlaceholder(
          photo = rememberLocalPhoto(photo),
          description = description,
          modifier =
              Modifier.fillMaxWidth()
                  .height(BubblePhotoHeight)
                  .clip(RoundedCornerShape(10.dp))
                  .alpha(0.6f),
      )
      if (sending) {
        CircularProgressIndicator(
            color = MaterialTheme.colorScheme.surface,
            strokeWidth = 2.dp,
            modifier = Modifier.size(24.dp),
        )
      }
    }
    caption?.let {
      Text(
          text = it,
          color = MaterialTheme.colorScheme.onSurface,
          style = LocalTextStyle.current.merge(MaterialTheme.typography.appBody),
          lineHeight = 19.sp,
      )
    }
    status()
  }
}

/** "Not sent." and why, [error], in a photo's bubble. */
@Composable
private fun NotSent(error: AppError?) {
  Text(
      text =
          stringResource(
              R.string.conversation_photo_not_sent,
              (error ?: AppError.UNKNOWN).message(),
          ),
      color = MaterialTheme.colorScheme.error,
      style = LocalTextStyle.current.merge(MaterialTheme.typography.appCaption),
      // Announced when it fails: TalkBack's focus is elsewhere, on Send or the field.
      modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
  )
}

/** Retry and Remove side by side, on a photo of mine that failed. */
@Composable
private fun RetryAndRemove(
    onRetry: () -> Unit,
    retryTag: String,
    onRemove: () -> Unit,
    removeTag: String,
) {
  Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
    TextButton(onClick = onRetry, modifier = Modifier.testTag(retryTag)) {
      Text(
          text = stringResource(R.string.conversation_retry),
          color = MaterialTheme.colorScheme.primary,
          fontWeight = FontWeight.SemiBold,
      )
    }
    RemovePhotoButton(onClick = onRemove, tag = removeTag)
  }
}

/** Remove, on a photo of mine that is not sent. */
@Composable
private fun RemovePhotoButton(onClick: () -> Unit, tag: String) {
  TextButton(onClick = onClick, modifier = Modifier.testTag(tag)) {
    Text(
        text = stringResource(R.string.conversation_photo_remove),
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
  }
}

/**
 * The composer's photo: the one attached, whether one can be attached, and what the user does with
 * it.
 */
private class ComposerPhoto(
    val attached: Uri?,
    val canAttach: Boolean,
    val onTake: () -> Unit,
    val onChoose: () -> Unit,
    val onRemove: () -> Unit,
)

/**
 * The photo button, the message field and Send, with the attached photo above them, and under them
 * why the last send failed and, once the draft is too long, a counter that explains why Send is
 * disabled. The text is kept as typed.
 *
 * @param open whether the user can type; Send also needs [canSend].
 */
@Composable
private fun Composer(
    draft: String,
    open: Boolean,
    canSend: Boolean,
    placeholder: String,
    sendError: AppError?,
    onDraftChange: (String) -> Unit,
    onSend: () -> Unit,
    photo: ComposerPhoto,
) {
  val length = ChatRules.countedLength(draft)
  val tooLong = open && length > ChatRules.MAX_MESSAGE_LENGTH
  val lengthError =
      if (tooLong)
          pluralStringResource(
              R.plurals.conversation_length_too_long,
              ChatRules.MAX_MESSAGE_LENGTH,
              ChatRules.MAX_MESSAGE_LENGTH,
          )
      else null
  HorizontalDivider(color = MaterialTheme.colorScheme.outline)
  Column(
      modifier =
          Modifier.fillMaxWidth()
              .background(MaterialTheme.colorScheme.surface)
              .padding(horizontal = PageMargin, vertical = 10.dp),
      verticalArrangement = Arrangement.spacedBy(6.dp),
  ) {
    photo.attached?.let { AttachedPhoto(photo = it, onRemove = photo.onRemove) }
    Row(
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.Bottom,
    ) {
      PhotoButton(enabled = photo.canAttach, onTake = photo.onTake, onChoose = photo.onChoose)
      MessageField(
          value = draft,
          onValueChange = onDraftChange,
          enabled = open,
          placeholder = placeholder,
          modifier = Modifier.weight(1f),
      )
      AuthPrimaryButton(
          text = stringResource(R.string.conversation_send),
          onClick = onSend,
          enabled = open && canSend,
          modifier =
              Modifier.preserveFocusOnTap()
                  .height(48.dp)
                  .testTag(ConversationScreenTags.SEND_BUTTON),
      )
    }
    if (sendError != null || tooLong) {
      Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        if (sendError != null) {
          Text(
              text = sendError.message(),
              color = MaterialTheme.colorScheme.error,
              style = LocalTextStyle.current.merge(MaterialTheme.typography.appCaption),
              modifier =
                  Modifier.weight(1f)
                      // Announced when it appears: TalkBack's focus stays on Send.
                      .semantics { liveRegion = LiveRegionMode.Polite }
                      .testTag(ConversationScreenTags.SEND_ERROR),
          )
        } else {
          Spacer(Modifier.weight(1f))
        }
        if (lengthError != null) {
          Text(
              text =
                  stringResource(
                      R.string.common_count_format,
                      length,
                      ChatRules.MAX_MESSAGE_LENGTH,
                  ),
              color = MaterialTheme.colorScheme.error,
              style = LocalTextStyle.current.merge(MaterialTheme.typography.appCaption),
              modifier =
                  Modifier.testTag(ConversationScreenTags.LENGTH_COUNTER)
                      // Its semantics are only the fixed sentence, not the number: the polite live
                      // region speaks once when the counter appears and stays quiet as the number
                      // changes.
                      .clearAndSetSemantics {
                        contentDescription = lengthError
                        liveRegion = LiveRegionMode.Polite
                      },
          )
        }
      }
    }
  }
}

/**
 * In place of the composer while the users can't message each other, as in the Figma "Conversation
 * with a blocked user" frames (#649). If I blocked them, it says so and offers Unblock, with why an
 * unblock failed under it. Otherwise a message was refused, maybe by their block, which my app
 * can't see: a neutral notice that doesn't say who blocked whom.
 */
@Composable
private fun BlockedNotice(uiState: ConversationUiState, onUnblock: () -> Unit) {
  val username = uiState.otherUser?.username
  HorizontalDivider(color = MaterialTheme.colorScheme.outline)
  Column(
      modifier =
          Modifier.fillMaxWidth()
              .background(MaterialTheme.colorScheme.surface)
              .padding(horizontal = PageMargin, vertical = 10.dp),
      verticalArrangement = Arrangement.spacedBy(6.dp),
  ) {
    if (uiState.blockedByMe) {
      BlockNoticeCard(
          title =
              if (username != null) stringResource(R.string.conversation_blocked_title, username)
              else stringResource(R.string.conversation_blocked_title_unknown),
          body = stringResource(R.string.conversation_blocked_body),
          icon = R.drawable.ic_ban,
          iconTint = MaterialTheme.colorScheme.primary,
          background = MaterialTheme.colorScheme.primaryContainer,
          tag = ConversationScreenTags.BLOCKED_NOTICE,
      ) {
        TextButton(
            onClick = onUnblock,
            enabled = !uiState.isUnblocking,
            modifier = Modifier.testTag(ConversationScreenTags.UNBLOCK_BUTTON),
        ) {
          Text(
              text = stringResource(R.string.user_menu_unblock),
              style = LocalTextStyle.current.merge(MaterialTheme.typography.appNote),
              fontWeight = FontWeight.SemiBold,
          )
        }
      }
      uiState.unblockError?.let {
        Text(
            text = it.message(),
            color = MaterialTheme.colorScheme.error,
            style = LocalTextStyle.current.merge(MaterialTheme.typography.appCaption),
            modifier =
                Modifier.semantics { liveRegion = LiveRegionMode.Polite }
                    .testTag(ConversationScreenTags.UNBLOCK_ERROR),
        )
      }
    } else {
      BlockNoticeCard(
          title = stringResource(R.string.conversation_cant_message_title),
          body = stringResource(R.string.conversation_cant_message_body),
          icon = R.drawable.ic_message_circle_off,
          iconTint = MaterialTheme.colorScheme.deletedBadgeText,
          background = MaterialTheme.colorScheme.deletedBadgeBackground,
          tag = ConversationScreenTags.CANT_MESSAGE_NOTICE,
      )
    }
  }
}

/** A rounded card with a decorative [icon], a [title] and its [body], then [action] at the end. */
@Composable
private fun BlockNoticeCard(
    title: String,
    body: String,
    @DrawableRes icon: Int,
    iconTint: Color,
    background: Color,
    tag: String,
    action: @Composable () -> Unit = {},
) {
  Row(
      modifier =
          Modifier.fillMaxWidth()
              .background(background, RoundedCornerShape(14.dp))
              .padding(start = 12.dp, top = 12.dp, bottom = 12.dp, end = 4.dp)
              .testTag(tag),
      horizontalArrangement = Arrangement.spacedBy(10.dp),
      verticalAlignment = Alignment.CenterVertically,
  ) {
    // Decorative: the title says why the message box is gone.
    Icon(
        painter = painterResource(icon),
        contentDescription = null,
        tint = iconTint,
        modifier = Modifier.size(18.dp),
    )
    // One TalkBack announcement for the title and its explanation; the action stays its own.
    Column(
        modifier = Modifier.weight(1f).semantics(mergeDescendants = true) {},
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
      Text(
          text = title,
          color = MaterialTheme.colorScheme.onSurface,
          style = LocalTextStyle.current.merge(MaterialTheme.typography.appNote),
          fontWeight = FontWeight.SemiBold,
      )
      Text(
          text = body,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          style = LocalTextStyle.current.merge(MaterialTheme.typography.appCaption),
          lineHeight = 17.sp,
      )
    }
    action()
  }
}

/** The camera button left of the field, opening a menu to take a photo or choose one. */
@Composable
private fun PhotoButton(enabled: Boolean, onTake: () -> Unit, onChoose: () -> Unit) {
  var menuOpen by remember { mutableStateOf(false) }
  val shape = RoundedCornerShape(14.dp)
  Box {
    IconButton(
        onClick = { menuOpen = true },
        enabled = enabled,
        modifier =
            Modifier.preserveFocusOnTap()
                .size(48.dp)
                .border(1.dp, MaterialTheme.colorScheme.outline, shape)
                .testTag(ConversationScreenTags.PHOTO_BUTTON),
    ) {
      Icon(
          painter = painterResource(R.drawable.ic_camera),
          contentDescription = stringResource(R.string.conversation_photo_button),
          tint =
              if (enabled) MaterialTheme.colorScheme.onSurface
              else MaterialTheme.colorScheme.onSurfaceVariant,
          modifier = Modifier.size(20.dp),
      )
    }
    DropdownMenu(
        expanded = menuOpen,
        onDismissRequest = { menuOpen = false },
        containerColor = MaterialTheme.colorScheme.surface,
        modifier = Modifier.testTag(ConversationScreenTags.PHOTO_MENU),
    ) {
      PhotoMenuItem(
          text = stringResource(R.string.conversation_take_photo),
          icon = R.drawable.ic_camera,
          tag = ConversationScreenTags.TAKE_PHOTO,
          onClick = {
            menuOpen = false
            onTake()
          },
      )
      PhotoMenuItem(
          text = stringResource(R.string.conversation_choose_photo),
          icon = R.drawable.ic_image,
          tag = ConversationScreenTags.CHOOSE_PHOTO,
          onClick = {
            menuOpen = false
            onChoose()
          },
      )
    }
  }
}

@Composable
private fun PhotoMenuItem(text: String, icon: Int, tag: String, onClick: () -> Unit) {
  DropdownMenuItem(
      text = {
        Text(
            text = text,
            color = MaterialTheme.colorScheme.onSurface,
            style = LocalTextStyle.current.merge(MaterialTheme.typography.appBody),
        )
      },
      // Decorative: the text says what the item does.
      leadingIcon = {
        Icon(
            painter = painterResource(icon),
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.size(20.dp),
        )
      },
      onClick = onClick,
      modifier = Modifier.testTag(tag),
  )
}

/** The photo attached to the draft, as a thumbnail with ✕ in its corner to remove it. */
@Composable
private fun AttachedPhoto(photo: Uri, onRemove: () -> Unit) {
  val shape = RoundedCornerShape(12.dp)
  val description = stringResource(R.string.conversation_attached_photo)
  // The thumbnail with room around it for ✕, which overlaps its top-right corner.
  Box(modifier = Modifier.size(80.dp)) {
    PhotoOrPlaceholder(
        photo = rememberLocalPhoto(photo),
        description = description,
        modifier =
            Modifier.align(Alignment.BottomStart)
                .size(64.dp)
                .clip(shape)
                .testTag(ConversationScreenTags.ATTACHED_PHOTO),
    )
    IconButton(
        onClick = onRemove,
        modifier =
            Modifier.align(Alignment.TopEnd)
                .size(32.dp)
                .testTag(ConversationScreenTags.REMOVE_ATTACHED_PHOTO),
    ) {
      Box(
          modifier =
              Modifier.size(20.dp)
                  .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f), CircleShape),
          contentAlignment = Alignment.Center,
      ) {
        Icon(
            painter = painterResource(R.drawable.ic_close),
            contentDescription = stringResource(R.string.conversation_remove_attached_photo),
            tint = MaterialTheme.colorScheme.surface,
            modifier = Modifier.size(12.dp),
        )
      }
    }
  }
}

/** [photo] filling its bounds, or a plain placeholder of the same size until it is decoded. */
@Composable
private fun PhotoOrPlaceholder(photo: ImageBitmap?, description: String, modifier: Modifier) {
  if (photo != null) {
    Image(
        bitmap = photo,
        contentDescription = description,
        contentScale = ContentScale.Crop,
        modifier = modifier,
    )
  } else {
    Box(
        modifier =
            modifier.background(MaterialTheme.colorScheme.outline).semantics {
              contentDescription = description
            }
    )
  }
}

/**
 * A photo on the device, decoded off the main thread and scaled down, or null while it decodes or
 * when it cannot be read.
 */
@Composable
private fun rememberLocalPhoto(photo: Uri): ImageBitmap? {
  val contentResolver = LocalContext.current.contentResolver
  val bitmap by
      produceState<ImageBitmap?>(initialValue = null, photo) {
        value = loadPhotoPreview(contentResolver, photo)
      }
  return bitmap
}

/** A field styled like LabeledField's, that grows up to five lines as the message gets longer. */
@Composable
private fun MessageField(
    value: String,
    onValueChange: (String) -> Unit,
    enabled: Boolean,
    placeholder: String,
    modifier: Modifier = Modifier,
) {
  val textStyle = MaterialTheme.typography.appBody.copy(lineHeight = 19.sp)
  val shape = RoundedCornerShape(14.dp)
  BasicTextField(
      value = value,
      onValueChange = onValueChange,
      enabled = enabled,
      maxLines = 5,
      textStyle = textStyle.copy(color = MaterialTheme.colorScheme.onSurface),
      cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
      keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
      modifier = modifier.testTag(ConversationScreenTags.MESSAGE_FIELD),
      decorationBox = { innerTextField ->
        Box(
            modifier =
                Modifier.fillMaxWidth()
                    // 48dp: the height of Send next to it, and the minimum touch target.
                    .heightIn(min = 48.dp)
                    .background(MaterialTheme.colorScheme.background, shape)
                    .border(1.dp, MaterialTheme.colorScheme.outline, shape)
                    .padding(horizontal = 14.dp, vertical = 12.dp),
            contentAlignment = Alignment.CenterStart,
        ) {
          if (value.isEmpty()) {
            Text(
                text = placeholder,
                style = textStyle.copy(color = MaterialTheme.colorScheme.onSurfaceVariant),
            )
          }
          innerTextField()
        }
      },
  )
}

/**
 * A paused listing with messages over two days, the last one of mine still sending, for the IDE
 * preview. Internal so a test can render it.
 */
@Preview(showBackground = true, widthDp = 412, heightDp = 917)
@Composable
internal fun ConversationContentPreview() {
  val start = Instant.parse("2026-05-04T09:12:00Z")
  val nextDay = start.plusSeconds(24 * 60 * 60)
  ConversationContent(
      uiState =
          ConversationUiState(
              myUid = "renter",
              messages =
                  listOf(
                      ChatMessage("1", "renter", "Hi! Is the drill free this Saturday?", start),
                      ChatMessage(
                          "2",
                          "lender",
                          "Yes, from 10:00. I can add a second battery if you need one.",
                          start.plusSeconds(120),
                      ),
                      ChatMessage("3", "renter", "Perfect, see you then.", nextDay),
                      ChatMessage(
                          "4",
                          "renter",
                          "I'll bring it back on Sunday evening.",
                          nextDay.plusSeconds(60),
                          sending = true,
                      ),
                  ),
              conversation =
                  Conversation(
                      listingId = "drill",
                      listingTitle = "Bosch drill set",
                      renterUid = "renter",
                      lenderUid = "lender",
                      lastMessageAt = nextDay,
                  ),
              listingTitle = "Bosch drill set",
              listingStatus = ConversationListingStatus.PAUSED,
              listing =
                  ItemListing(
                      ListingCategory.ITEM_TOOLS,
                      8.0,
                      "Bosch drill set",
                      "Cordless drill with bits.",
                      listingId = "drill",
                      ownerUid = "lender",
                      isPaused = true,
                      location = ListingLocation(46.5376, 6.5804, "Renens VD"),
                  ),
              isRenter = true,
              otherUser = User(uid = "lender", email = "", username = "james"),
              isLoading = false,
          ),
      zone = ZoneOffset.UTC,
      now = nextDay,
  )
}

/** A photo from the other participant still loading, and one of mine that failed to send. */
@Preview(showBackground = true, widthDp = 412, heightDp = 917)
@Composable
internal fun ConversationPhotosPreview() {
  val start = Instant.parse("2026-05-04T09:12:00Z")
  ConversationContent(
      uiState =
          ConversationUiState(
              myUid = "renter",
              messages =
                  listOf(
                      ChatMessage("1", "renter", "Could you send a photo of the drill?", start),
                      ChatMessage(
                          "2",
                          "lender",
                          "Here it is, with both batteries.",
                          start.plusSeconds(120),
                          imagePath = "conversations/drill_renter/2.jpg",
                      ),
                  ),
              conversation =
                  Conversation(
                      listingId = "drill",
                      listingTitle = "Bosch drill set",
                      renterUid = "renter",
                      lenderUid = "lender",
                      lastMessageAt = start.plusSeconds(120),
                  ),
              listingTitle = "Bosch drill set",
              listingStatus = ConversationListingStatus.ACTIVE,
              otherUser = User(uid = "lender", email = "", username = "james"),
              canAttachPhoto = true,
              pendingPhotos =
                  listOf(
                      PendingPhoto(
                          messageId = "3",
                          photo = "file:///preview/photo_3.jpg".toUri(),
                          caption = "And the shelf I mean",
                          status = PendingPhotoStatus.FAILED,
                          error = AppError.PERMISSION_DENIED,
                      )
                  ),
              isLoading = false,
          ),
      zone = ZoneOffset.UTC,
  )
}

/**
 * Two of my photos sent offline: one that the server refused once back online, with Retry and
 * Remove, and one waiting for a connection.
 */
@Preview(showBackground = true, widthDp = 412, heightDp = 917)
@Composable
internal fun ConversationQueuedPhotosPreview() {
  val start = Instant.parse("2026-05-04T09:12:00Z")
  ConversationContent(
      uiState =
          ConversationUiState(
              myUid = "renter",
              messages =
                  listOf(ChatMessage("1", "renter", "Could you send a photo of the drill?", start)),
              conversation =
                  Conversation(
                      listingId = "drill",
                      listingTitle = "Bosch drill set",
                      renterUid = "renter",
                      lenderUid = "lender",
                      lastMessageAt = start,
                  ),
              listingTitle = "Bosch drill set",
              listingStatus = ConversationListingStatus.ACTIVE,
              otherUser = User(uid = "lender", email = "", username = "james"),
              canAttachPhoto = true,
              queuedPhotos =
                  listOf(
                      QueuedPhoto(
                          messageId = "4",
                          conversationId = "drill_renter",
                          senderUid = "renter",
                          photo = "file:///preview/photo_4.jpg".toUri(),
                          caption = "The bits I have",
                          error = AppError.PERMISSION_DENIED,
                      ),
                      QueuedPhoto(
                          messageId = "5",
                          conversationId = "drill_renter",
                          senderUid = "renter",
                          photo = "file:///preview/photo_5.jpg".toUri(),
                          caption = null,
                      ),
                  ),
              isLoading = false,
          ),
      zone = ZoneOffset.UTC,
  )
}
