<!-- Co-authored-by: Claude Code (Claude Opus 5.5) -->
# The USDC escrow, step by step

How a PolyBazaar rental is paid in USDC through the `RentalEscrow` contract on Arc testnet (#554), shown with screenshots from the app on 12 December 2026. Each step that moves money links to its transaction on the Arc explorer, so it can be checked onchain. To try it yourself with two test wallets, see [escrow-try-it.md](escrow-try-it.md).

```mermaid
flowchart LR
  R[Renter's wallet] -- deposit --> E[(RentalEscrow)]
  E -- "release: renter is satisfied" --> L[Lender's wallet]
  E -- "refund: lender gives it back" --> R
  E -- "resolve: admin decides a dispute" --> L & R
```

- **Cash stays the default.** USDC is optional, chosen by the renter on the request.
- **PolyBazaar never holds keys or money.** Users sign from their own wallet app (MetaMask here) through WalletConnect. The money waits in the contract, not with us.
- **Each side can only give up its own claim.** The renter can release the money to the lender, and the lender can refund the renter. Only a disagreement goes to an admin.
- **The app never trusts itself about money.** After each transaction, the `syncEscrow` Cloud Function reads the contract and writes the booking's `payment`. Clients can't write that field.

| | Wallet | Address |
|---|---|---|
| Renter (jkz) | A | `0xB457152ddd6ea74bBb3EF188Ed122238A7BAB8EF` |
| Lender (mamelouk) | B | `0x3b6DF6ca4439134b76D4A4E558157383a24847bc` |
| Escrow | `RentalEscrow` | [`0xc33E832Ed8e1aFdF157672E84736A58868d8371B`](https://explorer.testnet.arc.io/address/0xc33E832Ed8e1aFdF157672E84736A58868d8371B) |

## 1. Request in USDC, and the lender accepts

| Renter requests | Lender sees it | Lender accepted |
|---|---|---|
| <img src="escrow-demo/01-request-usdc.jpg" width="220"> | <img src="escrow-demo/02-lender-request.jpg" width="220"> | <img src="escrow-demo/06-lender-waits-payment.jpg" width="220"> |
| The renter picks "USDC through an escrow". The app explains the deal: 1 USDC per CHF, held until both are satisfied. | A normal request. Nothing is paid before the lender accepts. | The booking now waits for the renter's payment. The handover can't start before it (checked by the Firestore rules too). |

## 2. Connect a wallet (Settings → USDC wallet)

| Pick a wallet app | Approve in MetaMask | Saved on the profile |
|---|---|---|
| <img src="escrow-demo/03-connect-sheet.jpg" width="220"> | <img src="escrow-demo/04-metamask-connect.jpg" width="220"> | <img src="escrow-demo/05-wallet-saved.jpg" width="220"> |
| WalletConnect (Reown AppKit) lists the wallet apps. | The wallet only shares its address. | The address is saved on the profile: the escrow pays to it, and `syncEscrow` checks both wallets against it. Shown here on the lender's account, so it's wallet B; the renter does the same with wallet A. |

## 3. Pay: two confirmations in the wallet

| Pay card | Step 1: allow the USDC | Step 2: deposit |
|---|---|---|
| <img src="escrow-demo/07-pay-card.jpg" width="220"> | <img src="escrow-demo/09-metamask-approve.jpg" width="220"> | <img src="escrow-demo/10-metamask-deposit.jpg" width="220"> |
| Under the accepted booking in My bookings. | USDC's `approve`: the escrow may take exactly 5 USDC. The fee is under $0.01, paid in USDC (Arc's gas token). | `RentalEscrow.deposit(booking, lender, amount)`. The app waits until each transaction is mined. |

| Paying | Paid | Held |
|---|---|---|
| <img src="escrow-demo/08-paying-step1.jpg" width="220"> | <img src="escrow-demo/11-paid.jpg" width="220"> | <img src="escrow-demo/12-held.jpg" width="220"> |
| The card says which step the wallet is on. | `syncEscrow` read the contract and marked the booking `FUNDED`: [deposit transaction](https://explorer.testnet.arc.io/tx/0xd168da63319bf47db729ae859f50510d51fc6faf167593bd6419eb51f91b79ed). | The booking can't be cancelled any more, and the handover can start. |

## 4. While the money is held

| Wallet locked | Lender's view |
|---|---|
| <img src="escrow-demo/13-wallet-locked.jpg" width="220"> | <img src="escrow-demo/14-lender-held.jpg" width="220"> |
| Neither user can change or remove their wallet: the escrow pays the addresses it recorded. | The lender sees the money is there, and can refund at any time. |

## 5. Ending 1: the renter is satisfied, the lender is paid

| After the return | Confirm | Sign `release` |
|---|---|---|
| <img src="escrow-demo/16-satisfied-available.jpg" width="220"> | <img src="escrow-demo/17-confirm-release.jpg" width="220"> | <img src="escrow-demo/18-metamask-release.jpg" width="220"> |
| Handover and return go as for a cash booking (<img src="escrow-demo/15-handover-done.jpg" width="60">). The renter can now say they're satisfied. | Moving money always asks first, since it can't be undone. | `RentalEscrow.release(booking)` from the renter's wallet. |

| Renter | Lender |
|---|---|
| <img src="escrow-demo/19-paid-to-lender.jpg" width="220"> | <img src="escrow-demo/22-lender-paid.jpg" width="220"> |
| "5.00 USDC paid to the lender": [release transaction](https://explorer.testnet.arc.io/tx/0x1b9ae84874f24ed750be31dfbd700202373574fd8710be6a686839497d8b1ef2). Wallet B went from 20 to 25 USDC. | The same on the lender's side, once the return is confirmed (<img src="escrow-demo/20-completed.jpg" width="60">). |

## 6. Ending 2: the lender refunds

A second booking, paid the same way.

| Renter asks for a refund | Lender sees it | Confirm | Sign `refund` | Refunded |
|---|---|---|---|---|
| <img src="escrow-demo/21-refund-asked.jpg" width="160"> | <img src="escrow-demo/23-lender-refund-request.jpg" width="160"> | <img src="escrow-demo/24-confirm-refund.jpg" width="160"> | <img src="escrow-demo/25-metamask-refund.jpg" width="160"> | <img src="escrow-demo/26-refunded.jpg" width="160"> |
| Asking moves no money. It is saved on the booking, even offline. | The lender can refund, or say they're satisfied. | | `RentalEscrow.refund(booking, renter)` from the lender's wallet. | [Refund transaction](https://explorer.testnet.arc.io/tx/0xfac204ff9279558f7d34702e9831cf0622a3fbb8d2390506e26433f416914d9d). The days stay booked until someone cancels, and the card says so. |

## 7. Ending 3: a dispute, decided by an admin

When the renter asks for a refund and the lender says they're satisfied, the money stays in the escrow and the booking is disputed:

1. `onBookingUpdated` sees the dispute and notifies every admin (the `admins` collection) with the booking id and the amount.
2. An admin decides from their laptop, with the escrow's admin key. That key never goes in the app:
   ```sh
   cd functions
   ADMIN_PRIVATE_KEY=0x… ESCROW_ADDRESS=0xc33E832Ed8e1aFdF157672E84736A58868d8371B \
     node scripts/resolve-dispute.js <bookingId> lender|renter
   ```
3. The script calls `RentalEscrow.resolve`, then the booking's card shows who was paid, as in the two endings above.

Every morning, `checkEscrowDeadlines` also tells the admins about escrows still funded 3 days after the last rental day.

## When something goes wrong

| No wallet yet | The wallet didn't answer | Refused in the wallet |
|---|---|---|
| <img src="escrow-demo/e1-no-wallet.jpg" width="220"> | <img src="escrow-demo/e2-wallet-timeout.jpg" width="220"> | <img src="escrow-demo/e3-refused.jpg" width="220"> |
| "Open my wallet" leads to the wallet screen. The error clears once a wallet connects. | Retry checks the escrow first: if the deposit went through meanwhile, nothing is paid twice. | Nothing was sent. Retry asks the wallet again. |

Offline, the cards say so and keep Retry. All of these are covered by `EscrowPaymentViewModelTest`, `EscrowSettleViewModelTest` and `EndToEndFlowTest`.
