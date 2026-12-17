# ADR-0039: Top-down multi-timeframe read and ready trades entered on the live price

**Status:** Accepted (2026-12-11; builds on ADR-0037, the AI's own read)

## Context
ADR-0037 let the AI read gold itself every 15 minutes. Naveen (2026-12-11): analysing every 15
minutes is not promising. Scalps move in 5, 10 or 15 minutes, especially around the US open, so a
trade can come and go between two reads. He wants the read to use 15m, 5m, 1h and 4h candles, and
to find trades that are possible now or coming up.

Reading every 5 minutes all day is about 290 AI calls, over the $5 daily budget.

## Decision
1. **Top-down read.** Every own read gets the price action read of the 4h, 1h and 15m charts
   (`context-timeframes`) next to the 5 minute entry chart (`base-timeframe`). The structure,
   levels and candle shapes come from the same `PriceActionReader`. Prompt `setup-judge-v7` tells
   the AI to read top down: direction and big levels, then the setup, then the entry.
2. **Ready trades.** Besides "trade now", every read may leave up to two ready trades: a direction,
   a trigger price, stop, TP1-TP3, conviction, minutes valid (5 to 120) and a reason. They are
   stored (`ready_trade`, Flyway V24) and kept in memory (`ReadyTradeBook`).
3. **Entered on the live price, no AI call.** `ReadyTradeWatcher` checks every live tick:
   - a trigger above the arming price fires when the price rises to it, one below when it falls
     to it;
   - the price reaching the stop first drops the idea;
   - so does the time running out, or a newer read (which replaces them).

   `ReadyTradeFirer` checks the prices again at the live price with the ADR-0037 rules, scores the
   checklist, and stores and publishes the signal. The pre-trade check, the discipline layer and
   the order placer treat it like any other signal. Its decision key is "now minus one candle", so
   it is fresh for the pre-trade check and never takes a candle's own slot.
4. **Pace.**
   - Every 5 minutes in the fast windows: the London open 07:00-10:00 and the New York open
     08:00-11:30, each in its own city's time, Monday to Friday.
   - Every 30 minutes otherwise. Ready trades cover the time between reads.
   - At once after a candle at least 1.5 average ranges tall.
   - The 5 minute reads run even when the instrument's style trades 15 minute candles. Nothing is
     stored on a 5 minute close without a read, so the style's own decisions stay as they were.
   - Own reads stop at 90% of the daily AI budget.
   - Rough cost: 6.5 h x 12 + 17.5 h x 2 = about 113 calls a day for gold.
5. **Endpoint.** `GET /api/v1/insights/ready-trades?symbol=` lists the waiting ready trades for the
   chart.

## Alternatives considered
- **AI read every 5 minutes all day.** About 290 calls a day, over budget.
- **A cheaper model for frequent reads.** Weaker reads, at the moments that matter most.
- **Ready trades as resting orders on the exchange (stop or limit entries with brackets).**
  Rejected for now:
  - the analysis prices are real-market prices, the orders are on the testnet (ADR-0034);
  - the discipline layer must check every entry at the moment it happens.

  Code enters on the trigger instead, and the order placer moves the plan to the testnet price.
  (Amended by ADR-0063: the entry is a LIMIT order at the live price, cancelled after one candle
  if unfilled, not a market order.)

## Consequences
- A fast move between reads is caught if the AI foresaw its level. Moves it did not foresee still
  wait for the next read (5 minutes in the opens).
- Triggers are checked against the exchange's live price (the testnet feed), while the levels come
  from real-market candles. Naveen confirmed that the two charts match. The order placer already
  refuses gaps over 0.5% (ADR-0034).
- Each ready trade is traceable from the read that made it to the trade it became
  (`source_decision_id`, `fired_decision_id`).

## Amendment 1 (2026-12-16): a fired ready trade that was never checked gets one clear ending (R07)

**Problem.** A ready trade is claimed as fired in one atomic update (`WHERE status = 'WAITING'`,
so it fires once), then checked on another thread. If the app stopped or the check threw between
the two, the row stayed "fired" with no decision forever: no order, and nothing saying so.

**Decision.** No second firing: the price that triggered it is old by the time anyone could
retry, and the pre-trade freshness check would see a new decision time. Instead the row gets one
plain note. `ReadyTradeFirer.fireAsync` notes "Not acted on: checking the trade failed, so no
order was sent." when the check throws, and `ReadyTradeBook` notes "Not acted on: the app stopped
or failed before checking this trade, so no order was sent." on fired rows without a decision
older than two minutes when it loads at start-up. Each row is noted once; rows with a decision
are never touched. No migration (the note goes in `closed_detail`).

Evidence: `JdbcReadyTradeRepositoryIT.aFiredTradeWithNoDecisionIsMarkedNotActedOnOnce`,
`ReadyTradeBookTest.loadingMarksFiredTradesThatWereNeverCheckedOnce`.
