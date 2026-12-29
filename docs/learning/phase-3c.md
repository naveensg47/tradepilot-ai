# Phase 3c learning guide: finding strategies without fooling yourself

Phase 3a replays *your* rules. Phase 3c asks the opposite question: **which simple rules would have
worked on BTC and gold over the last one to two years, and do they still work on months they never
saw?** It downloads real-market history, tries about a thousand rule sets in a couple of seconds,
and lets you adopt one per instrument and style. No AI, no cost.

Decisions and alternatives: [ADR-0030](../adr/0030-strategy-lab-history-search-holdout.md).

## 1. What got built, in the order to read it

| Step | Where (under `backend/`) | What to look at |
|---|---|---|
| 1 | `modules/common/.../exchange/HistoricalCandleSource.java` | A port for long history, separate from the trading gateway |
| 2 | `modules/exchange-delta/.../DeltaHistoricalCandleSource.java` | An unsigned client on the real-market host, paging 2000 candles per call |
| 3 | `app/.../db/migration/V17__create_strategy_research.sql` | `research_candle`, `research_history`, `strategy_search`, `adopted_strategy` |
| 4 | `modules/backtest/.../research/history/HistoryBackfill.java` | Older candles once, newer candles every time, in chunks so a stop resumes |
| 5 | `modules/backtest/.../research/engine/Bars.java`, `IndicatorCache.java` | Candles as `double[]`, EMA/ATR/RSI/highest/lowest computed once per series |
| 6 | `.../research/engine/SetupRules.java` | The four setup families as pure functions: one signal per candle, known at its close |
| 7 | `.../research/engine/FastSimulator.java` | The pessimistic replay: next-open entry, stop first, gaps, break-even next candle, discipline limits |
| 8 | `.../research/engine/SliceStats.java` | Results in R for any window: win rate, expectancy, profit factor, drawdown |
| 9 | `.../research/search/StrategySearch.java` | The grid, the 70/30 split, choosing on training only, the verdict |
| 10 | `.../research/search/StrategySearchService.java` | Background worker, progress, the account's limits and fees |
| 11 | `.../research/adopt/AdoptionService.java` | Adopt / stop using; implements the `AdoptedStrategies` port |
| 12 | `modules/api/.../research/StrategyResearchController.java` | The REST endpoints |

Frontend: `frontend/src/pages/StyleStrategies.tsx` (the "Find strategies" tab),
`src/lib/research.ts` (every phrase), `src/components/RCurveChart.tsx`.

## 2. Concepts

**Overfitting is the enemy.** Try enough rule sets on the same data and one will look brilliant by
pure luck. The fix is old and simple: **hide some data while choosing**. We split each
instrument's history into the older 70% (training) and the newest 30% (holdout). The search may
only look at training results to decide what is "best". Then, and only then, it looks at the
holdout. A rule set that was lucky in training usually falls apart there. `StrategySearchTest`
proves the choice ignores the holdout: changing the holdout candles leaves the chosen set unchanged.

**Why the newest months are the holdout.** Markets change. The newest months are the closest thing
we have to "the current market", so that is the test we care about most. The last 90 days are shown
on their own too.

**Results in R.** R is the amount risked on one trade. A stop of 200 points is 1R; a 300-point win
is +1.5R. Fees are converted to R too: `(entry fee + exit fee) / stop distance`. Results in R do not
depend on account size, so one replay serves every balance. At 0.5% risk per trade, +10R is about
+5% on the balance.

**Expectancy x square root of trades.** Average R per trade (expectancy) alone favours a rule that
traded three times and won twice. Multiplying by the square root of the trade count favours an
edge that shows up often, which is more likely to be real. It is the same idea as a t-statistic.

**Primitive arrays for speed.** `BigDecimal` is right for money in orders. For research that tries a
thousand rule sets over 210,000 candles, `double[]` is about a hundred times faster and the small
rounding does not change any decision. Indicators are computed once per series and shared by every
rule set; signals once per family and parameter set and shared by every stop/target.

**Monotonic queue.** "Highest high of the last N candles" for every candle naively costs N steps
each. `IndicatorCache.extremeBefore` keeps a queue of candidates that can still be the maximum, so
the whole series costs one pass. A classic interview algorithm with a real use.

**Ports keep modules apart.** The live pipeline (signal module) must read adopted strategies, but
the backtest module already depends on the signal module. Putting the `AdoptedStrategies` interface
in `common` and the implementation in `backtest` avoids a dependency cycle (dependency inversion).

## 3. How to explore

1. Start the app as usual, open **Strategies & Backtest → Find strategies**, keep "2 years" and
   press **Find strategies**. The first run downloads history (watch the progress line and the
   `Research history ...` log lines), then the search itself takes seconds.
2. Read a card top-down: the badge and green/red line are the **unseen months**. Open "Details for
   learning": the grey part of the curve is training, the coloured part is the holdout.
3. In psql: `SELECT symbol, timeframe, count(*), min(open_time) FROM research_candle GROUP BY 1,2;`
   shows how far Delta's history really goes for each instrument.
4. Change a point grid in `application.yml` (`tradepilot.research.styles`) and search again. Then
   ask: did more choices give better *holdout* results, or only better training results?
5. Run `./gradlew :modules:backtest:test --tests '*research*'` and read `FastSimulatorTest`: each
   test is one pessimistic rule.

## 4. What is not done yet
- ~~The live autopilot does not use an adopted strategy yet.~~ Done: see section 5 (ADR-0031).
- Funding is not charged in research replays (it is small for trades held hours; swing trades held
  for days pay a few funding rounds).

## 5. Trading an adopted strategy (ADR-0031)
**Concept: test what you trade, trade what you tested.** A search result is a whole package: entry
rule, candle size, stop, target, break-even and time limit. If live trading swaps any part for its
own default (a different entry, a partial exit, a trailing stop), the unseen-months verdict no
longer describes what is being traded. So the follow-up wires every part:

- **Shared code, not copied code.** `SetupRules`, `IndicatorCache` and `Bars` moved to
  `analysis.setup`, below both `signal` and `backtest` in the module graph. Copying them into
  `signal` would have worked today and drifted tomorrow. Look at the `build.gradle.kts` files to see
  why `signal` could not simply depend on `backtest` (a cycle).
- **Strategy pattern, small form.** `DecisionPipeline` builds a `Candidate` either from the style's
  setup detector or from the adopted strategy. Each candidate carries its own rules for the AI's
  verdict as a `Function<SetupJudgement, Evaluation>`, so the AI step, the checklist and storage stay
  one code path.
- **Exit plans as data.** The signal row stores the strategy's break-even and time limit; the trade
  manager reads them once into `trade_management.exit_plan` (`STANDARD`, `FIXED`,
  `FIXED_BREAK_EVEN`), so a restart keeps managing the trade the same way.

**How to explore:**
1. Read `DecisionPipeline.adoptedCandidate` and `SetupEvaluator.evaluateAdopted`, then
   `DecisionPipelineTest.anAdoptedStrategy*`.
2. Read `TradeManager.manageFixed` and the two `anAdoptedStrategy*` tests in `TradeManagerTest`.
3. Adopt a strategy on the Strategies page, then watch the log for "Adopted strategy ... signals" or
   "No signal from the adopted strategy" at each close of its candle size.
4. Question to think about: the AI can veto the strategy's signals. Over a few weeks, compare the
   skipped `NO_SETUP` signals' would-be results with the taken ones. Is the AI adding value here?

