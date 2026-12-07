# ADR-0016: Phase 2a decision pipeline: ta4j indicators, Claude as setup judge, code for every number

**Status:** Accepted (Phase 2a, 2026-12-07)

## Context
ADR-0014 decided *who* does what (the AI judges, code sets numbers, the discipline layer decides
whether) and ADR-0015 added the regime switch. Phase 2a builds the first half of that pipeline:
from a closed candle to a stored decision, taken or skipped. Several concrete choices had to be
made: which indicator library, how to call Claude, which model, how levels and size are
computed, how decisions are stored, and how the pipeline runs without slowing candle polling.

Naveen also set a rule for Phase 2c on 2026-12-07: **when the app places a trade, it must reach
Delta immediately**, not sit in a queue.

## Decision

1. **Indicators with ta4j 0.22.6**, wrapped by `IndicatorCalculator` (Adapter) so no other module
   sees ta4j types. 0.22.6 is the newest release compiled for Java 21; 0.22.7 and later need Java 25.
   Indicators use `DoubleNum` (fast); every price that can reach an order is recomputed as
   `BigDecimal` and rounded to the tick size by the `signal` module.

2. **Regime classifier in code** (`analysis.regime`), exactly as ADR-0015: ADX/EMA 50 slope for
   trends, ADX and Bollinger width percentile for ranges, ATR percentile of 90 days, a 3-ATR
   candle or a 1-ATR gap for chaos. The label is computed by replaying the last 48 candles through
   the rules, so hysteresis depends only on candles (repeatable and backtestable). **Chaotic means
   skip without an AI call.** Candle history grows to 90 days (`backfill-days: 90`, topped up once
   at startup) for the percentiles.

3. **Claude through the official Anthropic Java SDK** (`com.anthropic:anthropic-java`), behind a
   `SetupJudge` port (Strategy) so a rule-based or recorded-answer judge can replace it in
   backtests (Phase 3):
   - **Structured outputs**: the answer is constrained to the `ClaudeVerdict` JSON schema by the
     API, then checked against business rules in `SetupJudgement` (for example TRADE needs a
     direction). Nothing free-text is ever parsed.
   - **Model `claude-opus-5-5`, effort `medium`**, configurable (`TRADEPILOT_AI_MODEL`). One call
     per instrument per candle close: at most 48 a day for two instruments on 1h candles.
   - **Server-side refusal fallbacks** on (`fallbacks: default`), so a rare safety refusal is
     retried on a fallback model instead of costing a candle.
   - **Daily call cap** (`max-calls-per-day: 60`) as a hard ceiling on spend if a bug ever loops.
   - The prompt gives the AI indicators, regime, funding, open interest and the last 24 candles,
     and tells it that code sets prices and size and that NO_TRADE is the normal answer. The
     prompt has a version (`setup-judge-v1`) stored with every decision; changing it is a
     strategy change (ADR-0014).
   - **Any failure is a skip**, never a guess: no key, budget used, network, rate limit, refusal or
     an invalid answer all become `AI_UNAVAILABLE` with the cause.

4. **Code computes every number** (`signal.levels`, `risk.sizing`):
   - stop just beyond the 50-candle swing low/high plus 0.25 ATR, clamped to 1-3 ATR from entry,
     rounded away from the entry on the tick grid;
   - targets at 1R, 2R, 3R;
   - reward-to-risk = room to the opposing swing level / R (3.0 at a fresh high or low); below 1.5
     is skipped;
   - conviction below 3 is skipped; a direction against a trending regime is skipped;
   - fixed-fractional size: 0.5% of equity at risk, leverage capped at 5x, always rounded down.
     Until accounts trade (2b/2c) the size is shown for a reference equity of 10,000 USD.

5. **One decision per candle, always stored.** `analysis_run` holds every outcome (taken or
   skipped) with regime, indicators, funding/OI, the AI verdict, tokens and latency; `signal`
   holds the plan of taken setups. Nested values are JSONB: read whole, never queried by field.
   A unique key on (symbol, timeframe, candle) makes a repeated event harmless and prevents a
   second AI call.

6. **Asynchronous, on virtual threads.** `DecisionPipeline` listens to `CandleClosedEvent` with
   `@Async`; Spring Boot runs each call on a virtual thread, so a 10-second AI call never delays
   candle polling and both instruments are analysed in parallel.

7. **Hand-off to execution is an event that must be acted on at once.** `SignalCreatedEvent` is the
   only way a plan leaves the `signal` module. In Phase 2c the autopilot handles it **in the same
   flow**: discipline checks with the live price, then the bracket order (entry plus exchange-side
   stop-loss) goes to Delta immediately through `ExchangeGateway.placeOrder`, with an idempotent
   client order id. No queue, no batching, no scheduled sender. A manual order (Phase 4) follows
   the same rule. If Delta rejects the order, the rejection is recorded and shown; it is never
   silently retried later at a different price.

## Alternatives considered
- *Indicators by hand:* fewer dependencies, but ADX, RSI and Bollinger have subtle smoothing rules
  that ta4j already implements and tests. *ta4j 0.30 (newest):* needs Java 25; moving the whole
  backend off Java 21 LTS for one library is not worth it now.
- *Raw HTTP to the Claude API:* fewer dependencies, but we would hand-write retries, error types
  and schema handling that the official SDK provides. *Free-text answers parsed with regex:*
  fragile; structured outputs make an unreadable answer impossible.
- *A cheaper model by default (Sonnet 5.5 or Haiku 5.5):* about half or a tenth of the cost. The
  judgement is the product, so it starts on the strongest generally available model at a
  moderate effort; the model is one setting, and the go-live gate (ADR-0014) will show whether a
  cheaper model trades as well. Changing it is a strategy version change.
- *AI proposes entry/stop/targets:* rejected in ADR-0014; models are confidently wrong with
  numbers, and code-computed levels are repeatable in backtests.
- *Regime from the AI:* not repeatable, costs a call even in chaos, cannot be backtested cheaply.
- *A message queue (Kafka, RabbitMQ) between signal and execution:* adds latency and an
  operational system for no benefit in a monolith, and conflicts with "orders go to Delta at
  once". In-process events are enough; if modules split later (ADR-0001) the event becomes a topic
  with the same at-once handling.
- *Separate tables for indicators and AI verdicts:* more joins and migrations for data that is
  always read whole. JSONB keeps it in the row it explains.

## Consequences
- New module `context`; `analysis`, `signal` and `risk.sizing` gain code; Flyway V5 adds
  `analysis_run` and `signal`.
- The pipeline runs without a Claude key: every candle is still recorded (regime, indicators,
  context) and skipped as `AI_UNAVAILABLE`, so the UI and data can be developed for free.
- Expected AI cost at default settings: roughly 2 cents a call, at most about 1 USD a day for two
  instruments (fewer when the market is chaotic). See docs/setup/credentials.md.
- Delta's ticker field names for funding and open interest (`funding_rate`, `oi_contracts`,
  `oi_value_usd`, `oi_change_usd_6h`) are mapped leniently: a missing field is `null`, and the
  prompt says "n/a". Confirm them with the next testnet smoke test.
- The tracker (signal lifecycle on live prices) is the next 2a step; until then every signal stays
  `NEW`.
