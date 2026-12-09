# ADR-0027: Phase 3a backtest: replay through the live rules, pessimistic simulated broker, no AI calls, strategy versions by fingerprint

**Status:** Accepted (2026-12-09; first part of Phase 3, builds on ADR-0014, ADR-0023, ADR-0025 and ADR-0026)

## Context
ADR-0014's proof ladder starts with a backtest: "Backtest, then paper autopilot on the testnet,
then live at reduced size". The go-live gate also compares testnet results with "the range the
backtest predicted". Everything else in Phase 3 (news in the AI's context, regime playbooks, the
weekly what-if report) needs a backtest to show whether it helps. So the backtest comes first.

Facts that shape the design:

- The AI judges each setup with Claude at about $0.04 a call, and the daily budget is $5
  (ADR-0025). Asking it again about 90 days of 15-minute candles would cost about $340.
- The signal, discipline and trade-manager rules already exist as code. A backtest that copies them
  would drift from the live rules after the first change.
- Stored candles give open, high, low and close only. They do not say whether the high or the low
  came first.
- Delta India charges a percentage fee on every fill, plus 18 % GST on the fee.

## Decision

### 1. No AI calls: two sources of trade ideas (Naveen picked this, 2026-12-09)
| Source | Ideas | Use |
| --- | --- | --- |
| `CODE_RULES` (default) | Every candle close in a trending regime, in the trend's direction, judged at the minimum conviction | Free, covers all stored history; tests the levels, management and discipline rules |
| `RECORDED_AI` | The AI's own past signals for that candle size | Tests how the AI's picks would have traded; only since signals were recorded |

Both ideas go through the same code afterwards. A recorded AI signal is re-planned with the
strategy's levels, so a "what if" on stops or targets applies to it too.

### 2. Reuse the live rules, not copies
- **Signal rules:** `SetupEvaluator` (counter-trend veto, reward-to-risk to the swing level) and
  `LevelCalculator`, built from the strategy's settings.
- **Size:** `PositionSizer` on the simulated balance, with the risk `DisciplineRules.allowedRisk`
  allows. The risk never rises right after a loss.
- **Discipline:** a new pure class `DisciplineRules` (`risk.discipline`) holds the counting rules:
  loss limit, trades used, loss streak, cooldown and allowed risk. `DisciplineEngine` and
  `PreTradeGate` now call it too, so the live gate and the backtest cannot disagree. The news
  blackout uses the stored high-impact events.
- **Trade manager:** `StopRules` (now public) for target 1, break-even, the trailing stop and
  "stops only tighten". The same numbers come from `TradeManagerSettings`.

### 3. A pessimistic simulated broker
- The entry is a limit order at the signal close that waits one candle, like the bracket order.
- Trades are managed on the finest stored candles (15 minutes), and the trailing stop moves at
  signal candle closes, as in live trading.
- When one candle touches both the stop and a target, **the stop wins**. A stop moved during a
  candle counts from the next one. A candle that opens beyond the stop fills at its open (a gap).
  On the candle where the entry fills, a stop counts but a target does not.
- Fees are charged on every fill: maker 0.02 % on the entry and taker 0.05 % on every exit, plus
  18 % GST on the fee. Every taker exit also loses one tick of slippage. All of these are in
  `tradepilot.backtest.*`; check them against Delta's fee page.
- One trade at a time per run. A trade still open at the end closes at the last price
  (`END_OF_TEST`).

### 4. Strategy versions by fingerprint
`StrategyConfig` holds every rule that decides a trade: signal rules, manager rules, discipline
limits and the prompt version. Its `fingerprint()` is SHA-256 over the values in a fixed order,
with numbers stripped of trailing zeros. Each distinct set is stored once in `strategy_version`
(Flyway V14), and each run in `backtest_run` points at its version. Settings that never change a
trade (look-back sizes, retries) are left out, so they do not create new versions.

A run can carry **overrides**: risk, minimum reward-to-risk, the share taken at target 1, the
trailing distance, the time stop, trades per day and the daily loss limit. They never change a
live setting. They only produce another version, so results under different rules never mix.

### 5. Synchronous, one at a time, stored
`POST /api/v1/backtests` runs the backtest and answers with the result. A 90-day 15-minute replay
takes about 0.3 s after `IndicatorSeries` started caching snapshots and percentile inputs. The
regime walk had been re-ranking a long window per bar, which took about 5 s per run. Only one
run goes at a time (`409` otherwise), so a backtest never slows live trading. The newest 50 runs
per account are kept.

## Alternatives considered
- **Ask the AI on past candles:** this is the most faithful option, but it costs about $340 per
  90 days of 15-minute candles, far over the $5 a day budget. It also has look-ahead risk, because
  the model may "know" what happened next. Rejected by Naveen's pick.
- **A small AI sample each night:** cheap, but the samples are too few to measure expectancy for
  months. Kept as a possible Phase 3 extension.
- **A separate backtest copy of the rules:** simpler to write, but it drifts from the live code.
  Rejected (section 2).
- **Optimistic or midpoint same-candle rule:** this flatters results. The go-live gate needs a
  conservative prediction. Rejected.
- **Background jobs with polling:** not needed at 0.3 s. We will revisit it if runs grow (more
  instruments, years of 1-minute candles).
- **Using a library (ta4j's backtest, Backtrader):** neither can run our discipline layer and trade
  manager without rewriting them. Rejected.

## Consequences
- The go-live gate can compare a version's testnet results with its own backtest.
- **Fees matter on short candles.** A 15-minute BTC trade risking 0.5 % with a stop about 120
  points away pays about 0.7R in fees and GST over the round trip. The 15-minute target and stop
  rules need a positive average R *after* fees, and the backtest shows that number directly.
- Results depend on stored history (`tradepilot.marketdata.backfill-days`, 90 by default). A
  longer test needs a longer backfill.
- Funding payments are not charged yet. They are small for trades held hours, and are noted for the
  Phase 5 scorecard.
- Code-rule ideas are not the AI's picks. The two sources answer different questions, and the page
  must say which one was used.
