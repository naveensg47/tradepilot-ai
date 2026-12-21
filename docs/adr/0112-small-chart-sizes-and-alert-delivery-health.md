# 0112 · 1m and 3m charts, named candle source, and alert delivery health

Accepted (2026-12-21). No migration. R18 screens U03 and U15.

## Context

The requirements spec (section 5) asks the instrument chart for 1m, 3m and 5m candles next to the
15m, 1h and 4h context, with incomplete bars marked, an explicit price source and no future bars
(U03). It also asks the app to show Telegram delivery health, with a failed chart fallback made
explicit (U15). The chart offered 5m and up only, did not say where its candles came from, and the
app kept no record of how delivery went once an alert's receipt was cleared (ADR-0084).

## Decision

- **1m and 3m from the same feed as every other unstored size.** `GET /api/v1/market/candles`
  now accepts `1m` and `3m`. They come from the analysis candle feed (ADR-0034) through the same
  30-second cache, so many open charts still cost one call. Delta builds 3m itself (its history
  endpoint takes `resolution=3m`), so the chart does not rebuild it from minutes. The radar keeps
  building its own 3m bars (ADR-0086) because it must list missing minutes; the chart only draws.
- **No future bars.** Candles from the feed that open after now are dropped before caching.
- **The source is named.** `GET /api/v1/market/candle-source` returns the configured source
  (`REAL_MARKET` or `EXCHANGE`) and a plain label. Live quotes always come from the chosen trading
  account's socket (ADR-0109), so the chart names both.
- **Delivery health in memory.** `DeliveryHealth` counts alerts sent, failed tries (as a kind,
  `UNREACHABLE` or `REFUSED`, never Telegram's text), and charts replaced by text, with the last
  time of each, since server start. `GET /api/v1/alerts/delivery` returns it to the alert account
  only (403 for others, like the switches in ADR-0084). No message text, chat id or token.

## Alternatives

- *Build 3m from 1m for the chart, like the radar.* Rejected: twice the bars to fetch for a drawing,
  and Delta already serves 3m. Kept for the radar, where a missing minute must be reported.
- *Store delivery history in a table.* Rejected for now: the question the screen answers is "are my
  alerts arriving right now", which the current run answers; a table adds a migration and
  retention for little gain. The receipts table (V44) still guards retries across restarts.
- *Show delivery health to every account.* Rejected: it describes one trader's phone.

## Consequences

- A restart resets the delivery counters; the screen says "since" the start time.
- A Telegram link back to a trade page is not added: the server has no public app address to link
  to. Charts in alerts (ADR-0065) are unchanged.
