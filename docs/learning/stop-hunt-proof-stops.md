# Stop-hunt-proof stops (ADR-0060)

## What changed
Stops no longer sit right under an obvious swing low, a round number, or inside the market's
normal wick. And when a quick wick still takes a stop and the price closes straight back, the
autopilot gets one more go at the same idea, with a stop beyond the wick.

## Flow
```
AI plan (entry, stop, TP1-3)
  → SetupEvaluator.evaluateAiPlan
      stop floor / widest / reward checks
      → StopPlacement.place  (CandleStopPlacement → StopGuard, pure)
           buffer = max(0.5 x average wick, 0.1 ATR)
           swing low/high or round number within a buffer → stop goes a buffer past it (max 1 ATR)
      moved stop kept only if it still passes widest, reward-to-risk and one-contract checks

Trade closed at STOP_LOSS
  → entry-chart candle closes → ReEntryWatcher
      JdbcStopOuts: stopped in the last 30 min, no re-entry yet, not a re-entry itself
      ReEntryRule (pure): wick <= 1 ATR past stop, close back >= 0.1 ATR, TP1 still ahead
      → ready_trade (FIRED, re_entry_of_trade = stopped trade, unique) → ReadyTradeFirer
      → same checks, sizing and discipline layer as any trade
```

## Concepts
- **Stop hunt / liquidity sweep:** price pushed through a level where many stops rest, filling
  big orders against them, then reversing.
- **Buffer from wicks:** the average wick says how far noise reaches on this market today.
- **Ports and pure rules:** `StopGuard` and `ReEntryRule` have no I/O, so the tests feed them
  candles; Spring wires the candle store and database around them.
- **Idempotent once-only:** the unique column plus `INSERT … ON CONFLICT DO NOTHING` makes a second
  re-entry for the same trade impossible, even if two checks race.

## How to explore
- Read `StopGuardTest` and `ReEntryRuleTest` in `modules/signal/src/test/.../stops` and `reentry`.
- `ReEntryStoreIT` shows the database side.
- Watch the log for "Stop guard XAUTUSD LONG: Stop moved from … to …" and "RE-ENTRY #…".
- Tune `tradepilot.signal.stop-guard.*` and `tradepilot.signal.re-entry.*` in `application.yml`.
