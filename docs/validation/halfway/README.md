# Halfway protection sensitivity

Exploratory test prompted by the ADR 0094 results on these same dates. No independent holdout. Use ADR 0092 without changing signals, cost cases, initial risk, daily rules, horizons or targets. For both strategies rerun the whole path with the existing simulator's entry-price stop effective from the next bar after half target distance (5 Gold or 100 Bitcoin). It can still lose fees and slippage or gap through entry. Do not assume identical later trades.

Report net R, mean R, peak-to-trough drawdown, closed counts and entry-stop losses. Match resolved trades by open time and direction to count lost target fills and changes in coverage. Require positive mean, better total R and no larger drawdown across both months and both costs per strategy and market to merit independent replication. No promotion.

## Result · reject automatic halfway protection

Protocol da61dbd on f45eb67b56c32f7af09b3a19dba9ca09b096fc2f. [Full results](results.csv) show better total R in seven of 16 comparisons and negative changed expectancy in all 16. Across these overlapping paths 185 trades hit the entry-price stop. Among matched entries, 19 original targets were lost and none gained. These are dependent observations across cost scenarios and strategies. Counts exclude trades censored at the boundary.

| November baseline | Original total R | Changed total R | Entry stops | Matched targets lost |
|---|---:|---:|---:|---:|
| Bitcoin pullback | −38.55 | −43.12 | 21 | 5 |
| Bitcoin stable | −41.84 | −42.76 | 14 | 2 |
| Gold pullback | −5.28 | −7.60 | 9 | 2 |
| Gold stable | −14.03 | −15.17 | 10 | 1 |

An entry-price stop changes realized losses, cooldowns and available entries. Compare full totals for the overall effect. Lost and gained targets only describe trades shared by both paths. The entry-stop total is net R from those exits in the changed arm. Existing discretionary settings and live management remain unchanged.

Follow the [ADR 0092 replay](../paired-replay/README.md). From backend in Bash or Zsh verify the output with

```sh
grep '^HALF,' /private/path/run.log | cut -d, -f2- | diff - <(tail -n +2 ../docs/validation/halfway/results.csv)
```
