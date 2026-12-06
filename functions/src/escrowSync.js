// Co-authored-by: Claude Code (Claude Opus 5.5)
// Copies a booking's RentalEscrow (contracts/src/RentalEscrow.sol) into `bookings/{id}.payment`, the
// mirror the app reads (EscrowPayment in Booking.kt, #557). The chain is the source of truth: users
// can't write `payment` (firestore.rules), only this function, after reading the escrow (#559).
import { HttpsError } from "firebase-functions/v2/https";
import { isAddress } from "viem";
import {
  escrowKey,
  isAboutEscrow,
  isNewer,
  isSettled,
  MismatchError,
  paymentFromEscrow,
} from "./escrow.js";

// `chain` reads Arc: readEscrow(key) → { renter, amount, lender, state } (RentalEscrow.escrows) and
// readReceipt(txHash) → { status, toEscrow, escrowTopics }, so tests can replace it. `uid` is the caller, who must be a
// party of the booking; `trusted` is for the admin's script (#561), which runs with the admin SDK.
// `txHash` is the transaction the caller just sent (deposit, release, refund or resolve); it must
// have succeeded on the escrow contract and be about this booking's escrow, so the stored hash
// always leads to this booking's payment, never to someone else's.
export async function syncEscrowPayment(db, chain, { uid, bookingId, txHash, trusted = false }) {
  // A "/" would make db.doc() point at a nested document under bookings, not at a booking.
  if (typeof bookingId !== "string" || bookingId === "" || bookingId.includes("/")) {
    throw new HttpsError("invalid-argument", "bookingId must be a booking's id");
  }
  const ref = db.doc(`bookings/${bookingId}`);
  const snapshot = await ref.get();
  if (!snapshot.exists) throw new HttpsError("not-found", "No such booking");
  const booking = snapshot.data();
  if (!trusted && uid !== booking.renterUid && uid !== booking.lenderUid) {
    throw new HttpsError("permission-denied", "Only the renter or the lender can sync a payment");
  }
  if (booking.paymentMethod !== "USDC") {
    throw new HttpsError("failed-precondition", "This booking is paid in cash");
  }
  // A settled escrow never changes again (isNewer), so there is nothing left to read. Returning
  // early also keeps a lender who switched wallet after the release (#558 only locks it while
  // funded) from failing every later refresh on the wallet check.
  if (isSettled(booking.payment)) return booking.payment;
  // The renter pays once the lender accepted (#559). A request mirrored as FUNDED could still be
  // withdrawn (deleted) or declined, leaving the money with no booking to settle it from, so a
  // first deposit is only mirrored on a confirmed booking; an early one is mirrored after the accept.
  if (booking.payment == null && booking.status !== "CONFIRMED") {
    throw new HttpsError("failed-precondition", "The lender hasn't accepted this booking");
  }
  const [renterWallet, lenderWallet] = await Promise.all([
    walletOf(db, booking.renterUid),
    walletOf(db, booking.lenderUid),
  ]);
  // The escrow is keyed by the renter's wallet too (RentalEscrow.keyOf), so without one there is
  // nothing to read: the renter connects a wallet before paying (#558).
  if (!isAddress(renterWallet ?? "", { strict: false })) {
    throw new HttpsError("failed-precondition", "The renter hasn't connected a wallet");
  }
  if (txHash != null) await checkReceipt(chain, txHash, bookingId, renterWallet);
  const escrow = await chain.readEscrow(escrowKey(bookingId, renterWallet));
  let payment;
  try {
    payment = paymentFromEscrow({
      booking,
      escrow,
      renterWallet,
      lenderWallet,
      // Without a new transaction (a refresh), keep the one already stored.
      txHash: txHash ?? booking.payment?.txHash ?? null,
    });
  } catch (error) {
    if (error instanceof MismatchError) {
      throw new HttpsError("failed-precondition", `The escrow doesn't match this booking: ${error.message}`);
    }
    throw error;
  }
  if (payment == null) return { state: "NONE" };
  // In a transaction, so two syncs at once can't put an older state over a newer one.
  return db.runTransaction(async (transaction) => {
    const stored = (await transaction.get(ref)).data().payment;
    if (!isNewer(stored, payment)) return stored;
    transaction.update(ref, { payment });
    return payment;
  });
}

async function checkReceipt(chain, txHash, bookingId, renterWallet) {
  const receipt = await chain.readReceipt(txHash);
  if (receipt == null || receipt.status !== "success" || !receipt.toEscrow) {
    throw new HttpsError("invalid-argument", "Not a successful transaction on the escrow");
  }
  // A real escrow call, but maybe another booking's: storing its hash would link this booking to
  // someone else's payment.
  if (!isAboutEscrow(receipt.escrowTopics, bookingId, renterWallet)) {
    throw new HttpsError("invalid-argument", "This transaction is about another booking");
  }
}

// The wallet the user connected (users/{uid}.walletAddress, written by the app in #558), or null.
async function walletOf(db, uid) {
  const user = await db.doc(`users/${uid}`).get();
  return user.get("walletAddress") ?? null;
}
