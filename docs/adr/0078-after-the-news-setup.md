# ADR-0078: After-the-news setup (trade the follow-through or the reversal of the first 5 minute spike)

**Status:** Accepted (2026-12-17; daily idea approved by Naveen)

## Context
Around high-impact news (CPI, jobs, Fed days) the discipline layer pauses new entries before and
after the release (`blackoutBeforeMinutes` / `blackoutAfterMinutes`, 30 and 30 by default). That
keeps the autopilot out of the first violent spike, which is right, but it also means it never
trades the moves that follow, and those are often the biggest of the week. The pro playbook is to
let the first 5 minute candle (the spike) print, then trade what price does next: the second leg
in the same direction, or the full rejection of the spike.

ADR-0037/0040 decided that the AI writes every plan and code only enforces safety. ADR-0014 made
the discipline layer non-overridable. So code must not place news trades itself, and it must not
lift the trader's pause.

## Decision
1. **Which news.** High-impact events from the calendar (`EventCalendar.highImpactBetween`), the
   same ones that start the pause. Instruments: gold and Bitcoin
   (`tradepilot.signal.after-news.symbols`).
2. **The spike** is the stored real-market 5m candle the release falls in (ADR-0034). It counts
   only when its range is at least **1.5 times** the average range of the 12 candles before it;
   a quiet release has nothing to trade. A spike that closes where it opened has no direction.
3. **The window** runs from the spike's close to **60 minutes** after the release. At each 5m
   close `NewsSpikeReader` (pure) checks the newest candle:
   - **Follow-through**: a close beyond the spike's far end (its high after an up spike) by 0.1 ×
     the spike's size, with a body at least half the candle. Suggested plan: entry at the close,
     stop beyond the lowest point since the spike (never past the spike's own start), TP1 one
     risk away, TP2 the larger of two risks and one spike size past the spike.
   - **Reversal**: a strong close back beyond where the spike started. Suggested plan: the other
     way, stop beyond the furthest point reached since the news, TP1/TP2 one and two risks away.
   Each kind fires once per release (first qualifying candle only); the reader is stateless, so
   restarts are safe.
4. **The AI reads at once.** `AiLedRead.notNow` treats an after-news close like an opening-bell
   close (ADR-0074): the read happens now, past the pace, inside the budget share. The brief gets
   an "After the news" block with the spike, what happened, code's plan and the label.
5. **New setup types** `NEWS_FOLLOW_THROUGH` and `NEWS_REVERSAL` (SetupType, verdict schema,
   prompt `setup-judge-v11`). Text columns, no migration.
6. **The pause stays.** The trader's "Pause after big news" still vetoes every entry until it
   ends. With the default 30 minutes, setups in the first half hour are seen and logged but not
   traded; lowering the pause (Settings, 0-240 minutes) lets earlier ones through. The card says
   when the first trade may start.
7. **Autopilot card.** `GET /api/v1/autopilot/after-news` lists each release from the last hour
   to the next day per instrument: phase (waiting, spike, watching, done), spike high/low,
   whether it moved enough, the setups found, and `tradesFrom` = the later of the spike's close
   and the end of the signed-in trader's pause.

## Alternatives considered
- **Exempt after-news trades from the pause.** Catches the earliest second legs, but punches a
  hole in the non-overridable discipline layer (ADR-0014) and needs the setup type plumbed through
  the gate and the final admission fence. Rejected; the trader controls the pause instead.
- **Code places the trade itself.** Contradicts ADR-0037; the AI's level and news judgement is
  the point of reading at once.
- **Wait for a 15 minute candle.** Calmer, but most follow-throughs start inside the first 15
  minutes after the spike; the strong-body rule already filters noise.
- **Trade the spike candle.** That is exactly the whipsaw the pause exists for.

## Consequences
- A few extra AI reads per high-impact release (one per setup), inside the $5/day cap.
- With the default 30 minute pause, only setups from 30 to 60 minutes after the release can
  trade. The scorecard can compare NEWS_* setups with the rest before the pause is changed.
