# ADR-0019: Signal tracker: every signal is followed as a paper trade

**Status:** Accepted (Phase 2a, 2026-12-07)

## Context
Phase 2a stores signals, but until now nothing said whether a signal would have worked. Three
later features need that answer before any order exists:
- the daily AI debrief (Phase 3);
- the backtest agreement check of the go-live gate;
- the user, judging the AI on AI Insights.

The tracker in the roadmap has to turn every signal into a measured result, using live prices,
without placing orders.

## Decision
- **A signal is a paper limit order.**
  - It becomes `ACTIVE` when the live price trades at the entry or better (at or below it for a long, at or above it for a short).
  - The price must get there before the next candle close (`entry-window-bars: 1`). Otherwise the signal is `EXPIRED`.
  - This is the same rule the autopilot will use for an unfilled entry in 2c.
- **The plan is measured as it was made.**
  - The stop stays where code put it: touching it is `STOPPED` at -1R, even after target 1 was reached.
  - Reaching target 1 or 2 is recorded. Target 3 closes the trade as `TARGET_HIT` (about +3R).
  - After `max-hold-bars: 24` candles the trade is `TIMED_OUT` at the last price.
  - Break-even and trailing stops belong to the trade manager (2c). Keeping them out here means the tracker measures signal quality, not management.
- **R as the unit.** Results, and the best and worst excursion (MFE/MAE), are stored as multiples of the planned risk per unit. Signals on BTC and gold can then be compared and averaged.
- **Writes only on change.** Prices arrive about once a second per instrument. They are applied in memory, and the database is written only when a signal changes state. Each change goes to the `signal` row (current state) and to the append-only `signal_event` table (history), in one transaction.
- **Catch-up after downtime.**
  - At startup the tracker replays stored 1h candles from each open signal's last step.
  - Inside one candle the order of the high and the low is unknown. The replay therefore tests the adverse extreme first: if both the stop and a target were touched, the stop wins.
  - Events from replay are marked `CANDLE_REPLAY`.
- **Pure rules.**
  - `PaperTradeRules` contains every rule as a pure function, used by both live prices and replay.
  - `SignalTracker` only wires events, memory and storage, with one lock, because the work per tick is tiny.
  - A failed write keeps the old state, so the step is retried on the next price.

## Alternatives
- **Evaluate only at candle close from candles:** simpler and no live dependency. But it is always pessimistic and up to an hour late. Live prices exist already (Phase 1), so the tracker uses them and keeps candles for catch-up.
- **Move the stop to break-even after target 1 in the tracker:** that would mix management into signal quality, and the trade manager would duplicate it. Instead, MFE and the best target show how much a managed trade could have kept.
- **Persist every tick:** about 170,000 rows a day for two instruments, for no extra insight.
- **Use the mark price:** Delta can trigger stops on the mark price, but candles and charts use traded prices. The tracker uses the last traded price so replay and live agree. Phase 2c records actual fills.

## Consequences
- Flyway V6 adds the following to `signal`:
  - tracking columns: `best_target`, `activated_at`, `closed_at`, `exit_price`, `result_r`, and MFE/MAE;
  - status and consistency checks;
  - an index on open signals.
- It also creates `signal_event`.
- AI Insights shows each signal's paper trade (state, result in R, steps). The decision list shows the outcome.
- The tracker runs only when live prices are enabled (`tradepilot.marketdata.live.enabled`).
- If the live feed is down without a restart, expiry and time stops are applied on the next price. They are applied with the correct deadline time, but the time-stop price is the one seen then.

## Amendment 1 (2026-12-17): results in R kept to six decimals; assumptions stated and versioned (R09)

**Problem.** `PaperTradeRules` rounded every R to two decimals. Paper money (`result_r × balance ×
risk %`, used by the discipline limits in paper mode) and scorecard points (`R × risk`) multiplied
that rounding. On a 400-point BTC risk, 0.005 R is 2 points; on a $100 risk it is $0.50 a trade,
every trade. The simulation's assumptions (fill on touch, no slippage, stop first inside a candle,
no fees) were written only in this ADR, so a paper number could be read as an exchange fill.

**Decision.** R is kept to six decimals (HALF_UP), and screens round for display. The rules are
listed once in `PaperAssumptions` (version `paper-v1`) and returned with every scorecard. The
`signal.result_r` column is already unbounded `NUMERIC`, so there is no migration. Results stored
before this change keep their two decimals. The paper ledger's "recent closed trades" list breaks
ties by id, as the exchange ledger now does, so equal close times always come back in the same
order.

Evidence: `PaperTradeRulesTest.keepsRToSixDecimalsSoPaperMoneyAndPointsDoNotDrift`.

## Typed signal timing after ADR 0114

The decision candle still sets when a signal is known, its entry deadline and replay resolution. Count the configured holding bars on the stored style timeframe, including on reload and when checking target maturity. Fall back to the decision timeframe on legacy rows. This affects open simulations on restart. No previously closed outcomes are rewritten.

## Amendment 2 (2026-12-29): real-market prices, and gaps replayed first (ADR-0170)

The tracker follows the real market's price instead of the trading exchange's, and replays 1-minute
candles after any gap, not stored 1h candles at startup only. See ADR-0170.
