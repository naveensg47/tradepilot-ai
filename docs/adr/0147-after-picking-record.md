# ADR-0147: Show what picked strategies did afterwards

**Status:** Accepted (2026-12-27; builds on ADR-0030, ADR-0067 and ADR-0139; ADR-0150 tested and replaced the proposed cure, and shows this record only beside passes of the older checks)

## Context
Naveen asked whether strategies work for a month or two and then stop. To find out, the search was
run again as of the start of each past month, and every pick was followed in the months after it.
All results are after costs.

| Picks that passed every check | Picks (different ones) | Search showed, per trade | Next three months, per trade |
| --- | --- | --- | --- |
| Bitcoin, Delta prices | 29 (17) | +0.22R | -0.16R (90% range -0.28 to -0.05) |
| Gold, futures prices, 1h and 4h | 79 (34) | +0.23R | +0.01R (90% range -0.11 to +0.13) |

They did not fade: on average they stopped making money as soon as they were picked. The likely cause is that
"held up" is judged on the unseen months, so choosing the winners there among many also chooses the
lucky ones. Those months are then no longer unseen.

Twelve rules for stopping, pausing or switching strategies were compared over six months, the
daily health check (ADR-0067) among them. All still lost money on both markets, so none was built.

## Decision
- The Strategies page shows this record beside the strategies that passed every check, and again in
  the review before adopting one.
- The numbers are constants in `frontend/src/lib/afterPicking.ts` with the date they were measured.
- Intraday and swing share one record per market. Six Bitcoin intraday picks are too few for one of
  their own.
- Scalps say that nobody has measured them.
- Information only: what is found, adopted, sized or traded does not change.

## Alternatives considered
- **Rename "Passed every check".** The checks were passed; what was missing is what that is worth.
- **Measure it live in the app.** Better in time, but it means running the search for every past
  month and storing the picks. Worth doing if the search itself changes.
- **Keep a third stretch of months that no choice ever touches.** The proper cure for the likely
  cause, but gold has only eight months on Delta. Left for later.

## Consequences
- The trader sees the promise and the later result together before adopting.
- The numbers go stale. Rerun the study after changing the search or its checks.
- Limits: gold used futures instead of Delta prices, and picks in neighbouring months overlap.
