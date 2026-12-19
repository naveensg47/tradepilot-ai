# Instrument-specific eligibility · neither rule qualified

[ADR 0096](../../adr/0096-instrument-playbooks.md) was frozen at e37759e on c868785a03401416bdc1b6880a82465e90213cd5. [All 12 comparisons](results.csv) had negative candidate mean net R. Eleven missed the performance criteria with adequate coverage. Stressed October Bitcoin was sparse with 28 closed trades. No strategy was promoted.

## December 1–15, 2026 UTC

| Instrument | Costs | Baseline closed | Filtered closed | Baseline mean R | Filtered mean R | Filtered wins |
|---|---:|---:|---:|---:|---:|---:|
| Gold | 1x | 23 | 22 | −0.266 | −0.273 | 10 |
| Gold | 1.5x | 21 | 22 | −0.469 | −0.340 | 10 |
| Bitcoin | 1x | 27 | 19 | −0.389 | −0.526 | 7 |
| Bitcoin | 1.5x | 25 | 17 | −0.591 | −0.762 | 6 |

The Gold candidate checked room to the far range edge after a sweep. The Bitcoin candidate tested breakout strength and recent volatility. Each was compared only to the same setup and regime without the extra filters. The controls differ between instruments. In December at normal costs the Bitcoin filter reduced total loss by about 0.50R while reducing the sample by eight trades and increasing drawdown from 13.43R to 15.05R. Lower total loss alone would be misleading.

October and November were inspected in previous research. December is a separate retrospective sample and is too short to establish a durable edge. Simulated fills and flat funding do not measure actual execution quality.

## Reproduction

Use the [paired input format](../paired-replay/README.md) with the same symbols, source and ordering from 2026-09-01 inclusive through 2026-12-16 exclusive UTC. The 61,056-row file had SHA-256 1d538f1622c6548cdc14966f09efb9d02d03459b4bbcd4df321070802ca29646. From backend in Bash or Zsh run

```sh
./gradlew --offline :modules:backtest:check :modules:backtest:pairedReplay --args='/private/path/special.csv specialized' >/private/path/run.log
grep '^SPECIAL,' /private/path/run.log | cut -d, -f2- | diff - <(tail -n +2 ../docs/validation/instrument-playbooks/results.csv)
```
