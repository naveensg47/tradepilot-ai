# ADR-0007: Live prices from Delta's WebSocket, cached in Redis

**Status:** Accepted (Phase 1); channels extended by [ADR-0020](0020-real-time-prices-fast-channels.md)

## Context
Signal tracking (Phase 2+) and the UI need the current price of each followed instrument within a
second or two. Polling REST for that would burn Delta's rate limit (weight 3 per ticker call) and
still lag. Delta pushes tickers over a WebSocket (`v2/ticker` channel). A WebSocket can die silently:
a half-open TCP connection never reports an error, it just stops delivering.

## Decision
- **New port** `MarketDataStream` in `common` (start / stop / state + a `MarketDataListener`
  callback), the push counterpart of `ExchangeGateway`. `exchange-delta` implements it with
  `DeltaWebSocketStream`; a Zerodha adapter can implement it later.
- **JDK `java.net.http.WebSocket`** as the client. It ships with Java 21, so no new dependency,
  and its `request(n)` model gives back-pressure for free.
- **Resilience inside the adapter:** enable Delta's server heartbeat on connect; a watchdog replaces
  any connection silent for 35 s; reconnect with exponential backoff (1 s doubling to 30 s) with
  "equal jitter"; a generation counter discards events from replaced connections.
- **Redis as the latest-price store** (`tradepilot:ticker:<SYMBOL>`, JSON, 10 min TTL), behind a
  `LatestPriceStore` interface in `marketdata`. Every tick is also republished as an in-process
  `TickerUpdatedEvent`, so consumers depend on `marketdata`, never on the adapter.
- **REST seeding** at startup (skipped for symbols the stream already delivered) so readers have a
  price before the first tick. Prices older than 30 s are flagged `stale` to every reader.

## Alternatives
- *Spring `WebSocketClient` / OkHttp / Tyrus*: more features, but extra dependencies for a
  single read-only subscription.
- *REST polling every second*: simple, but 2 symbols x 3 weight x 300 s = 1,800 weight per window
  just for prices, and still up to a second late.
- *Caffeine (in-memory) instead of Redis*: faster, but each instance would have its own view and the
  TDD reserves Redis for shared state that later split-out services must read.
- *Redis Pub/Sub for fan-out now*: only useful with several app instances. v1 runs one instance
  (TDD ADR-3), so in-process events are enough; Pub/Sub can be added behind the same event.

## Consequences
- One WebSocket per app instance. Running two instances would open two sockets; acceptable at v1
  scale, revisit together with Pub/Sub.
- Ticks are not persisted: a missed tick is harmless because only the latest value matters, and
  candles keep their own REST-based gap filling (ADR-0004).
- Delta's WebSocket host and message shapes could not be checked from the build environment;
  `DeltaWebSocketSmokeTest` (run locally) is the proof.
