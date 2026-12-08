// Co-authored-by: Claude Code (Claude Opus 5.5)
// An admin's decision on a USDC escrow (#561): pays the lender or refunds the renter with
// RentalEscrow.resolve(bookingId, renter, payLender) (contracts/src/RentalEscrow.sol), then mirrors
// the result on the booking.
//   ADMIN_PRIVATE_KEY=0x… ESCROW_ADDRESS=0x… node scripts/resolve-dispute.js <bookingId> lender|renter
// ADMIN_PRIVATE_KEY is the key of the escrow's admin address; keep it out of the repository and the
// shell history (e.g. read it with `read -s`). ARC_RPC_URL defaults to Arc testnet. Firestore is
// reached with Application Default Credentials, as in add-admin.js.
import { initializeApp } from "firebase-admin/app";
import { getFirestore } from "firebase-admin/firestore";
import { createPublicClient, createWalletClient, defineChain, http } from "viem";
import { privateKeyToAccount } from "viem/accounts";
import { arcChain } from "../src/chain.js";
import { bookingHash, escrowKey } from "../src/escrow.js";
import { syncEscrowPayment } from "../src/escrowSync.js";

const [bookingId, winner] = process.argv.slice(2);
const { ADMIN_PRIVATE_KEY, ESCROW_ADDRESS } = process.env;
const rpcUrl = process.env.ARC_RPC_URL ?? "https://rpc.testnet.arc.io";
if (bookingId == null || !["lender", "renter"].includes(winner) || !ADMIN_PRIVATE_KEY || !ESCROW_ADDRESS) {
  console.error("Usage: ADMIN_PRIVATE_KEY=… ESCROW_ADDRESS=… node scripts/resolve-dispute.js <bookingId> lender|renter");
  process.exit(1);
}

// The chain id comes from the RPC itself, so the script signs for whatever chain it talks to.
const publicClient = createPublicClient({ transport: http(rpcUrl) });
const chain = defineChain({
  id: await publicClient.getChainId(),
  name: "Arc",
  nativeCurrency: { name: "USDC", symbol: "USDC", decimals: 18 },
  rpcUrls: { default: { http: [rpcUrl] } },
});
const wallet = createWalletClient({ account: privateKeyToAccount(ADMIN_PRIVATE_KEY), chain, transport: http(rpcUrl) });

// The escrow is keyed by booking and renter (RentalEscrow.keyOf), so resolve needs the renter's
// wallet. It is the one on their profile: #558 locks it while one of their escrows is funded.
initializeApp();
const db = getFirestore();
const booking = (await db.doc(`bookings/${bookingId}`).get()).data();
if (booking == null) {
  console.error(`No booking ${bookingId}`);
  process.exit(1);
}
const renterWallet = (await db.doc(`users/${booking.renterUid}`).get()).get("walletAddress");
if (renterWallet == null) {
  console.error(`The renter of ${bookingId} has no wallet on their profile`);
  process.exit(1);
}

// Checked before sending, so a settled or missing escrow gives a clear message instead of a
// reverted transaction (RentalEscrow.NotFunded) that still costs gas. 1 is State.Funded.
const escrowChain = arcChain(rpcUrl, ESCROW_ADDRESS);
const escrow = await escrowChain.readEscrow(escrowKey(bookingId, renterWallet));
if (escrow.state !== 1) {
  console.error(`The escrow of ${bookingId} isn't funded (state ${escrow.state}); nothing to resolve`);
  process.exit(1);
}

const RESOLVE_ABI = [
  {
    type: "function",
    name: "resolve",
    stateMutability: "nonpayable",
    inputs: [
      { name: "bookingId", type: "bytes32" },
      { name: "renter", type: "address" },
      { name: "payLender", type: "bool" },
    ],
    outputs: [],
  },
];

const txHash = await wallet.writeContract({
  address: ESCROW_ADDRESS,
  abi: RESOLVE_ABI,
  functionName: "resolve",
  args: [bookingHash(bookingId), renterWallet, winner === "lender"],
});
const receipt = await publicClient.waitForTransactionReceipt({ hash: txHash });
console.log(`resolve ${receipt.status}: ${txHash}`);
if (receipt.status !== "success") process.exit(1);

const payment = await syncEscrowPayment(db, escrowChain, {
  bookingId,
  txHash,
  trusted: true,
});
console.log(`booking ${bookingId} is now ${payment.state}`);
