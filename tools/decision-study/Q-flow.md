# Q · Order-flow veto and delayed recovery

[ADR 0192](../../docs/adr/0192-flow-recovery.md) was registered at 7860a9d7 before replay. P counts where waiting plans stop converting. Q measures the opportunity cost of the recorded veto and one delayed price confirmation on the same exposed historical period.

Run privately with Python 3.10+ and local read-only libpq settings. Keep the pipe and output out of logs and version control.

```bash
set -eo pipefail
cd tools/decision-study
psql -XqAt -v ON_ERROR_STOP=1 -f flow_recovery.sql | python3 -B flow_recovery.py
```

For offline checks in that directory run python3 -B -m unittest test_flow_recovery test_watch_selection and ./test-flow.sh with PostgreSQL server tools. The fixture requires no account or trading tables.

## What the comparisons mean

* **flat_minus_veto** measures points saved by skipping the simulated immediate entries. Positive means skipping did better. Immediate veto wins represent forgone gains and losses represent avoided losses. Skipping always saves costs, so this passes only if price also moved against the vetoed side before costs (before_cost_points and before_cost_p).
* **matched_signal_minus_veto** compares the same immediate simulation for both groups. See matched_signal and matched_veto for their means. Matching reuses O's width matcher with Q's day and ATR definitions. Pairs are fixed before outcome lookup. Both legs must enter to count toward the active floor. All scorable pairs contribute to the contrast, including abstentions.
* **recovery_minus_flat** measures one delayed price proxy against doing nothing. The rule must also beat immediate entry in aggregate to warrant a fresh study. It never assumes the historical order-flow meter reversed.

Means are points per opportunity, including zero for skips. Contrast totals are sums in the instrument's own points, without sizing or compounding. Read **active** and **days** before interpreting any difference. No prices from the partial candle containing the decision are simulated. Use the first complete candle for confirmation, wait one more, and recheck boundaries at entry. The terminal hour is common to both arms. Stress changes costs only. A missing candle or unavailable settlement rate removes the observation, including its alternatives.

Only original, uniquely linked fired plans with saved decisions are counted. Signals can include a disabled or unavailable flow meter. Vetoes may have faced further checks had they passed. The account layer and actual fills are outside this study. Five-minute bars cannot establish the sequence of intrabar events, exact timing of a flow change or executable liquidity. Whole-day sign tests on this exposed history are exploratory. No deployment decision follows.
