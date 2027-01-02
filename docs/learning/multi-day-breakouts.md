# Multi-day breakouts (ADR-0130, ADR-0145)

## What changed
Beside the AI's trades, a fixed rule now joins moves out of the 5-day range and holds them for days,
as real orders on the Delta testnet, one on each market. Since ADR-0145 it only goes with the 50-day
trend and aims twice as far as its stop.

## How it works
```
1 hour candle closes (CandleClosedEvent)
  -> MultiDayBreakouts: did it close beyond the high or low of the 120 hours before it?
     -> anything in the way? switch, real account, weekend, market taken, one already open
     -> store the decision, publish SignalCreatedEvent
        -> PreTradeCheckRunner -> PreTradeGate -> BracketOrderPlacer     (the same as an AI trade)
           -> TradeManager with exit plan MULTI_DAY: only the stop or target ends it
```

## Concepts
- **Win rate is not profit.** With a target at half the stop, one loss eats two wins: 72% won and almost
  nothing was left after costs. With a target at twice the stop only 43% won, but the profit was about
  four times as large.
- **The trend did the work, not the entry.** Random entries on the trend's side did about as well as
  breakouts. Always compare a rule with random entries on the same side.
- **Compare with chance.** A near target is hit often even by random entries. A rule only shows skill
  when it beats random entries with the same stop and target.
- **Trying many versions flatters the best one.** Only new prices are a fair test.
- **Reuse the pipeline by publishing the same event.** The rule needs no order code of its own, and no
  safety check can be forgotten, because there is only one door.
- **One position per market.** An exchange nets all contracts of a market in one account. Two plans on
  one market need two accounts, or one has to wait.
- **Run what you tested.** The rule was tested at all hours, but the app paused it at weekends, so the live
  results were those of another rule. Bitcoin may now start in a pause (ADR-0207); gold may not.
- **Find the biggest leak first.** Being off at the breakout cost more than any change to the rule could gain,
  so the rule now joins a missed move up to a day later (ADR-0208).
- **Pure rule, thin service.** `MultiDayRule` has no I/O, so it can be tested with made-up candles and
  replayed on years of real ones.

## How to explore
- `MultiDayRuleTest` shows each rule in a small example; `MultiDayBreakoutsTest` shows every reason a
  breakout is not traded; `MultiDayBreakoutsIT` follows one from candles to its exit plan.
- `GET /api/v1/autopilot/multi-day` shows which prices each market waits for. They include the trend: while
  the 50-day average is above the 5-day high, a buy waits for the average.
- `TRADEPILOT_MULTI_DAY_IN_PAUSES` lists the markets that may start at weekends and on holidays.
- In the log look for `MULTI-DAY BREAKOUT`; a late one says `(joined late)`. `TRADEPILOT_MULTI_DAY_JOIN_HOURS=0`
  switches late joins off.
- `TRADEPILOT_MULTI_DAY_ENABLED` sets the start value of the switch; `TRADEPILOT_MULTI_DAY_MAX_OPEN=1`
  allows only one at a time.
