# 0183 — Historical entry timing and costs

Reproduce one previously inspected comparison on the existing December owner-only TESTNET snapshot. Descriptive only. No migration, new holdout, rule selection or deployment decision.

Use the first five-minute open at or after each accepted fill as a proxy for entry timing, even if the original position closed before that open. Replay from scratch with E's execution assumptions. Preserve the signal's point distances to the stop and first target around each simulated fill. Hold for at most 24 style bars. Require 15 prior candles and complete coverage through the deadline for both arms. Gross includes modeled execution friction. Subtract fees and signed funding once.

For each market independently compare mean net points per unit with 9,999 portfolios (seed 182). Sample each trade independently and uniformly from eligible five-minute opens on its proxy UTC day, including itself, keeping direction fixed. Report exact equally trade-weighted control means, central simulated 95% range and add-one upper-tail fraction. Positions can overlap. Shared market paths, exposure to this history and unmatched session mix preclude a performance claim. The comparison isolates timing conditional on direction and geometry. It cannot evaluate directional skill or actual managed P&L.

Keep inputs and output private. Existing forward and waiting-plan work is unchanged.

Review addition, 30 December 2026: also report a one-sided whole-day sign test of the net difference. The random portfolios treat trades of one day as independent, although they share that day's price move. On made-up trades without skill, three a day on the same side, comparing sides per trade gave a false alarm at the 5% level in about 15% of runs. Whole days gave about 4%. Read the whole-day value first.

This sample has now been examined several times. Do not use it to choose further rules.
