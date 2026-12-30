# Prospective strategy review

Operator-only, offline. Use Python 3.10+, psql with an authorized read-only local service and a single private, backed-up ledger outside the checkout. Do not publish account IDs, ledger files or connection details. Use the deployed collector commit and cost/settings reference as REVISION. Set START to a future five-minute UTC boundary in Unix seconds after all training outcomes mature. Example commands from this directory follow.

```sh
umask 077
python3 review.py "$LEDGER" seal BTCUSD "$START" 14 technical breakout 200 "$REVISION"
# Save the printed key and the full seal externally before observation.
python3 review.py "$LEDGER" score "$KEY"
python3 review.py "$LEDGER" history
psql -X -v ON_ERROR_STOP=1 -v account="$ACCOUNT" -v symbol=BTCUSD \
  -v since="$SINCE" -v until="$UNTIL" -f latency.sql
```

The two windows each last 14 days in this example. Use 10 for XAUTUSD or supply the research threshold explicitly. Choose technical, ai, advisory, breakout or veto. Never change collector versions or costs within a study. Verify deployment history independently because snapshots carry model version only. Wait an hour beyond the second window and check resolution before scoring. Missing slots reject the run. Pending outcomes lock in HOLD if scored. Keep the sealed evaluator version for scoring.

After independent review record the owner's actual decision with
`python3 review.py "$LEDGER" accept "$KEY" "$APPROVAL_REFERENCE"` or use reject with a reason. Record a subsequent reversal with rollback and a reference. These commands only journal a decision. They cannot authenticate approval or deploy a policy. Before an approved change, archive champion revision, account settings and rollback instructions in the deployment PR. Verify paper reconciliation, compare post-change drift and restore the previous revision through owner review on regression. Preserve audit evidence.

Latency uses the source decision time, including wait for a plan to fire. Each route counts checks, including repeats. The date filter selects original entry times, with outcomes current when queried. Paper uses signal activation and closed R. Exchange uses first recorded open and closed quote P&L. Neither measures venue-only latency. The 60 second split is descriptive. Avoid summing across overlapping routes or interpreting group differences as causal.

Run `python3 -B -m unittest` and `sh test.sh` (disposable PostgreSQL, Unix socket only).

## Independent selector study

For new studies after the ADR 0108 rolling and account paper screens support independent review, use the existing journal and a fresh future period. Preserve the exact evaluator source used to seal any earlier study. Its digest is checked at scoring. For example, an existing seal made on master 52bfba7 requires that version of review.py. Never edit the journal or reseal an overlapping period to change evaluators.

```sh
python3 review.py "$LEDGER" seal BTCUSD "$START" 14 technical selector 200 "$REVISION"
```

Supply the target actually recorded by the collector. Only the technical sweep benchmark is supported for selector studies. Use the usual score command once all outcomes resolve. The evaluator reads the V61 selection alongside the original snapshot and outcome. It never recomputes a pick. SWEEP and BREAKOUT use immediate results. RECHECK uses its recorded delayed or flat outcome. PASS and WATCH stay flat including confirmed watches.

A missing pick or unresolved selected result in a scored window prevents review even when the remaining observations look favorable. Inconsistent selection metadata rejects scoring. The same one-hour embargo, hourly repeat, drawdown, stress and drift checks apply. Route metrics describe selected outcomes within the paired data. They are descriptive and cannot replace the complete comparison. OWNER_REVIEW requires human review and cannot change a trading setting.

## Opportunity availability and judgment effectiveness

With the same read-only PostgreSQL service, run these from this directory. Pin the cutoff to a past UTC five-minute boundary in Unix seconds. Keep output private.

```sh
python3 -B availability.py BTCUSD --hours 12 --cutoff "$CUTOFF"
python3 -B availability.py XAUTUSD --hours 12 --cutoff "$CUTOFF"
```

- The provider section covers 24 hours ending just before the cutoff. It counts recorded decisions, so retries inside one decision are invisible. Subsequent counts start strictly after the last recorded HTTP 400 for that instrument. If no rejection was found, subsequent counts are zero and the timestamp is null. A positive model verdict does not prove admission or execution.
- Earlier and later cohorts are equally long. The last hour is reserved for resolution and an hour separates entry periods. The hourly sample uses a fixed UTC offset from each period start even when slots are missing. Both queries use the same cutoff in separate read-only transactions. Reruns can differ after historical corrections.
- Movement starts at the entry candle open. Require twelve complete five-minute bars. Gross means the high or low reached the target. Net adds the frozen round-trip friction. Stress uses 1.5 times that friction. The either-direction ceiling chooses the better direction in hindsight. A touch ignores intrabar ordering, stops, liquidity and fill probability. Overlapping slots are not independent trades.
- The directional rows use only the direction available before entry. Enough, shortfall and unrated split those rows by whether the prior movement estimate covered target plus cost. Compare with a second run using optional positive `--target` or nonnegative `--cost` in points. These change movement diagnostics only. No hypothetical arm is repriced or retrained.
- Comparisons use stored simulated results. AI versus sweep includes explicit declines as flat and separates directional judgments. Missing judgments never receive an invented zero. The absent benchmark is descriptive only. The selector uses the sealed evaluator's mapping for frozen selections. No ledger is modified. Counts and points describe observations and cannot establish profitability.
- Shortfalls reference the ADR 0106 pair, change and duration minima. They are diagnostics only. HOLD is unconditional. Do not tune a sealed study to these windows. Preserve the original evaluator revision for existing seals.

Run `python3 -B -m unittest` and `sh test.sh` for fixture coverage, including missing bars, delayed resolution, private error redaction by aggregation, slot alignment, repeated rejection boundaries and the original sealed evaluator.

For the offline owner-scoped execution, cost and protection checks see [Section H](../../docs/validation/section-h/README.md). Keep the aggregate reports private.
