# ADR-0066: Replay any past day on the chart

**Status:** Accepted (2026-12-15; daily idea approved by Naveen)

## Context
The trade-map replay (ADR-0063, Phase A) answers "how did the AI's plans do over N days" as
numbers. It does not let the trader *see* a day: where the AI drew its plans, when a trigger
traded, where the trade went in, which target it hit and where it came out. Naveen approved
replaying any past day on the chart at 10x speed, showing plans, triggers, entries and exits,
reusing the map replay where possible.

## Decision
1. **One read-only endpoint.** `GET /api/v1/reports/day-replay?symbol=XAUTUSD&date=2026-12-14`
   returns the day (midnight to midnight IST, up to now for today, at most 30 days back):
   candles, plans, trades and a timeline of moments (`PLAN`, `TRIGGER`, `PLAN_ENDED`, `ENTRY`,
   `ENTRY_MISSED`, `TARGET`, `EXIT`) in plain words. No AI call, no order.
2. **Reuse the map replay.** Candles are the same real-market 1-minute candles
   (`MapReplayService.oneMinuteCandles`, fetched once into `research_candle`); each plan also
   carries `whatIf` / `whatIfR` from `MapReplayService.toExpiry`, the map replay's
   "left to run to expiry" result after costs. When the 1-minute history cannot be loaded, the
   app's own 5-minute candles are shown with a note.
3. **Data.** `ready_trade` (plans; re-entries flagged), `trade` (the signed-in account's trades,
   linked to their plan through `ready_trade.fired_decision_id`) and `trade_event` target notes.
   No migration.
4. **Playback in the browser.** The frontend reveals candles minute by minute on the same
   Lightweight Charts chart: 10x by default (one 1-minute candle every 6 seconds), with faster
   speeds (60x, 300x, 1200x), pause, step to the next moment, and a time slider. A plan's trigger,
   stop and targets show as lines while it is armed; entries, targets and exits are chart markers;
   the timeline beside the chart highlights the latest moment. The server sends the whole day once
   (~1,440 candles), so playback needs no further requests.

## Alternatives considered
- **Stream the day from the server at playback speed (SSE).** Pause, seek and speed changes would
  need server state; the whole day is small enough to send once.
- **Re-run the AI on the day.** Costs money and would not show what really happened.
- **Use 5-minute candles always.** At 10x a 5-minute candle appears every 30 seconds, too coarse to
  see a trigger trade; 1-minute history is already fetched for the map replay.

## Consequences
- The first replay of a day older than the stored history takes a few seconds (history fetch).
- At 10x a whole day takes 2.4 hours; the faster speeds and the slider are there for that.
- Trades show only for the signed-in account; plans are the shared AI map.

## Amendment 1 (2026-12-16): replayed trades send prices as decimal strings (IR-09)

Sprint 00 (B00-18) found that `DayTrade` prices and money went out as JSON numbers while
`ReplayTrade` in the frontend, and every other trade endpoint, use decimal strings. `DayTrade`'s
`plannedEntry`, `entryPrice`, `stopPrice`, `exitPrice` and `pnl` now use `PlainDecimalSerializer`
(plain form, never exponent form; null stays null). The frontend already reads them with
`Number(...)`, so no screen change. Plan levels, candles and event prices stay numbers, as their
types say: they are chart coordinates, not money. Evidence: `DayTradeJsonTest`.
