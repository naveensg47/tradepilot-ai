# E3 and E4 · Did positions surrender gains, and how did the original exits change the path?

Use the local owner-only [E1 snapshot](E-accepted.md) and [registered design](../../docs/adr/0181-accepted-trades.md). From this directory with a read-only libpq connection and the designated owner ID already set, run

```sh
set -o pipefail
psql -XqAt -v ON_ERROR_STOP=1 -f accepted.sql | python3 -B exit_paths.py
python3 -B -m unittest discover
```

The pipe and printed output are private. No identifiers or values from the owner run are checked in. No orders, app startup, provider calls, migration or writes. This extends the decision audit's existing excursion and exit measurements with a fixed cost reconciliation and same-path comparisons.

## How to interpret the results

E3 reports two separate populations. First, count first-target events by the recorded management timestamp through the actual close and report their final net outcomes. Second, estimate full-position marks only where partial status is available and no partial exit is known. Require a stored price shift and complete five-minute candles strictly inside the observed holding interval. Mark the adjusted fill against each completed close, subtract modeled taker fees on both sides, market friction at exit and signed funding. The observed entry already includes execution pricing. Actual total commission is not a separate entry-only fee. Positive marks that finish nonpositive indicate possible surrendered gains. A historical maximum cannot have been selected in real time. This subset excludes many successful partial exits and is biased. Real-market marks and recorded testnet net outcomes can differ for reasons unrelated to management.

E4 is a controlled replay on accepted trades. Use the first complete five-minute open at or after the recorded fill observation, while the position is still open. Require the original stop and target to bracket the new open. Use complete prices through 24 holding bars from signal close as in the tracker. The time exit, original stop alone, and original stop plus full first-target exit share entry and deadline. Report incremental changes and the count of paths where the stop helped or hurt. The stop effect compares stop-only with time exit. The target effect compares the full first-target exit with stop-only. Neither is a comparison with the application's complete partial exit, trail and risk policies.

Costs follow the decision study's instrument-specific rates, GST, tick slippage and half spread. Stops win ties and use adverse gap fills plus 5% of prior 14 five-minute bars' mean true range. A resting target requires tick penetration. Charge signed funding through the simulated exit candle close from completed hourly observations with the existing ADR 0067 fallback. Compare the time arm to the exact mean across eligible five-minute starts in the same UTC Monday week, trading direction, 50-day trend side and remaining duration. This comparison uses consistent pricing and costs. Missing controls are excluded from both matched means. Matching cannot remove all market selection effects.

Report market, direct versus waiting-plan route, style counts, observation days, acceptance timing and missingness. Reconciler observation time can lag a resting exchange fill. The replay may continue after the actual trade ends. It can also stop earlier than the application would: the 24-bar limit closes a scalp after about two hours, while the application no longer closes trades because time has passed (ADR-0116). Actual ledger results can include different slippage and management, and are descriptive only. Do not add overlapping outcomes as portfolio profit. No threshold search or automatic recommendation. Small historical groups cannot establish whether changing stops would improve results.

## Verification

The private snapshot ran locally. Unit coverage includes same-bar ambiguity, short targets, adverse gaps, partial exits, missing prices, clock boundaries, missing trend history and funding cutoffs. 79 decision-study and 15 forward-review tests passed. The main limitations are sparse price adjustments, partial positions and a small number of distinct market days. Further evidence is required before proposing any change.
