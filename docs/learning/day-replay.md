# Day replay (ADR-0066)

## What changed
Reports › Replay a day: pick gold or Bitcoin and a day, press Play. The chart rebuilds that day
minute by minute (10x by default, faster if you like). The AI's plans appear as dashed lines when
it drew them, the trigger flashes when the price reached it, entries, targets and exits show as
markers, and a timeline beside the chart explains each moment in plain words. Plans that never
fired also say what would have happened if left to run ("would have won +1.4 R").

## Flow
```
GET /api/v1/reports/day-replay?symbol=XAUTUSD&date=2026-12-14
  ReportsController → DayReplayService.day(user, symbol, date)
    DayReplaySource (JDBC)         ready_trade · trade · trade_event (targets)
    DayEvents.build                one timeline, plain words, sorted (pure)
    MapReplayService.oneMinuteCandles   real-market 1m candles (fetched once, ADR-0063)
    MapReplayService.toExpiry           each plan "left to run", after costs
  → DayReplay { candles, plans(+whatIf), trades, events, note }

Browser (frontend PR): useDayReplay → playback clock (speed × real time)
  visible candles = candles with time ≤ clock;  lines = plans armed at clock;
  markers = events with at ≤ clock;  timeline highlights the last moment
```

## Concepts
- **Replay vs backtest.** A backtest asks "what would rules have done"; a replay shows "what did
  happen". The `whatIf` per plan bridges the two for plans that never fired.
- **Event sourcing light.** The app already keeps append-only facts (plans, trades, trade events);
  a replay is just reading them back in time order.
- **Client-side playback.** Sending the whole day once and moving a clock in the browser makes
  pause, seek and speed instant, with no server state.
- **Time zones.** A trader's "day" is IST midnight to midnight, which is 18:30 UTC the day before.

## How to explore
- Postman: Reports › Day replay.
- Tests: `DayEventsTest`, `DayReplayServiceTest`.
- Log: `Day replay XAUTUSD 2026-12-14: 1440 1m candle(s), 9 plan(s), 2 trade(s), 31 moment(s)`.
