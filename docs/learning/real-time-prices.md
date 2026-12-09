# Learning guide: finding and fixing a 6-second price delay

Prices in the UI moved about every 6 seconds. For a trading app every second counts, so this note
walks through how the delay was found, why it was where it was, and how it was fixed without
touching the rest of the app. Decision and alternatives:
[ADR-0021](../adr/0021-real-time-prices-fast-channels.md).

## 1. Debugging latency: walk the pipeline hop by hop

A price travels through five hops. The question for each is "push or poll, and how often?"

```
Delta  --WebSocket-->  DeltaWebSocketStream  --onTicker()-->  LivePriceService
   --TickerUpdatedEvent-->  PriceStreamBroadcaster  --SSE-->  Vite proxy  -->  React (EventSource)
```

| Hop | Push or poll? | Finding |
|---|---|---|
| Delta to backend | push | **Subscribed only to `v2/ticker`, which Delta publishes every 5 s.** This was it. |
| Backend to event | push | Synchronous call, microseconds |
| Event to SSE | push | Single sender thread, no timer |
| Vite proxy | pass-through | SSE is not buffered or compressed |
| React | push | `EventSource` events go straight into a reducer; REST polling only while the stream is down |

Lesson: when something is "slow", find the *first* hop that polls or batches. Everything
downstream can only be as fresh as the source.

## 2. The fix: combine a complete-but-slow feed with fast-but-partial ones

| Channel | Gives us | How often |
|---|---|---|
| `v2/ticker` | everything | every 5 s |
| `l1_orderbook` | best bid and ask | whenever they change, up to 10 per second |
| `all_trades` | last traded price | every trade |

`TickerAssembler` (in `exchange-delta`) keeps the last full ticker per symbol and patches the fast
updates onto it. Read it together with `TickerAssemblerTest`, which shows each rule as a test.

### Concepts and patterns

- **Port and adapter (again).** The `MarketDataListener` port still receives a whole `Ticker`.
  Only the Delta adapter knows that three channels exist. A Zerodha adapter could do the same
  with its own feeds, and nothing else changes.
- **Out-of-order protection with timestamps.** Messages from different channels can arrive in any
  order. Each field group (bid/ask, last price) remembers the exchange time it was last set at; an
  update with an older time is ignored. This is the same idea as "last write wins" in distributed
  databases, using the *source's* clock, not ours.
- **Sealed interface + exhaustive switch.** `DeltaWsMessage` gained `TopOfBook` and `Trade`.
  Because the interface is sealed, the compiler forced `DeltaWebSocketStream.handle` to deal with
  both: a new message kind cannot be forgotten.
- **Publish before persist.** `LivePriceService` now fires `TickerUpdatedEvent` before writing to
  Redis. The trade manager (Phase 2c) must react to the fastest path; the cache is for readers
  that ask "what is the price now?" later.
- **Conflation, not throttling.** `PriceStreamBroadcaster` keeps one pending tick per symbol. If
  the sender is free, a tick goes out immediately; if it is busy, a newer tick replaces the older
  one waiting in the slot. A throttle ("at most every 250 ms") would add delay even when nothing is
  congested. Look at `drainTicks()` and the two tests that pause the fake executor.

## 3. Measure it yourself (on your machine, Delta is reachable there)

**Exchange to backend**, no app needed:

```bash
cd backend
./gradlew :modules:exchange-delta:testnetSmoke --tests '*WebSocketSmoke*'
# Production feed (read-only market data, no key needed):
DELTA_WS_URL=wss://socket.india.delta.exchange ./gradlew :modules:exchange-delta:testnetSmoke --tests '*WebSocketSmoke*'
```

It listens for 30 s (`SMOKE_SECONDS` changes that). First check the line `Delta live feeds: [...]`:
every feed should name a channel, not `unavailable`. Then it prints per symbol: updates per second, the
longest gap between updates and the delay from Delta's timestamp to receipt. Before the fix the
longest gap was about 5,000 ms; now it should be well under 1,000 ms for BTCUSD whenever the market
is active. Testnet is quiet, so expect fewer updates there than with the production URL. The delay
includes any difference between Delta's clock and yours, so keep your system clock synced.

**Whole app to the browser:** start the app as usual, open the Markets page and watch the
**Delay** row on each price card (exchange time to your browser) and the price flashing several
times a second. Or read the raw stream:

```bash
curl -N http://localhost:8080/api/v1/market/stream
```

## 4. Postmortem: the fix that broke the feed on testnet

The first version sent all three channels in **one** subscribe message. On the India testnet
Delta replied `Subscription forbidden: Invalid channel array` and refused everything, including
the ticker that had worked for weeks. Lessons:

- **Blast radius.** Bundling requests means one bad item fails them all. Now each channel is
  its own request (`ChannelSubscriptionPlan`), so the worst case is "fast feeds off, ticker on".
- **Unverifiable assumptions need a fallback.** Channel names were taken from docs that differ
  between Delta's hosts. Now each feed has candidate names and the server's answer decides.
- **Correlating async answers.** Delta's generic error names no channel. Acting on it at once
  could blame the *next* channel. Waiting for the pending channel's own answer or timeout keeps
  cause and effect matched; read `onSubscribed`, `onServerError` and `onSubscribeTimeout`.
- **Make the truth visible.** The log now prints `Delta live feeds: [...]` and the first raw
  message per kind, so you can see what the exchange really sent.

**Second lesson (same day):** after the split, prices flowed for a few seconds and then stopped,
while heartbeats kept arriving. A refused subscribe seems to make Delta drop the socket's other
subscriptions. Two changes: the probing connection is thrown away and a clean one subscribes only
known-good names in one message, and a *data* watchdog (not just a heartbeat watchdog)
reconnects if prices stop. "Connected" and "receiving what you need" are different health
signals, so watch both.

Why the chart and card disagreed: with the feed dead, the card showed the 5-minute-old REST seed
(marked Stale), while the chart reloads candles from Delta every minute and ignores ticks older
than its last candle. Once ticks flow again both show the same last traded price.

## 4b. Postmortem: the price that flipped by 50 every second
After `mark_price` was wired in, BTC on the UI jumped up and down by about 50 each second. Two
sources were writing the same field: the 5-second ticker's `close` and the trades feed disagreed
on testnet, and both had fresh exchange timestamps, so they took turns. The fix (ADR-0021
amendment 4) gives each field one owner: trades own the last price, the fast quote channel owns
bid/ask and mark price while it is alive (15 s), and the ticker only fills gaps.

Lesson: "newest timestamp wins" only works when every source measures the same thing. When two
feeds describe the same value differently, pick one owner per field and use the other only as a
fallback. See `TickerAssemblerTest.onceTradesFlowTheTickerCloseNeverSetsTheLastPrice`.

## 5. Exercises

1. In `TickerAssemblerTest`, add a case where a trade arrives with the *same* timestamp as the
   last one. Should it apply? Check what `isOlder` decides and why "equal" counts as newer.
2. Set a breakpoint in `PriceStreamBroadcaster.drainTicks` and open two browser tabs. How many
   ticks does each drain send?
3. Delta also has `l2_orderbook` (full depth). What would you need to change to show the top five
   levels, and which module would own that data?
