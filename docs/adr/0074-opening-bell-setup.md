# ADR-0074: Opening-bell setup (opening range breakout or fake-out at the London and New York opens)

**Status:** Accepted (2026-12-16; daily idea approved by Naveen)

## Context
Gold and Bitcoin move fastest in the first minutes after the London and New York opens. The AI
reads on a pace (every 10 minutes in the opens, Bitcoin hourly), so it often entered after the
move. The classic opening-range playbook fits these minutes: mark the range of the first minutes,
then trade a clean breakout of it, or the fake-out back inside when the breakout fails.

ADR-0037/0040 decided that the AI writes every plan itself and code only enforces safety. So code
must not place opening-range trades on its own; it should make the AI look at the right moment
with the right facts.

## Decision
1. **Opens.** London 08:00 (Europe/London) and New York 09:30 (America/New_York), weekdays, in
   each city's own time so daylight saving is handled. Configurable
   (`tradepilot.signal.opening-bell.sessions`). 09:30 rather than 08:30 keeps clear of the 08:30
   US data blackouts and is when US equities, which move Bitcoin, open.
2. **Opening range** = high and low of the first **15 minutes** (three stored 5m real-market
   candles, ADR-0034). If one is missing, nothing fires.
3. **Window.** For the next **30 minutes**, at each 5m close `OpeningRangeReader` (pure) checks:
   - **Breakout**: the first close beyond the range by 0.1 × its height, with a body at least half
     the candle. Suggested plan: entry at the close, stop at the range middle, TP1/TP2 one and two
     heights beyond the range.
   - **Fake-out**: a strong close back inside after the candle's own wick, or the candle before,
     went beyond the range. Suggested plan: the other way, stop just past the furthest point
     reached, TP1 the middle (or the far side if already past the middle), TP2 the far side.
   Each kind fires once per side and open; the reader is stateless, so restarts are safe.
4. **The AI reads at once.** `AiLedRead.notNow` treats an opening-bell close like a big candle:
   the read happens now, past the pace (also for Bitcoin's hourly pace) and the open reserve, but
   still inside the AI budget share. The brief starts with an "Opening bell" block: the range,
   what happened, code's suggested plan and "label it OPENING_BREAKOUT / OPENING_FAKEOUT".
5. **New setup types** `OPENING_BREAKOUT` and `OPENING_FAKEOUT` (SetupType and the verdict
   schema; prompt `setup-judge-v10`), so the scorecard, what-if report and nightly review can
   measure them separately. Text columns, no migration.
6. **Everything else unchanged.** The AI's plan goes through the same checks (stop range, TP1
   cost floor, discipline gate, sizing, shared cap, news blackout).
7. **Autopilot card.** `GET /api/v1/autopilot/opening-bell` lists today's opens per instrument:
   phase (waiting, marking the range, watching, done), range high/low and the setups found.

## Alternatives considered
- **Code places the trade itself.** Fastest, but contradicts ADR-0037 (AI writes every plan) and
  bypasses the AI's news/level judgement. Rejected; can be reconsidered if measurement shows the
  AI declining good setups.
- **Arm ready trades at the range edges at range end.** The AI could do this already through the
  trade map; it does not catch fake-outs, and a resting breakout trigger enters on the first wick.
- **30 minute range.** Halves the setups' useful time; 15 minutes is the common intraday choice.
- **Gold at the COMEX 08:20 ET open.** Too close to 08:30 data releases, which the news blackout
  blocks anyway.

## Consequences
- At most a few extra AI reads per open (one per setup), inside the $5/day cap.
- The opening-range plan is only a suggestion; Reports can compare OPENING_* setups with the rest.

## Amendment 1 (2026-12-16): missing bars are unknown, and each setup has a stable key (IR-19)

**Problem.** The reader took the newest stored 5m candle as "this close". When the bar for the
close being asked about was missing or late, the previous breakout bar looked like the newest one
again, so the same setup could force a second AI read. A gap inside the window also made a
fake-out compare against a candle that was not the one before it.

**Decision.** `OpeningBell.at` gives a setup only when the window starts at the range end, has
no missing 5m bar, and ends with the bar that closes at the time asked about. Otherwise it logs
at debug and gives nothing: unknown is not a signal. The opening-bell card (`today`) lists setups
only up to the first missing bar. `OpeningBellSetup.key()` (session, open, kind, direction) names
each setup the same way on every read and is written in the "the AI reads the market now" log
line. DST handling is unchanged (local open time per session zone) and already covered for
winter, summer and the March and October weeks when London and New York offsets differ.

**Not in scope.** Persisting each stage of a setup (detected, AI asked, decided, vetoed, sent,
filled) belongs to IR-11's follow-up. Evidence: `OpeningBellTest` (missing newest bar, gap inside
the window, contiguous run), 10/10.
