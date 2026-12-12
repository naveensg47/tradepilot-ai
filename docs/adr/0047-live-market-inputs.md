# ADR-0047: Live market inputs for every AI read (order book, dollar, yields, crude, news alerts)

**Status:** Accepted (2026-12-11; extends ADR-0028 news and ADR-0035 macro headlines)

## Context
The AI already sees candles, levels, funding, open interest, headlines and upcoming events from
the optional financecalendar key (10 calls a day). Pro gold traders also watch three more things.
- **Liquidity:** where big orders rest and which side is heavier.
- **Macro prices:** the dollar, US yields and crude oil as live numbers, not only headlines.
- **Release times:** the exact time of high-impact releases, with forecasts.

Naveen asked for these as live inputs, from free sources.

## Decision
1. **One port, many inputs.** `context.inputs.MarketInput` (name and lines for a symbol at a time).
   The `MarketInputs` facade joins all inputs in a fixed order, and leaves out any that fail. This
   is the strategy and facade pattern; adding a new input means writing one bean.
2. **Order book** (`OrderBookService`): Delta's public real-market book
   (`api.india.delta.exchange/v2/l2orderbook/{symbol}`, no key), read at each read and cached
   for 20 s.
   - Only levels within 1% of the mid count; the real book has junk orders at 0.01 and 73,495.
   - The AI is told bids vs asks within 1% and within 0.25%, and which side is heavier.
   - It also gets the 2 biggest resting orders per side, as long as each is at least 3x the median
     level. Each is given as a price, a distance in points and a multiple.
3. **Macro drivers** (`MacroService`): the US dollar index (DX-Y.NYB), the US 10-year yield
   (^TNX) and WTI crude (CL=F).
   - Source: Yahoo Finance's free chart endpoint, read every 5 minutes on a schedule.
   - The AI gets the change today and in the last hour: percent for prices, basis points for the
     yield, each with how it usually moves gold.
   - Quotes older than 2 hours (weekends) are left out. Markets are configurable.
4. **News alerts** (`NewsAlertService`): this week's calendar from the ForexFactory export
   (`nfs.faireconomy.media`, free, no key), read every 30 minutes. By default it keeps USD
   high-impact releases only.
   - **Before a release:** within 30 minutes of it, the read starts with "HIGH-IMPACT NEWS ALERT"
     plus the forecast and previous value.
   - **After a release:** for 45 minutes it is marked "JUST RELEASED".
   - **Later:** releases within the next 6 hours are listed.
   - The log shows "News alert ..." once per release and stage.
5. **Prompt `setup-judge-v8`.** Inputs go in a "Live market inputs" block, used by both own reads
   and code-candidate reads. The guidance tells the AI to:
   - put stops beyond walls and targets before them;
   - treat a wall as a hint, because walls can be pulled;
   - raise or lower conviction from the dollar, yields and crude;
   - wait at an alert unless the stop sits beyond the spike;
   - trade the level that holds after a release.
6. `GET /api/v1/insights/market-inputs?symbol=XAUTUSD` shows the lines the AI sees and the alerts.
   The screen can use it for an alert banner.

## Alternatives considered
- **Polling financecalendar more often** for actual vs forecast. Rejected: its free key allows
  only 10 calls a day. The live dollar and yield reaction shows the surprise within minutes.
- **FRED or Alpha Vantage for macro.** Both need keys, and FRED is daily only.
- **Delta WebSocket order book.** More data than one read needs; a REST snapshot at each read is
  enough and costs nothing between reads.
- **Hard rules** (no trade near an alert or a wall). Rejected: Naveen wants no strict rules. The
  AI weighs the inputs, and the existing news blackout setting stays the hard switch.

## Consequences
- About 6 to 10 more prompt lines per read, a small token cost within the $5 cap.
- Yahoo and ForexFactory are unofficial free exports and may change or rate-limit. When they
  fail, the read goes on without them (WARN in the log). All of them can be switched off in
  `tradepilot.context.*`.
- The inputs are not stored per decision yet. The prompt version records that they were in use.
