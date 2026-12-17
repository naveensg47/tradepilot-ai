# ADR-0024: Phase 2c autopilot execution: bracket orders on the testnet, reconciliation, two ledgers

**Status:** Accepted (2026-12-09; builds the first part of Phase 2c from ADR-0014 and ADR-0016)

## Context
Phase 2b put every signal through the discipline layer and counted allowed checks as paper trades.
Phase 2c makes the autopilot trade for real on the Delta **testnet**. Four rules were already fixed:

1. **Orders reach Delta at once** (Naveen, 2026-12-07; ADR-0016): no queue, no scheduled sender.
2. **Every trade is protected on the exchange** (ADR-0014): the stop-loss is on Delta from the first
   moment, so a crash of the app still leaves a stop.
3. **Discipline has the final say** (ADR-0023): only an allowed check may become an order.
4. **Live money waits for the go-live gate** (Phase 5); Phase 2 trades with the owner's testnet key.

The trade manager (break-even, trailing stop, time stop, early exit by the AI) is the second part
of Phase 2c and is not in this decision; until then a trade ends at its stop-loss or take-profit,
or by the kill switch.

## Decision

### 1. One bracket order per allowed check, sent in the same flow
`PreTradeCheckRunner` (already listening to `SignalCreatedEvent`) calls `BracketOrderPlacer` when the
check is allowed and the account is in **exchange mode**. The order is a **limit entry at the plan's
entry price with `bracket_stop_loss_price` and `bracket_take_profit_price` attached** (Delta places
the two legs as soon as the entry fills). Take-profit is the plan's 3R target, the same target the
paper tracker uses, so paper and real results stay comparable.

### 2. Save first, then send, with an idempotent client order id
The `trade` row is written (`PLACING`) **before** the order is sent. Its client order id is
`tp-<pre_trade_check id>`: unique per check, the same on every retry, under Delta's 32 characters.
A unique constraint on `pre_trade_check_id` means a second listener or a retry can never send the
trade twice. Outcomes:

| Answer | Trade status |
| --- | --- |
| accepted, resting | `WAITING_FOR_ENTRY` |
| accepted, already filled | `OPEN` |
| refused by Delta (`ExchangeRejectedException`) | `REJECTED`, reason shown, **not retried** |
| no answer (timeout, I/O) | `UNCONFIRMED`; reconciliation looks it up by client order id |

### 3. Last checks just before sending
The gate already allowed the trade; these catch what can change in the seconds between: an exchange
key must be set; the exchange must be a testnet unless `tradepilot.trading.live-enabled` (false, and
stays false until Phase 5); the newest live price (from `TickerUpdatedEvent`, ADR-0021) must not have
passed the stop or the target already.

### 4. Size from the real wallet
`contracts = floor(wallet balance × allowed risk % ÷ (|entry − stop| × contract value))`, capped by
the account's leverage limit (the same `PositionSizer` as 2a). The order leverage on Delta is set to
the account's cap before each order. A trade too small for one contract is rejected, never rounded up.

### 5. Trading mode per account; paper stays the default
`trading_account.mode` is `PAPER` (default) or `EXCHANGE`, switched on the Autopilot page and in
force at once both ways. Exchange mode needs a key, a testnet, and no other account using it (a
partial unique index: Phase 2 has one key). Each pre-trade check records the mode it was made in.

### 6. Two ledgers, added up
`PaperTradeLedger` now counts only paper-mode checks; `ExchangeTradeLedger` counts real trades
(entered = sent, whether filled or not; closed = with profit after fees). `AutopilotTradeLedger`
(`@Primary`, Composite pattern) adds them, so **switching mode never resets** today's trade count,
loss or losing streak. Equity in exchange mode is the wallet balance minus profit closed since the
reset (cached 30 s; last known balance if Delta is unreachable).

### 7. Reconciliation: the exchange is the source of truth
`TradeReconciler` runs 10 s after start and then every 20 s: resolves `UNCONFIRMED` orders (given up
as `REJECTED` after 2 min if Delta never saw them), opens trades whose entry filled, cancels entries
still unfilled one candle after the signal candle closed (`EXPIRED`, as the paper tracker does), and
closes trades whose position went flat, reading the exit fills, fees and reason (stop-loss,
take-profit, kill switch, other) from the order history. Only one trade per instrument can be open
(a discipline rule), so every exit fill on that instrument belongs to it.

### 8. A mismatch pauses new trades
Reconciliation reports through a new `ExchangeSyncStatus` port in `risk`; the engine shows it as
`PAUSED` with a plain reason. Mismatches: a position the app did not open, a size that differs from
the trade, an open trade with **no stop-loss order on Delta**, or three failed reads in a row.
Open trades keep their exchange stops; only new entries wait. It clears by itself once Delta and
the app agree again (for example after the kill switch).

## Consequences
- A crash between "saved" and "sent" leaves a `PLACING` row that reconciliation resolves, never a
  duplicate order.
- Fills are seen within about 20 s (polling). Fine for 1-hour candles; the trade manager can move
  to Delta's private WebSocket channels if it needs faster reactions.
- Some Delta field names are taken from Delta's client libraries, not confirmed on the testnet yet
  (wallet `asset_symbol`, `stop_order_type`, `average_fill_price`, `paid_commission`, order history
  query). `./gradlew :modules:exchange-delta:bracketSmoke` prints them all on a real testnet trade.
- A partly filled entry that expires keeps the filled contracts as the trade. If Delta's bracket
  legs then cover a different size, reconciliation reports the size mismatch and pauses.

## Alternatives considered
- *Separate stop and take-profit orders after the fill* instead of a bracket: a window with no stop
  on the exchange, exactly what ADR-0014 forbids.
- *Market entry*: certain fill but paying the spread and slippage on every trade, and the entry no
  longer matches the plan the AI judged. A limit at the plan's price can be missed; that is the
  same rule the paper tracker applies, and it expires after one candle.
- *Keep one ledger and switch its source by mode*: switching from paper to exchange would reset the
  day's counters, a loophole around the daily loss limit.
- *Delta's private WebSocket for fills* now: faster, but another connection to keep healthy; the
  20 s pass is enough for hourly trades and also catches anything a socket would miss.
- *Pausing only on "unknown position"*: an open trade without its stop is the more dangerous case
  and must pause too.

## Amendment 1 (2026-12-16): a partly filled entry that still rests is on record and must have its stop (R05)

**Problem.** While an entry limit order rested on the book, reconciliation only checked whether
it was still there. If part of it filled, the trade stayed "waiting for entry" with 0 filled
contracts until the rest filled or the order expired, so the trades page, the ledger and the
panic report did not show contracts that were already held, and nothing checked that those
contracts had a stop on Delta (the stop check covered open trades only).

**Decision.** `TradeReconciler` records each new partial fill of a resting entry once
(`ManagedTrade.partlyFilled`: filled contracts, average price so far, a plain note, and a FILLED
event "Entry partly filled: 20 of 50 contracts…"). The trade keeps waiting for the rest; when the
entry expires, the rest is cancelled and the trade opens with what filled, as before. The
mismatch check now also requires a stop-loss on Delta for a waiting trade that already holds
contracts (when `requireExchangeStop` is on), so new trades pause until it is there. No
migration; no change to when or how orders are sent.

Evidence: `TradeReconcilerTest.aPartlyFilledRestingEntryRecordsItsExposureOnce` and
`aPartlyFilledEntryThatExpiresOpensWithWhatFilled`.

## Amendment 2 (2026-12-16): closing a trade counts each fill and fee once, and says when the result is provisional (R06)

**Problem.** The close read one page of Delta's order history. An order repeated across
overlapping pages counted its fill and fee twice; an exit order that also closed contracts beyond
the trade paid its whole fee to this trade; and when the page held only some of the exits, the
result looked final although part of the exit was guessed.

**Decision.** `TradeReconciler.close` keeps each order once (by Delta order id), charges an exit
order's fee only for the contracts it closed for this trade, and, when fewer contracts exited in
the history than the trade held, writes "Result provisional: Delta's order history showed X of Y
contracts exiting." on the trade and logs a warning. No migration: the trade's note carries the
provisional mark. Evidence: `TradeReconcilerTest` (`anExitSeenTwiceCountsOnce`,
`missingExitsMakeTheResultProvisional`, `anOversizedExitPaysOnlyItsShareOfTheFee`).
