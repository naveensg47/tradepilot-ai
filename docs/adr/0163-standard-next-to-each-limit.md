# ADR-0163: The standard value next to each limit

**Status:** Accepted (2026-12-27; second of the five screen changes Naveen picked).

## Context
Every limit can be set up to 50 (ADR-0038), and that stays. But no page said how far a limit is from
the value the app was built around, so a limit loosened for one test could stay that way unnoticed.
A daily loss limit of 50% and one of 3% looked the same.

## Decision
1. **The settings API sends `standard`** for each limit: the default in `DisciplineSetting`. The
   screens do not keep their own copy, so the two cannot drift apart.
2. **Settings › Discipline** shows the standard and the range under each limit, and a mark: "Much
   looser than standard" beyond twice the standard, "A little looser" up to that. For limits where
   higher is stricter the comparison is turned around; a rule switched off counts as much looser.
3. **Home** lists "4 limits are much looser than standard" under *Needs a look*, with the dollars
   that can be lost before the day stops.
4. **It only describes.** Nothing is blocked, capped or asked twice.
5. Where the server's own cap makes a higher risk per trade pointless, the row says so, using the
   cap the server reports.

## Alternatives considered
- **A confirmation before saving a loose value.** Looser values already wait until midnight
  (ADR-0014), and Naveen asked for limits that do not second-guess a choice.
- **Lower maximums.** Decided against in ADR-0038.
- **The standards typed into the frontend.** Simpler, but a second copy of numbers that matter.

## Consequences
- An older server sends no `standard`; then no mark is shown.
- The Home line stays while the limits are loose on purpose. It is one line, and it is true.
