// Co-authored-by: Claude Code (Claude Opus 5.5)
// Co-authored-by: Claude Code (Claude Sonnet 5.5)
// Co-authored-by: Copilot GPT-5.6 Terra
// Co-authored-by: Claude Code (Claude Fable 5.2)
// Co-authored-by: Copilot (Auto)
// Co-authored-by: Copilot (GPT-6 Luna)
package com.android.polybazaar.ui.navigation

import android.app.Application
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.dropUnlessResumed
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.android.polybazaar.R
import com.android.polybazaar.auth.model.AuthRepository
import com.android.polybazaar.auth.model.User
import com.android.polybazaar.auth.ui.CreateAccountScreen
import com.android.polybazaar.auth.ui.ForgotPasswordScreen
import com.android.polybazaar.auth.ui.SignInScreen
import com.android.polybazaar.auth.ui.VerifyEmailScreen
import com.android.polybazaar.auth.viewmodel.AuthViewModel
import com.android.polybazaar.auth.viewmodel.ForgotPasswordViewModel
import com.android.polybazaar.auth.viewmodel.VerifyEmailViewModel
import com.android.polybazaar.booking.model.Booking
import com.android.polybazaar.booking.model.BookingRepository
import com.android.polybazaar.booking.model.EscrowState
import com.android.polybazaar.booking.ui.BookingRequestScreen
import com.android.polybazaar.booking.ui.EscrowPayCard
import com.android.polybazaar.booking.ui.EscrowSettleCard
import com.android.polybazaar.booking.ui.ReceivedRequestsScreen
import com.android.polybazaar.booking.ui.RenterBookingsScreen
import com.android.polybazaar.booking.viewmodel.BookingParty
import com.android.polybazaar.booking.viewmodel.BookingRequestViewModel
import com.android.polybazaar.booking.viewmodel.BookingViewModel
import com.android.polybazaar.booking.viewmodel.EscrowPaymentViewModel
import com.android.polybazaar.booking.viewmodel.EscrowSettleViewModel
import com.android.polybazaar.booking.viewmodel.ReceivedRequestsViewModel
import com.android.polybazaar.browse.ui.BrowseScreen
import com.android.polybazaar.browse.viewmodel.BrowseViewModel
import com.android.polybazaar.chat.model.ChatRepository
import com.android.polybazaar.chat.model.PhotoOutbox
import com.android.polybazaar.chat.model.conversationId
import com.android.polybazaar.chat.ui.ConversationScreen
import com.android.polybazaar.chat.ui.InboxScreen
import com.android.polybazaar.chat.viewmodel.ConversationViewModel
import com.android.polybazaar.chat.viewmodel.InboxViewModel
import com.android.polybazaar.chat.viewmodel.PhotoOutboxSenderViewModel
import com.android.polybazaar.chat.viewmodel.photoUploadScope
import com.android.polybazaar.connectivity.model.ConnectivityRepository
import com.android.polybazaar.error.model.AppError
import com.android.polybazaar.error.ui.message
import com.android.polybazaar.listing.model.FilePhotoStorage
import com.android.polybazaar.listing.model.ListingRepository
import com.android.polybazaar.listing.model.PendingListingQueue
import com.android.polybazaar.listing.model.PhotoStorage
import com.android.polybazaar.listing.ui.CreateListingScreen
import com.android.polybazaar.listing.ui.EditListingScreen
import com.android.polybazaar.listing.ui.ListingDetailActions
import com.android.polybazaar.listing.ui.ListingDetailScreen
import com.android.polybazaar.listing.viewmodel.ListingDetailViewModel
import com.android.polybazaar.listing.viewmodel.ListingFormViewModel
import com.android.polybazaar.listing.viewmodel.ListingOutboxSyncViewModel
import com.android.polybazaar.listing.viewmodel.ListingSyncNotice
import com.android.polybazaar.map.model.LocationRepository
import com.android.polybazaar.map.model.PlaceNameRepository
import com.android.polybazaar.map.ui.GoogleListingsMap
import com.android.polybazaar.map.ui.MapScreen
import com.android.polybazaar.map.ui.MapSlot
import com.android.polybazaar.map.viewmodel.MapViewModel
import com.android.polybazaar.map.viewmodel.RenterLocationViewModel
import com.android.polybazaar.notification.model.NotificationPermissionStore
import com.android.polybazaar.notification.model.NotificationTap
import com.android.polybazaar.notification.ui.NotificationPermissionPrompt
import com.android.polybazaar.notification.ui.OpenConversationEffect
import com.android.polybazaar.notification.ui.SignedInUserNotificationsEffect
import com.android.polybazaar.profile.model.PendingProfileEditStore
import com.android.polybazaar.profile.model.ProfilePhotoCache
import com.android.polybazaar.profile.model.ProfileRepository
import com.android.polybazaar.profile.ui.EditProfileActions
import com.android.polybazaar.profile.ui.EditProfileContent
import com.android.polybazaar.profile.ui.LenderProfileScreen
import com.android.polybazaar.profile.ui.ProfileContent
import com.android.polybazaar.profile.viewmodel.EditProfileViewModel
import com.android.polybazaar.profile.viewmodel.LenderProfileViewModel
import com.android.polybazaar.profile.viewmodel.ProfileEditSyncViewModel
import com.android.polybazaar.profile.viewmodel.ProfileSyncNotice
import com.android.polybazaar.profile.viewmodel.ProfileViewModel
import com.android.polybazaar.review.model.ReviewRepository
import com.android.polybazaar.review.model.ReviewRole
import com.android.polybazaar.review.model.TrustSummaryRepository
import com.android.polybazaar.review.ui.ReviewsScreen
import com.android.polybazaar.review.ui.WriteReviewScreen
import com.android.polybazaar.review.viewmodel.ReviewsViewModel
import com.android.polybazaar.review.viewmodel.WriteReviewViewModel
import com.android.polybazaar.safety.model.ReportContext
import com.android.polybazaar.safety.model.SafetyRepository
import com.android.polybazaar.safety.ui.BlockUserMenu
import com.android.polybazaar.safety.ui.BlockedUsersContent
import com.android.polybazaar.safety.ui.ReportUserDialog
import com.android.polybazaar.safety.viewmodel.BlockUserViewModel
import com.android.polybazaar.safety.viewmodel.BlockedCountViewModel
import com.android.polybazaar.safety.viewmodel.BlockedUsersViewModel
import com.android.polybazaar.safety.viewmodel.ReportViewModel
import com.android.polybazaar.settings.ui.SettingsContent
import com.android.polybazaar.toolbox.model.ToolboxSyncLog
import com.android.polybazaar.toolbox.ui.ToolboxCard
import com.android.polybazaar.toolbox.viewmodel.ToolboxViewModel
import com.android.polybazaar.ui.FocusDismissalState
import com.android.polybazaar.ui.LocalFocusDismissalState
import com.android.polybazaar.ui.dismissFocusOnOutsideTap
import com.android.polybazaar.ui.theme.appBody
import com.android.polybazaar.ui.theme.offlineBanner
import com.android.polybazaar.wallet.ui.AppKitWallet
import com.android.polybazaar.wallet.ui.WalletActions
import com.android.polybazaar.wallet.ui.WalletContent
import com.android.polybazaar.wallet.ui.WalletServices
import com.android.polybazaar.wallet.viewmodel.WalletViewModel
import kotlinx.coroutines.launch

object AppNavHostTags {
  const val LOADING = "app_nav_loading"
  const val SESSION_ERROR = "app_nav_session_error"
  const val SESSION_RETRY = "app_nav_session_retry"
  const val OFFLINE_BANNER = "app_nav_offline_banner"
}

/**
 * Navigation graph of the app. It starts on a loading screen until the persisted session has been
 * checked, then routes a signed-in user to Browse, or to the verify email screen while their email
 * is not verified, and everyone else to sign-in. Browse, Map, Create listing, Conversations and
 * Profile share a bottom bar.
 *
 * All auth screens share [authViewModel], so a sign-in made on one of them is seen by the others.
 * Signing out from any signed-in screen returns to sign-in and clears the back stack.
 *
 * @param authRepository used by the screens that need their own ViewModel, such as forgot password.
 *   Pass the repository [authViewModel] uses, so every auth screen talks to the same backend.
 * @param listingRepository gives the Browse screen the listings to show, and saves new ones.
 * @param chatRepository gives the Conversations screen the signed-in user's conversations.
 * @param bookingRepository sends the booking requests made from a listing's "Choose dates", and
 *   gives a listing's owner the requests on it to accept.
 * @param reviewRepository sends the review of a completed booking, by its renter or its lender, and
 *   tells which bookings the signed-in user reviewed.
 * @param trustSummaryRepository gives a user's public profile their average rating as a lender and
 *   as a renter.
 * @param listingsMap draws the Map tab's map: the Google map, or a stand-in in tests, where Google
 *   Maps can't run.
 * @param photoStorage keeps the photos of the listing being created.
 * @param editPhotoStorage keeps the photos added to the listing being edited. It must use another
 *   folder than [photoStorage]: opening a form deletes the photos its folder holds for other forms.
 * @param locationRepository reads the device's location: to centre the Map tab on the renter, to
 *   measure Browse distances from, and to open the listing form's map picker where the lender is.
 * @param placeNameRepository suggests the neighbourhood and town as the name of a listing location
 *   off campus.
 * @param connectivityRepository tells the listing forms and conversations whether the device is
 *   online, the listing detail when to queue changes, the photo sender when to send, and shows or
 *   hides the offline banner on every screen.
 * @param photoOutbox keeps the chat photos sent offline, sent from any screen once back online.
 * @param pendingListingQueue keeps the listings created offline, to publish once back online.
 * @param profilePhotoCache keeps the signed-in user's profile photo, shown at once and offline.
 * @param pendingProfileEdits keeps the profile edits saved offline, shown on the profile and saved
 *   from any screen once back online.
 * @param toolboxSyncLog records when the Toolbox last loaded from the server, to show offline.
 * @param notificationPermissionStore remembers whether Browse already asked to allow notifications.
 * @param safetyRepository blocks and unblocks other users from their profile and from a
 *   conversation with them.
 * @param notificationTap the tapped notification whose target to open, if any.
 * @param onNotificationTapHandled clears the tap it is given, once opened or dropped.
 * @param wallet the user's USDC wallet (#558): AppKit in the app, fakes in tests.
 */
@Composable
fun AppNavHost(
    authViewModel: AuthViewModel,
    authRepository: AuthRepository,
    profileRepository: ProfileRepository,
    listingRepository: ListingRepository,
    photoStorage: PhotoStorage,
    editPhotoStorage: PhotoStorage,
    chatRepository: ChatRepository,
    bookingRepository: BookingRepository,
    reviewRepository: ReviewRepository,
    trustSummaryRepository: TrustSummaryRepository,
    locationRepository: LocationRepository,
    placeNameRepository: PlaceNameRepository,
    connectivityRepository: ConnectivityRepository,
    photoOutbox: PhotoOutbox,
    pendingListingQueue: PendingListingQueue,
    profilePhotoCache: ProfilePhotoCache,
    pendingProfileEdits: PendingProfileEditStore,
    toolboxSyncLog: ToolboxSyncLog,
    notificationPermissionStore: NotificationPermissionStore,
    safetyRepository: SafetyRepository,
    navController: NavHostController = rememberNavController(),
    listingsMap: MapSlot = GoogleListingsMap,
    notificationTap: NotificationTap? = null,
    onNotificationTapHandled: (NotificationTap) -> Unit = {},
    wallet: WalletServices = AppKitWallet,
) {
  val uiState by authViewModel.uiState.collectAsState()
  val isOnline by connectivityRepository.isOnline.collectAsState()
  val snackbarHostState = remember { SnackbarHostState() }
  val scope = rememberCoroutineScope()
  val currentRoute = navController.currentBackStackEntryAsState().value?.destination?.route
  val showMessage: (String) -> Unit = { message ->
    scope.launch {
      snackbarHostState.currentSnackbarData?.dismiss()
      snackbarHostState.showSnackbar(message)
    }
  }

  val profileViewModelFactory =
      profileViewModelFactory(profileRepository, profilePhotoCache, pendingProfileEdits)

  LaunchedEffect(Unit) { authViewModel.restoreSession() }

  // Outside the NavHost, so the outbox syncs whichever screen is open.
  SyncListingOutboxWhenOnline(
      user = uiState.user,
      pendingListingQueue = pendingListingQueue,
      listingRepository = listingRepository,
      connectivityRepository = connectivityRepository,
      showMessage = showMessage,
  )

  // Outside the NavHost, so the profile edit saved offline is saved whichever screen is open.
  SyncProfileEditWhenOnline(
      user = uiState.user,
      pendingProfileEdits = pendingProfileEdits,
      profileRepository = profileRepository,
      connectivityRepository = connectivityRepository,
      showMessage = showMessage,
  )

  // Outside the NavHost, so the queued photos are sent whichever screen is open.
  SendQueuedPhotosWhenOnline(
      user = uiState.user,
      photoOutbox = photoOutbox,
      chatRepository = chatRepository,
      connectivityRepository = connectivityRepository,
  )

  SignedInUserNotificationsEffect(uiState.sessionChecked, uiState.user?.uid)
  OpenNotificationTarget(
      tap = notificationTap,
      sessionChecked = uiState.sessionChecked,
      user = uiState.user,
      currentRoute = currentRoute,
      navController = navController,
      onHandled = onNotificationTapHandled,
  )

  // Outside the NavHost, so a publish still running when the user leaves the form ends wherever
  // they are, and they hear how it went.
  val createListingViewModel: ListingFormViewModel =
      viewModel(
          // Keyed, so no other ListingFormViewModel built here is mistaken for it.
          key = "create_listing_form",
          factory =
              createListingViewModelFactory(
                  listingRepository,
                  photoStorage,
                  locationRepository,
                  placeNameRepository,
                  connectivityRepository,
                  pendingListingQueue,
                  bookingRepository,
              ),
      )
  PublishOutcomeOffForm(
      viewModel = createListingViewModel,
      isOnForm = currentRoute == Routes.CREATE_LISTING,
      showMessage = showMessage,
      snackbarHostState = snackbarHostState,
      openForm = { navController.navigateToTab(Routes.CREATE_LISTING) },
  )
  ForgetTheFormWhenSignedOut(
      sessionChecked = uiState.sessionChecked,
      user = uiState.user,
      viewModel = createListingViewModel,
      snackbarHostState = snackbarHostState,
  )

  LaunchedEffect(uiState.sessionChecked, uiState.user) {
    val route = navController.currentBackStackEntry?.destination?.route
    if (uiState.sessionChecked && uiState.user == null && route in signedInRoutes) {
      // The next user must not inherit this user's saved tabs.
      tabRoutes.forEach { navController.clearBackStack(it) }
      navController.navigate(Routes.SIGN_IN) {
        popUpTo(navController.graph.id) { inclusive = true }
      }
    }
  }

  val focusDismissalState = remember { FocusDismissalState() }
  Scaffold(
      modifier = Modifier.dismissFocusOnOutsideTap(focusDismissalState),
      containerColor = MaterialTheme.colorScheme.background,
      // The cutout too, for the screens that do not pad for it themselves: Browse and Map.
      contentWindowInsets = WindowInsets.systemBars.union(WindowInsets.displayCutout),
      topBar = { if (!isOnline) OfflineBanner() },
      bottomBar = {
        if (showsBottomBar(currentRoute)) {
          AppBottomBar(currentRoute = currentRoute, onTabSelected = navController::navigateToTab)
        }
      },
  ) { innerPadding ->
    Box(modifier = Modifier.fillMaxSize().padding(innerPadding).consumeWindowInsets(innerPadding)) {
      NavHost(navController = navController, startDestination = Routes.LOADING) {
        composable(Routes.LOADING) {
          // Back from turning the connection on, retry for the user instead of waiting for a tap.
          LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
            if (uiState.sessionError != null) authViewModel.restoreSession()
          }
          LaunchedEffect(uiState.sessionChecked, uiState.user) {
            if (uiState.sessionChecked) {
              val destination = uiState.user?.let(::signedInRoute) ?: Routes.SIGN_IN
              navController.navigate(destination) {
                popUpTo(Routes.LOADING) { inclusive = true }
                launchSingleTop = true
              }
            }
          }
          Box(
              modifier = Modifier.fillMaxSize().testTag(AppNavHostTags.LOADING),
              contentAlignment = Alignment.Center,
          ) {
            // Offline the session cannot be checked, but it may still be valid: offer a retry
            // instead of sending the user to sign in.
            val sessionError = uiState.sessionError
            if (sessionError != null) {
              SessionError(error = sessionError, onRetry = authViewModel::restoreSession)
            } else {
              CircularProgressIndicator()
            }
          }
        }
        composable(Routes.SIGN_IN) {
          SignInScreen(
              authViewModel = authViewModel,
              // Sign-in and Create account share authViewModel, so its error is cleared when moving
              // between them. Not on screen entry: that also runs on rotation and would hide an
              // error the user is reading.
              onCreateAccount = {
                authViewModel.clearError()
                navController.navigate(Routes.CREATE_ACCOUNT) { launchSingleTop = true }
              },
              onForgotPassword = {
                navController.navigate(Routes.FORGOT_PASSWORD) { launchSingleTop = true }
              },
              onSignedIn = {
                authViewModel.uiState.value.user?.let { navController.navigateFromAuth(it) }
              },
          )
        }
        composable(Routes.CREATE_ACCOUNT) {
          // Clears the shared error on the way back to sign-in, for system back too. Not while a
          // sign-up runs: its error would land on sign-in. The screen disables its own buttons
          // then, and this handler swallows system back.
          val onBack: () -> Unit = {
            if (!authViewModel.uiState.value.isLoading) {
              authViewModel.clearError()
              navController.popBackStack()
            }
          }
          BackHandler(onBack = onBack)
          CreateAccountScreen(
              authViewModel = authViewModel,
              onBack = onBack,
              onSignedIn = {
                authViewModel.uiState.value.user?.let { navController.navigateFromAuth(it) }
              },
          )
        }
        composable(Routes.FORGOT_PASSWORD) {
          // Scoped to this destination: leaving and coming back starts with an empty form.
          val forgotPasswordViewModel: ForgotPasswordViewModel =
              viewModel(
                  factory =
                      viewModelFactory { initializer { ForgotPasswordViewModel(authRepository) } }
              )
          ForgotPasswordScreen(
              forgotPasswordViewModel = forgotPasswordViewModel,
              onBack = { navController.popBackStack() },
          )
        }
        composable(Routes.VERIFY_EMAIL) {
          // Renders nothing for the frame between sign-out and the redirect to sign-in.
          val email = uiState.user?.email ?: return@composable
          val verifyEmailViewModel: VerifyEmailViewModel =
              viewModel(
                  factory =
                      viewModelFactory { initializer { VerifyEmailViewModel(authRepository) } }
              )
          // Checks on arrival and whenever the user comes back to the app, for example from the
          // verification link in their mail app, so they do not have to tap the button themselves.
          LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
            verifyEmailViewModel.refresh(automatic = true)
          }

          VerifyEmailScreen(
              verifyEmailViewModel = verifyEmailViewModel,
              email = email,
              onVerified = {
                authViewModel.onEmailVerified()
                navController.navigate(Routes.BROWSE) {
                  popUpTo(Routes.VERIFY_EMAIL) { inclusive = true }
                  launchSingleTop = true
                }
              },
              // Signing out is enough: the redirect above takes the user back to sign-in.
              onUseAnotherAccount = authViewModel::signOut,
          )
        }
        composable(Routes.BROWSE) {
          val uid = uiState.user?.uid ?: return@composable
          val renterLocationViewModel =
              navController.renterLocationViewModel(it, uid, locationRepository)
          // Keyed by uid: Browse hides the signed-in user's own listings.
          val browseViewModel: BrowseViewModel =
              viewModel(
                  key = "browse_$uid",
                  factory =
                      viewModelFactory {
                        initializer {
                          BrowseViewModel(
                              listingRepository,
                              uid,
                              renterLocationViewModel.centre,
                              safetyRepository.observeBlocked(),
                              connectivityRepository.isOnline,
                          )
                        }
                      },
              )
          // Coming back to the tab shows listings created or paused meanwhile. On opening, the
          // ViewModel ignores this call while its first load runs.
          LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { browseViewModel.refreshListings() }
          // That reload answers from the cache when the network isn't back yet: reload once it is.
          ReloadWhenBackOnline(browseViewModel, browseViewModel::reloadWhenBackOnline)
          BrowseScreen(
              viewModel = browseViewModel,
              locationViewModel = renterLocationViewModel,
              onOpenListing = { navController.navigate(Routes.listingDetail(it)) },
          )
          NotificationPermissionPrompt(notificationPermissionStore)
        }
        composable(Routes.CREATE_LISTING) {
          // Leaves like a tab switch, so an unfinished form is still there on coming back.
          BackHandler { navController.navigateToTab(Routes.BROWSE) }
          val queuedMessage = stringResource(R.string.listing_saved_offline)
          CreateListingScreen(
              listingViewModel = createListingViewModel,
              onListingCreated = { navController.backToBrowseAfterPublish() },
              onListingQueued = {
                showMessage(queuedMessage)
                navController.backToBrowseAfterPublish()
              },
          )
        }
        composable(
            route = Routes.EDIT_LISTING,
            arguments = listOf(navArgument(Routes.LISTING_ID) { type = NavType.StringType }),
        ) { entry ->
          val listingId = entry.arguments?.getString(Routes.LISTING_ID) ?: return@composable
          val listingViewModel: ListingFormViewModel =
              viewModel(
                  factory =
                      viewModelFactory {
                        initializer {
                          ListingFormViewModel(
                              listingId = listingId,
                              listingRepository = listingRepository,
                              photoStorage = editPhotoStorage,
                              savedStateHandle = createSavedStateHandle(),
                              locationRepository = locationRepository,
                              placeNameRepository = placeNameRepository,
                              connectivityRepository = connectivityRepository,
                              pendingListingQueue = pendingListingQueue,
                              bookingRepository = bookingRepository,
                          )
                        }
                      }
              )
          val queuedMessage = stringResource(R.string.listing_edit_saved_offline)
          val declinesFailedMessage = stringResource(R.string.listing_edit_declines_failed)
          EditListingScreen(
              listingViewModel = listingViewModel,
              onBack = { navController.popBackStack() },
              onListingSaved = { navController.popBackStack() },
              onListingQueued = {
                showMessage(queuedMessage)
                navController.popBackStack()
              },
              onDeclinesFailed = { showMessage(declinesFailedMessage) },
          )
        }
        composable(
            route = Routes.LISTING_DETAIL,
            arguments = listOf(navArgument(Routes.LISTING_ID) { type = NavType.StringType }),
        ) { entry ->
          val listingId = entry.arguments?.getString(Routes.LISTING_ID) ?: return@composable
          // Scoped to this entry: each listing opened gets its own ViewModel.
          val detailViewModel: ListingDetailViewModel =
              viewModel(
                  factory =
                      viewModelFactory {
                        initializer {
                          ListingDetailViewModel(
                              listingId = listingId,
                              listingRepository = listingRepository,
                              profileRepository = profileRepository,
                              authRepository = authRepository,
                              pendingListingQueue = pendingListingQueue,
                              connectivityRepository = connectivityRepository,
                              // Lists the renter's own requests and bookings on it (#401).
                              bookingRepository = bookingRepository,
                          )
                        }
                      }
              )
          val deletionQueuedMessage = stringResource(R.string.listing_deletion_queued)
          // The listing is read once, so coming back to it, for example after editing it, loads
          // it again. On opening, the ViewModel ignores this call while its first load runs.
          LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { detailViewModel.loadListing() }
          ListingDetailScreen(
              viewModel = detailViewModel,
              actions =
                  ListingDetailActions(
                      onBack = { navController.popBackStack() },
                      onOpenLender = { navController.navigate(Routes.lenderProfile(it)) },
                      // The owner's actions (#258). Coming back from Edit reloads the listing
                      // through the ON_RESUME above; after a delete, back to where the owner came
                      // from (Toolbox, Browse or a profile), which reloads its own list.
                      onEdit = {
                        navController.navigate(Routes.editListing(it)) { launchSingleTop = true }
                      },
                      onOpenRequests = {
                        navController.navigate(Routes.receivedRequests(it)) {
                          launchSingleTop = true
                        }
                      },
                      onOpenMyBookings = { navController.openMyBookings() },
                      onDeleted = {
                        // Deleted offline: the delete is saved once back online.
                        deletionQueuedMessage
                            .takeIf { detailViewModel.uiState.value.isDeletionQueued }
                            ?.let(showMessage)
                        navController.popBackStack()
                      },
                      // The viewer messages the owner as the renter.
                      onMessageLender = {
                        uiState.user?.uid?.let { navController.openConversation(listingId, it) }
                      },
                      // Only a renter sees "Choose dates"; the owner has "Edit listing" there.
                      onChooseDates = {
                        navController.navigate(Routes.bookingRequest(listingId)) {
                          launchSingleTop = true
                        }
                      },
                  ),
          )
        }
        composable(
            route = Routes.BOOKING_REQUEST,
            arguments = listOf(navArgument(Routes.LISTING_ID) { type = NavType.StringType }),
        ) { entry ->
          val listingId = entry.arguments?.getString(Routes.LISTING_ID) ?: return@composable
          // Both scoped to this entry: each request opened starts without days or a sent request.
          val requestViewModel: BookingRequestViewModel =
              viewModel(
                  factory =
                      viewModelFactory {
                        initializer {
                          BookingRequestViewModel(
                              listingId = listingId,
                              listingRepository = listingRepository,
                              authRepository = authRepository,
                              // Marks the renter's own requests and bookings (#401).
                              bookingRepository = bookingRepository,
                          )
                        }
                      }
              )
          val bookingViewModel: BookingViewModel =
              viewModel(
                  factory =
                      viewModelFactory {
                        initializer { BookingViewModel(bookingRepository, listingRepository) }
                      }
              )
          BookingRequestScreen(
              viewModel = requestViewModel,
              bookingViewModel = bookingViewModel,
              // The screen stays tappable while it leaves: a second tap on back or "Done" would
              // also pop the listing detail.
              onBack = dropUnlessResumed { navController.popBackStack() },
          )
        }
        composable(Routes.RENTER_BOOKINGS) { entry ->
          val bookingViewModel: BookingViewModel =
              viewModel(
                  key = "renter_bookings",
                  factory =
                      viewModelFactory {
                        initializer {
                          BookingViewModel(
                              bookingRepository,
                              listingRepository,
                              reviewRepository = reviewRepository,
                          )
                        }
                      },
              )
          val paymentViewModel: EscrowPaymentViewModel =
              viewModel(
                  key = "escrow_payment",
                  factory =
                      viewModelFactory {
                        initializer {
                          EscrowPaymentViewModel(
                              wallet.connection,
                              wallet.repository,
                              wallet.escrowSync,
                              connectivityRepository,
                              wallet.receipts,
                          )
                        }
                      },
              )
          val payment by paymentViewModel.uiState.collectAsState()
          val application = LocalContext.current.applicationContext as Application
          RenterBookingsScreen(
              viewModel = bookingViewModel,
              onBack = dropUnlessResumed { navController.popBackStack() },
              onRateLender = { bookingId -> navController.openReview(from = entry, bookingId) },
              payCard = { booking ->
                // Started only when a booking waits for USDC, so other renters never reach the
                // WalletConnect relay. start() does nothing after the first time.
                LaunchedEffect(Unit) { wallet.start(application) }
                EscrowPayCard(
                    booking = booking,
                    state = payment,
                    onPay = { paymentViewModel.pay(booking) },
                    onOpenWallet = {
                      navController.navigate(Routes.WALLET) { launchSingleTop = true }
                    },
                )
              },
              settleCard =
                  rememberSettleCard(
                      BookingParty.RENTER,
                      SettleServices(
                          wallet,
                          profileRepository,
                          bookingRepository,
                          connectivityRepository,
                      ),
                      onOpenWallet = {
                        navController.navigate(Routes.WALLET) { launchSingleTop = true }
                      },
                  ),
              onOpenListing = { listingId -> navController.openListing(from = entry, listingId) },
          )
        }
        composable(
            route = Routes.WRITE_REVIEW,
            arguments = listOf(navArgument(Routes.BOOKING_ID) { type = NavType.StringType }),
        ) { entry ->
          val bookingId = entry.arguments?.getString(Routes.BOOKING_ID) ?: return@composable
          val reviewViewModel: WriteReviewViewModel =
              viewModel(
                  key = bookingId,
                  factory =
                      viewModelFactory {
                        initializer {
                          WriteReviewViewModel(
                              bookingId = bookingId,
                              reviewRepository = reviewRepository,
                              bookingRepository = bookingRepository,
                              authRepository = authRepository,
                              profileRepository = profileRepository,
                              listingRepository = listingRepository,
                          )
                        }
                      },
              )
          // Serves both parties: the ViewModel tells from the booking whether the signed-in user
          // reviews its lender or its renter.
          WriteReviewScreen(
              viewModel = reviewViewModel,
              onBack = dropUnlessResumed { navController.popBackStack() },
          )
        }
        composable(
            route = Routes.RECEIVED_REQUESTS,
            arguments = listOf(navArgument(Routes.LISTING_ID) { type = NavType.StringType }),
        ) { entry ->
          val listingId = entry.arguments?.getString(Routes.LISTING_ID) ?: return@composable
          val requestsViewModel: ReceivedRequestsViewModel =
              viewModel(
                  factory =
                      viewModelFactory {
                        initializer {
                          ReceivedRequestsViewModel(
                              listingId = listingId,
                              bookingRepository = bookingRepository,
                              listingRepository = listingRepository,
                              profileRepository = profileRepository,
                          )
                        }
                      }
              )
          // Follows the accepted bookings live, with their handover, return, Cancel and review.
          val bookingsViewModel: BookingViewModel =
              viewModel(
                  factory =
                      viewModelFactory {
                        initializer {
                          BookingViewModel(
                              bookingRepository,
                              profileRepository = profileRepository,
                              reviewRepository = reviewRepository,
                          )
                        }
                      }
              )
          ReceivedRequestsScreen(
              listingId = listingId,
              viewModel = requestsViewModel,
              bookingsViewModel = bookingsViewModel,
              // As on the booking request: a second tap while leaving would also pop the listing.
              onBack = dropUnlessResumed { navController.popBackStack() },
              onRateRenter = { bookingId -> navController.openReview(from = entry, bookingId) },
              settleCard =
                  rememberSettleCard(
                      BookingParty.LENDER,
                      SettleServices(
                          wallet,
                          profileRepository,
                          bookingRepository,
                          connectivityRepository,
                      ),
                      onOpenWallet = {
                        navController.navigate(Routes.WALLET) { launchSingleTop = true }
                      },
                  ),
          )
        }
        composable(
            route = Routes.LENDER_PROFILE,
            arguments = listOf(navArgument(Routes.LENDER_UID) { type = NavType.StringType }),
        ) { entry ->
          val lenderUid = entry.arguments?.getString(Routes.LENDER_UID) ?: return@composable
          val lenderViewModel: LenderProfileViewModel =
              viewModel(
                  factory =
                      viewModelFactory {
                        initializer {
                          LenderProfileViewModel(
                              profileRepository,
                              listingRepository,
                              trustSummaryRepository,
                          )
                        }
                      }
              )
          LenderProfileScreen(
              viewModel = lenderViewModel,
              lenderUid = lenderUid,
              onBack = { navController.popBackStack() },
              onOpenListing = { navController.navigate(Routes.listingDetail(it)) },
              menu = { lender ->
                OtherUserMenu(
                    lender,
                    uiState.user?.uid,
                    safetyRepository,
                    bookingRepository,
                    showMessage,
                )
              },
              // Single top: a double tap on a rating opens the reviews once.
              onOpenReviews = { uid, role ->
                navController.navigate(Routes.reviews(uid, role)) { launchSingleTop = true }
              },
          )
        }
        composable(
            route = Routes.REVIEWS,
            arguments =
                listOf(
                    navArgument(Routes.REVIEW_UID) { type = NavType.StringType },
                    navArgument(Routes.REVIEW_ROLE) { type = NavType.StringType },
                ),
        ) { entry ->
          val uid = entry.arguments?.getString(Routes.REVIEW_UID) ?: return@composable
          // A role the app doesn't know (an old or hand-made route) opens the lender reviews.
          val roleName = entry.arguments?.getString(Routes.REVIEW_ROLE)
          val role = ReviewRole.entries.firstOrNull { it.name == roleName } ?: ReviewRole.LENDER
          val reviewsViewModel: ReviewsViewModel =
              viewModel(
                  key = uid,
                  factory =
                      viewModelFactory {
                        initializer {
                          ReviewsViewModel(
                              reviewRepository,
                              trustSummaryRepository,
                              profileRepository,
                          )
                        }
                      },
              )
          ReviewsScreen(
              viewModel = reviewsViewModel,
              uid = uid,
              initialRole = role,
              onBack = dropUnlessResumed { navController.popBackStack() },
          )
        }
        composable(
            route = Routes.CONVERSATION,
            arguments =
                listOf(
                    navArgument(Routes.LISTING_ID) { type = NavType.StringType },
                    navArgument(Routes.RENTER_UID) { type = NavType.StringType },
                ),
        ) { entry ->
          // Renders nothing for the frame between sign-out and the redirect to sign-in.
          val uid = uiState.user?.uid ?: return@composable
          // The route requires both, so they are always there.
          val listingId = entry.arguments!!.getString(Routes.LISTING_ID)!!
          val renterUid = entry.arguments!!.getString(Routes.RENTER_UID)!!
          val appContext = LocalContext.current.applicationContext
          val chatPhotoStorage =
              remember(appContext) { FilePhotoStorage(appContext, FilePhotoStorage.CHAT_FORM) }
          // Scoped to this entry: each conversation opened gets its own ViewModel.
          val conversationViewModel: ConversationViewModel =
              viewModel(
                  factory =
                      viewModelFactory {
                        initializer {
                          ConversationViewModel(
                              listingId = listingId,
                              renterUid = renterUid,
                              myUid = uid,
                              chatRepository = chatRepository,
                              profileRepository = profileRepository,
                              listingRepository = listingRepository,
                              photoStorage = chatPhotoStorage,
                              savedStateHandle = createSavedStateHandle(),
                              uploadScope = photoUploadScope,
                              photoOutbox = photoOutbox,
                              safetyRepository = safetyRepository,
                          )
                        }
                      }
              )
          // The entry is resumed only while it is on top and the app is visible.
          OpenConversationEffect(conversationId(listingId, renterUid))
          CompositionLocalProvider(LocalFocusDismissalState provides focusDismissalState) {
            ConversationScreen(
                viewModel = conversationViewModel,
                onBack = { navController.popBackStack() },
                // Both single top, so a double tap opens one screen. Both stay above the
                // conversation, so its draft and photos are kept for when the user comes back.
                onOpenProfile = {
                  navController.navigate(Routes.lenderProfile(it)) { launchSingleTop = true }
                },
                onOpenListing = {
                  navController.navigate(Routes.listingDetail(it)) { launchSingleTop = true }
                },
                menu = { other ->
                  OtherUserMenu(
                      other,
                      uid,
                      safetyRepository,
                      bookingRepository,
                      showMessage,
                      ReportContext.Conversation(conversationId(listingId, renterUid)),
                  )
                },
            )
          }
        }
        composable(Routes.MAP) {
          val uid = uiState.user?.uid ?: return@composable
          // Keyed by uid, like Browse: the map leaves out the signed-in user's own listings.
          val renterLocationViewModel =
              navController.renterLocationViewModel(it, uid, locationRepository)
          val mapViewModel: MapViewModel =
              viewModel(
                  key = "map_$uid",
                  factory =
                      viewModelFactory {
                        initializer {
                          MapViewModel(
                              listingRepository = listingRepository,
                              currentUid = uid,
                              centre = renterLocationViewModel.centre,
                              blockedUids = safetyRepository.observeBlocked(),
                              isOnline = connectivityRepository.isOnline,
                          )
                        }
                      },
              )
          // Coming back to the tab shows listings created or paused meanwhile. On opening, the
          // ViewModel ignores this call while its first load runs.
          LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { mapViewModel.loadListings() }
          // That reload answers from the cache when the network isn't back yet: reload once it is.
          ReloadWhenBackOnline(mapViewModel, mapViewModel::reloadWhenBackOnline)
          MapScreen(
              viewModel = mapViewModel,
              locationViewModel = renterLocationViewModel,
              // Back from the detail returns to the map, with the same preview open (#342).
              onOpenListing = { navController.navigate(Routes.listingDetail(it)) },
              map = listingsMap,
          )
        }
        composable(Routes.INBOX) {
          // Renders nothing for the frame between sign-out and the redirect to sign-in.
          val uid = uiState.user?.uid ?: return@composable
          // Keyed by uid: the conversations belong to the signed-in user.
          val inboxViewModel: InboxViewModel =
              viewModel(
                  key = "inbox_$uid",
                  factory =
                      viewModelFactory {
                        initializer {
                          InboxViewModel(chatRepository, profileRepository, listingRepository)
                        }
                      },
              )
          InboxScreen(
              viewModel = inboxViewModel,
              myUid = uid,
              // The conversation's own renter, so this works for the renter and the lender alike.
              onConversationClick = {
                navController.navigate(Routes.conversation(it.listingId, it.renterUid)) {
                  launchSingleTop = true
                }
              },
              onBrowse = { navController.navigateToTab(Routes.BROWSE) },
          )
        }
        composable(Routes.PROFILE) {
          // Renders nothing for the frame between sign-out and the redirect to sign-in.
          val uid = uiState.user?.uid ?: return@composable
          val profileViewModel: ProfileViewModel =
              viewModel(key = uid, factory = profileViewModelFactory)
          val profileState by profileViewModel.uiState.collectAsState()
          LaunchedEffect(uid) { profileViewModel.observeProfile(uid) }
          // Keyed by uid too: the listings belong to the signed-in user.
          val toolboxViewModel: ToolboxViewModel =
              viewModel(
                  key = "toolbox_$uid",
                  factory =
                      viewModelFactory {
                        initializer {
                          ToolboxViewModel(
                              listingRepository,
                              bookingRepository,
                              uid,
                              toolboxSyncLog,
                              pendingListingQueue.changes,
                              pendingListingQueue.pending,
                              removeDraft = pendingListingQueue::remove,
                              isOnline = connectivityRepository.isOnline,
                          )
                        }
                      },
              )
          // Switching tabs keeps this ViewModel, so a listing published since it loaded needs a
          // reload to show up when the user comes back.
          LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { toolboxViewModel.loadListings() }
          // That reload answers from the cache when the network isn't back yet: reload once it is.
          ReloadWhenBackOnline(toolboxViewModel, toolboxViewModel::reloadWhenBackOnline)

          ProfileContent(
              profile = profileState.profile,
              photo = profileState.photo,
              isLoading = profileState.isLoading,
              error = profileState.error,
              isWaitingToSync = profileState.isWaitingToSync,
              onEditProfile = {
                navController.navigate(Routes.EDIT_PROFILE) { launchSingleTop = true }
              },
              onOpenSettings = {
                navController.navigate(Routes.SETTINGS) { launchSingleTop = true }
              },
              onOpenBookings = {
                navController.navigate(Routes.RENTER_BOOKINGS) { launchSingleTop = true }
              },
              toolbox = {
                ToolboxCard(
                    viewModel = toolboxViewModel,
                    onOpenListing = { navController.navigate(Routes.listingDetail(it)) },
                )
              },
          )
        }
        composable(Routes.EDIT_PROFILE) {
          // Renders nothing for the frame between sign-out and the redirect to sign-in.
          val uid = uiState.user?.uid ?: return@composable
          val editViewModel: EditProfileViewModel =
              viewModel(
                  key = uid,
                  factory =
                      viewModelFactory {
                        initializer {
                          EditProfileViewModel(
                              profileRepository,
                              uid,
                              connectivityRepository,
                              pendingProfileEdits,
                          )
                        }
                      },
              )
          val editState by editViewModel.uiState.collectAsState()
          // Edit profile only opens from the profile screen, whose ViewModel below it in the back
          // stack already holds the saved photo, so the photo is not downloaded a second time.
          val profileEntry = remember(it) { navController.getBackStackEntry(Routes.PROFILE) }
          val profileViewModel: ProfileViewModel =
              viewModel(
                  viewModelStoreOwner = profileEntry,
                  key = uid,
                  factory = profileViewModelFactory,
              )
          val profileState by profileViewModel.uiState.collectAsState()
          LaunchedEffect(editState.isSaved) {
            if (editState.isSaved) {
              if (editState.isNewPhotoSaved) profileViewModel.reloadPhoto()
              navController.popBackStack()
            }
          }

          EditProfileContent(
              profile = editState.profile,
              bio = editState.bio,
              selectedPhotoUri = editState.selectedPhotoUri,
              isPhotoRemoved = editState.isPhotoRemoved,
              isSaving = editState.isSaving,
              isPartiallySaved = editState.isPartiallySaved,
              error = editState.error,
              actions =
                  EditProfileActions(
                      onBioChange = editViewModel::updateBio,
                      onPhotoSelected = editViewModel::selectProfilePhoto,
                      onRemovePhoto = editViewModel::removeProfilePhoto,
                      onSave = editViewModel::saveProfile,
                      onCancel = { navController.popBackStack() },
                  ),
              photo = profileState.photo,
          )
        }
        composable(Routes.SETTINGS) {
          // Signing out sets the user to null, and the redirect above returns to sign-in. Signing
          // out rarely fails, and when it does the user stays here, so the error is shown here too.
          // It is cleared once shown, so it does not come back on the next visit and a repeat still
          // shows. The message is resolved here because LaunchedEffect is not composable.
          val signOutError = uiState.error?.message()
          LaunchedEffect(uiState.error) {
            signOutError?.let {
              showMessage(it)
              authViewModel.clearError()
            }
          }
          val blockedCountViewModel: BlockedCountViewModel =
              viewModel(
                  factory =
                      viewModelFactory { initializer { BlockedCountViewModel(safetyRepository) } }
              )
          val blockedCount by blockedCountViewModel.count.collectAsState()
          SettingsContent(
              onBack = { navController.popBackStack() },
              onOpenWallet = { navController.navigate(Routes.WALLET) { launchSingleTop = true } },
              onSignOut = authViewModel::signOut,
              // A signed-in user's only loading state is a sign-out.
              signingOut = uiState.isLoading,
              onOpenBlockedUsers =
                  dropUnlessResumed { navController.navigate(Routes.BLOCKED_USERS) },
              blockedCount = blockedCount,
          )
        }
        composable(Routes.BLOCKED_USERS) {
          val blockedViewModel: BlockedUsersViewModel =
              viewModel(
                  factory =
                      viewModelFactory {
                        initializer { BlockedUsersViewModel(safetyRepository, profileRepository) }
                      }
              )
          val blockedState by blockedViewModel.uiState.collectAsState()
          // A failed unblock is shown once, like the other passing errors.
          val unblockError = blockedState.error?.message()
          LaunchedEffect(blockedState.error) {
            unblockError?.let {
              showMessage(it)
              blockedViewModel.dismissError()
            }
          }
          BlockedUsersContent(
              uiState = blockedState,
              onBack = { navController.popBackStack() },
              onUnblock = blockedViewModel::unblock,
              onRetry = blockedViewModel::retry,
          )
        }
        composable(Routes.WALLET) {
          // Renders nothing for the frame between sign-out and the redirect to sign-in.
          val uid = uiState.user?.uid ?: return@composable
          val application = LocalContext.current.applicationContext as Application
          // Started here rather than at app start, so only users who open their wallet reach the
          // WalletConnect relay. start() does nothing after the first time.
          LaunchedEffect(Unit) { wallet.start(application) }
          val walletViewModel: WalletViewModel =
              viewModel(
                  key = uid,
                  factory =
                      viewModelFactory {
                        initializer {
                          WalletViewModel(
                              uid,
                              profileRepository,
                              wallet.repository,
                              wallet.connection,
                          )
                        }
                      },
              )
          val walletState by walletViewModel.uiState.collectAsState()
          WalletContent(
              state = walletState,
              isOnline = isOnline,
              actions =
                  WalletActions(
                      onBack = { navController.popBackStack() },
                      onRetry = walletViewModel::retry,
                      onRemove = walletViewModel::disconnect,
                      onDismissError = walletViewModel::dismissError,
                  ),
              connectSheet = wallet.connectSheet,
          )
        }
      }
      SnackbarHost(
          hostState = snackbarHostState,
          modifier = Modifier.align(Alignment.BottomCenter).safeDrawingPadding(),
      )
    }
  }
}

@Composable
private fun OfflineBanner() {
  Column(
      modifier =
          Modifier.windowInsetsPadding(WindowInsets.statusBars.union(WindowInsets.displayCutout))
  ) {
    Box(
        modifier =
            Modifier.fillMaxWidth()
                .heightIn(min = 40.dp)
                .background(MaterialTheme.colorScheme.offlineBanner)
                .semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite }
                .testTag(AppNavHostTags.OFFLINE_BANNER),
        contentAlignment = Alignment.Center,
    ) {
      Text(
          text = stringResource(R.string.offline_banner),
          modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
          style =
              MaterialTheme.typography.bodySmall.copy(
                  color = Color.White,
                  fontWeight = FontWeight.SemiBold,
              ),
          textAlign = TextAlign.Center,
      )
    }
  }
}

/**
 * The screens a user is sent from to Sign in when the session ends. Every destination is either in
 * here or a signed-out screen; `AppNavHostTest` fails on a new screen added to neither.
 */
internal val signedInRoutes =
    setOf(
        Routes.VERIFY_EMAIL,
        Routes.BROWSE,
        Routes.MAP,
        Routes.CREATE_LISTING,
        Routes.EDIT_LISTING,
        Routes.LISTING_DETAIL,
        Routes.LENDER_PROFILE,
        Routes.REVIEWS,
        Routes.INBOX,
        Routes.CONVERSATION,
        Routes.BOOKING_REQUEST,
        Routes.RENTER_BOOKINGS,
        Routes.RECEIVED_REQUESTS,
        Routes.WRITE_REVIEW,
        Routes.PROFILE,
        Routes.EDIT_PROFILE,
        Routes.SETTINGS,
        Routes.BLOCKED_USERS,
        Routes.WALLET,
    )

/**
 * Built outside the composable, which would otherwise memoize the initializer for nothing: the
 * Profile tab's ViewModel is created once and kept.
 */
private fun profileViewModelFactory(
    profileRepository: ProfileRepository,
    profilePhotoCache: ProfilePhotoCache,
    pendingProfileEdits: PendingProfileEditStore,
) = viewModelFactory {
  initializer { ProfileViewModel(profileRepository, profilePhotoCache, pendingProfileEdits) }
}

/**
 * Where a signed-in [user] belongs: Browse once their email is verified, the verify screen before.
 */
private fun signedInRoute(user: User): String =
    if (user.isEmailVerified) Routes.BROWSE else Routes.VERIFY_EMAIL

private fun NavHostController.navigateFromAuth(user: User) {
  navigate(signedInRoute(user)) {
    popUpTo(Routes.SIGN_IN) { inclusive = true }
    launchSingleTop = true
  }
}

/**
 * Opens the conversation of the renter [renterUid] about [listingId]. When that conversation is
 * already on the back stack, goes back down to it instead, so it keeps its draft rather than a
 * second one opening without it. Single top, so a double tap does not stack two conversation
 * screens.
 */
private fun NavHostController.openConversation(listingId: String, renterUid: String) {
  val route = Routes.conversation(listingId, renterUid)
  // A route with its arguments filled in only matches the entry with those same arguments.
  if (!popBackStack(route, inclusive = false)) navigate(route) { launchSingleTop = true }
}

/**
 * Opens the review of the booking [bookingId] from the list [from], only while that list is resumed
 * (like `dropUnlessResumed`, which takes no argument): a second tap while the list leaves opens no
 * second review screen.
 */
private fun NavHostController.openReview(from: NavBackStackEntry, bookingId: String) {
  if (from.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) {
    navigate(Routes.writeReview(bookingId)) { launchSingleTop = true }
  }
}

/**
 * Opens the listing [listingId] from [from], only while [from] is resumed, like [openReview]: a tap
 * on a second card while the list leaves would otherwise reuse the opening listing's screen.
 */
private fun NavHostController.openListing(from: NavBackStackEntry, listingId: String) {
  if (from.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) {
    navigate(Routes.listingDetail(listingId)) { launchSingleTop = true }
  }
}

/**
 * Opens My bookings, going back to it when it is right below, as when the listing was opened from
 * one of its cards, so My bookings and the listing never stack up. A My bookings further down is
 * left there: popping to it would drop the screens the user opened since.
 */
private fun NavHostController.openMyBookings() {
  if (previousBackStackEntry?.destination?.route == Routes.RENTER_BOOKINGS) {
    popBackStack()
  } else {
    navigate(Routes.RENTER_BOOKINGS) { launchSingleTop = true }
  }
}

private fun NavHostController.navigateToTab(route: String) {
  if (currentBackStackEntry?.destination?.route == route) return
  navigate(route) {
    // Browse is the root of the signed-in back stack, since Loading is popped on the way in.
    // Popping to it keeps a single Browse entry and saves the tab being left for restoreState.
    popUpTo(Routes.BROWSE) { saveState = true }
    launchSingleTop = true
    restoreState = true
  }
}

/**
 * Where the renter is, one for the whole graph, so the Browse and Map tabs share it and ask for it
 * once (#467). Owned by the graph's own entry, which lives as long as the NavHost and keeps the
 * campus picked across process death.
 *
 * @param entry the back stack entry of the destination asking for it.
 * @param uid the signed-in user. Keyed by it, like the ViewModels that read it, so a user who signs
 *   in after another doesn't start from their campus.
 */
@Composable
private fun NavHostController.renterLocationViewModel(
    entry: NavBackStackEntry,
    uid: String,
    locationRepository: LocationRepository,
): RenterLocationViewModel {
  val graphEntry = remember(entry) { getBackStackEntry(graph.id) }
  return viewModel(
      viewModelStoreOwner = graphEntry,
      key = "renter_location_$uid",
      factory =
          viewModelFactory {
            initializer { RenterLocationViewModel(locationRepository, createSavedStateHandle()) }
          },
  )
}

/**
 * Runs [reload], such as [BrowseViewModel.reloadWhenBackOnline], while this destination is resumed
 * (#690), restarted when [key] changes. It is cancelled when the destination is not: a tab in the
 * back stack or the app in the background doesn't reload, the reload on resume covers it.
 */
@Composable
private fun ReloadWhenBackOnline(key: Any, reload: suspend () -> Unit) {
  // The destination's back stack entry, not the activity: a tab in the back stack is not resumed.
  val lifecycleOwner = LocalLifecycleOwner.current
  LaunchedEffect(lifecycleOwner, key) {
    lifecycleOwner.repeatOnLifecycle(Lifecycle.State.RESUMED) { reload() }
  }
}

/**
 * Goes back to the Browse tab under the form, which reloads on resume and keeps its search, filters
 * and scroll. The listing just published does not appear there, since Browse hides the user's own
 * listings. Unlike [navigateToTab], the form's screen state is not saved, so the emptied form opens
 * at the top next time instead of scrolled down to its Create button.
 */
private fun NavHostController.backToBrowseAfterPublish() {
  popBackStack(Routes.BROWSE, inclusive = false)
}

/** Builds the Create listing form's ViewModel, which lives for the whole activity. */
private fun createListingViewModelFactory(
    listingRepository: ListingRepository,
    photoStorage: PhotoStorage,
    locationRepository: LocationRepository,
    placeNameRepository: PlaceNameRepository,
    connectivityRepository: ConnectivityRepository,
    pendingListingQueue: PendingListingQueue,
    bookingRepository: BookingRepository,
) = viewModelFactory {
  initializer {
    ListingFormViewModel(
        listingId = null,
        listingRepository = listingRepository,
        photoStorage = photoStorage,
        savedStateHandle = createSavedStateHandle(),
        locationRepository = locationRepository,
        placeNameRepository = placeNameRepository,
        connectivityRepository = connectivityRepository,
        pendingListingQueue = pendingListingQueue,
        bookingRepository = bookingRepository,
    )
  }
}

/**
 * Tells the user how the Create listing form's save ended while they were away from the form, and
 * leaves them where they are. On the form, the screen handles a saved listing itself and shows the
 * error. Composed before the NavHost, its effects run before the screen's, so it handles a save
 * that ends while the screen is still animating out; the screen then finds nothing left to handle.
 * A listing queued offline is left to the screen: queuing ends before the user can leave.
 *
 * @param isOnForm whether the user is on the form.
 * @param openForm opens the form, offered with a failure: it still holds the listing and the error.
 */
@Composable
private fun PublishOutcomeOffForm(
    viewModel: ListingFormViewModel,
    isOnForm: Boolean,
    showMessage: (String) -> Unit,
    snackbarHostState: SnackbarHostState,
    openForm: () -> Unit,
) {
  val state by viewModel.uiState.collectAsState()
  // Read while composing, so the text follows a configuration change such as the language.
  val publishedMessage = stringResource(R.string.listing_published)
  val failedMessage =
      state.saveError
          ?.takeIf { state.isSaveErrorUnseen }
          ?.let { stringResource(R.string.listing_publish_failed, it.message()) }
  val openAction = stringResource(R.string.listing_publish_failed_open)
  LaunchedEffect(failedMessage, isOnForm) {
    if (failedMessage == null) return@LaunchedEffect
    // On the form, the error is shown there. Off it, the failure is seen only once its message
    // ends: a rotation cancels this effect sooner, and the message is shown again.
    val opened = !isOnForm && snackbarHostState.showReplacing(failedMessage, openAction)
    viewModel.acknowledgeSaveError()
    if (opened) openForm()
  }
  LaunchedEffect(state.savedListing, isOnForm) {
    // Read again rather than from the key: the screen may have handled it since this composed.
    if (isOnForm || viewModel.uiState.value.savedListing == null) return@LaunchedEffect
    viewModel.clearSavedListing()
    showMessage(publishedMessage)
  }
}

/**
 * Empties the Create listing form, stopping its publish, and dismisses any message once nobody is
 * signed in, on whichever screen: the next user must neither get the form nor hear how it ended.
 */
@Composable
private fun ForgetTheFormWhenSignedOut(
    sessionChecked: Boolean,
    user: User?,
    viewModel: ListingFormViewModel,
    snackbarHostState: SnackbarHostState,
) {
  val signedOut = sessionChecked && user == null
  LaunchedEffect(signedOut) {
    if (!signedOut) return@LaunchedEffect
    viewModel.discard()
    snackbarHostState.currentSnackbarData?.dismiss()
  }
}

/**
 * Shows [message] with [action] in place of the current message, and returns whether the user
 * tapped the action. Long rather than the default for an action, which stays until dismissed.
 */
private suspend fun SnackbarHostState.showReplacing(message: String, action: String): Boolean {
  currentSnackbarData?.dismiss()
  return showSnackbar(message, action, duration = SnackbarDuration.Long) ==
      SnackbarResult.ActionPerformed
}

/**
 * Publishes [user]'s listing drafts, and saves their listing changes, kept offline whenever the
 * device is online, and tells the outcome with [showMessage]. Only a verified user publishes: the
 * security rules refuse the others' listings.
 */
@Composable
private fun SyncListingOutboxWhenOnline(
    user: User?,
    pendingListingQueue: PendingListingQueue,
    listingRepository: ListingRepository,
    connectivityRepository: ConnectivityRepository,
    showMessage: (String) -> Unit,
) {
  val outboxSync: ListingOutboxSyncViewModel =
      viewModel(
          factory =
              viewModelFactory {
                initializer {
                  ListingOutboxSyncViewModel(
                      pendingListingQueue,
                      listingRepository,
                      connectivityRepository,
                  )
                }
              }
      )
  val syncUid = user?.takeIf { it.isEmailVerified }?.uid
  LaunchedEffect(syncUid) { outboxSync.setSignedInUser(syncUid) }
  val syncNotice by outboxSync.notice.collectAsState()
  // Read while composing, so the text follows a configuration change such as the language.
  val syncMessage = syncNotice?.let { syncNoticeMessage(it) }
  LaunchedEffect(syncNotice) {
    val message = syncMessage ?: return@LaunchedEffect
    showMessage(message)
    outboxSync.clearNotice()
  }
}

/** How many drafts and changes [notice] saved, failed, dropped or removed, in one message. */
@Composable
private fun syncNoticeMessage(notice: ListingSyncNotice): String =
    listOf(
            R.plurals.listing_drafts_published to notice.published,
            R.plurals.listing_drafts_failed to notice.failed,
            R.plurals.listing_drafts_refused to notice.draftsRefused,
            R.plurals.listing_changes_saved to notice.changesSaved,
            R.plurals.listing_changes_failed to notice.changesFailed,
            R.plurals.listing_changes_dropped to notice.changesDropped,
            R.plurals.listing_changes_conflicted to notice.changesConflicted,
            R.plurals.listing_drafts_without_photo to notice.draftsWithoutPhoto,
            R.plurals.listing_edits_without_photo to notice.editsWithoutPhoto,
        )
        .filter { (_, count) -> count > 0 }
        .map { (plural, count) -> pluralStringResource(plural, count, count) }
        .joinToString(" ")

/**
 * The ⋮ menu to block or unblock [otherUser], or report them, once their profile has loaded.
 * Nothing for the viewer themselves, whom they can't block or report. One [BlockUserViewModel] and
 * one [ReportViewModel] per user, kept by the screen's entry. A report keeps [reportContext], such
 * as the conversation it is made from, and its outcome is told with [showMessage].
 */
@Composable
private fun OtherUserMenu(
    otherUser: User?,
    viewerUid: String?,
    safetyRepository: SafetyRepository,
    bookingRepository: BookingRepository,
    showMessage: (String) -> Unit,
    reportContext: ReportContext? = null,
) {
  if (otherUser == null || otherUser.uid == viewerUid) return
  val blockViewModel: BlockUserViewModel =
      viewModel(
          key = "block_${otherUser.uid}",
          factory =
              viewModelFactory {
                initializer {
                  BlockUserViewModel(otherUser.uid, safetyRepository, bookingRepository)
                }
              },
      )
  val reportViewModel: ReportViewModel =
      viewModel(
          key = "report_${otherUser.uid}",
          factory =
              viewModelFactory {
                initializer { ReportViewModel(otherUser.uid, reportContext, safetyRepository) }
              },
      )
  BlockUserMenu(
      viewModel = blockViewModel,
      username = otherUser.username,
      onReport = reportViewModel::open,
  )
  ReportUserDialog(
      viewModel = reportViewModel,
      username = otherUser.username,
      onOutcome = showMessage,
  )
}

/**
 * Saves [user]'s profile edit kept offline whenever the device is online, and tells the outcome
 * with [showMessage]. Only a verified user saves, as for the listing outbox.
 */
@Composable
private fun SyncProfileEditWhenOnline(
    user: User?,
    pendingProfileEdits: PendingProfileEditStore,
    profileRepository: ProfileRepository,
    connectivityRepository: ConnectivityRepository,
    showMessage: (String) -> Unit,
) {
  val editSync: ProfileEditSyncViewModel =
      viewModel(
          factory =
              viewModelFactory {
                initializer {
                  ProfileEditSyncViewModel(
                      pendingProfileEdits,
                      profileRepository,
                      connectivityRepository,
                  )
                }
              }
      )
  val syncUid = user?.takeIf { it.isEmailVerified }?.uid
  LaunchedEffect(syncUid) { editSync.setSignedInUser(syncUid) }
  val notice by editSync.notice.collectAsState()
  // Read while composing, so the text follows a configuration change such as the language.
  val message =
      when (notice) {
        ProfileSyncNotice.SAVED -> stringResource(R.string.profile_edit_synced)
        ProfileSyncNotice.FAILED -> stringResource(R.string.profile_edit_sync_failed)
        null -> null
      }
  LaunchedEffect(notice) {
    showMessage(message ?: return@LaunchedEffect)
    editSync.clearNotice()
  }
}

/**
 * Sends [user]'s chat photos kept in [photoOutbox] whenever the device is online. Only a verified
 * user sends: the security rules refuse the others' messages.
 */
@Composable
private fun SendQueuedPhotosWhenOnline(
    user: User?,
    photoOutbox: PhotoOutbox,
    chatRepository: ChatRepository,
    connectivityRepository: ConnectivityRepository,
) {
  val photoSender: PhotoOutboxSenderViewModel =
      viewModel(
          factory =
              viewModelFactory {
                initializer {
                  PhotoOutboxSenderViewModel(photoOutbox, chatRepository, connectivityRepository)
                }
              }
      )
  val senderUid = user?.takeIf { it.isEmailVerified }?.uid
  LaunchedEffect(senderUid) { photoSender.setSignedInUser(senderUid) }
}

@Composable
private fun SessionError(error: AppError, onRetry: () -> Unit) {
  Column(
      modifier = Modifier.padding(horizontal = 24.dp),
      horizontalAlignment = Alignment.CenterHorizontally,
  ) {
    Text(
        text = error.message(),
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        style = LocalTextStyle.current.merge(MaterialTheme.typography.appBody),
        textAlign = TextAlign.Center,
        modifier = Modifier.testTag(AppNavHostTags.SESSION_ERROR),
    )
    TextButton(onClick = onRetry, modifier = Modifier.testTag(AppNavHostTags.SESSION_RETRY)) {
      Text(
          text = stringResource(R.string.session_retry),
          color = MaterialTheme.colorScheme.primary,
          fontWeight = FontWeight.Bold,
      )
    }
  }
}

/** What [rememberSettleCard] needs from [AppNavHost]'s parameters. */
private class SettleServices(
    val wallet: WalletServices,
    val profiles: ProfileRepository,
    val bookings: BookingRepository,
    val connectivity: ConnectivityRepository,
)

/**
 * The settle card of a paid USDC booking for [party] (#560), with the [EscrowSettleViewModel] of
 * the current screen. AppKit starts only when a card shows, as for the Pay card.
 */
@Composable
private fun rememberSettleCard(
    party: BookingParty,
    services: SettleServices,
    onOpenWallet: () -> Unit,
): @Composable (Booking) -> Unit {
  val settleViewModel: EscrowSettleViewModel =
      viewModel(
          key = "escrow_settle",
          factory =
              viewModelFactory {
                initializer {
                  EscrowSettleViewModel(
                      services.wallet.connection,
                      services.profiles,
                      services.wallet.escrowSync,
                      services.bookings,
                      services.connectivity,
                      services.wallet.receipts,
                  )
                }
              },
      )
  val state by settleViewModel.uiState.collectAsState()
  val application = LocalContext.current.applicationContext as Application
  return { booking ->
    // AppKit only for an escrow still funded: a released or refunded one has no answer left to
    // send, so old USDC bookings don't start the WalletConnect relay each time the list opens.
    if (booking.payment?.state == EscrowState.FUNDED) {
      LaunchedEffect(Unit) { services.wallet.start(application) }
    }
    EscrowSettleCard(
        booking = booking,
        party = party,
        state = state,
        onAnswer = { settleViewModel.answer(booking, it) },
        onOpenWallet = onOpenWallet,
    )
  }
}
