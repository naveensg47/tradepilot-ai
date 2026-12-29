# Testnet or real Delta account (ADR-0109)

## What changed
The Autopilot page has a **Delta account** card: the Delta testnet (demo money) or your real Delta
account (real money). The choice is stored and applied at once, with no restart. Each account has
its own API key in Settings › Exchange. Switching to the real account needs your password, a key
Delta accepts, and no open autopilot trade.

## Flow
```
PUT /api/v1/autopilot/venue {venue: LIVE, password}
  ExchangeVenueController -> PasswordConfirmation (user module, BCrypt)
  ExchangeVenueService.switchTo   @Transactional
     lockCredentials (same advisory lock as a key change, IR-12)
     no open trade? owner? server allows real money? key set up?
     gateway.getBalance(LIVE, USD)   -> Delta answers with the real key, or the switch is refused
     trading_account.venue = LIVE
     after commit: cache = LIVE, publish ExchangeVenueChangedEvent
                                          -> DeltaWebSocketStream reconnects to the real socket
Every Delta call: DeltaRestClient picks the venue once -> its RestClient + its DeltaSigner(key)
Every trade insert: trade.venue = venue now;  just before sending: still the same venue?
```

## Concepts
- **Port and adapter, again.** `ExchangeVenueSource` lives in `common`; execution answers it,
  exchange-delta asks it. Neither module depends on the other.
- **Breaking a bean cycle with `ObjectProvider`.** The service asks the gateway, and the gateway
  asks the service. Looking one side up lazily (`ObjectProvider.getIfAvailable()`) lets Spring
  build both.
- **After-commit side effects.** The in-memory choice and the event change only when the
  transaction commits (`TransactionSynchronization.afterCommit`), so a refused switch leaves
  nothing half-done.
- **Capture once, use for all retries.** A call reads the venue before its retry loop, so one call
  never sends its first try to the testnet and its retry to the real account.
- **Stamp and check.** The trade row records its account on insert; the order placer compares it
  with the account in use just before sending. A switch that slips in between cancels the order
  instead of sending it to the wrong place.

## Results of the two accounts (ADR-0153)
- **A filter belongs in the query, not on the screen.** The list asks for the newest 50 trades *of one
  account*. Filtering the newest 50 of both in the browser would silently miss older ones.
- **Make the caller choose.** `PerformanceSource.closedTrades(user, venue, since)` has no version
  without the account, so new code cannot mix the two by forgetting.
- **One bug hid in a rule, not a report.** The drawdown brake's query was the only one in
  `ExchangeTradeLedger` without `venue`. `SeparateAccountsIT` puts one trade on each account and
  checks every reader.

## How to explore
1. Settings › Exchange: save a real-account key. The log shows "Delta accepted the new LIVE
   exchange key".
2. Autopilot › Delta account: try the real account with a wrong password (400, nothing changes),
   then the right one. The log shows "switched the Delta account TESTNET -> LIVE (REAL MONEY)" and
   "Delta WebSocket connected to wss://socket.india.delta.exchange".
3. `SELECT user_id, mode, venue, venue_changed_at FROM trading_account;` and
   `SELECT id, symbol, venue FROM trade ORDER BY id DESC LIMIT 5;`
4. Switch back to the testnet with one click.
