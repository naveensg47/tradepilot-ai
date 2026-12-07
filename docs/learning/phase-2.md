# Phase 2a learning guide: from a closed candle to a signal

Phase 2a makes the platform *think*. Every time a candle closes, the backend computes indicators,
decides what kind of market it is in, asks Claude whether there is a setup worth taking, and lets
**code** turn a "yes" into exact prices and a position size. Every outcome, taken or skipped, is
stored with its reason. Nothing trades yet: orders arrive in Phase 2c. The React side has its own
note, [phase-2-frontend.md](phase-2-frontend.md).

Decisions and their alternatives: [ADR-0014](../adr/0014-autonomous-trading-with-discipline-guardrails.md) (why an
autopilot at all), [ADR-0015](../adr/0015-regime-tilt-debrief-shadow.md) (regime switch) and
[ADR-0016](../adr/0016-phase-2a-decision-pipeline.md) (how this pipeline is built).

## 1. What got built, in the order to read it

| Step | Where (under `backend/modules/`) | What to look at |
|---|---|---|
| 1 | `common/.../domain/DerivativesStats.java`, `Direction.java` | New domain records: funding and open interest, long or short |
| 2 | `exchange-delta/.../DeltaExchangeGateway.getDerivativesStats` | Reading funding and OI from Delta's public ticker |
| 3 | `marketdata/.../CandleCloseWatcher.java` | Now polls every symbol in `tradepilot.marketdata.symbols`; one failure never blocks the others |
| 4 | `context/.../MarketContextService.java` | Funding and OI with a 1-minute cache; an outage returns empty instead of failing the decision |
| 5 | `analysis/.../indicator/` | `IndicatorCalculator` builds a ta4j series and an `IndicatorSnapshot` (EMA, RSI, MACD, ADX, ATR, Bollinger, swings, percentiles) |
| 6 | `analysis/.../regime/RegimeClassifier.java` | Trending up, trending down, ranging or chaotic, with hysteresis |
| 7 | `analysis/.../judge/` | The `SetupJudge` **port**: what the AI is asked and what it may answer |
| 8 | `analysis/.../judge/claude/` | The Claude **adapter**: prompt, structured output, daily budget, error mapping |
| 9 | `risk/.../sizing/PositionSizer.java` | Fixed-fractional sizing with a leverage cap |
| 10 | `signal/.../levels/LevelCalculator.java` | Stop, targets and reward-to-risk, rounded to the tick size |
| 11 | `signal/.../decision/SetupEvaluator.java` | The rules that turn a verdict into a signal or a skip reason |
| 12 | `signal/.../pipeline/DecisionPipeline.java` | The conductor: listens for `CandleClosedEvent` and runs steps 4 to 11 |
| 13 | `app/.../db/migration/V5__create_analysis_run_and_signal.sql` | Where every decision is stored, and why |
| 14 | `api/.../market/MarketDataController.java`, `api/.../insights/InsightsController.java` | Chart candles, instruments, context and the AI Insights endpoints |

## 2. How one candle becomes a decision
```
CandleCloseWatcher  --CandleClosedEvent(BTCUSD 1h 10:00)-->  (Spring event, returns at once)
DecisionPipeline.onCandleClosed                               (@Async, virtual thread)
  ├─ already decided this candle?  -> stop (idempotent)
  ├─ last 300+ candles from Postgres
  ├─ IndicatorCalculator          -> IndicatorSnapshot (23 numbers)
  ├─ RegimeClassifier             -> CHAOTIC? -> SKIPPED(REGIME_CHAOTIC), no AI call, no cost
  ├─ MarketContextService         -> funding, OI (optional)
  ├─ SetupJudge (Claude)          -> TAKE LONG breakout, conviction 4, reasons...
  │                                  or Unavailable(AI_BUDGET_EXHAUSTED) -> SKIPPED(AI_UNAVAILABLE)
  ├─ SetupEvaluator
  │     LevelCalculator           -> entry, stop, T1/T2/T3, R:R to the opposing swing
  │     PositionSizer             -> contracts, risk amount, leverage
  │     R:R < 1.5 / conviction < 3 -> SKIPPED with that reason
  ├─ JdbcDecisionRepository.save  -> analysis_run (+ signal) in one transaction
  └─ after commit: DecisionRecordedEvent, SignalCreatedEvent   (2c will place the bracket order)
```

## 3. Concepts and patterns used (and why)

**AI judges, code computes.** A language model is good at weighing messy evidence ("is this a clean
breakout or a fake-out?") and bad at arithmetic it cannot check. So Claude answers a small, closed
question: take or skip, which side, what kind of setup, how sure, and why. Code sets every price and
the size. If Claude says something odd, the worst case is a skipped trade, never a wrong stop.

**Ports and adapters, again.** `SetupJudge` is a port; `ClaudeSetupJudge` is one adapter. Tests use a
fake judge, the backtester in Phase 3 can replay stored verdicts, and a different model is one new
class. This is the same idea as `ExchangeGateway` in Phase 0.

**Structured output with schema validation.** The Anthropic SDK turns the `ClaudeVerdict` record into
a JSON schema and the API constrains the answer to it. The record's own constructor then checks the
business rules (conviction 1 to 5, a side when taking). Two layers: shape by the API, meaning by us.

**Sealed results instead of exceptions.** `JudgeResult` is either `Judged` or `Unavailable(code)`.
A network error, a refusal or an exhausted budget are *expected* outcomes for an AI call, so they are
values the pipeline must handle (the compiler checks the `switch`), not exceptions that might escape.

**Hysteresis.** A regime that flips every candle is useless. The classifier needs a stronger signal to
*enter* a regime than to *stay* in it, and after chaos it waits a few candles before trusting calm.
Thermostats work the same way.

**Percentiles over absolute thresholds.** "ATR is 900" means nothing on its own: it is calm for BTC and
wild for gold. "ATR is in its 97th percentile of the last 90 days" means the same thing for both.

**Fixed-fractional sizing.** Risk a fixed share of equity (0.5%) per trade: size = risk amount /
distance to stop. A wide stop means a small position; a tight stop means a larger one, capped at 5x
leverage. This is what keeps one bad trade from mattering.

**Idempotency.** The unique key (symbol, timeframe, candle_open_time) on `analysis_run` means a
replayed `CandleClosedEvent` (restart, two instances) cannot create a second decision or a second
signal. Phase 2c will rely on this so a candle can never place two orders.

**Async listeners on virtual threads.** Claude can take tens of seconds. `@Async @EventListener` hands
the work to a virtual thread, so the candle watcher (and its ShedLock lock) is never held hostage by
an AI call.

**Publish after commit.** Events go out only after the database transaction commits. Otherwise a
listener could act on a signal that a rollback then erased.

**Budgets and fail-safe defaults.** `max-calls-per-day` (60) caps AI spend. With no API key the app
still runs and stores `AI_UNAVAILABLE` decisions. Risk above 1% or leverage above 5x refuses to start.

**Orders go to Delta immediately (Phase 2c).** When the autopilot takes a signal, the entry and its
stop-loss go to Delta together as one bracket order, at once. A stop that lives only in our memory
dies with our process; a stop on the exchange does not.

## 4. Testing strategy

| Test | Kind | Teaches |
|---|---|---|
| `IndicatorCalculatorTest` | Unit with generated candles (`TestCandles`) | Indicator values on known shapes; too little history is refused |
| `RegimeClassifierTest` | Unit | A trend, a range and a spike each get the right label; hysteresis holds |
| `SetupPromptBuilderTest` | Unit | The prompt is deterministic: same snapshot, same text (needed for backtests and caching) |
| `ClaudeSetupJudgeTest` | Unit, no network | Request parameters, verdict mapping, budget, every failure code |
| `LevelCalculatorTest`, `PositionSizerTest` | Unit | Stop clamps, tick rounding, R:R, leverage cap, rounding down |
| `SetupEvaluatorTest` | Unit | Every skip reason, and a valid long and short |
| `DecisionPipelineTest` | Unit with fakes | The whole flow, idempotency, an AI outage still stores a decision |
| `JdbcDecisionRepositoryIT` | Integration (Testcontainers Postgres, CI only) | JSONB round trip, unique key, one transaction |
| `MarketDataControllerTest`, `InsightsControllerTest` | Web layer (MockMvc) | JSON shapes, limits, 404s |

## 5. Run and explore it

1. Optional: add `ANTHROPIC_API_KEY` to the repo-root `.env` (how to get one:
   [credentials.md, section 4](../setup/credentials.md)). Without it everything still runs.
2. `docker compose up -d`, then run `TradePilotApplication` with profile `local`. On first start it
   backfills 90 days of 1h candles for BTCUSD and XAUTUSD.
3. Wait for the next hourly close (or watch the log after the backfill): look for
   `BTCUSD regime RANGING: ...` followed by `SKIPPED #12 BTCUSD ...: AI_UNAVAILABLE (...)` or
   `SIGNAL #13 BTCUSD LONG ... entry ... stop ...`.
4. Try the API:
   ```bash
   curl localhost:8080/api/v1/market/instruments
   curl "localhost:8080/api/v1/market/candles/BTCUSD?timeframe=15m&limit=100"
   curl localhost:8080/api/v1/market/context/BTCUSD
   # AI Insights needs a token: sign in first (see docs/api for the Postman collection)
   curl -H "Authorization: Bearer $TOKEN" "localhost:8080/api/v1/insights/decisions?limit=20"
   ```
5. Look at the database: `SELECT symbol, regime, outcome, skip_reason FROM analysis_run ORDER BY id DESC LIMIT 10;`
   and `SELECT * FROM signal;`. Read the table comments with `\d+ analysis_run` in psql.

### Exercises to cement it
1. Set `tradepilot.signal.min-reward-to-risk: 3` and restart. Which skip reason starts appearing, and why?
2. Set `max-calls-per-day: 1`. What does the second candle's decision look like?
3. In `RegimeClassifierTest`, build a series that would flicker between trending and ranging without
   hysteresis. Prove that the classifier does not flicker.
4. Change a stop by one tick in `LevelCalculatorTest` and see which assertion fails. Why is the stop
   rounded *away* from entry (FLOOR for a long, CEILING for a short)?
5. Read `SetupPromptBuilder`. Which numbers does Claude see, and which does it never see? Why?

## 6. The signal tracker: did the signal work?

[ADR-0019](../adr/0019-signal-tracker-paper-trades.md). Each signal is followed as a **paper trade** on live prices, so we
learn whether the AI's setups work before any money (even testnet money) is involved.

| Step | Where (under `backend/modules/tracker/`) | What to look at |
|---|---|---|
| 1 | `PaperTradeRules.java` | Every rule as a pure function: limit entry, expiry, stop, targets, time stop, R maths, candle replay |
| 2 | `TrackedSignal.java`, `SignalEvent.java` | Immutable state; each step makes a new copy |
| 3 | `SignalTracker.java` | Startup catch-up, new signals, live ticks; one lock; writes only on change |
| 4 | `JdbcSignalTrackingRepository.java`, `app/.../V6__signal_tracking.sql` | State on `signal`, history in `signal_event`, one transaction |

```
NEW ──price reaches entry──▶ ACTIVE ──stop touched──▶ STOPPED (-1R)
 │                            ├──T1, T2 recorded──▶ (still ACTIVE)
 │                            ├──T3 reached──────▶ TARGET_HIT (+3R)
 │                            └──24 candles──────▶ TIMED_OUT (R at the last price)
 └──next candle close passes──▶ EXPIRED (0R)
```

**Functional core, imperative shell.** `PaperTradeRules` decides; `SignalTracker` does the I/O
(events, memory, database). The core has no clock, database or Spring, so its tests read like the
rules themselves (`PaperTradeRulesTest`).

**Measure in R.** "+150 USD" means nothing without the risk taken. "+1.5R" means the trade won one
and a half times what it risked, on any instrument and any size. Expectancy (the average R per
trade) is the number the go-live gate will check.

**MFE and MAE.** Maximum favourable and adverse excursion: how far the price went for and against
the trade while it was open. A signal stopped at -1R after reaching +1.8R tells a different story
than one that never moved: the setup was right and the management (2c) could have kept profit.

**Pessimistic replay.** A candle says the high and the low, not which came first. When both the
stop and a target sit inside one candle, the replay assumes the stop came first. When you cannot
know, choose the assumption that cannot flatter the strategy.

**Write on change, not on tick.** Ticks are applied in memory; the database sees a few rows per
signal. If a write fails, the in-memory state stays as it was, so the step is retried on the next
price instead of being lost.

### Try it
1. With live prices on, watch the log for `Tracking signal ...`, then `ACTIVATED`, `TARGET1` or
   `STOPPED` lines.
2. `SELECT status, best_target, result_r, max_favourable_r, max_adverse_r FROM signal;` and
   `SELECT * FROM signal_event ORDER BY id;`.
3. Stop the app for a few hours and start it again: look for `Replayed N candle(s)` and events with
   source `CANDLE_REPLAY`.
4. Exercise: in `PaperTradeRulesTest`, write a short signal that gaps straight through its stop.
   What fill price does the tracker record, and is that realistic?

## 7. Explaining decisions to everyday traders

[ADR-0020](../adr/0020-plain-language-insights.md). AI Insights now leads with plain words and
keeps the technical record behind a fold. On the backend that took two small changes.

| Step | Where | What to look at |
|---|---|---|
| 1 | `analysis/.../claude/ClaudeVerdict.java` | The new `summary` field and its `@JsonPropertyDescription`: the description *is* the instruction, because it goes into the JSON schema Claude must answer in |
| 2 | `analysis/.../claude/SetupPromptBuilder.java` | The extra rule in the system prompt and the version bump to `setup-judge-v2` |
| 3 | `api/.../insights/DecisionSummaryView.java` | `aiSummary`, and `resultUsd` = result in R × money at risk |

**Field order is prompt design.** With structured outputs the model writes the JSON fields in
schema order. `summary` is last, so Claude has already written its reasoning and key factors and
only has to condense them. Put it first and the model would commit to a summary before thinking.

**Audience-specific output from one call.** One answer carries two texts for two readers: the
technical `reasoning` for learning and audit, and the `summary` for a beginner. A second call to
"translate" would double cost and latency.

**Schema evolution without a migration.** The verdict is stored as JSONB. Old rows simply lack
`summary`, Jackson reads it as `null`, and the UI falls back to the code-built headline. Adding a
nullable field is a backward-compatible change. Renaming or removing one would not be.

**Version the prompt.** Any prompt change can change trading behaviour, so it gets a new version
stored with each decision. You can then compare v1 and v2 decisions side by side.

### Try it
1. With `ANTHROPIC_API_KEY` set, wait for a candle close, then
   `SELECT ai_judgement->>'summary', prompt_version FROM analysis_run ORDER BY id DESC LIMIT 5;`.
2. `GET /api/v1/insights/decisions` (Postman, Insights folder): look at `aiSummary` and `resultUsd`.
3. Exercise: write a test that fails if `summary` contains "EMA", "RSI" or "ADX". Should it reject
   the decision, or only log a warning? Why?

## 8. What comes next
Phase 2b adds the discipline layer and kill switch; 2c places bracket orders on the testnet
straight away and manages the open trade, while the tracker keeps measuring the plan.
