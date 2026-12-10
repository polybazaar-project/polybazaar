<!-- Co-authored-by: Claude Code (Claude Opus 5.5) -->
# PolyBazaar

### Pitch
Students always pay full price for things they'll only need once, some tools, an interview suit, because there's no easy way to find that item or skill around them. 

This hits hardest for students living away from home for the first time, without their own tools, or social circle to help them. 

PolyBazaar solves this with a peer-to-peer marketplace for verified student: rent out things you own or list a skill you're good at, then browse, chat, book, and review it all in one app. 

The insight is simple: a campus already has a trust-friendly community sitting on idle stuff and talent, it just needs a connective layer. 

Built for students like Maya, a PhD student who'd rent out her 3D printer between projects, and James, a freshman who needs a suit for one interview and help with an algebra problem set, and would rather pay a fellow student than a store or an agency.

### Split-app model
Backend server (Firebase) handles storing accounts, listings, and transactions, with cloud storage holding item images. A maps/geolocation API (Google Map) powers the live map of nearby tools and services, and a push notification service delivers chat and booking alerts to the mobile app.

### Multi-user support
Users sign up and log in with a username/password, verifying their university email as well. Each account is one profile that can act as both lender and renter, with the server tracking listings, transactions, and verification status across devices. We'll let the payment be handled by the users. In case of damaged, the lender define before hand an amount needed to be paid to compensate the broken item.

### Sensor use
GPS powers the live map of nearby tools and specialized services. The camera is used to photograph items for listings.

### Offline use
Users can access their toolbox (owned and currently rented items), profile details, and transaction history, without connection. Users can also draft posts, messages, and change their profile, the changes will be synced when connection is retrieved.

### Cloud Functions
`functions/` holds the Cloud Functions (Node 22): they send push notifications, tag each new review with its subject's role and whether others may see it, and keep each user's number of visible reviews and average rating as a lender and as a renter in `trustSummaries`. An hourly job (`revealReviewsAfterDelay`) also shows a review 7 days after it was written, even if the other party never reviews back. The `syncEscrow` callable copies a USDC booking's escrow from the chain into the booking's `payment`. Their tests start the Firestore emulator, which needs Java 21 or later:

```sh
cd functions && npm ci && npm test
```

`npm run test:unit` runs only the payload, booking, escrow, review, review age and trust summary tests, with no emulator.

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
