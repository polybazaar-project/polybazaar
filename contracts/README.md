<!-- Co-authored-by: Claude Code (Claude Opus 5.5) -->
# Smart contracts

`RentalEscrow` holds the rental price of a booking paid in USDC until the renter and the lender settle it (#554). Paying cash stays the default in the app; the escrow is the safer option.

| Who | Calls | Effect |
|---|---|---|
| Renter | `deposit(bookingId, lender, amount)` after `approve` | The price waits in the escrow. |
| Renter | `release(bookingId)` ("Satisfied") | The lender is paid. |
| Lender | `refund(bookingId)` ("Refund") | The renter is paid back. |
| Admin | `resolve(bookingId, payLender)` | Settles a dispute, paying the lender or the renter. |

`bookingId` is `keccak256` of the Firestore booking id. Disagreements and the 3-day deadline are tracked by the app, which notifies the admins (#561).

## Build and test

Install [Foundry](https://getfoundry.sh), then from this folder:

```sh
git submodule update --init   # forge-std
forge fmt --check
forge test
```

## Deploy on Arc testnet

Check these values against the [Arc docs](https://docs.arc.network) before deploying:

| | |
|---|---|
| Chain id | 5042002 |
| RPC | `https://rpc.testnet.arc.network` |
| Explorer | `https://testnet.arcscan.app` |
| USDC (ERC-20 interface, 6 decimals) | `0x3600000000000000000000000000000000000000` |
| Test USDC faucet | `https://faucet.circle.com` |

USDC is also Arc's gas token, so the deployer needs test USDC. Keep the deployer key out of git: put it in `contracts/.env` (ignored) or pass it on the command line.

```sh
export TOKEN=0x3600000000000000000000000000000000000000
export ADMIN=<the admin's wallet address>
forge script script/DeployRentalEscrow.s.sol \
  --rpc-url https://rpc.testnet.arc.network \
  --private-key "$DEPLOYER_KEY" --broadcast
```

The token and the admin can't be changed after deploying. To use a mock CHF stablecoin instead of USDC, or another admin (a multisig once there are several admins), deploy a new escrow.
