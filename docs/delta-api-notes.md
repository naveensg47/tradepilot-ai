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

## Still to confirm (Phase 1)
- India WebSocket URLs (production and testnet) and channel names.
- Candle ordering in the response (the adapter sorts anyway) and exact `OHLCData` field types.
- Required field combinations for `DELETE /v2/orders`.

From `backend/`, run `./gradlew :modules:exchange-delta:testnetSmoke` with testnet keys to check the adapter against the real API.
