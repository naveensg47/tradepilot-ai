# ADR-0162: Home starts with one answer

**Status:** Accepted (2026-12-27; Naveen: "do you see any UI redesigns or improvements we can
make?", then "All five, in order").

## Context
The answer to "what is it doing right now?" was spread over Home: a note on closed markets, a list
of warnings, an open trades card, a waiting trades card and an autopilot card with four bars. On a
weekend two of them said "Ready to trade" in green while no market was open until Monday.

"Ready to trade" is what the backend's discipline rules answer. They know limits and pauses, not
opening hours; those come from the market closures (ADR-0119).

## Decision
Frontend only.

1. **One panel, "Right now", first on Home.** A headline with the true state, then *Now* (each
   running trade with its result, prices, strategy and line), *Next* (reopening, nearest waiting
   idea, next big news) and *Needs a look*.
2. **Order of the headline:** stopped by hand, then all markets closed, then any other pause, then
   running or watching. A pause hidden behind closed markets is listed under *Needs a look*.
3. **The top bar says "Closed until Mon 04:30"**, in grey, instead of "Ready to trade" while every
   market is closed. With one market open it keeps the autopilot's state.
4. **Unknown is never "fine".** Old or missing data says "not confirmed", and the panel never says
   it is watching when the trades could not be read.
5. **Left out of Home:** the four limit bars and the latest AI calls. Both are on the Autopilot page.
   "Trades today" keeps its limit in the first number.

The sentences live in `lib/rightNow.ts` as pure functions with tests.

## Alternatives considered
- **A new CLOSED state in the backend.** It would mix opening hours into the rules that decide on
  orders, for a wording problem.
- **Only fixing the pill.** The answer would still be spread over five cards.
- **Keeping the bars as well.** Home would stay long, and the panel would not be the one answer.

## Consequences
- New warnings for Home go into the `alerts` list or `statusAlerts`, not into a new banner.
- The list of waiting ideas shows on Home only when there is at least one.
