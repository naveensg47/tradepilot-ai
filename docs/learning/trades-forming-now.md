# News both ways and trades forming now (ADR-0210)

## What changed
The News page and the AI's read say what a result above or below the forecast usually does to gold and Bitcoin.
Home shows which strategy is close to a trade, the price that starts it, its target and its stop.

## How it works
```
Home asks GET /api/v1/autopilot/forming
  -> FormingTrades: for each market, the trend rule and the strategies in use
     -> builds the running candle from its 1 minute candles so far
     -> StrategyProbe: "if this candle closed 0.1, 0.2, ... 2 usual candles away, would the rule signal?"
        -> the same signal code as AdoptedStrategyRunner
     -> stop and target from the same code as the real trade

News page asks GET /api/v1/calendar/outlook
  -> NewsAlertService.outlook -> NewsSurpriseService reads news-surprise.csv
```

## Concepts
- **Prices react to surprise, not to news.** What everybody expects is in the price already.
- **Knowing the direction is not the same as earning it.** The move is right most of the time, and mostly over
  before a person can click.
- **Ask the rule instead of copying it.** The probe feeds the live rule a pretend candle. A second formula for the
  card would be wrong one day without anyone noticing.
- **A conditional plan beats a prediction.** "If it closes above X, then Y" can be checked afterwards.

## How to explore
- `StrategyProbeTest` finds the breakout price of a sideways market.
- `FormingTradesTest` shows the pause, an old price and a missing candle.
- `NewsSurpriseServiceTest` reads the real numbers.
