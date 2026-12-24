# Multi-day breakouts (ADR-0130)

## What changed
Beside the AI's trades, a fixed rule now joins moves out of the 5-day range and holds them for days,
as real orders on the Delta testnet. One runs at a time.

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
- **Win rate is not profit.** With a target at half the stop, one loss eats two wins, so the rule
  needs about 68% winners to break even after costs. A target at a quarter of the stop won 83% and
  still made almost nothing.
- **Compare with chance.** A near target is hit often even by random entries. A rule only shows skill
  when it beats random entries with the same stop and target.
- **Trying many versions flatters the best one.** Only new prices are a fair test.
- **Reuse the pipeline by publishing the same event.** The rule needs no order code of its own, and no
  safety check can be forgotten, because there is only one door.
- **One position per market.** An exchange nets all contracts of a market in one account. Two plans on
  one market need two accounts, or one has to wait.
- **Pure rule, thin service.** `MultiDayRule` has no I/O, so it can be tested with made-up candles and
  replayed on years of real ones.

## How to explore
- `MultiDayRuleTest` shows each rule in a small example; `MultiDayBreakoutsTest` shows every reason a
  breakout is not traded; `MultiDayBreakoutsIT` follows one from candles to its exit plan.
- `GET /api/v1/autopilot/multi-day` shows which prices each market waits for.
- In the log look for `MULTI-DAY BREAKOUT`.
- `TRADEPILOT_MULTI_DAY_ENABLED` sets the start value of the switch; `TRADEPILOT_MULTI_DAY_MAX_OPEN=2`
  allows one on each market.
