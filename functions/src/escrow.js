// Co-authored-by: Claude Code (Claude Opus 5.5)
// What the app's booking mirror says about a RentalEscrow (contracts/src/RentalEscrow.sol), decided
// without Firebase or the chain, so its tests need neither (#559).
import { encodeAbiParameters, isAddress, isAddressEqual, keccak256, pad, stringToHex } from "viem";

// RentalEscrow.State, in the contract's order. None (0) means no deposit yet.
const STATES = ["NONE", "FUNDED", "RELEASED", "REFUNDED"];

// USDC has 6 decimals. App prices are CHF with at most 2 decimals, 1 CHF = 1 test USDC (#554).
const UNITS_PER_CENT = 10_000n;

// The `bookingId` argument of RentalEscrow: keccak256 of the Firestore id's UTF-8 bytes, as the app
// passes it to deposit (#559).
export function bookingHash(bookingId) {
  return keccak256(stringToHex(bookingId));
}

// The key of the renter's escrow in RentalEscrow.escrows: RentalEscrow.keyOf(bookingId, renter),
// i.e. keccak256(abi.encode(bookingHash, renterWallet)). The renter is in the key so a stranger's
// deposit for the same booking can't take its place (#562); the contract's test checks the same
// vector as escrow.test.js.
export function escrowKey(bookingId, renterWallet) {
  return keccak256(
    encodeAbiParameters([{ type: "bytes32" }, { type: "address" }], [bookingHash(bookingId), renterWallet]),
  );
}

// Whether one of the escrow's events in a transaction is about this renter's escrow for this
// booking. Deposited, Released and Refunded all index the booking id first and the renter second,
// so topics[1] and topics[2] name the escrow whatever the event; topics[0] is the event's signature.
export function isAboutEscrow(escrowTopics, bookingId, renterWallet) {
  const booking = bookingHash(bookingId);
  const renter = pad(renterWallet.toLowerCase());
  return escrowTopics.some(
    (topics) => topics[1]?.toLowerCase() === booking && topics[2]?.toLowerCase() === renter,
  );
}

// What the renter must deposit, in USDC base units: Booking.escrowTotal in the app (agreed price ×
// booked days, × hoursPerDay for a service booked by the hour, #692). Counted in cents first so
// 12.1 × 3 doesn't drift in floating point. Null for a
// booking that isn't paid in USDC, or without a price or days to pay for: paymentFromEscrow then
// refuses the escrow with a clear MismatchError instead of a TypeError.
export function expectedAmount(booking) {
  if (booking.paymentMethod !== "USDC" || typeof booking.agreedPrice !== "number") return null;
  if (!Array.isArray(booking.days)) return null;
  const cents = BigInt(Math.round(booking.agreedPrice * 100));
  // A service booked before #692, and every item, has no hours: one unit per day.
  const hours = Number.isInteger(booking.hoursPerDay) ? booking.hoursPerDay : 1;
  return cents * BigInt(booking.days.length) * BigInt(hours) * UNITS_PER_CENT;
}

// The `payment` map to store on the booking for `escrow`, the tuple RentalEscrow.escrows() returns
// as { renter, amount, lender, state }, or null when nothing was deposited. Throws a MismatchError
// when the escrow doesn't pay this booking's price between these two wallets: then the booking stays
// unpaid, and the money can only go back (the lender's refund, or the admin).
export function paymentFromEscrow({ booking, escrow, renterWallet, lenderWallet, txHash }) {
  const state = STATES[escrow.state];
  if (state == null) throw new MismatchError(`unknown escrow state ${escrow.state}`);
  if (state === "NONE") return null;
  const expected = expectedAmount(booking);
  if (expected == null) throw new MismatchError("the booking has no USDC price to pay");
  if (escrow.amount !== expected) throw new MismatchError("the amount isn't the booking's price");
  // A renter naming another wallet of their own as the lender could release the money to
  // themselves after the handover: both wallets must be the ones on the users' profiles.
  if (!sameAddress(escrow.renter, renterWallet)) throw new MismatchError("not the renter's wallet");
  if (!sameAddress(escrow.lender, lenderWallet)) throw new MismatchError("not the lender's wallet");
  return { state, amount: Number(escrow.amount) / 1e6, txHash };
}

// A profile without a wallet, or with something that isn't an address, matches nothing. Case is
// ignored: wallets may hand out checksummed or lowercase addresses.
function sameAddress(a, b) {
  return typeof b === "string" && isAddress(b, { strict: false }) && isAddressEqual(a, b);
}

// Whether a stored payment is final: RentalEscrow never moves a released or refunded escrow again.
export function isSettled(stored) {
  return stored?.state === "RELEASED" || stored?.state === "REFUNDED";
}

// Settled escrows never go back to FUNDED: a slow sync that read the chain before the release must
// not overwrite the newer state another sync already stored.
export function isNewer(stored, next) {
  if (stored == null) return true;
  return stored.state === "FUNDED" && next.state !== "FUNDED";
}

// The escrow exists but isn't this booking's payment; the message says which check failed.
export class MismatchError extends Error {
  constructor(message) {
    super(message);
    this.name = "MismatchError";
  }
}
