# 0109 · Testnet or real Delta account, chosen in the app

Accepted (2026-12-21). V62.

## Context

Naveen asked to trade from his real Delta account and to switch between the Delta testnet and the
real account in the app, with the choice applied at once. Until now the account was fixed at start
by `DELTA_BASE_URL`, and `tradepilot.trading.live-enabled` (off) blocked real orders until the
Phase 5 go-live gate.

## Decision

- **One choice, stored.** `trading_account.venue` holds `TESTNET` (default) or `LIVE` for the
  exchange owner (ADR-0068). `ExchangeVenueService` answers the `ExchangeVenueSource` port and
  keeps the value in memory after the first read.
- **The adapter follows it on every call.** `DeltaRestClient` has one HTTP client and one signer
  per account; each call picks the account when it starts and keeps it for its retries. Product
  ids are cached per account (they differ). The price socket moves to the chosen account on
  `ExchangeVenueChangedEvent` and learns channel names again (the real host offers the order book
  channels the testnet refuses). `isTestnet()` still reads the host name, so a testnet setting that
  points at a real host is treated as real money.
- **A key per account.** `exchange_api_key` is keyed by `(user_id, venue)`; Settings › Exchange
  shows a testnet card and a real-account card. Each key is checked on its own account
  (`getBalance(venue, asset)`). `.env` fallbacks: `DELTA_API_KEY`/`SECRET` (testnet) and
  `DELTA_LIVE_API_KEY`/`SECRET` (real). The key of the account not in use can change while the
  other trades.
- **A switch is safe by construction.** It waits until no autopilot trade is open or being placed
  (each trade starts and ends on one account, with one key), takes the credential lock (IR-12), and
  to the real account needs: the server to allow it, a real-account key that Delta accepts (balance
  read first), and the password typed again (`PasswordConfirmation` port). Back to the testnet is
  one click. Trading mode (practice or real orders) is not changed by a switch.
- **Nothing straddles a switch.** `trade.venue` is stamped on insert; just before sending, the
  placer refuses a trade whose account is no longer the one in use. The wallet balance cache is per
  account, so a real trade is never sized from the testnet's balance.
- **Results stay apart.** The exchange ledger counts only the trades of the account in use, so
  testnet losses never use up the real account's daily loss limit, and testnet profit never loosens
  it. Trades show a "Real money" badge.
- **`live-enabled` now defaults to true** (`TRADEPILOT_TRADING_LIVE_ENABLED`). The switch is the
  gate. Set it false to keep a server on the testnet whatever is chosen.

The go-live check (ADR-0055) is shown in the confirmation, not enforced: Naveen asked for the
switch, and every manual setting stays his choice.

## Alternatives

- *Keep `DELTA_BASE_URL` and restart to switch.* Rejected: Naveen asked for a switch in the app.
- *Two gateways as two Spring beans.* Every module would have to pick one; one gateway that follows
  the choice keeps callers unchanged.
- *Switch with trades open.* Rejected: a trade's stop, exits and reconciliation must stay on the
  account and key that opened it.
- *Block real money until the go-live check passes.* Rejected for now; shown as a warning instead.

## Consequences

- The kill switch, panic button and reconciliation act on the account in use. On the real account
  they see every position there, including ones opened by hand: untracked positions pause new
  orders, and the panic button closes them. Use the real account only for the autopilot, or a
  Delta sub-account.
- Reports still mix testnet and real trades; splitting them is a follow-up.
- Rollback: switch back to the testnet in the app. V62 only adds columns with defaults.
