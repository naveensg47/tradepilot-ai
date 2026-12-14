# ADR-0062: Shared risk cap when BTC and gold are the same bet

**Status:** Accepted (2026-12-14; second of the "end of development" ideas, picked by Naveen)

## Context
The discipline layer allows up to two open trades, one per market. Bitcoin and gold often move on
the same driver: a dollar move or a risk-off headline can push both the same way within the hour.
A buy on each is then one bet at double size, and a single news spike can take both stops. Naveen
asked for BTC and gold to count as one bet when that happens, with a shared risk cap.

## Decision
1. **Measure the link, don't assume it.** `CandleComovement` computes the Pearson correlation of
   the two markets' hourly log returns over the last 72 hours from the stored 1h candles, on the
   hours both have (at least 12), reused for 15 minutes.
2. **Same bet** (`SharedRiskRule`, pure): an open trade on another market counts when the
   correlation is at least 0.5 either way and the trades point the same way through it: the same
   side when the markets move together, opposite sides when they move against each other. A hedge
   (opposite sides on markets that move together) or an unrelated market is not touched.
3. **Shared cap.** Trades on one bet may risk together at most 1.5 times the account's per-trade
   risk. The pre-trade gate sizes the new trade down to what is left (`allowedRiskPct`), so it still
   trades, smaller. Only when nothing is left is it vetoed (`SHARED_RISK`).
4. **Data.** `TradeLedger.openTrades` (side and risk of open trades; paper from the allowed check,
   exchange from `trade.risk_pct`). No migration. Settings `tradepilot.discipline.shared-risk.*`.

## Alternatives considered
- **Fixed rule "BTC and gold are always linked":** wrong on days they decouple, and it would
  shrink trades for nothing. Measuring costs a few milliseconds of SQL.
- **Block the second trade outright:** too strict (Naveen: rules must not block trades); sizing
  down keeps the opportunity with less risk.
- **A cap on total open risk regardless of link:** already covered by max open positions and the
  daily loss limit; the problem is specifically correlated risk.
- **Daily candles or longer lookback:** slower to notice a new regime; 72 hourly returns react
  within a day and are still enough samples.

## Consequences
- With 1% per trade, a second same-way trade on linked markets risks at most 0.5%.
- The log shows "Hourly correlation XAUTUSD / BTCUSD over 72 h: 0.63" and "Shared risk cap …";
  the stored pre-trade check carries the lowered risk; a full cap shows as "Same bet" in Why no
  trades.
- The backtest runs one instrument at a time and does not model the cap.
