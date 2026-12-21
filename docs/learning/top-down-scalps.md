# Learning note: no time stops, a one-sided map, top-down scalps (ADR-0116)

## The problem in one line
Trades were closed because the clock ran out, buy and sell ideas waited side by side and knocked
each other out, and a scalp could be taken from the last 5 minute candle against the bigger charts.

## Concepts
- **Top-down reading.** Professionals read the biggest chart first (where is the market going, where
  are the big levels), then the middle chart (the setup), then the small chart (the exact entry). A
  5 minute candle on its own is mostly noise; it only means something inside the 15m and 1h picture.
- **Market structure.** Higher highs and higher lows = rising, lower highs and lower lows = falling,
  anything else = sideways. `PriceActionReader.structureOf` already reads it per chart.
- **Why a time stop hurts here.** A trade's stop already says where the idea is wrong. Closing it
  earlier because it is slow turns a trade that might still work into a sure small loss plus fees.
- **One side per market.** On one exchange account, a buy and a sell on the same market cancel each
  other. Holding ideas on both sides means the second to fire closes the first.

## Patterns used
- **Guard in front of an existing check**: `TypedPlanCheck` runs the normal plan check, then only for
  a SCALP asks `FrameAgreement` whether both bigger charts work against it.
- **Config switch with a safe default**: `time-stop-bars: 0` means "off"; any value above 0 brings the
  old rule back without code changes.
- **Overload for old callers**: `ReadyTradeBook.arm(...)` keeps its old signature and delegates to the
  new one with `takenNow = null`.

## How to explore
- Logs: `scalp LONG refused: A buy scalp works against both the 15m falling and 1h falling charts`,
  `ready trade SHORT at ... dropped: this read is on the LONG side`, and trade-map REPLACED rows with
  "the map holds one side only".
- Tests: `FrameAgreementTest`, `ReadyTradeBookTest` (one-side cases), `TradeManagerTest`
  (`noTradeIsClosedBecauseTimePassed`).
- Turn the time stop back on: `TRADEPILOT_TIME_STOP_BARS=24`.
