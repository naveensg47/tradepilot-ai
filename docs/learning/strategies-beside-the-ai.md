# Learning note: strategies beside the AI (ADR-0136)

## The problem in one line
You could adopt three strategies, but only one ran, and it switched the AI's own ideas off.

## Concepts
- **Netting.** Delta keeps one position per market. A buy and a sell do not live side by side, they
  cancel. That is why one trade holds a market until it ends.
- **Unseen data.** A search always finds something that worked in the past. Only the months it was
  not shown tell whether that was more than luck.
- **Idempotency.** The same candle event may arrive twice. A fixed key per candle and style means the
  second one finds the work done.

## Patterns used
- **Observer**: `DecisionPipeline` and `AdoptedStrategyRunner` both listen to `CandleClosedEvent` and
  do not know each other. Adding the runner made the pipeline smaller.
- **Check, act, check again**: the market is checked before the slow AI call and after it. The
  database still has the last word, because two checks can never fully close the gap.
- **Port and adapter**: `StrategyTrades` says what the runner needs; `JdbcStrategyTrades` answers in
  SQL, so the runner's tests need no database.

## How to explore
1. Strategies page: pick a strategy for one place and watch its note after the next candle.
2. API: `GET /api/v1/adopted-strategies/live`.
3. AI Insights: a signal that was not taken shows "Another trade was open".
4. Tests: `AdoptedStrategyRunnerTest` (rules) and `AdoptedStrategyTradesIT` (real database).
