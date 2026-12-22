# ADR-0121: A strong scalp's last part may run on as a swing

**Status:** Accepted (2026-12-22; daily idea approved by Naveen)

## Context
A scalp that reaches target 2 has its stop pulled close behind the price (ADR-0041) and its final
target a short way ahead. When the bigger charts are moving the same way, that ends the trade early
in the move worth having. Small wins then have to pay for all the losses and fees.

## Decision
At target 2, once the usual part is banked, `SwingRunnerCheck` decides whether the rest runs on.
All of these must hold:
- the trade was planned on the 5m chart or smaller, and part of it was already taken off;
- the stop is already beyond the entry, so the rest cannot turn a win into a planned loss;
- the 1h **and** 4h trends agree with the trade, and neither chart's structure runs against it.

Then:
1. The take-profit on Delta moves to 6 x the 1h ATR beyond the price, never nearer than it was.
   **This goes first.** If Delta refuses, nothing changes and the scalp keeps its own plan.
2. The stop stays where it is instead of being pulled up to target 1, and from then on trails under
   the 1h swings, or 2 x the 1h ATR.
3. A new scalp signal the other way no longer closes it. An intraday or swing signal still does.
4. V69 stores `runner_since` and `runner_target`; the app shows "Running on as a swing".

Switch: Settings > Quiet markets, on by default.

## Alternatives considered
- **Open a second, separate swing trade.** New risk and new fees, where this uses money already won.
- **No final target.** The exchange-side order is the backstop if the app is down, so one stays.
- **Decide at target 1.** Too early: half of those trades never reach target 2.
- **Lock the stop at target 1 as well.** That is the normal scalp plan, and an ordinary pullback ends
  it.

## Consequences
- Some trades give back the points between target 1 and break-even that a plain scalp would keep. In
  return a few win much more. The parts banked at targets 1 and 2 are kept either way.
- One trade per market: while a swing runs, no new scalp opens there.
- Editing a take-profit order goes through the same call as moving the stop. It is covered by tests
  against a stand-in for Delta, **not yet seen working on Delta itself**. Look for "scalp runs on as a
  swing" or "Delta refused to move the take-profit" in the log the first time.
- Backtests and the map replay do not model it (ADR-0083).
