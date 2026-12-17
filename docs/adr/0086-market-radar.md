# ADR-0086: Multi-timeframe market radar (1m, 3m, 5m)

**Status:** Accepted (2026-12-17; roadmap item R15, scoped from the requirement document's short
description because the Phase 6 file it cites is not available)

## Context
R15 asks for "complete 1m bars, UTC-aligned 3m aggregation, deduplicate setups, explicit missing
context", accepted when it covers both instruments and both sides, never looks ahead, and flags
missing constituents. The autopilot reads 5m, 15m, 1h and 4h; nothing reads below 5m, and no
3m candle exists anywhere (Delta does not need to serve one, and the app stores none).

## Decision
1. **A read-only radar, not a new trading input.** `signal.radar.MarketRadar` reads each configured
   instrument (gold and Bitcoin by default) and lists what the price action reader (ADR-0035) sees.
   It never calls the AI, never places, arms or changes an order, and nothing in the trading path
   reads it. Feeding it to the AI or the trade map would be a separate decision with its own proof.
2. **Candles from the analysis feed, loaded on demand.** 1m and 5m candles come from `CandleFeed`
   (real market by default, ADR-0034) for the last 4 hours (1m) and 10 hours (5m). 1m is not
   added to ingestion: storing 90 days of 1m candles is a large cost for an information panel.
   A reading is cached for 30 seconds so a polling page does not hit the feed each time.
3. **Only closed candles.** A candle is used only if it closed at or before the reading time. The
   forming 1m and 5m candle is dropped, and anything a feed returns after the reading time is
   ignored, so no size reads the future.
4. **3m bars are built, never guessed.** `ThreeMinuteBars` puts 1m candles into buckets that open
   at multiples of 180 seconds since the Unix epoch (UTC), the same alignment as every other size
   (`Timeframe.floor`). A bar is made only when its bucket has ended and all three 1m candles are
   there; a bucket with a missing minute is skipped and listed with the missing minutes, never
   filled in from the other two. `Timeframe.M3` is added for these bars; it is not ingested.
5. **Each setup once.** The same direction and setup kind on several sizes is one entry naming
   every size that shows it; its stop, target and reason come from the largest size (the steadier
   view). A long and a short at once marks the reading "mixed".
6. **Missing context is spelled out per size.** A feed error, missing 1m or 5m candles, 3m buckets
   skipped for a missing minute, and too few bars to read (fewer than 40) are each written on the
   size they affect, and the reading says whether it is complete.
7. **Public like other market data.** `GET /api/v1/market/radar` sits under `/api/v1/market/**`,
   which holds no account data. Prices are decimal strings.
8. Settings `tradepilot.radar.*`: `enabled` (`TRADEPILOT_RADAR_ENABLED`, default on), `symbols`,
   `history` 4h, `five-minute-history` 10h, `cache-for` 30s.

## Consequences
- The trader can see fast-chart setups on both instruments without any change to how the
  autopilot trades. The panel itself is a frontend follow-up (U03, Markets page).
- Gaps in the real-market feed become visible instead of silently shortening the chart.
- Reading 1m on demand costs two feed requests per instrument every 30 seconds while a page polls.

## Alternatives considered
- **Ingest and store 1m candles.** Rejected for now: a 90-day 1m backfill per instrument for an
  information panel; revisit if the AI ever reads 1m.
- **Fill a 3m bar from two of three minutes.** Rejected: the bar's high, low or close could be
  wrong with nothing to say so, which is exactly what "flag missing constituents" forbids.
- **Ask Delta for 3m candles.** Rejected: the bar would depend on the exchange's bucketing, and the
  missing-minute rule could not be checked.
