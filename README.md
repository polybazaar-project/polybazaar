<!-- Co-authored-by: Claude Code (Claude Opus 5.5) -->
<!-- Co-authored-by: Copilot (GPT-6.1 Terra) -->
# PolyBazaar

PolyBazaar is a peer-to-peer marketplace for students to rent items and offer skills.
It helps students avoid paying full price for things they only need temporarily.
Verified students can browse listings, message owners, book days and review each other.

## Architecture

The Android app is written in Kotlin with Jetpack Compose and uses MVVM, split by
feature under `app/src/main/java/com/android/polybazaar/`. Features typically have `ui/`
composables, `viewmodel/` state and actions, and `model/` data and repository
interfaces and implementations. ViewModels depend on interfaces, not Firebase.
`MainActivity` constructs the repositories and `AppNavHost` connects the screens.

Key features include `auth/`, `browse/`, `listing/`, `map/`, `chat/`, `booking/`,
`review/`, `profile/`, `toolbox/`, `wallet/`, `safety/` and `notification/`.
Firebase Auth handles accounts; Firestore stores marketplace data; Cloud Storage
holds photos; and Cloud Messaging delivers notifications. Cloud Functions send
notifications, maintain review visibility and trust summaries, and synchronize
USDC escrow data. Google Maps and location services power the map.

Firestore caches reads and queues writes offline. The app also keeps local queues
for work Firestore cannot hold, including listing drafts, photo messages and profile
edits; these sync when connectivity returns. See [ARCHITECTURE.md](ARCHITECTURE.md)
for the [architecture diagram](ARCHITECTURE.md#diagram), wiring, feature map and
offline details.

## Setup and run

### Prerequisites

- **JDK 21**, used by CI and the Firebase emulators. Set `JAVA_HOME` to it and
  select it as Android Studio's Gradle JDK under **Settings > Build, Execution,
  Deployment > Build Tools > Gradle**.
- **Android Studio Quail 2 (2026.1.2) or newer**, compatible with the project's
  Android Gradle Plugin 9.3. Install Android SDK Platform 37 and SDK Build Tools
  36.0.0 through SDK Manager. The Gradle wrapper supplies Gradle 9.5.0.
- An Android device running API 28 or newer, or an emulator. CI uses an API 34
  Google APIs emulator.
- **Node.js 22 and npm** for the rules and Cloud Functions tests.
- Internet access and the team's Firebase configuration. Creating an account
  requires an EPFL email address and email verification.

### Configure the project

1. Clone the repository and open its root in Android Studio:
   ```sh
   git clone https://github.com/polybazaar-project/polybazaar.git
   cd polybazaar
   ```
2. Obtain `google-services.json` from a teammate and put it at
   `app/google-services.json`. It connects the app to the team's Firebase project;
   it is required to build and must not be committed.
3. In the root `local.properties`, keep Android Studio's `sdk.dir` line and add
   these keys, obtained from a teammate:
   ```properties
   MAPS_API_KEY=your_maps_key
   GEOCODING_API_KEY=your_geocoding_key
   ```
   Do not commit this file or the keys. Both are optional for building:
   without the Maps key, map tiles are blank; without the Geocoding key,
   off-campus town-name suggestions are unavailable.
4. Sync Gradle, start an emulator or connect a device, select the `app` run
   configuration, and press **Run**. Alternatively, run `./gradlew installDebug`
   with one device connected, then open PolyBazaar on it.

The app uses the configured Firebase project; the Firebase emulators below are
for tests and are not automatically used by the app.

## Commands

Run these from the repository root in a POSIX shell. On Windows, use `gradlew.bat`
in place of `./gradlew`; for the npm commands, change into each directory and run
`npm ci` and `npm test` separately.

| Purpose | Command |
|---|---|
| Build and lint | `./gradlew assemble lint` |
| Format / check formatting | `./gradlew ktfmtFormat` / `./gradlew ktfmtCheck` |
| Unit tests and checks | `./gradlew check` |
| One unit test class | `./gradlew testDebugUnitTest --tests '*NameTest'` |
| Instrumented tests | `./gradlew connectedCheck` |
| Coverage report | `./gradlew jacocoTestReport` |
| Firestore and Storage rules tests | `(cd rules-tests && npm ci && npm test)` |
| Cloud Functions tests | `(cd functions && npm ci && npm test)` |

Instrumented tests require a running Android emulator or connected device. The
rules command starts the Firestore and Storage emulators on ports 8080 and 9199;
the Functions command starts the Firestore emulator on port 8080. Both commands
download the Firebase CLI and emulators if needed, use the `demo-polybazaar`
project, and stop the emulators when the tests finish. Keep the required ports
free and use JDK 21. For Functions tests without an emulator, run
`(cd functions && npm ci && npm run test:unit)`.

## Contributing

- Use `feature/<name>`, `fix/<name>`, `chore/<name>`, `ci/<name>` or
  `docs/<name>` branches; never push to `main`. Write small imperative
  Conventional Commits, for example `fix(booking): handle a declined request`.
- Open one draft PR per task, assign yourself, and fill in the
  [PR template](.github/pull_request_template.md). Describe the change and its
  validation; add screenshots for UI changes and acknowledge AI use.
- Review in English using the [code review checklist](.github/skills/code-review/SKILL.md).
  Mark the PR ready when checks pass; at least one teammate must approve it.
- Before completion, verify the behavior and tests, run `./gradlew ktfmtCheck`
  and `./gradlew check`, ensure CI is green, update `ARCHITECTURE.md` if needed,
  and resolve or justify SonarCloud issues on new code.
- Follow [AGENTS.md](AGENTS.md) for team and agent rules. Agents must add their
  file-header sign-off and be acknowledged in the PR; contributors remain
  responsible for the result. Use the team's
  [open-pull-request](.github/skills/open-pull-request/SKILL.md) skill for PRs.
- To release, tag a commit of `main` whose CI run is green, for example
  `git tag v1.0 origin/main && git push origin v1.0`. The
  [Release APK workflow](.github/workflows/release.yml) builds the release APK and
  publishes it as a GitHub Release.

## Links

- [Architecture diagram](ARCHITECTURE.md#diagram)
- [The USDC escrow, step by step](docs/escrow-demo.md), and [how to try it](docs/escrow-try-it.md) with two test wallets
- [Project wiki](https://github.com/polybazaar-project/polybazaar/wiki/Polybazaar)
- [M3 Figma](https://www.figma.com/design/5WyEFDFshZLuh7it68GgN3/M3)
- [Latest release APK](https://github.com/polybazaar-project/polybazaar/releases/latest):
  download `polybazaar-v<version>.apk` from the release's assets and open it on an
  Android phone, allowing installs from that source when asked. Uninstall an older
  release first: each release is signed with a different key.

## Cloud Functions
See [Commands](#commands) for Cloud Functions tests.

`syncEscrow` reads the deployed `RentalEscrow` (see `contracts/README.md`). Set its address in `functions/.env`, which Firebase loads at deploy time; it is a public address, not a secret:

```sh
ESCROW_ADDRESS=0x…            # the deployed RentalEscrow, the same as EscrowConfig.ESCROW_ADDRESS in the app
ARC_RPC_URL=https://rpc.testnet.arc.io   # optional, this is the default
```

Without `ESCROW_ADDRESS`, `syncEscrow` refuses every call with "The escrow isn't deployed yet".

Deploying needs the project on the Blaze plan and owner access. firebase-tools loads the functions to find them, so install them first: `(cd functions && npm ci) && npx firebase-tools@15.37.0 deploy --only functions`, from the repo root. That firebase-tools is newer than the one `rules-tests/` pins, which cannot load firebase-functions v7. The first deploy asks for a cleanup policy for old container images; accept it. CI runs the tests but never deploys.

After the first deploy of `onReviewCreated` and `revealReviewsAfterDelay`, tag the reviews written before them, once. The script uses your own Google account, no key file; `--dry-run` prints what it would change and writes nothing:

```sh
gcloud auth application-default login
(cd functions && node scripts/backfillReviews.js --project polybazaar-63962 --dry-run)
(cd functions && node scripts/backfillReviews.js --project polybazaar-63962)
```

It is safe to run again: a second run tags and shows nothing, and only counts again the reviews it can't tag (booking gone).

After the first deploy of `onReviewUpdated`, write the average ratings of the users whose reviews were already visible, once. Same account and `--dry-run` as above:

```sh
gcloud auth application-default login
(cd functions && node scripts/backfillTrustSummaries.js --project polybazaar-63962 --dry-run)
(cd functions && node scripts/backfillTrustSummaries.js --project polybazaar-63962)
```

It is safe to run again: a second run writes nothing.

Listings saved before #479 still store the exact point their lender picked. Snap them to the app's 0.02° grid once, keeping each location's name (#524). Same account and `--dry-run` as above:

```sh
gcloud auth application-default login
(cd functions && node scripts/snapListingLocations.js --project polybazaar-63962 --dry-run)
(cd functions && node scripts/snapListingLocations.js --project polybazaar-63962)
```

It is safe to run again: a second run writes nothing. It also counts the locations it can't read and the listings edited while it ran, and leaves both as they are; run it again for the second.
