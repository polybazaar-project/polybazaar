// Co-authored-by: Claude Code (Claude Opus 5.5)
package com.android.polybazaar.chat.model

import android.net.Uri
import com.google.firebase.firestore.FirebaseFirestoreException
import java.time.Instant
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map

/**
 * A [ChatRepository] for tests.
 *
 * [observeMyConversations] follows [myConversations]: set it to a new list to emit it, or to a
 * failure to make the flow fail, like Firestore ending a listener with an error. Its
 * `subscriptionCount` tells how many collections are still active. [observeConversation] finds the
 * conversation by id in the current list, and fails along with it. [observeMessages] follows
 * [messages] and fails while [messagesFailure] is set. Set [conversationGate] or [messagesGate] to
 * hold back the first emission of the collections started after it until the test completes it.
 * [observeConversationCalls] and [observeMessagesCalls] count the subscriptions started.
 *
 * [sendMessage] records every call in [sentMessages] and its callback in [writeFailureCallbacks],
 * which a test invokes to simulate a later server rejection. It then waits for [gate] if set, to
 * look at a send in progress, and throws [sendFailure] if set, like a send refused before queuing;
 * such a call is still recorded.
 *
 * [sendPhoto] records every call in [sentPhotos], then waits for [gate] and throws [sendFailure]
 * like [sendMessage]; it has no later rejection, since a photo send waits for the server.
 * [newMessageId] returns "m1", "m2", … in call order. [deletePhotoMessage] records every call in
 * [deletedPhotoMessages] and removes the message from [messages].
 *
 * [loadMessagePhoto] returns the bytes stored in [photos] for the path, and throws
 * [photoLoadFailure] if set, or when the path is not in [photos].
 *
 * [markRead] records every id in [markedRead]. When [myUid] is set and the conversation is in
 * [myConversations] with a last message, it also sets [myUid]'s lastReadAt to that message's time
 * and emits the updated list, like a local write the listener sees at once.
 *
 * Set [currentUid] to a function returning the signed-in user's uid, such as one reading the auth
 * fake, for tests where several users take turns on the same app. Then [myConversations] holds
 * every user's conversations, and, like the real repository:
 * - [observeMyConversations] reads the uid once, when a collection starts, and emits only that
 *   user's conversations; signed out, it fails with a Firestore `UNAUTHENTICATED` error.
 * - a successful [sendMessage] stores the trimmed text as a message from that user in [messages]
 *   and makes it the conversation's last message, read by its sender, creating the conversation on
 *   the first one. Signed out it fails with `UNAUTHENTICATED`, and with IllegalArgumentException
 *   for a user who is not a participant or a text that is not sendable. Unlike the real repository,
 *   the first message keeps the title it is given rather than the listing's current one, and
 *   nothing refuses a first message about a paused listing, as the security rules do.
 * - [markRead] marks the conversation read for that user instead of [myUid].
 */
class FakeChatRepository(
    conversations: List<Conversation> = emptyList(),
    private val myUid: String? = null,
    private val currentUid: (() -> String?)? = null,
) : ChatRepository {
  val myConversations = MutableStateFlow(Result.success(conversations))

  /** The messages of each conversation, by conversation id. */
  val messages = MutableStateFlow<Map<String, List<ChatMessage>>>(emptyMap())

  /** When set, every active and new [observeMessages] collection fails with it. */
  val messagesFailure = MutableStateFlow<Exception?>(null)

  /** The calls to [sendMessage], as (conversation, text), in order. */
  val sentMessages = mutableListOf<Pair<Conversation, String>>()

  /** The `onWriteFailure` callbacks passed to [sendMessage], in order. */
  val writeFailureCallbacks = mutableListOf<(Exception) -> Unit>()

  /** A call to [sendPhoto]. */
  data class SentPhoto(
      val conversation: Conversation,
      val messageId: String,
      val photo: Uri,
      val caption: String?,
  )

  /** The calls to [sendPhoto], in order. */
  val sentPhotos = mutableListOf<SentPhoto>()

  /** The calls to [deletePhotoMessage], as (conversation id, message id), in order. */
  val deletedPhotoMessages = mutableListOf<Pair<String, String>>()

  /** The photos [loadMessagePhoto] returns, by Storage path. */
  val photos = mutableMapOf<String, ByteArray>()

  /** When set, [loadMessagePhoto] throws it. */
  var photoLoadFailure: Exception? = null

  /** The ids passed to [markRead], in order. */
  val markedRead = mutableListOf<String>()

  var sendFailure: Exception? = null
  var gate: CompletableDeferred<Unit>? = null
  var conversationGate: CompletableDeferred<Unit>? = null
  var messagesGate: CompletableDeferred<Unit>? = null

  private var messageIds = 0
  // Strictly increasing, even for two sends within one clock tick, so that each stored message is
  // the conversation's latest and a read time copied from it never covers a later one.
  private var lastSentAt = Instant.now()

  var observeConversationCalls = 0
    private set

  var observeMessagesCalls = 0
    private set

  override suspend fun sendMessage(
      conversation: Conversation,
      text: String,
      onWriteFailure: (Exception) -> Unit,
  ) {
    sentMessages += conversation to text
    writeFailureCallbacks += onWriteFailure
    gate?.await()
    sendFailure?.let { throw it }
    currentUid?.let { uid -> store(conversation, text, uid() ?: throw unauthenticated()) }
  }

  private fun store(conversation: Conversation, text: String, senderUid: String) {
    require(senderUid in conversation.participants) { "Only participants can send messages" }
    require(ChatRules.isSendable(text)) { "Not a sendable message" }
    // Read before any write, so a failing list leaves nothing half written, like the real batch.
    val conversations = myConversations.value.getOrThrow()
    lastSentAt = maxOf(Instant.now(), lastSentAt.plusMillis(1))
    val message = ChatMessage(newMessageId(conversation.id), senderUid, text.trim(), lastSentAt)
    messages.value =
        messages.value + (conversation.id to messages.value[conversation.id].orEmpty() + message)
    val stored = conversations.firstOrNull { it.id == conversation.id } ?: conversation
    val updated =
        stored.copy(
            lastMessageAt = message.sentAt,
            lastMessageText = message.text,
            lastMessageSenderUid = senderUid,
            lastReadAt = stored.lastReadAt + (senderUid to message.sentAt),
        )
    myConversations.value =
        Result.success(listOf(updated) + conversations.filterNot { it.id == conversation.id })
  }

  override fun newMessageId(conversationId: String): String = "m${++messageIds}"

  override suspend fun sendPhoto(
      conversation: Conversation,
      messageId: String,
      photo: Uri,
      caption: String?,
  ) {
    sentPhotos += SentPhoto(conversation, messageId, photo, caption)
    gate?.await()
    sendFailure?.let { throw it }
  }

  override fun deletePhotoMessage(conversationId: String, messageId: String) {
    deletedPhotoMessages += conversationId to messageId
    val conversationMessages = messages.value[conversationId] ?: return
    messages.value =
        messages.value + (conversationId to conversationMessages.filterNot { it.id == messageId })
  }

  override suspend fun loadMessagePhoto(imagePath: String): ByteArray {
    photoLoadFailure?.let { throw it }
    return photos[imagePath] ?: throw NoSuchElementException("No photo at $imagePath")
  }

  override fun markRead(conversationId: String) {
    markedRead += conversationId
    val uid = (if (currentUid != null) currentUid() else myUid) ?: return
    val conversations = myConversations.value.getOrNull() ?: return
    myConversations.value =
        Result.success(
            conversations.map { conversation ->
              val readAt = conversation.lastMessageAt
              if (conversation.id != conversationId || readAt == null) conversation
              else conversation.copy(lastReadAt = conversation.lastReadAt + (uid to readAt))
            }
        )
  }

  override fun observeConversation(id: String): Flow<Conversation?> {
    observeConversationCalls++
    return gated(conversationGate) {
      myConversations.map { result -> result.getOrThrow().firstOrNull { it.id == id } }
    }
  }

  override fun observeMessages(id: String): Flow<List<ChatMessage>> {
    observeMessagesCalls++
    return gated(messagesGate) {
      combine(messages, messagesFailure) { messages, failure ->
        failure?.let { throw it }
        messages[id].orEmpty()
      }
    }
  }

  override fun observeMyConversations(): Flow<List<Conversation>> {
    val readUid = currentUid ?: return myConversations.map { it.getOrThrow() }
    return flow {
      val uid = readUid() ?: throw unauthenticated()
      emitAll(
          myConversations.map { result -> result.getOrThrow().filter { uid in it.participants } }
      )
    }
  }

  private fun unauthenticated() =
      FirebaseFirestoreException("Signed out", FirebaseFirestoreException.Code.UNAUTHENTICATED)

  private fun <T> gated(gate: CompletableDeferred<Unit>?, upstream: () -> Flow<T>): Flow<T> =
      if (gate == null) upstream()
      else
          flow {
            gate.await()
            emitAll(upstream())
          }
}
