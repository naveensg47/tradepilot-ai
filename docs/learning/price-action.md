# Learning note: teaching code to read a chart (price action)

## Why indicators were not enough
Indicators (EMA, RSI, Bollinger bands) are averages of the past. On a day when gold falls 150 points
in one direction the price never returns to its 20-candle average, the volatility label says
"chaotic", and the indicator setups simply never fire. A trader looking at the same chart sees
lower highs, a level that broke and was retested, a stop run under yesterday's low. ADR-0035 puts
that reading into code.

## Concepts
- **Swing point (fractal).** A candle whose high is above the two candles on each side. Two in a row
  rising = higher highs. Code: `PriceActionReader.Chart.swingHigh`.
- **Market structure.** Higher highs + higher lows = rising; lower + lower = falling. A close beyond
  the last swing point in the trend's direction is a *break of structure*; against it, a *change of
  character* (here `TURN_UP` / `TURN_DOWN`).
- **Liquidity.** Stop orders cluster just beyond obvious levels (yesterday's low, a swing low). A
  quick poke through that closes back is a *sweep*: those stops were the fuel, and price often runs
  the other way.
- **Break and retest.** A broken resistance often becomes support; the retest is a lower-risk entry
  than the breakout itself.
- **ATR as the yardstick.** "Near", "big" and "far" are measured in average candle ranges, so one
  rule works for gold at 3,700 and Bitcoin at 95,000.
- **Invalidation stop.** The stop goes where the idea is proven wrong (beyond the sweep wick or the
  retested level), not a fixed distance. If that is further than the style allows, the trade is
  skipped rather than squeezed.

## Patterns used
- **Pure functions** for the reading (`analysis.priceaction`): no Spring, no I/O, so the live
  pipeline, "Analyse now" and the backtest call the same code and unit tests draw charts by hand.
- **Strategy-like candidates**: `DetectedSetup` carries either an indicator idea or a price action
  idea; `SetupEvaluator` applies the matching rule set.
- **Snapshot record** (`PriceActionSnapshot`) stored as JSONB, so a decision can always be
  explained later exactly as the AI saw it.

## Explore it yourself
1. Read `PriceActionReaderTest`: each test is a tiny chart drawn with `add(open, high, low, close)`.
   Change a wick and watch which setup appears.
2. `PriceActionReplayTest` replays a hand-made 10-11 December gold day. Run it and read the printed
   trades: indicators only take none, price action takes shorts in the fall and longs in the rally.
3. On your machine (real-market candles after ADR-0034): open **Backtest**, pick XAUTUSD, Scalp,
   3 days, source "Code rules", and run. Compare with `TRADEPILOT_PRICE_ACTION=false`.
4. In AI Insights, open a decision and look for the price action read in the details, or call
   `GET /api/v1/insights/decisions/{id}` and read `priceAction`.
5. `select price_action from analysis_run order by id desc limit 5;`
