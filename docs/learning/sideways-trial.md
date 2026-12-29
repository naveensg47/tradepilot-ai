# The sideways trial (ADR-0146)

## What changed
A fixed rule trades back into a sideways range on the Delta testnet, with one contract, and parks itself
when it loses too much.

## How it works
```
15 minute candle closes (CandleClosedEvent)
  -> RangeTrial: switched on? lost 3R since then? -> park itself
     -> RangeTrialRule: sideways? stretched beyond a Bollinger band?
        -> anything in the way? real account, weekend, market taken, a trial trade open
        -> store the decision, publish SignalCreatedEvent
           -> PreTradeCheckRunner -> PreTradeGate -> BracketOrderPlacer (one contract)
              -> TradeManager with exit plan RANGE_TRIAL: stop, target or 24 hours
```

When another trade is ready on the trial's market (ADR-0173):
```
PreTradeGate: only objection is "already in a trade"
  -> TrialMakesWay: is it the trial's trade? close it, compare with the exchange until it is flat
     -> PreTradeGate again -> BracketOrderPlacer (the new trade)
```

## Concepts
- **Close, confirm, then open.** Two trades on one market would share one position on the exchange. Waiting
  for the exchange to confirm the close keeps their stops and results apart.
- **Testing many versions finds luck.** With 50,000 tries some look great. The honest check is to fix the
  winners first and then run them on months nobody looked at. All 10 failed there.
- **Win rate hides the shape.** Range trades win often and small; one real breakout takes it back.
- **Decide the exit from an experiment before it starts.** Afterwards it is easy to argue for one more week.
- **Results in R.** Dividing by what a trade risked makes one contract of gold and of Bitcoin comparable.
- **A trial must not touch the rest.** A one-contract loss would otherwise count as a loss in a row and pause
  strategies that have nothing to do with it.
- **A lock around check and send.** Both markets close their candles in the same second on two threads. Without
  the lock both could see "nothing open" and both start.

## How to explore
- `RangeTrialRuleTest` shows the rule in small examples, `RangeTrialTest` every reason nothing starts, and
  `RangeTrialIT` the results query and the exit plan in the database.
- `GET /api/v1/autopilot/range-trial` shows the switch, the results and what each market's last check found.
- In the log look for `SIDEWAYS TRIAL` and `Sideways trial parked itself`.
- `TRADEPILOT_RANGE_TRIAL_ENABLED=false` starts the app with the trial parked, until the switch is used.
