<!-- Co-authored-by: Claude Code (Claude Opus 5.5) -->
# How the app reaches the user's wallet (USDC escrow, #554)

**Status:** decided on 2026-12-04: option A (see [Decision](#decision)). This page records both
options as measured on 2026-12-02/03, so the choice can be revisited with the same facts.

## Context

Story #554 (E4 Booking) lets a renter pay in USDC through an escrow instead of cash. Cash stays the
default.

- The `RentalEscrow` contract (`contracts/src/RentalEscrow.sol`, #562) is deployed on Arc testnet at
  `0xc33E832Ed8e1aFdF157672E84736A58868d8371B` (redeployed on 2026-12-06 with the renter in the
  escrow's key). A live deposit and refund were tested on the first deployment.
- The renter deposits, the renter's "Satisfied" releases to the lender, the lender's "Refund"
  refunds the renter, and an admin resolves disputes.
- Users own their wallets (MetaMask etc.); the app never holds keys. A custodial option may come
  later.

What is left is the app side of #558 (connect a wallet) and #559/#560 (send the deposit, release
and refund transactions). Both options below use the user's own wallet; they differ in **where the
web3 code runs**.

## Option A: WalletConnect SDK in the app (Reown AppKit)

The app embeds Reown AppKit 1.6.18 (WalletConnect). An in-app sheet lists wallets, the user
approves the connection in their wallet app, and the app sends `eth_sendTransaction` requests that
the wallet signs.

Tried in draft PR #574 (branch `feature/wallet-connect-button`).

**Measured costs**

| | `main` | with AppKit |
|---|---|---|
| Release APK (R8, all ABIs) | 7.2 MB | 34.7 MB (about 4.8×) |
| Code (dex, uncompressed) | 5.7 MB | 10.2 MB |
| Native libraries | 0 | 21.7 MB (SQLCipher, 4 ABIs) |
| Debug APK | 75.2 MB | 132.8 MB |

A phone installing from a Play Store bundle gets one ABI, so roughly 19 MB (about 2.6×). Keeping
only `arm64-v8a` and `x86_64` would bring the APK to about 25 MB.

**Other effects found while integrating**

- **Release build broken:** AppKit pulls in Bouncy Castle 1.84, which ships Java 25 classes
  (`META-INF/versions/25`). The Compose compiler's `produceReleaseComposeMapping` can't read them
  ("Unsupported class file major version 69"). It needs `includeComposeMappingFile = false` or
  an older Bouncy Castle.
- **JaCoCo:** 0.8.11 can't instrument those classes either, so `assembleDebug` failed until
  JaCoCo was upgraded to 0.8.16.
- **JitPack:** three of AppKit's dependencies are only on JitPack. #574 adds it, restricted to those
  groups.
- **Backup rules:** WalletConnect stores its session in databases and preferences encrypted with
  Android Keystore keys, which are not backed up. The manifest has to replace Reown's backup rules
  with ours plus their exclusions, or a restored phone fails to start WalletConnect.
- **SonarCloud:** the SDK can't start in unit tests (it opens a network relay). Keeping new-code
  coverage at 90% needs a small coverage exclusion for the SDK calls (`ReownAppKitApi`, stashed
  locally as "#574 option 2").
- **UI:** AppKit 1.6.18 only ships navigation-graph builders using Compose Material 1 bottom sheets,
  which need their own `NavHost`.

**Benefits:** the smoothest flow (choose a wallet inside the app, approve, come back), and the app
receives the transaction hash directly.

## Option B: web3 outside the APK (address field + hosted pay page)

- **Wallet address:** the user pastes it on their profile or scans their wallet's QR code. Saving,
  validation and the lock while a booking is funded already exist (#572), unchanged.
- **Paying and answering:** for the deposit, "Satisfied" and "Refund", the app opens a small page
  hosted on Firebase Hosting, for example `…/pay?booking=<id>`. The page uses viem with the
  wallet's own browser (MetaMask's in-app browser) or WalletConnect's web modal to sign the
  transactions.
- **Back in the app:** the backend reads the escrow from the chain by booking id (`syncEscrow`,
  #566, already reads `escrows(bookingId)`), so the app needs only a "Check payment" action.

**Costs:** 0 MB added to the APK and no new Android dependencies. The repo gains a small web
page, which needs its own build, tests, Firebase Hosting rules and CI. It reuses the Node and viem
code of `functions/`.

**Downsides:** the user switches to the wallet or browser and back. The page has to identify the
booking and its user safely, for example with Firebase Auth on the page or a short-lived signed
link. `syncEscrow` currently expects a transaction hash, so it would accept a call without one and
read the escrow directly.

## Comparison

| | A: AppKit in the app | B: address + pay page |
|---|---|---|
| APK size | +27.5 MB release (+12 MB per install) | none |
| New Android dependencies | AppKit, JitPack, newer JaCoCo | none |
| Release build | needs a workaround | unchanged |
| User flow | in-app wallet picker | switch to wallet or browser and back |
| Who holds the keys | the user's wallet | the user's wallet |
| New code to maintain | wrapper, backup rules, coverage exclusion | web page with its own CI |
| Reuses | | `functions/` viem code, #572 address model |

## What doesn't depend on the choice

Ready to review either way:

- #562 contract, #565 cash or USDC on the booking, #566 escrow sync, #567 stored answers,
  #568 admin disputes, #569 admin notification in the app.
- #572 wallet address model (both options save the address there).

Depends on the choice:

- #574 (option A): chosen, continued (see Decision).
- #559 Pay card and #560 part 2: written for whichever option is chosen.

## Decision

**Option A**, decided on 2026-12-04.

- **Why:** the in-app flow (pick a wallet, approve, come back to the booking) is much simpler for
  the user than switching to a browser page and back, and the app gets the transaction hash
  directly. The added size (about 19 MB per install from a Play bundle) was judged acceptable.
- **Consequences:** #574 continues: the release build keeps `includeComposeMappingFile = false`
  for the Bouncy Castle issue above, the SDK calls sit behind `AppKitApi` with only
  `ReownAppKitApi` excluded from coverage, and #559/#560 send their transactions through AppKit.
- **Revisit if:** the APK size becomes a problem (try ABI splits first), or AppKit fixes the
  Java 25 classes so the workaround can go.
