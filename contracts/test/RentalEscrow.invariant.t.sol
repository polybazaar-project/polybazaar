// Co-authored-by: Claude Code (Claude Opus 5.5)
// SPDX-License-Identifier: MIT
pragma solidity 0.8.30;

import {Test} from "forge-std/Test.sol";
import {RentalEscrow} from "../src/RentalEscrow.sol";
import {MockToken} from "./RentalEscrow.t.sol";

/// @dev The fuzzer calls these at random, many times in a row, so the escrow is checked across
/// sequences of deposits and settlements, not one call at a time. Each call picks its actors and
/// booking from small fixed sets, so the sequences often hit the same escrow twice.
contract EscrowHandler is Test {
    RentalEscrow public immutable escrow;
    MockToken public immutable token;
    address public immutable admin;

    address[3] public renters = [makeAddr("renter-0"), makeAddr("renter-1"), makeAddr("renter-2")];
    address[2] public lenders = [makeAddr("lender-0"), makeAddr("lender-1")];
    bytes32[2] public bookings = [keccak256("booking-0"), keccak256("booking-1")];

    /// Every key ever deposited, so the invariants can walk all escrows.
    bytes32[] public keys;

    constructor(RentalEscrow escrow_, MockToken token_, address admin_) {
        escrow = escrow_;
        token = token_;
        admin = admin_;
        for (uint256 i; i < renters.length; i++) {
            token.mint(renters[i], 1_000_000_000_000);
            vm.prank(renters[i]);
            token.approve(address(escrow), type(uint256).max);
        }
    }

    function keyCount() external view returns (uint256) {
        return keys.length;
    }

    function allActors() external view returns (address[] memory actors) {
        actors = new address[](6);
        for (uint256 i; i < 3; i++) {
            actors[i] = renters[i];
        }
        actors[3] = lenders[0];
        actors[4] = lenders[1];
        actors[5] = admin;
    }

    // A refused call (already funded, not funded) is a normal outcome here: try/catch keeps the
    // sequence going, and the invariants check the state it left.

    function deposit(uint256 r, uint256 l, uint256 b, uint96 amount) external {
        address renter = renters[r % 3];
        bytes32 booking = bookings[b % 2];
        amount = uint96(bound(amount, 1, 1_000_000_000));
        vm.prank(renter);
        try escrow.deposit(booking, lenders[l % 2], amount) {
            keys.push(escrow.keyOf(booking, renter));
        } catch {}
    }

    function release(uint256 r, uint256 b) external {
        vm.prank(renters[r % 3]);
        try escrow.release(bookings[b % 2]) {} catch {}
    }

    function refund(uint256 l, uint256 r, uint256 b) external {
        vm.prank(lenders[l % 2]);
        try escrow.refund(bookings[b % 2], renters[r % 3]) {} catch {}
    }

    function resolve(uint256 r, uint256 b, bool payLender) external {
        vm.prank(admin);
        try escrow.resolve(bookings[b % 2], renters[r % 3], payLender) {} catch {}
    }
}

/// The issue's "the money always adds up" (#555), checked after every random sequence.
contract RentalEscrowInvariantTest is Test {
    RentalEscrow escrow;
    MockToken token;
    EscrowHandler handler;
    address admin = makeAddr("admin");
    uint256 supply;

    function setUp() public {
        token = new MockToken();
        escrow = new RentalEscrow(token, admin);
        handler = new EscrowHandler(escrow, token, admin);
        supply = 3 * 1_000_000_000_000;
        targetContract(address(handler));
    }

    /// The escrow holds exactly the amounts of the escrows still Funded: a settled escrow's money
    /// has left, and nothing else is ever in there.
    function invariant_balanceIsTheFundedAmounts() public view {
        uint256 funded;
        for (uint256 i; i < handler.keyCount(); i++) {
            (, uint96 amount,, RentalEscrow.State state) = escrow.escrows(handler.keys(i));
            if (state == RentalEscrow.State.Funded) funded += amount;
        }
        assertEq(token.balanceOf(address(escrow)), funded);
    }

    /// Money only moves between the renters, the lenders and the escrow: none is created or lost,
    /// and the admin never receives any.
    function invariant_noMoneyCreatedOrLost() public view {
        address[] memory actors = handler.allActors();
        uint256 total = token.balanceOf(address(escrow));
        for (uint256 i; i < actors.length; i++) {
            total += token.balanceOf(actors[i]);
        }
        assertEq(total, supply);
        assertEq(token.balanceOf(admin), 0);
    }
}
