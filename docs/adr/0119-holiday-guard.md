# ADR-0119: Holiday guard (half size or no new trades on thin holidays)

**Status:** Accepted (2026-12-22; daily idea approved by Naveen)

## Context
Around Christmas and New Year most desks are closed. Order books are thin, so a small order moves the
price, spreads widen, and stops are hit by moves that mean nothing. The weekend pause (ADR-0048) does
not see this: Christmas Day 2026 is a Friday, a normal trading day for the autopilot. Gold's real
market also closes early on some of these days, while Delta's gold perpetual keeps trading.

## Decision
1. **Days by rule, not by list.** `risk.quiet.HolidayCalendar` works out the dates for any year, so
   nobody has to update a table. A holiday is the trading day it belongs to: 17:00 to 17:00 New York.
   - **Shut:** Christmas Day, New Year's Day (and the weekday they are observed on).
   - **Thin:** Christmas Eve, the day after Christmas, New Year's Eve, Good Friday, Thanksgiving, the
     day after it, and 4 July.
2. **`HolidayMode`**, one switch in Settings > Quiet markets: `AUTO` (default: no new trades on shut
   days, half size on thin days), `HALF_SIZE`, `PAUSE`, `OFF`.
3. **The pause sits in `MarketHours`**, the gate the weekend pause already uses, so candle reads,
   ready trades, re-entries and "Analyse now" all respect it and no AI money is spent.
4. **Half size sits in `DisciplineEngine`** as one more `halfSize` overlay. It stacks with sleep mode,
   recovery mode and a protected good day.
5. **Open trades are never touched.** They keep their stop and targets and are managed as always.
6. **Shown** in `GET /api/v1/autopilot/status` as `holiday`, on Home and on the Autopilot page.

## Alternatives considered
- **A holiday API or a yearly list.** An outside dependency, or a table someone forgets in 2028.
- **Every US bank holiday.** On the Monday ones (Labor Day and so on) crypto and gold still trade a
  usable session. Pausing would block trades for little reason, which Naveen does not want.
- **Measure thinness live (volume, spread).** Better in theory, but volume on the testnet says nothing
  about the real market. Worth revisiting with real money.
- **Pause on all of them.** Too strict: Christmas Eve and New Year's Eve still have good hours.

## Consequences
- 25 December 2026 and 1 January 2027 have no new trades; the days next to them trade half size.
- 27 to 30 December count as normal days.
- Backtests use the same `MarketHours` gate for the pause but do not model the half size (ADR-0083).
