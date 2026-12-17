<!-- Co-authored-by: Claude Code (Claude Opus 5.5) -->
<!-- Co-authored-by: Copilot (GPT-6 Luna) -->
<!-- Co-authored-by: Copilot (Auto) -->
# Architecture

How PolyBazaar is put together, for teammates and agents starting a task. It names types and paths to search for rather than linking files, and keeps to what changes rarely. Update it in the same PR as a change that makes it wrong; `ArchitectureDocTest` fails when a package or a Firestore collection is missing, or when a class or constant named alone in backticks is no longer in the code. Other names, such as `ListingRepository.newListingId`, and the diagram are checked only in review.

## Overview

PolyBazaar is one Android app module (`app/`, package `com.android.polybazaar`) written in Kotlin with Jetpack Compose, plus a Firebase backend: Auth, Firestore, Storage, Cloud Messaging and the Cloud Functions in `functions/`. Students list items and skills, browse them in a list or on a map, message the owner, and book days. The app keeps working offline: Firestore caches reads and queues writes, and the app keeps its own queues on the device for what Firestore can't hold, such as photos.

The code is split by feature. Each feature package holds up to three layers: `model` (data classes, repository interfaces and their implementations), `viewmodel` and `ui` (composables). One activity, `MainActivity`, hosts every screen through Compose navigation.

## Diagram

Each feature box stands for its screens and ViewModels. Arrows show which repository interfaces they use, and what backs each interface.

```mermaid
flowchart LR
  MainActivity --> AppNavHost

  subgraph features[Features: screens and ViewModels]
    f_auth[auth]
    f_settings[settings]
    f_browse[browse]
    f_listing[listing]
    f_map[map]
    f_chat[chat]
    f_booking[booking]
    f_profile[profile and toolbox]
    f_notification[notification]
  end

  AppNavHost --> features
  f_settings -- signs out through AuthViewModel --> f_auth
  f_settings --> SafetyRepository & ProfileRepository

  subgraph repos[Repository interfaces]
    AuthRepository([AuthRepository])
    ProfileRepository([ProfileRepository])
    ListingRepository([ListingRepository])
    BookingRepository([BookingRepository])
    ChatRepository([ChatRepository])
    PushDeviceRepository([PushDeviceRepository])
    NotificationPermissionStore([NotificationPermissionStore])
    ConnectivityRepository([ConnectivityRepository])
    LocationRepository([LocationRepository])
    PlaceNameRepository([PlaceNameRepository])
    PendingListingQueue([PendingListingQueue])
    PhotoOutbox([PhotoOutbox])
    PhotoStorage([PhotoStorage])
    ProfilePhotoCache([ProfilePhotoCache])
    PendingProfileEditStore([PendingProfileEditStore])
    SafetyRepository([SafetyRepository])
  end

  f_auth --> AuthRepository & PushDeviceRepository
  f_browse --> ListingRepository & ConnectivityRepository
  f_notification --> NotificationPermissionStore
  f_listing --> AuthRepository & ProfileRepository & ListingRepository & ConnectivityRepository & PendingListingQueue & PhotoStorage & LocationRepository & PlaceNameRepository
  f_map --> ListingRepository & LocationRepository & ConnectivityRepository
  f_chat --> ChatRepository & ListingRepository & ProfileRepository & ConnectivityRepository & PhotoOutbox & PhotoStorage & SafetyRepository & BookingRepository
  f_booking --> AuthRepository & ProfileRepository & ListingRepository & BookingRepository
  f_profile --> ProfileRepository & ListingRepository & BookingRepository & PendingListingQueue & ProfilePhotoCache & PendingProfileEditStore & ToolboxSyncLog & ConnectivityRepository & SafetyRepository

  subgraph backends[Backends]
    auth[(Firebase Auth)]
    firestore[(Firestore)]
    storage[(Cloud Storage)]
    device[(Device files and SharedPreferences)]
    android[(Android connectivity and Play services location)]
    geocoding[(Google Geocoding API)]
  end

  AuthRepository --> auth & firestore
  ProfileRepository & ListingRepository & ChatRepository --> firestore & storage
  BookingRepository --> firestore
  SafetyRepository --> firestore
  BookingRepository --> ConfirmationJournal([ConfirmationJournal]) --> device
  PushDeviceRepository --> firestore
  NotificationPermissionStore --> device
  PendingListingQueue & PhotoOutbox & PhotoStorage & ProfilePhotoCache & PendingProfileEditStore & ToolboxSyncLog --> device
  ConnectivityRepository & LocationRepository --> android
  PlaceNameRepository --> geocoding

  firestore -- new message, uploaded photo or booking change --> functions[Cloud Functions] --> fcm[(Cloud Messaging)] --> PushMessagingService
```

## Code map

Feature packages under `app/src/main/java/com/android/polybazaar/`:

- **`auth/`**: sign-in, account creation, email verification and the forgot-password email. `AuthRepository` (`FirebaseAuthRepository`) owns the session and the `usernames` reservations. `AuthRules` and `isEpflEmail` validate the fields. `ViewerCache` keeps the signed-in `User` for one screen. ViewModels: `AuthViewModel` (shared by every auth screen; registers and unregisters this device for push), `ForgotPasswordViewModel`, `VerifyEmailViewModel`. The reset link opens Firebase's own page in the browser, not the app.
- **`browse/`**: the Browse tab, the marketplace list with search and filters, nearest first once the renter's location or campus is known. `BrowseViewModel`.
- **`listing/`**: creating, editing and showing a listing. `Listing` is sealed into `ItemListing` and `ServiceListing`. `ListingCategory` ids must match the category lists in `firestore.rules`. `ListingRules` validates the form, `ListingRepository` (`FirebaseListingRepository`) stores listings and their photos, `PhotoStorage` (`FilePhotoStorage`) keeps camera photos on the device until they are uploaded, in one folder per form (create, edit, and the conversation's composer), and `PendingListingQueue` (`FilePendingListingQueue`) keeps offline drafts and the pauses and deletes made offline. ViewModels: `ListingFormViewModel` (create and edit; an edit saved online declines the waiting requests for days no longer offered), `ListingDetailViewModel`, `ListingOutboxSyncViewModel`. `priceUnit` gives the unit every screen shows after a price: "/ day" for an item, "/ hour" for a service.
- **`map/`**: the Map tab, and where the renter is. `RenterLocationViewModel` decides it: their location, precise if they allow it (`LocationRepository`, `FusedLocationRepository`) or a `Campus` they pick. `AppNavHost` keeps one per signed-in user at the nav-graph level, shared by the Map and Browse tabs, so they ask once and agree. `MapViewModel` shows the listings around it; `ListingsMap` groups the markers that overlap on screen into one pin with their count (`ListingClusterItem`, maps-compose-utils `Clustering`), and a tapped cluster zooms in until they separate. `PlaceNameRepository` (`GoogleGeocodingRepository`) suggests a town name for a listing located off campus. `AppNavHost` takes the map as a `MapSlot`, so tests can pass a stand-in where Google Maps can't run.
- **`chat/`**: the inbox and conversations, with photo messages. `ChatRepository` (`FirebaseChatRepository`). A conversation is per listing and renter, with the id `conversationId(listingId, renterUid)`. `ChatRules` validates messages. `PhotoOutbox` (`FilePhotoOutbox`) keeps photos sent offline. ViewModels: `InboxViewModel`, `ConversationViewModel`, `PhotoOutboxSenderViewModel`. `photoUploadScope` runs uploads for as long as the process lives.
- **`booking/`**: requesting days, the renter's bookings, and the requests an owner received. `BookingRepository` (`FirebaseBookingRepository`). `DateSelection.kt` holds the pure calendar logic. `ConfirmationJournal` (`SharedPreferencesConfirmationJournal`) records handover and return confirmations. ViewModels: `BookingRequestViewModel`, `BookingViewModel`, `ReceivedRequestsViewModel`, and `EscrowPaymentViewModel`, which pays a USDC booking from the renter's wallet: it first reads both saved wallets from the server (`WalletRepository.savedWalletAddress`, never a cached profile, so the deposit names wallets `syncEscrow` can match), then USDC's `approve`, then, once it is mined, `RentalEscrow.deposit`, then `syncEscrow` to show it paid; it never deposits twice. `EscrowSettleViewModel` sends the answers on a paid booking: the renter's "Satisfied" (`release`) and the lender's "Refund" (`refund`) from the user's own wallet, waiting for them to be mined before `syncEscrow`; the renter's "Refund" and the lender's "Satisfied" are queued on the booking, offline too. Both share the wallet and escrow steps in `EscrowTransactions.kt`. `EscrowSettleCard` shows a paid booking's escrow under it, in My bookings and in the requests the lender received: how much it holds or where the money went, where the two answers stand, and the answers the user can give now; the two that move money are confirmed first. After a refund before the handover it tells both users to cancel the booking, which nothing else moves forward. `EscrowPayCard` shows it under a confirmed USDC booking in My bookings that isn't paid yet and still has a day to come, with the current step, each error's message and Retry or "Open my wallet".
- **`review/`**: the reviews the two parties of a completed booking leave about each other. `Review` is one rating and comment, tagged with the subject's `ReviewRole` (lender or renter in that booking), and `ReviewRules` holds the rating and comment limits, who may review a booking (`canReview`: a party, once the lender confirmed the return, or the renter 7 days after the last booked day without it, the same rule as `firestore.rules`), and when a review shows (`isVisible`: once the other party reviewed back, or after `VISIBLE_AFTER`). `ReviewRepository` (`FirebaseReviewRepository`) stores them and lists the visible reviews about a user in one role, newest first. `TrustSummary` (two `RoleRating`s) and `TrustSummaryRepository` (`FirebaseTrustSummaryRepository`) observe a user's average ratings as a lender and as a renter, kept by the Cloud Functions. ViewModels: `WriteReviewViewModel` (either party reviews the other) and `ReviewsViewModel` (the reviews about a user, per role, filtered by grade). Screens: `WriteReviewScreen` and `ReviewsScreen` (the reviews about a user, opened from their profile's averages).
- **`safety/`**: blocking and reporting other users (#37). A block works both ways: while either user has blocked the other, the rules refuse new conversations, messages and booking requests between them, and accepting a request still waiting. `Report` holds a `ReportReason`, optional details and an optional `ReportContext` (the conversation or listing it is about), and `ReportRules` the details limit and that `OTHER` needs details, the same as `firestore.rules`. `SafetyRepository` (`FirebaseSafetyRepository`) observes the signed-in user's blocks, blocks, unblocks and sends reports. `BlockUserViewModel` blocks or unblocks one other user from the ⋮ `UserMenu` on their profile and in a conversation, after a confirmation that warns about a confirmed booking under way; blocking also declines their requests still waiting on my listings and withdraws mine on theirs. `AppNavHost` keeps one per user, through `OtherUserMenu`, with a `ReportViewModel`: Report in the same menu opens the `ReportDialog`, which sends a `Report` (with the conversation it is made from) and then blocks the user unless unticked, or already blocked. The two are separate writes, so a failed block leaves the report sent. `BlockedUsersViewModel` lists the users I blocked, with their profile and photo, for the Blocked users screen (`BlockedUsersContent`) opened from Settings, where each can be unblocked; each profile is followed while blocked, so one missing offline shows once back online. `BlockedCountViewModel` gives Settings the count. Elsewhere a block shows through the `SafetyRepository` alone: `BrowseViewModel` and `MapViewModel` leave out the listings of users I blocked (`visibleTo`), and `ConversationViewModel` replaces the message box with a notice, with Unblock when I blocked them. My app can't read a block the other user made, so a message refused for no reason the listing explains, and a booking request refused while the listing still allows it (`BookingViewModel`), are taken as one: a neutral notice, and `AppError.BLOCKED`.
- **`profile/`**: the Profile tab, editing it, and other users' profiles (`LenderProfileScreen`). `ProfileRepository` (`FirebaseProfileRepository`), `ProfileRules`. `ProfilePhotoCache` (`FileProfilePhotoCache`) keeps the signed-in user's photo on the device, and `PendingProfileEditStore` (`FilePendingProfileEditStore`) the profile edits saved offline. ViewModels: `ProfileViewModel`, `EditProfileViewModel`, `LenderProfileViewModel`, `ProfileEditSyncViewModel`.
- **`wallet/`**: the wallet a user pays and is paid with in USDC (#558). `WalletRepository` (`FirebaseWalletRepository`) saves it on the profile as `walletAddress`, checked by `WalletAddress.isValid`, and refuses to change it while one of the user's bookings is funded, or accepted in USDC with a day still to come and no payment recorded yet (`WalletLockedException`). The second case only locks a wallet already saved: without one, no deposit can be waiting, so a renter can still connect their first wallet after the lender accepts. `savedWalletAddress` reads a user's saved wallet from the server, for the payment check in `EscrowPaymentViewModel`. `WalletConnection` is the user's own wallet app, connected through WalletConnect: `AppKitWalletConnection` is a process-wide object, because Reown AppKit keeps one session and calls a single delegate. It starts lazily, the first time the wallet screen opens, and again after a failed start. Its session logic is in `AppKitSession`, which is tested. `WalletViewModel` saves the wallet the user connects (once the profile has answered) and removes it before ending the session. `WalletConnection.sendTransaction` asks the wallet app to send an `EvmCall` and returns its hash; `EscrowCalls` encodes the ones the escrow needs, USDC's `approve` and `RentalEscrow.deposit`, `.release` and `.refund` (`contracts/src/RentalEscrow.sol`), with the encoding written by hand. `TransactionReceipts` (`ArcTransactionReceipts`) reads whether a sent transaction was mined, with one `eth_getTransactionReceipt` call to Arc's public RPC (`EscrowConfig.ARC_RPC_URL`). `WalletContent`, opened from Settings, shows the wallet and connects or removes it; it gets AppKit, `syncEscrow` and the receipt reader through `WalletServices` (`AppKitWallet` in the app), so tests pass fakes, as `MapSlot` does for the map.
- **`toolbox/`**: the owner's own listings on the Profile tab, each with a `ToolboxListingStatus` derived from its bookings. `ToolboxViewModel` also shows what still waits in `PendingListingQueue`: the user's drafts first, an edit, pause or resume on its listing, and a listing deleted offline hidden. It marks what is not saved yet as waiting to sync. A draft refused when published is shown as refused, for the user to delete. `ToolboxSyncLog` (`SharedPreferencesToolboxSyncLog`) records when each user's Toolbox last loaded from the server.
- **`settings/`**: the settings screen, opened from the profile, where the user opens their wallet, the app's notification settings, the Blocked users screen (with how many users they blocked), and signs out.
- **`notification/`**: push notifications. `PushDeviceRepository` (`FirebasePushDeviceRepository`) stores this device under the user, and `PushMessagingService` receives FCM events. Each data message is parsed into a `PushNotification`, which `PushNotifier` shows on the "Messages" or "Booking updates" channel, one per conversation, one per booking and, for the admins, one per USDC escrow, unless it is for another user or for the conversation in `OpenConversation`. A tap opens `MainActivity` with a `NotificationTap`, the `NotificationTarget` and the user it is for; `MainActivity` keeps it, across a rotation too, until `OpenNotificationTarget` opens it for that user or drops it for anyone else. In `ui/`, `OpenConversationEffect` keeps `OpenConversation` up to date, `SignedInUserNotificationsEffect` clears the notifications of a user who signed out, and `NotificationPermissionPrompt` asks on Browse, from Android 13, to allow notifications, once per device as remembered by `NotificationPermissionStore` (`SharedPreferencesNotificationPermissionStore`).
- **`connectivity/`**: `ConnectivityRepository` (`AndroidConnectivityRepository`), whether the device is online and Android lets the app use the network, which it does not while it blocks the app in the background (Doze, App Standby), and `onBackOnline`, which acts each time it goes from offline to online. `Fetched` wraps a value read from Firestore with whether it came from the on-device cache.
- **`error/`**: `AppError`, the failures a user can be told about, and their messages (see Errors below).
- **`photo/`**: `JpegPhotoCompressor`, which shrinks every photo before upload (the repositories and `FilePhotoOutbox` use it), `rememberPhoto`, which decodes a downloaded photo for display, `DecodedPhotoCache`, which keeps the decoded photos of the listing cards and the map preview (`cardPhotoCache`, keyed by the downloaded byte array itself, so an edited photo is decoded again; the map downloads its own copy, so it decodes a photo Browse already shows again) so a card scrolled back, or a listing previewed again, shows its photo at once (#510), and the `photo.PhotoStorage` object with the JPEG metadata and the 10 MB cap that the Storage rules share. It is unrelated to `listing.model.PhotoStorage`.
- **`ui/`**: shared outside-tap focus dismissal and the app shell. `ui/navigation` holds `AppNavHost`, `Routes` and `AppBottomBar`; `ui/theme` holds `PolyBazaarTheme`; `ui/components` holds composables shared by several features, such as `ScrollingStateColumn` for an empty or error state that scrolls in a short window.

Other places:

- **`MainActivity`, `PolyBazaarApplication`**: the composition root (see Wiring).
- **`app/src/main/res/values/`**: `strings.xml` and `errors.xml` (the `AppError` messages).
- **`firestore.rules`, `storage.rules`, `firestore.indexes.json`**: the security rules and indexes, deployed with `firebase.json`.
- **`rules-tests/`**: tests of both rule files on the emulator (Node).
- **`functions/`**: Cloud Functions (Node 22) that send push notifications for new messages and photos, and for booking requests, accepts, declines and cancellations, and that tag each new review (`onReviewCreated`) with its subject's role, "LENDER" or "RENTER", and make both reviews of a booking visible once both parties reviewed each other; an hourly job (`revealReviewsAfterDelay`) also makes a review visible 7 days after it was written; and that keep each user's count and average rating of visible reviews as a lender and as a renter (`onReviewUpdated`, when a review becomes visible). The `syncEscrow` callable mirrors a booking's USDC escrow (`contracts/`) into its `payment` field: it reads the chain with `src/chain.js` and decides with `src/escrow.js` (the amount, both users' wallets, and that the transaction is about this booking), and it is the only writer of `payment`. Setup and deploy are in the README.
- **`contracts/`**: RentalEscrow, the Solidity escrow for bookings paid in USDC (#554), with its Foundry tests and deploy script. Build, test, deploy and the map to the app's code are in `contracts/README.md`.
- **`.github/`**: CI workflows (`ci.yml` for the app, `release.yml` to publish the release APK on a `v*` tag, `rules.yml`, `functions.yml`, `contracts.yml`), the PR template and the team skills.
- **`.githooks/`**: a pre-commit hook that runs `ktfmtCheck`.

## Layers and rules

- A ViewModel depends on repository interfaces only. It never imports Firebase or an implementation, so every ViewModel runs in tests with fakes.
- Firebase code lives in the `model` packages and in `photo/`. `MainActivity` is the only other place that touches Firebase, to construct the implementations.
- A screen gets its ViewModel's state as a `StateFlow` and shows an `AppError`, never an exception message.
- The validation objects (`AuthRules`, `ListingRules`, `ChatRules`, `ProfileRules`, `ReportRules`) and the calendar functions in `DateSelection.kt` are plain Kotlin, used by screens, ViewModels and repositories alike.
- New screens are composables in the navigation graph, not new activities.

## Wiring

There is no dependency injection framework. `MainActivity` constructs the implementations and `AuthViewModel`, and passes them to `AppNavHost` as interfaces; `AppNavHost` only builds the conversation's `FilePhotoStorage` itself. Some objects live for the whole process, because ViewModels outlive a rotated activity and must share them: `ConnectivityRepository`, `PhotoOutbox`, `PendingListingQueue` and `PendingProfileEditStore` in `MainActivity`'s companion, `ConfirmationJournal` and `ToolboxSyncLog` in `PolyBazaarApplication`, and the top-level `photoUploadScope` and `cardPhotoCache`. `OpenConversation` is one for the whole process too, because the messaging service reads it beside the activity. `PolyBazaarApplication` also creates the notification channels at start.

`AppNavHost` is the navigation graph. Each `composable(Routes.X)` builds the ViewModel of its screen with `viewModelFactory { initializer { ... } }` from the repositories it was given. `Routes` holds the route strings and the functions that encode their arguments. It starts on a loading route until the saved session is checked, then sends the user to Browse, to email verification or to sign-in. Browse, Map, Create listing, Inbox and Profile share the bottom bar. Three background composables in `AppNavHost`, `SyncListingOutboxWhenOnline`, `SyncProfileEditWhenOnline` and `SendQueuedPhotosWhenOnline`, host `ListingOutboxSyncViewModel`, `ProfileEditSyncViewModel` and `PhotoOutboxSenderViewModel` for a verified user. A fourth, `SignedInUserNotificationsEffect`, clears the notifications of anyone but the signed-in user, and `OpenNotificationTarget` (`NotificationTapNavigation.kt`) opens a tapped notification's target once the session is checked, if the tap is for the signed-in user: on top of the current screen, or back to its conversation when that sits right under a screen that holds no input. The Create listing form's `ListingFormViewModel` is built there too, for the whole activity, so a publish still running when the user leaves the form is reported on whichever screen they are; signing out discards it.

SonarCloud caps each function's cognitive complexity, and the graph in `AppNavHost` is the function most likely to exceed it: put new navigation logic in small functions next to it.

## Data

| Firestore collection | Holds | Written by |
|---|---|---|
| `usernames` | one document per taken username, with its owner's uid | `FirebaseAuthRepository` |
| `users` | public profiles: username, bio, photo path and USDC wallet address. The email is not stored there | `FirebaseAuthRepository`, `FirebaseProfileRepository`, `FirebaseWalletRepository` |
| `devices` (under `users/{uid}`) | the user's devices by Firebase installation id, for push | `FirebasePushDeviceRepository`; the Cloud Functions delete the ones FCM rejects |
| `blocked` (under `users/{uid}`) | the users this user blocked, one document per blocked uid, readable only by the blocker. While either of two users has blocked the other, the rules refuse new conversations, messages and booking requests between them, and accepting a request still waiting; what is already under way carries on (#642) | `FirebaseSafetyRepository` |
| `listings` | listings, with their owner, offered days, location and photo paths | `FirebaseListingRepository`; `FirebaseBookingRepository` too, since accepting a booking takes its days off `availableDates` in the same write; `functions/scripts/snapListingLocations.js` (admin SDK, once) snaps the locations saved before #479 to the grid |
| `bookings` | booking requests and their confirmations; for USDC, `payment` (state, amount, transaction) mirrors the escrow | `FirebaseBookingRepository`; only the `syncEscrow` Cloud Function writes `payment` |
| `conversations` | one per listing and renter, with the inbox preview and read times | `FirebaseChatRepository` |
| `messages` (under `conversations/{id}`) | text and photo messages | `FirebaseChatRepository` |
| `reviews` | one rating and comment per booking and author, final once written; others see it once both parties reviewed or after 7 days; `subjectRole` ("LENDER" or "RENTER") and `visible` (true once both parties reviewed, or after 7 days through an hourly job); verified users can list the visible reviews about a user, per role (#613) | `FirebaseReviewRepository`; the Cloud Functions add `subjectRole` and `visible` |
| `trustSummaries` | one per user: the count and unrounded average rating of their visible reviews as a lender and as a renter (average null when there is none) | the Cloud Functions write it; clients can only read it |
| `reports` | one user's report of another: reporter, reported user, reason ("OTHER" needs details), optional details, and optionally the conversation between them or the reported user's listing it is about. Moderators read them in the Firebase console; once filed, no client reads, changes or deletes one (#643) | `FirebaseSafetyRepository` |
| `admins` | one empty document per admin uid, notified of USDC escrow disputes (#561); no user can read or write it | `functions/scripts/add-admin.js` (admin SDK) |

| Storage path | Holds | Written by |
|---|---|---|
| `users/{uid}/profile.jpg` | profile photo | `FirebaseProfileRepository` |
| `listings/{uid}/{listingId}/images/{index}` | listing photos | `FirebaseListingRepository` |
| `conversations/{conversationId}/{messageId}.jpg` | chat photos | `FirebaseChatRepository` |

Every collection and path needs a rule in `firestore.rules` or `storage.rules`, tested in `rules-tests/`. Only a verified user (an EPFL email that has been verified) may read listings, bookings, conversations, other users' profiles and Storage files, or create listings, bookings, conversations, messages and devices.

## Offline

- **Firestore** keeps its default on-device cache: reads come from the cache when offline, and writes are queued and sent when the connection returns. Booking requests, withdrawals, cancellations, declines and confirmations, the two escrow answers that move no money (`requestRefund`, `confirmSatisfied`), and text messages, are queued without waiting for the server, and a later refusal arrives through an `onWriteFailure` callback. Accepting a booking and sending a photo wait for the server. `ObservedListing.NotCached` marks a listing the cache doesn't have, because the cache alone can't tell that it was deleted.
- **Listing outbox:** a listing created offline goes to `PendingListingQueue` as a draft, with copies of its photos, under an id from `ListingRepository.newListingId`. A pause, resume or delete made offline goes there too, as one `PendingListingChange` per listing: a later pause or resume wins, and a delete replaces everything. Once online, `ListingOutboxSyncViewModel` publishes each draft under its id, so a retry can't duplicate it, and saves each change, dropping one whose listing was deleted elsewhere. A draft without a photo, saved before every listing needed one, is removed, and an edit without one is dropped, its pause or resume still saved. A draft the security rules or `ListingRules` refuse is marked refused on the device and never tried again, and the photos an earlier attempt uploaded are deleted; the Toolbox shows it as refused for the user to delete (#714). A refusal that comes after the user signed out during the publish is not one: `publishListing` answers `UNAUTHENTICATED` then, and the draft is tried again.
- **Chat photos:** a photo sent offline waits in `PhotoOutbox` and `PhotoOutboxSenderViewModel` sends it once online. Online, the message is written first with its photo pending, then uploaded in `photoUploadScope`, so leaving the conversation doesn't cancel the upload.
- **Profile photo:** Storage can't serve a photo offline, so `ProfilePhotoCache` keeps the last downloaded photo of the signed-in user on the device. `ProfileViewModel` shows it at once, and offline, until a new download replaces it.
- **Profile edits:** an edit saved offline is kept on the device by `PendingProfileEditStore`, at most one per user with a copy of its new photo, and shown on the profile until it is sent. Once online, `ProfileEditSyncViewModel` saves the signed-in user's edit, which wins over changes made elsewhere, and removes it; one that fails stays until the connection returns or the user signs in again. While an edit is kept, a save on Edit profile is kept too, replacing it even online, so a kept edit being sent never lands after the newer one. A photo upload given up on is cancelled, so an older photo never lands after a newer one.
- **Booking confirmations:** `ConfirmationJournal` records each handover or return confirmation until the server has it, so one made offline is recovered after the app closes, or reported as `CONFIRMATION_NOT_SAVED`.
- **Toolbox:** `ListingRepository.getMyListings` says whether the listings came from the cache. `ToolboxSyncLog` records when the Toolbox last loaded from the server, per user. Offline the Toolbox shows that time, and asks to connect once when it never loaded, since the cache may then hold only some listings.
- **Signed-in user:** `ViewerCache` reads the user once per screen, because every `AuthRepository.getCurrentUser` call also writes the profile document. A user whose session check fails offline stays signed in.
- **Connectivity:** `ConnectivityRepository.isOnline` decides when the listing form saves a draft, the listing detail queues a change and Edit profile keeps an edit on the device, and starts the background senders. Browse, Map and the Toolbox reload when it comes back while they are shown (`onBackOnline`), as their reload on resume may have answered from the cache. `AppNavHost` shows the offline banner on every screen while `isOnline` is false.

## Errors

`AppError` lists the failures a user can be told about. `Throwable.toAppError()` maps Firebase and network exceptions to one, and `AppException` carries one through code that throws. `attempt { }` runs a call and returns a `Result`, still letting the caller's own cancellation through. In `error/ui`, `AppError.message()` picks the localized text from `errors.xml`.

## Tests

- **`app/src/test/`**: JUnit, Robolectric and Compose UI tests, run by `./gradlew check`. Gradle moves them into the `testDebug` source set, because Robolectric runs in debug only, so one class runs with `./gradlew testDebugUnitTest --tests '*NameTest'`. `AppNavHostTest` and `EndToEndFlowTest` drive the whole navigation graph with fakes; `EndToEndFlowTest` also books in USDC, pays and releases the escrow with a fake wallet and a fake chain.
- **`app/src/sharedTest/`**: fakes shared by the unit and instrumented tests, such as `FakeListingRepository`, and `InMemoryBackend`, an in-memory `AuthRepository` and `ProfileRepository`. `ktfmtCheck` covers it through its own task.
- **`app/src/androidTest/`**: Kaspresso tests on an emulator, with page objects in `screens/` and the base class `PolyBazaarTestCase`, and `ListingsMapTest` for the real Google map. Run by `./gradlew connectedCheck`.
- **`rules-tests/`**: `firestore.test.js` and `storage.test.js` on the Firestore and Storage emulators.
- **`functions/test/`**: unit tests, and tests on the Firestore emulator.

## Glossary

- **Listing**: something offered on the marketplace, either an item (`ItemListing`) or a skill (`ServiceListing`), priced per day.
- **Lender** or **owner**: the user who created a listing (`ownerUid`, or `lenderUid` on bookings and conversations).
- **Renter**: a user who messages about or books someone else's listing.
- **Viewer**: the signed-in user, as a screen sees them.
- **Verified**: signed up with an EPFL email and clicked the verification link. Only verified users publish, book and message.
- **Toolbox**: the owner's own listings, shown on their Profile tab.
- **Paused**: hidden by its owner from Browse, the map and their public profile, but still in their Toolbox (`isPaused`). The rules refuse new bookings and conversations on it.
- **Deleted**: a listing whose document is gone. Its conversations stay and show it as deleted.
- **Draft**: a listing created offline and kept in `PendingListingQueue` until it is published.
- **Booking**: a renter's request for some days of a listing, which need not follow each other. `BookingStatus` goes from `REQUESTED` to `CONFIRMED` when the owner accepts, which also declines the overlapping requests and takes the days off the listing, to `DECLINED` when the owner declines it or saves the listing without one of its days (`ListingFormViewModel`, after asking), or to `CANCELLED`. Either party can cancel a `CONFIRMED` booking until the handover is notified. A confirmed booking then moves through the `ConfirmationAction`s: the lender notifies the handover, the renter confirms it, the renter notifies the return, and the lender confirms it. An item is priced per day; a service per hour, with the `hoursPerDay` booked on each day (1 to `MAX_HOURS_PER_DAY`, #692), so the price is paid `Booking.billedUnits` times. A service booked before has none and counts one hour a day.
- **Payment method**: how the renter pays a booking, chosen on the request (`PaymentMethod`). `CASH`, the default, is settled outside the app. `USDC` goes through the RentalEscrow contract (`contracts/`) at the `agreedPrice` for each of the `billedUnits`, 1 USDC for each CHF (`Booking.escrowTotal`, and `expectedAmount` in `functions/src/escrow.js`). Its `payment` (`EscrowPayment`, written only by the `syncEscrow` Cloud Function) mirrors the escrow: the lender can't notify the handover until it is `FUNDED` or `RELEASED` (`Booking.awaitsPayment`, `isPaidOrCash` in the rules), and a `FUNDED` booking can't be cancelled until the lender refunds it. `EscrowConfig.IS_USDC_OFFERED` turns the choice on, now that the renter can pay (#559) and both users can settle (#560) from the app.
- **Escrow answers**: how a funded USDC booking is settled. Each party can give up their own side onchain: the renter's "Satisfied" releases the money to the lender, the lender's "Refund" pays the renter back. The other two answers move no money and stay on the booking: the renter's `renterRefundRequested` (at any step) and the lender's `lenderSatisfied` (once the item is back), written only on a `CONFIRMED`, `FUNDED` booking (`isEscrowAnswer` in the rules). Both together are a dispute (`Booking.isDisputed`) that an admin settles. If nobody settles, the admins are asked after the `settleDeadline`, `SETTLE_DAYS_AFTER_RENTAL` days after the last booked day.
- **Withdrawn request**: a request its renter took back while it waited for an answer (#400). Withdrawing deletes the booking document, so only a `CONFIRMED` booking is ever `CANCELLED`, and the lender hears of it through `onBookingDeleted`. Accepting a request reads it again in its transaction and reports one withdrawn meanwhile as `BookingWithdrawnException`.
- **Campus**: EPFL or UNIL, where the map centres and Browse measures distances from when the user doesn't share their location.

## Decisions

- Dependencies are wired by hand in `MainActivity`; there is no DI framework.
- Screens show an `AppError`, never a raw exception message (#135).
- Photos are compressed to JPEG before upload (#136, #288).
- The security rules are tested on the emulator in `rules-tests/`, and the Storage rules accept only images up to 10 MB (#157).
- The signed-in user lookup, `ViewerCache`, is shared by the listing detail and the booking request (#359).
- Listing drafts made offline are published under the id they got on the device (#411, #428, #429).
- Pauses and deletes made offline are kept beside the drafts, merged into one change per listing (#482).
- Chat photos sent offline are kept in an outbox and sent when back online (#431, #432).
- Booking confirmations are recovered after the app closes, through `ConfirmationJournal` (#448).
- Push notifications target Firebase installation ids, not registration tokens (#458).
- The Cloud Functions send data-only messages and the app writes each notification's words, so the copy stays in `strings.xml` and the app controls the tap target (#453).
- Cloud Functions run in `europe-west1`, inside the Firestore database's `eur3` region (#464).
- The fakes live in `sharedTest/` so the unit and instrumented tests share them (#291).
- A listing's location is stored snapped to a 0.005° grid, about 500 m, and the security rules check it; points saved on the earlier 0.02° grid still pass (#23, #666). They are not re-snapped: their real spot can be up to about 1.4 km away, but the 500 m circle and text are shown for them too, since the listings saved before the change are test data.
