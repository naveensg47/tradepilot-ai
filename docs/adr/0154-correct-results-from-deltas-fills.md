# 0154 · Correct wrong results from Delta's own fills

Accepted (2026-12-27). No migration.

## Context

PR 293 fixed two mistakes in how a closed trade's result was worked out: a market taken again within a
minute could get the exit of the trade before it, and a stop that closed the rest after a part was
sold at target 1 could be counted for the whole trade. The money on Delta was always right, only the
app's record was not. Trades closed before that fix keep their wrong numbers, and those numbers feed
the reports, the win rate per strategy, the size by recent results and the drawdown brake.

A result can also be an estimate: when Delta's history is late, the app closes the trade with the
latest price and says so. Nothing ever replaced that estimate.

## Decision

- **`ResultChecker` checks every closed trade once more, against Delta's fills.** It starts two
  minutes after the app does and takes 20 trades every five minutes. It only reads from Delta.
- **A result is written only when the fills prove it** (`FillAudit`). The position is followed from
  the entry until it is flat again. All of this must hold:
  - the entry order's fills add up to exactly the trade's contracts, at the trade's entry price;
  - fills on the other side close exactly that many, and no other order traded in between;
  - every closing order is in Delta's order history, at the same average price as its fills;
  - neither list came back as a full page, so nothing can be missing.
- **Otherwise the trade is left as it was recorded**, with the reason in the log.
- **The old result is kept.** The trade gets a `RESULT_CORRECTED` step with both results, and its note
  shows what it first said. When it closed does not change, so the result still counts on its own day.
- **Differences under one cent are rounding** and are not touched.
- Only trades of the Delta account in use are checked, because the key reads that account only.
- `TRADEPILOT_CHECK_RESULTS=false` turns it off.

## Why fills

An order says how large it was, a fill says what really changed hands. Delta's stop is created for the
whole trade, so after a part was sold its size is larger than what it closed. Fills also carry their
own time, which separates two trades that are seconds apart. Fees still come from the orders, as they
do when a trade closes, so a corrected trade is counted like every other.

## Alternatives

- *A one-time migration.* Rejected: SQL cannot ask Delta, and guessing which rows are wrong from the
  stored data alone is not safe.
- *A button.* Rejected: until someone pressed it, sizes and limits would go on using wrong numbers.
- *Columns for the old result.* Not needed: the trade's history already keeps what happened, in order.
- *Leave them alone.* Would be right if the fills could not prove a result. They can.

## Consequences

- Reports, win rates and the drawdown brake may change a little after the first start. That is the
  point; each change is in the log and in the trade's history.
- The AI's own review of a trade is not written again, so its text can still speak of the old result.
- How far back Delta keeps fills is not documented. Trades it no longer shows stay as recorded and are
  tried again at the next start.
- Tests: `ResultCheckerTest`, `SeparateAccountsIT`, `DeltaExchangeGatewayTest`.
- Rollback: turn it off, or revert the PR. The old result can be read from the trade's history.
