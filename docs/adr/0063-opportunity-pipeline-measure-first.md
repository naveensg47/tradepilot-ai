# ADR-0063: Opportunity pipeline, Phase A: measure before changing how trades are taken

**Status:** Accepted for Phase A (2026-12-14, Naveen chose "Yes, start Phase A"). Phases B to F
below are the proposed direction; each gets its own ADR and Naveen's OK before it is built.
Builds on ADR-0034 (real-market analysis, testnet orders), ADR-0039 (ready trades), ADR-0061
(trade map) and ADR-0055 (reports).

## Context
Naveen asked for an architecture review of advice from a ChatGPT conversation ("NEXUS AI"):
an opportunity scanner, five strategy modules, a 0-100 score, a missed-trade monitor, entry
recovery, multi-agent AI, Kafka, a Python quant engine and Kubernetes. The review (Claude Doc
"TradePilot architecture review") found:

- Much of it already exists: deterministic risk and sizing (discipline layer, ADR-0023), bracket
  orders with the stop on the exchange (ADR-0024), reconciliation, the trade map where the AI
  plans and code enters (ADR-0061), adopted strategies (ADR-0030), backtests (ADR-0035).
- The real gaps are measurement gaps. Nobody can say today:
  - how far a live fill lands from the planned entry, how long signal-to-send and send-to-fill
    take, or how many entry orders end unfilled;
  - where ideas are lost between the AI's read and a winning trade;
  - whether the AI's trade maps would have made money after fees if every idea had been allowed
    to play out.
- Without those numbers, "more trades", "more strategies" and "recover missed entries" cannot be
  judged: each could raise or lower profit.

The review also found that ADR-0039 says a fired ready trade enters "at market". The code sends a
LIMIT order at the live price (BracketOrderPlacer) and cancels it after one candle.

## Decision
Adopt "code finds, AI plans, code enters and sizes, everything measured", and build it in phases
gated by evidence. Phase A changes no trading behaviour. It only reads.

### Phase A (this ADR)
1. **Execution quality report** (`journal.execution`, `GET /api/v1/reports/execution?period=`).
   For every order the autopilot sent:
   - slippage = (fill - planned entry) x side, in points and in R (risk = |planned - stop|);
     positive is worse than planned;
   - signal-to-send and send-to-fill times (median, p90, max);
   - fill rate (filled / (filled + ended unfilled)), top reject reasons, fees as a share of risk;
   - split by instrument and by source (fired ready trade vs. "enter now" read).
   The planned entry is the testnet-aligned price (ADR-0034), so the slippage is what the order
   placer and the exchange did, not the real-market vs. testnet gap.
2. **Opportunity funnel** (`journal.funnel`, `GET /api/v1/reports/funnel?period=`).
   Reads -> ideas (ready trades) -> triggered -> signals -> allowed by discipline -> sent ->
   filled -> won, per instrument, with how ideas ended (replaced, expired, stopped first, chased,
   cancelled) and the top skip and veto reasons.
3. **Trade-map replay** (`backtest.mapreplay`, `POST /api/v1/reports/map-replay?days=`, 1-30).
   Every stored ready trade is replayed on real-market 1-minute candles with the live rules
   (`ArmedTrade`: arm at the first candle after the read, stop-first only when armed on the safe
   side, no-chase at a third of the way to TP1). Two windows:
   - **as lived:** the idea ends when it ended live (replaced, cancelled, expired, fired);
   - **to expiry:** the idea is allowed to live until its own expiry. The difference is what
     replacing or cancelling ideas cost or saved.
   Two exit rules: all out at TP1, and the plan (half at TP1, stop to entry, rest at TP2/TP3),
   both with a time stop before TP1 (120 min) and a maximum hold (24 h).
   Costs as the backtest: entry taker + 1 tick slippage, targets maker, stops and time exits
   taker + 1 tick, 18% GST on fees.
   Path inside a 1-minute candle: open, low, high, close on an up candle; open, high, low, close
   on a down candle. When stop and target are in the same candle the stop counts first.
   A 95% range for the average R is shown only with 10 or more trades.

### Later phases (proposed, each needs its own ADR and Naveen's OK)
- **B. Execution reliability:** fix what Phase A shows (unfilled limits, slow sends, rejects).
- **C. Event detection + one opportunity ledger:** 1-minute code detectors for breaks, sweeps
  and retests behind an `OpportunitySource` port; every idea from any source in one ledger
  (extending `ready_trade`) with a reason code for how it ended.
- **D. Shadow sources + promotion by evidence:** code setups and adopted strategies run in
  shadow; a source trades live only after its shadow results beat costs over enough trades.
- **E. Missed-entry recovery:** one re-arm on a clean retest of a missed level, only if replay
  shows it pays.
- **F. Calibration:** conviction vs. real win rate; size by evidence.

### Not adopted
Kafka, a separate Python engine, Kubernetes, a rewrite into a new system, multi-agent AI voting,
and a hand-weighted 0-100 score as a trade gate. Each adds cost or moving parts without fixing a
measured problem. They can be revisited if a measurement points at them.

### Amendment to ADR-0039
A fired ready trade enters with a LIMIT order at the live (testnet) price, cancelled after one
candle if unfilled, not "at market". The execution report measures what this costs in missed
fills.

## Alternatives considered
- **Build the scanner and strategy modules first (as ChatGPT proposed).** More trades without
  knowing if each kind pays after fees; rejected until Phase A numbers exist.
- **Replay only as lived.** Cannot tell whether the AI's map was good but replaced too early.
- **Replay on 5-minute candles.** Too coarse for stop-first and no-chase checks at gold's 8-10
  point targets.
- **Store replay results in a table.** Not needed yet; a replay of 30 days runs in seconds and the
  answer changes as candles arrive. A table can come with Phase D.

## Consequences
- No migration, no trading change, no AI calls. Reports read the trade, ready_trade, analysis_run
  and pre_trade_check tables and stored candles.
- The replay is an estimate: 1-minute paths, fixed slippage, testnet fills differ from replay
  fills. Its numbers are for comparing rules, not promises of profit.
- A replay backfills 1-minute real-market candles for the days asked (plus one), so the first run
  can take longer. Only one replay runs at a time (HTTP 409 while busy).
- Tick sizes for costs come from the instrument catalog, with configured fallbacks
  (`tradepilot.map-replay.fallback-tick-sizes`) when the exchange is unreachable.

## Amendment 1 (2026-12-17): reports know the mode, link delayed fills, keep unknown as unknown (R10)

**Problem.** The execution and performance reports read exchange trades only, but they did not
say so.
- **Paper mode showed failure.** An account in paper mode saw "0 sent" and an empty performance
  page, which read like a failure.
- **Unknown fees became zero.** A closed trade whose fees were not recorded counted as zero fees,
  in the execution report's total and in the performance report.
- **Delayed fills went missing.** The execution report groups orders by the period they were
  sent (a stable cohort). An entry that filled in a later period did not appear there at all.

**Decision.** Both reports carry `mode`, the account's trading mode now. An account without a
`trading_account` row is in paper mode.
- **Not applicable in paper mode.** The execution report sets `ordersApplicable = false` when the
  account is in paper mode and sent nothing in the period, so the page shows "not applicable"
  instead of 0.
- **Unknown fees.** Both reports count closed trades with unknown fees in `feesUnknown`, and
  leave those trades out of the fee totals.
- **Delayed fills linked.** `filledFromEarlier` counts entries filled in the period from orders
  sent before it. They stay in their send period's numbers and are linked to the later period
  here, not counted twice.
- **No change to the data read.** Paper results stay in the scorecard (ADR-0036). No migration;
  the new fields are additive.

Evidence:
- `ExecutionQualityCalculatorTest`: paper not applicable, unknown fees, delayed fills.
- `PerformanceCalculatorTest.unknownFeesAreReportedAsUnknownNotZero`.
- `ModeAwareReportsIT` and `ReportsFlowIT`, run against PostgreSQL.
