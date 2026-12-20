# Recorded AI verdicts against an independent sweep benchmark

Use a trusted local PostgreSQL snapshot with a read-only role. Keep output private. Use explicit UTC bounds and run separately per instrument. Supply a finite nonnegative round-trip cost in price points. A negative or nonfinite cost yields no rows. Empty output is not evidence of no advantage.

```sh
PGOPTIONS='-c default_transaction_read_only=on' psql -X -v ON_ERROR_STOP=1 \
  -v since="$START_UTC" -v until="$END_UTC" -v symbol="$SYMBOL" -v cost="$ROUND_TRIP_POINTS" \
  -f tools/decision-study/judgment-pairs.sql
```

Only original five-minute judgments are included. Fired derivatives are excluded. No user, trade, order or raw AI text leaves the database. Reconstruct the strict SetupRules sweep of the prior 20 candles using the application candle table. Discard mismatched decision closes, incomplete history and premature timestamps. The benchmark need not have been the setup shown to the AI. Missing judgments are outside the study. No future candle is used to choose a direction.

Compare both directions from the first five-minute open strictly after the recorded decision through twelve complete candles. Require every timestamp and completion by the upper bound. Charge the supplied cost once per directional observation. A decline is flat at zero. Positive delta favors the recorded verdict. To combine AGREE, DECLINE and OPPOSE within a model and prompt, weight the three mean deltas by their scored counts. Never include unscored cohorts in the denominator.

This measures conditional direction at a common horizon. An AI trade idea can require a trigger and be rejected downstream. This study ignores those triggers, stops, targets, funding schedules, variable costs and portfolio limits. It cannot estimate actual fills, causal AI value or net account returns. Use the ADR 0067 simulator for execution research. Overlapping observations are dependent.

Run sh tools/decision-study/test-gates.sh for synthetic checks on an isolated socket. Local database authentication was unavailable during development. No historical verdict result is claimed.
