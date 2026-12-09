# ADR-0026: Phase 2c trade manager: partial exit, break-even, trailing stop, time stop, early exit, close by hand

**Status:** Accepted (2026-12-09; second part of Phase 2c, builds on ADR-0014 and ADR-0024)

## Context
Since ADR-0024 a real trade ends only at its exchange stop-loss (−1R), its exchange take-profit
(+3R) or the kill switch. ADR-0014 promised more: "the trade manager moves the stop only in the
trade's favour: partial exit at T1 and stop to break-even, ATR trailing stop after that, a time stop
if the trade goes nowhere, and an early exit if the AI reports the setup invalidated." The Positions
page also needs a Close button ("Close is always allowed, because it lowers risk").

Facts that shape the design:

- Delta's bracket legs always close the **whole** position and resize when the position changes, so
  a partial exit is just a reduce-only market order; the stop-loss keeps covering what is left.
- Delta moves a resting stop with `PUT /v2/orders` (`id`, `product_id`, `stop_price`); the order
  keeps its id, so the exchange is never without a stop while it moves.
- Stops trigger on the **mark price**; `LivePriceBook` already keeps it from `TickerUpdatedEvent`.
- Reconciliation (ADR-0024) already records every close from the exchange's fills; it must keep
  doing so, and must not report a mismatch after a partial exit.

## Decision

### 1. The rules
| Rule | When | What the manager does |
| --- | --- | --- |
| Target 1 | mark price reaches T1 (1R, from the signal) | reduce-only market order for half the position (rounded down; skipped for 1 contract), then the stop to entry + 0.1 % (covers fees) |
| Trailing stop | each close of a candle of the signal's size, after T1 | stop to best price − 2 × ATR(14) of the signal candle, only if tighter by a tick |
| Time stop | 24 candles of the signal's size after the fill, T1 not reached | close the rest at market (`TIME_STOP`) |
| Early exit | the AI's next signal on the instrument points the other way | close the rest at market (`EARLY_EXIT`) |
| Close by hand | `POST /api/v1/autopilot/trades/{id}/close` | open: close at market (`MANUAL`); waiting entry: cancel it |

**Stops only tighten** (`StopRules.tightens`), and a moved stop must stay at least 0.25 ATR from the
price, or Delta would trigger it at once; if it is too close the move waits for the next tick. The
take-profit at 3R stays on the exchange. Every number is in `tradepilot.trading.manager.*`.

The **early exit uses signals the pipeline already makes** (no extra AI call, so no cost against the
$5 daily budget): an opposite setup is the strongest form of "the AI says this setup is no longer
valid". A softer "invalidated" verdict needs a new prompt and is left for later.

### 2. One loop, under one lock with reconciliation
`TradeManager` runs every 2 seconds on the newest mark price. The candle-close and new-signal
listeners only note what happened; every exchange call happens in the loop or in a close by hand,
under `TradeLock`, which a reconciliation pass also holds. So the manager can never take contracts
off between reconciliation reading the position and comparing it with the trade.

### 3. Its own table, saved before sending
`trade_management` (Flyway V13) holds the stage (`INITIAL`, `BREAK_EVEN`, `TRAILING`, `EXITING`),
the stop on Delta now, contracts still open and taken off, the best price, the time-stop deadline,
and any order whose answer is awaited. It is a table of its own so neither the manager nor
reconciliation can overwrite the other's columns. The row is created from the signal (target 1,
candle size, ATR) the first time the manager sees the trade open, so trades opened before this
change are managed too.

Each manager order is **saved as pending before it is sent**, with a client order id (`tm1-<trade>`
for the partial exit, `tmx-<trade>` for a close, `-2`, `-3` on a retry). A lost answer is looked up
by that id; a filled close stays pending until reconciliation sees the position flat, so a close is
never sent twice. A refused close is retried at most 3 times, then left to the stop on Delta.

### 4. Reconciliation knows the plan
- The size check compares Delta's position with the **contracts still open**, not the filled size.
- The close adds up every exit fill (the partial exit and the final one) for the average exit price,
  fees and result, and takes the reason from the **last** exit: a close the manager sent keeps its
  reason; a stop-loss fill after the stop moved is `BREAK_EVEN` or `TRAILING_STOP`.

## Consequences
- Each trade gains a step-by-step story in its audit log: target 1 reached, contracts taken off,
  stop moved, closing order sent.
- Paper mode is not managed: paper results stay a measure of signal quality (ADR-0019).
- The 2-second loop reacts to target 1 within about 2 s; the stop itself is on Delta, so a fast move
  through the stop is never missed.
- Not confirmed on the testnet yet: `PUT /v2/orders` on a bracket stop leg, and that the bracket
  resizes after a reduce-only partial exit. `docs/setup/testnet-trading.md` step A (the bracket smoke test) checks both.
- The manager runs on one instance (no ShedLock): a ShedLock row every 2 s would cost far more than
  it saves before Phase 6 runs more than one instance.
- Option A of ADR-0025 (a points target per instrument for the partial exit) can replace "T1 = 1R"
  later in one place (`PlanSeed`) once the target-check results are in.

## Alternatives considered
- *Cancel the bracket and place new stop and take-profit orders* to move the stop: a window with no
  stop on the exchange, which ADR-0014 forbids. Editing the stop in place keeps it there.
- *Delta's own trailing stop (`bracket_trail_amount`)*: trails tick by tick by a fixed amount from the
  start, so it cannot wait for target 1, and the app could not show or explain each move.
- *React inside the price event*: the price thread would wait on HTTP calls and could drop prices;
  the 2 s loop is quick enough with the stop already on the exchange.
- *A separate AI call per open trade per candle to ask "still valid?"*: adds cost against the $5 cap
  for little gain over the opposite-signal rule.
- *Keep the manager's state in `trade`*: reconciliation writes every column of `trade`, so the two
  would overwrite each other.
