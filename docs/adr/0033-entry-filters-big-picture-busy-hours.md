# ADR-0033: Entry filters for scalps: big picture and busy hours, plus the live trade on the chart

**Status:** Accepted (2026-12-11; builds on ADR-0029 trading styles, ADR-0026 trade manager and
ADR-0031 adopted strategies)

## Context
Scalps run on 5 or 15 minute candles. Two things make a small-candle setup lose more often than the
chart suggests:

1. **Fighting the bigger trend.** A 5 minute pullback "long" inside a falling 1 hour and 4 hour
   market is usually just a pause before the next leg down.
2. **Quiet hours.** Outside London and New York hours BTC and gold move little. A scalp target
   (BTC 200 points, gold 8-10) is rarely reached before the time stop, and fees take what is left.

Naveen accepted three ideas on 2026-12-11: take scalps only when the 1 hour and 4 hour trends
agree, take scalps only in busy hours, and show the open trade live on the chart.

## Decision

### 1. Big picture (code, before the AI)
`BigPictureReader` reads each bigger size (default `1h`, `4h`) from the stored candles that had
closed by the decision time and labels it:

- **up**: close above EMA 50 and EMA 20 above EMA 50;
- **down**: the mirror image;
- **mixed**: anything else, or fewer than 2 x 50 candles.

The overall picture is up only if every size is up, down only if every size is down, mixed
otherwise. A long needs up, a short needs down; **mixed blocks both**. A blocked candidate is
stored as `BIG_PICTURE_DISAGREES` with a plain detail ("Big picture is down (1h down, 4h down), so
no buy scalp against it") and **the AI is not asked**, so the filter also saves AI budget.

Every decision that gets past the history check stores the reading in `analysis_run.big_picture`
(Flyway V20, JSONB) for the "Big picture: up / down / mixed" badge, for every style. Only the
styles in `tradepilot.signal.big-picture.styles` (default `SCALP`) are blocked.

### 2. Busy hours (code, before anything is loaded)
`BusyHours` knows the sessions in each city's own time zone, so daylight saving is handled:
London 08:00-17:00 and New York 08:00-17:00, Monday to Friday (about 13:30 to 03:30 IST in
winter). Outside them a style in `tradepilot.signal.busy-hours.styles` (default `SCALP`) records
`MARKET_QUIET`: "Market is quiet right now (outside London and New York hours). Scalps wait for
busy hours; London opens in 5 h". Like the gold weekend pause, no candles are loaded and no AI is
asked. BTC scalps therefore also pause at weekends when it is on.

**Amendment (2026-12-11): off by default.** Naveen chose to let scalps run at any hour for now.
The filter stays in the code and is switched on with `tradepilot.signal.busy-hours.enabled: true`;
revisit once real testnet results show whether quiet-hour scalps lose.

**Amendment 2 (2026-12-11): big picture off by default too.** A replay of real Delta India
XAUTUSD candles for 9-11 December showed the 1h and 4h trends agreeing on a direction in only 23 of
61 hours (always up) and mixed in the rest, while gold fell about 150 points and rallied about
75. Of the 11 trades the 5 minute code setups would have taken, the check would have allowed one.
Naveen asked for far fewer blocks (a 65-70% win rate is fine), so the check no longer blocks
(`tradepilot.signal.big-picture.enabled: false`); the "Big picture" badge is still shown and
stored with every decision. Turn it back on per style once results show scalps against the bigger
trend lose.

Both filters sit behind `EntryFilters` (Facade), used by the decision pipeline **and** "Analyse
now", so the button never says "trade" for something the autopilot would refuse. In Analyse now a
code setup against the big picture is dropped and the AI looks at the chart freely; if the AI then
wants a trade against the big picture, the verdict is "watch", not "trade".

### 3. Configuration
Both live in `application.yml` under `tradepilot.signal.big-picture` and
`tradepilot.signal.busy-hours`: `enabled`, `styles`, the sizes, and the sessions. Changing them
needs a restart, like the other strategy settings (a filter is part of the strategy, ADR-0014).

### 4. The live trade on the chart (frontend only)
The trade manager already stores everything the chart needs: the trade's entry, take-profit and
original stop, its current stop and stage (`trade_management`), and an audit row for every stop
move ("Stop moved to break-even: 100 to 101."). The Instrument page polls the open trade for the
instrument every 5 seconds and draws entry, current stop and target lines plus small notes from
the stop-move and partial-exit events. No new endpoint, so no new API to keep in step. Paper mode
has no real trades, so nothing is drawn there.

### 5. Adopted strategies
The filters also apply when a strategy from the strategy lab is adopted for Scalp. That differs
from "trade it exactly as tested" (ADR-0031): the search did not include these filters. The filters
only ever remove trades, never add them, and they are a discipline choice the trader made; the
follow-up is to add both filters to the strategy search so the unseen-months verdict includes them.

## Alternatives considered
- **Use the regime classifier on 1h/4h.** It needs ~90 days of volatility percentiles per size and
  labels "ranging" vs "chaotic", which is more than "which way is it going". Two EMAs are what the
  trader sees on the chart, so the badge can be checked by eye.
- **Ask the AI about the bigger trend.** Costs budget on every candle and is not repeatable.
- **Let a mixed big picture through.** Most losing scalps in fast reversals happen exactly when
  1h and 4h disagree; blocking mixed is the conservative choice and can be revisited with data.
- **Busy hours from volume instead of the clock.** Adapts to holidays, but needs tuning per
  instrument and is harder to explain; the clock rule is simple and configurable.
- **A Server-Sent Events stream for trade updates.** Stops move at most every few seconds, at
  candle closes or at target 1; a 5 second poll is simpler and good enough.

## Consequences
- Fewer scalps, taken in better conditions, and fewer AI calls (busy hours only when switched on).
- Why no trades shows two new reasons: "Market is quiet right now" and "Against the big picture".
- V20 depends on V19 from the regime playbooks change: merge that first, or Flyway refuses to apply
  V19 after V20.
- The backtest and strategy search do not yet apply these filters (follow-up).
