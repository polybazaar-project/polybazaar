// Co-authored-by: Claude Code (Claude Opus 5.5)
// SPDX-License-Identifier: MIT
pragma solidity 0.8.30;

/// @notice The two ERC-20 calls the escrow needs. USDC on Arc exposes them, and so will a mock
/// CHF stablecoin, which is why the token is a constructor argument (#554).
interface IERC20 {
    function transfer(address to, uint256 amount) external returns (bool);
    function transferFrom(address from, address to, uint256 amount) external returns (bool);
}

/// @title RentalEscrow
/// @notice Holds the rental price of PolyBazaar bookings paid with a stablecoin until the renter
/// and the lender settle (#554). One escrow per booking and renter wallet (see `escrows`):
/// - the renter deposits the price after the lender confirmed the booking;
/// - the renter's "Satisfied" releases it to the lender, the lender's "Refund" refunds the
///   renter: each party can only give up their own side, so neither needs the other's consent;
/// - when they disagree or don't answer, the admin pays one of them. The admin can never take the
///   money: it only ever goes to the booking's renter or lender.
/// No fees, no partial amounts, no upgrades. Disagreements and deadlines are tracked by the app.
/// @custom:app Every function and the State enum name their counterpart in the app below; the
/// full map is the "Traceability" table in contracts/README.md. Story #554, tasks #555–#561. Most
/// of that app code is still in open PRs: the table's Status column says which one brings it.
contract RentalEscrow {
    /// @custom:app Mirrored without None as EscrowState in
    /// app/src/main/java/com/android/polybazaar/booking/model/Booking.kt, stored in a booking's
    /// `payment.state` by the Cloud Functions only (#559); firestore.rules reads it (#557).
    enum State {
        None,
        Funded,
        Released,
        Refunded
    }

    /// @dev Packed into two storage slots: 20 + 12 bytes, then 20 + 1 bytes.
    struct Escrow {
        address renter;
        uint96 amount;
        address lender;
        State state;
    }

    IERC20 public immutable token;
    /// @notice Settles disputes. A single address; it can be a multisig when there are more admins.
    address public immutable admin;

    /// @notice Escrows by keyOf(bookingId, renter). The renter is part of the key because the
    /// booking id is public once a deposit is in the mempool: keyed by the booking alone, a
    /// stranger could front-run the renter's deposit with 1 unit and block that booking for good.
    /// Now a stranger's deposit only ever fills the stranger's own escrow.
    /// @custom:app Read by functions/src/chain.js for the syncEscrow callable, which mirrors it into
    /// `bookings/{id}.payment` after checking the amount and both wallets (functions/src/escrow.js,
    /// #559). escrowKey() there computes keyOf with the renter's `users/{uid}.walletAddress`.
    mapping(bytes32 key => Escrow) public escrows;

    event Deposited(
        bytes32 indexed bookingId, address indexed renter, address indexed lender, uint256 amount
    );
    event Released(bytes32 indexed bookingId, address indexed renter, address by);
    event Refunded(bytes32 indexed bookingId, address indexed renter, address by);

    error ZeroAddress();
    error ZeroAmount();
    error RenterIsLender();
    error AlreadyFunded();
    error NotFunded();
    error NotLender();
    error NotAdmin();
    error TransferFailed();

    constructor(IERC20 token_, address admin_) {
        if (address(token_) == address(0) || admin_ == address(0)) revert ZeroAddress();
        token = token_;
        admin = admin_;
    }

    /// @notice The caller (the renter) pays [amount] into the escrow of [bookingId] for [lender].
    /// The caller must have approved this contract for [amount] first. A renter pays a booking once.
    /// @custom:app Called from the renter's wallet by the Pay card (#559), with [amount] =
    /// Booking.escrowTotal (Booking.kt, #557) in 6-decimal units. Until it is mirrored as Funded,
    /// firestore.rules (isPaidOrCash) refuses the handover of a USDC booking.
    function deposit(bytes32 bookingId, address lender, uint96 amount) external {
        if (lender == address(0)) revert ZeroAddress();
        if (lender == msg.sender) revert RenterIsLender();
        if (amount == 0) revert ZeroAmount();
        // A settled escrow is never reused either: a renter pays a booking id once only.
        bytes32 key = keyOf(bookingId, msg.sender);
        if (escrows[key].state != State.None) revert AlreadyFunded();

        escrows[key] =
            Escrow({renter: msg.sender, amount: amount, lender: lender, state: State.Funded});
        emit Deposited(bookingId, msg.sender, lender, amount);
        _pull(msg.sender, amount);
    }

    /// @notice The renter is satisfied: the escrow pays the lender. Only the caller's own escrow
    /// can be released, since the key uses msg.sender as the renter; anyone else finds nothing
    /// funded and gets NotFunded.
    /// @custom:app The renter's "Satisfied" button (#560); mirrored as EscrowState.RELEASED.
    function release(bytes32 bookingId) external {
        _settle(bookingId, _funded(bookingId, msg.sender), true);
    }

    /// @notice The lender agrees to a refund: the escrow pays the renter back.
    /// @custom:app The lender's "Refund" button (#560); mirrored as EscrowState.REFUNDED, after
    /// which firestore.rules (isCancel) lets a confirmed booking be cancelled again.
    function refund(bytes32 bookingId, address renter) external {
        Escrow storage e = _funded(bookingId, renter);
        if (msg.sender != e.lender) revert NotLender();
        _settle(bookingId, e, false);
    }

    /// @notice The admin settles a dispute: pays the lender if [payLender], else the renter.
    /// The app only calls it on a disagreement or 3 days after the rental (#554).
    /// @custom:app A dispute is the renter's `renterRefundRequested` with the lender's
    /// `lenderSatisfied` on the booking (Booking.isDisputed, firestore.rules isEscrowAnswer, #560);
    /// those two answers stay off-chain. Called by an admin with functions/scripts/resolve-dispute.js
    /// after the notification of #561; mirrored as RELEASED or REFUNDED like the parties' calls.
    function resolve(bytes32 bookingId, address renter, bool payLender) external {
        if (msg.sender != admin) revert NotAdmin();
        _settle(bookingId, _funded(bookingId, renter), payLender);
    }

    /// @notice The key of [renter]'s escrow for [bookingId] in `escrows`.
    /// @custom:app escrowKey(bookingId, renterWallet) in functions/src/escrow.js must return the
    /// same value: keccak256(abi.encode(...)) pads both to 32 bytes, so viem's encodeAbiParameters
    /// with ["bytes32", "address"] matches it.
    function keyOf(bytes32 bookingId, address renter) public pure returns (bytes32) {
        return keccak256(abi.encode(bookingId, renter));
    }

    function _funded(bytes32 bookingId, address renter) private view returns (Escrow storage e) {
        e = escrows[keyOf(bookingId, renter)];
        if (e.state != State.Funded) revert NotFunded();
    }

    /// @dev State first, transfer last: a second call reverts with NotFunded even if the token
    /// called back into this contract.
    function _settle(bytes32 bookingId, Escrow storage e, bool payLender) private {
        if (payLender) {
            e.state = State.Released;
            emit Released(bookingId, e.renter, msg.sender);
            _push(e.lender, e.amount);
        } else {
            e.state = State.Refunded;
            emit Refunded(bookingId, e.renter, msg.sender);
            _push(e.renter, e.amount);
        }
    }

    // USDC reverts or returns true; checking the result also covers tokens that return false.
    function _pull(address from, uint256 amount) private {
        if (!token.transferFrom(from, address(this), amount)) revert TransferFailed();
    }

    function _push(address to, uint256 amount) private {
        if (!token.transfer(to, amount)) revert TransferFailed();
    }
}
