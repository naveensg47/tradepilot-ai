# Technical selection before portfolio limits

[Protocol](../../adr/0098-candidate-quality.md) frozen at 45c24c0 on master 542f3fc. [Results](results.csv) compare each family's candidates on the same five-minute tape and simulator. ALL is the total over regimes. Each mean uses closed observations only. Across both cost scales 4,382 selected and 9,748 rejected observations closed. Another 1,600 were unavailable and ten were censored. Trades can overlap and the cost scales reuse candidates.

Selection beat rejection on mean net R in 10 of 16 family, instrument, month and cost comparisons. Neither group beat staying flat in any of the 16 comparisons. Eight selected groups had positive gross R before adding the effect of modeled costs. Gross is net plus simulator cost attribution on the same paths, not a fresh zero-cost replay.

| Normal costs, selected | October net R | November net R |
| --- | ---: | ---: |
| BTC sweep | -0.598 | -0.587 |
| BTC pullback | -0.650 | -0.468 |
| Gold sweep | -0.075 | -0.187 |
| Gold pullback | -0.218 | -0.103 |

The selection advantage for sweeps reversed in November on both symbols. Bitcoin pullbacks had better selected than rejected means in both months but were still negative. These are descriptive comparisons of different opportunity sets. They cannot establish a causal improvement, AI effectiveness or account returns. Keep current gates unchanged.

## Reproduce

Use the [paired input](../paired-replay/README.md) and run from backend in Bash or Zsh

```sh
./gradlew --offline :modules:backtest:check :modules:backtest:pairedReplay --args='/private/path/prior.csv candidates' > /private/path/quality.log
grep '^CANDIDATE,' /private/path/quality.log | cut -d, -f2- | diff - <(tail -n +2 ../docs/validation/candidate-quality/results.csv)
```
