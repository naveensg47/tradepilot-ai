# ADR-0025: Signal candle size per instrument, the target check, and a daily AI budget in dollars

**Status:** Accepted (2026-12-09; Naveen chose option B, 15 minute BTC signals and a $5 a day cap)

## Context
AI Insights said "No trade" for days and Naveen asked why. Three things came out of that talk:

1. **One hour is too slow for his targets.** For him 8-10 points on gold and at least 200 points on
   BTC is a good trade. On 1 hour candles the code's stop for BTC is usually 400-700 points away,
   so the first target (1R) is far beyond 200: the plan is built for a different trade size.
2. **He wants evidence before any strategy change** (option B): "how often would +200 / +8 have
   come before the stop on past setups?"
3. **AI cost must stay under $5 a day.** 15 minute candles mean four times the AI calls, and the
   old guard counted calls (60 a day), not dollars.

## Decision

### 1. Store 15m, 1h and 4h candles; each instrument's signals use one of them
`tradepilot.marketdata.timeframes: 15m,1h,4h` replaces the single `timeframe`. The candle watcher
keeps all three gap-free and announces every close. The new table `signal_timeframe` (Flyway V12)
holds each instrument's choice; without a row, `tradepilot.signal.default-timeframes` (BTC 15m)
and then `default-timeframe` (1h) apply. The decision pipeline ignores closes of the other sizes.

- **Why store all three, not only the chosen one:** switching is instant (history is already
  there), the target check can compare sizes side by side, and the chart reads them from the
  database. Cost: about 4x more candle rows, which is small (about 9,000 15m candles per instrument
  for 90 days).
- **Why a table, not configuration:** it is a trader's choice made in the app, and it must survive
  restarts and agree across app instances. The pipeline reads it at every close (one tiny query),
  so a change applies at the next close without a restart.
- **Applies from the next close; open trades keep their size.** A trade's entry window, holding
  time and tracker all use the decision's own timeframe, so nothing open is disturbed.
- The backfill keeps 300 extra candles of indicator warm-up per size, so even 4h candles cover the
  full 90 days.

Nothing else in the strategy changes: the same indicators, regime rules, AI prompt, level rules
and discipline. A 15 minute "swing" is simply smaller, so its stop and targets are smaller too.

### 2. The target check: replay, no AI calls
`GET /api/v1/signals/target-check?symbol=BTCUSD&points=200` answers option B from stored candles:

- **Trend setups per candle size.** At every close in a trending regime, a trade in the trend's
  direction at the close, with the code's own stop (swing ± 0.25 ATR, 1-3 ATR). These are the
  setups the AI is asked to judge, so the numbers say what +200 means on each candle size. One
  setup at a time, like the autopilot.
- **Real signals.** The AI's own signals with their limit entry and stop; few so far.
- **Pessimistic replay** on 15 minute candles: a candle that touches both the stop and the target
  counts as the stop (same rule as the signal tracker, ADR-0019). Results are before fees.
- Answers are cached for 15 minutes; a run reads three times 90 days of candles (about 10 s).

**Alternatives.** A real backtest with the AI on every past candle would cost hundreds of dollars
and is Phase 3 work. Counting only real signals gives too few samples today. The trend-setup
replay is free, honest about what it measures, and labelled as such in the UI.

**Behaviour does not change.** The check informs Naveen's next choice (for example a per-instrument
point target for partial exits in the trade manager, option A); it never trades.

### 3. A daily AI budget in dollars
`DailyAiBudget` replaces `DailyCallBudget`:

- **Cost from the bill.** Each answer's input and output tokens (thinking included) are priced with
  `input-dollars-per-million` and `output-dollars-per-million` (Claude Opus 5.5: $4 and $20).
- **Reserve, then settle.** Before a call it reserves the expected cost (today's average, or
  `estimated-dollars-per-call`, $0.04) and refuses if the cap would be passed; after the answer the
  reservation becomes the real cost. Two instruments calling at once cannot overshoot together.
- **Survives restarts.** At the first call of each UTC day it reads today's tokens from
  `analysis_run`, so restarting the app never resets the cap.
- **Refusal is visible.** A refused call records the decision as skipped with
  `AI_BUDGET_EXHAUSTED: Daily AI budget of $5 used up`; the UI says the daily AI budget ran out.
- `max-calls-per-day` stays as a runaway backstop (300).

With BTC on 15m (96 closes) and gold on 1h (24), a full day needs at most 120 calls, about
$4.80 at $0.04 each; closes in a chaotic market cost nothing. Settings › Signals shows the estimate
for the current choices and today's spend.

**Alternatives considered** (Naveen chose the first):
- Both instruments on 15m with a cheaper effort or a cheaper model (about $4.60 or $3.80 a day);
  kept as options if the measured cost per call turns out higher.
- A code pre-filter that calls the AI only for candidate setups: cheaper, but it changes the
  strategy; worth proposing once the target check and real costs are in.
- Prompt caching: the fixed system prompt is too short to cache, and output tokens (thinking)
  dominate the cost, so the saving would be small.

## Consequences
- Settings › Signals in the UI: candle size per instrument, the AI cost estimate, the target check.
- The prices in `application.yml` must change with the model; the cap is only as right as they are.
- The 1h-tuned settings (24-candle time stop, recent candles shown to the AI, lookback 2500 bars)
  now mean 6 hours and 26 days on 15m. That is intended (a smaller trade), but the target check
  and the paper tracker should be watched for a few days before trusting 15m with testnet orders.
