# Learning note: scalp, intraday and swing trades (ADR-0114)

## The problem in one line
The AI looked at the big charts but every plan was judged with a 5 minute ruler, so only scalps
passed.

## Concepts
- **ATR (average true range)** is "how big a normal candle is". A 1 hour gold candle is several times
  a 5 minute one, so a sensible stop on the hourly chart is several times wider.
- **Trade type = which chart the idea lives on.** A swing's stop sits beyond an hourly level, its
  targets are the next hourly levels, and it needs hours to play out. The stop check, the trailing
  stop and the time stop must all use that chart, or the trade is killed for being what it is.
- **Same risk, different size.** Risk per trade stays 3%. A wider stop just means fewer contracts.

## Patterns used
- **Strategy lookup per type**: `TradeTypes` maps a type to its `StyleProfile` and measures that
  chart's ATR now. Adding a "position" type later is a new profile, not new code paths.
- **Decorator around an existing check**: `TypedPlanCheck` picks the limits and then calls the
  unchanged `SetupEvaluator.evaluateAiPlan`, adding the type to the accepted signal.
- **Optional collaborator**: `DecisionPipeline` and `ReadyTradeFirer` get `TypedPlanCheck` through an
  `@Autowired(required = false)` setter, so old unit tests keep the old behaviour.
- **Backward-compatible data**: new nullable columns (V66) and `COALESCE` in the trade manager's seed
  query, so old trades are managed exactly as before.

## How to explore
1. Logs: `AI plan accepted as SWING on 1h candles (normal range 14 points)`.
2. SQL: `SELECT trading_style, count(*) FROM signal GROUP BY 1;`
3. Trades page: the Scalp / Intraday / Swing tabs and the results card per type.
4. Instrument chart: each live trade's lines are named, for example "Swing #61 TP1".
5. Turn it off: `tradepilot.signal.trade-types.enabled: false`.
