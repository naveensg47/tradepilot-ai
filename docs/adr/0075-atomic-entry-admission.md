# ADR-0075: One entry at a time per account, one live trade per market

**Status:** Accepted (2026-12-16; Sprint 01.1 independent review, Naveen: "take action on PRs")

## Context
The Sprint 01.1 validation (ChatGPT, PR #113) showed that two signals checked at the same moment
both saw an empty ledger: BTC and gold were each allowed 3%, 6% in total against a 4.5% shared cap
(ADR-0062). Claude's review traced it to the live path. The AI's 5m reads run on their own
virtual thread per candle (`DecisionPipeline.onCandleClosed` is `@Async`), and so do ready trades
(`ReadyTradeFirer.fireAsync`). Each publishes `SignalCreatedEvent` into
`PreTradeCheckRunner`, which **reads** the open trades (`PreTradeGate.check`), **decides**, and
only then **writes** the reservation: the stored check (paper) or the `PLACING` trade row
(exchange). Nothing held the steps together, so:

1. BTC and gold could both pass the shared cap (finding F1), and
2. a ready trade and a fresh read of the **same** market could both pass "already in a trade" and
   both be sent. Delta nets one position per market, so that doubles the position under two
   brackets. No database rule stopped it.

The review also found that the freshness check only refused signals that were too old, not ones
dated in the future (finding F3), and that the swing trail (ADR-0073) treated candles either side
of a feed gap as neighbours.

## Decision
1. **One entry at a time per account.** `execution.precheck.EntryLock` holds a fair lock per
   account around the check, its record and, in exchange mode, the order. The `PLACING` row (and
   the paper check row) is the reservation, so the next entry's check sees it. An entry waits at
   most `tradepilot.trading.entry-lock-wait` (30 s) for the previous one; after that it is skipped
   and logged, because its signal would fail the 60 s freshness rule anyway. Accounts never wait
   for each other.
2. **The database keeps one live trade per account and market** (Flyway V42, partial unique index
   on `trade (user_id, symbol)` for `PLACING`, `UNCONFIRMED`, `WAITING_FOR_ENTRY`, `OPEN`). It is
   the backstop if the lock is ever bypassed; `BracketOrderPlacer` treats the violation as
   "already in a trade" and sends nothing.
3. **No signal from the future.** `PreTradeGate` refuses a signal whose candle closed more than
   5 s after the server's clock (`STALE_DECISION`, with its own message). Every signal is made after
   its candle closed, so a later close means a wrong clock or candle time.
4. **Swings need back-to-back candles.** `StopRules.swingStop` skips a pivot when a candle is
   missing among it and its neighbours; the ATR trail stays the fallback.

## Alternatives considered
- **Database row lock (`SELECT ... FOR UPDATE` on the account's discipline profile).** Survives a
  second app instance, but needs one transaction spanning three modules and the exchange call.
  The app runs as one instance (ADR-0001); revisit if that changes.
- **Reserve, release the lock, then send the order.** Shorter lock, but the kill gate (ADR-0069)
  wraps reserve and send together; splitting them would need a second reservation state. A held
  lock during one order send only delays the same account's next entry by a few seconds.
- **Keep the gate-level test that asserted 6%.** It documented the bug as passing behaviour; it is
  replaced by a runner-level test that asserts the checks never overlap.

## Consequences
- Two simultaneous signals for one account are admitted in arrival order; the second sees the
  first trade and the shared cap applies.
- V42 fails to apply if a database already holds two live trades in one market; close one on
  Delta and let reconciliation record it first.
- Multi-instance deployment would need the database lock alternative.
