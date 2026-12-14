# Sleep mode (ADR-0052, Phase 4)

## What changed
Settings › Sleep mode lets you set a nightly schedule (for example 23:30-07:00) or say "I'm
away until …". While it is on, the autopilot keeps trading but more carefully: half the risk per
trade, one trade at a time, only stronger signals (minimum score +15) and a longer break after
losses. Only unusual alerts reach your phone; the rest arrive as one message when it ends. Once
it starts it cannot be ended early. It is off until you switch it on.

## Flow
```
DisciplineEngine.compute(account)            every 15 s and before every trade
  SleepMode.status(account)
    schedule window now? / away until? / committed_until?  ──► asleep until T
    first time T is seen ──► store committed_until = T (GREATEST: only ever later)
  asleep ? SleepOverlay.apply(own limits) : own limits
  ──► DisciplineStatus.settings  ──► PreTradeGate (open trades, score, risk) and the UI meters

AlertService.deliver(alert)
  asleep and not unusual ──► QuietHours.hold (count)            ──► HELD_FOR_MORNING
  asleep and unusual     ──► send + "Send /panic to close everything."
WakeUpSummary (every minute): asleep → awake ──► "☀️ While you slept: …" + morning report
```

## Concepts
- **Decorator / overlay.** The safer limits are not saved anywhere. `SleepOverlay.apply` takes
  your settings and returns a stricter copy, the way a decorator wraps an object without changing
  it. When sleep ends, nothing has to be "put back", so nothing can be forgotten.
- **Monotonic values.** `committed_until` may only grow. In SQL that is
  `GREATEST(old, new)`; in Java the in-memory test double does the same. A value that can only
  move one way is easy to reason about and safe under races and restarts.
- **Fail-safe defaults.** If sleep mode cannot be read, the code chooses the outcome that is
  never looser than normal (your own limits) and logs a warning.
- **Time zones and windows that cross midnight.** 23:30-07:00 belongs to two calendar days.
  `SleepSettings.scheduledEnd` checks the window that started yesterday and the one that starts
  today, in your time zone (`ZonedDateTime`), and returns the end as an `Instant` (UTC).
- **One responsibility per class.** `SleepMode` answers "asleep until when?", `SleepOverlay`
  answers "which limits?", `QuietHours` answers "which alerts wait?", and `WakeUpSummary` writes
  the morning message. Each has its own small test.

## How to explore
- `SleepModeTest`: overnight and daytime windows, "switching off doesn't end it", away time can
  grow but not shrink.
- `SleepModeDisciplineTest`: the engine's numbers while asleep (risk 3% becomes 1.5%, one trade,
  score 75, break 120 minutes).
- `SleepAlertsTest`: what is held, what still goes out, and the wake-up summary.
- Try it: Settings › Sleep mode › "Away for 1 hour". The top bar shows "Asleep until …" and the
  Autopilot meters show 1 open trade allowed. Try switching it off: it stays until the time shown.
