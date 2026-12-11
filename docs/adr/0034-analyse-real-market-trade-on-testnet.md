# ADR-0034: Analyse real-market candles, trade on the testnet with price alignment

**Status:** Accepted (2026-12-11; changes the candle source of ADR-0016 and ADR-0029, keeps ADR-0030's
real-market history host)

## Context
On 2026-12-11 gold moved about 100 points down and 100 points up and Naveen caught 70 and 100 point
trades by hand, while the autopilot took none. The autopilot read its candles from the exchange it
trades on, the Delta **testnet**. Testnet gold (XAUTUSD) barely trades: candles are flat, gappy,
their volume is near zero and they do not follow real gold. Every rule after that (breakout volume,
swing points, the regime label, the AI judge) was looking at the wrong chart.

The strategy lab (ADR-0030) already reads Delta India's public real-market candles
(`api.india.delta.exchange`, no key). Orders must stay on the testnet until the strategy is proven.

## Decision
1. **Candles for analysis and charts come from the real market** by default.
   `CandleFeed` picks the source from `tradepilot.marketdata.analysis-candles.source`
   (`REAL_MARKET` default, `EXCHANGE` to go back). `CandleIngestor` and `CandleQueryService` use it.
2. **No mixed history.** Table `candle_feed` (Flyway V21) records which source filled each
   symbol and candle size. When the configured source differs, `CandleCloseWatcher` reloads the
   whole stored history once (upsert overwrites old rows) and records the new source.
3. **Orders still go to the trading exchange.** On the testnet, `BracketOrderPlacer` moves the plan
   to the testnet's live price: entry, stop and targets shift by the same amount, rounded to the
   tick, so the points at risk and the points to target stay what the analysis chose. The trade
   manager's first target moves with the planned entry (`PlanSeed.target1For`). The trade log gets
   a `PRICE_ALIGNED` event in plain words.
4. **Safety gap.** If the testnet price is more than `max-price-gap-pct` (default 0.5%) from the real
   market, the testnet is not following the market and the trade is skipped with a plain reason.
   On a real exchange the plan is never moved.

## Alternatives considered
- **Keep testnet candles and loosen the rules.** More trades, but on a chart that does not exist in
  the real market; results would teach nothing.
- **Trade on the real exchange now.** Ends the mismatch but risks real money before the rules are
  proven. Rejected until replays and testnet results are good.
- **Mix sources per candle (real for history, testnet for the latest).** Indicators would jump at
  the join. Rejected; one source per series, reloaded on change.

## Consequences
- The autopilot now sees the same chart as a trader. Today's moves become visible to the rules.
- The live price stream is still the testnet's, so the last bar on a chart can sit a few points
  away from the real candles (the basis). A later change can stream real-market prices too.
- Paper mode compares real-market levels with testnet prices; small gaps are expected.
- Needs `api.india.delta.exchange` reachable from wherever the backend runs (it is from Naveen's
  machine; the cloud container needs it added to Allowed domains).
