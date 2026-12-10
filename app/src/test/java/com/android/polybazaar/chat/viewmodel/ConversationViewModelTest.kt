// Co-authored-by: Claude Code (Claude Opus 5.5)
package com.android.polybazaar.chat.viewmodel

import android.net.Uri
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.android.polybazaar.auth.model.User
import com.android.polybazaar.chat.model.ChatMessage
import com.android.polybazaar.chat.model.ChatRepository
import com.android.polybazaar.chat.model.ChatRules
import com.android.polybazaar.chat.model.Conversation
import com.android.polybazaar.chat.model.FakeChatRepository
import com.android.polybazaar.chat.model.FakePhotoOutbox
import com.android.polybazaar.chat.model.QueuedPhoto
import com.android.polybazaar.error.model.AppError
import com.android.polybazaar.error.model.AppException
import com.android.polybazaar.listing.model.FakeListingRepository
import com.android.polybazaar.listing.model.ItemListing
import com.android.polybazaar.listing.model.ListingCategory
import com.android.polybazaar.listing.model.ListingRepository
import com.android.polybazaar.listing.model.PhotoStorage
import com.android.polybazaar.listing.model.TakenPhoto
import com.android.polybazaar.profile.model.FakeProfileRepository
import com.android.polybazaar.safety.model.FakeSafetyRepository
import com.google.firebase.firestore.FirebaseFirestoreException
import java.io.IOException
import java.net.UnknownHostException
import java.time.Instant
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withContext
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(AndroidJUnit4::class)
class ConversationViewModelTest {

  private val testDispatcher = StandardTestDispatcher()
  // Outlives the ViewModels, like photoUploadScope.
  private val uploadScope = CoroutineScope(SupervisorJob() + testDispatcher)
  private lateinit var chat: FakeChatRepository
  private lateinit var profiles: FakeProfileRepository
  private lateinit var listings: FakeListingRepository
  private lateinit var photoStorage: FakePhotoStorage
  private lateinit var photoOutbox: FakePhotoOutbox
  private lateinit var downloads: CountingDownloads
  private lateinit var safety: FakeSafetyRepository

  private val lender = User(uid = "lender", email = "", username = "Lena")
  private val renter = User(uid = "renter", email = "", username = "Remi")

  private val listing =
      ItemListing(
          ListingCategory.ITEM_TOOLS,
          8.0,
          "Bosch drill",
          "With bits",
          listingId = "drill",
          ownerUid = lender.uid,
      )

  /** The conversation once Remi has sent a first message about the drill. */
  private val conversation =
      Conversation(
          listingId = "drill",
          listingTitle = "Bosch drill",
          renterUid = renter.uid,
          lenderUid = lender.uid,
          lastMessageAt = Instant.ofEpochSecond(100),
      )

  private val hello = ChatMessage("m1", renter.uid, "Hello", Instant.ofEpochSecond(100))
  private val hi = ChatMessage("m2", lender.uid, "Hi!", Instant.ofEpochSecond(200))

  @Before
  fun setUp() {
    Dispatchers.setMain(testDispatcher)
    chat = FakeChatRepository()
    profiles = FakeProfileRepository(listOf(lender, renter).associateBy { it.uid })
    listings = FakeListingRepository(allListings = listOf(listing))
    photoStorage = FakePhotoStorage()
    photoOutbox = FakePhotoOutbox(senderUid = renter.uid)
    safety = FakeSafetyRepository()
  }

  @After
  fun tearDown() {
    Dispatchers.resetMain()
  }

  private fun advance() = testDispatcher.scheduler.advanceUntilIdle()

  /**
   * Creates the ViewModel for the drill conversation, seen by [myUid], without running it.
   * [savedState] is what Android restores after it killed the app. [listingRepository] replaces
   * [listings].
   */
  private fun viewModel(
      myUid: String = renter.uid,
      savedState: SavedStateHandle = SavedStateHandle(),
      listingRepository: ListingRepository = listings,
  ) =
      ConversationViewModel(
          listing.listingId!!,
          renter.uid,
          myUid,
          CountingDownloads(chat).also { downloads = it },
          profiles,
          listingRepository,
          photoStorage,
          savedState,
          uploadScope,
          photoOutbox,
          safety,
      )

  /** Creates the ViewModel and lets its loads finish. */
  private fun loadedViewModel(myUid: String = renter.uid) = viewModel(myUid).also { advance() }

  /** Creates the ViewModel, shows its screen and lets its loads finish. */
  private fun visibleViewModel(myUid: String = renter.uid) =
      viewModel(myUid).also {
        it.setVisible(true)
        advance()
      }

  /** Makes the conversation exist with [messages], without letting the ViewModel run yet. */
  private fun givenConversation(
      conversation: Conversation = this.conversation,
      vararg messages: ChatMessage,
  ) {
    chat.myConversations.value = Result.success(listOf(conversation))
    chat.messages.value = mapOf(conversation.id to messages.toList())
  }

  private fun firestoreError(code: FirebaseFirestoreException.Code) =
      FirebaseFirestoreException(code.name, code)

  @Test
  fun init_isLoadingUntilEverythingArrives_thenShowsTheMessagesInOrder() {
    givenConversation(messages = arrayOf(hello, hi))

    val viewModel = viewModel()

    assertEquals(ConversationUiState(myUid = renter.uid, isRenter = true), viewModel.uiState.value)
    advance()
    val state = viewModel.uiState.value
    assertFalse(state.isLoading)
    assertEquals(ConversationListingStatus.ACTIVE, state.listingStatus)
    assertEquals(listOf(hello, hi), state.messages)
    assertEquals(conversation, state.conversation)
    assertEquals("Bosch drill", state.listingTitle)
    assertNull(state.loadError)
  }

  @Test
  fun init_staysLoadingUntilTheListingTheConversationAndTheMessagesHaveAllArrived() {
    // Each of the three is held back last once, so dropping any one of them from isLoading fails.
    for (last in 0..2) {
      chat = FakeChatRepository()
      listings = FakeListingRepository(allListings = listOf(listing))
      givenConversation(messages = arrayOf(hello))
      val gates = List(3) { CompletableDeferred<Unit>() }
      listings.gate = gates[0]
      chat.conversationGate = gates[1]
      chat.messagesGate = gates[2]
      val viewModel = loadedViewModel()

      gates
          .filterIndexed { index, _ -> index != last }
          .forEach { gate ->
            gate.complete(Unit)
            advance()
            assertTrue(viewModel.uiState.value.isLoading)
          }
      gates[last].complete(Unit)
      advance()
      assertFalse(viewModel.uiState.value.isLoading)
    }
  }

  @Test
  fun newMessage_isShownLive() {
    givenConversation(messages = arrayOf(hello))
    val viewModel = loadedViewModel()

    chat.messages.value = mapOf(conversation.id to listOf(hello, hi))
    advance()

    assertEquals(listOf(hello, hi), viewModel.uiState.value.messages)
  }

  @Test
  fun noConversationYet_isLoadedAndEmpty() {
    val state = loadedViewModel().uiState.value

    assertFalse(state.isLoading)
    assertNull(state.conversation)
    assertEquals(emptyList<ChatMessage>(), state.messages)
    assertEquals("Bosch drill", state.listingTitle)
  }

  @Test
  fun renter_seesTheLender() {
    val state = loadedViewModel().uiState.value

    assertEquals(lender, state.otherUser)
  }

  @Test
  fun lender_seesTheRenter() {
    givenConversation()

    val state = loadedViewModel(myUid = lender.uid).uiState.value

    assertEquals(renter, state.otherUser)
    assertNull(profiles.lookups[lender.uid])
  }

  @Test
  fun failingProfile_leavesOtherUserNull_withoutBlockingTheChat() {
    profiles.failingUids += lender.uid
    givenConversation(messages = arrayOf(hello))
    val viewModel = loadedViewModel()

    viewModel.onDraftChange("Still available?")
    viewModel.send()
    advance()

    val state = viewModel.uiState.value
    assertNull(state.otherUser)
    assertNull(state.loadError)
    assertEquals(listOf(hello), state.messages)
    assertEquals(listOf(conversation to "Still available?"), chat.sentMessages)
  }

  @Test
  fun failedProfileObservation_isNotRestartedByLaterConversationEmissions() {
    profiles.failingUids += lender.uid
    givenConversation()
    loadedViewModel()

    givenConversation(conversation.copy(lastMessageAt = Instant.ofEpochSecond(300)))
    advance()
    givenConversation(conversation.copy(lastMessageAt = Instant.ofEpochSecond(400)))
    advance()

    assertEquals(1, profiles.lookups[lender.uid])
  }

  @Test
  fun pausedListing_allowsRepliesButNoFirstMessage() {
    listings.allListings = listOf(listing.copy(isPaused = true))
    val viewModel = loadedViewModel()
    viewModel.onDraftChange("Hello")
    assertEquals(ConversationListingStatus.PAUSED, viewModel.uiState.value.listingStatus)
    assertFalse(viewModel.uiState.value.canSend)

    givenConversation()
    advance()
    assertTrue(viewModel.uiState.value.canSend)
    viewModel.send()
    advance()

    assertEquals(listOf(conversation to "Hello"), chat.sentMessages)
  }

  @Test
  fun pausedListingWithoutConversation_blocksTheFirstMessage_untilOneArrives() {
    listings.allListings = listOf(listing.copy(isPaused = true))
    val viewModel = loadedViewModel()
    assertTrue(viewModel.uiState.value.firstMessageBlockedByPause)

    givenConversation()
    advance()

    assertFalse(viewModel.uiState.value.firstMessageBlockedByPause)
  }

  @Test
  fun firstMessageBlockedByPause_isFalseWhileTheConversationLoads() {
    listings.allListings = listOf(listing.copy(isPaused = true))
    chat.conversationGate = CompletableDeferred()
    val viewModel = loadedViewModel()
    assertEquals(ConversationListingStatus.PAUSED, viewModel.uiState.value.listingStatus)
    assertFalse(viewModel.uiState.value.firstMessageBlockedByPause)

    chat.conversationGate!!.complete(Unit)
    advance()

    assertTrue(viewModel.uiState.value.firstMessageBlockedByPause)
  }

  @Test
  fun firstMessageBlockedByPause_isFalseAfterAFailedLoad_andTrueOnceRetryFindsNone() {
    listings.allListings = listOf(listing.copy(isPaused = true))
    chat.myConversations.value =
        Result.failure(firestoreError(FirebaseFirestoreException.Code.UNAVAILABLE))
    val viewModel = loadedViewModel()
    assertEquals(AppError.NETWORK, viewModel.uiState.value.loadError)
    assertFalse(viewModel.uiState.value.firstMessageBlockedByPause)

    chat.myConversations.value = Result.success(emptyList())
    viewModel.retry()
    advance()

    assertTrue(viewModel.uiState.value.firstMessageBlockedByPause)
  }

  @Test
  fun firstMessageBlockedByPause_turnsFalseWhenTheConversationFailsAfterAnsweringNone() {
    listings.allListings = listOf(listing.copy(isPaused = true))
    val viewModel = loadedViewModel()
    assertTrue(viewModel.uiState.value.firstMessageBlockedByPause)

    chat.myConversations.value =
        Result.failure(firestoreError(FirebaseFirestoreException.Code.UNAVAILABLE))
    advance()

    assertEquals(AppError.NETWORK, viewModel.uiState.value.loadError)
    assertFalse(viewModel.uiState.value.firstMessageBlockedByPause)
  }

  @Test
  fun firstMessageBlockedByPause_isFalseWhenActiveOrDeleted_orForTheLender() {
    assertFalse(loadedViewModel().uiState.value.firstMessageBlockedByPause)

    listings.allListings = emptyList()
    assertFalse(loadedViewModel().uiState.value.firstMessageBlockedByPause)

    listings.allListings = listOf(listing.copy(isPaused = true))
    val lenderState = loadedViewModel(myUid = lender.uid).uiState.value
    assertEquals(ConversationListingStatus.PAUSED, lenderState.listingStatus)
    assertFalse(lenderState.firstMessageBlockedByPause)
  }

  @Test
  fun firstMessageBlockedByPause_turnsFalseWhenTheListingIsResumed() {
    listings.allListings = listOf(listing.copy(isPaused = true))
    val viewModel = loadedViewModel()
    viewModel.onDraftChange("Hello")
    assertTrue(viewModel.uiState.value.firstMessageBlockedByPause)
    assertFalse(viewModel.uiState.value.canSend)

    listings.allListings = listOf(listing)
    advance()

    assertFalse(viewModel.uiState.value.firstMessageBlockedByPause)
    assertTrue(viewModel.uiState.value.canSend)
  }

  @Test
  fun deletedListing_showsTheConversationReadOnlyWithoutError() {
    listings.allListings = emptyList()
    givenConversation(messages = arrayOf(hello, hi))
    val viewModel = loadedViewModel()

    viewModel.onDraftChange("Hello")

    val state = viewModel.uiState.value
    assertEquals(ConversationListingStatus.DELETED, state.listingStatus)
    assertFalse(state.canSend)
    assertEquals(listOf(hello, hi), state.messages)
    assertEquals("Bosch drill", state.listingTitle)
    assertEquals(lender, state.otherUser)
    assertNull(state.loadError)
    assertFalse(state.isLoading)
  }

  @Test
  fun lender_cannotStartTheConversation() {
    val viewModel = loadedViewModel(myUid = lender.uid)

    viewModel.onDraftChange("Hello")
    viewModel.send()
    advance()

    assertEquals(ConversationListingStatus.ACTIVE, viewModel.uiState.value.listingStatus)
    assertFalse(viewModel.uiState.value.canSend)
    assertTrue(chat.sentMessages.isEmpty())
  }

  @Test
  fun canSend_followsTheMessageLimits() {
    val viewModel = loadedViewModel()

    fun canSend(draft: String): Boolean {
      viewModel.onDraftChange(draft)
      return viewModel.uiState.value.canSend
    }

    assertFalse(canSend(""))
    assertFalse(canSend("   "))
    assertTrue(canSend("a"))
    assertTrue(canSend("a".repeat(ChatRules.MAX_MESSAGE_LENGTH)))
    assertFalse(canSend("a".repeat(ChatRules.MAX_MESSAGE_LENGTH + 1)))
  }

  @Test
  fun canSend_isFalseWhileTheListingIsUnknown() {
    listings.gate = CompletableDeferred()
    val viewModel = loadedViewModel()

    viewModel.onDraftChange("Hello")

    assertNull(viewModel.uiState.value.listingStatus)
    assertFalse(viewModel.uiState.value.canSend)
  }

  @Test
  fun firstMessage_createsTheConversationWithTheCurrentTitle_andClearsTheDraft() {
    val viewModel = loadedViewModel()
    viewModel.onDraftChange("Is it free on Saturday?")

    viewModel.send()
    advance()

    val expected =
        Conversation(
            listingId = "drill",
            listingTitle = "Bosch drill",
            renterUid = renter.uid,
            lenderUid = lender.uid,
            lastMessageAt = null,
        )
    assertEquals(listOf(expected to "Is it free on Saturday?"), chat.sentMessages)
    assertEquals("", viewModel.uiState.value.draft)
    assertFalse(viewModel.uiState.value.canSend)
  }

  @Test
  fun reply_sendsTheObservedConversation() {
    val renamed = conversation.copy(listingTitle = "Old title")
    givenConversation(renamed)
    val viewModel = loadedViewModel(myUid = lender.uid)
    viewModel.onDraftChange("Yes")

    viewModel.send()
    advance()

    assertEquals(listOf(renamed to "Yes"), chat.sentMessages)
  }

  @Test
  fun send_whileASendIsInFlight_doesNothing_andKeepsTextTypedMeanwhile() {
    givenConversation()
    val viewModel = loadedViewModel()
    chat.gate = CompletableDeferred()
    viewModel.onDraftChange("Hello")

    viewModel.send()
    advance()
    viewModel.send()
    viewModel.onDraftChange("Hello again")
    viewModel.send()
    advance()
    assertEquals(listOf(conversation to "Hello"), chat.sentMessages)

    chat.gate!!.complete(Unit)
    advance()
    assertEquals("Hello again", viewModel.uiState.value.draft)

    viewModel.send()
    advance()
    assertEquals(
        listOf(conversation to "Hello", conversation to "Hello again"),
        chat.sentMessages,
    )
  }

  @Test
  fun synchronousFailure_setsSendErrorAndKeepsTheDraft_untilASendGoesThrough() {
    chat.sendFailure = firestoreError(FirebaseFirestoreException.Code.UNAUTHENTICATED)
    val viewModel = loadedViewModel()
    viewModel.onDraftChange("Hello")
    viewModel.send()
    advance()
    assertEquals(AppError.UNAUTHENTICATED, viewModel.uiState.value.sendError)
    assertEquals("Hello", viewModel.uiState.value.draft)

    viewModel.dismissSendError()
    assertNull(viewModel.uiState.value.sendError)

    chat.sendFailure = null
    viewModel.send()
    advance()
    assertEquals(2, chat.sentMessages.size)
    assertEquals("", viewModel.uiState.value.draft)
  }

  @Test
  fun laterWriteFailure_withBlankDraft_restoresTheText() {
    givenConversation()
    val viewModel = loadedViewModel()
    viewModel.onDraftChange("Hello")
    viewModel.send()
    advance()
    assertEquals("", viewModel.uiState.value.draft)

    chat.writeFailureCallbacks.single()(firestoreError(FirebaseFirestoreException.Code.UNAVAILABLE))

    assertEquals(AppError.NETWORK, viewModel.uiState.value.sendError)
    assertEquals("Hello", viewModel.uiState.value.draft)
    assertTrue(viewModel.uiState.value.canSend)
  }

  @Test
  fun laterWriteFailure_withNewDraft_putsTheTextBeforeIt() {
    givenConversation()
    val viewModel = loadedViewModel()
    viewModel.onDraftChange("Hello")
    viewModel.send()
    advance()
    viewModel.onDraftChange("Are you there?")

    chat.writeFailureCallbacks.single()(firestoreError(FirebaseFirestoreException.Code.UNAVAILABLE))

    assertEquals("Hello\nAre you there?", viewModel.uiState.value.draft)
  }

  @Test
  fun laterWriteFailure_beforeSendReturns_keepsTheTextOnce() {
    givenConversation()
    val viewModel = loadedViewModel()
    chat.gate = CompletableDeferred()
    viewModel.onDraftChange("Hello")
    viewModel.send()
    advance()

    chat.writeFailureCallbacks.single()(firestoreError(FirebaseFirestoreException.Code.UNAVAILABLE))
    chat.gate!!.complete(Unit)
    advance()

    assertEquals("Hello", viewModel.uiState.value.draft)
    assertEquals(AppError.NETWORK, viewModel.uiState.value.sendError)
  }

  @Test
  fun refusedFirstMessage_keepsTheDraft_andThePauseFromTheListingDisablesSend() {
    val viewModel = loadedViewModel()
    viewModel.onDraftChange("Hello")
    viewModel.send()
    advance()

    chat.writeFailureCallbacks.single()(
        firestoreError(FirebaseFirestoreException.Code.PERMISSION_DENIED)
    )
    assertEquals(AppError.PERMISSION_DENIED, viewModel.uiState.value.sendError)
    assertEquals("Hello", viewModel.uiState.value.draft)

    listings.allListings = listOf(listing.copy(isPaused = true))
    advance()

    val state = viewModel.uiState.value
    assertEquals(ConversationListingStatus.PAUSED, state.listingStatus)
    assertEquals("Hello", state.draft)
    assertFalse(state.canSend)
    assertEquals(1, listings.observeListingCalls)
    // The pause explains the refusal: it isn't taken as a block.
    assertFalse(state.refusedByBlock)
    assertEquals(AppError.PERMISSION_DENIED, state.sendError)
  }

  @Test
  fun refusedMessage_theListingDoesntExplain_isTakenAsABlock_andKeepsTheDraft() {
    givenConversation()
    val viewModel = loadedViewModel()
    viewModel.onDraftChange("Hello")
    viewModel.send()
    advance()

    chat.writeFailureCallbacks.single()(
        firestoreError(FirebaseFirestoreException.Code.PERMISSION_DENIED)
    )
    advance()

    val state = viewModel.uiState.value
    assertTrue(state.refusedByBlock)
    assertTrue(state.isBlocked)
    assertFalse(state.blockedByMe)
    assertNull(state.sendError)
    assertEquals("Hello", state.draft)
    assertFalse(state.canSend)
    assertFalse(state.canAttachPhoto)
  }

  @Test
  fun refusedMessage_forADeletedListing_isntTakenAsABlock() {
    givenConversation()
    val viewModel = loadedViewModel()
    viewModel.onDraftChange("Hello")
    viewModel.send()
    advance()

    // Deleted before the refusal reaches the screen.
    listings.allListings = emptyList()
    chat.writeFailureCallbacks.single()(
        firestoreError(FirebaseFirestoreException.Code.PERMISSION_DENIED)
    )
    advance()

    val state = viewModel.uiState.value
    assertFalse(state.refusedByBlock)
    assertFalse(state.isBlocked)
    assertEquals(AppError.PERMISSION_DENIED, state.sendError)
    assertEquals("Hello", state.draft)
  }

  @Test
  fun refusedFirstMessage_forAListingPausedBefore_isntTakenAsABlock() {
    val viewModel = loadedViewModel()
    viewModel.onDraftChange("Hello")
    viewModel.send()
    advance()

    // Paused before the refusal reaches the screen, with no conversation yet.
    listings.allListings = listOf(listing.copy(isPaused = true))
    chat.writeFailureCallbacks.single()(
        firestoreError(FirebaseFirestoreException.Code.PERMISSION_DENIED)
    )
    advance()

    val state = viewModel.uiState.value
    assertFalse(state.refusedByBlock)
    assertFalse(state.isBlocked)
    assertEquals(AppError.PERMISSION_DENIED, state.sendError)
  }

  @Test
  fun refusedMessage_beforeSendReturns_isTakenAsABlock() {
    givenConversation()
    val viewModel = loadedViewModel()
    chat.sendFailure = firestoreError(FirebaseFirestoreException.Code.PERMISSION_DENIED)
    viewModel.onDraftChange("Hello")

    viewModel.send()
    advance()

    assertTrue(viewModel.uiState.value.refusedByBlock)
    assertEquals("Hello", viewModel.uiState.value.draft)
  }

  @Test
  fun otherFailures_arentTakenAsABlock() {
    givenConversation()
    val viewModel = loadedViewModel()
    chat.sendFailure = firestoreError(FirebaseFirestoreException.Code.UNAVAILABLE)
    viewModel.onDraftChange("Hello")

    viewModel.send()
    advance()

    assertFalse(viewModel.uiState.value.isBlocked)
    assertEquals(AppError.NETWORK, viewModel.uiState.value.sendError)
  }

  @Test
  fun aUserIBlocked_showsTheNotice_andCantBeMessaged() {
    givenConversation()
    safety.blocked.value = setOf(lender.uid)
    val viewModel = loadedViewModel()
    viewModel.onDraftChange("Hello")

    val state = viewModel.uiState.value
    assertTrue(state.blockedByMe)
    assertFalse(state.refusedByBlock)
    assertFalse(state.canSend)
    assertFalse(state.canAttachPhoto)

    // From the ⋮ menu or another device.
    safety.blocked.value = emptySet()
    advance()

    assertFalse(viewModel.uiState.value.blockedByMe)
    assertTrue(viewModel.uiState.value.canSend)
  }

  @Test
  fun theLender_seesTheRenterTheyBlocked() {
    givenConversation()
    safety.blocked.value = setOf(renter.uid)

    val viewModel = loadedViewModel(myUid = lender.uid)

    assertTrue(viewModel.uiState.value.blockedByMe)
  }

  @Test
  fun blockingSomeoneElse_changesNothing() {
    givenConversation()
    safety.blocked.value = setOf("someone else")

    val viewModel = loadedViewModel()

    assertFalse(viewModel.uiState.value.isBlocked)
  }

  @Test
  fun blocksThatCantBeRead_showNobodyBlocked() {
    givenConversation()
    safety.observeFailure = firestoreError(FirebaseFirestoreException.Code.UNAVAILABLE)

    val viewModel = loadedViewModel()

    assertFalse(viewModel.uiState.value.isBlocked)
    assertNull(viewModel.uiState.value.loadError)
  }

  @Test
  fun unblock_fromTheNotice_letsThemBeMessagedAgain() {
    givenConversation()
    safety.blocked.value = setOf(lender.uid)
    val viewModel = loadedViewModel()
    viewModel.onDraftChange("Hello")

    viewModel.unblock()
    assertTrue(viewModel.uiState.value.isUnblocking)
    advance()

    val state = viewModel.uiState.value
    assertEquals(emptySet<String>(), safety.blocked.value)
    assertFalse(state.isUnblocking)
    assertFalse(state.isBlocked)
    assertTrue(state.canSend)
  }

  @Test
  fun unblock_clearsARefusalTakenAsABlock() {
    givenConversation()
    val viewModel = loadedViewModel()
    chat.sendFailure = firestoreError(FirebaseFirestoreException.Code.PERMISSION_DENIED)
    viewModel.onDraftChange("Hello")
    viewModel.send()
    advance()
    assertTrue(viewModel.uiState.value.refusedByBlock)

    viewModel.unblock()
    advance()

    assertFalse(viewModel.uiState.value.refusedByBlock)
  }

  @Test
  fun aFailedUnblock_saysWhy_untilTriedAgain() {
    givenConversation()
    safety.blocked.value = setOf(lender.uid)
    safety.writeError = firestoreError(FirebaseFirestoreException.Code.UNAVAILABLE)
    val viewModel = loadedViewModel()

    viewModel.unblock()
    advance()

    assertEquals(AppError.NETWORK, viewModel.uiState.value.unblockError)
    assertTrue(viewModel.uiState.value.blockedByMe)
    assertFalse(viewModel.uiState.value.isUnblocking)

    safety.writeError = null
    viewModel.unblock()
    assertNull(viewModel.uiState.value.unblockError)
  }

  @Test
  fun anUnblockRefusedLater_saysWhy() {
    givenConversation()
    safety.blocked.value = setOf(lender.uid)
    val viewModel = loadedViewModel()
    viewModel.unblock()
    advance()

    safety.writeFailure!!(firestoreError(FirebaseFirestoreException.Code.PERMISSION_DENIED))

    assertEquals(AppError.PERMISSION_DENIED, viewModel.uiState.value.unblockError)
  }

  @Test
  fun firstMessage_toADeletedListing_keepsTheDraft_andTheDeletionDisablesSendingAndKeepsTheTitle() {
    val viewModel = loadedViewModel()
    chat.sendFailure = firestoreError(FirebaseFirestoreException.Code.NOT_FOUND)
    viewModel.onDraftChange("Hello")

    viewModel.send()
    advance()
    listings.allListings = emptyList()
    advance()

    val state = viewModel.uiState.value
    assertEquals(AppError.NOT_FOUND, state.sendError)
    assertEquals("Hello", state.draft)
    assertEquals(ConversationListingStatus.DELETED, state.listingStatus)
    assertFalse(state.canSend)
    assertEquals("Bosch drill", state.listingTitle)
    assertNull(state.loadError)
  }

  @Test
  fun listingPausedResumedOrDeletedWhileOpen_updatesTheStatusAndSend() {
    val viewModel = loadedViewModel()
    viewModel.onDraftChange("Hello")
    assertTrue(viewModel.uiState.value.canSend)

    listings.allListings = listOf(listing.copy(isPaused = true))
    advance()
    assertEquals(ConversationListingStatus.PAUSED, viewModel.uiState.value.listingStatus)
    assertFalse(viewModel.uiState.value.canSend)

    listings.allListings = listOf(listing)
    advance()
    assertEquals(ConversationListingStatus.ACTIVE, viewModel.uiState.value.listingStatus)
    assertTrue(viewModel.uiState.value.canSend)

    listings.allListings = emptyList()
    advance()
    val state = viewModel.uiState.value
    assertEquals(ConversationListingStatus.DELETED, state.listingStatus)
    assertFalse(state.canSend)
    assertEquals("Bosch drill", state.listingTitle)
  }

  @Test
  fun renamedListingWhileOpen_updatesTheTitle() {
    val viewModel = loadedViewModel()

    listings.allListings = listOf(listing.copy(title = "Bosch drill and bits"))
    advance()

    assertEquals("Bosch drill and bits", viewModel.uiState.value.listingTitle)
  }

  @Test
  fun listingObservationFailingWhileOpen_setsLoadErrorAndKeepsTheStatus_andRetryRestartsIt() {
    givenConversation(messages = arrayOf(hello))
    val viewModel = loadedViewModel()

    listings.failure = firestoreError(FirebaseFirestoreException.Code.UNAVAILABLE)
    advance()
    assertEquals(AppError.NETWORK, viewModel.uiState.value.loadError)
    assertEquals(ConversationListingStatus.ACTIVE, viewModel.uiState.value.listingStatus)

    listings.failure = null
    listings.allListings = listOf(listing.copy(isPaused = true))
    viewModel.retry()
    advance()

    val state = viewModel.uiState.value
    assertNull(state.loadError)
    assertEquals(ConversationListingStatus.PAUSED, state.listingStatus)
    assertEquals(2, listings.observeListingCalls)
    assertEquals(1, chat.observeConversationCalls)
    assertEquals(1, chat.observeMessagesCalls)
  }

  @Test
  fun listingLoadFailure_setsLoadError_andRetryRecoversWithoutResubscribing() {
    givenConversation(messages = arrayOf(hello))
    listings.failure = UnknownHostException("offline")
    val viewModel = loadedViewModel()

    assertEquals(AppError.NETWORK, viewModel.uiState.value.loadError)
    assertNull(viewModel.uiState.value.listingStatus)
    assertFalse(viewModel.uiState.value.isLoading)
    assertEquals(listOf(hello), viewModel.uiState.value.messages)

    listings.failure = null
    viewModel.retry()
    advance()

    val state = viewModel.uiState.value
    assertNull(state.loadError)
    assertEquals(ConversationListingStatus.ACTIVE, state.listingStatus)
    assertEquals(2, listings.observeListingCalls)
    assertEquals(1, chat.observeConversationCalls)
    assertEquals(1, chat.observeMessagesCalls)
  }

  @Test
  fun retry_fromTheFullErrorState_isLoadingUntilTheRestartedLoadAnswers() {
    listings.failure = UnknownHostException("offline")
    val viewModel = loadedViewModel()
    assertEquals(AppError.NETWORK, viewModel.uiState.value.loadError)

    listings.failure = null
    listings.gate = CompletableDeferred()
    viewModel.retry()
    advance()
    assertTrue(viewModel.uiState.value.isLoading)
    assertNull(viewModel.uiState.value.loadError)

    listings.gate!!.complete(Unit)
    advance()
    assertFalse(viewModel.uiState.value.isLoading)
  }

  @Test
  fun listingNotCachedWhileOffline_stopsLoadingWithANetworkError_andSendIsOff() {
    givenConversation(messages = arrayOf(hello))
    listings.notCached = true
    val viewModel = loadedViewModel()

    viewModel.onDraftChange("Hello")

    val state = viewModel.uiState.value
    assertFalse(state.isLoading)
    assertEquals(AppError.NETWORK, state.loadError)
    assertNull(state.listingStatus)
    assertFalse(state.canSend)
    assertEquals(listOf(hello), state.messages)
  }

  @Test
  fun retry_afterTheListingWasNotCached_replacesTheOpenObservation() {
    listings.notCached = true
    val viewModel = loadedViewModel()
    assertEquals(AppError.NETWORK, viewModel.uiState.value.loadError)

    val reload = CompletableDeferred<Unit>()
    listings.gate = reload
    viewModel.retry()
    advance()
    assertTrue(viewModel.uiState.value.isLoading)
    assertNull(viewModel.uiState.value.loadError)

    // Only the restarted observation, still held back, may answer now.
    listings.notCached = false
    advance()
    assertNull(viewModel.uiState.value.listingStatus)
    assertTrue(viewModel.uiState.value.isLoading)

    reload.complete(Unit)
    advance()
    val state = viewModel.uiState.value
    assertEquals(ConversationListingStatus.ACTIVE, state.listingStatus)
    assertNull(state.loadError)
    assertFalse(state.isLoading)
    assertEquals(2, listings.observeListingCalls)
    assertEquals(1, chat.observeConversationCalls)
    assertEquals(1, chat.observeMessagesCalls)
  }

  @Test
  fun retry_whileTheListingIsStillNotCached_showsTheNetworkErrorAgain() {
    givenConversation(messages = arrayOf(hello))
    listings.notCached = true
    val viewModel = loadedViewModel()

    viewModel.retry()
    advance()

    val state = viewModel.uiState.value
    assertEquals(AppError.NETWORK, state.loadError)
    assertFalse(state.isLoading)
    assertNull(state.listingStatus)
    assertEquals(2, listings.observeListingCalls)
  }

  @Test
  fun listingNotCached_thenTheServerAnswers_clearsTheErrorAndShowsTheStatus() {
    givenConversation(messages = arrayOf(hello))
    listings.allListings = listOf(listing.copy(isPaused = true))
    listings.notCached = true
    val viewModel = loadedViewModel()
    assertEquals(AppError.NETWORK, viewModel.uiState.value.loadError)

    listings.notCached = false
    advance()

    val state = viewModel.uiState.value
    assertNull(state.loadError)
    assertEquals(ConversationListingStatus.PAUSED, state.listingStatus)
    assertFalse(state.isLoading)
    assertEquals(1, listings.observeListingCalls)
  }

  @Test
  fun listingNotCached_thenTheServerSaysItIsDeleted_clearsTheError() {
    givenConversation(messages = arrayOf(hello))
    listings.notCached = true
    val viewModel = loadedViewModel()

    listings.allListings = emptyList()
    listings.notCached = false
    advance()

    val state = viewModel.uiState.value
    assertNull(state.loadError)
    assertEquals(ConversationListingStatus.DELETED, state.listingStatus)
    assertEquals("Bosch drill", state.listingTitle)
  }

  @Test
  fun listingAnsweringAfterNotCached_keepsTheErrorWhileTheMessagesStillFail() {
    givenConversation(messages = arrayOf(hello))
    listings.notCached = true
    chat.messagesFailure.value = firestoreError(FirebaseFirestoreException.Code.UNAVAILABLE)
    val viewModel = loadedViewModel()

    listings.notCached = false
    advance()
    assertEquals(ConversationListingStatus.ACTIVE, viewModel.uiState.value.listingStatus)
    assertEquals(AppError.NETWORK, viewModel.uiState.value.loadError)

    chat.messagesFailure.value = null
    viewModel.retry()
    advance()
    assertNull(viewModel.uiState.value.loadError)
    assertEquals(1, listings.observeListingCalls)
    assertEquals(2, chat.observeMessagesCalls)
  }

  @Test
  fun listingAnsweringAfterNotCached_keepsTheErrorWhileTheConversationStillFails() {
    chat.myConversations.value =
        Result.failure(firestoreError(FirebaseFirestoreException.Code.PERMISSION_DENIED))
    listings.notCached = true
    val viewModel = loadedViewModel()

    listings.notCached = false
    advance()
    assertEquals(ConversationListingStatus.ACTIVE, viewModel.uiState.value.listingStatus)
    assertNotNull(viewModel.uiState.value.loadError)

    givenConversation()
    viewModel.retry()
    advance()
    assertNull(viewModel.uiState.value.loadError)
    assertEquals(2, chat.observeConversationCalls)
    assertEquals(1, listings.observeListingCalls)
  }

  @Test
  fun listingNotCached_onceTheListingIsKnown_keepsItWithoutAnError() {
    givenConversation(messages = arrayOf(hello))
    val viewModel = loadedViewModel()
    viewModel.onDraftChange("Hello")

    listings.notCached = true
    advance()

    val state = viewModel.uiState.value
    assertNull(state.loadError)
    assertEquals(ConversationListingStatus.ACTIVE, state.listingStatus)
    assertFalse(state.isLoading)
    assertTrue(state.canSend)
  }

  @Test
  fun messagesFailure_setsLoadErrorAndKeepsTheMessages_andRetryRestartsOnlyThatFlow() {
    givenConversation(messages = arrayOf(hello))
    val viewModel = loadedViewModel()

    chat.messagesFailure.value = firestoreError(FirebaseFirestoreException.Code.UNAVAILABLE)
    advance()
    assertEquals(AppError.NETWORK, viewModel.uiState.value.loadError)
    assertEquals(listOf(hello), viewModel.uiState.value.messages)

    chat.messagesFailure.value = null
    chat.messages.value = mapOf(conversation.id to listOf(hello, hi))
    chat.messagesGate = CompletableDeferred()
    viewModel.retry()
    advance()
    assertTrue(viewModel.uiState.value.isLoading)
    assertEquals(listOf(hello), viewModel.uiState.value.messages)

    chat.messagesGate!!.complete(Unit)
    advance()
    val state = viewModel.uiState.value
    assertNull(state.loadError)
    assertFalse(state.isLoading)
    assertEquals(listOf(hello, hi), state.messages)
    assertEquals(2, chat.observeMessagesCalls)
    assertEquals(1, chat.observeConversationCalls)
    assertEquals(1, listings.observeListingCalls)
  }

  @Test
  fun conversationFailure_forTheLenderBeforeItExists_setsLoadError_andRetryRecovers() {
    chat.myConversations.value =
        Result.failure(firestoreError(FirebaseFirestoreException.Code.PERMISSION_DENIED))
    val viewModel = loadedViewModel(myUid = lender.uid)
    assertEquals(AppError.PERMISSION_DENIED, viewModel.uiState.value.loadError)
    assertFalse(viewModel.uiState.value.isLoading)

    givenConversation()
    viewModel.retry()
    advance()

    val state = viewModel.uiState.value
    assertNull(state.loadError)
    assertEquals(conversation, state.conversation)
    assertEquals(2, chat.observeConversationCalls)
    assertEquals(1, chat.observeMessagesCalls)
  }

  /** The conversation after Lena replied, which Remi has not read yet. */
  private val unreadReply =
      conversation.copy(
          lastMessageAt = hi.sentAt,
          lastMessageText = hi.text,
          lastMessageSenderUid = lender.uid,
      )

  @Test
  fun unreadConversation_isMarkedReadOnceWhenOpened() {
    chat = FakeChatRepository(myUid = renter.uid)
    givenConversation(unreadReply)

    visibleViewModel()

    assertEquals(listOf(unreadReply.id), chat.markedRead)
  }

  @Test
  fun lender_opensAConversationWithAnUnreadMessage_marksItRead() {
    chat = FakeChatRepository(myUid = lender.uid)
    givenConversation(
        conversation.copy(lastMessageText = hello.text, lastMessageSenderUid = renter.uid)
    )

    visibleViewModel(myUid = lender.uid)

    assertEquals(listOf(conversation.id), chat.markedRead)
  }

  @Test
  fun alreadyReadConversation_isNotMarkedRead() {
    givenConversation(unreadReply.copy(lastReadAt = mapOf(renter.uid to hi.sentAt)))

    visibleViewModel()

    assertEquals(emptyList<String>(), chat.markedRead)
  }

  @Test
  fun myOwnLastMessage_isNotMarkedRead() {
    givenConversation(
        conversation.copy(lastMessageText = hello.text, lastMessageSenderUid = renter.uid)
    )

    visibleViewModel()

    assertEquals(emptyList<String>(), chat.markedRead)
  }

  @Test
  fun newMessageFromTheOtherPersonWhileOpen_isMarkedReadAgain() {
    chat = FakeChatRepository(myUid = renter.uid)
    givenConversation(unreadReply)
    visibleViewModel()

    val read = chat.myConversations.value.getOrThrow().single()
    val later = Instant.ofEpochSecond(300)
    chat.myConversations.value =
        Result.success(listOf(read.copy(lastMessageAt = later, lastMessageText = "Tomorrow?")))
    advance()

    assertEquals(listOf(unreadReply.id, unreadReply.id), chat.markedRead)
  }

  @Test
  fun sameUnreadMessageEmittedAgain_isNotMarkedReadTwice() {
    // Without myUid, the fake keeps the conversation unread, like a write still pending.
    givenConversation(unreadReply)
    visibleViewModel()

    chat.myConversations.value = Result.success(listOf(unreadReply.copy(listingTitle = "Drill")))
    advance()

    assertEquals(listOf(unreadReply.id), chat.markedRead)
  }

  @Test
  fun noConversationYet_isNotMarkedRead() {
    visibleViewModel()

    assertEquals(emptyList<String>(), chat.markedRead)
  }

  @Test
  fun unreadConversation_isNotMarkedReadWhileTheScreenIsNotVisible() {
    givenConversation(unreadReply)

    loadedViewModel()

    assertEquals(emptyList<String>(), chat.markedRead)
  }

  @Test
  fun messageArrivedInTheBackground_isMarkedReadWhenTheScreenIsVisibleAgain() {
    chat = FakeChatRepository(myUid = renter.uid)
    givenConversation(unreadReply)
    val viewModel = visibleViewModel()
    viewModel.setVisible(false)

    val read = chat.myConversations.value.getOrThrow().single()
    chat.myConversations.value =
        Result.success(listOf(read.copy(lastMessageAt = Instant.ofEpochSecond(300))))
    advance()
    assertEquals(listOf(unreadReply.id), chat.markedRead)

    viewModel.setVisible(true)

    assertEquals(listOf(unreadReply.id, unreadReply.id), chat.markedRead)
  }

  @Test
  fun visibleAgainWithTheSameUnreadMessage_isNotMarkedReadTwice() {
    // Without myUid, the fake keeps the conversation unread, like a write still pending.
    givenConversation(unreadReply)
    val viewModel = visibleViewModel()

    viewModel.setVisible(false)
    viewModel.setVisible(true)

    assertEquals(listOf(unreadReply.id), chat.markedRead)
  }

  @Test
  fun listing_isExposed_andKeptAfterItIsDeleted() {
    val viewModel = loadedViewModel()
    assertEquals(listing, viewModel.uiState.value.listing)

    listings.allListings = emptyList()
    advance()

    val state = viewModel.uiState.value
    assertEquals(ConversationListingStatus.DELETED, state.listingStatus)
    assertEquals(listing, state.listing)
  }

  @Test
  fun listing_deletedBeforeTheScreenOpened_isNull() {
    listings = FakeListingRepository()
    givenConversation(messages = arrayOf(hello))

    val state = loadedViewModel().uiState.value

    assertEquals(ConversationListingStatus.DELETED, state.listingStatus)
    assertNull(state.listing)
    assertNull(state.listingPhoto)
    assertEquals(0, listings.loadedImagePaths.size)
  }

  @Test
  fun isRenter_tellsTheRenterFromTheLender() {
    assertTrue(viewModel(renter.uid).uiState.value.isRenter)
    assertFalse(viewModel(lender.uid).uiState.value.isRenter)
  }

  @Test
  fun listingPhoto_isDownloadedOnce_andAgainOnlyWhenTheFirstPathChanges() {
    val first = byteArrayOf(1)
    val replaced = byteArrayOf(3)
    listings.images["drill/1"] = first
    listings.images["drill/3"] = replaced
    listings.allListings = listOf(listing.copy(imagePaths = listOf("drill/1", "drill/2")))
    val viewModel = loadedViewModel()
    assertSame(first, viewModel.uiState.value.listingPhoto)

    listings.allListings =
        listOf(listing.copy(title = "Bosch drill and bits", imagePaths = listOf("drill/1")))
    advance()
    assertEquals(listOf("drill/1"), listings.loadedImagePaths)
    assertSame(first, viewModel.uiState.value.listingPhoto)

    listings.allListings = listOf(listing.copy(imagePaths = listOf("drill/3")))
    advance()
    assertEquals(listOf("drill/1", "drill/3"), listings.loadedImagePaths)
    assertSame(replaced, viewModel.uiState.value.listingPhoto)
  }

  @Test
  fun listingPhoto_isKeptAfterTheListingIsDeleted_andDroppedWhenTheListingLosesItsPhotos() {
    val photo = byteArrayOf(1)
    listings.images["drill/1"] = photo
    listings.allListings = listOf(listing.copy(imagePaths = listOf("drill/1")))
    val viewModel = loadedViewModel()

    listings.allListings = emptyList()
    advance()
    assertSame(photo, viewModel.uiState.value.listingPhoto)
    assertEquals(listOf("drill/1"), listings.loadedImagePaths)

    listings.allListings = listOf(listing)
    advance()
    assertNull(viewModel.uiState.value.listingPhoto)
  }

  @Test
  fun listingPhoto_failedDownload_isMissingWithoutError_andNotRetriedForTheSamePath() {
    listings.imageFailure = UnknownHostException("offline")
    listings.allListings = listOf(listing.copy(imagePaths = listOf("drill/1")))
    givenConversation(messages = arrayOf(hello))
    val viewModel = loadedViewModel()

    listings.allListings = listOf(listing.copy(title = "Renamed", imagePaths = listOf("drill/1")))
    advance()

    val state = viewModel.uiState.value
    assertNull(state.listingPhoto)
    assertNull(state.loadError)
    assertEquals(listOf(hello), state.messages)
    assertEquals(listOf("drill/1"), listings.loadedImagePaths)
  }

  @Test
  fun listingPhoto_aStaleDownloadFinishingAfterANewerPath_doesNotReplaceTheNewerPhoto() {
    val stale = byteArrayOf(1)
    val current = byteArrayOf(3)
    listings.images["drill/3"] = current
    val staleGate = CompletableDeferred<Unit>()
    // The old path's download ignores its cancellation, like a Storage call that can't be stopped,
    // so only the ViewModel's own check keeps its photo out.
    val repository =
        object : ListingRepository by listings {
          override suspend fun loadListingImage(imagePath: String): ByteArray =
              if (imagePath == "drill/1") {
                withContext(NonCancellable) { staleGate.await() }
                stale
              } else listings.loadListingImage(imagePath)
        }
    listings.allListings = listOf(listing.copy(imagePaths = listOf("drill/1")))
    val viewModel = viewModel(listingRepository = repository)
    advance()

    listings.allListings = listOf(listing.copy(imagePaths = listOf("drill/3")))
    advance()
    assertSame(current, viewModel.uiState.value.listingPhoto)

    staleGate.complete(Unit)
    advance()
    assertSame(current, viewModel.uiState.value.listingPhoto)
  }

  @Test
  fun otherUserPhoto_isDownloadedOnce() {
    profiles =
        FakeProfileRepository(
            listOf(lender.copy(photoPath = "profiles/lender"), renter).associateBy { it.uid }
        )
    givenConversation(messages = arrayOf(hello))

    val state = loadedViewModel().uiState.value

    assertNotNull(state.otherUserPhoto)
    assertEquals(mapOf("profiles/lender" to 1), profiles.photoLoads)
  }

  @Test
  fun otherUserPhoto_failedDownload_isMissingWithoutError() {
    profiles =
        FakeProfileRepository(
            listOf(lender.copy(photoPath = "profiles/lender"), renter).associateBy { it.uid }
        )
    profiles.failingPhotoPaths += "profiles/lender"

    val state = loadedViewModel().uiState.value

    assertEquals(lender.copy(photoPath = "profiles/lender"), state.otherUser)
    assertNull(state.otherUserPhoto)
    assertNull(state.loadError)
  }

  @Test
  fun otherUserWithoutAPhoto_downloadsNothing() {
    val state = loadedViewModel().uiState.value

    assertEquals(lender, state.otherUser)
    assertNull(state.otherUserPhoto)
    assertTrue(profiles.photoLoads.isEmpty())
  }

  @Test
  fun otherUserPhoto_isNotDownloadedAgainWhenTheProfileChangesWithTheSamePath() {
    val withPhoto = lender.copy(photoPath = "profiles/lender")
    profiles = FakeProfileRepository(listOf(withPhoto, renter).associateBy { it.uid })
    val viewModel = loadedViewModel()
    val photo = viewModel.uiState.value.otherUserPhoto

    profiles.users = listOf(withPhoto.copy(bio = "Tools for rent"), renter).associateBy { it.uid }
    advance()

    assertEquals("Tools for rent", viewModel.uiState.value.otherUser?.bio)
    assertSame(photo, viewModel.uiState.value.otherUserPhoto)
    assertEquals(mapOf("profiles/lender" to 1), profiles.photoLoads)
  }

  @Test
  fun otherUserPhoto_isReplacedWhenThePathChanges_andClearedWhenThePhotoIsRemoved() {
    val withPhoto = lender.copy(photoPath = "profiles/lender")
    profiles = FakeProfileRepository(listOf(withPhoto, renter).associateBy { it.uid })
    val viewModel = loadedViewModel()
    val old = viewModel.uiState.value.otherUserPhoto
    assertNotNull(old)

    profiles.users =
        listOf(withPhoto.copy(photoPath = "profiles/lender-2"), renter).associateBy { it.uid }
    advance()
    val new = viewModel.uiState.value.otherUserPhoto
    assertNotNull(new)
    assertNotSame(old, new)
    assertEquals(mapOf("profiles/lender" to 1, "profiles/lender-2" to 1), profiles.photoLoads)

    profiles.users = listOf(lender, renter).associateBy { it.uid }
    advance()
    assertNull(viewModel.uiState.value.otherUserPhoto)
  }

  // Photos

  private val galleryPhoto = Uri.parse("content://media/picker/1")
  private val otherGalleryPhoto = Uri.parse("content://media/picker/2")

  /** Creates the ViewModel on the existing drill conversation and lets it load. */
  private fun inConversation(myUid: String = renter.uid): ConversationViewModel {
    givenConversation()
    return loadedViewModel(myUid)
  }

  /** Takes a photo with the camera and attaches it; returns its file. */
  private fun ConversationViewModel.takePhoto(): Uri {
    assertNotNull(startTakingPhoto())
    finishTakingPhoto(saved = true)
    return photoStorage.taken.last().uri
  }

  /** Closes the screen: clears the ViewModel the way its ViewModelStore does. */
  private fun ConversationViewModel.close() {
    val store = ViewModelStore()
    val factory = viewModelFactory { initializer { this@close } }
    ViewModelProvider.create(store, factory)[ConversationViewModel::class]
    store.clear()
  }

  @Test
  fun attachPhoto_fromTheGallery_attachesIt_andItCanBeSentWithoutACaption() {
    val viewModel = inConversation()
    assertTrue(viewModel.uiState.value.canAttachPhoto)

    viewModel.attachPhoto(galleryPhoto)

    assertEquals(galleryPhoto, viewModel.uiState.value.attachedPhoto)
    assertTrue(viewModel.uiState.value.canSend)
  }

  @Test
  fun send_aPhotoWhileATextSendIsInFlight_doesNothing_soTheTextIsNotSentAgainAsItsCaption() {
    val viewModel = inConversation()
    chat.gate = CompletableDeferred()
    viewModel.onDraftChange("Hello")
    viewModel.send()
    advance()

    viewModel.attachPhoto(galleryPhoto)
    viewModel.send()
    advance()
    assertEquals(emptyList<FakeChatRepository.SentPhoto>(), chat.sentPhotos)
    assertEquals(galleryPhoto, viewModel.uiState.value.attachedPhoto)

    chat.gate!!.complete(Unit)
    advance()
    viewModel.send()
    advance()
    assertEquals(
        listOf(FakeChatRepository.SentPhoto(conversation, "m1", galleryPhoto, null)),
        chat.sentPhotos,
    )
    assertEquals(listOf(conversation to "Hello"), chat.sentMessages)
  }

  @Test
  fun attachPhoto_beforeTheConversationExists_isIgnored() {
    val viewModel = loadedViewModel()

    viewModel.attachPhoto(galleryPhoto)

    assertFalse(viewModel.uiState.value.canAttachPhoto)
    assertNull(viewModel.uiState.value.attachedPhoto)
    assertFalse(viewModel.uiState.value.canSend)
  }

  @Test
  fun attachPhoto_toADeletedListing_isIgnored() {
    listings.allListings = emptyList()
    val viewModel = inConversation()

    viewModel.attachPhoto(galleryPhoto)

    assertFalse(viewModel.uiState.value.canAttachPhoto)
    assertNull(viewModel.uiState.value.attachedPhoto)
  }

  @Test
  fun attachPhoto_whileTheScreenLoads_attachesIt_andItCanBeSentOnceTheConversationIsKnown() {
    listings.gate = CompletableDeferred()
    val viewModel = inConversation()
    assertTrue(viewModel.uiState.value.isLoading)

    viewModel.attachPhoto(galleryPhoto)
    assertEquals(galleryPhoto, viewModel.uiState.value.attachedPhoto)
    assertFalse(viewModel.uiState.value.canSend)

    listings.gate!!.complete(Unit)
    advance()
    assertEquals(galleryPhoto, viewModel.uiState.value.attachedPhoto)
    assertTrue(viewModel.uiState.value.canSend)
  }

  @Test
  fun attachPhoto_whileTheScreenLoads_staysUnsendableWhenTheConversationTurnsOutMissing() {
    chat.conversationGate = CompletableDeferred()
    val viewModel = loadedViewModel()
    assertTrue(viewModel.uiState.value.isLoading)

    viewModel.attachPhoto(galleryPhoto)
    chat.conversationGate!!.complete(Unit)
    advance()

    assertFalse(viewModel.uiState.value.isLoading)
    assertFalse(viewModel.uiState.value.canAttachPhoto)
    assertFalse(viewModel.uiState.value.canSend)
    // Still shown, so the user can remove it.
    assertEquals(galleryPhoto, viewModel.uiState.value.attachedPhoto)
  }

  @Test
  fun attachPhoto_whileTheScreenLoads_toADeletedListing_isIgnored() {
    listings.allListings = emptyList()
    chat.conversationGate = CompletableDeferred()
    val viewModel = loadedViewModel()
    assertTrue(viewModel.uiState.value.isLoading)
    assertEquals(ConversationListingStatus.DELETED, viewModel.uiState.value.listingStatus)

    viewModel.attachPhoto(galleryPhoto)

    assertNull(viewModel.uiState.value.attachedPhoto)
  }

  @Test
  fun takePhoto_saved_attachesTheTakenFile() {
    val viewModel = inConversation()

    val cameraUri = viewModel.startTakingPhoto()
    viewModel.finishTakingPhoto(saved = true)

    val taken = photoStorage.taken.single()
    assertEquals(taken.cameraUri, cameraUri)
    assertEquals(taken.uri, viewModel.uiState.value.attachedPhoto)
    assertEquals(emptyList<Uri>(), photoStorage.deleted)
  }

  /** The state Android saves for this ViewModel, as restored into a new process. */
  private fun SavedStateHandle.restored() = SavedStateHandle(keys().associateWith { get<Any>(it) })

  @Test
  fun takePhoto_afterAndroidKilledTheApp_attachesItToTheNewViewModel() {
    val savedState = SavedStateHandle()
    givenConversation()
    viewModel(savedState = savedState).also { advance() }.startTakingPhoto()
    val taken = photoStorage.taken.single().uri

    // The camera result reaches the new process before the conversation has loaded again.
    val restarted = viewModel(savedState = savedState.restored())
    restarted.finishTakingPhoto(saved = true)
    advance()

    assertEquals(taken, restarted.uiState.value.attachedPhoto)
    assertTrue(restarted.uiState.value.canSend)
    assertEquals(emptyList<Uri>(), photoStorage.deleted)
  }

  @Test
  fun takePhoto_cancelledAfterAndroidKilledTheApp_deletesTheFile() {
    val savedState = SavedStateHandle()
    givenConversation()
    viewModel(savedState = savedState).also { advance() }.startTakingPhoto()
    val taken = photoStorage.taken.single().uri

    val restarted = viewModel(savedState = savedState.restored())
    restarted.finishTakingPhoto(saved = false)
    advance()

    assertNull(restarted.uiState.value.attachedPhoto)
    assertEquals(listOf(taken), photoStorage.deleted)
  }

  @Test
  fun takePhoto_cancelled_deletesTheFile_andAttachesNothing() {
    val viewModel = inConversation()

    viewModel.startTakingPhoto()
    viewModel.finishTakingPhoto(saved = false)

    assertNull(viewModel.uiState.value.attachedPhoto)
    assertEquals(listOf(photoStorage.taken.single().uri), photoStorage.deleted)
  }

  @Test
  fun startTakingPhoto_againBeforeTheCameraCloses_deletesTheFirstFile() {
    val viewModel = inConversation()

    viewModel.startTakingPhoto()
    viewModel.startTakingPhoto()
    viewModel.finishTakingPhoto(saved = true)

    val (first, second) = photoStorage.taken
    assertEquals(listOf(first.uri), photoStorage.deleted)
    assertEquals(second.uri, viewModel.uiState.value.attachedPhoto)
  }

  @Test
  fun startTakingPhoto_beforeTheConversationExists_returnsNullAndCreatesNoFile() {
    val viewModel = loadedViewModel()

    assertNull(viewModel.startTakingPhoto())
    assertEquals(emptyList<TakenPhoto>(), photoStorage.taken)
  }

  @Test
  fun startTakingPhoto_whenTheFileCannotBeCreated_returnsNull() {
    photoStorage.full = true
    val viewModel = inConversation()

    assertNull(viewModel.startTakingPhoto())
    viewModel.finishTakingPhoto(saved = true)

    assertNull(viewModel.uiState.value.attachedPhoto)
  }

  @Test
  fun finishTakingPhoto_withoutAPhotoBeingTaken_doesNothing() {
    val viewModel = inConversation()

    viewModel.finishTakingPhoto(saved = true)

    assertNull(viewModel.uiState.value.attachedPhoto)
    assertEquals(emptyList<Uri>(), photoStorage.deleted)
  }

  @Test
  fun finishTakingPhoto_onceAPhotoCanNoLongerBeAttached_deletesIt() {
    val viewModel = inConversation()
    viewModel.startTakingPhoto()

    chat.myConversations.value = Result.success(emptyList())
    advance()
    viewModel.finishTakingPhoto(saved = true)

    assertNull(viewModel.uiState.value.attachedPhoto)
    assertEquals(listOf(photoStorage.taken.single().uri), photoStorage.deleted)
  }

  @Test
  fun attachingAnotherPhoto_replacesATakenOne_andDeletesIt() {
    val viewModel = inConversation()
    val taken = viewModel.takePhoto()

    viewModel.attachPhoto(galleryPhoto)

    assertEquals(galleryPhoto, viewModel.uiState.value.attachedPhoto)
    assertEquals(listOf(taken), photoStorage.deleted)
  }

  @Test
  fun attachingAnotherPhoto_replacesAGalleryOne_withoutDeletingIt() {
    val viewModel = inConversation()
    viewModel.attachPhoto(galleryPhoto)

    viewModel.attachPhoto(otherGalleryPhoto)

    assertEquals(otherGalleryPhoto, viewModel.uiState.value.attachedPhoto)
    assertEquals(emptyList<Uri>(), photoStorage.deleted)
  }

  @Test
  fun attachingTheSamePhotoAgain_keepsIt() {
    val viewModel = inConversation()
    viewModel.attachPhoto(galleryPhoto)

    viewModel.attachPhoto(galleryPhoto)

    assertEquals(galleryPhoto, viewModel.uiState.value.attachedPhoto)
  }

  @Test
  fun removeAttachedPhoto_deletesATakenPhoto() {
    val viewModel = inConversation()
    val taken = viewModel.takePhoto()

    viewModel.removeAttachedPhoto()

    assertNull(viewModel.uiState.value.attachedPhoto)
    assertEquals(listOf(taken), photoStorage.deleted)
  }

  @Test
  fun removeAttachedPhoto_keepsAGalleryPhoto() {
    val viewModel = inConversation()
    viewModel.attachPhoto(galleryPhoto)

    viewModel.removeAttachedPhoto()

    assertNull(viewModel.uiState.value.attachedPhoto)
    assertFalse(viewModel.uiState.value.canSend)
    assertEquals(emptyList<Uri>(), photoStorage.deleted)
  }

  @Test
  fun canSend_withAPhoto_acceptsNoCaptionOrAValidOne_butNotATooLongOne() {
    val viewModel = inConversation()
    viewModel.attachPhoto(galleryPhoto)

    fun canSend(caption: String): Boolean {
      viewModel.onDraftChange(caption)
      return viewModel.uiState.value.canSend
    }

    assertTrue(canSend(""))
    assertTrue(canSend("   "))
    assertTrue(canSend("Here it is"))
    assertTrue(canSend("a".repeat(ChatRules.MAX_MESSAGE_LENGTH)))
    assertFalse(canSend("a".repeat(ChatRules.MAX_MESSAGE_LENGTH + 1)))
  }

  @Test
  fun closing_whileTheCameraIsOpen_deletesThePhotoBeingTaken() {
    val viewModel = inConversation()
    viewModel.startTakingPhoto()

    viewModel.close()

    assertEquals(listOf(photoStorage.taken.single().uri), photoStorage.deleted)
    assertEquals(emptyList<Pair<String, String>>(), chat.deletedPhotoMessages)
  }

  @Test
  fun closing_deletesTheAttachedTakenPhoto() {
    val viewModel = inConversation()
    val taken = viewModel.takePhoto()

    viewModel.close()

    assertEquals(listOf(taken), photoStorage.deleted)
    assertEquals(emptyList<Pair<String, String>>(), chat.deletedPhotoMessages)
  }

  @Test
  fun closing_keepsAnAttachedGalleryPhoto() {
    val viewModel = inConversation()
    viewModel.attachPhoto(galleryPhoto)

    viewModel.close()

    assertEquals(emptyList<Uri>(), photoStorage.deleted)
    assertEquals(emptyList<Pair<String, String>>(), chat.deletedPhotoMessages)
  }

  @Test
  fun sendPhoto_sendsTheConversationAFreshIdThePhotoAndTheTrimmedCaption() {
    val viewModel = inConversation()
    viewModel.attachPhoto(galleryPhoto)
    viewModel.onDraftChange("  Here it is  ")

    viewModel.send()
    advance()

    assertEquals(
        listOf(FakeChatRepository.SentPhoto(conversation, "m1", galleryPhoto, "Here it is")),
        chat.sentPhotos,
    )
    assertEquals(emptyList<Pair<Conversation, String>>(), chat.sentMessages)
  }

  @Test
  fun sendPhoto_withABlankCaption_sendsNoCaption() {
    val viewModel = inConversation()
    viewModel.attachPhoto(galleryPhoto)
    viewModel.onDraftChange("   ")

    viewModel.send()
    advance()

    assertNull(chat.sentPhotos.single().caption)
  }

  @Test
  fun sendPhoto_clearsTheAttachmentAndTheDraftAtOnce() {
    val viewModel = inConversation()
    viewModel.attachPhoto(galleryPhoto)
    viewModel.onDraftChange("Here it is")

    viewModel.send()

    val state = viewModel.uiState.value
    assertNull(state.attachedPhoto)
    assertEquals("", state.draft)
    assertFalse(state.canSend)
    assertEquals(
        listOf(PendingPhoto("m1", galleryPhoto, "Here it is", PendingPhotoStatus.UPLOADING)),
        state.pendingPhotos,
    )
  }

  @Test
  fun sendPhoto_staysUploadingUntilTheSendReturns_thenIsRemoved() {
    val viewModel = inConversation()
    chat.gate = CompletableDeferred()
    viewModel.attachPhoto(galleryPhoto)
    viewModel.send()
    advance()
    assertEquals(
        listOf(PendingPhotoStatus.UPLOADING),
        viewModel.uiState.value.pendingPhotos.map { it.status },
    )

    chat.gate!!.complete(Unit)
    advance()

    assertEquals(emptyList<PendingPhoto>(), viewModel.uiState.value.pendingPhotos)
  }

  @Test
  fun sendPhoto_hidesItsMessageUntilSent_soThePhotoShowsOnce() {
    val viewModel = inConversation()
    val sent = ChatMessage("m1", renter.uid, "", Instant.ofEpochSecond(300), imagePath = "chats/m1")
    chat.gate = CompletableDeferred()
    viewModel.attachPhoto(galleryPhoto)
    viewModel.send()
    advance()

    // The message reaches the conversation before its photo is uploaded.
    chat.messages.value = mapOf(conversation.id to listOf(sent))
    advance()
    assertEquals(listOf(sent), viewModel.uiState.value.messages)
    assertEquals(emptyList<ChatMessage>(), viewModel.uiState.value.shownMessages)

    chat.gate!!.complete(Unit)
    advance()
    assertEquals(listOf(sent), viewModel.uiState.value.shownMessages)
  }

  @Test
  fun sendPhoto_tappedTwice_sendsOnce() {
    val viewModel = inConversation()
    viewModel.attachPhoto(galleryPhoto)

    viewModel.send()
    viewModel.send()
    advance()

    assertEquals(1, chat.sentPhotos.size)
  }

  @Test
  fun sendPhoto_whileAnotherUploads_sendsBothWithTheirOwnIds() {
    val viewModel = inConversation()
    chat.gate = CompletableDeferred()
    viewModel.attachPhoto(galleryPhoto)
    viewModel.send()
    viewModel.attachPhoto(otherGalleryPhoto)
    viewModel.send()
    advance()

    assertEquals(listOf("m1", "m2"), chat.sentPhotos.map { it.messageId })
    assertEquals(
        listOf(galleryPhoto, otherGalleryPhoto),
        viewModel.uiState.value.pendingPhotos.map { it.photo },
    )
  }

  @Test
  fun sentTakenPhoto_isDeletedOnceSent() {
    val viewModel = inConversation()
    chat.gate = CompletableDeferred()
    val taken = viewModel.takePhoto()
    viewModel.send()
    advance()
    assertEquals(emptyList<Uri>(), photoStorage.deleted)

    chat.gate!!.complete(Unit)
    advance()

    assertEquals(listOf(taken), photoStorage.deleted)
  }

  @Test
  fun sentGalleryPhoto_isNotDeleted() {
    val viewModel = inConversation()
    viewModel.attachPhoto(galleryPhoto)

    viewModel.send()
    advance()

    assertEquals(emptyList<Uri>(), photoStorage.deleted)
  }

  @Test
  fun send_withoutAPhoto_stillSendsTheText() {
    val viewModel = inConversation()
    viewModel.onDraftChange("Hello")

    viewModel.send()
    advance()

    assertEquals(listOf(conversation to "Hello"), chat.sentMessages)
    assertEquals(emptyList<FakeChatRepository.SentPhoto>(), chat.sentPhotos)
    assertEquals(emptyList<PendingPhoto>(), viewModel.uiState.value.pendingPhotos)
  }

  @Test
  fun closing_whileAPhotoUploads_letsItFinish_thenDeletesItsPhoto() {
    val viewModel = inConversation()
    chat.gate = CompletableDeferred()
    val sending = viewModel.takePhoto()
    viewModel.send()
    advance()
    val attached = viewModel.takePhoto()

    viewModel.close()
    // The attached photo is deleted at once; the one uploading is still being read.
    assertEquals(listOf(attached), photoStorage.deleted)

    chat.gate!!.complete(Unit)
    advance()
    assertEquals(1, chat.sentPhotos.size)
    assertEquals(listOf(attached, sending), photoStorage.deleted)
    assertEquals(emptyList<Pair<String, String>>(), chat.deletedPhotoMessages)
  }

  @Test
  fun closing_whileAPhotoUploads_deletesItsPhotoAndItsMessageWhenItFails() {
    val viewModel = inConversation()
    chat.gate = CompletableDeferred()
    val sending = viewModel.takePhoto()
    viewModel.send()
    advance()

    viewModel.close()
    assertEquals(emptyList<Uri>(), photoStorage.deleted)
    assertEquals(emptyList<Pair<String, String>>(), chat.deletedPhotoMessages)

    chat.sendFailure = refused
    chat.gate!!.complete(Unit)
    advance()
    assertEquals(listOf(sending), photoStorage.deleted)
    // No one can retry it any more, so it must not stay pending for the other participant.
    assertEquals(listOf(conversation.id to "m1"), chat.deletedPhotoMessages)
  }

  @Test
  fun closing_whileAGalleryPhotoUploads_neverDeletesIt() {
    val viewModel = inConversation()
    chat.gate = CompletableDeferred()
    viewModel.attachPhoto(galleryPhoto)
    viewModel.send()
    advance()

    viewModel.close()
    chat.gate!!.complete(Unit)
    advance()

    assertEquals(1, chat.sentPhotos.size)
    assertEquals(emptyList<Uri>(), photoStorage.deleted)
    assertEquals(emptyList<Pair<String, String>>(), chat.deletedPhotoMessages)
  }

  private val refused = firestoreError(FirebaseFirestoreException.Code.PERMISSION_DENIED)

  /** Attaches the gallery photo and sends it, failing with [failure]; returns the ViewModel. */
  private fun failedPhotoSend(failure: Exception): ConversationViewModel {
    val viewModel = inConversation()
    chat.sendFailure = failure
    viewModel.attachPhoto(galleryPhoto)
    viewModel.send()
    advance()
    return viewModel
  }

  @Test
  fun sendPhoto_refused_failsWithPermissionDenied() {
    val viewModel = failedPhotoSend(refused)

    val pending = viewModel.uiState.value.pendingPhotos.single()
    assertEquals(PendingPhotoStatus.FAILED, pending.status)
    assertEquals(AppError.PERMISSION_DENIED, pending.error)
  }

  @Test
  fun sendPhoto_toADeletedListing_failsAndTheDeletionStopsAttachingPhotos() {
    val viewModel = inConversation()
    listings.allListings = emptyList()
    chat.sendFailure = firestoreError(FirebaseFirestoreException.Code.NOT_FOUND)
    viewModel.attachPhoto(galleryPhoto)

    viewModel.send()
    advance()

    val state = viewModel.uiState.value
    assertEquals(AppError.NOT_FOUND, state.pendingPhotos.single().error)
    assertEquals(ConversationListingStatus.DELETED, state.listingStatus)
    assertFalse(state.canAttachPhoto)
  }

  @Test
  fun retryPhoto_sendsAgainWithTheSameMessageId_andRemovesItOnceSent() {
    val viewModel = failedPhotoSend(refused)
    chat.sendFailure = null
    chat.gate = CompletableDeferred()

    viewModel.retryPhoto("m1")
    advance()
    val retried = viewModel.uiState.value.pendingPhotos.single()
    assertEquals(PendingPhotoStatus.UPLOADING, retried.status)
    assertNull(retried.error)

    chat.gate!!.complete(Unit)
    advance()
    assertEquals(listOf("m1", "m1"), chat.sentPhotos.map { it.messageId })
    assertEquals(emptyList<PendingPhoto>(), viewModel.uiState.value.pendingPhotos)
  }

  @Test
  fun retryPhoto_failingAgain_isFailedAgainWithTheNewError() {
    val viewModel = failedPhotoSend(refused)
    chat.sendFailure = missing

    viewModel.retryPhoto("m1")
    advance()

    val pending = viewModel.uiState.value.pendingPhotos.single()
    assertEquals(PendingPhotoStatus.FAILED, pending.status)
    assertEquals(AppError.NOT_FOUND, pending.error)
  }

  @Test
  fun retryPhoto_whileItUploads_doesNotSendItTwice() {
    val viewModel = inConversation()
    chat.gate = CompletableDeferred()
    viewModel.attachPhoto(galleryPhoto)
    viewModel.send()
    advance()

    viewModel.retryPhoto("m1")
    advance()

    assertEquals(1, chat.sentPhotos.size)
  }

  @Test
  fun retryPhoto_ofAnUnknownId_doesNothing() {
    val viewModel = failedPhotoSend(refused)

    viewModel.retryPhoto("m9")
    advance()

    assertEquals(1, chat.sentPhotos.size)
    assertEquals(PendingPhotoStatus.FAILED, viewModel.uiState.value.pendingPhotos.single().status)
  }

  @Test
  fun discardPhoto_removesAFailedTakenPhoto_andDeletesItsFile() {
    val viewModel = inConversation()
    chat.sendFailure = refused
    val taken = viewModel.takePhoto()
    viewModel.send()
    advance()

    viewModel.discardPhoto("m1")

    assertEquals(emptyList<PendingPhoto>(), viewModel.uiState.value.pendingPhotos)
    assertEquals(listOf(taken), photoStorage.deleted)
  }

  @Test
  fun discardPhoto_removesAFailedGalleryPhoto_withoutDeletingIt() {
    val viewModel = failedPhotoSend(refused)

    viewModel.discardPhoto("m1")

    assertEquals(emptyList<PendingPhoto>(), viewModel.uiState.value.pendingPhotos)
    assertEquals(emptyList<Uri>(), photoStorage.deleted)
  }

  @Test
  fun discardPhoto_deletesItsMessage_soTheOtherParticipantNoLongerSeesIt() {
    val viewModel = failedPhotoSend(refused)
    // The message was written before the upload failed.
    val written =
        ChatMessage(
            "m1",
            renter.uid,
            "",
            Instant.ofEpochSecond(300),
            imagePath = "conversations/${conversation.id}/m1.jpg",
            photoPending = true,
        )
    chat.messages.value = mapOf(conversation.id to listOf(hi, written))
    advance()

    viewModel.discardPhoto("m1")
    advance()

    assertEquals(listOf(conversation.id to "m1"), chat.deletedPhotoMessages)
    assertEquals(listOf(hi), viewModel.uiState.value.messages)
    assertEquals(listOf(hi), viewModel.uiState.value.shownMessages)
  }

  @Test
  fun discardPhoto_whileItUploads_isIgnored() {
    val viewModel = inConversation()
    chat.gate = CompletableDeferred()
    viewModel.attachPhoto(galleryPhoto)
    viewModel.send()
    advance()

    viewModel.discardPhoto("m1")

    assertEquals(
        listOf(PendingPhotoStatus.UPLOADING),
        viewModel.uiState.value.pendingPhotos.map { it.status },
    )
    assertEquals(emptyList<Pair<String, String>>(), chat.deletedPhotoMessages)
  }

  @Test
  fun closing_withAFailedTakenPhoto_deletesItAndItsMessage() {
    val viewModel = inConversation()
    chat.sendFailure = refused
    val taken = viewModel.takePhoto()
    viewModel.send()
    advance()

    viewModel.close()

    assertEquals(listOf(taken), photoStorage.deleted)
    assertEquals(listOf(conversation.id to "m1"), chat.deletedPhotoMessages)
  }

  @Test
  fun closing_withAFailedGalleryPhoto_deletesItsMessage_butNotThePhoto() {
    val viewModel = failedPhotoSend(refused)

    viewModel.close()

    assertEquals(emptyList<Uri>(), photoStorage.deleted)
    assertEquals(listOf(conversation.id to "m1"), chat.deletedPhotoMessages)
  }

  // Queued photos

  private val offline = AppException(AppError.NETWORK)

  /** My photo [messageId] of the drill conversation in the outbox, as [QueuedPhoto]. */
  private fun queuedPhoto(
      messageId: String,
      photo: Uri = galleryPhoto,
      caption: String? = null,
      conversationId: String = conversation.id,
      senderUid: String = renter.uid,
  ) = QueuedPhoto(messageId, conversationId, senderUid, photo, caption)

  /** Remi's message "m1" already written on the server, its photo not uploaded yet. */
  private val pendingPhotoMessage =
      ChatMessage(
          "m1",
          renter.uid,
          "",
          Instant.ofEpochSecond(300),
          imagePath = "chats/drill_renter/m1.jpg",
          photoPending = true,
      )

  @Test
  fun sendPhoto_offline_queuesItWithItsIdAndCaption_andItIsNoLongerPending() {
    val viewModel = inConversation()
    chat.sendFailure = offline
    viewModel.attachPhoto(galleryPhoto)
    viewModel.onDraftChange("  The bits ")
    viewModel.send()
    advance()

    val queued = listOf(queuedPhoto("m1", caption = "The bits"))
    assertEquals(queued, photoOutbox.queued.value)
    val state = viewModel.uiState.value
    assertEquals(emptyList<PendingPhoto>(), state.pendingPhotos)
    assertEquals(queued, state.queuedPhotos)
    assertNull(state.sendError)
    // A gallery photo is not the app's to delete.
    assertEquals(emptyList<Uri>(), photoStorage.deleted)
  }

  @Test
  fun sendPhoto_offline_deletesTheTakenFile_onceQueued() {
    val viewModel = inConversation()
    chat.sendFailure = offline
    val taken = viewModel.takePhoto()
    viewModel.send()
    advance()

    assertEquals(listOf("m1"), photoOutbox.queued.value.map { it.messageId })
    assertEquals(listOf(taken), photoStorage.deleted)
  }

  @Test
  fun sendPhoto_offline_movesFromPendingToQueuedInOneUpdate() {
    val viewModel = inConversation()
    val states = mutableListOf<ConversationUiState>()
    // Unconfined: records every state the ViewModel sets, not just the latest.
    val recorder = CoroutineScope(UnconfinedTestDispatcher(testDispatcher.scheduler))
    recorder.launch { viewModel.uiState.collect { states += it } }
    chat.sendFailure = offline
    viewModel.attachPhoto(galleryPhoto)
    viewModel.send()
    advance()
    recorder.cancel()

    val shown = states.map { state ->
      state.pendingPhotos.count { it.messageId == "m1" } +
          state.queuedPhotos.count { it.messageId == "m1" }
    }
    // Once it appears, it shows exactly once: never twice, and never not at all.
    assertEquals(listOf(1), shown.dropWhile { it == 0 }.distinct())
    assertEquals(1, states.last().queuedPhotos.size)
  }

  @Test
  fun closing_whileAPhotoUploads_queuesItWhenItFailsOffline_insteadOfAbandoningIt() {
    val viewModel = inConversation()
    chat.gate = CompletableDeferred()
    val sending = viewModel.takePhoto()
    viewModel.send()
    advance()

    viewModel.close()
    chat.sendFailure = offline
    chat.gate!!.complete(Unit)
    advance()

    assertEquals(listOf(queuedPhoto("m1", photo = sending)), photoOutbox.queued.value)
    assertEquals(emptyList<Pair<String, String>>(), chat.deletedPhotoMessages)
    assertEquals(listOf(sending), photoStorage.deleted)
  }

  @Test
  fun sendPhoto_offline_whenItCannotBeQueued_failsWithNetwork_andKeepsTheTakenFile() {
    val viewModel = inConversation()
    photoOutbox.failure = IOException("Disk full")
    chat.sendFailure = offline
    val taken = viewModel.takePhoto()
    viewModel.send()
    advance()

    assertEquals(
        listOf(PendingPhoto("m1", taken, null, PendingPhotoStatus.FAILED, AppError.NETWORK)),
        viewModel.uiState.value.pendingPhotos,
    )
    assertEquals(emptyList<QueuedPhoto>(), viewModel.uiState.value.queuedPhotos)
    // Retry still needs it.
    assertEquals(emptyList<Uri>(), photoStorage.deleted)
  }

  @Test
  fun closing_whileAPhotoUploads_abandonsItWhenItFailsOfflineAndCannotBeQueued() {
    val viewModel = inConversation()
    chat.gate = CompletableDeferred()
    val sending = viewModel.takePhoto()
    viewModel.send()
    advance()

    viewModel.close()
    photoOutbox.failure = IOException("Disk full")
    chat.sendFailure = offline
    chat.gate!!.complete(Unit)
    advance()

    assertEquals(emptyList<QueuedPhoto>(), photoOutbox.queued.value)
    assertEquals(listOf(conversation.id to "m1"), chat.deletedPhotoMessages)
    assertEquals(listOf(sending), photoStorage.deleted)
  }

  @Test
  fun sendPhoto_refused_isNotQueued() {
    val viewModel = failedPhotoSend(refused)

    assertEquals(emptyList<QueuedPhoto>(), photoOutbox.queued.value)
    assertEquals(
        listOf(PendingPhotoStatus.FAILED),
        viewModel.uiState.value.pendingPhotos.map { it.status },
    )
  }

  @Test
  fun queuedPhotos_holdOnlyMyPhotosOfThisConversation_andFollowTheOutbox() {
    photoOutbox.add(queuedPhoto("mine"))
    photoOutbox.add(queuedPhoto("otherChat", conversationId = "bike_renter"))
    photoOutbox.add(queuedPhoto("theirs", senderUid = lender.uid))
    val viewModel = inConversation()
    assertEquals(listOf(queuedPhoto("mine")), viewModel.uiState.value.queuedPhotos)

    photoOutbox.add(queuedPhoto("later", caption = "Again"))
    advance()
    assertEquals(
        listOf(queuedPhoto("mine"), queuedPhoto("later", caption = "Again")),
        viewModel.uiState.value.queuedPhotos,
    )

    photoOutbox.claim("mine")
    advance()
    assertTrue(viewModel.uiState.value.queuedPhotos.first().sending)
  }

  @Test
  fun queuedPhotos_seenByTheOtherParticipant_areNotTheirs() {
    photoOutbox.add(queuedPhoto("mine"))

    val viewModel = inConversation(myUid = lender.uid)

    assertEquals(emptyList<QueuedPhoto>(), viewModel.uiState.value.queuedPhotos)
  }

  @Test
  fun queuedPhoto_hidesItsMessage_untilSent_thenTheMessageShowsInstead() {
    photoOutbox.add(queuedPhoto("m1"))
    givenConversation(messages = arrayOf(hi, pendingPhotoMessage))
    val viewModel = loadedViewModel()
    assertEquals(listOf(hi, pendingPhotoMessage), viewModel.uiState.value.messages)
    assertEquals(listOf(hi), viewModel.uiState.value.shownMessages)

    // The sender sends it: the message is marked uploaded and the photo leaves the outbox.
    val sent = pendingPhotoMessage.copy(photoPending = false)
    chat.messages.value = mapOf(conversation.id to listOf(hi, sent))
    runBlockingRemove("m1")
    advance()

    assertEquals(emptyList<QueuedPhoto>(), viewModel.uiState.value.queuedPhotos)
    assertEquals(listOf(hi, sent), viewModel.uiState.value.shownMessages)
  }

  @Test
  fun removeQueuedPhoto_removesItAndDeletesItsMessage() {
    photoOutbox.add(queuedPhoto("m1"))
    givenConversation(messages = arrayOf(hi, pendingPhotoMessage))
    val viewModel = loadedViewModel()

    viewModel.removeQueuedPhoto("m1")
    advance()

    assertEquals(emptyList<QueuedPhoto>(), photoOutbox.queued.value)
    assertEquals(emptyList<QueuedPhoto>(), viewModel.uiState.value.queuedPhotos)
    assertEquals(listOf(conversation.id to "m1"), chat.deletedPhotoMessages)
    assertEquals(listOf(hi), viewModel.uiState.value.shownMessages)
  }

  @Test
  fun removeQueuedPhoto_whileTheSenderSendsIt_isIgnored() {
    photoOutbox.add(queuedPhoto("m1"))
    val viewModel = inConversation()
    photoOutbox.claim("m1")
    advance()

    viewModel.removeQueuedPhoto("m1")
    advance()

    assertEquals(listOf("m1"), photoOutbox.queued.value.map { it.messageId })
    assertEquals(emptyList<Pair<String, String>>(), chat.deletedPhotoMessages)
  }

  @Test
  fun removeQueuedPhoto_ofAnotherConversationsPhoto_isIgnored() {
    photoOutbox.add(queuedPhoto("m1", conversationId = "bike_renter"))
    val viewModel = inConversation()

    viewModel.removeQueuedPhoto("m1")
    advance()

    assertEquals(listOf("m1"), photoOutbox.queued.value.map { it.messageId })
    assertEquals(emptyList<Pair<String, String>>(), chat.deletedPhotoMessages)
  }

  /** [queuedPhoto], refused by the server with PERMISSION_DENIED. */
  private fun refusedPhoto(
      messageId: String,
      conversationId: String = conversation.id,
      senderUid: String = renter.uid,
  ) =
      queuedPhoto(messageId, conversationId = conversationId, senderUid = senderUid)
          .copy(error = AppError.PERMISSION_DENIED)

  @Test
  fun retryQueuedPhoto_onMyRefusedPhoto_clearsIt_andItShowsWaitingAgain() {
    photoOutbox.add(refusedPhoto("m1"))
    val viewModel = inConversation()

    viewModel.retryQueuedPhoto("m1")
    advance()

    assertEquals(listOf(queuedPhoto("m1")), photoOutbox.queued.value)
    assertEquals(listOf(queuedPhoto("m1")), viewModel.uiState.value.queuedPhotos)
  }

  @Test
  fun retryQueuedPhoto_thenClosingTheScreen_stillClearsIt() {
    photoOutbox.add(refusedPhoto("m1"))
    val viewModel = inConversation()

    viewModel.retryQueuedPhoto("m1")
    viewModel.close()
    advance()

    assertEquals(listOf(queuedPhoto("m1")), photoOutbox.queued.value)
  }

  @Test
  fun retryQueuedPhoto_onAPhotoNotRefused_changesNothing() {
    photoOutbox.add(queuedPhoto("m1"))
    val viewModel = inConversation()

    viewModel.retryQueuedPhoto("m1")
    advance()

    assertEquals(listOf(queuedPhoto("m1")), photoOutbox.queued.value)
    assertEquals(listOf(queuedPhoto("m1")), viewModel.uiState.value.queuedPhotos)
  }

  @Test
  fun retryQueuedPhoto_ofAnotherConversationsPhoto_isIgnored() {
    photoOutbox.add(refusedPhoto("m1", conversationId = "bike_renter"))
    val viewModel = inConversation()

    viewModel.retryQueuedPhoto("m1")
    advance()

    assertEquals(AppError.PERMISSION_DENIED, photoOutbox.queued.value.single().error)
  }

  @Test
  fun retryQueuedPhoto_ofTheOtherParticipantsPhoto_isIgnored() {
    photoOutbox.add(refusedPhoto("m1"))
    val viewModel = inConversation(myUid = lender.uid)

    viewModel.retryQueuedPhoto("m1")
    advance()

    assertEquals(AppError.PERMISSION_DENIED, photoOutbox.queued.value.single().error)
  }

  @Test
  fun retryQueuedPhoto_ofAnUnknownPhoto_changesNothing() {
    photoOutbox.add(refusedPhoto("m1"))
    val viewModel = inConversation()

    viewModel.retryQueuedPhoto("unknown")
    advance()

    assertEquals(listOf(refusedPhoto("m1")), photoOutbox.queued.value)
    assertEquals(listOf(refusedPhoto("m1")), viewModel.uiState.value.queuedPhotos)
  }

  @Test
  fun retryQueuedPhoto_tappedTwice_clearsItOnce() {
    photoOutbox.add(refusedPhoto("m1"))
    val viewModel = inConversation()
    val outboxStates = mutableListOf<List<QueuedPhoto>>()
    // Unconfined: records every list the outbox holds, not just the latest.
    val recorder = CoroutineScope(UnconfinedTestDispatcher(testDispatcher.scheduler))
    recorder.launch { photoOutbox.queued.collect { outboxStates += it } }

    viewModel.retryQueuedPhoto("m1")
    viewModel.retryQueuedPhoto("m1")
    advance()
    recorder.cancel()

    assertEquals(listOf(listOf(refusedPhoto("m1")), listOf(queuedPhoto("m1"))), outboxStates)
  }

  @Test
  fun retryQueuedPhoto_whileTheSenderSendsIt_keepsTheFailureUntilItIsDone() {
    photoOutbox.add(refusedPhoto("m1"))
    val viewModel = inConversation()
    photoOutbox.claim("m1")
    advance()

    viewModel.retryQueuedPhoto("m1")
    advance()

    assertEquals(AppError.PERMISSION_DENIED, photoOutbox.queued.value.single().error)
  }

  @Test
  fun queuedPhoto_isNeverSentByTheConversation_evenAsTheOutboxChanges() {
    photoOutbox.add(queuedPhoto("m9"))
    val viewModel = inConversation()

    photoOutbox.add(queuedPhoto("m10"))
    photoOutbox.release("m9")
    advance()

    // Only the app-wide sender sends them, so the same id is never sent twice at once.
    assertEquals(emptyList<FakeChatRepository.SentPhoto>(), chat.sentPhotos)
    assertEquals(2, viewModel.uiState.value.queuedPhotos.size)
  }

  /** Removes [messageId] from the outbox, as the sender does once it is sent. */
  private fun runBlockingRemove(messageId: String) {
    assertTrue(runBlocking { photoOutbox.remove(messageId) })
  }

  private val photoPath = "chats/drill_renter/m1.jpg"
  private val photoBytes = byteArrayOf(1, 2, 3)
  private val missing = AppException(AppError.NOT_FOUND)

  /** Remi's photo message "m1", the id the fake gives the next photo sent. */
  private val photoMessage =
      ChatMessage("m1", renter.uid, "", Instant.ofEpochSecond(300), imagePath = photoPath)

  /** Runs what is due now without moving the virtual clock. */
  private fun runCurrent() = testDispatcher.scheduler.runCurrent()

  /** The photo is in Storage now. */
  private fun uploaded() {
    chat.photoLoadFailure = null
    chat.photos[photoPath] = photoBytes
  }

  @Test
  fun loadPhoto_putsTheBytesInMessagePhotos() {
    uploaded()
    val viewModel = inConversation()

    viewModel.loadPhoto(photoPath)
    advance()

    assertArrayEquals(photoBytes, viewModel.uiState.value.messagePhotos[photoPath])
    assertEquals(emptyMap<String, AppError>(), viewModel.uiState.value.photoLoadErrors)
  }

  @Test
  fun loadPhoto_twiceWhileDownloading_downloadsOnce() {
    uploaded()
    val viewModel = inConversation()

    viewModel.loadPhoto(photoPath)
    viewModel.loadPhoto(photoPath)
    advance()

    assertEquals(listOf(photoPath), downloads.loads)
  }

  @Test
  fun loadPhoto_onceDownloaded_doesNotDownloadAgain() {
    uploaded()
    val viewModel = inConversation()
    viewModel.loadPhoto(photoPath)
    advance()

    viewModel.loadPhoto(photoPath)
    advance()

    assertEquals(listOf(photoPath), downloads.loads)
  }

  @Test
  fun loadPhoto_failing_recordsTheErrorAtOnce_withoutWaiting() {
    chat.photoLoadFailure = firestoreError(FirebaseFirestoreException.Code.UNAVAILABLE)
    val viewModel = inConversation()

    viewModel.loadPhoto(photoPath)
    runCurrent()

    assertEquals(mapOf(photoPath to AppError.NETWORK), viewModel.uiState.value.photoLoadErrors)
    assertEquals(1, downloads.loads.size)
  }

  @Test
  fun loadPhoto_afterAFailure_clearsTheErrorAndDownloadsAgain() {
    chat.photoLoadFailure = firestoreError(FirebaseFirestoreException.Code.UNAVAILABLE)
    val viewModel = inConversation()
    viewModel.loadPhoto(photoPath)
    advance()
    uploaded()

    viewModel.loadPhoto(photoPath)
    assertEquals(emptyMap<String, AppError>(), viewModel.uiState.value.photoLoadErrors)
    advance()

    assertArrayEquals(photoBytes, viewModel.uiState.value.messagePhotos[photoPath])
  }

  @Test
  fun loadPhoto_notFound_recordsTheErrorAtOnce() {
    // Not pending, so it was uploaded: a missing photo will not arrive later.
    chat.photoLoadFailure = missing
    val viewModel = inConversation()

    viewModel.loadPhoto(photoPath)
    runCurrent()

    assertEquals(mapOf(photoPath to AppError.NOT_FOUND), viewModel.uiState.value.photoLoadErrors)
    assertEquals(1, downloads.loads.size)
  }

  @Test
  fun loadPhoto_whileThePhotoIsPending_downloadsNothing() {
    givenConversation(messages = arrayOf(photoMessage.copy(photoPending = true)))
    uploaded()
    val viewModel = loadedViewModel()

    viewModel.loadPhoto(photoPath)
    advance()

    assertEquals(emptyList<String>(), downloads.loads)
    assertEquals(emptyMap<String, ByteArray>(), viewModel.uiState.value.messagePhotos)
    assertEquals(emptyMap<String, AppError>(), viewModel.uiState.value.photoLoadErrors)
  }

  @Test
  fun loadPhoto_onceThePhotoIsMarkedUploaded_downloadsIt() {
    givenConversation(messages = arrayOf(photoMessage.copy(photoPending = true)))
    uploaded()
    val viewModel = loadedViewModel()
    viewModel.loadPhoto(photoPath)
    advance()

    chat.messages.value = mapOf(conversation.id to listOf(photoMessage))
    advance()
    viewModel.loadPhoto(photoPath)
    advance()

    assertEquals(listOf(photoPath), downloads.loads)
    assertArrayEquals(photoBytes, viewModel.uiState.value.messagePhotos[photoPath])
  }

  /** Delegates to [FakeChatRepository] and records each photo download, by path, in [loads]. */
  private class CountingDownloads(private val fake: FakeChatRepository) : ChatRepository by fake {
    val loads = mutableListOf<String>()

    override suspend fun loadMessagePhoto(imagePath: String): ByteArray {
      loads += imagePath
      return fake.loadMessagePhoto(imagePath)
    }
  }

  /**
   * Creates photos like the camera folder: "taken_0", "taken_1", … in [taken], or none while
   * [full]. Records the photos deleted.
   */
  private class FakePhotoStorage : PhotoStorage {
    var full = false
    val taken = mutableListOf<TakenPhoto>()
    val deleted = mutableListOf<Uri>()

    override fun newPhoto(): TakenPhoto? {
      if (full) return null
      val index = taken.size
      return TakenPhoto(
              uri = Uri.parse("file:///chat/taken_$index.jpg"),
              cameraUri = Uri.parse("content://camera/taken_$index.jpg"),
          )
          .also(taken::add)
    }

    override fun delete(photo: Uri) {
      deleted += photo
    }

    override fun deleteAllExcept(keep: List<Uri>) = Unit
  }
}
