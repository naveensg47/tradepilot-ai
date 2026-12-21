# 0102 · Prospective observations independent of execution

Reserve V60. Capture only on the application feed, never research candles. One immutable prediction per market and five-minute interval before the next entry open. No historical backfill. Wait for a decision or late in the interval, then freeze even when no AI verdict exists. A missing AI verdict is not a decline. No model requests, order actions, private notes, prompts or user identifiers in shared observations. Scope account outcomes by authenticated principal at read time.

Version 1 evaluates the four #206 roles on the same 12 complete forward bars with ADR 0067 costs under normal and 1.5x assumptions. Breakout and movement diagnostics are separate from the paired sweep cohort. Precommit a fragile breakout if the signal closes less than a quarter of its range beyond the prior 20-bar edge. Actual failure means the next close returns to or inside that edge. Compare directional movement from the previous 24 completed rolling hours to the fixed research targets plus friction. No parameter is written back to trading settings.

Report evidence only. Require a minimum number of changed decisions, complete observations, positive and improved net mean under both cost assumptions and no increase in cumulative point drawdown before flagging a candidate for independent review. No automatic promotion. Overlapping horizons are dependent. Neither potential nor historical performance establishes a live edge.

## Operating contract

* Spring checks BTCUSD and XAUTUSD every 30 seconds. For the just-closed 5m bar accept the first original decision matching its close, excluding fired derivatives. Without a decision wait until 210 seconds elapsed. Never insert beyond the following open. At least 21 consecutive bars are needed. Movement needs 288. Insufficient history is not a negative forecast. Regime uses the decision label when available, otherwise the existing classifier when history permits.
* Score the unobserved confirmation candle separately from the next 12 bars starting at entry. Resolve once. Retry gaps for one hour after maturity, then mark incomplete. Outages before capture produce no observation. The ledger is prospective and does not guarantee uninterrupted coverage. Keep it independent of signal and execution paths.
* Technical uses sweep reclaim 20. AI follows the recorded side or stays flat. Veto requires agreement. Advisory keeps the technical side, preferring eligible linked timing, stop and TP1, then aligned direct advice and otherwise technical fallback. No new LLM calls. Unavailable verdicts are omitted from all paired means. Stop precedes TP1 on ambiguous bars. Breakout 20 with EMA 50 and the one-bar watch are separate diagnostics. Movement compares ADR 0101 directional medians with research target plus estimated round-trip friction, prioritizing sweeps over breakouts.
* Use the instrument replay fee rates, spread, tick slippage, tax and flat funding proxy. Stress by 1.5. Paper results use the authenticated user's allowed PAPER checks recorded by activation and apply estimated two-market-fill costs to recorded R. Accepted and rejected count individual account checks in either mode. Missed counts linked unfilled expired orders. Plan expiries and invalidations are shared market counts. These rolling populations may predate the ledger.
* GET /api/v1/reports/forward requires authentication and returns non-cacheable, per-symbol 7, 14 or 30 day results. Last 80 snapshots support drill-down. Session and regime rows each partition the same overall sample. Review defaults are 100 paired observations and 30 outcome or direction changes per comparison, configurable via tradepilot.forward.min-pairs and tradepilot.forward.min-changes. Gaps block review. Thresholds are diagnostic engineering defaults, not statistical significance. Review the underlying coverage and independent periods manually.
* Deploy migration before the new collector. No trading configuration changes. No historical rows are synthesized. A roll back to older binaries leaves the additive table intact. Do not drop evidence or overwrite version 1 assumptions.

## Amendment 1 (2026-12-21): instruments from configuration

The collector and `GET /api/v1/reports/forward` had BTCUSD and XAUTUSD written into the code,
while every other feature reads its instruments from configuration. A market added there would
have been skipped silently here, and `ForwardModel.costs` would have scored any symbol other than
XAUTUSD with Bitcoin's fees.

* Instruments now come from `tradepilot.forward.symbols` (default XAUTUSD, BTCUSD), and
  `tradepilot.forward.enabled` (`TRADEPILOT_FORWARD_ENABLED`) can switch the collector off.
* Fees, ticks, spread and the point target are one profile per instrument in `ForwardModel`. An
  instrument without a profile is refused at both entry points: the collector logs one warning and
  skips it, and the endpoint answers 400. So live data is never scored with another market's
  costs. (Direct calls with synthetic symbols, used by the integration tests to isolate their
  rows, still fall back to the Bitcoin profile.)
* Version 1 snapshots and their assumptions are unchanged; existing rows stay comparable.

Known limitation, unchanged: the hypothetical entry is the open two bars after the decision candle
opened, so the ledger measures an entry up to five minutes later than the live autopilot can take.
