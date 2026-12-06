<!-- Co-authored-by: Claude Code (Claude Opus 5.5) -->
# Smart contracts

`RentalEscrow` holds the rental price of a booking paid in USDC until the renter and the lender settle it (#554). Paying cash stays the default in the app; the escrow is the safer option.

| Who | Calls | Effect |
|---|---|---|
| Renter | `deposit(bookingId, lender, amount)` after `approve` | The price waits in the escrow. |
| Renter | `release(bookingId)` ("Satisfied") | The lender is paid. |
| Lender | `refund(bookingId, renter)` ("Refund") | The renter is paid back. |
| Admin | `resolve(bookingId, renter, payLender)` | Settles a dispute, paying the lender or the renter. |

`bookingId` is `keccak256` of the Firestore booking id. An escrow is stored under `keyOf(bookingId, renter)`, not the booking id alone: the id is public as soon as a deposit is in the mempool, and keyed by the booking alone a stranger could front-run the renter with a 1-unit deposit and block that booking for good. Disagreements and the 3-day deadline are tracked by the app, which notifies the admins (#561).

USDC's issuer can block an address, and a transfer to a blocked address reverts. If the lender's wallet is blocked, `release` and `resolve(…, true)` fail and only a refund to the renter works (the lender's `refund`, or the admin's `resolve(…, false)`); if both wallets are blocked, the money stays in the escrow. This only happens to a wallet blocked for a reason such as sanctions, so the contract doesn't work around it, but it is part of what paying in USDC means.

## Traceability

Where each part of the contract lives in the app, so a payment can be followed from the screen to the chain and back. Keep this table and the `@custom:app` tags in `src/RentalEscrow.sol` up to date in every PR that touches the escrow. Only this folder is on `main` so far: the app and functions code a row names arrives with the PR in its Status column, and that PR sets the row to merged.

| Contract | App | Issue | Status |
|---|---|---|---|
| `RentalEscrow` deployment (token, admin) | `contracts/script/DeployRentalEscrow.s.sol`; the address goes in `EscrowConfig.ESCROW_ADDRESS` (`booking/model/EscrowConfig.kt`); `EscrowConfig.IS_USDC_OFFERED` turns the USDC choice on once renters can pay from the app | #555, #559 | script in this PR, `EscrowConfig` planned in #565 |
| Paying in USDC at all | `PaymentMethod` on `Booking`; the cash / USDC choice on the request screen (`BookingRequestScreen.kt`, `BookingRequestViewModel.selectPaymentMethod`) | #557 | planned in #565 |
| `State` | `EscrowState` in `booking/model/Booking.kt`; `bookings/{id}.payment.state` | #557 | planned in #565 |
| `deposit` amount | `Booking.escrowTotal` (agreed price × days), `agreedPrice` checked by `validPayment` in `firestore.rules` | #557 | planned in #565 |
| `deposit` | Pay card, renter's wallet via WalletConnect | #558, #559 | planned: wallet in #572, #574; Pay card not in a PR yet |
| `escrows()` | `syncEscrow` callable (`functions/index.js`) → `syncEscrowPayment` (`functions/src/escrowSync.js`) writes `bookings/{id}.payment` (`state`, `amount`, `txHash`); `functions/src/chain.js` reads it | #559 | planned in #566 |
| `bytes32 bookingId`, `keyOf` | `escrowKey()` in `functions/src/escrow.js`: `keyOf(keccak256 of the Firestore id, the renter's wallet)` | #559 | planned in #566 |
| `deposit` amount check | `expectedAmount()` and `paymentFromEscrow()` in `functions/src/escrow.js`: the price, the renter's and the lender's `users/{uid}.walletAddress` | #558, #559 | planned in #566 (checks), #572 (`walletAddress`) |
| Funded escrow | `isPaidOrCash` (no handover before payment) and `isCancel` (no cancel while funded) in `firestore.rules` | #557 | planned in #565 |
| `release` / `Released` | Renter's "Satisfied" | #560 | planned: the onchain button isn't in a PR yet (needs the wallet, #574) |
| `refund` / `Refunded` | Lender's "Refund" | #560 | planned: the onchain button isn't in a PR yet (needs the wallet, #574) |
| Answers that move no money | `renterRefundRequested` (renter's "Refund") and `lenderSatisfied` (lender's "Satisfied") on the booking, `isEscrowAnswer` in `firestore.rules`, `Booking.isDisputed` when both are set | #560 | planned in #567 |
| `admin` | The admin's wallet key, used only by `functions/scripts/resolve-dispute.js` (`ADMIN_PRIVATE_KEY`, never committed). The people notified are `admins/{uid}` in Firestore, added with `functions/scripts/add-admin.js` | #561 | planned in #568, #569 |
| `resolve` | `notifyDispute` (on a dispute) and `checkEscrowDeadlines` (daily, 3 days after the rental) in `functions/src/adminNotify.js` notify the admins, who see `PushNotification.EscrowDispute` in the app; `functions/scripts/resolve-dispute.js` calls `resolve` and then mirrors the result | #561 | planned in #568, #569 |

## Build and test

Install [Foundry](https://getfoundry.sh), then from this folder:

```sh
git submodule update --init   # forge-std
forge fmt --check
forge test
```

## Deployed on Arc testnet

The current version, with the renter in the key (`keyOf`), deployed on 2026-12-06:

| | |
|---|---|
| `RentalEscrow` | `0xc33e832ed8e1afdf157672e84736a58868d8371b` |
| Deployment transaction | `0x1f1885b2891c2f337dc207bd898846638ae250f74994bb93738ae707395afa89` |
| Token | USDC, `0x3600000000000000000000000000000000000000` |
| Admin | `0xB4Fa236625AbF3b98DFe087963593827D16Ec7E7` (a testnet-only wallet) |

It was deployed through Arc Studio's testnet deployer, so the transaction's sender is not one of our wallets. That changes nothing: the contract has no owner, and `token` and `admin` are fixed by the constructor. Checked after deploying: `token()` and `admin()` return the values above, and the code at the address is the same as `src/RentalEscrow.sol` built here (solc 0.8.30, Cancun, no optimizer), apart from the metadata hash at the end, which depends on the file's path. A live deposit on this version is still to be done.

The first version, from before `keyOf` (one escrow per booking id), is at `0xE0F6baF5C0Bf2C561C3fab5566f1E7169FdaE38F` (transaction `0x37b8e2ea…3f75ea7cc`). Nothing uses it any more. A 0.01 USDC `deposit` (`0x7f8c5638…88b43bf`) and the admin's `resolve` refunding it (`0xdb27c392…0e662e9b`) were checked on it live, with the escrow's balance back to 0.

## Deploy on Arc testnet

Values from the [Arc docs](https://docs.arc.io/arc/references/connect-to-arc):

| | |
|---|---|
| Chain id | 5042002 |
| RPC | `https://rpc.testnet.arc.io` |
| Explorer | `https://explorer.testnet.arc.io` |
| USDC (ERC-20 interface, 6 decimals) | `0x3600000000000000000000000000000000000000` |
| Test USDC faucet | `https://faucet.circle.com` |

USDC is also Arc's gas token (18 decimals natively, 6 through the ERC-20 interface the escrow uses), so the deployer needs test USDC. Keep the deployer key out of git: pass it from the environment.

```sh
export TOKEN=0x3600000000000000000000000000000000000000
export ADMIN=<the admin's wallet address>
forge script script/DeployRentalEscrow.s.sol \
  --rpc-url https://rpc.testnet.arc.io \
  --private-key "$DEPLOYER_KEY" --broadcast
```

The token and the admin can't be changed after deploying. To use a mock CHF stablecoin instead of USDC, or another admin (a multisig once there are several admins), deploy a new escrow and update this table, `EscrowConfig.ESCROW_ADDRESS` and the functions' `ESCROW_ADDRESS`.
