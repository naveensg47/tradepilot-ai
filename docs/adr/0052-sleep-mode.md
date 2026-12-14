# ADR-0052: Sleep mode: safer limits and quiet alerts while the trader is away

**Status:** Accepted (2026-12-14; Phase 4, builds on ADR-0020 section 4, ADR-0050 and ADR-0051)

## Context
The autopilot trades around the clock, but Naveen sleeps and travels. ADR-0020 planned sleep
mode: while he cannot react, trade more carefully, and only wake him for something unusual. Now
that Telegram alerts (ADR-0050) and the phone panic button (ADR-0051) exist, it can be built.
Two rules shape it: a limit may be tightened at once but never loosened in the moment (ADR-0014),
and rules must not be so strict that they stop the autopilot trading when he is awake, so sleep
mode is off until he switches it on.

## Decision
1. **Two ways to start it.** A daily schedule (default 23:30-07:00 IST, off until switched on)
   and a one-off "I'm away until" (up to 7 days ahead). Both are stored per account in
   `sleep_mode` (Flyway V30).
2. **Starting is immediate, ending early is not possible.** When a sleep starts, its end is
   stored (`committed_until`). Switching the schedule off, moving its end earlier or clearing
   "away until" changes the next sleep only; a later end lengthens the current one at once. The
   SQL keeps it with `GREATEST`, so not even a restart or a race can shorten it.
3. **A safer overlay, never stored.** `SleepOverlay` turns the account's own limits into: risk
   per trade halved (not below 0.1%), at most one open trade, minimum signal score +15 (at most
   100), and the break after losses one hour longer (so no new trade in the hour after a break).
   The discipline engine applies it when it computes the status, so the pre-trade gate, sizing
   and the Autopilot page meters all see the same numbers without any change of their own. The
   trader's settings are untouched and apply again the moment sleep ends.
4. **Quiet alerts.** While asleep, only unusual alerts go out: safety stops (kill switch, daily
   limit, break after losses) and Delta or price problems, and those only after 5 minutes instead
   of 1 (`asleep-outage-min-duration`). Each ends with "Sleep mode is on. Send /panic to close
   everything." The rest are counted (`QuietHours`) and sent as one "☀️ Sleep mode ended … While
   you slept: 2 trades opened, 1 trade closed" message when it ends, followed by the morning
   report if one was held.
5. **Fail towards normal, never looser.** If sleep mode cannot be read, the account counts as
   awake: its own limits apply, which are the normal ones, and alerts go out as usual.
6. **API:** `GET /api/v1/sleep-mode`, `PUT /api/v1/sleep-mode/schedule`,
   `PUT /api/v1/sleep-mode/away`. The Autopilot status gains `sleep: {asleep, until}` for a
   top-bar badge.

## Alternatives considered
- **Copy tighter values into the discipline settings at night and back in the morning.** Rejected:
  writing settings twice a day mixes the trader's choices with automatic ones, and the morning
  copy-back is a loosening that could fail half way. An overlay computed on read has nothing to
  undo.
- **A "wake up now" button.** Rejected by ADR-0020: ending early is a loosening, and the person
  who wants to end it is the tired one at 3 a.m. Plans are made in a calm moment.
- **Only mute alerts.** Misses the point: someone asleep cannot react, so the trading itself must
  be more careful.
- **Hold every alert in the database for the morning.** More tables for little gain: every event
  is already on the Trades and Autopilot pages. Counts in memory are enough; a restart during the
  night only shortens the summary.
- **New alert types for a sudden 3-ATR move, a stuck order and a position without a stop
  (ADR-0020's list).** Deferred: they need new detectors in the trading modules. The safety stops
  and outage alerts already cover the most important cases; these can follow.

## Consequences
- The overlay's stricter minimum score can mean fewer trades at night. That is the intent, and
  it is opt-in.
- With several accounts, quiet alerts follow the account the bot speaks for (ADR-0051).
- Sleep mode adds one database read to each discipline evaluation and alert, which is small.
