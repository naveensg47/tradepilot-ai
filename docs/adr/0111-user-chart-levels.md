# ADR-0111: The trader's own chart levels (Telegram ping and AI read)

**Status:** Accepted (2026-12-21; daily idea approved by Naveen)

## Context
Naveen often sees a price that matters before any rule does: an old weekly high, a level a news
story named, where he caught a move by hand. The AI read only knows levels code finds (yesterday's
and today's high and low, swing points, round numbers). There was no way to tell the AI "watch this
price", and no ping when price got there.

## Decision
1. **Table `user_level`** (Flyway V64): one row per horizontal level drawn on an instrument's chart,
   with an optional label (60 characters) and the time price last reached it. At most 10 per
   instrument, followed instruments only.
2. **REST** `GET/POST /api/v1/levels`, `PUT/DELETE /api/v1/levels/{id}`. Only the exchange owner's
   account may use them (ADR-0071), because the levels steer the AI that trades the owner's key.
   Prices travel as strings (IR-09).
3. **Watching price**: `UserLevelBook` keeps the owner's levels in memory; `UserLevelWatcher`
   listens to `TickerUpdatedEvent` (mark price, else last trade, like ready trades, ADR-0039). A
   level is reached when one price is on one side and the next is on it or past it. It then stays
   quiet for **30 minutes**, so price chopping around it sends one alert. The touch is stored on
   another thread.
4. **Telegram**: new alert switch `levelReached` ("Your chart level reached", on by default):
   "📍 Gold reached your level 2,650.5 (rising) · last week's high".
5. **AI read**: `UserLevelInput` is a `MarketInput` (ADR-0047), so every read lists the levels,
   nearest first, as `- Your level at 2650.5 ("last week's high"): 10.5 above the price (drawn by
   the trader)`. Prompt `setup-judge-v12` tells the AI to treat them as key levels the trader is
   watching, to say how price behaves there, and that a level is never an order.
6. **Chart**: levels are amber dashed lines on the instrument chart ("Your levels" layer). "Add
   level on chart" then a click adds one at that price (snapped to the tick); a price can also be
   typed. The "Your levels" list under the chart edits a price or label in place and removes with ×.
   Dragging a line was left out: Lightweight Charts has no draggable price lines, and a custom drag
   layer is a lot of code for little gain over editing the number.

## Alternatives considered
- **Levels as ready trades.** Rejected: a level is information, not a trade plan; the AI decides
  what to do there.
- **Alerts from the poller over the table**, like trade alerts. Rejected: the touch is detected in
  memory on the price feed, so an in-process event is direct and has no polling delay.
- **Levels for every account in the AI read.** Rejected: only the owner's account trades; another
  account's levels must not steer it (ADR-0071).

## Consequences
- The AI's prompt grows by one line per level (at most 10 per instrument).
- After a restart the book is refilled from the table when the app is ready; the first price after a
  restart is never a touch.
- Testnet prices can differ from the real market the AI reads (ADR-0034); the watcher uses the same
  live price as ready trades, so alerts match what the autopilot would act on.

## Amendment 1 (2026-12-29): levels are watched on the real market's price

ADR-0113 moved the ready trades to the real market's live price, but this watcher stayed on
`TickerUpdatedEvent`, which on the testnet is the testnet's own price. The chart a level is drawn on
and the candles the AI reads are the real market's, so the alert could come early, late or not at
all, and the AI was told a distance that was several points off.

`UserLevelWatcher` now listens to `RealMarketPriceEvent`, like the ready trades. The testnet's price
stands in only while the real market's feed is silent. On the real account nothing changes.
