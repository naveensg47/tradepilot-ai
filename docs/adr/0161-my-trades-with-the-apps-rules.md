# ADR-0161: The trader's own trades with the app's rules kept

**Status:** Accepted (2026-12-27)

## Context
"My own trades" (ADR-0160) shows what the trader's habits cost. The next question is how the same
trades would have turned out under the limits the trader has set for the autopilot.

## Decision
- **A button on the page** compares "What you did" with "With the rules" and shows what each rule
  changed. It is worked out on demand from the uploaded files; nothing is stored and no AI is asked.
- **Same entries and exits, other sizes and fewer trades.** A trade gets the size the rules allow:
  the risk percentage of the balance divided by its stop distance plus fees, up to the largest
  position. Result and fees grow and shrink with the size. The balance follows the replay; deposits
  and withdrawals stay as they were.
- **The stop is the trade's own**, the one furthest from the entry on the losing side, because it was
  most likely the first. Without one, the middle stop distance of that market is used; without any
  stop in that market, only the largest position limits the size.
- **The autopilot's own rule code is used** (`DisciplineRules`, `DrawdownBrake`) with the trader's
  current settings, so the page cannot show a rule the app does not have. The `journal` module now
  depends on `risk` for this; `risk` does not know `journal`.
- **Rules are switched on one at a time** in a fixed order: size, trades per day, daily loss stop,
  break after losses, open trades at once, smaller trades after a large drop or a good day. Each line
  shows the difference from the line before.
- **The wording must not sell the rules.** A smaller loss is called "still a loss", and a gain is not
  proof. The page says that this is not what the autopilot would have done, since it picks its own
  entries.

## Not replayed
News, weekend and holiday pauses, sleep mode, the signal score, the shared BTC and gold risk limit,
and sizes by recent results. They need data the files do not have, or belong to the autopilot's own
signals.

## Alternatives considered
- **Run the autopilot over the same months.** Answers another question; that is what backtests are for.
- **Close trades without a stop at the usual stop.** Needs the price path in between, and would invent
  exits the trader never made.
- **Test each rule alone.** Easier to compare, but the parts would not add up to the total.

## Consequences
- The order of the rules decides how the total is split between them; the page says so.
- Large orders would have filled the same way at a smaller size, which is slightly pessimistic.
- Settings are read at each visit, so changing a limit and coming back shows the new result.
