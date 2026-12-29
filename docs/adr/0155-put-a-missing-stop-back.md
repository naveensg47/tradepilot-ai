# ADR-0155: Put a missing stop-loss back on Delta

**Status:** Accepted (2026-12-27; Naveen asked to complete the remaining work, this gap was found in the check before the Monday reopening)

## Context
Every trade is sent with its stop-loss on Delta (ADR-0024). When that stop was gone while the trade
was still open, reconciliation said so and paused new trades, and that was all. The trade manager
still watched the stop, but only on the testnet's real-market trades (ADR-0113) and only while the
app runs. A Mac that sleeps left the trade with no stop at all, and on the real account, where
Delta's stop decides, nothing closed the trade even while the app ran.

## Decision
`StopRestorer` runs in every reconciliation pass (20 seconds), under the lock shared with the trade
manager, and puts the stop back as a separate reduce-only stop order (`tps-<trade>-<n>`).

| Must never happen | How |
|---|---|
| Replacing a stop that just fired | Missing on two passes in a row, then orders and positions are read once more right before sending |
| Two stops | Each try has its own client order id, looked up before it is used, so a lost answer is found and not sent again. If the first stop shows up after all, it is set to the current price and the put-back one is cancelled |
| Opening a position | Reduce-only, for exactly the contracts still open. Cancelled when its trade ends, replaced when a part was taken off |
| A looser stop | It goes where the trade's stop is now (`trade_management.stop_now`), a little further out on the testnet as before (ADR-0113) |

- **Price already past the stop:** Delta would fire or refuse it at once, so the trade is closed at
  market, as the missing stop would have done.
- **Delta refuses or does not answer:** new trades stay paused, the reason is shown, and the next
  pass tries again. After 20 lost stops for one trade the app stops trying and says so.
- **Being closed, or another size on Delta:** left alone; the existing messages cover it.

The trader is told by a line in the trade's history and on the chart, and by a Telegram message
under "Delta or price problems". The pause message no longer says that open trades keep their stop
on Delta when a missing stop is the problem.

## Alternatives considered
- **Delta's bracket for an open position** (`POST /v2/orders/bracket`). It adjusts its size by
  itself, but we could not confirm that it takes a client order id, which is what rules out a second
  stop after a lost answer. Its behaviour next to a take-profit that is still there is not documented either.
- **Put it back on the first pass.** Rejected: a stop that is firing is also not on the book.
- **Close the trade when its stop is missing.** Rejected: it ends good trades for a repairable fault.
- **Also put back a missing take-profit.** Left out: it does not protect against a loss.

## Consequences
- No migration: tries are counted on Delta through the client order ids, and `trade_event` takes any type.
- A trade can be without a stop on Delta for up to about 40 seconds, plus the time the app is not
  running. The app cannot put a stop back while the Mac sleeps.
- After a part of a trade is taken off, a put-back stop is too big for up to 20 seconds. It can only
  reduce, and it is replaced on the next pass.
- An entry that is only partly filled still only pauses new trades: the rest of the order carries its
  own stop, so adding one could make two.
- Tried with the whole app against a stand-in for Delta, not against Delta itself.
