# ADR-0008: Server-sent events (SSE) to push prices to the web UI

**Status:** Accepted (Phase 1)

## Context
The browser must show prices as they change. Data flows one way (server to browser). The backend
is Spring MVC on virtual threads (ADR-0002), not WebFlux.

## Decision
`GET /api/v1/market/stream` returns `text/event-stream` through Spring MVC's `SseEmitter`.
`PriceStreamBroadcaster` listens to `TickerUpdatedEvent` / `PriceFeedStatusChangedEvent` and writes
named events (`ticker`, `status`) as JSON. A new subscriber first gets the current status and every
cached price (snapshot), then live updates. Writes go through one sender thread, so a slow browser
never blocks the exchange feed. A keep-alive comment every 15 s keeps proxies from closing idle
streams; streams close after 30 min and the browser's `EventSource` reconnects by itself.
At most 100 streams are open at once until authentication exists.

REST endpoints (`/tickers`, `/tickers/{symbol}`, `/status`) serve the same data for one-off reads.

## Alternatives
- *WebSocket + STOMP to the browser*: two-way, but we have nothing to send upstream; needs a
  message broker config and a client library, and reconnect logic in the UI.
- *Browser polling REST every second*: simplest, but N clients x 1 req/s and laggy.
- *WebFlux `Flux<ServerSentEvent>`*: elegant, but mixing reactive and MVC stacks in one app adds
  complexity for no gain at this scale.

## Consequences
- Works through the Vite dev proxy and any HTTP proxy without special configuration.
- `EventSource` cannot send an `Authorization` header; when JWT arrives the stream will use a cookie
  or a short-lived query token.
- One sender thread is plenty for tens of clients; a per-client queue would be the next step.
