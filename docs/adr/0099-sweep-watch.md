# 0099 · Can a one-bar watch anticipate a sweep?

Freeze before replay. On each five-minute close use the last twenty complete bars including that close. Watch for a long reclaim next bar when the close is in the lowest tenth of that range, short in the highest tenth. Skip zero-width ranges. Expire after one bar. Confirmation requires the existing strict SWEEP_RECLAIM(20) on that next bar in the watched direction. Never fill on the watch.

Reuse ADR 0098 isolated next-open simulations and the October and November tapes. For each symbol, month and cost scale count watches, confirmations and unanticipated sweeps. Compare confirmed and other sweep outcomes before and after modeled costs. Report alert burden and coverage. Require positive mean net R and an improvement over all raw sweeps in every group to justify further prospective testing as a filter. Prior months were already inspected. No automatic activation, AI requests or change to user settings. Reserve V57 unused.
