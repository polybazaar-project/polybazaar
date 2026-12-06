// Co-authored-by: Claude Code (Claude Opus 5.5)
// Reads the RentalEscrow contract (contracts/src/RentalEscrow.sol) on Arc for escrowSync.js. Only
// reads: the functions hold no key and never send a transaction (#559).
import { createPublicClient, http, isAddressEqual } from "viem";

// The one view escrowSync needs: RentalEscrow.escrows(bytes32), the public getter of its mapping.
const ESCROW_ABI = [
  {
    type: "function",
    name: "escrows",
    stateMutability: "view",
    inputs: [{ name: "key", type: "bytes32" }],
    outputs: [
      { name: "renter", type: "address" },
      { name: "amount", type: "uint96" },
      { name: "lender", type: "address" },
      { name: "state", type: "uint8" },
    ],
  },
];

// `rpcUrl` is Arc testnet's RPC, `escrowAddress` the deployed RentalEscrow (the same address as
// EscrowConfig.ESCROW_ADDRESS in the app).
export function arcChain(rpcUrl, escrowAddress) {
  const client = createPublicClient({ transport: http(rpcUrl) });
  return {
    async readEscrow(key) {
      const [renter, amount, lender, state] = await client.readContract({
        address: escrowAddress,
        abi: ESCROW_ABI,
        functionName: "escrows",
        args: [key],
      });
      return { renter, amount, lender, state };
    },
    // Null for a transaction that isn't mined (yet): the app syncs again later. `escrowTopics` are
    // the topics of the events the escrow emitted in it, which name the booking and the renter.
    async readReceipt(txHash) {
      try {
        const receipt = await client.getTransactionReceipt({ hash: txHash });
        return {
          status: receipt.status,
          toEscrow: receipt.to != null && isAddressEqual(receipt.to, escrowAddress),
          escrowTopics: receipt.logs
            .filter((log) => isAddressEqual(log.address, escrowAddress))
            .map((log) => log.topics),
        };
      } catch (error) {
        if (error.name === "TransactionReceiptNotFoundError") return null;
        throw error;
      }
    },
  };
}
