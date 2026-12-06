// Co-authored-by: Claude Code (Claude Opus 5.5)
// SPDX-License-Identifier: MIT
pragma solidity 0.8.30;

import {Test} from "forge-std/Test.sol";
import {IERC20, RentalEscrow} from "../src/RentalEscrow.sol";

/// @dev A 6-decimal token like USDC, with a switch to make transfers return false instead of
/// reverting, the case RentalEscrow checks for.
contract MockToken is IERC20 {
    mapping(address => uint256) public balanceOf;
    mapping(address => mapping(address => uint256)) public allowance;
    bool public failTransfers;

    function mint(address to, uint256 amount) external {
        balanceOf[to] += amount;
    }

    function approve(address spender, uint256 amount) external returns (bool) {
        allowance[msg.sender][spender] = amount;
        return true;
    }

    function setFailTransfers(bool fail) external {
        failTransfers = fail;
    }

    function transfer(address to, uint256 amount) external returns (bool) {
        return _move(msg.sender, to, amount);
    }

    function transferFrom(address from, address to, uint256 amount) external returns (bool) {
        allowance[from][msg.sender] -= amount; // underflow reverts, like a missing approval
        return _move(from, to, amount);
    }

    function _move(address from, address to, uint256 amount) private returns (bool) {
        if (failTransfers) return false;
        balanceOf[from] -= amount;
        balanceOf[to] += amount;
        return true;
    }
}

contract RentalEscrowTest is Test {
    MockToken token;
    RentalEscrow escrow;

    address admin = makeAddr("admin");
    address renter = makeAddr("renter");
    address lender = makeAddr("lender");
    address stranger = makeAddr("stranger");

    bytes32 constant BOOKING = keccak256("booking-1");
    uint96 constant PRICE = 45_000_000; // 45 USDC with 6 decimals
    // keyOf(keccak256("booking-1"), 0x…AA), also asserted in functions/test/escrow.test.js.
    bytes32 constant KEY_VECTOR =
        0x36d5b9b31f2a4ea3b87fa0c7e37b07a4419b4fc23876cfd08eb55ae48bb7f8a8;

    function setUp() public {
        token = new MockToken();
        escrow = new RentalEscrow(token, admin);
        token.mint(renter, 1_000_000_000);
        vm.prank(renter);
        token.approve(address(escrow), type(uint256).max);
    }

    function _deposit() private {
        vm.prank(renter);
        escrow.deposit(BOOKING, lender, PRICE);
    }

    function _state() private view returns (RentalEscrow.State state) {
        (,,, state) = escrow.escrows(escrow.keyOf(BOOKING, renter));
    }

    // --- constructor ---

    function test_constructor_refusesZeroAddresses() public {
        vm.expectRevert(RentalEscrow.ZeroAddress.selector);
        new RentalEscrow(IERC20(address(0)), admin);
        vm.expectRevert(RentalEscrow.ZeroAddress.selector);
        new RentalEscrow(token, address(0));
    }

    // --- deposit ---

    function test_deposit_holdsTheMoneyAndRecordsTheEscrow() public {
        vm.expectEmit(address(escrow));
        emit RentalEscrow.Deposited(BOOKING, renter, lender, PRICE);
        _deposit();

        (address r, uint96 amount, address l, RentalEscrow.State state) =
            escrow.escrows(escrow.keyOf(BOOKING, renter));
        assertEq(r, renter);
        assertEq(amount, PRICE);
        assertEq(l, lender);
        assertEq(uint8(state), uint8(RentalEscrow.State.Funded));
        assertEq(token.balanceOf(address(escrow)), PRICE);
    }

    function test_deposit_refusesASecondPayment() public {
        _deposit();
        vm.expectRevert(RentalEscrow.AlreadyFunded.selector);
        _deposit();
    }

    function test_deposit_refusesAgainOnceSettled() public {
        _deposit();
        vm.prank(renter);
        escrow.release(BOOKING);
        vm.expectRevert(RentalEscrow.AlreadyFunded.selector);
        _deposit();
    }

    function test_deposit_refusesBadInput() public {
        vm.startPrank(renter);
        vm.expectRevert(RentalEscrow.ZeroAddress.selector);
        escrow.deposit(BOOKING, address(0), PRICE);
        vm.expectRevert(RentalEscrow.RenterIsLender.selector);
        escrow.deposit(BOOKING, renter, PRICE);
        vm.expectRevert(RentalEscrow.ZeroAmount.selector);
        escrow.deposit(BOOKING, lender, 0);
        vm.stopPrank();
    }

    /// The booking id is public once the renter's deposit is in the mempool. A stranger who
    /// deposits first fills only their own escrow: the renter can still pay, and the stranger's
    /// 1 unit never counts as this renter's payment.
    function test_deposit_strangerCannotBlockTheRenter() public {
        token.mint(stranger, 1);
        vm.startPrank(stranger);
        token.approve(address(escrow), 1);
        escrow.deposit(BOOKING, lender, 1);
        vm.stopPrank();

        _deposit();

        assertEq(uint8(_state()), uint8(RentalEscrow.State.Funded));
        (address r, uint96 amount,,) = escrow.escrows(escrow.keyOf(BOOKING, renter));
        assertEq(r, renter);
        assertEq(amount, PRICE);
        assertEq(token.balanceOf(address(escrow)), PRICE + 1);
    }

    /// The same value as escrowKey() in functions/src/escrow.js, whose test checks this vector,
    /// so the app and the contract can't drift apart on the key.
    function test_keyOf_matchesTheFunctionsVector() public view {
        bytes32 bookingId = keccak256("booking-1");
        address wallet = 0x00000000000000000000000000000000000000AA;
        assertEq(escrow.keyOf(bookingId, wallet), keccak256(abi.encode(bookingId, wallet)));
        assertEq(escrow.keyOf(bookingId, wallet), KEY_VECTOR);
    }

    function test_deposit_revertsWithoutApproval() public {
        vm.prank(stranger); // has neither balance nor approval
        vm.expectRevert();
        escrow.deposit(BOOKING, lender, PRICE);
        assertEq(uint8(_state()), uint8(RentalEscrow.State.None));
    }

    function test_deposit_revertsWhenTheTokenReturnsFalse() public {
        token.setFailTransfers(true);
        vm.expectRevert(RentalEscrow.TransferFailed.selector);
        _deposit();
        assertEq(uint8(_state()), uint8(RentalEscrow.State.None));
    }

    // --- release (renter satisfied) ---

    function test_release_paysTheLender() public {
        _deposit();
        vm.expectEmit(address(escrow));
        emit RentalEscrow.Released(BOOKING, renter, renter);
        vm.prank(renter);
        escrow.release(BOOKING);

        assertEq(token.balanceOf(lender), PRICE);
        assertEq(token.balanceOf(address(escrow)), 0);
        assertEq(uint8(_state()), uint8(RentalEscrow.State.Released));
    }

    /// release() looks up the caller's own escrow, so anyone else finds nothing funded.
    function test_release_onlyTheRenter() public {
        _deposit();
        vm.prank(lender);
        vm.expectRevert(RentalEscrow.NotFunded.selector);
        escrow.release(BOOKING);
        vm.prank(stranger);
        vm.expectRevert(RentalEscrow.NotFunded.selector);
        escrow.release(BOOKING);
        assertEq(uint8(_state()), uint8(RentalEscrow.State.Funded));
    }

    // --- refund (lender agrees) ---

    function test_refund_paysTheRenterBack() public {
        uint256 before = token.balanceOf(renter);
        _deposit();
        vm.expectEmit(address(escrow));
        emit RentalEscrow.Refunded(BOOKING, renter, lender);
        vm.prank(lender);
        escrow.refund(BOOKING, renter);

        assertEq(token.balanceOf(renter), before);
        assertEq(token.balanceOf(address(escrow)), 0);
        assertEq(uint8(_state()), uint8(RentalEscrow.State.Refunded));
    }

    function test_refund_onlyTheLender() public {
        _deposit();
        vm.prank(renter);
        vm.expectRevert(RentalEscrow.NotLender.selector);
        escrow.refund(BOOKING, renter);
        vm.prank(admin);
        vm.expectRevert(RentalEscrow.NotLender.selector);
        escrow.refund(BOOKING, renter);
    }

    // --- resolve (admin) ---

    function test_resolve_paysTheLender() public {
        _deposit();
        vm.expectEmit(address(escrow));
        emit RentalEscrow.Released(BOOKING, renter, admin);
        vm.prank(admin);
        escrow.resolve(BOOKING, renter, true);
        assertEq(token.balanceOf(lender), PRICE);
        assertEq(token.balanceOf(admin), 0);
    }

    function test_resolve_paysTheRenter() public {
        uint256 before = token.balanceOf(renter);
        _deposit();
        vm.prank(admin);
        escrow.resolve(BOOKING, renter, false);
        assertEq(token.balanceOf(renter), before);
        assertEq(token.balanceOf(admin), 0);
        assertEq(uint8(_state()), uint8(RentalEscrow.State.Refunded));
    }

    function test_resolve_onlyTheAdmin() public {
        _deposit();
        vm.prank(renter);
        vm.expectRevert(RentalEscrow.NotAdmin.selector);
        escrow.resolve(BOOKING, renter, false);
        vm.prank(lender);
        vm.expectRevert(RentalEscrow.NotAdmin.selector);
        escrow.resolve(BOOKING, renter, true);
    }

    // --- settled or unknown escrows ---

    function test_settledEscrow_cannotBeSettledAgain() public {
        _deposit();
        vm.prank(renter);
        escrow.release(BOOKING);

        vm.prank(lender);
        vm.expectRevert(RentalEscrow.NotFunded.selector);
        escrow.refund(BOOKING, renter);
        vm.prank(renter);
        vm.expectRevert(RentalEscrow.NotFunded.selector);
        escrow.release(BOOKING);
        vm.prank(admin);
        vm.expectRevert(RentalEscrow.NotFunded.selector);
        escrow.resolve(BOOKING, renter, false);
    }

    function test_unknownBooking_cannotBeSettled() public {
        vm.prank(renter);
        vm.expectRevert(RentalEscrow.NotFunded.selector);
        escrow.release(BOOKING);
        vm.prank(admin);
        vm.expectRevert(RentalEscrow.NotFunded.selector);
        escrow.resolve(BOOKING, renter, true);
    }

    function test_settle_revertsWhenTheTokenReturnsFalse() public {
        _deposit();
        token.setFailTransfers(true);
        vm.prank(renter);
        vm.expectRevert(RentalEscrow.TransferFailed.selector);
        escrow.release(BOOKING);
        // The whole call reverted, so the escrow is still funded and can be settled later.
        assertEq(uint8(_state()), uint8(RentalEscrow.State.Funded));
    }

    // --- money always adds up ---

    /// Two bookings at once: settling one never touches the other's money.
    function testFuzz_escrowsAreKeptApart(uint96 a, uint96 b, bool payLender) public {
        a = uint96(bound(a, 1, 400_000_000));
        b = uint96(bound(b, 1, 400_000_000));
        bytes32 other = keccak256("booking-2");
        vm.startPrank(renter);
        escrow.deposit(BOOKING, lender, a);
        escrow.deposit(other, lender, b);
        vm.stopPrank();

        vm.prank(admin);
        escrow.resolve(BOOKING, renter, payLender);

        assertEq(token.balanceOf(address(escrow)), b);
        assertEq(token.balanceOf(lender), payLender ? a : 0);
        assertEq(token.balanceOf(renter), 1_000_000_000 - b - (payLender ? a : 0));
    }
}
