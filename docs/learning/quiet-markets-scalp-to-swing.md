# Quiet markets and scalp to swing (ADR-0119, 0120, 0121)

## What changed
Three switches on Settings > Quiet markets, next to the weekend pause:
- **Holidays:** no new trades on Christmas and New Year's Day, half size on the thin days around them.
- **Weekend gap:** in gold's last hour before the weekend, losing and flat gold trades are closed and
  winners get a tighter stop.
- **Scalp to swing:** the last part of a scalp runs on when the 1h and 4h charts agree at target 2.

## Flow
```
Candle or trigger -> MarketHours.closedReason  -> holiday pause / weekend prep hour -> no new trade
Before a trade    -> DisciplineEngine          -> holiday half size -> smaller position
Price tick        -> TradeManager.prepareForWeekend -> close, or tighten the stop once
Target 2          -> TradeManager.runAsSwing   -> SwingRunnerCheck -> move take-profit -> 1h trail
AI Insights page  -> MarketClosureController -> MarketHours.closure -> one "closed until" note
Settings page     -> QuietMarketsController    -> QuietMarkets (memory) -> quiet_market (V69)
```

## Concepts
- **Rules instead of data:** `HolidayCalendar` computes Easter and "fourth Thursday of November". It
  never needs an update, and a test can check any year.
- **Overlay:** the holiday does not change your saved risk. It is applied on top when the rules are
  read, so it disappears by itself when the day ends.
- **Do the step that can fail first:** `runAsSwing` moves the order on Delta before it saves anything.
  A refusal leaves a correct, ordinary scalp.
- **R:** a trade's first risk. 0.25 R in profit means a quarter of what it could have lost.
- **Filter in the query, not after it:** the list asks for 200 rows. Dropping closed-market rows after
  the query could leave none, because a weekend stores hundreds. `IS DISTINCT FROM` is used because
  a signal has no skip reason, and `<>` never matches `NULL`.

## How to explore
1. Open Settings > Quiet markets and compare the times with `HolidayCalendarTest`.
2. Put a breakpoint in `MarketHours.closedReason` and run `WeekendPrepTest`.
3. Read `TradeManagerQuietMarketsTest`: each test is one situation from start to end.
