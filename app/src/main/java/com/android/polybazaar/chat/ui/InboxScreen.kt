// Co-authored-by: Copilot (Auto)
// Co-authored-by: Claude Code (Claude Opus 5.5)
package com.android.polybazaar.chat.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.android.polybazaar.R
import com.android.polybazaar.auth.model.User
import com.android.polybazaar.auth.ui.AuthPrimaryButton
import com.android.polybazaar.auth.ui.AuthTitleGroup
import com.android.polybazaar.chat.model.Conversation
import com.android.polybazaar.chat.viewmodel.InboxConversation
import com.android.polybazaar.chat.viewmodel.InboxUiState
import com.android.polybazaar.chat.viewmodel.InboxViewModel
import com.android.polybazaar.chat.viewmodel.ListingStatus
import com.android.polybazaar.error.model.AppError
import com.android.polybazaar.error.ui.message
import com.android.polybazaar.photo.rememberPhoto
import com.android.polybazaar.ui.theme.appBody
import com.android.polybazaar.ui.theme.appChatTitle
import com.android.polybazaar.ui.theme.appFine
import com.android.polybazaar.ui.theme.appIntro
import com.android.polybazaar.ui.theme.appNote
import com.android.polybazaar.ui.theme.appTiny
import com.android.polybazaar.ui.theme.deletedBadgeBackground
import com.android.polybazaar.ui.theme.deletedBadgeText
import com.android.polybazaar.ui.theme.pausedBadgeText
import java.time.Duration
import java.time.Instant

object InboxScreenTags {
  const val LIST = "inbox_list"
  const val PAUSED_BADGE = "inbox_paused_badge"
  const val DELETED_BADGE = "inbox_deleted_badge"
  const val LOADING_INDICATOR = "inbox_loading_indicator"
  const val ERROR_MESSAGE = "inbox_error_message"
  const val RETRY_BUTTON = "inbox_retry_button"
  const val EMPTY_STATE = "inbox_empty_state"
  const val BROWSE_BUTTON = "inbox_browse_button"

  /** The dot next to the time of each unread row. */
  const val UNREAD_DOT = "inbox_unread_dot"

  /** Tag of the row showing the conversation with [conversationId]. */
  fun row(conversationId: String) = "inbox_row_$conversationId"

  /** Tag of the last message preview in the row of the conversation with [conversationId]. */
  fun preview(conversationId: String) = "inbox_preview_$conversationId"
}

/** What the user can do on the inbox screen. */
data class InboxActions(
    /**
     * Called with the conversation of the row the user tapped; null leaves the rows unclickable.
     */
    val onConversationClick: ((Conversation) -> Unit)? = null,
    /** Called when the user taps Retry after an error. */
    val onRetry: () -> Unit = {},
    /** Called when the user taps "Browse listings" on the empty inbox. */
    val onBrowse: () -> Unit = {},
)

/** What the screen shows under its header, decided by [inboxBody]. */
internal enum class InboxBody {
  LOADING,
  ERROR,
  EMPTY,
  CONVERSATIONS,
}

/**
 * Picks the screen body for [state]. Rows already shown stay, even while loading again or after an
 * error; the error then shows above them.
 */
internal fun inboxBody(state: InboxUiState): InboxBody =
    when {
      state.conversations.isNotEmpty() -> InboxBody.CONVERSATIONS
      state.isLoading -> InboxBody.LOADING
      state.error != null -> InboxBody.ERROR
      else -> InboxBody.EMPTY
    }

/** Side margin of the page, the x of the header and the rows in the Figma. */
private val PageMargin = 18.dp

/**
 * The inbox screen: loads the conversations of [myUid], the signed-in user, into [viewModel] and
 * shows them. Retry loads them again.
 *
 * @param onConversationClick called with the conversation of the row the user tapped; null while
 *   there is no conversation screen to open, so the rows are not announced as buttons.
 * @param onBrowse called when the user taps "Browse listings" on the empty inbox.
 */
@Composable
fun InboxScreen(
    viewModel: InboxViewModel,
    myUid: String,
    onConversationClick: ((Conversation) -> Unit)?,
    onBrowse: () -> Unit,
) {
  // Runs each time the tab is opened; openInbox keeps a load still running for the same user.
  LaunchedEffect(myUid) { viewModel.openInbox(myUid) }
  val state by viewModel.uiState.collectAsState()
  InboxContent(
      state = state,
      actions =
          InboxActions(
              onConversationClick = onConversationClick,
              onRetry = { viewModel.loadInbox(myUid) },
              onBrowse = onBrowse,
          ),
  )
}

/**
 * The signed-in user's conversations, as in the Figma frames "Conversations — list" and
 * "Conversations — Empty list", with a spinner while loading and the error with Retry.
 *
 * @param state what [InboxViewModel] loaded.
 * @param now the time the rows' "5m"-style labels count from. It is read again only when the screen
 *   recomposes, such as on a new message or on coming back to the tab, so a label does not tick
 *   while the screen stays unchanged. That is on purpose: an inbox is glanced at, not watched.
 */
@Composable
fun InboxContent(state: InboxUiState, actions: InboxActions, now: Instant = Instant.now()) {
  Column(
      modifier =
          Modifier.fillMaxSize()
              .background(MaterialTheme.colorScheme.background)
              .safeDrawingPadding()
  ) {
    Header()
    val bodyModifier = Modifier.fillMaxWidth().weight(1f)
    when (inboxBody(state)) {
      InboxBody.LOADING ->
          Box(modifier = bodyModifier, contentAlignment = Alignment.Center) {
            CircularProgressIndicator(
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(32.dp).testTag(InboxScreenTags.LOADING_INDICATOR),
            )
          }
      InboxBody.ERROR ->
          Box(modifier = bodyModifier) {
            ErrorLine(error = state.error ?: AppError.UNKNOWN, onRetry = actions.onRetry)
          }
      InboxBody.EMPTY -> EmptyInbox(onBrowse = actions.onBrowse, modifier = bodyModifier)
      InboxBody.CONVERSATIONS ->
          ConversationList(state = state, actions = actions, now = now, modifier = bodyModifier)
    }
  }
}

/** The "Messages" heading, the rows and the footer, with the error above them if any. */
@Composable
private fun ConversationList(
    state: InboxUiState,
    actions: InboxActions,
    now: Instant,
    modifier: Modifier,
) {
  LazyColumn(
      modifier = modifier.testTag(InboxScreenTags.LIST),
      contentPadding = PaddingValues(bottom = 14.dp),
  ) {
    state.error?.let { error -> item { ErrorLine(error = error, onRetry = actions.onRetry) } }
    item { MessagesHeading() }
    items(state.conversations, key = { it.conversation.id }) { row ->
      ConversationRow(
          row = row,
          photos = state.photos,
          now = now,
          onClick = actions.onConversationClick?.let { onClick -> { onClick(row.conversation) } },
      )
    }
    item { Footer() }
  }
}

/** Why the conversations could not be loaded, with a Retry button, as on Browse. */
@Composable
private fun ErrorLine(error: AppError, onRetry: () -> Unit) {
  Row(
      modifier = Modifier.fillMaxWidth().padding(horizontal = PageMargin, vertical = 4.dp),
      horizontalArrangement = Arrangement.SpaceBetween,
      verticalAlignment = Alignment.CenterVertically,
  ) {
    Text(
        text = error.message(),
        color = MaterialTheme.colorScheme.error,
        style = LocalTextStyle.current.merge(MaterialTheme.typography.appBody),
        modifier = Modifier.weight(1f).testTag(InboxScreenTags.ERROR_MESSAGE),
    )
    TextButton(onClick = onRetry, modifier = Modifier.testTag(InboxScreenTags.RETRY_BUTTON)) {
      Text(
          text = stringResource(R.string.inbox_retry),
          color = MaterialTheme.colorScheme.primary,
          fontWeight = FontWeight.Bold,
      )
    }
  }
}

/**
 * The Figma frame "Conversations — Empty list": an icon, an explanation and "Browse listings". In a
 * window too short for it, such as a phone in landscape, it scrolls (#504).
 */
@Composable
private fun EmptyInbox(onBrowse: () -> Unit, modifier: Modifier) {
  // At least as tall as the body: centred when it fits, scrolling only when it doesn't.
  BoxWithConstraints(modifier = modifier) {
    Column(
        modifier =
            Modifier.fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .heightIn(min = maxHeight)
                .padding(start = 28.dp, end = 28.dp, top = 24.dp)
                .testTag(InboxScreenTags.EMPTY_STATE),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
      Column(
          verticalArrangement = Arrangement.spacedBy(20.dp),
          horizontalAlignment = Alignment.CenterHorizontally,
      ) {
        Box(
            modifier =
                Modifier.size(width = 64.dp, height = 52.dp)
                    .background(MaterialTheme.colorScheme.primaryContainer, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
          // Decorative: the title below says what the screen is about.
          Icon(
              painter = painterResource(R.drawable.ic_message_circle),
              contentDescription = null,
              tint = MaterialTheme.colorScheme.primary,
              modifier = Modifier.size(21.dp),
          )
        }
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
          Text(
              text = stringResource(R.string.inbox_empty_title),
              color = MaterialTheme.colorScheme.onSurface,
              style = LocalTextStyle.current.merge(MaterialTheme.typography.appChatTitle),
              lineHeight = 32.sp,
              fontWeight = FontWeight.Bold,
              textAlign = TextAlign.Center,
              modifier = Modifier.fillMaxWidth(),
          )
          Text(
              text = stringResource(R.string.inbox_empty_message),
              color = MaterialTheme.colorScheme.onSurfaceVariant,
              style = LocalTextStyle.current.merge(MaterialTheme.typography.appBody),
              lineHeight = 21.sp,
              textAlign = TextAlign.Center,
              modifier = Modifier.fillMaxWidth(),
          )
        }
        AuthPrimaryButton(
            text = stringResource(R.string.inbox_browse_listings),
            onClick = onBrowse,
            enabled = true,
            modifier = Modifier.width(240.dp).height(48.dp).testTag(InboxScreenTags.BROWSE_BUTTON),
        )
      }
      // 100dp under the content, as in the Figma, so it sits a little above the centre. Weighted,
      // so it only takes the room left: a short window drops it before it has to scroll (#504).
      Spacer(Modifier.weight(1f, fill = false).height(100.dp))
    }
  }
}

@Composable
private fun Header() {
  // At least 54dp, the height of the "Inbox header" row in the Figma; taller with a large font.
  Box(
      modifier = Modifier.fillMaxWidth().heightIn(min = 54.dp).padding(horizontal = PageMargin),
      contentAlignment = Alignment.CenterStart,
  ) {
    AuthTitleGroup(
        title = stringResource(R.string.inbox_title),
        eyebrow = stringResource(R.string.inbox_eyebrow),
    )
  }
}

@Composable
private fun MessagesHeading() {
  Text(
      text = stringResource(R.string.inbox_messages_heading),
      color = MaterialTheme.colorScheme.onSurface,
      style = LocalTextStyle.current.merge(MaterialTheme.typography.appIntro),
      fontWeight = FontWeight.SemiBold,
      modifier =
          Modifier.padding(start = PageMargin, end = PageMargin, top = 10.dp, bottom = 12.dp),
  )
}

/**
 * One conversation: the listing photo, the other person, the listing title, the last message and
 * the listing badge, and the time since the last message. An unread row has a bolder title, preview
 * and time and a dot under the time; TalkBack reads "Unread" first, before the rest of the row.
 * Without [onClick], the row is not clickable but TalkBack still reads it as one item.
 */
@Composable
private fun ConversationRow(
    row: InboxConversation,
    photos: Map<String, ByteArray>,
    now: Instant,
    onClick: (() -> Unit)?,
) {
  val shape = RoundedCornerShape(20.dp)
  val unread = stringResource(R.string.inbox_unread)
  Row(
      modifier =
          Modifier.padding(start = PageMargin, end = PageMargin, bottom = 10.dp)
              .fillMaxWidth()
              .clip(shape)
              .background(MaterialTheme.colorScheme.surface)
              .border(1.dp, MaterialTheme.colorScheme.outline, shape)
              .then(
                  if (onClick == null) Modifier.semantics(mergeDescendants = true) {}
                  // Role.Button and the label let TalkBack announce the row as "Open conversation".
                  else
                      Modifier.clickable(
                          role = Role.Button,
                          onClickLabel = stringResource(R.string.inbox_open_conversation),
                          onClick = onClick,
                      )
              )
              // Set on the row itself, TalkBack reads it before the texts of the row.
              .semantics { if (row.isUnread) contentDescription = unread }
              .padding(12.dp)
              .testTag(InboxScreenTags.row(row.conversation.id)),
      horizontalArrangement = Arrangement.spacedBy(12.dp),
      verticalAlignment = Alignment.CenterVertically,
  ) {
    ListingPhoto(photo = rememberPhoto(row.listingPhotoPath?.let { photos[it] }), size = 48.dp)
    Column(
        modifier = Modifier.weight(1f),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
      OtherPerson(
          user = row.otherUser,
          photo = rememberPhoto(row.otherUser?.photoPath?.let { photos[it] }),
      )
      Text(
          text = row.listingTitle,
          color = MaterialTheme.colorScheme.onSurface,
          style = LocalTextStyle.current.merge(MaterialTheme.typography.appBody),
          lineHeight = 19.sp,
          fontWeight = if (row.isUnread) FontWeight.Bold else FontWeight.SemiBold,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
      )
      row.conversation.lastMessageText?.let { text ->
        LastMessagePreview(
            text = text,
            isMine = row.isLastMessageMine,
            isUnread = row.isUnread,
            conversationId = row.conversation.id,
        )
      }
      ListingBadge(row.listingStatus)
    }
    inboxTime(row.conversation.lastMessageAt, now)?.let { time ->
      Column(
          horizontalAlignment = Alignment.End,
          verticalArrangement = Arrangement.spacedBy(12.dp),
      ) {
        val spoken = time.spokenLabel()
        Text(
            text = time.label(),
            color =
                if (row.isUnread) MaterialTheme.colorScheme.primary
                else MaterialTheme.colorScheme.onSurfaceVariant,
            style = LocalTextStyle.current.merge(MaterialTheme.typography.appFine),
            fontWeight = if (row.isUnread) FontWeight.SemiBold else FontWeight.Normal,
            modifier = Modifier.semantics { contentDescription = spoken },
        )
        UnreadDot(isUnread = row.isUnread)
      }
    }
  }
}

/** The last message, prefixed "You: " when [isMine]; darker and semibold when [isUnread]. */
@Composable
private fun LastMessagePreview(
    text: String,
    isMine: Boolean,
    isUnread: Boolean,
    conversationId: String,
) {
  // A photo sent alone previews as an empty text.
  val isPhoto = text.isEmpty()
  val shown = if (isPhoto) stringResource(R.string.inbox_last_message_photo) else text
  val color =
      if (isUnread) MaterialTheme.colorScheme.onSurface
      else MaterialTheme.colorScheme.onSurfaceVariant
  Row(
      horizontalArrangement = Arrangement.spacedBy(4.dp),
      verticalAlignment = Alignment.CenterVertically,
  ) {
    if (isPhoto) {
      // Decorative: the text says "Photo".
      Icon(
          painter = painterResource(R.drawable.ic_image),
          contentDescription = null,
          tint = color,
          modifier = Modifier.size(14.dp),
      )
    }
    Text(
        text = if (isMine) stringResource(R.string.inbox_last_message_mine, shown) else shown,
        color = color,
        style = LocalTextStyle.current.merge(MaterialTheme.typography.appNote),
        lineHeight = 18.sp,
        fontWeight = if (isUnread) FontWeight.SemiBold else FontWeight.Normal,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.testTag(InboxScreenTags.preview(conversationId)),
    )
  }
}

/**
 * The accent dot of an unread row. TalkBack does not read it: the row itself says "Unread", so the
 * state is not shown by colour only. A read row keeps the same empty space, so both rows have the
 * same height.
 */
@Composable
private fun UnreadDot(isUnread: Boolean) {
  if (isUnread) {
    Box(
        modifier =
            Modifier.size(7.dp)
                .background(MaterialTheme.colorScheme.primary, CircleShape)
                .testTag(InboxScreenTags.UNREAD_DOT)
    )
  } else {
    Box(modifier = Modifier.size(7.dp))
  }
}

/**
 * The other person's photo (the default one while missing) and "@username". Without a profile, only
 * the default photo shows.
 */
@Composable
private fun OtherPerson(user: User?, photo: ImageBitmap?) {
  Row(
      horizontalArrangement = Arrangement.spacedBy(6.dp),
      verticalAlignment = Alignment.CenterVertically,
  ) {
    // Decorative: the username next to it says who it is.
    Image(
        painter =
            photo?.let { BitmapPainter(it) } ?: painterResource(R.drawable.default_profile_photo),
        contentDescription = null,
        contentScale = ContentScale.Crop,
        modifier = Modifier.size(20.dp).clip(CircleShape),
    )
    user?.let {
      Text(
          text = stringResource(R.string.inbox_username, it.username),
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          style = LocalTextStyle.current.merge(MaterialTheme.typography.appFine),
          lineHeight = 15.sp,
          fontWeight = FontWeight.Medium,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
      )
    }
  }
}

/** "Listing paused" or "Listing deleted" under the title; nothing for any other status. */
@Composable
private fun ListingBadge(status: ListingStatus) {
  val (text, background, color, tag) =
      when (status) {
        ListingStatus.PAUSED ->
            BadgeStyle(
                stringResource(R.string.inbox_listing_paused),
                MaterialTheme.colorScheme.primaryContainer,
                MaterialTheme.colorScheme.pausedBadgeText,
                InboxScreenTags.PAUSED_BADGE,
            )
        ListingStatus.DELETED ->
            BadgeStyle(
                stringResource(R.string.inbox_listing_deleted),
                MaterialTheme.colorScheme.deletedBadgeBackground,
                MaterialTheme.colorScheme.deletedBadgeText,
                InboxScreenTags.DELETED_BADGE,
            )
        ListingStatus.ACTIVE,
        ListingStatus.UNKNOWN -> return
      }
  Text(
      text = text,
      color = color,
      style = LocalTextStyle.current.merge(MaterialTheme.typography.appTiny),
      lineHeight = 14.sp,
      fontWeight = FontWeight.SemiBold,
      modifier =
          Modifier.background(background, RoundedCornerShape(6.dp))
              .padding(horizontal = 7.dp, vertical = 2.dp)
              .testTag(tag),
  )
}

/** The text, colors and test tag of a listing badge. */
private data class BadgeStyle(
    val text: String,
    val background: Color,
    val color: Color,
    val tag: String,
)

@Composable
private fun Footer() {
  Text(
      text = stringResource(R.string.inbox_footer),
      color = MaterialTheme.colorScheme.onSurfaceVariant,
      style = LocalTextStyle.current.merge(MaterialTheme.typography.appFine),
      lineHeight = 17.sp,
      textAlign = TextAlign.Center,
      modifier = Modifier.fillMaxWidth().padding(horizontal = PageMargin, vertical = 24.dp),
  )
}

/**
 * A row in each listing status, for the IDE preview: an unread one, read ones with and without
 * "You: ", and one without a preview. Internal so a test can render it too.
 */
@Preview(showBackground = true, widthDp = 412, heightDp = 844)
@Composable
internal fun InboxContentPreview() {
  val now = Instant.parse("2026-11-11T12:00:00Z")
  val james = User(uid = "james", email = "", username = "jamesrichard")
  fun row(
      listingId: String,
      title: String,
      status: ListingStatus,
      minutesAgo: Long,
      lastMessage: String? = null,
      isMine: Boolean = false,
      isUnread: Boolean = false,
  ) =
      InboxConversation(
          conversation =
              Conversation(
                  listingId = listingId,
                  listingTitle = title,
                  renterUid = "me",
                  lenderUid = james.uid,
                  lastMessageAt = now.minus(Duration.ofMinutes(minutesAgo)),
                  lastMessageText = lastMessage,
                  lastMessageSenderUid = lastMessage?.let { if (isMine) "me" else james.uid },
              ),
          otherUser = james,
          listingTitle = title,
          listingStatus = status,
          listingPhotoPath = null,
          isUnread = isUnread,
          isLastMessageMine = isMine,
      )
  InboxContent(
      state =
          InboxUiState(
              conversations =
                  listOf(
                      row(
                          "projector",
                          "Mini projector",
                          ListingStatus.ACTIVE,
                          5,
                          lastMessage = "Sure, I can bring it to Rolex at 6pm.",
                          isUnread = true,
                      ),
                      row(
                          "tent",
                          "Weekend camping tent",
                          ListingStatus.PAUSED,
                          17,
                          lastMessage = "Thanks, see you on Saturday!",
                          isMine = true,
                      ),
                      row(
                          "drill",
                          "Bosch drill set",
                          ListingStatus.UNKNOWN,
                          23,
                          lastMessage = "Does it come with the bits?",
                      ),
                      row("sewing", "Sewing machine", ListingStatus.DELETED, 60 * 24),
                  ),
              isLoading = false,
          ),
      actions = InboxActions(),
      now = now,
  )
}

/** The empty inbox, for the IDE preview. Internal so a test can render it too. */
@Preview(showBackground = true, widthDp = 412, heightDp = 844)
@Composable
internal fun InboxEmptyPreview() {
  InboxContent(state = InboxUiState(isLoading = false), actions = InboxActions())
}
