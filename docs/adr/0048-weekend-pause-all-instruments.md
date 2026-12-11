# ADR-0048: Weekend pause for every instrument, switchable in Settings

**Status:** Accepted (2026-12-11; extends ADR-0029 gold weekend pause)

## Context
Gold already pauses from Friday 17:00 to Sunday 18:00 New York time, because the real gold market
is shut then (ADR-0029). Bitcoin trades all weekend, but weekend markets are thin and drift.
Naveen asked to avoid weekend trading altogether.

## Decision
1. **One switch for every instrument, on by default.** From Friday 17:00 to Sunday 18:00 New York
   time, no new trades are taken. In the market's own time zone, daylight saving is handled.
   - Applies to candle-close reads, the AI's own reads and ready trades firing on ticks: all of
     them already ask `MarketHours`.
   - These reads are skipped with `MARKET_CLOSED` and a plain reason: "Weekend pause: no new trades
     until SUNDAY 18:00 ... switch it off in Settings". Skipped reads cost no AI call.
2. **Open trades are still managed** (stops, targets, trailing). Only new entries pause.
3. **The switch lives in the database.** Table `weekend_pause` (Flyway V28) holds one row, with no
   row meaning the configured default. The value is cached in memory, so a candle close never
   waits on a query. If the database cannot be read, the default (on) applies.
4. **API:** `GET /api/v1/autopilot/weekend-pause` and `PUT` with `{"enabled": false}`. The window
   is configured in `tradepilot.signal.weekend-pause.window`.
5. Gold's own closure stays as it is: the real gold market is shut, whatever the switch says.

## Alternatives considered
- **A per-instrument closure in yml only.** Rejected: Naveen wants a switch in Settings, not a
  config edit and a restart.
- **A discipline setting.** Rejected: those are numeric limits with "loosen only at the daily
  reset". This is an on/off choice that should apply at once.
- **Also closing open trades on Friday.** Not done: stops and targets protect them. This can be
  added later if weekend gaps hurt.

## Consequences
- No new BTC trades at the weekend by default. Fewer weekend AI calls leave more of the $5 cap for
  weekdays.
- Backtests and the strategy search are unchanged. They already skip gold weekends; BTC weekends
  are still replayed there.
