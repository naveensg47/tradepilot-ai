# Realistic backtests and adapting strategies (ADR-0067)

## What changed
- **Find strategies** now replays every trade the way the exchange would really charge it:
  the instrument's own fees plus GST, half the bid-ask spread on every market order, more slippage
  on stops in fast markets, targets that only fill when price trades through them, and the real
  funding Delta charged every 8 hours while the trade was open.
- Every result shows its **checks** in plain words: made money on new months, steady while chosen,
  not a lucky setting, still pays with 1.5x costs, edge is not luck, enough trades, steady across
  quarters. "Held up" means all of them passed.
- Two new entry rules: **Sweep and reclaim** (a stop hunt that fails) and **Trend dip** (a
  shallow pullback inside a trend ends).
- Every morning at 07:00 IST each adopted strategy is **health-checked** on the last 90 days. If it
  weakened or broke, a focused search looks for a replacement that passes every check; it is
  adopted in its place (or the broken one is stopped) and Telegram says so.

## Flow
```
StrategySearchService.run / StrategyHealthService.replay
  ResearchInputs        candles + regime labels, CostModel (fees, spread, slip, funding), limits
  SetupRules.signals    entry signals (same code as live)
  FastSimulator.run     pessimistic fills, costs → SimulatedTrade(r, costR)
StrategySearch
  grid → shortlist (training score) → rerank: neighbours + training parts
  judge: unseen months, quarters, 1.5x-cost replay, bootstrap, shuffled drawdown → checks → verdict
StrategyHealthService (07:00 IST)
  HealthJudge → QUIET / HEALTHY / WEAKENING / BROKEN
  weakening or broken → runNow(focused search) → adopt best HELD_UP | retire if broken
  strategy_health row → AlertPoller → "Strategy check" Telegram alert
```

## Concepts
- **Selection bias.** Trying thousands of combinations and keeping the best guarantees that some
  of what you keep is luck. Out-of-sample months, neighbour settings and bootstrap resampling are
  three different ways to ask "would this survive a slightly different world?".
- **Parameter plateau.** A real edge rarely lives on one exact stop and target. If moving the stop
  one step ruins it, the "edge" was noise fitted to the past.
- **Bootstrap.** Draw the same number of trades again, with replacement, 1,000 times. The share of
  draws with a positive average is a rough confidence that the edge is not a coin flip.
- **Monte Carlo drawdown.** The same trades in another order give a different worst dip. The 95th
  percentile is the dip to be ready for, and the health check uses it as the "this is broken" line.
- **Funding.** Perpetual futures have no expiry; funding payments keep their price near spot. A
  long held across settlements pays when the rate is positive. Short trades rarely notice; swing
  trades can.
- **Regime drift.** Markets change character. A strategy is a hypothesis; the daily check keeps
  testing it and retires it when the evidence turns.

## How to explore
- Run *Find strategies* and open *Details for learning* on a card: the checks list shows which
  tests passed and the cost per trade in R.
- `GET /api/v1/strategy-health` shows the newest check of each adopted strategy;
  `POST /api/v1/strategy-health/check` runs it now.
- Change `tradepilot.research.stress-factor` or `min-edge-confidence-pct` and search again to see
  how strict each check is. `TRADEPILOT_STRATEGY_AUTO_ADAPT=false` makes the morning check only
  suggest replacements.
- Tests to read: `FastSimulatorTest` (costs), `FundingRatesTest`, `RobustnessTest`,
  `StrategySearchTest`, `HealthJudgeTest`, `StrategyHealthServiceTest`.
