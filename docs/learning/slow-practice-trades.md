# Slow practice trades (ADR-0130)

## What changed
Beside the autopilot's quick trades, the app now follows a slower rule that holds for days. It sends
no orders. It writes down what would have happened, so we learn whether the rule works on prices
nobody had seen when it was chosen.

## How it works
```
1 hour candle closes
  -> SlowTrades reads every stored candle since its checkpoint
     -> no open trade: did the candle before close beyond the 5-day high or low? open at this open
     -> open trade: did this candle touch the stop, then the target?
     -> move the checkpoint
```

## Concepts
- **Win rate is not profit.** With a target at half the stop, one loss eats two wins, so the rule
  needs about 68% winners just to break even after costs. "76% won" is a small profit, not a large
  one.
- **Compare with chance.** A near target is hit often even by random entries. A rule only shows skill
  when it beats random entries with the same stop and target.
- **In-sample and out-of-sample.** Trying many rules and keeping the best one flatters it. Only new
  prices are a fair test, which is what this feature collects.
- **Costs in proportion.** Fees are the same percentage on a quick and a slow trade, but the slow one
  risks many more points, so they take a much smaller share.
- **Checkpoint and catch-up.** The stored position in the candle history makes the job safe to stop
  at any time and to run twice (idempotent).
- **Pure rules, thin service.** `SlowTradeRules` has no I/O, so it can be tested with made-up candles
  and replayed on years of real ones.

## How to explore
- `SlowTradeRulesTest` shows each rule in one small example; `SlowTradesTest` shows the catch-up.
- `GET /api/v1/autopilot/slow-trades` returns what the Trades page shows.
- In the log look for `Slow practice trade`.
- `TRADEPILOT_SLOW_TRADES_ENABLED=false` sets the start value; the switch on the page wins once used.
