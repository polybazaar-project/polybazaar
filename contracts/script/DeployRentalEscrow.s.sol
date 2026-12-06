// Co-authored-by: Claude Code (Claude Opus 5.5)
// SPDX-License-Identifier: MIT
pragma solidity 0.8.30;

import {Script, console} from "forge-std/Script.sol";
import {IERC20, RentalEscrow} from "../src/RentalEscrow.sol";

/// @notice Deploys RentalEscrow. TOKEN and ADMIN come from the environment (see README.md), so
/// the same script deploys with USDC today and with a mock CHF stablecoin later.
contract DeployRentalEscrow is Script {
    function run() external returns (RentalEscrow escrow) {
        IERC20 token = IERC20(vm.envAddress("TOKEN"));
        address admin = vm.envAddress("ADMIN");

        vm.startBroadcast();
        escrow = new RentalEscrow(token, admin);
        vm.stopBroadcast();

        console.log("RentalEscrow deployed at", address(escrow));
    }
}
