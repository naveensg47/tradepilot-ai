# Phase 3 learning guide: regime playbooks, the right tool for the market

A trend strategy makes money in trends and bleeds sideways. A mean-reversion strategy does the
opposite. Phase 3c looked for one strategy that works in every market, which averages those
periods away. Regime playbooks ask a sharper question: **which strategy works in trends, which
works sideways, and is the pair better than either alone?** The autopilot then switches between
them by the live market label and stands aside when it has nothing for the market it is in.

Decisions and alternatives: [ADR-0032](../adr/0032-regime-playbooks.md). Read
[phase-3c.md](phase-3c.md) first: this builds on the strategy lab.

## 1. What got built, in the order to read it

| Step | Where (under `backend/`) | What to look at |
|---|---|---|
| 1 | `modules/analysis/.../regime/RegimeClassifier.java` | The existing classifier; `classifyEach` labels a whole history without looking ahead |
| 2 | `modules/backtest/.../research/regime/RegimeLabeller.java` | Runs it over research history with the live percentile window |
| 3 | `.../research/regime/RegimeLabels.java` | Labels as a `byte[]`, and `mask`: keep only one market kind's signals |
| 4 | `.../research/engine/FastSimulator.java` | The multi-plan `run`: signal `+2` means "long, use exit plan 2" |
| 5 | `.../research/search/StrategySearch.java` | `Slot`, the extra replays per market kind, `bestPlaybook`, `byRegime` |
| 6 | `.../research/search/PlaybookResult.java`, `RegimeSplit.java` | What a search now returns |
| 7 | `app/.../db/migration/V19__regime_playbooks.sql` | `regime` and `playbook_id` on `adopted_strategy`, the new unique index |
| 8 | `modules/common/.../strategy/StrategyInForce.java` | "One strategy or one playbook", and `forRegime` |
| 9 | `.../research/adopt/AdoptionService.java` | `adoptPlaybook`, and the port returning a `StrategyInForce` |
| 10 | `modules/signal/.../pipeline/DecisionPipeline.java` | The regime picks the part; `PLAYBOOK_STANDS_ASIDE`; "with the trend only" |

Tests worth reading: `RegimeLabelsTest`, `StrategySearchTest.buildsRegimePlaybooks...`,
`FastSimulatorTest.aPlaybookSignal...`, and the three playbook tests in `DecisionPipelineTest`.

## 2. Concepts

**Conditioning on a regime.** Masking signals to one market kind is "conditioning": we measure a
strategy's results *given* the market is trending. The label at a candle uses only that candle and
earlier ones, so the replay never knows the future. A label that peeked ahead (for example "this
week turned out to be a trend") would make every trend strategy look perfect.

**Same labels as live.** The research labels come from the same classifier class and the same
indicator code as the live pipeline, with the percentile window capped at what live loads
(2,500 candles). If research and live labelled differently, a part tested on "trending" candles
would trade on different candles live. This is the same "one code path for research and live" idea
as `SetupRules` in ADR-0031.

**Fewer trades per part, so a lower bar.** A part trades in only some markets, so it gets half the
training-trade minimum. The combined playbook must still meet the full minimum, and the verdict
rules on unseen months are unchanged.

**Why combine and replay together.** Two parts that each look good alone can still disappoint as a
pair: one trade at a time means a trend trade can block a sideways one, and daily loss limits are
shared. So every combination is replayed as one account. Encoding the part in the signal value
(`+1`/`-1` for part 1, `+2`/`-2` for part 2) lets the simulator stay one fast loop over `double[]`
arrays.

**Selection bias, again.** We try up to 15 combinations per candle size and keep the best by
training score. That is more choosing, so more chance of luck. The defence is unchanged: the unseen
months play no part in choosing, and the verdict is judged there.

**"Stand aside" is a strategy.** A playbook with no sideways part is a deliberate rule: "only trade
trends". It is tested that way: in sideways markets it takes no trades, and that is counted in its
results (fewer trades, often fewer losses).

## 3. How to explore

1. In IntelliJ run `StrategySearchTest` and put a breakpoint in `bestPlaybook`: watch the
   `trendChoices` x `rangeChoices` loop and the combined training score.
2. Run `RegimeLabellerTest.twoYearsOfFiveMinuteCandlesTakeSeconds` to see how long labelling two
   years takes on your machine.
3. In the app, Strategies > Find strategies: run a search, open a playbook card, compare it with
   the best single strategy of the same style, and adopt it.
4. In the database:
   ```sql
   SELECT id, symbol, style, regime, playbook_id, retired_at FROM adopted_strategy ORDER BY id;
   ```
5. Watch the backend log for `Adopted playbook ...`, and on Autopilot > Why no trades for
   "Playbook stands aside".

## 4. Try it yourself

- Set `tradepilot.research.playbook-parts: 0` and confirm no playbooks come back.
- Add a fourth slot "sideways, against the last trend" in `StrategySearch.Slot` and see whether it
  ever wins on training months. Then check whether it holds up on unseen months.
