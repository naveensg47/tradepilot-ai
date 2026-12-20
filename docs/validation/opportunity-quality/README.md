# Opportunity quality · no policy qualified

[ADR 0101](../../adr/0101-opportunity-quality.md) frozen at 1c5b8fb on master 128b297. The [cohorts](results.csv) contain 11,642 resolved setup observations at normal costs across October, November and December 1–15, 2026. Family signals and simulated trades can overlap. Never sum across cohort dimensions or cost settings. The first three dimensions below have two instruments, three periods and two cost scales. The remaining comparisons also split by three families.

| Candidate and control | Comparable | Better net mean | Positive net mean | Better, positive and ≥30 retained |
|---|---:|---:|---:|---:|
| Single-edge, outer-quarter sweep vs other sweeps | 12 | 6 | 0 | 0 |
| Pullback with momentum vs slower pullbacks | 12 | 4 | 0 | 0 |
| Confirmed breakout vs immediate per pair | 12 | 12 | 0 | 0 |
| Regime transition vs stable | 36 | 15 | 0 | 0 |
| Movement covers target and costs vs shortfall | 29 | 18 | 4 | 1 |
| London vs family overall | 36 | 18 | 1 | 1 |
| New York vs family overall | 36 | 16 | 2 | 2 |
| Tokyo vs family overall | 36 | 19 | 3 | 1 |
| Other hours vs family overall | 36 | 17 | 0 | 0 |

Seven movement comparisons lacked a resolved cohort on one side. The strongest adequately sized positive movement result came from December Gold pullbacks at normal costs, +0.3153R across 39 trades. Stressed costs changed membership to 29 trades, below the frozen minimum. No consistent advantage across periods. Session windows are local clock bands, including weekends when tradable. They are not exchange calendars.

## What changed on breakouts

[Matched results](breakouts.csv) compare the same original entries. At normal cost, 2,730 paired opportunities yielded 791 deliberate skips and 1,939 delayed entries. One additional Gold entry had no delayed fill and was excluded. The delayed policy improved average R per pair in every group but all remained negative.

After the initial comparison we separated selection from delay. In all 12 groups the original trades later skipped had negative mean R. Among those retained, delaying only improved on their immediate mean in two groups. The split uses the subsequent close for attribution only. An immediate policy cannot know this split in advance. No changes to order timing are justified.

## Reproduce

Use the 61,056-row [instrument study input](../instrument-playbooks/README.md). From backend in Bash or Zsh

```sh
./gradlew --offline :modules:backtest:check :modules:backtest:pairedReplay --args='/private/path/special.csv quality' > /private/path/quality.log
cd ../docs/validation/opportunity-quality
grep '^QUALITY,' /private/path/quality.log | cut -d, -f2- | diff - results.csv
grep '^HOLD,' /private/path/quality.log | cut -d, -f2- | diff - breakouts.csv
python3 check.py
```

Aggregate checks reconcile each split with its parent, modeled cost deductions, matched denominators and retrospective timing attribution. Actual simulated exits use ADR 0067. The movement proxy uses recent directional extremes and estimated friction. It cannot predict order sequence or profits. No independent forward sample or portfolio return is claimed.
