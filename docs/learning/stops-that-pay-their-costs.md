# Learning note: stops with room for a pullback and the costs (ADR-0118)

## The problem in one line
Costs are the same number of points however tight the stop is, so a tight stop loses to fees first. It also
sits inside the normal pullback that often comes before the real move.

## Concepts
- **Cost as a share of the risk.** Bitcoin at 45,000 costs about 63 points per round trip. With a 79
  point stop, costs are 80% of the risk; with a 190 point stop, a third.
- **Normal pullback.** The average 15m candle range (ATR) says how far price usually wanders. A stop
  closer than about one of those is hit by ordinary noise.
- **Same money at risk.** Widening the stop makes the position smaller, not the loss bigger.
- **No edge before costs.** A setup that averages zero before costs loses exactly its costs. Lower
  costs shrink the loss; only better choices of trade make a profit.

## Patterns used
- **Port and adapter**: the signal module asks `CostFloor`; the execution module, which knows the fee
  rates, answers with `CostStopFloor`. `TradeStopFloor` takes the larger of that and the pullback.
- **One check for every path**: `TypedPlanCheck` now also finishes code setups.

## How to explore
- Logs: `plan accepted as INTRADAY on 15m candles`; skips with "final target pays".
- Tests: `StopFloorTest`, `TradeStopFloorTest`, `CostStopFloorTest`, `DecisionPipelineOwnReadTest`.
- `TRADEPILOT_PULLBACK_ROOM=0` and `TRADEPILOT_STOP_COST_MULTIPLE=0` switch the two floors off.
