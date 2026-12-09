# Phase 3 learning guide: proving a strategy before it trades

Phase 2 made the autopilot trade. Phase 3 asks whether it *should*. The first part, 3a, is a
**backtest**: it replays the stored candles through the exact rules the autopilot uses, with a
simulated broker that charges fees. It reports what would have happened. Each set of rules is saved
as a **strategy version**, so results of different rules are never mixed up.

Decisions and alternatives: [ADR-0027](../adr/0027-phase-3a-backtest-and-strategy-versions.md).

## 1. What got built, in the order to read it

| Step | Where (under `backend/`) | What to look at |
|---|---|---|
| 1 | `modules/risk/.../discipline/DisciplineRules.java` | Pure functions pulled out of `DisciplineEngine`, so the live gate and the backtest share one copy |
| 2 | `modules/execution/.../manager/StopRules.java` | Now `public`: the trade manager's price rules, reused as they are |
| 3 | `modules/backtest/.../strategy/StrategyConfig.java` | Every rule as one value; `fingerprint()` and `with(overrides)` |
| 4 | `modules/backtest/.../engine/BacktestEngine.java` | The replay: `run()` walks signal candle closes, and the inner `Run` class holds the balance, the open trade and the day's counters |
| 5 | `modules/backtest/.../engine/FeeModel.java`, `BacktestMetrics.java` | Fees with GST; drawdown, profit factor, average R |
| 6 | `app/.../db/migration/V14__create_backtest.sql` | `strategy_version` (unique fingerprint) and `backtest_run` (JSONB results) |
| 7 | `modules/backtest/.../BacktestService.java` | Loads candles, signals and events, one run at a time, saves and prunes |
| 8 | `modules/api/.../backtest/BacktestController.java` | `POST /api/v1/backtests` and friends |
| 9 | `modules/analysis/.../indicator/IndicatorSeries.java` | Memoisation: each bar's snapshot is computed once (5 s down to 0.2 s) |

## 2. Concepts

**Reuse beats re-implementation.** A backtest is only worth something if it runs the same rules as
live trading. Copying the rules into a "backtest version" is quicker on day one, but the two drift
after the first change. Here, each rule lives in one pure class (`DisciplineRules`, `StopRules`,
`SetupEvaluator`, `PositionSizer`), and both the live services and the engine call it. That is the
payoff of keeping rules free of I/O since Phase 2a.

**Pessimism is a feature.** A candle shows its high and low but not their order. If one candle
touched both the stop and the target, an optimistic backtest counts a win, and a pessimistic one
counts a loss. We pick the loss, because the go-live gate compares real results with this
prediction, and the prediction must not flatter the strategy. The same goes for gaps (the fill is at
the open, not the stop), slippage (one tick per exit) and fees.

**Fees can eat a strategy.** Fees are a percentage of the *position*, while risk is the distance to
the *stop*. On a 15-minute BTC trade with a stop about 120 points away, a round trip costs about
0.07 % of the position plus GST, which is roughly 0.7R. A strategy that averages +0.5R before fees
loses money after them. `averageR` in the result is after fees, so it answers the real question.

**Fingerprints for versioning.** Two rule sets are "the same strategy" exactly when every value
matches. Hashing the values in a fixed order (with `0.50` and `0.5` written the same way) gives a
short id. `INSERT ... ON CONFLICT DO NOTHING` then makes "find or create" safe, even when two runs
start at once. This is content addressing, the same idea Git uses for commits.

**Memoisation.** `IndicatorSeries` is immutable, so a value computed once never changes. Keeping
each bar's snapshot in an array, and the two percentile inputs as plain `double[]`, turned an
O(n × window) walk through ta4j lookups into array reads.

## 3. Try it

1. Start the app as usual. Sign in with Postman (**Auth › Log in**).
2. **Backtests › Run a backtest** posts `{"symbol":"BTCUSD","days":90}`. Look at
   `summary.metrics` (after-fee numbers), `result.skipped` (why ideas were not taken) and
   `strategy.fingerprint`.
3. Run it again with `"overrides":{"trailAtrMultiple":3}`. The fingerprint changes, and the old run
   keeps its own version.
4. Try `"source":"RECORDED_AI"` once the autopilot has made signals on 15m. It replays only the
   AI's own picks.
5. In the database: `SELECT id, symbol, timeframe, metrics->>'netPnl', strategy_version_id FROM
   backtest_run ORDER BY id DESC;`

## 4. Explore further

- In `BacktestEngine.Run.manage`, swap the stop check and the target check, and watch the
  `whenOneCandleTouchesTheStopAndTargetOneTheStopWins` test fail. That test is the pessimism rule.
- Set `tradepilot.backtest.taker-fee-pct` to `0` and compare `averageR` on 15m with 1h.
