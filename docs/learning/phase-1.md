# Phase 1 learning guide: live prices

Phase 1 makes the platform "see" the market in real time: Delta pushes prices over a WebSocket,
the backend caches them in Redis and streams them to the browser. This note covers the backend;
the React side has its own note, [phase-1-frontend.md](phase-1-frontend.md).

## 1. What got built, in the order to read it

| Step | Where (under `backend/`) | What to look at |
|---|---|---|
| 1 | `modules/common/.../exchange/MarketDataStream.java` | The new **port** for pushed data, and its `MarketDataListener` callback |
| 2 | `modules/exchange-delta/.../DeltaWsCodec.java` | The wire protocol as pure functions: subscribe, heartbeat, decode into a **sealed interface** `DeltaWsMessage` |
| 3 | `.../ReconnectBackoff.java`, `.../DeltaWebSocketStream.java` | Connection lifecycle: heartbeat watchdog, reconnect with backoff, generation counter |
| 4 | `modules/marketdata/.../live/` | `LivePriceService` (cache + events + queries), `RedisLatestPriceStore`, `LivePriceFeed` (start/stop) |
| 5 | `modules/api/.../market/` | `MarketController` (REST) and `PriceStreamBroadcaster` (server-sent events) |
| 6 | `app/src/main/resources/application.yml` | `tradepilot.exchange.delta.websocket.*`, `tradepilot.marketdata.live.*`, `spring.data.redis.*` |

Decisions and their alternatives: [ADR-0007](../adr/0007-delta-websocket-live-prices.md) (WebSocket +
Redis) and [ADR-0008](../adr/0008-sse-price-stream-to-ui.md) (SSE to the browser).

## 2. How one price travels
```
Delta  --v2/ticker JSON-->  DeltaWebSocketStream.Handler.onText      (JDK WebSocket thread)
       DeltaWsCodec.decode -> TickerUpdate(Ticker)                   (wire -> domain)
       LivePriceService.onTicker                                     (MarketDataListener)
         ├─ RedisLatestPriceStore.save   SET tradepilot:ticker:BTCUSD <json> PX 600000
         └─ publishEvent(TickerUpdatedEvent)
              PriceStreamBroadcaster.onTicker -> sse-sender thread -> every browser
                event:ticker
                data:{"symbol":"BTCUSD","lastPrice":"67000.5",...,"stale":false}
```

## 3. Concepts and patterns used (and why)

**Push vs pull.** Phase 0 *pulls* candles (REST polling). Prices change many times a second, so
Phase 1 lets the exchange *push* them. Two ports reflect the two styles: `ExchangeGateway` (ask and
wait) and `MarketDataStream` (subscribe and get called back).

**Observer pattern.** `MarketDataListener` is an observer of the stream; `@EventListener` methods
are observers of Spring events. The publisher does not know who listens, so the signal tracker in
Phase 2 can listen to `TickerUpdatedEvent` without any change here.

**Sealed interfaces + pattern matching (Java 21).** `DeltaWsMessage` lists every message kind. The
`switch` in `DeltaWebSocketStream.handle` has no `default`: add a new kind and the compiler points
at every place that must handle it.

**Failure detection: heartbeats and watchdogs.** A dead connection does not always say so (think of
a laptop lid closing). Delta sends a heartbeat every 30 s; if nothing at all arrives for 35 s the
watchdog assumes the worst and reconnects. This is the general rule: *absence of data is a signal*.

**Exponential backoff with jitter.** Reconnecting instantly in a loop hammers a struggling server.
Waiting 1, 2, 4, ... 30 s gives it room; randomising half of the wait spreads clients out
(`ReconnectBackoff`).

**Generation counter (stale callback guard).** Each connection gets a number. When a late "closed"
event arrives from connection 3 while connection 4 is healthy, it is ignored. Without this you get
"reconnect storms".

**Back-pressure.** The JDK WebSocket delivers the next message only after `request(1)`. We call it
after handling each message, so a slow consumer slows the socket instead of filling memory.

**Cache with TTL, and staleness.** Redis holds only the latest value per symbol with a 10 minute
expiry, so after an outage the cache cannot serve hours-old prices. Separately, any price older
than 30 s is flagged `stale`; a trading decision must never use a stale price.

**SmartLifecycle.** `LivePriceFeed` connects only after every bean exists and disconnects cleanly
on shutdown. Opening network connections in constructors is a classic Spring anti-pattern.

**Server-sent events.** Plain HTTP response that never ends; each event is `event:` + `data:`
lines. The browser's `EventSource` parses them and reconnects automatically. A snapshot on connect
means a reconnecting browser is never blank.

**Decimals as strings in JSON.** JavaScript numbers are binary floats; `"67000.10"` keeps the exact
value and the trailing zero. The UI formats the text, and Phase 2 risk maths stays in Java
`BigDecimal`.

**Isolation of slow consumers.** The broadcaster hands writes to its own `sse-sender` thread. The
exchange thread returns immediately, whatever the browsers do.

## 4. Testing strategy

| Test | Kind | Teaches |
|---|---|---|
| `DeltaWsCodecTest` | Unit | Every message shape, string vs number prices, microsecond timestamps, garbage never throws |
| `ReconnectBackoffTest` | Unit | Doubling, cap, jitter bounds, with a controllable random source |
| `DeltaWebSocketStreamTest` | Unit with fakes | Subscribe on open, fragmented frames, reconnect after close or failed handshake, watchdog, stale events ignored, stop. A **seam** (`WebSocketConnector`) lets tests inject fake sockets |
| `LivePriceServiceTest` | Unit (Mockito, fixed clock) | Cache + publish, Redis down still publishes, staleness, REST seed never overwrites a newer tick |
| `RedisLatestPriceStoreIT` | Integration (Testcontainers Redis) | Exact decimals survive the round trip, TTL set, `MGET` ordering, corrupt entries skipped |
| `MarketControllerTest` | Web layer (standalone MockMvc) | JSON shape, 404 as problem details, case-insensitive symbols |
| `PriceStreamBroadcasterTest` | Unit | Snapshot then updates, dead clients removed, subscriber cap |
| `DeltaWebSocketSmokeTest` | End-to-end (opt-in, no key) | Real Delta socket delivers BTCUSD and XAUTUSD (gold) ticks |

## 5. Run and explore it

1. From the repo root: `docker compose up -d` (Postgres + Redis). One compose file for the whole
   repo; the backend in IntelliJ and the frontend in VS Code both use it.
2. Run `TradePilotApplication` with profile `local`. In the log you should see, within a few seconds:
   `Delta WebSocket connected`, `Delta subscription confirmed: [v2/ticker]`, `Live price feed CONNECTED`,
   then DEBUG `Tick BTCUSD last=... mark=...` lines.
3. Try the API:
   ```bash
   curl localhost:8080/api/v1/market/status
   curl localhost:8080/api/v1/market/tickers
   curl localhost:8080/api/v1/market/tickers/btcusd
   curl -N localhost:8080/api/v1/market/stream     # Ctrl+C to stop
   ```
4. Look inside Redis: `docker compose exec redis redis-cli` then `KEYS tradepilot:*`,
   `GET tradepilot:ticker:BTCUSD`, `TTL tradepilot:ticker:BTCUSD`.
5. Prove the real socket works (no key needed): from `backend/`,
   `./gradlew :modules:exchange-delta:testnetSmoke --tests '*WebSocketSmoke*' -i` and look for
   `Received N ticks from wss://...` followed by one line each for BTCUSD and XAUTUSD.

### Exercises to cement it
1. Turn Wi-Fi off for a minute, then on. Watch `disconnected ... reconnect attempt N in X ms` and
   `reconnected after N attempt(s)`. Notice the growing delays.
2. `docker compose stop redis` while running: ticks still stream to `curl -N` (WARN `Could not cache
   price`), but `/tickers` fails. Start Redis again and it recovers. Why is that the right trade-off?
3. Add `PAXGUSD` (the other gold perpetual) to `tradepilot.marketdata.live.symbols` and restart. Compare it with `XAUTUSD`: why are two gold tokens not exactly the same price?
4. Set a breakpoint in `DeltaWebSocketStream.onDisconnected` and close the connection by stopping
   your network: step through the generation check and the backoff.
5. Write a test in `DeltaWsCodecTest` for a ticker with `"close": null`. What should happen?

## 6. What comes next (Phase 2)
Indicators on closed candles, the first Claude analysis call per candle close, level calculation,
and a signal tracker that listens to `TickerUpdatedEvent`.
