// Co-authored-by: Claude Code (Claude Opus 5.5)
// Co-authored-by: Claude Code (Claude Sonnet 5.5)
// Co-authored-by: Copilot GPT-5.6 Terra
// Co-authored-by: Claude Code (Claude Fable 5.2)
// Co-authored-by: Copilot (Auto)
// Co-authored-by: Copilot (GPT-6.1 Terra)
package com.android.polybazaar.ui.navigation

import android.content.Context
import android.net.Uri
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.navigation.NavHostController
import androidx.navigation.compose.rememberNavController
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.android.polybazaar.R
import com.android.polybazaar.auth.ui.CreateAccountScreenTags
import com.android.polybazaar.auth.ui.SignInScreenTags
import com.android.polybazaar.auth.ui.VerifyEmailScreenTags
import com.android.polybazaar.auth.viewmodel.AuthViewModel
import com.android.polybazaar.booking.model.Booking
import com.android.polybazaar.booking.model.BookingStatus
import com.android.polybazaar.booking.model.EscrowConfig
import com.android.polybazaar.booking.model.EscrowPayment
import com.android.polybazaar.booking.model.EscrowState
import com.android.polybazaar.booking.model.FakeBookingRepository
import com.android.polybazaar.booking.model.ObservedBookings
import com.android.polybazaar.booking.model.PaymentMethod
import com.android.polybazaar.booking.model.formatRuns
import com.android.polybazaar.booking.model.groupIntoRuns
import com.android.polybazaar.booking.ui.AvailabilityCalendarSheetTags
import com.android.polybazaar.booking.ui.AvailabilityCalendarTags
import com.android.polybazaar.booking.ui.BookingListScreenTags
import com.android.polybazaar.booking.ui.BookingRequestScreenTags
import com.android.polybazaar.booking.ui.EscrowPayCardTags
import com.android.polybazaar.booking.ui.EscrowSettleCardTags
import com.android.polybazaar.booking.ui.ReceivedRequestsScreenTags
import com.android.polybazaar.booking.viewmodel.EscrowAnswer
import com.android.polybazaar.browse.ui.BrowseScreenTags
import com.android.polybazaar.browse.ui.chooseBrowseCategory
import com.android.polybazaar.chat.model.Conversation
import com.android.polybazaar.chat.model.FakeChatRepository
import com.android.polybazaar.chat.model.FakePhotoOutbox
import com.android.polybazaar.chat.model.conversationId
import com.android.polybazaar.chat.ui.ConversationScreenTags
import com.android.polybazaar.chat.ui.InboxScreenTags
import com.android.polybazaar.connectivity.model.FakeConnectivityRepository
import com.android.polybazaar.listing.model.FakeListingRepository
import com.android.polybazaar.listing.model.FakePendingListingQueue
import com.android.polybazaar.listing.model.FilePhotoStorage
import com.android.polybazaar.listing.model.ItemListing
import com.android.polybazaar.listing.model.ListingCategory
import com.android.polybazaar.listing.model.ServiceListing
import com.android.polybazaar.listing.model.withPaused
import com.android.polybazaar.listing.ui.CreateListingScreenTags
import com.android.polybazaar.listing.ui.ListingDetailScreenTags
import com.android.polybazaar.map.model.FakeLocationRepository
import com.android.polybazaar.map.model.FakePlaceNameRepository
import com.android.polybazaar.notification.model.FakeNotificationPermissionStore
import com.android.polybazaar.profile.model.FakePendingProfileEditStore
import com.android.polybazaar.profile.model.FakeProfilePhotoCache
import com.android.polybazaar.profile.ui.EditProfileScreenTags
import com.android.polybazaar.profile.ui.ProfileScreenTags
import com.android.polybazaar.profile.ui.photoPicker
import com.android.polybazaar.review.model.FakeReviewRepository
import com.android.polybazaar.review.model.FakeTrustSummaryRepository
import com.android.polybazaar.review.model.ReviewRules
import com.android.polybazaar.review.ui.WriteReviewScreenTags
import com.android.polybazaar.safety.model.FakeSafetyRepository
import com.android.polybazaar.settings.ui.SettingsScreenTags
import com.android.polybazaar.testing.InMemoryBackend
import com.android.polybazaar.toolbox.model.FakeToolboxSyncLog
import com.android.polybazaar.toolbox.ui.ToolboxCardTags
import com.android.polybazaar.wallet.model.EscrowCalls
import com.android.polybazaar.wallet.model.FakeWalletConnection
import com.android.polybazaar.wallet.model.ReceiptStatus
import com.android.polybazaar.wallet.model.WalletRepository
import com.android.polybazaar.wallet.ui.WalletScreenTags
import com.android.polybazaar.wallet.ui.WalletServices
import java.io.File
import java.time.Instant
import java.time.LocalDate
import kotlinx.coroutines.flow.update
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * End-to-end tests of what a user can do in the app today: create an account, verify the email,
 * edit the profile, publish a listing, find another user's listing on Browse by search and
 * category, message its lender and read the reply, request, accept or decline a booking and confirm
 * a handover, sign out and sign back in. The real navigation graph, screens and [AuthViewModel] run
 * together; only the data layer is replaced, by [InMemoryBackend] and fake repositories such as
 * [FakeListingRepository] and [FakeChatRepository], so state written by one screen is read back by
 * the others as it would be from Firebase. Booking state is the exception: [FakeBookingRepository]
 * does not persist requests or handover changes, so the tests copy and emit it between screens.
 */
@RunWith(AndroidJUnit4::class)
class EndToEndFlowTest {

  @get:Rule val composeTestRule = createComposeRule()

  private val backend = InMemoryBackend()

  // Signed-in users land on Browse, which starts empty. Published listings belong to the "ada"
  // account ([InMemoryBackend.register] gives it the uid "uid-ada"), so its own Browse hides them.
  private val listingRepository = FakeListingRepository(ownerUid = "uid-ada")
  private val photoStorage =
      FilePhotoStorage(
          ApplicationProvider.getApplicationContext(),
          FilePhotoStorage.CREATE_FORM,
      )
  private val editPhotoStorage =
      FilePhotoStorage(ApplicationProvider.getApplicationContext(), FilePhotoStorage.EDIT_FORM)
  private val cacheDir = ApplicationProvider.getApplicationContext<Context>().cacheDir
  private val bookingRepository = FakeBookingRepository()
  private val reviewRepository = FakeReviewRepository()
  // Follows the backend's session: each user who signs in sees their own conversations and sends as
  // themselves.
  private val chatRepository = FakeChatRepository(currentUid = { backend.signedInUid })
  private lateinit var authViewModel: AuthViewModel
  private lateinit var navController: NavHostController
  private val walletConnection = FakeWalletConnection()

  /**
   * AppKit can't run here: the connection is a fake and the wallet list an empty stand-in. Saving
   * writes the profile, as FirebaseWalletRepository writes `users/{uid}.walletAddress`.
   */
  private val wallet =
      WalletServices(
          repository =
              object : WalletRepository {
                override suspend fun saveWalletAddress(uid: String, address: String?) =
                    Result.success(saveWallet(uid, address))

                override suspend fun savedWalletAddress(uid: String) =
                    Result.success(backend.profiles.value[uid]?.walletAddress)
              },
          connection = walletConnection,
          start = {},
          connectSheet = { Box(modifier = Modifier.testTag(WALLET_SHEET)) },
          // Stands in for the escrow on Arc: what it holds follows the transactions the wallet sent
          // (approve, deposit, then release), so each read sees what the last one did.
          escrowSync = { _, hash -> Result.success(escrowAfter(walletConnection.sent.size, hash)) },
          // Every transaction is mined at once, without reaching Arc's RPC.
          receipts = { Result.success(ReceiptStatus.SUCCEEDED) },
      )

  /** The escrow after [sent] transactions: nothing before the deposit, released after a third. */
  private fun escrowAfter(sent: Int, hash: String?): EscrowPayment? =
      when {
        sent < 2 -> null
        sent == 2 -> EscrowPayment(EscrowState.FUNDED, PRICE, hash)
        else -> EscrowPayment(EscrowState.RELEASED, PRICE, hash)
      }

  /** Saves [address] as [uid]'s wallet, as connecting it from Settings does; null removes it. */
  private fun saveWallet(uid: String, address: String?) {
    backend.profiles.update { users ->
      users + (uid to users.getValue(uid).copy(walletAddress = address))
    }
  }

  private fun launchApp() {
    authViewModel = AuthViewModel(backend)
    composeTestRule.setContent {
      navController = rememberNavController()
      // Stands in for the system photo picker, for the photo every listing needs. A file that does
      // not exist, so its thumbnail load fails cleanly.
      CompositionLocalProvider(
          LocalActivityResultRegistryOwner provides
              photoPicker(Uri.fromFile(File(cacheDir, "drill.png")))
      ) {
        AppNavHost(
            authViewModel = authViewModel,
            authRepository = backend,
            profileRepository = backend,
            listingRepository = listingRepository,
            photoStorage = photoStorage,
            editPhotoStorage = editPhotoStorage,
            chatRepository = chatRepository,
            bookingRepository = bookingRepository,
            reviewRepository = reviewRepository,
            trustSummaryRepository = FakeTrustSummaryRepository(),
            locationRepository = FakeLocationRepository(),
            placeNameRepository = FakePlaceNameRepository(),
            listingsMap = { _, _ -> },
            connectivityRepository = FakeConnectivityRepository(),
            photoOutbox = FakePhotoOutbox(),
            pendingListingQueue = FakePendingListingQueue(),
            profilePhotoCache = FakeProfilePhotoCache(),
            pendingProfileEdits = FakePendingProfileEditStore(),
            toolboxSyncLog = FakeToolboxSyncLog(),
            safetyRepository = FakeSafetyRepository(),
            notificationPermissionStore = FakeNotificationPermissionStore(asked = true),
            navController = navController,
            wallet = wallet,
        )
      }
    }
  }

  private fun createAccount(username: String, email: String, password: String) {
    composeTestRule.onNodeWithTag(SignInScreenTags.CREATE_ACCOUNT_LINK).performClick()
    composeTestRule.onNodeWithTag(CreateAccountScreenTags.USERNAME_FIELD).performTextInput(username)
    composeTestRule.onNodeWithTag(CreateAccountScreenTags.EMAIL_FIELD).performTextInput(email)
    composeTestRule.onNodeWithTag(CreateAccountScreenTags.PASSWORD_FIELD).performTextInput(password)
    composeTestRule
        .onNodeWithTag(CreateAccountScreenTags.CONFIRM_PASSWORD_FIELD)
        .performTextInput(password)
    composeTestRule.onNodeWithTag(CreateAccountScreenTags.CREATE_BUTTON).performClick()
  }

  private fun signIn(email: String, password: String) {
    composeTestRule.onNodeWithTag(SignInScreenTags.EMAIL_FIELD).performTextInput(email)
    composeTestRule.onNodeWithTag(SignInScreenTags.PASSWORD_FIELD).performTextInput(password)
    composeTestRule.onNodeWithTag(SignInScreenTags.SIGN_IN_BUTTON).performClick()
  }

  private fun publishDrillSet() {
    composeTestRule.onNodeWithTag(BottomBarTags.CREATE_LISTING_TAB).performClick()
    composeTestRule.onNodeWithTag(CreateListingScreenTags.TITLE_FIELD).performTextInput(DRILL)
    composeTestRule
        .onNodeWithTag(CreateListingScreenTags.DESCRIPTION_FIELD)
        .performTextInput("Comes with bits")
    composeTestRule.onNodeWithTag(CreateListingScreenTags.PRICE_FIELD).performTextInput("8")
    composeTestRule.onNodeWithTag(CreateListingScreenTags.CATEGORY_FIELD).performClick()
    composeTestRule
        .onNodeWithTag(CreateListingScreenTags.categoryOption(ListingCategory.ITEM_TOOLS))
        .performClick()
    composeTestRule
        .onNodeWithTag(CreateListingScreenTags.PHOTO_PICKER)
        .performScrollTo()
        .performClick()
    composeTestRule
        .onNodeWithTag(CreateListingScreenTags.CREATE_BUTTON)
        .performScrollTo()
        .performClick()
  }

  private fun publishDrillSet(availableDay: LocalDate) {
    composeTestRule.onNodeWithTag(BottomBarTags.CREATE_LISTING_TAB).performClick()
    composeTestRule.onNodeWithTag(CreateListingScreenTags.TITLE_FIELD).performTextInput(DRILL)
    composeTestRule
        .onNodeWithTag(CreateListingScreenTags.DESCRIPTION_FIELD)
        .performTextInput("Comes with bits")
    composeTestRule.onNodeWithTag(CreateListingScreenTags.PRICE_FIELD).performTextInput("8")
    composeTestRule.onNodeWithTag(CreateListingScreenTags.CATEGORY_FIELD).performClick()
    composeTestRule
        .onNodeWithTag(CreateListingScreenTags.categoryOption(ListingCategory.ITEM_TOOLS))
        .performClick()
    composeTestRule
        .onNodeWithTag(CreateListingScreenTags.AVAILABILITY_FIELD)
        .performScrollTo()
        .performClick()
    composeTestRule.onNodeWithTag(AvailabilityCalendarTags.day(availableDay)).performClick()
    composeTestRule.onNodeWithTag(AvailabilityCalendarSheetTags.DONE_BUTTON).performClick()
    composeTestRule
        .onNodeWithTag(CreateListingScreenTags.PHOTO_PICKER)
        .performScrollTo()
        .performClick()
    composeTestRule
        .onNodeWithTag(CreateListingScreenTags.CREATE_BUTTON)
        .performScrollTo()
        .performClick()
  }

  private fun pushBookings(booking: Booking) {
    bookingRepository.listingBookings = listOf(booking)
    bookingRepository.renterBookings = listOf(booking)
    bookingRepository.bookingUpdates.tryEmit(ObservedBookings(listOf(booking)))
  }

  private fun signOutFromSettings() {
    composeTestRule.onNodeWithTag(BottomBarTags.PROFILE_TAB).performClick()
    composeTestRule.onNodeWithTag(ProfileScreenTags.SETTINGS_BUTTON).performClick()
    composeTestRule.onNodeWithTag(SettingsScreenTags.SIGN_OUT_BUTTON).performClick()
    composeTestRule.onNodeWithTag(SettingsScreenTags.SIGN_OUT_CONFIRM).performClick()
    composeTestRule.onNodeWithTag(SignInScreenTags.SCREEN).assertIsDisplayed()
  }

  /** Asserts that Browse shows a card for exactly [shown] among the two test listings. */
  private fun assertBrowseShows(vararg shown: String) {
    composeTestRule.onAllNodesWithTag(BrowseScreenTags.LISTING_CARD).assertCountEquals(shown.size)
    listOf(DRILL, TEXTBOOK).forEach { title ->
      if (title in shown) composeTestRule.onNodeWithText(title).assertExists()
      else composeTestRule.onNodeWithText(title).assertDoesNotExist()
    }
  }

  /** Opens the only listing Browse shows, taps "Message" on its detail and waits for the chat. */
  private fun messageTheLender() {
    composeTestRule.onNodeWithTag(BrowseScreenTags.LISTING_CARD).performClick()
    composeTestRule
        .onNodeWithTag(ListingDetailScreenTags.MESSAGE_BUTTON)
        .performScrollTo()
        .performClick()
    composeTestRule.onNodeWithTag(ConversationScreenTags.SCREEN).assertIsDisplayed()
  }

  private fun sendMessage(text: String) {
    composeTestRule.onNodeWithTag(ConversationScreenTags.MESSAGE_FIELD).performTextInput(text)
    composeTestRule.onNodeWithTag(ConversationScreenTags.SEND_BUTTON).performClick()
  }

  /** The bubble showing [text] in the open conversation, whoever sent it. */
  private fun message(text: String): SemanticsNodeInteraction =
      composeTestRule.onNode(
          hasText(text) and hasAnyAncestor(hasTestTag(ConversationScreenTags.MESSAGE_LIST)),
          useUnmergedTree = true,
      )

  /** The bubble showing [text] as sent by the signed-in user. */
  private fun myMessage(text: String): SemanticsNodeInteraction =
      composeTestRule.onNode(
          hasText(text) and
              hasAnyAncestor(hasTestTagStartingWith(ConversationScreenTags.myMessage(""))),
          useUnmergedTree = true,
      )

  /** The bubble showing [text] as sent by the other participant. */
  private fun theirMessage(text: String): SemanticsNodeInteraction =
      composeTestRule.onNode(
          hasText(text) and
              hasAnyAncestor(hasTestTagStartingWith(ConversationScreenTags.theirMessage(""))),
          useUnmergedTree = true,
      )

  /** Tags that hold an id, such as a bubble's message id, which the test does not pick. */
  private fun hasTestTagStartingWith(prefix: String) =
      SemanticsMatcher("has a test tag starting with $prefix") {
        it.config.getOrNull(SemanticsProperties.TestTag)?.startsWith(prefix) == true
      }

  /** Checks the open conversation is with [username], whose name the header shows. */
  private fun assertConversationWith(username: String) {
    composeTestRule.onNodeWithTag(ConversationScreenTags.SCREEN).assertIsDisplayed()
    composeTestRule
        .onNodeWithTag(ConversationScreenTags.OTHER_USERNAME, useUnmergedTree = true)
        .assertTextEquals(username)
  }

  private fun openConversationsTab() {
    composeTestRule.onNodeWithTag(BottomBarTags.CONVERSATIONS_TAB).performClick()
    composeTestRule.onNodeWithTag(InboxScreenTags.LIST).assertIsDisplayed()
  }

  /**
   * Checks the inbox lists only the conversation [conversationId], with [preview] as its last
   * message, marked unread when [unread].
   */
  private fun assertInboxShowsOnly(conversationId: String, preview: String, unread: Boolean) {
    composeTestRule.onAllNodes(hasTestTagStartingWith(InboxScreenTags.row(""))).assertCountEquals(1)
    composeTestRule
        .onNodeWithTag(InboxScreenTags.preview(conversationId), useUnmergedTree = true)
        .assertTextEquals(preview)
    val dot =
        composeTestRule.onNode(
            hasTestTag(InboxScreenTags.UNREAD_DOT) and
                hasAnyAncestor(hasTestTag(InboxScreenTags.row(conversationId))),
            useUnmergedTree = true,
        )
    if (unread) dot.assertExists() else dot.assertDoesNotExist()
  }

  private fun openProfileFromBrowse() {
    composeTestRule.onNodeWithTag(BrowseScreenTags.SCREEN).assertIsDisplayed()
    composeTestRule.onNodeWithTag(BottomBarTags.PROFILE_TAB).performClick()
    composeTestRule.onNodeWithTag(ProfileScreenTags.SCREEN).assertIsDisplayed()
  }

  @Test
  fun newUser_createsAccountVerifiesEmailEditsProfileSignsOutAndSignsBackIn() {
    launchApp()
    composeTestRule.onNodeWithTag(SignInScreenTags.SCREEN).assertIsDisplayed()

    createAccount("ada_lovelace", "ada@epfl.ch", "secret123")

    composeTestRule.onNodeWithTag(VerifyEmailScreenTags.SCREEN).assertIsDisplayed()
    backend.openVerificationLink("ada@epfl.ch")
    composeTestRule.onNodeWithTag(VerifyEmailScreenTags.CHECK_BUTTON).performClick()

    openProfileFromBrowse()
    composeTestRule.onNodeWithTag(ProfileScreenTags.NAME).assertTextEquals("ada_lovelace")

    composeTestRule.onNodeWithTag(ProfileScreenTags.EDIT_PROFILE_BUTTON).performClick()
    composeTestRule.onNodeWithTag(EditProfileScreenTags.BIO_FIELD).performTextInput("Mathematician")
    composeTestRule.onNodeWithTag(EditProfileScreenTags.SAVE_BUTTON).performClick()

    composeTestRule.onNodeWithTag(ProfileScreenTags.SCREEN).assertIsDisplayed()
    composeTestRule.onNodeWithTag(ProfileScreenTags.BIO).assertTextEquals("Mathematician")

    composeTestRule.runOnIdle { authViewModel.signOut() }
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag(SignInScreenTags.SCREEN).assertIsDisplayed()

    signIn("ada@epfl.ch", "secret123")

    openProfileFromBrowse()
    composeTestRule.onNodeWithTag(ProfileScreenTags.NAME).assertTextEquals("ada_lovelace")
    composeTestRule.onNodeWithTag(ProfileScreenTags.BIO).assertTextEquals("Mathematician")
  }

  @Test
  fun takenUsername_keepsUserOnCreateAccountWithError() {
    backend.register(email = "grace@epfl.ch", password = "secret123", username = "ada_lovelace")
    launchApp()

    createAccount("ada_lovelace", "ada@epfl.ch", "secret123")

    composeTestRule.onNodeWithTag(CreateAccountScreenTags.SCREEN).assertIsDisplayed()
    composeTestRule
        .onNodeWithTag(CreateAccountScreenTags.ERROR_MESSAGE)
        .assertTextEquals(
            ApplicationProvider.getApplicationContext<android.content.Context>()
                .getString(com.android.polybazaar.R.string.error_username_taken)
        )
  }

  @Test
  fun wrongPassword_keepsUserOnSignInWithError() {
    backend.register(email = "ada@epfl.ch", password = "secret123", username = "ada_lovelace")
    launchApp()

    signIn("ada@epfl.ch", "not-the-password")

    composeTestRule.onNodeWithTag(SignInScreenTags.SCREEN).assertIsDisplayed()
    composeTestRule
        .onNodeWithTag(SignInScreenTags.ERROR_MESSAGE)
        .assertTextEquals(
            ApplicationProvider.getApplicationContext<android.content.Context>()
                .getString(com.android.polybazaar.R.string.error_invalid_credentials)
        )
  }

  @Test
  fun persistedSession_opensBrowseAndProfileTabShowsSavedBio() {
    val user = backend.register(email = "ada@epfl.ch", password = "secret123", username = "ada")
    backend.setSignedIn(user.uid)
    backend.setBio(user.uid, "Back again")
    launchApp()

    openProfileFromBrowse()
    composeTestRule.onNodeWithTag(ProfileScreenTags.BIO).assertTextEquals("Back again")
  }

  @Test
  fun verifiedUser_publishesAListingAndDoesNotSeeItOnBrowse() {
    val user = backend.register(email = "ada@epfl.ch", password = "secret123", username = "ada")
    backend.setSignedIn(user.uid)
    launchApp()
    composeTestRule.onNodeWithTag(BrowseScreenTags.SCREEN).assertIsDisplayed()

    publishDrillSet()

    composeTestRule.onNodeWithTag(BrowseScreenTags.SCREEN).assertIsDisplayed()
    // Saved as Ada's, so it is hidden on purpose and not because publishing failed.
    assertEquals(user.uid, listingRepository.allListings.single().ownerUid)
    composeTestRule.onNodeWithText(DRILL).assertDoesNotExist()
  }

  @Test
  fun signOutFromSettingsWithADraftListing_nextUserGetsAnEmptyForm() {
    val ada = backend.register(email = "ada@epfl.ch", password = "secret123", username = "ada")
    backend.register(email = "grace@epfl.ch", password = "secret456", username = "grace")
    backend.setSignedIn(ada.uid)
    launchApp()
    composeTestRule.onNodeWithTag(BrowseScreenTags.SCREEN).assertIsDisplayed()
    composeTestRule.onNodeWithTag(BottomBarTags.CREATE_LISTING_TAB).performClick()
    composeTestRule
        .onNodeWithTag(CreateListingScreenTags.TITLE_FIELD)
        .performTextInput("Ada's draft")

    signOutFromSettings()

    signIn("grace@epfl.ch", "secret456")
    composeTestRule.onNodeWithTag(BrowseScreenTags.SCREEN).assertIsDisplayed()
    composeTestRule.onNodeWithTag(BottomBarTags.CREATE_LISTING_TAB).performClick()

    composeTestRule.onNodeWithTag(CreateListingScreenTags.SCREEN).assertIsDisplayed()
    composeTestRule.onNodeWithText("Ada's draft").assertDoesNotExist()
  }

  @Test
  fun signOutWithSavedProfileTab_thenSignInAsAnotherUser_profileTabShowsTheNewUser() {
    val ada = backend.register(email = "ada@epfl.ch", password = "secret123", username = "ada")
    backend.register(email = "grace@epfl.ch", password = "secret456", username = "grace")
    backend.setBio(ada.uid, "Ada's bio")
    backend.setSignedIn(ada.uid)
    launchApp()
    openProfileFromBrowse()
    val adaProfileEntryId = navController.currentBackStackEntry?.id

    // Ada's Profile entry is saved, not on the back stack, when the session ends.
    composeTestRule.onNodeWithTag(BottomBarTags.BROWSE_TAB).performClick()
    composeTestRule.onNodeWithTag(BrowseScreenTags.SCREEN).assertIsDisplayed()
    composeTestRule.runOnIdle { authViewModel.signOut() }
    composeTestRule.onNodeWithTag(SignInScreenTags.SCREEN).assertIsDisplayed()
    composeTestRule.waitForIdle()

    // Ada's ProfileViewModel has been cleared, so nothing keeps observing her profile.
    assertEquals(0, backend.profiles.subscriptionCount.value)

    signIn("grace@epfl.ch", "secret456")
    openProfileFromBrowse()

    assertNotEquals(adaProfileEntryId, navController.currentBackStackEntry?.id)
    composeTestRule.onNodeWithTag(ProfileScreenTags.NAME).assertTextEquals("grace")
    composeTestRule.onNodeWithText("Ada's bio").assertDoesNotExist()
  }

  @Test
  fun listingPublishedByOneUser_isFoundByAnotherOnBrowseBySearchAndCategory() {
    val ada = backend.register(email = "ada@epfl.ch", password = "secret123", username = "ada")
    backend.register(email = "grace@epfl.ch", password = "secret456", username = "grace")
    backend.setSignedIn(ada.uid)
    // A third user's Books listing, so Browse has a second card and a second category chip.
    listingRepository.allListings =
        listOf(
            ItemListing(
                category = ListingCategory.ITEM_BOOKS,
                price = 3.0,
                title = TEXTBOOK,
                description = "Barely used",
                listingId = "seed-textbook",
                ownerUid = "uid-linus",
            )
        )
    launchApp()
    composeTestRule.onNodeWithTag(BrowseScreenTags.SCREEN).assertIsDisplayed()

    publishDrillSet()

    composeTestRule.onNodeWithTag(BrowseScreenTags.SCREEN).assertIsDisplayed()
    assertBrowseShows(TEXTBOOK)

    signOutFromSettings()
    signIn("grace@epfl.ch", "secret456")
    composeTestRule.onNodeWithTag(BrowseScreenTags.SCREEN).assertIsDisplayed()
    assertBrowseShows(DRILL, TEXTBOOK)

    val search = composeTestRule.onNodeWithTag(BrowseScreenTags.SEARCH_FIELD)
    search.performTextInput("DRILL")
    assertBrowseShows(DRILL)
    search.performTextReplacement("kayak")
    assertBrowseShows()
    search.performTextClearance()
    assertBrowseShows(DRILL, TEXTBOOK)

    composeTestRule.chooseBrowseCategory(ListingCategory.ITEM_BOOKS)
    assertBrowseShows(TEXTBOOK)
    composeTestRule.chooseBrowseCategory(ListingCategory.ITEM_TOOLS)
    assertBrowseShows(DRILL)
    composeTestRule.chooseBrowseCategory(ListingCategory.ITEM_TOOLS)
    assertBrowseShows(DRILL, TEXTBOOK)
  }

  @Test
  fun lenderPublishes_listingIsRequestedAccepted_andHandoverIsConfirmedByBothUsers() {
    // The listing fake publishes as uid-ada, so the lender must have that uid.
    val lender =
        backend.register(email = "lender@epfl.ch", password = "secret123", username = "ada")
    val renter =
        backend.register(email = "renter@epfl.ch", password = "secret456", username = "renter")
    val availableDay = LocalDate.now()
    backend.setSignedIn(lender.uid)
    launchApp()

    // The lender publishes a listing with an available day.
    publishDrillSet(availableDay)
    val listing = listingRepository.allListings.single()
    listingRepository.myListings = listOf(listing)

    // The renter finds it on Browse and sends a request.
    signOutFromSettings()
    signIn("renter@epfl.ch", "secret456")
    composeTestRule.onNodeWithTag(BrowseScreenTags.LISTING_CARD).performClick()
    composeTestRule.onNodeWithTag(ListingDetailScreenTags.CHOOSE_DATES_BUTTON).performClick()
    composeTestRule.onNodeWithTag(BookingRequestScreenTags.DATES_FIELD).performClick()
    composeTestRule.onNodeWithTag(AvailabilityCalendarTags.day(availableDay)).performClick()
    composeTestRule.onNodeWithTag(AvailabilityCalendarSheetTags.DONE_BUTTON).performClick()
    composeTestRule.onNodeWithTag(BookingRequestScreenTags.SUBMIT_BUTTON).performClick()
    composeTestRule.onNodeWithTag(BookingRequestScreenTags.SENT_MESSAGE).assertExists()
    composeTestRule.onNodeWithTag(BookingRequestScreenTags.DONE_BUTTON).performClick()

    val sentRequest = requireNotNull(bookingRepository.requestedBooking)
    assertEquals(listing.listingId, sentRequest.listingId)
    assertEquals(lender.uid, sentRequest.lenderUid)
    assertEquals(renter.uid, sentRequest.renterUid)
    assertEquals(setOf(availableDay), sentRequest.days)
    // The fake records the request but does not assign Firestore's document ID or persist it.
    val requested = sentRequest.copy(id = "booking-drill")
    pushBookings(requested)

    // The lender sees and accepts the request.
    composeTestRule.onNodeWithTag(ListingDetailScreenTags.BACK_BUTTON).performClick()
    signOutFromSettings()
    signIn("lender@epfl.ch", "secret123")
    openProfileFromBrowse()
    composeTestRule.onNodeWithTag(ToolboxCardTags.LISTING_ROW).performClick()
    composeTestRule.onNodeWithTag(ListingDetailScreenTags.BOOKING_REQUESTS_BUTTON).performClick()
    composeTestRule.onNodeWithTag(ReceivedRequestsScreenTags.request(requested.id)).assertExists()
    composeTestRule
        .onNodeWithTag(ReceivedRequestsScreenTags.acceptButton(requested.id))
        .performClick()
    composeTestRule.onNodeWithTag(ReceivedRequestsScreenTags.ACCEPT_CONFIRM).performClick()
    composeTestRule.waitForIdle()

    val accepted = bookingRepository.listingBookings.single()
    pushBookings(accepted)
    composeTestRule.onNodeWithTag(ReceivedRequestsScreenTags.accepted(requested.id)).assertExists()

    // The lender notifies the handover, then the renter confirms receipt.
    composeTestRule.onNodeWithTag(BookingListScreenTags.CONFIRMATION_ACTION).performClick()
    composeTestRule.waitForIdle()
    assertEquals(listOf(requested.id), bookingRepository.handoverNotifications)
    val handedOver = accepted.copy(handoverNotified = true)
    pushBookings(handedOver)

    composeTestRule.onNodeWithTag(ReceivedRequestsScreenTags.BACK_BUTTON).performClick()
    composeTestRule.onNodeWithTag(ListingDetailScreenTags.BACK_BUTTON).performClick()
    signOutFromSettings()
    signIn("renter@epfl.ch", "secret456")
    openProfileFromBrowse()
    composeTestRule
        .onNodeWithTag(ProfileScreenTags.MY_BOOKINGS_BUTTON)
        .performScrollTo()
        .performClick()
    composeTestRule.onNodeWithTag(BookingListScreenTags.SCREEN).assertIsDisplayed()
    composeTestRule
        .onNodeWithTag(BookingListScreenTags.STATUS, useUnmergedTree = true)
        .assertTextEquals("Confirmed")
    composeTestRule
        .onNodeWithTag(BookingListScreenTags.CONFIRMATION_STATUS, useUnmergedTree = true)
        .assertTextEquals("Handover notified")
    composeTestRule.onNodeWithTag(BookingListScreenTags.CONFIRMATION_ACTION).performClick()
    composeTestRule.waitForIdle()
    assertEquals(listOf(requested.id), bookingRepository.handoverConfirmations)
    val confirmed = handedOver.copy(renterHandoverConfirmed = true)
    pushBookings(confirmed)
    composeTestRule
        .onNodeWithTag(BookingListScreenTags.CONFIRMATION_STATUS, useUnmergedTree = true)
        .assertTextEquals("Ready to return")
  }

  @Test
  fun renterBooksInUsdc_paysIntoTheEscrow_andReleasesItToTheLenderAfterTheReturn() {
    val lender =
        backend.register(email = "lender@epfl.ch", password = "secret123", username = "ada")
    val renter =
        backend.register(email = "renter@epfl.ch", password = "secret456", username = "renter")
    // Both have saved a wallet: the escrow pays the lender's and takes the renter's.
    saveWallet(lender.uid, LENDER_WALLET)
    saveWallet(renter.uid, WALLET)
    val availableDay = LocalDate.now()
    backend.setSignedIn(lender.uid)
    launchApp()
    publishDrillSet(availableDay)

    // The renter asks for the drill and chooses USDC instead of cash.
    signOutFromSettings()
    signIn("renter@epfl.ch", "secret456")
    composeTestRule.onNodeWithTag(BrowseScreenTags.LISTING_CARD).performClick()
    composeTestRule.onNodeWithTag(ListingDetailScreenTags.CHOOSE_DATES_BUTTON).performClick()
    composeTestRule.onNodeWithTag(BookingRequestScreenTags.DATES_FIELD).performClick()
    composeTestRule.onNodeWithTag(AvailabilityCalendarTags.day(availableDay)).performClick()
    composeTestRule.onNodeWithTag(AvailabilityCalendarSheetTags.DONE_BUTTON).performClick()
    composeTestRule
        .onNodeWithTag(BookingRequestScreenTags.PAY_USDC)
        .performScrollTo()
        .performClick()
    composeTestRule
        .onNodeWithTag(BookingRequestScreenTags.SUBMIT_BUTTON)
        .performScrollTo()
        .performClick()
    composeTestRule.onNodeWithTag(BookingRequestScreenTags.DONE_BUTTON).performClick()
    val sentRequest = requireNotNull(bookingRepository.requestedBooking)
    assertEquals(PaymentMethod.USDC, sentRequest.paymentMethod)

    // The lender accepted it (as in the handover flow above), so My bookings asks to pay.
    val confirmed = sentRequest.copy(id = "booking-drill", status = BookingStatus.CONFIRMED)
    pushBookings(confirmed)
    composeTestRule.onNodeWithTag(ListingDetailScreenTags.BACK_BUTTON).performClick()
    openProfileFromBrowse()
    composeTestRule
        .onNodeWithTag(ProfileScreenTags.MY_BOOKINGS_BUTTON)
        .performScrollTo()
        .performClick()
    composeTestRule.runOnIdle { walletConnection.address.value = WALLET }
    composeTestRule.onNodeWithTag(EscrowPayCardTags.PAY_BUTTON).performScrollTo().performClick()
    composeTestRule.waitForIdle()

    // approve, then deposit, from the renter's wallet: the drill's one day, paid to the lender.
    val amount = EscrowCalls.usdcUnits(PRICE, 1)
    val payment =
        listOf(
            EscrowCalls.approve(EscrowConfig.USDC_ADDRESS, EscrowConfig.ESCROW_ADDRESS, amount),
            EscrowCalls.deposit(
                EscrowConfig.ESCROW_ADDRESS,
                "booking-drill",
                LENDER_WALLET,
                amount,
            ),
        )
    assertEquals(payment, walletConnection.sent)
    composeTestRule
        .onNodeWithTag(EscrowPayCardTags.STATUS)
        .assertTextEquals(string(R.string.escrow_pay_paid))

    // syncEscrow wrote the deposit on the booking; the drill was handed over and given back.
    val returned =
        confirmed.copy(
            payment = EscrowPayment(EscrowState.FUNDED, PRICE, "0xhash2"),
            handoverNotified = true,
            renterHandoverConfirmed = true,
            returnNotified = true,
        )
    pushBookings(returned)
    composeTestRule.onNodeWithTag(EscrowPayCardTags.CARD).assertDoesNotExist()
    composeTestRule
        .onNodeWithTag(EscrowSettleCardTags.TITLE)
        .performScrollTo()
        .assertTextEquals(string(R.string.escrow_settle_title_funded, "8.00"))

    // Satisfied: confirmed first, since it pays the lender for good.
    composeTestRule
        .onNodeWithTag(EscrowSettleCardTags.answer(EscrowAnswer.RENTER_SATISFIED))
        .performScrollTo()
        .performClick()
    composeTestRule.onNodeWithTag(EscrowSettleCardTags.DIALOG_CONFIRM).performClick()
    composeTestRule.waitForIdle()
    assertEquals(
        payment + EscrowCalls.release(EscrowConfig.ESCROW_ADDRESS, "booking-drill"),
        walletConnection.sent,
    )

    // syncEscrow wrote the release: the card says where the money went, with nothing left to do.
    pushBookings(returned.copy(payment = EscrowPayment(EscrowState.RELEASED, PRICE, "0xhash3")))
    composeTestRule
        .onNodeWithTag(EscrowSettleCardTags.TITLE)
        .performScrollTo()
        .assertTextEquals(string(R.string.escrow_settle_title_released, "8.00"))
    composeTestRule
        .onNodeWithTag(EscrowSettleCardTags.answer(EscrowAnswer.RENTER_SATISFIED))
        .assertDoesNotExist()
  }

  @Test
  fun renterBooksAServiceByTheHour_lenderSeesTheHoursOnTheRequest() {
    val lender =
        backend.register(email = "lender@epfl.ch", password = "secret123", username = "lender")
    val renter =
        backend.register(email = "renter@epfl.ch", password = "secret456", username = "renter")
    val day = LocalDate.now().plusDays(2)
    val tutoring =
        ServiceListing(
            category = ListingCategory.SERVICE_TUTORING,
            price = 20.0,
            title = "Analysis tutoring",
            description = "Before the exam",
            listingId = "tutoring",
            ownerUid = lender.uid,
            availableDates = setOf(day),
        )
    listingRepository.allListings = listOf(tutoring)
    listingRepository.myListings = listOf(tutoring)
    backend.setSignedIn(renter.uid)
    launchApp()

    // The renter picks the day, then 3 hours on it (#692): 20 × 3 × 1 day.
    composeTestRule.onNodeWithTag(BrowseScreenTags.LISTING_CARD).performClick()
    composeTestRule.onNodeWithTag(ListingDetailScreenTags.CHOOSE_DATES_BUTTON).performClick()
    composeTestRule.onNodeWithTag(BookingRequestScreenTags.DATES_FIELD).performClick()
    composeTestRule.onNodeWithTag(AvailabilityCalendarTags.day(day)).performClick()
    composeTestRule.onNodeWithTag(AvailabilityCalendarSheetTags.DONE_BUTTON).performClick()
    repeat(2) { composeTestRule.onNodeWithTag(BookingRequestScreenTags.HOURS_MORE).performClick() }
    composeTestRule.onNodeWithTag(BookingRequestScreenTags.TOTAL).assertTextEquals("CHF 60")
    composeTestRule.onNodeWithTag(BookingRequestScreenTags.SUBMIT_BUTTON).performClick()
    composeTestRule.onNodeWithTag(BookingRequestScreenTags.DONE_BUTTON).performClick()

    val sent = requireNotNull(bookingRepository.requestedBooking)
    assertEquals(3, sent.hoursPerDay)
    val request = sent.copy(id = "booking-tutoring")
    bookingRepository.listingBookings = listOf(request)

    // The lender sees the hours before accepting.
    composeTestRule.onNodeWithTag(ListingDetailScreenTags.BACK_BUTTON).performClick()
    signOutFromSettings()
    signIn("lender@epfl.ch", "secret123")
    openProfileFromBrowse()
    composeTestRule.onNodeWithTag(ToolboxCardTags.LISTING_ROW).performClick()
    composeTestRule.onNodeWithTag(ListingDetailScreenTags.BOOKING_REQUESTS_BUTTON).performClick()
    composeTestRule
        .onNodeWithText(
            ApplicationProvider.getApplicationContext<Context>()
                .resources
                .getQuantityString(
                    R.plurals.booking_card_days_with_hours,
                    3,
                    formatRuns(groupIntoRuns(setOf(day))),
                    3,
                )
        )
        .assertIsDisplayed()
  }

  @Test
  fun lenderDeclinesSeededRequest_renterSeesItAsDeclined() {
    val lender =
        backend.register(email = "lender@epfl.ch", password = "secret123", username = "lender")
    val renter =
        backend.register(email = "renter@epfl.ch", password = "secret456", username = "renter")
    val day = LocalDate.now().plusDays(2)
    val listing =
        ItemListing(
            category = ListingCategory.ITEM_TOOLS,
            price = 8.0,
            title = DRILL,
            description = "Comes with bits",
            listingId = "drill",
            ownerUid = lender.uid,
            availableDates = setOf(day),
        )
    val request =
        Booking(
            listingId = "drill",
            renterUid = renter.uid,
            lenderUid = lender.uid,
            days = setOf(day),
            status = BookingStatus.REQUESTED,
            id = "booking-drill",
        )
    listingRepository.allListings = listOf(listing)
    listingRepository.myListings = listOf(listing)
    bookingRepository.listingBookings = listOf(request)
    bookingRepository.renterBookings = listOf(request)
    backend.setSignedIn(lender.uid)
    launchApp()

    openProfileFromBrowse()
    composeTestRule.onNodeWithTag(ToolboxCardTags.LISTING_ROW).performClick()
    composeTestRule.onNodeWithTag(ListingDetailScreenTags.BOOKING_REQUESTS_BUTTON).performClick()
    composeTestRule
        .onNodeWithTag(ReceivedRequestsScreenTags.declineButton(request.id))
        .performClick()
    composeTestRule.onNodeWithTag(ReceivedRequestsScreenTags.DECLINE_CONFIRM).performClick()
    composeTestRule.waitForIdle()
    assertEquals(listOf(request.id), bookingRepository.declinedIds)

    bookingRepository.renterBookings = bookingRepository.listingBookings
    composeTestRule.onNodeWithTag(ReceivedRequestsScreenTags.BACK_BUTTON).performClick()
    composeTestRule.onNodeWithTag(ListingDetailScreenTags.BACK_BUTTON).performClick()
    signOutFromSettings()
    signIn("renter@epfl.ch", "secret456")
    openProfileFromBrowse()
    composeTestRule
        .onNodeWithTag(ProfileScreenTags.MY_BOOKINGS_BUTTON)
        .performScrollTo()
        .performClick()
    composeTestRule
        .onNodeWithTag(BookingListScreenTags.STATUS, useUnmergedTree = true)
        .assertTextEquals("Declined")
  }

  @Test
  fun renterWithACompletedBooking_ratesTheLender_andMyBookingsSaysReviewSent() {
    val ada = backend.register(email = "ada@epfl.ch", password = "secret123", username = "ada")
    val grace =
        backend.register(email = "grace@epfl.ch", password = "secret456", username = "grace")
    listingRepository.allListings =
        listOf(
            ItemListing(
                category = ListingCategory.ITEM_TOOLS,
                price = 8.0,
                title = DRILL,
                description = "Comes with bits",
                listingId = "drill",
                ownerUid = grace.uid,
            )
        )
    val booking =
        Booking(
            listingId = "drill",
            renterUid = ada.uid,
            lenderUid = grace.uid,
            days = setOf(LocalDate.of(2026, 11, 20)),
            status = BookingStatus.CONFIRMED,
            id = "booking-drill",
            handoverNotified = true,
            renterHandoverConfirmed = true,
            returnNotified = true,
            lenderReturnConfirmed = true,
        )
    bookingRepository.renterBookings = listOf(booking)
    backend.setSignedIn(ada.uid)
    launchApp()
    openProfileFromBrowse()
    composeTestRule
        .onNodeWithTag(ProfileScreenTags.MY_BOOKINGS_BUTTON)
        .performScrollTo()
        .performClick()

    composeTestRule
        .onNodeWithTag(BookingListScreenTags.RATE_LENDER)
        .performScrollTo()
        .performClick()
    composeTestRule.onNodeWithTag(WriteReviewScreenTags.SCREEN).assertIsDisplayed()
    composeTestRule.onNodeWithTag(WriteReviewScreenTags.star(5)).performClick()
    composeTestRule
        .onNodeWithTag(WriteReviewScreenTags.COMMENT_FIELD)
        .performTextInput("Great drill, thanks!")
    composeTestRule.onNodeWithTag(WriteReviewScreenTags.SEND_BUTTON).performClick()

    composeTestRule.onNodeWithTag(WriteReviewScreenTags.SENT_CARD).assertExists()
    assertEquals(
        listOf(FakeReviewRepository.Submitted(booking, 5, "Great drill, thanks!")),
        reviewRepository.submitted,
    )

    composeTestRule.onNodeWithTag(WriteReviewScreenTags.BACK_BUTTON).performClick()
    composeTestRule.onNodeWithTag(BookingListScreenTags.SCREEN).assertIsDisplayed()
    composeTestRule.onNodeWithTag(BookingListScreenTags.REVIEW_SENT).assertExists()
    composeTestRule.onNodeWithTag(BookingListScreenTags.RATE_LENDER).assertDoesNotExist()
  }

  @Test
  fun user_connectsAWalletFromSettings_findsItSavedLater_andDisconnectsIt() {
    val user = backend.register(email = "ada@epfl.ch", password = "secret123", username = "ada")
    backend.setSignedIn(user.uid)
    launchApp()
    openProfileFromBrowse()
    composeTestRule.onNodeWithTag(ProfileScreenTags.SETTINGS_BUTTON).performClick()
    composeTestRule.onNodeWithTag(SettingsScreenTags.WALLET_BUTTON).performClick()

    composeTestRule.onNodeWithTag(WalletScreenTags.CONNECT_BUTTON).performScrollTo().performClick()
    composeTestRule.onNodeWithTag(WALLET_SHEET).assertExists()
    // What AppKit does once the user approves in their wallet app.
    composeTestRule.runOnIdle { walletConnection.address.value = WALLET }
    composeTestRule.waitForIdle()
    assertEquals(WALLET, backend.profiles.value.getValue(user.uid).walletAddress)

    // Back to Settings and in again: the wallet comes from the profile.
    composeTestRule.onNodeWithTag(WalletScreenTags.BACK_BUTTON).performClick()
    composeTestRule.onNodeWithTag(SettingsScreenTags.WALLET_BUTTON).performClick()
    composeTestRule.onNodeWithTag(WalletScreenTags.ADDRESS).assertTextEquals(WALLET)

    composeTestRule.onNodeWithTag(WalletScreenTags.REMOVE_BUTTON).performScrollTo().performClick()
    composeTestRule.waitForIdle()
    assertNull(backend.profiles.value.getValue(user.uid).walletAddress)
    assertNull(walletConnection.address.value)
    composeTestRule.onNodeWithTag(WalletScreenTags.CONNECT_BUTTON).assertExists()
  }

  @Test
  fun lenderWithACompletedBooking_ratesTheRenter_andTheRequestsSayReviewSent() {
    val ada = backend.register(email = "ada@epfl.ch", password = "secret123", username = "ada")
    val grace =
        backend.register(email = "grace@epfl.ch", password = "secret456", username = "grace")
    listingRepository.myListings =
        listOf(
            ItemListing(
                category = ListingCategory.ITEM_TOOLS,
                price = 8.0,
                title = DRILL,
                description = "Comes with bits",
                listingId = "drill",
                ownerUid = ada.uid,
            )
        )
    // Returned on its last day, today: it stays in "Accepted" once reviewed, with "Review sent".
    val booking =
        Booking(
            listingId = "drill",
            renterUid = grace.uid,
            lenderUid = ada.uid,
            days = setOf(LocalDate.now()),
            status = BookingStatus.CONFIRMED,
            id = "booking-lent",
            handoverNotified = true,
            renterHandoverConfirmed = true,
            returnNotified = true,
            lenderReturnConfirmed = true,
        )
    bookingRepository.listingBookings = listOf(booking)
    bookingRepository.lenderBookings = listOf(booking)
    backend.setSignedIn(ada.uid)
    launchApp()
    openProfileFromBrowse()
    composeTestRule.onNodeWithTag(ToolboxCardTags.LISTING_ROW).performScrollTo().performClick()
    composeTestRule.onNodeWithTag(ListingDetailScreenTags.BOOKING_REQUESTS_BUTTON).performClick()
    composeTestRule.onNodeWithTag(ReceivedRequestsScreenTags.SCREEN).assertIsDisplayed()

    composeTestRule
        .onNodeWithTag(BookingListScreenTags.RATE_RENTER)
        .performScrollTo()
        .performClick()
    composeTestRule.onNodeWithTag(WriteReviewScreenTags.SCREEN).assertIsDisplayed()
    composeTestRule.onNodeWithTag(WriteReviewScreenTags.star(4)).performClick()
    composeTestRule
        .onNodeWithTag(WriteReviewScreenTags.COMMENT_FIELD)
        .performTextInput("Brought it back clean.")
    composeTestRule.onNodeWithTag(WriteReviewScreenTags.SEND_BUTTON).performClick()

    composeTestRule.onNodeWithTag(WriteReviewScreenTags.SENT_CARD).assertExists()
    assertEquals(
        listOf(FakeReviewRepository.Submitted(booking, 4, "Brought it back clean.")),
        reviewRepository.submitted,
    )
    // Ada, the lender, reviewed Grace, the renter.
    assertEquals(
        grace.uid,
        ReviewRules.subjectOf(reviewRepository.submitted.single().booking, ada.uid),
    )

    composeTestRule.onNodeWithTag(WriteReviewScreenTags.BACK_BUTTON).performClick()
    composeTestRule.onNodeWithTag(ReceivedRequestsScreenTags.SCREEN).assertIsDisplayed()
    composeTestRule.onNodeWithTag(BookingListScreenTags.REVIEW_SENT).assertExists()
    composeTestRule.onNodeWithTag(BookingListScreenTags.RATE_RENTER).assertDoesNotExist()
  }

  @Test
  fun renterMessagesTheLender_lenderRepliesFromTheInbox_renterSeesTheReply() {
    val ada = backend.register(email = "ada@epfl.ch", password = "secret123", username = "ada")
    val grace =
        backend.register(email = "grace@epfl.ch", password = "secret456", username = "grace")
    // Between two other users, so neither Ada's nor Grace's inbox may list it.
    chatRepository.myConversations.value =
        Result.success(
            listOf(
                Conversation(
                    listingId = "seed-textbook",
                    listingTitle = TEXTBOOK,
                    renterUid = "uid-linus",
                    lenderUid = "uid-margaret",
                    lastMessageAt = Instant.parse("2026-11-20T09:00:00Z"),
                    lastMessageText = "Which edition is it?",
                    lastMessageSenderUid = "uid-linus",
                )
            )
        )
    backend.setSignedIn(ada.uid)
    launchApp()
    composeTestRule.onNodeWithTag(BrowseScreenTags.SCREEN).assertIsDisplayed()
    publishDrillSet()
    composeTestRule.onNodeWithTag(BrowseScreenTags.SCREEN).assertIsDisplayed()
    val conversation =
        conversationId(checkNotNull(listingRepository.allListings.single().listingId), grace.uid)
    signOutFromSettings()

    // Grace, the renter, asks Ada about her drill.
    signIn("grace@epfl.ch", "secret456")
    composeTestRule.onNodeWithTag(BrowseScreenTags.SCREEN).assertIsDisplayed()
    messageTheLender()
    assertConversationWith("ada")
    composeTestRule.onNodeWithTag(ConversationScreenTags.EMPTY_STATE).assertExists()
    sendMessage(QUESTION)
    myMessage(QUESTION).assertIsDisplayed()
    composeTestRule.onNodeWithTag(ConversationScreenTags.BACK_BUTTON).performClick()
    composeTestRule.onNodeWithTag(ListingDetailScreenTags.BACK_BUTTON).performClick()
    signOutFromSettings()

    // Ada finds the question unread in her inbox and replies.
    signIn("ada@epfl.ch", "secret123")
    composeTestRule.onNodeWithTag(BrowseScreenTags.SCREEN).assertIsDisplayed()
    openConversationsTab()
    assertInboxShowsOnly(conversation, QUESTION, unread = true)
    composeTestRule.onNodeWithTag(InboxScreenTags.row(conversation)).performClick()
    assertConversationWith("grace")
    theirMessage(QUESTION).assertIsDisplayed()
    sendMessage(REPLY)
    myMessage(REPLY).assertIsDisplayed()
    composeTestRule.onNodeWithTag(ConversationScreenTags.BACK_BUTTON).performClick()
    assertInboxShowsOnly(
        conversation,
        string(R.string.inbox_last_message_mine, REPLY),
        unread = false,
    )
    signOutFromSettings()

    // Grace finds the reply unread, under her question in the same conversation.
    signIn("grace@epfl.ch", "secret456")
    composeTestRule.onNodeWithTag(BrowseScreenTags.SCREEN).assertIsDisplayed()
    openConversationsTab()
    assertInboxShowsOnly(conversation, REPLY, unread = true)
    composeTestRule.onNodeWithTag(InboxScreenTags.row(conversation)).performClick()
    assertConversationWith("ada")
    myMessage(QUESTION).assertIsDisplayed()
    theirMessage(REPLY).assertIsDisplayed()
    assertTrue(
        "The reply should sit under the question",
        message(QUESTION).getBoundsInRoot().top < message(REPLY).getBoundsInRoot().top,
    )
    composeTestRule.onNodeWithTag(ConversationScreenTags.BACK_BUTTON).performClick()
    // Opening it marked it read.
    assertInboxShowsOnly(conversation, REPLY, unread = false)
  }

  @Test
  fun renterWhoseListingIsPausedBeforeTheFirstMessage_isToldWhyAndSendsOnceResumed() {
    val ada = backend.register(email = "ada@epfl.ch", password = "secret123", username = "ada")
    val grace =
        backend.register(email = "grace@epfl.ch", password = "secret456", username = "grace")
    listingRepository.allListings =
        listOf(
            ItemListing(
                category = ListingCategory.ITEM_TOOLS,
                price = 8.0,
                title = DRILL,
                description = "Comes with bits",
                listingId = "drill",
                ownerUid = ada.uid,
            )
        )
    backend.setSignedIn(grace.uid)
    launchApp()
    messageTheLender()
    assertConversationWith("ada")
    composeTestRule.onNodeWithTag(ConversationScreenTags.MESSAGE_FIELD).performTextInput(QUESTION)
    composeTestRule.onNodeWithTag(ConversationScreenTags.SEND_BUTTON).assertIsEnabled()

    // Ada pauses the listing from her phone while Grace is typing.
    setDrillPaused(true)

    composeTestRule
        .onNode(
            hasText(string(R.string.conversation_paused_first_message_body)) and
                hasAnyAncestor(hasTestTag(ConversationScreenTags.PAUSED_NOTICE)),
            useUnmergedTree = true,
        )
        .assertIsDisplayed()
    composeTestRule
        .onNodeWithTag(ConversationScreenTags.SEND_BUTTON)
        .assertIsNotEnabled()
        .performClick()
    assertEquals(emptyList<Pair<Conversation, String>>(), chatRepository.sentMessages)
    composeTestRule.onNodeWithTag(ConversationScreenTags.EMPTY_STATE).assertExists()

    setDrillPaused(false)

    composeTestRule.onNodeWithTag(ConversationScreenTags.PAUSED_NOTICE).assertDoesNotExist()
    composeTestRule
        .onNodeWithTag(ConversationScreenTags.SEND_BUTTON)
        .assertIsEnabled()
        .performClick()
    myMessage(QUESTION).assertIsDisplayed()
    val started = chatRepository.myConversations.value.getOrThrow().single()
    assertEquals(conversationId("drill", grace.uid), started.id)
    assertEquals(grace.uid, started.lastMessageSenderUid)
  }

  private fun setDrillPaused(paused: Boolean) {
    listingRepository.allListings = listingRepository.allListings.map { it.withPaused(paused) }
  }

  private fun string(id: Int, vararg args: Any): String =
      ApplicationProvider.getApplicationContext<android.content.Context>().getString(id, *args)

  private companion object {
    const val WALLET_SHEET = "wallet_sheet_stand_in"
    const val WALLET = "0xB4Fa236625AbF3b98DFe087963593827D16Ec7E7"
    const val LENDER_WALLET = "0x8ba1f109551bD432803012645Ac136ddd64DBA72"
    // The drill's price for its one day: 8 CHF, so 8 USDC in the escrow.
    const val PRICE = 8.0
    const val DRILL = "Bosch drill set"
    const val TEXTBOOK = "Calculus textbook"
    const val QUESTION = "Is it free on Saturday?"
    const val REPLY = "Yes, come by at 10."
  }
}
