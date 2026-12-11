# ADR-0021: Real-time prices from Delta's fast channels; trading reacts to the in-process event

**Status:** Accepted (Phase 2, follows ADR-0007 and ADR-0008)

## Context
Prices in the UI moved only about every 6 seconds. Tracing the pipeline (Delta WebSocket, Redis,
SSE, React) showed every hop after the exchange was already push based and fast. The delay came
from the source: the stream subscribed only to Delta's `v2/ticker` channel, which Delta publishes
every **5 seconds** per symbol. Add a little network and render time and the UI showed a new price
roughly every 6 seconds.

For a dashboard that is annoying; for autonomous trading (ADR-0014) it is dangerous. A stop, a
target or an entry decided on a price that is up to 5 seconds old can cost real money, especially
in fast markets, which are exactly when it matters most.

Delta's public WebSocket has faster channels, each with only part of the picture:

| Channel | Carries | Rate |
|---|---|---|
| `v2/ticker` | last, mark, best bid/ask, 24h volume, funding, OI | every 5 s |
| `l1_orderbook` | best bid and ask (and sizes) | on change, at most every 100 ms (heartbeat 5 s) |
| `all_trades` | every execution: price, size, side | the moment it happens |
| `l2_orderbook` / `l2_updates` | full depth | fast, heavy |
| `mark_price` | mark price only | slower than the above |

## Decision
1. **Subscribe to `v2/ticker`, `l1_orderbook` and `all_trades`** for every followed symbol, in one
   subscribe message on the existing socket.
2. **Merge them in the adapter** with a `TickerAssembler`: the full ticker is the base; each
   `l1_orderbook` update replaces bid and ask, each trade replaces the last price. Every field
   group remembers the exchange time it was set at, so a 5-second snapshot that is older than a
   fast update never rolls a price back. Fast updates that arrive before the first full ticker are
   dropped (that takes at most 5 s, and REST seeding covers startup).
3. **Keep the port unchanged.** `MarketDataListener.onTicker(Ticker)` still receives a whole
   `Ticker`, just many times per second. Nothing outside `exchange-delta` had to learn about
   Delta's channels (port and adapter, ADR-0003).
4. **Trading code listens to `TickerUpdatedEvent`, never to the UI stream or Redis.**
   `LivePriceService` now publishes the event *before* the Redis write, so the trade manager,
   stop handling and signal tracker get the price with no cache round trip. Redis is for readers
   that need "the latest price" on demand (REST, other processes later).
5. **The UI stream conflates instead of throttling.** `PriceStreamBroadcaster` keeps one pending
   slot per symbol ("latest value wins"). While the sender keeps up, every tick goes out at once;
   if it falls behind (slow browser, burst of trades), older ticks are replaced, so a browser never
   works through a backlog of outdated prices.

## Measured
In the cloud build environment against a fake Delta socket (ticker every 5 s, top of book every
100 ms, a trade every 250 ms), reading `/api/v1/market/stream`:

| | Updates per symbol | Longest gap | Exchange to SSE client delay |
|---|---|---|---|
| Before (only `v2/ticker`) | 0.2 per second | 5,000 ms | n/a |
| After | about 12 per second | about 100 ms | median 1.4 ms, p95 2.4 ms (BTCUSD) |

The real rate depends on market activity: testnet books are quiet, so expect fewer updates there
than on production. `DeltaWebSocketSmokeTest` prints the same numbers against the real Delta.

## Alternatives
- *Only `v2/ticker` (status quo)*: complete but 5 s late. Rejected, see Context.
- *`l2_orderbook`*: full depth at high rate. We only need the top of the book today, and depth
  would multiply message volume and parsing. Can be added later for slippage estimates.
- *Only `all_trades`*: freshest last price, but on a quiet market there may be no trade for
  seconds, and it has no bid/ask, which stops and entries need.
- *Only `l1_orderbook`*: fast bid/ask, but no last price, mark price or volume.
- *A fixed UI throttle (for example 250 ms)*: simple, but adds delay even when nothing is
  congested. Conflation adds none in the normal case.
- *A separate socket per channel*: more connections, heartbeats and reconnect states to manage
  for no gain; Delta allows several channels on one socket.

## Consequences
- Many more ticks per second flow through the app (each quote change and trade). Listeners of
  `TickerUpdatedEvent` run on the socket thread and must stay quick; slow work goes to another
  thread. Redis now receives one `SET` per tick, which is trivial for Redis at this volume.
- `Ticker.timestamp` is the newest exchange time of any merged field, so "stale" detection now
  reflects the fastest channel.
- Mark price, volume, funding and OI still refresh every 5 s. That is fine: they move slowly, and
  liquidation and margin decisions are not taken on the UI.
- Later (Phase 2c), the order execution path should also use Delta's private `orders` and
  `positions` channels so fills and stop triggers are pushed, not polled.

## Amendment (2026-12-08): one channel per subscribe, with fallback names
**What went wrong.** On the India testnet the first version subscribed to `v2/ticker`,
`l1_orderbook` and `all_trades` in one message. Delta answered `Subscription forbidden: Invalid
channel array` and refused the *whole* message, so even the ticker was lost: no live prices at
all, cards went Stale and the feed stayed "Connecting". Delta's channel names differ between hosts
and API versions (the India API documents `ob_l1` and `trades`; older docs use `l1_orderbook`
and `all_trades`), and the cloud build environment cannot reach Delta to check.

**Decision.**
- `ChannelSubscriptionPlan` subscribes **one channel per message** and waits for the answer
  before the next, so a refused channel can never take the others down.
- Each feed has a list of **candidate names**, tried in order until one is accepted, configurable
  as `tradepilot.exchange.delta.websocket.ticker-channels`, `top-of-book-channels`,
  `trade-channels` (empty list switches a fast feed off). Defaults: `v2/ticker,ticker`,
  `ob_l1,l1_orderbook`, `trades,all_trades`. The decoder accepts every known name.
- Delta's generic error names no channel, so it is not acted on immediately (it could arrive
  after the next request went out). The pending channel is decided when its answer arrives, or
  after `subscribe-timeout` (3 s): refused if a subscription error came meanwhile, accepted if
  not (a quiet channel may legitimately send nothing).
- The feed reports `CONNECTED` as soon as the full ticker is accepted. A missing fast feed is a
  WARN ("prices still update with the full ticker"); a missing ticker is an ERROR.
- The log shows the first raw message of each data kind once per run and a summary line
  `Delta live feeds: [full ticker=..., best bid/ask=..., trades=...]`, so the real names and
  payloads can be checked without debug logging.

**Alternatives.** *Hard-code the new names*: unverifiable from the build environment and breaks
again if a host differs. *One socket per channel*: isolates failures too, but triples
connections, heartbeats and reconnect logic.

## Amendment 2 (2026-12-08): probe once, then a clean connection; data watchdog
**What went wrong.** With one channel per message, the testnet accepted `v2/ticker` and
`all_trades` and refused both `ob_l1` and `l1_orderbook`. Prices flowed for a few seconds, then
stopped for good while heartbeats kept the socket "alive". The log shows ticker data arriving
until the refused subscribe, then nothing. Delta appears to drop a socket's existing
subscriptions when it refuses a subscribe. The old heartbeat watchdog could not notice, because
heartbeats still arrived.

**Decision.**
- The first connection only **probes** names. When the probe is done, the stream remembers the
  accepted names and **replaces the connection**. The new connection subscribes exactly those
  names in **one** message, which Delta accepts as a whole. Later reconnects reuse them. If Delta
  ever refuses them, the names are forgotten and probed again.
- A **data watchdog** (`data-timeout`, 30 s) reconnects when heartbeats arrive but no ticker,
  book or trade data does. The full ticker alone comes every 5 s, so 30 s of silence means a lost
  subscription. A lost feed now repairs itself instead of staying silent.
- **`l2_orderbook`** joins the best bid/ask fallbacks. Its first `buy` and `sell` levels give the
  top of the book on hosts that refuse the L1 channels.

Verified against a fake socket that drops all subscriptions on a refusal and only knows
`v2/ticker`, `all_trades` and `l2_orderbook`. The probe settled on all three, the clean connection
subscribed them in one message, and prices arrived about 12 times a second per symbol with about
2 ms delay.

## Amendment 3 (2026-12-09): `mark_price` for quotes on the India testnet
`DeltaChannelProbeTest`, run against `wss://socket-ind.testnet.deltaex.org`, found these
answers: `v2/ticker`, `all_trades`, `mark_price` and `v2/spot_price` were **accepted**. Every
order book name (`l1_orderbook`, `ob_l1`, `l2_orderbook`, `ob_l2`, `l2_updates`, `ob_updates`)
got `Subscription forbidden: Invalid channel array`. `ticker` and `trades` were refused with "Use
appropriate pod". The `mark_price` payload (symbol `MARK:BTCUSD`) carries `price` (the mark),
`best_bid`, `best_ask` and a timestamp, at roughly one message per second.

**Decision.** `mark_price` is the last fallback for best bid/ask. The codec prefixes its symbols
with `MARK:`, and `TickerAssembler.onMarkPrice` patches the mark price and quotes. Mark price now
has its own ordering timestamp, so neither a 5-second ticker nor a quote-only update can roll it
back. On hosts that accept an order book channel, that channel still wins because it is tried
first.

## Amendment 4 (2026-12-09): one source per field group
On the India testnet the BTC price on the UI jumped by about 50 dollars every second. The probe
samples show why: the 5-second `v2/ticker` `close` (50456.0) and its quotes were tens of dollars
away from `all_trades` (50483.0) and `mark_price` (bid 50545.5 / ask 50546). The exchange
timestamps of all channels were close, so the "newest exchange time wins" rule let the slow
ticker and the fast channels take turns writing the same field.

**Decision.** Each field group has one owner:

- **Last price**: once a trade has been seen for a symbol, only `all_trades` sets it. The ticker
  close is used only until the first trade (thin markets, start-up).
- **Bid/ask and mark price**: a fast channel (order book or `mark_price`) owns them while it has
  written within 15 seconds (`TickerAssembler.DEFAULT_FAST_SOURCE_TTL`, measured on the local
  clock). If it goes quiet, the ticker takes them back, so a stalled channel never freezes them.
- **24h volume**: always the ticker.

Exchange-time ordering still applies within one source, so an out-of-order trade is dropped.

**Alternatives.** Comparing values (ignore a ticker that differs by more than X) needs a per-symbol
threshold and still hides real moves. Dropping the ticker's price fields completely would leave
the last price empty on a symbol with no trades yet.

## Amendment 5 (2026-12-10): testnet defaults skip names the testnet always refuses
Every start still probed `ob_l1`, `l1_orderbook` and `l2_orderbook` on the India testnet, which
refuses all three with `Subscription forbidden: Invalid channel array` (amendment 3). Each refusal
cost a 3-second wait, dropped the socket's subscriptions, and left a confusing line in the log.

**Decision.** `application.yml` now defaults the best bid/ask list to `mark_price` and the trade
list to `all_trades,trades`, the names the testnet accepts. Each list can be set from the
environment (`DELTA_WS_TOP_OF_BOOK_CHANNELS`, `DELTA_WS_TRADE_CHANNELS`,
`DELTA_WS_TICKER_CHANNELS`). For production, set the order book names first again so the faster
book wins where Delta offers it. The probe and fallback logic stay unchanged, so a host that
changes its names is still handled.

**Alternatives.** *Remember refused names across restarts* (Redis or a file): more moving parts
for a list that only changes with the host. *Pick the list from the URL*: hides host knowledge in
code; configuration keeps it visible and editable.
