# 0089 · Read-only context for waiting trades and market radar

Proposed for review · 17 December 2026

## Decision

Keep ADR-0039 and ADR-0061 in charge of trigger handling and ADR-0086 in charge of radar scope. Add display fields to existing responses. Do not persist an independent plan or introduce a second watcher.

The arming price determines which way price must cross, including a rise to a short entry. At equality the watcher uses ≥. Show the approximate chase boundary at one third of the move to TP1. Only the watcher can decide whether a tick was actionable. The UI cannot reconstruct intervening ticks.

At the proposed trigger, net TP1 points equal directional target distance less configured round-trip points. Estimated R divides that by directional stop distance plus the same cost. The floor is the configured AI cost multiple in points. It is independent of the SCALP target. Unknown costs or invalid geometry suppress the ratio. This is a single-target estimate using current configuration, without fill modelling, funding, depth, trailing or partial exits.

Use the existing M5 response for a rolling comparison. At 10:07 UTC compare 10:00–10:05 against 09:00–10:00. Require 13 unique aligned consecutive bars. Exclude the forming candle. A wick beyond an edge that closes back at or inside it is a rejection. Both edges breached takes precedence because OHLC cannot establish the path. Divide the test bar span by the mean of the twelve earlier spans. Suppress undefined ratios. A gap outside the window can still affect the rest of the radar.

Serialize cache refresh per map key. Honor the configured TTL and invalidate at a new minute or on clock reversal. This can add a read at minute boundaries. A slow feed can delay concurrent requests. No distributed lock or additional feed is introduced.

## Consequences

The watchlist uses mark then last, honors backend staleness, and additionally suppresses distance on quotes older than 15 seconds, missing live delay or a disconnected stream. Allow one second for the UI clock tick. Hide plans on refresh failure or after two missed 30-second polling intervals. Browser scheduling and clock skew affect display. These are presentation limits only. Clients tolerate missing additions. No schema migration or live behavior change.
