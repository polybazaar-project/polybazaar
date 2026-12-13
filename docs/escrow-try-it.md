<!-- Co-authored-by: Claude Code (Claude Opus 5.5) -->
# Try the USDC escrow yourself

About 15 minutes on an Android phone, with two test wallets we funded on Arc testnet. You play the renter and pay the lender through the escrow, then check the payment on the Arc explorer. The walkthrough with screenshots is in [escrow-demo.md](escrow-demo.md).

**Wallet A is a public test wallet.** It holds testnet USDC only, which has no value, so its private key is published here on purpose. Use it for this test only, never send real funds to it, and don't use it for anything else: anyone can read this key. Each payment sends 5 USDC to the lender's wallet B, and wallet A starts with about 15, enough for two or three tries. Ending with a refund (below step 8) gives the 5 USDC back to wallet A. If the balance is too low, message Antoine in the app: we send wallet B's USDC back, or refill A from the faucet.

| | Wallet | Address | PolyBazaar account |
|---|---|---|---|
| You, the renter | A | `0xB457152ddd6ea74bBb3EF188Ed122238A7BAB8EF` | your own |
| The lender | B | `0x3b6DF6ca4439134b76D4A4E558157383a24847bc` | ours, already set up |

Private key of wallet A, to import in MetaMask:

```
0xa99e42f839489dac71a984feb4ea8192f95664ccb34a4771dc42eb5cb66a1b76
```

## 1. Set up MetaMask (5 minutes, once)

MetaMask's own help for each step is on [support.metamask.io](https://support.metamask.io) (search "import an account" or "add a custom network").

1. Install **MetaMask** from the Play Store, open it and choose **Create a new wallet**, with any password. That new wallet stays empty: it is only there so MetaMask can hold the test wallet.
2. **Add Arc testnet.** Menu (☰) → **Networks** → **Add network**, then fill in the fields below and **Save**. The network MetaMask already calls "Arc" is mainnet (chain 5042), not this one.

   | Field | Value |
   |---|---|
   | Network name | Arc Testnet |
   | RPC URL | `https://rpc.testnet.arc.io` |
   | Chain ID | `5042002` |
   | Symbol | `USDC` |
   | Block explorer URL | `https://explorer.testnet.arc.io` |

   <img src="escrow-demo/k02-metamask-arc-network.jpg" width="220">

3. **Import wallet A.** Tap the account name at the top → **Add wallet** → **Import an account** → paste the private key above → **Import**. Make it the selected account.
4. Optional but smoother: Settings → **Security and privacy** → **Auto-lock** → a few minutes, so MetaMask doesn't ask for its password in the middle of a payment.

## 2. Pay and settle in PolyBazaar (10 minutes)

1. Install the latest APK from the [releases page](https://github.com/polybazaar-project/polybazaar/releases/latest) and sign in with your own account.
2. **Connect the wallet:** Profile → ⚙ Settings → **USDC wallet** → **Connect a wallet** → **MetaMask** → **Connect**. Back in the app, it reads "Connected and saved on your profile".
3. **Request a booking:** find **Ladder 260** (CHF 5 / day) on Browse → **Choose dates** → a free day → **USDC through an escrow** → **Request booking**.
4. **Wait for the lender to accept.** The lender is Antoine (account *mamelouk*): tap **Message lender** on the listing to tell him, and he accepts within the day. He also notifies the handover in step 8. The booking shows "Waiting for your payment" in Profile → **My bookings**.
5. **Pay:** **Pay with my wallet**. MetaMask asks twice: first to allow the 5 USDC (spending cap), then the deposit. Confirm both. The card ends with "5.00 USDC held in the escrow".
6. **Check it onchain:** open `https://explorer.testnet.arc.io/address/0xc33E832Ed8e1aFdF157672E84736A58868d8371B`. The escrow holds your 5 USDC.
7. **Try the lock:** Settings → USDC wallet → **Disconnect**. The app refuses while the money is held.
8. **Finish:** once the lender notifies the handover (we do it once you've paid), tap **Confirm handover**, then **Notify return**, then **Satisfied: pay the lender** → confirm → confirm in MetaMask. The card reads "5.00 USDC paid to the lender", and wallet B's balance goes up by 5 on the explorer.

Instead of step 8, you can tap **Ask for a refund**: the lender then refunds you, or says they're satisfied and an admin decides (see the walkthrough).

## If something goes wrong

- **MetaMask didn't open, or the app says the wallet didn't answer:** open MetaMask yourself to see the request, or go back to the app and tap **Retry**. The app reads the escrow before sending anything, so you never pay twice.
- **"You refused in your wallet":** MetaMask was closed or locked when the request arrived. Tap **Retry** with MetaMask unlocked.
- **The wallet list closes as soon as it opens:** an older install left stale WalletConnect data. Clear the app's storage (Android settings → Apps → PolyBazaar → Storage → Clear storage) and sign in again.
- **Anything else:** message Antoine in the app with the booking date. Every payment is on the explorer, so we can see exactly where the money is.
