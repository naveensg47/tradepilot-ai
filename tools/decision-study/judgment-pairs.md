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

## Conviction and subsequent direction

Add `-v conviction_report=true` before `-f` to compare numeric conviction ratings from 1 to 5. The default sweep report remains unchanged. The rating report includes every valid long or short source idea, even without a sweep. Declines and malformed directions have no side and are excluded. Missing or invalid conviction has a separate blank rating. Never mix it into the five ordered levels.

For each symbol, model, prompt and cost, inspect directional_reads and scored before interpreting the positive fraction or mean net points. Excluded rows failed the same decision-time, history or forward coverage checks as the benchmark. The positive fraction counts strictly positive net moves among scored ideas. Zero after costs is not positive. Compare adjacent levels within each group. A high rating with sparse observations is inconclusive. These ordinal ratings are not probabilities. Findings are conditional on the AI giving a direction, independent of whether a plan or order was created.

The isolated fixture deliberately includes a high-conviction losing short without a sweep, a missing forward bar and unrated rows. It verifies the arithmetic only. No operator history was used to set a threshold.

## Paired intervention comparison

Add `-v intervention_report=true` before `-f` to compare three policies on identical original AI reads. This option takes precedence over the conviction view. Use the same fixed dates and cost in each comparison. Repeat with a stressed cost before drawing conclusions. No additional AI calls are made.

* Sweep takes the technical side, otherwise flat.
* Agreement trades only when both sides agree.
* AI takes its recorded direction, otherwise flat.

ALL includes every source verdict, with the same scored denominator across policies. It is a subtotal. Do not sum it with action rows. AI_ONLY isolates ideas without a sweep. DECLINE measures avoiding a sweep. OPPOSE measures reversing one. BOTH_FLAT and AGREE have zero incremental effect. Better and worse compare AI with sweep on each observation. The difference in net points includes avoided trading costs when staying flat. Missing history or forward coverage leaves all three scores null.

This is a conditional comparison on candles with a recorded judgment, not a continuous technical backtest. Positive paired delta can still mean a net loss. The fixture exercises an AI-only short whose loss exactly cancels the aggregate gains on sweep rows. Never infer performance from fixture data.
