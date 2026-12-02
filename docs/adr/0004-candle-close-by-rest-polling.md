# ADR-0004: Detect candle closes by REST polling in Phase 0

**Status:** Accepted (Phase 0)

## Context
The analysis pipeline runs once per closed candle. Options: subscribe to Delta's WebSocket and
build candles from trades, or poll the candles endpoint shortly after each boundary.

## Decision
`CandleCloseWatcher` polls every 15 s (configurable). It compares the newest stored candle with the
newest candle that should have closed, backfills any gap through `CandleIngestor`, and publishes a
`CandleClosedEvent` only for the freshly closed candle. Only closed candles are ever stored. ShedLock
ensures one instance polls when several run.

## Alternatives
- WebSocket candle building: lower latency, but needs reconnect, gap-filling and trade aggregation logic. Delta's WebSocket URL for India was not confirmed from the docs yet.

## Consequences
- At 1h candles, a close is detected within ~15 s plus exchange lag, inside the TDD's 10 s analysis budget after detection.
- The same code self-heals after downtime: the next poll backfills whatever was missed.
- Phase 1 adds the WebSocket for live prices (signal tracking needs ticks); this watcher stays as the safety net.
