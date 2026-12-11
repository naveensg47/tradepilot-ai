# Learning note: analyse one market, trade on another

## The problem in one line
The autopilot traded on the Delta testnet and also *looked* at the testnet's chart. Testnet gold
hardly trades, so the chart was flat while real gold moved 100 points. Good rules on bad data still
give no trades.

## Concepts
- **Data source vs execution venue.** Where you read prices and where you place orders are two
  separate choices. Funds and prop desks often analyse a deep "reference" market and execute
  elsewhere.
- **Basis.** The price gap between two markets for the same thing (real gold perp vs testnet gold
  perp). We keep *distances* (points to stop, points to target), not absolute prices.
- **Port and adapter.** `HistoricalCandleSource` (real market) and `ExchangeGateway` (trading
  exchange) are two ports. `CandleFeed` is a small strategy object choosing one by config, so the
  ingestor does not know or care which.
- **Data lineage.** `candle_feed` stores where a series came from. Mixing sources silently would
  make indicators like EMA 50 jump at the join; recording lineage lets the app reload safely.

## How it flows
1. `CandleCloseWatcher` -> `CandleIngestor` -> `CandleFeed` -> real-market REST -> `candle` table.
2. `DecisionPipeline` reads those candles and makes a plan (entry, stop, target).
3. `BracketOrderPlacer.align` reads the testnet's live price, shifts the plan by the gap, rounds to
   the tick, and sends it. Too big a gap = skip.

## Explore it yourself
- Switch back with `TRADEPILOT_ANALYSIS_CANDLES=EXCHANGE` and watch the log "reloading history".
- `select * from candle_feed;` shows the source of each series.
- In a trade's timeline look for "Plan moved by ... to the Delta testnet price".
- Tests: `CandleFeedTest`, `CandleCloseWatcherTest.reloadsTheWholeHistoryOnceWhenTheSourceChanged`,
  `BracketOrderPlacerTest.movesARealMarketPlanToTheTestnetPriceKeepingItsDistances`.
