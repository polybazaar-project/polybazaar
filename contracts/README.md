<!-- Co-authored-by: Claude Code (Claude Opus 5.5) -->
# Smart contracts

`RentalEscrow` holds the rental price of a booking paid in USDC until the renter and the lender settle it (#554). Paying cash stays the default in the app; the escrow is the safer option.

| Who | Calls | Effect |
|---|---|---|
| Renter | `deposit(bookingId, lender, amount)` after `approve` | The price waits in the escrow. |
| Renter | `release(bookingId)` ("Satisfied") | The lender is paid. |
| Lender | `refund(bookingId)` ("Refund") | The renter is paid back. |
| Admin | `resolve(bookingId, payLender)` | Settles a dispute, paying the lender or the renter. |

`bookingId` is `keccak256` of the Firestore booking id. Disagreements and the 3-day deadline are tracked by the app, which notifies the admins (#561).

## Traceability

Where each part of the contract lives in the app, so a payment can be followed from the screen to the chain and back. Keep this table and the `@custom:app` tags in `src/RentalEscrow.sol` up to date in every PR that touches the escrow.

| Contract | App | Issue |
|---|---|---|
| `RentalEscrow` deployment (token, admin) | `contracts/script/DeployRentalEscrow.s.sol`; the address goes in `EscrowConfig.ESCROW_ADDRESS` (`booking/model/EscrowConfig.kt`), which turns the USDC choice on | #555, #559 |
| Paying in USDC at all | `PaymentMethod` on `Booking`; the cash / USDC choice on the request screen (`BookingRequestScreen.kt`, `BookingRequestViewModel.selectPaymentMethod`) | #557 |
| `State` | `EscrowState` in `booking/model/Booking.kt`; `bookings/{id}.payment.state` | #557 |
| `deposit` amount | `Booking.escrowTotal` (agreed price × days), `agreedPrice` checked by `validPayment` in `firestore.rules` | #557 |
| `deposit` | Pay card, renter's wallet via WalletConnect | #558, #559 |
| `escrows()` | `syncEscrow` callable (`functions/index.js`) → `syncEscrowPayment` (`functions/src/escrowSync.js`) writes `bookings/{id}.payment` (`state`, `amount`, `txHash`); `functions/src/chain.js` reads it | #559 |
| `bytes32 bookingId` | `escrowKey()` in `functions/src/escrow.js`: keccak256 of the Firestore id | #559 |
| `deposit` amount check | `expectedAmount()` and `paymentFromEscrow()` in `functions/src/escrow.js`: the price, the renter's and the lender's `users/{uid}.walletAddress` | #558, #559 |
| Funded escrow | `isPaidOrCash` (no handover before payment) and `isCancel` (no cancel while funded) in `firestore.rules` | #557 |
| `release` / `Released` | Renter's "Satisfied" | #560 |
| `refund` / `Refunded` | Lender's "Refund" | #560 |
| Answers that move no money | `renterRefundRequested` (renter's "Refund") and `lenderSatisfied` (lender's "Satisfied") on the booking, `isEscrowAnswer` in `firestore.rules`, `Booking.isDisputed` when both are set | #560 |
| `admin` | The admin's wallet key, used only by `functions/scripts/resolve-dispute.js` (`ADMIN_PRIVATE_KEY`, never committed). The people notified are `admins/{uid}` in Firestore, added with `functions/scripts/add-admin.js` | #561 |
| `resolve` | `notifyDispute` (on a dispute) and `checkEscrowDeadlines` (daily, 3 days after the rental) in `functions/src/adminNotify.js` notify the admins, who see `PushNotification.EscrowDispute` in the app; `functions/scripts/resolve-dispute.js` calls `resolve` and then mirrors the result | #561 |

## Build and test

Install [Foundry](https://getfoundry.sh), then from this folder:

```sh
git submodule update --init   # forge-std
forge fmt --check
forge test
```

## Deploy on Arc testnet

Check these values against the [Arc docs](https://docs.arc.network) before deploying:

| | |
|---|---|
| Chain id | 5042002 |
| RPC | `https://rpc.testnet.arc.network` |
| Explorer | `https://testnet.arcscan.app` |
| USDC (ERC-20 interface, 6 decimals) | `0x3600000000000000000000000000000000000000` |
| Test USDC faucet | `https://faucet.circle.com` |

USDC is also Arc's gas token, so the deployer needs test USDC. Keep the deployer key out of git: put it in `contracts/.env` (ignored) or pass it on the command line.

```sh
export TOKEN=0x3600000000000000000000000000000000000000
export ADMIN=<the admin's wallet address>
forge script script/DeployRentalEscrow.s.sol \
  --rpc-url https://rpc.testnet.arc.network \
  --private-key "$DEPLOYER_KEY" --broadcast
```

The token and the admin can't be changed after deploying. To use a mock CHF stablecoin instead of USDC, or another admin (a multisig once there are several admins), deploy a new escrow.
