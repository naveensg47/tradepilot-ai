# ADR-0055: Performance report and go-live readiness check

**Status:** Accepted (2026-12-14; Phase 5, implements ADR-0014 section 5 and the HLD "Go-live gate")

## Context
The autopilot trades on the Delta testnet every day. Naveen decided (2026-12-11) that real money
stays off until weeks of profit after fees. "Weeks of profit" needs numbers everyone agrees on,
computed by code: win rate alone misleads (a 70% win rate can lose money), so the standard
measures are needed, and the go-live gate in the HLD must be checked by code, not by eye.

## Decision
1. **A read-only `journal.performance` package.** It reads `trade` (closed, filled trades),
   `pre_trade_check`, `discipline_event` and `trade_event` with plain SQL and writes nothing, so
   the report can never change how the autopilot trades. No migration.
2. **Standard numbers, all after fees:** trades, win rate (break-even counts as a loss), net
   result, fees, average win and loss, **expectancy** (average result per trade, also in R),
   **profit factor** (won ÷ lost), best and worst trade, **maximum drawdown** (deepest fall of the
   running result below its high, in money and as % of the balance at that high), win and loss
   streaks, a per-instrument split and the equity curve. Periods: week, month, quarter, all.
   `PerformanceCalculator` is a pure function so every number is unit-tested by hand.
3. **Discipline record:** ideas blocked by the rules, trades placed although their check said no
   (must be 0), safety stops (kill switch, daily loss limit, break after losses; not news or
   weekend pauses) and mismatches with Delta.
4. **Go-live readiness (`GoLiveGate`)**, thresholds in `tradepilot.go-live.*`: at least 28 days and
   50 closed trades on the testnet, positive expectancy, drawdown within 10%, no trade past a
   safety check, and no mismatch with Delta in the last 14 days. Ready only when every measured
   check passes.
5. **Backtest agreement is shown as "not measured".** Since ADR-0039 the AI writes its own plan
   for every trade, so there is no single strategy version whose backtest could be compared. It is
   listed so the gap is visible, not hidden. Shadow mode can fill it later.
6. **Endpoints:** `GET /api/v1/reports/performance?period=week|month|quarter|all` and
   `GET /api/v1/reports/go-live`. The check reports; it does not switch anything. Turning on real
   money stays a deliberate step for Phase 6.

## Alternatives considered
- **Store daily snapshots in a table:** faster for years of data, but a few hundred trades are
  read in milliseconds, and recomputing means a fixed bug fixes past reports too.
- **"Unresolved mismatches" from the reconciler's live state:** the state is in memory and resets
  on restart; a recent-window count from the audit log is durable and explainable.
- **Block the switch to real money in code now:** there is no real-money switch yet (Phase 6);
  the gate will be wired to it then.

## Consequences
- The Reports page can show exactly why the app is or is not ready for real money.
- Paper-mode checks are not trades and do not count; only filled testnet trades do.

## Amendment 1 (2026-12-21): buys vs sells and market kind tables (U08)

The requirements ask Reports to split results per instrument, per side and per kind of market.
Per instrument was already there. This amendment adds the other two to the same report.

- **Per side:** `bySide` always has two rows, `LONG` (buys) and `SHORT` (sells), even when one has
  no trades, so a side that never traded shows as zero instead of disappearing.
- **Per market kind:** `byMarketKind` uses the label the code's classifier stored on the read that
  decided the trade (`analysis_run.regime`: `TRENDING_UP`, `TRENDING_DOWN`, `RANGING`, `CHAOTIC`),
  joined through `trade.decision_id`. It is the market *when the trade was decided*, never a label
  computed afterwards, so nothing from later leaks in. A read that stored no label gives `UNKNOWN`
  ("Not recorded" on the page), and the join is a `LEFT JOIN`, so no trade is dropped.
- **Counts reconcile:** each table's trades and money add up to the report's totals; a unit test
  checks this. Money is after fees in the settlement asset, so BTC and gold can share a row; raw
  price points are never added together.
- **No migration:** the label already exists on every read; the report only reads it.

Alternatives considered: re-classifying the market at report time (would use data the autopilot
did not have, and change past reports when the classifier changes); a stored per-trade column
(needs a migration and a back-fill for a value the join already gives).
