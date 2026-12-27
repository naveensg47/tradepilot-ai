# Learning note: correcting old results safely (ADR-0154)

Fixing a bug stops new mistakes. It does not repair the numbers the bug already wrote. This change does
that repair, and most of it is about when *not* to write.

## Read it in this order

1. `FillAudit`: a pure function. It gets a trade, Delta's fills and Delta's orders, and returns either a
   proven result or the reason it cannot be sure. No database, no network, so every rule has a small test.
2. `ResultChecker`: fetches the data, a few trades at a time, and writes a proven result.
3. `DeltaExchangeGateway.window`: reads one page of history and *fails* when the page is full.
4. `TradeEventType.RESULT_CORRECTED`: the step that keeps the old result.

## Ideas worth noticing

- **Orders say what was asked, fills say what happened.** A stop for 10 contracts may close only 4,
  because 6 were already sold.
- **Prove, do not guess.** The position is replayed fill by fill. If it does not start at zero, reach
  exactly the trade's size and end at zero, something else traded in that market and the trade is left
  alone.
- **Two sources must agree.** Prices are compared between fills and orders. If a field ever changes its
  meaning at Delta, the check stops writing instead of rewriting every trade.
- **A cut-off list looks like a complete one.** A full page is treated as an error, because a missing row
  cannot be seen.
- **Audit log before columns.** The history table already stores "what happened, when, in words". The old
  result fits there, so no migration was needed.
- **Failures are retried, answers are not.** When Delta is down, the trade is tried again in five
  minutes. When Delta answered, it is not asked again until the next start.

## Try this

- In `ResultCheckerTest`, remove a fill from a test and read the reason `FillAudit` gives.
- Search the app's log for `result corrected` and compare it with the trade's history on the Trades page.
