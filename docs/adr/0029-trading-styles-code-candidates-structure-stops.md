# ADR-0029: Trading styles, code candidates before the AI, swing-point stops, Analyse now

**Status:** Accepted (2026-12-10; changes ADR-0016 levels, ADR-0025 candle-size choice; builds on
ADR-0014, ADR-0020, ADR-0027 and ADR-0028)

## Context
After Phases 2 and 3 the autopilot had taken **zero trades**, while BTC moved 200+ points and gold
100+ points in half a day on clear structure. Naveen (2026-12-10): "there were many opportunities
matching our rules"; he wants a style choice (scalp and others) and real bracket orders on the
testnet. Reading the rules end to end showed why almost nothing could pass:

1. **The "room" rule measured to the wrong levels.** Stops went beyond the lowest low of the last
   50 candles and were clamped to 1-3 ATR; the reward had to be 1.5R to the highest high of those 50
   candles. In a trend the price is almost always a little below that high after any pullback, so
   room/risk was below 1.5 on nearly every candle except a fresh high. A pullback buy, the most
   common trend entry, was structurally impossible.
2. **The AI was asked to hunt on every candle** with a prompt that said "NO_TRADE is the normal,
   correct answer ... Patience is the strategy" and "code rejects trades below 1.5R". It answered
   NO_TRADE almost always, and every one of those calls cost budget.
3. **Targets were in R, never in the trader's points.** On 1h candles a 2-3 ATR stop made T1 far
   beyond the 200 BTC points / 8-10 gold points Naveen trades for.
4. The Delta key failed with `ip_not_whitelisted` (fixed by Naveen 2026-12-10); with it failing, no
   exchange order could go out even when a check passed.

## Decision

### 1. Trading style per instrument
`TradingStyle` (in `common.domain`, shared with the strategy lab) is chosen per instrument in
Settings > Signals and stored in `trading_style` (Flyway V16, replaces `signal_timeframe`). A style
is a preset (`StyleProfile`, `tradepilot.signal.styles.*`):

| Style | Candles | Targets | Min reward | Stop |
| --- | --- | --- | --- | --- |
| Scalp (default) | 5 min | First target in **points**: BTC 200, gold 10; then 1.5x and 2x | 1.2R | last swing point + 0.2 ATR, at least 0.75 ATR, never squeezed |
| Intraday | 15 min | 1R, 2R, 3R | 1.5R | last swing point + 0.25 ATR, 1-2.5 ATR |
| Swing | 1 hour | 1R, 2R, 3R | 1.5R | last swing point + 0.25 ATR, 1-3 ATR |

Risk per trade, leverage cap, daily loss limit, trades per day, cooldowns, event blackout, kill
switch and every other discipline rule are **not** part of a style and cannot be loosened by one.

### 2. Stops and barriers from market structure
`IndicatorSnapshot` gains swing points (fractal pivots, 3 candles each side, never looking ahead):
the last swing low/high beyond the close (where the stop goes) and the nearest swing high above /
swing low below the close (the first barrier). The stop sits beyond the last swing point, not the
50-candle extreme.

The reward rule now depends on direction:
- **With the trend** (long in an uptrend): the last swing high is expected to break, so it only
  needs room for the first target. With point targets, the target must still pay the style's
  minimum R (so a stop that structure makes too wide is skipped, never squeezed).
- **In a range or without a trend**: room to the nearest swing level must pay the style's minimum,
  as before.

### 3. Code finds candidates, the AI confirms
`SetupDetector` looks for three transparent patterns: trend pullback (dip into the EMA 20 zone,
close back with the trend), breakout (close beyond the previous candle's nearest swing level on
1.2x volume, not more than 2 ATR from the EMA 20) and range reversal (band edge, stretched RSI,
candle turned). Only a candidate that also passes the style's stop and reward rules reaches the AI,
as a `CodeCandidate` in the prompt (`setup-judge-v4`): "confirm or reject, and name the reason". The
AI still sees news, Fear and Greed, funding and open interest, and its verdict still goes through
the code rules, the checklist and the discipline layer.

Effects: a candle without a candidate is `NO_CODE_SETUP` with no AI call, so 5-minute candles fit
the $5/day budget; the AI judges one concrete plan instead of searching.

### 4. Gold weekend pause
`MarketHours` (`tradepilot.signal.market-hours.weekly`) skips XAUTUSD from Friday 17:00 to Sunday
18:00 New York time (daylight saving handled by the zone): Delta's gold perpetual trades, real gold
does not. `MARKET_CLOSED`, no AI call. Backtests skip the same hours.

### 5. Analyse now and Why no trades
- `POST /api/v1/signals/analyse/{symbol}` runs the same steps on the newest candle and returns the
  plan (entry, stop, targets) for the chart's red stop and green target zones. Without a candidate
  the AI judges freely, so the trader always gets an opinion. Never stored, never traded; an answer
  is reused for 60 s so clicks do not spend the budget.
- `GET /api/v1/autopilot/why-no-trades?hours=72` counts decisions by skip reason (with average AI
  answer time) and pre-trade checks by veto, plus trading mode and why exchange orders are blocked.

### 6. Backtests per style
`BacktestRequest.style`; the engine uses the live `SetupDetector` (replacing "every trending close")
and the style's levels. `StrategyConfig` adds `style`, `targetPoints` and `RULES_VERSION = rules-v2`
to the fingerprint, so results of the old and new rules never mix.

## Alternatives considered
- **Only loosen the numbers** (min R 1.0, conviction 2): trades would appear, but the root cause
  (barrier = 50-candle extreme) would stay, and the AI would still be asked on every candle.
- **Let the AI pick entries and drop code rules**: fast to build, impossible to backtest, and
  against ADR-0014 (AI judges, code sets numbers).
- **Keep the candle-size choice and add a points setting** (ADR-0025 option A): two settings a
  beginner must combine correctly; a style is one choice with sensible defaults.
- **1-minute scalping**: more setups, but fees (below) and AI latency against the 60 s freshness
  rule make it worse, and candles that small are mostly noise.

## Consequences
- Fees decide scalping. Fee per trade in R ≈ round-trip fee % × entry / stop distance. BTC at
  90,000 with a 150-point stop: 0.07% + 18% GST ≈ 0.083% × 600 ≈ **0.5R per trade** at taker
  rates. A scalp style must win clearly more than half its trades to pay that; the per-style
  backtest after fees (on real candles) is the gate before trusting it. Point targets are config.
- 5-minute candles add ~26,000 candles per instrument for 90 days; history loads once at start.
- Old analysis rows keep their meaning; new rows can carry `NO_CODE_SETUP` and `MARKET_CLOSED`.
- `/api/v1/signals/timeframes` is replaced by `/api/v1/signals/styles`; the frontend changes with it.
- The 60-second freshness rule is unchanged. The Why no trades report shows `STALE_DECISION`
  counts and AI answer times, so a change can be made on evidence.
