# One-bar advance warning · keep offline

[ADR 0099](../../adr/0099-sweep-watch.md) frozen at 5604a22 on 2a9b453. The watch uses only the preceding close and twenty completed bars. A matching sweep on the next candle still needs to confirm before entry. Each setup belongs to its entry month. OTHER includes opposite-direction watches and unwatched sweeps.

Across the two instruments in October and November, 1,371 of 7,910 watches confirmed (17.3%). They anticipated 1,371 of 1,632 raw sweeps (84.0%). The 6,539 unconfirmed watches would be expensive if each invoked an AI model. No requests were sent. Counts include unavailable market hours. Cost scales and cohort rows repeat these counts.

| Normal costs | Watches | Confirmations | Raw sweeps | Watched mean net R | Other mean net R |
|---|---:|---:|---:|---:|---:|
| October BTC | 1790 | 370 | 448 | -0.634 | -0.684 |
| November BTC | 1397 | 289 | 361 | -0.522 | -0.536 |
| October Gold | 2691 | 373 | 425 | -0.124 | -0.054 |
| November Gold | 2032 | 339 | 398 | -0.146 | -0.314 |

All eight watched cohorts lost after ADR 0067 costs. Even October Gold's positive gross mean of 0.022R was below the modeled 0.147R mean cost. The mean excludes unavailable or censored entries. Observations overlap and do not simulate an account. No filter or alert was promoted.

Use the [paired input](../paired-replay/README.md) from backend in Bash or Zsh

```sh
./gradlew --offline :modules:backtest:check :modules:backtest:pairedReplay --args='/private/path/prior.csv watch' >/private/path/watch.log
grep '^WATCH,' /private/path/watch.log | cut -d, -f2- | diff - <(tail -n +2 ../docs/validation/sweep-watch/results.csv)
```
