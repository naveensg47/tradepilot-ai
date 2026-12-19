# Entry timing, missed entries and time exits

[Protocol](../../adr/0097-shadow-paths.md) frozen at fe841f6 on c3a8bfe before running the comparisons. [Results](results.csv) use ALL for each of 16 combinations of instrument, strategy, month and cost. The other rows partition each combination by the original exit. These are dependent observations. Do not add the breakdown to ALL or treat different costs as independent trials.

Across 1,002 resolved observations, two were excluded from every comparison because an alternative ran out of data. Means are net R per paired opportunity. Missed opens count as zero. All scenarios use the existing simulator including ADR 0067 costs.

* Preparation at the first legal open beat a five-minute delay in 5/8 Bitcoin and 2/8 Gold comparisons. Both five and ten minutes of lag beat immediate entry in 9/16 comparisons each. Timing alone does not explain the losses. This is simulated bar latency, not measured model delay.
* After a simulated miss, 242 of 1,000 paired opportunities filled a retry. Recovery improved on taking every original trade in all 16 groups but lost to staying flat (0R) in every group. The apparent improvement includes 758 attempts avoided. No recovery automation is justified.
* A six-bar time limit improved on twelve bars in 6/8 groups per instrument. Eighteen bars improved in 9/16 overall. Every group still lost money under both alternatives. Keep existing exits. An independent sample would be needed before pursuing a shorter horizon.

This isolates changes on original entries. Trades may overlap and later portfolio limits are not recomputed. It does not infer actual missed orders, account performance or provider savings. No policy change.

## Reproduce

Use the [paired replay input](../paired-replay/README.md) through November. From backend run the existing offline pairedReplay task with the CSV path, capture stdout, then from repository root run

```sh
python3 tools/decision-study/shadow_paths.py < replay.log | diff - docs/validation/shadow-paths/results.csv
```

Backtest checks and two Python aggregation tests passed.
