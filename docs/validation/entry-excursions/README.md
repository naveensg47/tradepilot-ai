# Entry excursions and target feasibility

[Protocol 0094](../../adr/0094-entry-excursions.md) committed at dc82d75 before these calculations. [Results](results.csv) use master f45eb67b56c32f7af09b3a19dba9ca09b096fc2f and the previously inspected ADR 0092 history. The 16 arms share dates and trades. Their 1,002 resolved records are dependent. All 190 target exits remained positive after simulated costs. Another 242 non-target records reached at least halfway on the conservative bound. No stop bar also cleared the maker threshold. These counts do not establish that partial exits would improve performance.

## November at baseline costs

| Market and model | Targets / closed | Target share | Break-even share | Mean target R | Mean other R | Halfway without target |
|---|---:|---:|---:|---:|---:|---:|
| Bitcoin pullback | 21 / 68 | 30.9% | 56.6% | 0.956 | −1.247 | 19 |
| Bitcoin stable | 16 / 60 | 26.7% | 57.3% | 0.971 | −1.304 | 11 |
| Gold pullback | 15 / 66 | 22.7% | 27.8% | 1.133 | −0.437 | 14 |
| Gold stable | 14 / 64 | 21.9% | 34.5% | 1.133 | −0.598 | 13 |

The tested 200-point Bitcoin and 10-point Gold targets covered costs when filled. Neither model reached them often enough to offset other outcomes here. Time exits can win without reaching target, so target share differs from win rate. The break-even share equals minus mean other R divided by the difference between target and other mean R, holding these conditional outcomes fixed. Missing or non-opposing means leave it blank.

Favourable and adverse columns are means of per-trade lower and upper bounds in price points. For November Gold pullbacks the mean favourable excursion was between 5.14 and 5.79 points and the adverse between 4.74 and 5.53. These are path bounds from OHLC data, not confidence intervals. Targets require price to trade through the limit. Stop slippage affects net results, while excursions use traded prices.

Run the [paired replay](../paired-replay/README.md) on its original CSV. From backend in Bash or Zsh compare the ledger with

```sh
grep '^PATH,' /private/path/run.log | cut -d, -f2- | diff - <(tail -n +2 ../docs/validation/entry-excursions/results.csv)
```
