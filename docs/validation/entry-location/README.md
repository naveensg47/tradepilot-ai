# Entry location filter · prespecified exploratory replay

Before scoring, freeze one anti-chase rule on the existing ADR 0092 reference and stable strategies. For each five-minute signal, compute the high and low over the last 12 completed bars including that signal. Only admit a long at or below the midpoint and a short at or above it. Reject flat or incomplete ranges. Use the signal close, never the upcoming fill. No retries, alternate thresholds or new signals. This can exclude momentum trades.

Rerun both paths from flat for each calendar month with the original exits, daily risk and 1x and 1.5x costs. Track signal reduction, actual closed counts, total and mean net R, and maximum drawdown. Require at least 30 closed filtered trades, positive mean net R, better total R and no greater drawdown in every month and cost setting for each market and model to warrant independent validation.

Use January 2026 for Bitcoin warmup and score February–April. These dates are disjoint from the other paired studies here. Local Gold history is incomplete in April. Use May for Gold warmup and score June–August, overlapping ADR 0093. All windows are retrospective. Do not compare instruments as if they shared dates. No adoption or runtime changes.
