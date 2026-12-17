// Co-authored-by: Claude Code (Claude Opus 5.5)
// Co-authored-by: Claude Code (Claude Sonnet 5.5)
// Co-authored-by: Copilot GPT-5.6 Terra
// Co-authored-by: Claude Code (Claude Fable 5.2)
// Co-authored-by: Copilot (Auto)
package com.android.polybazaar.ui.navigation

import android.Manifest
import android.app.Application
import android.app.NotificationManager
import android.content.Context
import android.net.Uri
import android.os.Bundle
import android.view.View
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsNotFocused
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.click
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.lifecycle.HasDefaultViewModelProviderFactory
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.SAVED_STATE_REGISTRY_OWNER_KEY
import androidx.lifecycle.SavedStateViewModelFactory
import androidx.lifecycle.VIEW_MODEL_STORE_OWNER_KEY
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.enableSavedStateHandles
import androidx.lifecycle.viewmodel.CreationExtras
import androidx.lifecycle.viewmodel.MutableCreationExtras
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import androidx.navigation.NavHostController
import androidx.navigation.compose.rememberNavController
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.test.core.app.ApplicationProvider
import androidx.test.espresso.Espresso
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.android.polybazaar.R
import com.android.polybazaar.auth.model.FakeAuthRepository
import com.android.polybazaar.auth.model.User
import com.android.polybazaar.auth.ui.CreateAccountScreenTags
import com.android.polybazaar.auth.ui.ForgotPasswordScreenTags
import com.android.polybazaar.auth.ui.SignInScreenTags
import com.android.polybazaar.auth.ui.VerifyEmailScreenTags
import com.android.polybazaar.auth.viewmodel.AuthViewModel
import com.android.polybazaar.booking.model.Booking
import com.android.polybazaar.booking.model.BookingStatus
import com.android.polybazaar.booking.model.EscrowPayment
import com.android.polybazaar.booking.model.EscrowState
import com.android.polybazaar.booking.model.FakeBookingRepository
import com.android.polybazaar.booking.model.PaymentMethod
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
import com.android.polybazaar.chat.model.ChatMessage
import com.android.polybazaar.chat.model.Conversation
import com.android.polybazaar.chat.model.FakeChatRepository
import com.android.polybazaar.chat.model.FakePhotoOutbox
import com.android.polybazaar.chat.model.QueuedPhoto
import com.android.polybazaar.chat.ui.ConversationScreenTags
import com.android.polybazaar.chat.ui.InboxScreenTags
import com.android.polybazaar.connectivity.model.FakeConnectivityRepository
import com.android.polybazaar.error.model.AppError
import com.android.polybazaar.error.model.AppException
import com.android.polybazaar.error.ui.messageRes
import com.android.polybazaar.listing.model.FakeListingRepository
import com.android.polybazaar.listing.model.FakePendingListingQueue
import com.android.polybazaar.listing.model.FilePhotoStorage
import com.android.polybazaar.listing.model.ItemListing
import com.android.polybazaar.listing.model.ListingCategory
import com.android.polybazaar.listing.model.ListingLocation
import com.android.polybazaar.listing.model.ServiceListing
import com.android.polybazaar.listing.ui.CreateListingScreenTags
import com.android.polybazaar.listing.ui.EditListingScreenTags
import com.android.polybazaar.listing.ui.ListingDetailScreenTags
import com.android.polybazaar.map.model.Campus
import com.android.polybazaar.map.model.FakeLocationRepository
import com.android.polybazaar.map.model.FakePlaceNameRepository
import com.android.polybazaar.map.ui.MapLocationTags
import com.android.polybazaar.map.ui.MapScreenTags
import com.android.polybazaar.map.ui.MapSlot
import com.android.polybazaar.map.ui.StandInMapTags
import com.android.polybazaar.map.ui.standInMap
import com.android.polybazaar.map.viewmodel.MapUiState
import com.android.polybazaar.notification.model.FakeNotificationPermissionStore
import com.android.polybazaar.notification.model.NotificationTap
import com.android.polybazaar.notification.model.NotificationTarget
import com.android.polybazaar.notification.model.OpenConversation
import com.android.polybazaar.notification.model.PushNotification
import com.android.polybazaar.notification.model.PushNotifier
import com.android.polybazaar.notification.ui.NotificationPermissionTags
import com.android.polybazaar.profile.model.FakePendingProfileEditStore
import com.android.polybazaar.profile.model.FakeProfilePhotoCache
import com.android.polybazaar.profile.model.FakeProfileRepository
import com.android.polybazaar.profile.model.PendingProfileEdit
import com.android.polybazaar.profile.ui.EditProfileScreenTags
import com.android.polybazaar.profile.ui.LenderProfileScreenTags
import com.android.polybazaar.profile.ui.ProfileScreenTags
import com.android.polybazaar.profile.ui.photoPicker
import com.android.polybazaar.profile.ui.redPhoto
import com.android.polybazaar.profile.ui.waitForAvatar
import com.android.polybazaar.review.model.FakeReviewRepository
import com.android.polybazaar.review.model.FakeTrustSummaryRepository
import com.android.polybazaar.review.model.Review
import com.android.polybazaar.review.model.ReviewRole
import com.android.polybazaar.review.model.RoleRating
import com.android.polybazaar.review.model.TrustSummary
import com.android.polybazaar.review.ui.ReviewsScreenTags
import com.android.polybazaar.review.ui.WriteReviewScreenTags
import com.android.polybazaar.safety.model.FakeSafetyRepository
import com.android.polybazaar.safety.ui.BlockedUsersScreenTags
import com.android.polybazaar.settings.ui.SettingsScreenTags
import com.android.polybazaar.toolbox.model.FakeToolboxSyncLog
import com.android.polybazaar.toolbox.ui.ToolboxCardTags
import com.android.polybazaar.wallet.model.FakeWalletConnection
import com.android.polybazaar.wallet.model.FakeWalletRepository
import com.android.polybazaar.wallet.model.ReceiptStatus
import com.android.polybazaar.wallet.ui.WalletScreenTags
import com.android.polybazaar.wallet.ui.WalletServices
import com.google.firebase.firestore.FirebaseFirestoreException
import java.io.File
import java.io.IOException
import java.net.UnknownHostException
import java.time.Instant
import java.time.LocalDate
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(AndroidJUnit4::class)
class AppNavHostTest {

  @get:Rule val composeTestRule = createComposeRule()

  private val context: Context = ApplicationProvider.getApplicationContext()

  private val user =
      User(
          uid = "uid-ada",
          email = "ada@epfl.ch",
          username = "ada_lovelace",
          isEmailVerified = true,
      )
  private val unverifiedUser = user.copy(isEmailVerified = false)

  private val profileRepository = FakeProfileRepository(defaultUser = user)

  // Listings published in these tests belong to the signed-in user, as with the real repository.
  private val listingRepository = FakeListingRepository(ownerUid = user.uid)
  private val chatRepository = FakeChatRepository()
  private val photoOutbox = FakePhotoOutbox(senderUid = user.uid)
  private val bookingRepository = FakeBookingRepository()
  private val reviewRepository = FakeReviewRepository()
  private val safetyRepository = FakeSafetyRepository()
  private val trustSummaryRepository = FakeTrustSummaryRepository()
  private val locationRepository = FakeLocationRepository()
  private val connectivity = FakeConnectivityRepository()
  private val walletRepository = FakeWalletRepository()
  private val walletConnection = FakeWalletConnection()
  private var walletStarts = 0

  /** Fakes for AppKit, which can't run in Robolectric; the sheet is an empty stand-in. */
  private val wallet =
      WalletServices(
          repository = walletRepository,
          connection = walletConnection,
          start = { walletStarts++ },
          connectSheet = { Box(modifier = Modifier.testTag(WALLET_SHEET)) },
          // syncEscrow finds the deposit as soon as it is sent, and nothing before.
          escrowSync = { _, hash ->
            Result.success(hash?.let { EscrowPayment(EscrowState.FUNDED, 8.0, it) })
          },
          // Every transaction is mined at once, without reaching Arc's RPC.
          receipts = { Result.success(ReceiptStatus.SUCCEEDED) },
      )
  // Drafts kept on the device belong to the signed-in user, as with the real queue.
  private val pendingQueue = FakePendingListingQueue(ownerUid = user.uid)
  // Profile edits kept on the device, sent from any screen once back online.
  private val pendingProfileEdits = FakePendingProfileEditStore()
  // Already asked, so the notification permission dialog stays off Browse unless a test wants it.
  private val notificationPermissionStore = FakeNotificationPermissionStore(asked = true)

  /** The notification tap waiting to be opened, cleared once handled as `MainActivity` does. */
  private var notificationTap by mutableStateOf<NotificationTap?>(null)

  /** What the Map tab last gave its map, recorded by [mapStandIn]. */
  private var mapState: MapUiState? = null

  /** The shared stand-in for the Google map (#435), recording what it is given in [mapState]. */
  private val mapStandIn: MapSlot = standInMap { mapState = it }
  private val photoStorage =
      FilePhotoStorage(
          ApplicationProvider.getApplicationContext(),
          FilePhotoStorage.CREATE_FORM,
      )
  private val editPhotoStorage =
      FilePhotoStorage(ApplicationProvider.getApplicationContext(), FilePhotoStorage.EDIT_FORM)
  private lateinit var navController: NavHostController

  /** The view hosting the app, for the tests that send it window insets. */
  private lateinit var composeView: View

  /**
   * Stands in for the system photo picker. A file that does not exist: a listing's thumbnail load
   * then fails cleanly, where Robolectric throws on a content:// URI.
   */
  private fun pickerStandIn() =
      photoPicker(Uri.fromFile(File(context.cacheDir, "picked_photo.png")))

  /** Shows the app, under [lifecycleOwner] when given so a test can pause and resume it. */
  private fun setContent(
      repository: FakeAuthRepository,
      lifecycleOwner: LifecycleOwner? = null,
  ): AuthViewModel {
    val viewModel = AuthViewModel(repository)
    composeTestRule.setContent {
      composeView = LocalView.current
      navController = rememberNavController()
      val owner = lifecycleOwner ?: LocalLifecycleOwner.current
      CompositionLocalProvider(
          LocalLifecycleOwner provides owner,
          LocalActivityResultRegistryOwner provides pickerStandIn(),
      ) {
        AppNavHost(
            authViewModel = viewModel,
            authRepository = repository,
            profileRepository = profileRepository,
            listingRepository = listingRepository,
            photoStorage = photoStorage,
            editPhotoStorage = editPhotoStorage,
            chatRepository = chatRepository,
            bookingRepository = bookingRepository,
            reviewRepository = reviewRepository,
            trustSummaryRepository = trustSummaryRepository,
            locationRepository = locationRepository,
            placeNameRepository = FakePlaceNameRepository(),
            listingsMap = mapStandIn,
            connectivityRepository = connectivity,
            photoOutbox = photoOutbox,
            pendingListingQueue = pendingQueue,
            profilePhotoCache = FakeProfilePhotoCache(),
            pendingProfileEdits = pendingProfileEdits,
            toolboxSyncLog = FakeToolboxSyncLog(),
            safetyRepository = safetyRepository,
            notificationPermissionStore = notificationPermissionStore,
            navController = navController,
            wallet = wallet,
            notificationTap = notificationTap,
            onNotificationTapHandled = { notificationTap = null },
        )
      }
    }
    return viewModel
  }

  /** A lifecycle the test moves by hand, starting resumed. */
  private class ManualLifecycleOwner : LifecycleOwner {
    val registry =
        LifecycleRegistry.createUnsafe(this).apply { currentState = Lifecycle.State.RESUMED }
    override val lifecycle: Lifecycle
      get() = registry
  }

  /**
   * Rebuilds the UI from its saved state with a new [AuthViewModel] and new ViewModel stores, as
   * after process death: the activity's ViewModels get back their saved state, not themselves. With
   * [keptAuthViewModel], that one is kept instead, as on rotation; the others are still rebuilt,
   * unless [keepsActivityViewModels], as on rotation too.
   */
  private fun restoreSavedState(
      before: FakeAuthRepository,
      after: FakeAuthRepository = before,
      keptAuthViewModel: AuthViewModel? = null,
      keepsActivityViewModels: Boolean = false,
      actions: () -> Unit,
  ) {
    val tester = StateRestorationTester(composeTestRule)
    var repository = before
    var storeOwner = ActivityStandIn(savedState = null)
    tester.setContent {
      CompositionLocalProvider(
          LocalViewModelStoreOwner provides storeOwner,
          LocalActivityResultRegistryOwner provides pickerStandIn(),
      ) {
        val viewModel = keptAuthViewModel ?: remember { AuthViewModel(repository) }
        navController = rememberNavController()
        AppNavHost(
            authViewModel = viewModel,
            authRepository = repository,
            profileRepository = profileRepository,
            listingRepository = listingRepository,
            photoStorage = photoStorage,
            editPhotoStorage = editPhotoStorage,
            chatRepository = chatRepository,
            bookingRepository = bookingRepository,
            reviewRepository = reviewRepository,
            trustSummaryRepository = trustSummaryRepository,
            locationRepository = locationRepository,
            placeNameRepository = FakePlaceNameRepository(),
            listingsMap = mapStandIn,
            connectivityRepository = FakeConnectivityRepository(),
            photoOutbox = FakePhotoOutbox(),
            pendingListingQueue = FakePendingListingQueue(),
            profilePhotoCache = FakeProfilePhotoCache(),
            pendingProfileEdits = FakePendingProfileEditStore(),
            toolboxSyncLog = FakeToolboxSyncLog(),
            safetyRepository = safetyRepository,
            notificationPermissionStore = notificationPermissionStore,
            navController = navController,
        )
      }
    }
    actions()
    repository = after
    if (!keepsActivityViewModels) storeOwner = ActivityStandIn(storeOwner.save())
    tester.emulateSavedInstanceStateRestore()
  }

  /**
   * The ViewModel store and saved state of an activity, restored from [savedState], so that the
   * activity's ViewModels can keep a [androidx.lifecycle.SavedStateHandle] like a real one's.
   */
  private class ActivityStandIn(savedState: Bundle?) :
      ViewModelStoreOwner, SavedStateRegistryOwner, HasDefaultViewModelProviderFactory {
    private val lifecycleRegistry = LifecycleRegistry.createUnsafe(this)
    private val savedStateController = SavedStateRegistryController.create(this)

    override val lifecycle: Lifecycle
      get() = lifecycleRegistry

    override val viewModelStore = ViewModelStore()

    override val savedStateRegistry: SavedStateRegistry
      get() = savedStateController.savedStateRegistry

    override val defaultViewModelProviderFactory: ViewModelProvider.Factory =
        SavedStateViewModelFactory()

    override val defaultViewModelCreationExtras: CreationExtras
      get() =
          MutableCreationExtras().apply {
            set(SAVED_STATE_REGISTRY_OWNER_KEY, this@ActivityStandIn)
            set(VIEW_MODEL_STORE_OWNER_KEY, this@ActivityStandIn)
          }

    init {
      savedStateController.performAttach()
      enableSavedStateHandles()
      savedStateController.performRestore(savedState)
      lifecycleRegistry.currentState = Lifecycle.State.RESUMED
    }

    /** The state Android would keep for this activity when killing the app. */
    fun save(): Bundle = Bundle().also(savedStateController::performSave)
  }

  private fun openProfile() {
    composeTestRule.onNodeWithTag(BottomBarTags.PROFILE_TAB).performClick()
    composeTestRule.onNodeWithTag(ProfileScreenTags.SCREEN).assertIsDisplayed()
  }

  private fun openCreateListing() {
    composeTestRule.onNodeWithTag(BottomBarTags.CREATE_LISTING_TAB).performClick()
    composeTestRule.onNodeWithTag(CreateListingScreenTags.SCREEN).assertIsDisplayed()
  }

  private fun publishListing(title: String) {
    composeTestRule.onNodeWithTag(CreateListingScreenTags.TITLE_FIELD).performTextInput(title)
    composeTestRule
        .onNodeWithTag(CreateListingScreenTags.DESCRIPTION_FIELD)
        .performTextInput("Works well")
    composeTestRule.onNodeWithTag(CreateListingScreenTags.PRICE_FIELD).performTextInput("5")
    composeTestRule.onNodeWithTag(CreateListingScreenTags.CATEGORY_FIELD).performClick()
    composeTestRule
        .onNodeWithTag(CreateListingScreenTags.categoryOption(ListingCategory.ITEM_TOOLS))
        .performClick()
    // Every listing needs a photo: the stand-in picker gives one.
    composeTestRule
        .onNodeWithTag(CreateListingScreenTags.PHOTO_PICKER)
        .performScrollTo()
        .performClick()
    composeTestRule
        .onNodeWithTag(CreateListingScreenTags.CREATE_BUTTON)
        .performScrollTo()
        .performClick()
  }

  /** Opens the Conversations tab, which shows the empty inbox unless a test gave conversations. */
  private fun openInbox() {
    composeTestRule.onNodeWithTag(BottomBarTags.CONVERSATIONS_TAB).performClick()
    composeTestRule.waitForIdle()
    assertEquals(Routes.INBOX, navController.currentBackStackEntry?.destination?.route)
  }

  private fun openMap() {
    composeTestRule.onNodeWithTag(BottomBarTags.MAP_TAB).performClick()
    composeTestRule.onNodeWithTag(MapScreenTags.SCREEN).assertIsDisplayed()
    assertEquals(Routes.MAP, navController.currentBackStackEntry?.destination?.route)
  }

  private fun openBrowse() {
    composeTestRule.onNodeWithTag(BottomBarTags.BROWSE_TAB).performClick()
    composeTestRule.onNodeWithTag(BrowseScreenTags.SCREEN).assertIsDisplayed()
  }

  private fun profileScrollPosition(): Float =
      composeTestRule
          .onNode(hasScrollAction())
          .fetchSemanticsNode()
          .config[SemanticsProperties.VerticalScrollAxisRange]
          .value()

  private fun assertBottomBarHidden() {
    composeTestRule.onNodeWithTag(BottomBarTags.BAR).assertDoesNotExist()
  }

  private fun assertEndsAboveBottomBar(screenTag: String) {
    val content = composeTestRule.onNodeWithTag(screenTag).getBoundsInRoot()
    val bar = composeTestRule.onNodeWithTag(BottomBarTags.BAR).getBoundsInRoot()
    assertTrue(content.bottom <= bar.top)
  }

  private fun openSettings() {
    openProfile()
    composeTestRule.onNodeWithTag(ProfileScreenTags.SETTINGS_BUTTON).performClick()
    composeTestRule.onNodeWithTag(SettingsScreenTags.SCREEN).assertIsDisplayed()
  }

  @Test
  fun showsLoadingUntilSessionCheckCompletes() {
    val gate = CompletableDeferred<User?>()
    setContent(FakeAuthRepository(currentUserGate = gate))

    composeTestRule.onNodeWithTag(AppNavHostTags.LOADING).assertIsDisplayed()

    gate.complete(null)
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag(SignInScreenTags.SCREEN).assertIsDisplayed()
  }

  @Test
  fun persistedUser_startsOnBrowse() {
    setContent(FakeAuthRepository(currentUser = user))

    composeTestRule.onNodeWithTag(BrowseScreenTags.SCREEN).assertIsDisplayed()
  }

  @Test
  @Config(sdk = [33])
  fun browse_asksForNotificationsWhenNotAskedYet() {
    notificationPermissionStore.asked = false
    setContent(FakeAuthRepository(currentUser = user))

    composeTestRule.onNodeWithTag(NotificationPermissionTags.DIALOG).assertIsDisplayed()
  }

  @Test
  fun offlineBannerFollowsConnectivityAcrossScreens() {
    setContent(FakeAuthRepository(currentUser = user))
    composeTestRule.onNodeWithTag(AppNavHostTags.OFFLINE_BANNER).assertDoesNotExist()

    composeTestRule.runOnIdle { connectivity.isOnline.value = false }
    val banner = composeTestRule.onNodeWithTag(AppNavHostTags.OFFLINE_BANNER)
    banner.assertIsDisplayed().assertTextEquals(context.getString(R.string.offline_banner))
    assertTrue(
        banner.getBoundsInRoot().bottom <=
            composeTestRule.onNodeWithTag(BrowseScreenTags.SCREEN).getBoundsInRoot().top
    )

    openProfile()
    banner.assertIsDisplayed()
    composeTestRule.onNodeWithTag(ProfileScreenTags.SETTINGS_BUTTON).performClick()
    composeTestRule.onNodeWithTag(SettingsScreenTags.SCREEN).assertIsDisplayed()
    banner.assertIsDisplayed()

    composeTestRule.runOnIdle { connectivity.isOnline.value = true }
    banner.assertDoesNotExist()
  }

  @Test
  fun offlineBannerIsShownDuringLoadingAndOnSignIn() {
    val gate = CompletableDeferred<User?>()
    connectivity.isOnline.value = false
    setContent(FakeAuthRepository(currentUserGate = gate))

    composeTestRule.onNodeWithTag(AppNavHostTags.LOADING).assertIsDisplayed()
    composeTestRule.onNodeWithTag(AppNavHostTags.OFFLINE_BANNER).assertIsDisplayed()
    gate.complete(null)
    composeTestRule.onNodeWithTag(SignInScreenTags.SCREEN).assertIsDisplayed()
    composeTestRule.onNodeWithTag(AppNavHostTags.OFFLINE_BANNER).assertIsDisplayed()
  }

  @Test
  fun browse_showsTheListingsFromTheListingRepository() {
    listingRepository.allListings =
        listOf(
            ItemListing(ListingCategory.ITEM_TOOLS, 8.0, "Bosch drill set", "", listingId = "drill")
        )
    setContent(FakeAuthRepository(currentUser = user))

    composeTestRule.onNodeWithTag(BrowseScreenTags.SCREEN).assertIsDisplayed()
    composeTestRule.onNodeWithText("Bosch drill set").assertIsDisplayed()
    // The fake answers at once, so the first load is over when the resume reload comes.
    assertEquals(2, listingRepository.getAllListingsCalls)
  }

  @Test
  fun sessionCheckOffline_offersRetryInsteadOfSignIn() {
    setContent(
        FakeAuthRepository(currentUser = user, currentUserError = UnknownHostException("offline"))
    )

    composeTestRule.onNodeWithTag(AppNavHostTags.SESSION_ERROR).assertIsDisplayed()
    composeTestRule.onNodeWithTag(SignInScreenTags.SCREEN).assertDoesNotExist()
  }

  @Test
  fun sessionCheckOffline_retryOnceOnline_startsOnBrowse() {
    val repository =
        FakeAuthRepository(currentUser = user, currentUserError = UnknownHostException("offline"))
    setContent(repository)
    composeTestRule.onNodeWithTag(AppNavHostTags.SESSION_ERROR).assertIsDisplayed()

    repository.currentUserError = null
    composeTestRule.onNodeWithTag(AppNavHostTags.SESSION_RETRY).performClick()

    composeTestRule.onNodeWithTag(BrowseScreenTags.SCREEN).assertIsDisplayed()
  }

  // Coming back to the app after turning the connection on must not need a tap on Retry.
  @Test
  fun sessionCheckOffline_retriesWhenTheAppResumes() {
    val repository =
        FakeAuthRepository(currentUser = user, currentUserError = UnknownHostException("offline"))
    val lifecycleOwner = ManualLifecycleOwner()
    setContent(repository, lifecycleOwner)
    composeTestRule.onNodeWithTag(AppNavHostTags.SESSION_ERROR).assertIsDisplayed()

    repository.currentUserError = null
    composeTestRule.runOnIdle { lifecycleOwner.registry.currentState = Lifecycle.State.STARTED }
    composeTestRule.runOnIdle { lifecycleOwner.registry.currentState = Lifecycle.State.RESUMED }

    composeTestRule.onNodeWithTag(BrowseScreenTags.SCREEN).assertIsDisplayed()
  }

  @Test
  fun sessionCheckOffline_resumingWhileStillOfflineKeepsTheRetryOffer() {
    val repository =
        FakeAuthRepository(currentUser = user, currentUserError = UnknownHostException("offline"))
    val lifecycleOwner = ManualLifecycleOwner()
    setContent(repository, lifecycleOwner)

    composeTestRule.runOnIdle { lifecycleOwner.registry.currentState = Lifecycle.State.STARTED }
    composeTestRule.runOnIdle { lifecycleOwner.registry.currentState = Lifecycle.State.RESUMED }

    composeTestRule.onNodeWithTag(AppNavHostTags.SESSION_ERROR).assertIsDisplayed()
    composeTestRule.onNodeWithTag(SignInScreenTags.SCREEN).assertDoesNotExist()
  }

  @Test
  fun profile_showsTheUsersListingsInTheToolbox() {
    listingRepository.myListings =
        listOf(
            ItemListing(ListingCategory.ITEM_TOOLS, 8.0, "Bosch drill set", "", listingId = "drill")
        )
    setContent(FakeAuthRepository(currentUser = user))
    openProfile()

    composeTestRule.onNodeWithTag(ToolboxCardTags.LISTING_ROW).assertIsDisplayed()
    composeTestRule.onNodeWithText("Bosch drill set").assertIsDisplayed()
  }

  private fun manyListings() =
      List(30) {
        ItemListing(ListingCategory.ITEM_TOOLS, 8.0, "Listing $it", "", listingId = "listing-$it")
      }

  @Config(qualifiers = "h900dp")
  @Test
  fun profile_staysFixedWhileTheToolboxScrolls() {
    listingRepository.myListings = manyListings()
    setContent(FakeAuthRepository(currentUser = user))
    openProfile()
    val editButton = composeTestRule.onNodeWithTag(ProfileScreenTags.EDIT_PROFILE_BUTTON)
    val editBounds = editButton.getBoundsInRoot()
    composeTestRule.onNodeWithText("Listing 0").assertIsDisplayed()

    composeTestRule.onNodeWithTag(ToolboxCardTags.LISTINGS).performTouchInput { swipeUp() }

    composeTestRule.onNodeWithText("Listing 0").assertDoesNotExist()
    editButton.assertIsDisplayed()
    assertEquals(editBounds, editButton.getBoundsInRoot())
    composeTestRule.onNodeWithTag(ProfileScreenTags.SETTINGS_BUTTON).assertIsDisplayed()
  }

  @Config(qualifiers = "h900dp")
  @Test
  fun switchingTabs_keepsTheToolboxScrollPosition() {
    listingRepository.myListings = manyListings()
    setContent(FakeAuthRepository(currentUser = user))
    openProfile()
    composeTestRule
        .onNodeWithTag(ToolboxCardTags.LISTINGS)
        .performScrollToNode(hasText("Listing 29"))

    openBrowse()
    openProfile()

    composeTestRule.onNodeWithText("Listing 29").assertIsDisplayed()
  }

  @Test
  fun toolbox_showsAListingPublishedSinceProfileWasLastOpen() {
    setContent(FakeAuthRepository(currentUser = user))
    openProfile()
    composeTestRule.onNodeWithTag(ToolboxCardTags.LISTING_ROW).assertDoesNotExist()

    openCreateListing()
    listingRepository.myListings =
        listOf(
            ItemListing(
                ListingCategory.ITEM_TOOLS,
                5.0,
                "Bosch drill set",
                "Works well",
                listingId = "drill",
            )
        )
    publishListing("Bosch drill set")
    composeTestRule.onNodeWithTag(BrowseScreenTags.SCREEN).assertIsDisplayed()

    openProfile()
    composeTestRule.onNodeWithTag(ToolboxCardTags.LISTING_ROW).assertIsDisplayed()
  }

  @Test
  fun createListing_offline_isKeptAsADraft_withAMessage_andOpensBrowse() {
    connectivity.isOnline.value = false
    setContent(FakeAuthRepository(currentUser = user))
    openCreateListing()

    publishListing("Bosch drill set")

    composeTestRule.onNodeWithTag(BrowseScreenTags.SCREEN).assertIsDisplayed()
    composeTestRule
        .onNodeWithText(context.getString(R.string.listing_saved_offline))
        .assertIsDisplayed()
    assertEquals("Bosch drill set", pendingQueue.pending.value.single().listing.title)
    assertTrue(listingRepository.allListings.isEmpty())
  }

  private suspend fun keepDraft(id: String, title: String) {
    pendingQueue.enqueue(
        id,
        // Every listing needs a photo, or the sync removes the draft instead of publishing it.
        ServiceListing(
            ListingCategory.SERVICE_TUTORING,
            25.0,
            title,
            "One-hour session",
            imagePaths = listOf("listings/uid/$id/images/0"),
        ),
    )
  }

  private fun draftsPublishedMessage(count: Int) =
      context.resources.getQuantityString(R.plurals.listing_drafts_published, count, count)

  private fun draftsFailedMessage(count: Int) =
      context.resources.getQuantityString(R.plurals.listing_drafts_failed, count, count)

  @Test
  fun draftsKeptOffline_arePublishedWhenTheAppStartsOnline_withAMessage() {
    runBlocking {
      keepDraft("d1", "Math tutoring")
      keepDraft("d2", "Physics tutoring")
    }
    setContent(FakeAuthRepository(currentUser = user))

    composeTestRule.waitUntil {
      composeTestRule
          .onAllNodesWithText(draftsPublishedMessage(2))
          .fetchSemanticsNodes()
          .isNotEmpty()
    }
    assertEquals("2 listings created offline were published.", draftsPublishedMessage(2))
    assertEquals(listOf("d1", "d2"), listingRepository.publishedListingIds)
    assertTrue(pendingQueue.pending.value.isEmpty())
  }

  @Test
  fun draftKeptOffline_isPublishedWhenTheConnectionReturns_withAMessage() {
    connectivity.isOnline.value = false
    runBlocking { keepDraft("d1", "Math tutoring") }
    setContent(FakeAuthRepository(currentUser = user))
    composeTestRule.onNodeWithTag(BrowseScreenTags.SCREEN).assertIsDisplayed()
    assertTrue(listingRepository.publishedListingIds.isEmpty())

    connectivity.isOnline.value = true

    composeTestRule.waitUntil {
      composeTestRule
          .onAllNodesWithText("Your listing created offline was published.")
          .fetchSemanticsNodes()
          .isNotEmpty()
    }
    assertEquals(listOf("d1"), listingRepository.publishedListingIds)
    assertTrue(pendingQueue.pending.value.isEmpty())
  }

  @Test
  fun draftThatCannotBePublished_staysOnTheDevice_withAMessage() {
    runBlocking { keepDraft("d1", "Math tutoring") }
    listingRepository.failingPublishIds += "d1"
    setContent(FakeAuthRepository(currentUser = user))

    val message = "A listing created offline couldn’t be published. We’ll try again later."
    composeTestRule.waitUntil {
      composeTestRule.onAllNodesWithText(message).fetchSemanticsNodes().isNotEmpty()
    }
    assertEquals(message, draftsFailedMessage(1))
    assertEquals(listOf("d1"), pendingQueue.pending.value.map { it.id })
    assertTrue(listingRepository.publishedListingIds.isEmpty())
  }

  @Test
  fun draftTheRulesRefuse_isKeptAsRefused_withAMessagePointingToTheToolbox() {
    runBlocking { keepDraft("d1", "Math tutoring") }
    listingRepository.refusedPublishIds += "d1"
    setContent(FakeAuthRepository(currentUser = user))

    val message =
        "A listing created offline was refused and won’t be published. " +
            "You can delete it from your Toolbox."
    composeTestRule.waitUntil {
      composeTestRule.onAllNodesWithText(message).fetchSemanticsNodes().isNotEmpty()
    }
    assertEquals(
        message,
        context.resources.getQuantityString(R.plurals.listing_drafts_refused, 1, 1),
    )
    assertTrue(pendingQueue.pending.value.single().isRefused)
    assertTrue(listingRepository.publishedListingIds.isEmpty())
  }

  @Test
  fun draftsPartlyPublished_tellBothOutcomesInOneMessage() {
    runBlocking {
      keepDraft("d1", "Math tutoring")
      keepDraft("d2", "Physics tutoring")
      keepDraft("d3", "Chemistry tutoring")
    }
    listingRepository.failingPublishIds += setOf("d2", "d3")
    setContent(FakeAuthRepository(currentUser = user))

    val message = "${draftsPublishedMessage(1)} ${draftsFailedMessage(2)}"
    composeTestRule.waitUntil {
      composeTestRule.onAllNodesWithText(message).fetchSemanticsNodes().isNotEmpty()
    }
    assertEquals(
        "Your listing created offline was published. 2 listings created offline couldn’t be " +
            "published. We’ll try again later.",
        message,
    )
    assertEquals(listOf("d2", "d3"), pendingQueue.pending.value.map { it.id })
  }

  @Test
  fun draftsOfAnUnverifiedUser_areNotPublished() {
    runBlocking { keepDraft("d1", "Math tutoring") }
    setContent(
        FakeAuthRepository(
            currentUser = unverifiedUser,
            refreshUserResult = Result.success(unverifiedUser),
        )
    )

    composeTestRule.onNodeWithTag(VerifyEmailScreenTags.SCREEN).assertIsDisplayed()
    composeTestRule.waitForIdle()
    assertTrue(listingRepository.publishedListingIds.isEmpty())
    assertEquals(listOf("d1"), pendingQueue.pending.value.map { it.id })
    composeTestRule.onNodeWithText(draftsPublishedMessage(1)).assertDoesNotExist()
  }

  @Test
  fun profileEditKeptOffline_isSavedWhenTheAppStartsOnline_withAMessage() {
    pendingProfileEdits.edits.value = listOf(PendingProfileEdit(user.uid, "Queued bio"))
    setContent(FakeAuthRepository(currentUser = user))

    val message = context.getString(R.string.profile_edit_synced)
    composeTestRule.waitUntil {
      composeTestRule.onAllNodesWithText(message).fetchSemanticsNodes().isNotEmpty()
    }
    assertEquals("Queued bio", profileRepository.profileUpdates.last().bio)
    assertTrue(pendingProfileEdits.edits.value.isEmpty())
  }

  @Test
  fun profileEditThatCannotBeSaved_staysOnTheDevice_withAMessage() {
    val edit = PendingProfileEdit(user.uid, "Queued bio", removePhoto = true)
    pendingProfileEdits.edits.value = listOf(edit)
    profileRepository.removeFailure = IOException("Network down")
    setContent(FakeAuthRepository(currentUser = user))

    val message = context.getString(R.string.profile_edit_sync_failed)
    composeTestRule.waitUntil {
      composeTestRule.onAllNodesWithText(message).fetchSemanticsNodes().isNotEmpty()
    }
    assertEquals(listOf(edit), pendingProfileEdits.edits.value)
  }

  @Test
  fun noPersistedUser_startsOnSignIn() {
    setContent(FakeAuthRepository(currentUser = null))

    composeTestRule.onNodeWithTag(SignInScreenTags.SCREEN).assertIsDisplayed()
  }

  /** Sends [composeView] a navigation bar inset, and a keyboard inset when [keyboard] is set. */
  private fun sendInsets(navigationBar: Dp, keyboard: Dp? = null) {
    val px = { dp: Dp -> with(composeTestRule.density) { dp.roundToPx() } }
    val insets =
        WindowInsetsCompat.Builder()
            .setInsets(
                WindowInsetsCompat.Type.navigationBars(),
                Insets.of(0, 0, 0, px(navigationBar)),
            )
            .setVisible(WindowInsetsCompat.Type.navigationBars(), true)
    // The keyboard's inset includes the navigation bar it covers, as on a device.
    keyboard?.let {
      insets
          .setInsets(WindowInsetsCompat.Type.ime(), Insets.of(0, 0, 0, px(it)))
          .setVisible(WindowInsetsCompat.Type.ime(), true)
    }
    // Straight to the Compose view: the test activity's window fits system windows, so an inset
    // sent to it would never reach Compose.
    composeTestRule.runOnUiThread {
      ViewCompat.dispatchApplyWindowInsets(composeView, insets.build())
    }
    composeTestRule.waitForIdle()
  }

  @Test
  @Config(qualifiers = "w412dp-h924dp")
  fun signIn_keyboardLeavesTheTaglineInPlaceAboveTheNavigationBar() {
    // In the real app the keyboard only arrives as an inset: edge-to-edge keeps the window and
    // the Scaffold full size, so the sign-in page keeps its height and the tagline does not move.
    setContent(FakeAuthRepository(currentUser = null))
    val tagline = composeTestRule.onNodeWithText(context.getString(R.string.auth_reassurance))
    val keyboard = 300.dp
    sendInsets(navigationBar = 48.dp)
    val before = tagline.getUnclippedBoundsInRoot()

    sendInsets(navigationBar = 48.dp, keyboard = keyboard)

    assertEquals(before, tagline.getUnclippedBoundsInRoot())
    // Scrolled to, it ends right on the keyboard: the navigation bar is not counted twice.
    tagline.performScrollTo()
    val windowBottom = composeTestRule.onRoot().getUnclippedBoundsInRoot().bottom
    assertEquals(
        (windowBottom - keyboard).value,
        tagline.getUnclippedBoundsInRoot().bottom.value,
        1f,
    )
  }

  @Test
  fun signIn_tappingOutsideDismissesFocusWithoutBlockingControls() {
    setContent(FakeAuthRepository())
    val email = composeTestRule.onNodeWithTag(SignInScreenTags.EMAIL_FIELD)
    val password = composeTestRule.onNodeWithTag(SignInScreenTags.PASSWORD_FIELD)

    email.performTouchInput { click() }.assertIsFocused()
    email.performTouchInput { click() }.assertIsFocused()
    password.performTouchInput { click() }.assertIsFocused()
    email.assertIsNotFocused()

    composeTestRule.onNodeWithTag(SignInScreenTags.SCREEN).performTouchInput {
      click(Offset(4f, 4f))
    }
    password.assertIsNotFocused()

    email.performTouchInput { click() }.assertIsFocused()
    composeTestRule.onNodeWithTag(SignInScreenTags.FORGOT_PASSWORD_LINK).performTouchInput {
      click()
    }
    composeTestRule.onNodeWithTag(ForgotPasswordScreenTags.SCREEN).assertIsDisplayed()
  }

  @Test
  fun signIn_dragAndLongPressOutsideKeepFocus() {
    setContent(FakeAuthRepository())
    val email = composeTestRule.onNodeWithTag(SignInScreenTags.EMAIL_FIELD)
    val screen = composeTestRule.onNodeWithTag(SignInScreenTags.SCREEN)
    email.performTouchInput { click() }.assertIsFocused()

    screen.performTouchInput {
      down(Offset(4f, 4f))
      moveTo(Offset(100f, 4f))
      up()
    }
    email.assertIsFocused()

    screen.performTouchInput { longClick(Offset(4f, 4f)) }
    email.assertIsFocused()
  }

  @Test
  fun signIn_multiTouchOutsideKeepsFocus() {
    setContent(FakeAuthRepository())
    val email = composeTestRule.onNodeWithTag(SignInScreenTags.EMAIL_FIELD)
    email.performTouchInput { click() }.assertIsFocused()

    composeTestRule.onNodeWithTag(SignInScreenTags.SCREEN).performTouchInput {
      down(0, Offset(4f, 4f))
      down(1, Offset(24f, 4f))
      up(1)
      up(0)
    }
    email.assertIsFocused()
  }

  @Test
  fun browse_tappingOutsideDismissesFocusAndFilterStillOpens() {
    setContent(FakeAuthRepository(currentUser = user))
    val search = composeTestRule.onNodeWithTag(BrowseScreenTags.SEARCH_FIELD)

    search.performTouchInput { click() }.assertIsFocused()
    composeTestRule.onNodeWithTag(BrowseScreenTags.HEADER).performTouchInput { click() }
    search.assertIsNotFocused()

    search.performTouchInput { click() }.assertIsFocused()
    composeTestRule.onNodeWithTag(BrowseScreenTags.FILTER_BUTTON).performTouchInput { click() }
    search.assertIsNotFocused()
    composeTestRule.onNodeWithTag(BrowseScreenTags.FILTER_SHEET).assertIsDisplayed()
  }

  @Test
  fun signIn_navigatesToBrowse() {
    val repository = FakeAuthRepository(currentUser = null, signInResult = Result.success(user))
    setContent(repository)

    composeTestRule.onNodeWithTag(SignInScreenTags.EMAIL_FIELD).performTextInput("ada@epfl.ch")
    composeTestRule.onNodeWithTag(SignInScreenTags.PASSWORD_FIELD).performTextInput("secret1")
    composeTestRule.onNodeWithTag(SignInScreenTags.SIGN_IN_BUTTON).performClick()

    composeTestRule.onNodeWithTag(BrowseScreenTags.SCREEN).assertIsDisplayed()
  }

  @Test
  fun wrongCredentials_stayOnSignInWithError() {
    val repository =
        FakeAuthRepository(
            currentUser = null,
            signInResult = Result.failure(AppException(AppError.INVALID_CREDENTIALS)),
        )
    setContent(repository)

    composeTestRule.onNodeWithTag(SignInScreenTags.EMAIL_FIELD).performTextInput("ada@epfl.ch")
    composeTestRule.onNodeWithTag(SignInScreenTags.PASSWORD_FIELD).performTextInput("wrong")
    composeTestRule.onNodeWithTag(SignInScreenTags.SIGN_IN_BUTTON).performClick()

    composeTestRule
        .onNodeWithTag(SignInScreenTags.ERROR_MESSAGE)
        .assertTextEquals(context.getString(R.string.error_invalid_credentials))
    composeTestRule.onNodeWithTag(SignInScreenTags.SCREEN).assertIsDisplayed()
  }

  @Test
  fun createAccountLink_opensCreateAccountAndBackReturnsToSignIn() {
    setContent(FakeAuthRepository(currentUser = null))

    composeTestRule.onNodeWithTag(SignInScreenTags.CREATE_ACCOUNT_LINK).performClick()
    composeTestRule.onNodeWithTag(CreateAccountScreenTags.SCREEN).assertIsDisplayed()

    composeTestRule.onNodeWithTag(CreateAccountScreenTags.BACK_BUTTON).performClick()
    composeTestRule.onNodeWithTag(SignInScreenTags.SCREEN).assertIsDisplayed()
  }

  private val signInFailure = Result.failure<User>(AppException(AppError.INVALID_CREDENTIALS))
  private val signUpFailure = Result.failure<User>(AppException(AppError.EMAIL_ALREADY_IN_USE))

  private fun failingAuthRepository() =
      FakeAuthRepository(
          currentUser = null,
          signInResult = signInFailure,
          signUpResult = signUpFailure,
      )

  private fun submitSignIn() {
    composeTestRule.onNodeWithTag(SignInScreenTags.EMAIL_FIELD).performTextInput("ada@epfl.ch")
    composeTestRule.onNodeWithTag(SignInScreenTags.PASSWORD_FIELD).performTextInput("wrong")
    composeTestRule.onNodeWithTag(SignInScreenTags.SIGN_IN_BUTTON).performClick()
  }

  private fun failSignIn() {
    submitSignIn()
    composeTestRule
        .onNodeWithTag(SignInScreenTags.ERROR_MESSAGE)
        .assertTextEquals(context.getString(R.string.error_invalid_credentials))
  }

  /** Opens Create account and submits a valid form, so the repository is reached. */
  private fun submitSignUp() {
    composeTestRule.onNodeWithTag(SignInScreenTags.CREATE_ACCOUNT_LINK).performClick()
    composeTestRule
        .onNodeWithTag(CreateAccountScreenTags.USERNAME_FIELD)
        .performTextInput("ada_lovelace")
    composeTestRule
        .onNodeWithTag(CreateAccountScreenTags.EMAIL_FIELD)
        .performTextInput("ada@epfl.ch")
    composeTestRule
        .onNodeWithTag(CreateAccountScreenTags.PASSWORD_FIELD)
        .performTextInput("secret12")
    composeTestRule
        .onNodeWithTag(CreateAccountScreenTags.CONFIRM_PASSWORD_FIELD)
        .performTextInput("secret12")
    composeTestRule
        .onNodeWithTag(CreateAccountScreenTags.CREATE_BUTTON)
        .performScrollTo()
        .performClick()
  }

  private fun assertSignUpErrorShown() {
    composeTestRule
        .onNodeWithTag(CreateAccountScreenTags.ERROR_MESSAGE)
        .performScrollTo()
        .assertTextEquals(context.getString(R.string.error_email_already_in_use))
  }

  private fun failSignUp() {
    submitSignUp()
    assertSignUpErrorShown()
  }

  private fun assertOnSignInWithoutError() {
    composeTestRule.onNodeWithTag(SignInScreenTags.SCREEN).assertIsDisplayed()
    composeTestRule.onNodeWithTag(SignInScreenTags.ERROR_MESSAGE).assertDoesNotExist()
  }

  @Test
  fun failedSignIn_thenCreateAccountLink_opensCreateAccountWithoutTheError() {
    val viewModel = setContent(failingAuthRepository())
    failSignIn()

    composeTestRule.onNodeWithTag(SignInScreenTags.CREATE_ACCOUNT_LINK).performClick()

    composeTestRule.onNodeWithTag(CreateAccountScreenTags.SCREEN).assertIsDisplayed()
    composeTestRule.onNodeWithTag(CreateAccountScreenTags.ERROR_MESSAGE).assertDoesNotExist()
    assertNull(viewModel.uiState.value.error)
  }

  @Test
  fun failedSignUp_thenBackArrow_returnsToSignInWithoutTheError() {
    setContent(failingAuthRepository())
    failSignUp()

    composeTestRule.onNodeWithTag(CreateAccountScreenTags.BACK_BUTTON).performClick()

    assertOnSignInWithoutError()
  }

  @Test
  fun failedSignUp_thenCancel_returnsToSignInWithoutTheError() {
    setContent(failingAuthRepository())
    failSignUp()

    composeTestRule.onNodeWithTag(CreateAccountScreenTags.CANCEL_BUTTON).performClick()

    assertOnSignInWithoutError()
  }

  @Test
  fun failedSignUp_thenSystemBack_returnsToSignInWithoutTheError() {
    setContent(failingAuthRepository())
    failSignUp()

    Espresso.pressBack()

    assertOnSignInWithoutError()
    assertEquals(Routes.SIGN_IN, navController.currentBackStackEntry?.destination?.route)
    assertNull(navController.previousBackStackEntry)
  }

  @Test
  fun pendingSignUp_disablesBackArrowAndCancel() {
    val gate = CompletableDeferred<Result<User>>()
    setContent(FakeAuthRepository(currentUser = null, signUpGate = gate))
    submitSignUp()

    composeTestRule.onNodeWithTag(CreateAccountScreenTags.BACK_BUTTON).assertIsNotEnabled()
    composeTestRule
        .onNodeWithTag(CreateAccountScreenTags.CANCEL_BUTTON)
        .performScrollTo()
        .assertIsNotEnabled()

    gate.complete(signUpFailure)
    composeTestRule.waitForIdle()

    composeTestRule.onNodeWithTag(CreateAccountScreenTags.BACK_BUTTON).assertIsEnabled()
    composeTestRule.onNodeWithTag(CreateAccountScreenTags.CANCEL_BUTTON).assertIsEnabled()
  }

  @Test
  fun pendingSignUp_systemBackStaysOnCreateAccountAndTheErrorShowsThere() {
    val gate = CompletableDeferred<Result<User>>()
    setContent(FakeAuthRepository(currentUser = null, signUpGate = gate))
    submitSignUp()

    Espresso.pressBack()
    gate.complete(signUpFailure)
    composeTestRule.waitForIdle()

    assertEquals(Routes.CREATE_ACCOUNT, navController.currentBackStackEntry?.destination?.route)
    assertSignUpErrorShown()
  }

  @Test
  fun pendingSignIn_disablesCreateAccountLink() {
    val gate = CompletableDeferred<Result<User>>()
    setContent(FakeAuthRepository(currentUser = null, signInGate = gate))
    submitSignIn()

    composeTestRule.onNodeWithTag(SignInScreenTags.CREATE_ACCOUNT_LINK).assertIsNotEnabled()

    gate.complete(signInFailure)
    composeTestRule.waitForIdle()

    composeTestRule.onNodeWithTag(SignInScreenTags.CREATE_ACCOUNT_LINK).assertIsEnabled()
    composeTestRule
        .onNodeWithTag(SignInScreenTags.ERROR_MESSAGE)
        .assertTextEquals(context.getString(R.string.error_invalid_credentials))
  }

  @Test
  fun failedSignIn_errorSurvivesRotation() {
    val repository = failingAuthRepository()
    restoreSavedState(before = repository, keptAuthViewModel = AuthViewModel(repository)) {
      failSignIn()
    }

    composeTestRule.onNodeWithTag(SignInScreenTags.SCREEN).assertIsDisplayed()
    composeTestRule
        .onNodeWithTag(SignInScreenTags.ERROR_MESSAGE)
        .assertTextEquals(context.getString(R.string.error_invalid_credentials))
  }

  @Test
  fun signIn_removesAuthScreensFromBackStack() {
    val repository = FakeAuthRepository(currentUser = null, signInResult = Result.success(user))
    val viewModel = AuthViewModel(repository)
    composeTestRule.setContent {
      navController = rememberNavController()
      AppNavHost(
          authViewModel = viewModel,
          authRepository = repository,
          profileRepository = profileRepository,
          listingRepository = listingRepository,
          photoStorage = photoStorage,
          editPhotoStorage = editPhotoStorage,
          chatRepository = chatRepository,
          bookingRepository = bookingRepository,
          reviewRepository = reviewRepository,
          trustSummaryRepository = trustSummaryRepository,
          locationRepository = locationRepository,
          placeNameRepository = FakePlaceNameRepository(),
          connectivityRepository = FakeConnectivityRepository(),
          photoOutbox = FakePhotoOutbox(),
          pendingListingQueue = FakePendingListingQueue(),
          profilePhotoCache = FakeProfilePhotoCache(),
          pendingProfileEdits = FakePendingProfileEditStore(),
          toolboxSyncLog = FakeToolboxSyncLog(),
          safetyRepository = safetyRepository,
          notificationPermissionStore = notificationPermissionStore,
          navController = navController,
          listingsMap = mapStandIn,
      )
    }

    composeTestRule.onNodeWithTag(SignInScreenTags.CREATE_ACCOUNT_LINK).performClick()
    composeTestRule.onNodeWithTag(CreateAccountScreenTags.SCREEN).assertIsDisplayed()
    viewModel.signIn("ada@epfl.ch", "secret1")
    composeTestRule.waitForIdle()

    assertEquals(Routes.BROWSE, navController.currentBackStackEntry?.destination?.route)
    assertNull(navController.previousBackStackEntry)
  }

  @Test
  fun editListingRoute_loadsTheListing_andSavingReturnsToTheScreenBefore() {
    listingRepository.myListings =
        listOf(
            ItemListing(
                listingId = "drill",
                ownerUid = user.uid,
                category = ListingCategory.ITEM_TOOLS,
                price = 12.0,
                title = "Bosch drill",
                description = "Cordless",
                imagePaths = listOf("listings/uid-ada/drill/images/0"),
            )
        )
    setContent(FakeAuthRepository(currentUser = user))
    openProfile()

    composeTestRule.runOnUiThread { navController.navigate(Routes.editListing("drill")) }
    composeTestRule.onNodeWithTag(EditListingScreenTags.SCREEN).assertIsDisplayed()
    assertBottomBarHidden()
    composeTestRule
        .onNodeWithTag(CreateListingScreenTags.TITLE_FIELD)
        .assertTextContains("Bosch drill")

    composeTestRule.onNodeWithTag(CreateListingScreenTags.TITLE_FIELD).performTextClearance()
    composeTestRule
        .onNodeWithTag(CreateListingScreenTags.TITLE_FIELD)
        .performTextInput("Bosch drill set")
    composeTestRule
        .onNodeWithTag(EditListingScreenTags.SAVE_BUTTON)
        .performScrollTo()
        .performClick()

    composeTestRule.onNodeWithTag(ProfileScreenTags.SCREEN).assertIsDisplayed()
    assertEquals("Bosch drill set", listingRepository.updatedListings.single().title)
  }

  @Test
  fun editListingRoute_backReturnsWithoutSaving() {
    listingRepository.myListings =
        listOf(
            ServiceListing(
                listingId = "tutoring",
                ownerUid = user.uid,
                category = ListingCategory.SERVICE_TUTORING,
                price = 25.0,
                title = "Math tutoring",
                description = "One hour",
            )
        )
    setContent(FakeAuthRepository(currentUser = user))
    openProfile()

    composeTestRule.runOnUiThread { navController.navigate(Routes.editListing("tutoring")) }
    composeTestRule.onNodeWithTag(EditListingScreenTags.BACK_BUTTON).performClick()

    composeTestRule.onNodeWithTag(ProfileScreenTags.SCREEN).assertIsDisplayed()
    assertTrue(listingRepository.updatedListings.isEmpty())
  }

  /** A listing another user offers, so Browse shows it to the signed-in user. */
  private val gracesDrill =
      ItemListing(
          listingId = "drill",
          ownerUid = "uid-grace",
          category = ListingCategory.ITEM_TOOLS,
          price = 8.0,
          title = "Bosch drill set",
          description = "Cordless",
      )

  /** The signed-in user's drill, with the photo an edit needs to be saved. */
  private val ownDrillWithAPhoto =
      gracesDrill.copy(ownerUid = user.uid, imagePaths = listOf("listings/uid-ada/drill/images/0"))

  private fun assertOnListingDetail(title: String) {
    composeTestRule.onNodeWithTag(ListingDetailScreenTags.SCREEN).assertIsDisplayed()
    composeTestRule.onNodeWithTag(ListingDetailScreenTags.TITLE).assertTextEquals(title)
  }

  @Test
  fun browseCard_opensTheListingDetail_andBackReturnsToBrowse() {
    listingRepository.allListings = listOf(gracesDrill)
    setContent(FakeAuthRepository(currentUser = user))

    composeTestRule.onNodeWithTag(BrowseScreenTags.LISTING_CARD).performClick()

    assertOnListingDetail("Bosch drill set")
    assertCurrentRoute(Routes.LISTING_DETAIL, Routes.LISTING_ID, "drill")
    assertBottomBarHidden()
    composeTestRule.onNodeWithTag(ListingDetailScreenTags.BACK_BUTTON).performClick()
    composeTestRule.onNodeWithTag(BrowseScreenTags.SCREEN).assertIsDisplayed()
  }

  @Test
  fun listingDetail_lenderOpensTheirProfile_whoseListingOpensItsDetail() {
    listingRepository.allListings = listOf(gracesDrill)
    setContent(FakeAuthRepository(currentUser = user))
    composeTestRule.onNodeWithTag(BrowseScreenTags.LISTING_CARD).performClick()

    composeTestRule.onNodeWithTag(ListingDetailScreenTags.LENDER).performScrollTo().performClick()

    composeTestRule.onNodeWithTag(LenderProfileScreenTags.SCREEN).assertIsDisplayed()
    assertCurrentRoute(Routes.LENDER_PROFILE, Routes.LENDER_UID, "uid-grace")
    assertBottomBarHidden()
    composeTestRule
        .onNodeWithTag(LenderProfileScreenTags.SCREEN)
        .performScrollToNode(hasTestTag(LenderProfileScreenTags.listing("drill")))
    composeTestRule.onNodeWithTag(LenderProfileScreenTags.listing("drill")).performClick()
    assertOnListingDetail("Bosch drill set")

    // Back walks the same way: lender profile, the first detail, then Browse.
    composeTestRule.onNodeWithTag(ListingDetailScreenTags.BACK_BUTTON).performClick()
    composeTestRule.onNodeWithTag(LenderProfileScreenTags.SCREEN).assertIsDisplayed()
    composeTestRule.onNodeWithTag(LenderProfileScreenTags.BACK_BUTTON).performClick()
    assertOnListingDetail("Bosch drill set")
    composeTestRule.onNodeWithTag(ListingDetailScreenTags.BACK_BUTTON).performClick()
    composeTestRule.onNodeWithTag(BrowseScreenTags.SCREEN).assertIsDisplayed()
  }

  @Test
  fun toolboxRow_opensTheListingDetail_andBackReturnsToProfile() {
    listingRepository.myListings = listOf(gracesDrill.copy(ownerUid = user.uid))
    setContent(FakeAuthRepository(currentUser = user))
    openProfile()

    composeTestRule.onNodeWithTag(ToolboxCardTags.LISTING_ROW).performClick()

    assertOnListingDetail("Bosch drill set")
    composeTestRule.onNodeWithTag(ListingDetailScreenTags.BACK_BUTTON).performClick()
    composeTestRule.onNodeWithTag(ProfileScreenTags.SCREEN).assertIsDisplayed()
  }

  @Test
  fun listingDetail_showsTheSavedChangesAfterEditingTheListing() {
    listingRepository.myListings = listOf(ownDrillWithAPhoto)
    setContent(FakeAuthRepository(currentUser = user))
    openProfile()
    composeTestRule.onNodeWithTag(ToolboxCardTags.LISTING_ROW).performClick()
    assertOnListingDetail("Bosch drill set")

    composeTestRule.onNodeWithTag(ListingDetailScreenTags.EDIT_BUTTON).performClick()
    assertCurrentRoute(Routes.EDIT_LISTING, Routes.LISTING_ID, "drill")
    composeTestRule.onNodeWithTag(CreateListingScreenTags.TITLE_FIELD).performTextClearance()
    composeTestRule
        .onNodeWithTag(CreateListingScreenTags.TITLE_FIELD)
        .performTextInput("Makita drill")
    composeTestRule
        .onNodeWithTag(EditListingScreenTags.SAVE_BUTTON)
        .performScrollTo()
        .performClick()

    assertOnListingDetail("Makita drill")
  }

  @Test
  fun listingDetail_ownerDeletesTheListing_andReturnsToAToolboxWithoutIt() {
    listingRepository.myListings = listOf(gracesDrill.copy(ownerUid = user.uid))
    setContent(FakeAuthRepository(currentUser = user))
    openProfile()
    composeTestRule.onNodeWithTag(ToolboxCardTags.LISTING_ROW).performClick()
    assertOnListingDetail("Bosch drill set")

    composeTestRule.onNodeWithTag(ListingDetailScreenTags.OWNER_MENU_BUTTON).performClick()
    composeTestRule.onNodeWithTag(ListingDetailScreenTags.DELETE_ITEM).performClick()
    composeTestRule.onNodeWithTag(ListingDetailScreenTags.DELETE_CONFIRM).performClick()

    composeTestRule.onNodeWithTag(ProfileScreenTags.SCREEN).assertIsDisplayed()
    assertEquals(listOf("drill"), listingRepository.deletedListingIds)
    composeTestRule.onNodeWithTag(ToolboxCardTags.LISTING_ROW).assertDoesNotExist()
  }

  @Test
  fun listingDetail_ownerDeletesOffline_isToldItWaits_andTheDeleteIsSavedOnceOnline() {
    listingRepository.myListings = listOf(gracesDrill.copy(ownerUid = user.uid))
    connectivity.isOnline.value = false
    setContent(FakeAuthRepository(currentUser = user))
    openProfile()
    composeTestRule.onNodeWithTag(ToolboxCardTags.LISTING_ROW).performClick()
    assertOnListingDetail("Bosch drill set")

    composeTestRule.onNodeWithTag(ListingDetailScreenTags.OWNER_MENU_BUTTON).performClick()
    composeTestRule.onNodeWithTag(ListingDetailScreenTags.DELETE_ITEM).performClick()
    composeTestRule.onNodeWithTag(ListingDetailScreenTags.DELETE_CONFIRM).performClick()

    composeTestRule.onNodeWithTag(ProfileScreenTags.SCREEN).assertIsDisplayed()
    composeTestRule
        .onNodeWithText(context.getString(R.string.listing_deletion_queued))
        .assertIsDisplayed()
    assertTrue(listingRepository.deletedListingIds.isEmpty())

    connectivity.isOnline.value = true

    composeTestRule.waitUntil {
      composeTestRule
          .onAllNodesWithText("Your change made offline was saved.")
          .fetchSemanticsNodes()
          .isNotEmpty()
    }
    assertEquals(listOf("drill"), listingRepository.deletedListingIds)
    assertTrue(pendingQueue.changes.value.isEmpty())
  }

  @Test
  fun editListingOffline_isToldItWaits_andAnEditChangedElsewhereIsDroppedOnceOnline() {
    val drill = ownDrillWithAPhoto
    listingRepository.myListings = listOf(drill)
    connectivity.isOnline.value = false
    setContent(FakeAuthRepository(currentUser = user))
    openProfile()
    composeTestRule.onNodeWithTag(ToolboxCardTags.LISTING_ROW).performClick()
    composeTestRule.onNodeWithTag(ListingDetailScreenTags.EDIT_BUTTON).performClick()
    composeTestRule.onNodeWithTag(CreateListingScreenTags.TITLE_FIELD).performTextClearance()
    composeTestRule
        .onNodeWithTag(CreateListingScreenTags.TITLE_FIELD)
        .performTextInput("Makita drill")
    composeTestRule
        .onNodeWithTag(EditListingScreenTags.SAVE_BUTTON)
        .performScrollTo()
        .performClick()

    assertOnListingDetail("Makita drill")
    composeTestRule
        .onNodeWithText(context.getString(R.string.listing_edit_saved_offline))
        .assertIsDisplayed()

    // Changed on another device meanwhile: the edit must not overwrite it.
    listingRepository.myListings = listOf(drill.copy(title = "Bosch drill, new bits"))
    connectivity.isOnline.value = true

    composeTestRule.waitUntil {
      composeTestRule
          .onAllNodesWithText(
              "A change made offline wasn’t saved because the listing was changed elsewhere."
          )
          .fetchSemanticsNodes()
          .isNotEmpty()
    }
    assertTrue(listingRepository.updatedListings.isEmpty())
    assertTrue(pendingQueue.changes.value.isEmpty())
  }

  @Test
  fun listingDetail_ownerPausesAndResumes_andTheToolboxShowsIt() {
    listingRepository.myListings = listOf(gracesDrill.copy(ownerUid = user.uid))
    setContent(FakeAuthRepository(currentUser = user))
    openProfile()
    composeTestRule
        .onNodeWithTag(ToolboxCardTags.PAUSED_BADGE, useUnmergedTree = true)
        .assertDoesNotExist()

    composeTestRule.onNodeWithTag(ToolboxCardTags.LISTING_ROW).performClick()
    assertOnListingDetail("Bosch drill set")
    composeTestRule.onNodeWithTag(ListingDetailScreenTags.OWNER_MENU_BUTTON).performClick()
    composeTestRule.onNodeWithTag(ListingDetailScreenTags.PAUSE_ITEM).performClick()
    composeTestRule.onNodeWithTag(ListingDetailScreenTags.PAUSED_BADGE).assertIsDisplayed()
    composeTestRule.onNodeWithTag(ListingDetailScreenTags.BACK_BUTTON).performClick()

    // Coming back to the profile reloads the Toolbox, which now shows the pause.
    composeTestRule.onNodeWithTag(ProfileScreenTags.SCREEN).assertIsDisplayed()
    composeTestRule
        .onNodeWithTag(ToolboxCardTags.PAUSED_BADGE, useUnmergedTree = true)
        .assertIsDisplayed()

    composeTestRule.onNodeWithTag(ToolboxCardTags.LISTING_ROW).performClick()
    assertOnListingDetail("Bosch drill set")
    composeTestRule.onNodeWithTag(ListingDetailScreenTags.OWNER_MENU_BUTTON).performClick()
    composeTestRule.onNodeWithTag(ListingDetailScreenTags.RESUME_ITEM).performClick()
    composeTestRule.onNodeWithTag(ListingDetailScreenTags.PAUSED_BADGE).assertDoesNotExist()
    composeTestRule.onNodeWithTag(ListingDetailScreenTags.BACK_BUTTON).performClick()

    composeTestRule.onNodeWithTag(ProfileScreenTags.SCREEN).assertIsDisplayed()
    composeTestRule
        .onNodeWithTag(ToolboxCardTags.PAUSED_BADGE, useUnmergedTree = true)
        .assertDoesNotExist()
    assertEquals(listOf("drill" to true, "drill" to false), listingRepository.pauseCalls)
  }

  @Test
  fun listingDetail_ownerOpensTheBookingRequests_andComesBack() {
    listingRepository.myListings = listOf(gracesDrill.copy(ownerUid = user.uid))
    bookingRepository.listingBookings =
        listOf(
            Booking(
                listingId = "drill",
                renterUid = "uid-grace",
                lenderUid = user.uid,
                days = setOf(LocalDate.now().plusDays(10)),
                id = "b1",
            )
        )
    setContent(FakeAuthRepository(currentUser = user))
    openProfile()
    composeTestRule.onNodeWithTag(ToolboxCardTags.LISTING_ROW).performClick()
    assertOnListingDetail("Bosch drill set")

    composeTestRule.onNodeWithTag(ListingDetailScreenTags.BOOKING_REQUESTS_BUTTON).performClick()

    assertCurrentRoute(Routes.RECEIVED_REQUESTS, Routes.LISTING_ID, "drill")
    composeTestRule.onNodeWithTag(ReceivedRequestsScreenTags.request("b1")).assertIsDisplayed()
    composeTestRule.onNodeWithTag(ReceivedRequestsScreenTags.BACK_BUTTON).performClick()
    assertOnListingDetail("Bosch drill set")
  }

  @Test
  fun signOut_fromTheListingDetail_returnsToSignIn() {
    listingRepository.allListings = listOf(gracesDrill)
    val viewModel = setContent(FakeAuthRepository(currentUser = user))
    composeTestRule.onNodeWithTag(BrowseScreenTags.LISTING_CARD).performClick()
    assertOnListingDetail("Bosch drill set")

    viewModel.signOut()
    composeTestRule.waitForIdle()

    composeTestRule.onNodeWithTag(SignInScreenTags.SCREEN).assertIsDisplayed()
    assertNull(navController.previousBackStackEntry)
  }

  @Test
  fun signOut_fromTheLenderProfile_returnsToSignIn() {
    val viewModel = setContent(FakeAuthRepository(currentUser = user))
    composeTestRule.runOnUiThread { navController.navigate(Routes.lenderProfile("uid-grace")) }
    composeTestRule.onNodeWithTag(LenderProfileScreenTags.SCREEN).assertIsDisplayed()

    viewModel.signOut()
    composeTestRule.waitForIdle()

    composeTestRule.onNodeWithTag(SignInScreenTags.SCREEN).assertIsDisplayed()
    assertNull(navController.previousBackStackEntry)
  }

  // The reviews about a user, opened from their profile's averages (#620).

  /** Grace rated as a lender and as a renter, with one review about her in each role. */
  private fun givenGraceIsReviewed() {
    // The fake gives every uid the same profile: here Grace's.
    profileRepository.defaultUser = User(uid = "uid-grace", email = "", username = "grace")
    trustSummaryRepository.summaryOf("uid-grace").value =
        TrustSummary(asLender = RoleRating(1, 4.0), asRenter = RoleRating(1, 5.0))
    reviewRepository.visibleReviews.value =
        listOf(
            Review(
                bookingId = "lent",
                authorUid = "uid-ada",
                subjectUid = "uid-grace",
                rating = 4,
                createdAt = Instant.ofEpochSecond(1_000),
                subjectRole = ReviewRole.LENDER,
            ),
            Review(
                bookingId = "rented",
                authorUid = "uid-ada",
                subjectUid = "uid-grace",
                rating = 5,
                createdAt = Instant.ofEpochSecond(2_000),
                subjectRole = ReviewRole.RENTER,
            ),
        )
  }

  @Test
  fun lenderProfile_renterRating_opensTheRenterReviews_andBackReturnsToTheProfile() {
    givenGraceIsReviewed()
    setContent(FakeAuthRepository(currentUser = user))
    composeTestRule.runOnUiThread { navController.navigate(Routes.lenderProfile("uid-grace")) }

    composeTestRule.onNodeWithTag(LenderProfileScreenTags.RATING_RENTER).performScrollTo()
    composeTestRule.onNodeWithTag(LenderProfileScreenTags.RATING_RENTER).performClick()

    composeTestRule.onNodeWithTag(ReviewsScreenTags.SCREEN).assertIsDisplayed()
    assertCurrentRoute(Routes.REVIEWS, Routes.REVIEW_UID, "uid-grace")
    assertEquals(
        ReviewRole.RENTER.name,
        navController.currentBackStackEntry?.arguments?.getString(Routes.REVIEW_ROLE),
    )
    composeTestRule.onNodeWithTag(ReviewsScreenTags.ROLE_RENTER).assertIsSelected()
    composeTestRule.onNodeWithTag(ReviewsScreenTags.row("rented", "uid-ada")).assertIsDisplayed()
    composeTestRule.onNodeWithTag(ReviewsScreenTags.row("lent", "uid-ada")).assertDoesNotExist()

    composeTestRule.onNodeWithTag(ReviewsScreenTags.BACK_BUTTON).performClick()
    composeTestRule.onNodeWithTag(LenderProfileScreenTags.SCREEN).assertIsDisplayed()
    assertCurrentRoute(Routes.LENDER_PROFILE, Routes.LENDER_UID, "uid-grace")
  }

  @Test
  fun lenderProfile_renterRating_tappedTwice_opensOneReviewsScreen() {
    givenGraceIsReviewed()
    setContent(FakeAuthRepository(currentUser = user))
    composeTestRule.runOnUiThread { navController.navigate(Routes.lenderProfile("uid-grace")) }
    composeTestRule.onNodeWithTag(LenderProfileScreenTags.RATING_RENTER).performScrollTo()

    // Both taps before a frame: with doubleTap's 100 ms gap, the second one never lands here.
    composeTestRule.mainClock.autoAdvance = false
    composeTestRule.onNodeWithTag(LenderProfileScreenTags.RATING_RENTER).performClick()
    composeTestRule.onNodeWithTag(LenderProfileScreenTags.RATING_RENTER).performClick()
    composeTestRule.mainClock.autoAdvance = true

    composeTestRule.onNodeWithTag(ReviewsScreenTags.SCREEN).assertIsDisplayed()
    assertEquals(
        1,
        navController.currentBackStack.value.count { it.destination.route == Routes.REVIEWS },
    )
  }

  @Test
  fun reviewsRoute_withAnUnknownRole_opensTheLenderReviews() {
    givenGraceIsReviewed()
    setContent(FakeAuthRepository(currentUser = user))

    composeTestRule.runOnUiThread { navController.navigate("reviews/uid-grace/ADMIN") }

    composeTestRule.onNodeWithTag(ReviewsScreenTags.SCREEN).assertIsDisplayed()
    composeTestRule.onNodeWithTag(ReviewsScreenTags.ROLE_LENDER).assertIsSelected()
    composeTestRule.onNodeWithTag(ReviewsScreenTags.row("lent", "uid-ada")).assertIsDisplayed()
  }

  @Test
  fun signOut_fromTheReviews_returnsToSignIn() {
    givenGraceIsReviewed()
    val viewModel = setContent(FakeAuthRepository(currentUser = user))
    composeTestRule.runOnUiThread {
      navController.navigate(Routes.reviews("uid-grace", ReviewRole.LENDER))
    }
    composeTestRule.onNodeWithTag(ReviewsScreenTags.SCREEN).assertIsDisplayed()

    viewModel.signOut()
    composeTestRule.waitForIdle()

    composeTestRule.onNodeWithTag(SignInScreenTags.SCREEN).assertIsDisplayed()
    assertNull(navController.previousBackStackEntry)
  }

  @Test
  fun listingDetailRoute_keepsAnIdWithReservedCharacters() {
    listingRepository.allListings = listOf(gracesDrill.copy(listingId = "a/b?c"))
    setContent(FakeAuthRepository(currentUser = user))

    composeTestRule.onNodeWithTag(BrowseScreenTags.LISTING_CARD).performClick()

    assertOnListingDetail("Bosch drill set")
    assertCurrentRoute(Routes.LISTING_DETAIL, Routes.LISTING_ID, "a/b?c")
  }

  /** Checks the screen on top is [route] with its argument [key] set to [value]. */
  private fun assertCurrentRoute(route: String, key: String, value: String) {
    val entry = navController.currentBackStackEntry
    assertEquals(route, entry?.destination?.route)
    assertEquals(value, entry?.arguments?.getString(key))
  }

  // The photo sender runs app-wide for the verified signed-in user.

  /** Ada's conversation about a drill, holding a photo she sent offline, "queued1". */
  private fun givenAQueuedPhoto(): QueuedPhoto {
    val drill =
        Conversation(
            listingId = "drill",
            listingTitle = "Bosch drill",
            renterUid = user.uid,
            lenderUid = "uid-lender",
            lastMessageAt = Instant.EPOCH,
        )
    chatRepository.myConversations.value = Result.success(listOf(drill))
    val photo =
        QueuedPhoto("queued1", drill.id, user.uid, Uri.parse("file:///outbox/queued1.jpg"), null)
    photoOutbox.add(photo)
    return photo
  }

  @Test
  fun verifiedUser_theirQueuedPhoto_isSentOnceOnline_fromAnyScreen() {
    val photo = givenAQueuedPhoto()

    setContent(FakeAuthRepository(currentUser = user))
    composeTestRule.waitUntil(5_000) { photoOutbox.queued.value.isEmpty() }

    composeTestRule.onNodeWithTag(BrowseScreenTags.SCREEN).assertIsDisplayed()
    assertEquals(
        listOf(photo.messageId to photo.photo),
        chatRepository.sentPhotos.map { it.messageId to it.photo },
    )
  }

  @Test
  fun unverifiedUser_theirQueuedPhoto_isNotSent() {
    givenAQueuedPhoto()

    setContent(
        FakeAuthRepository(
            currentUser = unverifiedUser,
            refreshUserResult = Result.success(unverifiedUser),
        )
    )
    composeTestRule.onNodeWithTag(VerifyEmailScreenTags.SCREEN).assertIsDisplayed()
    composeTestRule.waitForIdle()

    assertTrue(chatRepository.sentPhotos.isEmpty())
    assertEquals(listOf("queued1"), photoOutbox.queued.value.map { it.messageId })
  }

  @Test
  fun signedOut_queuedPhoto_isNotSent() {
    givenAQueuedPhoto()

    setContent(FakeAuthRepository(currentUser = null))
    composeTestRule.onNodeWithTag(SignInScreenTags.SCREEN).assertIsDisplayed()
    composeTestRule.waitForIdle()

    assertTrue(chatRepository.sentPhotos.isEmpty())
    assertEquals(listOf("queued1"), photoOutbox.queued.value.map { it.messageId })
  }

  /** A message the signed-in user sent, to tell which conversation a screen observes. */
  private val adasMessage = ChatMessage("m1", user.uid, "Is it free on Saturday?", Instant.EPOCH)

  /** Gives the conversation [conversationId] the one [message], by default [adasMessage]. */
  private fun giveMessageTo(conversationId: String, message: ChatMessage = adasMessage) {
    chatRepository.messages.value = mapOf(conversationId to listOf(message))
  }

  /** Opens the only listing Browse shows, titled [title], and taps "Message" on its detail. */
  private fun messageTheLender(title: String) {
    composeTestRule.onNodeWithTag(BrowseScreenTags.LISTING_CARD).performClick()
    assertOnListingDetail(title)
    composeTestRule
        .onNodeWithTag(ListingDetailScreenTags.MESSAGE_BUTTON)
        .performScrollTo()
        .performClick()
  }

  /**
   * Checks the conversation screen is on top, about the listing [listingId] titled [title] with the
   * renter [renterUid].
   */
  private fun assertOnConversation(title: String, listingId: String, renterUid: String) {
    composeTestRule.onNodeWithTag(ConversationScreenTags.SCREEN).assertIsDisplayed()
    // Merged into the card that opens the listing.
    composeTestRule
        .onNodeWithTag(ConversationScreenTags.LISTING_TITLE, useUnmergedTree = true)
        .assertTextEquals(title)
    assertCurrentRoute(Routes.CONVERSATION, Routes.LISTING_ID, listingId)
    assertCurrentRoute(Routes.CONVERSATION, Routes.RENTER_UID, renterUid)
  }

  @Test
  fun listingDetailMessage_opensTheViewersConversationWithTheLender() {
    listingRepository.allListings = listOf(gracesDrill)
    giveMessageTo("drill_uid-ada")
    setContent(FakeAuthRepository(currentUser = user))

    messageTheLender("Bosch drill set")

    assertOnConversation("Bosch drill set", listingId = "drill", renterUid = user.uid)
    // Shown only if the screen observes the conversation with the viewer as the renter.
    composeTestRule.onNodeWithTag(ConversationScreenTags.myMessage("m1")).assertIsDisplayed()
    assertBottomBarHidden()
  }

  @Test
  fun conversation_sendKeepsComposerFocusButMessageTapDismissesIt() {
    listingRepository.allListings = listOf(gracesDrill)
    giveMessageTo("drill_uid-ada")
    setContent(FakeAuthRepository(currentUser = user))
    messageTheLender("Bosch drill set")
    val field = composeTestRule.onNodeWithTag(ConversationScreenTags.MESSAGE_FIELD)
    field.performTextInput("Hello")
    field.assertIsFocused()

    composeTestRule.onNodeWithTag(ConversationScreenTags.SEND_BUTTON).performTouchInput { click() }
    assertEquals(listOf("Hello"), chatRepository.sentMessages.map { it.second })
    field.assertIsFocused()

    composeTestRule.onNodeWithTag(ConversationScreenTags.myMessage("m1")).performTouchInput {
      click()
    }
    field.assertIsNotFocused()
  }

  @Test
  fun conversation_photoButtonKeepsComposerFocusAndOpensMenu() {
    listingRepository.allListings = listOf(gracesDrill)
    chatRepository.myConversations.value = Result.success(listOf(gracesDrillRentedByAda))
    giveMessageTo("drill_uid-ada")
    setContent(FakeAuthRepository(currentUser = user))
    messageTheLender("Bosch drill set")
    val field = composeTestRule.onNodeWithTag(ConversationScreenTags.MESSAGE_FIELD)
    field.performTouchInput { click() }.assertIsFocused()

    composeTestRule
        .onNodeWithTag(ConversationScreenTags.PHOTO_BUTTON)
        .assertIsEnabled()
        .performTouchInput { click() }
    composeTestRule.onNodeWithTag(ConversationScreenTags.PHOTO_MENU).assertIsDisplayed()
    field.assertIsFocused()
  }

  @Test
  fun coldStart_withATapForTheSignedInLender_opensTheRequests_andBackShowsBrowse() {
    listingRepository.myListings = listOf(gracesDrill.copy(ownerUid = user.uid))
    bookingRepository.listingBookings =
        listOf(
            Booking(
                listingId = "drill",
                renterUid = "uid-grace",
                lenderUid = user.uid,
                days = setOf(LocalDate.now().plusDays(10)),
                id = "b1",
            )
        )
    notificationTap = NotificationTap(user.uid, NotificationTarget.ReceivedRequests("drill"))

    setContent(FakeAuthRepository(currentUser = user))

    assertCurrentRoute(Routes.RECEIVED_REQUESTS, Routes.LISTING_ID, "drill")
    composeTestRule.onNodeWithTag(ReceivedRequestsScreenTags.request("b1")).assertIsDisplayed()
    composeTestRule.onNodeWithTag(ReceivedRequestsScreenTags.BACK_BUTTON).performClick()
    composeTestRule.onNodeWithTag(BrowseScreenTags.SCREEN).assertIsDisplayed()
  }

  @Test
  fun aTapWhileOnProfile_opensTheConversation() {
    listingRepository.allListings = listOf(gracesDrill)
    giveMessageTo("drill_uid-ada")
    setContent(FakeAuthRepository(currentUser = user))
    openProfile()

    composeTestRule.runOnIdle {
      notificationTap =
          NotificationTap(user.uid, NotificationTarget.Conversation("drill", user.uid))
    }

    assertOnConversation("Bosch drill set", listingId = "drill", renterUid = user.uid)
    composeTestRule.onNodeWithTag(ConversationScreenTags.myMessage("m1")).assertIsDisplayed()
  }

  @Test
  fun aTapForAConversationDeeperDown_keepsTheDraftOfTheConversationAboveIt() {
    val gracesTent = gracesDrill.copy(listingId = "tent", title = "Tent")
    listingRepository.allListings = listOf(gracesDrill, gracesTent)
    setContent(FakeAuthRepository(currentUser = user))
    // Drill conversation → Grace's profile → her tent → Message: the tent conversation is on top.
    composeTestRule.runOnIdle {
      navController.navigate(Routes.conversation("drill", user.uid))
      navController.navigate(Routes.lenderProfile("uid-grace"))
      navController.navigate(Routes.listingDetail("tent"))
      navController.navigate(Routes.conversation("tent", user.uid))
    }
    composeTestRule
        .onNodeWithTag(ConversationScreenTags.MESSAGE_FIELD)
        .performTextInput("Is the tent free too?")

    composeTestRule.runOnIdle {
      notificationTap =
          NotificationTap(user.uid, NotificationTarget.Conversation("drill", user.uid))
    }
    assertOnConversation("Bosch drill set", listingId = "drill", renterUid = user.uid)
    composeTestRule.onNodeWithTag(ConversationScreenTags.BACK_BUTTON).performClick()

    assertOnConversation("Tent", listingId = "tent", renterUid = user.uid)
    composeTestRule
        .onNodeWithTag(ConversationScreenTags.MESSAGE_FIELD)
        .assert(hasText("Is the tent free too?"))
  }

  @Test
  fun conversationBack_returnsToTheListingDetail() {
    listingRepository.allListings = listOf(gracesDrill)
    setContent(FakeAuthRepository(currentUser = user))
    messageTheLender("Bosch drill set")
    composeTestRule.onNodeWithTag(ConversationScreenTags.SCREEN).assertIsDisplayed()

    composeTestRule.onNodeWithTag(ConversationScreenTags.BACK_BUTTON).performClick()

    assertOnListingDetail("Bosch drill set")
    assertCurrentRoute(Routes.LISTING_DETAIL, Routes.LISTING_ID, "drill")
  }

  @Test
  fun conversationHeader_opensTheOtherUsersProfile_andBackReturnsToTheConversation() {
    listingRepository.allListings = listOf(gracesDrill)
    // The fake gives every uid the same profile: here Grace's, who lends the drill.
    profileRepository.defaultUser = User(uid = "uid-grace", email = "", username = "grace")
    setContent(FakeAuthRepository(currentUser = user))
    messageTheLender("Bosch drill set")

    composeTestRule.onNodeWithTag(ConversationScreenTags.OTHER_USER).performClick()

    composeTestRule.onNodeWithTag(LenderProfileScreenTags.SCREEN).assertIsDisplayed()
    assertCurrentRoute(Routes.LENDER_PROFILE, Routes.LENDER_UID, "uid-grace")
    composeTestRule.onNodeWithTag(LenderProfileScreenTags.BACK_BUTTON).performClick()
    assertOnConversation("Bosch drill set", listingId = "drill", renterUid = user.uid)
  }

  @Test
  fun conversationListing_openedFromItsDetail_keepsTheDraft_forWhenBackReturnsToIt() {
    listingRepository.allListings = listOf(gracesDrill)
    setContent(FakeAuthRepository(currentUser = user))
    messageTheLender("Bosch drill set")
    composeTestRule
        .onNodeWithTag(ConversationScreenTags.MESSAGE_FIELD)
        .performTextInput("Is it free on Saturday?")

    composeTestRule.onNodeWithTag(ConversationScreenTags.LISTING_SUMMARY).performClick()

    assertOnListingDetail("Bosch drill set")
    assertEquals(Routes.CONVERSATION, navController.previousBackStackEntry?.destination?.route)
    composeTestRule.onNodeWithTag(ListingDetailScreenTags.BACK_BUTTON).performClick()
    assertOnConversation("Bosch drill set", listingId = "drill", renterUid = user.uid)
    composeTestRule
        .onNodeWithTag(ConversationScreenTags.MESSAGE_FIELD)
        .assert(hasText("Is it free on Saturday?"))
  }

  @Test
  fun listingDetailMessage_openedFromItsConversation_returnsToIt_withItsDraft() {
    listingRepository.allListings = listOf(gracesDrill)
    chatRepository.myConversations.value = Result.success(listOf(gracesDrillRentedByAda))
    setContent(FakeAuthRepository(currentUser = user))
    openFromInbox(gracesDrillRentedByAda)
    composeTestRule
        .onNodeWithTag(ConversationScreenTags.MESSAGE_FIELD)
        .performTextInput("Is it free on Saturday?")
    composeTestRule.onNodeWithTag(ConversationScreenTags.LISTING_SUMMARY).performClick()
    assertOnListingDetail("Bosch drill set")

    composeTestRule
        .onNodeWithTag(ListingDetailScreenTags.MESSAGE_BUTTON)
        .performScrollTo()
        .performClick()

    // The same conversation, not a second one stacked on the detail.
    assertOnConversation("Bosch drill set", listingId = "drill", renterUid = user.uid)
    assertEquals(Routes.INBOX, navController.previousBackStackEntry?.destination?.route)
    composeTestRule
        .onNodeWithTag(ConversationScreenTags.MESSAGE_FIELD)
        .assert(hasText("Is it free on Saturday?"))
  }

  @Test
  fun listingDetailMessage_reachedThroughTheLendersProfile_returnsToTheConversation() {
    listingRepository.allListings = listOf(gracesDrill)
    profileRepository.defaultUser = User(uid = "uid-grace", email = "", username = "grace")
    chatRepository.myConversations.value = Result.success(listOf(gracesDrillRentedByAda))
    setContent(FakeAuthRepository(currentUser = user))
    openFromInbox(gracesDrillRentedByAda)
    composeTestRule
        .onNodeWithTag(ConversationScreenTags.MESSAGE_FIELD)
        .performTextInput("Is it free on Saturday?")
    composeTestRule.onNodeWithTag(ConversationScreenTags.OTHER_USER).performClick()
    composeTestRule
        .onNodeWithTag(LenderProfileScreenTags.listing("drill"))
        .performScrollTo()
        .performClick()
    assertOnListingDetail("Bosch drill set")

    composeTestRule
        .onNodeWithTag(ListingDetailScreenTags.MESSAGE_BUTTON)
        .performScrollTo()
        .performClick()

    // Back down past the detail and the profile, not a second copy stacked on them.
    assertOnConversation("Bosch drill set", listingId = "drill", renterUid = user.uid)
    assertEquals(Routes.INBOX, navController.previousBackStackEntry?.destination?.route)
    composeTestRule
        .onNodeWithTag(ConversationScreenTags.MESSAGE_FIELD)
        .assert(hasText("Is it free on Saturday?"))
  }

  @Test
  fun conversationRoute_keepsAListingIdWithReservedCharacters() {
    listingRepository.allListings = listOf(gracesDrill.copy(listingId = "a/b?c d"))
    giveMessageTo("a/b?c d_uid-ada")
    setContent(FakeAuthRepository(currentUser = user))

    messageTheLender("Bosch drill set")

    assertOnConversation("Bosch drill set", listingId = "a/b?c d", renterUid = user.uid)
    composeTestRule.onNodeWithTag(ConversationScreenTags.myMessage("m1")).assertIsDisplayed()
  }

  @Test
  fun signOut_fromTheConversation_returnsToSignIn() {
    listingRepository.allListings = listOf(gracesDrill)
    val viewModel = setContent(FakeAuthRepository(currentUser = user))
    messageTheLender("Bosch drill set")
    composeTestRule.onNodeWithTag(ConversationScreenTags.SCREEN).assertIsDisplayed()

    viewModel.signOut()
    composeTestRule.waitForIdle()

    composeTestRule.onNodeWithTag(SignInScreenTags.SCREEN).assertIsDisplayed()
    assertNull(navController.previousBackStackEntry)
  }

  /** [OpenConversation] outlives a test, so a failing one must not leave its conversation open. */
  @After
  fun closeOpenConversation() {
    OpenConversation.id?.let(OpenConversation::close)
  }

  @Test
  fun conversation_isMarkedOpenUntilTheUserLeavesIt() {
    listingRepository.allListings = listOf(gracesDrill)
    setContent(FakeAuthRepository(currentUser = user))

    messageTheLender("Bosch drill set")
    composeTestRule.waitForIdle()
    assertEquals("drill_uid-ada", OpenConversation.id)

    composeTestRule.onNodeWithTag(ConversationScreenTags.BACK_BUTTON).performClick()
    composeTestRule.waitForIdle()
    assertNull(OpenConversation.id)
  }

  @Test
  fun signOut_clearsTheUsersNotifications() {
    val application = ApplicationProvider.getApplicationContext<Application>()
    shadowOf(application).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
    val manager = application.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
    PushNotifier(application, { user.uid }, { null })
        .show(
            PushNotification.Message(
                recipientUid = user.uid,
                listingId = "drill",
                renterUid = user.uid,
                senderName = "Grace",
                listingTitle = "Bosch drill set",
                preview = "Saturday works",
            )
        )
    val viewModel = setContent(FakeAuthRepository(currentUser = user))
    composeTestRule.onNodeWithTag(BrowseScreenTags.SCREEN).assertIsDisplayed()
    assertEquals(1, manager.activeNotifications.size)

    viewModel.signOut()
    composeTestRule.waitForIdle()

    assertEquals(0, manager.activeNotifications.size)
  }

  /** Opens the only listing Browse shows, titled [title], and taps "Choose dates" on its detail. */
  private fun chooseDatesOn(title: String) {
    composeTestRule.onNodeWithTag(BrowseScreenTags.LISTING_CARD).performClick()
    assertOnListingDetail(title)
    composeTestRule.onNodeWithTag(ListingDetailScreenTags.CHOOSE_DATES_BUTTON).performClick()
  }

  /** Checks the booking request screen is on top, for the listing [listingId] titled [title]. */
  private fun assertOnBookingRequest(title: String, listingId: String) {
    composeTestRule.onNodeWithTag(BookingRequestScreenTags.SCREEN).assertIsDisplayed()
    composeTestRule.onNodeWithTag(BookingRequestScreenTags.LISTING_TITLE).assertTextEquals(title)
    assertCurrentRoute(Routes.BOOKING_REQUEST, Routes.LISTING_ID, listingId)
  }

  @Test
  fun profileMyBookings_opensRenterBookings_andBackReturnsToProfile() {
    setContent(FakeAuthRepository(currentUser = user))
    openProfile()

    composeTestRule
        .onNodeWithTag(ProfileScreenTags.MY_BOOKINGS_BUTTON)
        .performScrollTo()
        .performClick()

    composeTestRule.onNodeWithTag(BookingListScreenTags.SCREEN).assertIsDisplayed()
    composeTestRule.onNodeWithTag(BookingListScreenTags.EMPTY).assertIsDisplayed()
    assertEquals(Routes.RENTER_BOOKINGS, navController.currentBackStackEntry?.destination?.route)
    assertBottomBarHidden()
    composeTestRule.onNodeWithTag(BookingListScreenTags.BACK_BUTTON).performClick()
    composeTestRule.onNodeWithTag(ProfileScreenTags.SCREEN).assertIsDisplayed()
  }

  /** Ada's booking of Grace's drill, handed over and returned: Ada can rate Grace. */
  private val completedDrillBooking =
      Booking(
          listingId = "drill",
          renterUid = user.uid,
          lenderUid = "uid-grace",
          days = setOf(LocalDate.of(2026, 11, 20)),
          status = BookingStatus.CONFIRMED,
          id = "booking-drill",
          handoverNotified = true,
          renterHandoverConfirmed = true,
          returnNotified = true,
          lenderReturnConfirmed = true,
      )

  /** Opens Profile → My bookings, listing [completedDrillBooking]. */
  private fun openMyBookingsWithACompletedBooking() {
    listingRepository.allListings = listOf(gracesDrill)
    bookingRepository.renterBookings = listOf(completedDrillBooking)
    setContent(FakeAuthRepository(currentUser = user))
    openProfile()
    composeTestRule
        .onNodeWithTag(ProfileScreenTags.MY_BOOKINGS_BUTTON)
        .performScrollTo()
        .performClick()
    composeTestRule.onNodeWithTag(BookingListScreenTags.SCREEN).assertIsDisplayed()
  }

  @Test
  fun myBookingsRateLender_opensTheReviewOfThatBooking_asTheLendersReview() {
    openMyBookingsWithACompletedBooking()

    composeTestRule
        .onNodeWithTag(BookingListScreenTags.RATE_LENDER)
        .performScrollTo()
        .performClick()

    composeTestRule.onNodeWithTag(WriteReviewScreenTags.SCREEN).assertIsDisplayed()
    assertCurrentRoute(Routes.WRITE_REVIEW, Routes.BOOKING_ID, "booking-drill")
    composeTestRule
        .onNodeWithTag(WriteReviewScreenTags.ROLE, useUnmergedTree = true)
        .assertTextEquals(context.getString(R.string.review_rate_lender))
    assertBottomBarHidden()
  }

  @Test
  fun reviewBack_returnsToMyBookings() {
    openMyBookingsWithACompletedBooking()
    composeTestRule
        .onNodeWithTag(BookingListScreenTags.RATE_LENDER)
        .performScrollTo()
        .performClick()
    composeTestRule.onNodeWithTag(WriteReviewScreenTags.SCREEN).assertIsDisplayed()

    composeTestRule.onNodeWithTag(WriteReviewScreenTags.BACK_BUTTON).performClick()

    composeTestRule.onNodeWithTag(BookingListScreenTags.SCREEN).assertIsDisplayed()
    assertEquals(Routes.RENTER_BOOKINGS, navController.currentBackStackEntry?.destination?.route)
  }

  @Test
  fun signOut_fromMyBookings_returnsToSignIn() {
    val viewModel = setContent(FakeAuthRepository(currentUser = user))
    openProfile()
    composeTestRule
        .onNodeWithTag(ProfileScreenTags.MY_BOOKINGS_BUTTON)
        .performScrollTo()
        .performClick()
    composeTestRule.onNodeWithTag(BookingListScreenTags.SCREEN).assertIsDisplayed()

    viewModel.signOut()
    composeTestRule.waitForIdle()

    composeTestRule.onNodeWithTag(SignInScreenTags.SCREEN).assertIsDisplayed()
    assertNull(navController.previousBackStackEntry)
  }

  @Test
  fun myBookingsRateLender_tappedTwice_opensOneReview() {
    openMyBookingsWithACompletedBooking()
    composeTestRule.onNodeWithTag(BookingListScreenTags.RATE_LENDER).performScrollTo()

    doubleTap(BookingListScreenTags.RATE_LENDER)

    composeTestRule.onNodeWithTag(WriteReviewScreenTags.SCREEN).assertIsDisplayed()
    assertEquals(Routes.RENTER_BOOKINGS, navController.previousBackStackEntry?.destination?.route)
  }

  @Test
  fun myBookingsCard_opensItsListing_andBackReturnsToMyBookings() {
    openMyBookingsWithACompletedBooking()
    composeTestRule.waitUntil {
      composeTestRule
          .onAllNodesWithTag(BookingListScreenTags.LABEL, useUnmergedTree = true)
          .fetchSemanticsNodes()
          .isNotEmpty()
    }

    composeTestRule
        .onNodeWithTag(BookingListScreenTags.LABEL, useUnmergedTree = true)
        .performClick()

    composeTestRule.onNodeWithTag(ListingDetailScreenTags.SCREEN).assertIsDisplayed()
    assertCurrentRoute(Routes.LISTING_DETAIL, Routes.LISTING_ID, "drill")
    composeTestRule.onNodeWithTag(ListingDetailScreenTags.BACK_BUTTON).performClick()
    composeTestRule.onNodeWithTag(BookingListScreenTags.SCREEN).assertIsDisplayed()
  }

  /** Waits until "My bookings" names [title]'s card, the moment it can be tapped. */
  private fun waitForCardOf(title: String) {
    composeTestRule.waitUntil {
      composeTestRule
          .onAllNodesWithText(title, useUnmergedTree = true)
          .fetchSemanticsNodes()
          .isNotEmpty()
    }
  }

  /** Ada's request for the drill, still to come, so the drill's screen shows "Your requests". */
  private fun requestTheDrill() {
    listingRepository.allListings = listOf(gracesDrill)
    bookingRepository.renterBookings =
        listOf(
            completedDrillBooking.copy(
                days = setOf(LocalDate.now().plusDays(3)),
                status = BookingStatus.REQUESTED,
                handoverNotified = false,
                renterHandoverConfirmed = false,
                returnNotified = false,
                lenderReturnConfirmed = false,
            )
        )
  }

  @Test
  fun browseListingOwnBookingsLine_opensMyBookings_andBackReturnsToTheListing() {
    requestTheDrill()
    setContent(FakeAuthRepository(currentUser = user))
    composeTestRule.onNodeWithTag(BrowseScreenTags.LISTING_CARD).performClick()

    composeTestRule.onNodeWithTag(ListingDetailScreenTags.OWN_BOOKINGS).performClick()

    composeTestRule.onNodeWithTag(BookingListScreenTags.SCREEN).assertIsDisplayed()
    composeTestRule.onNodeWithTag(BookingListScreenTags.BACK_BUTTON).performClick()
    assertOnListingDetail(gracesDrill.title)
  }

  @Test
  fun myBookingsCard_thenItsOwnBookingsLine_returnsToTheSameMyBookings() {
    requestTheDrill()
    setContent(FakeAuthRepository(currentUser = user))
    openProfile()
    composeTestRule
        .onNodeWithTag(ProfileScreenTags.MY_BOOKINGS_BUTTON)
        .performScrollTo()
        .performClick()
    waitForCardOf(gracesDrill.title)
    composeTestRule.onNodeWithText(gracesDrill.title, useUnmergedTree = true).performClick()

    composeTestRule.onNodeWithTag(ListingDetailScreenTags.OWN_BOOKINGS).performClick()

    composeTestRule.onNodeWithTag(BookingListScreenTags.SCREEN).assertIsDisplayed()
    composeTestRule.onNodeWithTag(BookingListScreenTags.BACK_BUTTON).performClick()
    composeTestRule.onNodeWithTag(ProfileScreenTags.SCREEN).assertIsDisplayed()
  }

  @Test
  fun myBookingsCard_thenLenderListingsOwnBookingsLine_keepsTheWayBack() {
    requestTheDrill()
    setContent(FakeAuthRepository(currentUser = user))
    openProfile()
    composeTestRule
        .onNodeWithTag(ProfileScreenTags.MY_BOOKINGS_BUTTON)
        .performScrollTo()
        .performClick()
    waitForCardOf(gracesDrill.title)
    composeTestRule.onNodeWithText(gracesDrill.title, useUnmergedTree = true).performClick()
    composeTestRule.onNodeWithTag(ListingDetailScreenTags.LENDER).performScrollTo().performClick()
    composeTestRule
        .onNodeWithTag(LenderProfileScreenTags.SCREEN)
        .performScrollToNode(hasTestTag(LenderProfileScreenTags.listing("drill")))
    composeTestRule.onNodeWithTag(LenderProfileScreenTags.listing("drill")).performClick()

    composeTestRule.onNodeWithTag(ListingDetailScreenTags.OWN_BOOKINGS).performClick()

    // My bookings is not right below this listing: a new one opens, and back keeps the way here.
    composeTestRule.onNodeWithTag(BookingListScreenTags.SCREEN).assertIsDisplayed()
    composeTestRule.onNodeWithTag(BookingListScreenTags.BACK_BUTTON).performClick()
    assertOnListingDetail(gracesDrill.title)
    assertEquals(Routes.LENDER_PROFILE, navController.previousBackStackEntry?.destination?.route)
  }

  @Test
  fun myBookingsCards_secondTappedWhileTheFirstOpens_opensOnlyTheFirst() {
    val saw = gracesDrill.copy(listingId = "saw", title = "Circular saw")
    listingRepository.allListings = listOf(gracesDrill, saw)
    bookingRepository.renterBookings =
        listOf(completedDrillBooking, completedDrillBooking.copy(listingId = "saw", id = "b-saw"))
    setContent(FakeAuthRepository(currentUser = user))
    openProfile()
    composeTestRule
        .onNodeWithTag(ProfileScreenTags.MY_BOOKINGS_BUTTON)
        .performScrollTo()
        .performClick()
    waitForCardOf(gracesDrill.title)
    waitForCardOf(saw.title)

    composeTestRule.mainClock.autoAdvance = false
    composeTestRule.onNodeWithText(gracesDrill.title, useUnmergedTree = true).performClick()
    composeTestRule.onNodeWithText(saw.title, useUnmergedTree = true).performClick()
    composeTestRule.mainClock.autoAdvance = true

    composeTestRule.onNodeWithTag(ListingDetailScreenTags.SCREEN).assertIsDisplayed()
    assertCurrentRoute(Routes.LISTING_DETAIL, Routes.LISTING_ID, "drill")
    assertEquals(Routes.RENTER_BOOKINGS, navController.previousBackStackEntry?.destination?.route)
  }

  /** Opens Profile → My bookings, with the drill booked in USDC, confirmed and not paid yet. */
  private fun openMyBookingsWithAUsdcBookingToPay() {
    listingRepository.allListings = listOf(gracesDrill)
    bookingRepository.renterBookings =
        listOf(
            completedDrillBooking.copy(
                days = setOf(LocalDate.now().plusDays(3)),
                handoverNotified = false,
                renterHandoverConfirmed = false,
                returnNotified = false,
                lenderReturnConfirmed = false,
                paymentMethod = PaymentMethod.USDC,
                agreedPrice = 8.0,
            )
        )
    setContent(FakeAuthRepository(currentUser = user))
    openProfile()
    composeTestRule
        .onNodeWithTag(ProfileScreenTags.MY_BOOKINGS_BUTTON)
        .performScrollTo()
        .performClick()
    composeTestRule.onNodeWithTag(EscrowPayCardTags.CARD).performScrollTo().assertIsDisplayed()
  }

  @Test
  fun myBookingsPayCard_paysFromTheConnectedWallet() {
    profileRepository.defaultUser = user.copy(walletAddress = WALLET)
    walletRepository.defaultAddress = WALLET
    walletConnection.address.value = WALLET
    openMyBookingsWithAUsdcBookingToPay()
    // AppKit starts only once a booking waits for USDC.
    assertEquals(1, walletStarts)

    composeTestRule.onNodeWithTag(EscrowPayCardTags.PAY_BUTTON).performScrollTo().performClick()
    composeTestRule.waitForIdle()

    // approve, then deposit.
    assertEquals(2, walletConnection.sent.size)
    composeTestRule
        .onNodeWithTag(EscrowPayCardTags.STATUS)
        .assertTextEquals(context.getString(R.string.escrow_pay_paid))
  }

  @Test
  fun myBookingsPayCard_withoutAWallet_opensTheWallet_andPaysOnceItIsConnected() {
    profileRepository.defaultUser = user.copy(walletAddress = WALLET)
    walletRepository.defaultAddress = WALLET
    openMyBookingsWithAUsdcBookingToPay()

    composeTestRule.onNodeWithTag(EscrowPayCardTags.PAY_BUTTON).performScrollTo().performClick()
    composeTestRule.onNodeWithTag(EscrowPayCardTags.WALLET_BUTTON).performScrollTo().performClick()

    composeTestRule.onNodeWithTag(WalletScreenTags.SCREEN).assertIsDisplayed()
    assertTrue(walletConnection.sent.isEmpty())

    // The renter connects their wallet there and comes back: the card offers Pay again.
    composeTestRule.runOnIdle { walletConnection.address.value = WALLET }
    composeTestRule.onNodeWithTag(WalletScreenTags.BACK_BUTTON).performClick()
    composeTestRule.onNodeWithTag(EscrowPayCardTags.WALLET_BUTTON).assertDoesNotExist()
    composeTestRule.onNodeWithTag(EscrowPayCardTags.PAY_BUTTON).performScrollTo().performClick()
    composeTestRule.waitForIdle()

    assertEquals(2, walletConnection.sent.size)
  }

  @Test
  fun myBookingsSettleCard_savesTheRentersRefundRequest() {
    listingRepository.allListings = listOf(gracesDrill)
    bookingRepository.renterBookings =
        listOf(
            completedDrillBooking.copy(
                paymentMethod = PaymentMethod.USDC,
                agreedPrice = 8.0,
                payment = EscrowPayment(EscrowState.FUNDED, 8.0, "0xdeposit"),
            )
        )
    setContent(FakeAuthRepository(currentUser = user))
    openProfile()
    composeTestRule
        .onNodeWithTag(ProfileScreenTags.MY_BOOKINGS_BUTTON)
        .performScrollTo()
        .performClick()

    composeTestRule
        .onNodeWithTag(EscrowSettleCardTags.answer(EscrowAnswer.RENTER_REFUND))
        .performScrollTo()
        .performClick()
    composeTestRule.waitForIdle()

    assertEquals(listOf("booking-drill"), bookingRepository.refundRequests)
  }

  @Test
  fun myBookingsSettleCard_satisfiedWithoutAWallet_opensTheWalletScreen() {
    listingRepository.allListings = listOf(gracesDrill)
    bookingRepository.renterBookings =
        listOf(
            completedDrillBooking.copy(
                paymentMethod = PaymentMethod.USDC,
                agreedPrice = 8.0,
                payment = EscrowPayment(EscrowState.FUNDED, 8.0, "0xdeposit"),
            )
        )
    setContent(FakeAuthRepository(currentUser = user))
    openProfile()
    composeTestRule
        .onNodeWithTag(ProfileScreenTags.MY_BOOKINGS_BUTTON)
        .performScrollTo()
        .performClick()

    composeTestRule
        .onNodeWithTag(EscrowSettleCardTags.answer(EscrowAnswer.RENTER_SATISFIED))
        .performScrollTo()
        .performClick()
    composeTestRule.onNodeWithTag(EscrowSettleCardTags.DIALOG_CONFIRM).performClick()
    composeTestRule
        .onNodeWithTag(EscrowSettleCardTags.WALLET_BUTTON)
        .performScrollTo()
        .performClick()

    composeTestRule.onNodeWithTag(WalletScreenTags.SCREEN).assertIsDisplayed()
    assertTrue(walletConnection.sent.isEmpty())
  }

  @Test
  fun myBookingsSettleCard_onAReleasedEscrow_doesNotStartTheWallet() {
    listingRepository.allListings = listOf(gracesDrill)
    bookingRepository.renterBookings =
        listOf(
            completedDrillBooking.copy(
                paymentMethod = PaymentMethod.USDC,
                agreedPrice = 8.0,
                payment = EscrowPayment(EscrowState.RELEASED, 8.0, "0xrelease"),
            )
        )
    setContent(FakeAuthRepository(currentUser = user))
    openProfile()
    composeTestRule
        .onNodeWithTag(ProfileScreenTags.MY_BOOKINGS_BUTTON)
        .performScrollTo()
        .performClick()

    composeTestRule.onNodeWithTag(EscrowSettleCardTags.CARD).performScrollTo().assertIsDisplayed()
    assertEquals(0, walletStarts)
  }

  @Test
  fun receivedRequestsSettleCard_lenderRefundWithoutAWallet_opensTheWalletScreen() {
    val funded =
        completedLentBooking.copy(
            paymentMethod = PaymentMethod.USDC,
            agreedPrice = 8.0,
            payment = EscrowPayment(EscrowState.FUNDED, 8.0, "0xdeposit"),
        )
    listingRepository.myListings = listOf(gracesDrill.copy(ownerUid = user.uid))
    bookingRepository.listingBookings = listOf(funded)
    bookingRepository.lenderBookings = listOf(funded)
    setContent(FakeAuthRepository(currentUser = user))
    openProfile()
    composeTestRule.onNodeWithTag(ToolboxCardTags.LISTING_ROW).performClick()
    composeTestRule.onNodeWithTag(ListingDetailScreenTags.BOOKING_REQUESTS_BUTTON).performClick()

    composeTestRule
        .onNodeWithTag(EscrowSettleCardTags.answer(EscrowAnswer.LENDER_REFUND))
        .performScrollTo()
        .performClick()
    composeTestRule.onNodeWithTag(EscrowSettleCardTags.DIALOG_CONFIRM).performClick()
    composeTestRule
        .onNodeWithTag(EscrowSettleCardTags.WALLET_BUTTON)
        .performScrollTo()
        .performClick()

    // The lender's card is wired too: AppKit started for it, and its wallet error leads there.
    assertEquals(1, walletStarts)
    composeTestRule.onNodeWithTag(WalletScreenTags.SCREEN).assertIsDisplayed()
  }

  /** Grace's booking of Ada's drill, handed over and returned: Ada, its lender, can rate Grace. */
  private val completedLentBooking =
      completedDrillBooking.copy(id = "booking-lent", renterUid = "uid-grace", lenderUid = user.uid)

  @Test
  fun writeReview_asTheLender_ratesTheRenter_andSendsTheReviewOfThatBooking() {
    bookingRepository.lenderBookings = listOf(completedLentBooking)
    // The fake gives every uid the same profile: here Grace's, who rented the drill.
    profileRepository.defaultUser = User(uid = "uid-grace", email = "", username = "grace")
    setContent(FakeAuthRepository(currentUser = user))

    // Opened directly, to check the screen alone.
    composeTestRule.runOnUiThread { navController.navigate(Routes.writeReview("booking-lent")) }

    composeTestRule.onNodeWithTag(WriteReviewScreenTags.SCREEN).assertIsDisplayed()
    composeTestRule
        .onNodeWithTag(WriteReviewScreenTags.TITLE, useUnmergedTree = true)
        .assertTextEquals(context.getString(R.string.review_title, "grace"))
    composeTestRule
        .onNodeWithTag(WriteReviewScreenTags.ROLE, useUnmergedTree = true)
        .assertTextEquals(context.getString(R.string.review_rate_renter))

    composeTestRule.onNodeWithTag(WriteReviewScreenTags.star(5)).performScrollTo().performClick()
    composeTestRule.onNodeWithTag(WriteReviewScreenTags.SEND_BUTTON).performClick()
    composeTestRule.waitForIdle()

    assertEquals(
        listOf(FakeReviewRepository.Submitted(completedLentBooking, 5, "")),
        reviewRepository.submitted,
    )
  }

  @Test
  fun signOut_fromTheReview_returnsToSignIn() {
    bookingRepository.lenderBookings = listOf(completedLentBooking)
    val viewModel = setContent(FakeAuthRepository(currentUser = user))
    composeTestRule.runOnUiThread { navController.navigate(Routes.writeReview("booking-lent")) }
    composeTestRule.onNodeWithTag(WriteReviewScreenTags.SCREEN).assertIsDisplayed()

    viewModel.signOut()
    composeTestRule.waitForIdle()

    composeTestRule.onNodeWithTag(SignInScreenTags.SCREEN).assertIsDisplayed()
    assertNull(navController.previousBackStackEntry)
  }

  /**
   * Opens Profile → Ada's drill → Requests, where [completedLentBooking], past and not reviewed
   * yet, is in "Accepted". The fake gives every uid Grace's profile, so the renter is named
   * "grace".
   */
  private fun openRequestsWithACompletedLentBooking() {
    listingRepository.myListings = listOf(gracesDrill.copy(ownerUid = user.uid))
    bookingRepository.listingBookings = listOf(completedLentBooking)
    bookingRepository.lenderBookings = listOf(completedLentBooking)
    profileRepository.defaultUser = User(uid = "uid-grace", email = "", username = "grace")
    setContent(FakeAuthRepository(currentUser = user))
    openProfile()
    composeTestRule.onNodeWithTag(ToolboxCardTags.LISTING_ROW).performClick()
    assertOnListingDetail("Bosch drill set")
    composeTestRule.onNodeWithTag(ListingDetailScreenTags.BOOKING_REQUESTS_BUTTON).performClick()
    composeTestRule.onNodeWithTag(ReceivedRequestsScreenTags.SCREEN).assertIsDisplayed()
  }

  @Test
  fun receivedRequestsRateRenter_opensTheReviewOfThatBooking_asTheRentersReview() {
    openRequestsWithACompletedLentBooking()

    composeTestRule
        .onNodeWithTag(BookingListScreenTags.RATE_RENTER)
        .performScrollTo()
        .performClick()

    composeTestRule.onNodeWithTag(WriteReviewScreenTags.SCREEN).assertIsDisplayed()
    assertCurrentRoute(Routes.WRITE_REVIEW, Routes.BOOKING_ID, "booking-lent")
    composeTestRule
        .onNodeWithTag(WriteReviewScreenTags.TITLE, useUnmergedTree = true)
        .assertTextEquals(context.getString(R.string.review_title, "grace"))
    composeTestRule
        .onNodeWithTag(WriteReviewScreenTags.ROLE, useUnmergedTree = true)
        .assertTextEquals(context.getString(R.string.review_rate_renter))
    assertBottomBarHidden()
  }

  @Test
  fun reviewBack_returnsToTheReceivedRequests() {
    openRequestsWithACompletedLentBooking()
    composeTestRule
        .onNodeWithTag(BookingListScreenTags.RATE_RENTER)
        .performScrollTo()
        .performClick()
    composeTestRule.onNodeWithTag(WriteReviewScreenTags.SCREEN).assertIsDisplayed()

    composeTestRule.onNodeWithTag(WriteReviewScreenTags.BACK_BUTTON).performClick()

    assertCurrentRoute(Routes.RECEIVED_REQUESTS, Routes.LISTING_ID, "drill")
    composeTestRule.onNodeWithTag(BookingListScreenTags.RATE_RENTER).assertIsDisplayed()
  }

  @Test
  fun receivedRequestsRateRenter_tappedTwice_opensOneReview() {
    openRequestsWithACompletedLentBooking()
    composeTestRule.onNodeWithTag(BookingListScreenTags.RATE_RENTER).performScrollTo()

    doubleTap(BookingListScreenTags.RATE_RENTER)

    composeTestRule.onNodeWithTag(WriteReviewScreenTags.SCREEN).assertIsDisplayed()
    assertEquals(
        Routes.RECEIVED_REQUESTS,
        navController.previousBackStackEntry?.destination?.route,
    )
  }

  @Test
  fun listingDetailChooseDates_opensTheBookingRequestForTheListing() {
    listingRepository.allListings = listOf(gracesDrill)
    setContent(FakeAuthRepository(currentUser = user))

    chooseDatesOn("Bosch drill set")

    assertOnBookingRequest("Bosch drill set", listingId = "drill")
    assertBottomBarHidden()
  }

  @Test
  fun listingDetailChooseDates_tappedTwice_opensOneBookingRequest() {
    listingRepository.allListings = listOf(gracesDrill)
    setContent(FakeAuthRepository(currentUser = user))
    composeTestRule.onNodeWithTag(BrowseScreenTags.LISTING_CARD).performClick()
    assertOnListingDetail("Bosch drill set")

    // The detail is still on screen while it leaves, so the second tap reaches the button too.
    composeTestRule.mainClock.autoAdvance = false
    composeTestRule.onNodeWithTag(ListingDetailScreenTags.CHOOSE_DATES_BUTTON).performClick()
    composeTestRule.mainClock.advanceTimeBy(100)
    composeTestRule.onNodeWithTag(ListingDetailScreenTags.CHOOSE_DATES_BUTTON).performClick()
    composeTestRule.mainClock.autoAdvance = true

    assertOnBookingRequest("Bosch drill set", listingId = "drill")
    assertEquals(Routes.LISTING_DETAIL, navController.previousBackStackEntry?.destination?.route)
  }

  @Test
  fun bookingRequestBack_returnsToTheListingDetail() {
    listingRepository.allListings = listOf(gracesDrill)
    setContent(FakeAuthRepository(currentUser = user))
    chooseDatesOn("Bosch drill set")
    composeTestRule.onNodeWithTag(BookingRequestScreenTags.SCREEN).assertIsDisplayed()

    composeTestRule.onNodeWithTag(BookingRequestScreenTags.BACK_BUTTON).performClick()

    assertOnListingDetail("Bosch drill set")
    assertCurrentRoute(Routes.LISTING_DETAIL, Routes.LISTING_ID, "drill")
  }

  @Test
  fun bookingRequest_sendsTheChosenDayAsTheViewer_andDoneReturnsToTheListingDetail() {
    val today = LocalDate.now()
    listingRepository.allListings = listOf(gracesDrill.copy(availableDates = setOf(today)))
    setContent(FakeAuthRepository(currentUser = user))
    chooseDatesOn("Bosch drill set")

    composeTestRule.onNodeWithTag(BookingRequestScreenTags.DATES_FIELD).performClick()
    composeTestRule.onNodeWithTag(AvailabilityCalendarTags.day(today)).performClick()
    composeTestRule.onNodeWithTag(AvailabilityCalendarSheetTags.DONE_BUTTON).performClick()
    composeTestRule
        .onNodeWithTag(BookingRequestScreenTags.SUBMIT_BUTTON)
        .performScrollTo()
        .performClick()

    composeTestRule.onNodeWithTag(BookingRequestScreenTags.SENT_MESSAGE).assertIsDisplayed()
    assertEquals(
        Booking(
            listingId = "drill",
            renterUid = user.uid,
            lenderUid = "uid-grace",
            days = setOf(today),
            // The drill's refund value, its price by default, kept on the booking (#32).
            agreedCompensation = gracesDrill.refundValue,
        ),
        bookingRepository.requestedBooking,
    )
    composeTestRule.onNodeWithTag(BookingRequestScreenTags.DONE_BUTTON).performClick()
    assertOnListingDetail("Bosch drill set")
  }

  /** Taps [tag] twice, the second time while the screen is still leaving after the first tap. */
  private fun doubleTap(tag: String) {
    composeTestRule.mainClock.autoAdvance = false
    composeTestRule.onNodeWithTag(tag).performClick()
    composeTestRule.mainClock.advanceTimeBy(100)
    composeTestRule.onNodeWithTag(tag).performClick()
    composeTestRule.mainClock.autoAdvance = true
  }

  @Test
  fun bookingRequestBack_tappedTwice_returnsToTheListingDetail() {
    listingRepository.allListings = listOf(gracesDrill)
    setContent(FakeAuthRepository(currentUser = user))
    chooseDatesOn("Bosch drill set")
    composeTestRule.onNodeWithTag(BookingRequestScreenTags.SCREEN).assertIsDisplayed()

    doubleTap(BookingRequestScreenTags.BACK_BUTTON)

    assertOnListingDetail("Bosch drill set")
    assertCurrentRoute(Routes.LISTING_DETAIL, Routes.LISTING_ID, "drill")
  }

  @Test
  fun bookingRequestDone_tappedTwice_returnsToTheListingDetail() {
    val today = LocalDate.now()
    listingRepository.allListings = listOf(gracesDrill.copy(availableDates = setOf(today)))
    setContent(FakeAuthRepository(currentUser = user))
    chooseDatesOn("Bosch drill set")
    composeTestRule.onNodeWithTag(BookingRequestScreenTags.DATES_FIELD).performClick()
    composeTestRule.onNodeWithTag(AvailabilityCalendarTags.day(today)).performClick()
    composeTestRule.onNodeWithTag(AvailabilityCalendarSheetTags.DONE_BUTTON).performClick()
    composeTestRule
        .onNodeWithTag(BookingRequestScreenTags.SUBMIT_BUTTON)
        .performScrollTo()
        .performClick()
    composeTestRule.onNodeWithTag(BookingRequestScreenTags.SENT_MESSAGE).assertIsDisplayed()

    doubleTap(BookingRequestScreenTags.DONE_BUTTON)

    assertOnListingDetail("Bosch drill set")
    assertCurrentRoute(Routes.LISTING_DETAIL, Routes.LISTING_ID, "drill")
  }

  @Test
  fun bookingRequestRoute_keepsAListingIdWithReservedCharacters() {
    listingRepository.allListings = listOf(gracesDrill.copy(listingId = "a/b?c d"))
    setContent(FakeAuthRepository(currentUser = user))

    chooseDatesOn("Bosch drill set")

    assertOnBookingRequest("Bosch drill set", listingId = "a/b?c d")
  }

  @Test
  fun signOut_fromTheBookingRequest_returnsToSignIn() {
    listingRepository.allListings = listOf(gracesDrill)
    val viewModel = setContent(FakeAuthRepository(currentUser = user))
    chooseDatesOn("Bosch drill set")
    composeTestRule.onNodeWithTag(BookingRequestScreenTags.SCREEN).assertIsDisplayed()

    viewModel.signOut()
    composeTestRule.waitForIdle()

    composeTestRule.onNodeWithTag(SignInScreenTags.SCREEN).assertIsDisplayed()
    assertNull(navController.previousBackStackEntry)
  }

  @Test
  fun editProfileButton_opensEditProfileAndCancelReturnsToProfile() {
    setContent(FakeAuthRepository(currentUser = user))
    openProfile()

    composeTestRule.onNodeWithTag(ProfileScreenTags.EDIT_PROFILE_BUTTON).performClick()
    composeTestRule.onNodeWithTag(EditProfileScreenTags.SCREEN).assertIsDisplayed()

    composeTestRule.onNodeWithTag(EditProfileScreenTags.CANCEL_BUTTON).performClick()
    composeTestRule.onNodeWithTag(ProfileScreenTags.SCREEN).assertIsDisplayed()
  }

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE) // Decoding and drawing the photo need real bitmaps.
  fun savedPhoto_showsOnEditProfile_andSavingOnlyTheBioDoesNotDownloadItAgain() {
    profileRepository.photo = redPhoto()
    profileRepository.defaultUser = user.copy(photoPath = "photo-path")
    setContent(FakeAuthRepository(currentUser = user))
    openProfile()
    composeTestRule.waitForAvatar(isRed = true)

    composeTestRule.onNodeWithTag(ProfileScreenTags.EDIT_PROFILE_BUTTON).performClick()
    composeTestRule.waitForAvatar(isRed = true)
    composeTestRule.onNodeWithTag(EditProfileScreenTags.BIO_FIELD).performTextInput("Hello")
    composeTestRule.onNodeWithTag(EditProfileScreenTags.SAVE_BUTTON).performClick()

    composeTestRule.onNodeWithTag(ProfileScreenTags.BIO).assertTextEquals("Hello")
    assertEquals(1, profileRepository.loadedPhotoPaths.size)
  }

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  fun savingANewPhoto_downloadsAndShowsIt() {
    profileRepository.defaultUser = user.copy(photoPath = "photo-path")
    setContent(FakeAuthRepository(currentUser = user))
    openProfile()
    composeTestRule.onNodeWithTag(ProfileScreenTags.EDIT_PROFILE_BUTTON).performClick()
    composeTestRule.onNodeWithTag(EditProfileScreenTags.CHANGE_PHOTO_BUTTON).performClick()
    profileRepository.photo = redPhoto()

    composeTestRule.onNodeWithTag(EditProfileScreenTags.SAVE_BUTTON).performClick()

    composeTestRule.waitForAvatar(isRed = true)
  }

  @Test
  fun profileLoadFailure_showsTheMappedErrorOnProfile() {
    profileRepository.observationFailure = UnknownHostException("firestore.googleapis.com")
    setContent(FakeAuthRepository(currentUser = user))

    openProfile()

    composeTestRule
        .onNodeWithTag(ProfileScreenTags.ERROR_MESSAGE, useUnmergedTree = true)
        .assertTextEquals(context.getString(R.string.error_network))
  }

  @Test
  fun photoRemovalFailure_staysOnEditProfileWithThePartialText_andSaveRetriesTheRemoval() {
    profileRepository.defaultUser = user.copy(photoPath = "photo-path")
    profileRepository.removeFailure = UnknownHostException("firebasestorage.googleapis.com")
    setContent(FakeAuthRepository(currentUser = user))
    openProfile()
    composeTestRule.onNodeWithTag(ProfileScreenTags.EDIT_PROFILE_BUTTON).performClick()

    composeTestRule.onNodeWithTag(EditProfileScreenTags.REMOVE_PHOTO_BUTTON).performClick()
    composeTestRule.onNodeWithTag(EditProfileScreenTags.BIO_FIELD).performTextInput("Hello")
    composeTestRule
        .onNodeWithTag(EditProfileScreenTags.SAVE_BUTTON)
        .performScrollTo()
        .performClick()

    composeTestRule.onNodeWithTag(EditProfileScreenTags.SCREEN).assertIsDisplayed()
    composeTestRule
        .onNodeWithTag(EditProfileScreenTags.ERROR_MESSAGE, useUnmergedTree = true)
        .performScrollTo()
        .assertTextEquals(context.getString(R.string.edit_profile_photo_not_removed))
    composeTestRule.onNodeWithTag(EditProfileScreenTags.BIO_FIELD).assertTextEquals("Hello")
    assertEquals("Hello", profileRepository.profileUpdates.last().bio)

    profileRepository.removeFailure = null
    composeTestRule
        .onNodeWithTag(EditProfileScreenTags.SAVE_BUTTON)
        .performScrollTo()
        .performClick()

    composeTestRule.onNodeWithTag(ProfileScreenTags.SCREEN).assertIsDisplayed()
    assertEquals(2, profileRepository.photoRemovals.size)
  }

  @Test
  fun savingProfile_returnsToProfileWithUpdatedBio() {
    setContent(FakeAuthRepository(currentUser = user))
    openProfile()

    composeTestRule.onNodeWithTag(ProfileScreenTags.EDIT_PROFILE_BUTTON).performClick()
    composeTestRule.onNodeWithTag(EditProfileScreenTags.BIO_FIELD).performTextInput("Hello")
    composeTestRule.onNodeWithTag(EditProfileScreenTags.SAVE_BUTTON).performClick()

    composeTestRule.onNodeWithTag(ProfileScreenTags.SCREEN).assertIsDisplayed()
    composeTestRule.onNodeWithTag(ProfileScreenTags.BIO).assertTextEquals("Hello")
    assertEquals("Hello", profileRepository.profileUpdates.last().bio)
  }

  @Test
  fun settingsButton_opensSettingsAndBackReturnsToProfile() {
    setContent(FakeAuthRepository(currentUser = user))
    openProfile()

    composeTestRule.onNodeWithTag(ProfileScreenTags.SETTINGS_BUTTON).performClick()
    composeTestRule.onNodeWithTag(SettingsScreenTags.SCREEN).assertIsDisplayed()

    composeTestRule.onNodeWithTag(SettingsScreenTags.BACK_BUTTON).performClick()
    composeTestRule.onNodeWithTag(ProfileScreenTags.SCREEN).assertIsDisplayed()
  }

  @Test
  fun blockedUsers_openFromSettingsAndUnblock() {
    safetyRepository.blocked.value = setOf("bob")
    setContent(FakeAuthRepository(currentUser = user))
    openSettings()

    composeTestRule
        .onNodeWithTag(SettingsScreenTags.BLOCKED_USERS_COUNT, useUnmergedTree = true)
        .assertTextEquals("1")
    composeTestRule.onNodeWithTag(SettingsScreenTags.BLOCKED_USERS_ROW).performClick()
    composeTestRule.onNodeWithTag(BlockedUsersScreenTags.row("bob")).assertIsDisplayed()

    composeTestRule.onNodeWithTag(BlockedUsersScreenTags.unblock("bob")).performClick()
    composeTestRule.onNodeWithTag(BlockedUsersScreenTags.EMPTY_STATE).assertIsDisplayed()
    assertTrue(safetyRepository.blocked.value.isEmpty())

    composeTestRule.onNodeWithTag(BlockedUsersScreenTags.BACK_BUTTON).performClick()
    composeTestRule.onNodeWithTag(SettingsScreenTags.SCREEN).assertIsDisplayed()
  }

  @Test
  fun walletFromSettings_connectsAndSavesTheWallet_andBackReturnsToSettings() {
    setContent(FakeAuthRepository(currentUser = user))
    openSettings()

    composeTestRule.onNodeWithTag(SettingsScreenTags.WALLET_BUTTON).performClick()
    composeTestRule.onNodeWithTag(WalletScreenTags.SCREEN).assertIsDisplayed()
    assertEquals(1, walletStarts)

    composeTestRule.onNodeWithTag(WalletScreenTags.CONNECT_BUTTON).performScrollTo().performClick()
    composeTestRule.onNodeWithTag(WALLET_SHEET).assertExists()
    // What AppKit does once the user approves in their wallet app.
    composeTestRule.runOnIdle { walletConnection.address.value = WALLET }

    composeTestRule.onNodeWithTag(WALLET_SHEET).assertDoesNotExist()
    composeTestRule.onNodeWithTag(WalletScreenTags.ADDRESS).assertTextEquals(WALLET)
    assertEquals(listOf<String?>(WALLET), walletRepository.saved)

    composeTestRule.onNodeWithTag(WalletScreenTags.BACK_BUTTON).performClick()
    composeTestRule.onNodeWithTag(SettingsScreenTags.SCREEN).assertIsDisplayed()
  }

  @Test
  fun blockedUsers_aFailedUnblockShowsAMessage() {
    safetyRepository.blocked.value = setOf("bob")
    safetyRepository.writeError =
        FirebaseFirestoreException("Denied", FirebaseFirestoreException.Code.PERMISSION_DENIED)
    setContent(FakeAuthRepository(currentUser = user))
    openSettings()
    composeTestRule.onNodeWithTag(SettingsScreenTags.BLOCKED_USERS_ROW).performClick()

    composeTestRule.onNodeWithTag(BlockedUsersScreenTags.unblock("bob")).performClick()

    composeTestRule
        .onNodeWithText(context.getString(AppError.PERMISSION_DENIED.messageRes))
        .assertIsDisplayed()
    composeTestRule.onNodeWithTag(BlockedUsersScreenTags.row("bob")).assertIsDisplayed()
  }

  @Test
  fun signOutFromSettings_returnsToSignInAndClearsBackStack() {
    val viewModel = setContent(FakeAuthRepository(currentUser = user))
    openSettings()

    composeTestRule.onNodeWithTag(SettingsScreenTags.SIGN_OUT_BUTTON).performClick()
    composeTestRule.onNodeWithTag(SettingsScreenTags.SIGN_OUT_CONFIRM).performClick()

    composeTestRule.onNodeWithTag(SignInScreenTags.SCREEN).assertIsDisplayed()
    assertNull(viewModel.uiState.value.user)
    assertEquals(Routes.SIGN_IN, navController.currentBackStackEntry?.destination?.route)
    assertNull(navController.previousBackStackEntry)
  }

  @Test
  fun signOutFromSettings_disablesSignOutUntilItFinishes() {
    val signOutGate = CompletableDeferred<Unit>()
    setContent(FakeAuthRepository(currentUser = user, signOutGate = signOutGate))
    openSettings()

    composeTestRule.onNodeWithTag(SettingsScreenTags.SIGN_OUT_BUTTON).performClick()
    composeTestRule.onNodeWithTag(SettingsScreenTags.SIGN_OUT_CONFIRM).performClick()

    composeTestRule.onNodeWithTag(SettingsScreenTags.SIGN_OUT_BUTTON).assertIsNotEnabled()
    signOutGate.complete(Unit)
    composeTestRule.onNodeWithTag(SignInScreenTags.SCREEN).assertIsDisplayed()
  }

  @Test
  fun cancellingSignOut_staysOnSettingsSignedIn() {
    val viewModel = setContent(FakeAuthRepository(currentUser = user))
    openSettings()

    composeTestRule.onNodeWithTag(SettingsScreenTags.SIGN_OUT_BUTTON).performClick()
    composeTestRule.onNodeWithTag(SettingsScreenTags.SIGN_OUT_CANCEL).performClick()

    composeTestRule.onNodeWithTag(SettingsScreenTags.SCREEN).assertIsDisplayed()
    assertNotNull(viewModel.uiState.value.user)
  }

  @Test
  fun failedSignOut_showsErrorAndStaysOnSettings() {
    setContent(
        FakeAuthRepository(currentUser = user, signOutError = UnknownHostException("No network"))
    )
    openSettings()

    composeTestRule.onNodeWithTag(SettingsScreenTags.SIGN_OUT_BUTTON).performClick()
    composeTestRule.onNodeWithTag(SettingsScreenTags.SIGN_OUT_CONFIRM).performClick()

    composeTestRule.onNodeWithText(NETWORK_MESSAGE).assertIsDisplayed()
    composeTestRule.onNodeWithText("No network").assertDoesNotExist()
    composeTestRule.onNodeWithTag(SettingsScreenTags.SCREEN).assertIsDisplayed()
  }

  @Test
  fun failedSignOut_clearsErrorOnceShown() {
    val viewModel =
        setContent(
            FakeAuthRepository(
                currentUser = user,
                signOutError = UnknownHostException("No network"),
            )
        )
    openSettings()
    composeTestRule.onNodeWithTag(SettingsScreenTags.SIGN_OUT_BUTTON).performClick()
    composeTestRule.onNodeWithTag(SettingsScreenTags.SIGN_OUT_CONFIRM).performClick()
    composeTestRule.onNodeWithText(NETWORK_MESSAGE).assertIsDisplayed()
    composeTestRule.waitForIdle()

    assertNull(viewModel.uiState.value.error)
  }

  @Test
  fun failedSignOut_errorDoesNotReturnOnNextVisit() {
    setContent(
        FakeAuthRepository(currentUser = user, signOutError = UnknownHostException("No network"))
    )
    openSettings()
    confirmSignOut()
    composeTestRule.onNodeWithText(NETWORK_MESSAGE).assertIsDisplayed()
    waitForSnackbarToDisappear(NETWORK_MESSAGE)

    composeTestRule.onNodeWithTag(SettingsScreenTags.BACK_BUTTON).performClick()
    composeTestRule.onNodeWithTag(ProfileScreenTags.SETTINGS_BUTTON).performClick()

    composeTestRule.onNodeWithTag(SettingsScreenTags.SCREEN).assertIsDisplayed()
    composeTestRule.onNodeWithText(NETWORK_MESSAGE).assertDoesNotExist()
  }

  @Test
  fun failedSignOut_snackbarIsShownOnlyOnce() {
    setContent(
        FakeAuthRepository(currentUser = user, signOutError = UnknownHostException("No network"))
    )
    openSettings()
    confirmSignOut()
    composeTestRule.onNodeWithText(NETWORK_MESSAGE).assertIsDisplayed()

    // The virtual clock, not waitUntil, so the test does not depend on how fast the machine is.
    // A short snackbar lasts 4 s; a second copy would appear once the first is dismissed.
    composeTestRule.mainClock.advanceTimeBy(5_000)
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithText(NETWORK_MESSAGE).assertDoesNotExist()
    composeTestRule.mainClock.advanceTimeBy(5_000)
    composeTestRule.waitForIdle()

    composeTestRule.onNodeWithTag(SettingsScreenTags.SCREEN).assertIsDisplayed()
    composeTestRule.onNodeWithText(NETWORK_MESSAGE).assertDoesNotExist()
  }

  @Test
  fun failedSignOut_repeatedFailureShowsErrorAgain() {
    setContent(
        FakeAuthRepository(currentUser = user, signOutError = UnknownHostException("No network"))
    )
    openSettings()
    confirmSignOut()
    composeTestRule.onNodeWithText(NETWORK_MESSAGE).assertIsDisplayed()
    waitForSnackbarToDisappear(NETWORK_MESSAGE)

    confirmSignOut()

    composeTestRule.onNodeWithText(NETWORK_MESSAGE).assertIsDisplayed()
  }

  private fun confirmSignOut() {
    composeTestRule.onNodeWithTag(SettingsScreenTags.SIGN_OUT_BUTTON).performClick()
    composeTestRule.onNodeWithTag(SettingsScreenTags.SIGN_OUT_CONFIRM).performClick()
  }

  private fun waitForSnackbarToDisappear(text: String) {
    composeTestRule.waitUntil(timeoutMillis = 10_000) {
      composeTestRule.onAllNodesWithText(text).fetchSemanticsNodes().isEmpty()
    }
  }

  @Test
  fun forgotPasswordLink_opensForgotPasswordAndBackReturnsToSignIn() {
    setContent(FakeAuthRepository(currentUser = null))

    composeTestRule.onNodeWithTag(SignInScreenTags.FORGOT_PASSWORD_LINK).performClick()
    composeTestRule.onNodeWithTag(ForgotPasswordScreenTags.SCREEN).assertIsDisplayed()

    composeTestRule.onNodeWithTag(ForgotPasswordScreenTags.BACK_BUTTON).performClick()
    composeTestRule.onNodeWithTag(SignInScreenTags.SCREEN).assertIsDisplayed()
  }

  @Test
  fun forgotPassword_sendsTheLinkThroughTheGivenRepository() {
    val repository = FakeAuthRepository(currentUser = null)
    setContent(repository)

    composeTestRule.onNodeWithTag(SignInScreenTags.FORGOT_PASSWORD_LINK).performClick()
    composeTestRule
        .onNodeWithTag(ForgotPasswordScreenTags.EMAIL_FIELD)
        .performTextInput("ada@epfl.ch")
    composeTestRule.onNodeWithTag(ForgotPasswordScreenTags.SEND_BUTTON).performClick()

    composeTestRule.onNodeWithTag(ForgotPasswordScreenTags.SENT_MESSAGE).assertIsDisplayed()
    assertEquals(listOf("ada@epfl.ch"), repository.resetEmails)

    // "Back to sign in" leaves the screen, and coming back starts with an empty form.
    composeTestRule.onNodeWithTag(ForgotPasswordScreenTags.BACK_TO_SIGN_IN_LINK).performClick()
    composeTestRule.onNodeWithTag(SignInScreenTags.FORGOT_PASSWORD_LINK).performClick()
    composeTestRule.onNodeWithTag(ForgotPasswordScreenTags.SENT_MESSAGE).assertDoesNotExist()
  }

  @Test
  fun everyDestination_isEitherSignedInOrSignedOut() {
    val signedOutRoutes =
        setOf(Routes.LOADING, Routes.SIGN_IN, Routes.CREATE_ACCOUNT, Routes.FORGOT_PASSWORD)
    setContent(FakeAuthRepository(currentUser = user))

    val destinations = navController.graph.map { it.route }.toSet()
    val declared = signedOutRoutes + signedInRoutes

    assertEquals(
        "Add these screens to signedInRoutes or signedOutRoutes",
        emptySet<String?>(),
        destinations - declared,
    )
    assertEquals(
        "These routes are not in the nav graph",
        emptySet<String>(),
        declared - destinations,
    )
    assertEquals(emptySet<String>(), signedOutRoutes intersect signedInRoutes)
  }

  @Test
  fun signOut_returnsToSignInAndClearsBackStack() {
    val repository = FakeAuthRepository(currentUser = user)
    val viewModel = AuthViewModel(repository)
    composeTestRule.setContent {
      navController = rememberNavController()
      AppNavHost(
          authViewModel = viewModel,
          authRepository = repository,
          profileRepository = profileRepository,
          listingRepository = listingRepository,
          photoStorage = photoStorage,
          editPhotoStorage = editPhotoStorage,
          chatRepository = chatRepository,
          bookingRepository = bookingRepository,
          reviewRepository = reviewRepository,
          trustSummaryRepository = trustSummaryRepository,
          locationRepository = locationRepository,
          placeNameRepository = FakePlaceNameRepository(),
          connectivityRepository = FakeConnectivityRepository(),
          photoOutbox = FakePhotoOutbox(),
          pendingListingQueue = FakePendingListingQueue(),
          profilePhotoCache = FakeProfilePhotoCache(),
          pendingProfileEdits = FakePendingProfileEditStore(),
          toolboxSyncLog = FakeToolboxSyncLog(),
          safetyRepository = safetyRepository,
          notificationPermissionStore = notificationPermissionStore,
          navController = navController,
          listingsMap = mapStandIn,
      )
    }
    openProfile()
    composeTestRule.onNodeWithTag(ProfileScreenTags.EDIT_PROFILE_BUTTON).performClick()
    composeTestRule.onNodeWithTag(EditProfileScreenTags.SCREEN).assertIsDisplayed()

    viewModel.signOut()
    composeTestRule.waitForIdle()

    composeTestRule.onNodeWithTag(SignInScreenTags.SCREEN).assertIsDisplayed()
    assertEquals(Routes.SIGN_IN, navController.currentBackStackEntry?.destination?.route)
    assertNull(navController.previousBackStackEntry)
  }

  @Test
  fun persistedUnverifiedUser_startsOnVerifyEmailWithoutMessage() {
    setContent(
        FakeAuthRepository(
            currentUser = unverifiedUser,
            refreshUserResult = Result.success(unverifiedUser),
        )
    )

    composeTestRule.onNodeWithTag(VerifyEmailScreenTags.SCREEN).assertIsDisplayed()
    composeTestRule.onNodeWithTag(VerifyEmailScreenTags.EMAIL_TEXT).assertTextEquals("ada@epfl.ch")
    composeTestRule.onNodeWithTag(VerifyEmailScreenTags.ERROR_MESSAGE).assertDoesNotExist()
  }

  @Test
  fun signIn_unverifiedUser_opensVerifyEmail() {
    setContent(
        FakeAuthRepository(
            currentUser = null,
            signInResult = Result.success(unverifiedUser),
            refreshUserResult = Result.success(unverifiedUser),
        )
    )

    composeTestRule.onNodeWithTag(SignInScreenTags.EMAIL_FIELD).performTextInput("ada@epfl.ch")
    composeTestRule.onNodeWithTag(SignInScreenTags.PASSWORD_FIELD).performTextInput("secret1")
    composeTestRule.onNodeWithTag(SignInScreenTags.SIGN_IN_BUTTON).performClick()

    composeTestRule.onNodeWithTag(VerifyEmailScreenTags.SCREEN).assertIsDisplayed()
  }

  @Test
  fun emailVerifiedOutsideTheApp_opensBrowseWithoutSigningInAgain() {
    // The cached session still says unverified, but the server already knows about the link.
    setContent(
        FakeAuthRepository(currentUser = unverifiedUser, refreshUserResult = Result.success(user))
    )

    composeTestRule.onNodeWithTag(BrowseScreenTags.SCREEN).assertIsDisplayed()
  }

  @Test
  fun checkButton_onceVerified_opensBrowseAndClearsBackStack() {
    lateinit var navController: NavHostController
    val repository =
        FakeAuthRepository(
            currentUser = unverifiedUser,
            refreshUserResult = Result.success(unverifiedUser),
        )
    val viewModel = AuthViewModel(repository)
    composeTestRule.setContent {
      navController = rememberNavController()
      AppNavHost(
          authViewModel = viewModel,
          authRepository = repository,
          profileRepository = profileRepository,
          listingRepository = listingRepository,
          photoStorage = photoStorage,
          editPhotoStorage = editPhotoStorage,
          chatRepository = chatRepository,
          bookingRepository = bookingRepository,
          reviewRepository = reviewRepository,
          trustSummaryRepository = trustSummaryRepository,
          locationRepository = locationRepository,
          placeNameRepository = FakePlaceNameRepository(),
          connectivityRepository = FakeConnectivityRepository(),
          photoOutbox = FakePhotoOutbox(),
          pendingListingQueue = FakePendingListingQueue(),
          profilePhotoCache = FakeProfilePhotoCache(),
          pendingProfileEdits = FakePendingProfileEditStore(),
          toolboxSyncLog = FakeToolboxSyncLog(),
          safetyRepository = safetyRepository,
          notificationPermissionStore = notificationPermissionStore,
          navController = navController,
          listingsMap = mapStandIn,
      )
    }
    composeTestRule.onNodeWithTag(VerifyEmailScreenTags.SCREEN).assertIsDisplayed()

    repository.refreshUserResult = Result.success(user)
    composeTestRule.onNodeWithTag(VerifyEmailScreenTags.CHECK_BUTTON).performClick()

    composeTestRule.onNodeWithTag(BrowseScreenTags.SCREEN).assertIsDisplayed()
    assertEquals(Routes.BROWSE, navController.currentBackStackEntry?.destination?.route)
    assertNull(navController.previousBackStackEntry)
    assertEquals(true, viewModel.uiState.value.user?.isEmailVerified)
  }

  @Test
  fun signOut_fromVerifyEmail_returnsToSignIn() {
    val viewModel =
        setContent(
            FakeAuthRepository(
                currentUser = unverifiedUser,
                refreshUserResult = Result.success(unverifiedUser),
            )
        )
    composeTestRule.onNodeWithTag(VerifyEmailScreenTags.SCREEN).assertIsDisplayed()

    viewModel.signOut()
    composeTestRule.waitForIdle()

    composeTestRule.onNodeWithTag(SignInScreenTags.SCREEN).assertIsDisplayed()
  }

  @Test
  fun useAnotherAccountLink_fromVerifyEmail_signsOutAndReturnsToSignIn() {
    val viewModel =
        setContent(
            FakeAuthRepository(
                currentUser = unverifiedUser,
                refreshUserResult = Result.success(unverifiedUser),
            )
        )

    composeTestRule.onNodeWithTag(VerifyEmailScreenTags.USE_ANOTHER_ACCOUNT_LINK).performClick()

    composeTestRule.onNodeWithTag(SignInScreenTags.SCREEN).assertIsDisplayed()
    assertNull(viewModel.uiState.value.user)
  }

  @Test
  fun backArrow_fromVerifyEmail_signsOutAndReturnsToSignIn() {
    val viewModel =
        setContent(
            FakeAuthRepository(
                currentUser = unverifiedUser,
                refreshUserResult = Result.success(unverifiedUser),
            )
        )

    composeTestRule.onNodeWithTag(VerifyEmailScreenTags.BACK_BUTTON).performClick()

    composeTestRule.onNodeWithTag(SignInScreenTags.SCREEN).assertIsDisplayed()
    assertNull(viewModel.uiState.value.user)
  }

  @Test
  fun bottomBar_isShownOnEveryTab() {
    setContent(FakeAuthRepository(currentUser = user))

    composeTestRule.onNodeWithTag(BrowseScreenTags.SCREEN).assertIsDisplayed()
    composeTestRule.onNodeWithTag(BottomBarTags.BAR).assertIsDisplayed()

    openMap()
    composeTestRule.onNodeWithTag(BottomBarTags.BAR).assertIsDisplayed()

    openCreateListing()
    composeTestRule.onNodeWithTag(BottomBarTags.BAR).assertIsDisplayed()

    openInbox()
    composeTestRule.onNodeWithTag(BottomBarTags.BAR).assertIsDisplayed()

    openProfile()
    composeTestRule.onNodeWithTag(BottomBarTags.BAR).assertIsDisplayed()
  }

  @Test
  fun mapTab_isSecond_betweenBrowseAndCreateListing() {
    setContent(FakeAuthRepository(currentUser = user))

    fun left(tag: String) = composeTestRule.onNodeWithTag(tag).getBoundsInRoot().left
    assertTrue(left(BottomBarTags.BROWSE_TAB) < left(BottomBarTags.MAP_TAB))
    assertTrue(left(BottomBarTags.MAP_TAB) < left(BottomBarTags.CREATE_LISTING_TAB))
  }

  @Test
  fun mapTab_showsOtherUsersListingsWithALocation_andReloadsWhenComingBack() {
    val rolex = ListingLocation(46.5185, 6.5683, "Rolex Learning Center")
    listingRepository.allListings =
        listOf(
            gracesDrill.copy(location = rolex),
            gracesDrill.copy(listingId = "nowhere", title = "No location"),
        )
    setContent(FakeAuthRepository(currentUser = user))

    openMap()
    composeTestRule.waitForIdle()
    assertEquals(listOf("drill"), mapState?.markers?.map { it.id })

    // A listing placed meanwhile shows when the renter comes back to the tab.
    listingRepository.allListings =
        listingRepository.allListings + gracesDrill.copy(listingId = "tent", location = rolex)
    openBrowse()
    openMap()
    composeTestRule.waitForIdle()

    assertEquals(listOf("drill", "tent"), mapState?.markers?.map { it.id })
  }

  @Test
  fun campusPickedOnTheMap_isUsedByBrowse_withoutAskingAgain() {
    listingRepository.allListings =
        listOf(
            gracesDrill.copy(location = ListingLocation(46.5185, 6.5683, "Rolex Learning Center"))
        )
    setContent(FakeAuthRepository(currentUser = user))
    openMap()
    composeTestRule.onNodeWithTag(MapLocationTags.NOT_NOW_BUTTON).performClick()
    composeTestRule.onNodeWithTag(MapLocationTags.campusButton(Campus.EPFL)).performClick()

    openBrowse()
    composeTestRule.waitForIdle()

    // One place says where the renter is (#467): Browse measures from the campus picked on the map.
    composeTestRule.onNodeWithTag(BrowseScreenTags.CHANGE_CAMPUS_BUTTON).assertIsDisplayed()
    composeTestRule.onNodeWithTag(BrowseScreenTags.SHOW_DISTANCES_BUTTON).assertDoesNotExist()
    composeTestRule.onNodeWithText("Under 1 km", substring = true).assertIsDisplayed()
  }

  @Test
  fun mapTab_markerPreview_opensTheListingDetail_andBackKeepsThePreview() {
    listingRepository.allListings =
        listOf(
            gracesDrill.copy(location = ListingLocation(46.5185, 6.5683, "Rolex Learning Center"))
        )
    setContent(FakeAuthRepository(currentUser = user))
    openMap()
    // Robolectric has no location permission: say "Not now" and pick EPFL, so the location card
    // doesn't cover the bottom of the map where the preview shows.
    composeTestRule.onNodeWithTag(MapLocationTags.NOT_NOW_BUTTON).performClick()
    composeTestRule.onNodeWithTag(MapLocationTags.campusButton(Campus.EPFL)).performClick()
    composeTestRule.waitForIdle()

    composeTestRule.onNodeWithTag(StandInMapTags.marker("drill")).performClick()
    composeTestRule.onNodeWithTag(MapScreenTags.PREVIEW).performClick()
    composeTestRule.waitForIdle()

    composeTestRule.onNodeWithTag(ListingDetailScreenTags.SCREEN).assertIsDisplayed()
    composeTestRule.onNodeWithTag(ListingDetailScreenTags.TITLE).assertTextEquals(gracesDrill.title)

    // The map's ViewModel stays on the back stack, so the renter finds the same preview.
    Espresso.pressBack()
    composeTestRule.waitForIdle()
    assertEquals(Routes.MAP, navController.currentBackStackEntry?.destination?.route)
    // The same listing's preview, not just any preview.
    composeTestRule
        .onNodeWithTag(MapScreenTags.PREVIEW)
        .assertIsDisplayed()
        .assert(hasText(gracesDrill.title))
  }

  @Test
  fun bottomBar_isHiddenOnLoading() {
    setContent(FakeAuthRepository(currentUserGate = CompletableDeferred()))

    composeTestRule.onNodeWithTag(AppNavHostTags.LOADING).assertIsDisplayed()
    assertBottomBarHidden()
  }

  @Test
  fun bottomBar_isHiddenOnAuthScreens() {
    setContent(FakeAuthRepository(currentUser = null))

    composeTestRule.onNodeWithTag(SignInScreenTags.SCREEN).assertIsDisplayed()
    assertBottomBarHidden()

    composeTestRule.onNodeWithTag(SignInScreenTags.CREATE_ACCOUNT_LINK).performClick()
    composeTestRule.onNodeWithTag(CreateAccountScreenTags.SCREEN).assertIsDisplayed()
    assertBottomBarHidden()

    composeTestRule.onNodeWithTag(CreateAccountScreenTags.BACK_BUTTON).performClick()
    composeTestRule.onNodeWithTag(SignInScreenTags.FORGOT_PASSWORD_LINK).performClick()
    composeTestRule.onNodeWithTag(ForgotPasswordScreenTags.SCREEN).assertIsDisplayed()
    assertBottomBarHidden()
  }

  @Test
  fun bottomBar_isHiddenOnVerifyEmail() {
    setContent(
        FakeAuthRepository(
            currentUser = unverifiedUser,
            refreshUserResult = Result.success(unverifiedUser),
        )
    )

    composeTestRule.onNodeWithTag(VerifyEmailScreenTags.SCREEN).assertIsDisplayed()
    assertBottomBarHidden()
  }

  @Test
  fun bottomBar_isHiddenOnEditProfileAndSettings() {
    setContent(FakeAuthRepository(currentUser = user))
    openProfile()

    composeTestRule.onNodeWithTag(ProfileScreenTags.EDIT_PROFILE_BUTTON).performClick()
    composeTestRule.onNodeWithTag(EditProfileScreenTags.SCREEN).assertIsDisplayed()
    assertBottomBarHidden()

    composeTestRule.onNodeWithTag(EditProfileScreenTags.CANCEL_BUTTON).performClick()
    composeTestRule.onNodeWithTag(ProfileScreenTags.SETTINGS_BUTTON).performClick()
    composeTestRule.onNodeWithTag(SettingsScreenTags.SCREEN).assertIsDisplayed()
    assertBottomBarHidden()
  }

  @Test
  fun tabContent_endsAboveTheBottomBar() {
    setContent(FakeAuthRepository(currentUser = user))

    composeTestRule.onNodeWithTag(BrowseScreenTags.SCREEN).assertIsDisplayed()
    assertEndsAboveBottomBar(BrowseScreenTags.SCREEN)

    openCreateListing()
    assertEndsAboveBottomBar(CreateListingScreenTags.SCREEN)

    openProfile()
    assertEndsAboveBottomBar(ProfileScreenTags.SCREEN)
  }

  @Test
  fun selectedTab_reportsSelectedSemantics() {
    val isTab = SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab)
    setContent(FakeAuthRepository(currentUser = user))

    composeTestRule.onNodeWithTag(BottomBarTags.BROWSE_TAB).assertIsSelected().assert(isTab)
    composeTestRule
        .onNodeWithTag(BottomBarTags.CREATE_LISTING_TAB)
        .assertIsNotSelected()
        .assert(isTab)
    composeTestRule
        .onNodeWithTag(BottomBarTags.CONVERSATIONS_TAB)
        .assertIsNotSelected()
        .assert(isTab)
    composeTestRule.onNodeWithTag(BottomBarTags.PROFILE_TAB).assertIsNotSelected().assert(isTab)

    openCreateListing()

    composeTestRule.onNodeWithTag(BottomBarTags.BROWSE_TAB).assertIsNotSelected()
    composeTestRule.onNodeWithTag(BottomBarTags.CREATE_LISTING_TAB).assertIsSelected()

    openInbox()

    composeTestRule.onNodeWithTag(BottomBarTags.CREATE_LISTING_TAB).assertIsNotSelected()
    composeTestRule.onNodeWithTag(BottomBarTags.CONVERSATIONS_TAB).assertIsSelected()

    openProfile()

    composeTestRule.onNodeWithTag(BottomBarTags.CONVERSATIONS_TAB).assertIsNotSelected()
    composeTestRule.onNodeWithTag(BottomBarTags.PROFILE_TAB).assertIsSelected()
  }

  @Test
  fun conversationsTab_showsTheSignedInUsersConversations() {
    val drill =
        Conversation(
            listingId = "drill",
            listingTitle = "Bosch drill",
            renterUid = user.uid,
            lenderUid = "lender",
        )
    chatRepository.myConversations.value = Result.success(listOf(drill))
    setContent(FakeAuthRepository(currentUser = user))

    openInbox()

    // A button: tapping it opens the conversation.
    composeTestRule
        .onNodeWithTag(InboxScreenTags.row(drill.id))
        .assertIsDisplayed()
        .assertHasClickAction()
  }

  /** Grace rents Ada's drill: Ada is the lender of this conversation. */
  private val adasDrillRentedByGrace =
      Conversation(
          listingId = "drill",
          listingTitle = "Bosch drill set",
          renterUid = "uid-grace",
          lenderUid = user.uid,
      )

  /** Ada rents Grace's drill: Ada is the renter of this conversation. */
  private val gracesDrillRentedByAda =
      Conversation(
          listingId = "drill",
          listingTitle = "Bosch drill set",
          renterUid = user.uid,
          lenderUid = "uid-grace",
      )

  /** Opens the Conversations tab and taps the row of [conversation]. */
  private fun openFromInbox(conversation: Conversation) {
    openInbox()
    composeTestRule.onNodeWithTag(InboxScreenTags.row(conversation.id)).performClick()
  }

  @Test
  fun inboxRow_ofARenter_opensTheirConversation() {
    listingRepository.allListings = listOf(gracesDrill)
    chatRepository.myConversations.value = Result.success(listOf(gracesDrillRentedByAda))
    giveMessageTo("drill_uid-ada")
    setContent(FakeAuthRepository(currentUser = user))

    openFromInbox(gracesDrillRentedByAda)

    assertOnConversation("Bosch drill set", listingId = "drill", renterUid = user.uid)
    composeTestRule.onNodeWithTag(ConversationScreenTags.myMessage("m1")).assertIsDisplayed()
    assertBottomBarHidden()
  }

  @Test
  fun inboxRow_ofALender_opensTheRentersConversation() {
    listingRepository.allListings = listOf(gracesDrill.copy(ownerUid = user.uid))
    chatRepository.myConversations.value = Result.success(listOf(adasDrillRentedByGrace))
    giveMessageTo(
        "drill_uid-grace",
        ChatMessage("m2", "uid-grace", "Can I pick it up today?", Instant.EPOCH),
    )
    setContent(FakeAuthRepository(currentUser = user))

    openFromInbox(adasDrillRentedByGrace)

    // The renter's conversation, not one where Ada would rent her own drill.
    assertOnConversation("Bosch drill set", listingId = "drill", renterUid = "uid-grace")
    composeTestRule.onNodeWithTag(ConversationScreenTags.theirMessage("m2")).assertIsDisplayed()
  }

  @Test
  fun conversationBack_returnsToTheInbox() {
    listingRepository.allListings = listOf(gracesDrill)
    chatRepository.myConversations.value = Result.success(listOf(gracesDrillRentedByAda))
    setContent(FakeAuthRepository(currentUser = user))
    openFromInbox(gracesDrillRentedByAda)
    composeTestRule.onNodeWithTag(ConversationScreenTags.SCREEN).assertIsDisplayed()

    composeTestRule.onNodeWithTag(ConversationScreenTags.BACK_BUTTON).performClick()

    composeTestRule
        .onNodeWithTag(InboxScreenTags.row(gracesDrillRentedByAda.id))
        .assertIsDisplayed()
    assertEquals(Routes.INBOX, navController.currentBackStackEntry?.destination?.route)
  }

  @Test
  fun conversationListing_opensItsDetail_andBackReturnsToTheConversation() {
    listingRepository.allListings = listOf(gracesDrill)
    chatRepository.myConversations.value = Result.success(listOf(gracesDrillRentedByAda))
    setContent(FakeAuthRepository(currentUser = user))
    openFromInbox(gracesDrillRentedByAda)

    composeTestRule.onNodeWithTag(ConversationScreenTags.LISTING_SUMMARY).performClick()

    assertOnListingDetail("Bosch drill set")
    assertCurrentRoute(Routes.LISTING_DETAIL, Routes.LISTING_ID, "drill")
    composeTestRule.onNodeWithTag(ListingDetailScreenTags.BACK_BUTTON).performClick()
    assertOnConversation("Bosch drill set", listingId = "drill", renterUid = user.uid)
  }

  @Test
  fun backToTheConversationsTab_keepsTheInboxWithoutLoadingItAgain() {
    val drill =
        Conversation(
            listingId = "drill",
            listingTitle = "Bosch drill",
            renterUid = user.uid,
            lenderUid = "lender",
        )
    chatRepository.myConversations.value = Result.success(listOf(drill))
    setContent(FakeAuthRepository(currentUser = user))
    openInbox()

    openBrowse()
    openInbox()

    composeTestRule.onNodeWithTag(InboxScreenTags.row(drill.id)).assertIsDisplayed()
    composeTestRule.onNodeWithTag(InboxScreenTags.LOADING_INDICATOR).assertDoesNotExist()
    // A new load would read the drill listing again.
    assertEquals(1, listingRepository.getListingCalls)
  }

  @Test
  fun emptyInbox_browseListingsOpensTheBrowseTab() {
    setContent(FakeAuthRepository(currentUser = user))
    openInbox()

    composeTestRule.onNodeWithTag(InboxScreenTags.BROWSE_BUTTON).performClick()

    composeTestRule.onNodeWithTag(BrowseScreenTags.SCREEN).assertIsDisplayed()
    composeTestRule.onNodeWithTag(BottomBarTags.BROWSE_TAB).assertIsSelected()
    assertEquals(Routes.BROWSE, navController.currentBackStackEntry?.destination?.route)
    assertNull(navController.previousBackStackEntry)
  }

  @Test
  fun signOutOnTheInbox_returnsToSignIn() {
    val viewModel = setContent(FakeAuthRepository(currentUser = user))
    openInbox()

    viewModel.signOut()
    composeTestRule.waitForIdle()

    composeTestRule.onNodeWithTag(SignInScreenTags.SCREEN).assertIsDisplayed()
    assertNull(navController.previousBackStackEntry)
  }

  @Test
  fun repeatedTabSwitches_doNotGrowTheBackStack() {
    setContent(FakeAuthRepository(currentUser = user))
    composeTestRule.onNodeWithTag(BrowseScreenTags.SCREEN).assertIsDisplayed()

    repeat(3) {
      openCreateListing()
      openProfile()
      openBrowse()
    }

    assertEquals(Routes.BROWSE, navController.currentBackStackEntry?.destination?.route)
    assertNull(navController.previousBackStackEntry)
  }

  @Test
  fun tappingTheCurrentTab_doesNothing() {
    setContent(FakeAuthRepository(currentUser = user))
    composeTestRule.onNodeWithTag(BrowseScreenTags.SCREEN).assertIsDisplayed()

    val browseEntry = navController.currentBackStackEntry
    composeTestRule.onNodeWithTag(BottomBarTags.BROWSE_TAB).performClick()
    composeTestRule.waitForIdle()
    assertSame(browseEntry, navController.currentBackStackEntry)
    assertNull(navController.previousBackStackEntry)

    openProfile()
    val profileEntry = navController.currentBackStackEntry
    composeTestRule.onNodeWithTag(BottomBarTags.PROFILE_TAB).performClick()
    composeTestRule.waitForIdle()
    assertSame(profileEntry, navController.currentBackStackEntry)
    assertSame(browseEntry, navController.previousBackStackEntry)
  }

  // Profile only scrolls as a page on a window too short to fit it, like this one.
  @Config(qualifiers = "h400dp")
  @Test
  fun switchingAwayFromProfileAndBack_restoresItsEntryAndScrollPosition() {
    setContent(FakeAuthRepository(currentUser = user))
    openProfile()
    val entryId = navController.currentBackStackEntry?.id
    val scrollable = composeTestRule.onNode(hasScrollAction())
    scrollable.performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, 40f) }
    composeTestRule.waitForIdle()
    val scrolled = profileScrollPosition()
    assertTrue(scrolled > 0f)

    openBrowse()
    openProfile()

    assertEquals(entryId, navController.currentBackStackEntry?.id)
    assertEquals(scrolled, profileScrollPosition(), 0f)
  }

  @Test
  fun createListingForm_survivesSwitchingTabs() {
    setContent(FakeAuthRepository(currentUser = user))
    openCreateListing()
    composeTestRule.onNodeWithTag(CreateListingScreenTags.TITLE_FIELD).performTextInput("Drill")

    openProfile()
    openCreateListing()

    composeTestRule.onNodeWithTag(CreateListingScreenTags.TITLE_FIELD).assertTextEquals("Drill")
  }

  @Test
  fun backFromCreateListing_returnsToBrowseAndKeepsTheForm() {
    setContent(FakeAuthRepository(currentUser = user))
    openCreateListing()
    composeTestRule.onNodeWithTag(CreateListingScreenTags.TITLE_FIELD).performTextInput("Drill")

    Espresso.pressBack()

    composeTestRule.onNodeWithTag(BrowseScreenTags.SCREEN).assertIsDisplayed()
    assertNull(navController.previousBackStackEntry)
    openCreateListing()
    composeTestRule.onNodeWithTag(CreateListingScreenTags.TITLE_FIELD).assertTextEquals("Drill")
  }

  @Test
  fun publishing_opensBrowseWithoutTheOwnListingAndLeavesAnEmptyForm() {
    setContent(FakeAuthRepository(currentUser = user))
    composeTestRule.onNodeWithTag(BrowseScreenTags.SCREEN).assertIsDisplayed()
    openCreateListing()

    publishListing("Bosch drill set")

    composeTestRule.onNodeWithTag(BrowseScreenTags.SCREEN).assertIsDisplayed()
    composeTestRule.onNodeWithTag(BottomBarTags.BROWSE_TAB).assertIsSelected()
    // Saved as the user's own, so Browse hides it on purpose.
    assertEquals(user.uid, listingRepository.allListings.single().ownerUid)
    composeTestRule.onNodeWithText("Bosch drill set").assertDoesNotExist()
    assertNull(navController.previousBackStackEntry)
    // Not rebuilt: two loads on opening (the fake answers before the resume reload), one on return.
    assertEquals(3, listingRepository.getAllListingsCalls)

    openCreateListing()
    composeTestRule
        .onNodeWithTag(CreateListingScreenTags.TITLE_FIELD)
        .assert(SemanticsMatcher.expectValue(SemanticsProperties.EditableText, AnnotatedString("")))
    composeTestRule.onNodeWithTag(CreateListingScreenTags.CREATE_BUTTON).assertIsEnabled()
    composeTestRule.onNodeWithText("Bosch drill set").assertDoesNotExist()
  }

  @Test
  fun publishingFailure_staysOnTheFormWithTheError() {
    setContent(FakeAuthRepository(currentUser = user))
    composeTestRule.onNodeWithTag(BrowseScreenTags.SCREEN).assertIsDisplayed()
    openCreateListing()
    listingRepository.failure = UnknownHostException("Network down")

    publishListing("Bosch drill set")

    composeTestRule
        .onNodeWithTag(CreateListingScreenTags.ERROR_MESSAGE)
        .assertTextEquals(context.getString(R.string.error_network))
    composeTestRule.onNodeWithText("Network down").assertDoesNotExist()
    assertEquals(Routes.CREATE_LISTING, navController.currentBackStackEntry?.destination?.route)
    composeTestRule
        .onNodeWithTag(CreateListingScreenTags.TITLE_FIELD)
        .assertTextEquals("Bosch drill set")
  }

  private val publishedMessage
    get() = context.getString(R.string.listing_published)

  private val publishFailedMessage
    get() =
        context.getString(
            R.string.listing_publish_failed,
            context.getString(R.string.error_network),
        )

  /** Starts publishing a listing, held until the returned gate completes, and opens Profile. */
  private fun publishThenOpenProfile(): CompletableDeferred<Unit> {
    composeTestRule.onNodeWithTag(BrowseScreenTags.SCREEN).assertIsDisplayed()
    openCreateListing()
    val upload = CompletableDeferred<Unit>()
    listingRepository.gate = upload
    publishListing("Bosch drill set")
    openProfile()
    return upload
  }

  @Test
  fun publishingSucceededWhileOnAnotherTab_saysSoThere_andTheFormIsEmptyOnComingBack() {
    setContent(FakeAuthRepository(currentUser = user))
    val upload = publishThenOpenProfile()

    composeTestRule.runOnIdle { upload.complete(Unit) }

    composeTestRule.onNodeWithText(publishedMessage).assertIsDisplayed()
    composeTestRule.onNodeWithTag(BottomBarTags.PROFILE_TAB).assertIsSelected()
    assertEquals(user.uid, listingRepository.allListings.single().ownerUid)
    openCreateListing()
    assertEquals(Routes.CREATE_LISTING, navController.currentDestination?.route)
    composeTestRule.onNodeWithTag(CreateListingScreenTags.TITLE_FIELD).assertIsDisplayed()
    composeTestRule.onNodeWithText("Bosch drill set").assertDoesNotExist()
    composeTestRule
        .onNodeWithTag(CreateListingScreenTags.TITLE_FIELD)
        .assert(SemanticsMatcher.expectValue(SemanticsProperties.EditableText, AnnotatedString("")))
    composeTestRule.onNodeWithTag(CreateListingScreenTags.CREATE_BUTTON).assertIsEnabled()
  }

  @Test
  fun publishingSucceededWhileOnBrowse_keepsItsSearch() {
    setContent(FakeAuthRepository(currentUser = user))
    val upload = publishThenOpenProfile()
    openBrowse()
    composeTestRule.onNodeWithTag(BrowseScreenTags.SEARCH_FIELD).performTextInput("drill")

    composeTestRule.runOnIdle { upload.complete(Unit) }

    composeTestRule.onNodeWithText(publishedMessage).assertIsDisplayed()
    composeTestRule.onNodeWithTag(BottomBarTags.BROWSE_TAB).assertIsSelected()
    composeTestRule.onNodeWithTag(BrowseScreenTags.SEARCH_FIELD).assertTextEquals("drill")
    // Not rebuilt: two loads on opening (the fake answers before the resume reload), one on return.
    assertEquals(3, listingRepository.getAllListingsCalls)
  }

  @Test
  fun publishingFailedWhileOnAnotherTab_saysSoThere_andOpenShowsTheFormWithTheError() {
    setContent(FakeAuthRepository(currentUser = user))
    val upload = publishThenOpenProfile()

    composeTestRule.runOnIdle {
      listingRepository.failure = UnknownHostException("Network down")
      upload.complete(Unit)
    }

    composeTestRule.onNodeWithText(publishFailedMessage).assertIsDisplayed()
    composeTestRule.onNodeWithTag(BottomBarTags.PROFILE_TAB).assertIsSelected()
    composeTestRule
        .onNodeWithText(context.getString(R.string.listing_publish_failed_open))
        .performClick()
    composeTestRule.onNodeWithTag(BottomBarTags.CREATE_LISTING_TAB).assertIsSelected()
    composeTestRule
        .onNodeWithTag(CreateListingScreenTags.ERROR_MESSAGE)
        .assertTextEquals(context.getString(R.string.error_network))
    composeTestRule
        .onNodeWithTag(CreateListingScreenTags.TITLE_FIELD)
        .assertTextEquals("Bosch drill set")
    assertTrue(listingRepository.allListings.isEmpty())
  }

  @Test
  fun publishingFailedWhileOnAnotherTab_isToldAgainAfterARotation() {
    val repository = FakeAuthRepository(currentUser = user)
    restoreSavedState(
        before = repository,
        keptAuthViewModel = AuthViewModel(repository),
        keepsActivityViewModels = true,
    ) {
      val upload = publishThenOpenProfile()
      composeTestRule.runOnIdle {
        listingRepository.failure = UnknownHostException("Network down")
        upload.complete(Unit)
      }
      composeTestRule.onNodeWithText(publishFailedMessage).assertIsDisplayed()
    }

    composeTestRule.onNodeWithTag(BottomBarTags.PROFILE_TAB).assertIsSelected()
    composeTestRule.onNodeWithText(publishFailedMessage).assertIsDisplayed()
  }

  @Test
  fun publishingFailedOnTheForm_isNotToldAgainOnLeavingIt() {
    setContent(FakeAuthRepository(currentUser = user))
    composeTestRule.onNodeWithTag(BrowseScreenTags.SCREEN).assertIsDisplayed()
    openCreateListing()
    listingRepository.failure = UnknownHostException("Network down")
    publishListing("Bosch drill set")
    composeTestRule.onNodeWithTag(CreateListingScreenTags.ERROR_MESSAGE).assertIsDisplayed()

    openProfile()

    composeTestRule.onAllNodesWithText(publishFailedMessage).assertCountEquals(0)
  }

  @Test
  fun signingOut_dismissesTheFailureMessage_andTheNextSignInGetsAnEmptyForm() {
    val viewModel =
        setContent(FakeAuthRepository(currentUser = user, signInResult = Result.success(user)))
    val upload = publishThenOpenProfile()
    composeTestRule.runOnIdle {
      listingRepository.failure = UnknownHostException("Network down")
      upload.complete(Unit)
    }
    composeTestRule.onNodeWithText(publishFailedMessage).assertIsDisplayed()

    viewModel.signOut()

    composeTestRule.onNodeWithTag(SignInScreenTags.SCREEN).assertIsDisplayed()
    // Gone, so its Open cannot take a signed-out user to the form.
    composeTestRule.onAllNodesWithText(publishFailedMessage).assertCountEquals(0)
    assertBottomBarHidden()
    listingRepository.failure = null
    submitSignIn()
    composeTestRule.onNodeWithTag(BrowseScreenTags.SCREEN).assertIsDisplayed()
    openCreateListing()
    composeTestRule.onNodeWithTag(CreateListingScreenTags.TITLE_FIELD).assertIsDisplayed()
    composeTestRule.onNodeWithText("Bosch drill set").assertDoesNotExist()
  }

  @Test
  fun signOutOnCreateListing_returnsToSignIn() {
    val viewModel = setContent(FakeAuthRepository(currentUser = user))
    openCreateListing()

    viewModel.signOut()

    composeTestRule.onNodeWithTag(SignInScreenTags.SCREEN).assertIsDisplayed()
    assertNull(navController.previousBackStackEntry)
  }

  @Test
  fun backFromProfile_returnsToBrowse() {
    setContent(FakeAuthRepository(currentUser = user))
    openProfile()

    Espresso.pressBack()

    composeTestRule.onNodeWithTag(BrowseScreenTags.SCREEN).assertIsDisplayed()
    composeTestRule.onNodeWithTag(BottomBarTags.BROWSE_TAB).assertIsSelected()
    assertNull(navController.previousBackStackEntry)
  }

  @Test
  fun browseSearchText_survivesSwitchingToProfileAndBack() {
    setContent(FakeAuthRepository(currentUser = user))

    composeTestRule.onNodeWithTag(BrowseScreenTags.SEARCH_FIELD).performTextInput("drill")
    openProfile()
    openBrowse()

    composeTestRule.onNodeWithTag(BrowseScreenTags.SEARCH_FIELD).assertTextEquals("drill")
    // Not rebuilt: two loads on opening (the fake answers before the resume reload), one on return.
    assertEquals(3, listingRepository.getAllListingsCalls)
  }

  // ---- Browse reloads when the user comes back to it (#209) ----

  /** Another user's tent, published while the user was elsewhere in the app. */
  private val gracesTent = gracesDrill.copy(listingId = "tent", title = "Camping tent")

  /** Puts [listing] first in the repository, as if published while the user was elsewhere. */
  private fun publishedMeanwhile(listing: ItemListing) {
    listingRepository.allListings = listOf(listing) + listingRepository.allListings
  }

  @Test
  fun openingBrowse_loadsTheListingsOnce() {
    listingRepository.allListings = listOf(gracesDrill)
    val firstLoad = CompletableDeferred<Unit>()
    listingRepository.gate = firstLoad
    setContent(FakeAuthRepository(currentUser = user))
    composeTestRule.onNodeWithTag(BrowseScreenTags.SCREEN).assertIsDisplayed()

    composeTestRule.runOnIdle { firstLoad.complete(Unit) }

    composeTestRule.onNodeWithText("Bosch drill set").assertIsDisplayed()
    // The resume reload came while the first load was running, so it was ignored.
    assertEquals(1, listingRepository.getAllListingsCalls)
  }

  @Test
  fun comingBackToBrowse_showsAListingPublishedMeanwhile() {
    listingRepository.allListings = listOf(gracesDrill)
    setContent(FakeAuthRepository(currentUser = user))
    composeTestRule.onNodeWithText("Bosch drill set").assertIsDisplayed()
    openProfile()

    publishedMeanwhile(gracesTent)
    openBrowse()

    composeTestRule.onNodeWithText("Camping tent").assertIsDisplayed()
  }

  @Config(qualifiers = "h900dp")
  @Test
  fun comingBackToBrowse_keepsTheSearchAndTheCategory() {
    listingRepository.allListings =
        listOf(
            gracesDrill,
            gracesDrill.copy(
                listingId = "manual",
                title = "Drill manual",
                category = ListingCategory.ITEM_BOOKS,
            ),
        )
    setContent(FakeAuthRepository(currentUser = user))
    composeTestRule.onNodeWithTag(BrowseScreenTags.SEARCH_FIELD).performTextInput("drill")
    composeTestRule.chooseBrowseCategory(ListingCategory.ITEM_TOOLS)
    openProfile()

    publishedMeanwhile(gracesDrill.copy(listingId = "bits", title = "Drill bits"))
    openBrowse()

    composeTestRule.onNodeWithTag(BrowseScreenTags.SEARCH_FIELD).assertTextEquals("drill")
    composeTestRule.onNodeWithTag(BrowseScreenTags.CATEGORY_PILL).assertIsDisplayed()
    // The new tool shows; the manual matches the search but is a book.
    composeTestRule.onAllNodesWithTag(BrowseScreenTags.LISTING_CARD).assertCountEquals(2)
    composeTestRule.onNodeWithText("Drill bits").assertIsDisplayed()
    composeTestRule.onNodeWithText("Bosch drill set").assertIsDisplayed()
    assertEquals(3, listingRepository.getAllListingsCalls)
  }

  @Config(qualifiers = "h900dp")
  @Test
  fun backFromAListingDetail_reloadsBrowse() {
    listingRepository.allListings = listOf(gracesDrill, gracesTent)
    setContent(FakeAuthRepository(currentUser = user))
    composeTestRule.onNodeWithText("Camping tent").assertIsDisplayed()
    composeTestRule.onNodeWithText("Bosch drill set").performClick()
    assertOnListingDetail("Bosch drill set")

    // The tent was deleted while the user read the drill's detail.
    listingRepository.allListings = listOf(gracesDrill)
    composeTestRule.onNodeWithTag(ListingDetailScreenTags.BACK_BUTTON).performClick()

    composeTestRule.onNodeWithTag(BrowseScreenTags.SCREEN).assertIsDisplayed()
    composeTestRule.onNodeWithText("Bosch drill set").assertIsDisplayed()
    composeTestRule.onNodeWithText("Camping tent").assertDoesNotExist()
  }

  @Test
  fun appComingBackFromTheBackground_reloadsBrowse() {
    listingRepository.allListings = listOf(gracesDrill)
    val lifecycleOwner = ManualLifecycleOwner()
    setContent(FakeAuthRepository(currentUser = user), lifecycleOwner)
    composeTestRule.onNodeWithText("Bosch drill set").assertIsDisplayed()

    composeTestRule.runOnIdle { lifecycleOwner.registry.currentState = Lifecycle.State.CREATED }
    publishedMeanwhile(gracesTent)
    composeTestRule.runOnIdle { lifecycleOwner.registry.currentState = Lifecycle.State.RESUMED }

    composeTestRule.onNodeWithText("Camping tent").assertIsDisplayed()
  }

  @Test
  fun failedReloadOnComingBack_keepsTheCards_andRetryLoadsThemAgain() {
    listingRepository.allListings = listOf(gracesDrill)
    setContent(FakeAuthRepository(currentUser = user))
    composeTestRule.onNodeWithText("Bosch drill set").assertIsDisplayed()
    openProfile()

    listingRepository.failure = UnknownHostException("offline")
    openBrowse()

    composeTestRule.onNodeWithText("Bosch drill set").assertIsDisplayed()
    composeTestRule.onNodeWithTag(BrowseScreenTags.ERROR).assertIsDisplayed()
    composeTestRule.onNodeWithTag(BrowseScreenTags.LOADING_INDICATOR).assertDoesNotExist()

    listingRepository.failure = null
    publishedMeanwhile(gracesTent)
    composeTestRule.onNodeWithTag(BrowseScreenTags.RETRY_BUTTON).performClick()

    composeTestRule.onNodeWithTag(BrowseScreenTags.ERROR).assertDoesNotExist()
    composeTestRule.onNodeWithText("Camping tent").assertIsDisplayed()
  }

  @Test
  fun browse_keepsItsScrollPosition_acrossATabSwitchAndTheReload() {
    listingRepository.allListings = manyListings()
    setContent(FakeAuthRepository(currentUser = user))
    composeTestRule
        .onNodeWithTag(BrowseScreenTags.SCREEN)
        .performScrollToNode(hasText("Listing 20"))
    composeTestRule.onNodeWithText("Listing 20").assertIsDisplayed()
    openProfile()

    // Added above the cards scrolled past: they are keyed by id, so the same cards stay shown.
    publishedMeanwhile(gracesTent)
    openBrowse()

    composeTestRule.onNodeWithText("Listing 20").assertIsDisplayed()
    composeTestRule.onNodeWithText("Listing 0").assertDoesNotExist()
    assertEquals(3, listingRepository.getAllListingsCalls)
  }

  // ---- Reload when back online (#690) ----

  private val nearRolex = ListingLocation(46.5185, 6.5683, "Rolex Learning Center")

  /** Turns the connection off or back on, as Android would report it. */
  private fun goOnline(online: Boolean) {
    composeTestRule.runOnIdle { connectivity.isOnline.value = online }
    composeTestRule.waitForIdle()
  }

  @Test
  fun browseShown_backOnline_showsTheListingsChangedWhileOffline() {
    listingRepository.allListings = listOf(gracesDrill, gracesTent)
    connectivity.isOnline.value = false
    setContent(FakeAuthRepository(currentUser = user))
    composeTestRule.onNodeWithText("Camping tent").assertIsDisplayed()
    val calls = listingRepository.getAllListingsCalls

    // Paused on the server while the renter was offline: the cache still has it.
    listingRepository.allListings = listOf(gracesDrill, gracesTent.copy(isPaused = true))
    goOnline(true)

    composeTestRule.onNodeWithText("Camping tent").assertDoesNotExist()
    composeTestRule.onAllNodesWithTag(BrowseScreenTags.LISTING_CARD).assertCountEquals(1)
    composeTestRule.onNodeWithText("Bosch drill set").assertIsDisplayed()
    composeTestRule.onNodeWithTag(BrowseScreenTags.ERROR).assertDoesNotExist()
    assertEquals(calls + 1, listingRepository.getAllListingsCalls)
  }

  @Test
  fun mapShown_backOnline_showsTheListingsChangedWhileOffline() {
    listingRepository.allListings = listOf(gracesDrill.copy(location = nearRolex))
    connectivity.isOnline.value = false
    setContent(FakeAuthRepository(currentUser = user))
    openMap()
    assertEquals(listOf("drill"), mapState?.markers?.map { it.id })

    // Placed on the server while the renter was offline.
    publishedMeanwhile(gracesTent.copy(location = nearRolex))
    goOnline(true)

    assertEquals(listOf("tent", "drill"), mapState?.markers?.map { it.id })
    composeTestRule.onNodeWithTag(MapScreenTags.ERROR).assertDoesNotExist()
  }

  @Test
  fun mapShown_backOnline_doesNotReloadBrowseLeftBehind_untilItIsOpenedAgain() {
    listingRepository.allListings = listOf(gracesDrill.copy(location = nearRolex))
    connectivity.isOnline.value = false
    setContent(FakeAuthRepository(currentUser = user))
    openMap()
    val calls = listingRepository.getAllListingsCalls

    publishedMeanwhile(gracesTent.copy(location = nearRolex))
    goOnline(true)
    // The map's reload only: Browse, in the back stack, isn't shown.
    assertEquals(calls + 1, listingRepository.getAllListingsCalls)

    openBrowse()
    composeTestRule.onNodeWithText("Camping tent").assertIsDisplayed()
    assertEquals(calls + 2, listingRepository.getAllListingsCalls)
  }

  @Test
  fun profileShown_backOnline_showsTheToolboxListingsChangedWhileOffline() {
    val drill = gracesDrill.copy(ownerUid = user.uid)
    listingRepository.myListings = listOf(drill)
    connectivity.isOnline.value = false
    setContent(FakeAuthRepository(currentUser = user))
    openProfile()
    composeTestRule.onAllNodesWithTag(ToolboxCardTags.LISTING_ROW).assertCountEquals(1)
    val calls = listingRepository.getMyListingsCalls

    // Published from another device while this one was offline.
    listingRepository.myListings = listOf(drill, gracesTent.copy(ownerUid = user.uid))
    goOnline(true)

    composeTestRule.onAllNodesWithTag(ToolboxCardTags.LISTING_ROW).assertCountEquals(2)
    composeTestRule.onNodeWithText("Camping tent").assertIsDisplayed()
    composeTestRule.onNodeWithTag(ToolboxCardTags.ERROR).assertDoesNotExist()
    assertEquals(calls + 1, listingRepository.getMyListingsCalls)
  }

  @Test
  fun appInTheBackground_backOnline_doesNotReload_andComingBackReloadsOnce() {
    listingRepository.allListings = listOf(gracesDrill)
    connectivity.isOnline.value = false
    val lifecycleOwner = ManualLifecycleOwner()
    setContent(FakeAuthRepository(currentUser = user), lifecycleOwner)
    composeTestRule.onNodeWithText("Bosch drill set").assertIsDisplayed()
    composeTestRule.runOnIdle { lifecycleOwner.registry.currentState = Lifecycle.State.CREATED }
    val calls = listingRepository.getAllListingsCalls

    publishedMeanwhile(gracesTent)
    goOnline(true)
    assertEquals(calls, listingRepository.getAllListingsCalls)

    composeTestRule.runOnIdle { lifecycleOwner.registry.currentState = Lifecycle.State.RESUMED }

    composeTestRule.onNodeWithText("Camping tent").assertIsDisplayed()
    // The reload on resume only: already online, so no second one for the connection.
    assertEquals(calls + 1, listingRepository.getAllListingsCalls)
  }

  @Test
  fun goingOffline_keepsTheCardsMarkersAndToolboxShown_withoutAnError() {
    listingRepository.allListings = listOf(gracesDrill.copy(location = nearRolex))
    listingRepository.myListings = listOf(gracesTent.copy(ownerUid = user.uid))
    setContent(FakeAuthRepository(currentUser = user))
    openProfile()
    openMap()
    openBrowse()

    goOnline(false)
    composeTestRule.onNodeWithText("Bosch drill set").assertIsDisplayed()
    composeTestRule.onNodeWithTag(BrowseScreenTags.ERROR).assertDoesNotExist()

    openMap()
    assertEquals(listOf("drill"), mapState?.markers?.map { it.id })
    composeTestRule.onNodeWithTag(MapScreenTags.ERROR).assertDoesNotExist()

    openProfile()
    composeTestRule.onNodeWithText("Camping tent").assertIsDisplayed()
    composeTestRule.onNodeWithTag(ToolboxCardTags.ERROR).assertDoesNotExist()
  }

  /** Types "drill" in Browse's search and keeps only tools, then opens Create listing. */
  private fun filterBrowseThenOpenCreateListing() {
    composeTestRule.onNodeWithTag(BrowseScreenTags.SEARCH_FIELD).performTextInput("drill")
    composeTestRule.chooseBrowseCategory(ListingCategory.ITEM_TOOLS)
    openCreateListing()
  }

  /** Checks Browse still has the search and category of [filterBrowseThenOpenCreateListing]. */
  private fun assertBrowseKeptItsFilters() {
    composeTestRule.onNodeWithTag(BottomBarTags.BROWSE_TAB).assertIsSelected()
    composeTestRule.onNodeWithTag(BrowseScreenTags.SEARCH_FIELD).assertTextEquals("drill")
    composeTestRule.onNodeWithTag(BrowseScreenTags.CATEGORY_PILL).assertIsDisplayed()
    composeTestRule.onNodeWithText("Bosch drill set").assertIsDisplayed()
  }

  /** Checks Create listing opens again with an empty form. */
  private fun assertCreateListingOpensEmpty(title: String) {
    openCreateListing()
    composeTestRule
        .onNodeWithTag(CreateListingScreenTags.TITLE_FIELD)
        .assert(SemanticsMatcher.expectValue(SemanticsProperties.EditableText, AnnotatedString("")))
    composeTestRule.onNodeWithText(title).assertDoesNotExist()
  }

  @Test
  fun publishing_returnsToTheSameBrowse_withItsSearchAndCategory_andAnEmptyForm() {
    listingRepository.allListings = listOf(gracesDrill)
    setContent(FakeAuthRepository(currentUser = user))
    filterBrowseThenOpenCreateListing()

    publishListing("Cordless drill")

    assertBrowseKeptItsFilters()
    assertEquals(
        user.uid,
        listingRepository.allListings.single { it.listingId != "drill" }.ownerUid,
    )
    // The user's own new listing stays hidden from Browse.
    composeTestRule.onNodeWithText("Cordless drill").assertDoesNotExist()
    assertNull(navController.previousBackStackEntry)
    assertCreateListingOpensEmpty("Cordless drill")
  }

  @Test
  fun savingADraftOffline_returnsToTheSameBrowse_withItsSearchAndCategory_andAnEmptyForm() {
    listingRepository.allListings = listOf(gracesDrill)
    setContent(FakeAuthRepository(currentUser = user))
    filterBrowseThenOpenCreateListing()
    connectivity.isOnline.value = false

    publishListing("Cordless drill")

    composeTestRule
        .onNodeWithText(context.getString(R.string.listing_saved_offline))
        .assertIsDisplayed()
    assertBrowseKeptItsFilters()
    assertEquals("Cordless drill", pendingQueue.pending.value.single().listing.title)
    assertNull(navController.previousBackStackEntry)
    assertCreateListingOpensEmpty("Cordless drill")
  }

  // A short window, so the form scrolls down to its Create button before publishing.
  @Config(qualifiers = "w640dp-h360dp-land")
  @Test
  fun publishing_thenOpeningCreateListingAgain_showsTheFormFromTheTop() {
    setContent(FakeAuthRepository(currentUser = user))
    openCreateListing()

    publishListing("Cordless drill")
    composeTestRule.onNodeWithTag(BrowseScreenTags.SCREEN).assertIsDisplayed()
    openCreateListing()

    val scroll =
        composeTestRule
            .onNodeWithTag(CreateListingScreenTags.SCREEN)
            .fetchSemanticsNode()
            .config[SemanticsProperties.VerticalScrollAxisRange]
    assertTrue(scroll.maxValue() > 0f)
    assertEquals(0f, scroll.value())
  }

  @Config(qualifiers = "w640dp-h360dp-land")
  @Test
  fun browseListing_isReachableOnAShortWindow() {
    listingRepository.allListings =
        listOf(
            ItemListing(ListingCategory.ITEM_TOOLS, 8.0, "Bosch drill set", "", listingId = "drill")
        )
    setContent(FakeAuthRepository(currentUser = user))

    // The category chips scroll too, so target the listing list itself.
    composeTestRule
        .onNodeWithTag(BrowseScreenTags.SCREEN)
        .performScrollToNode(hasText("Bosch drill set"))

    composeTestRule.onNodeWithText("Bosch drill set").assertIsDisplayed()
  }

  @Test
  fun restoredStateWithSession_keepsProfileOverBrowseAndTabsStillSwitch() {
    restoreSavedState(before = FakeAuthRepository(currentUser = user)) { openProfile() }
    composeTestRule.onNodeWithTag(ProfileScreenTags.SCREEN).assertIsDisplayed()

    openBrowse()
    openProfile()

    assertEquals(Routes.BROWSE, navController.previousBackStackEntry?.destination?.route)
    composeTestRule.onNodeWithTag(BottomBarTags.PROFILE_TAB).assertIsSelected()
  }

  @Test
  fun restoredStateOnCreateListing_keepsTheDraft() {
    restoreSavedState(before = FakeAuthRepository(currentUser = user)) {
      composeTestRule.onNodeWithTag(BrowseScreenTags.SCREEN).assertIsDisplayed()
      openCreateListing()
      composeTestRule.onNodeWithTag(CreateListingScreenTags.TITLE_FIELD).performTextInput("Drill")
    }

    composeTestRule.onNodeWithTag(CreateListingScreenTags.TITLE_FIELD).assertTextEquals("Drill")
    composeTestRule.onNodeWithTag(BottomBarTags.CREATE_LISTING_TAB).assertIsSelected()
  }

  @Test
  fun restoredStateWithoutSession_returnsToSignInAndClearsBackStack() {
    restoreSavedState(
        before = FakeAuthRepository(currentUser = user),
        after = FakeAuthRepository(currentUser = null),
    ) {
      openProfile()
      openBrowse()
    }

    composeTestRule.onNodeWithTag(SignInScreenTags.SCREEN).assertIsDisplayed()
    assertBottomBarHidden()
    assertNull(navController.previousBackStackEntry)
  }
}

private const val NETWORK_MESSAGE = "No connection. Check your internet and try again."

/** The stand-in for AppKit's wallet list. */
private const val WALLET_SHEET = "wallet_sheet_stand_in"

private const val WALLET = "0xB4Fa236625AbF3b98DFe087963593827D16Ec7E7"
