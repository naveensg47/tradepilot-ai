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
