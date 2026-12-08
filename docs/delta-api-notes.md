# Delta Exchange India API notes (verified in Phase 0)

Sources: docs.delta.exchange (API v2, Swagger) and Delta India help-centre articles, read 2 Dec 2026.

## Verified
| Topic | Value |
|---|---|
| Testnet REST | `https://cdn-ind.testnet.deltaex.org` (separate account and keys) |
| Production REST | `https://api.india.delta.exchange` (not `api.delta.exchange`, which is Delta Global) |
| Signature | hex HMAC-SHA256(secret, `method + timestamp + path + queryString + body`) |
| Signature details | `timestamp` in Unix **seconds**; `path` includes `/v2`; `queryString` includes leading `?` or is empty; body is the exact JSON sent |
| Headers | `api-key`, `timestamp`, `signature`, and `User-Agent` (missing UA -> CDN 403) |
| Validity | Signature must be under 5 seconds old -> keep the server clock in sync (NTP) |
| Rate limit | 20,000 weight per fixed 5-minute window. Weights: products/tickers/candles/balances 3; place/edit/cancel order 5; order history/fills 10; batch 25. 500 ops/s per product |
| 429 | Header `X-RATE-LIMIT-RESET` = milliseconds until the window resets |
| Candles | `GET /v2/history/candles?resolution=1h&symbol=BTCUSD&start=<sec>&end=<sec>`, max 2000 per response |
| Place order | `POST /v2/orders`: `product_id`/`product_symbol`, `size` (int contracts), `side` buy/sell, `order_type` limit_order/market_order, `limit_price` (string), `client_order_id` (max 32 chars, unique among open orders), `bracket_stop_loss_price`, `bracket_take_profit_price`, `bracket_stop_trigger_method` |
| Cancel order | `DELETE /v2/orders` with body `{id, product_id}` (cancels are not rate limited) |
| Errors | `{"success":false,"error":{"code":"insufficient_margin"}}` or gateway form `{"error":"SignatureExpired","message":"..."}` |
| Timestamps | Order timestamps are microsecond strings; the mapper accepts s/ms/µs/ISO |

## WebSocket (Phase 1)
| Topic | Value |
|---|---|
| Testnet | `wss://socket-ind.testnet.deltaex.org` (some clients use `wss://socket-ind-pub.testnet.deltaex.org` for public data) |
| Production | `wss://socket.india.delta.exchange` (public-only variant: `wss://public-socket.india.delta.exchange`) |
| Subscribe | `{"type":"subscribe","payload":{"channels":[{"name":"v2/ticker","symbols":["BTCUSD"]}]}}`, answered by `{"type":"subscriptions",...}` |
| Ticker | `{"type":"v2/ticker","symbol":"BTCUSD","close":..,"mark_price":"..","quotes":{"best_bid":"..","best_ask":".."},"volume":..,"timestamp":<microseconds>}`; numbers can be JSON numbers or strings |
| Heartbeat | send `{"type":"enable_heartbeat"}`; server sends `{"type":"heartbeat"}` every 30 s; reconnect if none for ~35 s |
| Auth | not needed for tickers (public); private channels (own orders) need `key-auth`, Phase 3+ |

Sources: docs.delta.exchange "Websocket Feed" (table of contents), the `delta-rest-ws` client on
PyPI (URLs). docs.delta.exchange and Delta's hosts are blocked from the cloud build environment, so
run `./gradlew :modules:exchange-delta:testnetSmoke` locally to confirm (`DeltaWebSocketSmokeTest`).

## Instruments (v1)
| Instrument | Delta India symbol | Notes |
|---|---|---|
| Bitcoin | `BTCUSD` | Perpetual |
| Gold | `XAUTUSD` | Perpetual on Tether Gold (XAUT), a token backed by physical gold, so it tracks spot gold. Delta India lists **no `XAUUSD`**; the other gold perpetual is `PAXGUSD` (PAX Gold). Contract value 0.001 XAUT, tick 0.01. Chosen by Naveen, 6 Dec 2026 |

Configured in `tradepilot.marketdata.live.symbols`. The testnet smoke test subscribes to both and
fails if either symbol sends no tick, which also proves the symbol exists on testnet.

## Still to confirm
- Candle ordering in the response (the adapter sorts anyway) and exact `OHLCData` field types.
- Required field combinations for `DELETE /v2/orders`.
- Phase 2b (kill switch): `GET /v2/orders` with no query returns only open orders, and
  `GET /v2/positions/margined` returns every open position with a signed `size` and
  `entry_price`. The adapter sends no `states` filter because the REST client double-encodes commas.
  Check on testnet by opening a small demo position, pressing the kill switch and confirming that
  the summary lists it as closed.

From `backend/`, run `./gradlew :modules:exchange-delta:testnetSmoke` with testnet keys to check the adapter against the real API.
