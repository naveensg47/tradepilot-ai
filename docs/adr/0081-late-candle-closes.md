# ADR-0081: Late candle closes start nothing; closes announced in a stable order

**Status:** Accepted (2026-12-17; roadmap R08 "Replay ordering and close coverage", scoped from the
requirement document's short description because the Phase 6 file it cites was not available)

## Context
`CandleCloseWatcher` polls every 15 seconds and announces the newest closed candle of each
instrument and size (`CandleClosedEvent`). Three gaps showed up when reading it against R08
("stable event order; classify backfilled closes; replay twice without duplicate or stale orders"):

1. **Late closes looked live.** After a restart, an outage or a slow exchange, the newest candle
   can be stored minutes after it closed. The event looked the same as one seen in 10 seconds. A
   direct signal from it is refused by the 60 s decision age check (`STALE_DECISION`), but the AI
   read still ran (spending budget) and **armed ready trades** with the old close as the arming
   price. A ready trade fires later with a fresh decision time, so the age check never saw that its
   plan was built on old prices. A re-entry check could fire the same way.
2. **Order depended on timing.** Each size was stored and announced in turn (15m, then 1h, …). At
   10:00 the 15 minute read ran on its own thread while the 1 hour candle of the same moment might
   not be stored yet, so the read could see the bigger chart one candle short.
3. **Start-up top-up delayed closes.** Topping up 90 days of history ran between announcements.

## Decision
1. `CandleClosedEvent` gains `late` (and `lag()`). `CandleCloseWatcher` marks a close late when
   it is seen more than `tradepilot.marketdata.late-close-after` (default **90 s**, env
   `TRADEPILOT_LATE_CLOSE_AFTER`) after the candle ended, and logs it at WARN.
2. Recipients:
   - `DecisionPipeline` stores a late close as a skip, `LATE_CLOSE`, "Candle seen N s after it
     closed, so its prices are old; not read, the next close is." No AI call, no ready trades.
     The AI's own 5 minute read is not run for a late close.
   - `ReEntryWatcher` checks nothing on a late close.
   - `TradeManager` still records the candle (trailing stops need the data, not the moment).
3. The watcher works in three steps per poll: store every symbol and size, then announce the
   closes (symbols in configured order, shortest candle first), then top up older history.
4. Replays stay harmless: a close announced twice is read once (decision unique per candle,
   `exists` check), and a late close twice stores one skip. Historical backfill is never announced.

## Alternatives considered
- **Use `max-decision-age` (60 s) as the limit.** The AI read itself takes 10-30 s, so a 60 s
  sighting limit would leave little room; 90 s keeps every normal poll (15 s) live while catching
  restarts and outages. Direct entries keep the 60 s check.
- **Re-announce a missed close later.** A late re-announcement would be a late close, which now
  starts nothing, so there is nothing to recover; the next close is read normally.
- **Drop late closes silently.** A stored skip keeps "Why no trades" honest about the gap.

## Consequences
- After a restart, the first close is usually skipped as late; trading resumes at the next close.
- If the exchange's candles are routinely slower than 90 s, every read is skipped: the WARN log
  says so, and the limit is a setting.
- No migration: `skip_reason` is free text.

Evidence: `CandleCloseWatcherTest` (`aCloseSeenAfterTheLimitIsAnnouncedAsLate`,
`aCloseSeenWithinTheLimitIsNotLate`, order check in `checksEveryConfiguredCandleSizeOnItsOwnClock`),
`DecisionPipelineTest` (`aLateCloseIsStoredAsASkipWithoutAskingTheAi`,
`aCloseAnnouncedTwiceIsReadOnce`, `aLateCloseAnnouncedTwiceIsStoredOnce`),
`ReEntryWatcherLateCloseTest`.
