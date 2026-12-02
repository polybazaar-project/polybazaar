// Co-authored-by: Claude Code (Claude Opus 5.5)
// An admin's decision on a USDC escrow (#561): pays the lender or refunds the renter with
// RentalEscrow.resolve (contracts/src/RentalEscrow.sol), then mirrors the result on the booking.
//   ADMIN_PRIVATE_KEY=0x… ESCROW_ADDRESS=0x… node scripts/resolve-dispute.js <bookingId> lender|renter
// ADMIN_PRIVATE_KEY is the key of the escrow's admin address; keep it out of the repository and the
// shell history (e.g. read it with `read -s`). ARC_RPC_URL defaults to Arc testnet. Firestore is
// reached with Application Default Credentials, as in add-admin.js.
import { initializeApp } from "firebase-admin/app";
import { getFirestore } from "firebase-admin/firestore";
import { createPublicClient, createWalletClient, defineChain, http } from "viem";
import { privateKeyToAccount } from "viem/accounts";
import { arcChain } from "../src/chain.js";
import { escrowKey } from "../src/escrow.js";
import { syncEscrowPayment } from "../src/escrowSync.js";

const [bookingId, winner] = process.argv.slice(2);
const { ADMIN_PRIVATE_KEY, ESCROW_ADDRESS } = process.env;
const rpcUrl = process.env.ARC_RPC_URL ?? "https://rpc.testnet.arc.network";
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

const RESOLVE_ABI = [
  {
    type: "function",
    name: "resolve",
    stateMutability: "nonpayable",
    inputs: [
      { name: "bookingId", type: "bytes32" },
      { name: "payLender", type: "bool" },
    ],
    outputs: [],
  },
];

const txHash = await wallet.writeContract({
  address: ESCROW_ADDRESS,
  abi: RESOLVE_ABI,
  functionName: "resolve",
  args: [escrowKey(bookingId), winner === "lender"],
});
const receipt = await publicClient.waitForTransactionReceipt({ hash: txHash });
console.log(`resolve ${receipt.status}: ${txHash}`);
if (receipt.status !== "success") process.exit(1);

initializeApp();
const payment = await syncEscrowPayment(getFirestore(), arcChain(rpcUrl, ESCROW_ADDRESS), {
  bookingId,
  txHash,
  trusted: true,
});
console.log(`booking ${bookingId} is now ${payment.state}`);
