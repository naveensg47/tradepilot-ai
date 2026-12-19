# Entry location filter · prespecified exploratory replay

Before scoring, freeze one anti-chase rule on the existing ADR 0092 reference and stable strategies. For each five-minute signal, compute the high and low over the last 12 completed bars including that signal. Only admit a long at or below the midpoint and a short at or above it. Reject flat or incomplete ranges. Use the signal close, never the upcoming fill. No retries, alternate thresholds or new signals. This can exclude momentum trades.

Rerun both paths from flat for each calendar month with the original exits, daily risk and 1x and 1.5x costs. Track signal reduction, actual closed counts, total and mean net R, and maximum drawdown. Require at least 30 closed filtered trades, positive mean net R, better total R and no greater drawdown in every month and cost setting for each market and model to warrant independent validation.

Use January 2026 for Bitcoin warmup and score February–April. These dates are disjoint from the other paired studies here. Local Gold history is incomplete in April. Use May for Gold warmup and score June–August, overlapping ADR 0093. All windows are retrospective. Do not compare instruments as if they shared dates. No adoption or runtime changes.

## Result · reject the midpoint filter

Protocol d5db226 on master f45eb67b56c32f7af09b3a19dba9ca09b096fc2f. [All 24 comparisons](results.csv) had negative filtered expectancy. Mean net R improved in six, total R improved in five and maximum drawdown grew in 20. In eight cases the filtered strategy closed more trades despite fewer signals. Removing earlier opportunities can free later entries under the simulator's position and daily limits.

For example, February Bitcoin pullbacks at baseline costs fell from 1,551 signals to 243. Closed trades fell from 61 to 54 and mean R deteriorated from −0.515 to −0.769. A blanket midpoint requirement would add friction without demonstrated benefit. No threshold tuning or runtime changes.

Use the [paired replay format](../paired-replay/README.md), sorted by symbol then open time. Include BTCUSD for January 1 inclusive to May 1 exclusive and XAUTUSD for May 1 inclusive to September 1 exclusive in 2026 UTC. The 69,984-row input had SHA-256 d900c5f4ed0ff6d915f84afa0b039808d54aa8e544db3cf059a6da40253a8325. From backend, in Bash or Zsh run

```sh
./gradlew --offline :modules:backtest:check :modules:backtest:pairedReplay --args='/private/path/location.csv location' >/private/path/location.log
grep '^LOCATION,' /private/path/location.log | cut -d, -f2- | diff - <(tail -n +2 ../docs/validation/entry-location/results.csv)
```
