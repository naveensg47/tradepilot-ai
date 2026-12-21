# ADR-0113: Testnet trades judged on the real market, and costs counted in the size

**Status:** Accepted (2026-12-21; Naveen picked "Build all three fixes" after the analysis of the
day's 9 trades)

## Context
On 2026-12-21 the autopilot took 9 testnet trades (ids 45-53): 3 won, 6 lost, net -$12.35 on a
$186 balance, $7.05 of it fees. Reading them against the real-market candles showed three causes
that were about the app, not about the AI's market read:

1. **Testnet prices decided the exits.** ADR-0034 moved a plan to the testnet's price once, at entry,
   and from then on the testnet's own price (stops on Delta, the trade manager, ready-trade
   triggers) decided everything. The gap between the testnet and the real market drifts: trade 47
   was moved by -37.9 at entry and the gap was +2.6 fifteen minutes later. Trades 47 (BTC short) and
   50 (gold long) were stopped out by prices the real market never reached, and the real market then
   went on past their first target. Trade 50's entry was also fired by a testnet dip the real market
   did not make.
2. **Costs came on top of the planned risk.** The size was worked out from the stop distance alone.
   Fees (with 18% GST) and stop slippage were paid on top, so the six losers lost 1.06 to 1.78 times
   the planned 1.5%. Fees were about 30% of the planned risk. On Bitcoin the round-trip fees (about
   0.12%) are also larger than the 0.1% break-even buffer, so a "break-even" exit still lost money.
3. **A partial exit raced the take-profit.** Trade 49 was a re-entry whose target 1 was also its
   final target. When price got there the take-profit filled and the partial exit sent at the same
   moment was refused (`no_position_for_reduce_only`).

## Decision
1. **A second price socket to the real market while on the testnet.** `RealMarketPriceStream`
   (common) is implemented by `DeltaRealMarketStream`: the existing `DeltaWebSocketStream` pinned to
   Delta India's public real-market socket (no key, no orders). `RealMarketPrices` (marketdata) keeps
   the newest real price per instrument and publishes `RealMarketPriceEvent`. On the real account
   the main feed already is the real market, so its ticks are passed on and no second socket is
   opened; an account switch opens or closes it. If the real socket is silent for more than
   `stale-after` (5 s), the testnet's ticks stand in (`realMarket=false`) and a warning is logged,
   so triggers and stops never stop working.
2. **Ready-trade triggers fire on the real market's price** (`ReadyTradeWatcher` listens to
   `RealMarketPriceEvent` instead of `TickerUpdatedEvent`).
3. **Each testnet trade stores its shift** (`trade.price_shift`, Flyway V65): testnet price minus
   real-market price when the order is sent, measured against the real market's live price (the
   candle close only when no live price is fresh). Real-market level + shift = the level on the
   testnet. `RealMarketFrame` (execution) holds this translation.
4. **The trade manager judges a testnet trade on the real market.** Its price is the real market's
   live price plus the trade's shift. When that price reaches the stop (or the moved stop) or the
   final target, the manager closes at market and records the matching reason (stop loss, break even,
   trailing stop, take profit). Trailing and swing stops, computed from real-market candles, are
   moved by the shift before use.
5. **Delta's own stop and take-profit become a backstop** `backstop-pct` (0.15%) further out, at
   entry and on every stop move. They only act when the app is down or the testnet runs far off.
   The 0.15% covers the drift seen on 2026-12-21 (up to about 0.12%).
6. **Costs are part of the size.** `TradingCosts` (`tradepilot.trading.costs`) gives per-instrument
   taker fee and usual stop slippage plus the fee tax. `PositionSizer` now divides the risk budget by
   (stop distance + round-trip fees with tax + stop slippage), so a stopped-out trade loses about the
   planned risk. The SENT event says how many points of costs were counted.
7. **The break-even stop pays the fees.** Its buffer is the larger of `break-even-buffer-pct` and the
   round-trip fees with tax.
8. **No partial exit when target 1 is the final target.** The manager notes it and lets the
   take-profit (or the real-market final target) close the whole trade.

On the real account nothing in 3-5 applies: there is no shift, the exchange's price is the real
market, and Delta's stop and take-profit decide as before. Both switches are settings
(`TRADEPILOT_REAL_MARKET_PRICES`, `TRADEPILOT_REAL_MARKET_EXITS`); off restores the old behaviour.

## Alternatives considered
- **Re-align the testnet orders continuously** (edit the stop and take-profit on Delta as the gap
  moves). Rejected: many order edits a minute, each one a chance of a refusal or a race with a fill,
  and the testnet price could still jump past a stop between two edits.
- **Poll real-market prices over REST** (like the buyers vs sellers meter, every 3 s). Rejected for
  stops and triggers: seconds of delay are not acceptable (Naveen, 2026-12-07); the socket is
  push-based and reuses the existing, tested stream code.
- **Skip a trade when the testnet gap is large.** Kept only as it was (over 0.5% the trade is
  skipped); a smaller gap still drifts after entry, which is what caused the losses.
- **Widen stops by the costs instead of shrinking the size.** Rejected: it changes the AI's plan and
  its reward-to-risk; the plan stays as the AI wrote it and only the size changes.
- **Reuse `tradepilot.signal.ai-led.cost-points`** for sizing. Rejected: those are deliberately
  generous (gold 3 points) for the target floor; sizing needs the real fee rates (gold about 1.2
  points with slippage), or gold trades would be cut far more than needed.

## Consequences
- Testnet results now show how a trade would have gone on the real market, which is what the paper
  stage is meant to prove before real money (ADR-0034, ADR-0055).
- If the app is down while a testnet trade is open, the backstop stop loses up to 0.15% of the price
  more than planned. Acceptable on the testnet; on the real account the exchange stop is unchanged.
- Sizes are smaller, most on Bitcoin, where costs were about half the planned risk with ~100-point
  stops. Losses should stay near the planned risk.
- One more WebSocket connection while on the testnet. Its health is logged
  ("Real-market price socket CONNECTED", "using the testnet price until it returns").
- Not modelled in backtests: they already use real-market candles and full costs (ADR-0067).
