# ADR-0035: Price action reader: structure, key levels, candle shapes and four setups before the indicators

**Status:** Accepted (2026-12-11; builds on ADR-0029 code candidates, ADR-0033 entry filters and
ADR-0034 real-market candles)

## Context
Naveen watched gold fall about 150 points on 10 December and rally about 75 points on 11 December
while the autopilot took no trade. His bar: a 10-20 point gold move should be routine, found by the
autopilot from the live chart and history, not modelled on his personal style.

The code candidates of ADR-0029 come from indicators: a pullback to the EMA 20, a breakout of the
last swing on 1.2x volume, a Bollinger-band range edge. A strong one-way day breaks most of them:

- the regime turns CHAOTIC (ATR above its 95th percentile) and everything is skipped;
- the price never comes back to the EMA 20, so there is no pullback;
- breakouts need volume that the perpetual's candles do not always show;
- the big-picture filter (ADR-0033) blocks every scalp while the 1h and 4h trends are mixed, which
  is exactly the state of a market that is turning.

Discretionary traders read the same chart differently: market structure (higher highs and lows),
the levels where orders sit (yesterday's and today's high and low, major swing points), and what
the candles did at those levels (a stop run and reclaim, a retest that holds, a big candle
through a level, a pullback that ends with an engulfing candle).

## Decision
1. **`PriceActionReader`** (module `analysis`, package `priceaction`, pure code) reads the closed
   candles of the style's size:
   - minor swing points (2 candles each side) give the **structure**: rising, falling or
     sideways, and whether the last candle broke it (continuation) or turned it (reversal);
   - **key levels**: yesterday's and today's high and low (UTC), major swing points (5 candles each
     side, last 150 candles), and round numbers (shown only);
   - **candle shape**: engulfing, rejection wick, momentum candle (body at least 0.8 ATR), inside
     bar;
   - **setups**, first match wins: liquidity sweep and reclaim, break and retest, momentum break,
     trend continuation. Each carries the price that proves it wrong (the stop, beyond the wick,
     level or pullback plus 0.1 ATR) and the next strong level in its way. A buy and a sell
     together means undecided: no setup.
2. **The pipeline asks the chart first.** A price action setup replaces the indicator candidate;
   without one, the indicator candidates run as before. An adopted strategy (ADR-0031) still wins
   over both, because it trades exactly as it was tested.
3. **Own rules** (`SetupEvaluator.evaluatePriceAction`): the chart's stop, widened to the style's
   noise floor, at most the style's widest stop; the first target is the style's points (gold 10,
   Bitcoin 200). A level in the way at 60% of that or more becomes the first target (take the
   points the chart surely offers); a closer level means no trade. The final target is that level, capped at
   the larger of twice the first target and 3R; it must pay the style's minimum reward. No
   counter-trend rule: a sweep trades against the last move by design.
4. **Choppy markets.** With `trade-choppy-markets: true` a price action setup may trade when the
   regime is CHAOTIC; indicator setups and adopted strategies still stand aside.
5. **Big picture, lighter.** For price action only a continuation-type setup straight against an
   agreed bigger trend is held back; sweeps and structure turns are never blocked and a mixed
   picture blocks nothing.
6. **AI prompt `setup-judge-v5`** gets the read (structure, last candle, levels, setup, the 1 hour
   structure) and is told to judge the story of the candles at the level, and how gold reacts to
   the dollar, US yields, the Fed and crude oil. News moves conviction up or down as part of the
   judgement. Naveen (2026-12-11) accepts a 65-70% win rate in exchange for many more trades, and
   the prompt says so: confirm a clean setup unless something specific argues against it. A second news feed (crude, dollar index, yields,
   Fed) and wider gold keywords feed it.
7. **Stored and shown.** `analysis_run.price_action` (Flyway V22) keeps the read; the decision
   detail and "Analyse now" return it for the UI.
8. **Backtests** run the same reader before the indicator detector, so a replay on real candles
   shows what the live autopilot would have done.

## Alternatives considered
- **Loosen the indicator rules** (no chaotic block, lower volume). More trades, still blind to
  levels and candle shapes, still entering late in a one-way move.
- **Let the AI read raw candles and decide freely.** Costs an AI call per candle (the $5 a day cap
  would not last) and cannot be backtested.
- **Copy one trader's personal rules.** Naveen asked for the autopilot's own judgement.

## Consequences
- The autopilot has setups on trending, turning and choppy days, which were zero-trade days.
- More candidates means more AI calls; the AI is still only asked when code found a plan that
  passes the style's limits, so the daily cap holds.
- On a hand-made replay shaped like 10-11 December (PriceActionReplayTest) the indicator setups
  take no trade, the price action rules take shorts in the fall and longs in the rally and finish
  positive. This is a shape check, not proof: the real check is a replay of real candles
  (docs/learning/price-action.md) and testnet results.
- Switch off with `TRADEPILOT_PRICE_ACTION=false`.
