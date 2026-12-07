// Co-authored-by: Claude Code (Claude Opus 5.5)
// Co-authored-by: Claude Code (Claude Sonnet 5.5)
// Co-authored-by: Copilot Claude Sonnet 5.5
// Co-authored-by: Claude Code (Claude Fable 5.2)
// Co-authored-by: Copilot (Auto)
package com.android.polybazaar

import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.annotation.VisibleForTesting
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.android.polybazaar.auth.model.FirebaseAuthRepository
import com.android.polybazaar.auth.viewmodel.AuthViewModel
import com.android.polybazaar.booking.model.FirebaseBookingRepository
import com.android.polybazaar.chat.model.FilePhotoOutbox
import com.android.polybazaar.chat.model.FirebaseChatRepository
import com.android.polybazaar.chat.model.PhotoOutbox
import com.android.polybazaar.connectivity.model.AndroidConnectivityRepository
import com.android.polybazaar.connectivity.model.ConnectivityRepository
import com.android.polybazaar.listing.model.FilePendingListingQueue
import com.android.polybazaar.listing.model.FilePhotoStorage
import com.android.polybazaar.listing.model.FirebaseListingRepository
import com.android.polybazaar.listing.model.PendingListingQueue
import com.android.polybazaar.map.model.FusedLocationRepository
import com.android.polybazaar.map.model.GoogleGeocodingRepository
import com.android.polybazaar.notification.model.FirebasePushDeviceRepository
import com.android.polybazaar.notification.model.NotificationTap
import com.android.polybazaar.notification.model.SharedPreferencesNotificationPermissionStore
import com.android.polybazaar.photo.JpegPhotoCompressor
import com.android.polybazaar.profile.model.FilePendingProfileEditStore
import com.android.polybazaar.profile.model.FileProfilePhotoCache
import com.android.polybazaar.profile.model.FirebaseProfileRepository
import com.android.polybazaar.profile.model.PendingProfileEditStore
import com.android.polybazaar.review.model.FirebaseReviewRepository
import com.android.polybazaar.review.model.FirebaseTrustSummaryRepository
import com.android.polybazaar.safety.model.FirebaseSafetyRepository
import com.android.polybazaar.ui.navigation.AppNavHost
import com.android.polybazaar.ui.theme.PolyBazaarTheme
import com.google.android.gms.location.LocationServices
import com.google.firebase.auth.FirebaseAuth
import java.io.File
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

class MainActivity : ComponentActivity() {
  /** The tapped notification whose target `AppNavHost` has yet to open. */
  private val notificationTap = MutableStateFlow<NotificationTap?>(null)

  @VisibleForTesting
  internal val pendingNotificationTap: StateFlow<NotificationTap?> = notificationTap.asStateFlow()

  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    notificationTap.value = NotificationTap.atCreate(savedInstanceState, intent)
    // With edge-to-edge and adjustResize (manifest), Compose receives the keyboard's insets and
    // the screens shrink above it. The bars keep dark icons in dark mode too, because the screens
    // stay light. Auto leaves the 3-button nav bar's contrast scrim to the system from API 29; on
    // API 28 it draws LIGHT_SCRIM, as dark mode is never detected.
    enableEdgeToEdge(
        statusBarStyle = SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT),
        navigationBarStyle =
            SystemBarStyle.auto(LIGHT_SCRIM, LIGHT_SCRIM, detectDarkMode = { false }),
    )
    setContent {
      PolyBazaarTheme {
        val tap by notificationTap.collectAsState()
        Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
          // One repository for every auth screen, so they all see the same Firebase session.
          val authRepository = remember { FirebaseAuthRepository() }
          val pushDeviceRepository = remember { FirebasePushDeviceRepository() }
          val authViewModel: AuthViewModel =
              viewModel(
                  factory =
                      viewModelFactory {
                        initializer { AuthViewModel(authRepository, pushDeviceRepository) }
                      }
              )
          AppNavHost(
              authViewModel = authViewModel,
              authRepository = authRepository,
              profileRepository =
                  remember {
                    FirebaseProfileRepository(
                        JpegPhotoCompressor(applicationContext.contentResolver)
                    )
                  },
              listingRepository =
                  remember {
                    FirebaseListingRepository(
                        JpegPhotoCompressor(applicationContext.contentResolver)
                    )
                  },
              photoStorage =
                  remember { FilePhotoStorage(applicationContext, FilePhotoStorage.CREATE_FORM) },
              editPhotoStorage =
                  remember { FilePhotoStorage(applicationContext, FilePhotoStorage.EDIT_FORM) },
              chatRepository =
                  remember {
                    FirebaseChatRepository(JpegPhotoCompressor(applicationContext.contentResolver))
                  },
              bookingRepository =
                  remember {
                    FirebaseBookingRepository(
                        journal = (application as PolyBazaarApplication).confirmationJournal
                    )
                  },
              reviewRepository = remember { FirebaseReviewRepository() },
              trustSummaryRepository = remember { FirebaseTrustSummaryRepository() },
              locationRepository =
                  remember {
                    FusedLocationRepository(
                        LocationServices.getFusedLocationProviderClient(applicationContext)
                    )
                  },
              placeNameRepository =
                  remember { GoogleGeocodingRepository(BuildConfig.GEOCODING_API_KEY) },
              connectivityRepository = connectivityRepository(),
              photoOutbox = photoOutbox(),
              pendingListingQueue = pendingListingQueue(),
              profilePhotoCache =
                  remember {
                    FileProfilePhotoCache(File(applicationContext.filesDir, "profile_photo"))
                  },
              pendingProfileEdits = pendingProfileEditStore(),
              toolboxSyncLog = (application as PolyBazaarApplication).toolboxSyncLog,
              safetyRepository = remember { FirebaseSafetyRepository() },
              notificationPermissionStore =
                  remember { SharedPreferencesNotificationPermissionStore(applicationContext) },
              notificationTap = tap,
              onNotificationTapHandled = { notificationTap.compareAndSet(it, null) },
          )
        }
      }
    }
  }

  // A tap reaches the running activity here: its intent is single top.
  override fun onNewIntent(intent: Intent) {
    super.onNewIntent(intent)
    setIntent(intent)
    NotificationTap.fromLaunch(intent)?.let { notificationTap.value = it }
  }

  override fun onSaveInstanceState(outState: Bundle) {
    super.onSaveInstanceState(outState)
    notificationTap.value?.saveInto(outState)
  }

  /** The app's [ConnectivityRepository], created on first use. */
  private fun connectivityRepository(): ConnectivityRepository =
      connectivity ?: AndroidConnectivityRepository(applicationContext).also { connectivity = it }

  /** The app's [PhotoOutbox], created on first use. */
  private fun photoOutbox(): PhotoOutbox =
      outbox
          ?: FilePhotoOutbox(
                  applicationContext,
                  photoCompressor = JpegPhotoCompressor(applicationContext.contentResolver),
                  currentUid = { FirebaseAuth.getInstance().currentUser?.uid },
              )
              .also { outbox = it }

  /** The app's [PendingListingQueue], created on first use. */
  private fun pendingListingQueue(): PendingListingQueue =
      pendingListings ?: FilePendingListingQueue(applicationContext).also { pendingListings = it }

  /** The app's [PendingProfileEditStore], created on first use. */
  private fun pendingProfileEditStore(): PendingProfileEditStore =
      pendingProfileEdits
          ?: FilePendingProfileEditStore(applicationContext).also { pendingProfileEdits = it }

  private companion object {
    /**
     * One for the whole process, never released: the listing forms' ViewModels outlive a rotated
     * activity and keep using it, and its network callback is registered only once.
     */
    var connectivity: ConnectivityRepository? = null

    /**
     * One for the whole process, like [connectivity]: the conversations and the photo sender
     * outlive a rotated activity, and must all see the same queued photos, so that a photo is never
     * sent twice at once.
     */
    var outbox: PhotoOutbox? = null

    /** One for the whole process, like [connectivity], so every screen sees the same drafts. */
    var pendingListings: PendingListingQueue? = null

    /** One for the whole process, like [connectivity], so every screen sees the same edits. */
    var pendingProfileEdits: PendingProfileEditStore? = null

    // The activity library's default light nav bar scrim.
    val LIGHT_SCRIM = Color.argb(0xe6, 0xff, 0xff, 0xff)
  }
}
