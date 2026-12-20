# Movement, timeframes and structural exits · hold

[ADR 0100](../../adr/0100-context-paths.md) frozen at 0d988e4 on master 66d0fdd. [All 40 rows](results.csv) compare the same stable-playbook entries within each symbol, month and cost setting. The study uses the existing five-minute history. Higher frames are UTC aligned and exclude unfinished candles.

| Policy | Retained at normal costs | Targets | Better mean per original vs base across both costs | Positive groups |
|---|---:|---:|---:|---:|
| Original | 251 | 49 | — | 0/8 |
| Six-hour movement capacity | 153 | 34 | 8/8 | 0/8 |
| 15m and 1h alignment | 48 | 10 | 8/8 | 0/8 |
| Both | 37 | 8 | 8/8 | 1/8 |
| Structural exit | 251 | 45 | 4/8 | 0/8 |

Skipping counts as zero. Avoiding losing opportunities can improve that mean even if retained trades lose money. The only positive group was November Gold with both filters, +0.01394R per retained trade on ten observations. At 1.5x costs that became -0.05096R. Range capacity cannot establish direction. The cost screen uses an estimate at signal close. Actual outcomes use ADR 0067 costs.

A structural break changed 104 exits under normal costs. It improved 65 baseline losses and impaired 12 baseline winners. Counts alone ignore the size of each change. No strategy passed the predeclared requirement. No live changes.

Original portfolio limits determine the input cohort. Later entries are not rescheduled after a skip or exit. Original exits retain priority when the adverse close occurs on the exit bar or the next open gaps through a boundary. These previously inspected months cannot establish generalization.

Use the [paired input](../paired-replay/README.md) from backend in Bash or Zsh

```sh
./gradlew --offline :modules:backtest:check :modules:backtest:pairedReplay --args='/private/path/prior.csv context' >/private/path/context.log
grep '^CONTEXT,' /private/path/context.log | cut -d, -f2- | diff - <(tail -n +2 ../docs/validation/context-paths/results.csv)
```
