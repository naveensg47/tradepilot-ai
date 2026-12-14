# Measure first: execution, funnel and trade-map replay (ADR-0063, Phase A)

## Why measure before adding trades
More trades only help if each kind of trade pays after fees. Before adding scanners, strategies
or "missed entry" recovery, Phase A answers three questions with numbers:

| Question | Report | Endpoint |
|---|---|---|
| Do our orders fill where we planned, and fast? | Execution quality | `GET /api/v1/reports/execution?period=week` |
| Where do ideas get lost on the way to a win? | Opportunity funnel | `GET /api/v1/reports/funnel?period=week` |
| Would the AI's trade maps have made money? | Trade-map replay | `POST /api/v1/reports/map-replay?days=14` |

Nothing here changes how trades are taken. All three only read.

## Flow
```
analysis_run ─┬─> ready_trade ──> trade ──> trade_event
              │        │            │
              │        │            └─> ExecutionQualityCalculator (pure) -> execution report
              │        └─> MapReplayEngine (pure) + 1m real-market candles -> replay report
              └──────────────> JdbcFunnelSource (counts per step) -> funnel report
```

## Concepts
- **Slippage in R:** points mean different things on gold and BTC. Dividing by the planned risk
  (|entry - stop|) makes them comparable: 0.1 R slippage eats a tenth of every loss's size.
- **Percentiles, not averages, for latency:** one 2-minute outlier hides in a mean; the p90 shows
  how slow the slow cases are.
- **Funnel analysis:** count each step from top to bottom; the biggest drop is where to look.
- **Counterfactual replay:** "as lived" vs. "to expiry" isolates one decision (replacing ideas
  early) while keeping everything else equal.
- **Conservative path inside a candle:** with only 1-minute OHLC you do not know which came first,
  the high or the low. Assuming the stop first when both are inside one candle biases results
  down, which is the safe side for a profit claim.
- **Confidence range:** with n trades of R values, average +/- 1.96 x stdev / sqrt(n). Below 10
  trades the range is not shown, because it would mislead.
- **Ports and pure cores:** each report has a pure calculator (easy to unit test) and one JDBC
  source behind an interface (the only part touching the database).

## How to explore
1. `ExecutionQualityCalculatorTest`: slippage sign for longs and shorts, fill rate, fees vs. risk.
2. `MapReplayEngineTest`: stop-first, no-chase, the 1m path, time stop, the plan's half at TP1.
3. `MapReplaySummaryTest`: windows, splits and when the 95% range appears.
4. Run the app, then in Postman "Reports": Execution quality, Opportunity funnel, Trade-map replay.
5. Change `tradepilot.map-replay.time-stop` in `application.yml` and replay again to see how a
   tighter time stop changes the result.
