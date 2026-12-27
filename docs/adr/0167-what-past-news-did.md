# ADR-0167: Coming news with what the same news did before, from Forex Factory

**Status:** Accepted (2026-12-27; extends ADR-0028 and ADR-0047, changes which news pauses trading)

## Context
Naveen asked for the coming news from Forex Factory, and for each item how far the same news moved
the market in the last two to three years, because not all news matters. Until now:

- the pause around big news needed a financecalendar.com key, which was never set, so nothing
  paused by itself;
- the Forex Factory week file was already read every 30 minutes, but only for the AI's news alerts;
- "high impact" was the calendar's own opinion. Nobody had checked it against bitcoin and gold.

## What the past says
621 US releases of 15 kinds, January 2024 to December 2026, of which 558 count (see below); one-minute
prices. "Usual" is the median
furthest move in the first hour, compared with the same hour on days without a release.

| News | Bitcoin | Gold | Effect |
| --- | --- | --- | --- |
| Interest rates (Fed) | 1.06%, 2.3 times normal | 0.62%, 3.5 times | Big |
| Inflation (CPI) | 1.06%, 2.4 times | 0.53%, 2.0 times | Big |
| Jobs report | 0.88%, 2.0 times | 0.62%, 2.3 times | Big |
| Producer prices, PCE, GDP, retail sales, Fed minutes, ADP | 1.1 to 1.5 times | 1.1 to 1.4 times | A jump in the first 15 minutes, then almost normal |
| Jobless claims, JOLTS, both ISM surveys, consumer confidence and sentiment | 0.9 to 1.2 times | 0.8 to 1.1 times | Little |

- **Direction cannot be predicted from the kind of news.** Prices stood higher an hour after CPI 21
  of 35 times for bitcoin and 19 of 35 for gold; no kind is far from half.
- **Prices:** bitcoin and PAXG (a token backed by gold) from Binance's public archive, because
  Delta's gold history does not reach back that far. PAXG was checked against the gold futures
  contract XAUUSDT on 53 releases of 2026: the moves agree almost exactly (correlation 0.995).
- **Release times** come from the publishers (BLS, BEA, Census, the Fed) and ALFRED. ISM, consumer
  confidence and consumer sentiment follow their publishing rule; at those minutes trading volume
  jumps and on the days beside them it does not, so the dates are right as a group.
- A smaller release in the same minute as CPI, jobs or the Fed is not counted. Weekly claims count
  only when they came out alone.

## Decision
1. **Forex Factory fills the calendar, without a key.** The week file already read for the alerts is
   also stored in `economic_event`. With a financecalendar.com key set, that feed is used instead,
   so nothing is listed twice.
2. **The past decides what pauses trading.** Measured news is stored as HIGH, which pauses new
   trades, only when it was a big mover in bitcoin or gold. Other measured news is MEDIUM: listed,
   no pause. News that was never measured, such as a speech by the Fed chair, pauses when Forex
   Factory marks it high, because its effect is unknown.
3. **A News tab on Autopilot** (`/autopilot/news`): each coming release with its usual move, the move
   one in five exceeds, how often prices ended higher, and every past release. Below it, all kinds
   ranked. Moves are kept in percent and shown in points at today's price.
4. **The AI is told the same numbers** in one line beside the alert it already gets.
5. **The measurements ship with the app** as two small files made by `tools/news-impact`. Nothing is
   downloaded or computed while it trades.

## Alternatives considered
- **Reading Forex Factory's history pages.** They hold past results too, but there is no download
  for them and collecting them page by page is not something the site offers.
- **Pausing for everything Forex Factory marks high.** Several pauses a week for news that changes
  nothing, such as jobless claims, and fewer trades.
- **Trading the news by its direction.** The kind of news does not tell it. Surprise against the
  forecast might; that needs three years of forecasts, which no free source gives.
- **Measuring new releases inside the app.** One more release changes a median of 35 very little. The
  tool can be run again once in a while.

## Consequences
- **The pause starts working by itself**: about three times a month, plus speeches and other unmeasured
  news marked high. Its length is the trader's own setting.
- The after-the-news setup (ADR-0078) and the morning game plan (ADR-0080) read the same calendar,
  so they now know the big releases too.
- The file covers this week only; next week appears at the weekend.
- Automatic news cannot be removed by hand, because the next read would bring it back.
- Forex Factory's file is free but unofficial. If it fails, stored events stay.
