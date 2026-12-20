# Four decision roles · offline

Freeze these choices before comparing results. Use the original five-minute judgments, complete twelve-bar paths and twenty-bar sweep from judgment-pairs.sql. Charge the same supplied round-trip points to every filled trade. Compare normal and stressed costs over the previously inspected December 7–19 UTC history. Do not infer incremental performance outside recorded reads.

1. Technical uses only the reconstructed sweep.
2. AI uses only the stored directional verdict.
3. Veto allows a sweep only if the verdict agrees. Declining or opposing blocks it.
4. Advisory preserves the technical direction. Accept the earliest same-direction original armed plan created by entry time as timing and management advice. Otherwise use a matching directional AI stop and TP1 if present. With neither, retain the technical result. Do not infer instructions from prose. A no-trade verdict can still contain separately armed future plans.

For armed advice require a completed close crossing to the trigger side before expiry. Execute on the following open within the original hour and before expiry. Ignore the plan if the stop or TP1 is touched before entry, including the trigger candle. No fill scores zero. Use the first open for direct advice. Require the fill strictly between stop and TP1. Use stop first on ambiguous bars, worse open through a stop, TP1 at the limit and the last close otherwise. These are hypothetical points, not actual fills. The conversion from recorded advice to rules is an experiment. There is no automatic promotion.

## Reproduce privately

From this directory use a trusted read-only PostgreSQL connection in Bash. The intermediate CSV contains private price paths. Pipe it directly and keep aggregate results out of Git.

```bash
set -o pipefail
PGOPTIONS='-c default_transaction_read_only=on' psql -Xq --csv -v ON_ERROR_STOP=1 \
 -v since=2026-12-07T00:00:00Z -v until=2026-12-20T00:00:00Z \
 -v symbol="$SYMBOL" -v cost="$COST" -v role_paths=true -f judgment-pairs.sql | python3 roles.py
```

Run once per symbol and fixed cost. An eligible armed plan must be unexpired at the first executable open, linked by source ID and symbol and not a re-entry. Use trigger side relative to its price at arming. Equal trigger and anchor or inconsistent levels fall back to technical. The stored verdict provides direction and plan levels, not a promise of execution. The study does not replay subsequent cancellations, tick-level timing or user overrides. This model is a hypothetical use of original recommendations. No fees are charged when flat. Means include all scored decisions. Fills are simulated counts. Assess advisory coverage before interpreting deltas.

The first three means reproduced the earlier private intervention study. Evidence for active advisory changes was sparse. The same history was already inspected and does not support model promotion. Run sh test-gates.sh and python3 -B -m unittest discover to verify.
